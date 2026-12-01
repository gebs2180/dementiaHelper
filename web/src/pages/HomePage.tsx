import { Link } from 'react-router'
import { Listen } from '../listen/Listen'
import { questionsScript } from '../listen/script'
import { STAGES, needBySlug } from '../needs'

const INTRO = [
  "You don't have to figure this out alone.",
  'Free, checked help for families living with dementia in Central Ohio.',
  'Choose a question to see help near you, by phone and online.',
] as const

const SCRIPT = questionsScript(
  INTRO,
  STAGES.map((stage) => ({
    id: `stage-${slug(stage.title)}`,
    title: stage.title,
    questions: stage.needs.map((s) => {
      const need = needBySlug(s)!
      return { id: `q-${need.slug}`, question: need.question, hint: need.hint }
    }),
  })),
)

/** The home page asks the family's questions, grouped from "right now" to "from anywhere". */
export function HomePage() {
  return (
    <>
      <div className="hero">
        <h1 data-read="intro-0">{INTRO[0]}</h1>
        <p className="lead" data-read="intro-1">
          {INTRO[1]}
        </p>
      </div>
      <p data-read="intro-2">{INTRO[2]}</p>
      <Listen chunks={SCRIPT} what="the questions on this page" />
      {STAGES.map((stage) => (
        <section key={stage.title} aria-labelledby={`stage-${slug(stage.title)}`}>
          <h2 className="stage" id={`stage-${slug(stage.title)}`} data-read={`stage-${slug(stage.title)}`}>
            <span className="blaze" aria-hidden="true" />
            {stage.title}
          </h2>
          <ul className="questions">
            {stage.needs.map((s) => {
              const need = needBySlug(s)!
              return (
                <li key={need.slug}>
                  <Link to={`/help/${need.slug}`} data-read={`q-${need.slug}`}>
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
