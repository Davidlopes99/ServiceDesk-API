# ServiceDesk M1C

## Validação do produto

A interface continua usando React e Spring Boot na mesma origem. Os testes de fila usam solicitações paginadas da API e verificam pesquisa, filtros combinados e isolamento. Os testes de sessão conservam as respostas reais do backend e controlam apenas a espera de uma requisição. A simulação de rede lenta segura uma submissão e verifica que o botão permanece desabilitado até a chegada da resposta.

A navegação móvel envia o foco ao primeiro link do menu e o devolve ao botão ao pressionar Escape. A validação de comentários conta pontos de código Unicode como o backend. O cliente descarta resultados de requisições privadas que terminam após a troca de sessão, inclusive 401 atrasados. Os oito testes de unidade anteriores foram conservados.

Os três motores do Playwright têm projetos independentes. WebKit em Playwright fornece cobertura do motor em ambiente controlado. Safari instalado em dispositivo Apple e revisão com leitor de tela são verificações distintas. [Motores do Playwright](https://playwright.dev/docs/browsers)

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
