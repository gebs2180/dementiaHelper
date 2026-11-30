import { useAuth0 } from '@auth0/auth0-react'
import { useEffect, useState } from 'react'
import { Route, Routes, useLocation } from 'react-router'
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
        <>
          <p className="who">
            Signed in as {user?.email ?? user?.name}.{' '}
            <button type="button" className="link" onClick={() => logout({ logoutParams: { returnTo: window.location.origin } })}>
              Sign out
            </button>
          </p>
          <Routes>
            <Route path="/admin" element={<AdminHome />} />
            <Route path="*" element={<NotFound />} />
          </Routes>
        </>
      )}
    </main>
  )
}

function AdminHome() {
  const api = useApi()
  const [me, setMe] = useState<Me | null>(null)
  const [failed, setFailed] = useState<string | null>(null)

  useEffect(() => {
    api<Me>('GET', '/api/me').then(setMe, (e: Error) => setFailed(e.message))
  }, [api])

  return (
    <>
      <h1>Admin</h1>
      {failed && (
        <p className="error" role="alert">
          {failed}
        </p>
      )}
      {!me && !failed && <Loading />}
      {me && (
        <>
          <p>
            Your access: {me.roles.length ? me.roles.join(', ') : 'none yet'}.
            {me.claimedRoles.includes('ADMIN') && !me.mfa && ' Admin needs a sign-in with multi-factor authentication.'}
          </p>
          <p>The review queue and listing tools come in the next phase.</p>
        </>
      )}
    </>
  )
}
