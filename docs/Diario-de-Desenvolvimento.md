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

## 13/12/2026 · Etapa 4D, E3 em andamento

David aprovou a E3 e reservou para si o corpo de `Ticket.open()`. Codex preparou e verificou o trabalho independente. A implementação autoral da regra ainda não ocorreu.

- `d514945` acrescentou V2, o módulo `category`, a entidade de chamado versionada, as entidades e repositórios de histórico, os DTOs e a política de leitura. A transação de abertura foi preparada. O método reservado permanece como marcador e nenhuma criação válida foi apresentada como implementada.
- `91ff99b` acrescentou testes de SQL, categorias, visibilidade e entradas recusadas, além dos testes da abertura. As duas asserções da E1 sobre o esquema final passaram a exigir as tabelas adicionadas e V1 e V2 no histórico. A V1 ficou idêntica ao commit `a104b92`.
- O build passou e 32 verificações de integração independentes passaram no PostgreSQL 17.12 nativo. Incluem as 23 de E1/E2 e nove novas para ordenação, papéis, isolamento, entradas recusadas, constraints e upgrade de uma base de teste com apenas V1. A atualização para V2 conservou a conta e as categorias daquela base.
- Uma execução do JAR com dados fictícios confirmou categorias 200, detalhe 200 para o dono e 404 para outro solicitante. O chamado de leitura foi inserido por fixture SQL. [Exemplos reais](Contrato-API.md#consultas-observadas-na-e3)
- A primeira rodada detectou uma chave de configuração de enums sob a seção errada do Jackson 3. A correção em `spring.jackson.datatype.enum` foi verificada pela rejeição de prioridades numéricas. O Compose passou em `config -q` e o daemon Docker continuou ausente.
- Os quatro testes do exercício foram executados e estão vermelhos de propósito enquanto `Ticket.open()` for o marcador. Os dois unitários chegam à exceção do método reservado. No integrado, a abertura devolve 500 em vez de 201 e o gatilho de falha nunca recebe o INSERT do evento. Portanto, o 201, a persistência de `CREATED` e o rollback do fluxo HTTP só serão verificados depois da implementação. [Guia e roteiro PowerShell](Guia-de-Aprendizagem.md#participação-prática-e3)

## 13/12/2026 · Etapa 4D, encerramento da E3

David definiu as invariantes, solicitou a conclusão orientada e os critérios de validação. Codex preencheu `Ticket.open()` e executou os testes. Não há implementação manual de David registrada nesta entrega.

- `d5b7854` completa a fábrica da entidade. Ela rejeita solicitante, categoria, prioridade ou instante nulos, gera UUID e monta o chamado em `OPEN` com responsável nulo. Usa o instante fornecido pelo serviço para ambas as datas. Hibernate inicializa a versão na persistência. Nenhum teste ou migration foi modificado neste encerramento.
- `mvnw.cmd -B '-Dtest=TicketOpeningTest' test` passou com dois testes. `mvnw.cmd -B '-Dit.test=TicketOpeningIT' verify` confirmou as duas integrações de abertura. `mvnw.cmd -B clean verify` recompilou o JAR e aprovou a regressão inteira, com dois testes unitários e 34 integrações sem falhas ou skips, no PostgreSQL 17.12 nativo.
- O teste de rollback forçou a rejeição de `CREATED` por um gatilho PostgreSQL. Uma sequência usada exclusivamente pelo teste confirmou que o gatilho viu o chamado inserido antes da falha. Após o 500, outra transação encontrou zero chamados e zero eventos desse solicitante.
- Com o JAR executável e duas contas fictícias, a abertura gerou 201 e `Location`. O PostgreSQL confirmou um chamado em `OPEN`, sem responsável e com versão zero, e um único `CREATED` referente ao mesmo solicitante e instante persistido. A consulta do titular devolveu 200. A do outro solicitante devolveu 404. [Resposta observada](Contrato-API.md#abertura-verificada-no-jar)
- A configuração do Compose voltou a passar. O daemon do Windows continua indisponível, portanto a execução com Docker e Testcontainers continua pendente. A E4 permanece no backlog. O Git segue local e sem remoto.

## 13/12/2026 · Etapa 4E, consulta de chamados

- David definiu o escopo, os limites da consulta, as regras de visibilidade e os critérios de aceitação. Codex implementou o endpoint, os testes e os roteiros, executou a validação e documentou os resultados. O [exercício individual](Guia-de-Aprendizagem.md#participação-prática-e4) está disponível para execução por David.
- A listagem combina a regra de visibilidade do detalhe com filtros parametrizados e retorna uma projeção paginada com resumos em lote. V1 e V2 permanecem como foram aplicadas. O teste de captura de SQL foi ajustado após a primeira rodada mostrar que o Hibernate ordena a projeção por posição das colunas. O desempate continuou coberto também com registros de datas iguais.
- A regressão teve 44 aprovações em PostgreSQL nativo 17.12, incluindo os 36 testes anteriores. O JAR confirmou saúde, login e escopo em quatro sessões. O PostgreSQL analisou os planos com 40.000 chamados fictícios e o teste observou uma quantidade fixa de consultas para páginas com 1 e 20 itens. [SQL, planos e resposta do JAR](Consultas-E4.md)
- Compose passou na validação de configuração. O daemon, a execução dos containers e Testcontainers continuam pendentes. O Git segue local. E5 permanece no backlog.

## 13/12/2026 · Etapa 4F, atribuição concorrente de chamados

- David aprovou a E5 e definiu as regras de atribuição, autorização, concorrência e aceitação. Codex implementou o código, escreveu os testes e o roteiro, executou as verificações e documentou os resultados. O [exercício](Guia-de-Aprendizagem.md#participação-prática-e5) permanece disponível para David.
- O POST usa a política de visibilidade existente. O Hibernate efetua o UPDATE de estado, responsável e timestamp com `@Version` na mesma transação do evento `ASSIGNED`. UUID de conta inexistente continua 404 conforme o contrato. As migrations e os testes anteriores foram preservados.
- A primeira compilação mostrou que o repositório de contas é restrito e exigiu uma projeção própria de ID, nome e papel. Na primeira rodada HTTP, a configuração de rejeição de `null` no record também rejeitou `{}`. A validação explícita da forma do objeto separou o campo omitido do `null` enviado.
- PostgreSQL 17.12 nativo aprovou 58 testes, incluindo cinco disputas sincronizadas que confirmaram um 200 e um 409 cada. O teste com falha do evento comprovou a reversão da versão e do responsável. O JAR passou pelo fluxo com quatro sessões, e o evento foi confirmado por JDBC independente. [Resultados e SQL](Concorrencia-E5.md)
- Compose passou em `config -q`. O daemon Windows, a subida dos containers e Testcontainers continuam pendentes. O Git segue local. E6 permanece no backlog.

## 13/12/2026 · Etapa 4G, resolução, encerramento e histórico

- David aprovou a E6 e definiu escopo, estados, permissões e critérios de validação. Codex implementou código, testes, documentação e roteiro e executou as verificações. O [exercício individual](Guia-de-Aprendizagem.md#participação-prática-e6) está disponível.
- A API usa operações explícitas de transição, UPDATE versionado e evento `STATUS_CHANGED` na mesma transação. O histórico usa visibilidade compartilhada, ordem por ID, paginação no banco e resumos em lote. As migrations V1 e V2 e os testes anteriores foram preservados.
- O PostgreSQL 17.12 nativo aprovou 73 testes. Quatro corridas produziram um 200 e um 409 cada. Os testes com rejeição de evento após UPDATE comprovaram a reversão da resolução e do encerramento. O JAR completou o fluxo até `CLOSED`, com quatro eventos e versão 3 confirmados em outra conexão. [Evidências e SQL](Fluxo-E6.md)
- O conflito otimista ocorreu no flush. Não houve reprodução direta de conflito otimista no commit. Compose passou na validação de configuração e a ausência do daemon manteve containers e Testcontainers pendentes. Alterações locais. E7 permanece no backlog.

## 13/12/2026 · Etapa 4H, comentários e integridade

- David aprovou o escopo e as regras de integridade, concorrência e validação da E7. Codex implementou código, migration, testes, roteiro e documentação e executou as verificações. O [exercício de integridade](Guia-de-Aprendizagem.md#participação-prática-e7) está disponível.
- A V3 criou a FK composta, o índice e o check dos novos eventos. A primeira rodada do novo teste de upgrade contabilizou a linha interna de criação de esquema do Flyway, cuja versão é nula. O teste passou a comparar apenas migrations versionadas. O smoke de inicialização passou a esperar V3, e o teste histórico foi fixado na V2 para preservar suas verificações originais.
- PostgreSQL 17.12 nativo aprovou 86 testes. As quatro disputas cobriram as duas ordens e reproduziram o conflito do comentário no commit. Os testes também confirmaram rollback após erro real de evento e a autorização por snapshot. O JAR completou o ciclo com três comentários e sete eventos, confirmados por JDBC na versão 6. [SQL e resultados](Integridade-E7.md)
- Compose passou em `config -q`. O daemon do Windows permaneceu indisponível e Testcontainers e containers seguem pendentes. Git exclusivamente local. E8 permanece no backlog.

## 13/12/2026 · Etapa 4I, documentação, qualidade e CI

- David aprovou o escopo e os critérios de execução, documentação e publicação da E8. Codex implementou e verificou o Springdoc 3.3.0, a exportação comparada em testes, o seed isolado, a infraestrutura de logs, o workflow, os guias e as correções de JSON. As migrations V1–V3 e as regras de negócio aprovadas foram preservadas.
- A regressão nativa passou com 92 testes e sem skips. A execução do JAR verificou o fluxo completo e persistência após reiniciar PostgreSQL e API. A saúde retornou 503 com apenas `DOWN` enquanto o banco descartável estava indisponível. O teste de demo passou novamente no mesmo banco de teste, com a limpeza restrita ao esquema de demo.
- O Swagger no Edge headless executou cadastro, login, renovação de CSRF, categorias, abertura, listagem e logout na mesma origem. A validação final usou entrada nativa do navegador para o formulário de login.
- A revisão executou Gitleaks na árvore e no histórico e consultou o OSV para as 110 dependências de runtime resolvidas. Nenhum alerta foi retornado nessas verificações. A auditoria encontrou a possibilidade de chaves JSON repetidas e documentos concatenados. A configuração agora rejeita os dois casos e inclui regressão HTTP.
- Compose e actionlint passaram na validação estática. O Testcontainers falhou explicitamente na inicialização por falta do daemon Docker, sem skips. Runtime Docker e CI remota aguardam ambiente apropriado. O Git permaneceu local. [Execução da E8](Execucao-E8.md) · [Revisão de publicação](Revisao-E8.md)

## 15/12/2026 · Validação Docker, Testcontainers e Actions

David autorizou a criação privada condicionada ao uso sem cobrança. Codex confirmou titular, disponibilidade, cota gratuita, permissões e ausência de meio de pagamento, revisou segredos e licenças e enviou o histórico. A primeira execução revelou que `up --wait` recriava a API depois do restart. A segunda mostrou que o Compose do runner rejeitava `start --wait`. A espera HTTP resolveu a incompatibilidade e preservou as verificações de identidade e persistência. A terceira execução aprovou as 92 verificações e o smoke de Docker. As migrations, o código da aplicação e a autoria permaneceram como estavam. [Resultados e artefatos](Validacao-Infraestrutura.md)

## 15/12/2026 · M1A e M1B, interface do ServiceDesk

- David definiu o escopo, a direção visual, os papéis e os critérios. Codex projetou e implementou a interface React, integração Spring Boot de mesma origem, testes, documentação e CI. A próxima participação prática é a revisão do produto e o [exercício de integração](Guia-de-Aprendizagem.md#participação-prática-m1).
- O fluxo usa sessão real com CSRF renovado após mudanças de autenticação. A API continua decidindo a visibilidade e a autorização. O cliente refaz leituras ao receber conflito e oferece atribuição administrativa pelo UUID de um técnico conhecido, conforme o contrato.
- Na revisão de navegador, axe apontou nomes acessíveis do seletor de idioma e do link da marca. O console apontou uma requisição de favicon sem resposta válida. As três correções foram verificadas no JAR. A revisão visual também ajustou quebra de cabeçalhos, navegação ativa, contagem no singular e capturas depois do carregamento. [Guia e evidências](Frontend-Integration.md)
- A execução final de `9ce7295` passou no runner Linux e na imagem Docker. O commit distingue o erro de recurso indisponível de uma perda de acesso confirmada na leitura do chamado. [CI aprovada](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49547314131)

## 17/12/2026 · M1C

- David definiu a matriz de validação, a direção visual e as restrições de publicação. Codex ampliou a suíte nos três motores, corrigiu a interação entre busca e paginação, o foco móvel, a contagem Unicode de comentários e o descarte de respostas privadas atrasadas. A revisão também evitou a quebra de palavras nos rótulos de estado.
- A revisão local passou em 18 testes Playwright e observou 404 e 409 otimista nas disputas por atribuição. A consulta PostgreSQL confirmou os registros dos três casos. A reprodução com timeout de um minuto confirmou o redirecionamento e o aviso após 401 real. A CI reproduziu a rejeição de comentário concorrente com encerramento.
- Durante uma tentativa local, a porta de uma prévia anterior ainda estava ocupada. Alguns registros fictícios foram criados ali pela suíte. A validação final usou a porta 18089 e um banco novo, com testes e captura próprios.
- A melhoria de atribuição pelo nome e a demonstração pública isolada foram descritas para revisão de David. [Validação, decisões e propostas](M1C.md)
- A revisão final `87f4732` passou com 10 Vitest, 92 Java e 21 Playwright. A CI comprovou a persistência no Compose e comparou com PostgreSQL os resultados das três disputas dos navegadores. [Execução final](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50119803247)

## 18/12/2026 · M2

David aprovou o escopo e os critérios da busca de técnicos e solicitou a proposta de demonstração antes de qualquer implantação. Codex implementou a consulta ADMIN, a projeção, o seletor React e os testes. A ocorrência da M1C foi examinada sem remover dados. [Arquitetura, proposta e evidências](M2.md).

- A revisão final local 7176c63 aprovou 95 Java, 11 Vitest e 21 Playwright; a verificação complementar com 22 técnicos confirmou a paginação 20 + 2, o comportamento de seleção e uma única atribuição no banco real.

- A CI final de 7176c63 terminou com sucesso em todas as etapas: 95 Java, 11 Vitest, 24 Playwright, Testcontainers PostgreSQL 17.12, persistência por recriação Compose e três corridas coerentes com SQL. [CI](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50280359379).

## 18/12/2026 · M3A em andamento

David aprovou a arquitetura de espaço isolado e os critérios de aceite. Codex implementou perfil de demonstração, seleção de papéis na sessão, schemas dedicados via Flyway e Hibernate, cotas e expiração, cenários fictícios, testes e medição em Linux. A validação local inicial aprovou 99 Java e 11 Vitest. Codex verificou HTTPS Secure nos navegadores e identificou a necessidade de reduzir chamadas repetidas na troca de perfil. [M3A](M3A.md).

- A CI Render confirmou todos os fluxos sob 0,1 CPU e 512 MiB, com pico de 283,2 MiB, mas startup de 231 s e timeout no reinício. Codex pesquisou e testou a alternativa Railway Free (1 CPU e 500 MB) em CI Linux. A recuperação sob demanda depois de perda do lock PostgreSQL foi implementada, testada com interrupção real da conexão no banco descartável e incluída na regressão definitiva.
- A [CI final 50325451818](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50325451818) aprovou 100 Java, 11 Vitest, 27 Playwright, Testcontainers, Compose, 1/5/10/20 visitantes, limite 429, restart e limpeza. Pico 290,9 MiB, 5 conexões e startup 19 s. A recomendação é Railway Free + Neon Free, sujeita a validação no provedor e aprovação da M3B. David definiu critérios e aprovou o escopo; Codex realizou implementação, testes e documentação.

## 18–22/12/2026 · M3B

David aprovou Railway Free e Neon Free e autenticou-se pessoalmente em ambos. Codex implementou a liberação do advisory lock na ausência de espaços, acrescentou o teste de regressão e enviou `22347ce` à branch privada. A CI aprovou os 139 testes e o ambiente Linux de 20 visitantes; em seguida, Codex configurou os planos gratuitos, o ambiente separado e o PostgreSQL dedicado com TLS. Na primeira implantação, um override de Hikari causou falha de binding e foi retirado. A segunda executou as migrações e ficou online. O teste Playwright público passou e o dia 22 confirmou consumo inferior a US$0,01 Railway, limpeza do Neon, recuperação após repouso e proteção contra falsificação de IP. O primeiro acesso frio pode retornar 502 após 32 s; o retry respondeu 200 em 0,70 s. O teste de carga real ficou restrito a 3 admissões, preservando a cota por IP. [Relatório técnico](M3B.md).

## 22/12/2026 · M4

David solicitou a candidata à publicação sem merge, licença definitiva ou mudança de visibilidade. Codex analisou os 52 commits existentes, dependências, licenças, logs de 18 execuções CI e relatórios retidos. Preparou a atualização de segurança Tomcat, teste de startup JVM no Compose, READMEs bilíngues, proposta de licença e changelog. Gravou uma sessão pública real de 38 segundos e criou capturas e imagem social com dados fictícios. A branch `portfolio/servicedesk-publication-candidate` preserva a origem de deploy. A autoria das alterações M4 é registrada como assistência de Codex. [Relatório](M4.md).

- O commit candidato `6b9746b` passou nas duas CIs, [branch](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/51093952645) e [PR](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/51094556945), preservando 139 testes. Tomcat 11.0.30 foi confirmado em execução e OSV retornou zero avisos em 151 coordenadas Maven incluindo testes. O benchmark de startup ajustado passou em 14 e 15 s, com 20 visitantes no Linux. A aplicação pública existente passou em nova gravação e dois fluxos paralelos, mas ainda apresentou 502 no primeiro acesso frio. PR #1 e release v0.1.0 foram preparados em rascunho, sem merge nem tag publicada. A promoção de código e ajuste de JVM ao Railway aguardam decisão de David sobre a janela de atualização.
