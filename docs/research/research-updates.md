# Research updates: how Trailmark Care could show families trustworthy news (2026-11-30)

Research only: no app code. Nothing here has been reviewed by a human. I signed up for nothing, accepted no terms,
created no API key and contacted no one. Every fact has a URL and was checked on **2026-11-30** unless marked
otherwise. Anything I could not read is marked **UNCONFIRMED**. Several sites refused automated fetches (see
"Blocked pages"), so some gaps are real gaps, not "no". Quotes from sources are short and verbatim.

## Recommendation for the first version

1. **Build Option 2, the clinician's pick, as the engine.** It is the only path where every term I could read is
   clear. A weekly PubMed query goes to a reviewer-only list. The clinician picks a few items and writes or approves
   2-3 plain sentences each. We show **our own sentences, plus title, journal, date and a link to PubMed**. We never
   show the abstract, because NLM says abstract copyright may belong to publishers or authors (quotes below).
2. **Do Option 3 at the same time. It costs almost nothing.** Add a "What's being studied" link on the research page
   that goes to the existing trials section (ClinicalTrials.gov sync, already built per
   [architecture.md](../architecture.md)).
3. **Do Option 1 by hand, not by sync, for now.** No family-facing source I checked has a feed we may poll:
   - MedlinePlus says its feeds "are for personal use only" and its robots.txt disallows `/feeds/topics/`.
   - NIA and Alzheimers.gov sit behind a human-verification wall (a CAPTCHA-style check) that we must not get around.
   - AFTD returned 403 to fetches, and its robots.txt disallows ClaudeBot site-wide.
   - Alzheimer's Association, LBDA and CurePSP show no feed. UNCONFIRMED whether any exists.
   - The one feed I did confirm is Alzforum's, and it is written for scientists.

   So v1 lets a reviewer paste a link to a post from a short approved publisher list. The reviewer types the title,
   publisher and date and the item goes through the normal review queue. Text links are what the Alzheimer's
   Association terms permit. Automated sync can come later, after a partnership email or after the unconfirmed
   items below are settled.
4. **Start small:** one "Research news" page with the weekly clinician picks (target 2-4 a month), a handful of
   hand-added links, and the "news, not advice" note on every item. A person reads every item before it shows.

Why not sync Option 1 first: it fits the "we don't rewrite anything" idea best, but today it needs either scraping
pages whose terms I could not read, or feeds we may not use. Why Option 2 can start now: PubMed's rules are public,
it needs no key at our volume, and the clinician's judgment is the trust signal families ask about.

## What each source allows

"Auto-fetch OK?" means: do robots.txt and the readable terms allow a script to poll it. "Link + title" means a
reviewer may show title, publisher, date and a link.

| Source | Family-facing research page, and how often | Feed / API | Link + title | Auto-fetch OK? | Plain? Slant? |
|---|---|---|---|---|---|
| **NIA / Alzheimers.gov** ([nia.nih.gov](https://www.nia.nih.gov/), [alzheimers.gov](https://www.alzheimers.gov/)) | UNCONFIRMED. Pages could not be read | UNCONFIRMED | Government; an archived NIA policy says the public may reproduce NIA information "except for documents that state another copyright policy applies" ([2020 archive of the policy page](https://webarchive.library.unt.edu/web/20201218040315/https://www.nia.nih.gov/about/policies); live page UNCONFIRMED). Link is fine | **No.** `robots.txt` on both returned a "Human Verification" challenge page, not the file, when I fetched with curl | Government, no commercial slant. Reading level UNCONFIRMED |
| **NIH News in Health** ([newsinhealth.nih.gov](https://newsinhealth.nih.gov/)) | Monthly newsletter. Dementia pages UNCONFIRMED. Page fetches returned 403 | UNCONFIRMED | A search summary says the material is not copyrighted and asks reprinters to acknowledge it ([NIH page](https://newsinhealth.nih.gov/taxonomy/term/891)). Exact text UNCONFIRMED | [robots.txt](https://newsinhealth.nih.gov/robots.txt) disallows only admin and system paths (`/search/`, `/admin/`, etc.), but page fetches got 403 | Government. Written for the public |
| **MedlinePlus** ([topic: Alzheimer's](https://medlineplus.gov/alzheimersdisease.html), [Lewy body](https://medlineplus.gov/lewybodydementia.html)) | Topic pages, updated 2025-03-12 and 2023-12-26. "What's New" is monthly and was not about dementia. A topic page for FTD or vascular dementia was not found. UNCONFIRMED | Web service, free, no registration. RSS per topic | Yes; government content may be linked freely | **API yes, RSS no.** API cap is 85 requests a minute per IP. RSS is for personal use and `/feeds/topics/` is disallowed in [robots.txt](https://medlineplus.gov/robots.txt) | Plain. Government (NLM). Links out to nonprofits and clinics. It is a reference, not news |
| **Alzheimer's Association** ([news](https://www.alz.org/news), [research hub](https://www.alz.org/alzheimers-dementia/research-and-progress)) | News releases about 4-5 a month (latest 2026-11-18). The research hub is static, no dated items. Blog is infrequent | None linked. UNCONFIRMED whether one exists | **Yes, text links only** (quotes below) | robots.txt allows everything except `/cmsctx/`. Terms do not mention automated access. UNCONFIRMED | Plain. Heavy donation and advocacy calls, sponsor content. States "There is no paid advertising hosted on alz.org" |
| **LBDA** ([research](https://www.lbda.org/research), [news](https://www.lbda.org/research/news)) | News list did not render, so dates UNCONFIRMED. Newsletter "Lewy Digest" is sign-up only, no public archive found | None found | No linking policy found. Reproduction barred (quotes below). A plain link is low risk, but the terms say nothing on it. UNCONFIRMED | robots.txt allows all. Terms say nothing on automation | Mostly plain. Donation calls. The advisory council includes biotech companies |
| **AFTD** ([theaftd.org](https://www.theaftd.org/)) | UNCONFIRMED. Every page returned 403 | UNCONFIRMED | UNCONFIRMED (terms unread) | robots.txt: "crawl-delay: 180", `Content-Signal: search=yes,ai-train=no,use=reference`, and `User-agent: ClaudeBot` is `Disallow: /`. See [robots.txt](https://www.theaftd.org/robots.txt) | UNCONFIRMED |
| **CurePSP** ([news](https://www.psp.org/news)) | About 3-4 posts a month (latest 2026-11-18). Mix of news, blog, grants and job posts | None found | The [policies page](https://www.psp.org/about-curepsp/policies) has no linking or reuse clause. Footer: "©2026 CurePSP, Inc., unless attribution otherwise noted." UNCONFIRMED | [robots.txt](https://www.psp.org/robots.txt) disallows nothing | Mostly plain. **Most industry-facing**: its own policy says engaging with "pharmaceutical companies" and it may be paid by them "to aid in clinical trials"; posts include sponsor and trial updates |
| **Cochrane plain-language summaries** ([cochrane.org](https://www.cochrane.org/evidence), [Library](https://www.cochranelibrary.com/)) | Summaries are written for lay readers. Dementia browse page and feeds UNCONFIRMED (Library returned 403) | UNCONFIRMED | UNCONFIRMED. A helper said the [site terms](https://www.cochrane.org/website-terms-and-conditions) limit automated access and text mining. I did not read the exact clauses | **No.** [Library robots.txt](https://www.cochranelibrary.com/robots.txt) disallows a user-agent named "Claude" site-wide and several other bots | Plainest of all, nonprofit evidence synthesis. No commercial slant seen |
| **Alzforum** ([alzforum.org](https://www.alzforum.org/)) | News several times a week (latest items 2026-11-18 to 11-25). **Written for researchers, not families** (preclinical, biomarker and trial coverage). Not suitable for families | [RSS feeds](https://www.alzforum.org/rss-feeds): All News, Papers of the Week | Terms last updated 2024-01-01 ([terms](https://www.alzforum.org/about-us/terms-service), [copyright](https://www.alzforum.org/about-us/termspolicieslegal/copyright)); I did not capture exact clauses. UNCONFIRMED | [robots.txt](https://www.alzforum.org/robots.txt): Crawl-delay 10 | Nonprofit foundation: "does not endorse any specific product or scientific approach." Funders UNCONFIRMED |
| **Alzheimer's Society (UK)** ([research news](https://www.alzheimers.org.uk/research/our-research/dementia-research-news)) | Latest items 2026-11-17 to 11-20. Plain English for families | RSS UNCONFIRMED | [Terms](https://www.alzheimers.org.uk/legal-information/terms-disclaimer) exist; reuse for news items UNCONFIRMED | robots.txt UNCONFIRMED | Charity with fundraising. UK context, so some items will not apply to US care |
| **Alzheimer's Research UK** ([news](https://www.alzheimersresearchuk.org/news/)) | Latest 2026-11-25. Plain English with some detail | UNCONFIRMED | UNCONFIRMED | UNCONFIRMED | A research funder, so it reports on work it paid for. UK |
| **Lewy Body Resource Center** ([site](https://www.lewybodyresourcecenter.org/)) | Articles on 2026-10-08, 10-25, 10-31 and 11-08 | UNCONFIRMED | UNCONFIRMED | UNCONFIRMED | Family-friendly, LBD only. Who runs it and who funds it: UNCONFIRMED |
| **ADDF Cognitive Vitality** ([page](https://www.alzdiscovery.org/cognitive-vitality)) | Ratings of drugs and supplements, updated 2026-10-10. Not news. It rates products, which brushes against "no medical advice" | UNCONFIRMED | [Terms](https://www.alzdiscovery.org/terms-and-conditions) dated 2016. UNCONFIRMED | UNCONFIRMED | Foundation opinion on products. **Not recommended** |
| **Alzheimer Society of Canada**, Mayo Clinic ADRC, Ohio State Wexner, NIH ADRCs, Dementia UK | Not assessed beyond a homepage. I found no dedicated research-news page for Ohio State | UNCONFIRMED | UNCONFIRMED | UNCONFIRMED | UNCONFIRMED |

### Terms text that decides the question

- **Alzheimer's Association**, [terms of use](https://www.alz.org/about/terms-of-use), 2026-11-30:
  "The Alzheimer's Association permits text links to the content on our website" and "Links to the Alzheimer's
  Association website should be text only." Also "The Alzheimer's Association retains copyright on the content of
  this site unless otherwise noted." Reuse needs an emailed request ("To request permission to use information from
  this website, send an email describing the intended use"). So: link plus our own title field is fine; no excerpts.
- **LBDA**, [terms and policies](https://www.lbda.org/terms-and-policies), 2026-11-30: "You may not sell, republish,
  reproduce, post, broadcast or modify the Material", and use is "solely for your personal, noncommercial use." So no
  excerpts. A link with a title is not addressed. Ask before relying on that.
- **MedlinePlus**, [copyright page](https://medlineplus.gov/about/using/usingcontent/) (updated 2026-11-23): "You may
  reproduce, redistribute, and link freely to non-copyrighted content, including on social media." Attribution is
  required: "Courtesy of MedlinePlus from the National Library of Medicine." Copyrighted items (the A.D.A.M.
  encyclopedia, drug and herb pages, most images) "require the written permission of the copyright owners."
  Feeds: "The MedlinePlus RSS feeds are for personal use only." The [web service page](https://medlineplus.gov/about/developers/webservices/)
  says "NLM requires that users of the MedlinePlus Web service send no more than 85 requests per minute per IP
  address" and recommends caching for 12-24 hours.
- **MedlinePlus link rule** (matters if we ask them to link to us): "MedlinePlus does not link to websites whose
  purpose is to sell or promote a product, service, or belief." ([criteria](https://medlineplus.gov/about/using/criteria/))
- **AFTD**, [robots.txt](https://www.theaftd.org/robots.txt): `Content-Signal: search=yes,ai-train=no,use=reference`.
  This reserves rights against AI training. Whether feeding a page to an LLM to draft a summary counts is a legal
  question I cannot answer. Our rule already keeps AI drafts inside review, but note it for any LLM step.

### Blocked pages (permanent for this run, not retried)

NIA and Alzheimers.gov (405, then a human-verification page via curl), AFTD (403), Cochrane Library (403),
Europe PMC documentation pages (403), Mayo Clinic (403), NIH News in Health pages (403). I did not try to get past
any check. If we want these sources, **the right route is to ask them** (see "Needs permission").

## PubMed (NCBI E-utilities)

- **Rate limit and key.** The [NCBI policies page](https://www.ncbi.nlm.nih.gov/home/about/policies/) says:
  "Make no more than 3 requests every 1 second." and "Run retrieval scripts on weekends or between 9 pm and 5 am
  Eastern Time weekdays for any series of more than 100 requests." It also asks callers to send `tool` and `email`
  parameters. A search summary of NCBI's documentation says that with a key a site may post up to 10 requests a second,
  and a key is optional ([NCBI announcement](https://ncbiinsights.ncbi.nlm.nih.gov/2017/11/02/new-api-keys-for-the-e-utilities)).
  I could not read the official usage page ([NBK25497](https://www.ncbi.nlm.nih.gov/books/NBK25497/)) directly, so the
  10-a-second figure is **UNCONFIRMED** from the primary page. We need about 5 calls a week, so **no key is needed**.
  Send `tool=trailmarkcare` and a project contact address as the `email`; Zach chooses that address.
- **robots.txt.** [eutils.ncbi.nlm.nih.gov/robots.txt](https://eutils.ncbi.nlm.nih.gov/robots.txt) is
  `Disallow: /` ("no robots!"). I read it as "don't crawl", since E-utilities is a documented API. NCBI should confirm
  if we want certainty. [pubmed.ncbi.nlm.nih.gov/robots.txt](https://pubmed.ncbi.nlm.nih.gov/robots.txt) has
  `Crawl-delay: 1` and disallows `/rss`, `/rss-feed/` and `/create-rss-feed-url/`, so **don't poll PubMed RSS**. Use
  E-utilities.
- **What we may show.** From the [same policies page](https://www.ncbi.nlm.nih.gov/home/about/policies/): "NLM does not
  claim the copyright on the abstracts in PubMed; however, journal publishers or authors may." The
  [NLM download page](https://www.nlm.nih.gov/databases/download.html) says organizations "contemplating any type of
  transmission or reproduction of copyrighted material such as abstracts are advised to consult legal counsel." The
  [NLM terms](https://www.nlm.nih.gov/databases/download/terms_and_conditions.html) (last reviewed 2019-05-21) ask users
  to say "Courtesy of the U.S. National Library of Medicine" and to keep data current or say it may not be. **Plan:**
  show title, journal, date, a PubMed link and our own sentences; **no abstracts**; add the NLM line in the footer of
  the page. Whether titles need more than that: UNCONFIRMED, and I found nothing that restricts them.
- **Our own sentences.** The clinician's summary is her own writing about a study, which is not copying an abstract.
  An LLM draft must be rewritten or approved by her, as the brief requires.

### Draft query

```
("Lewy Body Disease"[MeSH] OR "Frontotemporal Dementia"[MeSH] OR "Frontotemporal Lobar Degeneration"[MeSH]
 OR "Supranuclear Palsy, Progressive"[MeSH] OR "Corticobasal Degeneration"[MeSH] OR "Dementia, Vascular"[MeSH]
 OR "Alzheimer Disease"[MeSH] OR (dementia[MeSH] AND "Caregivers"[MeSH])
 OR "lewy body"[tiab] OR "frontotemporal"[tiab] OR "progressive supranuclear palsy"[tiab])
AND english[la] AND humans[mh]
AND ("Systematic Review"[pt] OR Meta-Analysis[pt] OR "Practice Guideline"[pt] OR Guideline[pt]
     OR "Randomized Controlled Trial"[pt] OR "Clinical Trial, Phase III"[pt] OR Review[pt])
```

Run weekly with `datetype=edat` (the date it entered PubMed) and `mindate`/`maxdate` set to the last 7 days. The
`[tiab]` terms catch new records that are not yet MeSH-indexed (indexing lags by weeks). Use
`esearch.fcgi?db=pubmed&retmode=json` then `esummary` for the titles. I ran only `retmax=0` count calls.

### Clinician workload (counts by entry date, run 2026-11-30)

| Slice (all with the topic terms above, English, humans) | Aug 2026 | Sep 2026 | Oct 2026 |
|---|---|---|---|
| Topic only | 596 | 570 | 493 |
| Topic + all the publication types above | 188 | 186 | 159 |
| Systematic review, meta-analysis or guideline types | 22 | 33 | 25 |
| Randomized trial or Phase III | 15 | 12 | 13 |
| `Review[pt]` only (includes many narrative reviews) | 173 | 174 | 146 |
| Topic + types + 11 major journals (Lancet, JAMA, JAMA Neurol, NEJM, Lancet Neurol, Neurology, Alzheimers Dement, BMJ, Ann Neurol, Brain, Mov Disord) | 20 | 10 | 9 |

Reading: the full query is **about 160-190 records a month (40-45 a week)**, too many to skim. **Suggested v1 list:**
systematic reviews, meta-analyses, guidelines and trial results (about 35-50 a month, roughly 8-12 a week; the two
slices may overlap a little, so this is an upper bound), with `Review[pt]` limited to the major-journal list. The
clinician then picks 2-4. Counts will rise a little as indexing catches up on the latest weeks. Guideline-type records
are rare (0-1 a month in Aug-Oct). Suggest asking her whether a monthly pass is enough.

## Europe PMC (alternative)

- **API works without a key.** A test call to `https://www.ebi.ac.uk/europepmc/webservices/rest/search` returned HTTP 200 with
  JSON. A Europe PMC [developer forum thread](https://groups.google.com/a/ebi.ac.uk/g/epmc-webservices/c/x3PLL09mels) says the limit
  is 10 requests a second or 500 a minute. This is a forum reply, not official docs, so **UNCONFIRMED**.
- **Terms and abstracts.** The official docs and copyright pages returned 403 to my fetch, so I read nothing.
  A forum answer says the publications "are provided by the respective publishers or authors" and are protected by
  copyright ([thread](https://groups.google.com/a/ebi.ac.uk/g/epmc-webservices/c/sdxUbcGLTGg)). Treat abstracts the same as in PubMed. Terms of use,
  commercial-use rules and the open-access licence details are all **UNCONFIRMED**.
- **robots.txt.** [europepmc.org/robots.txt](https://europepmc.org/robots.txt) has `Content-Signal: search=yes,ai-train=no,use=reference`
  and `Disallow: /` for ClaudeBot, GPTBot and other AI crawlers. This is a reservation against AI training, like AFTD's.
- **Verdict.** Skip for v1. PubMed has a clearer public policy. Europe PMC is a fallback if PubMed's policy changes, and
  it can show which items have an open-access full text a family could read.

## What needs a partnership or permission

Zach sends all outreach himself. I contacted no one.

| Ask | To whom | Why |
|---|---|---|
| Permission to show title + publisher + date + link for new posts from a feed we poll | Alzheimer's Association (`copyright@alz.org` for reuse), LBDA, AFTD, CurePSP | LBDA and AFTD terms and robots are restrictive; the others are silent on automation |
| Is there a feed or newsletter archive we may use, and may we poll it? | AFTD, LBDA, CurePSP, Alzheimer's Association | None of the pages I read showed one |
| Is polling `robots.txt`-blocked or human-verified pages allowed? A feed or API for NIA news | NIA, Alzheimers.gov (their web teams) | Fetches hit a verification wall |
| Permission for excerpts beyond title (one plain sentence from each post) | Same | Only needed if the clinician wants it. Otherwise avoid |
| Whether Cochrane's plain-language summaries may be linked and listed with title and date | Cochrane (Wiley hosts the Library) | Library robots.txt blocks a "Claude" agent; terms need a read by a person |
| Confirm that E-utilities use for a weekly list is fine | NLM (support) | Optional; policy appears to allow it |
| A lawyer's check on showing titles, and on an LLM drafting from abstracts | A lawyer, optionally | NLM says to consult counsel for abstracts. We avoid abstracts, so this only matters if that changes |

Also ask LBDA, AFTD, the Alzheimer's Association Central Ohio chapter and COAAA about **data sharing** together
(already an open decision in [CLAUDE.md](../../CLAUDE.md)); research updates could be one more item in the same email.

## Wording: "This is news, not advice"

Grade-6 target. Put it above the list and shorten it on each item.

> **This is news, not advice.**
> Scientists keep learning about dementia. We share some new studies here so you can see what is going on.
> One study is rarely enough to change care. A study may be small, or it may not apply to your family.
> Please talk with your doctor before you change any care, medicine or supplement.
> A real person at Trailmark Care reads each item before it goes up. We do not pick studies to sell anything.
> Need help now? Call 988 or 911.

Short note under each item:

> News, not advice. Ask your doctor what it means for you.

Item template (the clinician writes or approves it, 2-3 sentences):

> **What the study looked at:** ...  **What it found:** ...  **What it does not tell us:** ...
> Source: *Journal*, Month Year. [Read it on PubMed](#). Reviewed by [name or role] on [date].

Rules of thumb for the clinician: say "may" and "found" for what a study did; do not say "works", "cures" or "you
should"; say how many people were in the study; say if it was in mice or cells (families often miss that); one item
must not rank a treatment against another.

## Open questions

**For Zach**
1. Is hand-added links (Option 1 without sync) acceptable for v1, with sync only after permissions?
2. Which email address goes in the E-utilities `email` parameter and a crawler user-agent string?
3. May we list for-profit-linked sources? CurePSP and the Alzheimer's Association both carry sponsor content. Should
   the list show a "funded in part by" note, or skip those that do?
4. Should UK sources (Alzheimer's Society, Alzheimer's Research UK) be allowed, given US care differs?
5. Do we want an LLM step at all in v1? Some publishers' robots files reserve rights against AI training (AFTD,
   Europe PMC), and we have not had a legal view.
6. Should "Research news" sit in the main menu or under the trials page? It affects the "no medical advice" read.

**For the clinician**
1. Weekly or monthly? About 8-12 a week passes the filter; how many can she skim?
2. Which topics matter most to families she sees (Lewy body, FTD, vascular, Alzheimer's drugs, caregiving)?
   The query can be tuned.
3. Should drug-trial results (for example anti-amyloid drugs) be included? They are the items most likely to raise
   hopes, and the hardest to write plainly.
4. How should we say a study was in animals or cells, and should those be left out?
5. Who signs each item (name, role, or "reviewed by a clinician")? And may we name her?
6. Does she trust any of the sources above enough to link without a second look, or is each post reviewed?

## Sources not read, so nothing above relies on them

NIA live policy page; NIA, Alzheimers.gov and AFTD content pages; Cochrane Library terms; Europe PMC official docs
and terms; PubMed RSS documentation; the NCBI usage page NBK25497 (blocked by a check); Alzheimer's Society and
Alzheimer's Research UK robots.txt and RSS. These are the first things to check if one of these routes is chosen.
