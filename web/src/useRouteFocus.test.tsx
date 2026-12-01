import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useEffect, useState } from 'react'
import { Link, MemoryRouter, Route, Routes, useNavigate } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useRouteFocus } from './useRouteFocus'

function Shell({ children }: { children: React.ReactNode }) {
  useRouteFocus()
  return <main>{children}</main>
}

/** A page whose heading comes with its data, like most of ours. */
function Slow() {
  const [ready, setReady] = useState(false)
  useEffect(() => void setTimeout(() => setReady(true), 0), [])
  return ready ? <h1>Support groups</h1> : <p>Loading…</p>
}

function First() {
  const navigate = useNavigate()
  return (
    <>
      <h1>List</h1>
      <Link to="/card">Open</Link>
      <button onClick={() => navigate(-1)}>Back</button>
      <button onClick={() => navigate('/?miles=10', { replace: true })}>Within 10 miles</button>
    </>
  )
}

function renderApp() {
  render(
    <MemoryRouter initialEntries={['/']}>
      <Shell>
        <Routes>
          <Route path="/" element={<First />} />
          <Route path="/card" element={<Slow />} />
          <Route path="/other" element={<First />} />
        </Routes>
      </Shell>
    </MemoryRouter>,
  )
}

describe('useRouteFocus', () => {
  const scrollTo = vi.fn()
  beforeEach(() => {
    scrollTo.mockReset()
    vi.stubGlobal('scrollTo', scrollTo)
  })

  it('names the tab on first load without moving focus or scroll', async () => {
    renderApp()
    await waitFor(() => expect(document.title).toBe('List · Trailmark Care'))
    expect(scrollTo).not.toHaveBeenCalled()
    expect(document.body).toHaveFocus()
  })

  it('starts a new page at the top, focused on a heading that arrives late, and names the tab after it', async () => {
    const user = userEvent.setup()
    renderApp()
    await user.click(screen.getByRole('link', { name: 'Open' }))
    expect(await screen.findByRole('heading', { name: 'Support groups' })).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('heading', { name: 'Support groups' })).toHaveFocus())
    expect(document.title).toBe('Support groups · Trailmark Care')
    expect(scrollTo).toHaveBeenCalledWith(0, 0)
  })

  it('leaves focus and scroll alone when only the search changes, like a filter on the same page', async () => {
    const user = userEvent.setup()
    renderApp()
    const filter = screen.getByRole('button', { name: 'Within 10 miles' })
    await user.click(filter)
    expect(filter).toHaveFocus()
    expect(scrollTo).not.toHaveBeenCalled()
  })
})
