import { useEffect, useState } from 'react'
import { getCategoryCounts, type CategoryCount } from './directory'
import type { Need } from './needs'

/**
 * The categories families can see something in. Null while loading or if the request fails: pages then show
 * everything, as before, rather than hiding help because of a network hiccup.
 */
export function useCategoryCounts() {
  const [counts, setCounts] = useState<CategoryCount[] | null>(null)
  useEffect(() => {
    let live = true
    getCategoryCounts().then(
      (c) => live && setCounts(c),
      () => live && setCounts(null),
    )
    return () => {
      live = false
    }
  }, [])
  return counts
}

/**
 * The need's categories that have listings, in the need's own order; for a phone-and-online need, every category
 * with national listings. Null when the counts are unknown.
 */
export function categoriesWithListings(need: Pick<Need, 'categories' | 'nationalOnly'>, counts: CategoryCount[] | null) {
  if (!counts) return null
  if (need.nationalOnly) return counts.filter((c) => c.national > 0)
  return need.categories
    .map((code) => counts.find((c) => c.code === code))
    .filter((c): c is CategoryCount => !!c && c.local + c.national > 0)
}

/** Whether the home page should offer this need: yes unless we know it has nothing to show. */
export function hasListings(need: Pick<Need, 'categories' | 'nationalOnly'>, counts: CategoryCount[] | null) {
  const found = categoriesWithListings(need, counts)
  return found === null || found.length > 0
}
