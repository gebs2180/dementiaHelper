import { useId, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import type { Place } from '../directory'
import { COUNTIES } from '../needs'

/** The place a page searches from, read from the address bar only: it is never saved on the device or the server. */
export function usePlace(): Place {
  const [params] = useSearchParams()
  const zip = params.get('zip')?.trim()
  const county = params.get('county')?.trim()
  if (zip && /^\d{5}$/.test(zip)) return { zip }
  if (county) return { county }
  return {}
}

/** Search by ZIP code or by county. The ZIP wins when both are filled in. */
export function PlaceSearch({ serverError }: { serverError?: string | null }) {
  const [params, setParams] = useSearchParams()
  const [zip, setZip] = useState(params.get('zip') ?? '')
  const [county, setCounty] = useState(params.get('county') ?? '')
  const [error, setError] = useState<string | null>(null)
  // Back and Forward change the address bar without remounting: show what it now says.
  const fromUrl = `${params.get('zip') ?? ''}|${params.get('county') ?? ''}`
  const [shownUrl, setShownUrl] = useState(fromUrl)
  if (shownUrl !== fromUrl) {
    setShownUrl(fromUrl)
    setZip(params.get('zip') ?? '')
    setCounty(params.get('county') ?? '')
    setError(null)
  }
  const id = useId()
  const shownError = error ?? serverError ?? null

  const submit = (e: FormEvent) => {
    e.preventDefault()
    const z = zip.trim()
    const next = new URLSearchParams(params)
    next.delete('zip')
    next.delete('county')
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
    setParams(next)
  }

  return (
    <form className="place-search" onSubmit={submit} role="search" aria-label="Search near you">
      <div>
        <label htmlFor={`${id}-zip`}>ZIP code</label>
        <input
          id={`${id}-zip`}
          name="zip"
          inputMode="numeric"
          autoComplete="off"
          maxLength={5}
          value={zip}
          onChange={(e) => setZip(e.target.value)}
          aria-invalid={shownError ? true : undefined}
          aria-describedby={shownError ? `${id}-error` : undefined}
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
      <button type="submit">Search</button>
      {shownError && (
        <p id={`${id}-error`} className="error" role="alert" style={{ flexBasis: '100%', margin: 0 }}>
          {shownError}
        </p>
      )}
    </form>
  )
}
