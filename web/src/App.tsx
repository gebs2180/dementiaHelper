import { lazy, Suspense } from 'react'
import { Link, Route, Routes, useLocation } from 'react-router'
import { HelpBar } from './HelpBar'
import { AboutPage } from './pages/AboutPage'
import { HomePage } from './pages/HomePage'
import { ListingPage } from './pages/ListingPage'
import { NeedPage } from './pages/NeedPage'
import { SearchPage } from './pages/SearchPage'
import { TextSize } from './TextSize'
import { Loading, NotFound } from './ui'
import { useRouteFocus } from './useRouteFocus'

const AdminApp = lazy(() => import('./AdminApp'))

/** Admin and reviewer pages live under /admin; everything else is public. */
export function isAdminPath(pathname: string) {
  return pathname === '/admin' || pathname.startsWith('/admin/')
}

/** The trail-blaze mark: a path up to a marker. Decorative; the name next to it says what it is. */
function Logo() {
  return (
    <svg width="28" height="28" viewBox="0 0 28 28" aria-hidden="true" focusable="false">
      <path
        d="M5 23 L11 14 L15 18 L22 6"
        fill="none"
        stroke="currentColor"
        strokeWidth="2.6"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <circle cx="22" cy="6" r="2.8" fill="var(--mark)" stroke="currentColor" strokeWidth="1" />
    </svg>
  )
}

/**
 * Families never sign in (CLAUDE.md, decisions): their pages render without Auth0, which isn't even downloaded for
 * them. Admins and reviewers get Auth0 around /admin. The help bar is on every page, signed in or not.
 */
function App() {
  const location = useLocation()
  useRouteFocus()
  const admin = isAdminPath(location.pathname)
  return (
    <>
      <a className="skip-link" href="#main">
        Skip to content
      </a>
      <HelpBar />
      <header className="band">
        <div className="wrap topline">
          <Link to={admin ? '/admin' : '/'} className="brand">
            <Logo />
            Trailmark Care{admin && <span className="visually-hidden"> admin</span>}
          </Link>
          <TextSize />
        </div>
      </header>
      {admin ? (
        <Suspense fallback={<Loading />}>
          <AdminApp />
        </Suspense>
      ) : (
        <>
          <main id="main">
            <Routes>
              <Route path="/" element={<HomePage />} />
              <Route path="/help/:need" element={<NeedPage />} />
              <Route path="/search" element={<SearchPage />} />
              <Route path="/listing/:id" element={<ListingPage />} />
              <Route path="/about" element={<AboutPage />} />
              <Route path="*" element={<NotFound />} />
            </Routes>
          </main>
          <footer className="wrap footer">
            <p>
              Trailmark Care lists and links to help. It does not give medical advice.{' '}
              <Link to="/about">How we check listings, and your privacy</Link>
            </p>
          </footer>
        </>
      )}
    </>
  )
}

export default App
