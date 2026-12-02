import { useId, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { COUNTIES } from '../needs'

/**
 * What the home page's one search box means: five numbers are a ZIP code, a county around Columbus ("Franklin" or
 * "Franklin County") is that county, and anything else is a name or words.
 */
function quickSearchParams(text: string): URLSearchParams {
  const words = text.trim().replace(/\s+/g, ' ')
  if (/^\d{5}$/.test(words)) return new URLSearchParams({ zip: words })
  const county = COUNTIES.find((c) => words.toLowerCase().replace(/ county$/, '') === c.toLowerCase())
  if (county) return new URLSearchParams({ county })
  return words ? new URLSearchParams({ q: words }) : new URLSearchParams()
}

/** The home page's search: it opens the search page with what was typed in the address bar. */
export function QuickSearch() {
  const [text, setText] = useState('')
  const navigate = useNavigate()
  const id = useId()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const params = quickSearchParams(text)
    navigate(params.size ? `/search?${params}` : '/search')
  }
  return (
    <form className="quick-search" onSubmit={submit} role="search" aria-label="Find help">
      <label htmlFor={id}>Search by name, ZIP code or county</label>
      <span id={`${id}-hint`} className="hint">
        For example, 43215 or Franklin
      </span>
      <div className="search-row">
        <input
          id={id}
          name="q"
          type="search"
          autoComplete="off"
          maxLength={100}
          value={text}
          onChange={(e) => setText(e.target.value)}
          aria-describedby={`${id}-hint`}
        />
        <button type="submit" aria-label="Search">
          <svg
            width="24"
            height="24"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2.5"
            strokeLinecap="round"
            aria-hidden="true"
            focusable="false"
          >
            <circle cx="10.5" cy="10.5" r="6.5" />
            <path d="m16 16 5 5" />
          </svg>
        </button>
      </div>
    </form>
  )
}
