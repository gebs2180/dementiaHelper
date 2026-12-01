import type { components } from './api.gen'
import { UNREACHABLE, problemError, reach, readBody } from './api'

/*
 * The public directory API, for families: no sign-in, no token, nothing about the person asking. A search sends a ZIP
 * code or county as a query parameter and nothing is kept, here or on the server.
 */

type Schemas = components['schemas']

/** Nullable where the API sends null (the generated type marks everything required). */
export type Listing = Omit<
  Schemas['Listing'],
  | 'addressLine'
  | 'city'
  | 'county'
  | 'disclosure'
  | 'distanceMiles'
  | 'email'
  | 'hours'
  | 'location'
  | 'market'
  | 'ownership'
  | 'phone'
  | 'postalCode'
  | 'region'
  | 'summary'
  | 'website'
  | 'lastVerifiedAt'
  | 'source'
> & {
  addressLine: string | null
  city: string | null
  county: string | null
  disclosure: string | null
  distanceMiles: number | null
  email: string | null
  hours: string | null
  location: Schemas['ResourceInputPoint'] | null
  market: string | null
  ownership: Schemas['Listing']['ownership'] | null
  phone: string | null
  postalCode: string | null
  region: string | null
  summary: string | null
  website: string | null
  lastVerifiedAt: string | null
  source: { code: string; name: string; recordUrl: string | null }
}

export type Category = Schemas['Category']
export type SearchResult = { local: Listing[]; national: Listing[] }
export type ReportReason = Schemas['ProblemReportControllerReportRequest']['reason']

/** Where to search from: a ZIP code or a county, never both, never stored. */
export type Place = { zip?: string; county?: string }

async function getJson<T>(path: string): Promise<T> {
  const response = await reach(() => fetch(path), UNREACHABLE)
  if (!response.ok) {
    throw await problemError(
      response,
      response.status === 404 ? "We couldn't find that." : 'Something went wrong. Please try again.',
    )
  }
  return readBody<T>(response)
}

export function searchParams(category: string | undefined, place: Place) {
  const params = new URLSearchParams()
  if (category) params.set('category', category)
  if (place.zip) params.set('postalCode', place.zip)
  else if (place.county) params.set('county', place.county)
  params.set('limit', '100')
  return params
}

export function search(category: string | undefined, place: Place) {
  return getJson<SearchResult>(`/api/public/resources?${searchParams(category, place)}`)
}

function byDistanceThenName(a: Listing, b: Listing) {
  const da = a.distanceMiles ?? Number.POSITIVE_INFINITY
  const db = b.distanceMiles ?? Number.POSITIVE_INFINITY
  return da - db || a.name.localeCompare(b.name)
}

function unique(listings: Listing[]) {
  const seen = new Set<string>()
  return listings.filter((l) => (seen.has(l.id) ? false : (seen.add(l.id), true)))
}

/**
 * One need can cover several categories (home care and care advice, say): the API takes one category per search, so
 * this searches each and merges them, nearest first, then by name. Nothing is ranked by quality.
 */
export async function searchCategories(categories: readonly string[], place: Place): Promise<SearchResult> {
  const results = await Promise.all(categories.length ? categories.map((c) => search(c, place)) : [search(undefined, place)])
  return {
    local: unique(results.flatMap((r) => r.local)).sort(byDistanceThenName),
    national: unique(results.flatMap((r) => r.national)).sort((a, b) => a.name.localeCompare(b.name)),
  }
}

export function getListing(id: string) {
  return getJson<Listing>(`/api/public/resources/${encodeURIComponent(id)}`)
}

export function getCategories() {
  return getJson<Category[]>('/api/public/categories')
}

export async function reportProblem(id: string, reason: ReportReason, details: string) {
  const response = await reach(
    () =>
      fetch(`/api/public/resources/${encodeURIComponent(id)}/reports`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ reason, details: details.trim() || null }),
      }),
    UNREACHABLE,
  )
  if (!response.ok) throw await problemError(response, "We couldn't send that. Please try again.")
}
