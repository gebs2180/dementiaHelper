import { describe, expect, it } from 'vitest'
import { pageNumbers, readFilters, withFilter } from './filters'

describe('page numbers', () => {
  it('shows every page when there are few', () => {
    expect(pageNumbers(1, 1)).toEqual([1])
    expect(pageNumbers(2, 5)).toEqual([1, 2, 3, 4, 5])
  })

  it('leaves out the middle of a long list, around the current page', () => {
    expect(pageNumbers(5, 32)).toEqual([1, 'gap', 4, 5, 6, 'gap', 32])
    expect(pageNumbers(1, 32)).toEqual([1, 2, 'gap', 32])
    expect(pageNumbers(32, 32)).toEqual([1, 'gap', 31, 32])
    // A gap would hide only one number, so the number shows instead.
    expect(pageNumbers(4, 32)).toEqual([1, 2, 3, 4, 5, 'gap', 32])
  })
})

describe('the page in the address bar', () => {
  it('reads a page number, and ignores one that is not', () => {
    expect(readFilters(new URLSearchParams('page=3')).page).toBe(3)
    expect(readFilters(new URLSearchParams('page=0')).page).toBe(1)
    expect(readFilters(new URLSearchParams('page=two')).page).toBe(1)
    expect(readFilters(new URLSearchParams('page=2.5')).page).toBe(1)
  })

  it('starts again at page 1 when the search changes', () => {
    expect(withFilter(new URLSearchParams('zip=43215&page=3'), 'format', 'phone').toString()).toBe(
      'zip=43215&format=phone',
    )
    expect(withFilter(new URLSearchParams('zip=43215'), 'page', '3').toString()).toBe('zip=43215&page=3')
  })
})
