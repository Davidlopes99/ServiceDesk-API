# Contrato REST do ServiceDesk API

## Convenções

O [contrato OpenAPI exportado](openapi.json) é gerado pelo Springdoc na aplicação em execução. Use o [roteiro de Swagger](Execucao-E8.md#swagger-no-navegador) para reproduzir sessão e CSRF. A API rejeita chaves JSON duplicadas e documentos concatenados.

Prefixo `/api/v1`. JSON UTF-8, com exceção do formulário de login e das respostas sem corpo. Identificadores de recurso são UUID. Datas usam ISO 8601 em UTC. JSON malformado, UUID inválido, parâmetros desconhecidos no esquema de escrita e validação de entrada devolvem 400. Mídia de requisição incompatível devolve 415. Usar DTOs com campos permitidos e recusar campos extras em mutações. Dinâmica de sessão e CSRF seguem a [arquitetura](Arquitetura-ServiceDesk.md).

Papel ou ação proibida em recurso visível retorna 403. Acesso direto a chamado ausente ou fora do escopo retorna 404 com mensagem igual. Sessão ausente ou login incorreto retorna 401. Em endpoints autenticados sem sessão, a autenticação tem precedência no contrato. Em login ou cadastro, CSRF incorreto retorna 403 mesmo sem sessão autenticada. Regras de negócio incompatíveis com a situação atual retornam 409. Em escritas autenticadas, usar token CSRF válido antes de testar autorização por recurso.

## Endpoints previstos

Os cinco endpoints de `/auth` e o health estão implementados. A E3 disponibiliza consulta de categorias, abertura por POST e consulta individual dentro do escopo de visibilidade. A E4 disponibiliza a listagem paginada no mesmo escopo. A E5 disponibiliza a primeira atribuição de um chamado aberto. A E6 disponibiliza resolução, encerramento e consulta do histórico. Para o login, informe somente `email` e `password` no corpo de formulário. Credenciais na query string, campos extra e campos repetidos são rejeitados. Respostas de login e logout bem-sucedidos têm corpo vazio. Um erro de cadastro por e-mail duplicado usa `EMAIL_UNAVAILABLE`. Um erro de token CSRF usa `INVALID_CSRF_TOKEN`.

| Método e caminho | Acesso | Entrada | Sucesso | Erros esperados |
| --- | --- | --- | --- | --- |
| GET `/auth/csrf` | Público | — | 200, `{headerName,token}`, sem cache | 500 |
| POST `/auth/register` | Público, quando cadastro estiver habilitado | `{displayName,email,password}` | 201, `{id,displayName,role}`, sem login automático | 400, 403, 409 e-mail já cadastrado, 415 |
| POST `/auth/login` | Público com CSRF | Form URL-encoded `email` e `password` | 204, cookie de sessão | 400 campos ausentes/inválidos, 401 credenciais inválidas, 403 CSRF, 415 |
| POST `/auth/logout` | Autenticado com CSRF | — | 204, sessão invalidada | 401, 403 |
| GET `/auth/me` | Autenticado | — | 200, `{id,displayName,role}` | 401 |
| GET `/administration/technicians` | ADMIN | `q`, `page`, `size` opcionais | 200, página de {id,displayName}, sem cache | 400, 401, 403 |
| GET `/categories` | Autenticado | — | 200, lista `[{id,slug,name}]` | 401 |
| POST `/tickets` | Solicitante | `{title,description,priority,categoryId}` | 201, `Location` e detalhe | 400, 401, 403, 404 categoria inexistente, 415 |
| GET `/tickets` | Autenticado | `page`, `size`, `q`, `status`, `priority`, `categoryId` opcionais | 200, lista paginada dentro do escopo | 400, 401 |
| GET `/tickets/{ticketId}` | Autenticado com visibilidade | — | 200, detalhe | 400, 401, 404 |
| POST `/tickets/{ticketId}/assignments` | Técnico para si ou admin indicando técnico, com sessão e CSRF | `{}` para técnico ou `{assigneeId}` para admin | 200, detalhe atualizado após commit | 400, 401, 403, 404, 409, 415, 500 |
| POST `/tickets/{ticketId}/transitions` | Responsável ou admin para resolver. Solicitante titular ou admin para encerrar. Sessão e CSRF obrigatórios. | `{targetStatus}` | 200, detalhe após commit | 400, 401, 403, 404, 409, 415, 500 |
| GET `/tickets/{ticketId}/comments` | Autenticado com visibilidade | `page`, `size` | 200, lista paginada | 400, 401, 404 |
| POST `/tickets/{ticketId}/comments` | Solicitante titular, técnico responsável ou admin, com sessão e CSRF | `{body}` | 201, comentário após commit | 400, 401, 403, 404, 409, 415, 500 |
| GET `/tickets/{ticketId}/history` | Autenticado com visibilidade | `page`, `size` | 200, eventos paginados | 400, 401, 404 |
| GET `/actuator/health` | Público, fora do prefixo | — | 200, `{"status":"UP"}` | 503 indisponível, com estado resumido |

CSRF 403, mídia 415 e 500 genérico são transversais onde aplicáveis. O Spring Security exige handlers dedicados para uniformizar 401 e 403. Para o login, um filtro simples de validação do formulário antes da autenticação traduz campos ausentes ou mídia incompatível para 400/415. Senhas erradas e contas desconhecidas recebem a mesma resposta 401.

### Respostas observadas na execução local da E2

Com cookie da sessão anônima, token CSRF no cabeçalho e JSON com `displayName`, `email` e `password`, `POST /api/v1/auth/register` respondeu **201** para a conta fictícia:

```json
{"id":"947b3722-b495-4cd1-8a03-9155b44aaa82","displayName":"Pessoa de teste","role":"REQUESTER"}
```

`POST /api/v1/auth/login` aceitou o e-mail e a senha no formulário URL-encoded e devolveu **204**. Depois de solicitar um token novo, `GET /api/v1/auth/me` retornou **200**. O logout com o novo token devolveu **204**. A consulta seguinte a `/me` devolveu **401**, com esta resposta Problem Details:

```json
{
  "detail": "Entre com sua conta para continuar.",
  "instance": "/api/v1/auth/me",
  "status": 401,
  "title": "Autenticação necessária",
  "type": "urn:servicedesk:problem:authentication-required",
  "code": "AUTHENTICATION_REQUIRED",
  "requestId": "38e3008d-186e-4f4f-9243-8b911fe628f0"
}
```

### Campos, autorização e paginação

- `displayName` contém 2–80 caracteres, e-mail válido de até 254 caracteres, normalizado com trim e minúsculas independentes de locale. Senha de pelo menos 12 caracteres e no máximo 72 bytes UTF-8 no BCrypt. Nome, título, descrição e comentário são normalizados nas bordas. Senha é usada como enviada.
- Título de 5–120 caracteres, descrição de 10–4.000 e comentário de 1–2.000. Campos de prioridade e estado usam os enums da [especificação](Especificacao-ServiceDesk.md).
- `page` começa em 0. `size` padrão 20 e máximo 50. Fixar offset máximo de 10.000 para limitar consultas. `q` usa de 2 a 100 caracteres quando fornecido. Filtros combinam com AND. Páginas fora dos resultados devolvem 200 com lista vazia. Categoria ausente no filtro devolve lista vazia. Categoria ausente na criação devolve 404.
- O admin recebe 400 se omitir `assigneeId` ou escolher conta existente que não é técnica. ID de conta ausente retorna 404 genérico. Técnico que informa um responsável no corpo recebe 400. Atribuir um chamado visível cujo estado mudou, repetir uma transição ou comentar em chamado encerrado retorna 409, desde que a ação esteja autorizada.
- Detalhe de chamado expõe `id,title,description,priority,status,category,requester,assignee,createdAt,updatedAt`. Lista omite descrição e retorna `{items,page,size,totalItems,totalPages}`. `requester`, `assignee` e `actor` são resumos com `id` e `displayName`, sem e-mail ou credenciais. Eventos incluem `kind`, data, ator e campos pertinentes. Comentário expõe `id,author,body,createdAt`. O texto deve ser interpretado como texto simples por futuros clientes.

### Listagem de chamados E4

`GET /api/v1/tickets` usa exclusivamente a identidade da sessão. O solicitante vê seus chamados. O técnico vê a fila `OPEN` sem responsável e os chamados atribuídos a ele em qualquer estado. O administrador vê todos. A regra também vale para o detalhe. Sem sessão, a resposta é 401.

| Parâmetro | Regra |
| --- | --- |
| `page` | Inteiro a partir de 0. Padrão 0. |
| `size` | Inteiro de 1 a 50. Padrão 20. O produto `page × size` pode chegar a 10.000. |
| `q` | 2 a 100 caracteres quando enviado. Busca literal por trecho do título, indiferente a maiúsculas e minúsculas e sensível a acentos. `%`, `_` e `!` são literais. |
| `status` | `OPEN`, `IN_PROGRESS`, `RESOLVED` ou `CLOSED`. |
| `priority` | `LOW`, `MEDIUM` ou `HIGH`. |
| `categoryId` | UUID da categoria. Um UUID válido sem categoria correspondente resulta em lista vazia. |

Os filtros se combinam com AND. Entradas inválidas retornam 400 com Problem Details e erros de campo. O banco ordena por `createdAt DESC, id DESC` e calcula `totalItems` e `totalPages` dentro do recorte autorizado. Uma página sem itens responde 200 com os totais do recorte. O desempate é estável em um conjunto estático. Alterações entre requisições podem deslocar registros entre páginas por causa do offset.

Cada item contém `id`, `title`, `priority`, `status`, `category` (`id`, `slug`, `name`), `requester` (`id`, `displayName`), `assignee` (mesmo resumo ou `null`), `createdAt` e `updatedAt`. Veja a [resposta observada no JAR](Consultas-E4.md#demonstração-no-jar).

### Consultas observadas na E3

Com uma sessão autenticada, `GET /api/v1/categories` retornou 200 com Acesso, Equipamento e Software nessa ordem. O primeiro objeto foi:

```json
{"id":"3f5a152d-60e1-4fb1-8ef9-3f206ab1082b","slug":"acesso","name":"Acesso"}
```

`GET /api/v1/tickets/42214f14-51e1-4b5c-a7f3-aa3f925ed379` retornou 200 para o dono, usando um registro fictício inserido via SQL para testar a leitura. O detalhe abaixo é a resposta observada.

```json
{
  "id": "42214f14-51e1-4b5c-a7f3-aa3f925ed379",
  "title": "Chamado de teste",
  "description": "Uma conta de teste perdeu acesso.",
  "priority": "HIGH",
  "status": "OPEN",
  "category": {"id": "3f5a152d-60e1-4fb1-8ef9-3f206ab1082b", "slug": "acesso", "name": "Acesso"},
  "requester": {"id": "7c40ee81-eaae-4d44-b8e2-e16c149ba4a4", "displayName": "Solicitante fictício"},
  "assignee": null,
  "createdAt": "2026-12-13T17:34:05.341296Z",
  "updatedAt": "2026-12-13T17:34:05.341296Z"
}
```

Outro solicitante recebeu 404 para o mesmo ID.

```json
{
  "detail": "O recurso solicitado está indisponível.",
  "instance": "/api/v1/tickets/42214f14-51e1-4b5c-a7f3-aa3f925ed379",
  "status": 404,
  "title": "Recurso inexistente",
  "type": "urn:servicedesk:problem:not-found",
  "code": "NOT_FOUND",
  "requestId": "45d7a032-9244-4885-a68d-00d43a87e8db"
}
```

### Abertura verificada no JAR

```http
POST /api/v1/tickets
Content-Type: application/json

{"title":"Acesso ao ambiente","description":"Uma conta de teste perdeu acesso.","priority":"HIGH","categoryId":"3f5a152d-60e1-4fb1-8ef9-3f206ab1082b"}
```

A requisição foi executada com uma conta fictícia autenticada e token CSRF. O JAR respondeu 201 com `Location: /api/v1/tickets/b3d9dd1e-2f44-42d9-a715-3f8d8379697f`.

```json
{
  "id": "b3d9dd1e-2f44-42d9-a715-3f8d8379697f",
  "title": "Acesso ao ambiente",
  "description": "Uma conta de teste perdeu acesso.",
  "priority": "HIGH",
  "status": "OPEN",
  "category": {"id": "3f5a152d-60e1-4fb1-8ef9-3f206ab1082b", "slug": "acesso", "name": "Acesso"},
  "requester": {"id": "27015443-2e04-4fe6-8a5d-096b8c133819", "displayName": "Solicitante fictício"},
  "assignee": null,
  "createdAt": "2026-12-13T17:39:44.743814400Z",
  "updatedAt": "2026-12-13T17:39:44.743814400Z"
}
```

O solicitante consultou o chamado criado com HTTP 200. Outro solicitante recebeu 404 com `NOT_FOUND`. A consulta SQL encontrou um único evento `CREATED`, com o mesmo solicitante como ator e a mesma data de criação persistida.

Resposta 400 para título vazio com `Content-Type: application/problem+json`.

```json
{
  "type": "urn:servicedesk:problem:validation",
  "title": "Entrada inválida",
  "status": 400,
  "detail": "Revise os campos indicados.",
  "instance": "/api/v1/tickets",
  "code": "VALIDATION_ERROR",
  "requestId": "8f737794-277c-4516-8f34-b75fca96e035",
  "errors": [{"field": "title", "code": "SIZE", "message": "Informe de 5 a 120 caracteres."}]
}
```

Resposta 409 para as duas atribuições válidas que começaram com a mesma versão. Este é o corpo da requisição perdedora.

```json
{
  "type": "urn:servicedesk:problem:ticket-conflict",
  "title": "Conflito no chamado",
  "status": 409,
  "detail": "O chamado mudou durante a operação. Atualize a consulta e tente novamente se a ação ainda estiver disponível.",
  "instance": "/api/v1/tickets/cd20cc11-9a54-4674-ae3c-b7d3e1116005/assignments",
  "code": "TICKET_VERSION_CONFLICT",
  "requestId": "5d2fefdd-94b8-4040-af21-20c4794042da"
}
```

`TICKET_STATE_CONFLICT` diferencia conflito de regra no estado já conhecido. `EMAIL_UNAVAILABLE` identifica a colisão de cadastro, com mensagem curta. Essa resposta informa indisponibilidade do e-mail e deve ser reavaliada antes de habilitar cadastro público. Erros omitem SQL, stack traces, campos rejeitados com valores sensíveis e identidade do outro técnico. [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457.html)

### Transições e histórico E6

`POST /api/v1/tickets/{ticketId}/transitions` recebe JSON com um único campo obrigatório, `targetStatus`, com valor `RESOLVED` ou `CLOSED`. Sessão ausente devolve 401 e CSRF inválido devolve 403 antes da validação do corpo. Corpo inválido ou campo desconhecido devolve 400. Com a entrada válida, o chamado ausente ou invisível devolve o mesmo 404. Em chamado visível, a ação proibida devolve 403 antes da verificação do estado. Um comando permitido em estado incompatível devolve 409 `TICKET_STATE_CONFLICT`. Uma atualização que perde a disputa pela versão devolve 409 `TICKET_VERSION_CONFLICT`.

`GET /api/v1/tickets/{ticketId}/history` exige sessão e usa o mesmo escopo do detalhe. A resposta segue `{items,page,size,totalItems,totalPages}` com limites da listagem de chamados. Os eventos pertencem ao chamado consultado e são ordenados por `id` crescente. Cada item contém `id`, `kind`, `createdAt`, `actor`, `fromStatus`, `toStatus` e `assignee`. Contas usam resumos com `id` e `displayName`. Em `CREATED`, `fromStatus` e `assignee` são nulos. Em `STATUS_CHANGED`, `assignee` é nulo. O técnico designado aparece no evento `ASSIGNED`. [Resposta observada no JAR](Fluxo-E6.md#demonstração-no-jar)

### Comentários E7

`POST /api/v1/tickets/{ticketId}/comments` recebe um objeto JSON somente com `body`, texto obrigatório de 1 a 2.000 caracteres Unicode após remover espaços nas bordas. A API rejeita conteúdo vazio, caracteres nulos, valores que não são texto e campos extras. Autor vem da sessão, o caminho determina o chamado e o servidor define ID e data. O comentário é tratado como texto simples. Um cliente futuro deve usar uma operação de inserção de texto no DOM.

O solicitante titular e o administrador podem comentar em `OPEN`, `IN_PROGRESS` e `RESOLVED`. O técnico pode comentar em chamados atribuídos a ele. Na fila aberta sem responsável, pode ler e recebe 403 ao tentar comentar. Chamado invisível ou inexistente devolve 404. Tentativa autorizada em `CLOSED` devolve 409 `TICKET_STATE_CONFLICT`. Se o encerramento vencer uma disputa pela versão, a tentativa concorrente devolve 409 `TICKET_VERSION_CONFLICT`.

O POST retorna 201 com `{id,author,body,createdAt}`, em que `author` tem `id` e `displayName`. O GET retorna `{items,page,size,totalItems,totalPages}` com esses itens, sob a mesma visibilidade do detalhe. A paginação usa os limites da E4 e ordena por `createdAt ASC, id ASC`. Chamados recém-atribuídos são avaliados com os dados da mesma visão transacional da autorização.

O histórico acrescenta o tipo `COMMENT_ADDED` com `commentId`, ator e data. Os campos `fromStatus`, `toStatus` e `assignee` são nulos nesse tipo. Eventos anteriores preservam a forma da resposta e o histórico não duplica o texto do comentário. [Respostas observadas no JAR](Integridade-E7.md#demonstração-no-jar)

## Fluxo de atendimento

```mermaid
flowchart TD
    A["Solicitante busca token CSRF e cadastra conta"] --> B["Login cria sessão autenticada"]
    B --> C["Obtém novo token CSRF"]
    C --> D["Abre chamado"]
    D --> E["Transação grava chamado OPEN e evento CREATED"]
    E --> F["Técnico vê na fila e assume"]
    F --> G["Chamado em atendimento · responsáveis autorizados interagem"]
    G --> H["Técnico responsável resolve"]
    H --> I["Solicitante titular confirma o encerramento"]
    I --> J["Chamado encerrado · consulta e histórico disponíveis"]
```

### Atribuição concorrente

Envie `Content-Type: application/json`. Para um técnico, somente `{}` é válido e o responsável vem da sessão. Para um admin, envie apenas `assigneeId` com o UUID de um técnico. Campo desconhecido, JSON fora do formato, UUID inválido, `null`, ausência de ID para admin ou conta existente de outro papel devolvem 400. UUID de conta ausente, chamado inexistente ou fora da visibilidade devolvem 404. Solicitante autenticado com CSRF válido recebe 403 se o chamado estiver visível.

O sucesso responde 200 com o detalhe em `IN_PROGRESS` e o resumo do técnico. O titular, o responsável e o admin continuam vendo o chamado. Os demais técnicos perdem o acesso na listagem e no detalhe. O evento `ASSIGNED` registra o ator autenticado, o responsável, o estado anterior `OPEN`, o novo estado e o mesmo instante de `updatedAt`.

Um chamado visível já atribuído devolve `TICKET_STATE_CONFLICT`. Uma requisição que começou com a versão anterior e perdeu a atualização devolve `TICKET_VERSION_CONFLICT`, mesmo que naquele momento já tenha perdido visibilidade. A nova solicitação de um técnico sem visibilidade devolve 404. Os dois conflitos usam o tipo `urn:servicedesk:problem:ticket-conflict` e omitem a identidade do vencedor. [Evidências de concorrência e rollback](Concorrencia-E5.md)

```mermaid
sequenceDiagram
    participant C as Técnico
    participant A as API
    participant S as Serviço de chamados
    participant D as PostgreSQL
    C->>A: POST /tickets/{id}/assignments com sessão e CSRF
    A->>S: Identidade autenticada e identificador do chamado
    S->>D: Lê chamado visível no início da transação
    S->>S: Valida perfil, destino e estado OPEN
    S->>D: Atualiza com a versão lida e grava evento
    alt Commit bem-sucedido
        S-->>A: Detalhe confirmado
        A-->>C: 200
    else Conflito otimista
        D-->>S: Transação revertida
        A-->>C: 409 com Problem Details
    end
```
