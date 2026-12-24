import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate } from 'react-router'
import { ArrowRight, Eye, EyeOff } from 'lucide-react'
import { api, useAppConfig, useSession } from './session'
import { Brand, ErrorNotice, Field, FieldError, Loading } from './shared'
import { useUi, type Message } from './i18n'
import { validPassword } from './types'
import { Preferences } from './layout'

export function AuthPage({ registration = false }: { registration?: boolean }) {
  const { t } = useUi()
  const session = useSession()
  const config = useAppConfig()
  const navigate = useNavigate()
  const [shown, setShown] = useState(false)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<unknown>(null)
  const [local, setLocal] = useState<Message>()
  const created = new URLSearchParams(window.location.search).has('registered')

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending) return
    const form = new FormData(event.currentTarget)
    const email = String(form.get('email')).trim()
    const password = String(form.get('password'))
    setError(null)
    setLocal(undefined)
    if (registration && !validPassword(password)) return setLocal('badPassword')
    if (registration && password !== form.get('confirmation')) return setLocal('mismatch')
    setPending(true)
    try {
      if (registration) {
        await api.register({ displayName: String(form.get('displayName')).trim(), email, password })
        navigate('/login?registered', { replace: true })
      } else {
        await session.login(email, password)
        navigate('/', { replace: true })
      }
    } catch (failure) {
      setError(failure)
    } finally {
      setPending(false)
    }
  }

  async function startDemo() {
    setPending(true)
    setError(null)
    try { await session.demo('start'); navigate('/', { replace: true }) }
    catch (failure) { setError(failure) }
    finally { setPending(false) }
  }

  if (session.user) return <Navigate to="/" replace />
  if (config.isPending) return <main className="initial"><Loading /></main>
  if (config.data?.workspace) return <main className="auth-shell">
    <div className="auth-banner"><Brand /><div className="auth-motif" aria-hidden="true"><i /><i /><i /><i /></div></div>
    <div className="auth-workspace">
      <div className="auth-preferences"><Preferences /></div>
      <div className="auth-form stack">
        <h1>{t('tryDemo')}</h1>
        <p className="muted">{t('workspaceIntro')}</p>
        <ErrorNotice error={error} />
        <button className="button primary" disabled={pending} onClick={() => void startDemo()}>
          {t(pending ? 'saving' : 'startDemo')}<ArrowRight size={18} aria-hidden="true" />
        </button>
      </div>
    </div>
  </main>
  return <main className="auth-shell">
    <div className="auth-banner"><Brand /><div className="auth-motif" aria-hidden="true"><i /><i /><i /><i /></div></div>
    <div className="auth-workspace">
      <div className="auth-preferences"><Preferences /></div>
      <div className="auth-form">
        <h1>{t(registration ? 'register' : 'login')}</h1>
        <p className="muted">{t(registration ? 'registerHelp' : 'loginHelp')}</p>
        {config.data?.demo && <p className="notice">{t('demo')}</p>}
        {!registration && session.expired && <p className="notice" role="status">{t('expired')}</p>}
        {!registration && created && <p className="notice" role="status">{t('accountCreated')}</p>}
        {registration && config.isPending && <Loading />}
        {registration && <ErrorNotice error={config.error} retry={() => void config.refetch()} />}
        {registration && config.data && !config.data.registrationEnabled &&
          <p className="notice" role="status">{t('registrationDisabled')}</p>}
        {(!registration || config.data?.registrationEnabled) && <form onSubmit={submit} className="stack">
          <ErrorNotice error={error} />
          {registration && <Field label={t('name')}>{id => <>
            <input id={id} name="displayName" required minLength={2} maxLength={80} autoComplete="name" />
            <FieldError name="displayName" error={error} />
          </>}</Field>}
          <Field label={t('email')}>{id => <>
            <input id={id} name="email" type="email" required maxLength={254} autoComplete="email" />
            <FieldError name="email" error={error} />
          </>}</Field>
          <Field label={t('password')}>{id => <>
            <div className="input-action"><input id={id} name="password" type={shown ? 'text' : 'password'} required
              autoComplete={registration ? 'new-password' : 'current-password'} />
              <button type="button" className="icon-button" onClick={() => setShown(!shown)}
                aria-label={t(shown ? 'hidePassword' : 'showPassword')}>
                {shown ? <EyeOff size={18} /> : <Eye size={18} />}
              </button></div>
            <FieldError name="password" error={error} message={local === 'badPassword' ? local : undefined} />
            {registration && <small className="muted">{t('badPassword')}</small>}
          </>}</Field>
          {registration && <Field label={t('confirmation')}>{id => <>
            <input id={id} name="confirmation" type={shown ? 'text' : 'password'} autoComplete="new-password" required />
            <FieldError name="confirmation" message={local === 'mismatch' ? local : undefined} />
          </>}</Field>}
          <button className="button primary" disabled={pending}>{t(pending ? 'saving' : registration ? 'register' : 'login')}<ArrowRight size={18} aria-hidden="true" /></button>
        </form>}
        {registration && <Link className="auth-link" to="/login">{t('login')}</Link>}
        {!registration && config.data?.registrationEnabled && <Link className="auth-link" to="/register">{t('register')}</Link>}
      </div>
    </div>
  </main>
}
