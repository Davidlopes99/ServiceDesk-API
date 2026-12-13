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

## 13/12/2026 · Etapa 4C, tarefa E2

**Participação de David.** Aprovou a E1 e definiu o escopo e os critérios de segurança da E2. Codex implementou e executou a validação desta etapa. O [exercício PowerShell e a alteração sugerida](Guia-de-Aprendizagem.md#exercício-powershell-e2) ficam para a prática de David.

| Entrega | Arquivos | Commit |
| --- | --- | --- |
| Identidade, cadastro e papéis | `identity/` com entidade, repositório, serviço de cadastro, DTOs, `AccountPrincipal`, carregamento de usuário e provisionamento local | `1b8d18e` |
| Sessão e erros | `config/`, `shared/web/`, perfis de aplicação, configuração do Compose e dependências do POM | `1b8d18e` |
| Verificação | `AuthIT`, `PublicDemoAuthIT`, cliente de teste com cookies e configuração PostgreSQL compartilhada com `InfrastructureIT` | `5c05f9f` |
| Aprendizagem e estado | README, arquitetura, contrato, guia, backlog e diário | Commit de documentação da E2 |

O Maven resolveu Spring Security 7.2.0, Jakarta Validation 3.1.1, Hibernate Validator 9.1.6.Final e Spring Security Test 7.2.0 pelo BOM do Spring Boot 4.2.0. Java 21, Flyway e a V1 permanecem. A unicidade do cadastro vem do `ON CONFLICT ON CONSTRAINT users_email_unique` no PostgreSQL. O principal retém a identidade para a sessão após apagar as credenciais. O executor de provisionamento só cria técnicos e administradores localmente, sem servidor HTTP.

- `mvnw.cmd -B clean verify` em PostgreSQL 17.12 nativo e recém-inicializado passou com **23 verificações**, sendo 9 da E1 e 14 da E2, sem falhas ou skips. O teste de concorrência observou duas inserções aguardando um bloqueio temporário de tabela antes de liberá-las para disputar a unicidade. Uma conta ficou no PostgreSQL e os clientes receberam 201 e 409.
- A suíte comprovou BCrypt, limite de bytes UTF-8, validação de campos, papéis, equivalência entre erros de credencial, rotação do ID da sessão, renovação de CSRF, rejeição da sessão anterior, status de login e logout e cookies. O teste de perfil público conferiu o atributo Secure e o bloqueio de cadastro. Controles do Actuator da E1 permaneceram válidos.
- A primeira execução apontou que o teste de expiração do cookie procurava um texto literal de cabeçalho. O teste passou a verificar a expiração do cookie e, separadamente, a rejeição da sessão encerrada pelo servidor.
- O JAR foi executado com PostgreSQL dedicado na máquina. O provisionamento local criou técnico e administrador. Um administrador provisionado autenticou-se e a API retornou `ADMIN`. Um solicitante fez cadastro, login, consulta e logout. Após reiniciar o JAR e o PostgreSQL, o mesmo solicitante conseguiu nova autenticação e o Flyway indicou que não havia migration a reaplicar.
- O Compose portátil voltou a aprovar `config -q`, mas não encontrou daemon Docker. Runtime em container, utilitário do healthcheck na imagem, Testcontainers e persistência do volume Docker continuam sem execução. A configuração do cookie Secure foi testada localmente, sem homologação de HTTPS em hospedagem.

O Git permanece local e sem remoto. A E3 segue no backlog.
