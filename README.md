# CaYu CMS

**English:** [docs/en/README.md](docs/en/README.md)

Ein schlankes, sicheres Open-Source-CMS für kleine Websites: Arztpraxen, Schulen, Vereine, Handwerksbetriebe,
kleine Firmen. Kein WordPress-Nachbau, sondern bewusst weniger und dafür besser.

- **Sicher durch Architektur:** Die öffentliche Website besteht nur aus statischen Dateien (HTML, CSS, Bilder).
  Kein PHP, keine Datenbank im öffentlichen Pfad, keine Fremd-Plugins.
- **Barrierefrei ab Werk:** WCAG 2.1 AA / BITV 2.0 in allen Stilen, Komponenten und Formularen, auch in der
  Verwaltung. Jede Komponente wird automatisch mit axe-core geprüft.
- **Datenschutz ab Werk:** keine externen Schriften, kein CDN, kein Tracking, ohne Cookies.
- **Installation mit einem Befehl:** Docker, Caddy und HTTPS richten sich von selbst ein.

Ausprobieren: **https://demo.cayu.de**

![Die fertige Website einer Hausarztpraxis](docs/screenshots/website.png)

## Was es kann

- **Bearbeiten, wo man es sieht:** Die Seite wird im Editor so gezeigt wie auf der Website. Text, Bilder und
  Komponenten (Hero, Team, Öffnungszeiten, Karte, Fragen und Antworten …) ändert man direkt dort.
- **Mehrere Sprachen und Leichte Sprache:** je Seite, mit Sprachwahl auf der Website.
- **Formular-Baukasten:** Schritte, Bedingungen, Einwilligung zum Datenschutz. Zustellung per E-Mail oder als
  signiertes JSON an einen Endpunkt. Gespeichert wird nichts.
- **Website-Vorlagen** für verschiedene Branchen, eigene Vorlagen, Import aus WordPress.
- **Prüfung der Barrierefreiheit** der Inhalte (Linktexte, Bildbeschreibungen, Überschriften) vor dem Veröffentlichen.
- **Anmeldung mit Passkey** (oder Passwort mit App-Code), Geräte verwalten, überall abmelden.
- **Betrieb:** Sicherung und Wiederherstellung, sichere Updates mit automatischem Rückweg, Zustand des Servers im Admin.

| Editor | Formular-Baukasten |
|---|---|
| ![Der Editor zeigt die Seite wie auf der Website](docs/screenshots/editor.png) | ![Der Formular-Baukasten mit Feldern, Vorschau und Einstellungen](docs/screenshots/formular-baukasten.png) |

## Was es bewusst nicht kann

Kein Shop, keine Mitglieder-Logins auf der Website, keine Plugins, kein Tracking. Eine Installation ist eine Website.
Das hält CaYu klein, sicher und für Menschen ohne Technik-Wissen bedienbar.

## Schnellstart

Lokal (braucht Docker):

```bash
scripts/docker.sh up     # bauen und starten → http://localhost:8480
scripts/docker.sh demo   # Demo-Inhalte einer Hausarztpraxis
scripts/docker.sh setup-code   # Code für die erste Anmeldung unter /admin
```

Auf einem Server (Linux mit Docker, die Domain zeigt auf den Server):

```bash
scripts/install.sh       # fragt Domain, E-Mail-Versand und Land, HTTPS kommt automatisch
```

Mehr dazu: [Installation](project_md/installation.md), unter Windows: [Installation unter Windows](project_md/installation-windows.md).

## Technik

| Teil | Womit |
|---|---|
| Server (`services/core`) | Java 25, Quarkus, Hibernate Reactive, PostgreSQL, Flyway |
| Verwaltung (`services/admin-gui`) | Vanilla JS, Web Components mit lit-html, Redux Toolkit, Rollup |
| Website (`services/themes`) | Qute-Vorlagen, statisch erzeugt, ausgeliefert von Caddy |
| Design (`services/design-system`) | Material Design 3 Tokens, Farben mit geprüftem WCAG-Kontrast |
| Tests | JUnit (mindestens 95 % Zeilenabdeckung), Vitest, Playwright mit axe-core in Chrome und Firefox |

Entwickeln:

```bash
./gradlew :services:core:quarkusDev       # Server im Dev-Modus (Port 8090)
./gradlew test                             # Java-Tests mit Abdeckung
cd services/admin-gui && npm test          # Vitest
cd e2e && npx playwright test              # E2E gegen Docker
```

Konzept: [concept.md](project_md/concept.md) · Architektur: [architecture.md](project_md/architecture.md) ·
Datenmodell: [entitaeten.md](project_md/entitaeten.md) · Roadmap: [roadmap.md](project_md/roadmap.md)

## Stand

CaYu läuft im Testbetrieb (siehe Demo). Das erste offizielle Release folgt, sobald die Sicherheits-Durchsicht
abgeschlossen ist. Bis dahin können sich Datenformate noch ändern; Updates stellen vorhandene Inhalte automatisch um.
Vor dem ersten Release kann einmal eine neue Installation nötig sein: vorher die Website exportieren,
danach neu installieren und den Export wieder importieren. Personen und Zugangsdaten sind nicht im Export — die erste
Admin-Person wird neu angelegt und lädt die anderen wieder ein.

## Mitmachen

Beiträge sind willkommen, mit `git commit -s` (DCO), siehe [CONTRIBUTING.md](CONTRIBUTING.md).
Sicherheitslücken bitte nicht als Issue, sondern wie in [SECURITY.md](SECURITY.md) beschrieben melden.

## Lizenz

[AGPL-3.0](LICENSE)
