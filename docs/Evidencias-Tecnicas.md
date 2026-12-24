# Índice de evidências técnicas

| Competência | Código | Teste ou execução | Explicação |
| --- | --- | --- | --- |
| Sessões, CSRF e papéis | [SecurityConfig](../src/main/java/br/com/davidlopes/servicedesk/config/SecurityConfig.java) | [AuthIT](../src/test/java/br/com/davidlopes/servicedesk/AuthIT.java) · [PublicDemoAuthIT](../src/test/java/br/com/davidlopes/servicedesk/PublicDemoAuthIT.java) | [Arquitetura](Arquitetura-ServiceDesk.md) |
| Isolamento e paginação | [TicketAccessPolicy](../src/main/java/br/com/davidlopes/servicedesk/ticket/TicketAccessPolicy.java) · [TicketService](../src/main/java/br/com/davidlopes/servicedesk/ticket/TicketService.java) | [TicketListIT](../src/test/java/br/com/davidlopes/servicedesk/TicketListIT.java) | [Consultas E4](Consultas-E4.md) |
| Atomicidade e rollback | [TicketService](../src/main/java/br/com/davidlopes/servicedesk/ticket/TicketService.java) | [TicketOpeningIT](../src/test/java/br/com/davidlopes/servicedesk/TicketOpeningIT.java) · [TicketTransitionIT](../src/test/java/br/com/davidlopes/servicedesk/TicketTransitionIT.java) | [Fluxo E6](Fluxo-E6.md) |
| Concorrência na atribuição | [Ticket](../src/main/java/br/com/davidlopes/servicedesk/ticket/Ticket.java) | [TicketAssignmentIT](../src/test/java/br/com/davidlopes/servicedesk/TicketAssignmentIT.java) | [Concorrência E5](Concorrencia-E5.md) |
| Concorrência nas transições | [TicketService](../src/main/java/br/com/davidlopes/servicedesk/ticket/TicketService.java) | [TicketTransitionIT](../src/test/java/br/com/davidlopes/servicedesk/TicketTransitionIT.java) | [Fluxo E6](Fluxo-E6.md) |
| Encerramento concorrente com comentário | [TicketService](../src/main/java/br/com/davidlopes/servicedesk/ticket/TicketService.java) | [TicketCommentIT](../src/test/java/br/com/davidlopes/servicedesk/TicketCommentIT.java) | [Integridade E7](Integridade-E7.md) |
| Integridade referencial | [Migration V3](../src/main/resources/db/migration/V3__comments.sql) | [CommentSchemaIT](../src/test/java/br/com/davidlopes/servicedesk/CommentSchemaIT.java) | [Modelo relacional](Modelo-Relacional.md) |
| Execução reproduzível | [Dockerfile](../Dockerfile) · [Workflow](../.github/workflows/ci.yml) | [OpenApiIT](../src/test/java/br/com/davidlopes/servicedesk/OpenApiIT.java) · [DemoSeedIT](../src/test/java/br/com/davidlopes/servicedesk/DemoSeedIT.java) · [smoke-e8.py](scripts/smoke-e8.py) | [Execução E8](Execucao-E8.md) |
| Cliente React e sessão de mesma origem | [Cliente HTTP](../frontend/src/api.ts) · [Sessão](../frontend/src/session.tsx) · [Rotas Spring](../src/main/java/br/com/davidlopes/servicedesk/config/FrontendConfig.java) | [Testes de sessão e conflitos](../frontend/src/api.test.ts) · [Smoke de navegador e axe](../frontend/e2e/smoke.spec.ts) | [Interface ServiceDesk](Frontend-Integration.md) |
| Fila e ações por papel | [Listagem](../frontend/src/tickets.tsx) · [Detalhe](../frontend/src/detail.tsx) | [Testes de interface](../frontend/src/ui.test.tsx) · [Smoke integrado com três perfis](../frontend/e2e/smoke.spec.ts) | [Contrato e limites](Contrato-API.md) |
| Concorrência, sessão e fila em navegador | [Cliente HTTP](../frontend/src/api.ts) · [Workflow](../.github/workflows/ci.yml) | [Playwright M1C](../frontend/e2e/m1c.spec.ts) · [Testes determinísticos de atribuição](../src/test/java/br/com/davidlopes/servicedesk/TicketAssignmentIT.java) · [Testes de comentários](../src/test/java/br/com/davidlopes/servicedesk/TicketCommentIT.java) | [Validação M1C](M1C.md) |

Os documentos por etapa preservam os resultados observados nas execuções originais. A [revisão E8](Revisao-E8.md) registra a nova regressão e suas limitações.

Os resultados posteriores do Docker, Testcontainers e do runner Linux ficam no [relatório de infraestrutura](Validacao-Infraestrutura.md).

- [M2 — seleção administrativa e proposta pública](M2.md): [testes de integração](../src/test/java/br/com/davidlopes/servicedesk/TechnicianDirectoryIT.java) e [seletor React](../frontend/src/technician-picker.tsx).
