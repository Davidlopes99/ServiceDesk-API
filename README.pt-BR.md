# ServiceDesk API

[English](README.md) · [Demonstração ao vivo](https://servicedesk-api-servicedesk-demo.up.railway.app/) · [OpenAPI](docs/openapi.json) · [Vídeo demonstrativo](docs/media/ServiceDesk-public-demo.webm)

Aplicação full-stack de atendimento que acompanha solicitações da abertura ao encerramento, com controle de acesso por papel, persistência relacional e histórico auditável. Demonstra engenharia backend Java por meio de um fluxo completo e testes de integração reproduzíveis.

> **Experimente:** inicie um espaço de trabalho isolado e alterne entre solicitante, técnico e administrador sem cadastro. A hospedagem gratuita entra em repouso quando ociosa. A primeira visita pode levar 30–40 segundos e eventualmente exige recarregar a página. [Veja o vídeo](docs/media/ServiceDesk-public-demo.webm).

![Captura real da demonstração pública com chamados fictícios](docs/media/dashboard.png)

## Funcionalidades

| Perfil | Ações |
| --- | --- |
| Solicitante | Abrir, pesquisar e acompanhar os próprios chamados, comentar e encerrar chamados resolvidos. |
| Técnico | Consultar a fila disponível, assumir chamados, comentar no atendimento e resolver. |
| Administrador | Visualizar a fila do espaço, pesquisar técnicos pelo nome, atribuir e coordenar o atendimento. |

A API oferece paginação, filtros combinados, categorias e histórico de eventos. Cada visitante recebe um ambiente temporário com dados fictícios. [Tela administrativa real](docs/media/admin-assignment.png) · [Chamado encerrado](docs/media/closed-ticket.png) · [Mobile, tema escuro e inglês](docs/media/mobile-dark-en.png).

## Arquitetura

**Tecnologias:** Java 21, Spring Boot 4.2, Spring Security, JPA/Hibernate, PostgreSQL, Flyway, React 19, TypeScript, Docker Compose, Maven, OpenAPI, JUnit, Testcontainers, Vitest e Playwright.

```mermaid
flowchart LR
    UI[React SPA] -->|HTTPS mesma origem| API[Spring MVC REST API]
    API --> SEC[Spring Security sessão e CSRF]
    SEC --> SVC[Serviços de identidade, categorias e chamados]
    SVC --> JPA[Repositórios JPA e transações]
    JPA --> PG[(PostgreSQL)]
    Flyway --> PG
    API --> W[Filtro e contexto do workspace]
    W --> JPA
```

```mermaid
stateDiagram-v2
    [*] --> OPEN: Abertura
    OPEN --> IN_PROGRESS: Atribuição
    IN_PROGRESS --> RESOLVED: Resolução
    RESOLVED --> CLOSED: Encerramento
```

```mermaid
erDiagram
    USERS ||--o{ TICKETS : solicita
    USERS |o--o{ TICKETS : atende
    CATEGORIES ||--o{ TICKETS : classifica
    TICKETS ||--o{ COMMENTS : recebe
    TICKETS ||--o{ TICKET_EVENTS : registra
    USERS ||--o{ COMMENTS : escreve
    USERS ||--o{ TICKET_EVENTS : executa
```

- **Segurança:** sessões com cookies `HttpOnly`, `SameSite=Lax` e `Secure` no perfil HTTPS, CSRF, BCrypt e autorização por recurso. A demonstração desabilita cadastro e login convencionais.
- **Concorrência:** o locking otimista com `@Version` impede dois técnicos de assumirem o mesmo chamado. Alteração e evento são confirmados na mesma transação, com HTTP 409 em conflitos de versão. No modo de workspaces, `ReentrantReadWriteLock` por espaço libera leituras `GET`/`HEAD` paralelas e mantém exclusividade em escritas, `GET /api/v1/auth/csrf`, reset, limpeza e recuperação de lease.
- **Isolamento:** o servidor determina o workspace pela sessão, cria um schema PostgreSQL dedicado via Flyway e usa multitenancy Hibernate. A expiração libera os recursos e o acesso entre espaços diferentes retorna 404.
- **Consulta de resumo:** `GET /api/v1/tickets/summary` agrega as contagens por status no escopo do perfil em uma única consulta SQL `GROUP BY` via JPA Criteria API, reduzindo o carregamento da Visão geral no React de quatro requisições para uma.

[Arquitetura detalhada](docs/Arquitetura-ServiceDesk.md) · [Modelo e restrições](docs/Modelo-Relacional.md) · [Concorrência e rollback](docs/Concorrencia-E5.md) · [Workspaces](docs/M3A.md) · [Índice de evidências técnicas](docs/Evidencias-Tecnicas.md).

## Executar localmente

Pré-requisito: Docker e Docker Compose com daemon ativo. Na raiz do repositório:

```powershell
Copy-Item .env.example .env
# Preencha SERVICEDESK_DB_PASSWORD no .env com uma senha local nova.
docker compose config --quiet
docker compose up --build --wait
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
```

No Linux, use `cp .env.example .env` e `curl -fsS http://127.0.0.1:8080/actuator/health`. Acesse a [interface](http://127.0.0.1:8080/) ou [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html). Cadastre um solicitante local e use o [guia de provisionamento](docs/Guia-Execucao-Local.md#provisionamento-local-de-técnicos-e-administradores) para criar técnicos e administradores. `docker compose down` encerra os containers e preserva o volume.

[Guia de execução e alternativa PostgreSQL nativo](docs/Guia-Execucao-Local.md) · [Exemplos de API](docs/Execucao-E8.md) · [JSON OpenAPI](docs/openapi.json).

## Testes

A release **v0.1.1** aprovou **153 testes automatizados** na CI Linux (28 unitários Java incluindo Mockito e provas de concorrência com `ReentrantReadWriteLock`, 84 de integração Java com PostgreSQL 17.12 via Testcontainers, 14 Vitest e 27 Playwright em Chromium, Firefox e WebKit), com zero falhas, erros ou skips. No benchmark Linux restrito a `1 CPU / 500 MB` (`#52428470757`), o pico de memória do contêiner ficou em `255,0 MiB` sem OOM, máximo de `5` conexões e 20 espaços simultâneos (`21º` recusado com `429`). Na demonstração pública (Railway Free + Neon Free), foram validados o cold start natural após 17h em repouso (`20,53 s`, `HTTP 200` sem 502), redução de `4 → 1` requisição na Visão geral (mediana `1.404 ms → 1.236,8 ms`), P95 de detalhe (`2.144,1 ms → 1.608,6 ms`), Lighthouse `100 / 100 / 96 / 100` (mobile e desktop), fluxo nos três perfis, rotação de sessão/CSRF e isolamento cruzado `404` entre dois visitantes. [CI da main v0.1.1](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/52428470757) · [Release v0.1.1](https://github.com/Davidlopes99/ServiceDesk-API/releases/tag/v0.1.1) · [Medições e limitações de hospedagem](docs/M3B.md).

Com Java 21 e Docker, execute `./mvnw -B clean verify` (`.\mvnw.cmd` no Windows). Para o frontend, entre em `frontend/` e execute `npm ci`, `npm run typecheck`, `npm test` e `npm run build`. [Workflow completo](.github/workflows/ci.yml).

## Limitações e créditos

A demonstração é de instância única, com dados fictícios e temporários, sujeita às cotas do Railway Free e Neon Free. O benchmark de 20 espaços simultâneos foi executado em CI Linux com recursos limitados; na hospedagem real foram validados dois visitantes simultâneos isolados dentro da cota de admissão por IP. O primeiro acesso pode ocasionalmente retornar 502 durante o cold start. [Revisão de publicação M4](docs/M4.md) · [Changelog](CHANGELOG.md).

Projeto pessoal desenvolvido por David Lopes (bacharel em Ciência da Computação pela UFF) com apoio de IA (Codex), abrangendo arquitetura, regras de negócio, fluxos por perfis, segurança, concorrência, validação automatizada e decisões de hospedagem, com transparência registrada no [diário de desenvolvimento](docs/Diario-de-Desenvolvimento.md). Os metadados de commit foram preservados sem inferir autoria manual exclusivamente pelos metadados Git. [Exercícios técnicos](docs/Guia-de-Aprendizagem.md). Licença [MIT](LICENSE). [Avisos de terceiros](docs/THIRD-PARTY-NOTICES.md).
