# Orchestrator handoff

State, standing instructions and next steps for the main session ("dementiaHelper main session").

## Standing instructions

- This session talks with Zach and reviews; build work goes to its own sessions, at most two heavy ones at once.
- Every build brief names the files or area, what done looks like, the shared files and the merge order, reserves its
  Flyway `V<n>`, and includes **Known pitfalls** below and the `/code-review` line: medium by default, high for auth
  and security, skipped for docs-only.
- Ask before changing a "default to confirm" in CLAUDE.md, and record the answer there.

## Known pitfalls

Carried over from Combpatible; add new ones here in the PR that fixes them.

- **Migration numbers collide or merge out of order.** Reserve each session's `V<n>` in its brief, and keep the
  higher-numbered PR's auto-merge off until the lower one has merged.
- **API files go stale after merging `main`.** A branch that touches the API reruns
  `.\gradlew.bat test "-Dopenapi.update=true"` (quoted in PowerShell) and `npm.cmd run api:types` in `web/`.
- **Local backend tests pass with Docker off.** Testcontainers tests are skipped, not failed. Check Docker is running.
- **A passing build isn't a working screen.** For UI work, open the page in a browser and use it.
- **Modules talk through public services only.** `ModularityTest` fails otherwise.
- **Don't copy Combpatible's names.** Copied code must say `dementiahelper`, never `lookmate` or Combpatible, in
  packages, config keys, images and user-facing text.
- **Never invent resource data.** Phone numbers, groups and addresses come from a cited source. Test fixtures are
  obviously fake (555 numbers, "Test Support Group").
- **Secrets never pass through a session.** Zach sets keys; check `.env` files only with masked output.

## Plan

### Phase 0: scaffold (one session)

Copy Combpatible's backend, web, deploy and CI into this repo, minus `storage`, `stylists`, `intake`, `matching`,
`consult` and Combpatible's design. Rename to `dementiahelper`. Swap pgvector for PostGIS. Cut `identity` down to
ADMIN and REVIEWER. Write the whole phase 1 schema in `V2__directory_domain.sql` (resource, tags, source, sync run,
proposed change, problem report, tap counts) so phase 1 modules can build in parallel. Done: CI green, empty app runs
locally, `ModularityTest` passes, branch protection on `main`.

### Phase 1: the directory (two sessions at a time)

1. `directory` + `review`: admin entry, review queue, freshness sweep, problem reports, public search API.
2. `ingest`: ClinicalTrials.gov and NPI adapters, CMS facility import.
3. Web: the family-facing app (home with help-now bar, browse by need, search by ZIP, listing pages, trials in plain
   language) and admin screens. Design direction first, as a prototype Zach picks from.
4. Seed data research (no code): the verified Columbus and national list with sources, as a seed file for review.
   Start from [research/seed-central-ohio.md](research/seed-central-ohio.md) (a clinician's handout, all unverified),
   then add support groups, LBDA/AFTD centers and helplines.

Order: 1 and 4 first; then 2 and 3.

### Phase 2

Crawler with LLM extraction into the review queue; outreach to LBDA, AFTD, the Alzheimer's Association Central Ohio
chapter and COAAA (Zach sends it); hosting runbook and first deploy.

### Phase 3

"Where to start" guide; Capacitor app-store builds; a second market or the remaining dementia types.

## Where things are

Phase 0 scaffold (the code started as a trimmed copy of Combpatible's; nothing is shared with it).

- **Docs:** [brief.md](brief.md), [architecture.md](architecture.md), [local-dev.md](local-dev.md) (run, test, API
  types), [auth.md](auth.md) (Auth0 tenant setup), [hosting.md](hosting.md) (plan only: own Hetzner server, Auth0 tenant and R2 backup bucket).
- **Backend** `backend/app/src/main/java/com/dementiahelper/`: `identity` (ADMIN with MFA, REVIEWER; `/api/me`),
  `notify` (outbox plus Resend, no templates yet), shared `api` (errors, OpenAPI) and `persistence`, and empty `directory`, `ingest`,
  `review` and `tracking` for phase 1.
- **Schema** `backend/app/src/main/resources/db/migration`: `V1` platform tables, `V2__directory_domain.sql` the whole
  phase 1 schema (PostGIS), `V3__categories_ownership_county.sql` the `category` lookup table (seeded) with the
  `resource_category` join, `ownership`, `disclosure` and `county` on resource. `V6__ingest_sources.sql` the API
  sources and sync counts, `V7__ohio_postal_codes.sql` Ohio ZIP points (Census 2024 Gazetteer, 2020 ZCTAs). **The next free
  migration is V8.**
- **Tests:** `ModularityTest`, `OpenApiSpecTest` (writes `web/openapi.json`), `DeployConfigTest` (Caddyfile, compose
  and Dockerfile hardening), Testcontainers on `postgis/postgis:18-3.6`.
- **Web** `web/src/`: the PWA shell, `HelpBar` (911, 988, 800-272-3900) on every page, `TextSize`, a lazy `AdminApp`
  with Auth0 sign-in, `api.gen.ts` from `npm.cmd run api:types`.
- **Deploy** `deploy/`: `compose.prod.yml`, `Caddyfile`, `.env.example`, `deploy.sh`, `prod-check.sh`, `backup/`.
- **CI** `.github/`: `ci.yml` (required checks `backend` and `web`), `images.yml` (GHCR), `dependabot.yml`.
