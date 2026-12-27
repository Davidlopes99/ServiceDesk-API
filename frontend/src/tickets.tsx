import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, ArrowUpRight, CheckCircle2, CircleDashed, Clock3, Inbox, Plus, Search } from 'lucide-react'
import { categoryLabel, useUi } from './i18n'
import { api, useAppConfig, useSession } from './session'
import { ErrorNotice, Field, FieldError, Loading, Pagination, Pill } from './shared'
import { scenarios } from './demo-content'
import { priorities, statuses, type Priority, type Status, type TicketCounts } from './types'

const statusIcons = [Inbox, Clock3, CheckCircle2, CircleDashed]
const summaryFields: Record<Status, keyof TicketCounts> = {
  OPEN: 'open',
  IN_PROGRESS: 'inProgress',
  RESOLVED: 'resolved',
  CLOSED: 'closed',
}
const categoryOptions = ({ signal }: { signal: AbortSignal }) => api.categories(signal)

export function Overview() {
  const { t, number } = useUi()
  const { user } = useSession()
  const summary = useQuery({
    queryKey: ['tickets', 'summary'],
    queryFn: ({ signal }: { signal: AbortSignal }) => api.summary(signal),
  })
  return <>
    <div className="page-heading"><div><h1>{t('overview')}</h1><p>{t(user?.role === 'REQUESTER'
      ? 'scopeRequester' : user?.role === 'TECHNICIAN' ? 'scopeTechnician' : 'scopeAdmin')}</p></div>
      {user?.role === 'REQUESTER' && <Link className="button primary" to="/tickets/new"><Plus size={18} />{t('newTicket')}</Link>}
    </div>
    <section aria-label={t('visibleTotals')}>
      <h2 className="section-title">{t('visibleTotals')}</h2>
      {summary.isError && <ErrorNotice error={summary.error} retry={() => void summary.refetch()} />}
      <div className="metrics">{statuses.map((status, index) => {
        const Icon = statusIcons[index]
        return <article key={status} className="panel metric">
          <div><Icon size={19} aria-hidden="true" /><h3>{t(status)}</h3></div>
          {summary.isPending ? <Loading /> : summary.data
            ? <strong>{number(summary.data[summaryFields[status]])}</strong>
            : <strong>—</strong>}
          <Link to={'/tickets?status=' + status} aria-label={t('queue') + ': ' + t(status)}>
            {t('queue')}<ArrowUpRight size={16} aria-hidden="true" />
          </Link>
        </article>
      })}</div>
    </section>
  </>
}

export function TicketList() {
  const { t, date, locale } = useUi()
  const { user } = useSession()
  const [search, setSearch] = useState('')
  const [q, setQ] = useState('')
  const [status, setStatus] = useState<Status | ''>(() => {
    const value = new URLSearchParams(window.location.search).get('status')
    return statuses.find(item => item === value) ?? ''
  })
  const [priority, setPriority] = useState('')
  const [category, setCategory] = useState('')
  const [assigned, setAssigned] = useState(false)
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(20)
  const categories = useQuery({ queryKey: ['categories'], queryFn: categoryOptions })
  const trimmedSearch = search.trim()
  const searchPending = (trimmedSearch.length >= 2 ? trimmedSearch : '') !== q

  useEffect(() => {
    const handle = window.setTimeout(() => {
      const trimmed = search.trim()
      setQ(trimmed.length >= 2 ? trimmed : '')
      setPage(0)
    }, 300)
    return () => window.clearTimeout(handle)
  }, [search])

  const filters = new URLSearchParams({ page: String(page), size: String(size) })
  if (q) filters.set('q', q)
  if (status) filters.set('status', status)
  if (priority) filters.set('priority', priority)
  if (category) filters.set('categoryId', category)
  const list = useQuery({ queryKey: ['tickets', 'list', filters.toString()], queryFn: ({ signal }) => api.tickets(filters, signal) })

  function clear() {
    setSearch(''); setQ(''); setStatus(assigned ? 'IN_PROGRESS' : ''); setPriority(''); setCategory(''); setPage(0)
  }

  function changeScope(next: boolean) {
    setAssigned(next)
    setStatus(next ? 'IN_PROGRESS' : '')
    setPage(0)
  }

  return <>
    <div className="page-heading"><div><h1>{t('queue')}</h1><p>{t(user?.role === 'REQUESTER'
      ? 'scopeRequester' : user?.role === 'TECHNICIAN' ? 'scopeTechnician' : 'scopeAdmin')}</p></div>
      {user?.role === 'REQUESTER' && <Link className="button primary" to="/tickets/new"><Plus size={18} />{t('newTicket')}</Link>}
    </div>
    {user?.role === 'TECHNICIAN' && <div className="segmented" aria-label={t('queue')}>
      <button aria-pressed={!assigned} onClick={() => changeScope(false)}>{t('queue')}</button>
      <button aria-pressed={assigned} onClick={() => changeScope(true)}>{t('assignedToMe')}</button>
    </div>}
    <section className="panel queue-panel" aria-label={t('results')}>
      <div className="filters">
        <Field label={t('search')}>{id => <div className="input-action search-input"><Search size={17} aria-hidden="true" />
          <input id={id} type="search" maxLength={100} value={search} onChange={event => setSearch(event.target.value)} /></div>}</Field>
        <Field label={t('status')}>{id => <select id={id} value={status} onChange={event => { setStatus(event.target.value as Status | ''); setPage(0) }}>
          {!assigned && <option value="">{t('all')}</option>}{statuses.filter(value => !assigned || value !== 'OPEN').map(value => <option key={value} value={value}>{t(value)}</option>)}
        </select>}</Field>
        <Field label={t('priority')}>{id => <select id={id} value={priority} onChange={event => { setPriority(event.target.value); setPage(0) }}>
          <option value="">{t('all')}</option>{priorities.map(value => <option key={value} value={value}>{t(value)}</option>)}
        </select>}</Field>
        <Field label={t('category')}>{id => <select id={id} value={category} disabled={!categories.data}
          onChange={event => { setCategory(event.target.value); setPage(0) }}><option value="">{t('all')}</option>
          {categories.data?.map(item => <option key={item.id} value={item.id}>{categoryLabel(item, locale)}</option>)}
        </select>}</Field>
        <button className="button quiet clear-filters" onClick={clear}>{t('clear')}</button>
      </div>
      <ErrorNotice error={categories.error} retry={() => void categories.refetch()} />
      {list.isPending && <Loading />}
      <ErrorNotice error={list.error} retry={() => void list.refetch()} />
      {list.data && <>
        {list.data.items.length === 0 ? <div className="empty"><Inbox size={28} aria-hidden="true" /><p>{t('empty')}</p></div>
          : <div className="table-wrap"><table>
            <thead><tr>{(['title', 'category', 'priority', 'status', 'requester', 'assignee', 'createdAt'] as const)
              .map(key => <th key={key} scope="col">{t(key)}</th>)}</tr></thead>
            <tbody>{list.data.items.map(item => <tr key={item.id}>
              <td className="ticket-name"><Link to={'/tickets/' + item.id}>{item.title}</Link><small title={item.id}>#{item.id.slice(0, 8)}</small></td>
              <td data-label={t('category')}>{categoryLabel(item.category, locale)}</td><td data-label={t('priority')}><Pill value={item.priority} /></td>
              <td data-label={t('status')}><Pill value={item.status} /></td><td data-label={t('requester')}>{item.requester.displayName}</td>
              <td data-label={t('assignee')}>{item.assignee?.displayName ?? t('unassigned')}</td>
              <td data-label={t('createdAt')}><time dateTime={item.createdAt}>{date(item.createdAt)}</time></td>
            </tr>)}</tbody>
          </table></div>}
        <div className="table-controls">
          <Field label={t('listSize')}>{id => <select id={id} value={size} onChange={event => { setSize(Number(event.target.value)); setPage(0) }}>
            {[10, 20, 50].map(value => <option key={value}>{value}</option>)}</select>}</Field>
          <Pagination page={page} size={size} count={list.data.totalItems} totalPages={list.data.totalPages}
            pending={searchPending} onPage={setPage} />
        </div>
      </>}
    </section>
  </>
}

export function TicketOpen() {
  const { t, locale } = useUi()
  const config = useAppConfig()
  const [scenario, setScenario] = useState(0)
  const navigate = useNavigate()
  const client = useQueryClient()
  const categories = useQuery({ queryKey: ['categories'], queryFn: categoryOptions })
  const [error, setError] = useState<unknown>(null)
  const [pending, setPending] = useState(false)
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending) return
    const data = new FormData(event.currentTarget)
    const title = String(data.get('title')).trim()
    const description = String(data.get('description')).trim()
    if (title.length < 5 || description.length < 10) {
      const input = event.currentTarget.elements.namedItem(title.length < 5 ? 'title' : 'description') as HTMLInputElement | HTMLTextAreaElement
      input.setCustomValidity(t('fieldInvalid'))
      input.reportValidity()
      return
    }
    setPending(true)
    setError(null)
    try {
      const ticket = await api.open({ title, description, categoryId: String(data.get('categoryId')), priority: data.get('priority') as Priority })
      void client.invalidateQueries({ queryKey: ['tickets'] })
      navigate('/tickets/' + ticket.id)
    } catch (failure) { setError(failure) } finally { setPending(false) }
  }

  return <>
    <Link className="back" to="/tickets"><ArrowLeft size={17} aria-hidden="true" />{t('back')}</Link>
    <div className="page-heading"><h1>{t('newTicket')}</h1></div>
    <section className="panel form-panel">
      <ErrorNotice error={categories.error} retry={() => void categories.refetch()} />
      {categories.isPending && <Loading />}
      <form className="stack" onSubmit={submit}>
        <ErrorNotice error={error} />
        {config.data?.workspace ? <>
          <Field label={t('title')}>{id => <select id={id} value={scenario}
            onChange={event => setScenario(Number(event.target.value))}>
            {scenarios[locale].map((item, index) => <option key={item.title} value={index}>{item.title}</option>)}
          </select>}</Field>
          <p>{scenarios[locale][scenario].description}</p>
          <input type="hidden" name="title" value={scenarios[locale][scenario].title} />
          <input type="hidden" name="description" value={scenarios[locale][scenario].description} />
        </> : <>
        <Field label={t('title')}>{id => <><input id={id} name="title" required minLength={5} maxLength={120}
          onInput={event => event.currentTarget.setCustomValidity('')} /><FieldError error={error} name="title" /></>}</Field>
        <Field label={t('description')}>{id => <><textarea id={id} name="description" required rows={6} minLength={10} maxLength={4000}
          onInput={event => event.currentTarget.setCustomValidity('')} /><FieldError error={error} name="description" /></>}</Field>
        </>}
        <div className="form-columns">
          <Field label={t('category')}>{id => <><select id={id} name="categoryId" required disabled={!categories.data} defaultValue="">
            <option value="" disabled>{t('chooseCategory')}</option>
            {categories.data?.map(item => <option key={item.id} value={item.id}>{categoryLabel(item, locale)}</option>)}
          </select><FieldError error={error} name="categoryId" /></>}</Field>
          <Field label={t('priority')}>{id => <><select id={id} name="priority" defaultValue="MEDIUM">
            {priorities.map(value => <option key={value} value={value}>{t(value)}</option>)}
          </select><FieldError error={error} name="priority" /></>}</Field>
        </div>
        <button className="button primary" disabled={pending || !categories.data?.length}>{t(pending ? 'saving' : 'submitTicket')}</button>
      </form>
    </section>
  </>
}
