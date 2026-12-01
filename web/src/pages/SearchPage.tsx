import { Link } from 'react-router'
import { Results } from '../components/Results'
import { useCategoryCounts } from '../useCategoryCounts'

/** Search every kind of help by name or words, near a ZIP code or in a county. */
export function SearchPage() {
  const counts = useCategoryCounts()
  return (
    <>
      <p className="breadcrumb">
        <Link to="/">← All questions</Link>
      </p>
      <h1>Find help by name</h1>
      <p className="lead">Search every listing by its name or words that describe it.</p>
      <Results categories={[]} helpTypes={counts && counts.filter((c) => c.local + c.national > 0)} />
    </>
  )
}
