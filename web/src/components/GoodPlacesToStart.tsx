import { useMemo } from 'react'
import { Link } from 'react-router'
import type { Highlight } from '../directory'
import { FORMAT_LABELS, shortDate, telHref } from '../format'
import { Listen } from '../listen/Listen'
import { START_INTRO, START_TITLE, highlightsScript } from '../listen/script'

/**
 * "Good places to start" (Zach, 2026-12-02): up to three services an admin chose for this topic, whose job is pointing
 * families to other help, each with the reason it is here. Above the full list on page 1 only; nothing at all when
 * there are none. The full list below is unchanged and still includes them.
 */
export function GoodPlacesToStart({ highlights }: { highlights: readonly Highlight[] }) {
  const script = useMemo(() => highlightsScript(highlights), [highlights])
  if (highlights.length === 0) return null
  return (
    <section className="start" aria-labelledby="start-title">
      <h2 id="start-title" data-read="start-title">
        {START_TITLE}
      </h2>
      <p data-read="start-intro">{START_INTRO}</p>
      <Listen chunks={script} what="good places to start" />
      <ul className="start-list">
        {highlights.map(({ listing: l, reason }, i) => {
          const checked = shortDate(l.lastVerifiedAt)
          return (
            <li key={l.id} className="card start-card">
              <h3 data-read={`start-${i}-name`}>
                <Link to={`/listing/${l.id}`}>{l.name}</Link>
              </h3>
              <p className="start-reason" data-read={`start-${i}-reason`}>
                {reason}
              </p>
              {l.formats.length > 0 && (
                <ul className="tags" aria-label="How" data-read={`start-${i}-how`}>
                  {l.formats.map((f) => (
                    <li key={f} className="tag">
                      {FORMAT_LABELS[f]}
                    </li>
                  ))}
                </ul>
              )}
              <p className="meta">
                {l.phone && l.type !== 'TRIAL' && (
                  <a
                    href={telHref(l.phone)}
                    aria-label={`Call ${l.name}: ${l.phone}`}
                    data-read={`start-${i}-phone`}
                  >
                    {l.phone}
                  </a>
                )}
                {checked && <span>Last checked {checked}</span>}
              </p>
            </li>
          )
        })}
      </ul>
    </section>
  )
}
