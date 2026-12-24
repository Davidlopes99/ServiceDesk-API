# ServiceDesk API

[Português](README.pt-BR.md) · [Live demo](https://servicedesk-api-servicedesk-demo.up.railway.app/) · [OpenAPI](docs/openapi.json) · [Demo video](docs/media/ServiceDesk-public-demo.webm)

A full-stack help desk application for managing support requests from opening to closure, with role-based access, relational persistence and an auditable ticket history. It demonstrates Java backend engineering through a complete workflow and reproducible integration tests.

> **Try the demo:** start an isolated workspace and switch between requester, technician and administrator without registration. The free hosting service sleeps when idle. The first visit may take 30–40 seconds and occasionally requires a reload. [Video walkthrough](docs/media/ServiceDesk-public-demo.webm).

![Actual public demo dashboard with fictional sample tickets](docs/media/dashboard.png)

## What it does

| Role | Capabilities |
| --- | --- |
| Requester | Open, search and follow owned tickets, comment and close resolved tickets. |
| Technician | View the available queue, claim tickets, comment on assigned work and resolve tickets. |
| Administrator | View the workspace queue, search technicians by name, assign tickets and manage the workflow. |

The API supports pagination, combined search filters, ticket history and categories. Each visitor receives a separate temporary workspace seeded with fictional data. [Actual administrator view](docs/media/admin-assignment.png) · [Completed ticket](docs/media/closed-ticket.png) · [Mobile, dark theme, English](docs/media/mobile-dark-en.png).

## Architecture

**Stack:** Java 21, Spring Boot 4.2, Spring Security, JPA/Hibernate, PostgreSQL, Flyway, React 19, TypeScript, Docker Compose, Maven, OpenAPI, JUnit, Testcontainers, Vitest and Playwright.

```mermaid
flowchart LR
    UI[React SPA] -->|HTTPS same origin| API[Spring MVC REST API]
    API --> SEC[Spring Security session + CSRF]
    SEC --> SVC[Identity, category and ticket services]
    SVC --> JPA[JPA repositories and transactions]
    JPA --> PG[(PostgreSQL)]
    Flyway --> PG
    API --> W[Workspace filter and tenant context]
    W --> JPA
```

```mermaid
stateDiagram-v2
    [*] --> OPEN: Created
    OPEN --> IN_PROGRESS: Assigned
    IN_PROGRESS --> RESOLVED: Resolved
    RESOLVED --> CLOSED: Closed
```

```mermaid
erDiagram
    USERS ||--o{ TICKETS : requester
    USERS |o--o{ TICKETS : assignee
    CATEGORIES ||--o{ TICKETS : category
    TICKETS ||--o{ COMMENTS : contains
    TICKETS ||--o{ TICKET_EVENTS : records
    USERS ||--o{ COMMENTS : author
    USERS ||--o{ TICKET_EVENTS : actor
```

- **Security:** session cookies (`HttpOnly`, `SameSite=Lax`, `Secure` in the HTTPS profile), CSRF validation, BCrypt and resource-scoped authorization. Public workspaces disable normal registration and login.
- **Concurrency:** `@Version` optimistic locking prevents two technicians from claiming one ticket. Ticket mutations and history events commit in the same transaction, with HTTP 409 for a version conflict.
- **Isolation:** the server derives the workspace from the session, provisions a dedicated PostgreSQL schema with Flyway and selects it using Hibernate multi-tenancy. Expiration releases resources and cross-workspace access returns 404.

[Architecture](docs/Arquitetura-ServiceDesk.md) · [Relational model and constraints](docs/Modelo-Relacional.md) · [Concurrency and rollback](docs/Concorrencia-E5.md) · [Workspace design](docs/M3A.md) · [Engineering evidence index](docs/Evidencias-Tecnicas.md).

## Run on your machine

Requirements: Docker and Docker Compose, with the Docker daemon running. From the repository root:

```bash
cp .env.example .env
# Set SERVICEDESK_DB_PASSWORD to a new local password in .env.
docker compose config --quiet
docker compose up --build --wait
curl -fsS http://127.0.0.1:8080/actuator/health
```

On Windows, use `Copy-Item .env.example .env` and `Invoke-RestMethod http://127.0.0.1:8080/actuator/health`. Open [the UI](http://127.0.0.1:8080/) or [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html). Register a local requester or follow the [local provisioning guide](docs/Guia-Execucao-Local.md#provisionamento-local-de-técnicos-e-administradores) for technicians and administrators. `docker compose down` stops containers while retaining the database volume.

[Local setup and PostgreSQL alternative](docs/Guia-Execucao-Local.md) · [HTTP API examples](docs/Execucao-E8.md) · [OpenAPI JSON](docs/openapi.json).

## Verification

The M4 candidate passed **139 automated tests** (101 Java, 11 Vitest, 27 Playwright) on Linux, including PostgreSQL 17.12, Testcontainers, Compose restart and concurrency. The public demonstration was separately verified with two isolated browser contexts and a controlled three-session admission test. [Candidate CI](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/51093952645) · [Hosting measurements and limitations](docs/M3B.md).

With Java 21 and Docker available, run `./mvnw -B clean verify` (`.\mvnw.cmd` on Windows). For frontend verification, enter `frontend/` and run `npm ci`, `npm run typecheck`, `npm test` and `npm run build`. [Full CI workflow](.github/workflows/ci.yml).

## Limitations and credits

The demo is a single-instance, fictional, temporary environment subject to Railway Free and Neon Free quotas. The 20-workspace benchmark was performed in a constrained Linux CI environment; only three simultaneous admissions were tested on the live provider. Cold starts may return a temporary 502. [M4 publication review](docs/M4.md) · [Changelog](CHANGELOG.md).

David Lopes (BSc Computer Science, UFF) defined the goals, role model, scope, acceptance criteria and hosting decisions. The implementation, tests and documentation were developed with extensive Codex assistance, as recorded in the [development journal](docs/Diario-de-Desenvolvimento.md). The commit author metadata is preserved and does not establish that each implementation was written manually by David. [Technical learning exercises](docs/Guia-de-Aprendizagem.md). Licensed under [MIT](LICENSE). [Third-party notices](docs/THIRD-PARTY-NOTICES.md).
