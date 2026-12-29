import { afterEach, expect, it, vi } from 'vitest'
import { createApi } from './api'

const json = (data: object) => new Response(JSON.stringify(data), { headers: { 'Content-Type': 'application/json' } })
const csrf = (token: string) => json({ headerName: 'X-CSRF-TOKEN', token })
const problem = (status: number, code: string) => new Response(JSON.stringify({ status, code }), {
  status, headers: { 'Content-Type': 'application/problem+json' },
})

afterEach(() => vi.unstubAllGlobals())

it('renews CSRF after login and logout and submits form data only in the body', async () => {
  const fetch = vi.fn()
    .mockResolvedValueOnce(csrf('first')).mockResolvedValueOnce(new Response(null, { status: 204 }))
    .mockResolvedValueOnce(csrf('second')).mockResolvedValueOnce(json({ id: 'account' }))
    .mockResolvedValueOnce(new Response(null, { status: 204 })).mockResolvedValueOnce(csrf('last'))
  vi.stubGlobal('fetch', fetch)
  const api = createApi(vi.fn())
  await api.login('requester@example.invalid', 'password&sign+')
  await api.logout()
  const [loginPath, login] = fetch.mock.calls[1]
  expect(loginPath).toBe('/api/v1/auth/login')
  expect(login.body.toString()).toBe('email=requester%40example.invalid&password=password%26sign%2B')
  expect(login.credentials).toBe('same-origin')
  expect(login.headers.get('X-CSRF-TOKEN')).toBe('first')
  expect(fetch.mock.calls[4][1].headers.get('X-CSRF-TOKEN')).toBe('second')
  expect(fetch.mock.calls[5][0]).toBe('/api/v1/auth/csrf')
})

it('does not treat invalid login as session expiry and signals authenticated 401', async () => {
  const expired = vi.fn()
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(csrf('first'))
    .mockResolvedValueOnce(problem(401, 'INVALID_CREDENTIALS'))
    .mockResolvedValueOnce(problem(401, 'AUTHENTICATION_REQUIRED')))
  const api = createApi(expired)
  await expect(api.login('requester@example.invalid', 'bad')).rejects.toMatchObject({ code: 'INVALID_CREDENTIALS' })
  expect(expired).not.toHaveBeenCalled()
  await expect(api.me()).rejects.toMatchObject({ status: 401 })
  expect(expired).toHaveBeenCalledOnce()
})

it('retains a version conflict and refreshes CSRF on demand without replaying either write', async () => {
  const fetch = vi.fn().mockResolvedValueOnce(csrf('first'))
    .mockResolvedValueOnce(problem(409, 'TICKET_VERSION_CONFLICT'))
    .mockResolvedValueOnce(problem(403, 'INVALID_CSRF_TOKEN')).mockResolvedValueOnce(csrf('second'))
  vi.stubGlobal('fetch', fetch)
  const api = createApi(vi.fn())
  await expect(api.comment('ticket', 'First comment')).rejects.toMatchObject({ status: 409, code: 'TICKET_VERSION_CONFLICT' })
  expect(fetch).toHaveBeenCalledTimes(2)
  await expect(api.comment('ticket', 'Second comment')).rejects.toMatchObject({ status: 403, code: 'INVALID_CSRF_TOKEN' })
  expect(fetch).toHaveBeenCalledTimes(4)
  expect(fetch.mock.lastCall?.[0]).toBe('/api/v1/auth/csrf')
})

it('maps a rejected fetch to a network problem', async () => {
  vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('offline')))
  await expect(createApi(vi.fn()).me()).rejects.toMatchObject({ status: 0, code: 'NETWORK' })
})

it.each([200, 401])('ignores a late %s from the previous session', async (status) => {
  let complete!: (response: Response) => void
  const delayed = new Promise<Response>(resolve => { complete = resolve })
  const expired = vi.fn()
  vi.stubGlobal('fetch', vi.fn().mockReturnValueOnce(delayed))
  const api = createApi(expired)
  const pending = api.ticket('old-ticket')
  api.reset()
  complete(status === 200 ? json({ title: 'Old data' }) : problem(401, 'AUTHENTICATION_REQUIRED'))
  await expect(pending).rejects.toMatchObject({ name: 'AbortError' })
  expect(expired).not.toHaveBeenCalled()
})

it('encodes technician search literally and forwards paging and cancellation', async () => {
  const fetch = vi.fn().mockResolvedValueOnce(json({ items: [], page: 2, totalItems: 0 }))
  vi.stubGlobal('fetch', fetch)
  const controller = new AbortController()
  await createApi(vi.fn()).technicians('Ana %_ & José', 2, controller.signal)
  const [path, options] = fetch.mock.calls[0]
  const url = new URL(path, 'http://localhost')
  expect(url.pathname).toBe('/api/v1/administration/technicians')
  expect(url.searchParams.get('q')).toBe('Ana %_ & José')
  expect(url.searchParams.get('page')).toBe('2')
  expect(url.searchParams.get('size')).toBe('20')
  expect(options.signal).toBe(controller.signal)
})

it('requests the aggregated ticket summary endpoint once with cancellation support', async () => {
  const fetch = vi.fn().mockResolvedValueOnce(json({ open: 2, inProgress: 1, resolved: 3, closed: 4, total: 10 }))
  vi.stubGlobal('fetch', fetch)
  const controller = new AbortController()
  const counts = await createApi(vi.fn()).summary(controller.signal)
  expect(counts).toEqual({ open: 2, inProgress: 1, resolved: 3, closed: 4, total: 10 })
  expect(fetch).toHaveBeenCalledTimes(1)
  expect(fetch.mock.calls[0][0]).toBe('/api/v1/tickets/summary')
  expect(fetch.mock.calls[0][1].signal).toBe(controller.signal)
})
