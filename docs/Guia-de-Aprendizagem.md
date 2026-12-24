# Guia de aprendizagem do ServiceDesk API

Use o [backlog](Backlog-ServiceDesk.md) como sequência de prática. Em cada etapa, David propõe uma solução, implementa uma parte definida, roda os testes e explica o resultado antes de avançar.

| Etapa | Problema e conceitos | Arquivos para trabalhar | Alternativa e exercício de validação | Pergunta de entrevista |
| --- | --- | --- | --- | --- |
| E1 · Projeto e banco | Maven Wrapper, imagem, volume, variáveis e migrations | `pom.xml`, `compose.yaml`, `application.yml`, scripts Flyway | Compare iniciar o PostgreSQL em Compose com instalar localmente. Suba em volume novo, inspecione health e reinicie. | Como outra pessoa reproduz seu ambiente? |
| E2 · Sessão | Hash de senha, cookie, fixação de sessão, papéis e CSRF | `SecurityConfig.java`, cadastro, handlers e `AuthIT.java` | Explique sessão e JWT para um navegador na mesma origem. Exercite requisições com sessão válida e token ausente, depois repita com o token atualizado. | Qual a diferença entre autenticação, autorização e CSRF? |
| E3 · Abertura | DTO, validação, serviço, entidade, FK, 201 e localização | `TicketController.java`, `TicketService.java`, `Ticket.java`, migrations | David implementa a regra de abertura. Compare validação HTTP e constraint do banco. Mostre o chamado e o evento no PostgreSQL. | Onde você assegura que todo chamado novo começa em `OPEN`? |
| E4 · Consulta | Escopo do usuário, predicado compartilhado, paginação e índice composto | `TicketAccessPolicy.java`, `TicketRepository.java`, testes de listagem | Compare filtrar no Java com restringir na query. Com duas contas, mostre que nem os totais expõem chamados privados. | Por que um UUID sozinho não protege um recurso? |
| E5 · Atribuição | Isolamento, locking otimista, flush, commit e 409 | Entidade, serviço de atribuição, handler de conflito e `TicketAssignmentIT.java` | David escreve a regra e o teste com duas transações. Compare `@Version`, bloqueio de linha e atualização condicional. | Qual condição garante que dois técnicos não assumam o mesmo chamado? |
| E6–E7 · Fluxo e histórico | Máquina de estados, rollback, versão de agregado e comentários | Regra de transição, histórico, comentário e testes de integração | David implementa fechamento e revisa o teste de falha no evento. Demonstre a ausência de gravação parcial e explique a proteção da corrida de comentário. | O que fica no banco quando o histórico falha após escrever o chamado? |
| E8 · Demonstração | Documentação por contrato, CI, health e logs sem dados sensíveis | `README.md`, configuração OpenAPI, fixtures e workflow | Troque de máquina ou use checkout limpo. Faça o percurso pelo Swagger e reconstrua uma falha pelo ID de correlação. | Qual foi a menor evidência que comprovou cada decisão técnica? |

## Explicação de dois minutos para preparar depois

1. Descreva a tarefa real de suporte e o fluxo de três perfis.
2. Abra a regra que você escreveu. Explique quais entradas ela valida e como o repositório restringe a consulta à conta.
3. Rode o teste de corrida. Mostre o par 200/409 no teste e um único evento no banco.
4. Explique onde começa a transação, como um erro reverte a operação e o que muda se a aplicação escalar para duas instâncias.
5. Termine com uma limitação observável e um próximo passo coerente com ela.

## Diário de contribuições

Após cada etapa, anotar data, problema, commit, o que David implementou, o que a IA auxiliou, o que David revisou ou alterou e o comando executado com seu resultado. Para mudanças de teste, anotar qual falha o teste detecta. O diário alimenta o README e a preparação de entrevista quando houver evidência. Um item planejado pertence ao backlog até ser feito.

**Primeira participação proposta:** escrever a regra que cria o chamado em `OPEN` com solicitante autenticado e sem responsável, depois explicar como o evento `CREATED` fica na mesma transação. A etapa seguinte de participação é a atribuição concorrente. Esses recortes dão domínio sobre o núcleo do projeto sem exigir implementar toda a infraestrutura de uma vez.

## Como a E2 funciona

| Componente | Papel no ServiceDesk |
| --- | --- |
| `SecurityFilterChain` | Carrega a autenticação da sessão, aplica CSRF, encaminha o login e o logout aos filtros próprios e exige autenticação para as demais rotas da API. |
| `AuthenticationManager` | O `ProviderManager` entrega a credencial ao `DaoAuthenticationProvider`. O provider obtém a conta do banco e verifica a senha. |
| `UserDetailsService` | `AccountDetailsService` normaliza o e-mail, consulta a conta e constrói `AccountPrincipal` com ID, nome e papel. |
| `PasswordEncoder` | O encoder gera um hash BCrypt para contas novas e compara a senha fornecida com o hash persistido. O principal descarta a credencial antes de ser gravado na sessão. |
| `SecurityContext` e sessão HTTP | Após login, Spring Security muda o ID da sessão e grava a identidade autenticada no contexto. O navegador guarda somente o cookie com o identificador. O logout invalida a sessão e limpa o contexto. |
| CSRF | O token é vinculado à sessão e vai num cabeçalho separado do cookie nas escritas. Após login ou logout, obtenha um token novo. |
| DTOs e Bean Validation | O DTO normaliza os campos apropriados, valida nome e e-mail e mede os bytes UTF-8 da senha. Só os três campos públicos do DTO de resposta saem da API. |
| Unicidade e erros | A constraint de e-mail resolve disputas dentro do PostgreSQL. `ON CONFLICT ON CONSTRAINT` transforma somente essa colisão em 409. Filtros e MVC escrevem Problem Details com o mesmo formato e ID de correlação. |

**Cadastro.** ID de requisição → CSRF → DTO JSON e Bean Validation → serviço de cadastro → BCrypt → INSERT em transação → 201 ou 409. A resposta de sucesso contém ID, nome e papel. Dados inválidos param antes do INSERT.

**Login.** ID de requisição → CSRF → filtro de formato do formulário → filtro de login do Spring → `AuthenticationManager` → consulta por e-mail e verificação BCrypt → rotação do ID, descarte da credencial, salvamento do contexto e 204. Na próxima requisição, `/me` usa o principal recuperado da sessão. Credenciais incorretas recebem 401 uniforme.

## Exercício PowerShell E2

Inicie o ServiceDesk com o perfil `local`. Use uma conta fictícia em banco de desenvolvimento. O `WebRequestSession` mantém os cookies entre as chamadas. O trecho usa PowerShell 7.

```powershell
$auth = 'http://127.0.0.1:8080/api/v1/auth'
$email = 'aprendiz-' + [Guid]::NewGuid().ToString('N') + '@example.invalid'
$password = Read-Host 'Senha fictícia com pelo menos 12 caracteres' -MaskInput
try {
    $csrf = Invoke-RestMethod "$auth/csrf" -SessionVariable browser
    $headers = @{ ($csrf.headerName) = $csrf.token }
    $body = @{ displayName = 'Pessoa de teste'; email = $email; password = $password } | ConvertTo-Json
    Invoke-RestMethod "$auth/register" -Method Post -WebSession $browser -Headers $headers `
        -ContentType 'application/json' -Body $body -StatusCodeVariable cadastro
    Invoke-RestMethod "$auth/login" -Method Post -WebSession $browser -Headers $headers `
        -ContentType 'application/x-www-form-urlencoded' -Body @{ email = $email; password = $password } `
        -StatusCodeVariable login | Out-Null
    $csrf = Invoke-RestMethod "$auth/csrf" -WebSession $browser
    $headers = @{ ($csrf.headerName) = $csrf.token }
    Invoke-RestMethod "$auth/me" -WebSession $browser
    Invoke-RestMethod "$auth/logout" -Method Post -WebSession $browser -Headers $headers `
        -StatusCodeVariable logout | Out-Null
    $problem = Invoke-RestMethod "$auth/me" -WebSession $browser -SkipHttpErrorCheck -StatusCodeVariable acesso
    "Cadastro $cadastro | login $login | logout $logout | acesso encerrado $acesso ($($problem.code))"
} finally {
    Remove-Variable password,body -ErrorAction SilentlyContinue
}
```

Resultado esperado: 201, 204, 204 e 401. Repita o logout usando o token anônimo obtido antes do login para observar o 403 enquanto a sessão autenticada ainda estiver válida. Depois refaça com o token atual. Não imprima o cookie ou o token.

**Sua alteração prática proposta.** Em uma branch local, acrescente ao teste de registro um caso para nome de exibição com um caractere de controle no meio. Confirme o 400 e a ausência da conta no PostgreSQL. Se quiser praticar a camada de erros, refine apenas a mensagem para essa restrição e descreva a mudança no commit. A participação fica registrada quando você executar o exercício.

## Participação prática E3

Leia o corpo de [`Ticket.open()`](../src/main/java/br/com/davidlopes/servicedesk/ticket/Ticket.java) e localize as invariantes. A fábrica recebe o UUID do solicitante autenticado, o UUID de uma categoria já consultada pelo serviço, texto validado, prioridade e o instante do servidor. Rejeita identificadores, prioridade ou instante nulos com `IllegalArgumentException`. Gera um UUID, fixa `OPEN`, mantém o responsável nulo e usa o mesmo instante nas duas datas. O construtor protegido sem argumentos permite que o JPA reconstrua objetos existentes. Hibernate administra a versão inicial. A existência da categoria é verificada no serviço e garantida pela FK.

```powershell
.\mvnw.cmd -B '-Dtest=TicketOpeningTest' test
```

O primeiro teste unitário confere ID, dados recebidos, estado, ausência de responsável e igualdade das datas. O segundo confere a rejeição de solicitante, categoria ou prioridade ausentes. Execute a suíte completa com o banco descartável descrito no [README](../README.md). Os testes de integração verificam `201`, `Location`, evento `CREATED` confirmado e rollback do chamado se o PostgreSQL rejeitar o evento. O teste de rollback observa o INSERT do evento no banco e consulta novamente em outra transação para comprovar que as duas gravações foram revertidas.

O controller valida o DTO e obtém o principal a partir da sessão. O serviço aplica a política de abertura, consulta a categoria e chama `Ticket.open()`. O repository escreve o chamado e depois o evento na mesma transação PostgreSQL. O controller envia 201 depois que a transação termina. Na leitura individual, a política combina o ID solicitado com o escopo do usuário na própria consulta JPA. A resposta contém projeções de conta com dois campos, ID e nome. [Spring Data JPA Specifications](https://docs.spring.io/spring-data/jpa/reference/jpa/specifications.html) · [Rollback no Spring](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html)

### Roteiro PowerShell para reproduzir a abertura

Encerre qualquer instância antiga, inicie o JAR atual com o perfil `local` e use um banco de desenvolvimento isolado. O trecho cria dois solicitantes fictícios, guarda os cookies em memória e exibe apenas IDs do exercício, categorias e códigos HTTP.

```powershell
$api = 'http://127.0.0.1:8080/api/v1'
function New-SolicitanteE3 {
    $email = [Guid]::NewGuid().ToString('N') + '@example.invalid'
    $password = [Guid]::NewGuid().ToString('N')
    $csrf = Invoke-RestMethod "$api/auth/csrf" -SessionVariable session
    $headers = @{ ($csrf.headerName) = $csrf.token }
    $body = @{ displayName = 'Solicitante fictício'; email = $email; password = $password } | ConvertTo-Json
    Invoke-RestMethod "$api/auth/register" -Method Post -WebSession $session -Headers $headers `
        -ContentType 'application/json' -Body $body | Out-Null
    Invoke-RestMethod "$api/auth/login" -Method Post -WebSession $session -Headers $headers `
        -ContentType 'application/x-www-form-urlencoded' -Body @{ email = $email; password = $password } | Out-Null
    return $session
}

$owner = New-SolicitanteE3
$csrf = Invoke-RestMethod "$api/auth/csrf" -WebSession $owner
$categories = Invoke-RestMethod "$api/categories" -WebSession $owner
$categories | Select-Object id, slug, name
$body = @{
    title = 'Acesso ao ambiente'
    description = 'A conta fictícia ficou sem acesso.'
    priority = 'HIGH'
    categoryId = ($categories | Where-Object slug -eq 'acesso').id
} | ConvertTo-Json
$opened = Invoke-RestMethod "$api/tickets" -Method Post -WebSession $owner -Headers @{ ($csrf.headerName) = $csrf.token } `
    -ContentType 'application/json' -Body $body -StatusCodeVariable openedStatus -ResponseHeadersVariable openedHeaders
$ticketId = $opened.id
if ($openedStatus -ne 201 -or $openedHeaders.Location[0] -ne "/api/v1/tickets/$ticketId") {
    throw 'Esperados HTTP 201 e Location do chamado criado.'
}
$ticket = Invoke-RestMethod "$api/tickets/$ticketId" -WebSession $owner -StatusCodeVariable ownStatus
$other = New-SolicitanteE3
$denied = Invoke-RestMethod "$api/tickets/$ticketId" -WebSession $other -SkipHttpErrorCheck -StatusCodeVariable otherStatus
if ($ownStatus -ne 200 -or $otherStatus -ne 404 -or $denied.code -ne 'NOT_FOUND') { throw 'Escopo inesperado.' }
"POST 201 | dono $ownStatus | outro solicitante $otherStatus | $($ticket.status) | $ticketId"
```

No mesmo PowerShell, configure `PGHOST`, `PGPORT`, `PGDATABASE` e `PGUSER` para o PostgreSQL de desenvolvimento. Use o cliente `psql` com prompt de senha. A consulta deve encontrar o chamado em `OPEN` sem responsável e uma linha de histórico `CREATED`.

```powershell
@'
SELECT id, requester_id, assignee_id, status, version
FROM tickets WHERE id = :'ticket_id';
SELECT ticket_id, actor_id, kind, to_status, created_at
FROM ticket_events WHERE ticket_id = :'ticket_id' ORDER BY id;
'@ | psql -X -W --set=ON_ERROR_STOP=1 --set="ticket_id=$ticketId" --file=-
```

## Participação prática E4

Siga `TicketController.list` até `TicketService.list`. O principal vem da sessão. Em `TicketAccessPolicy.visibleTo`, compare o predicado de igualdade do solicitante com o OR do técnico. Em `TicketFilters`, observe como critérios opcionais se juntam ao escopo com AND. Confira no [SQL observado](Consultas-E4.md#sql-capturado) onde esses predicados aparecem no SELECT e no COUNT. A projeção seleciona nove colunas. As consultas em lote acrescentam só os resumos do DTO. No PostgreSQL, os índices podem fornecer a ordenação ou reduzir a quantidade de linhas examinadas, dependendo do recorte.

**Exercício para David.** Em uma branch local, acrescente a `TicketListIT` um caso em que um técnico filtra por `CLOSED` e por um título compartilhado com um chamado encerrado de outro técnico. Insira ambos pela fixture existente. Verifique que o item do outro técnico fica de fora e que a contagem é 1. Repita a consulta como administrador e espere 2. Antes de rodar, explique onde o OR da visibilidade precisa ficar em relação aos dois filtros. Execute o caso em um PostgreSQL descartável com o roteiro nativo do README.

### Roteiro PowerShell da E4

Com PowerShell 7, compile o JAR, configure um PostgreSQL local descartável e [provisione um técnico e um administrador fictícios](Guia-Execucao-Local.md#provisionamento-local-de-técnicos-e-administradores). Inicie o JAR com `--spring.profiles.active=local` e execute da raiz do projeto:

```powershell
.\docs\scripts\demo-e4.ps1 -Origin http://127.0.0.1:8080 -ShowSample
```

Informe os e-mails fictícios e as senhas nos prompts, que ocultam a entrada das senhas. O roteiro cadastra dois solicitantes fictícios, abre quatro chamados e compara pesquisa, prioridade, paginação e escopo nas quatro sessões. `-ShowSample` imprime uma página fictícia retornada pela API em tempo real. As fixtures permanecem no banco descartável. A suíte de integração também coloca chamados atribuídos, resolvidos e encerrados diretamente na base para verificar os estados que ainda carecem de endpoints de escrita.

## Participação prática E5

Em uma branch local, leia `Ticket.assign` e escreva um teste que atribua um chamado e tente atribuí-lo novamente, com outro técnico e um horário posterior. Verifique que a tentativa falha e que responsável, estado e `updatedAt` da primeira atribuição continuam iguais. Execute `mvnw.cmd '-Dtest=TicketAssignmentTest' test`. Depois leia o teste HTTP repetido e explique por que chamar a mesma API duas vezes em sequência produz um conflito de estado ou 404, enquanto duas transações que leram a mesma versão produzem conflito de versão. [Conceitos, diagrama e SQL observado](Concorrencia-E5.md)

### Roteiro PowerShell da E5

Com PowerShell 7, configure um PostgreSQL local descartável. [Provisione duas contas técnicas e uma administrativa](Guia-Execucao-Local.md#provisionamento-local-de-técnicos-e-administradores). Inicie o JAR com `--spring.profiles.active=local` e rode da raiz do projeto:

```powershell
$id = .\docs\scripts\demo-e5.ps1 -Origin http://127.0.0.1:8080
```

O roteiro solicita e-mails e senhas fictícios, com entrada oculta para senhas, e cadastra o solicitante automaticamente. Depois confira o chamado e o histórico com o cliente PostgreSQL apontando para o mesmo banco. Configure `PGHOST`, `PGPORT`, `PGDATABASE` e `PGUSER` no terminal.

```powershell
@'
SELECT status, assignee_id, version, updated_at FROM tickets WHERE id = :'ticket_id';
SELECT kind, actor_id, assignee_id, from_status, to_status, created_at
FROM ticket_events WHERE ticket_id = :'ticket_id' ORDER BY id;
'@ | psql -X -W --set=ON_ERROR_STOP=1 --set="ticket_id=$id" --file=-
```

A corrida determinística usa a suíte `TicketAssignmentIT`, com o banco nativo descrito no README. O roteiro do JAR demonstra o fluxo sequencial e o efeito da atribuição sobre a visibilidade.

## Participação prática E6

Leia `Ticket.close` e localize a invariante de origem `RESOLVED`. Em uma branch local, acrescente a `TicketTransitionTest` um teste que tente fechar um chamado `OPEN`, depois comprove que ele ainda pode ser atribuído, resolvido e fechado na ordem válida. Antes de executar, explique por que o primeiro comando falha e por que o timestamp continua intacto nessa tentativa. Depois preveja as respostas para um solicitante titular que tenta resolver e que tenta encerrar um chamado `IN_PROGRESS`. Verifique a diferença no controller ou na suíte HTTP. [Máquina de estados e evidências](Fluxo-E6.md)

```powershell
.\mvnw.cmd '-Dtest=TicketTransitionTest' test
```

### Roteiro PowerShell da E6

No PowerShell 7, configure um PostgreSQL local descartável, faça o build e [provisione um técnico e um admin fictícios](Guia-Execucao-Local.md#provisionamento-local-de-técnicos-e-administradores). Inicie o JAR com `--spring.profiles.active=local` e execute da raiz do projeto. O script cadastra o solicitante e pede as senhas dos dois perfis com entrada oculta.

```powershell
$id = .\docs\scripts\demo-e6.ps1 -Origin http://127.0.0.1:8080 -ShowHistory
```

No mesmo banco, a consulta abaixo permite conferir o estado `CLOSED`, a versão 3 e a sequência de eventos em outra conexão. Configure `PGHOST`, `PGPORT`, `PGDATABASE` e `PGUSER` no terminal.

```powershell
@'
SELECT status, assignee_id, version, updated_at FROM tickets WHERE id=:'ticket_id';
SELECT id, kind, actor_id, assignee_id, from_status, to_status, created_at
FROM ticket_events WHERE ticket_id=:'ticket_id' ORDER BY id;
'@ | psql -X -W --set=ON_ERROR_STOP=1 --set="ticket_id=$id" --file=-
```

## Participação prática E7

Leia a FK composta em `V3__comments.sql`. Em uma branch local, acrescente um caso a `CommentSchemaIT` que tente usar um comentário válido de um chamado como referência de evento em outro. Em seguida consulte os dois históricos para verificar que o erro `23503` não acrescentou evento em nenhum deles. Explique por que a referência simples a `comments.id` aceitaria o par errado. O [estudo da E7](Integridade-E7.md) também oferece um caminho para explicar a versão da raiz, o conflito no commit e a visão de snapshot.

### Roteiro PowerShell da E7

Com PowerShell 7 e PostgreSQL local descartável, faça o build e [provisione dois técnicos fictícios](Guia-Execucao-Local.md#provisionamento-local-de-técnicos-e-administradores). Inicie o JAR com o perfil `local`. O roteiro cadastra dois solicitantes e pede as senhas dos técnicos com entrada oculta.

```powershell
$id = .\docs\scripts\demo-e7.ps1 -Origin http://127.0.0.1:8080 -ShowHistory
```

Configure `PGHOST`, `PGPORT`, `PGDATABASE` e `PGUSER` para o mesmo banco. A consulta independente confere a versão, os comentários e cada referência do histórico.

```powershell
@'
SELECT status, version FROM tickets WHERE id=:'ticket_id';
SELECT id, author_id, created_at FROM comments WHERE ticket_id=:'ticket_id' ORDER BY created_at,id;
SELECT id, kind, actor_id, comment_id, created_at
FROM ticket_events WHERE ticket_id=:'ticket_id' ORDER BY id;
'@ | psql -X -W --set=ON_ERROR_STOP=1 --set="ticket_id=$id" --file=-
```

## Entrevista E8

| Pergunta | Código para explicar | Exercício |
| --- | --- | --- |
| Por que identity, ticket e category são módulos de um monólito? | [Arquitetura](Arquitetura-ServiceDesk.md) | Desenhe as dependências e indique onde uma transação começa. |
| Como Spring Security, a sessão e o CSRF chegam até o controller? | [SecurityConfig](../src/main/java/br/com/davidlopes/servicedesk/config/SecurityConfig.java) | Use o Swagger para renovar o token após login e confira 401 depois de logout. |
| Onde JPA termina e onde PostgreSQL decide o conflito? | [TicketService](../src/main/java/br/com/davidlopes/servicedesk/ticket/TicketService.java) · [TicketAssignmentIT](../src/test/java/br/com/davidlopes/servicedesk/TicketAssignmentIT.java) | Reproduza um 200 e um 409. Localize `WHERE id=? AND version=?` no SQL. |
| Por que Flyway e Testcontainers usam o mesmo tipo de banco do runtime? | [Migrations](../src/main/resources/db/migration/) · [PostgresIntegrationTest](../src/test/java/br/com/davidlopes/servicedesk/PostgresIntegrationTest.java) | Explique como o teste simula upgrade V2 → V3 e por que precisa das constraints reais. |
| O que o Dockerfile, o healthcheck e a CI verificam? | [Dockerfile](../Dockerfile) · [Workflow](../.github/workflows/ci.yml) | Aponte as etapas que validam processo, banco, volume e regressão e quais ainda aguardam Docker. |
| Como o OpenAPI exportado acompanha a implementação? | [OpenApiIT](../src/test/java/br/com/davidlopes/servicedesk/OpenApiIT.java) | Altere em uma branch uma descrição OpenAPI, observe a comparação falhar, regenere e revise o diff. |

**Demonstração curta.** Mostre a fila, assuma o chamado e percorra comentário, resolução, encerramento e histórico com os perfis corretos. Mostre depois a saída do teste concorrente, separando o HTTP 409 do rollback no banco. [Roteiro e testes](Execucao-E8.md)

## Participação prática M1

Com o JAR e o perfil `local,demo-local`, entre como solicitante e abra um chamado. Nas ferramentas de desenvolvedor, confira a ordem `GET /auth/csrf`, login 204, CSRF renovado e `GET /auth/me`. Abra o chamado em outro contexto como técnico, assuma-o e retorne à tela do solicitante. Compare as ações renderizadas com `ticketActions` e com as respostas do servidor.

Em uma branch de exercício, acrescente à listagem um filtro com valor inicial vindo da URL. Escreva primeiro um teste que comprove que o estado da tela reinicia a página quando o filtro muda. Use dois contextos para explicar por que a interface precisa atualizar consultas após um 409 e por que repetir a mutação automaticamente seria incorreto. Mostre no painel de rede uma leitura atualizada e verifique que nenhuma outra escrita apareceu. [Roteiro de execução](Frontend-Integration.md)
