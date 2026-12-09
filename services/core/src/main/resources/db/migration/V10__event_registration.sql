-- Registration for dates (ticket #31): visitors sign up on a page of the date, confirm by a link in a mail (double opt-in), sign off by another. The first
-- data CaYu keeps of visitors: only name, address and how many come, deleted a while after the date. What only some rows have lies in a table of its
-- own — every column below is filled in every row.

-- Only dates with registration: how many places (per day for a repeated date), how many persons one registration may bring, and whether a repeated
-- date lets people choose single days (without: the whole series only; no effect on a date that is not repeated).
CREATE TABLE event_registration_setup (
    event_id        UUID PRIMARY KEY REFERENCES event(id) ON DELETE CASCADE,
    places          INTEGER NOT NULL,
    persons_max     INTEGER NOT NULL,
    days_selectable BOOLEAN NOT NULL
);

-- Only dates with a deadline: the last day one can sign up (without: up to the day the date begins).
CREATE TABLE event_registration_deadline (
    event_id UUID PRIMARY KEY REFERENCES event_registration_setup(event_id) ON DELETE CASCADE,
    last_day DATE NOT NULL
);

-- One registration: PENDING until the link in the mail is clicked, then CONFIRMED (only these take places). language: the view the mails are written
-- in. token_hash: SHA-256 of the secret in the links of the mails — the secret itself is not kept.
CREATE TABLE event_registration (
    id           UUID PRIMARY KEY,
    event_id     UUID         NOT NULL REFERENCES event(id) ON DELETE CASCADE,
    name         VARCHAR(200) NOT NULL,
    email        VARCHAR(254) NOT NULL,
    persons      INTEGER      NOT NULL,
    language     VARCHAR(20)  NOT NULL,
    status       VARCHAR(20)  NOT NULL,
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,
    date_created TIMESTAMPTZ  NOT NULL
);
CREATE INDEX event_registration_event ON event_registration (event_id);

-- Only registrations for some days of a repeated date: those days. Without rows the registration is for the whole series.
CREATE TABLE event_registration_day (
    registration_id UUID NOT NULL REFERENCES event_registration(id) ON DELETE CASCADE,
    day             DATE NOT NULL,
    PRIMARY KEY (registration_id, day)
);
