import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it } from 'vitest'
import App from '../App'
import { auth0, respond } from '../test/auth0'
import { CATEGORIES, bodyOf, resource, resourceView, stubApi } from '../test/fixtures'
import { emptyDraft, problems, toDraft, toInput } from './listingForm'
import type { ProposalReview } from './types'

const ADMIN = { subject: 'auth0|test', issuer: 'test', roles: ['ADMIN'], claimedRoles: ['ADMIN'], mfa: true }
const REVIEWER = { subject: 'auth0|test', issuer: 'test', roles: ['REVIEWER'], claimedRoles: ['REVIEWER'], mfa: false }

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

beforeEach(() => {
  auth0.isAuthenticated = true
})

function proposal(overrides: Partial<ProposalReview['proposal']> = {}): ProposalReview['proposal'] {
  return {
    id: 'p1',
    kind: 'UPDATE',
    status: 'PENDING',
    resourceId: '00000000-0000-0000-0000-000000000001',
    baseVersion: 3,
    createdAt: '2026-11-20T12:00:00Z',
    source: 'test-crawler',
    sourceId: 'x',
    extractedBy: null,
    proposalNote: null,
    proposedBy: null,
    reviewNote: null,
    reviewedAt: null,
    reviewedBy: null,
    proposed: resource({ phone: '614-555-0199' }),
    ...overrides,
  } as ProposalReview['proposal']
}

describe('admin overview', () => {
  it('counts what is waiting', async () => {
    stubApi({
      'GET /api/me': ADMIN,
      'GET /api/review/proposals': [{}, {}],
      'GET /api/review/reports': [{}],
      'GET /api/review/resources?status=STALE': [],
    })
    renderAt('/admin')
    expect(await screen.findByRole('link', { name: '2 proposed changes to review' })).toHaveAttribute('href', '/admin/review')
    expect(screen.getByRole('link', { name: '1 open problem reports' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '0 stale listings to check' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Add a listing' })).toBeInTheDocument()
  })

  it('hides adding and editing from reviewers', async () => {
    stubApi({
      'GET /api/me': REVIEWER,
      'GET /api/review/proposals': [],
      'GET /api/review/reports': [],
      'GET /api/review/resources': [],
    })
    renderAt('/admin')
    expect(await screen.findByRole('link', { name: /stale listings to check/ })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Add a listing' })).not.toBeInTheDocument()
  })
})

describe('review queue', () => {
  it('shows what would change and approves against the listing’s current version', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/me': ADMIN,
      'GET /api/review/proposals': [
        { proposal: proposal(), current: resourceView(), changedFields: ['phone'], listingChangedSinceProposed: true },
      ],
      'POST /api/review/proposals/p1/approve': {},
    })
    renderAt('/admin/review')
    const table = await screen.findByRole('table', { name: 'Changes to Test Support Group' })
    const row = within(table).getByRole('row', { name: /Phone/ })
    expect(row).toHaveTextContent('614-555-0100')
    expect(row).toHaveTextContent('614-555-0199')
    expect(screen.getByText(/The listing has changed since this was proposed/)).toBeInTheDocument()

    await user.type(screen.getByRole('textbox', { name: 'Note (optional)' }), 'Called, number is right')
    await user.click(screen.getByRole('button', { name: 'Approve: Test Support Group' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Approved: Test Support Group.')
    const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
    expect(bodyOf(post)).toEqual({ note: 'Called, number is right', resourceVersion: 3 })
  })

  it('approves a new listing with no version', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/me': REVIEWER,
      'GET /api/review/proposals': [
        { proposal: proposal({ kind: 'CREATE', resourceId: null, baseVersion: null }), current: null, changedFields: [], listingChangedSinceProposed: false },
      ],
      'POST /api/review/proposals/p1/approve': {},
    })
    renderAt('/admin/review')
    await user.click(await screen.findByRole('button', { name: 'Approve: Test Support Group' }))
    await screen.findByRole('status')
    expect(bodyOf(fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!)).toEqual({ note: null, resourceVersion: null })
  })

  it('keeps the proposal and says why when approving fails', async () => {
    const user = userEvent.setup()
    stubApi({
      'GET /api/me': ADMIN,
      'GET /api/review/proposals': [{ proposal: proposal(), current: resourceView(), changedFields: ['phone'], listingChangedSinceProposed: false }],
      'POST /api/review/proposals/p1/approve': () =>
        respond(409, { detail: 'This changed while you were saving it. Reload the page and try again.' }),
    })
    renderAt('/admin/review')
    await user.click(await screen.findByRole('button', { name: 'Approve: Test Support Group' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('This changed while you were saving it.')
    expect(screen.getByRole('button', { name: 'Approve: Test Support Group' })).toBeEnabled()
  })
})

describe('problem reports', () => {
  it('closes a report as fixed', async () => {
    const user = userEvent.setup()
    const report = {
      id: 'r1',
      resourceId: '00000000-0000-0000-0000-000000000001',
      resourceName: 'Test Support Group',
      reason: 'WRONG_PHONE',
      details: 'Test details',
      status: 'OPEN',
      createdAt: '2026-11-29T12:00:00Z',
      resolutionNote: null,
      resolvedAt: null,
      resolvedBy: null,
    }
    const fetchMock = stubApi({
      'GET /api/me': ADMIN,
      'GET /api/review/reports?status=OPEN': [report],
      'POST /api/review/reports/r1/resolve': { ...report, status: 'CONFIRMED' },
    })
    renderAt('/admin/reports')
    expect(await screen.findByRole('heading', { name: 'The phone number is wrong' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Fixed it' }))
    expect(await screen.findByRole('status')).toHaveTextContent('as fixed')
    expect(bodyOf(fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!)).toEqual({ status: 'CONFIRMED', note: null })
  })
})

describe('stale listings', () => {
  it('marks a listing checked', async () => {
    const user = userEvent.setup()
    stubApi({
      'GET /api/me': REVIEWER,
      'GET /api/review/resources?status=STALE': [resourceView({ status: 'STALE' })],
      'POST /api/review/resources/00000000-0000-0000-0000-000000000001/verify': resourceView(),
    })
    renderAt('/admin/stale')
    await user.click(await screen.findByRole('button', { name: 'Still right: Test Support Group' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Marked “Test Support Group” as checked today.')
    expect(screen.queryByRole('link', { name: /Edit/ })).not.toBeInTheDocument()
  })
})

describe('listing editor', () => {
  it('stops a reviewer from editing', async () => {
    stubApi({ 'GET /api/me': REVIEWER, 'GET /api/public/categories': CATEGORIES, 'GET /api/review/resources/': resourceView() })
    renderAt('/admin/listings/00000000-0000-0000-0000-000000000001')
    expect(await screen.findByText('Only admins can add or edit listings.')).toBeInTheDocument()
  })

  it('lists what is missing before saving a new listing', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({ 'GET /api/me': ADMIN, 'GET /api/public/categories': CATEGORIES })
    renderAt('/admin/listings/new')
    await user.click(await screen.findByRole('button', { name: 'Add listing' }))
    const alert = screen.getByRole('alert')
    expect(alert).toHaveTextContent('Add a name.')
    expect(alert).toHaveTextContent('Pick at least one category.')
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === 'POST')).toBe(false)
  })

  it('adds a listing', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/me': ADMIN,
      'GET /api/public/categories': CATEGORIES,
      'POST /api/admin/resources': () => respond(201, resourceView({ id: 'new1', resource: resource({ name: 'Test New Group' }) })),
      'GET /api/review/resources/new1': resourceView({ id: 'new1', resource: resource({ name: 'Test New Group' }) }),
    })
    renderAt('/admin/listings/new')
    await user.type(await screen.findByRole('textbox', { name: 'Name' }), 'Test New Group')
    await user.click(screen.getByRole('checkbox', { name: 'Support groups' }))
    await user.type(screen.getByRole('textbox', { name: 'Phone' }), '614-555-0123')
    await user.click(screen.getByRole('button', { name: 'Add listing' }))
    expect(await screen.findByRole('heading', { name: 'Edit Test New Group' })).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Added “Test New Group”.')
    const body = bodyOf(fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!)
    expect(body).toMatchObject({
      name: 'Test New Group',
      categories: ['support_group'],
      phone: '614-555-0123',
      market: 'columbus-oh',
      email: null,
      location: null,
      ownership: null,
    })
  })

  it('saves an edit with the version it loaded, and reports a conflict', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/me': ADMIN,
      'GET /api/public/categories': CATEGORIES,
      'GET /api/review/resources/00000000-0000-0000-0000-000000000001': resourceView(),
      'PUT /api/admin/resources/': () =>
        respond(409, { detail: 'This changed while you were saving it. Reload the page and try again.' }),
    })
    renderAt('/admin/listings/00000000-0000-0000-0000-000000000001')
    const hours = await screen.findByRole('textbox', { name: 'Days and times' })
    await user.type(hours, 'Mondays')
    await user.click(screen.getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('This changed while you were saving it.')
    const put = bodyOf(fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT')!)
    expect(put).toMatchObject({ version: 3, verified: true, resource: { hours: 'Mondays' } })
  })

  it('asks before removing a listing', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/me': ADMIN,
      'GET /api/public/categories': CATEGORIES,
      'GET /api/review/resources/': resourceView(),
      'POST /api/admin/resources/00000000-0000-0000-0000-000000000001/retire': resourceView({ status: 'RETIRED' }),
    })
    renderAt('/admin/listings/00000000-0000-0000-0000-000000000001')
    await user.click(await screen.findByRole('button', { name: 'Remove this listing' }))
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === 'POST')).toBe(false)
    await user.click(screen.getByRole('button', { name: 'Yes, remove it' }))
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('Removed from the site.'))
    expect(bodyOf(fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!)).toEqual({ version: 3 })
  })
})

describe('good places to start', () => {
  const saved = {
    position: 1,
    resourceId: 'line',
    name: 'Test Help Line',
    type: 'HELPLINE' as const,
    status: 'LIVE' as const,
    shown: true,
    reason: 'Can connect you to a group that fits.',
    setAt: '2026-12-01T12:00:00Z',
  }
  const topics = [
    { category: 'support_group', label: 'Support groups', highlights: [saved] },
    { category: 'care_consultation', label: 'Care consultation', highlights: [] },
  ]

  it('shows the rule, adds a listing with a reason, reorders, and saves them in order', async () => {
    const user = userEvent.setup()
    const office = resourceView({
      id: 'office',
      resource: resource({ name: 'Test Aging Office', type: 'ORGANIZATION', categories: ['support_group'] }),
    })
    const provider = resourceView({
      id: 'prov',
      resource: resource({ name: 'Test Provider', type: 'PROVIDER', categories: ['support_group'] }),
    })
    const elsewhere = resourceView({
      id: 'else',
      resource: resource({ name: 'Test Elsewhere', type: 'ORGANIZATION', categories: ['home_care'] }),
    })
    const fetchMock = stubApi({
      'GET /api/me': ADMIN,
      'GET /api/admin/highlights': topics,
      'GET /api/review/resources': [office, provider, elsewhere],
      'PUT /api/admin/highlights/support_group': (_url: URL, init: RequestInit | undefined) =>
        respond(200, {
          category: 'support_group',
          label: 'Support groups',
          highlights: JSON.parse(String(init?.body)).highlights.map(
            (h: { resourceId: string; reason: string }, i: number) => ({
              ...saved,
              position: i + 1,
              resourceId: h.resourceId,
              name: h.resourceId === 'office' ? 'Test Aging Office' : 'Test Help Line',
              reason: h.reason,
            }),
          ),
        }),
    })
    renderAt('/admin/highlights')
    expect(await screen.findByRole('heading', { level: 1, name: 'Good places to start' })).toBeInTheDocument()
    expect(screen.getByText(/Only services whose job is pointing families to other help/)).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Topic' })).toHaveDisplayValue('Support groups (1 of 3)')
    expect(screen.getByRole('textbox', { name: /Reason families see for Test Help Line/ })).toHaveValue(saved.reason)

    await user.click(screen.getByRole('button', { name: 'Find' }))
    // Only live listings in the topic that point to other help.
    expect(await screen.findByRole('button', { name: 'Add Test Aging Office' })).toBeInTheDocument()
    expect(screen.queryByText('Test Provider')).not.toBeInTheDocument()
    expect(screen.queryByText('Test Elsewhere')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Add Test Aging Office' }))

    const save = screen.getByRole('button', { name: 'Save changes' })
    expect(save).toBeDisabled()
    expect(screen.getByText('Each one needs a reason.')).toBeInTheDocument()
    await user.type(
      screen.getByRole('textbox', { name: /Reason families see for Test Aging Office/ }),
      'Can tell you what help you may qualify for.',
    )
    await user.click(screen.getByRole('button', { name: 'Move up Test Aging Office' }))
    await user.click(save)

    expect(await screen.findByRole('status')).toHaveTextContent('Saved. Support groups now has 2 of 3.')
    const put = fetchMock.mock.calls.find((c) => (c[1] as RequestInit | undefined)?.method === 'PUT')!
    expect(bodyOf(put)).toEqual({
      highlights: [
        { resourceId: 'office', reason: 'Can tell you what help you may qualify for.' },
        { resourceId: 'line', reason: 'Can connect you to a group that fits.' },
      ],
    })
  })

  it('removes one, and says why a saved one is hidden from families', async () => {
    const user = userEvent.setup()
    const fetchMock = stubApi({
      'GET /api/me': ADMIN,
      'GET /api/admin/highlights': [
        { ...topics[0], highlights: [{ ...saved, status: 'STALE', shown: false }] },
        topics[1],
      ],
      'PUT /api/admin/highlights/support_group': { category: 'support_group', label: 'Support groups', highlights: [] },
    })
    renderAt('/admin/highlights?topic=support_group')
    expect(await screen.findByText(/Stale, so families don’t see it/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Remove Test Help Line' }))
    await user.click(screen.getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('None yet. Families see the full list only.')).toBeInTheDocument()
    const put = fetchMock.mock.calls.find((c) => (c[1] as RequestInit | undefined)?.method === 'PUT')!
    expect(bodyOf(put)).toEqual({ highlights: [] })
  })

  it('is for admins only', async () => {
    stubApi({ 'GET /api/me': REVIEWER })
    renderAt('/admin/highlights')
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Good places to start' })).not.toBeInTheDocument()
  })
})

describe('listing form rules', () => {
  it('round-trips a listing and turns blanks into nulls', () => {
    const r = resource({ location: { latitude: 39.9, longitude: -83 }, county: 'Franklin' })
    expect(toInput(toDraft(r))).toEqual(r)
    expect(toInput({ ...emptyDraft(), name: ' Test ', categories: ['legal'] })).toMatchObject({ name: 'Test', summary: null, phone: null })
  })

  it('makes national listings market-free and county-free', () => {
    const input = toInput({ ...emptyDraft(), name: 'Test Line', categories: ['legal'], national: true, county: 'Franklin' })
    expect(input.market).toBeNull()
    expect(input.county).toBeNull()
  })

  it('catches bad links, emails and half a location', () => {
    const found = problems({
      ...emptyDraft(),
      name: 'Test',
      categories: ['legal'],
      website: 'example.org',
      email: 'nope',
      latitude: '39.9',
    })
    expect(found).toEqual([
      'Website must start with http:// or https://.',
      'The email address looks wrong.',
      'Give both latitude and longitude, or neither.',
    ])
  })
})
