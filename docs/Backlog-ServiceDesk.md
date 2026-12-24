# Backlog do ServiceDesk API

O [relatório de infraestrutura](Validacao-Infraestrutura.md) acompanha a validação posterior à E8 e os requisitos antes da interface.

- A M1C adiciona regressão em três motores de navegador e cruza as disputas da interface com o PostgreSQL. A M2 implementa a busca por técnicos e registra a proposta pública, que aguarda aprovação para implementação. [Validação M1C](M1C.md)

- **15/12/2026 · Infraestrutura verificada em Linux.** A CI privada aprovou Docker, Testcontainers e persistência após reiniciar e recriar containers. A interface de mesma origem é a próxima etapa proposta. [Execução aprovada](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49538890603)
- **15/12/2026 · M1A e M1B.** Design, interface bilíngue, integração na mesma origem e smoke real na branch privada `feature/servicedesk-frontend`. M1C deve ampliar a matriz de navegadores, cenários simultâneos e verificações de acessibilidade manual, além da avaliação de David. [Execução e decisões](Frontend-Integration.md)

Executar as etapas após aprovação. Cada linha deve terminar em teste reproduzível, explicação curta e commit revisável. Os arquivos são caminhos previstos.

**13/12/2026 · E1 implementada e verificada em PostgreSQL nativo.** Build limpo, nove verificações de integração, health e persistência após reinício confirmados. Compose passou em `config -q`; execução em containers e Testcontainers seguem pendentes por falta de daemon no Windows. E2 permanece no backlog. [Diário](Diario-de-Desenvolvimento.md)

**13/12/2026 · E2 implementada e verificada em PostgreSQL nativo.** Cadastro, papéis, sessão e CSRF validados. Os nove testes da E1 e os 14 da E2 passaram. Compose mantém a pendência de execução por falta de daemon. A E3, de categorias e abertura de chamados, segue aguardando início. [Diário](Diario-de-Desenvolvimento.md)

**13/12/2026 · E3 em andamento.** V2, categorias, detalhe, política de acesso e validações anteriores à criação verificados no PostgreSQL 17.12. As 32 verificações independentes passaram. `Ticket.open()` está reservado para David. A conclusão depende da implementação dele e de validar 201, evento `CREATED` e rollback ponta a ponta. E4 segue no backlog. [Exercício](Guia-de-Aprendizagem.md#participação-prática-e3)

**13/12/2026 · E3 concluída.** `Ticket.open()` validado com 2 testes unitários e 34 testes de integração da regressão E1–E3. O JAR confirmou 201, `Location`, `CREATED`, 200 para o titular e 404 para outro solicitante. O rollback foi confirmado com falha real na gravação do evento. Docker e Testcontainers continuam pendentes. E4 permanece no backlog. [Resultados](Diario-de-Desenvolvimento.md)

**13/12/2026 · E4 concluída.** Escopo compartilhado com o detalhe, busca literal, filtros e paginação verificados com 44 testes no PostgreSQL 17.12 e execução do JAR com os três papéis. E5, atribuição de chamados, é a próxima tarefa prevista. [Evidências](Consultas-E4.md)

**13/12/2026 · E5 concluída.** Atribuição, corrida com `@Version`, mudança de visibilidade e rollback validados com 58 testes no PostgreSQL 17.12. E6, resolução, fechamento e histórico, aguarda aprovação. [Evidências](Concorrencia-E5.md)

**13/12/2026 · E6 concluída.** Resolução, encerramento, histórico paginado, disputas e rollbacks verificados em 73 testes com PostgreSQL 17.12. O JAR percorreu o fluxo até `CLOSED`. E7, comentários, aguarda aprovação. [Evidências](Fluxo-E6.md)

**13/12/2026 · E7 concluída.** Comentários, integridade referencial, concorrência com encerramento e rollback validados em 86 testes com PostgreSQL 17.12. O JAR chegou a `CLOSED` com três comentários e sete eventos. E8 aguarda aprovação. [Evidências](Integridade-E7.md)

**E8 implementada.** OpenAPI, seed local, diagnóstico, README em dois idiomas e workflow de CI local preparados. Integrações, JAR e PostgreSQL usados na validação nativa. Execução Docker e CI Linux seguem pendentes. [Execução E8](Execucao-E8.md)

| ID | Classe | Entrega | Arquivos centrais | Aceite |
| --- | --- | --- | --- | --- |
| E1 | Essencial | Esqueleto Maven, PostgreSQL, health e Compose | `pom.xml`, `mvnw*`, `.mvn/`, `Dockerfile`, `compose.yaml`, `application.yml`, `V1__identity_and_categories.sql` | Java 21 compila. V1 cria identidade e categorias e insere as categorias padrão em banco vazio. Health 200. Imagens, volume e porta são isolados dos outros projetos. |
| E2 | Essencial | Identidade, papéis, cadastro, login, logout e CSRF | `identity/`, `config/SecurityConfig.java`, `shared/web/`, `AuthIT.java` | T03 passa com cookies, token atualizado e rejeição de elevação de papel. |
| E3 | Essencial | Categorias, criação e detalhe de chamado | `category/`, `ticket/Ticket.java`, `TicketService.java`, `TicketController.java`, `V2__tickets_and_history.sql` | T01 e T02 passam. Evento de criação e chamado são confirmados juntos. |
| E4 | Essencial | Política de acesso, fila, busca e paginação | `ticket/TicketAccessPolicy.java`, `TicketRepository.java`, DTOs | T04 e T10 passam nas consultas implementadas. A leitura de dados usa o filtro da conta antes da contagem. |
| E5 | Essencial | Atribuição com controle de versão | `ticket/Ticket.java`, `TicketService.java`, `shared/web/`, `TicketAssignmentIT.java` | T06 e T07 validados. Há um exercício para David reproduzir e explicar a condição de corrida. |
| E6 | Essencial | Resolução e fechamento, histórico paginado e rollback | `TicketService.java`, `TicketEventRepository.java`, `TicketController.java`, `TicketTransitionIT.java` | T05 para transições e T08 verificados. Exercício local de domínio disponível para David. |
| E7 | Essencial | Comentários e integridade do agregado | `ticket/Comment.java`, `V3__comments.sql`, controllers e repositórios, `TicketCommentIT.java` | T04, T05, T09 e T12 passam incluindo concorrência com fechamento. |
| E8 | Essencial | OpenAPI, dados fictícios, logs, CI e documentação de execução | `config/OpenApiConfig.java`, `demo/`, `README.md`, `.github/workflows/ci.yml` | Rodar T11 e T13. Ter README com arquitetura, roteiro dos três perfis, limites e instruções para repetir os testes. Exportar o contrato OpenAPI a partir da mesma aplicação, para leitura sem executar a demo. Revisar dados, segredos e licença antes da eventual publicação. |
| M1 | Melhoria | Interface simples na mesma origem e vídeo | `static/` ou módulo visual pequeno, documentação | Demonstra abrir, assumir, comentar, resolver e encerrar. Funciona com teclado e identifica dados de demonstração. |
| M2 | Melhoria | Busca administrativa de técnicos e proposta de demonstração | Diretório, seletor, testes e [M2](M2.md) | Busca paginada, projeção mínima e atribuição autorizada; proposta pública sujeita a aprovação. |
| M3 | Melhoria | Hospedagem gratuita separada | Configuração de deploy em repositório próprio | Verificar HTTPS, TLS do banco, limite de recursos, persistência, custo zero e ausência de impacto nos outros projetos. |
| F1 | Expansão futura | Categorias editáveis, alteração de prioridade, reatribuição, reabertura, cancelamento, SLA, notificações e anexos | A definir | Aprovar a necessidade e o modelo de segurança de cada recurso antes de alterar a máquina de estados. |
| F2 | Expansão futura | Organizações múltiplas, login federado e recuperação de senha | A definir | Exigir isolamento entre organizações e revisão de identidade antes de ampliar o escopo. |

## Marcos de revisão

1. **Aprovação desta etapa.** Escopo, papéis, estados, autenticação e concorrência aceitos.
2. **Primeira fatia executável.** E1–E3. David roda o banco e explica a abertura de ponta a ponta.
3. **Prova técnica central.** E4–E7. David implementa uma parte central, reproduz o 409, mostra o rollback e revisa commits e créditos.
4. **Preparação pública.** E8. Validar build com checkout limpo, Compose, OpenAPI, testes, dados e README. Qualquer publicação obedece à aprovação da etapa, ao histórico verdadeiro e à revisão do conteúdo.

Um commit representa uma mudança realizada e verificada. Registrar autor efetivo, revisão de David quando ocorrer e assistência por IA quando usada. Nenhuma tarefa futura é marcada como concluída no planejamento.

**18/12/2026 · M2 concluída.** 95 Java, 11 Vitest, 21 Playwright locais e teste complementar de paginação real com 22 técnicos. CI final aprovada com 24 Playwright, Testcontainers e Compose. Demonstração pública permanece aguardando decisão. [Resultados](M2.md)

**18/12/2026 · M3A concluída.** Espaços isolados, limites, três papéis, recuperação do lease e 138 testes aprovados na CI. Carga Linux de 1/5/10/20 visitantes dentro de 500 MB e 1 CPU; recomendação Railway Free + Neon Free. M3B aguarda aprovação e validação real da hospedagem. [M3A](M3A.md)

**22/12/2026 · M3B publicada.** [Demonstração HTTPS](https://servicedesk-api-servicedesk-demo.up.railway.app/) no Railway Free/Neon Free, commit de código `22347ce`; CI aprovada com 139 testes, fluxo público completo entre dois visitantes e três novas admissões com quarta 429. Repouso, cleanup e recuperação comprovados; créditos permanecem disponíveis. Pendências para fechamento integral: cold start pode apresentar 502 e exigir recarregamento, capacidade de 20 visitantes no provedor ainda não medida em redes independentes e vídeo de contingência para próxima apresentação. [Relatório M3B](M3B.md)

**M4 — candidata validada.** Auditoria histórica, READMEs de avaliação, vídeo e capturas da demonstração, changelog e proposta MIT preparados em branch separada. Duas CIs aprovadas com os 139 testes e Tomcat 11.0.30 efetivamente executado. Benchmark de startup 14–15 s no Linux e carga de 20 espaços; demonstração pública preservada, com cold start ainda sujeito a 502. PR #1 e release em rascunho. Aprovação explícita necessária para merge, licença definitiva, exposição dos metadados de autoria, mudança de visibilidade e release. [Revisão M4](M4.md).
