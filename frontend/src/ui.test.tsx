import { afterEach, expect, it } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { QueryClient } from '@tanstack/react-query'
import { ApiError } from './api'
import { UiContext } from './i18n'
import { ErrorNotice, FieldError, Loading, Pill } from './shared'
import { clearPrivateQueries } from './session'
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
