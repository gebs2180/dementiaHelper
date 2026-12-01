import type { ResourceInput } from './types'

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

export function fieldText(value: unknown): string {
  if (value === null || value === undefined || value === '') return '—'
  if (Array.isArray(value)) return value.length ? value.join(', ') : '—'
  if (typeof value === 'object') {
    const point = value as { latitude?: number; longitude?: number }
    if (point.latitude !== undefined) return `${point.latitude}, ${point.longitude}`
    return JSON.stringify(value)
  }
  return String(value)
}
