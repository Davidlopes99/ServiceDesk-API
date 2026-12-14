# Plano de testes do ServiceDesk API

## Estratégia

- **Unitários com JUnit.** Regras de estado do chamado, normalização, limites de validação e decisões de acesso por papel. Usar Mockito se for útil isolar consulta de conta ou gravação de evento. Regra pura usa objetos e asserções, sem carregar Spring.
- **Integração com PostgreSQL real.** Spring Boot com Testcontainers, migrations Flyway e Hibernate em `validate`. Uma suíte testa persistência, consultas, integridade, concorrência e rollback. Uma suíte HTTP com porta aleatória verifica filtros, cookies, CSRF, status e JSON do fluxo completo.
- **Smoke de distribuição.** `docker compose up --build`, health e roteiro ponta a ponta em banco novo. Reiniciar API e banco e confirmar persistência. A sessão em memória deve expirar no reinício da API.
- **CI.** Maven Wrapper com `./mvnw -B verify` no Linux e `mvnw.cmd -B verify` no Windows. Surefire para `*Test`, Failsafe para `*IT`, ambos obrigatórios no fluxo de CI. JUnit XML como artefato em falha, sem dados sensíveis. Usar Docker no runner e limitar concorrência de execuções antigas. [Spring Boot e Testcontainers](https://docs.spring.io/spring-boot/reference/testing/testcontainers.html) · [Maven Failsafe](https://maven.apache.org/surefire/maven-failsafe-plugin/)

## Casos de aceitação

| ID | Nível | Comportamento observado |
| --- | --- | --- |
| T01 | HTTP + integração | Solicitante autenticado abre chamado válido. Resposta 201 e `Location`. Busca do registro retorna `OPEN`, responsável nulo e evento `CREATED`. |
| T02 | HTTP | Campos ausentes, inválidos ou extras e tamanho de página fora do limite retornam 400 com Problem Details. Categoria inexistente na criação retorna 404. Nenhum chamado ou evento é criado. |
| T03 | HTTP | Cadastro cria somente solicitante. Normalização torna duas variantes de e-mail uma única conta. Validar 409 de duplicidade, rotação de sessão no login, logout com invalidação, 401 sem sessão, 403 sem CSRF válido e resposta uniforme de falha de login. No perfil HTTPS, validar flags do cookie. |
| T04 | HTTP + integração | Solicitantes isolados em lista, contagem, busca, detalhe, comentários e histórico. ID de terceiro e ID inexistente retornam o mesmo tipo de 404. Nenhum DTO contém e-mail de terceiros ou hash. |
| T05 | Unitário + HTTP | Percorrer as quatro etapas válidas. Rejeitar pulo para encerrado, encerramento por técnico, chamada repetida e tentativa de comentar em encerrado. Conferir os 403, 409, eventos e estado após cada comando. |
| T06 | HTTP + integração | Técnico assume para si, administrador atribui a conta técnica e outro técnico perde visibilidade. Rejeitar atribuição a solicitante e escrita por perfil indevido. Um responsável, um evento por atribuição. |
| T07 | HTTP + integração | Corrida de atribuição no mesmo chamado. Duas ações válidas iniciadas no mesmo estado produzem um 200 e um 409. Banco registra só o vencedor e um evento `ASSIGNED`. Uma tentativa nova por técnico que perdeu acesso recebe 404. |
| T08 | Integração | Induzir falha real na gravação do evento após a atualização ter chegado ao PostgreSQL. Após o rollback, estado, versão, responsável, comentários e histórico ficam como antes. |
| T09 | Integração | PostgreSQL rejeita e-mail repetido, FK inválida, status incompatível com responsável e evento que referencia comentário de outro chamado. Conferir constraints e SQLSTATE, evitando depender da redação da mensagem. |
| T10 | HTTP + integração | Dados com mesmo timestamp e repetição de título. Verificar ordem com ID de desempate, páginas sem repetição para conjunto estático, busca literal com curingas escapados, combinação dos filtros e contagem que respeita escopo. |
| T11 | Integração + smoke | PostgreSQL vazio recebe migrations uma vez, tem categorias e fica saudável com Hibernate em `validate`. Inspecionar reinício e comandos de execução em Compose com volume próprio. |
| T12 | HTTP + integração | Comentário e encerramento disputam a mesma versão em `RESOLVED`. Se o encerramento confirma primeiro, comentário e evento não persistem. Se o comentário confirma primeiro, o comando concorrente de fechamento conflita e o encerramento pode ser tentado com estado atualizado. |
| T13 | HTTP | OpenAPI local descreve cookie, CSRF, erros e paginação. Perfil público mantém Swagger e endpoints detalhados do Actuator indisponíveis. |

## Regressão e validação da E4

`mvnw.cmd -B clean verify` passou no Windows com Java 21 e PostgreSQL 17.12 nativo. Foram 4 testes unitários e 40 de integração, sem falhas ou ignorados. Os 36 anteriores foram executados sem alteração.

| Testes novos | Evidência |
| --- | --- |
| `TicketListQueryTest` (2) | Escape literal de `!`, `%` e `_`. Limite de offset com entrada comparável e com inteiros extremos. |
| `TicketListIT` (6) | Sessões e escopos equivalentes ao detalhe, 401, totais por papel, busca parcial e acentuada, caracteres escapados, filtros combinados, validação 400, empate de timestamp, paginação e projeção sem campos privados. As fixtures incluem chamados atribuídos, resolvidos e encerrados. |

Para emitir o SQL capturado, acrescente `'-Dservicedesk.e4.printSql=true'` ao comando de verificação com PostgreSQL de teste já configurado. [Resultados SQL e JAR](Consultas-E4.md)

`docker compose config -q` passou com a configuração existente. `docker compose ps` encontrou o pipe do daemon indisponível no Windows. Execução de Compose e Testcontainers continuam pendentes.

## Regressão e validação da E5

`mvnw.cmd -B clean verify` passou no Windows com Java 21 e PostgreSQL 17.12 nativo. Foram 9 testes unitários e 49 de integração, incluindo os 44 anteriores e sem testes ignorados. Os novos casos agrupam autorização, entrada, CSRF, visibilidade, persistência e rollback. `TicketAssignmentIT` executa o T07 cinco vezes, cada uma com sua própria fixture. Acrescente `'-Dservicedesk.e5.printSql=true'` ao comando para exibir o SQL com placeholders e a confirmação das corridas. [Evidências da E5](Concorrencia-E5.md)

## Regressão e validação da E6

`clean verify` aprovou 14 testes unitários e 59 de integração no Windows com Java 21 e PostgreSQL 17.12 nativo. Os 58 testes anteriores passaram e 15 execuções foram acrescentadas. `TicketTransitionTest` cobre as invariantes e a preservação da entidade. `TicketTransitionIT` cobre os papéis, os códigos HTTP, o histórico paginado, timestamps iguais ou fora da ordem, isolamento, duas corridas por tipo de transição e um rollback real por tipo de transição. Acrescente `'-Dservicedesk.e6.printSql=true'` ao comando para exibir SQL e os resultados resumidos de concorrência e rollback.

O [roteiro de demonstração](Guia-de-Aprendizagem.md#roteiro-powershell-da-e6) foi executado no JAR. Uma conexão JDBC independente confirmou estado, versão e eventos. A falha de gravação foi reproduzida com trigger temporário e a falha otimista, no flush. [Resultados e limitações](Fluxo-E6.md)

## Regressão e validação da E7

`clean verify` aprovou 17 testes unitários e 69 de integração no PostgreSQL 17.12 nativo. T09 validou a migração com dados V2 e as restrições com SQLSTATE. T12 confirmou cada ordem de vitória em duas disputas independentes. O teste de rollback induziu erro no INSERT do evento após a confirmação do INSERT do comentário dentro da transação. As leituras concorrentes confirmaram isolamento de snapshot para comentários e histórico. Acrescente `'-Dservicedesk.e7.printSql=true'` para imprimir SQL com placeholders e o resultado das corridas. [Evidências](Integridade-E7.md)

## Regressão E8

A suíte adiciona seis verificações para geração e comparação do OpenAPI, Swagger local e público, Actuator, seed repetível, validação estrita de JSON e logs. O fluxo empacotado também é exercitado pelo [smoke HTTP](scripts/smoke-e8.py). [Execução e infraestrutura](Execucao-E8.md)

## Reproduzir concorrência sem depender do relógio

1. Criar e confirmar fixtures antes de iniciar a corrida. O método de teste não usa transação externa englobando a execução. Configurar pelo menos duas conexões disponíveis no pool.
2. Usar dois clientes HTTP com sessões independentes, um por técnico. Cada requisição usa a própria thread e transação. Um ponto de sincronização exclusivo do teste, depois da leitura e da validação inicial e antes da escrita, espera os dois trabalhadores. A barreira tem timeout e propaga falhas das threads ao teste. Evitar `sleep` para tentar sincronizar.
3. Em T07, registrar que ambas as requisições leram `OPEN` e a mesma versão. Liberar o avanço e aguardar ambas as respostas. Confirmar o par de códigos, sem depender de qual técnico ganhou. Ler dados em nova transação e confirmar incremento único da versão, responsável correspondente ao vencedor e um único evento de atribuição.
4. Para T12, usar travas de sincronização do teste em duas variações. Permitir que um comando conclua a transação antes de liberar a escrita do outro, depois inverter a ordem em fixture separada. Confirmar estado, evento e comentário persistido ou revertido conforme o resultado.
5. Para T08, aplicar uma restrição descartável no banco do teste que rejeite o evento esperado, ou inserir no serviço um colaborador de escrita exclusivo do teste que provoque uma violação de integridade real após `flush` do chamado. Confirmar a exceção, consultar em outra transação e remover a fixture. Manter o teste isolado de testes que usam o mesmo esquema em paralelo.

Na E5 o conflito ocorreu no flush e foi tratado após o fim da transação. A conversão para 409 também reconhece exceções otimistas encapsuladas. As variações para encerramento e comentários permanecem critérios das etapas correspondentes.
