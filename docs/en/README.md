> English translation of [README.md](../../README.md). The German original is authoritative.

# CaYu CMS

**Deutsch:** [README.md](../../README.md)

A lean, secure open-source CMS for small websites: medical practices, schools, clubs, trade businesses,
small companies. Not a WordPress clone, but deliberately less, and better for it.

- **Secure by architecture:** The public website consists only of static files (HTML, CSS, images).
  No PHP, no database in the public path, no third-party plugins.
- **Accessible out of the box:** WCAG 2.1 AA / BITV 2.0 in all styles, components and forms, including the
  admin area. Every component is checked automatically with axe-core.
- **Privacy out of the box:** no external fonts, no CDN, no tracking, no cookies.
- **Installation with one command:** Docker, Caddy and HTTPS set themselves up.

Try it: **https://demo.cayu.de**

![The finished website of a family doctor's practice](../screenshots/website.png)

## What it can do

- **Edit where you see it:** The editor shows the page exactly as it appears on the website. Text, images and
  components (hero, team, opening hours, map, questions and answers …) are changed right there.
- **Multiple languages and Easy Language:** per page, with a language switcher on the website.
- **Form builder:** steps, conditions, privacy consent. Delivery by email or as signed JSON to an endpoint.
  Nothing is stored.
- **Website templates** for various sectors, your own templates, import from WordPress.
- **Accessibility check** of the content (link texts, image descriptions, headings) before publishing.
- **Sign-in with passkey** (or password with app code), manage devices, sign out everywhere.
- **Operations:** backup and restore, safe updates with automatic rollback, server status in the admin area.

| Editor | Form builder |
|---|---|
| ![The editor shows the page as it appears on the website](../screenshots/editor.png) | ![The form builder with fields, preview and settings](../screenshots/formular-baukasten.png) |

## What it deliberately does not do

No shop, no member logins on the website, no plugins, no tracking. One installation is one website.
This keeps CaYu small, secure and usable by people without technical knowledge.

## Quick start

Locally (requires Docker):

```bash
scripts/docker.sh up     # build and start → http://localhost:8480
scripts/docker.sh demo   # demo content of a family doctor's practice
scripts/docker.sh setup-code   # code for the first sign-in at /admin
```

On a server (Linux with Docker, the domain points to the server):

```bash
scripts/install.sh       # asks for domain, email sending and country, HTTPS comes automatically
```

More: [Installation](installation.md), on Windows: [Installation on Windows](installation-windows.md).

## Technology

| Part | With what |
|---|---|
| Server (`services/core`) | Java 25, Quarkus, Hibernate Reactive, PostgreSQL, Flyway |
| Admin area (`services/admin-gui`) | Vanilla JS, Web Components with lit-html, Redux Toolkit, Rollup |
| Website (`services/themes`) | Qute templates, generated statically, served by Caddy |
| Design (`services/design-system`) | Material Design 3 tokens, colors with verified WCAG contrast |
| Tests | JUnit (at least 95 % line coverage), Vitest, Playwright with axe-core in Chrome and Firefox |

Development:

```bash
./gradlew :services:core:quarkusDev       # server in dev mode (port 8090)
./gradlew test                             # Java tests with coverage
cd services/admin-gui && npm test          # Vitest
cd e2e && npx playwright test              # E2E against Docker
```

Concept: [concept.md](concept.md) · Architecture: [architecture.md](architecture.md) ·
Data model: [entitaeten.md](entitaeten.md) · Roadmap: [roadmap.md](roadmap.md)

## Status

CaYu is in trial operation (see demo). The first official release will follow once the security review is
complete. Until then, data formats may still change; updates convert existing content automatically.
Before the first release, a fresh installation may be needed once: export the website first, then
reinstall and import the export again. People and their sign-in data are not part of the export — the first admin is
set up again and invites the others.

## Contributing

Contributions are welcome, with `git commit -s` (DCO), see [CONTRIBUTING.md](CONTRIBUTING.md).
Please do not report security vulnerabilities as an issue, but as described in [SECURITY.md](SECURITY.md).

## License

[AGPL-3.0](../../LICENSE)

## Documentation (English)

- [README](README.md) — this overview
- [CONTRIBUTING](CONTRIBUTING.md) — how to contribute
- [SECURITY](SECURITY.md) — reporting vulnerabilities
- [CHANGELOG](CHANGELOG.md) — what's new
- [concept](concept.md) — concept
- [architecture](architecture.md) — technical architecture
- [funktionen](funktionen.md) — features
- [entitaeten](entitaeten.md) — data model
- [roadmap](roadmap.md) — roadmap
- [installation](installation.md) — installation
- [installation-windows](installation-windows.md) — installation on Windows
- [anmeldung-ablauf](anmeldung-ablauf.md) — sign-in flow
- [anleitung-anmeldung](anleitung-anmeldung.md) — sign-in guide
- [update-strategie](update-strategie.md) — update strategy
- [db-passwort](db-passwort.md) — database password
- [weltweit](weltweit.md) — CaYu worldwide
- [kryptografie](kryptografie.md) — cryptography and quantum safety
- [laender-datei](laender-datei.md) — country file (draft)
- [admin-gui-umbau](admin-gui-umbau.md) — admin-gui refactoring
- [ideen-aus-roq](ideen-aus-roq.md) — ideas from Roq
