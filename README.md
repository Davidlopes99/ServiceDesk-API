# ServiceDesk API

The visitor workspace demo runs in a dedicated PostgreSQL database and serves three fictional roles. [M3A design, execution and hosting validation](docs/M3A.md).

Administrators can search and select technicians by name. [M2 technician directory and public demo proposal](docs/M2.md) · [M1C browser and concurrency validation](docs/M1C.md)

The React client lives in [frontend/](frontend). Use Node 24+, run `npm ci` and `npm run build` there, then package with `./mvnw -Pfrontend -DskipTests package`. The same Spring Boot process serves the SPA and API at [localhost:8080](http://127.0.0.1:8080). Use the `local` profile for HTTP development and the optional `demo-local` profile for fictional accounts. [Startup, design and test guide](docs/Frontend-Integration.md)

[Português](README.pt-BR.md) · [OpenAPI contract](docs/openapi.json) · [Engineering evidence](docs/Evidencias-Tecnicas.md)

ServiceDesk tracks support requests from opening to closure. Requesters open and close their own tickets, technicians claim and resolve work, and administrators oversee the queue. The API provides search, pagination, comments and a ticket history with resource-scoped access.

```mermaid
flowchart LR
    Client["Swagger or HTTP client"] --> Security["Spring Security · session and CSRF"]
    Security --> Ticket["Tickets · access policy and state transitions"]
    Ticket --> Identity["Identity"]
    Ticket --> Category["Categories"]
    Ticket --> PG["PostgreSQL · tickets, comments, history"]
```

Java 21, Spring Boot 4.2, Spring Security, Spring Data JPA, Hibernate, PostgreSQL 17, Flyway, Springdoc, Maven and Testcontainers. [Module architecture](docs/Arquitetura-ServiceDesk.md) · [Relational model](docs/Modelo-Relacional.md)

## Run locally

With Docker and Compose available, copy `.env.example` to `.env` and set `SERVICEDESK_DB_PASSWORD` to a new local value.

```bash
docker compose up --build --wait
curl -fsS http://127.0.0.1:8080/actuator/health
```

Compose binds the API to loopback. Set `SERVICEDESK_PORT` in `.env` to change the host port. The database stays on the project network. `docker compose down` keeps PostgreSQL data in the project volume. [Native Windows setup, alternatives and provisioning](README.pt-BR.md)

With an existing local PostgreSQL database, set `SERVICEDESK_DB_URL`, `SERVICEDESK_DB_USER` and `SERVICEDESK_DB_PASSWORD`, then run:

```bash
./mvnw -B -DskipTests package
java -jar target/servicedesk-api.jar --spring.profiles.active=local
```

[Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) and [live JSON](http://127.0.0.1:8080/v3/api-docs) are available on the local profile. [Browser walkthrough and fictional accounts](docs/Execucao-E8.md)

## Verify the backend

```bash
./mvnw -B clean verify
```

The default integration path starts PostgreSQL 17.12 through Testcontainers. The [native Windows alternative](README.pt-BR.md#alternativa-no-windows-sem-docker) uses a separate disposable PostgreSQL database. The build also compares the API description served by Springdoc with the checked-in JSON.

In the assignment test, two technicians read the same version of a ticket. One receives HTTP **200**, the other **409**, and PostgreSQL stores one assignment event. A separate test forces both outcomes of the comment/closure race, including a conflict during commit. [Assignment test](src/test/java/br/com/davidlopes/servicedesk/TicketAssignmentIT.java) · [Comment and closure test](src/test/java/br/com/davidlopes/servicedesk/TicketCommentIT.java)

## Project status

The backend has been exercised with PostgreSQL on Windows. The [infrastructure validation record](docs/Validacao-Infraestrutura.md) tracks separate Docker, Testcontainers and Linux CI evidence in the private repository. [Security review and publication checklist](docs/Revisao-E8.md) · [Future interface integration](docs/Frontend-Integration.md)

David Lopes defined the project direction, approved the scope and set the acceptance criteria. Codex implemented and verified the E1–E8 changes described in the [development log](docs/Diario-de-Desenvolvimento.md). License selection and any public release await David's approval.
