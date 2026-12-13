# Especificação do ServiceDesk API

**Etapa 4A · proposta para aprovação · 13/12/2026**

## Objetivo e adequação

ServiceDesk API é um sistema original de chamados técnicos para uma equipe de suporte fictícia. Um solicitante registra um problema, um técnico assume o chamado e resolve a ocorrência, e o solicitante encerra o atendimento. O histórico permite conferir quem realizou cada ação e quando.

O domínio é adequado às vagas-alvo porque cria evidências de Java e Spring que podem ser executadas e avaliadas pelo código. A disputa por um chamado demonstra concorrência e persistência real. As visibilidades diferentes por perfil demonstram autorização por recurso. O histórico atômico demonstra transações. O domínio também conversa com sustentação e análise de sistemas, identificadas na auditoria profissional local, e complementa o MediaVault com um fluxo operacional.

## Escopo

| Classe | Funcionalidades |
| --- | --- |
| Essencial | Cadastro de solicitantes, login e logout por sessão, três perfis, categorias iniciais fixas, prioridade, abertura, detalhe e fila de chamados, atribuição, resolução e encerramento, comentários, histórico, busca e filtros paginados, PostgreSQL, migrations, Testcontainers, OpenAPI, Compose, saúde, logs, CI e README. |
| Melhoria | Interface de demonstração simples na mesma origem, gestão de categorias, revisão de prioridade, reatribuição explícita com histórico, operação pública gratuita após validação. |
| Expansão futura | Reabertura, cancelamento, anexos, notificações, SLA, organizações múltiplas, login federado e recuperação de senha. |

MVP com uma equipe, uma API e categorias iniciais “Acesso”, “Equipamento” e “Software”. Cada conta tem um perfil. Cadastro público, quando habilitado, cria somente solicitantes. Técnicos e administradores são provisionados localmente por um operador. Uma demonstração aberta exigiria configuração própria, dados fictícios e revisão de proteção contra abuso.

## Perfis e acesso

| Ação | Solicitante | Técnico | Administrador |
| --- | --- | --- | --- |
| Abrir chamado | Sim, em nome próprio | — | — |
| Listar, ler detalhe, comentários e histórico | Próprios | Fila sem responsável e chamados atribuídos a si | Todos |
| Atribuir chamado aberto | — | Para si | Para um técnico |
| Comentar em chamado visível | Próprio | Atribuído a si | Sim |
| Marcar como resolvido | — | Atribuído a si | Sim |
| Encerrar após resolução | Próprio | — | Sim |

Chamado sem visibilidade retorna **404** em todas as rotas subordinadas. Acesso visível com ação proibida retorna **403**. A fila técnica mostra o conteúdo necessário para triagem e omite e-mails, credenciais e dados de perfil. Usuários e dados são fictícios na demonstração. Comentários são texto simples e visíveis para quem tem acesso ao chamado. O MVP não tem comentários internos nem cadastro de terceiros por um administrador.

## Estados e invariantes

```mermaid
stateDiagram-v2
    state "Aberto" as OPEN
    state "Em atendimento" as IN_PROGRESS
    state "Resolvido" as RESOLVED
    state "Encerrado" as CLOSED
    [*] --> OPEN: Solicitante abre pedido
    OPEN --> IN_PROGRESS: Técnico assume ou admin atribui
    IN_PROGRESS --> RESOLVED: Técnico responsável ou admin resolve
    RESOLVED --> CLOSED: Solicitante titular ou admin encerra
    CLOSED --> [*]
```

- **R1 · Abertura.** O servidor define autor, data, estado `OPEN` e ausência de responsável. Categoria deve existir, prioridade pertence a `LOW`, `MEDIUM` ou `HIGH`. A criação gera um evento.
- **R2 · Atribuição.** Um técnico assume somente para si. Um administrador indica uma conta técnica. A atribuição registra o responsável e muda para `IN_PROGRESS` na mesma transação. O responsável permanece até o encerramento.
- **R3 · Concorrência.** Se duas atribuições válidas observarem a mesma versão, somente uma confirma. A outra recebe 409 sem dados do vencedor. Uma tentativa posterior de um técnico que perdeu visibilidade retorna 404.
- **R4 · Transições.** Somente as setas do diagrama são permitidas. O comando de estado aceita apenas `RESOLVED` ou `CLOSED`. Um comando válido com origem incompatível retorna 409. Nenhuma edição arbitrária ou exclusão de chamado entra no MVP.
- **R5 · Comentário.** Permitido com autorização em `OPEN`, `IN_PROGRESS` ou `RESOLVED`. Em `CLOSED`, uma tentativa autorizada recebe 409. Comentário e encerramento concorrentes respeitam a ordem de confirmação e o controle de versão.
- **R6 · Histórico.** Abertura, atribuição, resolução, encerramento e comentário geram eventos novos. O evento de comentário vincula o comentário por ID. Histórico não guarda o texto duplicado, segredos ou e-mails. Falha na escrita de qualquer parte reverte toda a operação.
- **R7 · Consulta.** Busca no título e filtros de status, prioridade e categoria são aplicados junto do escopo de visibilidade, antes da contagem e paginação.

## Aceitação do MVP

1. Em instalação limpa, o solicitante cadastra a própria conta, entra, abre um chamado e vê seu histórico. Uma segunda conta de solicitante não vê o chamado, nem por ID direto.
2. Dois técnicos autenticados disputam um chamado aberto em teste com PostgreSQL. Há um vencedor, um conflito 409 e um único evento de atribuição.
3. O responsável resolve, o solicitante encerra e o sistema recusa uma alteração autorizada de um chamado encerrado. Um técnico sem atribuição perde acesso após a atribuição a outra conta.
4. Uma falha real durante a escrita do histórico deixa estado, versão e conjunto de eventos anteriores intactos. Consulta paginada respeita todos os filtros e o escopo de acesso.
5. Compose, Swagger local, health, CI e README permitem que outra pessoa reproduza o percurso. A primeira publicação depende da aprovação e da implementação verificável.

Próximos documentos: [Arquitetura](Arquitetura-ServiceDesk.md) · [Modelo relacional](Modelo-Relacional.md) · [Contrato da API](Contrato-API.md) · [Testes](Plano-de-Testes.md) · [Backlog](Backlog-ServiceDesk.md) · [Aprendizagem](Guia-de-Aprendizagem.md)
