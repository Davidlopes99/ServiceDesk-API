# Integração de um cliente React e TypeScript

Use a mesma origem do backend e derive os tipos do [OpenAPI exportado](openapi.json). A API permanece responsável pela autorização. O cliente pode ocultar ações que não se aplicam ao perfil e estado para facilitar o uso.

| Área | Métodos e rotas sob `/api/v1` | Tipos necessários |
| --- | --- | --- |
| Sessão | GET `/auth/csrf` e `/auth/me`. POST `/auth/register`, `/auth/login` e `/auth/logout` | Token e nome do cabeçalho, cadastro, formulário de login, resumo da conta e papel |
| Referência | GET `/categories` | UUID, slug e nome |
| Chamados | GET/POST `/tickets` e GET `/tickets/{ticketId}` | Criação, item resumido, detalhe, prioridade, estado e paginação |
| Operações | POST `/tickets/{ticketId}/assignments` e `/transitions` | Corpo vazio para técnico, UUID do responsável para admin, destino `RESOLVED` ou `CLOSED` |
| Conversa e histórico | GET/POST `/tickets/{ticketId}/comments` e GET `/tickets/{ticketId}/history` | Comentário, resumo do autor, evento com `commentId` quando aplicável, paginação |

## Sessão e formulários

O navegador mantém `JSESSIONID` HttpOnly e o envia na mesma origem. Para chamadas `fetch`, use rotas relativas e `credentials: "same-origin"`. Obtenha o token em GET `/auth/csrf`, guarde em memória e use o cabeçalho retornado nas mutações. Envie login com `URLSearchParams` e `application/x-www-form-urlencoded`. As outras escritas usam JSON, com logout sem corpo. Depois do login, busque outro token da nova sessão e consulte `/auth/me`. No logout, descarte a conta, o token e os caches privados. Depois de 401, solicite login e recrie a sessão.

Use os limites do contrato para feedback de formulário. Leia `code`, `errors` e `requestId` de `application/problem+json`. Mostre mensagens de campo quando presentes. Em 403 por CSRF, renove o token e deixe o usuário decidir se reenvia. Se a ação for proibida, mostre a mensagem correspondente. Em 404, mostre a mensagem de recurso indisponível. Em 409, leia o estado atual e atualize as ações disponíveis. Evite repetir mutações automaticamente. Um erro 500 deve mostrar mensagem genérica e, se útil ao suporte, o ID de correlação.

## Estado, ações e cache

O fluxo segue `OPEN → IN_PROGRESS → RESOLVED → CLOSED`. Solicitante titular pode abrir, comentar até a resolução e encerrar quando resolvido. Técnico vê fila aberta e chamados atribuídos a ele, podendo assumir para si, comentar quando responsável e resolver. Admin vê todos, atribui a técnicos, resolve, encerra e comenta antes do encerramento. O backend revalida cada ação.

Use `items`, `page`, `size`, `totalItems` e `totalPages`. Página inicia em 0, com 20 itens padrão, até 50 e offset de até 10.000. Reinicie a busca em página 0 quando mudar filtros. Após mutações, invalide detalhe, fila ou listagem, comentários e histórico do chamado. Depois de uma atribuição o resultado pode desaparecer para outro técnico. Trate 404 em recargas. Exiba comentários como texto com `<p>{comment.body}</p>` no React.
