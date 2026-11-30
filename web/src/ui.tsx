import { Link } from 'react-router'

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
