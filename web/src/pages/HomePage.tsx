import { Link } from 'react-router'
import { STAGES, needBySlug } from '../needs'

/** The home page asks the family's questions, grouped from "right now" to "from anywhere". */
export function HomePage() {
  return (
    <>
      <div className="hero">
        <h1>You don't have to figure this out alone.</h1>
        <p className="lead">Free, checked help for families living with dementia in Central Ohio.</p>
      </div>
      <p>Choose a question to see help near you, by phone and online.</p>
      {STAGES.map((stage) => (
        <section key={stage.title} aria-labelledby={`stage-${slug(stage.title)}`}>
          <h2 className="stage" id={`stage-${slug(stage.title)}`}>
            <span className="blaze" aria-hidden="true" />
            {stage.title}
          </h2>
          <ul className="questions">
            {stage.needs.map((s) => {
              const need = needBySlug(s)!
              return (
                <li key={need.slug}>
                  <Link to={`/help/${need.slug}`}>
                    {need.question}
                    <small>{need.hint}</small>
                  </Link>
                </li>
              )
            })}
          </ul>
        </section>
      ))}
    </>
  )
}

function slug(text: string) {
  return text.toLowerCase().replace(/[^a-z]+/g, '-')
}
