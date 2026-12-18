# ServiceDesk API

A demonstração por visitante usa um banco PostgreSQL dedicado e três perfis fictícios. [Arquitetura, execução e validação M3A](docs/M3A.md).

Administradores podem pesquisar e selecionar técnicos pelo nome. [M2: seleção e proposta de demonstração pública](docs/M2.md) · [Validação M1C](docs/M1C.md)

A interface React está em [frontend/](frontend). Com Node 24+, rode `npm ci` e `npm run build` nessa pasta. Empacote com `.\mvnw.cmd -Pfrontend -DskipTests package`. O Spring Boot serve a interface e a API em [localhost:8080](http://127.0.0.1:8080). Use o perfil `local` para desenvolvimento HTTP e o perfil opcional `demo-local` para dados fictícios. [Execução, design e testes](docs/Frontend-Integration.md)

[English](README.md) · [Contrato OpenAPI](docs/openapi.json) · [Evidências técnicas](docs/Evidencias-Tecnicas.md)

[Validação Docker, Testcontainers e CI Linux](docs/Validacao-Infraestrutura.md)

API de atendimento em Java 21, Spring Boot e PostgreSQL. Solicitantes acompanham seus chamados, técnicos assumem e resolvem chamados, e administradores gerenciam a fila. Cada alteração registra um evento no histórico na mesma transação. [Arquitetura](docs/Arquitetura-ServiceDesk.md) · [Modelo relacional](docs/Modelo-Relacional.md) · [Diário](docs/Diario-de-Desenvolvimento.md)

## Rodar com Docker Compose

Pré-requisito: Docker com Compose e daemon ativo. Na raiz deste projeto, copie `.env.example` para `.env` e defina uma senha nova em `SERVICEDESK_DB_PASSWORD`. Os passos abaixo usam PowerShell. Em Linux, use `cp .env.example .env` no lugar de `Copy-Item`.

```powershell
Copy-Item .env.example .env
# Edite o .env e preencha SERVICEDESK_DB_PASSWORD antes de prosseguir.
docker compose config --quiet
docker compose up --build --wait
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
```

Em Linux, consulte com `curl -fsS http://127.0.0.1:8080/actuator/health`. A resposta saudável é HTTP 200 com `{"status":"UP"}`. A porta do host pode ser alterada em `SERVICEDESK_PORT`. A API só é publicada no loopback e o PostgreSQL é acessível aos serviços da rede do projeto. `docker compose down` encerra serviços e preserva os dados no volume. Para mudar a senha de um banco já inicializado, altere a senha da conta no PostgreSQL e sincronize o `.env`.

## Build e testes

Com Java 21 no `JAVA_HOME` e um runtime Docker ativo:

```powershell
.\mvnw.cmd -v
.\mvnw.cmd -B clean verify
```

Em Linux, use `./mvnw -B clean verify`. O Maven Wrapper valida a distribuição Maven 3.9.16 pelo checksum fixado. `test` executa os testes unitários via Surefire. `verify` inclui as integrações via Failsafe, as migrations e a comparação do contrato OpenAPI. O modo padrão usa Testcontainers para criar um PostgreSQL descartável com a mesma imagem do Compose. A ausência do runtime faz a suíte falhar.

### Alternativa no Windows sem Docker

Use um PostgreSQL **17** local descartável, em loopback, com um banco vazio chamado `servicedesk_e1_test` e um usuário dedicado com permissão para criar tabelas nesse banco. Substitua os exemplos de porta e usuário pelos que você provisionou. Execute na mesma sessão do PowerShell. A suíte valida o destino antes de abrir a conexão.

```powershell
$env:SERVICEDESK_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:55471/servicedesk_e1_test'
$env:SERVICEDESK_TEST_DB_USER = 'servicedesk_e1_test'
$env:SERVICEDESK_TEST_DB_PASSWORD = Read-Host 'Senha do PostgreSQL local' -MaskInput
.\mvnw.cmd -B clean verify
Remove-Item Env:SERVICEDESK_TEST_DB_PASSWORD
```

Para iniciar o JAR com PostgreSQL nativo, configure `SERVICEDESK_DB_URL`, `SERVICEDESK_DB_USER` e `SERVICEDESK_DB_PASSWORD` para um banco de desenvolvimento dedicado. O aplicativo Spring lê essas variáveis do processo. O `.env` é carregado pelo Compose quando usado nesse modo.

```powershell
.\mvnw.cmd -B -DskipTests package
java -jar target/servicedesk-api.jar --spring.profiles.active=local
```

No perfil `local`, acesse o [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html). O perfil opcional `demo-local` usa um esquema separado e cria cinco contas fictícias depois de receber uma senha pelo ambiente. [Swagger, demo-local e regeneração do contrato](docs/Execucao-E8.md)

David Lopes definiu o escopo e os critérios de aceitação. Codex implementou e verificou as etapas registradas no [diário](docs/Diario-de-Desenvolvimento.md). A [revisão de publicação](docs/Revisao-E8.md) identifica as pendências de infraestrutura e licença.

## Cadastro e sessão

| Método e endpoint | Contrato da E2 |
| --- | --- |
| GET `/api/v1/auth/csrf` | Retorna `headerName` e `token` da sessão atual. O cliente guarda o cookie e envia o token no cabeçalho das escritas. |
| POST `/api/v1/auth/register` | JSON com `displayName`, `email` e `password`. Retorna 201 com `id`, `displayName` e `role`. A conta tem papel `REQUESTER`. O cadastro não inicia uma sessão autenticada. |
| POST `/api/v1/auth/login` | Formulário URL-encoded com `email` e `password`. Retorna 204 e renova o ID da sessão. Busque outro token CSRF após o login. |
| GET `/api/v1/auth/me` | Retorna somente `id`, `displayName` e `role`. Sem sessão autenticada, retorna 401. |
| POST `/api/v1/auth/logout` | Exige sessão e token CSRF. Retorna 204, encerra a sessão e expira o cookie. |

O perfil `local` habilita cadastro e aceita cookie de sessão sobre HTTP. A API fica no loopback por padrão. O Compose usa esse perfil e limita a porta do host a `127.0.0.1`. Fora de `local`, o cookie é `Secure` e o cadastro fica desabilitado por padrão. O perfil `public-demo` também neutraliza as opções locais se os dois perfis forem selecionados juntos. `SERVICEDESK_REGISTRATION_ENABLED` permite configurar a disponibilidade do cadastro por ambiente. Em uma instalação servida por HTTPS, mantenha o perfil local desativado. Todos os cookies de sessão têm `HttpOnly`, `SameSite=Lax` e o servidor fecha sessões inativas após 30 minutos.

Use o [exercício PowerShell da E2](docs/Guia-de-Aprendizagem.md#exercício-powershell-e2) para percorrer o fluxo completo. O [contrato](docs/Contrato-API.md) define os erros por etapa. Erros incluem `code` e `requestId` com `application/problem+json`.

### Provisionamento local de técnicos e administradores

Use o banco local do ServiceDesk. O comando inicia o Spring com o perfil `provision-user` sem servidor HTTP, grava uma conta e encerra o processo. Se o e-mail já existir, preserva a conta e o papel anteriores. Rode uma vez para cada técnico ou administrador. O exemplo pressupõe que as três variáveis `SERVICEDESK_DB_*` da seção anterior já estão configuradas.

```powershell
$env:SERVICEDESK_PROVISION_ROLE = 'TECHNICIAN' # ou ADMIN
$env:SERVICEDESK_PROVISION_NAME = Read-Host 'Nome de exibição'
$env:SERVICEDESK_PROVISION_EMAIL = Read-Host 'E-mail da conta local'
$env:SERVICEDESK_PROVISION_PASSWORD = Read-Host 'Senha local' -MaskInput
try {
    java -jar target/servicedesk-api.jar --spring.profiles.active=provision-user
} finally {
    Remove-Item Env:SERVICEDESK_PROVISION_ROLE, Env:SERVICEDESK_PROVISION_NAME,
        Env:SERVICEDESK_PROVISION_EMAIL, Env:SERVICEDESK_PROVISION_PASSWORD
}
```

Para o banco do Compose, com o banco saudável, substitua o comando Java por:

```powershell
docker compose run --rm -e SERVICEDESK_PROVISION_ROLE -e SERVICEDESK_PROVISION_NAME -e SERVICEDESK_PROVISION_EMAIL -e SERVICEDESK_PROVISION_PASSWORD api --spring.profiles.active=provision-user
```

O cadastro via API sempre cria `REQUESTER`.

## Categorias e chamados

| Método e caminho | Disponibilidade |
| --- | --- |
| GET `/api/v1/categories` | Consulta autenticada pelos três papéis, ordenada pelo slug. |
| GET `/api/v1/tickets` | Lista paginada no escopo da sessão. Aceita `q`, `status`, `priority` e `categoryId` combináveis com `page` e `size`. |
| GET `/api/v1/tickets/{ticketId}` | Detalhe autenticado com escopo de visibilidade por solicitante, técnico ou administrador. |
| POST `/api/v1/tickets` | Solicitante autenticado com CSRF válido. Cria um chamado `OPEN` sem responsável e retorna 201 com `Location` após confirmar o evento `CREATED`. |
| POST `/api/v1/tickets/{ticketId}/assignments` | Técnico autenticado com CSRF assume usando `{}`. Admin com CSRF informa `assigneeId` de uma conta técnica. Retorna 200 após confirmar a mudança para `IN_PROGRESS` e o evento `ASSIGNED`. |
| POST `/api/v1/tickets/{ticketId}/transitions` | Com sessão e CSRF, o técnico responsável ou admin pode resolver. O solicitante titular ou admin pode encerrar. Retorna o detalhe após confirmar o evento `STATUS_CHANGED`. |
| GET `/api/v1/tickets/{ticketId}/history` | Histórico autenticado dentro do escopo do chamado, paginado por `page` e `size` e ordenado pelo ID do evento. |
| POST `/api/v1/tickets/{ticketId}/comments` | Titular, técnico responsável ou admin com sessão e CSRF. Aceita `body` e retorna 201 depois de confirmar o comentário e seu evento. |
| GET `/api/v1/tickets/{ticketId}/comments` | Consulta autenticada no escopo do chamado, paginada por `page` e `size` em ordem de criação e ID. |

A [migration V2](src/main/resources/db/migration/V2__tickets_and_history.sql) cria `tickets` e `ticket_events`, com as restrições e os índices do [modelo relacional](docs/Modelo-Relacional.md). As categorias continuam vindo da V1. Os [testes unitários](src/test/java/br/com/davidlopes/servicedesk/ticket/TicketOpeningTest.java) cobrem as invariantes de criação. Os [testes de abertura](src/test/java/br/com/davidlopes/servicedesk/TicketOpeningIT.java) conferem a gravação das duas linhas no PostgreSQL e forçam uma falha de evento para verificar o rollback. O [roteiro da E3](docs/Guia-de-Aprendizagem.md#participação-prática-e3) explica a regra e reproduz o fluxo com PowerShell.

Para demonstrar a listagem com quatro sessões independentes e dados fictícios, use o [roteiro PowerShell da E4](docs/Guia-de-Aprendizagem.md#roteiro-powershell-da-e4). Consulte o [contrato da listagem](docs/Contrato-API.md#listagem-de-chamados-e4) e a [evidência de SQL e planos](docs/Consultas-E4.md).

Para reproduzir uma atribuição no JAR, use o [roteiro PowerShell da E5](docs/Guia-de-Aprendizagem.md#roteiro-powershell-da-e5). A [análise de concorrência](docs/Concorrencia-E5.md) mostra como a suíte sincroniza duas transações no PostgreSQL, confirma o vencedor e verifica o rollback.

O [roteiro da E6](docs/Guia-de-Aprendizagem.md#roteiro-powershell-da-e6) percorre o atendimento de `OPEN` até `CLOSED` e consulta os quatro eventos no JAR real. A [documentação do fluxo](docs/Fluxo-E6.md) reúne o contrato, os resultados da disputa e do rollback, e o SQL do histórico.

A [migration V3](src/main/resources/db/migration/V3__comments.sql) acrescenta comentários e a referência composta do histórico ao comentário do próprio chamado. O [roteiro da E7](docs/Guia-de-Aprendizagem.md#roteiro-powershell-da-e7) passa por três comentários e sete eventos. [Integridade, concorrência e SQL observado](docs/Integridade-E7.md)

## Entenda a inicialização

| Arquivo ou conceito | Função |
| --- | --- |
| [pom.xml](pom.xml) · Maven | Define versão do Java, dependências e plugins. Maven compila `src/main`, usa `src/test` para testes e empacota o JAR em `target`. |
| [ServiceDeskApplication.java](src/main/java/br/com/davidlopes/servicedesk/ServiceDeskApplication.java) · Spring Boot | A classe principal cria o contexto. As dependências ativam o servidor HTTP, o pool de conexões, o Flyway, a JPA e o Actuator. |
| [application.yml](src/main/resources/application.yml) · JDBC | A URL identifica host, porta e banco PostgreSQL. O usuário e a senha vêm do ambiente. Hibernate roda em modo `validate`. Nesta etapa ainda não existem entidades para comparar com as tabelas. |
| [V1__identity_and_categories.sql](src/main/resources/db/migration/V1__identity_and_categories.sql) · Flyway | Cria `users` e `categories` com chaves, unicidade e checks. Insere Acesso, Equipamento e Software e registra V1 em `flyway_schema_history`. Uma versão aplicada é conferida nas próximas inicializações. |
| [Dockerfile](Dockerfile) · imagem | O primeiro estágio compila com JDK. O segundo inclui o JAR, usa um JRE e executa como usuário sem privilégios administrativos. Imagem é o pacote que o Docker usa para criar um container. |
| [compose.yaml](compose.yaml) · containers e volume | Containers executam API e PostgreSQL em uma rede do projeto. O volume guarda os arquivos de dados independentemente do ciclo de vida dos containers. |
| Actuator e healthchecks | O Compose verifica o PostgreSQL com `pg_isready` antes de iniciar a API. O healthcheck da API consulta o Actuator, que também verifica o banco e só publica o estado resumido. |
| [InfrastructureIT.java](src/test/java/br/com/davidlopes/servicedesk/InfrastructureIT.java) · Testcontainers | Sobe um PostgreSQL real de teste, conecta o Spring e exercita HTTP, migrations, tipos e restrições. A alternativa nativa usa a mesma suíte com banco dedicado no loopback. |

## Exercício

1. Suba os serviços e consulte o health. Compare o resultado de `docker compose ps` com o HTTP 200.
2. Use `docker compose exec db psql -U servicedesk -d servicedesk -c "SELECT slug, name FROM categories ORDER BY slug;"`. Você deve ver três categorias.
3. Consulte `flyway_schema_history` com `SELECT version, success FROM flyway_schema_history;`. Reinicie o banco, aguarde o healthcheck e reinicie a API. Repita as consultas. Deve haver a mesma versão `1` e as mesmas três categorias.
4. Explique com suas palavras qual componente cria as tabelas e qual peça conserva os dados após o reinício. Confira que `/actuator/env` responde 404.

No Windows sem Docker, use a alternativa nativa para executar os testes. Para verificar containers, rode o roteiro acima em um ambiente Docker, por exemplo Linux com o projeto local e daemon ativo.

## Validação da E1

O build e nove verificações de integração passaram no Windows com Java 21 e PostgreSQL nativo 17.12. O JAR respondeu HTTP 200 antes e depois de reiniciar a API e o banco. A linha fictícia permaneceu e o Flyway manteve uma única aplicação da V1. A configuração do Compose passou em `config -q`. A subida em containers e a execução por Testcontainers aguardam um daemon Docker.
