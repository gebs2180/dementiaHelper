import { Link } from 'react-router'
import { QuickSearch } from '../components/QuickSearch'
import { STAGES, needBySlug } from '../needs'
import { hasListings, useCategoryCounts } from '../useCategoryCounts'

/** The home page asks the family's questions, grouped from "right now" to "from anywhere". */
export function HomePage() {
  // Questions with nothing to show yet are left out; if the counts can't load, every question shows.
  const counts = useCategoryCounts()
  const stages = STAGES.map((stage) => ({
    ...stage,
    needs: stage.needs.map((s) => needBySlug(s)!).filter((need) => hasListings(need, counts)),
  })).filter((stage) => stage.needs.length > 0)
  return (
    <>
      <div className="hero">
        <h1>You don't have to figure this out alone.</h1>
        <p className="lead">Free, checked help for families living with dementia in Central Ohio.</p>
      </div>
      <QuickSearch />
      <p>Or choose a question to see help near you, by phone and online.</p>
      {stages.map((stage) => (
        <section key={stage.title} aria-labelledby={`stage-${slug(stage.title)}`}>
          <h2 className="stage" id={`stage-${slug(stage.title)}`}>
            <span className="blaze" aria-hidden="true" />
            {stage.title}
          </h2>
          <ul className="questions">
            {stage.needs.map((need) => (
              <li key={need.slug}>
                <Link to={`/help/${need.slug}`}>
                  {need.question}
                  <small>{need.hint}</small>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      ))}
    </>
  )
}

function slug(text: string) {
  return text.toLowerCase().replace(/[^a-z]+/g, '-')
}
