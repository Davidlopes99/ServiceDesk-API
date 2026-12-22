# M3B — Implantação da demonstração ServiceDesk

## Ambiente e configuração

David aprovou Railway Free e Neon Free e autenticou-se pessoalmente nos dois serviços. Codex preparou a infraestrutura e a correção de liberação do bloqueio PostgreSQL quando não houver espaços ativos (`22347ce`). O repositório permanece privado e a origem é `feature/servicedesk-frontend`.

- Railway: workspace migrado de Trial expirado para Free (US$ 5 de crédito recorrente, sem cartão), com ambiente vazio `servicedesk-demo` dentro do projeto existente. O ambiente anterior e seu volume foram preservados.
- Neon: projeto dedicado `servicedesk-public-demo`, plano Free, banco `servicedesk_public_demo`, conexão direta, região AWS US East 1, escala 0,25–2 CU e suspensão após 5 minutos. O estado Suspended foi observado antes do deploy.
- Uma instância da imagem original `Dockerfile`, frontend e backend na mesma origem, healthcheck `/actuator/health` com 300 s de espera, três novas tentativas após falha, servidor serverless ligado e CI exigida.
- A conexão PostgreSQL usa `sslmode=verify-full`, a fábrica `org.postgresql.ssl.DefaultJavaSSLFactory`, `channelBinding=require`, sem pooling no endpoint Neon. A senha é armazenada no ambiente do Railway e não consta deste documento.

### Variáveis de runtime

| Variável | Valor |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `public-demo,workspace-demo` |
| `SERVER_ADDRESS` | `0.0.0.0` |
| `PORT`, `SERVICEDESK_PORT` | `8080` |
| `SERVICEDESK_DB_URL` | `jdbc:postgresql://<host-direto>/servicedesk_public_demo?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory&channelBinding=require&connectTimeout=10` |
| `SERVICEDESK_DB_USER`, `SERVICEDESK_DB_PASSWORD` | Credenciais do projeto Neon dedicado |
| `JAVA_TOOL_OPTIONS` | `-XX:ActiveProcessorCount=1 -XX:+UseSerialGC -Xms64m -Xmx180m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m -Xss512k` |
| `SERVICEDESK_WORKSPACE_MAX_SESSIONS` | `20` |
| `SERVER_FORWARD_HEADERS_STRATEGY` | `NATIVE` |
| `SERVER_TOMCAT_REMOTEIP_REMOTE_IP_HEADER` | `X-Real-IP` (cabeçalho documentado do proxy Railway; validar contra falsificação) |

Sem acesso TCP público ao backend ou ao banco pelo Railway. O usuário do banco é exclusivo do projeto dedicado e precisa criar schemas para Flyway e removê-los na expiração. Não reutilizar o banco de desenvolvimento. O perfil exige o nome do banco e a verificação de identidade TLS.

## Repouso, custo e atualização

O lease advisory PostgreSQL permanece durante a existência de espaços, protegendo contra limpeza indevida por outra instância. A revisão M3B libera a conexão após o bootstrap e após expirar o último espaço. A admissão precisa recuperar exclusividade antes de criar schemas. O pool possui `minimum-idle=0`, `idle-timeout=60000` e `keepalive-time=0`; o job de limpeza não consulta o banco quando não existem espaços. A janela de inatividade do espaço permanece 30 minutos (60 minutos absolutos). O repouso pode começar apenas após a limpeza, fechamento das conexões e ausência de tráfego. Não utilizar pings externos de manutenção.

Atualizar somente a branch de desenvolvimento com CI aprovada. Se houver lease ativo, aguardar a expiração ou realizar uma parada controlada da instância antiga antes de redeploy. O serviço é demonstração efêmera e o visitante deve poder reiniciar após a atualização. Para rollback, selecionar a implantação anterior conhecida e segura em Railway Deployments; a retenção Free é limitada, portanto conservar os commits e reconstruir o Dockerfile se a imagem não estiver disponível. Não reverter migrações ou apagar o banco para recuperar uma falha. Usar logs de implantação, healthcheck, painel de métricas Railway, compute/monitoring Neon e a CI privada para diagnosticar.

## Evidências e pendências

CI [50337789542](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50337789542) aprovada antes do deploy: 101 Java (19 unitários, 82 integração), 11 Vitest e 27 Playwright, zero falhas, erros ou skips nos XML Java e Playwright, PostgreSQL 17.12 real, Testcontainers, Docker Compose e carga Linux. Artefato baixado com SHA-256 conferido (`a6c01793c15ece88e107367b848a1a0a21dc62b7a29bc23041043135d15c5c2c`). Startup do Compose 29 s, pico cgroup 298.811.392 bytes (285 MiB), CPU média em carga 0,8093 núcleo, 5 conexões, 20 espaços e P95 de listagem 35/116/166/292 ms para 1/5/10/20 visitantes, respectivamente. Banco com 20 espaços: 18.028.211 bytes. A limpeza acelerada levou 12,79 s. Medições realizadas nos containers do runner CI, não no Railway ou Neon. A publicação pública e os resultados do provedor serão registrados após o deploy.

A primeira imagem foi construída, mas falhou no startup durante o binding de `spring.datasource.hikari.schema` (`configuration of the pool is sealed once started`). Foi removida a variável de override `SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT` adicionada no painel; a segunda implantação iniciou corretamente usando os parâmetros Hikari originais testados na CI, com Spring Boot em 24,631 s, Flyway V1–V3 aplicadas em `sd_demo_base`, Hibernate e PostgreSQL 18.7 no Neon. A CI continua testando PostgreSQL 17.12.

### URL e validação pública

[ServiceDesk demo](https://servicedesk-api-servicedesk-demo.up.railway.app/) — publicado em 18/12/2026, revisão `22347ce`. Health e página inicial retornaram HTTP 200. A suíte Playwright `workspace.spec.ts` passou em Chromium/Edge na URL pública (18,6 s, dois contextos isolados), cobrindo abertura, administração, atribuição, comentário, resolução, encerramento, leitura cruzada de chamado e histórico 404, tema escuro, inglês, viewport de 390 px sem overflow horizontal, reset, perda de acesso ao chamado anterior e ausência de erros JavaScript. O SQL do Neon mostrou 2 schemas, 0 usuários em `sd_demo_base`, 9.338.880 bytes no banco e 3 conexões da aplicação. O TLS cliente é obrigatório por `verify-full` com a truststore Java e channel binding; a visão `pg_stat_ssl` do backend gerenciado, intermediado pelo proxy Neon, não comprovou o TLS externo isoladamente.

### Repouso e sustentabilidade observados (22/12/2026)

Após quatro dias, o painel Railway Free (ciclo de 18/12 a 18/01) mostrou US$ 5,00 de crédito restante arredondado e custo acumulado inferior a US$ 0,01, com consumo de containers registrado apenas no dia 18 e volume anterior nos dias seguintes. O painel Neon Free mostrou 0,07 CU-h, 41,41 MB de storage, 14,08 MB de histórico e 124,68 kB de transferência desde 18/12. O banco retornou 0 schemas ativos, 0 usuários compartilhados e 8.577.024 bytes após a reativação. Não há pings artificiais. As evidências sustentam a sustentabilidade no cenário de poucas visitas, com o volume de acesso real ainda a ser acompanhado.

O teste de wake-up depois de vários dias obteve HTTP 502 em 32,05 s na primeira solicitação, seguido de HTTP 200/UP em 0,70 s. Os logs da mesma implantação registraram startup do Spring em 28,459 s, 33,531 s desde o início do processo, confirmando reinício após suspensão. O limite de tempo do proxy pode produzir a página de 502 antes de o Java ficar pronto; uma nova tentativa após alguns segundos recuperou o serviço. Limitação relevante para a futura apresentação ao recrutador: informar que o primeiro acesso pode precisar de recarregamento após 30–40 s e disponibilizar vídeo de contingência. A capacidade de 20 foi verificada no envelope Linux da CI, com 2 visitantes reais testados no provedor; aumentar a carga pública para 20 por uma única rede exigiria relaxar a cota de admissão por IP, que permanece ativa por segurança.

### Verificação suplementar pública de segurança e recursos

Em 22/12, três novos visitantes foram admitidos na mesma rede (2.125, 906 e 984 ms); o quarto, com `X-Real-IP` e `X-Forwarded-For` forjados, recebeu 429 em 250 ms. Sem autenticação, chamados e diretório administrativo responderam 401. Cadastro e login tradicionais retornaram 403; `/v3/api-docs` e `/actuator/env` retornaram 404. O cookie da sessão foi observado com Secure, HttpOnly e SameSite=Lax. O probe PostgreSQL SSLRequest independente validou o hostname e a cadeia do endpoint Neon em TLS 1.3, sem transmitir credenciais. As latências HTTP de verificação ficaram entre 234 e 797 ms para requisições simples aquecidas, em uma rede do Brasil. O painel Railway mostrou aproximadamente 400 MB de memória, pico amostrado de aproximadamente 0,46 CPU e tráfego de saída próximo de 2 kB/s durante as três admissões, com dados recentes ainda incompletos. Esses valores são leituras aproximadas do gráfico do provedor, não picos exatos de cgroup nem resultados de teste com 20 visitantes reais. Limite do serviço: 0,5 GB e 1 vCPU. A regressão CI mede 20 visitantes dentro desse envelope, mas novas medições com redes independentes são necessárias para afirmar a mesma capacidade no provedor real.

**Resultado M3B:** aplicação publicada e funcional, com autenticação anônima de demonstração, três papéis, fluxo completo, isolamento conferido e repouso/reativação comprovados. A regressão total conta 139 testes aprovados. O custo observado é compatível com o plano gratuito em baixa demanda. A limitação de 502 no primeiro cold start e a capacidade simultânea de 20 no ambiente externo permanecem pendências explícitas. Não houve contratação ou upgrade pago. David aprovou o escopo, escolheu as plataformas e realizou os logins. Codex implementou a revisão do lease, executou CI e testes externos, configurou a infraestrutura e documentou a entrega.

Estimativa ilustrativa de crédito Railway com 0,299 GB e 0,8093 vCPU, ambos tratados como constantes de carga intensa: aproximadamente US$ 19,18 por 730 horas ativas. Em 15, 30 e 100 horas ativas, US$ 0,39 / 0,79 / 2,63 antes de tráfego e do volume anterior do workspace. Uma visita de 10 minutos que abandona o espaço pode adicionar cerca de 46–51 minutos de atividade total, contando os 30 minutos de expiração, o fechamento do pool e o intervalo de suspensão (5–10 minutos); visitas sobrepostas compartilham horas ativas. No Neon, 15/30/100 h no mínimo de 0,25 CU representam 3,75/7,5/25 CU-h. Esses cenários são projeções e a cobrança observada deve ser verificada no painel. O Railway pausa quando seu crédito mensal de US$5 é consumido e o Neon Free aplica suas cotas; não há upgrade automático contratado.

Fontes oficiais: [Railway Free](https://docs.railway.com/pricing/free-plan), [tarifas](https://docs.railway.com/pricing), [serverless](https://docs.railway.com/deployments/serverless), [healthchecks](https://docs.railway.com/deploy/healthchecks), [cabeçalhos do proxy](https://docs.railway.com/networking/public-networking/specs-and-limits), [Neon](https://neon.com/docs/introduction/plans), [pgJDBC TLS](https://jdbc.postgresql.org/documentation/use/).
