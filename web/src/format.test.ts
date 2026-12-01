import { describe, expect, it } from 'vitest'
import { dementiaTypesText, miles, streetAddress, telHref, webUrl } from './format'

describe('format', () => {
  it('dials U.S. numbers and drops extensions', () => {
    expect(telHref('614-555-0100')).toBe('tel:+16145550100')
    expect(telHref('(614) 555-0100 ext. 12')).toBe('tel:+16145550100')
    expect(telHref('911')).toBe('tel:911')
    expect(telHref('1-800-555-TEST')).toBe('tel:+18005558378')
    expect(telHref('800-555-0104 TTY')).toBe('tel:+18005550104')
  })

  it('links only to web addresses', () => {
    expect(webUrl('https://example.org/a')).toBe('https://example.org/a')
    expect(webUrl('javascript:alert(1)')).toBeNull()
    expect(webUrl(null)).toBeNull()
  })

  it('says nothing about dementia types when a listing is for everyone', () => {
    expect(dementiaTypesText(['ALL'])).toBeNull()
    expect(dementiaTypesText(['LEWY_BODY', 'FTD'])).toBe('Lewy body dementia, Frontotemporal dementia (FTD)')
  })

  it('writes an address on one line, skipping blanks', () => {
    expect(streetAddress({ addressLine: '100 Test St', city: 'Columbus', region: 'OH', postalCode: '43215' })).toBe('100 Test St, Columbus, OH 43215')
    expect(streetAddress({ addressLine: null, city: null, region: null, postalCode: null })).toBeFalsy()
  })

  it('rounds distances', () => {
    expect(miles(null)).toBeNull()
    expect(miles(4.24)).toBe('4.2 miles')
    expect(miles(0.04)).toBe('Less than 0.1 miles')
  })
})
