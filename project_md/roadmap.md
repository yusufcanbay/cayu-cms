# CaYu CMS — Roadmap

Stand: 2026-10-23

## Phase 0 — Fundament ✅ / ⏳

- [x] Projekt angelegt (Gradle, buildSrc, Version Catalog, design-system aus Praxisflow)
- [x] `services/core` mit Status-Endpunkt `/api/status` + Test
- [x] Konzept, Architektur, Roadmap
- [x] Lizenz: AGPL-3.0
- [x] Datenbank: PostgreSQL, Login: Passkeys ohne Keycloak
- [ ] Name/Marke prüfen — siehe concept.md §8

## Phase 1 — Inhalte & Generator (MVP-Kern)

- [x] Datenbank + Flyway `V1__init.sql` (Page, Media, MenuItem, SiteSetting) + Repositories
- [x] Content-API `/api/admin/pages` (CRUD, Entwurf/Veröffentlicht, Versionen, Protokoll)
- [x] Mehrsprachigkeit + Leichte Sprache (Ansichten pro Seite, Umschalter, hreflang) — concept.md §12
- [ ] Block-Format + Validierung (Text, Überschrift, Bild, Button, Spalten)
- [x] Generator: Qute → `site/` (atomar über Releases + Symlink), Sitemap, robots.txt, 404, Sprachen
- [ ] Erste Vorlage „Klar“ auf Tokens

## Phase 2 — Admin-Oberfläche

- [ ] admin-gui-Gerüst (Rollup, Router, i18n, design-system) — Aufbau wie Praxisflow
- [ ] Seitenliste, Block-Editor (Sortable.js), Vorschau
- [ ] Medienverwaltung (Upload, Verkleinern, WebP, Alt-Texte)
- [ ] Menü + Footer
- [ ] Design-Einstellungen (Logo, Farben, Schrift, Vorlage)

## Phase 3 — Sicherheit & Betrieb

- [ ] Login mit Passkeys (WebAuthn), Rollen ADMIN/EDITOR
- [ ] Kontaktformular → Mail (Honeypot, Rate-Limit)
- [ ] Docker Compose: Caddy + core + PostgreSQL, HTTPS
- [ ] CSP/Security-Header, E2E-Test „keine externen Ressourcen“

## Phase 4 — Umsteiger & Release

- [ ] WordPress-Import (WXR)
- [ ] Backup/Export
- [ ] Impressum-/Datenschutz-Vorlagen
- [ ] 2 weitere Vorlagen
- [ ] README, Installationsanleitung, CLA, öffentliches Repo
- [ ] v0.1 veröffentlichen

## Später

- Revisionen, Vorschau-Links
- Blöcke: Öffnungszeiten, Team, Termine, FAQ
- Erweiterungen in Sandbox
