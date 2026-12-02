import { useAuth0 } from '@auth0/auth0-react'
import { useEffect, useState } from 'react'
import { NavLink, Route, Routes, useLocation } from 'react-router'
import { AdminHome } from './admin/AdminHome'
import { HighlightsPage } from './admin/HighlightsPage'
import { ListingsPage } from './admin/ListingsPage'
import { ReportsQueue } from './admin/ReportsQueue'
import { ResourceEditor } from './admin/ResourceEditor'
import { ReviewQueue } from './admin/ReviewQueue'
import { StaleListings } from './admin/StaleListings'
import { MeContext, canReview, isAdmin } from './admin/types'
import { type Me } from './api'
import { AuthProvider } from './AuthProvider'
import { Loading, NotFound } from './ui'
import { useApi } from './useApi'

/** Admin and reviewer pages, with Auth0 around them. Its own chunk, so families never download Auth0. */
export default function AdminApp() {
  return (
    <AuthProvider>
      <AdminShell />
    </AuthProvider>
  )
}

function AdminShell() {
  const { isLoading, isAuthenticated, user, error, loginWithRedirect, logout } = useAuth0()
  const location = useLocation()
  const login = () => loginWithRedirect({ appState: { returnTo: location.pathname + location.search } })

  return (
    <main id="main">
      {error && (
        <p className="error" role="alert">
          Sign-in error: {error.message}
        </p>
      )}
      {isLoading && <Loading />}
      {!isLoading && !isAuthenticated && (
        <>
          <h1>Admin sign-in</h1>
          <p>For the people who check and update listings. Families don't need an account.</p>
          <button type="button" onClick={login}>
            Sign in
          </button>
        </>
      )}
      {isAuthenticated && (
        <SignedIn
          who={user?.email ?? user?.name}
          onSignOut={() => logout({ logoutParams: { returnTo: window.location.origin } })}
        />
      )}
    </main>
  )
}

function SignedIn({ who, onSignOut }: { who: string | undefined; onSignOut: () => void }) {
  const api = useApi()
  const [me, setMe] = useState<Me | null>(null)
  const [failed, setFailed] = useState<string | null>(null)

  useEffect(() => {
    api<Me>('GET', '/api/me').then(setMe, (e: Error) => setFailed(e.message))
  }, [api])

  return (
    <MeContext value={me}>
      <p className="who">
        Signed in as {who}.{' '}
        <button type="button" className="link" onClick={onSignOut}>
          Sign out
        </button>
      </p>
      {canReview(me) && (
        <nav className="admin-nav" aria-label="Admin">
          <ul>
            <li>
              <NavLink to="/admin" end>
                Overview
              </NavLink>
            </li>
            <li>
              <NavLink to="/admin/review">Review queue</NavLink>
            </li>
            <li>
              <NavLink to="/admin/reports">Problem reports</NavLink>
            </li>
            <li>
              <NavLink to="/admin/stale">Stale listings</NavLink>
            </li>
            <li>
              <NavLink to="/admin/listings" end>
                All listings
              </NavLink>
            </li>
            {isAdmin(me) && (
              <>
                <li>
                  <NavLink to="/admin/listings/new">Add a listing</NavLink>
                </li>
                <li>
                  <NavLink to="/admin/highlights">Good places to start</NavLink>
                </li>
              </>
            )}
          </ul>
        </nav>
      )}
      {failed && (
        <>
          <h1>Admin</h1>
          <p className="error" role="alert">
            {failed}
          </p>
        </>
      )}
      {!me && !failed && <Loading />}
      {me && !canReview(me) && <NoAccess me={me} />}
      {me && canReview(me) && (
        <Routes>
          <Route path="/admin" element={<AdminHome />} />
          <Route path="/admin/review" element={<ReviewQueue />} />
          <Route path="/admin/reports" element={<ReportsQueue />} />
          <Route path="/admin/stale" element={<StaleListings />} />
          <Route path="/admin/listings" element={<ListingsPage />} />
          <Route path="/admin/listings/new" element={<ResourceEditor />} />
          <Route path="/admin/listings/:id" element={<ResourceEditor />} />
          {isAdmin(me) && <Route path="/admin/highlights" element={<HighlightsPage />} />}
          <Route path="*" element={<NotFound />} />
        </Routes>
      )}
    </MeContext>
  )
}

function NoAccess({ me }: { me: Me }) {
  return (
    <>
      <h1>Admin</h1>
      {me.claimedRoles.includes('ADMIN') && !me.mfa ? (
        <p>Admin needs a sign-in with multi-factor authentication. Sign out, then sign in again with your second factor.</p>
      ) : (
        <p>Your account doesn't have access to the admin pages yet. Ask the admin to give you the reviewer role.</p>
      )}
    </>
  )
}
