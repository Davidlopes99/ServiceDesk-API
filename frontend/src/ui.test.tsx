import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { ApiError } from './api'
import { categoryLabel, UiContext } from './i18n'
import { ErrorNotice, FieldError, Loading, Pill } from './shared'
import { api, clearPrivateQueries, SessionContext } from './session'
import { Overview } from './tickets'
import { ticketActions, validPassword, type Ticket, type User } from './types'

afterEach(cleanup)

it('validates password lengths using the BCrypt UTF-8 limit', () => {
  expect(validPassword('a'.repeat(11))).toBe(false)
  expect(validPassword('a'.repeat(12))).toBe(true)
  expect(validPassword('é'.repeat(36))).toBe(true)
  expect(validPassword('é'.repeat(37))).toBe(false)
})

it('announces loading and a version conflict and translates status to English', () => {
  render(<UiContext.Provider value={{ locale: 'en', theme: 'light', toggleLocale() {}, toggleTheme() {} }}>
    <Loading /><Pill value="IN_PROGRESS" />
    <ErrorNotice error={new ApiError(409, { code: 'TICKET_VERSION_CONFLICT' })} />
    <FieldError name="title" error={new ApiError(400, { errors: [{ field: 'title', code: 'SIZE', message: 'Input' }] })} />
  </UiContext.Provider>)
  expect(screen.getByRole('status').textContent).toContain('Loading')
  expect(screen.getByText('In progress')).toBeTruthy()
  expect(screen.getByText(/Another operation changed the ticket/)).toBeTruthy()
  expect(screen.getByText(/Check this field/)).toBeTruthy()
})

it('offers only actions consistent with ownership, assignment and state', () => {
  const owner: User = { id: 'owner', displayName: 'Owner', role: 'REQUESTER' }
  const agent: User = { id: 'agent', displayName: 'Agent', role: 'TECHNICIAN' }
  const other: User = { ...agent, id: 'other' }
  const admin: User = { ...agent, id: 'admin', role: 'ADMIN' }
  const ticket: Ticket = { id: 'ticket', title: 'Title', description: 'Description', category: { id: 'category', slug: 'access', name: 'Access' },
    createdAt: '', updatedAt: '', priority: 'MEDIUM', status: 'OPEN', requester: owner, assignee: null }
  expect(ticketActions(ticket, agent)).toEqual({ assign: true, resolve: false, close: false, comment: false })
  expect(ticketActions(ticket, owner).comment).toBe(true)
  expect(ticketActions({ ...ticket, status: 'IN_PROGRESS', assignee: agent }, agent).resolve).toBe(true)
  expect(ticketActions({ ...ticket, status: 'IN_PROGRESS', assignee: agent }, other).comment).toBe(false)
  expect(ticketActions({ ...ticket, status: 'RESOLVED', assignee: agent }, owner).close).toBe(true)
  expect(ticketActions({ ...ticket, status: 'RESOLVED', assignee: agent }, admin).close).toBe(true)
  expect(ticketActions({ ...ticket, status: 'CLOSED' }, admin).comment).toBe(false)
})

it('removes cached private tickets and accounts during a session boundary', async () => {
  const client = new QueryClient()
  client.setQueryData(['ticket', 'private'], { title: 'Private title' })
  client.setQueryData(['tickets', 'list'], [{ title: 'Private title' }])
  await clearPrivateQueries(client)
  expect(client.getQueryCache().getAll()).toEqual([])
})

it('localizes known category slugs in English while preserving Portuguese and custom names', () => {
  expect(categoryLabel({ slug: 'acesso', name: 'Acesso' }, 'en')).toBe('Access')
  expect(categoryLabel({ slug: 'equipamento', name: 'Equipamento' }, 'en')).toBe('Equipment')
  expect(categoryLabel({ slug: 'software', name: 'Software' }, 'en')).toBe('Software')
  expect(categoryLabel({ slug: 'acesso', name: 'Acesso' }, 'pt-BR')).toBe('Acesso')
  expect(categoryLabel({ slug: 'rede', name: 'Rede' }, 'en')).toBe('Rede')
})

it('renders overview totals from one summary request with distinct accessible card links', async () => {
  const summarySpy = vi.spyOn(api, 'summary').mockResolvedValueOnce({ open: 2, inProgress: 1, resolved: 3, closed: 4, total: 10 })
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const user: User = { id: 'u1', displayName: 'Requester', role: 'REQUESTER' }
  try {
    render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <UiContext.Provider value={{ locale: 'en', theme: 'light', toggleLocale() {}, toggleTheme() {} }}>
            <SessionContext.Provider value={{ user, pending: false, expired: false, error: null, retry: vi.fn(), login: vi.fn(), logout: vi.fn(), demo: vi.fn() }}>
              <Overview />
            </SessionContext.Provider>
          </UiContext.Provider>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    expect(await screen.findByText('2')).toBeTruthy()
    expect(screen.getByText('4')).toBeTruthy()
    expect(summarySpy).toHaveBeenCalledTimes(1)
    expect(screen.getByRole('link', { name: 'Tickets: Open' })).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Tickets: In progress' })).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Tickets: Resolved' })).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Tickets: Closed' })).toBeTruthy()
  } finally {
    summarySpy.mockRestore()
  }
})
