# Brief: one place to find dementia help

Product name: **Trailmark Care** (Zach, 2026-11-30); the repo and working name stay dementiaHelper. Internal
identifiers use `dementiahelper` and keep it (the Combpatible rename taught us that).

## The problem

Help for people living with dementia and their families is scattered. The Alzheimer's Association covers its own
disease well, but with five separate tools (My ALZ Journey, ALZConnected, TrialMatch, Community Resource Finder,
ALZNavigator) plus a helpline. For the less common types it's worse: Lewy body dementia (LBDA), frontotemporal
dementia (AFTD, CurePSP for PSP/CBD) and vascular dementia (no dedicated U.S. group) each have their own website and
helpline, and none of them puts support groups, local providers and clinical trials together. No app does.

## What we build

A free, installable web app (PWA) where a family member, or a person in the early stage, can find in one place:

1. **Helplines and who to call**: disease-specific and all-dementia lines, always one tap away.
2. **Support groups**: in-person in Columbus, plus phone and online groups that anyone can join.
3. **Clinical trials**: from ClinicalTrials.gov, filtered by dementia type and distance, in plain language.
4. **Providers near you**: dementia-savvy specialists (neurology, geriatrics, neuropsychology, LBDA/AFTD centers),
   plus home health, adult day, memory care, nursing homes and hospice from CMS data.
5. **Family care**: care consultations (COAAA, the Alzheimer's Association chapter), home care agencies, adult day
   programs, placement advice for assisted living and nursing homes, respite grants, legal help (power of attorney),
   Medicare counseling (OSHIIP), state waiver programs, VA benefits, and caregiver education.
6. **Where to start**: a short, rules-based "what should I do next?" guide by diagnosis and stage (later phase).

## What clinics hand out today

A Central Ohio memory-care clinician's patient handout (2026-11-30, in
[research/seed-central-ohio.md](research/seed-central-ohio.md)) is the real "competitor": a static list of about 40
phone numbers and links, organized by the questions families ask. "Would you like to talk to someone about home care?"
"Do you need help finding a nursing home?" "Do you need a power of attorney?" "Do you have Medicare questions?" Three
lessons:

- **Organize by the family's question, not by resource type.** The app's home screen should read like that FAQ.
- **Most of what families need first is practical, not medical:** home care, adult day, placement, legal and
  insurance. Trials and specialists matter, but they come later.
- **The handout can't stay current, and nobody owns updating it.** An app the clinic can point to ("scan this QR
  code") is the version that stays verified.

## Who it's for

Primary: family care partners, usually adult children or spouses, often older themselves. Secondary: people in the
early stage. Designed for tired, stressed people on phones: large type, plain language, few steps.

## Pilot scope (Zach, 2026-11-30)

- **Market: Columbus, Ohio**: the eight counties COAAA serves: Delaware, Fairfield, Fayette, Franklin, Licking,
  Madison, Pickaway and Union (Zach, 2026-11-30). The handout already reaches Delaware, Licking, Fairfield and Pickaway. Online and phone resources are listed nationally.
- **Depth: Lewy body dementia (incl. Parkinson's disease dementia) and FTD (bvFTD, PPA, PSP, CBS)**, on top of an
  all-types base (general helplines, Alzheimer's resources, Eldercare Locator, caregiver programs) that everyone sees.
- **No sign-in for families.** We store nothing about a user's diagnosis or health. An optional saved list works
  through a link, like Combpatible's client link. Only the admin and reviewers sign in (Auth0).
- **PWA first.** Capacitor wrapper for the app stores later, from the same web code.

## Data approach

A curated database we own, never live AI search as the thing users see. Three kinds of sources:

1. **Official APIs** for data that changes constantly: ClinicalTrials.gov API v2 (trials), CMS NPI Registry API
   (clinicians), CMS Provider Data Catalog downloads (nursing homes, home health, hospice). These sync on a schedule.
2. **Curated directory** for nonprofit content (support groups, helplines, programs) that has no API: entered by hand
   at first, later a scheduled crawler that uses an LLM to extract structured records. **Every crawled change waits
   for a human reviewer before it goes live.** We also ask the organizations (LBDA, AFTD, Alzheimer's Association
   Central Ohio chapter, COAAA) to share their data or partner.
3. **AI as a maintenance tool**, behind the scenes: finding new groups, catching dead links and changed details for
   reviewers. Never answering users directly.

Freshness is the hard part. Every listing shows its **source** and **last verified** date, goes stale on a schedule
if nobody re-verifies it, and has a **Report a problem** button.

## Success for the pilot

- Columbus listings verified: every live listing re-verified within its freshness window (90 days for groups).
- Reports resolved within a week; dead phone numbers live for less than a day after a report.
- Weekly returning users, and taps on Call / Directions / Visit (tracked without identifying anyone).
- Two organizations sharing data or linking to us.

## Out of scope for the pilot

Medical advice, symptom checkers or diagnosis; an AI chat assistant; forums or messaging; storing health information;
payments; ads or selling data. Not a HIPAA-covered service, and the design keeps it that way.
