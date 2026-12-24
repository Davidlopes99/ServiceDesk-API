import { useLayoutEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { LayoutDashboard, List, LogOut, Menu, Moon, Plus, Sun } from 'lucide-react'
import { useUi } from './i18n'
import { useAppConfig, useSession } from './session'
import { Brand, ErrorNotice } from './shared'
import type { Role } from './types'

export function Preferences() {
  const { t, theme, locale, toggleTheme, toggleLocale } = useUi()
  return <div className="preferences">
    <button className="icon-button language" onClick={toggleLocale} aria-label={t('language') + ' ' + (locale === 'en' ? 'EN' : 'PT')}>{locale === 'en' ? 'EN' : 'PT'}</button>
    <button className="icon-button" onClick={toggleTheme} aria-label={t(theme === 'dark' ? 'light' : 'dark')}>
      {theme === 'dark' ? <Sun size={19} /> : <Moon size={19} />}
    </button>
  </div>
}

export function Layout() {
  const { t } = useUi()
  const { user, logout, demo } = useSession()
  const navigate = useNavigate()
  const config = useAppConfig()
  const location = useLocation()
  const main = useRef<HTMLElement>(null)
  const menu = useRef<HTMLButtonElement>(null)
  const navigation = useRef<HTMLElement>(null)
  const [collapsed, setCollapsed] = useState(false)
  const [mobileOpen, setMobileOpen] = useState(false)
  const [error, setError] = useState<unknown>(null)
  const [pending, setPending] = useState(false)

  useLayoutEffect(() => { main.current?.focus(); setMobileOpen(false) }, [location.pathname])
  useLayoutEffect(() => {
    if (mobileOpen) navigation.current?.querySelector('a')?.focus()
  }, [mobileOpen])
  if (!user) return null
  const current = user
  const entries = [
    { to: '/', label: 'overview', Icon: LayoutDashboard },
    { to: '/tickets', label: 'queue', Icon: List },
    ...(current.role === 'REQUESTER' ? [{ to: '/tickets/new', label: 'newTicket', Icon: Plus } as const] : []),
  ] as const

  async function endSession() {
    setPending(true)
    setError(null)
    try { await logout() } catch (failure) { setError(failure) } finally { setPending(false) }
  }

  async function changeDemo(action: 'role' | 'reset', role?: Role) {
    if (pending) return
    if (action === 'reset' && !window.confirm(t('resetConfirm'))) return
    setPending(true)
    setError(null)
    try {
      await demo(action, role)
      if (action === 'reset') navigate('/', { replace: true })
    }
    catch (failure) { setError(failure) }
    finally { setPending(false) }
  }

  function toggleMenu() {
    if (matchMedia('(max-width: 767px)').matches) setMobileOpen(!mobileOpen)
    else setCollapsed(!collapsed)
  }

  return <div className={'workspace' + (collapsed ? ' compact' : '')}>
    <a className="skip-link" href="#content">{t('skip')}</a>
    <aside id="main-nav" className={'sidebar' + (mobileOpen ? ' visible' : '')} onKeyDown={event => {
      if (event.key === 'Escape' && mobileOpen) { setMobileOpen(false); menu.current?.focus() }
    }}>
      <Link className="brand-home" to="/"><Brand /></Link>
      <nav ref={navigation} aria-label={t('menu')}>
        {entries.map(({ to, label, Icon }) => <NavLink key={to} to={to} end={to === '/' || location.pathname === '/tickets/new'}
          aria-label={t(label)} title={collapsed ? t(label) : undefined}><Icon size={18} aria-hidden="true" /><span>{t(label)}</span></NavLink>)}
      </nav>
    </aside>
    <header className="topbar">
      <div className="bar-start"><button ref={menu} className="icon-button" onClick={toggleMenu} aria-label={t('menu')}
        aria-controls="main-nav" aria-expanded={matchMedia('(max-width: 767px)').matches ? mobileOpen : !collapsed}>
        <Menu size={22} /></button><strong className="mobile-brand">ServiceDesk</strong></div>
      <div className="bar-end">
        <Preferences />
        <div className="account"><strong>{current.displayName}</strong><small>{t(current.role)}</small></div>
        <button className="icon-button" title={t('logout')} aria-label={t('logout')} onClick={() => void endSession()} disabled={pending}>
          <LogOut size={19} />
        </button>
      </div>
    </header>
    <main id="content" className="content" tabIndex={-1} ref={main}>
      {config.data?.workspace ? <div className="demo-note stack">
        <span>{t('workspaceNotice')}</span>
        <div className="preferences demo-actions">
          <label htmlFor="workspace-role">{t('demoRole')}</label>
          <select id="workspace-role" value={current.role} disabled={pending}
            onChange={event => void changeDemo('role', event.target.value as Role)}>
            {(['REQUESTER', 'TECHNICIAN', 'ADMIN'] as const).map(role => <option key={role} value={role}>{t(role)}</option>)}
          </select>
          <button type="button" className="button quiet" disabled={pending} onClick={() => void changeDemo('reset')}>{t('resetDemo')}</button>
        </div>
      </div> : config.data?.demo && <div className="demo-note">{t('demo')}</div>}
      <ErrorNotice error={error} />
      <Outlet />
    </main>
  </div>
}
