-- Calendar (ticket #32): the dates of the website in one place, shown by the calendar page and by the block "Termine". A date is a draft or
-- online (no separate online copy: a change to an online date goes out with the next build). What only some dates have lies in a table of its
-- own (end, times, place, note, repetition) — every column below is filled in every row.
CREATE TABLE event_category (
    id            UUID PRIMARY KEY,
    position      INTEGER     NOT NULL,
    date_created  TIMESTAMPTZ NOT NULL,
    date_modified TIMESTAMPTZ NOT NULL,
    version       BIGINT      NOT NULL
);

-- The name of a category per language view ("de", "en", "de-x-easy").
CREATE TABLE event_category_translation (
    category_id UUID         NOT NULL REFERENCES event_category(id) ON DELETE CASCADE,
    language    VARCHAR(20)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    PRIMARY KEY (category_id, language)
);

CREATE TABLE event (
    id            UUID PRIMARY KEY,
    start_date    DATE        NOT NULL,
    status        VARCHAR(20) NOT NULL,
    date_created  TIMESTAMPTZ NOT NULL,
    date_modified TIMESTAMPTZ NOT NULL,
    version       BIGINT      NOT NULL
);
CREATE INDEX event_start_date ON event (start_date);

-- The title per language view.
CREATE TABLE event_translation (
    event_id UUID         NOT NULL REFERENCES event(id) ON DELETE CASCADE,
    language VARCHAR(20)  NOT NULL,
    title    VARCHAR(200) NOT NULL,
    PRIMARY KEY (event_id, language)
);

-- Only dates over several days: the last day.
CREATE TABLE event_end (
    event_id UUID PRIMARY KEY REFERENCES event(id) ON DELETE CASCADE,
    end_date DATE NOT NULL
);

-- Only dates with a time: when it begins (on the first day) ...
CREATE TABLE event_start_time (
    event_id UUID PRIMARY KEY REFERENCES event(id) ON DELETE CASCADE,
    starts   TIME NOT NULL
);

-- ... and, if given, when it ends (on the last day).
CREATE TABLE event_end_time (
    event_id UUID PRIMARY KEY REFERENCES event(id) ON DELETE CASCADE,
    ends     TIME NOT NULL
);

-- Where, per language view — only where one was typed.
CREATE TABLE event_place (
    event_id UUID         NOT NULL REFERENCES event(id) ON DELETE CASCADE,
    language VARCHAR(20)  NOT NULL,
    place    VARCHAR(200) NOT NULL,
    PRIMARY KEY (event_id, language)
);

-- A short note per language view — only where one was typed.
CREATE TABLE event_note (
    event_id UUID         NOT NULL REFERENCES event(id) ON DELETE CASCADE,
    language VARCHAR(20)  NOT NULL,
    note     VARCHAR(500) NOT NULL,
    PRIMARY KEY (event_id, language)
);

-- Only repeated dates (training every Tuesday): every week or month, up to and including a day.
CREATE TABLE event_repeat (
    event_id   UUID PRIMARY KEY REFERENCES event(id) ON DELETE CASCADE,
    every      VARCHAR(10) NOT NULL,
    until_date DATE        NOT NULL
);

-- A date in one or more categories.
CREATE TABLE event_in_category (
    event_id    UUID NOT NULL REFERENCES event(id) ON DELETE CASCADE,
    category_id UUID NOT NULL REFERENCES event_category(id) ON DELETE CASCADE,
    PRIMARY KEY (event_id, category_id)
);

-- Rights per category: a person of the editorial team with categories changes only the dates of these. Without: all dates (or none, if the person
-- has areas — the dates belong to the whole website).
CREATE TABLE user_event_category (
    user_id     UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    category_id UUID NOT NULL REFERENCES event_category(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, category_id)
);
