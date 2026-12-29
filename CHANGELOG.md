# Changelog

## 0.1.1 — Summary endpoint, workspace read concurrency and UX/a11y polish

- Added `GET /api/v1/tickets/summary` returning role-scoped status counts (`open`, `inProgress`, `resolved`, `closed`, `total`) in a single SQL `GROUP BY status` query via JPA Criteria API, documented and verified in `docs/openapi.json`.
- Replaced four sequential status requests on the React Overview page with a single call to `GET /api/v1/tickets/summary`, with contextual `aria-label` attributes on each status card link.
- Upgraded the per-workspace lock in `Workspaces` / `WorkspaceFilter` from `ReentrantLock` to `ReentrantReadWriteLock`, allowing parallel read-only `GET`/`HEAD` requests while keeping exclusive write locks for mutations, `GET /api/v1/auth/csrf`, reset, cleanup and lease recovery, and checking `admit()` atomically against workspace expiration.
- Added focused Mockito unit tests (`TicketServiceTest`, `WorkspaceFilterConcurrencyTest`) and PostgreSQL 17.12 integration tests (`TicketSummaryIT`, expanded `WorkspaceDemoIT`), plus frontend Vitest and Playwright coverage.
- Translated seeded category names in English (`Access`, `Equipment`, `Software`) without altering API/database values, fixed the mobile (`<= 767 px`) menu overlap over `.demo-note`, added `aria-busy` feedback on pending ticket detail actions, and added `<meta name="description">` to `frontend/index.html`.

## 0.1.0 — Initial release

- REST API for ticket creation, assignment, comments, resolution and closure, with a transactional event history and role-scoped searches.
- Spring Security sessions, CSRF, BCrypt, request validation, problem details and optimistic concurrency control.
- React/TypeScript interface with Portuguese and English, light and dark themes and responsive navigation.
- PostgreSQL migrations through Flyway, reproducible Docker Compose environment, OpenAPI and automated Java, Vitest and Playwright verification.
- Public fictional workspaces with isolated PostgreSQL schemas, request/admission quotas, expiration and reset. Railway Free / Neon Free deployment validated separately in M3B.
- Publication review, actual public-demo screenshots and short recorded workflow, bilingual READMEs and dependency audit. Candidate upgrades the managed Tomcat dependency to 11.0.30 and evaluates a JVM startup tuning in the constrained workspace Compose environment.

The owner approved the initial MIT-licensed source release. See [M4 review](docs/M4.md), [deployment record](docs/M3B.md) and [development journal](docs/Diario-de-Desenvolvimento.md).
