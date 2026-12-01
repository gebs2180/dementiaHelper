import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { getCategories } from '../directory'
import { shortDate, webUrl } from '../format'
import { useApi } from '../useApi'
import { Loading } from '../ui'
import { fieldLabel, fieldText } from './fields'
import type { ProposalReview, ResourceInput } from './types'

/**
 * Proposed changes waiting for a person: from the crawler, LLM extraction or a reviewer. Nothing proposed reaches
 * families until someone approves it here (CLAUDE.md, non-negotiables).
 */
export function ReviewQueue() {
  const api = useApi()
  const [items, setItems] = useState<ProposalReview[] | null>(null)
  const [failed, setFailed] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  // Category names for the table; if they don't load, the codes show instead.
  const [categories, setCategories] = useState<ReadonlyMap<string, string>>(new Map())

  useEffect(() => {
    getCategories().then(
      (list) => setCategories(new Map(list.map((c) => [c.code, c.label]))),
      () => {},
    )
  }, [])

  useEffect(() => {
    api<ProposalReview[]>('GET', '/api/review/proposals?status=PENDING&limit=100').then(setItems, (e: Error) =>
      setFailed(e.message),
    )
  }, [api])

  const done = (review: ProposalReview, text: string) => {
    setMessage(text)
    setItems((list) => list?.filter((x) => x.proposal.id !== review.proposal.id) ?? null)
  }

  return (
    <>
      <h1>Review queue</h1>
      <p>Check each change against its source before you approve it. Approved changes go live right away.</p>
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
      {items && items.length === 0 && <p>Nothing to review.</p>}
      {items && items.length > 0 && (
        <ul className="cards">
          {items.map((r) => (
            <ProposalItem key={r.proposal.id} review={r} categories={categories} onDone={done} />
          ))}
        </ul>
      )}
    </>
  )
}

const KIND_TEXT = { CREATE: 'New listing', UPDATE: 'Change to a listing', RETIRE: 'Remove a listing' } as const

function ProposalItem({
  review,
  categories,
  onDone,
}: {
  review: ProposalReview
  categories: ReadonlyMap<string, string>
  onDone: (r: ProposalReview, text: string) => void
}) {
  const api = useApi()
  const { proposal: p, current } = review
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState<string | null>(null)
  const name = p.proposed?.name ?? current?.resource.name ?? 'Untitled'
  const noteId = `review-note-${p.id}`

  const fields: string[] =
    p.kind === 'CREATE' && p.proposed
      ? Object.entries(p.proposed)
          .filter(([, v]) => fieldText(v) !== '—')
          .map(([k]) => k)
      : review.changedFields

  const act = async (action: 'approve' | 'reject') => {
    setBusy(true)
    setFailed(null)
    try {
      const body =
        action === 'approve'
          ? { note: note.trim() || null, resourceVersion: current ? current.version : null }
          : { note: note.trim() || null }
      await api('POST', `/api/review/proposals/${p.id}/${action}`, body)
      onDone(review, `${action === 'approve' ? 'Approved' : 'Rejected'}: ${name}.`)
    } catch (e) {
      setFailed((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <li className="card">
      <h2>{name}</h2>
      <p className="stamp">
        <b>{KIND_TEXT[p.kind]}</b>
        <span>Proposed {shortDate(p.createdAt)}</span>
        {p.source && <span>From {p.source}</span>}
        {p.extractedBy && <span>Extracted by {p.extractedBy}</span>}
        {p.verifiedAt && <span>Checked against the source {shortDate(p.verifiedAt)}</span>}
        {current && (current.status === 'LIVE' || current.status === 'STALE') && (
          <Link to={`/listing/${current.id}`}>Public page</Link>
        )}
        {webUrl(p.proposed?.sourceUrl) && (
          <a href={webUrl(p.proposed?.sourceUrl)!} target="_blank" rel="noopener noreferrer">
            Source page
          </a>
        )}
      </p>
      {p.proposalNote && <p className="quote">{p.proposalNote}</p>}
      {review.listingChangedSinceProposed && (
        <p className="notice">
          The listing has changed since this was proposed. Compare carefully: approving replaces the current details.
        </p>
      )}
      {p.kind === 'RETIRE' ? (
        <p>This would remove the listing from the site.</p>
      ) : (
        <div className="table-scroll">
          <table className="diff">
            <caption className="visually-hidden">Changes to {name}</caption>
            <thead>
              <tr>
                <th scope="col">Field</th>
                {p.kind === 'UPDATE' && <th scope="col">Now</th>}
                <th scope="col">{p.kind === 'UPDATE' ? 'Proposed' : 'Value'}</th>
              </tr>
            </thead>
            <tbody>
              {fields.map((f) => (
                <tr key={f}>
                  <th scope="row">{fieldLabel(f)}</th>
                  {p.kind === 'UPDATE' && <td>{fieldText(current?.resource[f as keyof ResourceInput], f, categories)}</td>}
                  <td>{fieldText(p.proposed?.[f as keyof ResourceInput], f, categories)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <label htmlFor={noteId}>Note (optional)</label>
      <textarea id={noteId} value={note} maxLength={1000} onChange={(e) => setNote(e.target.value)} />
      {failed && (
        <p className="error" role="alert">
          {failed}
        </p>
      )}
      <div className="row" style={{ marginTop: '0.75rem' }}>
        <button type="button" disabled={busy} onClick={() => act('approve')}>
          Approve<span className="visually-hidden">: {name}</span>
        </button>
        <button type="button" className="danger" disabled={busy} onClick={() => act('reject')}>
          Reject<span className="visually-hidden">: {name}</span>
        </button>
      </div>
    </li>
  )
}
