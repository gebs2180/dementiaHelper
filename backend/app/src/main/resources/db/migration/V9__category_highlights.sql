-- "Good places to start" (Zach, 2026-12-02): up to three listings an admin highlights at the top of a topic, each with a
-- short reason families see. Only services whose job is pointing families to other help (helplines, the Area Agency
-- on Aging, an Alzheimer's Association chapter), never one provider over its competitors. Admins choose them in the
-- admin screen; none are set here.
--
-- At most three per category: position is 1 to 3 and unique within the category. A listing appears once per category.
create table category_highlight (
    category    text        not null references category (code),
    resource_id uuid        not null references resource (id),
    position    smallint    not null check (position between 1 and 3),
    reason      text        not null check (char_length(btrim(reason)) between 1 and 120),
    set_by      uuid        not null references app_user (id),
    set_at      timestamptz not null,
    primary key (category, resource_id),
    unique (category, position)
);

create index category_highlight_resource on category_highlight (resource_id);

-- Every change to a category's highlights: who, when, and the list as it stood afterwards (empty when all were
-- removed). There is no shared audit table yet; this is the trail for highlights.
create table category_highlight_change (
    id         uuid primary key,
    category   text        not null references category (code),
    highlights jsonb       not null,
    changed_by uuid        not null references app_user (id),
    changed_at timestamptz not null
);

create index category_highlight_change_by_category on category_highlight_change (category, changed_at desc);
