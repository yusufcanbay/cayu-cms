# Entitäten — Übersicht

Stand 29.12.2026, Quelle: `services/core/src/main/resources/db/migration/` — `V1__init.sql` (bis 18.12. V1 bis V13, vor Version 0.1 zu einer Datei zusammengefasst),
`V2__rights_outlast_their_page.sql`, `V3__form_webhook.sql` und `V4__pinboard.sql`.
Durchgezogene Linie = Fremdschlüssel in der Datenbank. Gestrichelte Linie = Verweis nur im JSON (Inhalt der Seite,
Formular-Definition, Einstellungen), ohne Fremdschlüssel. Die prüft die Anwendung selbst.

```mermaid
erDiagram
    app_user ||--|{ user_role : "hat Rollen"
    role ||--o{ user_role : "fest: ADMIN, EDITOR, OWNER"
    app_user ||--o{ webauthn_credential : "hat Geräte (Passkeys)"
    app_user ||--o{ user_area : "Bereiche (Redaktion)"
    page ||--o{ user_area : "oben im Bereich"
    app_user ||--o| user_mail : "Mail für die Freigabe"
    page ||--o| page_review : "wartet auf Freigabe"
    app_user ||--o{ page_review : "hat eingereicht"
    page ||--o| page_rejection : "zuletzt abgelehnt"
    app_user ||--o{ page_rejection : "hat abgelehnt"

    event ||--|{ event_translation : "Titel je Sprache"
    event ||--o| event_end : "mehrtägig: letzter Tag"
    event ||--o| event_start_time : "mit Uhrzeit: Beginn"
    event ||--o| event_end_time : "mit Uhrzeit: Ende"
    event ||--o{ event_place : "Ort je Sprache"
    event ||--o{ event_note : "Hinweis je Sprache"
    event ||--o| event_repeat : "wiederholt"
    event ||--o| event_registration_setup : "mit Anmeldung"
    event_registration_setup ||--o| event_registration_deadline : "mit Anmeldeschluss"
    event ||--o{ event_registration : "Anmeldungen"
    event_registration ||--o{ event_registration_day : "nur einzelne Tage"
    event ||--o{ event_in_category : "in Kategorien"
    event_category ||--o{ event_in_category : "hat Termine"
    event_category ||--|{ event_category_translation : "Name je Sprache"
    pinboard_note ||--|{ pinboard_note_translation : "Titel und Text je Sprache"
    pinboard_note ||--o| pinboard_note_image : "mit Foto"
    pinboard_note ||--o| pinboard_note_link : "mit Link"
    media ||--o{ pinboard_note_image : "auf der Pinnwand"
    app_user ||--o{ user_event_category : "Kategorien (Redaktion)"
    event_category ||--o{ user_event_category : "betreut von"
    media ||--o| media_uploader : "hochgeladen von"
    app_user ||--o{ media_uploader : "hat hochgeladen"
    app_user ||--o{ invite : "hat Einladungen"
    app_user ||--o| password_login : "ohne Passkey: Passwort + Code"
    app_user ||--o| oidc_login : "verbunden mit dem Login (OIDC)"
    app_user ||--o{ recovery_code : "Notfall-Codes"
    app_user |o--o{ page_revision : "hat gespeichert"
    app_user |o--o{ audit_event : "hat getan"

    page ||--|{ page_translation : "je Sprache / Leichte Sprache"
    page ||--o{ page_revision : "Versionen"
    page |o--o{ menu_item : "Ziel im Menü"
    menu_item |o--o{ menu_item : "Unterpunkt von"

    form ||--o{ form_target : "weitere Ziele"
    form ||--o| form_webhook : "Webhook statt Mail"
    form ||--o{ form_blocked : "Spam je Tag"

    page }o..o{ media : "Bilder, PDFs (content JSON)"
    page }o..o| form : "Formular-Baustein (content JSON)"
    form }o..o| page : "Datenschutz-Seite (definition JSON)"
    site_setting }o..o| page : "Startseite, Impressum …"
    site_setting }o..o| media : "Logo"
    page_template }o..o{ media : "Bilder (content JSON)"

    app_user {
        UUID id PK
        string name
        int session_generation "Überall abmelden"
    }
    role {
        string name PK "ADMIN | EDITOR | OWNER"
    }
    user_role {
        UUID user_id PK, FK
        string role PK, FK "ADMIN oder EDITOR, Inhaber dazu OWNER (höchstens einer)"
    }
    user_area {
        UUID user_id PK, FK
        UUID page_id PK "ohne Fremdschlüssel (V2): oben im Bereich (#34), Unterpunkte im Menü gehören dazu"
    }
    user_mail {
        UUID user_id PK, FK
        string address "freiwillig, für Mails der Freigabe (#8)"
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
        string status "DRAFT | PUBLISHED (keine eigene Online-Fassung)"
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
        date until_date "höchstens 2 Jahre"
    }
    event_registration_setup {
        UUID event_id PK, FK
        int places "je Tag"
        int persons_max "je Anmeldung"
        boolean days_selectable "Tage einzeln wählbar"
        boolean waitlist "Warteliste, wenn voll"
    }
    event_registration_deadline {
        UUID event_id PK, FK
        date last_day "letzter Tag zum Anmelden"
    }
    event_registration {
        UUID id PK
        UUID event_id FK
        string name
        string email
        int persons
        string language "für die Mails"
        string status "PENDING | CONFIRMED | WAITING"
        string token_hash "SHA-256, eindeutig"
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
        UUID category_id PK "ohne Fremdschlüssel (V2): nur Termine dieser Kategorien (#32)"
    }
    pinboard_note {
        UUID id PK
        date visible_until "letzter Tag, zählt mit"
        string status "DRAFT | PUBLISHED (keine eigene Online-Fassung)"
        timestamptz posted_at "aufgehängt (auch wieder): neueste zuerst"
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
        string url "Adresse oder page:<id>"
    }
    media_uploader {
        UUID media_id PK, FK
        UUID user_id FK "wer hochgeladen hat — nur sie ändert/löscht mit Bereich"
    }
    webauthn_credential {
        string credential_id PK
        UUID user_id FK
        bytes public_key
        long counter
        UUID aaguid "Geräteart"
        time last_used_at
    }
    invite {
        string token_hash PK "nur SHA-256"
        UUID user_id FK
        time expires_at
        time used_at
    }
    oidc_login {
        UUID user_id PK, FK
        string issuer "Anbieter, eindeutig mit subject"
        string subject "feste Id beim Anbieter (sub)"
    }
    password_login {
        UUID user_id PK, FK
        string login_name "eindeutig, klein"
        string password_hash "PBKDF2"
        string totp_secret "Authenticator-App"
        long last_totp_step "jeder Code einmal"
    }
    recovery_code {
        string code_hash PK "nur SHA-256"
        UUID user_id FK
    }
    page {
        UUID id PK
        string type "PAGE | POST"
        string status
        json content "Entwurf: Bausteine"
        json published_content "was online ist"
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
        string recipient_email "freiwillig, nötig beim Veröffentlichen"
        json definition "Felder, Texte"
    }
    form_webhook {
        UUID form_id PK, FK
        string url
        text secret "versiegelt"
        text auth "versiegelt, null = keine Anmeldung"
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
        int count "nur die Zahl"
    }
    media {
        UUID id PK
        string file_name
        string mime_type
        json alt_texts "je Sprache"
        json variants "Größen"
    }
    menu_item {
        UUID id PK
        string menu "MAIN | FOOTER"
        json labels "je Sprache"
        UUID page_id FK "oder url"
        string url
        UUID parent_id FK
        int position
    }
    site_setting {
        string key PK "site, design, mail, social, footer (Entwurf), footerPublished …"
        json value
    }
    audit_event {
        UUID id PK
        string action
        string entity_type
        string entity_id
        string label "Name zur Zeit"
        UUID user_id FK
    }
    content_format {
        int id PK "immer 1"
        int version "Format der Inhalte"
    }
```

`content_format` hat genau eine Zeile und keine Verbindungen: die Format-Version der Inhalte (Bausteine im JSON).
Beim Start (gleich nach Flyway) bringt `ContentMigration` die Inhalte auf die Version im Code und schreibt die neue Version dazu.

## Was beim Löschen passiert

| Wird gelöscht | Folge |
|---|---|
| Person (`app_user`) | Passkeys, Passwort + Code, OIDC-Verbindung, Notfall-Codes, Einladungen, Bereiche, Kategorien, Mail und offene Freigaben weg; Versionen und Protokoll bleiben, `user_id` wird leer |
| Termin (`event`) | Titel, Ende, Uhrzeiten, Ort, Hinweis, Wiederholung und Kategorie-Zuordnung weg |
| Aushang (`pinboard_note`) | Titel, Text, Foto-Verweis und Link weg; das Foto selbst bleibt in der Mediathek |
| Kategorie (`event_category`) | nur ohne Termine (sonst 409); Namen weg, die Zuordnung zur Redaktion bleibt: wer nur diese hatte, darf keine Termine ändern, nicht plötzlich alle |
| Seite (`page`) | Übersetzungen, Versionen und Menüpunkte zur Seite weg; Unterpunkte werden Hauptpunkte; Bereiche der Redaktion bleiben: die Person bleibt eingeschränkt, und kommt die Seite unter ihrer Id zurück (Import, neue Fassung beiseite), gilt der Bereich wieder |
| Formular (`form`) | weitere Ziele und Spam-Zahlen weg |
| Medium, Formular, Seite im JSON | kein Fremdschlüssel — die Dienste prüfen vorher, ob es noch verwendet wird |

## Ohne Tabelle

- Formular-Antworten werden nie gespeichert (Mail oder Webhook).
- Der OIDC-Anbieter ist eine Einstellung (`site_setting` „oidc“, Geheimnis versiegelt) oder kommt von der Installation
  (`CAYU_OIDC_*`); nie im Export.
- Bestätigungen mit dem Passkey (15 Minuten) liegen nur im Speicher.
- Website-Vorlagen sind Dateien: eingebaute in der Anwendung, eigene in einem Ordner auf dem Server. Seitenvorlagen:
  eingebaute als Dateien, eigene in `page_template`.
- Die Dateien der Medien liegen auf der Platte (`<media dir>/<id>`), in `media` stehen nur die Angaben dazu.
