import { createContext, useContext } from 'react'

export type Locale = 'pt-BR' | 'en'
export const translations = {
  "overview": [
    "Visão geral",
    "Overview"
  ],
  "queue": [
    "Chamados",
    "Tickets"
  ],
  "newTicket": [
    "Abrir chamado",
    "New ticket"
  ],
  "login": [
    "Entrar",
    "Sign in"
  ],
  "logout": [
    "Sair",
    "Sign out"
  ],
  "register": [
    "Criar conta",
    "Create account"
  ],
  "email": [
    "E-mail",
    "Email"
  ],
  "password": [
    "Senha",
    "Password"
  ],
  "confirmation": [
    "Confirme a senha",
    "Confirm password"
  ],
  "name": [
    "Nome completo",
    "Full name"
  ],
  "showPassword": [
    "Mostrar senha",
    "Show password"
  ],
  "hidePassword": [
    "Ocultar senha",
    "Hide password"
  ],
  "loginHelp": [
    "Acesse sua conta para acompanhar os chamados.",
    "Sign in to track service requests."
  ],
  "registerHelp": [
    "Crie uma conta de solicitante para abrir chamados.",
    "Create a requester account to submit tickets."
  ],
  "accountCreated": [
    "Conta criada. Entre para continuar.",
    "Account created. Sign in to continue."
  ],
  "demo": [
    "Ambiente de demonstração com dados fictícios",
    "Demo environment with fictional data"
  ],
  "portal": [
    "Atendimento de TI",
    "IT support"
  ],
  "menu": [
    "Alternar navegação",
    "Toggle navigation"
  ],
  "skip": [
    "Ir para o conteúdo",
    "Skip to content"
  ],
  "light": [
    "Tema claro",
    "Light theme"
  ],
  "dark": [
    "Tema escuro",
    "Dark theme"
  ],
  "language": [
    "Idioma",
    "Language"
  ],
  "REQUESTER": [
    "Solicitante",
    "Requester"
  ],
  "TECHNICIAN": [
    "Técnico",
    "Technician"
  ],
  "ADMIN": [
    "Administrador",
    "Administrator"
  ],
  "OPEN": [
    "Aberto",
    "Open"
  ],
  "IN_PROGRESS": [
    "Em atendimento",
    "In progress"
  ],
  "RESOLVED": [
    "Resolvido",
    "Resolved"
  ],
  "CLOSED": [
    "Encerrado",
    "Closed"
  ],
  "LOW": [
    "Baixa",
    "Low"
  ],
  "MEDIUM": [
    "Média",
    "Medium"
  ],
  "HIGH": [
    "Alta",
    "High"
  ],
  "loading": [
    "Carregando…",
    "Loading…"
  ],
  "saving": [
    "Enviando…",
    "Submitting…"
  ],
  "retry": [
    "Tentar novamente",
    "Try again"
  ],
  "network": [
    "Não foi possível conectar ao ServiceDesk. Tente novamente.",
    "Could not connect to ServiceDesk. Try again."
  ],
  "requestFailed": [
    "Não foi possível concluir a operação.",
    "The operation could not be completed."
  ],
  "invalidFields": [
    "Revise os campos indicados.",
    "Review the highlighted fields."
  ],
  "expired": [
    "Sua sessão expirou. Entre novamente.",
    "Your session expired. Sign in again."
  ],
  "invalidCredentials": [
    "E-mail ou senha incorretos.",
    "Incorrect email or password."
  ],
  "csrf": [
    "A proteção da sessão foi renovada. Revise e envie novamente.",
    "Session protection was refreshed. Review and submit again."
  ],
  "registrationDisabled": [
    "O cadastro está desabilitado neste ambiente.",
    "Registration is disabled in this environment."
  ],
  "emailUnavailable": [
    "Este e-mail está indisponível para cadastro.",
    "This email is unavailable for registration."
  ],
  "accessDenied": [
    "Esta conta não tem permissão para essa operação.",
    "This account cannot perform this action."
  ],
  "notFound": [
    "O chamado não está disponível para esta conta.",
    "This ticket is unavailable to this account."
  ],
  "resourceUnavailable": [
    "O recurso solicitado está indisponível.",
    "The requested resource is unavailable."
  ],
  "missingPage": [
    "Página não encontrada",
    "Page not found"
  ],
  "versionConflict": [
    "Outra operação alterou o chamado. Confira os dados atualizados antes de tentar novamente.",
    "Another operation changed the ticket. Review the latest details before trying again."
  ],
  "stateConflict": [
    "O estado atual do chamado não permite essa ação. Confira os dados atualizados.",
    "The current ticket status does not allow this action. Review the latest details."
  ],
  "badPassword": [
    "Use pelo menos 12 caracteres e no máximo 72 bytes UTF-8.",
    "Use at least 12 characters and at most 72 UTF-8 bytes."
  ],
  "mismatch": [
    "As senhas devem ser iguais.",
    "The passwords must match."
  ],
  "fieldInvalid": [
    "Confira os limites deste campo.",
    "Check this field’s requirements."
  ],
  "title": [
    "Título",
    "Title"
  ],
  "reference": [
    "Referência",
    "Reference"
  ],
  "description": [
    "Descrição",
    "Description"
  ],
  "category": [
    "Categoria",
    "Category"
  ],
  "priority": [
    "Prioridade",
    "Priority"
  ],
  "status": [
    "Estado",
    "Status"
  ],
  "requester": [
    "Solicitante",
    "Requester"
  ],
  "assignee": [
    "Responsável",
    "Assignee"
  ],
  "unassigned": [
    "Sem responsável",
    "Unassigned"
  ],
  "createdAt": [
    "Criado em",
    "Created"
  ],
  "updatedAt": [
    "Atualizado em",
    "Updated"
  ],
  "search": [
    "Pesquisar por título",
    "Search by title"
  ],
  "all": [
    "Todos",
    "All"
  ],
  "assignedToMe": [
    "Atribuídos a mim",
    "Assigned to me"
  ],
  "scopeRequester": [
    "Chamados abertos pela sua conta.",
    "Tickets submitted by your account."
  ],
  "scopeTechnician": [
    "Fila aberta e chamados atribuídos à sua conta.",
    "Open queue and tickets assigned to your account."
  ],
  "scopeAdmin": [
    "Todos os chamados visíveis à administração.",
    "All tickets visible to administrators."
  ],
  "visibleTotals": [
    "Totais no escopo da sua conta",
    "Totals within your account’s scope"
  ],
  "clear": [
    "Limpar filtros",
    "Clear filters"
  ],
  "listSize": [
    "Itens por página",
    "Items per page"
  ],
  "previous": [
    "Anterior",
    "Previous"
  ],
  "next": [
    "Próxima",
    "Next"
  ],
  "page": [
    "Página",
    "Page"
  ],
  "items": [
    "registros",
    "records"
  ],
  "item": [
    "registro",
    "record"
  ],
  "results": [
    "Resultados",
    "Results"
  ],
  "empty": [
    "Nenhum chamado neste recorte.",
    "No tickets match this view."
  ],
  "pageLimit": [
    "Limite de paginação atingido. Refine os filtros.",
    "Page limit reached. Narrow your filters."
  ],
  "back": [
    "Voltar aos chamados",
    "Back to tickets"
  ],
  "chooseCategory": [
    "Selecione uma categoria",
    "Select a category"
  ],
  "submitTicket": [
    "Registrar chamado",
    "Submit ticket"
  ],
  "details": [
    "Detalhes",
    "Details"
  ],
  "actions": [
    "Ações do chamado",
    "Ticket actions"
  ],
  "assignSelf": [
    "Assumir chamado",
    "Take ownership"
  ],
  "assign": [
    "Atribuir técnico",
    "Assign technician"
  ],
  "assigneeId": [
    "Técnico responsável",
    "Assigned technician"
  ],
  "assigneeHelp": [
    "Escolha um técnico para assumir este chamado.",
    "Choose a technician to take ownership of this ticket."
  ],
  "chooseComment": ["Selecione um comentário fictício", "Choose a fictional comment"],
  "tryDemo": ["Experimente o ServiceDesk", "Try ServiceDesk"],
  "workspaceIntro": ["Explore uma sessão fictícia temporária e os três perfis, sem cadastro.", "Explore a temporary fictional workspace and all three roles without registering."],
  "startDemo": ["Iniciar demonstração", "Start demo"],
  "workspaceNotice": ["Demonstração temporária · dados fictícios", "Temporary demo · fictional data"],
  "demoRole": ["Perfil da demonstração", "Demo role"],
  "resetDemo": ["Reiniciar demonstração", "Reset demo"],
  "resetConfirm": ["Reiniciar apaga os dados deste espaço fictício. Continuar?", "Resetting clears this fictional workspace. Continue?"],
  "demoUnavailable": ["Demonstração temporariamente indisponível. Tente novamente.", "Demo temporarily unavailable. Try again."],
  "demoLimit": ["Limite da demonstração atingido. Aguarde ou reinicie quando disponível.", "Demo limit reached. Wait or reset when available."],
  "searchTechnician": ["Pesquisar técnico por nome", "Search technician by name"],
  "chooseTechnician": ["Selecione um técnico", "Select a technician"],
  "noTechnicians": ["Nenhum técnico encontrado.", "No technicians found."],
  "technicianSearchHint": ["Digite pelo menos dois caracteres para pesquisar.", "Enter at least two characters to search."],
  "badUuid": [
    "Informe um UUID válido.",
    "Enter a valid UUID."
  ],
  "resolve": [
    "Marcar como resolvido",
    "Mark as resolved"
  ],
  "close": [
    "Encerrar chamado",
    "Close ticket"
  ],
  "closeConfirm": [
    "O encerramento conclui o atendimento e impede novos comentários.",
    "Closing completes the request and prevents further comments."
  ],
  "cancel": [
    "Cancelar",
    "Cancel"
  ],
  "comments": [
    "Comentários",
    "Comments"
  ],
  "history": [
    "Histórico",
    "History"
  ],
  "comment": [
    "Novo comentário",
    "New comment"
  ],
  "addComment": [
    "Enviar comentário",
    "Post comment"
  ],
  "noComments": [
    "Ainda não há comentários.",
    "No comments yet."
  ],
  "noHistory": [
    "Nenhum evento nesta página.",
    "No events on this page."
  ],
  "CREATED": [
    "Abriu o chamado",
    "Opened the ticket"
  ],
  "ASSIGNED": [
    "Atribuiu o chamado",
    "Assigned the ticket"
  ],
  "STATUS_CHANGED": [
    "Alterou o estado",
    "Changed the status"
  ],
  "COMMENT_ADDED": [
    "Adicionou um comentário",
    "Added a comment"
  ]
} as const
export type Message = keyof typeof translations
export const translate = (locale: Locale, key: Message) => translations[key][locale === 'en' ? 1 : 0]
const englishCategories: Record<string, string> = {
  acesso: 'Access',
  equipamento: 'Equipment',
  software: 'Software',
}
export const categoryLabel = (category: { slug: string; name: string }, locale: Locale) =>
  locale === 'en' ? (englishCategories[category.slug] ?? category.name) : category.name
export const UiContext = createContext<{ locale: Locale; theme: 'light' | 'dark'; toggleTheme: () => void; toggleLocale: () => void }>({
  locale: 'pt-BR', theme: 'light', toggleTheme: () => {}, toggleLocale: () => {},
})

export function useUi() {
  const ui = useContext(UiContext)
  return {
    ...ui,
    t: (key: Message) => translate(ui.locale, key),
    date: (value: string) => new Intl.DateTimeFormat(ui.locale, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value)),
    number: (value: number) => new Intl.NumberFormat(ui.locale).format(value),
  }
}
