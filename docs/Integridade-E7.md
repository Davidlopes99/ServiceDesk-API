# Comentários e integridade do agregado

## Modelo e autorização

O diagrama representa a fronteira transacional do chamado no MVP.

```mermaid
flowchart LR
    A["Conta da sessão"] --> B["Política de acesso"]
    B --> T
    subgraph agregado["Agregado do chamado"]
        T["Ticket · raiz · estado e versão"] --> C["Comment · autor, texto e data"]
        T --> E["TicketEvent · tipo, ator e data"]
        E -->|"FK composta · ticket_id e comment_id"| C
    end
```

Um agregado é o conjunto de dados que precisam manter suas invariantes juntos durante um comando. O chamado é a raiz porque seu estado e sua versão decidem se uma escrita relacionada pode confirmar. O comentário é armazenado em outra tabela, mas confirmar um comentário em paralelo ao encerramento exige uma decisão comum sobre a versão do chamado.

| Perfil | Leitura | Escrita |
| --- | --- | --- |
| Solicitante titular | Sim | Sim até `RESOLVED` |
| Técnico responsável | Sim | Sim em `IN_PROGRESS` ou `RESOLVED` |
| Técnico sem atribuição | Somente enquanto o chamado está na fila aberta | — |
| Administrador | Sim | Sim até `RESOLVED` |
| Outro solicitante | — | — |

A FK simples do comentário para o chamado garante que esse chamado existe. No evento, uma FK apenas para `comments.id` permitiria associar o comentário de um chamado ao evento de outro. A V3 exige o par `(ticket_id, comment_id)` em `comments(ticket_id, id)` e usa uma restrição única em `comment_id` para impedir dupla referência. O check de formato termina em `IS TRUE`, pois um CHECK comum do PostgreSQL aceita resultado desconhecido causado por nulos. O serviço garante que cada comentário criado pela API tem um evento na mesma transação. Uma inserção SQL direta na tabela de comentários contorna esse fluxo da aplicação. [Modelo relacional](Modelo-Relacional.md) · [PostgreSQL 17 · Restrições](https://www.postgresql.org/docs/17/ddl-constraints.html)

## Controle de versão

A atribuição e as transições alteram campos do chamado e o Hibernate usa `@Version` no UPDATE. Criar uma entidade relacionada por si só não altera a versão da raiz. O serviço pede `OPTIMISTIC_FORCE_INCREMENT` no chamado gerenciado. No Hibernate executado nesta etapa, o UPDATE da versão ocorreu durante a preparação do commit, após as inserções do comentário e do evento. O teste registrou a passagem pelo `beforeCompletion` do Spring antes de o Hibernate preparar esse UPDATE. O encerramento usa o UPDATE versionado no flush, e ambos disputam a mesma linha e versão. Se o comentário perde no commit, o serviço já saiu do corpo transacional, mas a exceção ainda chega ao tratamento HTTP como 409 e provoca a reversão das duas inserções. [Hibernate ORM · Modos de locking](https://docs.hibernate.org/orm/7.4/userguide/html_single/#locking)

## SQL observado

O SQL abaixo foi capturado na suíte PostgreSQL 17.12 e formatado para leitura. Os valores permanecem como parâmetros.

```sql
insert into comments (author_id, body, created_at, ticket_id, id)
values (?, ?, ?, ?, ?);

insert into ticket_events (actor_id, assignee_id, comment_id, created_at, from_status,
                           kind, ticket_id, to_status)
values (?, ?, ?, ?, ?, ?, ?, ?);

-- Incremento forçado do comentário, durante a confirmação.
update tickets set version = ? where id = ? and version = ?;

-- Atualização do chamado pelo encerramento, no flush.
update tickets set status = ?, updated_at = ?, version = ?
where id = ? and version = ?;
```

A página cheia de comentários executou quatro consultas. Uma verificou a visibilidade com o predicado do chamado e do solicitante. A segunda selecionou apenas comentários desse chamado com `where ticket_id = ? order by created_at, id`. A terceira contou apenas os comentários desse chamado. A quarta selecionou IDs e nomes de exibição de todos os autores da página em um único `IN`. A listagem usa a mesma estratégia de snapshot do histórico.

O `EXPLAIN (COSTS OFF)` da consulta de comentários do JAR escolheu `Index Scan using comments_ticket_created_idx` sob um `Limit`. É o plano observado para a base fictícia usada na demonstração.

## T09 · Integridade e migração

A aplicação iniciou em um PostgreSQL vazio e aplicou V1, V2 e V3. Em um esquema separado, a suíte aplicou V1 e V2, inseriu usuários, chamados e eventos de criação, atribuição e resolução, e executou apenas V3 no upgrade. Os registros anteriores permaneceram iguais e uma nova chamada ao Flyway executou zero migrations.

| Tentativa testada no PostgreSQL | SQLSTATE |
| --- | --- |
| Chamado ou autor inexistente no comentário | `23503` |
| Evento com comentário inexistente ou de outro chamado | `23503` |
| Duas referências ao mesmo comentário | `23505` |
| Evento sem referência obrigatória, com estado ou técnico incompatível, ou formato antigo com nulo indevido | `23514` |
| Texto em branco, nulo ou acima de 2.000 caracteres | `23514`, `23502`, `22001`, respectivamente |

## T12 · Resultados das disputas e rollback

Cada execução abriu um chamado independente e duas sessões HTTP em transações separadas. Ambas observaram `RESOLVED` na versão 2 antes de o teste liberar o UPDATE vencedor. A espera foi coordenada antes da execução de cada UPDATE, com timeouts e sem polling por intervalo para ordenar as escritas.

| Ordem controlada | Repetições | HTTP observado | Estado confirmado |
| --- | ---: | --- | --- |
| Encerramento vence | 2 | Encerramento 200, comentário 409 `TICKET_VERSION_CONFLICT` durante commit | `CLOSED`/v3, nenhum comentário, nenhum `COMMENT_ADDED`, um evento de encerramento. Nova tentativa de comentário retornou `TICKET_STATE_CONFLICT`. |
| Comentário vence | 2 | Comentário 201, encerramento 409 `TICKET_VERSION_CONFLICT` durante flush | `RESOLVED`/v3, um comentário e um `COMMENT_ADDED`, sem evento de encerramento. Após reler o chamado, o titular encerrou com 200 e versão 4. |

Outro teste rejeitou o evento com um gatilho temporário que verificou a presença do comentário dentro da transação. A sequência usada como testemunha mostrou que o INSERT do comentário chegou ao banco antes do erro. A API devolveu 500. Em uma nova transação, o chamado continuou `OPEN`/v0, com os mesmos campos, sem comentário e com apenas `CREATED`. O gatilho, a função e a sequência foram removidos. [PostgreSQL 17 · Funções de sequência](https://www.postgresql.org/docs/17/functions-sequence.html)

Dois testes pausaram a leitura de comentários e histórico após a autorização pela fila. Outra sessão assumiu o chamado e escreveu um comentário antes de liberar a consulta. Em ambos, a consulta em andamento devolveu somente o conteúdo visível no snapshot anterior. A próxima consulta do técnico sem atribuição retornou 404. Isso protege os registros posteriores à perda de acesso sem misturar snapshots na mesma resposta. [PostgreSQL 17 · Repeatable Read](https://www.postgresql.org/docs/17/transaction-iso.html#XACT-REPEATABLE-READ)

## Suíte completa

`mvnw.cmd -B clean verify '-Dservicedesk.e7.printSql=true'` aprovou 86 testes no Windows com Java 21 e PostgreSQL 17.12 nativo, com 17 unitários e 69 de integração. A regressão incluiu os 73 testes anteriores. `InfrastructureIT` passou a esperar a V3 na inicialização completa e `TicketSchemaIT` fixou o target na V2 para continuar testando a atualização histórica V1 → V2. O novo teste de migração passou a cobrir V2 → V3 com dados reais de fixture.

## Demonstração no JAR

O [roteiro PowerShell](scripts/demo-e7.ps1) executou o ciclo completo em loopback com contas fictícias. A API devolveu 201 nos cadastros, na abertura e nos três comentários, 204 nos logins e 200 na atribuição, resolução, encerramento e consultas autorizadas. Uma nova escrita em `CLOSED` retornou 409 `TICKET_STATE_CONFLICT`. Outro solicitante e outro técnico receberam 404 ao consultar os comentários.

O `GET /api/v1/tickets/f14ad7bf-e812-4184-8e4d-956747d1afa0/history` devolveu 200 com `page=0`, `size=20`, `totalItems=7` e `totalPages=1`. A leitura JDBC em outra conexão confirmou `CLOSED`/v6, três comentários e os sete eventos, com autores e timestamps coerentes. A tabela resume a resposta real.

| ID | Tipo | Ator | Referência de comentário |
| ---: | --- | --- | --- |
| 101 | `CREATED` | Solicitante fictício E7 | — |
| 102 | `COMMENT_ADDED` | Solicitante fictício E7 | `f7acb5a4-c475-4185-890b-b272c70e636b` |
| 103 | `ASSIGNED` | TECHNICIAN fictício | — |
| 104 | `COMMENT_ADDED` | TECHNICIAN fictício | `0b25b1db-b0fb-4fb1-b2b5-8d1b16f3122f` |
| 105 | `STATUS_CHANGED` | TECHNICIAN fictício | — |
| 106 | `COMMENT_ADDED` | Solicitante fictício E7 | `2c5116d5-409b-4799-9ef0-8d656f2a8467` |
| 107 | `STATUS_CHANGED` | Solicitante fictício E7 | — |

O evento 106 foi retornado com a estrutura abaixo. O corpo permanece no endpoint de comentários.

```json
{
  "id": 106,
  "kind": "COMMENT_ADDED",
  "createdAt": "2026-12-14T00:34:31.656663Z",
  "actor": {"id": "ef8a01e1-37d0-4333-a82f-eb6373970687", "displayName": "Solicitante fictício E7"},
  "fromStatus": null,
  "toStatus": null,
  "assignee": null,
  "commentId": "2c5116d5-409b-4799-9ef0-8d656f2a8467"
}
```

## Limitações

As disputas medem correção com duas sessões em um PostgreSQL local. A cobertura do conflito no commit refere-se ao incremento forçado dos comentários. As transições do chamado continuam passando por flush explícito. Compose passou na validação estática de configuração. Containers e Testcontainers aguardam um daemon Docker.

## Perguntas de entrevista

1. Qual é a raiz do agregado e qual regra precisa ser protegida ao acrescentar um comentário?
2. Por que adicionar uma entidade filha por si só deixa a versão do chamado intacta?
3. Em que momento o SQL do incremento forçado foi observado e como o teste identificou a fase de commit?
4. Por que uma FK simples para o comentário não basta para proteger o histórico de outro chamado?
5. Se o encerramento vence depois dos dois INSERTs, onde o rollback é aplicado?
6. Qual é a garantia do snapshot para uma requisição que começou antes da mudança de visibilidade?
