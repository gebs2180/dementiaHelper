import { useEffect, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { shortDate } from '../format'
import { useApi } from '../useApi'
import { Loading } from '../ui'
import { STATUS_LABELS, TYPE_LABELS, isAdmin, useMe, type ResourceStatus, type ResourceView } from './types'

/** Find a listing by name, in any status, to edit it (admin) or open its public page. */
export function ListingsPage() {
  const api = useApi()
  const me = useMe()
  const [params, setParams] = useSearchParams()
  const name = params.get('name') ?? ''
  const status = (params.get('status') ?? '') as ResourceStatus | ''
  const [draftName, setDraftName] = useState(name)
  const [draftStatus, setDraftStatus] = useState(status)
  // Back and Forward change the address bar without remounting: show what it now says.
  const [shownUrl, setShownUrl] = useState(`${name}|${status}`)
  if (shownUrl !== `${name}|${status}`) {
    setShownUrl(`${name}|${status}`)
    setDraftName(name)
    setDraftStatus(status)
  }
  const query = new URLSearchParams({ limit: '100' })
  if (name) query.set('name', name)
  if (status) query.set('status', status)
  const key = query.toString()
  const [loaded, setLoaded] = useState<{ key: string; items?: ResourceView[]; failed?: string } | null>(null)
  const items = loaded?.key === key ? (loaded.items ?? null) : null
  const failed = loaded?.key === key ? (loaded.failed ?? null) : null

  useEffect(() => {
    let live = true
    api<ResourceView[]>('GET', `/api/review/resources?${key}`).then(
      (list) => live && setLoaded({ key, items: list }),
      (e: Error) => live && setLoaded({ key, failed: e.message }),
    )
    return () => {
      live = false
    }
  }, [api, key])

  const submit = (e: FormEvent) => {
    e.preventDefault()
    const next = new URLSearchParams()
    if (draftName.trim()) next.set('name', draftName.trim())
    if (draftStatus) next.set('status', draftStatus)
    setParams(next)
  }

  return (
    <>
      <h1>All listings</h1>
      <form className="place-search" onSubmit={submit} role="search" aria-label="Find a listing">
        <div>
          <label htmlFor="find-name">Name contains</label>
          <input id="find-name" value={draftName} onChange={(e) => setDraftName(e.target.value)} style={{ width: '14rem' }} />
        </div>
        <div>
          <label htmlFor="find-status">Status</label>
          <select id="find-status" value={draftStatus} onChange={(e) => setDraftStatus(e.target.value as ResourceStatus | '')}>
            <option value="">Any</option>
            {(Object.keys(STATUS_LABELS) as ResourceStatus[]).map((s) => (
              <option key={s} value={s}>
                {STATUS_LABELS[s]}
              </option>
            ))}
          </select>
        </div>
        <button type="submit">Find</button>
      </form>
      {isAdmin(me) && (
        <p>
          <Link className="btn secondary" to="/admin/listings/new">
            Add a listing
          </Link>
        </p>
      )}
      {failed && (
        <p className="error" role="alert">
          {failed}
        </p>
      )}
      {!items && !failed && <Loading />}
      {items && items.length === 0 && <p>No listings match.</p>}
      {items && items.length > 0 && (
        <div className="table-scroll">
          <table className="diff">
            <caption className="visually-hidden">Listings</caption>
            <thead>
              <tr>
                <th scope="col">Name</th>
                <th scope="col">Type</th>
                <th scope="col">Status</th>
                <th scope="col">Last checked</th>
                <th scope="col">Source</th>
              </tr>
            </thead>
            <tbody>
              {items.map((r) => (
                <tr key={r.id}>
                  <td>
                    {isAdmin(me) && r.status !== 'RETIRED' ? (
                      <Link to={`/admin/listings/${r.id}`}>{r.resource.name}</Link>
                    ) : r.status === 'LIVE' || r.status === 'STALE' ? (
                      <Link to={`/listing/${r.id}`}>{r.resource.name}</Link>
                    ) : (
                      r.resource.name
                    )}
                  </td>
                  <td>{TYPE_LABELS[r.resource.type]}</td>
                  <td>{STATUS_LABELS[r.status]}</td>
                  <td>{shortDate(r.lastVerifiedAt) ?? '—'}</td>
                  <td>{r.sourceName ?? r.source}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
