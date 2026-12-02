import { useId, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { COUNTIES } from '../needs'

/**
 * Search by name, and near a ZIP code or in a county. Searching adds a step to the browser history, so Back returns
 * to the search before. The ZIP wins when both a ZIP and a county are filled in.
 */
export function SearchForm({
  place = true,
  serverError,
  ids,
}: {
  place?: boolean
  serverError?: string | null
  /** Ids for the name and ZIP fields, so a Change button outside the form can move focus to them. */
  ids?: { q: string; zip: string }
}) {
  const [params, setParams] = useSearchParams()
  const [q, setQ] = useState(params.get('q') ?? '')
  const [zip, setZip] = useState(params.get('zip') ?? '')
  const [county, setCounty] = useState(params.get('county') ?? '')
  const [error, setError] = useState<string | null>(null)
  // Back and Forward change the address bar without remounting: show what it now says.
  const fromUrl = `${params.get('q') ?? ''}|${params.get('zip') ?? ''}|${params.get('county') ?? ''}`
  const [shownUrl, setShownUrl] = useState(fromUrl)
  if (shownUrl !== fromUrl) {
    setShownUrl(fromUrl)
    setQ(params.get('q') ?? '')
    setZip(params.get('zip') ?? '')
    setCounty(params.get('county') ?? '')
    setError(null)
  }
  const id = useId()
  const qId = ids?.q ?? `${id}-q`
  const zipId = ids?.zip ?? `${id}-zip`
  const zipError = error ?? serverError ?? null

  const submit = (e: FormEvent) => {
    e.preventDefault()
    const z = zip.trim()
    const next = new URLSearchParams(params)
    for (const name of ['q', 'zip', 'county', 'page']) next.delete(name)
    if (q.trim()) next.set('q', q.trim())
    if (z) {
      if (!/^\d{5}$/.test(z)) {
        setError('A ZIP code has 5 numbers, like 43215.')
        return
      }
      next.set('zip', z)
      setCounty('')
    } else if (county) {
      next.set('county', county)
    }
    setError(null)
    // The same search again: nothing to do, and no extra step for Back to go through.
    const same = (p: URLSearchParams) => ['q', 'zip', 'county'].map((n) => p.get(n) ?? '').join('|')
    if (same(next) === same(params)) return
    setParams(next)
  }

  return (
    <form className="place-search" onSubmit={submit} role="search" aria-label="Search">
      <div className="name-field">
        <label htmlFor={qId}>Name or words</label>
        <input
          id={qId}
          name="q"
          type="search"
          autoComplete="off"
          maxLength={100}
          value={q}
          onChange={(e) => setQ(e.target.value)}
          aria-describedby={`${id}-q-hint`}
        />
        <span id={`${id}-q-hint`} className="hint">
          Like “Pro Seniors” or “memory”. You can leave this blank.
        </span>
      </div>
      {place && (
        <>
          <div>
            <label htmlFor={zipId}>ZIP code</label>
            <input
              id={zipId}
              name="zip"
              inputMode="numeric"
              autoComplete="off"
              maxLength={5}
              value={zip}
              onChange={(e) => setZip(e.target.value)}
              aria-invalid={zipError ? true : undefined}
              aria-describedby={zipError ? `${id}-error` : undefined}
            />
          </div>
          <span className="or" aria-hidden="true">
            or
          </span>
          <div>
            <label htmlFor={`${id}-county`}>County</label>
            <select id={`${id}-county`} name="county" value={county} onChange={(e) => setCounty(e.target.value)}>
              <option value="">All counties</option>
              {COUNTIES.map((c) => (
                <option key={c} value={c}>
                  {c} County
                </option>
              ))}
            </select>
          </div>
        </>
      )}
      <button type="submit">Search</button>
      {zipError && (
        <p id={`${id}-error`} className="error" role="alert" style={{ flexBasis: '100%', margin: 0 }}>
          {zipError}
        </p>
      )}
    </form>
  )
}
