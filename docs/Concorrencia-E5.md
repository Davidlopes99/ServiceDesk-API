# Atribuição concorrente no ServiceDesk API

## Problema investigado

Dois técnicos podem ver o mesmo chamado aberto, validar a atribuição e tentar assumir quase ao mesmo tempo. Essa **condição de corrida** deixa o resultado dependente da ordem das escritas. Uma atualização que olhasse só o ID permitiria à segunda requisição sobrescrever a primeira. Isso seria uma **atualização perdida**. Se ambas gravassem eventos, o histórico mostraria duas atribuições para uma regra que permite só uma.

## Estratégia escolhida

O POST lê o chamado com a mesma política usada no detalhe e na listagem. O serviço valida o papel do ator, resolve o responsável e consulta seu papel na camada de identidade. A entidade muda de `OPEN` sem responsável para `IN_PROGRESS` com responsável, preservando os demais atributos. O Hibernate gerencia `@Version` e usa a versão lida no predicado do UPDATE. O evento usa o ator da sessão, o técnico confirmado e a data da transição.

| Abordagem | Efeito na disputa |
| --- | --- |
| Locking otimista com `@Version` | Os leitores podem observar a mesma versão. A atualização que encontra a versão alterada afeta zero linhas e o Hibernate sinaliza o conflito. O serviço mantém as regras na entidade. |
| Locking pessimista com `SELECT ... FOR UPDATE` | A primeira transação bloqueia a linha desde a leitura. A segunda aguarda e reavalia a decisão após a liberação. Exige atenção a espera, timeout e ordem das travas. |
| UPDATE condicional escrito à mão | Um `UPDATE` com ID, estado e versão no predicado pode fazer a disputa pela contagem de linhas. Nesse desenho a aplicação assume a manutenção do SQL, o incremento e a sincronização do contexto JPA. |

Em `READ COMMITTED`, cada instrução lê os dados confirmados no início daquela instrução. Se o UPDATE concorrente encontrar a linha sendo alterada, aguarda a outra transação e reavalia o `WHERE` depois da confirmação. A versão antiga deixa de corresponder. A comparação ocorre no PostgreSQL, que coordena conexões de processos distintos. Um `synchronized` protegeria somente threads que compartilham o mesmo monitor na mesma JVM. [PostgreSQL 17 · Read Committed](https://www.postgresql.org/docs/17/transaction-iso.html#XACT-READ-COMMITTED) · [Hibernate ORM · versões e locking](https://docs.hibernate.org/orm/7.4/userguide/html_single/#locking-optimistic)

**Flush** envia as mudanças pendentes ao banco dentro da transação. **Commit** confirma o conjunto para outras transações. Se o evento falhar depois do flush, o rollback descarta a alteração e o incremento da versão. A camada HTTP só recebe o retorno do serviço após o commit do proxy transacional, ou recebe a exceção após a transação falhar. Ela devolve 409 especificamente para conflitos de estado ou versão e 500 para falhas inesperadas. Uma nova requisição de um técnico que já perdeu a visibilidade recebe 404.

## Sequência da disputa

```mermaid
sequenceDiagram
    participant A as Sessão técnica A
    participant B as Sessão técnica B
    participant TA as Transação A
    participant TB as Transação B
    participant PG as PostgreSQL
    A->>TA: POST assignments com sessão e CSRF
    B->>TB: POST assignments com sessão e CSRF
    TA->>PG: SELECT visível
    TB->>PG: SELECT visível
    PG-->>TA: OPEN, versão 0
    PG-->>TB: OPEN, versão 0
    Note over TA,TB: A barreira exclusiva do teste libera ambas antes dos UPDATEs
    TA->>PG: UPDATE com WHERE id e versão 0
    TB->>PG: UPDATE com WHERE id e versão 0
    PG-->>TA: Uma linha alterada
    TA->>PG: INSERT ASSIGNED e COMMIT
    PG-->>TA: Commit confirmado
    TA-->>A: 200 com detalhe
    PG-->>TB: Zero linhas após reavaliar a versão
    TB->>PG: ROLLBACK
    TB-->>B: 409 TICKET_VERSION_CONFLICT
```

O diagrama mostra uma das ordens possíveis. O teste aceita qualquer vencedor.

## Teste determinístico

`TicketAssignmentIT` cria duas sessões HTTP, duas threads solicitantes e uma fixture confirmada para cada corrida. O `StatementInspector` de teste pausa cada trabalho antes de preparar o UPDATE, quando a leitura e as validações já foram feitas. Uma consulta JDBC pela conexão da transação registra estado, versão, isolamento e identificador da transação. A barreira só avança com as duas chegadas e tem timeout de 8 segundos. Os futuros têm timeout de 20 segundos e propagam as falhas ao teste. O método de teste deixa as transações da API confirmar independentemente e lê o resultado em uma nova transação. O pool do teste admite cinco conexões.

O teste de rollback usa um gatilho temporário que rejeita somente a inserção `ASSIGNED`. Uma sequência testemunha que o gatilho leu o chamado atualizado na própria transação antes de rejeitar o evento. Como `nextval` não é revertido, a leitura posterior distingue uma falha depois do UPDATE de uma requisição que jamais chegou à gravação. [PostgreSQL 17 · Funções de sequência](https://www.postgresql.org/docs/17/functions-sequence.html)

## SQL observado

Com PostgreSQL 17.12 nativo e Java 21 no Windows, o log da suíte capturou este SQL para a corrida dos técnicos. A formatação foi ajustada e os parâmetros permanecem representados por `?`.

```sql
select t1_0.id, t1_0.assignee_id, t1_0.category_id, t1_0.created_at,
       t1_0.description, t1_0.priority, t1_0.requester_id, t1_0.status,
       t1_0.title, t1_0.updated_at, t1_0.version
from tickets t1_0
where t1_0.id = ?
  and (t1_0.assignee_id = ? or t1_0.assignee_id is null and t1_0.status = ?)
fetch first ? rows only;

update tickets set assignee_id = ?, status = ?, updated_at = ?, version = ?
where id = ? and version = ?;

insert into ticket_events (actor_id, assignee_id, created_at, from_status, kind, ticket_id, to_status)
values (?, ?, ?, ?, ?, ?, ?);
```

Houve dois UPDATEs por disputa e um único INSERT de atribuição. Ambos os UPDATEs partiram de versão 0 e o estado confirmado ficou na versão 1. A falha de contagem de linhas encerra a transação perdedora no flush, antes da gravação de um evento por ela. O teste confirmou que uma nova tentativa do perdedor devolve 404 e que o Problem Details da tentativa concorrente não identifica o vencedor.

## Resultados

- `clean verify`: **9 testes unitários e 49 de integração**, com os 44 anteriores preservados.
- **Cinco disputas**, cada uma com fixture independente. Nas cinco, as transações registraram `READ COMMITTED`, `OPEN` e versão 0 antes de escrever. O par HTTP foi 200 e 409 `TICKET_VERSION_CONFLICT`. A leitura em nova transação confirmou `IN_PROGRESS`, versão 1, o responsável da requisição vencedora e um evento `ASSIGNED` com o ator, o técnico e o timestamp corretos.
- **Rollback real.** O gatilho viu `IN_PROGRESS`, responsável preenchido e versão 1 dentro da transação. A requisição respondeu 500. A leitura posterior viu `OPEN`, responsável nulo, versão 0, timestamp original e somente `CREATED`.
- **Visibilidade.** Após a atribuição, responsável, titular e admin continuaram vendo o chamado. Outro técnico recebeu 404 no detalhe e total 0 na listagem isolada. Repetir a operação em chamado ainda visível devolveu 409 `TICKET_STATE_CONFLICT`.

As cinco disputas são testes de correção funcional com concorrência controlada. A suíte não mede throughput, disponibilidade ou latência de produção. A falha otimista observada ocorreu no flush explícito. O tratamento MVC percorre causas encapsuladas que possam vir do commit, mas esta corrida não força uma falha otimista especificamente no commit. A validação de configuração do Compose passou. Containers e Testcontainers aguardam um daemon Docker.

## Demonstração no JAR

O JAR foi iniciado no loopback e respondeu 200 e `UP` no health. O [roteiro PowerShell](scripts/demo-e5.ps1) validou cadastro 201, quatro logins 204, abertura 201, presença na fila dos dois técnicos e atribuição 200 com `IN_PROGRESS`. Para o chamado fictício `855463b4-8d21-462b-90d6-32287e678df0`, o detalhe retornou 200 para o responsável, o solicitante e o admin. Para o outro técnico retornou 404 e a listagem filtrada retornou total 0. Uma conexão JDBC nova confirmou a versão 1, a presença de um `CREATED` e um `ASSIGNED` de `OPEN` a `IN_PROGRESS`, o técnico como ator e responsável e a igualdade do instante do evento com `updated_at`.

## Perguntas de entrevista

1. Por que comparar apenas o ID permite atualização perdida? Onde a versão entra no SQL?
2. Como ocorre a espera pelo lock de linha durante o UPDATE mesmo em uma estratégia otimista?
3. Como explicar 409 na operação concorrente e 404 em uma requisição nova do mesmo técnico?
4. O que o flush garante? O que aparece para outra conexão depois de um commit ou rollback?
5. Por que bloquear a thread Java localmente seria insuficiente com dois processos?
6. Como a barreira de teste demonstra que as duas requisições avançaram a partir do mesmo estado?
7. Se o INSERT de histórico provocar erro depois do UPDATE, como comprovar que a atribuição foi revertida?
