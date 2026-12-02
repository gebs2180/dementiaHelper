import type { components, operations } from './api.gen'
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

/** A research study: shown in the study's own words, without a call button, wherever it turns up. */
export function isTrial(listing: Pick<Listing, 'categories'>) {
  return listing.categories.some((c) => c.code === 'clinical_trial')
}
/**
 * localTotal: how many local listings match in all; local holds one page of them, nearest first. With a dementia type,
 * the localForType listings tagged for it come first, and national ones tagged for it come first too.
 */
export type SearchResult = {
  local: Listing[]
  localTotal: number
  localForType: number
  national: Listing[]
  /** Good places to start: on page 1 of a topic only, at most 3, each with the reason an admin wrote. */
  highlights: Highlight[]
}
/**
 * A good place to start (Zach, 2026-12-02): a service whose job is pointing families to other help, chosen by an admin,
 * with a short reason families read. Never one provider chosen over others.
 */
export type Highlight = { reason: string; listing: Listing }
/** How many listings families can see in a category: in the pilot market, and national (phone and online). */
export type CategoryCount = Schemas['DirectoryCategoryCount']
type SearchQuery = NonNullable<operations['search']['parameters']['query']>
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

/** What to search for. Everything here comes from the address bar and is sent for this one search only. */
export type Search = {
  /** Empty: every category. */
  categories: readonly string[]
  /** Words from the name or description. */
  q?: string
  place: Place
  /** Only with a ZIP code. */
  miles?: number
  format?: SearchQuery['format']
  dementiaType?: SearchQuery['dementiaType']
  limit: number
  offset?: number
}

export function searchParams(s: Search) {
  const params = new URLSearchParams()
  for (const c of s.categories) params.append('category', c)
  if (s.q?.trim()) params.set('q', s.q.trim())
  if (s.place.zip) {
    params.set('postalCode', s.place.zip)
    if (s.miles) params.set('radiusMiles', String(s.miles))
  } else if (s.place.county) params.set('county', s.place.county)
  if (s.format) params.set('format', s.format)
  if (s.dementiaType) params.set('dementiaType', s.dementiaType)
  params.set('limit', String(s.limit))
  if (s.offset) params.set('offset', String(s.offset))
  return params
}

/** Local listings come back nearest first (by name without a ZIP), then national ones by name. Never ranked. */
export function search(s: Search) {
  return getJson<SearchResult>(`/api/public/resources?${searchParams(s)}`)
}

/** Categories with at least one listing families can see; empty ones are left out. */
export function getCategoryCounts() {
  return getJson<CategoryCount[]>('/api/public/category-counts')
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
