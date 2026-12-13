# Guia de aprendizagem do ServiceDesk API

Use o [backlog](Backlog-ServiceDesk.md) como sequência de prática. Em cada etapa, David propõe uma solução, implementa uma parte definida, roda os testes e explica o resultado antes de avançar.

| Etapa | Problema e conceitos | Arquivos para trabalhar | Alternativa e exercício de validação | Pergunta de entrevista |
| --- | --- | --- | --- | --- |
| E1 · Projeto e banco | Maven Wrapper, imagem, volume, variáveis e migrations | `pom.xml`, `compose.yaml`, `application.yml`, scripts Flyway | Compare iniciar o PostgreSQL em Compose com instalar localmente. Suba em volume novo, inspecione health e reinicie. | Como outra pessoa reproduz seu ambiente? |
| E2 · Sessão | Hash de senha, cookie, fixação de sessão, papéis e CSRF | `SecurityConfig.java`, cadastro, handlers e `AuthIT.java` | Explique sessão e JWT para um navegador na mesma origem. Exercite requisições com sessão válida e token ausente, depois repita com o token atualizado. | Qual a diferença entre autenticação, autorização e CSRF? |
| E3 · Abertura | DTO, validação, serviço, entidade, FK, 201 e localização | `TicketController.java`, `TicketService.java`, `Ticket.java`, migrations | David implementa a regra de abertura. Compare validação HTTP e constraint do banco. Mostre o chamado e o evento no PostgreSQL. | Onde você assegura que todo chamado novo começa em `OPEN`? |
| E4 · Consulta | Escopo do usuário, predicado compartilhado, paginação e índice composto | `TicketAccessPolicy.java`, `TicketRepository.java`, testes de listagem | Compare filtrar no Java com restringir na query. Com duas contas, mostre que nem os totais expõem chamados privados. | Por que um UUID sozinho não protege um recurso? |
| E5 · Atribuição | Isolamento, locking otimista, flush, commit e 409 | Entidade, serviço de atribuição, handler de conflito e `TicketAssignmentIT.java` | David escreve a regra e o teste com duas transações. Compare `@Version`, bloqueio de linha e atualização condicional. | Qual condição garante que dois técnicos não assumam o mesmo chamado? |
| E6–E7 · Fluxo e histórico | Máquina de estados, rollback, versão de agregado e comentários | Regra de transição, histórico, comentário e testes de integração | David implementa fechamento e revisa o teste de falha no evento. Demonstre a ausência de gravação parcial e explique a proteção da corrida de comentário. | O que fica no banco quando o histórico falha após escrever o chamado? |
| E8 · Demonstração | Documentação por contrato, CI, health e logs sem dados sensíveis | `README.md`, configuração OpenAPI, fixtures e workflow | Troque de máquina ou use checkout limpo. Faça o percurso pelo Swagger e reconstrua uma falha pelo ID de correlação. | Qual foi a menor evidência que comprovou cada decisão técnica? |

## Explicação de dois minutos para preparar depois

1. Descreva a tarefa real de suporte e o fluxo de três perfis.
2. Abra a regra que você escreveu. Explique quais entradas ela valida e como o repositório restringe a consulta à conta.
3. Rode o teste de corrida. Mostre o par 200/409 no teste e um único evento no banco.
4. Explique onde começa a transação, como um erro reverte a operação e o que muda se a aplicação escalar para duas instâncias.
5. Termine com uma limitação observável e um próximo passo coerente com ela.

## Diário de contribuições

Após cada etapa, anotar data, problema, commit, o que David implementou, o que a IA auxiliou, o que David revisou ou alterou e o comando executado com seu resultado. Para mudanças de teste, anotar qual falha o teste detecta. O diário alimenta o README e a preparação de entrevista quando houver evidência. Um item planejado pertence ao backlog até ser feito.

**Primeira participação proposta:** escrever a regra que cria o chamado em `OPEN` com solicitante autenticado e sem responsável, depois explicar como o evento `CREATED` fica na mesma transação. A etapa seguinte de participação é a atribuição concorrente. Esses recortes dão domínio sobre o núcleo do projeto sem exigir implementar toda a infraestrutura de uma vez.
