# Architecture

Same stack and infrastructure pattern as Rawmark (`gebs2180/pokemans`) and Combpatible (`gebs2180/lookmate`). Code is
**copied** from Combpatible, the newer and smaller of the two, not shared.

## Stack

Spring Boot 4.1 / Java 25 / Gradle / Spring Modulith / Flyway; Postgres 18 (PostGIS for distance, not pgvector);
React 19 + Vite PWA with react-router; Auth0 (admin and reviewers only); Sentry; Resend (admin and reviewer email
only at first); Docker Compose on its own Hetzner server with Caddy; encrypted nightly backups to R2. OpenAPI-generated
TypeScript types for the web client, as in Combpatible.

## Modules

A modular monolith; `ModularityTest` enforces that modules talk through public services only.

| Module | Owns | From |
|---|---|---|
| `identity` | admin and reviewer users, roles (ADMIN with MFA, REVIEWER) | Combpatible, cut down (no orgs, invites or terms) |
| `notify` | email outbox, Resend | Combpatible |
| `directory` | `resource` (org, support group, helpline, program, provider, facility, trial), dementia-type tags, category tags as a lookup table (not an enum; see below), format (in person / phone / online), location, contact, `source`, `last_verified_at`, status DRAFT → LIVE → STALE → RETIRED; the public search API | New |
| `ingest` | source adapters (ClinicalTrials.gov, NPI Registry, CMS Provider Data, later the crawler), sync runs, and **proposed changes** written into the review queue | New |
| `review` | the review queue (diff of a proposed change against the live record, approve / edit / reject), freshness sweeps, user problem reports | New |
| `tracking` | anonymous outbound-tap counts (Call, Directions, Website) per resource; no user identifiers | Combpatible's pattern |
| `guide` | rules-based "where to start" questions → next steps (phase 3) | Combpatible's `consult` pattern |

Dependencies: ingest → directory, review; review → directory; tracking → directory. Nothing depends on `guide`.

`storage` (photos) is not needed and is not copied.

## Categories

Categories follow the questions families ask (see the clinician handout in
[research/seed-central-ohio.md](research/seed-central-ohio.md)), and the list will grow, so they live in a lookup table
seeded by migration, not a Java enum or a Postgres enum. Starting set: helpline, support group, care consultation,
home care, adult day, placement advice, residential care (assisted living, memory care, nursing home), hospice,
respite, legal, insurance and Medicare, benefits and waivers, veterans, caregiver education, disease education,
clinical trial, specialist. A resource can have several.

Each resource also records **ownership** (nonprofit, government, for-profit) so for-profit listings can be labeled,
and placement services can disclose who pays them.

## Data rules

- **Who may publish what.** Official API data (trials, NPI, CMS) goes live automatically after validation, with its
  source and sync time shown. Anything crawled or LLM-extracted is a *proposed change* and waits for a reviewer.
  Hand entries by the admin go live directly.
- **Freshness.** Each category has a window (support groups 90 days, helplines and programs 180, API data = last
  successful sync). A sweep marks overdue LIVE records STALE: still shown, with a "may be out of date" note, and
  queued for re-verification. Two failed syncs or a confirmed report retires a record.
- **Upserts are idempotent** by `(source, source_id)`: NCT number for trials, NPI for clinicians, CCN for facilities.
- **`market` on every place-bound row** (`columbus-oh` first), as in Combpatible, so a second city is data, not code.
- **Location.** Users give a ZIP code or allow browser location; distance is computed per request and **never
  stored**. Search queries are not logged with location.
- **Jobs** use Postgres as the queue (`FOR UPDATE SKIP LOCKED`), as in Combpatible, so two instances never run the
  same sync row.

## Sources

| Source | What | How | Cadence |
|---|---|---|---|
| ClinicalTrials.gov API v2 | Recruiting dementia studies (conditions: Lewy body, Parkinson disease dementia, FTD, PPA, PSP, CBS, vascular, Alzheimer, MCI) with sites | REST, JSON, no key | Nightly |
| CMS NPI Registry API | Clinicians by taxonomy (neurology, behavioral neurology, geriatric medicine, geriatric psychiatry, neuropsychology) near Columbus | REST, no key, 200 results per call | Weekly |
| CMS Provider Data Catalog | Nursing homes (with star ratings), home health, hospice | Dataset downloads / API | Monthly |
| Clinician handout | About 40 Central Ohio and national resources ([research/seed-central-ohio.md](research/seed-central-ohio.md)) | Verified one by one, then a seed file | Once, then each record's freshness window |
| Hand-curated | Helplines (LBDA Lewy Line, AFTD HelpLine, Alzheimer's Association 24/7, AFA, Dementia Society, Eldercare Locator), Columbus groups, COAAA programs, LBDA Research Centers of Excellence, AFTD medical centers | Admin entry, seed file | Re-verified on freshness window |
| Crawler + LLM extraction | LBDA and AFTD group listings, chapter calendars | Scheduled fetch, Claude extracts records, diff against live, proposed changes to review | Weekly (phase 2) |

NPI listings are only "a clinician of this specialty here"; the app says so and never implies dementia expertise
unless a curated source (LBDA, AFTD center lists) says it.

## How it scales

Same answers as Combpatible's architecture: stateless API, plain Flyway SQL that moves to managed Postgres, `market`
on every row, sources behind an adapter interface so a new source is a new class.
