-- Categories become a lookup table, resources get ownership and a disclosure, and place-bound resources get a county
-- (Zach, 2026-11-30). No resources exist yet, so the old categories array is dropped without a data move.

-- What a resource helps with. A table, not an enum: the list will grow, and a new category is an insert. code is
-- what the API and the join use; label is the plain-language name shown to families.
create table category (
    code       text primary key check (code ~ '^[a-z][a-z0-9_]*$'),
    label      text    not null,
    sort_order integer not null unique
);

insert into category (code, label, sort_order) values
    ('helpline',             'Helplines',                         10),
    ('support_group',        'Support groups',                    20),
    ('care_consultation',    'Care consultation',                 30),
    ('home_care',            'Home care',                         40),
    ('adult_day',            'Adult day programs',                50),
    ('placement_advice',     'Help choosing a care home',         60),
    ('residential_care',     'Memory care and nursing homes',     70),
    ('hospice',              'Hospice',                           80),
    ('respite',              'Respite care',                      90),
    ('legal',                'Legal help',                       100),
    ('insurance_medicare',   'Insurance and Medicare',           110),
    ('benefits_waivers',     'Benefits and waivers',             120),
    ('veterans',             'Veterans',                         130),
    ('caregiver_education',  'Caregiver classes',                140),
    ('disease_education',    'Learning about dementia',          150),
    ('clinical_trial',       'Clinical trials',                  160),
    ('specialist',           'Specialists',                      170);

-- A resource has several categories.
create table resource_category (
    resource_id uuid not null references resource (id) on delete cascade,
    category    text not null references category (code),
    primary key (resource_id, category)
);

create index resource_category_by_category on resource_category (category, resource_id);

drop index resource_categories;
alter table resource drop column categories;

-- Who runs it. Null until a reviewer has checked it.
alter table resource add column ownership text check (ownership in ('NONPROFIT', 'GOVERNMENT', 'FOR_PROFIT'));
-- Shown with the listing when set: for example, how a placement service is paid.
alter table resource add column disclosure text check (char_length(disclosure) <= 1000);

-- The county a place-bound resource is in (Franklin and the counties around it for columbus-oh). Only with a market:
-- national phone and online resources have neither.
alter table resource add column county text;
alter table resource add constraint resource_county_needs_market check (county is null or market is not null);

drop index resource_shown;
create index resource_shown on resource (market, county, type) where status in ('LIVE', 'STALE');
