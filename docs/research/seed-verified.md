# Seed verification results (2026-11-30)

Phase 1, step 4. Research only: no code, no migrations. The data is in [seed-verified.csv](seed-verified.csv), built
from the clinician handout [seed-central-ohio.md](seed-central-ohio.md) plus added groups, helplines and programs.
Nothing here has been reviewed by a human yet, and I contacted no one.

## How "verified" was decided

- **verified:** the facts in the row come from the organization's own page (or an official directory such as the CMS
  page for OSHIIP) that I read on 2026-11-30. `source_url` is that page.
- **changed:** the organization exists, but a phone, address, name, domain or scope differs from the handout. `notes`
  says what.
- **not-found:** I could not read an official page that confirms the entry. Any handout values stay in `notes` only
  and the `phone` and `address` fields are blank, so nothing unconfirmed can load as fact.
- Facts that appeared only in search summaries are marked "secondary" in `notes` and are never in the data columns.
- Blank `ownership` means I could not tell. Ownership marked "our reading" is inferred, so the reviewer should confirm.

## Counts

62 rows: **38 verified, 11 changed, 13 not-found.**

| Group | Rows |
|---|---|
| Handout entries checked | 40 |
| Added by this research | 22 (groups, helplines, waivers, county respite partners, research centers) |

By category: home_care 9, respite 9, adult_day 8, support_group 6, helpline 6, benefits_waivers 5, caregiver_education 4,
disease_education 3, specialist 3, care_consultation 2, legal 2, placement_advice 2, veterans 2, insurance_medicare 1.

By ownership: nonprofit 24, government 20, for-profit 12, unknown 6 (all adult day or similar rows with no page read).

By place: Franklin 19, Licking 3, Delaware 2, Fairfield 2, Pickaway 2, Fayette 1, Madison 1, Union 1, national or
no county 31 (19 are national).

Categories with **no rows:** residential_care, hospice, clinical_trial. See gaps.

## Handout entries that changed

| Handout entry | What changed |
|---|---|
| COAAA 614-645-7250 | That is the PASSPORT intake line. Main line is 800-589-7277. |
| Alzheimer's Association care consultation 614-457-6003 | Number not on any chapter page. Use the 24/7 Helpline 800-272-3900 until a call confirms it. |
| Pro Seniors 800-488-6070 | Number not found. Site shows 513-345-4160 and describes Southwest Ohio. Unclear whether it serves Central Ohio. |
| Ohio Legal Help seniors guide | Page is now an "Estates and Powers of Attorney" menu. No phone. |
| Ohio Department of Aging 866-243-5678 | Main line shown as 800-266-4346. 866-243-5678 is described in search summaries as a route to the local area agency. |
| Rosalynn Carter Institute | Merged into The Carter Center. Now a program, with no family helpline. |
| Right at Home | Columbus page shows 614-734-1110, not 614-575-8500. |
| BrightStar Care NW/E | Page shows 614-500-7874, not 614-442-1000. |
| Home Care Assistance | Now TheKey. New domain. Phone matches. |
| Griswold Home Care | New domain and phone 614-447-2100, not 614-368-7624. |
| Pickaway County Senior Center | "#565" is a P.O. Box. Adult day hours conflict between two pages. |
| ADEAR | Renamed (Alzheimer's and related Dementias Education and Referral Center). Phone and email match. |
| Kemper House | Not in Worthington or anywhere in Columbus. Only two sites, both near Cleveland. Do not list. |

Phone matches the handout and the page was read: Assisted Living Locators, OSHIIP, Alzheimer's Association helpline,
ADEAR, AFTD, Visiting Angels Columbus West, Home Instead, Capital Health Home Care, Always There Home Care.

## Needs a phone call before going live

1. **Alzheimer's Association Central Ohio:** confirm 614-457-6003 and the Columbus address; get real group days, times
   and places (the group finder was not readable).
2. **Oasis Senior Advisors:** current number (handout number not found; a search suggested a different one) and how it is
   paid. The disclosure field is a placeholder until then.
3. **Pro Seniors:** does it serve Franklin and the COAAA counties? Does it help with powers of attorney?
4. **Ohio Department of Aging:** which of 800-266-4346 and 866-243-5678 is for what.
5. **Eldercare Locator:** the site returned 404 everywhere I tried. Confirm it has moved, and the phone (a search summary
   said 1-800-677-1116).
6. **Adult day programs with no official page found:** Forest Hills (Franklin), Washington's Intergenerational Daycare
   (Franklin), Willow Brook by Day (Delaware; confirm street name), Carol Strawn Center and Heritage Hall (Licking;
   handout map link mismatch), Samaritan Center (Fairfield; Salvation Army; "#517"). Confirm each exists, takes people
   with dementia, hours and cost. Check whether Licking County Aging Partners runs the two Newark programs.
7. **Pickaway adult day:** Mon-Thu or Mon and Wed? Cost?
8. **Compassionate Caregivers:** the site blocks automated readers. Phone check only.
9. **Kemper House:** what, if anything, is at 800 Proprietors Rd, Worthington?
10. **Franklin County Senior Options and Assisted Living Waiver:** program pages not read; confirm the intake number.
11. **OSU Golden Buckeye Center groups:** the three groups were seen in the browser but day, time, address and phone were
    not recorded. Re-read the events page before adding them.
12. **Ownership blanks and the for-profit disclosure text** on every home care and placement row.
13. **Hilarity for Charity:** is the respite grant open now?

## Gaps

By dementia type:

- **Frontotemporal degeneration:** one national helpline (AFTD) and no Columbus group. AFTD's Ohio page links to an
  external group and center locator that I could not read.
- **Lewy body dementia:** better covered. OSU is an LBDA Research Center of Excellence, OSU Golden Buckeye runs two LBD
  groups, and there is a national online group (Insight). LBDA's own Ohio group list was not readable (JavaScript).
- **Vascular dementia:** nothing type-specific. The brief says no such organization exists, so general resources cover it.
- **PSP and corticobasal degeneration:** CurePSP line only. Its group lists are PDFs I did not read, and no Ohio group
  was named.

By category:

- **Clinical trials:** none added. The data plan says trial data comes from the ClinicalTrials.gov API, not this list.
  The OSU and LBDA trial contacts are in `notes`.
- **Residential care and hospice:** none. Out of scope for the handout and I did not research them; they need a
  separate source.
- **Care consultation and groups run by hospitals or churches:** none confirmed. OhioHealth, Licking County and faith
  groups returned nothing on official pages.
- **Veterans:** national VA caregiver line only. No Columbus VA caregiver team was found.
- **Legal:** the free legal helpline covering Central Ohio is unclear (see Pro Seniors).

By county (counting only rows with a county):

- **Franklin:** the best covered, but much of it is for-profit home care or programs I could not verify.
- **Delaware, Fairfield, Licking, Pickaway, Fayette, Madison, Union:** only a respite partner each, plus unverified adult
  day for Delaware, Fairfield and Licking. No support group or care consultation row in any of them except through
  COAAA's online group.
- **Morrow:** nothing. It is not on COAAA's respite list; confirm whether it belongs in the pilot area.

## Notes for the reviewer

- COAAA's county list came from its respite page, which names eight counties (Delaware, Fairfield, Fayette, Franklin,
  Licking, Madison, Pickaway, Union). Its homepage says eight counties but shows the names only in an image.
- Many county respite partners are listed from COAAA's page only. Their own sites were not read.
- For-profit home care rows have no price statement. All are franchises or similar; the handout says "all are for-profit".
  Ownership not stated on the page for Capital Health, Always There and Compassionate Caregivers.
- The CSV `disclosure` field is filled only where a page stated how the business is paid, or where payment is unknown.
- Some national rows (Caregiver Action Network, Family Caregiver Alliance, Carter Center, Teepa Snow) are not dementia
  specific. The reviewer may drop them.

## Data-sharing outreach candidates

For Zach to contact, if he chooses. I contacted no one.

| Organization | Why |
|---|---|
| Central Ohio Area Agency on Aging | Owns the county respite and PASSPORT network; could supply a current provider list. |
| Alzheimer's Association Central Ohio Chapter | Holds the real list of support groups, which is not public in readable form. |
| OSU Golden Buckeye Center and Center for Cognitive and Memory Disorders | LBD groups and an LBDA Research Center of Excellence. |
| Lewy Body Dementia Association | Group finder and research-center data. |
| AFTD | Group and diagnostic center locator. It announced a data-sharing collaboration with C-Path on 2026-11-10 (homepage), so it may be open to one. |
| Licking County Aging Partners | Adult day and respite in a county with almost nothing verified. |

Outreach timing (before or after launch) is still an open question in CLAUDE.md.
