import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { describe, expect, it } from 'vitest'
import App from '../App'
import { respond } from '../test/auth0'
import type { Highlight, Listing } from '../directory'
import { axeViolations } from '../test/axe'
import { bodyOf, listing, stubApi } from '../test/fixtures'

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

const COUNTS = [
  { code: 'support_group', label: 'Support groups', local: 3, national: 1 },
  { code: 'care_consultation', label: 'Care consultation', local: 2, national: 0 },
  { code: 'home_care', label: 'Home care', local: 40, national: 0 },
]

function page(
  local: Listing[],
  localTotal = local.length,
  national: Listing[] = [],
  localForType = 0,
  highlights: Highlight[] = [],
) {
  return { local, localTotal, localForType, national, highlights }
}

/** Shows the address bar, so a test can check what Back would come back to. */
function Address() {
  const { pathname, search } = useLocation()
  return <output data-testid="address">{pathname + search}</output>
}

function renderWithAddress(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
      <Address />
    </MemoryRouter>,
  )
}

describe('home page', () => {
  it('starts from the family’s questions', () => {
    stubApi({ 'GET /api/public/category-counts': COUNTS })
    renderAt('/')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Find dementia help near Columbus')
    expect(screen.getByRole('link', { name: /support group/i })).toHaveAttribute('href', '/help/support-groups')
    expect(screen.getByRole('link', { name: /About Trailmark Care|How we check/i })).toBeInTheDocument()
  })

  it('leaves out questions with nothing to show yet, and keeps phone and online help when it has some', async () => {
    stubApi({ 'GET /api/public/category-counts': COUNTS })
    renderAt('/')
    await waitFor(() => expect(screen.queryByRole('link', { name: /Legal help/ })).not.toBeInTheDocument())
    expect(screen.getByRole('link', { name: /Help at home/ })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Help by phone and online/ })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Learning and research' })).not.toBeInTheDocument()
  })

  it('has no accessibility problems axe can find', async () => {
    stubApi({ 'GET /api/public/category-counts': COUNTS })
    renderAt('/')
    await waitFor(() => expect(screen.queryByRole('link', { name: /Legal help/ })).not.toBeInTheDocument())
    expect(await axeViolations()).toEqual([])
  })

  it('shows every question if the counts can’t load', async () => {
    const fetchMock = stubApi({ 'GET /api/public/category-counts': () => respond(500, { detail: 'Test failure' }) })
    renderAt('/')
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    expect(screen.getByRole('link', { name: /Legal help/ })).toBeInTheDocument()
  })

  it('searches by name from the home page', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page([listing({ id: 'p', name: 'Test Pro Helpers' })]),
    })
    renderWithAddress('/')
    await user.type(screen.getByRole('searchbox', { name: /Search by name/ }), 'pro help')
    await user.click(screen.getByRole('button', { name: 'Search' }))
    expect(await screen.findByRole('heading', { level: 3, name: 'Test Pro Helpers' })).toBeInTheDocument()
    expect(screen.getByTestId('address')).toHaveTextContent('/search?q=pro+help')
    const search = fetchMock.mock.calls.map(([url]) => String(url)).find((u) => u.includes('/resources?'))!
    expect(new URL(search, 'http://localhost').searchParams.get('q')).toBe('pro help')
  })

  it('treats five numbers as a ZIP code and a county name as a county', async () => {
    const user = userEvent.setup()
    stubApi({ 'GET /api/public/category-counts': COUNTS, 'GET /api/public/resources': page([]) })
    renderWithAddress('/')
    await user.type(screen.getByRole('searchbox', { name: /Search by name/ }), '43215')
    await user.click(screen.getByRole('button', { name: 'Search' }))
    expect(screen.getByTestId('address')).toHaveTextContent('/search?zip=43215')
    expect(await screen.findByRole('heading', { level: 1, name: 'Help near 43215' })).toBeInTheDocument()
  })

  it('opens a county search from the home page', async () => {
    const user = userEvent.setup()
    stubApi({ 'GET /api/public/category-counts': COUNTS, 'GET /api/public/resources': page([]) })
    renderWithAddress('/')
    await user.type(screen.getByRole('searchbox', { name: /Search by name/ }), 'franklin county')
    await user.click(screen.getByRole('button', { name: 'Search' }))
    expect(screen.getByTestId('address')).toHaveTextContent('/search?county=Franklin')
  })
})

describe('search page', () => {
  it('finds listings by name and has no accessibility problems axe can find', async () => {
    const fetchMock = stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page([listing({ id: 'p', name: 'Test Pro Helpers' })]),
    })
    const user = userEvent.setup()
    renderAt('/search?q=pro')
    expect(await screen.findByRole('heading', { level: 1, name: 'Results for “pro”' })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { level: 3, name: 'Test Pro Helpers' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Change name or words' }))
    expect(screen.getByRole('searchbox', { name: /Name or words/ })).toHaveValue('pro')
    const search = fetchMock.mock.calls.map(([url]) => String(url)).find((u) => u.includes('/resources?'))!
    expect(new URL(search, 'http://localhost').searchParams.getAll('category')).toEqual([])
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Type of help' })).toBeInTheDocument())
    expect(await axeViolations()).toEqual([])
  })

  it('shows a research study in its own words, without a call button, even outside the studies page', async () => {
    stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page([
        listing({
          id: 't1',
          type: 'TRIAL',
          name: 'Test Memory Study',
          summary: 'Test study description from the registry.',
          phone: '614-555-0100',
          categories: [{ code: 'clinical_trial', label: 'Research studies' }],
        }),
      ]),
    })
    renderAt('/search?q=memory')
    expect(await screen.findByRole('heading', { level: 3, name: 'Test Memory Study' })).toBeInTheDocument()
    expect(screen.getByText('The study says:')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Call Test Memory Study/ })).not.toBeInTheDocument()
  })
})

describe('need page', () => {
  it('asks once for every category of the need, nearest ten first, and says how many there are', async () => {
    const fetchMock = stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page(
        [
          listing({ id: 'c', name: 'Test Near Helper', distanceMiles: 1.5 }),
          listing({ id: 'a', name: 'Test Care Agency', distanceMiles: 4.2 }),
        ],
        12,
        [listing({ id: 'n', name: 'Test National Line', market: null, formats: ['PHONE'] })],
      ),
    })
    renderAt('/help/help-at-home?zip=43215')

    const local = await screen.findByRole('region', { name: 'Nearest to 43215' })
    const names = within(local)
      .getAllByRole('heading', { level: 3 })
      .map((h) => h.textContent)
    expect(names).toEqual(['Test Near Helper', 'Test Care Agency'])
    expect(within(local).getByRole('status')).toHaveTextContent('We found 12 near 43215. Page 1 of 2.')
    expect(within(screen.getByRole('region', { name: /By phone or online/ })).getByText('Test National Line')).toBeInTheDocument()
    const searches = fetchMock.mock.calls.map(([url]) => String(url)).filter((u) => u.includes('/resources?'))
    expect(searches).toHaveLength(1)
    const params = new URL(searches[0], 'http://localhost').searchParams
    expect(params.getAll('category')).toEqual(['care_consultation', 'home_care'])
    expect(params.get('postalCode')).toBe('43215')
    expect(params.get('radiusMiles')).toBe('25')
    expect(params.get('limit')).toBe('10')
    expect(screen.getByText('Within 25 miles of 43215')).toBeInTheDocument()
    expect(screen.queryByRole('textbox', { name: /ZIP/ })).not.toBeInTheDocument()
  })

  it('sends the filters from the address bar, and a filter change keeps the rest of the search', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page([listing({ id: 'h', name: 'Test Home Health', distanceMiles: 3 })]),
    })
    renderWithAddress('/help/help-at-home?zip=43215&miles=10&cat=home_care')
    await screen.findByRole('heading', { level: 3, name: 'Test Home Health' })
    const change = screen.getByRole('button', { name: 'Change where' })
    expect(change).toHaveAttribute('aria-expanded', 'false')
    await user.click(change)
    expect(change).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getByRole('textbox', { name: /ZIP/ })).toHaveFocus()
    expect(screen.getByRole('combobox', { name: 'How far' })).toHaveValue('10')
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Type of help' })).toHaveValue('home_care'))

    await user.selectOptions(screen.getByRole('combobox', { name: 'Kind of dementia' }), 'ftd')
    await user.selectOptions(screen.getByRole('combobox', { name: 'How to get help' }), 'in-person')
    await waitFor(() =>
      expect(screen.getByTestId('address')).toHaveTextContent(
        '/help/help-at-home?zip=43215&miles=10&cat=home_care&type=ftd&format=in-person',
      ),
    )
    await waitFor(() => {
      const last = new URL(String(fetchMock.mock.calls.at(-1)![0]), 'http://localhost').searchParams
      expect(last.getAll('category')).toEqual(['home_care'])
      expect(last.get('radiusMiles')).toBe('10')
      expect(last.get('dementiaType')).toBe('FTD')
      expect(last.get('format')).toBe('IN_PERSON')
    })
    expect(screen.getByText('Help just for this kind comes first, then help for all kinds.')).toBeInTheDocument()
  })

  it('pages through every result ten at a time, with the page in the address', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': (url: URL) => {
        const offset = Number(url.searchParams.get('offset') ?? 0)
        const n = Math.min(10, 45 - offset)
        return respond(
          200,
          page(
            Array.from({ length: n }, (_, i) =>
              listing({ id: `l${offset + i}`, name: `Test Place ${offset + i}`, distanceMiles: offset + i }),
            ),
            45,
          ),
        )
      },
    })
    renderWithAddress('/help/support-groups?zip=43215')
    await screen.findByRole('link', { name: 'Test Place 0' })
    expect(screen.getByText(/^We found/)).toHaveTextContent('We found 45 near 43215. Page 1 of 5.')
    const pages = screen.getByRole('navigation', { name: 'Pages of results' })
    expect(within(pages).getByRole('link', { name: 'Page 1' })).toHaveAttribute('aria-current', 'page')
    expect(within(pages).queryByRole('link', { name: 'Previous page' })).not.toBeInTheDocument()

    await user.click(within(pages).getByRole('link', { name: 'Next page' }))
    expect(await screen.findByRole('link', { name: 'Test Place 10' })).toBeInTheDocument()
    expect(screen.getByTestId('address')).toHaveTextContent('/help/support-groups?zip=43215&page=2')
    expect(screen.getByRole('heading', { level: 2, name: 'Nearest to 43215' })).toHaveFocus()
    expect(screen.queryByRole('link', { name: 'Test Place 0' })).not.toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Page 5' }))
    expect(await screen.findByRole('link', { name: 'Test Place 44' })).toBeInTheDocument()
    expect(screen.getByText(/^We found/)).toHaveTextContent('Page 5 of 5.')
    expect(screen.queryByRole('link', { name: 'Next page' })).not.toBeInTheDocument()
    const offsets = fetchMock.mock.calls
      .map(([u]) => String(u))
      .filter((u) => u.includes('/resources?'))
      .map((u) => new URL(u, 'http://localhost').searchParams.get('offset'))
    expect(offsets).toEqual([null, '10', '40'])

    // A filter change starts again at page 1, and focus stays on the filter rather than jumping to the heading.
    await user.click(screen.getByRole('button', { name: 'Change how to get help' }))
    const how = screen.getByRole('combobox', { name: 'How to get help' })
    await user.selectOptions(how, 'phone')
    await waitFor(() =>
      expect(screen.getByTestId('address')).toHaveTextContent('/help/support-groups?zip=43215&format=phone'),
    )
    expect(await screen.findByText(/Page 1 of 5\./)).toBeInTheDocument()
    expect(how).toHaveFocus()
  })

  it('opens a shared link at its page, and keeps page numbers short', async () => {
    const fetchMock = stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page([listing({ id: 'p', name: 'Test Page Five' })], 320),
    })
    renderAt('/help/help-at-home?zip=43215&page=5')
    await screen.findByRole('link', { name: 'Test Page Five' })
    const searches = fetchMock.mock.calls.map(([u]) => String(u)).filter((u) => u.includes('/resources?'))
    expect(new URL(searches.at(-1)!, 'http://localhost').searchParams.get('offset')).toBe('40')
    const pages = screen.getByRole('navigation', { name: 'Pages of results' })
    expect(within(pages).getAllByRole('link').map((l) => l.textContent)).toEqual([
      'Previous page',
      '1',
      '4',
      '5',
      '6',
      '32',
      'Next page',
    ])
    expect(within(pages).getByRole('link', { name: 'Previous page' })).toHaveAttribute(
      'href',
      '/help/help-at-home?zip=43215&page=4',
    )
    expect(within(pages).getByRole('link', { name: 'Page 1' })).toHaveAttribute('href', '/help/help-at-home?zip=43215')
  })

  it('puts listings just for the chosen kind of dementia first, under their own heading', async () => {
    stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page(
        [
          listing({ id: 'lbd', name: 'Test LBD Group', dementiaTypes: ['LEWY_BODY'] }),
          listing({ id: 'all', name: 'Test General Group' }),
        ],
        2,
        [
          listing({ id: 'n-lbd', name: 'Test LBD Line', market: null, dementiaTypes: ['LEWY_BODY'] }),
          listing({ id: 'n-all', name: 'Test General Line', market: null }),
        ],
        1,
      ),
    })
    renderAt('/help/support-groups?type=lewy-body')
    await screen.findByRole('link', { name: 'Test LBD Group' })
    expect(screen.getByRole('status')).toHaveTextContent('We found 2 in Central Ohio. 1 is just for Lewy body dementia.')
    const local = screen.getByRole('region', { name: 'Help in Central Ohio' })
    expect(
      within(local)
        .getAllByRole('heading')
        .map((h) => `${h.tagName} ${h.textContent}`),
    ).toEqual([
      'H2 Help in Central Ohio',
      'H3 For Lewy body dementia',
      'H4 Test LBD Group',
      'H3 For all types of dementia',
      'H4 Test General Group',
    ])
    const national = screen.getByRole('region', { name: 'By phone or online, from anywhere' })
    expect(within(national).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'For Lewy body dementia',
      'For all types of dementia',
    ])
    expect(screen.queryByText(/Nothing just for/)).not.toBeInTheDocument()
  })

  it('says so in one line when nothing is just for the chosen kind, and shows the general list', async () => {
    stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page([listing({ id: 'all', name: 'Test General Group' })], 1, [], 0),
    })
    renderAt('/help/support-groups?type=ftd')
    await screen.findByRole('link', { name: 'Test General Group' })
    expect(
      screen.getByText('Nothing just for frontotemporal dementia (FTD) here yet. These help with every type.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 3, name: 'For all types of dementia' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: /^For frontotemporal/ })).not.toBeInTheDocument()
  })

  it('says so when a need has nothing yet', async () => {
    stubApi({ 'GET /api/public/category-counts': COUNTS })
    renderAt('/help/legal')
    expect(await screen.findByText(/We don't have listings for this yet/)).toBeInTheDocument()
  })

  it('says so when the ZIP code is not one we know', async () => {
    stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': () =>
        respond(400, { detail: "We don't know that ZIP code. Try a nearby one or pick a county.", code: 'UNKNOWN_POSTAL_CODE' }),
    })
    renderAt('/help/support-groups?zip=99999')
    expect(await screen.findByRole('alert')).toHaveTextContent("We don't know that ZIP code")
  })

  it('checks the ZIP code before searching', async () => {
    const user = userEvent.setup()
    stubApi({ 'GET /api/public/category-counts': COUNTS, 'GET /api/public/resources': page([]) })
    renderAt('/help/support-groups')
    await user.type(await screen.findByRole('textbox', { name: /ZIP/ }), '432')
    await user.click(screen.getByRole('button', { name: 'Search' }))
    expect(screen.getByRole('alert')).toHaveTextContent('A ZIP code has 5 numbers, like 43215.')
  })

  it('has no accessibility problems axe can find', async () => {
    stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page(
        [listing({ id: 'a', distanceMiles: 2, dementiaTypes: ['LEWY_BODY'] }), listing({ id: 'b', name: 'Test B' })],
        120,
        [listing({ id: 'n', market: null })],
        1,
      ),
    })
    const user = userEvent.setup()
    renderAt('/help/help-at-home?zip=43215&type=lewy-body&page=6')
    await screen.findByRole('navigation', { name: 'Pages of results' })
    await user.click(screen.getByRole('button', { name: 'Change where' }))
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Type of help' })).toBeInTheDocument())
    expect(await axeViolations()).toEqual([])
  })

  it('shows good places to start above the full list on page 1, with each reason', async () => {
    const line = listing({ id: 'start-line', name: 'Test Help Line', type: 'HELPLINE', market: null, formats: ['PHONE'] })
    const org = listing({ id: 'start-org', name: 'Test Aging Office', type: 'ORGANIZATION', phone: '614-555-0142' })
    stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page(
        [org, listing({ id: 'g', name: 'Test Group' })],
        2,
        [line],
        0,
        [
          { reason: 'Can connect you to a group that fits.', listing: line },
          { reason: 'Can tell you what help you may qualify for.', listing: org },
        ],
      ),
    })
    renderAt('/help/support-groups')
    const start = await screen.findByRole('region', { name: 'Good places to start' })
    expect(within(start).getByText('These can help you find the right service.')).toBeInTheDocument()
    expect(within(start).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'Test Help Line',
      'Test Aging Office',
    ])
    expect(within(start).getByText('Can connect you to a group that fits.')).toBeInTheDocument()
    expect(within(start).getByRole('link', { name: 'Call Test Aging Office: 614-555-0142' })).toHaveAttribute(
      'href',
      'tel:+16145550142',
    )
    // Above the full list, which still has them in their usual place.
    const local = screen.getByRole('region', { name: 'Help in Central Ohio' })
    expect(start.compareDocumentPosition(local) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(within(local).getByRole('link', { name: 'Test Aging Office' })).toBeInTheDocument()
    expect(await axeViolations()).toEqual([])
  })

  it('shows no good places to start when there are none, or past page 1', async () => {
    const org = listing({ id: 'start-org', name: 'Test Aging Office', type: 'ORGANIZATION' })
    stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page([listing({ id: 'g', name: 'Test Group' })], 1),
    })
    renderAt('/help/support-groups')
    await screen.findByRole('link', { name: 'Test Group' })
    expect(screen.queryByRole('heading', { name: 'Good places to start' })).not.toBeInTheDocument()

    cleanup()
    stubApi({
      'GET /api/public/category-counts': COUNTS,
      'GET /api/public/resources': page([listing({ id: 'g', name: 'Test Group' })], 30, [], 0, [
        { reason: 'Helps.', listing: org },
      ]),
    })
    renderAt('/help/support-groups?page=2')
    await screen.findByRole('link', { name: 'Test Group' })
    expect(screen.queryByRole('heading', { name: 'Good places to start' })).not.toBeInTheDocument()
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
    expect(within(screen.getByRole('main')).getByRole('link', { name: /^Call/ })).toHaveAttribute(
      'href',
      'tel:+16145550100',
    )
    expect(screen.getByRole('link', { name: /Directions/ })).toBeInTheDocument()
    expect(screen.getByText(/Last checked November 2, 2026/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Test Source' })).toHaveAttribute('href', 'https://example.org/source')
    expect(screen.getByText('A nonprofit')).toBeInTheDocument()
  })

  it('has no accessibility problems axe can find, with the report form open', async () => {
    const user = userEvent.setup()
    stubApi({ 'GET /api/public/resources/x1': listing({ id: 'x1', mayBeOutOfDate: true }) })
    renderAt('/listing/x1')
    expect(await axeViolations()).toEqual([])
    await user.click(await screen.findByRole('button', { name: 'Report a problem' }))
    expect(await axeViolations()).toEqual([])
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
