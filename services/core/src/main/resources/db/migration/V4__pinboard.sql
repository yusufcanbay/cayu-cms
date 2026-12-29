-- The pinboard (ticket #55): short notes that take themselves off the website. Each has a last day on the website, that day included; afterwards it stays in
-- the admin and can be put up again. Its texts per language view; picture and link only where a note has one, so no column is empty.
-- posted_at: when it was put up (again) — the newest shows first.
CREATE TABLE pinboard_note (
    id            UUID        PRIMARY KEY,
    visible_until DATE        NOT NULL,
    status        VARCHAR(20) NOT NULL,
    posted_at     TIMESTAMPTZ NOT NULL,
    date_created  TIMESTAMPTZ NOT NULL,
    date_modified TIMESTAMPTZ NOT NULL,
    version       BIGINT      NOT NULL
);

CREATE TABLE pinboard_note_translation (
    note_id  UUID         NOT NULL REFERENCES pinboard_note (id) ON DELETE CASCADE,
    language VARCHAR(20)  NOT NULL,
    title    VARCHAR(120) NOT NULL,
    text     VARCHAR(300) NOT NULL,
    PRIMARY KEY (note_id, language)
);

-- Only notes with a picture. A medium in use is not deleted (MediaService); the cascade is for the database itself.
CREATE TABLE pinboard_note_image (
    note_id  UUID PRIMARY KEY REFERENCES pinboard_note (id) ON DELETE CASCADE,
    media_id UUID NOT NULL REFERENCES media (id) ON DELETE CASCADE
);
CREATE INDEX pinboard_note_image_media ON pinboard_note_image (media_id);

-- Only notes with a link: an address, or a page of the website (page:<id>).
CREATE TABLE pinboard_note_link (
    note_id UUID          PRIMARY KEY REFERENCES pinboard_note (id) ON DELETE CASCADE,
    url     VARCHAR(1000) NOT NULL
);
