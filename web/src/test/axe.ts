import axe from 'axe-core'

/**
 * Runs axe on the rendered page and returns what it finds, as "rule: element" lines so a failure says where. jsdom
 * has no layout, so color contrast and target size are checked in a real browser instead (docs/architecture.md).
 */
export async function axeViolations(root: Element = document.body) {
  const results = await axe.run(root, {
    runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'] },
    rules: { 'color-contrast': { enabled: false } },
  })
  return results.violations.flatMap((v) => v.nodes.map((n) => `${v.id}: ${n.target.join(' ')}`))
}
