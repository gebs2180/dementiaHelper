import { useEffect, useId, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import { ApiError } from '../api'
import { isTrial, search, type CategoryCount, type Search, type SearchResult } from '../directory'
import { DEMENTIA_TYPES, FORMATS, MILES, PAGE, useFilters, withFilter, type Filters } from '../filters'
import { Loading } from '../ui'
import { ListingCard } from './ListingCard'
import { SearchForm } from './SearchForm'

type Props = {
  /** The categories to search; empty for all. */
  categories: readonly string[]
  /** The ones with listings, for "Type of help"; null while unknown. Shown only when there are two or more. */
  helpTypes: CategoryCount[] | null
  /** Only phone and online help, from anywhere: no place, no distance. */
  nationalOnly?: boolean
  trials?: boolean
}

type Loaded = { key: string; result: SearchResult | null; error: { message: string; zip: boolean } | null }

function where(f: Filters) {
  if (f.place.zip) return `near ${f.place.zip}`
  if (f.place.county) return `in ${f.place.county} County`
  return 'in Central Ohio'
}

/**
 * The search form, filters in plain words, and the results: nearest ten first (by name without a ZIP), with "Show
 * more", then help by phone and online. Ordered by distance, then name: never ranked.
 */
export function Results({ categories, helpTypes, nationalOnly = false, trials = false }: Props) {
  const f = useFilters()
  // While the counts are unknown (or failed), a type of help from the address bar still applies if it is one of ours.
  const cat =
    f.cat && (helpTypes ? helpTypes.some((c) => c.code === f.cat) : categories.includes(f.cat)) ? f.cat : undefined
  const query: Omit<Search, 'limit' | 'offset'> = {
    categories: cat ? [cat] : categories,
    q: f.q,
    place: nationalOnly ? {} : f.place,
    miles: f.miles,
    format: f.format && FORMATS[f.format].api,
    dementiaType: f.type && DEMENTIA_TYPES[f.type].api,
  }
  const key = JSON.stringify(query)
  const keyNow = useRef(key)
  useEffect(() => {
    keyNow.current = key
  })
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const [more, setMore] = useState<{ loading: boolean; error: string | null }>({ loading: false, error: null })
  const [, setParams] = useSearchParams()
  const list = useRef<HTMLUListElement>(null)
  const focusFrom = useRef<number | null>(null)
  // On a fresh load (Back from a listing, say), show as many as were on screen before.
  const show = useRef(f.show)
  useEffect(() => {
    show.current = f.show
  })

  useEffect(() => {
    let live = true
    search({ ...(JSON.parse(key) as typeof query), limit: show.current }).then(
      (result) => live && setLoaded({ key, result, error: null }),
      (e: Error) =>
        live &&
        setLoaded({
          key,
          result: null,
          error: { message: e.message, zip: e instanceof ApiError && e.code === 'UNKNOWN_POSTAL_CODE' },
        }),
    )
    return () => {
      live = false
    }
  }, [key])

  // After "Show more", move focus to the first new listing so keyboard and screen reader users carry on from there.
  useEffect(() => {
    if (focusFrom.current === null) return
    list.current?.querySelectorAll<HTMLElement>('li h3 a')[focusFrom.current]?.focus()
    focusFrom.current = null
  }, [loaded])

  const current = loaded?.key === key ? loaded : null
  const result = current?.result
  const error = current?.error

  const showMore = () => {
    if (!result) return
    const offset = result.local.length
    setMore({ loading: true, error: null })
    search({ ...query, limit: PAGE, offset }).then(
      (page) => {
        setMore({ loading: false, error: null })
        // The search changed while this page was loading: it belongs to the old list, so drop it.
        if (keyNow.current !== key) return
        focusFrom.current = offset
        setLoaded({ key, error: null, result: { ...result, local: [...result.local, ...page.local], localTotal: page.localTotal } })
        setParams((p) => withFilter(p, 'show', String(offset + page.local.length)), { replace: true })
      },
      (e: Error) => setMore({ loading: false, error: keyNow.current === key ? e.message : null }),
    )
  }

  return (
    <>
      <SearchForm place={!nationalOnly} serverError={error?.zip ? error.message : null} />
      <FilterBar filters={f} helpTypes={helpTypes} nationalOnly={nationalOnly} />
      {!current && <Loading />}
      {error && !error.zip && (
        <p className="error" role="alert">
          {error.message}
        </p>
      )}
      {result && (
        <>
          {!nationalOnly && (
            <section aria-labelledby="local-title">
              <h2 id="local-title" className="stage">
                <span className="blaze" aria-hidden="true" />
                {f.place.zip ? `Nearest to ${f.place.zip}` : `Help ${where(f)}`}
              </h2>
              <p className="count" role="status">
                {countText(result, f)}
              </p>
              {result.local.length === 0 ? (
                <p>
                  {f.q || f.format || f.type || cat || f.place.zip
                    ? 'Try fewer words, a wider distance, or fewer choices above. '
                    : ''}
                  You can also try the phone and online help below, or call the helpline at the bottom of the screen.
                </p>
              ) : (
                <ul className="cards" ref={list}>
                  {result.local.map((l) => (
                    <ListingCard key={l.id} listing={l} trial={trials || isTrial(l)} />
                  ))}
                </ul>
              )}
              {result.local.length < result.localTotal && (
                <p>
                  <button type="button" className="secondary" onClick={showMore} disabled={more.loading}>
                    {more.loading ? 'Loading…' : `Show ${Math.min(PAGE, result.localTotal - result.local.length)} more`}
                  </button>
                </p>
              )}
              {more.error && (
                <p className="error" role="alert">
                  {more.error}
                </p>
              )}
            </section>
          )}
          <section aria-labelledby="national-title">
            <h2 id="national-title" className="stage">
              <span className="blaze" aria-hidden="true" />
              {nationalOnly ? 'Anywhere in the U.S.' : 'By phone or online, from anywhere'}
            </h2>
            {result.national.length === 0 ? (
              <p>We don't have phone or online listings for this yet.</p>
            ) : (
              <ul className="cards">
                {result.national.map((l) => (
                  <ListingCard key={l.id} listing={l} trial={trials || isTrial(l)} />
                ))}
              </ul>
            )}
          </section>
        </>
      )}
    </>
  )
}

function countText(result: SearchResult, f: Filters) {
  const total = result.localTotal
  const place = where(f)
  if (total === 0) return `We found nothing ${place} that fits.`
  const found = `We found ${total} ${place}.`
  if (result.local.length >= total) return found
  return `${found} Showing the ${f.place.zip ? 'nearest' : 'first'} ${result.local.length}.`
}

/**
 * Filters in plain words. Each one changes the list straight away, in place of the last one in the browser history,
 * so Back goes to the search before rather than through every choice.
 */
function FilterBar({
  filters: f,
  helpTypes,
  nationalOnly,
}: {
  filters: Filters
  helpTypes: CategoryCount[] | null
  nationalOnly: boolean
}) {
  const [, setParams] = useSearchParams()
  const id = useId()
  const set = (name: string, value: string | undefined) => setParams((p) => withFilter(p, name, value), { replace: true })
  const formats = Object.entries(FORMATS).filter(([k]) => !nationalOnly || k !== 'in-person')

  return (
    <fieldset className="filters">
      <legend>Narrow the list</legend>
      {!nationalOnly && f.place.zip && (
        <div>
          <label htmlFor={`${id}-miles`}>How far</label>
          <select id={`${id}-miles`} value={f.miles} onChange={(e) => set('miles', e.target.value)}>
            {MILES.map((m) => (
              <option key={m} value={m}>
                Within {m} miles
              </option>
            ))}
          </select>
        </div>
      )}
      <div>
        <label htmlFor={`${id}-format`}>How to get help</label>
        <select id={`${id}-format`} value={f.format ?? ''} onChange={(e) => set('format', e.target.value || undefined)}>
          <option value="">Any way</option>
          {formats.map(([k, v]) => (
            <option key={k} value={k}>
              {v.label}
            </option>
          ))}
        </select>
      </div>
      <div>
        <label htmlFor={`${id}-type`}>Kind of dementia</label>
        <select
          id={`${id}-type`}
          value={f.type ?? ''}
          onChange={(e) => set('type', e.target.value || undefined)}
          aria-describedby={`${id}-type-hint`}
        >
          <option value="">All kinds</option>
          {Object.entries(DEMENTIA_TYPES).map(([k, v]) => (
            <option key={k} value={k}>
              {v.label}
            </option>
          ))}
        </select>
        <span id={`${id}-type-hint`} className="hint">
          Help for all kinds of dementia is always shown.
        </span>
      </div>
      {helpTypes && helpTypes.length > 1 && (
        <div>
          <label htmlFor={`${id}-cat`}>Type of help</label>
          <select id={`${id}-cat`} value={f.cat ?? ''} onChange={(e) => set('cat', e.target.value || undefined)}>
            <option value="">All types</option>
            {helpTypes.map((c) => (
              <option key={c.code} value={c.code}>
                {c.label}
              </option>
            ))}
          </select>
        </div>
      )}
    </fieldset>
  )
}
