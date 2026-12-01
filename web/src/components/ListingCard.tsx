import { Link } from 'react-router'
import type { Listing } from '../directory'
import { formatsText, miles, shortDate, telHref } from '../format'

/** One listing in a list: name, what it is, how far, and when we last checked it. */
export function ListingCard({
  listing,
  trial = false,
  level = 3,
}: {
  listing: Listing
  trial?: boolean
  /** The heading level of the name: 4 when the list has its own headings ("For Lewy body dementia"). */
  level?: 3 | 4
}) {
  const Name = `h${level}` as const
  const distance = miles(listing.distanceMiles)
  const checked = shortDate(listing.lastVerifiedAt)
  return (
    <li className="card">
      <Name>
        <Link to={`/listing/${listing.id}`}>{listing.name}</Link>
      </Name>
      {listing.summary &&
        (trial ? (
          <p>
            <span className="muted">The study says: </span>
            {clip(listing.summary)}
          </p>
        ) : (
          <p>{clip(listing.summary)}</p>
        ))}
      <p className="stamp">
        {distance && <b>{distance}</b>}
        {!distance && listing.city && <b>{listing.city}</b>}
        <span>{formatsText(listing.formats)}</span>
        {listing.phone && !trial && (
          <a href={telHref(listing.phone)} aria-label={`Call ${listing.name}: ${listing.phone}`}>
            {listing.phone}
          </a>
        )}
        {checked && <span>Checked {checked}</span>}
        {listing.mayBeOutOfDate && <span>May be out of date</span>}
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
