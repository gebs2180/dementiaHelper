import type { MouseEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'

export function Loading() {
  return (
    <p className="loading" role="status">
      Loading…
    </p>
  )
}

export function NotFound() {
  return (
    <>
      <h1>Page not found</h1>
      <p>
        We couldn't find that page. <Link to="/">Go to the home page</Link>.
      </p>
    </>
  )
}

/**
 * The back link at the top of a page. With `history`, it goes back a step when the family came here from inside the
 * app (so a listing goes back to the same page of results); opened from a shared link, it goes to `to` instead.
 */
export function BackLink({ to = '/', children = 'Back', history = false }: { to?: string; children?: string; history?: boolean }) {
  const navigate = useNavigate()
  const { key } = useLocation()
  const canGoBack = history && key !== 'default'
  const onClick = (e: MouseEvent<HTMLAnchorElement>) => {
    if (!canGoBack || e.metaKey || e.ctrlKey || e.shiftKey || e.button !== 0) return
    e.preventDefault()
    navigate(-1)
  }
  return (
    <p className="breadcrumb">
      <Link to={to} className="back-link" onClick={onClick}>
        <ChevronLeft />
        {children}
      </Link>
    </p>
  )
}

const chevron = {
  viewBox: '0 0 24 24',
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 3,
  strokeLinecap: 'round',
  strokeLinejoin: 'round',
  'aria-hidden': true,
  focusable: false,
} as const

export function ChevronLeft({ size = 14 }: { size?: number }) {
  return (
    <svg width={size} height={size} {...chevron}>
      <path d="m15 5-7 7 7 7" />
    </svg>
  )
}

export function ChevronRight({ size = 14 }: { size?: number }) {
  return (
    <svg width={size} height={size} {...chevron}>
      <path d="m9 5 7 7-7 7" />
    </svg>
  )
}
