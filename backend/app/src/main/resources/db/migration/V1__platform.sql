-- Platform tables: admin and reviewer users (identity) and the email outbox (notify). Families never sign in and
-- have no rows here (CLAUDE.md, decisions). Auth0 proves who a user is and which roles they have.

-- An admin or reviewer who has signed in at least once, so review decisions can name who made them.
create table app_user (
    id         uuid primary key,
    subject    text        not null unique, -- OIDC "sub", e.g. auth0|65f...
    email      text,
    created_at timestamptz not null
);

-- Every email we mean to send, sent or not. Resend gets the row id as its idempotency key, so a retry after a lost
-- answer is never a second email. A row moves PENDING -> SENDING -> SENT (or FAILED, SKIPPED, CANCELLED).
create table email_message (
    id                uuid primary key,
    dedupe_key        text        not null unique,
    kind              text        not null, -- what the email is, e.g. REVIEW_DIGEST
    recipient_user_id uuid        references app_user (id),
    recipient_email   text,
    subject_id        uuid, -- what the email is about, so its rows can be found again
    subject           text,
    html_body         text,
    text_body         text,
    status            text        not null check (status in ('PENDING', 'SENDING', 'SENT', 'FAILED', 'SKIPPED', 'CANCELLED')),
    status_reason     text,
    attempts          integer     not null default 0,
    next_attempt_at   timestamptz not null,
    last_error        text,
    provider_id       text,
    created_at        timestamptz not null,
    sent_at           timestamptz,
    updated_at        timestamptz not null
);

create index email_message_due on email_message (next_attempt_at) where status = 'PENDING';
create index email_message_stuck on email_message (updated_at) where status = 'SENDING';
create index email_message_subject on email_message (subject_id, kind) where subject_id is not null;
create index email_message_recipient on email_message (recipient_user_id, kind, created_at);
