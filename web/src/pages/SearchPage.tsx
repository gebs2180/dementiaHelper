import { Results } from '../components/Results'
import { useFilters } from '../filters'
import { BackLink } from '../ui'
import { useCategoryCounts } from '../useCategoryCounts'

/** Search every kind of help by name or words, near a ZIP code or in a county. */
export function SearchPage() {
  const counts = useCategoryCounts()
  const { q, place } = useFilters()
  // The heading says what this list is, so the tab and a screen reader do too.
  const where = place.zip ? `near ${place.zip}` : place.county ? `in ${place.county} County` : ''
  const title = q ? `Results for “${q}”${where ? ` ${where}` : ''}` : where ? `Help ${where}` : 'Find help'
  return (
    <>
      <BackLink />
      {(q || where) && <span className="caption">Search</span>}
      <h1>{title}</h1>
      <p className="lead">Search every listing by its name, words that describe it, a ZIP code or a county.</p>
      <Results categories={[]} helpTypes={counts && counts.filter((c) => c.local + c.national > 0)} />
    </>
  )
}
