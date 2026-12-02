import { Link } from 'react-router'
import type { Listing } from '../directory'
import { FORMAT_LABELS, miles, shortDate, telHref } from '../format'

/**
 * One listing in a list: name, how to get the help, a short summary, how far, and when we last checked it. Listings
 * just for the chosen kind of dementia (`forType`) get a green edge and a tag saying so.
 */
export function ListingCard({
  listing,
  trial = false,
  level = 3,
  forType,
}: {
  listing: Listing
  trial?: boolean
  /** The heading level of the name: 4 when the list has its own headings ("For Lewy body dementia"). */
  level?: 3 | 4
  forType?: string
}) {
  const Name = `h${level}` as const
  const distance = miles(listing.distanceMiles)
  const checked = shortDate(listing.lastVerifiedAt)
  return (
    <li className={forType ? 'card for-type' : 'card'}>
      <Name>
        <Link to={`/listing/${listing.id}`}>{listing.name}</Link>
      </Name>
      {(forType || listing.formats.length > 0 || listing.mayBeOutOfDate) && (
        <ul className="tags" aria-label="How">
          {forType && <li className="tag type">{forType}</li>}
          {listing.formats.map((f) => (
            <li key={f} className="tag">
              {FORMAT_LABELS[f]}
            </li>
          ))}
          {listing.mayBeOutOfDate && <li className="tag warn">May be out of date</li>}
        </ul>
      )}
      {listing.summary &&
        (trial ? (
          <p className="summary-text">
            <span className="muted">The study says: </span>
            {clip(listing.summary)}
          </p>
        ) : (
          <p className="summary-text">{clip(listing.summary)}</p>
        ))}
      <p className="meta">
        {distance && <b>{distance}</b>}
        {!distance && listing.city && <b>{listing.city}</b>}
        {listing.phone && !trial && (
          <a href={telHref(listing.phone)} aria-label={`Call ${listing.name}: ${listing.phone}`}>
            {listing.phone}
          </a>
        )}
        {checked && <span>Last checked {checked}</span>}
      </p>
    </li>
  )
}

/** Long source text is cut at a word on the list; the listing page shows all of it. */
function clip(text: string, max = 220) {
  if (text.length <= max) return text
  const cut = text.slice(0, max)
  return `${cut.slice(0, cut.lastIndexOf(' ') > 0 ? cut.lastIndexOf(' ') : max)}…`
}
