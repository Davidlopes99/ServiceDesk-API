import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { QueryClient, QueryClientProvider, useQuery } from '@tanstack/react-query'
import { ApiError, createApi } from './api'
import type { Role, User } from './types'

const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false }, mutations: { retry: false } },
})
type Session = { user: User | null; pending: boolean; expired: boolean; error: unknown; retry: () => void; login: (email: string, password: string) => Promise<void>; logout: () => Promise<void>; demo: (action: 'start' | 'reset' | 'role', role?: Role) => Promise<void> }
export const SessionContext = createContext<Session | null>(null)
let expireSession = () => {}
export const api = createApi(() => expireSession())

export async function clearPrivateQueries(client: QueryClient) {
  await client.cancelQueries()
  client.clear()
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [pending, setPending] = useState(true)
  const [expired, setExpired] = useState(false)
  const [error, setError] = useState<unknown>(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    expireSession = () => {
      if (user) setExpired(true)
      setUser(null)
      void clearPrivateQueries(queryClient)
    }
    return () => { expireSession = () => {} }
  }, [user])

  useEffect(() => {
    const controller = new AbortController()
    api.me(controller.signal).then(setUser).catch((failure: unknown) => {
      if (!controller.signal.aborted && !(failure instanceof ApiError && failure.status === 401)) setError(failure)
    }).finally(() => {
      if (!controller.signal.aborted) setPending(false)
    })
    return () => controller.abort()
  }, [attempt])

  async function login(email: string, password: string) {
    await clearPrivateQueries(queryClient)
    const current = await api.login(email, password)
    setExpired(false)
    setUser(current)
  }

  async function demo(action: 'start' | 'reset' | 'role', role?: Role) {
    setPending(true)
    setError(null)
    api.reset()
    try {
      await clearPrivateQueries(queryClient)
      const current = await api.demo(action, role)
      setExpired(false)
      setUser(current)
    } catch (failure) {
      setError(failure)
      throw failure
    } finally {
      setPending(false)
    }
  }

  async function logout() {
    await api.logout()
    setUser(null)
    setExpired(false)
    await clearPrivateQueries(queryClient)
  }

  function retry() {
    setError(null)
    setPending(true)
    setAttempt((value) => value + 1)
  }

  return <QueryClientProvider client={queryClient}>
    <SessionContext.Provider value={{ user, pending, expired, error, retry, login, logout, demo }}>{children}</SessionContext.Provider>
  </QueryClientProvider>
}

export function useSession() {
  const session = useContext(SessionContext)
  if (!session) throw new Error('SessionProvider required')
  return session
}

export function useAppConfig() {
  return useQuery({ queryKey: ['app-config'], queryFn: ({ signal }) => api.config(signal), staleTime: 60_000 })
}
