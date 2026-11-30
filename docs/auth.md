# Auth0 setup

Only the admin and reviewers sign in; families never do. Roles: **ADMIN** (must pass MFA on every login) and
**REVIEWER**. Trailmark Care has **its own Auth0 account** (the free plan allows one tenant per account, and Rawmark
and Combpatible use theirs). One tenant serves local development and, until the plan allows a second, the live site.

The Auth0 names use `trailmarkcare.org` (Zach, 2026-11-30), the one exception to the `dementiahelper` internal
identifiers:

| What | Value |
|---|---|
| API identifier (audience) | `https://api.trailmarkcare.org`, no trailing slash. Can't be changed once created. |
| Roles claim | `https://trailmarkcare.org/roles` |
| MFA claim | `https://trailmarkcare.org/mfa` |
| Issuer | `https://<tenant domain>/`, trailing slash included |

The tenant domain and SPA client ID aren't secrets (the browser sees them) but stay out of the repo: they live in the
repository variables `AUTH0_DOMAIN`, `AUTH0_SPA_CLIENT_ID` and `AUTH0_AUDIENCE` and in the git-ignored
`web/.env.local`.

## Tenant setup

1. **Tenant.** A separate Auth0 account, region US. Settings → Friendly Name: Trailmark Care.
2. **API.** Applications → APIs → Create API: name **Trailmark Care API**, identifier `https://api.trailmarkcare.org`,
   RS256. Then Settings → Access Settings: **Allow Offline Access** on.
3. **SPA.** Applications → Applications → Create Application → Single Page Web Applications, name **Trailmark Care
   Web**. Allowed Callback URLs: `http://localhost:5173/admin, https://trailmarkcare.org/admin` (login returns to
   `/admin`, the only place Auth0 loads). Allowed Logout URLs and Allowed Web Origins: `http://localhost:5173,
   https://trailmarkcare.org`. **Allow Refresh Token Rotation** on. Connections tab: only
   Username-Password-Authentication.
4. **Authorize the SPA on the API.** Applications → APIs → Trailmark Care API → Application Access: Trailmark Care
   Web **Authorized** for user access.
5. **No sign-ups.** Authentication → Database → Username-Password-Authentication → **Disable Sign Ups** on.
6. **Roles.** User Management → Roles: `ADMIN` and `REVIEWER`.
7. **Users.** User Management → Users → Create User (Username-Password-Authentication). Zach sets the password from
   the password manager. Mark the email verified (the app only uses verified emails), then assign the role.
8. **MFA.** Security → Multi-factor Auth: **One-time Password** on; Require Multi-factor Auth: **Never** (the Action
   enforces it for ADMIN).
9. **Action.** Actions → Library → Create Action → Build from scratch, trigger Login / Post Login, name **Trailmark
   claims**. Deploy, then Actions → Triggers → post-login: drag it into the flow and Apply. It must be the only
   Action that sets these claims.

   ```js
   exports.onExecutePostLogin = async (event, api) => {
     const ns = 'https://trailmarkcare.org';
     const roles = event.authorization?.roles ?? [];
     api.accessToken.setCustomClaim(`${ns}/roles`, roles);
     if (event.user.email && event.user.email_verified) {
       api.accessToken.setCustomClaim('email', event.user.email);
     }
     if (roles.includes('ADMIN')) {
       // Admins pass MFA on every login; no token is issued unless they do.
       api.multifactor.enable('any', { allowRememberBrowser: false });
       api.accessToken.setCustomClaim(`${ns}/mfa`, true);
     } else {
       const mfa = (event.authentication?.methods ?? []).some((m) => m.name === 'mfa');
       api.accessToken.setCustomClaim(`${ns}/mfa`, mfa);
     }
   };
   ```

   The Action requires MFA itself because post-login Actions run *before* a policy-triggered MFA prompt, so checking
   `event.authentication.methods` alone misses MFA done in the same login.

## Local

`web/.env.local` (copy of `web/.env.example`) holds the domain, client ID and audience. Start the backend with the
issuer and audience as in [local-dev.md](local-dev.md). MFA is on locally too, since the tenant is shared. Sign in at
`http://localhost:5173/admin`: an ADMIN is asked for the authenticator code, and the page shows the roles and MFA the
backend sees (`/api/me`). Action changes can take a minute; log out and back in for a fresh token.

## Troubleshooting

| Symptom | Fix |
|---|---|
| "Client … is not authorized to access resource server" | Step 4 |
| "Service not found: https://api.trailmarkcare.org" | API identifier and `VITE_AUTH0_AUDIENCE` must match exactly; restart `npm.cmd run dev` after editing `.env.local` |
| "Callback URL mismatch" | Step 3: the callback URLs end in `/admin`; check the port Vite printed |
| Signed in, but back on the home page with `?code=` or `?error=` in the address | The callback isn't `/admin`, so Auth0 never loaded to finish the login; see step 3 |
| Logged out on every reload, or "Missing Refresh Token" | Steps 2 and 3 (offline access, rotation); log out and in |
| Every API call is 401 | Issuer needs the trailing slash; audience `https://api.trailmarkcare.org` |
| Signed in, but `/admin` is 403 | `/api/me` shows the roles claim. Empty: assign the role and check the Action is deployed **and** in the post-login flow. Roles but no MFA: the Action isn't the one above |
| No `email` in `/api/me` | Mark the email verified |
