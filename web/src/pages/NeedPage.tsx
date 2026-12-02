import { Link, useParams } from 'react-router'
import { useFilters } from '../filters'
import { Results } from '../components/Results'
import { needBySlug } from '../needs'
import { BackLink, NotFound } from '../ui'
import { categoriesWithListings, useCategoryCounts } from '../useCategoryCounts'

/** One of the home page's questions: help nearby (by ZIP or county), then help by phone and online from anywhere. */
export function NeedPage() {
  const { need: slug } = useParams()
  const need = needBySlug(slug)
  const counts = useCategoryCounts()
  const { place } = useFilters()
  if (!need) return <NotFound />
  const helpTypes = categoriesWithListings(need, counts)

  return (
    <>
      <BackLink />
      {/* The place goes in the heading, so the tab and a screen reader say what this list is: "Support groups near 43215". */}
      {!need.nationalOnly && (place.zip || place.county) ? (
        <>
          <span className="caption">{need.title}</span>
          <h1>
            {need.title} {place.zip ? `near ${place.zip}` : `in ${place.county} County`}
          </h1>
        </>
      ) : (
        <h1>{need.title}</h1>
      )}
      <p className="lead">{need.intro}</p>
      {helpTypes?.length === 0 ? (
        <p>
          We don't have listings for this yet. Try <Link to="/help/phone-online">help by phone and online</Link>, or
          call the helpline at the bottom of the screen.
        </p>
      ) : (
        <Results
          key={need.slug}
          categories={need.categories}
          helpTypes={need.nationalOnly || need.categories.length > 1 ? helpTypes : null}
          nationalOnly={need.nationalOnly}
          trials={need.trials}
        />
      )}
    </>
  )
}
