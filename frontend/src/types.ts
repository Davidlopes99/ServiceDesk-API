export const statuses = ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'] as const
export const priorities = ['LOW', 'MEDIUM', 'HIGH'] as const
export type Status = typeof statuses[number]
export type Priority = typeof priorities[number]
export type Role = 'REQUESTER' | 'TECHNICIAN' | 'ADMIN'
export type Account = { id: string; displayName: string }
export type User = Account & { role: Role }
export type Category = { id: string; slug: string; name: string }
export type TicketSummary = {
  id: string; title: string; priority: Priority; status: Status; category: Category
  requester: Account; assignee: Account | null; createdAt: string; updatedAt: string
}
export type TicketCounts = { open: number; inProgress: number; resolved: number; closed: number; total: number }
export type Ticket = TicketSummary & { description: string }
export type Page<T> = { items: T[]; page: number; size: number; totalItems: number; totalPages: number }
export type Comment = { id: string; author: Account; body: string; createdAt: string }
export type Event = {
  id: number; createdAt: string; actor: Account
  kind: 'CREATED' | 'ASSIGNED' | 'STATUS_CHANGED' | 'COMMENT_ADDED'
  fromStatus: Status | null; toStatus: Status | null; assignee: Account | null; commentId: string | null
}
export type AppConfig = { registrationEnabled: boolean; demo: boolean; workspace?: boolean }
export type TicketInput = { title: string; description: string; priority: Priority; categoryId: string }
export type Registration = { displayName: string; email: string; password: string }

export function ticketActions(ticket: Ticket, user: User) {
  const admin = user.role === 'ADMIN'
  const owner = user.role === 'REQUESTER' && user.id === ticket.requester.id
  const technician = user.role === 'TECHNICIAN'
  const assigned = technician && user.id === ticket.assignee?.id
  return {
    assign: ticket.status === 'OPEN' && !ticket.assignee && (admin || technician),
    resolve: ticket.status === 'IN_PROGRESS' && (admin || assigned),
    close: ticket.status === 'RESOLVED' && (admin || owner),
    comment: ticket.status !== 'CLOSED' && (admin || owner || assigned),
  }
}

export const validPassword = (password: string) => password.length >= 12
  && new TextEncoder().encode(password).length <= 72
export const validUuid = (value: string) => /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(value)
