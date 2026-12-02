import { Fragment, useEffect, useMemo, useState, type ReactNode } from 'react'
import { useParams } from 'react-router'
import { ApiError } from '../api'
import { ReportProblem } from '../components/ReportProblem'
import { getListing, type Listing } from '../directory'
import { Listen } from '../listen/Listen'
import { listingScript, splitSentences } from '../listen/script'
import {
  FORMAT_LABELS,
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
import { BackLink, Loading, NotFound } from '../ui'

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
        <BackLink history />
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
      <BackLink history />
      <div className="listing-head">
        <ul className="caption caption-list" aria-label="What this helps with" data-read="categories">
          {l.categories.map((c) => (
            <li key={c.code}>{c.label}</li>
          ))}
        </ul>
        <h1 data-read="name">{l.name}</h1>
        {l.formats.length > 0 && (
          <ul className="tags" aria-label="How">
            {l.formats.map((f) => (
              <li key={f} className="tag">
                {FORMAT_LABELS[f]}
              </li>
            ))}
          </ul>
        )}
      </div>

      {l.mayBeOutOfDate && (
        <p className="notice" data-read="notice">
          <b>This listing may be out of date.</b> We haven't checked it in a while. Please call before you go.
        </p>
      )}

      {(l.phone || website) && (
        <div className="actions">
          {l.phone ? (
            <a className="btn large" href={telHref(l.phone)}>
              Call {l.phone}
            </a>
          ) : (
            website && (
              <a className="btn large" href={website} target="_blank" rel="noopener noreferrer">
                Go to their website
                <span className="visually-hidden"> (opens a new tab)</span>
                <ExternalIcon />
              </a>
            )
          )}
        </div>
      )}
      <Listen key={l.id} chunks={script} what={trial ? 'this study' : 'this listing'} />

      {l.summary &&
        (trial ? (
          <section aria-labelledby="study-says">
            <h2 id="study-says" data-read="study-says">
              What the study says
            </h2>
            <p className="study-note" data-read="study-note">
              These are the study's own words. We don't recommend studies. Talk with your doctor before joining one.
            </p>
            <blockquote className="quote">
              <p>{summary}</p>
            </blockquote>
          </section>
        ) : (
          <p className="lead">{summary}</p>
        ))}

      <div className="summary listing-summary">
        <dl>
          {types && <Row label="Who it's for" read="types">{types}</Row>}
          <Row label="How" read="how">
            {formatsText(l.formats)}
          </Row>
          {l.hours && (
            <Row label="When" read="hours">
              {l.hours}
            </Row>
          )}
          {l.phone && (
            <Row label="Phone" read="phone">
              <a href={telHref(l.phone)}>{l.phone}</a>
            </Row>
          )}
          {address && (
            <Row label="Where" read="address">
              {address}
              {directions && (
                <>
                  <br />
                  <a href={directions} target="_blank" rel="noopener noreferrer">
                    Directions<span className="visually-hidden"> (opens maps)</span>
                  </a>
                </>
              )}
            </Row>
          )}
          {!address && directions && (
            <Row label="Where">
              <a href={directions} target="_blank" rel="noopener noreferrer">
                Directions<span className="visually-hidden"> (opens maps)</span>
              </a>
            </Row>
          )}
          {l.county && <Row label="County">{l.county} County</Row>}
          {website && (
            <Row label="Website">
              <a href={website} target="_blank" rel="noopener noreferrer">
                {hostOf(website)}
                <span className="visually-hidden"> (opens a new tab)</span>
              </a>
            </Row>
          )}
          {l.email && (
            <Row label="Email">
              <a href={`mailto:${l.email}`}>{l.email}</a>
            </Row>
          )}
          {l.ownership && <Row label="Run by">{OWNERSHIP_LABELS[l.ownership]}</Row>}
          {l.disclosure && <Row label="Good to know">{l.disclosure}</Row>}
        </dl>
      </div>

      <div className="inset">
        <p>
          We list services to help you find them. We don't give legal or medical advice, and we don't recommend one
          service over another.
        </p>
      </div>

      <section className="about-listing" aria-labelledby="about-listing">
        <h2 id="about-listing">About this listing</h2>
        <p data-read="source">
          Source:{' '}
          {recordUrl ? (
            <a href={recordUrl} target="_blank" rel="noopener noreferrer">
              {l.source.name}
            </a>
          ) : (
            l.source.name
          )}
        </p>
        <p data-read="checked">{checked ? `Last checked ${checked}.` : 'Not checked yet.'}</p>
        <ReportProblem listingId={l.id} />
      </section>
    </>
  )
}

function Row({ label, read, children }: { label: string; read?: string; children: ReactNode }) {
  return (
    <div className="summary-row" data-read={read}>
      <dt>{label}</dt>
      <dd>{children}</dd>
    </div>
  )
}

function ExternalIcon() {
  return (
    <svg
      width="20"
      height="20"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2.5"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d="M14 4h6v6" />
      <path d="M20 4 10 14" />
      <path d="M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5" />
    </svg>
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
