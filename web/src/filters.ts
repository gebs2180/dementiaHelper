import { useSearchParams } from 'react-router'
import type { Place, Search } from './directory'

/*
 * What a family searched for lives in the address bar only, so Back works and a link can be shared: q (name), zip or
 * county, miles, format, type (kind of dementia), cat (type of help) and page (which ten are on screen). Nothing here is
 * saved on the device or the server, and the server's logs leave query strings out.
 */

/** Results come ten to a page, numbered (Zach, 2026-11-30), so every one can be reached. */
export const PAGE = 10
/** Far past any real list; keeps a hand-edited link inside what the server accepts. */
const MAX_PAGE = 1000
export const MILES = [5, 10, 25] as const
export const DEFAULT_MILES = 25

export const FORMATS = {
  'in-person': { api: 'IN_PERSON', label: 'In person' },
  phone: { api: 'PHONE', label: 'By phone' },
  online: { api: 'ONLINE', label: 'Online' },
} as const satisfies Record<string, { api: NonNullable<Search['format']>; label: string }>

/** label: in the filter; name: in a sentence ("For Lewy body dementia"). */
export const DEMENTIA_TYPES = {
  'lewy-body': { api: 'LEWY_BODY', label: 'Lewy body dementia', name: 'Lewy body dementia' },
  ftd: { api: 'FTD', label: 'Frontotemporal dementia (FTD)', name: 'frontotemporal dementia (FTD)' },
} as const satisfies Record<string, { api: NonNullable<Search['dementiaType']>; label: string; name: string }>

export type FormatKey = keyof typeof FORMATS
export type DementiaKey = keyof typeof DEMENTIA_TYPES

export type Filters = {
  q: string
  place: Place
  miles: (typeof MILES)[number]
  format?: FormatKey
  type?: DementiaKey
  cat?: string
  /** From 1. */
  page: number
}

function oneOf<T extends string>(value: string | null, options: Record<T, unknown>): T | undefined {
  return value && Object.hasOwn(options, value) ? (value as T) : undefined
}

/** Reads the search from the address bar. Anything it doesn't know (a hand-edited link, say) is ignored. */
export function readFilters(params: URLSearchParams): Filters {
  const zip = params.get('zip')?.trim()
  const county = params.get('county')?.trim()
  const miles = Number(params.get('miles'))
  const page = Number(params.get('page'))
  return {
    q: params.get('q')?.trim().slice(0, 100) ?? '',
    place: zip && /^\d{5}$/.test(zip) ? { zip } : county ? { county } : {},
    miles: (MILES as readonly number[]).includes(miles) ? (miles as Filters['miles']) : DEFAULT_MILES,
    format: oneOf(params.get('format'), FORMATS),
    type: oneOf(params.get('type'), DEMENTIA_TYPES),
    cat: params.get('cat')?.trim() || undefined,
    page: Number.isInteger(page) && page > 1 ? Math.min(page, MAX_PAGE) : 1,
  }
}

export function useFilters() {
  const [params] = useSearchParams()
  return readFilters(params)
}

/** Sets or clears one part of the search, keeping the rest; a changed search starts again at page 1. */
export function withFilter(params: URLSearchParams, name: string, value: string | undefined) {
  const next = new URLSearchParams(params)
  if (value) next.set(name, value)
  else next.delete(name)
  if (name !== 'page') next.delete('page')
  return next
}

/** The address of another page of the same search. Page 1 leaves the number out. */
export function pageSearch(params: URLSearchParams, page: number) {
  return `?${withFilter(params, 'page', page > 1 ? String(page) : undefined)}`
}

/**
 * The page numbers to show, short enough for a phone: the first, the last, and the ones either side of the current
 * page, with a gap ("…") where numbers are left out. 1 … 4 5 6 … 32.
 */
export function pageNumbers(current: number, last: number): (number | 'gap')[] {
  const shown = new Set([1, last, current - 1, current, current + 1].filter((n) => n >= 1 && n <= last))
  // A gap of one number is no shorter than the number itself.
  if (shown.has(3)) shown.add(2)
  if (shown.has(last - 2)) shown.add(last - 1)
  const sorted = [...shown].sort((a, b) => a - b)
  const out: (number | 'gap')[] = []
  sorted.forEach((n, i) => {
    if (i > 0 && n - sorted[i - 1] > 1) out.push('gap')
    out.push(n)
  })
  return out
}
