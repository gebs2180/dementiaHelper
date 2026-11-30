import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import { shortDate, webUrl } from '../format'
import { useApi } from '../useApi'
import { Loading } from '../ui'
import { TYPE_LABELS, isAdmin, useMe, type ResourceView } from './types'

/**
 * Listings past their freshness window, oldest check first. "Still right" re-verifies one after someone has called the
 * number or read the page; anything that changed gets edited (admin) instead.
 */
export function StaleListings() {
  const api = useApi()
  const me = useMe()
  const [items, setItems] = useState<ResourceView[] | null>(null)
  const [failed, setFailed] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)

  const load = useCallback(
    () => api<ResourceView[]>('GET', '/api/review/resources?status=STALE&limit=100').then(setItems, (e: Error) => setFailed(e.message)),
    [api],
  )
  useEffect(() => {
    load()
  }, [load])

  const verify = async (r: ResourceView) => {
    setBusy(r.id)
    setFailed(null)
    try {
      await api('POST', `/api/review/resources/${r.id}/verify`)
      setMessage(`Marked “${r.resource.name}” as checked today.`)
      setItems((list) => list?.filter((x) => x.id !== r.id) ?? null)
    } catch (e) {
      setFailed((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  return (
    <>
      <h1>Stale listings</h1>
      <p>
        These haven't been checked within their freshness window. Call the number or read the source, then mark it
        checked{isAdmin(me) ? ', or edit what changed' : ''}.
      </p>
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
      {items && items.length === 0 && <p>Nothing is stale. Every listing has been checked recently.</p>}
      {items && items.length > 0 && (
        <ul className="cards">
          {items.map((r) => (
            <li key={r.id} className="card">
              <h2>
                {r.resource.name}
              </h2>
              <p className="stamp">
                <span>{TYPE_LABELS[r.resource.type]}</span>
                <span>Last checked {shortDate(r.lastVerifiedAt) ?? 'never'}</span>
                {r.resource.phone && <span>{r.resource.phone}</span>}
                {webUrl(r.resource.sourceUrl) && (
                  <a href={webUrl(r.resource.sourceUrl)!} target="_blank" rel="noopener noreferrer">
                    Source page
                  </a>
                )}
              </p>
              <div className="row" style={{ marginTop: '0.75rem' }}>
                <button type="button" onClick={() => verify(r)} disabled={busy === r.id}>
                  Still right<span className="visually-hidden">: {r.resource.name}</span>
                </button>
                {isAdmin(me) && (
                  <Link className="btn secondary" to={`/admin/listings/${r.id}`}>
                    Edit<span className="visually-hidden"> {r.resource.name}</span>
                  </Link>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}
    </>
  )
}
