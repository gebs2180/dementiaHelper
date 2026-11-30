import type { Listing } from './directory'

const DATE = new Intl.DateTimeFormat('en-US', { month: 'long', day: 'numeric', year: 'numeric' })
const SHORT_DATE = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric', year: 'numeric' })

export function longDate(iso: string | null | undefined) {
  return iso ? DATE.format(new Date(iso)) : null
}

export function shortDate(iso: string | null | undefined) {
  return iso ? SHORT_DATE.format(new Date(iso)) : null
}

const KEYPAD: Record<string, string> = Object.fromEntries(
  ['ABC', 'DEF', 'GHI', 'JKL', 'MNO', 'PQRS', 'TUV', 'WXYZ'].flatMap((letters, i) => [...letters].map((c) => [c, String(i + 2)])),
)

/** A tel: link for a US number as people write it ("614-555-0100 ext. 2"): the digits before any extension. */
export function telHref(phone: string) {
  const main = phone.split(/\s*(?:x|ext\.?|extension)\s*/i)[0]
  // Spelled-out numbers (1-800-ABC-DEFG) dial the keypad digits; other words (like "TTY") are dropped.
  const spelled = main.toUpperCase().replace(/[A-Z]/g, (c) => KEYPAD[c]).replace(/\D/g, '')
  const digits = spelled.length === 10 || spelled.length === 11 ? spelled : main.replace(/\D/g, '')
  if (digits.length === 10) return `tel:+1${digits}`
  if (digits.length === 11 && digits.startsWith('1')) return `tel:+${digits}`
  return `tel:${digits}`
}

export function streetAddress(l: Pick<Listing, 'addressLine' | 'city' | 'region' | 'postalCode'>) {
  const cityLine = [l.city, [l.region, l.postalCode].filter(Boolean).join(' ')].filter(Boolean).join(', ')
  return [l.addressLine, cityLine].filter(Boolean).join(', ')
}

/** Directions open in the phone's map app or the browser; nothing is sent until the person taps. */
export function directionsHref(l: Listing) {
  const address = streetAddress(l)
  if (l.addressLine && address) {
    return `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(address)}`
  }
  if (l.location) return `https://www.google.com/maps/dir/?api=1&destination=${l.location.latitude},${l.location.longitude}`
  return null
}

export const FORMAT_LABELS = { IN_PERSON: 'In person', PHONE: 'By phone', ONLINE: 'Online' } as const

export function formatsText(formats: readonly (keyof typeof FORMAT_LABELS)[]) {
  return formats.map((f) => FORMAT_LABELS[f]).join(', ')
}

/** Plain ownership text only (the for-profit listing policy is still open: no labels or filtering beyond this). */
export const OWNERSHIP_LABELS = {
  NONPROFIT: 'A nonprofit',
  GOVERNMENT: 'A government agency',
  FOR_PROFIT: 'A private business',
} as const

export const DEMENTIA_TYPE_LABELS = {
  ALL: 'All types of dementia',
  ALZHEIMERS: "Alzheimer's disease",
  LEWY_BODY: 'Lewy body dementia',
  FTD: 'Frontotemporal dementia (FTD)',
  VASCULAR: 'Vascular dementia',
  MIXED: 'Mixed dementia',
  OTHER: 'Other types',
} as const

export function dementiaTypesText(types: readonly (keyof typeof DEMENTIA_TYPE_LABELS)[]) {
  if (!types.length || types.includes('ALL')) return null
  return types.map((t) => DEMENTIA_TYPE_LABELS[t]).join(', ')
}

export const REASON_LABELS = {
  WRONG_PHONE: 'The phone number is wrong',
  WRONG_ADDRESS: 'The address is wrong',
  WRONG_HOURS: 'The days or times are wrong',
  CLOSED: 'It has closed or stopped',
  OTHER: 'Something else',
} as const

export function miles(distance: number | null) {
  if (distance == null) return null
  return distance < 0.1 ? 'Less than 0.1 miles' : `${distance.toFixed(1)} miles`
}

/** Shows the bare host of a website link ("example.org"), easier to read than a full URL. */
/** Only web links go into an href; anything else from a source is shown as text. */
export function webUrl(url: string | null | undefined) {
  return url && /^https?:\/\//i.test(url.trim()) ? url.trim() : null
}

export function hostOf(url: string) {
  try {
    return new URL(url).host.replace(/^www\./, '')
  } catch {
    return url
  }
}
