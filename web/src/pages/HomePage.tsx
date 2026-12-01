import { useMemo } from 'react'
import { Link } from 'react-router'
import { QuickSearch } from '../components/QuickSearch'
import { Listen } from '../listen/Listen'
import { questionsScript } from '../listen/script'
import { STAGES, needBySlug } from '../needs'
import { hasListings, useCategoryCounts } from '../useCategoryCounts'

const INTRO = [
  "You don't have to figure this out alone.",
  'Free, checked help for families living with dementia in Central Ohio.',
  'Choose a question to see help near you, by phone and online.',
] as const

/** The home page asks the family's questions, grouped from "right now" to "from anywhere". */
export function HomePage() {
  // Questions with nothing to show yet are left out; if the counts can't load, every question shows.
  const counts = useCategoryCounts()
  const stages = useMemo(
    () =>
      STAGES.map((stage) => ({
        ...stage,
        id: `stage-${slug(stage.title)}`,
        needs: stage.needs.map((s) => needBySlug(s)!).filter((need) => hasListings(need, counts)),
      })).filter((stage) => stage.needs.length > 0),
    [counts],
  )
  // Read aloud only the questions on screen.
  const script = useMemo(
    () =>
      questionsScript(
        INTRO,
        stages.map((stage) => ({
          id: stage.id,
          title: stage.title,
          questions: stage.needs.map((need) => ({ id: `q-${need.slug}`, question: need.question, hint: need.hint })),
        })),
      ),
    [stages],
  )
  return (
    <>
      <div className="hero">
        <h1 data-read="intro-0">{INTRO[0]}</h1>
        <p className="lead" data-read="intro-1">
          {INTRO[1]}
        </p>
      </div>
      <QuickSearch />
      <p data-read="intro-2">{INTRO[2]}</p>
      <Listen chunks={script} what="the questions on this page" />
      {stages.map((stage) => (
        <section key={stage.title} aria-labelledby={stage.id}>
          <h2 className="stage" id={stage.id} data-read={stage.id}>
            <span className="blaze" aria-hidden="true" />
            {stage.title}
          </h2>
          <ul className="questions">
            {stage.needs.map((need) => (
              <li key={need.slug}>
                <Link to={`/help/${need.slug}`} data-read={`q-${need.slug}`}>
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
