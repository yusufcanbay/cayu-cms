-- People who may sign in: with a passkey (WebAuthn; its user name is the id — no personal data in the authenticator), with password + app code
-- (password_login) or over the login of a school or company (oidc_login). Their roles: user_role.
CREATE TABLE app_user (
    id            UUID          PRIMARY KEY,
    name          VARCHAR(100)  NOT NULL,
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

-- recipient_email may be empty: the answers may go to an endpoint only (webhook), or the address comes later. A page with a form that has
-- neither is not published (PageService). An agreed exception to "every column filled in every row" (Yusuf, 25.11.2026): the address
-- belongs to the form, a table of its own would only move it.
CREATE TABLE form (
    id              UUID          PRIMARY KEY,
    name            VARCHAR(100)  NOT NULL,
    recipient_email VARCHAR(254),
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

-- Signing in without a passkey: login name + password + a code from an authenticator app (TOTP). Only for people
-- who chose it (e.g. a Linux computer without a passkey store), so in its own table, one row per person.
CREATE TABLE password_login (
    user_id        UUID          PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    -- what the person types, stored in lower case (unique without regard to case)
    login_name     VARCHAR(50)   NOT NULL UNIQUE,
    -- PBKDF2, with algorithm, rounds and salt in the text (PasswordHashing)
    password_hash  VARCHAR(200)  NOT NULL,
    -- the shared secret of the authenticator app, sealed (SecretBox, AES-GCM with the session key) — a database backup alone does not give
    -- away the second factor: "v1:" plus Base64 of nonce, secret and tag
    totp_secret    VARCHAR(255)  NOT NULL,
    -- the last time step a code was accepted for: every code counts only once
    last_totp_step BIGINT        NOT NULL DEFAULT 0,
    date_created   TIMESTAMPTZ   NOT NULL
);

-- One-time recovery codes for a lost phone (instead of the app code); only the SHA-256 hash, deleted when used
CREATE TABLE recovery_code (
    code_hash  VARCHAR(64)  PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES app_user(id) ON DELETE CASCADE
);

CREATE INDEX ix_recovery_code_user ON recovery_code (user_id);

-- Roles, a person ↔ role many to many (ticket #2): the roles are fixed by CaYu (not made in the admin), a person has ADMIN or EDITOR, the owner
-- (the one who set CaYu up) OWNER as well; REVIEWER publishes pages handed in for review (ticket #8).
CREATE TABLE role (
    name VARCHAR(10) PRIMARY KEY
);
INSERT INTO role (name) VALUES ('ADMIN'), ('EDITOR'), ('OWNER'), ('REVIEWER');

CREATE TABLE user_role (
    user_id UUID        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role    VARCHAR(10) NOT NULL REFERENCES role(name),
    PRIMARY KEY (user_id, role)
);
-- at most one owner (UserService keeps that there is one: it is handed over, never just taken away)
CREATE UNIQUE INDEX ux_user_role_one_owner ON user_role (role) WHERE role = 'OWNER';

-- Rights per area (ticket #34): a person of the editorial team who has areas looks after only those — each area is a page of the main
-- menu with everything below it in the menu (worked out from the menu at each request, so new sub pages belong to it at once). Anchored
-- on the page, not the menu entry: the menu gets new entries each time it is saved. Without areas: the whole website, as before.
CREATE TABLE user_area (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    page_id UUID NOT NULL REFERENCES page(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, page_id)
);

-- Who uploaded a file — people with areas change and delete only their own. Files without a row (e.g. imported): nobody with an area may
-- delete them; the person deleted, the row goes too.
CREATE TABLE media_uploader (
    media_id UUID PRIMARY KEY REFERENCES media(id) ON DELETE CASCADE,
    user_id  UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE
);

-- Four-eyes principle (ticket #8), off by default (setting "review"). When on, the editorial team hands a page in for review; people with the
-- role REVIEWER (or admins) publish it — not the one who changed it last (admins may publish their own changes).
-- A person's mail address, freely given — for the mails of the review. Not everybody has one, so a table of its own.
CREATE TABLE user_mail (
    user_id UUID         PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    address VARCHAR(254) NOT NULL
);

-- A page waiting for review: one row while it waits. The person gone, the request goes with them.
CREATE TABLE page_review (
    page_id      UUID        PRIMARY KEY REFERENCES page(id) ON DELETE CASCADE,
    submitted_by UUID        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    submitted_at TIMESTAMPTZ NOT NULL
);

-- The last refusal of a page, with its reason — shown at the page until it is handed in again or published.
CREATE TABLE page_rejection (
    page_id     UUID         PRIMARY KEY REFERENCES page(id) ON DELETE CASCADE,
    rejected_by UUID         NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    rejected_at TIMESTAMPTZ  NOT NULL,
    reason      VARCHAR(500) NOT NULL
);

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

-- Registration for dates (ticket #31): visitors sign up on a page of the date, confirm by a link in a mail (double opt-in), sign off by another. The first
-- data CaYu keeps of visitors: only name, address and how many come, deleted a while after the date. What only some rows have lies in a table of its
-- own — every column below is filled in every row.

-- Only dates with registration: how many places (per day for a repeated date), how many persons one registration may bring, and whether a repeated
-- date lets people choose single days (without: the whole series only; no effect on a date that is not repeated).
CREATE TABLE event_registration_setup (
    event_id        UUID PRIMARY KEY REFERENCES event(id) ON DELETE CASCADE,
    places          INTEGER NOT NULL,
    persons_max     INTEGER NOT NULL,
    days_selectable BOOLEAN NOT NULL,
    -- the waiting list (ticket #42): a registration confirmed while all places are taken gets the status WAITING and moves up in the order of
    -- date_created
    waitlist        BOOLEAN NOT NULL DEFAULT FALSE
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

-- Signing in over OIDC (ticket #33): a person connected with the login of the installation's provider (one provider per installation). Only people
-- who connected have a row — every column is filled. subject: the fixed id of the person at the provider ("sub"), never the mail address, which some
-- providers let people change. The provider's own settings lie in site_setting "oidc" (secret sealed) or come from the installation (CAYU_OIDC_*).
CREATE TABLE oidc_login (
    user_id      UUID         PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    issuer       VARCHAR(255) NOT NULL,
    subject      VARCHAR(255) NOT NULL,
    date_created TIMESTAMPTZ  NOT NULL,
    UNIQUE (issuer, subject)
);
