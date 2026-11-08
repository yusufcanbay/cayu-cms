-- People who may sign in. Login only with passkeys (WebAuthn); the WebAuthn user name is the id (no personal data
-- in the authenticator). role: ADMIN (everything) or EDITOR (pages and media)
CREATE TABLE app_user (
    id            UUID          PRIMARY KEY,
    name          VARCHAR(100)  NOT NULL,
    role          VARCHAR(10)   NOT NULL,
    -- "sign out everywhere": sessions carry this number, counting it up ends them all
    session_generation INTEGER  NOT NULL DEFAULT 0,
    date_created  TIMESTAMPTZ,
    date_modified TIMESTAMPTZ,
    version       BIGINT        NOT NULL DEFAULT 0
);

-- Passkeys of a user (one per device); public key only — the private key never leaves the device
CREATE TABLE webauthn_credential (
    credential_id        VARCHAR(1024) PRIMARY KEY,
    user_id              UUID          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    public_key           BYTEA         NOT NULL,
    public_key_algorithm BIGINT        NOT NULL,
    counter              BIGINT        NOT NULL,
    aaguid               UUID,
    date_created         TIMESTAMPTZ   NOT NULL,
    last_used_at         TIMESTAMPTZ
);

CREATE INDEX ix_webauthn_credential_user ON webauthn_credential (user_id);

-- One-time invitations to set up a passkey; only the SHA-256 hash of the token is stored
CREATE TABLE invite (
    token_hash   VARCHAR(64)  PRIMARY KEY,
    user_id      UUID         NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    expires_at   TIMESTAMPTZ  NOT NULL,
    used_at       TIMESTAMPTZ,
    date_created  TIMESTAMPTZ  NOT NULL,
    date_modified TIMESTAMPTZ,
    version       BIGINT       NOT NULL DEFAULT 0
);

-- Pages and blog posts. The structure (content) exists once; texts per view live in page_translation and
-- inside the blocks as {"de": "...", "en": "...", "de-x-easy": "..."}. content/published_content are JSON
-- objects {"blocks": [...]} (Hibernate Reactive only binds JSON objects, not arrays).
CREATE TABLE page (
    id                UUID         PRIMARY KEY,
    type              VARCHAR(10)  NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    content           JSONB        NOT NULL DEFAULT '{"blocks": []}',
    published_content JSONB,
    published_at      TIMESTAMPTZ,
    -- posts only: date shown on the website, set on first publishing, editable (e.g. for older posts)
    post_date         DATE,
    date_created      TIMESTAMPTZ,
    date_modified     TIMESTAMPTZ,
    version           BIGINT       NOT NULL DEFAULT 0
);

-- One row per view of a page: a language ("de", "en") or its easy-language variant ("de-x-easy").
-- slug only for languages (the easy variant uses the slug of its language); title/description = draft,
-- published_* = what the public site shows. Unique addresses are checked by PageService.
CREATE TABLE page_translation (
    page_id               UUID         NOT NULL REFERENCES page(id) ON DELETE CASCADE,
    language              VARCHAR(20)  NOT NULL,
    slug                  VARCHAR(200),
    title                 VARCHAR(255) NOT NULL,
    description           VARCHAR(500),
    published_title       VARCHAR(255),
    published_description VARCHAR(500),
    PRIMARY KEY (page_id, language)
);

CREATE INDEX ix_page_translation_slug ON page_translation (language, slug);

-- Snapshot of a page on create/publish/restore, so editors can go back to an earlier state. Saves of one person
-- within a few minutes go into one SAVED revision (date_modified = its last save) — autosave would write dozens.
-- translations = {"de": {"slug", "title", "description"}, ...}
CREATE TABLE page_revision (
    id           UUID         PRIMARY KEY,
    page_id      UUID         NOT NULL REFERENCES page(id) ON DELETE CASCADE,
    reason       VARCHAR(20)  NOT NULL,
    translations JSONB        NOT NULL,
    content      JSONB        NOT NULL,
    -- Author (kept as null when the user is removed)
    user_id       UUID         REFERENCES app_user(id) ON DELETE SET NULL,
    date_created  TIMESTAMPTZ  NOT NULL,
    date_modified TIMESTAMPTZ  NOT NULL,
    version       BIGINT       NOT NULL DEFAULT 0
);

CREATE INDEX ix_page_revision_page ON page_revision (page_id, date_created DESC);

-- Forms (contact, appointment request …). definition = {"fields": [...], "consentPageId", "submitLabel", "successMessage"};
-- texts per view. Submissions are never stored: mailed to recipient_email — or, with a webhook_url, sent there as JSON
-- (signed with webhook_secret, sealed like the mail password); a webhook that does not answer gets them mailed instead.
-- webhook_auth: how CaYu signs in at the endpoint (token, API key or user and password) — sealed JSON, never shown again.
-- Own page templates ("save this page as a template"): a copy of the page's blocks with their texts. The built-in
-- templates are files in the application (page-templates/).
CREATE TABLE page_template (
    id            UUID          PRIMARY KEY,
    name          VARCHAR(120)  NOT NULL,
    content       JSONB         NOT NULL,
    date_created  TIMESTAMPTZ,
    date_modified TIMESTAMPTZ,
    version       BIGINT        NOT NULL DEFAULT 0
);

CREATE TABLE form (
    id              UUID          PRIMARY KEY,
    name            VARCHAR(100)  NOT NULL,
    recipient_email VARCHAR(254)  NOT NULL,
    webhook_url     VARCHAR(1000),
    webhook_secret  TEXT,
    webhook_auth    TEXT,
    definition      JSONB         NOT NULL,
    date_created    TIMESTAMPTZ,
    date_modified   TIMESTAMPTZ,
    version         BIGINT        NOT NULL DEFAULT 0
);

-- More targets of a form besides its own recipient/webhook (e.g. "Praxis Nord", "Praxisflow"): a page chooses one at
-- its form block (data.target). Same rules as the form: a mail address — and an optional webhook, mailed to the
-- address when it does not answer.
CREATE TABLE form_target (
    id              UUID          PRIMARY KEY,
    form_id         UUID          NOT NULL REFERENCES form (id) ON DELETE CASCADE,
    name            VARCHAR(100)  NOT NULL,
    recipient_email VARCHAR(254)  NOT NULL,
    webhook_url     VARCHAR(1000),
    webhook_secret  TEXT,
    webhook_auth    TEXT,
    date_created    TIMESTAMPTZ,
    date_modified   TIMESTAMPTZ,
    version         BIGINT        NOT NULL DEFAULT 0
);

CREATE INDEX ix_form_target_form ON form_target (form_id);

-- Spam held off per form and day (honeypot, links, too many at once, from another website) — only the number, nothing
-- of the sender; shown in the admin for the last 30 days, older days are removed.
CREATE TABLE form_blocked (
    id              UUID          PRIMARY KEY,
    form_id         UUID          NOT NULL REFERENCES form (id) ON DELETE CASCADE,
    day             DATE          NOT NULL,
    count           INTEGER       NOT NULL,
    date_created    TIMESTAMPTZ,
    date_modified   TIMESTAMPTZ,
    version         BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT uq_form_blocked_day UNIQUE (form_id, day)
);

-- Uploaded images/PDFs; the files live on disk (<media dir>/<id>, <id>-<width>).
-- variants = {"sizes": [{"width": 480, "height": 320}, ...]}, alt_texts per view: {"de": "...", "en": "..."}
CREATE TABLE media (
    id            UUID          PRIMARY KEY,
    file_name     VARCHAR(255)  NOT NULL,
    mime_type     VARCHAR(100)  NOT NULL,
    size_bytes    BIGINT        NOT NULL,
    width         INTEGER,
    height        INTEGER,
    alt_texts     JSONB,
    variants      JSONB,
    date_created  TIMESTAMPTZ,
    date_modified TIMESTAMPTZ,
    version       BIGINT        NOT NULL DEFAULT 0
);

-- Entries of the main menu and the footer; points either to a page or to an external URL.
-- labels per view: {"de": "Leistungen", "en": "Services"}
CREATE TABLE menu_item (
    id            UUID          PRIMARY KEY,
    menu          VARCHAR(10)   NOT NULL,
    labels        JSONB         NOT NULL,
    page_id       UUID          REFERENCES page(id) ON DELETE CASCADE,
    url           VARCHAR(1000),
    -- optional icon before the label (name from the website icon set)
    icon          VARCHAR(40),
    position      INTEGER       NOT NULL DEFAULT 0,
    -- sub entry of a main entry (one level); if that entry goes (its page deleted), this one becomes a main entry
    parent_id     UUID          REFERENCES menu_item(id) ON DELETE SET NULL,
    -- shown as a button (e.g. "Termin anfragen") — main entries of the main menu only
    button        BOOLEAN       NOT NULL DEFAULT FALSE,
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

-- The country of a new website (Settings → Country): the one chosen at the installation, as CaYu suggests it (countries.json; install.sh
-- reads it there), and its time zone — CAYU_COUNTRY, CAYU_PHONE_CODE, CAYU_TRUNK_PREFIX, CAYU_ADDRESS_ORDER, CAYU_TIME_ZONE → the Flyway
-- placeholders below, Germany without them ("-" for no trunk prefix, e.g. the USA: an empty value would count as missing). From then on
-- the admin changes them in this one place.
INSERT INTO site_setting (key, value, date_created, date_modified)
VALUES ('country', jsonb_build_object('code', '${country}', 'phone', jsonb_build_object('countryCode', '${phoneCode}', 'trunkPrefix', replace('${trunkPrefix}', '-', '')),
                                      'addressOrder', '${addressOrder}', 'timeZone', '${timeZone}'), now(), now());

-- The version of the blocks stored in page, page_revision and page_template (ContentSteps): after Flyway,
-- ContentMigration brings older content up to the version of the running CaYu. One row; a new database starts at 1.
CREATE TABLE content_format (
    id      SMALLINT PRIMARY KEY CHECK (id = 1),
    version INT      NOT NULL
);

INSERT INTO content_format (id, version) VALUES (1, 1);

-- Who did what when (created, updated, published, deleted …) — only events, never content
CREATE TABLE audit_event (
    id           UUID         PRIMARY KEY,
    action       VARCHAR(30)  NOT NULL,
    entity_type  VARCHAR(30)  NOT NULL,
    entity_id    VARCHAR(100) NOT NULL,
    -- Readable name at the time (page title, file name …), so the log still says what it was after deleting
    label        VARCHAR(200),
    -- Actor (kept as null when the user is removed; null also for the admin token)
    user_id      UUID         REFERENCES app_user(id) ON DELETE SET NULL,
    occurred_at  TIMESTAMPTZ  NOT NULL
);

CREATE INDEX ix_audit_event_occurred ON audit_event (occurred_at DESC);
CREATE INDEX ix_audit_event_entity ON audit_event (entity_type, entity_id);
