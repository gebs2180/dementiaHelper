import { useEffect, useId, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { ApiError } from '../api'
import { isTrial, search, type CategoryCount, type Listing, type Search, type SearchResult } from '../directory'
import {
  DEMENTIA_TYPES,
  FORMATS,
  MILES,
  PAGE,
  pageNumbers,
  pageSearch,
  useFilters,
  withFilter,
  type DementiaKey,
  type Filters,
} from '../filters'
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
 * The search form, filters in plain words, and the results: ten to a page, nearest first (by name without a ZIP),
 * then help by phone and online. With a kind of dementia chosen, the listings just for it come first under their own
 * heading, then the ones for every kind. Ordered by distance, then name: never ranked.
 */
export function Results({ categories, helpTypes, nationalOnly = false, trials = false }: Props) {
  const f = useFilters()
  // While the counts are unknown (or failed), a type of help from the address bar still applies if it is one of ours.
  const cat =
    f.cat && (helpTypes ? helpTypes.some((c) => c.code === f.cat) : categories.includes(f.cat)) ? f.cat : undefined
  const query: Search = {
    categories: cat ? [cat] : categories,
    q: f.q,
    place: nationalOnly ? {} : f.place,
    miles: f.miles,
    format: f.format && FORMATS[f.format].api,
    dementiaType: f.type && DEMENTIA_TYPES[f.type].api,
    limit: PAGE,
    offset: nationalOnly ? 0 : (f.page - 1) * PAGE,
  }
  const key = JSON.stringify(query)
  // The search without its page: a change here (a new filter) is not a page turn.
  const searchKey = JSON.stringify({ ...query, offset: 0 })
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const heading = useRef<HTMLHeadingElement>(null)
  const shown = useRef<{ page: number; searchKey: string } | null>(null)

  useEffect(() => {
    let live = true
    search(JSON.parse(key) as Search).then(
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

  const current = loaded?.key === key ? loaded : null
  const result = current?.result
  const error = current?.error

  // When the page number changes (Next, a number, or Back in the browser), go to the top of the list and move focus
  // to its heading, so keyboard and screen reader users start at the new page. A first visit, or a changed filter (which
  // goes back to page 1), leaves focus where it is.
  useEffect(() => {
    if (!result) return
    const was = shown.current
    if (was && was.searchKey === searchKey && was.page !== f.page && heading.current) {
      // Focusing scrolls the heading into view, back up from the page numbers at the bottom.
      heading.current.focus()
    }
    shown.current = { page: f.page, searchKey }
  }, [result, f.page, searchKey])

  const type = f.type
  const pages = result ? Math.max(1, Math.ceil(result.localTotal / PAGE)) : 1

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
              <h2 id="local-title" className="stage" ref={heading} tabIndex={-1}>
                <span className="blaze" aria-hidden="true" />
                {f.place.zip ? `Nearest to ${f.place.zip}` : `Help ${where(f)}`}
              </h2>
              <p className="count" role="status">
                {countText(result, f, pages)}
              </p>
              {result.local.length > 0 ? (
                <TypeSplit
                  listings={result.local}
                  type={type}
                  trial={trials}
                  noneYet={type && result.localForType === 0 && f.page === 1}
                />
              ) : result.localTotal > 0 ? (
                <LastPage last={pages} />
              ) : (
                <p>
                  {f.q || f.format || f.type || cat || f.place.zip
                    ? 'Try fewer words, a wider distance, or fewer choices above. '
                    : ''}
                  You can also try the phone and online help below, or call the helpline at the bottom of the screen.
                </p>
              )}
              {pages > 1 && <Pager current={f.page} last={pages} />}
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
              <TypeSplit
                listings={result.national}
                type={type}
                trial={trials}
                noneYet={type && !result.national.some((l) => forType(l, type))}
              />
            )}
          </section>
        </>
      )}
    </>
  )
}

function forType(listing: Listing, type: DementiaKey) {
  return listing.dementiaTypes.includes(DEMENTIA_TYPES[type].api)
}

/**
 * One page of listings. With a kind of dementia chosen, the ones tagged for it (which the server sends first) go under
 * "For Lewy body dementia", say, and the rest under "For all types of dementia". If none are tagged for it, one plain
 * line says so.
 */
function TypeSplit({
  listings,
  type,
  trial,
  noneYet,
}: {
  listings: Listing[]
  type: DementiaKey | undefined
  trial: boolean
  noneYet: boolean | undefined
}) {
  const cards = (list: Listing[], level: 3 | 4) => (
    <ul className="cards">
      {list.map((l) => (
        <ListingCard key={l.id} listing={l} trial={trial || isTrial(l)} level={level} />
      ))}
    </ul>
  )
  if (!type) return cards(listings, 3)
  const name = DEMENTIA_TYPES[type].name
  const just = listings.filter((l) => forType(l, type))
  const general = listings.filter((l) => !forType(l, type))
  return (
    <>
      {noneYet && <p>Nothing just for {name} here yet. These help with every type.</p>}
      {just.length > 0 && (
        <>
          <h3 className="group">For {name}</h3>
          {cards(just, 4)}
        </>
      )}
      {general.length > 0 && (
        <>
          <h3 className="group">For all types of dementia</h3>
          {cards(general, 4)}
        </>
      )}
    </>
  )
}

/** For a link to a page past the end (a shared link after the list got shorter, say). */
function LastPage({ last }: { last: number }) {
  const [params] = useSearchParams()
  return (
    <p>
      This page is past the end of the list. <Link to={pageSearch(params, last)}>Go to the last page</Link>
    </p>
  )
}

/**
 * Numbered pages with Back and Next. Each page has its own address, so the browser's Back button and a shared link
 * both work. Short enough for a phone: 1 … 4 5 6 … 32.
 */
function Pager({ current, last }: { current: number; last: number }) {
  const [params] = useSearchParams()
  const to = (n: number) => pageSearch(params, n)
  return (
    <nav className="pager" aria-label="Pages of results">
      <ul>
        {current > 1 && (
          <li className="step">
            <Link className="btn secondary" to={to(Math.min(current - 1, last))}>
              Back
            </Link>
          </li>
        )}
        {pageNumbers(Math.min(current, last), last).map((n, i) =>
          n === 'gap' ? (
            <li key={`gap-${i}`} aria-hidden="true" className="gap">
              …
            </li>
          ) : (
            <li key={n}>
              <Link
                className={n === current ? 'btn' : 'btn secondary'}
                to={to(n)}
                aria-current={n === current ? 'page' : undefined}
                aria-label={`Page ${n}`}
              >
                {n}
              </Link>
            </li>
          ),
        )}
        {current < last && (
          <li className="step">
            <Link className="btn secondary" to={to(current + 1)}>
              Next
            </Link>
          </li>
        )}
      </ul>
    </nav>
  )
}

function countText(result: SearchResult, f: Filters, pages: number) {
  const total = result.localTotal
  const place = where(f)
  if (total === 0) return `We found nothing ${place} that fits.`
  const parts = [`We found ${total} ${place}.`]
  if (f.type && result.localForType > 0) {
    const n = result.localForType
    parts.push(`${n} ${n === 1 ? 'is' : 'are'} just for ${DEMENTIA_TYPES[f.type].name}.`)
  }
  if (pages > 1 && f.page <= pages) parts.push(`Page ${f.page} of ${pages}.`)
  return parts.join(' ')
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
          Help just for this kind comes first, then help for all kinds.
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
