-- Phase 1 ingest: the official sources that sync on their own, what a sync run counts, and the county and state of a
-- ZIP code (filled by V7 from the Census Bureau), which tells ingest whether a provider is in the pilot counties.

-- Official APIs: their data goes live after validation, and their listings stay fresh only while their syncs succeed.
insert into source (code, name, kind, url, auto_publish, created_at) values
    ('clinicaltrials-gov', 'ClinicalTrials.gov (U.S. National Library of Medicine)', 'API',
        'https://clinicaltrials.gov/', true, now()),
    ('npi-registry', 'NPI Registry (Centers for Medicare & Medicaid Services)', 'API',
        'https://npiregistry.cms.hhs.gov/', true, now()),
    ('cms-nursing-homes', 'Medicare Care Compare: nursing homes (CMS)', 'API',
        'https://data.cms.gov/provider-data/dataset/4pq5-n9py', true, now()),
    ('cms-home-health', 'Medicare Care Compare: home health agencies (CMS)', 'API',
        'https://data.cms.gov/provider-data/dataset/6jpm-sxkc', true, now()),
    ('cms-hospice', 'Medicare Care Compare: hospices (CMS)', 'API',
        'https://data.cms.gov/provider-data/dataset/yc9t-dgbk', true, now())
on conflict (code) do nothing;

-- Source records left out of a run: outside the pilot counties, not dementia-related, or failing validation.
alter table sync_run add column skipped integer not null default 0;
-- Listings from the source marked stale because this run failed.
alter table sync_run add column marked_stale integer not null default 0;

alter table postal_code add column county text;
alter table postal_code add column region text;
