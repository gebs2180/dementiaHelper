import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import App from '../App'
import { respond } from '../test/auth0'
import { bodyOf, listing, stubApi } from '../test/fixtures'

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

describe('home page', () => {
  it('starts from the family’s questions', () => {
    renderAt('/')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent("You don't have to figure this out alone.")
    expect(screen.getByRole('link', { name: /support group/i })).toHaveAttribute('href', '/help/support-groups')
    expect(screen.getByRole('link', { name: /About Trailmark Care|How we check/i })).toBeInTheDocument()
  })
})

describe('need page', () => {
  it('merges the searches for a need with several categories, nearest first, without repeats', async () => {
    const shared = listing({ id: 'a', name: 'Test Care Agency', distanceMiles: 4.2 })
    const fetchMock = stubApi({
      'GET /api/public/resources?category=care_consultation': {
        local: [shared, listing({ id: 'b', name: 'Test Far Program', distanceMiles: 9 })],
        national: [listing({ id: 'n', name: 'Test National Line', market: null, formats: ['PHONE'] })],
      },
      'GET /api/public/resources?category=home_care': {
        local: [shared, listing({ id: 'c', name: 'Test Near Helper', distanceMiles: 1.5 })],
        national: [],
      },
    })
    renderAt('/help/help-at-home?zip=43215')

    const local = await screen.findByRole('region', { name: 'Nearest to 43215' })
    const names = within(local)
      .getAllByRole('heading', { level: 3 })
      .map((h) => h.textContent)
    expect(names).toEqual(['Test Near Helper', 'Test Care Agency', 'Test Far Program'])
    expect(within(screen.getByRole('region', { name: /By phone or online/ })).getByText('Test National Line')).toBeInTheDocument()
    // The ZIP goes only into the search request, never anywhere else.
    expect(fetchMock.mock.calls.every(([url]) => String(url).includes('postalCode=43215'))).toBe(true)
    expect(screen.getByRole('textbox', { name: /ZIP/ })).toHaveValue('43215')
  })

  it('says so when the ZIP code is not one we know', async () => {
    stubApi({
      'GET /api/public/resources': () =>
        respond(400, { detail: "We don't know that ZIP code. Try a nearby one or pick a county.", code: 'UNKNOWN_POSTAL_CODE' }),
    })
    renderAt('/help/support-groups?zip=99999')
    expect(await screen.findByRole('alert')).toHaveTextContent("We don't know that ZIP code")
  })

  it('checks the ZIP code before searching', async () => {
    const user = userEvent.setup()
    stubApi({ 'GET /api/public/resources': { local: [], national: [] } })
    renderAt('/help/support-groups')
    await user.type(await screen.findByRole('textbox', { name: /ZIP/ }), '432')
    await user.click(screen.getByRole('button', { name: 'Search' }))
    expect(screen.getByRole('alert')).toHaveTextContent('A ZIP code has 5 numbers, like 43215.')
  })

  it('shows a page-not-found for a need that does not exist', () => {
    renderAt('/help/nothing-here')
    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  })
})

describe('listing page', () => {
  it('shows how to reach it, its source and when we last checked it', async () => {
    stubApi({ 'GET /api/public/resources/x1': listing({ id: 'x1' }) })
    renderAt('/listing/x1')
    expect(await screen.findByRole('heading', { level: 1, name: 'Test Support Group' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Call/ })).toHaveAttribute('href', 'tel:+16145550100')
    expect(screen.getByRole('link', { name: /Directions/ })).toBeInTheDocument()
    expect(screen.getByText(/Last checked November 2, 2026/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Test Source' })).toHaveAttribute('href', 'https://example.org/source')
    expect(screen.getByText('A nonprofit')).toBeInTheDocument()
  })

  it('warns when a listing may be out of date', async () => {
    stubApi({ 'GET /api/public/resources/x1': listing({ id: 'x1', mayBeOutOfDate: true }) })
    renderAt('/listing/x1')
    expect(await screen.findByText('This listing may be out of date.')).toBeInTheDocument()
  })

  it('shows a trial’s own words, with no advice of ours', async () => {
    stubApi({
      'GET /api/public/resources/t1': listing({
        id: 't1',
        type: 'TRIAL',
        name: 'Test Study',
        summary: 'Test study description from the registry.',
        categories: [{ code: 'clinical_trial', label: 'Research studies' }],
      }),
    })
    renderAt('/listing/t1')
    expect(await screen.findByRole('heading', { name: 'What the study says' })).toBeInTheDocument()
    expect(screen.getByText('Test study description from the registry.')).toBeInTheDocument()
  })

  it('takes a problem report without asking who you are', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/public/resources/x1': listing({ id: 'x1' }),
      'POST /api/public/resources/x1/reports': () => respond(204),
    })
    renderAt('/listing/x1')
    await user.click(await screen.findByRole('button', { name: 'Report a problem' }))
    await user.selectOptions(screen.getByRole('combobox', { name: 'What is wrong?' }), 'WRONG_PHONE')
    await user.type(screen.getByRole('textbox', { name: /Tell us more/ }), 'Test: the number rings out.')
    await user.click(screen.getByRole('button', { name: 'Send report' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Thank you. Our team will check this listing.')
    const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
    expect(bodyOf(post)).toEqual({ reason: 'WRONG_PHONE', details: 'Test: the number rings out.' })
  })

  it('explains when too many reports were sent', async () => {
    const user = userEvent.setup()
    stubApi({
      'GET /api/public/resources/x1': listing({ id: 'x1' }),
      'POST /api/public/resources/x1/reports': () => respond(429, { detail: 'Too many reports. Try again later.', code: 'RATE_LIMITED' }),
    })
    renderAt('/listing/x1')
    await user.click(await screen.findByRole('button', { name: 'Report a problem' }))
    await user.click(screen.getByRole('button', { name: 'Send report' }))
    await waitFor(() => expect(screen.getByRole('alert')).toBeInTheDocument())
  })

  it('shows page-not-found for a listing that is gone', async () => {
    stubApi({ 'GET /api/public/resources/gone': () => respond(404, { detail: 'Not found' }) })
    renderAt('/listing/gone')
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  })
})

describe('about page', () => {
  it('says what we keep and what we don’t', () => {
    renderAt('/about')
    expect(screen.getByRole('heading', { name: 'Your privacy' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: "What we don't do" })).toBeInTheDocument()
  })
})
