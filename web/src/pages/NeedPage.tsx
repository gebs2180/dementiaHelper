import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../api'
import { ListingCard } from '../components/ListingCard'
import { PlaceSearch, usePlace } from '../components/PlaceSearch'
import { searchCategories, type SearchResult } from '../directory'
import { needBySlug } from '../needs'
import { Loading, NotFound } from '../ui'

/** One of the home page's questions: help nearby (by ZIP or county), then help by phone and online from anywhere. */
export function NeedPage() {
  const { need: slug } = useParams()
  const need = needBySlug(slug)
  const place = usePlace()
  const { zip, county } = place
  const [result, setResult] = useState<SearchResult | null>(null)
  const [error, setError] = useState<{ message: string; zip: boolean } | null>(null)
  const key = `${slug}|${place.zip ?? ''}|${place.county ?? ''}`
  const [loadedKey, setLoadedKey] = useState<string | null>(null)

  useEffect(() => {
    if (!need) return
    let live = true
    searchCategories(need.categories, need.nationalOnly ? {} : { zip, county }).then(
      (r) => {
        if (!live) return
        setResult(r)
        setError(null)
        setLoadedKey(key)
      },
      (e: Error) => {
        if (!live) return
        setResult(null)
        setError({ message: e.message, zip: e instanceof ApiError && e.code === 'UNKNOWN_POSTAL_CODE' })
        setLoadedKey(key)
      },
    )
    return () => {
      live = false
    }
  }, [need, zip, county, key])

  if (!need) return <NotFound />
  const loading = loadedKey !== key
  const where = place.zip ? `near ${place.zip}` : place.county ? `in ${place.county} County` : 'in Central Ohio'

  return (
    <>
      <p className="breadcrumb">
        <Link to="/">← All questions</Link>
      </p>
      <h1>{need.title}</h1>
      <p className="lead">{need.intro}</p>
      {!need.nationalOnly && <PlaceSearch serverError={!loading && error?.zip ? error.message : null} />}
      {loading && <Loading />}
      {!loading && error && !error.zip && (
        <p className="error" role="alert">
          {error.message}
        </p>
      )}
      {!loading && result && (
        <>
          {!need.nationalOnly && (
            <section aria-labelledby="local-title">
              <h2 id="local-title" className="stage">
                <span className="blaze" aria-hidden="true" />
                {place.zip ? `Nearest to ${place.zip}` : `Help ${where}`}
              </h2>
              {place.zip && result.local.length > 0 && (
                <p className="muted">Nearest first, within 25 miles. Distances are straight-line.</p>
              )}
              {result.local.length === 0 ? (
                <p>
                  We don't have listings {where} for this yet.
                  {need.categories.length > 0 && ' Try the phone and online help below, or call the helpline at the bottom of the screen.'}
                </p>
              ) : (
                <ul className="cards">
                  {result.local.map((l) => (
                    <ListingCard key={l.id} listing={l} trial={need.trials} />
                  ))}
                </ul>
              )}
            </section>
          )}
          <section aria-labelledby="national-title">
            <h2 id="national-title" className="stage">
              <span className="blaze" aria-hidden="true" />
              {need.nationalOnly ? 'Anywhere in the U.S.' : 'By phone or online, from anywhere'}
            </h2>
            {result.national.length === 0 ? (
              <p>We don't have phone or online listings for this yet.</p>
            ) : (
              <ul className="cards">
                {result.national.map((l) => (
                  <ListingCard key={l.id} listing={l} trial={need.trials} />
                ))}
              </ul>
            )}
          </section>
        </>
      )}
    </>
  )
}
