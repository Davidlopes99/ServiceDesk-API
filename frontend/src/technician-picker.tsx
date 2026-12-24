import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { api } from './session'
import { useUi } from './i18n'
import { ErrorNotice, Field, FieldError, Loading, Pagination } from './shared'

export function TechnicianPicker({ pending, error, onAssign }: {
  pending: boolean
  error: unknown
  onAssign: (id: string) => void
}) {
  const { t } = useUi()
  const [search, setSearch] = useState('')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState('')
  const trimmed = search.trim()
  const tooShort = trimmed.length === 1
  const settling = trimmed !== q

  useEffect(() => {
    if (tooShort) return
    const timer = window.setTimeout(() => setQ(trimmed), 250)
    return () => window.clearTimeout(timer)
  }, [trimmed, tooShort])

  const directory = useQuery({
    queryKey: ['administration', 'technicians', q, page],
    queryFn: ({ signal }) => api.technicians(q, page, signal),
    enabled: !tooShort && !settling,
  })
  const usable = !pending && !tooShort && !settling && directory.isSuccess && !directory.isFetching
  const valid = usable && directory.data.items.some(account => account.id === selected)

  function changePage(next: number) {
    setSelected('')
    setPage(next)
  }

  return <form className="stack" onSubmit={event => {
    event.preventDefault()
    if (valid) onAssign(selected)
  }}>
    <Field label={t('searchTechnician')}>{id => <input id={id} type="search" value={search}
      disabled={pending} maxLength={80} onChange={event => {
        setSearch(event.target.value)
        setSelected('')
        setPage(0)
      }} />}</Field>
    {tooShort && <small className="muted" role="status">{t('technicianSearchHint')}</small>}
    {!tooShort && (settling || directory.isFetching) && <Loading />}
    {!settling && <ErrorNotice error={directory.error} retry={() => void directory.refetch()} />}
    <Field label={t('assigneeId')}>{id => <>
      <select id={id} required value={selected} disabled={!usable} aria-describedby={id + '-help'}
        onChange={event => setSelected(event.target.value)}>
        <option value="">{t('chooseTechnician')}</option>
        {usable && directory.data.items.map(account => <option key={account.id} value={account.id}>
          {account.displayName} · #{account.id.slice(0, 8)}
        </option>)}
      </select>
      <small id={id + '-help'} className="muted">{t('assigneeHelp')}</small>
      <FieldError name="assigneeId" error={error} />
    </>}</Field>
    {usable && directory.data.items.length === 0 && <p role="status" className="muted">{t('noTechnicians')}</p>}
    {usable && directory.data.totalPages > 1 && <Pagination page={page}
      totalPages={directory.data.totalPages} count={directory.data.totalItems} size={20} onPage={changePage} />}
    <button className="button primary" disabled={!valid}>{t(pending ? 'saving' : 'assign')}</button>
  </form>
}
