# Ciclo de atendimento e histórico da E6

## Máquina de estados

O diagrama descreve os caminhos permitidos pela entidade e pelo serviço.

```mermaid
stateDiagram-v2
    [*] --> OPEN: abertura
    OPEN --> IN_PROGRESS: atribuição E5
    IN_PROGRESS --> RESOLVED: resolução E6
    RESOLVED --> CLOSED: encerramento E6
    CLOSED --> [*]
```

Uma máquina de estados define as transições admissíveis a partir da situação atual. As invariantes são condições que devem continuar verdadeiras após qualquer operação do agregado. Neste modelo, uma vez atribuído, o chamado conserva o técnico durante resolução e encerramento. `Ticket.resolve` e `Ticket.close` exigem o estado anterior correto e atualizam o timestamp com o horário do servidor. Os campos privados e a ausência de setters de estado concentram as alterações nos comandos que protegem essas regras. O Hibernate administra a versão.

| Perfil em relação ao chamado | Consultar histórico | Resolver `IN_PROGRESS` | Encerrar `RESOLVED` |
| --- | --- | --- | --- |
| Solicitante titular | Sim | — | Sim |
| Técnico responsável | Sim, inclusive após encerramento | Sim | — |
| Outro técnico | Somente na fila `OPEN` sem responsável | — | — |
| Outro solicitante | — | — | — |
| Administrador | Sim | Sim | Sim |

A autorização pergunta se a conta pode realizar a ação. A invariante pergunta se a transição faz sentido naquele estado. Um chamado invisível retorna 404. A tentativa do responsável de encerrar o chamado visível retorna 403. Uma repetição por alguém que ainda tem autorização para a ação retorna 409 `TICKET_STATE_CONFLICT`. Uma disputa perdida pela versão retorna 409 `TICKET_VERSION_CONFLICT`.

## Transação e concorrência

A API valida sessão, CSRF e entrada. O serviço lê o chamado dentro do escopo, autoriza o ator e chama a operação de domínio. O flush envia o UPDATE versionado. Depois, o serviço insere `STATUS_CHANGED` com ator, estado anterior, estado novo e instante do chamado. A V2 exige que o responsável do evento fique nulo nesse tipo. O responsável da entidade permanece. O HTTP 200 só é produzido depois da confirmação da transação. A mesma transação garante que o detalhe e seu histórico concordem se ocorrer erro depois do UPDATE.

O teste HTTP reaproveita a barreira exclusiva da E5 antes da preparação do UPDATE. Abre duas sessões, usa duas threads e registra estado, versão e ID de transação no PostgreSQL antes de liberar os dois trabalhadores. Cada trabalho tem transação própria em `READ COMMITTED`. A barreira expira em 8 segundos e cada futuro tem timeout de 20 segundos. Na resolução disputam técnico responsável e admin. No encerramento disputam solicitante titular e admin. O UPDATE concorrente usa a versão prévia no predicado, e a contagem de linhas afetadas informa ao Hibernate se a versão ainda é válida. O tratamento MVC converte a falha após o fim da transação. [Hibernate ORM · Locking otimista](https://docs.hibernate.org/orm/7.4/userguide/html_single/#locking-optimistic) · [PostgreSQL 17 · Read Committed](https://www.postgresql.org/docs/17/transaction-iso.html#XACT-READ-COMMITTED)

O teste de rollback cria um gatilho descartável para rejeitar a inserção de `STATUS_CHANGED`. Dentro da transação, o gatilho confirma que o UPDATE já chegou ao banco e sinaliza isso com `nextval`. Como o avanço da sequência sobrevive ao rollback, a suíte consegue provar que o erro ocorreu depois do UPDATE. Fora da transação, verifica que a linha e todos os eventos anteriores permaneceram iguais. [PostgreSQL 17 · Funções de sequência](https://www.postgresql.org/docs/17/functions-sequence.html)

## Histórico operacional

O histórico usa a visibilidade do detalhe. Uma transação de leitura `REPEATABLE_READ` mantém autorização, página, contagem e resumos no mesmo snapshot. Os eventos são filtrados pelo ID do chamado antes de paginar ou contar. O índice `ticket_events_ticket_order_idx` da V2 corresponde a `(ticket_id, id)`. A aplicação busca os resumos de atores e responsáveis em lote e devolve DTOs.

O ID crescente define a ordem de leitura dentro do chamado. A sequência pode ter lacunas e seu valor é reservado antes do commit, portanto não certifica ordem global de confirmação. O histórico serve ao acompanhamento operacional. Controles próprios de integridade, retenção e acesso administrativo seriam necessários para uma auditoria com evidências de adulteração. [PostgreSQL 17 · Funções de sequência](https://www.postgresql.org/docs/17/functions-sequence.html)

## SQL observado

Captura de Hibernate na suíte HTTP com PostgreSQL 17.12 nativo. A formatação foi ajustada para leitura.

```sql
-- Leitura inicial para um técnico
select t.id, t.assignee_id, t.category_id, t.created_at, t.description, t.priority,
       t.requester_id, t.status, t.title, t.updated_at, t.version
from tickets t
where t.id = ? and (t.assignee_id = ? or t.assignee_id is null and t.status = ?)
fetch first ? rows only;

update tickets set status = ?, updated_at = ?, version = ?
where id = ? and version = ?;

insert into ticket_events (actor_id, assignee_id, created_at, from_status, kind, ticket_id, to_status)
values (?, ?, ?, ?, ?, ?, ?);

-- Histórico de um solicitante, primeira página cheia de dois itens
select 1 from tickets t where t.id = ? and t.requester_id = ? fetch first ? rows only;

select e.id, e.actor_id, e.assignee_id, e.created_at, e.from_status, e.kind, e.ticket_id, e.to_status
from ticket_events e where e.ticket_id = ? order by e.id fetch first ? rows only;

select count(*) from ticket_events e where e.ticket_id = ?;

select u.id, u.display_name from users u where u.id in (?, ?);
```

As quatro consultas observadas na página cheia cobrem visibilidade, eventos, contagem e resumos. A busca de contas não cresce com o número de eventos da página. No UPDATE, as colunas de responsável e solicitante ficam fora do SET. O DTO omite e-mail, hash e versão.

O `EXPLAIN (COSTS OFF)` da consulta de histórico do chamado fictício do JAR escolheu `Bitmap Index Scan` no índice `ticket_events_ticket_order_idx`, seguido de `Bitmap Heap Scan`, `Sort Key: id` e `Limit`. Esse foi o plano da base descartável. A distribuição dos dados pode alterar a escolha do otimizador.

## Resultados da suíte

`mvnw.cmd -B clean verify '-Dservicedesk.e6.printSql=true'` passou com Java 21 e PostgreSQL 17.12 nativo no Windows. Foram **73 testes**, sendo 14 unitários e 59 de integração. A contagem inclui os 58 testes das etapas anteriores, sem alterações.

| Verificação | Resultado observado |
| --- | --- |
| Resolução concorrente, duas execuções independentes | Ambos leram `IN_PROGRESS`/v1. Cada disputa teve 200 e 409. O banco confirmou `RESOLVED`/v2 e um único evento de resolução. |
| Encerramento concorrente, duas execuções independentes | Ambos leram `RESOLVED`/v2. Cada disputa teve 200 e 409. O banco confirmou `CLOSED`/v3 e um único evento de encerramento. |
| Falha do evento de resolução | HTTP 500. O gatilho viu a mudança dentro da transação. Em uma nova transação, a linha original estava `IN_PROGRESS`/v1 com os dois eventos anteriores. |
| Falha do evento de encerramento | HTTP 500. O gatilho viu a mudança dentro da transação. Em uma nova transação, a linha original estava `RESOLVED`/v2 com os três eventos anteriores. |
| Paginação e privacidade | Verificados o total por chamado, a página vazia, o limite do offset, o isolamento entre chamados e perfis, e a ordenação por ID com timestamps iguais e fora da ordem. |

Os conflitos observados aconteceram no flush explícito. O handler da E5 percorre a cadeia de causas após a saída do proxy transacional e reconhece as exceções otimistas mesmo quando encapsuladas. Uma falha otimista especificamente no commit ficou sem reprodução direta. Os testes validam correção concorrente em PostgreSQL local. Compose passou na validação de configuração. Execução de containers e Testcontainers depende de um daemon Docker.

## Demonstração no JAR

O JAR executou em loopback. O [roteiro PowerShell](scripts/demo-e6.ps1) observou cadastro e abertura com HTTP 201, três logins com 204 e HTTP 200 em categorias, atribuição, resolução e encerramento. O titular leu `RESOLVED` antes de fechar. A repetição do encerramento devolveu 409 `TICKET_STATE_CONFLICT`. O admin leu `CLOSED`. Titular e admin consultaram o mesmo histórico com 200, `page=0`, `size=20`, `totalItems=4` e `totalPages=1`.

Para o chamado fictício `23b79202-f26a-4aec-bf9c-2d47503347c3`, a resposta de `GET /api/v1/tickets/23b79202-f26a-4aec-bf9c-2d47503347c3/history` apresentou a sequência abaixo. Uma conexão JDBC independente confirmou os IDs, os atores, a ausência de responsável nos eventos de transição e o chamado `CLOSED` na versão 3.

| ID | Evento | De → para | Ator | Técnico designado |
| ---: | --- | --- | --- | --- |
| 59 | `CREATED` | — → `OPEN` | Solicitante fictício E6 | — |
| 60 | `ASSIGNED` | `OPEN` → `IN_PROGRESS` | TECHNICIAN fictício | TECHNICIAN fictício |
| 61 | `STATUS_CHANGED` | `IN_PROGRESS` → `RESOLVED` | TECHNICIAN fictício | — |
| 62 | `STATUS_CHANGED` | `RESOLVED` → `CLOSED` | Solicitante fictício E6 | — |

Este foi o último item da resposta HTTP 200, com formatação ajustada.

```json
{
  "id": 62,
  "kind": "STATUS_CHANGED",
  "createdAt": "2026-12-14T00:23:02.623892Z",
  "actor": {"id": "7e9a59fd-7c72-486b-8dd6-80b478a5e127", "displayName": "Solicitante fictício E6"},
  "fromStatus": "RESOLVED",
  "toStatus": "CLOSED",
  "assignee": null
}
```

## Perguntas de entrevista

1. Como uma operação de domínio protege o estado quando há vários clientes da mesma API?
2. Por que o solicitante titular pode ver o chamado em atendimento e ainda assim receber 403 ao tentar resolver?
3. Que parte do SQL impede que duas resoluções gravem duas alterações confirmadas?
4. Por que a exceção que rejeita o evento também reverte estado, versão e timestamp?
5. Como a consulta dá acesso ao histórico apenas a quem pode ver o chamado? Quantas leituras a página cheia exige?
6. O que o ID do evento garante na paginação? Que garantias exigiriam mecanismos adicionais de auditoria?
