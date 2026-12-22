# Executar, verificar e demonstrar

[English README](../README.md) · [Português](../README.pt-BR.md) · [OpenAPI exportado](openapi.json)

Os resultados abaixo registram a E8. Consulte o [relatório da validação em Linux](Validacao-Infraestrutura.md) para a execução posterior no repositório privado.

## Swagger no navegador

Inicie o perfil `local` em loopback e abra [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html). Use contas fictícias em banco descartável. A API gera a especificação em [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs).

1. Em `GET /api/v1/auth/csrf`, clique em **Try it out** e **Execute**. Copie `token` e use **Authorize** para preencher somente o campo `csrf`. O navegador guarda o cookie `JSESSIONID` por ser a mesma origem. Deixe o campo `session` do Swagger vazio.
2. Em `POST /api/v1/auth/register`, informe nome de exibição, e-mail fictício e senha local. O cadastro responde 201.
3. Em `POST /api/v1/auth/login`, informe e-mail e senha como formulário. Após o 204, chame o GET de CSRF novamente, remova o valor antigo na autorização do Swagger e informe o novo token.
4. Consulte `GET /api/v1/categories`, copie uma categoria e abra um chamado em `POST /api/v1/tickets`. Confira o 201 e o chamado em `GET /api/v1/tickets`.
5. Para assumir e resolver, entre como técnico provisionado. Em cada mudança de sessão repita o GET de CSRF antes de escrever. O titular pode comentar e encerrar após a resolução. Verifique o histórico.
6. Execute `POST /api/v1/auth/logout` com o token atual. `GET /api/v1/auth/me` volta a responder 401.

O cookie é HttpOnly. No perfil padrão e em `public-demo`, exige HTTPS. Swagger UI, JSON e configuração dinâmica ficam desligados nesses perfis.

## Exportar o contrato

`OpenApiIT` inicia a aplicação em PostgreSQL real, executa um GET em `/v3/api-docs` e compara o JSON com [docs/openapi.json](openapi.json). A comparação usa a árvore JSON e ignora indentação e ordem de chaves de objetos. Em uma mudança deliberada de API, regenere e revise o diff. O servidor da especificação é relativo, portanto a exportação não grava a porta descartável.

```bash
./mvnw -B verify -Dit.test=OpenApiIT -Dservicedesk.openapi.update=true
```

No PowerShell use `.\mvnw.cmd -B verify '-Dit.test=OpenApiIT' '-Dservicedesk.openapi.update=true'`. Com PostgreSQL nativo, configure as três variáveis de teste do [README em português](Guia-Execucao-Local.md#alternativa-no-windows-sem-docker). A CI roda sem a opção de atualização.

## Demo local

Use um banco PostgreSQL separado para a demo, por exemplo `servicedesk_demo_lab`. Configure `SERVICEDESK_DB_URL`, `SERVICEDESK_DB_USER` e `SERVICEDESK_DB_PASSWORD` para esse banco. O papel deve poder criar o esquema dedicado `servicedesk_demo`. Os perfis `local,demo-local` direcionam tanto a conexão quanto as migrations a esse esquema. O perfil público desativa o seed mesmo quando os outros perfis são informados junto.

```powershell
$env:SERVICEDESK_DEMO_PASSWORD = Read-Host 'Senha exclusiva para as contas fictícias' -MaskInput
try {
    java -jar target/servicedesk-api.jar --spring.profiles.active=local,demo-local
} finally {
    Remove-Item Env:SERVICEDESK_DEMO_PASSWORD
}
```

| Papel | E-mails fictícios |
| --- | --- |
| Solicitantes | `requester-one@servicedesk.invalid`, `requester-two@servicedesk.invalid` |
| Técnicos | `technician-one@servicedesk.invalid`, `technician-two@servicedesk.invalid` |
| Administrador | `administrator@servicedesk.invalid` |

No primeiro boot, o seed valida a senha, provisiona as contas e usa os serviços de chamados para criar os quatro estados, comentários e histórico. Uma única transação protege a inicialização. Um lock transacional do PostgreSQL impede dois processos de rodar o seed ao mesmo tempo. Reiniciar preserva as contas e os dados existentes. A senha é usada só na criação inicial. Para reiniciar do zero, pare o JAR e remova apenas o esquema `servicedesk_demo` do banco descartável criado para a demo, depois inicie de novo. Confirme o destino com `SELECT current_database(), current_schema();` antes de limpar.

## Docker e CI

As imagens são Eclipse Temurin 21 JDK/JRE Alpine e PostgreSQL 17.12. O Dockerfile separa build e runtime, instala `curl` no runtime para o healthcheck e executa Java como usuário sem privilégios administrativos. O Compose publica somente a porta da API em loopback, aguarda o PostgreSQL, preserva o volume em um restart e dá tempo para o encerramento. As imagens Temurin seguem o patch da família Java 21. A atualização de imagens ou da versão do PostgreSQL deve ser seguida de build, healthcheck, regressão e verificação do volume.

O workflow [ci.yml](../.github/workflows/ci.yml) usa Ubuntu 24.04, Temurin 21 e cache Maven. As referências de checkout 7.0.0, setup-java 6.0.0 e upload-artifact 7.0.0 estão presas aos SHAs das tags oficiais. A CI roda o Maven Wrapper com Testcontainers, verifica o contrato e as migrations, constrói a imagem e executa o [smoke](scripts/smoke-e8.py) antes e após reiniciar e recriar containers. Usa valores fictícios gerados no runner e remove somente os recursos do projeto descartável da execução. A execução autorizada e os relatórios privados estão descritos em [Validação de infraestrutura](Validacao-Infraestrutura.md).

Neste Windows, o Compose portátil está disponível, mas o pipe `docker_engine` está ausente. Docker Desktop, Podman e um ambiente WSL funcional não foram encontrados. Quando um runtime autorizado estiver disponível, confirme `docker version` com servidor e `docker compose version`. Depois rode `docker compose up --build --wait`, verifique o health, execute `mvnw.cmd -B clean verify` sem as variáveis da via nativa e confirme persistência após `restart` e `up --force-recreate --wait`, sem apagar volumes. Até lá, use a [alternativa nativa](Guia-Execucao-Local.md#alternativa-no-windows-sem-docker).

## Resultados locais

O build usou Java 21.0.13.1, Maven 3.9.16, Spring Boot 4.2.0, Spring Security 7.2.0, Hibernate ORM 7.4.15.Final, Flyway 12.11.0, PostgreSQL 17.12, Connector PostgreSQL 42.7.14, Springdoc 3.3.0 e Swagger UI 5.36.0. Testcontainers 2.0.5 está no fluxo padrão de testes. A versão do driver é independente da versão do servidor.

- A regressão nativa passou com 17 testes unitários e 75 de integração, incluindo os 86 anteriores. O contrato estático permaneceu equivalente à resposta da aplicação em uma verificação sem a opção de atualização.
- No Edge headless, os botões do Swagger executaram CSRF 200, cadastro 201, login 204, CSRF renovado 200, categorias 200, abertura 201, lista 200 e logout 204. A consulta de sessão após o logout retornou 401. A primeira automação de login não enviou os valores digitados corretamente. A entrada pelo mecanismo nativo do navegador confirmou o fluxo sem alterar a autenticação ou o CSRF.
- O JAR executou cadastro, sessão, categorias, ticket, busca, paginação, atribuição, comentário, resolução, encerramento, histórico e logout. O smoke verificou também 403 por autorização, 409 na repetição e 401 depois de encerrar a sessão.
- O health retornou somente `{"status":"DOWN"}` com HTTP 503 enquanto o PostgreSQL descartável estava parado. Após reiniciar PostgreSQL e JAR, voltou para 200 com `UP`. Uma nova sessão leu o estado `CLOSED`, o comentário e cinco eventos populados antes do restart.
- Compose portátil 5.8.1 passou em `config -q`. Uma execução dirigida no modo padrão do Testcontainers terminou com erro de inicialização `Could not find a valid Docker environment`, com zero testes ignorados. Build real da imagem, healthcheck do container, persistência em volume e CI remota seguem pendentes.
