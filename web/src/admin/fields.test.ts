import { describe, expect, it } from 'vitest'
import { fieldText } from './fields'

describe('fieldText', () => {
  it('shows plain words for coded fields', () => {
    expect(fieldText('TRIAL', 'type')).toBe('Clinical trial')
    expect(fieldText(['ALL'], 'dementiaTypes')).toBe('All types of dementia')
    expect(fieldText(['IN_PERSON', 'PHONE'], 'formats')).toBe('In person, By phone')
    expect(fieldText('FOR_PROFIT', 'ownership')).toBe('A private business')
  })

  it('names categories from the map and falls back to the code', () => {
    const categories = new Map([['clinical_trial', 'Clinical trials']])
    expect(fieldText(['clinical_trial', 'unknown_one'], 'categories', categories)).toBe('Clinical trials, unknown_one')
    expect(fieldText(['clinical_trial'], 'categories')).toBe('clinical_trial')
  })

  it('leaves free text alone, even when it looks like a code', () => {
    expect(fieldText('constructor', 'type')).toBe('constructor')
    expect(fieldText('TRIAL', 'name')).toBe('TRIAL')
    expect(fieldText([], 'formats')).toBe('—')
  })
})
