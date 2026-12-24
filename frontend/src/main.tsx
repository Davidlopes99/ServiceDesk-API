import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Link, Navigate, Route, Routes } from 'react-router'
import { AuthPage } from './auth'
import { UiContext, type Locale, useUi } from './i18n'
import { Layout } from './layout'
import { SessionProvider, useSession } from './session'
import { ErrorNotice, Loading } from './shared'
import { Overview, TicketList, TicketOpen } from './tickets'
import { TicketDetail } from './detail'
import './styles.css'

function NotFound() {
  const { t } = useUi()
  return <section className="panel missing"><h1>{t('missingPage')}</h1><Link to="/tickets">{t('back')}</Link></section>
}

function AppRoutes() {
  const session = useSession()
  if (session.pending) return <main className="initial"><Loading /></main>
  if (session.error) return <main className="initial"><ErrorNotice error={session.error} retry={session.retry} /></main>
  return <Routes>
    <Route path="/login" element={<AuthPage key="login" />} />
    <Route path="/register" element={<AuthPage key="registration" registration />} />
    <Route element={session.user ? <Layout /> : <Navigate to="/login" replace />}>
      <Route index element={<Overview />} />
      <Route path="/tickets" element={<TicketList />} />
      <Route path="/tickets/new" element={session.user?.role === 'REQUESTER' ? <TicketOpen /> : <Navigate to="/tickets" replace />} />
      <Route path="/tickets/:id" element={<TicketDetail />} />
      <Route path="*" element={<NotFound />} />
    </Route>
  </Routes>
}

function App() {
  const [locale, setLocale] = useState<Locale>(() => localStorage.getItem('sd-locale') === 'en' ? 'en' : 'pt-BR')
  const [theme, setTheme] = useState<'light' | 'dark'>(() => {
    const saved = localStorage.getItem('sd-theme')
    return saved === 'dark' || (!saved && matchMedia('(prefers-color-scheme: dark)').matches) ? 'dark' : 'light'
  })
  useEffect(() => { document.documentElement.lang = locale; localStorage.setItem('sd-locale', locale) }, [locale])
  useEffect(() => { document.documentElement.dataset.theme = theme; localStorage.setItem('sd-theme', theme) }, [theme])
  return <UiContext.Provider value={{ locale, theme,
    toggleLocale: () => setLocale(value => value === 'en' ? 'pt-BR' : 'en'),
    toggleTheme: () => setTheme(value => value === 'dark' ? 'light' : 'dark'),
  }}><SessionProvider><BrowserRouter><AppRoutes /></BrowserRouter></SessionProvider></UiContext.Provider>
}

createRoot(document.getElementById('root')!).render(<App />)
