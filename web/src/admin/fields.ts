import { DEMENTIA_TYPE_LABELS, FORMAT_LABELS, OWNERSHIP_LABELS } from '../format'
import { TYPE_LABELS, type ResourceInput } from './types'

/** Field names as the review shows them. */
const FIELD_LABELS: Partial<Record<keyof ResourceInput, string>> = {
  addressLine: 'Address',
  postalCode: 'ZIP',
  dementiaTypes: 'Dementia types',
  sourceUrl: 'Source page',
}

export function fieldLabel(field: string) {
  return FIELD_LABELS[field as keyof ResourceInput] ?? field.replace(/([A-Z])/g, ' $1').replace(/^./, (c) => c.toUpperCase())
}

/** Plain words for the coded fields, so a reviewer reads "Clinical trial", not TRIAL. */
const CODE_LABELS: Partial<Record<keyof ResourceInput, ReadonlyMap<string, string>>> = {
  type: new Map(Object.entries(TYPE_LABELS)),
  formats: new Map(Object.entries(FORMAT_LABELS)),
  dementiaTypes: new Map(Object.entries(DEMENTIA_TYPE_LABELS)),
  ownership: new Map(Object.entries(OWNERSHIP_LABELS)),
}

/**
 * A field's value as text. `field` picks plain labels for coded values; `categories` maps category codes to their
 * names. An unknown code shows as itself.
 */
export function fieldText(value: unknown, field?: string, categories?: ReadonlyMap<string, string>): string {
  if (value === null || value === undefined || value === '') return '—'
  const labels = field === 'categories' ? categories : field ? CODE_LABELS[field as keyof ResourceInput] : undefined
  const label = (v: unknown) => labels?.get(String(v)) ?? String(v)
  if (Array.isArray(value)) return value.length ? value.map(label).join(', ') : '—'
  if (typeof value === 'object') {
    const point = value as { latitude?: number; longitude?: number }
    if (point.latitude !== undefined) return `${point.latitude}, ${point.longitude}`
    return JSON.stringify(value)
  }
  return label(value)
}
