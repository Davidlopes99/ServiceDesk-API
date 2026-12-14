# Modelo relacional do ServiceDesk API

```mermaid
erDiagram
    USERS ||--o{ TICKETS : "solicita"
    USERS |o--o{ TICKETS : "atende"
    CATEGORIES ||--o{ TICKETS : "classifica"
    TICKETS ||--o{ COMMENTS : "recebe"
    USERS ||--o{ COMMENTS : "escreve"
    TICKETS ||--o{ TICKET_EVENTS : "registra"
    USERS ||--o{ TICKET_EVENTS : "executa"
    USERS |o--o{ TICKET_EVENTS : "é designado"
    COMMENTS |o--o| TICKET_EVENTS : "referencia"
```

## Esquema aplicado até a V2

```mermaid
erDiagram
    USERS ||--o{ TICKETS : "solicita"
    USERS |o--o{ TICKETS : "é responsável"
    CATEGORIES ||--o{ TICKETS : "classifica"
    TICKETS ||--o{ TICKET_EVENTS : "registra"
    USERS ||--o{ TICKET_EVENTS : "executa"
    USERS |o--o{ TICKET_EVENTS : "é designado"
```

V2 implementa as FKs com `RESTRICT`, a compatibilidade entre responsabilidade e estado, os domínios de status e prioridade, limites mínimos de texto, ordem temporal e versão não negativa. O check original de evento exige `to_status` para os três tipos da V2. A V3 acrescenta a referência de comentário e amplia o check com um novo formato. A V2 não reinsere categorias.

## Tabelas e restrições do MVP

| Tabela | Campos e chaves | Restrições |
| --- | --- | --- |
| `users` | `id uuid` PK, `email_normalized varchar(254)`, `display_name varchar(80)`, `password_hash varchar(255)`, `role varchar(16)`, `created_at timestamptz` | Campos obrigatórios. E-mail normalizado único. Papel limitado a `REQUESTER`, `TECHNICIAN`, `ADMIN`. |
| `categories` | `id uuid` PK, `slug varchar(48)`, `name varchar(80)` | Nome e slug obrigatórios. Slug único. Dados iniciais com IDs estáveis. |
| `tickets` | `id uuid` PK, `requester_id` FK, `assignee_id` FK opcional, `category_id` FK, `title varchar(120)`, `description varchar(4000)`, `priority varchar(8)`, `status varchar(16)`, `version bigint`, `created_at` e `updated_at timestamptz` | Campos obrigatórios exceto responsável. Checks para enums. `OPEN` exige responsável ausente. Demais estados exigem responsável presente. Versão definida pelo Hibernate. |
| `comments` | `id uuid` PK, `ticket_id` FK, `author_id` FK, `body varchar(2000)`, `created_at timestamptz` | Campos obrigatórios e texto com pelo menos um caractere que não seja espaço. Chave única auxiliar `(ticket_id,id)` permite FK composta a partir do histórico, restringindo o comentário ao chamado certo. |
| `ticket_events` | `id bigint generated always as identity` PK, `ticket_id` FK, `actor_id` FK, `kind varchar(24)`, `from_status`, `to_status`, `assignee_id` FK opcional, `comment_id uuid` opcional, `created_at timestamptz` | Obrigatórios ticket, ator, tipo e data. Check de formato conforme tipo de evento. `comment_id` único quando presente e com FK composta `(ticket_id,comment_id)`. |

IDs UUID são criados pela aplicação. Não há exclusão de contas, categorias ou chamados no MVP. FKs usam `RESTRICT` para proteger referências e preservar a trilha. As categorias do cadastro de referência são semeadas por migration. O seed de demonstração é separado. Os checks de domínio no banco guardam invariantes de uma linha. A regra de que o responsável tem papel técnico depende de outra tabela e fica no serviço. Como papéis são imutáveis pelo MVP, a verificação se mantém válida após a atribuição.

**Formato dos eventos.** `CREATED` contém somente `to_status=OPEN`. `ASSIGNED` contém `OPEN → IN_PROGRESS` e responsável. `STATUS_CHANGED` contém `IN_PROGRESS → RESOLVED` ou `RESOLVED → CLOSED`. `COMMENT_ADDED` contém somente `comment_id` além dos campos comuns. A V3 usa `CHECK ((CASE ...) IS TRUE)` para exigir que o formato seja verdadeiro mesmo quando uma comparação produz `NULL`. O índice único de `comment_id` permite vários eventos antigos sem referência e impede referências duplicadas. A API grava comentário e evento juntos e só acrescenta eventos. [Restrições e testes T09](Integridade-E7.md)

## Índices e consultas

| Índice | Consulta prevista |
| --- | --- |
| `tickets(requester_id, created_at DESC, id DESC)` | Lista do solicitante. |
| `tickets(assignee_id, created_at DESC, id DESC)` | Chamados próprios do técnico. |
| `tickets(created_at DESC, id DESC) WHERE assignee_id IS NULL AND status='OPEN'` | Fila sem responsável. |
| `tickets(created_at DESC, id DESC)` | Lista administrativa sem filtro. |
| `comments(ticket_id, created_at, id)` | Comentários em ordem estável. |
| `ticket_events(ticket_id, id)` | Histórico em ordem crescente de inserção por chamado. Lacunas no ID são aceitáveis após rollback. |

Ordenar chamados por `created_at DESC, id DESC`. Categoria, prioridade e estado começam como filtros combináveis. Pesquisa contém texto literal no título, sem distinção de caixa, com escape para caracteres especiais de LIKE e consulta parametrizada. O MVP usa dados de demonstração pequenos e não pressupõe eficiência para volumes grandes. Avaliar `EXPLAIN (ANALYZE, BUFFERS)` com massa fictícia antes de acrescentar índice por categoria ou texto. Paginação por offset pode deslocar resultados quando novos registros chegam. Cursor fica para uma melhoria baseada em necessidade.

Na E4, a listagem reaproveita os índices da V2. O PostgreSQL pode escolher estratégias diferentes para a fila isolada e para a regra completa do técnico com OR. A busca `ILIKE '%termo%'` pode exigir leitura mais ampla para calcular a contagem. Os planos observados e a massa descartável estão em [Consultas da E4](Consultas-E4.md).

## Migrations e consistência

1. `V1__identity_and_categories.sql` cria contas, categorias e constraints e insere as três categorias iniciais com IDs estáveis. Elas ficam disponíveis ao concluir E1, sem criar contas de demonstração.
2. `V2__tickets_and_history.sql` cria chamados, histórico inicial e índices de listagem na E3. Essa migration referencia as categorias existentes.
3. `V3__comments.sql` cria comentários, índice e FK do evento com seu formato. Uma migration aplicada segue imutável. As evoluções ganham arquivos novos.

Flyway controla a evolução em PostgreSQL. Hibernate valida o esquema com `ddl-auto=validate`. Testar a partir de banco vazio. O PostgreSQL fica em `READ COMMITTED`. Chamado, comentário e evento são escritos na mesma transação JPA. `tickets.version` detecta mutações concorrentes. Uma falha desfaz todas as escritas desse comando, inclusive eventos que já haviam sido enviados ao banco antes do commit. [Isolamento no PostgreSQL](https://www.postgresql.org/docs/17/transaction-iso.html) · [Inicialização com Flyway](https://docs.spring.io/spring-boot/how-to/data-initialization.html) · [Concorrência na arquitetura](Arquitetura-ServiceDesk.md)

O perfil `demo-local` aplica as mesmas migrations ao esquema `servicedesk_demo` e gera dados fictícios pelos serviços de negócio. A E8 preserva V1, V2 e V3. [Execução isolada da demo](Execucao-E8.md#demo-local)
