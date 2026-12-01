import { Fragment, useEffect, useMemo, useState } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../api'
import { ReportProblem } from '../components/ReportProblem'
import { getListing, type Listing } from '../directory'
import { Listen } from '../listen/Listen'
import { listingScript, splitSentences } from '../listen/script'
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
  const script = useMemo(() => listingScript(l), [l])
  const summary = l.summary ? <Sentences text={l.summary} /> : null

  return (
    <>
      <p className="breadcrumb">
        <Link to="/">← All questions</Link>
      </p>
      <h1 data-read="name">{l.name}</h1>
      <Listen key={l.id} chunks={script} what={trial ? 'this study' : 'this listing'} />
      <ul className="chips" aria-label="What this helps with" data-read="categories">
        {l.categories.map((c) => (
          <li key={c.code}>{c.label}</li>
        ))}
      </ul>

      {l.mayBeOutOfDate && (
        <p className="notice" data-read="notice">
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
        <p className="big-phone" data-read="phone">
          <a href={telHref(l.phone)}>{l.phone}</a>
        </p>
      )}

      {l.summary &&
        (trial ? (
          <section aria-labelledby="study-says">
            <h2 id="study-says" data-read="study-says">What the study says</h2>
            <p className="muted" data-read="study-note">These are the study's own words. We don't recommend studies. Talk with your doctor before joining one.</p>
            <blockquote className="quote">
              <p>{summary}</p>
            </blockquote>
          </section>
        ) : (
          <p className="lead">{summary}</p>
        ))}

      <div className="verified">
        <span className="blaze" aria-hidden="true" />
        <p>
          {checked ? (
            <>
              <b data-read="checked">Last checked {checked}.</b>{' '}
            </>
          ) : (
            <>
              <span data-read="checked">Not checked yet.</span>{' '}
            </>
          )}
          <span data-read="source">
            Source:{' '}
            {recordUrl ? (
              <a href={recordUrl} target="_blank" rel="noopener noreferrer">
                {l.source.name}
              </a>
            ) : (
              l.source.name
            )}
            .
          </span>
        </p>
      </div>

      <dl className="facts">
        {types && (
          <>
            <dt data-read="types">Who it's for</dt>
            <dd data-read="types">{types}</dd>
          </>
        )}
        <dt data-read="how">How</dt>
        <dd data-read="how">{formatsText(l.formats)}</dd>
        {l.hours && (
          <>
            <dt data-read="hours">When</dt>
            <dd data-read="hours">{l.hours}</dd>
          </>
        )}
        {address && (
          <>
            <dt data-read="address">Where</dt>
            <dd data-read="address">{address}</dd>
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

/** Source text in sentence spans, so the sentence being read aloud can be highlighted. Spans change nothing for ARIA. */
function Sentences({ text }: { text: string }) {
  // The space between sentences stays outside the spans, so the highlight covers only the sentence.
  return splitSentences(text).map((s, i) => (
    <Fragment key={i}>
      {i > 0 && ' '}
      <span data-read={`summary-${i}`}>{s}</span>
    </Fragment>
  ))
}
