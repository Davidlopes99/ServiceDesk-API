# Consultas e evidências da E4

## Estratégia

O controller usa `@AuthenticationPrincipal` e valida os seis parâmetros do contrato. O serviço reutiliza a Specification de visibilidade do detalhe e acrescenta os filtros opcionais com AND. Dentro da regra do técnico, a atribuição ao técnico e a fila aberta se combinam com OR. A composição mantém a autorização no mesmo lugar para todos os caminhos de leitura. Criteria API pura exigiria repetir a montagem de paginação, projeção e contagem. JPQL estático caberia em uma única consulta, mas exigiria condições opcionais e a manutenção de um COUNT equivalente. Separar consultas por papel multiplicaria esses pontos de manutenção. [Spring Data JPA Specifications](https://docs.spring.io/spring-data/jpa/reference/jpa/specifications.html)

A pesquisa escapa `!` primeiro, depois `%` e `_`, e acrescenta os dois curingas externos de correspondência parcial. O Hibernate envia o padrão como valor de parâmetro. A collation `pg_c_utf8` do PostgreSQL 17 permite comparar caixa em Unicode mesmo quando o cluster usa locale C. O teste colocou títulos acentuados em caixa diferente e caracteres de LIKE em títulos que seriam confundidos se a entrada fosse tratada como padrão. [PostgreSQL 17 · comparação de padrões](https://www.postgresql.org/docs/17/functions-matching.html) · [Collations](https://www.postgresql.org/docs/17/collation.html)

O banco escolhe quais linhas e totais pertencem ao usuário antes da paginação. Filtrar em memória exigiria transferir registros extras e, se feito depois da paginação, produziria páginas incompletas e poderia vazar totais de outros usuários. A aplicação agrega apenas resumos dos IDs presentes na página. `REPEATABLE_READ` dá uma visão consistente à página, à contagem e aos resumos durante uma requisição. Inserções ou remoções entre requisições podem causar saltos ou repetição em páginas por offset.

## SQL capturado

Captura de `TicketListIT` no PostgreSQL 17.12, com um solicitante, prioridade e título parcial. Formatação ajustada para leitura. `8` e `1` referem-se a `created_at` e `id` na lista de colunas.

```sql
select t1_0.id, t1_0.title, t1_0.priority, t1_0.status, t1_0.category_id,
       t1_0.requester_id, t1_0.assignee_id, t1_0.created_at, t1_0.updated_at
from tickets t1_0
where t1_0.requester_id = ? and t1_0.priority = ?
  and (t1_0.title collate pg_c_utf8) ilike ? escape '!'
order by 8 desc, 1 desc offset ? rows fetch first ? rows only;

select count(t1_0.id) from tickets t1_0
where t1_0.requester_id = ? and t1_0.priority = ?
  and (t1_0.title collate pg_c_utf8) ilike ? escape '!';

select c1_0.id, c1_0.slug, c1_0.name from categories c1_0 where c1_0.id in (?);
select u1_0.id, u1_0.display_name from users u1_0 where u1_0.id in (?, ?);
```

O teste mediu quatro consultas tanto com 1 quanto com 20 itens, em casos em que era preciso fazer a contagem. Spring Data pode inferir o total em certas páginas parciais. Páginas vazias dispensam os dois SELECTs de resumos. Os campos selecionados e a resposta foram checados para excluir descrição, e-mail e hash.

## EXPLAIN (ANALYZE, BUFFERS)

[Script reproduzível](sql/e4-explain.sql) executado com JDBC no PostgreSQL 17.12 nativo, em loopback no Windows, com UTF‑8, locale C e estatísticas atualizadas por `ANALYZE`. A massa continha 40.000 chamados, 200 solicitantes, 20 técnicos e as três categorias da V1. Havia 4.000 chamados na fila e 12.000 em cada um dos outros três estados. O script executa consultas parametrizadas com o mesmo recorte da aplicação e desfaz as inserções com `ROLLBACK`.

| Consulta | Plano observado | Blocos compartilhados em cache | Tempo de execução local |
| --- | --- | ---: | ---: |
| Solicitante, 20 itens | `Index Scan` em `tickets_requester_created_idx` | 23 | 0,024 ms |
| Contagem do solicitante | `Bitmap Heap Scan` com o índice do solicitante, 200 linhas | 205 | 0,118 ms |
| Atribuídos, ramo isolado | `Index Scan` em `tickets_assignee_created_idx` | 7 | 0,022 ms |
| Fila, ramo isolado | `Index Scan` em `tickets_queue_created_idx` | 9 | 0,027 ms |
| Técnico, visibilidade completa | `Index Scan` em `tickets_created_idx` com filtro OR | 9 | 0,050 ms |
| Admin, sem filtros | `Index Scan` em `tickets_created_idx` | 6 | 0,018 ms |
| Solicitante, estado + categoria + prioridade + texto | Bitmap no índice do solicitante, filtros adicionais e ordenação de uma linha | 205 | 0,252 ms |
| Admin, título contém `login` | `Index Scan` em `tickets_created_idx` e filtro de título, até 20 linhas | 17 | 0,117 ms |
| Admin, contagem da busca | `Seq Scan`, 3.076 correspondências em 40.000 linhas | 1.055 | 13,839 ms |

Os tempos são de uma execução local com cache aquecido após carga e `ANALYZE`. Os valores de buffers correspondem ao nó de execução superior e excluem o planejamento. Distribuição, seletividade, cache, posição da página, planos genéricos e concorrência podem mudar as escolhas do otimizador. O estudo mede o PostgreSQL e deixa latência HTTP e throughput fora da medição. A contagem administrativa da busca foi o ponto mais caro observado. Os índices da V2 atendem os recortes medidos. Se a busca se tornar um gargalo em dados reais, o próximo experimento seria avaliar `pg_trgm` em uma migration futura, ponderando seletividade, custo de escrita e tamanho do índice. [PostgreSQL 17 · EXPLAIN](https://www.postgresql.org/docs/17/using-explain.html)

## Demonstração no JAR

O [roteiro PowerShell](scripts/demo-e4.ps1) foi executado com o JAR em loopback usando PostgreSQL 17.12. Health devolveu 200 e `UP`. As quatro sessões fizeram login com 204. A pesquisa pelos chamados fictícios retornou 200 com total 3 para o solicitante A, 1 para B, 4 para a fila do técnico e 4 para o administrador. A página 0 de A trouxe 2 itens e a página 1 trouxe 1. O filtro `priority=HIGH` devolveu 2 para A.

Resposta HTTP 200 observada em `GET /api/v1/tickets?q=E4-b083b3d7e6&size=2&page=1`. Os UUIDs e o título pertencem à execução fictícia.

```json
{
  "items": [{
    "id": "fccd3265-725c-4182-987d-d4d656389328",
    "title": "Falha de login E4-b083b3d7e6",
    "priority": "HIGH",
    "status": "OPEN",
    "category": {"id": "3f5a152d-60e1-4fb1-8ef9-3f206ab1082b", "slug": "acesso", "name": "Acesso"},
    "requester": {"id": "34cbd0a4-cb8b-4821-a675-b6b718383b77", "displayName": "Solicitante A"},
    "assignee": null,
    "createdAt": "2026-12-13T23:20:32.972533Z",
    "updatedAt": "2026-12-13T23:20:32.972533Z"
  }],
  "page": 1,
  "size": 2,
  "totalItems": 3,
  "totalPages": 2
}
```
