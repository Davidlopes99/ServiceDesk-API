import { useId, type ReactNode } from 'react'
import { CircleAlert, Headset, LoaderCircle } from 'lucide-react'
import { ApiError } from './api'
import { type Message, useUi } from './i18n'
import type { Priority, Status } from './types'

const errors: Record<string, Message> = {
  NETWORK: 'network', DEMO_LIMIT: 'demoLimit', DEMO_UNAVAILABLE: 'demoUnavailable', VALIDATION_ERROR: 'invalidFields', AUTHENTICATION_REQUIRED: 'expired',
  INVALID_CREDENTIALS: 'invalidCredentials', INVALID_CSRF_TOKEN: 'csrf', ACCESS_DENIED: 'accessDenied',
  REGISTRATION_DISABLED: 'registrationDisabled', EMAIL_UNAVAILABLE: 'emailUnavailable',
  TICKET_VERSION_CONFLICT: 'versionConflict', TICKET_STATE_CONFLICT: 'stateConflict', NOT_FOUND: 'resourceUnavailable',
}

export function Brand() {
  const { t } = useUi()
  return <div className="brand"><span className="brand-icon"><Headset size={23} aria-hidden="true" /></span>
    <span><strong>ServiceDesk</strong><small>{t('portal')}</small></span></div>
}

export function ErrorNotice({ error, retry }: { error: unknown; retry?: () => void }) {
  const { t } = useUi()
  if (!error) return null
  const problem = error instanceof ApiError ? error : null
  return <div className="notice error" role="alert"><CircleAlert size={18} aria-hidden="true" /><div>
    <p>{t((problem?.code && errors[problem.code]) || 'requestFailed')}</p>
    {problem && problem.status >= 500 && problem.problem.requestId && <small>{problem.problem.requestId}</small>}
    {retry && <button type="button" className="button quiet" onClick={retry}>{t('retry')}</button>}
  </div></div>
}

export function FieldError({ error, name, message }: { error?: unknown; name: string; message?: Message }) {
  const { t } = useUi()
  const issue = error instanceof ApiError && error.problem.errors?.some((item) => item.field === name)
  return message || issue ? <small className="field-error" role="alert">{t(message ?? 'fieldInvalid')}</small> : null
}

export function Loading() {
  const { t } = useUi()
  return <div className="loading" role="status"><LoaderCircle size={19} aria-hidden="true" />{t('loading')}</div>
}

export function Pill({ value }: { value: Status | Priority }) {
  const { t } = useUi()
  return <span className={'pill ' + value.toLowerCase()}>{t(value)}</span>
}

export function Pagination({ page, totalPages, count, size, onPage, pending = false }: {
  page: number; totalPages: number; count: number; size: number; onPage: (page: number) => void; pending?: boolean
}) {
  const { t, number } = useUi()
  const atLimit = (page + 1) * size > 10000 && page + 1 < totalPages
  return <div className="pagination">
    <span>{number(count)} {t(count === 1 ? 'item' : 'items')}{atLimit && <small>{t('pageLimit')}</small>}</span>
    <div><button type="button" className="button quiet" disabled={pending || page === 0} onClick={() => onPage(page - 1)}>{t('previous')}</button>
      <span aria-live="polite">{t('page')} {page + 1} / {Math.max(1, totalPages)}</span>
      <button type="button" className="button quiet" disabled={pending || atLimit || page + 1 >= totalPages} onClick={() => onPage(page + 1)}>{t('next')}</button></div>
  </div>
}

export function Field({ label, children }: { label: string; children: (id: string) => ReactNode }) {
  const id = useId()
  return <div className="field"><label htmlFor={id}>{label}</label>{children(id)}</div>
}
