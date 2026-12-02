import { useMemo } from 'react'
import { Link } from 'react-router'
import { QuickSearch } from '../components/QuickSearch'
import { Listen } from '../listen/Listen'
import { questionsScript } from '../listen/script'
import { NEEDS } from '../needs'
import { ChevronRight } from '../ui'
import { hasListings, useCategoryCounts } from '../useCategoryCounts'

const INTRO = [
  'Find dementia help near Columbus',
  'Support groups, helplines, care at home and legal help for people living with dementia and their families.',
  "Free to use. No sign-in. We don't store anything about you.",
] as const

const NEEDS_TITLE = 'What do you need help with?'

/** The home page: a search, then the kinds of help as one list of rows. */
export function HomePage() {
  // Kinds of help with nothing to show yet are left out; if the counts can't load, every one shows.
  const counts = useCategoryCounts()
  const needs = useMemo(() => NEEDS.filter((need) => hasListings(need, counts)), [counts])
  // Read aloud only what is on screen.
  const script = useMemo(
    () =>
      questionsScript(INTRO, [
        {
          id: 'needs-title',
          title: NEEDS_TITLE,
          questions: needs.map((need) => ({ id: `q-${need.slug}`, question: need.title, hint: need.hint })),
        },
      ]),
    [needs],
  )
  return (
    <div className="home">
      <div className="home-intro">
        <h1 data-read="intro-0">{INTRO[0]}</h1>
        <p className="lead" data-read="intro-1">
          {INTRO[1]}
        </p>
        <p className="secondary-text" data-read="intro-2">
          {INTRO[2]}
        </p>
        <Listen chunks={script} what="this page" showWhat />
      </div>
      <QuickSearch />
      <nav className="needs" aria-labelledby="needs-title">
        <h2 id="needs-title" data-read="needs-title">
          {NEEDS_TITLE}
        </h2>
        <ul>
          {needs.map((need) => (
            <li key={need.slug}>
              <Link to={`/help/${need.slug}`} data-read={`q-${need.slug}`}>
                <span>
                  <span className="need-title">{need.title}</span>
                  <span className="need-hint">{need.hint}</span>
                </span>
                <ChevronRight size={20} />
              </Link>
            </li>
          ))}
        </ul>
      </nav>
    </div>
  )
}
