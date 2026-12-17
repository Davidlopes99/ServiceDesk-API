import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Check, History, MessageSquare } from 'lucide-react'
import { isConflict, isMissing } from './api'
import { useUi } from './i18n'
import { api, useSession } from './session'
import { ErrorNotice, Field, FieldError, Loading, Pagination, Pill } from './shared'
import { ticketActions, validUuid, type Event, type Ticket } from './types'

export function TicketDetail() {
  const { id = '' } = useParams()
  if (!validUuid(id)) return <Unavailable />
  return <TicketScreen key={id} id={id} />
}

function Back() {
  const { t } = useUi()
  return <Link className="back" to="/tickets"><ArrowLeft size={17} aria-hidden="true" />{t('back')}</Link>
}

function Unavailable() {
  const { t } = useUi()
  return <><Back /><section className="panel missing"><h1>{t('notFound')}</h1></section></>
}

function TicketScreen({ id }: { id: string }) {
  const { t, date } = useUi()
  const { user } = useSession()
  const client = useQueryClient()
  const closeDialog = useRef<HTMLDialogElement>(null)
  const closeTrigger = useRef<HTMLButtonElement>(null)
  const [commentPage, setCommentPage] = useState(0)
  const [historyPage, setHistoryPage] = useState(0)
  const [body, setBody] = useState('')
  const [assignee, setAssignee] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [lost, setLost] = useState(false)
  const [pending, setPending] = useState(false)
  const key = ['ticket', id]
  const detail = useQuery({
    queryKey: key, enabled: !lost,
    queryFn: ({ signal }) => api.ticket(id, signal),
  })
  const available = !lost && detail.isSuccess
  const comments = useQuery({ queryKey: [...key, 'comments', commentPage],
    queryFn: ({ signal }) => api.comments(id, commentPage, signal), enabled: available })
  const history = useQuery({ queryKey: [...key, 'history', historyPage],
    queryFn: ({ signal }) => api.history(id, historyPage, signal), enabled: available })

  const invisible = lost || [detail.error, comments.error, history.error].some(isMissing)
  useEffect(() => {
    if (!invisible) return
    const hiddenTicket = { queryKey: ['ticket', id] }
    setLost(true)
    void client.cancelQueries(hiddenTicket).then(() => client.removeQueries(hiddenTicket))
    void client.invalidateQueries({ queryKey: ['tickets'] })
  }, [invisible, client, id])
  if (invisible) return <Unavailable />
  if (detail.isPending) return <><Back /><Loading /></>
  if (detail.isError) return <><Back /><ErrorNotice error={detail.error} retry={() => void detail.refetch()} /></>
  if (!user) return null
  const ticket = detail.data
  const actions = ticketActions(ticket, user)
  const comment = body.trim()
  const commentLength = [...comment].length
  const invalidComment = commentLength > 2000 || comment.includes('\0')

  async function run(action: () => Promise<unknown>, clear?: () => void) {
    if (pending) return
    setPending(true)
    setError(null)
    try {
      await action()
      clear?.()
      await Promise.all([client.invalidateQueries({ queryKey: key }), client.invalidateQueries({ queryKey: ['tickets'] })])
    } catch (failure) {
      if (isConflict(failure)) {
        await Promise.all([client.invalidateQueries({ queryKey: key }), client.invalidateQueries({ queryKey: ['tickets'] })])
      }
      // Assignment may return 404 for a technician UUID even while the ticket is visible.
      if (isMissing(failure)) await detail.refetch()
      setError(failure)
    } finally { setPending(false) }
  }

  function submitComment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!comment || invalidComment) return
    void run(() => api.comment(id, comment), () => {
      setBody('')
      if (comments.data) setCommentPage(Math.floor(comments.data.totalItems / 10))
    })
  }

  function confirmClose() {
    closeDialog.current?.close()
    void run(() => api.transition(id, 'CLOSED'))
  }

  return <>
    <Back />
    <div className="page-heading detail-heading"><div><p className="reference" title={id}>#{id.slice(0, 8)}</p><h1>{ticket.title}</h1></div>
      <div className="pill-group"><Pill value={ticket.status} /><Pill value={ticket.priority} /></div>
    </div>
    <ErrorNotice error={error} />
    <div className="detail-grid">
      <div className="detail-main stack">
        <section className="panel detail-panel"><h2>{t('description')}</h2><p className="user-text">{ticket.description}</p></section>
        <section className="panel detail-panel">
          <h2><MessageSquare size={19} aria-hidden="true" />{t('comments')}</h2>
          {comments.isLoading && <Loading />}
          <ErrorNotice error={comments.error} retry={() => void comments.refetch()} />
          {comments.data && (comments.data.items.length > 0 ? <>
            <ul className="comments">{comments.data.items.map(item => <li key={item.id}>
              <div><strong>{item.author.displayName}</strong><time dateTime={item.createdAt}>{date(item.createdAt)}</time></div>
              <p className="user-text">{item.body}</p>
            </li>)}</ul>
            <Pagination page={commentPage} size={10} count={comments.data.totalItems} totalPages={comments.data.totalPages} onPage={setCommentPage} />
          </> : <p className="muted">{t('noComments')}</p>)}
          {actions.comment && <form className="stack comment-form" onSubmit={submitComment}>
            <Field label={t('comment')}>{htmlId => <><textarea id={htmlId} value={body} onChange={event => setBody(event.target.value)}
              required maxLength={4000} rows={3} aria-describedby={htmlId + '-count'} aria-invalid={invalidComment || undefined} />
              <small className={invalidComment ? 'field-error' : 'muted'} id={htmlId + '-count'}>{commentLength} / 2000</small>
              <FieldError name="body" error={error} message={invalidComment ? 'fieldInvalid' : undefined} /></>}</Field>
            <button className="button primary" disabled={pending || !comment || invalidComment}>{t('addComment')}</button>
          </form>}
        </section>
        <section className="panel detail-panel">
          <h2><History size={19} aria-hidden="true" />{t('history')}</h2>
          {history.isLoading && <Loading />}
          <ErrorNotice error={history.error} retry={() => void history.refetch()} />
          {history.data && (history.data.items.length > 0 ? <>
            <ol className="timeline">{history.data.items.map(item => <HistoryEntry key={item.id} item={item} />)}</ol>
            <Pagination page={historyPage} size={10} count={history.data.totalItems} totalPages={history.data.totalPages} onPage={setHistoryPage} />
          </> : <p className="muted">{t('noHistory')}</p>)}
        </section>
      </div>
      <aside className="detail-side stack">
        <TicketFacts ticket={ticket} />
        {(actions.assign || actions.resolve || actions.close) && <section className="panel detail-panel stack">
          <h2>{t('actions')}</h2>
          {actions.assign && user.role === 'TECHNICIAN' && <button className="button primary" disabled={pending}
            onClick={() => void run(() => api.assign(id))}>{t('assignSelf')}</button>}
          {actions.assign && user.role === 'ADMIN' && <form className="stack" onSubmit={event => {
            event.preventDefault()
            if (validUuid(assignee.trim())) void run(() => api.assign(id, assignee.trim()))
          }}>
            <Field label={t('assigneeId')}>{htmlId => <>
              <input id={htmlId} value={assignee} maxLength={36} required onChange={event => setAssignee(event.target.value)}
                aria-describedby={htmlId + '-help'} />
              <small id={htmlId + '-help'} className="muted">{t(assignee && !validUuid(assignee) ? 'badUuid' : 'assigneeHelp')}</small>
              <FieldError name="assigneeId" error={error} />
            </>}</Field>
            <button className="button primary" disabled={pending || !validUuid(assignee.trim())}>{t('assign')}</button>
          </form>}
          {actions.resolve && <button className="button primary" disabled={pending}
            onClick={() => void run(() => api.transition(id, 'RESOLVED'))}><Check size={17} />{t('resolve')}</button>}
          {actions.close && <button ref={closeTrigger} className="button primary" disabled={pending}
            onClick={() => closeDialog.current?.showModal()}>{t('close')}</button>}
        </section>}
      </aside>
    </div>
    <dialog ref={closeDialog} aria-labelledby="close-heading" onClose={() => closeTrigger.current?.focus()}>
      <h2 id="close-heading">{t('close')}</h2><p>{t('closeConfirm')}</p>
      <div className="dialog-actions"><button className="button quiet" autoFocus onClick={() => closeDialog.current?.close()}>{t('cancel')}</button>
        <button className="button primary" disabled={pending || !actions.close} onClick={confirmClose}>{t('close')}</button></div>
    </dialog>
  </>
}

function TicketFacts({ ticket }: { ticket: Ticket }) {
  const { t, date } = useUi()
  return <section className="panel detail-panel facts"><h2>{t('details')}</h2><dl>
    <dt>{t('category')}</dt><dd>{ticket.category.name}</dd>
    <dt>{t('requester')}</dt><dd>{ticket.requester.displayName}</dd>
    <dt>{t('assignee')}</dt><dd>{ticket.assignee?.displayName ?? t('unassigned')}</dd>
    <dt>{t('createdAt')}</dt><dd><time dateTime={ticket.createdAt}>{date(ticket.createdAt)}</time></dd>
    <dt>{t('updatedAt')}</dt><dd><time dateTime={ticket.updatedAt}>{date(ticket.updatedAt)}</time></dd>
  </dl></section>
}

function HistoryEntry({ item }: { item: Event }) {
  const { t, date } = useUi()
  return <li>
    <span className="timeline-marker" aria-hidden="true" />
    <div><strong>{t(item.kind)}</strong><time dateTime={item.createdAt}>{date(item.createdAt)}</time></div>
    <p>{item.actor.displayName}{item.assignee && ' → ' + item.assignee.displayName}</p>
    {item.toStatus && <p>{item.fromStatus && <><Pill value={item.fromStatus} /> <span aria-hidden="true">→</span> </>}<Pill value={item.toStatus} /></p>}
  </li>
}
