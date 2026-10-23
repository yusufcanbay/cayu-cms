-- Pages and blog posts. content = draft, published_content = what the public site shows.
-- Both are JSON objects {"blocks": [...]} (Hibernate Reactive only binds JSON objects, not arrays)
CREATE TABLE page (
    id               UUID         PRIMARY KEY,
    type             VARCHAR(10)  NOT NULL,
    slug             VARCHAR(200) NOT NULL,
    title            VARCHAR(255) NOT NULL,
    description      VARCHAR(500),
    status           VARCHAR(20)  NOT NULL,
    content           JSONB        NOT NULL DEFAULT '{"blocks": []}',
    published_content JSONB,
    published_at      TIMESTAMPTZ,
    date_created     TIMESTAMPTZ,
    date_modified    TIMESTAMPTZ,
    version          BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_page_type_slug UNIQUE (type, slug)
);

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
