# Validação de infraestrutura

## Ambiente e autorização

Em 15/12/2026, o Windows tinha Compose portátil 5.8.1. O comando `docker compose config -q` passou. O comando `docker compose ps` falhou porque o pipe `docker_engine` estava ausente. Docker CLI, Docker Desktop, serviço Docker, Podman e nerdctl não estavam disponíveis nos locais verificados. O executável `wsl.exe` informou que o subsistema não estava instalado.

O GitHub autenticou `Davidlopes99`. O nome estava disponível, o painel confirmou GitHub Free com cota disponível e sem método de pagamento, e a API confirmou Actions habilitado no [repositório privado](https://github.com/Davidlopes99/ServiceDesk-API). O envio preservou o histórico existente. [Regras de cobrança do GitHub Actions](https://docs.github.com/en/billing/concepts/product-billing/github-actions)

## Comandos e evidências

O runner efetivamente usado foi Ubuntu 24.04.5 LTS, Java Temurin 21.0.13, Docker Engine 28.0.4, Compose 2.38.2, Maven Wrapper 3.9.16, Testcontainers 2.0.5 e PostgreSQL 17.12. O runtime da imagem executou `curl` 8.23.0. A CI desativa explicitamente as variáveis da alternativa nativa. Ela executa `docker info`, `sh ./mvnw -B -ntp clean verify`, soma os XMLs de Surefire e Failsafe e exige zero skips. O build aplica V1–V3, verifica o OpenAPI exportado e empacota o JAR.

O smoke executa `docker compose up --build --wait` em um projeto exclusivo do job. Verifica o usuário em execução, portas publicadas, rede, volume, `curl` e `pg_isready`. A inspeção procura as senhas fictícias geradas para o job no metadata e no histórico da imagem. O Dockerfile e o contexto de build também foram revisados.

O roteiro valida um chamado atendido com comentário e histórico. Após `docker compose restart api`, espera pelo endpoint de saúde com `curl` e confirma os mesmos IDs dos containers. Após `docker compose up --force-recreate --wait`, confirma IDs novos, as mesmas linhas da tabela Flyway e a leitura do chamado por uma nova sessão. A rotina de saída remove os containers, a rede e o volume descartável do projeto da execução. Os relatórios XML e logs do Compose são retidos como artefato privado do workflow.

### Resultado da execução

A [primeira execução](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49537395733) aprovou 17 testes unitários e 75 de integração, com zero falhas, erros ou skips. O Docker construiu a imagem, subiu os serviços e concluiu o fluxo inicial. A etapa de persistência parou porque `docker compose up --wait`, usado depois do restart, recriou a API e mudou o ID do container. [Relatórios da primeira execução](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49537395733/artifacts/16878895962)

A [segunda execução](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49538219004) também aprovou os 92 testes. O Compose 2.38.2 do runner rejeitou `start --wait`. A correção seguinte espera pela saúde da API com `curl` sem fazer uma nova operação no Compose. A checagem dos IDs continua obrigatória. [Relatórios da segunda execução](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49538219004/artifacts/16879016713)

A [execução final](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49538890603) aprovou todas as etapas no commit `de61fdf`. Os testes usaram instâncias descartáveis de `postgres:17.12`, confirmadas pelo log de criação e conexão do Testcontainers. O build limpo verificou o OpenAPI e produziu o JAR. [Artefato privado com XML e logs do Compose](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/49538890603/artifacts/16879716493)

| Verificação | Resultado |
| --- | --- |
| Surefire e Failsafe | 17 unitários e 75 de integração, com zero falhas, erros ou skips. |
| Imagem e Compose | Build concluído. Banco e API saudáveis. API respondeu HTTP 200 com `UP`. O `curl` da imagem e o `pg_isready` funcionaram. |
| Isolamento de execução | UID diferente de zero, API em loopback e PostgreSQL sem porta publicada. Rede e volume próprios do job. Nenhuma senha gerada apareceu no metadata ou no histórico da imagem. |
| Reinício da API | IDs de container preservados. Novo login confirmou chamado encerrado, comentário e cinco eventos. |
| Recriação completa | IDs dos dois containers mudaram. Ambos recuperaram a saúde. Novo login recuperou o mesmo chamado, comentário e histórico. As versões V1–V3, checksums e datas de instalação do Flyway ficaram iguais. |
| Limpeza | Log confirmou remoção dos dois containers, da rede e do volume descartável. |

Os logs e XMLs das três execuções foram copiados para o diretório local de evidências fora do repositório. A validação Docker local continua indisponível no Windows. A CI Linux encerra a pendência de reprodutibilidade. A conta usou a cota incluída, sem contratação de serviços, cadastro de pagamento ou aumento de limites.

## Conceitos para a entrevista

| Conceito | Exemplo do projeto |
| --- | --- |
| Imagem e container | A imagem embala o JRE, o JAR e o `curl`. O container executa a imagem com configuração própria, incluindo o nome do banco recebido no ambiente. |
| Build em múltiplos estágios | O estágio JDK compila com Maven. O estágio JRE copia o JAR e executa com o usuário `servicedesk`. |
| Rede | A API resolve `db` na rede do Compose e conecta em 5432. No host fica publicada só a porta da API em `127.0.0.1`. |
| Healthcheck | `pg_isready` sinaliza prontidão do PostgreSQL. O `curl` consulta o health da API, que também reflete o banco. |
| Volume | O diretório de dados do PostgreSQL fica fora do sistema de arquivos descartável do container. A recriação mantém o volume e permite recuperar histórico e estado com outra sessão. |
| Testcontainers e PostgreSQL real | A suíte sobe PostgreSQL descartável e aplica Flyway. Assim testa as FKs compostas, os conflitos entre transações e as diferenças entre flush e commit no mesmo mecanismo usado pelo projeto. |
| GitHub Actions, CI e CD | A CI repete verificações em um runner Linux limpo e guarda relatórios. CD automatizaria a entrega ou implantação depois da validação. O workflow atual termina nos testes. |

**Demonstração curta.** Mostre a execução Linux e os totais de XML. Em seguida, apresente o smoke, destaque a mudança dos IDs na recriação e mostre o histórico que persistiu. Termine com o teste de concorrência da E7 e o rollback confirmado no PostgreSQL. [Evidência do agregado](Integridade-E7.md)
