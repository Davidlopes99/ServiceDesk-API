import type { Account, AppConfig, Category, Comment, Event, Page, Registration, Role, Ticket, TicketCounts, TicketInput, TicketSummary, User } from './types'

type Csrf = { token: string; headerName: string }
type FieldIssue = { field: string; code: string; message: string }
type Problem = { code?: string; requestId?: string; errors?: FieldIssue[] }

export class ApiError extends Error {
  constructor(readonly status: number, readonly problem: Problem = {}) {
    super(problem.code ?? 'REQUEST_FAILED')
  }
  get code() { return this.problem.code }
}

export const isMissing = (error: unknown) => error instanceof ApiError && error.status === 404
export const isConflict = (error: unknown) => error instanceof ApiError && error.status === 409
const prefix = '/api/v1'

export function createApi(expired: () => void) {
  let csrf: Promise<Csrf> | undefined
  let generation = 0

  function reset() {
    generation += 1
    csrf = undefined
  }

  async function request<T>(url: string, options: RequestInit = {}, privateCall = true): Promise<T> {
    const started = generation
    function assertCurrentSession() {
      if (privateCall && started !== generation) throw new DOMException('Session changed', 'AbortError')
    }
    let response: Response
    try {
      response = await fetch(url, { ...options, credentials: 'same-origin', cache: 'no-store' })
    } catch (error) {
      assertCurrentSession()
      if (options.signal?.aborted) throw error
      throw new ApiError(0, { code: 'NETWORK' })
    }
    assertCurrentSession()
    if (!response.ok) {
      const problem: Problem = response.headers.get('content-type')?.includes('application/problem+json')
        ? (await response.json().catch(() => ({}))) ?? {}
        : {}
      assertCurrentSession()
      if (privateCall && response.status === 401) {
        reset()
        expired()
      }
      throw new ApiError(response.status, problem)
    }
    if (response.status === 204) return undefined as T
    const body = await response.json() as T
    assertCurrentSession()
    return body
  }

  function token() {
    csrf ??= request<Csrf>(prefix + '/auth/csrf', {}, false).catch((error) => {
      if (csrf === pending) csrf = undefined
      throw error
    })
    const pending = csrf
    return pending
  }

  async function post<T>(path: string, input?: object, anonymous = false): Promise<T> {
    const started = generation
    const { token: value, headerName } = await token()
    if (started !== generation) throw new ApiError(401, { code: 'AUTHENTICATION_REQUIRED' })
    const headers = new Headers({ [headerName]: value })
    const isForm = input instanceof URLSearchParams
    const body = isForm ? input : input && JSON.stringify(input)
    if (body) headers.set('Content-Type', isForm ? 'application/x-www-form-urlencoded' : 'application/json')
    try {
      return await request<T>(prefix + path, { method: 'POST', headers, body }, !anonymous)
    } catch (error) {
      if (error instanceof ApiError && error.code === 'INVALID_CSRF_TOKEN' && started === generation) {
        csrf = undefined
        await token().catch(() => undefined)
      }
      throw error
    }
  }

  async function renew() {
    reset()
    await token().catch(() => undefined)
  }

  const get = <T>(path: string, signal?: AbortSignal) => request<T>(prefix + path, { signal })
  const ticketPath = (id: string) => '/tickets/' + encodeURIComponent(id)

  return {
    reset,
    config: (signal?: AbortSignal) => request<AppConfig>('/app-config.json', { signal }, false),
    me: (signal?: AbortSignal) => get<User>('/auth/me', signal),
    async login(email: string, password: string) {
      await post<void>('/auth/login', new URLSearchParams({ email, password }), true)
      await renew()
      return get<User>('/auth/me')
    },
    async logout() {
      await post<void>('/auth/logout')
      await renew()
    },
    async demo(action: 'start' | 'reset' | 'role', role?: Role) {
      const current = await post<User>('/demo/' + action, role ? { role } : undefined, action === 'start')
      await renew()
      return current
    },
    register: (input: Registration) => post<User>('/auth/register', input, true),
    categories: (signal?: AbortSignal) => get<Category[]>('/categories', signal),
    technicians: (q: string, page: number, signal?: AbortSignal) =>
      get<Page<Account>>('/administration/technicians?' + new URLSearchParams({ q, page: String(page), size: '20' }), signal),
    tickets: (filters: URLSearchParams, signal?: AbortSignal) => get<Page<TicketSummary>>('/tickets?' + filters, signal),
    summary: (signal?: AbortSignal) => get<TicketCounts>('/tickets/summary', signal),
    ticket: (id: string, signal?: AbortSignal) => get<Ticket>(ticketPath(id), signal),
    open: (body: TicketInput) => post<Ticket>('/tickets', body),
    assign: (id: string, assigneeId?: string) => post<Ticket>(ticketPath(id) + '/assignments', assigneeId ? { assigneeId } : {}),
    transition: (id: string, targetStatus: 'RESOLVED' | 'CLOSED') =>
      post<Ticket>(ticketPath(id) + '/transitions', { targetStatus }),
    comment: (id: string, body: string) => post<Comment>(ticketPath(id) + '/comments', { body }),
    comments: (id: string, page: number, signal?: AbortSignal) =>
      get<Page<Comment>>(ticketPath(id) + '/comments?page=' + page + '&size=10', signal),
    history: (id: string, page: number, signal?: AbortSignal) =>
      get<Page<Event>>(ticketPath(id) + '/history?page=' + page + '&size=10', signal),
  }
}
