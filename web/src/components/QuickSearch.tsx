import { useId, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'

/** The home page's name search: it opens the search page with the words in the address bar. */
export function QuickSearch() {
  const [q, setQ] = useState('')
  const navigate = useNavigate()
  const id = useId()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const words = q.trim()
    navigate(words ? `/search?${new URLSearchParams({ q: words })}` : '/search')
  }
  return (
    <form className="place-search" onSubmit={submit} role="search" aria-label="Find help by name">
      <div className="name-field">
        <label htmlFor={id}>Know the name? Search for it</label>
        <input
          id={id}
          name="q"
          type="search"
          autoComplete="off"
          maxLength={100}
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
      </div>
      <button type="submit">Search</button>
    </form>
  )
}
