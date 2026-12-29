> English translation of [project_md/entitaeten.md](../../project_md/entitaeten.md). The German original is authoritative.

# Entities — Overview

As of 2026-12-29, source: `services/core/src/main/resources/db/migration/` — `V1__init.sql` (until 2026-12-18 V1 to V13, merged into one file before version 0.1),
`V2__rights_outlast_their_page.sql`, `V3__form_webhook.sql` and `V4__pinboard.sql`.
Solid line = foreign key in the database. Dashed line = reference only in JSON (page content,
form definition, settings), without a foreign key. The application checks these itself.

```mermaid
erDiagram
    app_user ||--|{ user_role : "has roles"
    role ||--o{ user_role : "fixed: ADMIN, EDITOR, OWNER"
    app_user ||--o{ webauthn_credential : "has devices (passkeys)"
    app_user ||--o{ user_area : "areas (editorial team)"
    page ||--o{ user_area : "top of the area"
    app_user ||--o| user_mail : "mail for the review"
    page ||--o| page_review : "waits for review"
    app_user ||--o{ page_review : "handed in"
    page ||--o| page_rejection : "last refused"
    app_user ||--o{ page_rejection : "refused"

    event ||--|{ event_translation : "title per language"
    event ||--o| event_end : "several days: last day"
    event ||--o| event_start_time : "with time: start"
    event ||--o| event_end_time : "with time: end"
    event ||--o{ event_place : "place per language"
    event ||--o{ event_note : "note per language"
    event ||--o| event_repeat : "repeated"
    event ||--o| event_registration_setup : "with registration"
    event_registration_setup ||--o| event_registration_deadline : "with deadline"
    event ||--o{ event_registration : "registrations"
    event_registration ||--o{ event_registration_day : "single days only"
    event ||--o{ event_in_category : "in categories"
    event_category ||--o{ event_in_category : "has dates"
    event_category ||--|{ event_category_translation : "name per language"
    pinboard_note ||--|{ pinboard_note_translation : "title and text per language"
    pinboard_note ||--o| pinboard_note_image : "with photo"
    pinboard_note ||--o| pinboard_note_link : "with link"
    media ||--o{ pinboard_note_image : "on the pinboard"
    app_user ||--o{ user_event_category : "categories (editorial team)"
    event_category ||--o{ user_event_category : "looked after by"
    media ||--o| media_uploader : "uploaded by"
    app_user ||--o{ media_uploader : "has uploaded"
    app_user ||--o{ invite : "has invitations"
    app_user ||--o| password_login : "without passkey: password + code"
    app_user ||--o| oidc_login : "connected with the login (OIDC)"
    app_user ||--o{ recovery_code : "recovery codes"
    app_user |o--o{ page_revision : "saved"
    app_user |o--o{ audit_event : "did"

    page ||--|{ page_translation : "per language / Easy Language"
    page ||--o{ page_revision : "versions"
    page |o--o{ menu_item : "target in menu"
    menu_item |o--o{ menu_item : "sub-item of"

    form ||--o{ form_target : "additional targets"
    form ||--o| form_webhook : "webhook instead of mail"
    form ||--o{ form_blocked : "spam per day"

    page }o..o{ media : "images, PDFs (content JSON)"
    page }o..o| form : "form block (content JSON)"
    form }o..o| page : "privacy page (definition JSON)"
    site_setting }o..o| page : "home page, legal notice …"
    site_setting }o..o| media : "logo"
    page_template }o..o{ media : "images (content JSON)"

    app_user {
        UUID id PK
        string name
        int session_generation "sign out everywhere"
    }
    role {
        string name PK "ADMIN | EDITOR | OWNER"
    }
    user_role {
        UUID user_id PK, FK
        string role PK, FK "ADMIN or EDITOR, the owner OWNER as well (at most one)"
    }
    user_area {
        UUID user_id PK, FK
        UUID page_id PK "no foreign key (V2): top of the area (#34), its sub-items in the menu belong to it"
    }
    user_mail {
        UUID user_id PK, FK
        string address "optional, for the review mails (#8)"
    }
    page_review {
        UUID page_id PK, FK
        UUID submitted_by FK
        timestamp submitted_at
    }
    page_rejection {
        UUID page_id PK, FK
        UUID rejected_by FK
        timestamp rejected_at
        string reason
    }
    event {
        UUID id PK
        date start_date
        string status "DRAFT | PUBLISHED (no separate online copy)"
    }
    event_translation {
        UUID event_id PK, FK
        string language PK
        string title
    }
    event_end {
        UUID event_id PK, FK
        date end_date
    }
    event_start_time {
        UUID event_id PK, FK
        time starts
    }
    event_end_time {
        UUID event_id PK, FK
        time ends
    }
    event_place {
        UUID event_id PK, FK
        string language PK
        string place
    }
    event_note {
        UUID event_id PK, FK
        string language PK
        string note
    }
    event_repeat {
        UUID event_id PK, FK
        string every "WEEKLY | MONTHLY"
        date until_date "at most 2 years"
    }
    event_registration_setup {
        UUID event_id PK, FK
        int places "per day"
        int persons_max "per registration"
        boolean days_selectable "single days choosable"
        boolean waitlist "waiting list when full"
    }
    event_registration_deadline {
        UUID event_id PK, FK
        date last_day "last day to sign up"
    }
    event_registration {
        UUID id PK
        UUID event_id FK
        string name
        string email
        int persons
        string language "for the mails"
        string status "PENDING | CONFIRMED | WAITING"
        string token_hash "SHA-256, unique"
        timestamptz date_created
    }
    event_registration_day {
        UUID registration_id PK, FK
        date day PK
    }
    event_category {
        UUID id PK
        int position
    }
    event_category_translation {
        UUID category_id PK, FK
        string language PK
        string name
    }
    event_in_category {
        UUID event_id PK, FK
        UUID category_id PK, FK
    }
    user_event_category {
        UUID user_id PK, FK
        UUID category_id PK "no foreign key (V2): only dates of these categories (#32)"
    }
    pinboard_note {
        UUID id PK
        date visible_until "last day, included"
        string status "DRAFT | PUBLISHED (no separate online copy)"
        timestamptz posted_at "put up (also again): newest first"
    }
    pinboard_note_translation {
        UUID note_id PK, FK
        string language PK
        string title
        string text
    }
    pinboard_note_image {
        UUID note_id PK, FK
        UUID media_id FK
    }
    pinboard_note_link {
        UUID note_id PK, FK
        string url "address or page:<id>"
    }
    media_uploader {
        UUID media_id PK, FK
        UUID user_id FK "who uploaded it — with areas only they change/delete it"
    }
    webauthn_credential {
        string credential_id PK
        UUID user_id FK
        bytes public_key
        long counter
        UUID aaguid "device type"
        time last_used_at
    }
    invite {
        string token_hash PK "SHA-256 only"
        UUID user_id FK
        time expires_at
        time used_at
    }
    oidc_login {
        UUID user_id PK, FK
        string issuer "provider, unique with subject"
        string subject "fixed id at the provider (sub)"
    }
    password_login {
        UUID user_id PK, FK
        string login_name "unique, lowercase"
        string password_hash "PBKDF2"
        string totp_secret "authenticator app"
        long last_totp_step "each code once"
    }
    recovery_code {
        string code_hash PK "SHA-256 only"
        UUID user_id FK
    }
    page {
        UUID id PK
        string type "PAGE | POST"
        string status
        json content "draft: blocks"
        json published_content "what is online"
        date post_date
    }
    page_translation {
        UUID page_id PK, FK
        string language PK "de, en, de-x-easy"
        string slug
        string title
        string published_title
    }
    page_revision {
        UUID id PK
        UUID page_id FK
        string reason "CREATED, SAVED, PUBLISHED …"
        json content
        UUID user_id FK
    }
    page_template {
        UUID id PK
        string name
        json content
    }
    form {
        UUID id PK
        string name
        string recipient_email "optional, required when publishing"
        json definition "fields, texts"
    }
    form_webhook {
        UUID form_id PK, FK
        string url
        text secret "sealed"
        text auth "sealed, null = no sign-in"
    }
    form_target {
        UUID id PK
        UUID form_id FK
        string recipient_email
        string webhook_url
    }
    form_blocked {
        UUID id PK
        UUID form_id FK
        date day
        int count "the number only"
    }
    media {
        UUID id PK
        string file_name
        string mime_type
        json alt_texts "per language"
        json variants "sizes"
    }
    menu_item {
        UUID id PK
        string menu "MAIN | FOOTER"
        json labels "per language"
        UUID page_id FK "or url"
        string url
        UUID parent_id FK
        int position
    }
    site_setting {
        string key PK "site, design, mail, social, footer (draft), footerPublished …"
        json value
    }
    audit_event {
        UUID id PK
        string action
        string entity_type
        string entity_id
        string label "name at the time"
        UUID user_id FK
    }
    content_format {
        int id PK "always 1"
        int version "format of the content"
    }
```

`content_format` has exactly one row and no relations: the format version of the content (blocks in the JSON).
On startup (right after Flyway) `ContentMigration` brings the content up to the version in the code and writes the new version.

## What happens on deletion

| Deleted | Consequence |
|---|---|
| Person (`app_user`) | Passkeys, password + code, OIDC connection, recovery codes, invitations, areas, categories, mail and open reviews gone; versions and log stay, `user_id` becomes empty |
| Date (`event`) | title, end, times, place, note, repetition and categories gone |
| Notice (`pinboard_note`) | title, text, reference to the photo and link gone; the photo itself stays in the media library |
| Category (`event_category`) | only without dates (else 409); names gone, the assignment to the editorial team stays: who had only this one may change no dates, not suddenly all |
| Page (`page`) | Translations, versions and menu items for the page gone; sub-items become main items; areas of the editorial team stay: the person stays limited, and if the page comes back under its id (import, new version put aside) the area counts again |
| Form (`form`) | Additional targets and spam counts gone |
| Media, form, page in JSON | no foreign key — the services check beforehand whether it is still in use |

## Without a table

- Form responses are never stored (mail or webhook).
- The OIDC provider is a setting (`site_setting` "oidc", secret sealed) or comes from the installation
  (`CAYU_OIDC_*`); never exported.
- Passkey confirmations (15 minutes) are held only in memory.
- Website templates are files: built-in ones in the application, custom ones in a folder on the server. Page templates:
  built-in ones as files, custom ones in `page_template`.
- Media files are stored on disk (`<media dir>/<id>`); `media` holds only their metadata.
