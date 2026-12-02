import { useId, useState } from 'react'

/**
 * Adjustable text size (CLAUDE.md, non-negotiables). The choice stays on this device only, in localStorage: it says
 * nothing about anyone's health and never leaves the browser.
 */
export const TEXT_SIZES = [
  { id: 'normal', label: 'Normal text', scale: '100%' },
  { id: 'large', label: 'Large text', scale: '125%' },
  { id: 'largest', label: 'Largest text', scale: '150%' },
] as const

type Size = (typeof TEXT_SIZES)[number]['id']

const KEY = 'dementiahelper.textSize'

function saved(): Size {
  try {
    const value = localStorage.getItem(KEY)
    return TEXT_SIZES.some((s) => s.id === value) ? (value as Size) : 'normal'
  } catch {
    return 'normal'
  }
}

function apply(size: Size) {
  document.documentElement.style.fontSize = TEXT_SIZES.find((s) => s.id === size)!.scale
}

/** Called once before the first render, so the page never jumps size. */
export function applySavedTextSize() {
  apply(saved())
}

/**
 * A "Text size" button in the header opens the three sizes (a disclosure, so the header stays one line on a phone).
 * Rendered as two siblings: the button sits next to the name, and the sizes wrap onto their own row below.
 */
export function TextSize() {
  const [size, setSize] = useState<Size>(saved)
  const [open, setOpen] = useState(false)
  const panel = useId()
  const choose = (next: Size) => {
    setSize(next)
    apply(next)
    try {
      localStorage.setItem(KEY, next)
    } catch {
      // storage blocked: the size holds until the page reloads
    }
  }
  return (
    <>
      <button
        type="button"
        className="textsize-toggle"
        aria-expanded={open}
        aria-controls={panel}
        onClick={() => setOpen((o) => !o)}
      >
        Text size
      </button>
      <div id={panel} className="textsize-panel" hidden={!open}>
        <div className="textsize" role="group" aria-label="Text size">
          {TEXT_SIZES.map((s, i) => (
            <button
              key={s.id}
              type="button"
              aria-pressed={size === s.id}
              aria-label={s.label}
              onClick={() => choose(s.id)}
              style={{ fontSize: `${1 + i * 0.25}rem` }}
            >
              A
            </button>
          ))}
        </div>
      </div>
    </>
  )
}
