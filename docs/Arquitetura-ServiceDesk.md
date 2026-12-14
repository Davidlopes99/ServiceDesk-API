# Arquitetura do ServiceDesk API

## Monólito modular

```mermaid
flowchart LR
    C["Navegador, Swagger ou cliente HTTP"] --> H["Spring Security · sessão e CSRF"]
    H --> A["Controllers Spring MVC · DTOs e validação"]
    A --> U["Identidade · cadastro e papéis"]
    A --> T["Chamados · regras, visibilidade e transações"]
    T --> K["Categorias · catálogo inicial"]
    U --> J["Repositories Spring Data JPA"]
    T --> J
    K --> J
    J --> P[("PostgreSQL")]
    F["Flyway · migrations versionadas"] --> P
    H --> L["Logs estruturados e health"]
    A --> L
```

Pacote raiz sugerido `br.com.davidlopes.servicedesk`. `identity` guarda contas, papéis e cadastro. `ticket` guarda chamado, transições, comentários, histórico e consultas. `category` oferece a leitura de categorias. `config` agrupa configuração técnica. `shared.web` contém apenas respostas de erro e correlação HTTP. Comentários e histórico ficam no módulo de chamados para que o próprio módulo controle a transação. A comunicação entre módulos usa serviços e IDs, com dependências de chamados para identidade e categorias. Não há serviços distribuídos.

| Camada | Responsabilidade |
| --- | --- |
| Controllers | Interpretar HTTP, validar DTOs com Bean Validation, obter o principal autenticado e chamar o serviço. Responder com DTOs próprios, sem serializar entidades JPA. |
| Services | Aplicar a política de visibilidade, permissões, transições e invariantes. Delimitar a transação de cada comando. Coordenar histórico, comentário e chamado. |
| Repositories | Consultas parametrizadas com escopo de visibilidade, filtros e paginação. Usar projeções de lista quando necessário. |
| Entidades | Guardar estado e regras de transição, conferir categoria e referência de responsável via serviço, mapear versão JPA e timestamps UTC. |
| Erros | `@RestControllerAdvice` mapeia validação, conflito e falhas esperadas para Problem Details. Os handlers de Spring Security produzem o mesmo contrato para falhas de autenticação e CSRF. Erros inesperados devolvem 500 genérico e ID de correlação. |

O filtro de Spring Security aplica autenticação e os limites amplos por rota. O escopo de acesso depende de dono, responsável e estado, portanto é checado nos serviços e incorporado nos predicados de leitura. A memória da aplicação guarda a sessão da instância única. Desativar Open Session in View. Usar transações de leitura na projeção de resultados e transações de escrita no serviço. Não abrir transações em controllers. Os detalhes de persistência estão no [modelo relacional](Modelo-Relacional.md).

## Autenticação e proteção de dados

| Alternativa | Avaliação para o MVP |
| --- | --- |
| Sessão HTTP com cookie | **Escolhida.** Funciona com Swagger local e uma futura interface na mesma origem. Spring Security permite rotação do ID no login e invalidação no logout. Tem custo de memória e a sessão termina ao reiniciar a instância. |
| JWT | Adequado para clientes independentes ou recursos distribuídos quando houver um emissor e requisitos claros. Expiração, revogação e rotação seriam trabalho adicional aqui. |
| HTTP Basic | Simples para testes manuais, mas inadequado para demonstrar logout do usuário e gestão de sessão. |
| OIDC | Opção futura se surgir identidade corporativa. Introduz provedor e configuração externa. |

Login via filtro Spring Security com `application/x-www-form-urlencoded`, parâmetro `email`, sucesso 204 e falha genérica 401. Logout por POST invalida a sessão. Cookie de sessão com `HttpOnly`, `SameSite=Lax`, `Secure` em HTTPS e expiração por inatividade de 30 minutos. A exceção de `Secure` é restrita ao perfil local servido em loopback por HTTP. A interface e a API usam a mesma origem. CSRF permanece ativo para todas as escritas, com token enviado por cabeçalho e obtido novamente após login ou logout. O cliente busca esse token por endpoint com `Cache-Control: no-store`. Login inválido mantém retorno uniforme. Spring Security armazena o hash BCrypt com o prefixo do `DelegatingPasswordEncoder` e aplica o limite de 72 bytes UTF-8. [Spring Security e CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html) · [Armazenamento de senhas no Spring Security](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html)

**Decisão da E2.** O formulário é validado antes do filtro de login e depois do CSRF. O handler do CSRF consulta o contexto de segurança para responder 401 se a API protegida receber uma escrita sem autenticação. Cadastro e login sem CSRF válido devolvem 403. O logout tem um matcher POST que exige autenticação antes de invalidar a sessão. `ProviderManager` apaga a credencial do principal após autenticar, e BCrypt usa o custo padrão do Spring nesta etapa. A medição de custo ficará para a revisão de uma eventual demo pública. [Autenticação por formulário](https://docs.spring.io/spring-security/reference/servlet/authentication/passwords/form.html) · [Logout](https://docs.spring.io/spring-security/reference/servlet/authentication/logout.html)

O cadastro normaliza o e-mail e faz um `INSERT ... ON CONFLICT ON CONSTRAINT users_email_unique DO NOTHING`. Uma criação grava uma linha. Uma colisão nessa constraint grava zero linhas e retorna 409. Outras restrições continuam reportadas como falhas distintas. O executor `provision-user` inicia sem HTTP e exige papel técnico ou administrativo e credenciais locais informadas em tempo de execução. O perfil local habilita cadastro e HTTP. O perfil padrão e `public-demo` deixam o cadastro desativado e exigem cookie Secure por padrão. [PostgreSQL INSERT](https://www.postgresql.org/docs/17/sql-insert.html)

## Concorrência e transações

| Estratégia | Vantagem | Custo no caso |
| --- | --- | --- |
| Otimista com `@Version` | Protege as operações que leem e escrevem o mesmo chamado usando JPA e detecta atualização concorrente. | Exige tratar conflito e versionar também comandos que só acrescentam um filho. |
| Pessimista com bloqueio de linha | Serializa a decisão antes de escrever e evita que os dois comandos avancem simultaneamente. | Pode esperar por locks e exige política de timeout. |
| Atualização condicional | Um `UPDATE` com predicado de estado e responsável retorna o número de linhas alteradas. | Excelente para uma operação isolada. Para combinar atribuição, encerramento, comentários e histórico, exige manter com cuidado as regras do agregado e o contexto JPA. |

**Controle de versão.** `Ticket` usa `@Version`. Atribuição e transição atualizam a própria linha. Comentários obtêm `OPTIMISTIC_FORCE_INCREMENT` para participar do controle de versão do chamado. O comentário e seu evento vivem na mesma transação. A falha otimista pode aparecer no flush ou no commit, e o tratamento MVC atua depois de a transação falhar. As mutações concorrentes usam `READ COMMITTED`. A API envia sucesso após o commit. O cliente que recebe 409 pode consultar o estado visível e decidir se envia uma nova operação. [Jakarta Persistence](https://jakarta.ee/specifications/persistence/) · [PostgreSQL e isolamento](https://www.postgresql.org/docs/17/transaction-iso.html)

### Atribuição transacional

O controller recebe o principal da sessão e o DTO. O serviço consulta o chamado com a política de visibilidade compartilhada e resolve o técnico permitido. A camada de identidade confirma que a conta existe e tem papel técnico usando uma projeção. `Ticket.assign` verifica estado e responsável, atualiza os dois juntos e preserva a ordem dos timestamps mesmo se o relógio do servidor recuar.

A transação de escrita opera em `READ_COMMITTED`. O Hibernate controla a versão e faz flush do UPDATE antes de inserir o evento. A transação confirma as duas gravações em conjunto. O tratamento MVC roda após o retorno ou a falha do proxy transacional e reconhece conflitos otimistas como 409, inclusive quando a exceção vem encapsulada. Erros inesperados continuam 500. [SQL, isolamento e roteiro de validação](Concorrencia-E5.md)

### Transições e histórico operacional

O serviço aplica a autorização de resolução ou encerramento ao chamado visível antes de chamar `Ticket.resolve` ou `Ticket.close`. A entidade verifica o estado de origem e altera estado e timestamp. O UPDATE versionado é enviado antes do INSERT de `STATUS_CHANGED` e os dois são confirmados juntos. O tratamento pós-transação da E5 também converte os conflitos otimistas da E6.

O histórico valida a visibilidade com um SELECT de existência. Na mesma transação de leitura `REPEATABLE_READ`, a API consulta e, quando necessário, conta eventos do chamado, ordenados pela chave `id`. O índice da V2 alinha o predicado e a ordenação. O serviço busca os resumos de atores e técnicos em lote e devolve DTOs. [SQL observado e limites](Fluxo-E6.md)

### Comentários e integridade do agregado

O serviço verifica a visibilidade e a permissão do autor antes de consultar a invariante de estado. Com o chamado gerenciado pelo JPA, solicita `OPTIMISTIC_FORCE_INCREMENT`. O Hibernate efetua o UPDATE da versão na preparação do commit mesmo sem alteração de campo do chamado. Comentário e evento já enviados no mesmo contexto são revertidos se a versão mudar. Encerrar continua usando o UPDATE versionado da entidade. A disputa foi verificada nas duas ordens. [SQL e resultados da E7](Integridade-E7.md)

Comentários e histórico usam `REPEATABLE_READ` para obter autorização, página, totais e resumos coerentes com o mesmo snapshot. A conta que vê a fila no início de uma consulta pode receber os dados que já eram visíveis naquele instante. Registros confirmados depois, após a atribuição a outro técnico, não entram nessa resposta. Uma nova consulta após perder a visibilidade recebe 404.

## Listagem de chamados

O Spring Security resolve o principal da sessão antes da chamada ao controller. O controller valida os parâmetros tipados e entrega o principal e os filtros ao serviço. O serviço compõe `TicketAccessPolicy.visibleTo(account)`, também usado pelo detalhe, com a `Specification` de filtros. As duas condições chegam ao PostgreSQL na consulta da página e na contagem, quando necessária.

O repositório projeta as colunas do item e delega ordenação e paginação ao banco. O serviço busca categorias e contas em lote por IDs distintos e monta o DTO dentro de uma transação de leitura `REPEATABLE_READ`. As consultas da mesma resposta compartilham um snapshot. Raiz, contagem e resumos permanecem consistentes entre si mesmo com gravações concorrentes. Entre requisições, a paginação por offset reflete o estado daquele momento. [Consultas e decisão técnica](Consultas-E4.md) · [Spring Data JPA Specifications](https://docs.spring.io/spring-data/jpa/reference/jpa/specifications.html)

## Stack e versões propostas

| Componente | Decisão |
| --- | --- |
| Java e build | Java 21 LTS com atualização de segurança. Imagens Temurin no Docker e Microsoft Build of OpenJDK 21 no teste Windows da E1. Maven 3.9.16 fixado pelo Wrapper, Java release 21. |
| Spring | Spring Boot 4.2.0 GA como base consultada. Spring MVC, Data JPA, Security, Validation, Flyway e Actuator com versões do BOM do Boot. Usar `spring-boot-starter-webmvc` para a stack servlet. |
| Banco | PostgreSQL 17.12 como versão de referência suportada. Usar a mesma major e minor em Compose e Testcontainers. Driver JDBC e `flyway-database-postgresql` gerenciados pelo Boot. |
| Testes | BOM do Boot 4.2.0 gerencia JUnit Jupiter 6.1.3, Testcontainers 2.0.5, Flyway 12.11.0 e JDBC 42.7.14. A E1 usa suíte de infraestrutura com HTTP e PostgreSQL. Mockito ficará para quando houver colaboradores a isolar nas regras da aplicação. |
| Documentação | `springdoc-openapi-starter-webmvc-ui` 3.2.1 é uma release estável disponível no Maven Central, construída para Boot 4.2.0. Fica reservada para a etapa de contrato, sem dependência ou Swagger na E1. |
| Execução e CI | Docker Compose v2, Dockerfile em dois estágios e runner Linux padrão do GitHub Actions. Fixar versões das imagens após verificar as tags e documentar política de atualização. Fixar as Actions oficiais por SHA na implementação. |

Conferir atualizações de segurança e patches compatíveis nas próximas etapas. A E1 valida o Maven, o contexto Spring e o PostgreSQL. A validação dinâmica do Swagger fica para quando a dependência entrar. [Requisitos Spring Boot](https://docs.spring.io/spring-boot/system-requirements.html) · [BOM](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html) · [Springdoc 3.2.1](https://github.com/springdoc/springdoc-openapi/releases/tag/v3.2.1) · [PostgreSQL](https://www.postgresql.org/support/versioning/) · [Maven](https://maven.apache.org/docs/history) · [Flyway e inicialização](https://docs.spring.io/spring-boot/how-to/data-initialization.html)

## Execução, logs e demonstração

Springdoc gera o contrato no perfil local, com os métodos interceptados pelo Spring Security descritos na configuração de OpenAPI. A CI compara o JSON servido com a exportação versionada. Swagger usa a sessão do navegador na mesma origem e o cabeçalho CSRF obtido para a sessão atual.

O perfil `demo-local` adiciona dados fictícios somente no esquema dedicado junto ao perfil `local`. Ele usa os comandos de negócio existentes e pode ser reiniciado sem duplicar a amostra. [Execução E8](Execucao-E8.md)

A configuração da E1 define API e PostgreSQL no projeto Compose `servicedesk-api`. A API espera o healthcheck do banco e então o Flyway aplica as migrations. A porta padrão é `127.0.0.1:8080` e o PostgreSQL usa uma rede e um volume exclusivos, sem publicar porta. V1 carrega somente as três categorias iniciais. O perfil futuro `demo-local` terá contas e chamados fictícios com configuração de senha via ambiente.

A API expõe somente `GET /actuator/health` com estado resumido e sem detalhes. O check de prontidão inclui o banco. Logs registram método, rota sem parâmetros pessoais, status, tempo e ID de requisição. Evitar corpos HTTP, cookies, token CSRF, e-mail, descrição e comentários. Aplicar limites de paginação e tamanho. Antes de deploy público, ocorrem revisão do cadastro, limites contra abuso e conferência de HTTPS da aplicação e TLS verificado do banco.

A demonstração inicial é Compose, Swagger e roteiro reproduzível. Repositórios públicos podem usar runners padrão do GitHub Actions gratuitamente. Render Free com PostgreSQL gerenciado separado, como Neon Free, é uma hipótese para fase posterior. Render documenta suspensão após 15 minutos de inatividade e 750 horas gratuitas mensais compartilhadas por workspace. Neon anuncia plano gratuito sem cartão, com cotas de computação e armazenamento por projeto. Revalidar os limites no dia do deploy. Prosseguir somente com recursos e cotas separados, sem risco de custo ou suspensão do MediaVault e do Modelador. Validar primeiro PostgreSQL 17, TLS, memória, região, retenção e início a frio. Um vídeo e a execução local são alternativas se esse isolamento gratuito ficar inviável. [GitHub Actions](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#choosing-a-runner) · [Render Free](https://render.com/docs/free) · [Neon Free](https://neon.com/pricing) · [Compose e prontidão](https://docs.docker.com/compose/how-tos/startup-order/)

| Risco que pode alterar o plano | Como decidir |
| --- | --- |
| O incremento de versão dos comentários não conflita no momento esperado | Usar T12 como condição de aprovação. Caso o comportamento do provedor dificulte uma solução clara e reproduzível, reavaliar bloqueio pessimista para os comandos do agregado e documentar o impacto. |
| Uma nova página de listagem expõe dados de outro perfil | Validar os totais e cada subrecurso com contas distintas. Revisar os DTOs e o predicado de visibilidade junto de cada nova rota. |
| Cadastro público permite abuso ou coleta de dados reais | Começar com roteiro local, desabilitar o cadastro em eventual demo aberta até revisar limites, provisionamento, retenção e conteúdo de demonstração. |
| Portfólio deixa dúvida sobre autoria e execução | Desenvolver o núcleo em pequenas etapas com David, usar exemplos fictícios e registrar commits, decisões e verificações conforme acontecerem. |
