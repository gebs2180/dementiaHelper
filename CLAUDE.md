# Trailmark Care: dementia resources in one place

Product name: **Trailmark Care** (repo and working name dementiaHelper). Internal identifiers are `dementiahelper`
(package `com.dementiahelper`, Gradle, database, containers, GHCR images, `dementiahelper.*` config keys,
`DEMENTIAHELPER_*` variables) and stay that way; don't rename them to `trailmark`. The one exception is the Auth0
names, which use `trailmarkcare.org` (Zach, 2026-11-30): API identifier `https://api.trailmarkcare.org`, claims
`https://trailmarkcare.org/roles` and `/mfa`.

Helps people living with dementia and their families find support groups, helplines, clinical trials, providers and
family-care services in one app. Columbus, Ohio first. Read [docs/brief.md](docs/brief.md) before product decisions
and [docs/architecture.md](docs/architecture.md) before code.

**Sibling projects:** the stack and infrastructure accounts are Rawmark's (`gebs2180/pokemans`) and Combpatible's
(`gebs2180/lookmate`). Code is copied from Combpatible, not shared: a fix there doesn't reach here.

**Orchestrating?** Start with [docs/orchestrator-handoff.md](docs/orchestrator-handoff.md).

## Decisions

- **Product name: Trailmark Care** (Zach, 2026-11-30), picked from a shortlist with a clinician's input. Web and
  app-store checks found no conflict in caregiving or health; a TRAILMARK mark exists for insurance and financial
  services (Trailmark Inc., 2017), so get a trademark check on USPTO TSDR or from a lawyer before printing it on
  handouts. "Dementia" goes in the app-store subtitle, not the icon label.
- **Primary domain: trailmarkcare.org** (Zach, 2026-11-30), registered at Cloudflare.
- **Pilot market: Columbus, Ohio** (Zach, 2026-11-30): the eight COAAA counties (Delaware, Fairfield, Fayette,
  Franklin, Licking, Madison, Pickaway, Union), as in `Pilot.java`. Phone and online resources are listed nationally.
- **Depth: Lewy body dementia and FTD, on an all-types base** (Zach, 2026-11-30). General resources show for every
  type.
- **No sign-in for families** (Zach, 2026-11-30). We store nothing about a user's diagnosis or health. Admin and
  reviewers sign in with Auth0; ADMIN needs MFA.
- **PWA first; Capacitor for the app stores later** (Zach, 2026-11-30).
- **Design direction: service-style, NHS/GOV.UK patterns with Trailmark green, Atkinson Hyperlegible** (Zach,
  2026-12-01), replacing B · Trail (2026-11-30). Their patterns only, none of their logos or names. Tokens are at the
  top of `web/src/index.css`; the canvas and screenshots are listed in [docs/design/README.md](docs/design/README.md).
- **Stack: Combpatible's** (Zach, 2026-11-30), with PostGIS in place of pgvector and no photo storage.
- **Data: a curated database, not live AI search** (Zach, 2026-11-30). Official APIs sync automatically; crawled or
  LLM-extracted changes wait for human review. See [docs/architecture.md](docs/architecture.md).
- **Hosting: its own Hetzner server**, same accounts as the sibling projects, its own Auth0 tenant and database.
- **Dementia type filter: type-specific first** (Zach, 2026-11-30). Choosing a type lists the ones tagged for it
  first, under their own heading, then the general ones under "For all types of dementia"; if none are tagged for it,
  one line says so.
- **Numbered pages, not "Show more"** (Zach, 2026-11-30): ten per page, Back and Next, the page number in the URL
  (`?page=`), so every result is reachable and browser Back and shared links work.
- **Good places to start** (Zach, 2026-12-02). Admins can highlight up to 3 listings per topic (category), shown above
  the full list on page 1 only, under "Good places to start" with the intro "These can help you find the right
  service." Only services whose job is pointing families to other help qualify (helplines, COAAA, the Alzheimer's
  Association chapter), never one provider over its competitors: providers, facilities and studies can't be picked.
  Single support groups may be picked (Zach, 2026-12-02).
  Each has a short, plain reason families see (at most 120 characters). Highlighted listings also stay in the full list
  in their usual place, so the list and its counts are the same on every page. Families see a highlight only while its
  listing is live and fits their filters. Chosen in the admin screen (`/admin/highlights`); never set in seed data or
  migrations. Table and change log in `V9`.
- **Report a problem limits** (Zach, 2026-11-30): 5 per address and 20 per listing per hour, and a 1,000-per-hour
  total backstop that alerts instead of silently refusing.

## Defaults to confirm (ask before changing; record the answer here)

- Freshness windows: support groups 90 days, helplines and programs 180 days (`dementiahelper.review.freshness.*`).
- LLM for crawler extraction (phase 2): Claude via the Anthropic API.
- **Listing policy for for-profit providers** (home care franchises, placement advisors): list them, labeled
  for-profit and not endorsed, with placement services disclosing who pays them? Proposed, not decided.
- Whether to offer the app to the clinic whose handout seeded the list, as a QR code on the handout. Zach's call, and
  his to raise.
- Whether to contact LBDA, AFTD, the Alzheimer's Association Central Ohio chapter and COAAA about data sharing before
  or after the pilot launches. Zach sends any outreach himself.

## Working here

- Backend: `cd backend && .\gradlew.bat test`. Web: `cd web && npm.cmd test && npm.cmd run lint && npm.cmd run build`.
  Docker must be running or the Testcontainers tests are skipped.
- API changes: `.\gradlew.bat test "-Dopenapi.update=true"` (quoted, or PowerShell splits it), then `npm.cmd run api:types` in `web/`. CI checks both.
- Schema: Flyway migrations in `backend/app/src/main/resources/db/migration`. Never edit a merged one; add `V<n>`.
- Modules talk through public services only; `ModularityTest` enforces it.

## Non-negotiables

- **No medical advice.** We list and link; we don't diagnose, recommend treatments or rank doctors by quality.
- **Every listing shows its source and last-verified date**, and has Report a problem.
- **Nothing AI-generated reaches users without a human reviewer.** No user-facing chatbot.
- **Help is always one tap away:** 911 and 988 and the main helplines on every page.
- **No health data about users.** No accounts for families, no location stored, no ads, no third-party trackers.
- **Accessible for older users:** WCAG 2.2 AA, large tap targets, adjustable text size, plain language (about grade 6),
  works on slow phones.
- **Respect sources:** follow robots.txt and terms; prefer partnership over scraping.
- Personal accounts and infrastructure only.

## Compact instructions

Keep PR numbers, open decisions, file paths and test status.
