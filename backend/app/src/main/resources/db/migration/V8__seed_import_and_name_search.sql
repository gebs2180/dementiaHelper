-- The seed list (docs/research/seed-verified.csv) comes in as CREATE proposals from its own source, which never
-- publishes by itself: each row waits in the review queue for a person to approve it.
insert into source (code, name, kind, url, auto_publish, created_at)
values ('seed-research', 'Researched by the Trailmark Care team', 'HAND', null, false, now())
on conflict (code) do nothing;

-- When the proposer checked the facts against the source page (the seed file's verified_on). Approving a CREATE that
-- has one makes it the listing's last-verified date, so the freshness window counts from the real check.
alter table proposed_change add column verified_at timestamptz;

-- Search by name ("Pro Seniors", "coaaa"): each word of the query is matched anywhere in the name or summary, without
-- regard to case or apostrophes. Trigram index so a partial word is still an index lookup. pg_trgm is a trusted
-- extension, so the app's own database user can create it.
create extension if not exists pg_trgm;

create index resource_name_search on resource
    using gin (lower(translate(name || ' ' || coalesce(summary, ''), '''’', '')) gin_trgm_ops)
    where status in ('LIVE', 'STALE');
