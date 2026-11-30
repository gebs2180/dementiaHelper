# Local development

dementiaHelper runs locally against Postgres with PostGIS in Docker. Admin sign-in needs a development Auth0 tenant
(dementiaHelper's own, not a sibling project's); the public pages need nothing.

## One-time setup

- **JDK 25 and Node 24.**
- **Docker Desktop**, running. Without it the backend can't start locally and the Testcontainers tests are skipped
  rather than failed (CI sets `DEMENTIAHELPER_REQUIRE_DOCKER=true`, so there they fail).
- `cd web; npm.cmd ci`
- For admin sign-in only: copy `web/.env.example` to `web/.env.local` and fill in the dev tenant's domain, the SPA's
  client ID and the API audience (setup in [hosting.md](hosting.md#4-auth0)).

## Run it

Three terminals, from the repo root.

```powershell
docker compose up -d
```

```powershell
cd backend
# Only for admin sign-in; leave these out to run the public pages.
$env:SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI = "https://dev-xxxxxxxx.us.auth0.com/"
$env:SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_AUDIENCES = "https://api.dementiahelper.app"
$env:DEMENTIAHELPER_SECURITY_REQUIRE_ADMIN_MFA = "false"
.\gradlew.bat :app:bootRun
```

```powershell
cd web; npm.cmd run dev
```

- Postgres with PostGIS listens on `127.0.0.1:5432` (database, user and password all `dementiahelper`).
- The backend is on http://localhost:8080 and applies the Flyway migrations on startup. Every default in
  `application.yml` points at the compose database. Emails are off: each one is stored in `email_message` as skipped.
- The web app is on http://localhost:5173 and proxies `/api` to 8080 (`API_PROXY` points it elsewhere).
- `$env:` variables last for that PowerShell window only.

Production uses the `prod` profile, which reads everything from the environment and keeps MFA on for ADMIN
([hosting.md](hosting.md)).

## Smoke test

1. http://localhost:8080/actuator/health shows `{"status":"UP"}`.
2. http://localhost:5173 shows the home page with the help bar (911, 988 and the Alzheimer's Association helpline).
3. The text-size buttons change the text size and keep it after a reload.
4. http://localhost:5173/admin shows the admin sign-in. With the dev tenant set up, signing in shows your roles from
   `/api/me`.

## Tests

```powershell
cd backend; .\gradlew.bat test
```

```powershell
cd web; npm.cmd test; npm.cmd run lint; npm.cmd run build
```

`ModularityTest` checks modules talk only through each other's public services. `DeployConfigTest` reads the
Caddyfile, `compose.prod.yml` and the Dockerfiles as text and checks the security headers and hardening.

## API types

The web app's API types are generated from the backend's OpenAPI description, so a changed endpoint shows up as a
TypeScript error. After changing anything under `/api`:

```powershell
cd backend; .\gradlew.bat test "-Dopenapi.update=true"
```

```powershell
cd web; npm.cmd run api:types
```

The first writes `web/openapi.json`, the second `web/src/api.gen.ts`; commit both. In PowerShell the `-D` argument
must be quoted, or PowerShell splits it at the dot and Gradle reports "Task '.update=true' not found". Without the
flag, `OpenApiSpecTest` fails when `web/openapi.json` is out of date, and CI's `web` job fails when `api.gen.ts` doesn't
match `openapi.json`. Rerun both after merging `main` into a branch that touches the API.
