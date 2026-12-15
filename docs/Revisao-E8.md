# Revisão de segurança, qualidade e publicação

## Segurança

| Área | Resultado da revisão |
| --- | --- |
| Identidade e elevação de privilégios | Cadastro público cria apenas `REQUESTER`. Perfis técnicos e administrativos passam pelo provisionamento local de processo. O seed requer `local,demo-local`, com esquema próprio, e fica desativado no perfil público. |
| Sessão e CSRF | Spring Security troca o ID após login e invalida a sessão no logout. O cookie usa HttpOnly e SameSite=Lax. Secure continua obrigatório nos perfis padrão e público. Mutações mantêm CSRF inclusive no Swagger. |
| Autorização por recurso | Detalhe, listagem, comentários e histórico usam o principal da sessão. As listagens mantêm escopo e contagem no banco. Comentários e histórico verificam a visibilidade no mesmo snapshot que os dados. |
| Validação e dados | Entradas tipadas, tamanhos limitados, enum, rejeição de campos desconhecidos e paginação limitada. A E8 fechou a aceitação de chaves JSON duplicadas e de um segundo documento após o primeiro. O texto do comentário é armazenado como texto. |
| SQL e concorrência | Predicados JPA e SQL nativo de cadastro usam parâmetros. As disputas por versão, os rollbacks e a FK composta continuam cobertos pelos testes E3–E7. |
| Erros e diagnóstico | Problem Details preserva mensagem genérica e ID de correlação. O log usa método, template da rota, status, duração e ID. Erros internos acrescentam classes da falha e SQLSTATE. O logger JDBC do Hibernate deixa de emitir detalhes do PostgreSQL que poderiam conter a linha rejeitada. O teste de logs verificou sentinelas de e-mail, senha, token, UUID, query e comentário. |
| Superfície HTTP | Actuator expõe apenas saúde resumida. A integração futura está prevista para a mesma origem. Swagger e OpenAPI dinâmico ficam fora do perfil público. |
| Dependências | OSV consultado para 110 coordenadas Maven de runtime resolvidas, com zero avisos retornados. A consulta é um retrato pontual da cobertura do banco de avisos. |
| Credenciais e arquivos | Gitleaks 8.30.1 verificou o histórico Git e a árvore local com zero alertas. O ambiente usa valores externos. A amostra `.env.example` tem senha vazia. Os testes usam contas fictícias. |

## Qualidade e cobertura

As mudanças mantiveram os módulos identity, category e ticket. A E8 documenta os endpoints que já existem e separa a inicialização do ambiente de demonstração do serviço normal. As consultas de chamados, comentários e histórico continuam usando projeções ou resumos em lote. A verificação de contrato usa o documento gerado pelo mesmo aplicativo, com falha em caso de divergência.

A regressão percorre os comandos HTTP, SQL, sessões, validação e transações. As evidências mais fortes são os testes de falha real no PostgreSQL e as corridas com sessões e transações independentes. O risco menos coberto permanece na execução em Docker e no runner Linux, que engloba imagem, healthcheck do container, volume e Testcontainers. A cobertura foi avaliada pelos comportamentos exercitados, sem fixar uma meta percentual.

## Licença e publicação

O histórico local atribui os commits ao Codex. David Lopes definiu a direção do projeto e aprovou critérios e decisões. O projeto inclui Maven Wrapper e dependências de terceiros gerenciadas pelo Maven. Os POMs de Spring Boot, Hibernate ORM, Springdoc e Swagger UI indicam Apache-2.0. O JDBC PostgreSQL indica BSD-2-Clause. A licença a aprovar para o código do projeto não substitui os avisos e licenças de terceiros. Preserve os cabeçalhos do Maven Wrapper e, se houver distribuição de JAR ou imagem, confira os avisos das dependências embarcadas.

**Proposta para aprovação: MIT.** Permite usar, modificar e redistribuir o código, inclusive comercialmente, mantendo o aviso de autoria e a licença, com exclusão de garantias. Nenhum arquivo de licença definitiva foi aplicado. [SPDX · MIT License](https://spdx.org/licenses/MIT.html)

Antes de tornar público, confirmar a licença e o titular dos direitos e revisar o inventário de dependências e avisos no formato de distribuição escolhido. Manter `.env`, credenciais, logs, dados locais e artefatos de build fora do Git. A revisão de 15/12/2026 obteve zero alertas no Gitleaks 8.30.1 para a árvore e o histórico revisados. Os nomes de contas dos exemplos reservam `.invalid`. Flyway declara Apache-2.0 no POM pai e Testcontainers declara MIT. As licenças verificadas são compatíveis com o uso de MIT para o código próprio, mantendo os avisos aplicáveis às dependências. O remoto foi criado privado para a CI autorizada, sem deploy. [Validação de infraestrutura](Validacao-Infraestrutura.md)

A inspeção complementar do histórico buscou caminhos pessoais, blocos de chave privada, arquivos de ambiente fora da amostra, logs e artefatos de build por nome. A amostra `.env.example` tem senha vazia. A identificação profissional no README e a atribuição dos commits foram preservadas.
