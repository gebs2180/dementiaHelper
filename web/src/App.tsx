import { lazy, Suspense } from 'react'
import { Link, Route, Routes, useLocation } from 'react-router'
import { HelpBar } from './HelpBar'
import { HomePage } from './pages/HomePage'
import { TextSize } from './TextSize'
import { Loading, NotFound } from './ui'
import { useRouteFocus } from './useRouteFocus'

const AdminApp = lazy(() => import('./AdminApp'))

/** Admin and reviewer pages live under /admin; everything else is public. */
export function isAdminPath(pathname: string) {
  return pathname === '/admin' || pathname.startsWith('/admin/')
}

/**
 * Families never sign in (CLAUDE.md, decisions): their pages render without Auth0, which isn't even downloaded for
 * them. Admins and reviewers get Auth0 around /admin. The help bar is on every page, signed in or not.
 */
function App() {
  const location = useLocation()
  useRouteFocus()
  return (
    <>
      <a className="skip-link" href="#main">
        Skip to content
      </a>
      <HelpBar />
      <header className="topbar">
        <Link to="/" className="brand">
          dementiaHelper
        </Link>
        <TextSize />
      </header>
      {isAdminPath(location.pathname) ? (
        <Suspense fallback={<Loading />}>
          <AdminApp />
        </Suspense>
      ) : (
        <main id="main">
          <Routes>
            <Route path="/" element={<HomePage />} />
            <Route path="*" element={<NotFound />} />
          </Routes>
        </main>
      )}
    </>
  )
}

export default App
