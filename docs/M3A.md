# M3A — Espaços de trabalho para demonstração

David aprovou o isolamento por visitante, critérios de segurança, limites iniciais, execução em CI e avaliação de hospedagem gratuita. Codex implementou o perfil de demonstração, integração React, testes e instrumentação. O ambiente de demonstração permanece privado.

## Arquitetura

O perfil dedicado `public-demo,workspace-demo` exige um banco PostgreSQL chamado `servicedesk_public_demo`. O perfil normal usa a configuração existente. Na demo, cada visitante recebe um schema PostgreSQL aleatório `sd_ws_<uuid>`, provisionado pelas migrations Flyway V1–V3, com três identidades fictícias e quatro chamados em estados distintos. O schema `sd_demo_base` é usado para o bootstrap do Hibernate e não contém contas ou chamados da demonstração. O backend, os serviços de negócio, as regras de visibilidade, as constraints, os DTOs e os endpoints de chamados continuam compartilhados.

O identificador do espaço fica em atributo da HttpSession. Um filtro aplica o contexto, e Hibernate seleciona o schema ao adquirir a conexão, restaura o schema base ao devolvê-la e valida a seleção. A associação não é determinada por dados enviados no corpo, query ou cabeçalho da requisição. A sessão permite trocar para uma das três identidades do próprio schema com renovação de JSESSIONID e token CSRF. Cada usuário sintético tem UUID independente; administrador gerencia apenas o seu espaço. Cadastro e login convencional são bloqueados. O formulário da demo oferece cenários e comentários pré-definidos com validação da lista permitida também no backend. A versão convencional mantém texto livre.

Os limites iniciais são 20 espaços, 30 min ociosos, 60 min absolutos, 5 chamados (4 de exemplo + 1 novo), 10 comentários por chamado, 60 requisições em janela móvel de um minuto, e 3 aberturas por IP/10 min, com teto global de 20 no mesmo intervalo. Um lock por workspace serializa operações daquele espaço, inclusive checagem das cotas; as transações e controle otimista originais continuam ativos. O job agendado retira espaços expirados após adquirir o lock e remove apenas schemas com prefixo e UUID previstos. Reinício do processo invalida sessões temporárias e remove schemas órfãos do banco dedicado por meio de lock PostgreSQL de exclusividade de instância. Uma instância é o modelo operacional desta etapa.

Conexão direta PostgreSQL é requisito. Pooler em modo transação não preserva search_path ou advisory lock de sessão; um endpoint Neon com sufixo pooler é incompatível. O ambiente externo exige TLS com sslmode=verify-full. O Compose usa rede privada, sem porta pública do banco e com bind de loopback da API. O proxy HTTPS de teste é dedicado ao loopback e usa certificado temporário somente para provar cookies Secure nos navegadores.

## Hospedagem gratuita — investigação em 18/12/2026

| Alternativa | CPU / RAM | Persistência e cotas | Segurança de custo / limitações |
| --- | --- | --- | --- |
| Render Free + Render PostgreSQL Free | Web 0,1 CPU / 512 MB; banco 0,1 CPU / 256 MB | Banco 1 GB, 30 dias de duração, 100 conexões, 750 horas web por workspace/mês | Sem cartão o excesso de tráfego suspende serviços e o excesso de build impede novos builds. Cold start próximo de 1 min após 15 min inativo. A expiração periódica do banco exige recriação manual. |
| Render Free + Neon Free | Web 0,1 CPU / 512 MB; PostgreSQL 0,25 CU equivale a 1 GB RAM; até 2 CU | Neon 100 CU-h/projeto/mês, 1 GB/projeto, 5 GB de tráfego/projeto; suspensão após 5 min inativo; dados não excluídos por atingir a cota | Render e Neon permitem plano gratuito sem cartão; suspensão ao atingir cotas. Conexão direta TLS; não usar pooler transacional. No Neon, 0,25 CU constante usa os 100 CU-h em 400h ativas. Verificar comportamento de conexão após suspensão e tráfego externo no deploy real. |
| Railway Free | Até 1 vCPU / 0,5 GB por serviço | US$5 de uso mensal, 1 projeto/3 serviços, PostgreSQL em volume de 0,5 GB; tráfego e compute consomem o mesmo crédito | Sem cartão, suspensão ao consumir crédito, serviços ociosos dormem após 5–10 min sem tráfego de saída. Alternativa viável para experimentar, mas JVM e banco podem consumir o crédito mensal rapidamente. |
| Fly.io Free | Varia por Machine | US$5 de uso mensal após adicionar cartão | Cartão exigido, mudança automática para camada cobrada ao atingir o crédito. Excluído. |
| Koyeb Free | 0,1 CPU / 512 MB, 2 GB SSD | Banco gratuito 0,25 vCPU, 1 GB RAM, 1 GB armazenamento e 5h ativas/mês | Verificação com cartão e pré-autorização segundo FAQ; plano pago cobra excedentes. Rejeitado pelas restrições de custo e janela curta do banco. |

Recomendação provisória: Render Free web em workspace gratuito próprio, sem meio de pagamento, com Neon Free em projeto próprio dedicado ao ServiceDesk, sem upgrade. Mantém PostgreSQL e evita expiração fixa de 30 dias do banco Render. Cotas do Render são por workspace e o MediaVault não deve compartilhar consumo. A documentação pública não garante disponibilidade contínua e o limite de recursos deve ser testado sob carga. Nenhuma conta ou serviço foi criado. Railway é candidata de contingência se Render não oferecer workspace separado ou CPU adequada; a opção sem cartão suspende serviços ao esgotar o crédito. Verificar o IP remoto real no proxy do provedor antes de definir a cota de criação por IP, sem aceitar cabeçalhos arbitrários do cliente. A confirmação de que a conta efetivamente permanece Free e sem meio de pagamento, operação após cold start, região, TLS e recuperação de conexões na hospedagem real pertencem à M3B.

Fontes: [Render Free](https://render.com/docs/free), [Render Compute Plans](https://render.com/docs/compute-plans), [Render FAQ sobre cobrança](https://render.com/docs/faq), [Neon Plans](https://neon.com/docs/introduction/plans), [Neon FAQ](https://neon.com/faqs), [Neon connection pooling](https://neon.com/docs/connect/connection-pooling), [Koyeb Pricing FAQ](https://www.koyeb.com/docs/faqs/pricing), [Koyeb Databases](https://www.koyeb.com/docs/databases), [Railway Free Plan](https://docs.railway.com/pricing/free-plan), [Railway Pricing](https://docs.railway.com/pricing), [Fly.io pricing](https://fly.io/pricing/).

## Execução e validação

O arquivo `compose.workspace.yaml` define o ambiente exclusivo e a limitação de runtime Linux (512 MiB, 0,1 CPU), banco emulado com 1 GiB e 0,25 CPU; 0,25 CU Neon representa memória de 1 GB e recurso associado, sem equivalência garantida com CPU Docker. Controle de heap, metaspace, code cache, threads e GC é feito por configuração JVM; a medida relevante é o consumo total do cgroup, incluindo memória nativa. O teste de carga exercita 1, 5, 10 e 20 visitantes ativos, fluxos completos dos recém-criados em paralelo e listagens simultâneas de todos. O ambiente CI aumenta somente a cota de criação por IP para representar visitantes de redes diferentes usando localhost, mantendo o limite global de 20. O teste de expiração usa configuração reduzida e verifica exclusão do schema e HTTP 401.

A suíte local inicial aprovou 99 Java (19 unitários, 80 integração) e 11 Vitest, em PostgreSQL 17.12. Os dois testes HTTP novos confirmaram projeção administrativa, acesso cruzado 404, quota de comentários e chamados em corrida, renovação de CSRF, reset, capacidade e limite 429, expiração e limpeza. A primeira tentativa de Playwright HTTP mostrou que WebKit não transmite cookie Secure por loopback sem TLS; os testes foram adequados para HTTPS, sem alterar a configuração de segurança do servidor. A revisão de navegador também revelou uma sequência rápida capaz de atingir 60 requisições por minuto, motivando redução de chamadas e preservação da rota durante a troca de perfil. Resultados finais pendentes da CI.

O serviço permanece privado; M3B aguarda aprovação e nenhuma infraestrutura pública está autorizada nesta etapa.

### Reproduzir em ambiente de desenvolvimento

Defina `SERVICEDESK_DB_PASSWORD` com um segredo local fictício e execute `docker compose -f compose.workspace.yaml up --build --wait --wait-timeout 240`. A API fica vinculada ao endereço de loopback; o banco recebe volume dedicado. A validação Playwright utiliza o terminador TLS local em `docs/scripts/workspace-proxy.py`, com certificado de teste. O script `docs/scripts/workspace-load.py` mede os containers pelo cgroup v2 e verifica os fluxos reais. Para hospedar externamente, use URL JDBC direta com `sslmode=verify-full`; a exceção de rede privada do Compose é explicitamente habilitada somente no manifesto de desenvolvimento.

Após reduzir chamadas redundantes na troca de perfil e preservar a rota atual, o fluxo rápido de abertura, administração, atendimento, comentário, resolução, encerramento e reset passou nos três navegadores com a cota original de 60 requisições. O perfil também verifica se o schema selecionado corresponde ao workspace; a perda de conexão que mantém o advisory lock sinaliza indisponibilidade na saúde do serviço para permitir reinicialização segura. O comportamento exato da recuperação no provedor permanece para a M3B.

### Ensaio complementar de segurança em PostgreSQL real

O limite padrão de 3 novas sessões/IP em 10 minutos recusou uma quarta criação mesmo com `X-Forwarded-For` forjado. O teste local interrompeu deliberadamente a conexão PostgreSQL que mantinha o advisory lock exclusivo, somente em banco descartável. O health retornou 503/DOWN, a sessão anterior recebeu 401 e uma tentativa de abertura recebeu 503. Após iniciar outro processo no mesmo banco, a consulta confirmou zero schemas de workspace órfãos.

O banco de teste teve 9.893.555 bytes com três espaços semeados e 8.902.323 bytes após a remoção. A diferença observada foi 991.232 bytes, cerca de 0,315 MiB por espaço nessa amostra. Isso permite estimar apenas a ordem de grandeza do armazenamento lógico/materializado: 20 espaços semelhantes adicionariam cerca de 6,3 MiB, sem contar WAL, bloat de operações posteriores, índices adicionais, retenção de histórico e backups do provedor.

## Medição efetiva do Render (perfil Linux de 0,1 CPU / 512 MiB)

A CI [50296732186](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50296732186) mediu inicialização do Compose em 171 s; o benchmark passou em 1, 5, 10 e 20 visitantes, mas a suíte de navegador ainda usava seletores ambíguos. A revisão `d9fd64a` na [CI 50297740565](https://github.com/Davidlopes99/ServiceDesk-API/actions/runs/50297740565) mediu novamente, com a tabela abaixo. Os 99 Java, 11 Vitest e 24 Playwright normais, Testcontainers, Compose e SQL de concorrência passaram antes da etapa de carga.

| Visitantes ativos | P95 abertura (ms) | P95 operações (ms) | P95 listas simultâneas (ms) | Pico amostrado RAM (MiB) | Conexões máximas |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | 19400,90 | 9799,97 | 698,45 | 270,3 | 3 |
| 5 | 11502,47 | 2100,40 | 1498,27 | 271,4 | 5 |
| 10 | 10603,15 | 4000,65 | 2793,93 | 274,8 | 5 |
| 20 | 14797,02 | 5293,66 | 3993,09 | 280,0 | 5 |

O pico total do cgroup foi 296.931.328 bytes (283,2 MiB), sem OOM. CPU média 0,0994 núcleos, praticamente todo o orçamento de 0,1 CPU. O 21º espaço recebeu 429. Inicialização do Compose 231 s. Na etapa posterior de reinício após a carga, a espera curl de aproximadamente 200 s terminou enquanto o Spring ainda inicializava. Portanto o benchmark Render provou capacidade de memória e operações de até 20 espaços, mas a revisão da CI não concluiu reinício e navegador nesse envelope. A lentidão de startup desaconselha Render como primeira escolha para um visitante de portfólio.

A revisão `53c460d` mantém o mesmo produto e parametriza o ambiente de medição para testar Railway Free, usando 1 CPU e 500.000.000 bytes de RAM (conservador em relação a 0,5 GB), banco local dedicado 0,25 CPU / 1 GiB e comparação de latências. Para reproduzir Render, defina WORKSPACE_API_CPUS=0.1 e WORKSPACE_API_MEMORY=512m. O teste Railway inclui reinício, fluxo de navegador em HTTPS e expiração com tempos reduzidos explícitos. A escolha final depende dos resultados e da disponibilidade real na M3B.
