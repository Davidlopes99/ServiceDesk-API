# ServiceDesk M1C

## Validação do produto

A interface continua usando React e Spring Boot na mesma origem. Os testes de fila usam solicitações paginadas da API e verificam pesquisa, filtros combinados e isolamento. Os testes de sessão conservam as respostas reais do backend e controlam apenas a espera de uma requisição. A simulação de rede lenta segura uma submissão e verifica que o botão permanece desabilitado até a chegada da resposta.

A navegação móvel envia o foco ao primeiro link do menu e o devolve ao botão ao pressionar Escape. A validação de comentários conta pontos de código Unicode como o backend. O cliente descarta resultados de requisições privadas que terminam após a troca de sessão, inclusive 401 atrasados. Os oito testes de unidade anteriores foram conservados.

Os três motores do Playwright têm projetos independentes. WebKit em Playwright fornece cobertura do motor em ambiente controlado. Safari instalado em dispositivo Apple e revisão com leitor de tela são verificações distintas. [Motores do Playwright](https://playwright.dev/docs/browsers)

## Cenários e limites

- Depois de uma disputa entre técnicos, a interface deve esconder o chamado para o perdedor. Um 404 confirma que a operação chegou depois da atribuição e perdeu o direito de leitura. Um 409 `TICKET_VERSION_CONFLICT` indica que a operação perdeu a disputa pela versão. O teste verifica um único evento `ASSIGNED` nos dois casos.
- Comentário e encerramento podem confirmar em sequência. Se o encerramento chegar primeiro, o comentário falha com estado incompatível ou conflito de versão. A leitura SQL compara o número de comentários com o número de eventos `COMMENT_ADDED`, confirma um encerramento e verifica a versão final do agregado. Os testes Java continuam sendo a prova determinística para os intercalamentos controlados e o rollback.
- Uma transição defasada em sessão que conserva acesso retorna 409 de estado. O navegador atualiza o detalhe, remove a ação que já foi aplicada e conserva o rascunho. Um teste separado segura uma resposta da conta anterior até o logout e confirma que o conteúdo não aparece para o novo solicitante.
- No Windows, um servidor local com timeout de teste de um minuto devolveu 401 após 66 segundos ociosos. O navegador anunciou a sessão expirada e voltou ao login.
- A entrada JavaScript ficou em 340,01 kB, ou 106,54 kB gzip. O CSS ficou em 12,52 kB, ou 3,72 kB gzip. O atraso controlado de 600 ms na entrada do login deixou apenas `GET /api/v1/auth/me` entre as chamadas de negócio antes de entrar. O teste segurou também o POST real de abertura e confirmou um único envio. Esses valores são evidências do build e do cenário artificial de latência. A capacidade em uma hospedagem pública depende do provedor e fica para a próxima etapa.
- A medição por rota registrou `me` e quatro consultas de total com `size=1` na visão geral. A fila consultou categorias e uma página de chamados. O detalhe pediu o chamado, os comentários e o histórico ao abrir a rota. O login a 390 px também foi percorrido integralmente com Tab, digitação e Enter.

### Resultados locais

A revisão `150e5b3` passou em 18 testes Playwright no Windows, seis por motor, com Chromium, Firefox e WebKit conectados ao PostgreSQL 17.12. A lista de verificação incluiu seis larguras de 320 a 1920 px, axe com resultados sem violações nas telas verificadas, teclado no menu móvel e no formulário, foco no diálogo, português e inglês e temas claro e escuro. A cobertura do axe é parcial. Leitor de tela e Safari em dispositivo Apple não foram validados.

Chromium e Firefox observaram 200 e 404 na atribuição. WebKit observou 409 `TICKET_VERSION_CONFLICT` e 200. A consulta direta ao PostgreSQL confirmou a versão 4, um evento `ASSIGNED`, um comentário, um evento `COMMENT_ADDED` e um encerramento em cada um dos três chamados. Na disputa entre comentário e encerramento, os dois comandos confirmaram em sequência nessas três execuções. A regressão Java cobre os intercalamentos que rejeitam uma operação.

A primeira CI da M1C também observou o encerramento vencer no Chromium com 409 otimista no comentário, e no Firefox com 409 de estado. No Chromium, o resultado SQL retornou `CLOSED`, versão 3, uma atribuição, zero comentários, zero eventos de comentário e um encerramento. Durante a revisão da coleta, foi identificado que o `docker compose exec` consumia as linhas restantes do laço. A validação final redireciona a entrada do comando e exige três linhas de verificação. [Primeira execução M1C](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50118097342)

O painel do GitHub confirmou plano gratuito, uso incluído e ausência de método de pagamento antes das execuções privadas. O npm audit retornou zero avisos nesta verificação e a varredura Gitleaks não sinalizou as alterações nem os logs locais finais.

### CI final

A revisão `87f4732` passou em Linux com 10 testes Vitest, 17 testes Java unitários, 75 testes Java de integração via Testcontainers e 21 testes Playwright, sete por motor. Os relatórios registraram zero falhas ou skips. A CI verificou o contrato OpenAPI, construiu a imagem Docker e confirmou a persistência após reinício e recriação. Cada motor abriu novamente o mesmo chamado encerrado e verificou o comentário e o histórico.

| Motor | Resultado da disputa por atribuição | Comentário e encerramento | Conferência SQL |
| --- | --- | --- | --- |
| Chromium | 200 e 409 otimista | 409 otimista e 200 | `CLOSED`, versão 3, 1 atribuição, 0 comentários, 0 eventos de comentário, 1 encerramento |
| Firefox | 404 por perda de acesso e 200 | 409 de estado e 200 | `CLOSED`, versão 3, 1 atribuição, 0 comentários, 0 eventos de comentário, 1 encerramento |
| WebKit | 404 por perda de acesso e 200 | 201 e 200 | `CLOSED`, versão 4, 1 atribuição, 1 comentário, 1 evento de comentário, 1 encerramento |

[GitHub Actions](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50119803247) · [Relatórios e logs](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50119803247/artifacts/17148415079)

### Reprodução e gravação local

Com o JAR em loopback e um banco descartável com o perfil `local,demo-local`, use `npm --prefix frontend run smoke` com `SERVICEDESK_E2E_URL` e `SERVICEDESK_E2E_PASSWORD` no ambiente. Inicialize antes os três navegadores do Playwright. `SERVICEDESK_E2E_SHOTS` habilita as capturas e a pasta `concorrencia` guarda a perda de acesso e a transição defasada. Para a gravação, defina `SERVICEDESK_E2E_VIDEO` como a pasta de saída e execute `node frontend/scripts/record-demo.mjs`. O roteiro autentica via sessão antes de gravar a interface e usa registros fictícios no backend real.

## Proposta para atribuição administrativa

Adicionar `GET /api/v1/administration/technicians?q=...&page=0&size=20` após aprovação do contrato. Sessão ausente retornaria 401 e qualquer papel diferente de `ADMIN` receberia 403. O serviço retornaria itens com apenas `id` e `displayName` e totais de paginação. A consulta restringiria o papel a `TECHNICIAN` no banco, ordenaria por nome e ID e teria limites de busca e tamanho de página. Nomes duplicados poderiam mostrar um identificador abreviado. E-mails, hashes e detalhes de conta ficariam fora dessa projeção.

A seleção por nome continuaria usando o POST de atribuição atual. O serviço de atribuição revalidaria a conta elegível, o estado e a versão do chamado. Testes cobririam 401, 403, filtro, paginação, nomes repetidos e elegibilidade que muda entre consulta e atribuição. O contrato da M1C conserva a atribuição por UUID.

## Estratégia para a demonstração pública

Usar um ambiente exclusivo com PostgreSQL próprio e a interface servida via HTTPS na mesma origem. A sessão de demonstração seria criada com um identificador aleatório e contas fictícias. Cada visitante acessaria apenas os chamados da própria sessão. O operador global ficaria restrito à manutenção. Para mostrar o papel de técnico, a alternativa inicial é um vídeo. A troca real de papéis só deve ficar acessível depois que o backend puder impor o isolamento de todos os papéis por sessão de demonstração.

Um candidato inicial é uma sessão de 30 minutos, com até cinco chamados e um limite baixo de comentários e sessões simultâneas. Esses números são propostas e devem ser validados com o ambiente escolhido. Rate limiting no ingresso, limite global de registros e limpeza por expiração reduzem abuso. A limpeza deve ser restrita ao banco de demonstração e atuar apenas sobre registros fictícios. A política de reinício precisa preservar uma hora de avaliação ou comunicar a nova sessão de forma explícita. O vídeo continua disponível durante o primeiro acesso lento à aplicação.

### Antes da hospedagem

1. Aprovar o escopo da experiência pública e a regra de isolamento. Definir se a busca administrativa entra na etapa seguinte.
2. Confirmar cota gratuita, tempo de inatividade, recursos do runtime, persistência, limites de conexão e eventual exigência de cartão no provedor escolhido.
3. Implementar e testar limites e expiração com dois visitantes simultâneos. Verificar cookies Secure, HTTPS, CSRF, 401, 403 e visibilidade do detalhe após reinício.
4. Aprovar separadamente qualquer publicação do código, licença, material de portfólio e configuração de deploy.
