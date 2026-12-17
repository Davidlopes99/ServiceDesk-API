# Interface ServiceDesk

O Playwright agora configura projetos Chromium, Firefox e WebKit. O guia M1C descreve o que foi verificado em cada motor e as etapas ainda sujeitas a aprovação. [Validação M1C](M1C.md)

## Executar localmente

Use Java 21, Node 24+ e PostgreSQL 17.12. Para o ambiente básico com Docker, configure a senha do banco no arquivo `.env` ignorado pelo Git e execute `docker compose up --build`. A interface e API ficam em [http://127.0.0.1:8080](http://127.0.0.1:8080). O navegador precisa acessar apenas essa origem. O Compose usa o perfil `local` e permite criar contas de solicitante pelo cadastro.

Para desenvolvimento sem Docker, configure `SERVICEDESK_DB_URL`, `SERVICEDESK_DB_USER` e `SERVICEDESK_DB_PASSWORD` para um banco PostgreSQL local descartável. Execute os comandos a seguir com PowerShell na raiz do repositório.

```powershell
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run build
.\mvnw.cmd -B -Pfrontend -DskipTests package
java -jar target/servicedesk-api.jar --spring.profiles.active=local
```

Em outra janela, `npm.cmd --prefix frontend run dev` ativa o Vite em [http://127.0.0.1:5173](http://127.0.0.1:5173). O Vite encaminha `/api/`, `/app-config.json` e `/actuator/` ao backend em loopback. Se o backend usar outra porta local, defina `SERVICEDESK_VITE_TARGET` antes do Vite. O Maven sem `-Pfrontend` compila o backend sem depender de Node. Use `clean` ao trocar entre os modos para remover recursos de uma compilação anterior.

### Contas fictícias

No banco descartável, leia a senha com `$env:SERVICEDESK_DEMO_PASSWORD = Read-Host 'Senha nova da demonstração local' -MaskInput` e inicie o JAR com `--spring.profiles.active=local,demo-local`. São 12 caracteres no mínimo e 72 bytes UTF-8 no máximo. A senha é usada apenas na criação inicial e fica no ambiente do processo. O esquema `servicedesk_demo` e seus dados ficam separados, com sinalização de demonstração na interface.

| Papel | Contas |
| --- | --- |
| Solicitante | `requester-one@servicedesk.invalid`, `requester-two@servicedesk.invalid` |
| Técnico | `technician-one@servicedesk.invalid`, `technician-two@servicedesk.invalid` |
| Administrador | `administrator@servicedesk.invalid` |

Cada conta entra pelo fluxo real. Para exercitar a atribuição administrativa, entre com o técnico em outro contexto de navegador e obtenha o próprio `id` em `/api/v1/auth/me`. A interface pede esse UUID porque o backend atual oferece atribuição, sem um endpoint de busca de técnicos.

## Design e estrutura

- `src/styles.css` contém tokens dos dois temas, estados semânticos, escala de layout, foco e adaptações da tabela. A interface usa fontes do sistema e ícones Lucide empacotados com os demais assets.
- `main.tsx`, `layout.tsx`, `shared.tsx` e `i18n.ts` definem navegação, componentes comuns e mensagens em português e inglês. Apenas idioma e tema usam armazenamento local.
- `api.ts` implementa o cliente HTTP. `session.tsx` gerencia estado e limpa consultas privadas quando a conta muda. `auth.tsx` contém login e cadastro. `tickets.tsx` contém visão geral, listagem e abertura. `detail.tsx` reúne descrição, ações, comentários e histórico.
- `types.ts` reflete os DTOs observados e as regras de exibição. Os tipos são mantidos manualmente porque vários esquemas de resposta no OpenAPI não marcam campos sempre presentes nem a nulabilidade observada no JSON. A CI compara o contrato original e executa a interface contra as respostas reais.
- A fila técnica usa filtros do servidor. A visão **Atribuídos a mim** oferece estados a partir de `IN_PROGRESS`, pois o recorte do backend só mostra a esse técnico chamados abertos sem responsável ou chamados atribuídos à sua conta. Assim cada recorte continua paginado pelo PostgreSQL.
- O JAR serve apenas caminhos conhecidos do navegador e assets com hash sob `/ui-assets/`. HTML é revalidado e os assets são imutáveis em cache. `/app-config.json` expõe os dois indicadores públicos de configuração, com `no-store`. API, Swagger e Actuator usam seus próprios mapeamentos.

### Testes

`npm --prefix frontend run typecheck`, `npm --prefix frontend test` e `npm --prefix frontend run build` verificam o cliente. Para o smoke Playwright, configure `SERVICEDESK_E2E_URL` e passe ao processo `SERVICEDESK_E2E_PASSWORD`, a senha das contas de demo técnico e administrador. No Windows, `SERVICEDESK_E2E_CHANNEL=msedge` permite usar o Edge instalado. Em Linux, use `npx playwright install chromium` dentro de `frontend/`. Execute `npm --prefix frontend run smoke`. Use exclusivamente um banco descartável, pois o teste cadastra uma conta e grava um chamado e histórico. Se definir `SERVICEDESK_E2E_SHOTS`, as capturas serão gravadas nessa pasta, com dados de teste.

### Validação de M1A e M1B

- Node 26.14.0 e npm 11.21.3 foram usados localmente. A CI e a imagem usam a série Node 24. O lockfile registra React 19.3.1, TypeScript 7.0.2, Vite 8.4.4, React Router 8.5.4, TanStack Query 5.108.7, Lucide React 1.92.0, Vitest 5.1.2, Testing Library 16.3.3, Playwright 1.66.0 e axe 4.14.1.
- React, Vite, React Router, TanStack Query, Vitest e Testing Library usam MIT. Lucide usa ISC, TypeScript e Playwright usam Apache-2.0, e axe usa MPL-2.0 como dependência de teste. A licença do repositório segue aguardando decisão. `npm audit` retornou zero avisos na verificação e Gitleaks não sinalizou os arquivos preparados para envio.
- No Windows, passaram 8 testes Vitest e a regressão Java de 17 testes unitários e 75 de integração no PostgreSQL 17.12 nativo. O Edge executou cadastro, validação de confirmação de senha, login, abertura, reload da rota, comentário, fila e busca, atribuição administrativa, resolução por técnico e encerramento pelo titular com confirmação e foco devolvido. O navegador verificou status 404 JSON para rota desconhecida da API, cache de HTML e assets, health, Swagger local e ausência de erros inesperados no console.
- A revisão mediu ausência de overflow horizontal no detalhe em 320, 390, 768, 1280, 1440 e 1920 px, e verificou o menu e a fila em 390 px. O axe passou no login e no detalhe nos temas claro e escuro. As 11 capturas locais usam contas e registros fictícios do PostgreSQL.
- Em uma execução suplementar com banco descartável, 11 criações responderam 201. A interface mostrou 10 itens na primeira página e 1 na segunda. Ao assumir pela interface, o técnico enviou `{}` e recebeu 200 com sua conta como responsável. O segundo técnico recebeu 404 no detalhe e viu o retorno à fila.
- Uma execução com três sessões confirmou também o caso em que a tela já estava aberta. Um técnico recebeu 404 ao tentar assumir um chamado recém-atribuído a outro técnico e o detalhe foi retirado da interface. Após uma resolução administrativa, a ação defasada do responsável retornou 409 `TICKET_STATE_CONFLICT`. A interface atualizou o estado, preservou o rascunho de comentário e enviou somente um POST.
- O proxy Vite encaminhou a configuração e o CSRF. Em loopback, o perfil público serviu o HTML, desabilitou cadastro e seed, devolveu `Secure` no cookie, rejeitou o cadastro e respondeu 404 no Swagger.
- O JAR da revisão `9ce7295` foi empacotado em uma cópia limpa do código e passou novamente no Playwright. Um empacotamento separado, sem o perfil Maven `frontend`, também gerou o JAR de backend independente.
- A CI privada da revisão `9ce7295` passou no Ubuntu com Node 24 e Java 21. Foram 8 testes do frontend e 92 testes Java, incluindo 75 integrações com PostgreSQL 17.12 via Testcontainers. A imagem Docker iniciou os serviços saudáveis, preservou o fluxo de atendimento e o histórico do Flyway após reinício e recriação, e passou o smoke Playwright no Chromium. [Execução final](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49547314131) · [Relatórios e logs](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49547314131/artifacts/16883252738)
- M1C pode ampliar o smoke para Firefox e WebKit, testar disputa simultânea de duas sessões pela interface e incluir revisão com leitor de tela. O daemon Docker local continua indisponível no Windows.

## Contrato e sessão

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
