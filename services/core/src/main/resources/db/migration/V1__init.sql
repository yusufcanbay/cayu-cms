-- Pages and blog posts. title/description/content = draft, published_* = what the public site shows.
-- content is a JSON object {"blocks": [...]} (Hibernate Reactive only binds JSON objects, not arrays)
CREATE TABLE page (
    id                    UUID         PRIMARY KEY,
    type                  VARCHAR(10)  NOT NULL,
    slug                  VARCHAR(200) NOT NULL,
    -- BCP-47 language of the page (lang attribute), e.g. "de", "en"; allows e.g. pages in Leichte Sprache
    language              VARCHAR(10)  NOT NULL DEFAULT 'de',
    title                 VARCHAR(255) NOT NULL,
    description           VARCHAR(500),
    status                VARCHAR(20)  NOT NULL,
    content               JSONB        NOT NULL DEFAULT '{"blocks": []}',
    published_title       VARCHAR(255),
    published_description VARCHAR(500),
    published_content     JSONB,
    published_at          TIMESTAMPTZ,
    date_created          TIMESTAMPTZ,
    date_modified         TIMESTAMPTZ,
    version               BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_page_type_language_slug UNIQUE (type, language, slug)
);

-- Snapshot of a page on every save/publish/restore, so editors can go back to an earlier state
CREATE TABLE page_revision (
    id           UUID         PRIMARY KEY,
    page_id      UUID         NOT NULL REFERENCES page(id) ON DELETE CASCADE,
    reason       VARCHAR(20)  NOT NULL,
    title        VARCHAR(255) NOT NULL,
    description  VARCHAR(500),
    content      JSONB        NOT NULL,
    -- Author; FK to the user table follows together with the login (phase 3)
    user_id      UUID,
    date_created TIMESTAMPTZ  NOT NULL
);

CREATE INDEX ix_page_revision_page ON page_revision (page_id, date_created DESC);

-- Uploaded images/PDFs; the files live on disk, variants lists the generated sizes (WebP)
CREATE TABLE media (
    id            UUID          PRIMARY KEY,
    file_name     VARCHAR(255)  NOT NULL,
    mime_type     VARCHAR(100)  NOT NULL,
    size_bytes    BIGINT        NOT NULL,
    width         INTEGER,
    height        INTEGER,
    alt_text      VARCHAR(500),
    variants      JSONB,
    date_created  TIMESTAMPTZ,
    date_modified TIMESTAMPTZ,
    version       BIGINT        NOT NULL DEFAULT 0
);

-- Entries of the main menu and the footer; points either to a page or to an external URL
CREATE TABLE menu_item (
    id            UUID          PRIMARY KEY,
    menu          VARCHAR(10)   NOT NULL,
    label         VARCHAR(100)  NOT NULL,
    page_id       UUID          REFERENCES page(id) ON DELETE CASCADE,
    url           VARCHAR(1000),
    position      INTEGER       NOT NULL DEFAULT 0,
    date_created  TIMESTAMPTZ,
    date_modified TIMESTAMPTZ,
    version       BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_menu_item_target CHECK ((page_id IS NULL) <> (url IS NULL))
);

CREATE INDEX ix_menu_item_menu_position ON menu_item (menu, position);

-- Site-wide settings as key/value (site name, logo, colors, theme, imprint data, mail target)
CREATE TABLE site_setting (
    key           VARCHAR(100) PRIMARY KEY,
    value         JSONB        NOT NULL,
    date_created  TIMESTAMPTZ,
    date_modified TIMESTAMPTZ,
    version       BIGINT       NOT NULL DEFAULT 0
);

-- Who did what when (created, updated, published, deleted …) — only events, never content
CREATE TABLE audit_event (
    id           UUID         PRIMARY KEY,
    action       VARCHAR(30)  NOT NULL,
    entity_type  VARCHAR(30)  NOT NULL,
    entity_id    VARCHAR(100) NOT NULL,
    -- Actor; FK to the user table follows together with the login (phase 3)
    user_id      UUID,
    occurred_at  TIMESTAMPTZ  NOT NULL
);

CREATE INDEX ix_audit_event_occurred ON audit_event (occurred_at DESC);
CREATE INDEX ix_audit_event_entity ON audit_event (entity_type, entity_id);
