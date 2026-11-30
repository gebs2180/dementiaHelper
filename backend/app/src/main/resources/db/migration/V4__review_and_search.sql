-- Phase 1 directory and review modules: optimistic locking on resources, who verified a listing and who proposed a
-- change, the source for hand entries, and ZIP code centroids for distance search.

-- Bumped on every write, so an edit or an approval made against an older copy of a listing is refused, not merged.
alter table resource add column version bigint not null default 0;

-- The admin or reviewer who last confirmed the listing is right (null for API syncs and older rows).
alter table resource add column last_verified_by uuid references app_user (id);

-- The admin or reviewer who proposed a change by hand; null for changes from a source (ingest). Nobody approves
-- their own proposal.
alter table proposed_change add column proposed_by uuid references app_user (id);
-- A short reason from the person proposing it, shown in the queue.
alter table proposed_change add column proposal_note text check (char_length(proposal_note) <= 1000);
-- The listing's version when the change was proposed, so the queue can say the listing has changed since.
alter table proposed_change add column base_version bigint;

-- Listings an admin or reviewer types in. Hand entries by the admin go live directly (docs/architecture.md).
insert into source (code, name, kind, url, auto_publish, created_at)
values ('hand', 'Checked by the Trailmark Care team', 'HAND', null, true, now())
on conflict (code) do nothing;

-- Where a ZIP code is, for "near me" search by ZIP. Loaded from a cited public dataset (the Census Bureau's ZCTA
-- gazetteer), never typed in. A family's ZIP is used for one request and never stored.
create table postal_code (
    code     text primary key check (code ~ '^[0-9]{5}$'),
    location geography(Point, 4326) not null,
    source   text not null -- the dataset and year it came from
);

-- Search by county matches case-insensitively, so index what it compares.
create index resource_shown_county on resource (market, lower(county)) where status in ('LIVE', 'STALE');
