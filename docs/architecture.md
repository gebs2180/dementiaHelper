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
- **Freshness.** Hand-entered types have a window (support groups 90 days, helplines and programs 180); the review
  module's sweep marks overdue LIVE records STALE: still shown, with a "may be out of date" note, and queued for
  re-verification. **API listings** (the `ingest` module owns this rule): a listing goes STALE when its source's last
  sync failed (every listing not confirmed since that run started), or when it hasn't been confirmed within the
  source's `max-age` (trials 2 days, NPI 8, CMS 35; checked hourly). A successful sync that still has the record makes
  it LIVE again. Nothing is retired automatically: a record gone from the source becomes a RETIRE proposal.
- **What a sync applies by itself.** New records and small edits from an official API apply directly. A changed
  phone, a changed ZIP code or a move of more than a mile becomes an UPDATE proposal, and the listing keeps its old
  details until a reviewer decides. A read with fewer than half the shown listings (at 20 or more) fails as
  incomplete before changing anything. A change a reviewer rejected is not proposed again, a pending change a person
  proposed wins over the source, and ownership or disclosure a reviewer set is kept when the source has none.
- **Upserts are idempotent** by `(source, source_id)`: NCT number for trials, NPI for clinicians, CCN for facilities.
- **`market` on every place-bound row** (`columbus-oh` first), as in Combpatible, so a second city is data, not code.
- **Location.** Users give a ZIP code or allow browser location; distance is computed per request and **never
  stored**. Search queries are not logged with location.
- **Jobs** use Postgres as the queue (`FOR UPDATE SKIP LOCKED`), as in Combpatible, so two instances never run the
  same sync row.

## Sources

| Source | What | How | Cadence |
|---|---|---|---|
| ClinicalTrials.gov API v2 | Recruiting dementia studies (Lewy body, Parkinson disease dementia, FTD, PPA, PSP, CBS, vascular, Alzheimer, mixed; MCI-only studies are left out) with an Ohio site, listed at the site nearest Columbus. Studies open to remote participants go to review as online listings. Title and summary are the source's own text; contact names and emails are not kept | REST, JSON, no key, 1 request/s | Daily 2:00 |
| CMS NPI Registry API | Individual clinicians (NPI-1) by taxonomy (neurology, behavioral neurology, geriatric medicine, geriatric psychiatry, clinical neuropsychology) practicing in the pilot counties | REST, no key, 200 results per call, 1 request/s | Sundays 3:00 |
| CMS Provider Data Catalog | Nursing homes, home health and hospice in the pilot counties, as three sources (`cms-nursing-homes`, `cms-home-health`, `cms-hospice`) so each fails on its own. Ownership is kept; star ratings are not shown | Datastore API, no key | 5th of each month 4:00 |
| Census ZCTA points | Ohio ZIP code points in `postal_code` (V7): internal points of 2020 ZCTAs from the 2024 Gazetteer file, with county from the 2020 ZCTA-to-county relationship file (largest land share). Regenerate with `backend/tools/zcta_ohio_migration.py` | Files pinned by SHA-256 | When a new vintage matters |
| Clinician handout | About 40 Central Ohio and national resources ([research/seed-central-ohio.md](research/seed-central-ohio.md)) | Verified one by one, then a seed file | Once, then each record's freshness window |
| Hand-curated | Helplines (LBDA Lewy Line, AFTD HelpLine, Alzheimer's Association 24/7, AFA, Dementia Society, Eldercare Locator), Columbus groups, COAAA programs, LBDA Research Centers of Excellence, AFTD medical centers | Admin entry, seed file | Re-verified on freshness window |
| Crawler + LLM extraction | LBDA and AFTD group listings, chapter calendars | Scheduled fetch, Claude extracts records, diff against live, proposed changes to review | Weekly (phase 2) |

Pilot counties are the eight COAAA counties: Delaware, Fairfield, Fayette, Franklin, Licking, Madison, Pickaway and
Union (`Pilot.java`). Sync runs are queued and recorded in `sync_run` (counts and outcome); admins see them at
`GET /api/admin/ingest/sources` and `/runs`, and queue one with `POST /api/admin/ingest/sources/{source}/runs`. Every
request sends the User-Agent `TrailmarkCare/0.1 (+https://trailmarkcare.org)`.

NPI listings are only "a clinician of this specialty here"; the app says so and never implies dementia expertise
unless a curated source (LBDA, AFTD center lists) says it.

## How it scales

Same answers as Combpatible's architecture: stateless API, plain Flyway SQL that moves to managed Postgres, `market`
on every row, sources behind an adapter interface so a new source is a new class.
