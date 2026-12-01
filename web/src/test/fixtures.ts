import { vi } from 'vitest'
import type { ResourceInput, ResourceView } from '../admin/types'
import type { Listing } from '../directory'
import { respond } from './auth0'

/*
 * Obviously fake data only (555 numbers, "Test ..." names): never real resources, even in tests.
 */

export function listing(overrides: Partial<Listing> = {}): Listing {
  return {
    id: '00000000-0000-0000-0000-000000000001',
    name: 'Test Support Group',
    type: 'SUPPORT_GROUP',
    summary: 'A test group that meets to talk.',
    categories: [{ code: 'support_group', label: 'Support groups' }],
    formats: ['IN_PERSON'],
    dementiaTypes: ['ALL'],
    phone: '614-555-0100',
    email: null,
    website: 'https://example.org/test-group',
    hours: 'Second Tuesday, 6 pm',
    addressLine: '100 Test St',
    city: 'Columbus',
    region: 'OH',
    postalCode: '43215',
    county: 'Franklin',
    market: 'columbus-oh',
    location: { latitude: 39.96, longitude: -83.0 },
    distanceMiles: null,
    ownership: 'NONPROFIT',
    disclosure: null,
    lastVerifiedAt: '2026-11-02T12:00:00Z',
    mayBeOutOfDate: false,
    source: { code: 'manual', name: 'Test Source', recordUrl: 'https://example.org/source' },
    ...overrides,
  }
}

export function resource(overrides: Partial<ResourceInput> = {}): ResourceInput {
  return {
    name: 'Test Support Group',
    type: 'SUPPORT_GROUP',
    summary: 'A test group.',
    categories: ['support_group'],
    formats: ['IN_PERSON'],
    dementiaTypes: ['ALL'],
    phone: '614-555-0100',
    email: null,
    website: null,
    hours: null,
    addressLine: null,
    city: 'Columbus',
    region: 'OH',
    postalCode: '43215',
    county: 'Franklin',
    market: 'columbus-oh',
    location: null,
    ownership: null,
    disclosure: null,
    sourceUrl: 'https://example.org/source',
    ...overrides,
  }
}

export function resourceView(overrides: Partial<ResourceView> = {}): ResourceView {
  return {
    id: '00000000-0000-0000-0000-000000000001',
    status: 'LIVE',
    version: 3,
    createdAt: '2026-10-01T12:00:00Z',
    updatedAt: '2026-11-01T12:00:00Z',
    lastVerifiedAt: '2026-11-01T12:00:00Z',
    lastVerifiedBy: null,
    source: 'manual',
    sourceId: 'test-1',
    sourceName: 'Test Source',
    resource: resource(),
    ...overrides,
  } as ResourceView
}

export const CATEGORIES = [
  { code: 'support_group', label: 'Support groups' },
  { code: 'care_consultation', label: 'Care consultation' },
  { code: 'home_care', label: 'Home care' },
]

type Handler = (url: URL, init: RequestInit | undefined) => Response | Promise<Response>

/**
 * Stubs fetch with routes like "GET /api/me"; the first matching prefix wins. Unmatched requests fail the test.
 * Returns the mock, so tests can inspect calls.
 */
export function stubApi(routes: Record<string, Handler | unknown>) {
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), 'http://localhost')
    const method = init?.method ?? 'GET'
    const key = Object.keys(routes).find((k) => {
      const [m, path] = k.split(' ')
      return m === method && (url.pathname + url.search).startsWith(path)
    })
    if (!key) throw new Error(`Unexpected ${method} ${url.pathname}${url.search}`)
    const route = routes[key]
    return typeof route === 'function' ? (route as Handler)(url, init) : respond(200, route)
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

/** The JSON body of a recorded fetch call. */
export function bodyOf(call: unknown[]) {
  return JSON.parse(String((call[1] as RequestInit).body))
}
