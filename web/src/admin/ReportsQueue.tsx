import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { REASON_LABELS, shortDate } from '../format'
import { useApi } from '../useApi'
import { Loading } from '../ui'
import { isAdmin, useMe, type ProblemReport } from './types'

type Status = ProblemReport['status']

/**
 * "Report a problem" from families. Check the listing, fix it if needed (edit, or re-verify on the stale list), then
 * close the report: confirmed if something was wrong, dismissed if not.
 */
export function ReportsQueue() {
  const api = useApi()
  const me = useMe()
  const [status, setStatus] = useState<Status>('OPEN')
  const [loaded, setLoaded] = useState<{ status: Status; items?: ProblemReport[]; failed?: string } | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const items = loaded?.status === status ? (loaded.items ?? null) : null
  const failed = loaded?.status === status ? (loaded.failed ?? null) : null
  const setItems = (f: (list: ProblemReport[] | null) => ProblemReport[] | null) =>
    setLoaded((l) => (l ? { ...l, items: f(l.items ?? null) ?? undefined } : l))

  useEffect(() => {
    let live = true
    api<ProblemReport[]>('GET', `/api/review/reports?status=${status}&limit=100`).then(
      (list) => live && setLoaded({ status, items: list }),
      (e: Error) => live && setLoaded({ status, failed: e.message }),
    )
    return () => {
      live = false
    }
  }, [api, status])

  const resolved = (r: ProblemReport) => {
    setMessage(`Closed the report on “${r.resourceName ?? 'a listing'}” as ${r.status === 'CONFIRMED' ? 'fixed' : 'dismissed'}.`)
    setItems((list) => list?.filter((x) => x.id !== r.id) ?? null)
  }

  return (
    <>
      <h1>Problem reports</h1>
      <div className="row" role="group" aria-label="Show reports">
        {(['OPEN', 'CONFIRMED', 'DISMISSED'] as Status[]).map((s) => (
          <button key={s} type="button" className={s === status ? '' : 'secondary'} aria-pressed={s === status} onClick={() => setStatus(s)}>
            {s === 'OPEN' ? 'Open' : s === 'CONFIRMED' ? 'Fixed' : 'Dismissed'}
          </button>
        ))}
      </div>
      {message && (
        <p className="success" role="status">
          {message}
        </p>
      )}
      {failed && (
        <p className="error" role="alert">
          {failed}
        </p>
      )}
      {!items && !failed && <Loading />}
      {items && items.length === 0 && <p>No {status === 'OPEN' ? 'open' : status === 'CONFIRMED' ? 'fixed' : 'dismissed'} reports.</p>}
      {items && items.length > 0 && (
        <ul className="cards">
          {items.map((r) => (
            <ReportItem key={r.id} report={r} canEdit={isAdmin(me)} onResolved={resolved} />
          ))}
        </ul>
      )}
    </>
  )
}

function ReportItem({
  report: r,
  canEdit,
  onResolved,
}: {
  report: ProblemReport
  canEdit: boolean
  onResolved: (r: ProblemReport) => void
}) {
  const api = useApi()
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState<string | null>(null)
  const noteId = `note-${r.id}`

  const resolve = async (status: 'CONFIRMED' | 'DISMISSED') => {
    setBusy(true)
    setFailed(null)
    try {
      onResolved(await api<ProblemReport>('POST', `/api/review/reports/${r.id}/resolve`, { status, note: note.trim() || null }))
    } catch (e) {
      setFailed((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <li className="card">
      <h2>{REASON_LABELS[r.reason]}</h2>
      <p className="stamp">
        <span>
          Listing:{' '}
          {canEdit ? <Link to={`/admin/listings/${r.resourceId}`}>{r.resourceName ?? r.resourceId}</Link> : r.resourceName}
        </span>
        <Link to={`/listing/${r.resourceId}`}>Public page</Link>
        <span>Sent {shortDate(r.createdAt)}</span>
      </p>
      {r.details ? <p className="quote">{r.details}</p> : <p className="muted">No details given.</p>}
      {r.status === 'OPEN' ? (
        <>
          <label htmlFor={noteId}>Note (optional)</label>
          <textarea id={noteId} value={note} maxLength={1000} onChange={(e) => setNote(e.target.value)} />
          {failed && (
            <p className="error" role="alert">
              {failed}
            </p>
          )}
          <div className="row" style={{ marginTop: '0.75rem' }}>
            <button type="button" disabled={busy} onClick={() => resolve('CONFIRMED')}>
              Fixed it
            </button>
            <button type="button" className="secondary" disabled={busy} onClick={() => resolve('DISMISSED')}>
              Nothing wrong
            </button>
          </div>
        </>
      ) : (
        <p className="muted">
          Closed {shortDate(r.resolvedAt)}
          {r.resolutionNote ? `: ${r.resolutionNote}` : '.'}
        </p>
      )}
    </li>
  )
}
