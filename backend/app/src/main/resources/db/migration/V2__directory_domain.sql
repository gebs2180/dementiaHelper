-- The directory's whole Phase 1 schema (docs/architecture.md): resources and where they came from (directory),
-- source sync runs and proposed changes (ingest), problem reports (review), and anonymous tap counts (tracking).
-- Nothing here is about the people who use the app: no accounts, no searches, no locations.

-- Distance search. Users' locations are used per request and never stored; only resources have one.
create extension if not exists postgis;

-- Where listings come from. kind says who may publish what: API data goes live after validation, CRAWL (and
-- anything LLM-extracted) waits for a reviewer, HAND entries by the admin go live directly.
create table source (
    code         text primary key, -- e.g. clinicaltrials-gov, npi-registry, cms-provider-data, hand
    name         text        not null, -- shown on every listing
    kind         text        not null check (kind in ('API', 'HAND', 'CRAWL')),
    url          text,
    auto_publish boolean     not null,
    created_at   timestamptz not null,
    check (kind <> 'CRAWL' or not auto_publish) -- crawled data never skips review
);

-- One listing: an organization, support group, helpline, program, provider, facility or trial.
create table resource (
    id               uuid primary key,
    source           text        not null references source (code),
    source_id        text        not null, -- the source's own id: NCT number, NPI, CCN; a generated id for hand entries
    type             text        not null check (type in
                         ('ORGANIZATION', 'SUPPORT_GROUP', 'HELPLINE', 'PROGRAM', 'PROVIDER', 'FACILITY', 'TRIAL')),
    name             text        not null,
    summary          text,
    categories       text[]      not null default '{}',
    -- ALL marks a general resource, shown for every type (CLAUDE.md, decisions).
    dementia_types   text[]      not null default '{ALL}' check (dementia_types <@ array
                         ['ALL', 'ALZHEIMERS', 'LEWY_BODY', 'FTD', 'VASCULAR', 'MIXED', 'OTHER']::text[]),
    formats          text[]      not null check (cardinality(formats) > 0
                         and formats <@ array['IN_PERSON', 'PHONE', 'ONLINE']::text[]),
    -- The market a place-bound listing belongs to (columbus-oh first); null for national phone and online ones.
    market           text,
    location         geography(Point, 4326),
    address_line     text,
    city             text,
    region           text, -- state
    postal_code      text,
    phone            text,
    website          text,
    email            text,
    hours            text,
    source_url       text, -- the page or record this came from
    status           text        not null default 'DRAFT' check (status in ('DRAFT', 'LIVE', 'STALE', 'RETIRED')),
    -- Every listing users see shows its source and last-verified date (CLAUDE.md, non-negotiables).
    last_verified_at timestamptz,
    created_at       timestamptz not null,
    updated_at       timestamptz not null,
    unique (source, source_id),
    check (status = 'DRAFT' or last_verified_at is not null),
    check (not ('IN_PERSON' = any (formats)) or market is not null)
);

create index resource_location on resource using gist (location);
create index resource_shown on resource (market, type) where status in ('LIVE', 'STALE');
create index resource_dementia_types on resource using gin (dementia_types);
create index resource_categories on resource using gin (categories);
create index resource_verified on resource (last_verified_at) where status = 'LIVE'; -- the freshness sweep

-- One pull from a source. Postgres is the job queue: a worker claims a QUEUED run with FOR UPDATE SKIP LOCKED.
create table sync_run (
    id           uuid primary key,
    source       text        not null references source (code),
    status       text        not null check (status in ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    queued_at    timestamptz not null,
    started_at   timestamptz,
    finished_at  timestamptz,
    fetched      integer     not null default 0,
    created      integer     not null default 0,
    updated      integer     not null default 0,
    unchanged    integer     not null default 0,
    proposed     integer     not null default 0, -- changes sent to review instead of applied
    error        text
);

create index sync_run_queue on sync_run (queued_at) where status = 'QUEUED';
create index sync_run_source on sync_run (source, queued_at desc);

-- A change waiting for a reviewer: anything crawled or LLM-extracted, and anything a confirmed report calls for.
-- resource_id is null for a new listing. proposed holds the record as the source has it; review diffs it against
-- the live row. Nothing here reaches users until a reviewer approves it (CLAUDE.md, non-negotiables).
create table proposed_change (
    id            uuid primary key,
    kind          text        not null check (kind in ('CREATE', 'UPDATE', 'RETIRE')),
    resource_id   uuid        references resource (id),
    source        text        not null references source (code),
    source_id     text        not null,
    sync_run_id   uuid        references sync_run (id),
    proposed      jsonb       not null,
    extracted_by  text, -- the model that extracted it, when an LLM did; null for structured data
    status        text        not null default 'PENDING' check (status in ('PENDING', 'APPROVED', 'REJECTED', 'SUPERSEDED')),
    created_at    timestamptz not null,
    reviewed_by   uuid        references app_user (id),
    reviewed_at   timestamptz,
    review_note   text,
    check (kind = 'CREATE' or resource_id is not null),
    check ((status in ('PENDING', 'SUPERSEDED')) = (reviewed_at is null)),
    check ((status in ('APPROVED', 'REJECTED')) = (reviewed_by is not null))
);

create index proposed_change_queue on proposed_change (created_at) where status = 'PENDING';
create unique index proposed_change_one_pending on proposed_change (source, source_id) where status = 'PENDING';
create index proposed_change_resource on proposed_change (resource_id);

-- "Report a problem" on a listing. Anonymous: nothing about who reported it.
create table problem_report (
    id              uuid primary key,
    resource_id     uuid        not null references resource (id),
    reason          text        not null check (reason in ('WRONG_PHONE', 'WRONG_ADDRESS', 'WRONG_HOURS', 'CLOSED', 'OTHER')),
    details         text check (char_length(details) <= 1000),
    status          text        not null default 'OPEN' check (status in ('OPEN', 'CONFIRMED', 'DISMISSED')),
    created_at      timestamptz not null,
    resolved_by     uuid        references app_user (id),
    resolved_at     timestamptz,
    resolution_note text,
    check ((status = 'OPEN') = (resolved_at is null)),
    check ((status = 'OPEN') = (resolved_by is null))
);

create index problem_report_open on problem_report (created_at) where status = 'OPEN';
create index problem_report_resource on problem_report (resource_id);

-- Outbound taps (Call, Directions, Website) per listing per day: counts only, no user identifiers.
create table resource_tap_count (
    resource_id uuid    not null references resource (id),
    day         date    not null,
    action      text    not null check (action in ('CALL', 'DIRECTIONS', 'WEBSITE')),
    count       integer not null check (count >= 0),
    primary key (resource_id, day, action)
);
