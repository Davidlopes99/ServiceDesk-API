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
- **Concorrência:** o locking otimista com `@Version` impede dois técnicos de assumirem o mesmo chamado. Alteração e evento são confirmados na mesma transação, com HTTP 409 em conflitos de versão.
- **Isolamento:** o servidor determina o workspace pela sessão, cria um schema PostgreSQL dedicado via Flyway e usa multitenancy Hibernate. A expiração libera os recursos e o acesso entre espaços diferentes retorna 404.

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

A CI Linux da candidata M4 passou **139 testes automatizados** (101 Java, 11 Vitest, 27 Playwright), com PostgreSQL 17.12, Testcontainers, reinício do Compose e disputas concorrentes. A demonstração pública foi validada separadamente com dois contextos de navegador isolados e três admissões controladas. [CI da candidata](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/51093952645) · [Medições e limitações de hospedagem](docs/M3B.md).

Com Java 21 e Docker, execute `./mvnw -B clean verify` (`.\mvnw.cmd` no Windows). Para o frontend, entre em `frontend/` e execute `npm ci`, `npm run typecheck`, `npm test` e `npm run build`. [Workflow completo](.github/workflows/ci.yml).

## Limitações e créditos

A demonstração é de instância única, com dados fictícios e temporários, sujeita às cotas do Railway Free e Neon Free. O benchmark de 20 espaços simultâneos foi executado em CI Linux com recursos limitados. Na hospedagem real, três admissões simultâneas foram verificadas. O primeiro acesso pode retornar 502 durante o cold start. [Revisão de publicação M4](docs/M4.md) · [Changelog](CHANGELOG.md).

David Lopes (bacharel em Ciência da Computação pela UFF) definiu os objetivos, os papéis, o escopo, os critérios de aceitação e as decisões de hospedagem. A implementação, os testes e a documentação receberam assistência extensa do Codex, registrada no [diário de desenvolvimento](docs/Diario-de-Desenvolvimento.md). A autoria informada nos commits foi preservada e não comprova que cada alteração foi escrita manualmente por David. [Exercícios técnicos](docs/Guia-de-Aprendizagem.md). Licença [MIT](LICENSE). [Avisos de terceiros](docs/THIRD-PARTY-NOTICES.md).
