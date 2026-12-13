# Diário de desenvolvimento do ServiceDesk API

## 13/12/2026 · Etapa 4B, tarefa E1

**Participação de David.** Aprovou os sete documentos e definiu o recorte desta etapa. A implementação e as verificações registradas abaixo foram executadas com assistência de Codex. A participação prática nos próximos fluxos ainda está planejada.

| Trabalho | Arquivos | Registro |
| --- | --- | --- |
| Documentação e decisão sobre as categorias | `docs/`, planejamento da etapa 4A | `70d8101`. V1 cria as duas tabelas e carrega três categorias. V2 fica para chamados e histórico, com referência ao banco já preenchido. Mantidos `@Version` e o teste da corrida de comentário com encerramento. |
| Build, banco e health | `pom.xml`, Maven Wrapper, `src/main/`, `Dockerfile`, `compose.yaml`, arquivos de ambiente e exclusão | `443e7bd`. Java 21 e Spring Boot 4.2.0. Flyway gerencia V1. Hibernate fica em `validate`. Porta 8080 livre no loopback. Rede e volume exclusivos. |
| Integração com PostgreSQL | `src/test/java/br/com/davidlopes/servicedesk/InfrastructureIT.java` | `603ccbc`. Testcontainers por padrão, com opção de PostgreSQL nativo descartável no Windows. Failsafe executa a suíte na fase `verify`. |
| Reprodução e registro final | `README.md`, este diário e `docs/Backlog-ServiceDesk.md` | Instruções, exercício e limites da validação. O Git local registra Codex como autor técnico dos commits desta etapa. |

### Versões e verificações

- Microsoft Build of OpenJDK **21.0.13.1**, Maven **3.9.16**, Maven Wrapper **3.3.4**, Spring Boot **4.2.0**, PostgreSQL nativo **17.12**, Flyway **12.11.0**, driver PostgreSQL JDBC **42.7.14**, JUnit Jupiter **6.1.3** e Testcontainers **2.0.5** resolvido pelo Maven.
- Springdoc **3.2.1** foi conferido no Maven Central e na release que o vincula à linha Spring Boot 4.2. A dependência fica reservada para a etapa de OpenAPI. A execução com Swagger ainda não foi testada.
- Comandos executados no Windows: `mvnw.cmd -v`, `mvnw.cmd -B -DskipTests package` e `mvnw.cmd -B clean verify` com variáveis de teste apontando ao PostgreSQL local descartável, em `127.0.0.1:55471`. O build e nove verificações de integração passaram, sem falhas ou skips. Surefire está configurado pelo parent Maven. As regras de negócio que terão testes unitários ficam para próximas etapas.
- `initdb` criou clusters de teste novos com SCRAM e codificação UTF-8. A suíte confirmou contexto Spring e JPA, tipos UUID e `timestamptz`, V1 em banco vazio, unicidade de e-mail e slug, rejeição de papel inválido e de campo obrigatório ausente, categorias iniciais e bloqueio dos endpoints extras do Actuator.
- No teste do JAR, a API respondeu HTTP 200 em `http://127.0.0.1:8080/actuator/health` em duas inicializações. `/actuator/env` respondeu 404. Uma linha fictícia persistiu após reiniciar o PostgreSQL e o JAR. O horário original de instalação e a única linha registrada para V1 ficaram iguais. Os processos de validação foram encerrados.
- `bash -n mvnw` passou no Git Bash e o Git registra o script executável. O Compose oficial portátil **5.8.1** passou em `config -q`. Os manifests de `postgres:17.12`, `eclipse-temurin:21-jdk-alpine` e `eclipse-temurin:21-jre-alpine` responderam HTTP 200 no registro oficial.

### Pendência de ambiente

A tentativa de `up --build --wait` falhou antes de construir as imagens porque o Windows não tinha daemon Docker em `npipe:////./pipe/docker_engine`. WSL também não estava instalado. A subida dos dois containers, a persistência no volume Docker e o modo Testcontainers seguem sem execução. Em um host Linux ou Windows com Docker ativo, rodar `./mvnw -B clean verify` e `docker compose up --build --wait`, depois seguir o exercício de reinício no README. O teste nativo já demonstrou o comportamento real de aplicação, migrations e banco no Windows.

**Próxima tarefa do backlog:** E2, identidade, papéis, cadastro, login, logout e CSRF. O trabalho desta etapa termina na E1.
