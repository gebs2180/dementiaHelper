import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../api'
import { ReportProblem } from '../components/ReportProblem'
import { getListing, type Listing } from '../directory'
import {
  OWNERSHIP_LABELS,
  dementiaTypesText,
  directionsHref,
  formatsText,
  hostOf,
  webUrl,
  longDate,
  streetAddress,
  telHref,
} from '../format'
import { Loading, NotFound } from '../ui'

/**
 * One listing: how to reach it, what it is, and where the details came from and when we last checked them (CLAUDE.md,
 * non-negotiables). Text comes from the source as it is; we add no advice.
 */
export function ListingPage() {
  const { id = '' } = useParams()
  // Keyed by id, so moving to another listing shows Loading instead of the last one.
  const [loaded, setLoaded] = useState<{ id: string; listing?: Listing; error?: ApiError | Error } | null>(null)
  const listing = loaded?.id === id ? (loaded.listing ?? null) : null
  const error = loaded?.id === id ? (loaded.error ?? null) : null

  useEffect(() => {
    let live = true
    getListing(id).then(
      (l) => live && setLoaded({ id, listing: l }),
      (e: Error) => live && setLoaded({ id, error: e }),
    )
    return () => {
      live = false
    }
  }, [id])

  if (error instanceof ApiError && (error.status === 404 || error.status === 400)) return <NotFound />
  if (error) {
    return (
      <>
        <h1>We couldn't load this listing</h1>
        <p className="error" role="alert">
          {error.message}
        </p>
      </>
    )
  }
  if (!listing) return <Loading />
  return <ListingDetails listing={listing} />
}

function ListingDetails({ listing: l }: { listing: Listing }) {
  const trial = l.type === 'TRIAL'
  const directions = l.formats.includes('IN_PERSON') ? directionsHref(l) : null
  const website = webUrl(l.website)
  const recordUrl = webUrl(l.source.recordUrl)
  const address = streetAddress(l)
  const checked = longDate(l.lastVerifiedAt)
  const types = dementiaTypesText(l.dementiaTypes)

  return (
    <>
      <p className="breadcrumb">
        <Link to="/">← All questions</Link>
      </p>
      <h1>{l.name}</h1>
      <ul className="chips" aria-label="What this helps with">
        {l.categories.map((c) => (
          <li key={c.code}>{c.label}</li>
        ))}
      </ul>

      {l.mayBeOutOfDate && (
        <p className="notice">
          <b>This listing may be out of date.</b> We haven't checked it in a while. Please call before you go.
        </p>
      )}

      {(l.phone || directions || website) && (
        <div className="actions">
          {l.phone && (
            <a className="btn" href={telHref(l.phone)}>
              Call
            </a>
          )}
          {directions && (
            <a className="btn secondary" href={directions} target="_blank" rel="noopener noreferrer">
              Directions<span className="visually-hidden"> (opens maps)</span>
            </a>
          )}
          {website && (
            <a className="btn secondary" href={website} target="_blank" rel="noopener noreferrer">
              Website<span className="visually-hidden"> (opens a new tab)</span>
            </a>
          )}
        </div>
      )}
      {l.phone && (
        <p className="big-phone">
          <a href={telHref(l.phone)}>{l.phone}</a>
        </p>
      )}

      {l.summary &&
        (trial ? (
          <section aria-labelledby="study-says">
            <h2 id="study-says">What the study says</h2>
            <p className="muted">These are the study's own words. We don't recommend studies. Talk with your doctor before joining one.</p>
            <blockquote className="quote">
              <p>{l.summary}</p>
            </blockquote>
          </section>
        ) : (
          <p className="lead">{l.summary}</p>
        ))}

      <div className="verified">
        <span className="blaze" aria-hidden="true" />
        <p>
          {checked ? (
            <>
              <b>Last checked {checked}.</b>{' '}
            </>
          ) : (
            <>Not checked yet. </>
          )}
          Source:{' '}
          {recordUrl ? (
            <a href={recordUrl} target="_blank" rel="noopener noreferrer">
              {l.source.name}
            </a>
          ) : (
            l.source.name
          )}
          .
        </p>
      </div>

      <dl className="facts">
        {types && (
          <>
            <dt>Who it's for</dt>
            <dd>{types}</dd>
          </>
        )}
        <dt>How</dt>
        <dd>{formatsText(l.formats)}</dd>
        {l.hours && (
          <>
            <dt>When</dt>
            <dd>{l.hours}</dd>
          </>
        )}
        {address && (
          <>
            <dt>Where</dt>
            <dd>{address}</dd>
          </>
        )}
        {l.county && (
          <>
            <dt>County</dt>
            <dd>{l.county} County</dd>
          </>
        )}
        {website && (
          <>
            <dt>Website</dt>
            <dd>
              <a href={website} target="_blank" rel="noopener noreferrer">
                {hostOf(website)}
              </a>
            </dd>
          </>
        )}
        {l.email && (
          <>
            <dt>Email</dt>
            <dd>
              <a href={`mailto:${l.email}`}>{l.email}</a>
            </dd>
          </>
        )}
        {l.ownership && (
          <>
            <dt>Run by</dt>
            <dd>{OWNERSHIP_LABELS[l.ownership]}</dd>
          </>
        )}
        {l.disclosure && (
          <>
            <dt>Good to know</dt>
            <dd>{l.disclosure}</dd>
          </>
        )}
      </dl>

      <ReportProblem listingId={l.id} />
    </>
  )
}
