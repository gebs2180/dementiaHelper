import { useSearchParams } from 'react-router'
import type { Place, Search } from './directory'

/*
 * What a family searched for lives in the address bar only, so Back works and a link can be shared: q (name), zip or
 * county, miles, format, type (kind of dementia), cat (type of help) and show (how many are on screen). Nothing here is
 * saved on the device or the server, and the server's logs leave query strings out.
 */

/** Results come ten at a time; "Show more" adds ten. */
export const PAGE = 10
/** The server sends at most this many in one go. */
const MAX_SHOW = 100
export const MILES = [5, 10, 25] as const
export const DEFAULT_MILES = 25

export const FORMATS = {
  'in-person': { api: 'IN_PERSON', label: 'In person' },
  phone: { api: 'PHONE', label: 'By phone' },
  online: { api: 'ONLINE', label: 'Online' },
} as const satisfies Record<string, { api: NonNullable<Search['format']>; label: string }>

export const DEMENTIA_TYPES = {
  'lewy-body': { api: 'LEWY_BODY', label: 'Lewy body dementia' },
  ftd: { api: 'FTD', label: 'Frontotemporal dementia (FTD)' },
} as const satisfies Record<string, { api: NonNullable<Search['dementiaType']>; label: string }>

export type FormatKey = keyof typeof FORMATS
export type DementiaKey = keyof typeof DEMENTIA_TYPES

export type Filters = {
  q: string
  place: Place
  miles: (typeof MILES)[number]
  format?: FormatKey
  type?: DementiaKey
  cat?: string
  show: number
}

function oneOf<T extends string>(value: string | null, options: Record<T, unknown>): T | undefined {
  return value && Object.hasOwn(options, value) ? (value as T) : undefined
}

/** Reads the search from the address bar. Anything it doesn't know (a hand-edited link, say) is ignored. */
export function readFilters(params: URLSearchParams): Filters {
  const zip = params.get('zip')?.trim()
  const county = params.get('county')?.trim()
  const miles = Number(params.get('miles'))
  const show = Number(params.get('show'))
  return {
    q: params.get('q')?.trim().slice(0, 100) ?? '',
    place: zip && /^\d{5}$/.test(zip) ? { zip } : county ? { county } : {},
    miles: (MILES as readonly number[]).includes(miles) ? (miles as Filters['miles']) : DEFAULT_MILES,
    format: oneOf(params.get('format'), FORMATS),
    type: oneOf(params.get('type'), DEMENTIA_TYPES),
    cat: params.get('cat')?.trim() || undefined,
    show: Number.isInteger(show) && show > PAGE ? Math.min(show, MAX_SHOW) : PAGE,
  }
}

export function useFilters() {
  const [params] = useSearchParams()
  return readFilters(params)
}

/** Sets or clears one part of the search, keeping the rest; a changed search starts again at the first ten. */
export function withFilter(params: URLSearchParams, name: string, value: string | undefined) {
  const next = new URLSearchParams(params)
  if (value) next.set(name, value)
  else next.delete(name)
  if (name !== 'show') next.delete('show')
  return next
}
