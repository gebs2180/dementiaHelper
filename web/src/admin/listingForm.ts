import { type DementiaType, type Format, type Ownership, type ResourceInput, type ResourceType } from './types'

/** The pilot market; in-person listings belong to it, phone and online ones are national (market null). */
export const PILOT_MARKET = 'columbus-oh'

const TEXT_FIELDS = [
  'name',
  'summary',
  'phone',
  'email',
  'website',
  'hours',
  'addressLine',
  'city',
  'region',
  'postalCode',
  'sourceUrl',
  'disclosure',
] as const
type TextField = (typeof TEXT_FIELDS)[number]

/** Form state: text as typed (blank means "none"), so the inputs stay controlled. */
export type Draft = Record<TextField, string> & {
  type: ResourceType
  categories: string[]
  formats: Format[]
  dementiaTypes: DementiaType[]
  ownership: Ownership | ''
  national: boolean
  county: string
  latitude: string
  longitude: string
}

export function emptyDraft(): Draft {
  return {
    ...(Object.fromEntries(TEXT_FIELDS.map((f) => [f, ''])) as Record<TextField, string>),
    region: 'OH',
    type: 'SUPPORT_GROUP',
    categories: [],
    formats: ['IN_PERSON'],
    dementiaTypes: ['ALL'],
    ownership: '',
    national: false,
    county: '',
    latitude: '',
    longitude: '',
  }
}

export function toDraft(r: ResourceInput): Draft {
  const text = Object.fromEntries(TEXT_FIELDS.map((f) => [f, (r[f] as string | null) ?? ''])) as Record<TextField, string>
  return {
    ...text,
    type: r.type,
    categories: [...r.categories],
    formats: [...r.formats],
    dementiaTypes: r.dementiaTypes.length ? [...r.dementiaTypes] : ['ALL'],
    ownership: r.ownership ?? '',
    national: r.market === null,
    county: r.county ?? '',
    latitude: r.location ? String(r.location.latitude) : '',
    longitude: r.location ? String(r.location.longitude) : '',
  }
}

/** Checks the API would reject anyway, worded for the person filling the form. Returns the problems, if any. */
export function problems(d: Draft): string[] {
  const out: string[] = []
  if (!d.name.trim()) out.push('Add a name.')
  if (d.name.trim().length > 200) out.push('Keep the name under 200 characters.')
  if (!d.categories.length) out.push('Pick at least one category.')
  if (!d.formats.length) out.push('Pick at least one way people take part (in person, by phone or online).')
  if (!d.dementiaTypes.length) out.push('Pick who it is for.')
  if (d.national && d.formats.includes('IN_PERSON'))
    out.push('A national listing can’t be in person. Uncheck “In person”, or uncheck “National”.')
  for (const [label, value] of [
    ['Website', d.website],
    ['Source page', d.sourceUrl],
  ] as const) {
    if (value.trim() && !/^https?:\/\//i.test(value.trim())) out.push(`${label} must start with http:// or https://.`)
  }
  if (d.email.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(d.email.trim())) out.push('The email address looks wrong.')
  const lat = d.latitude.trim()
  const lng = d.longitude.trim()
  if (!!lat !== !!lng) out.push('Give both latitude and longitude, or neither.')
  if (lat && lng) {
    const a = Number(lat)
    const b = Number(lng)
    if (!Number.isFinite(a) || a < -90 || a > 90) out.push('Latitude must be a number from -90 to 90.')
    if (!Number.isFinite(b) || b < -180 || b > 180) out.push('Longitude must be a number from -180 to 180.')
  }
  return out
}

export function toInput(d: Draft): ResourceInput {
  const blank = (s: string) => (s.trim() ? s.trim() : null)
  const text = Object.fromEntries(TEXT_FIELDS.map((f) => [f, blank(d[f])])) as Record<TextField, string | null>
  return {
    ...text,
    name: d.name.trim(),
    type: d.type,
    categories: d.categories,
    formats: d.formats,
    dementiaTypes: d.dementiaTypes,
    ownership: d.ownership || null,
    market: d.national ? null : PILOT_MARKET,
    county: d.national ? null : blank(d.county),
    location: d.latitude.trim() && d.longitude.trim() ? { latitude: Number(d.latitude), longitude: Number(d.longitude) } : null,
  }
}

export function toggle<T>(list: T[], value: T, on: boolean) {
  return on ? [...list.filter((x) => x !== value), value] : list.filter((x) => x !== value)
}
