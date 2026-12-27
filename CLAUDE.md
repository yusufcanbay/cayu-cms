# CLAUDE.md — CaYu CMS

## Was ist dieses Projekt?

CaYu CMS ist ein schlankes, sicheres Open-Source-CMS für kleine Websites (Praxen, Handwerker, Vereine,
kleine Firmen). Kein WordPress-Nachbau, sondern bewusst weniger — aber besser: statische Auslieferung,
keine Fremd-Plugins im Kern, DSGVO ab Werk, Installation mit einem Befehl.

Eigenständiges Projekt, technische Basis übernommen von Praxisflow (`../Praxisflow`).
Entwickler: Yusuf.

Vollständiges Konzept: `project_md/concept.md`
Technische Architektur: `project_md/architecture.md`
Roadmap & offene Tasks: `project_md/roadmap.md`

## Build & Run

```bash
# Alles bauen
./gradlew build -x test

# core im Dev-Modus starten (Port 8090)
./gradlew :services:core:quarkusDev

# Tests — der ganze Lauf bricht unter 96 % Zeilen-Abdeckung ab (Bericht: services/core/build/jacoco-report/index.html)
./gradlew test

# Mutationstests der Kernregeln (PIT, ~2 min, eigener Lauf) — bricht unter 99 % gefundener Mutationen ab (Bericht: services/core/build/reports/pitest/)
./gradlew :services:core:pitest

# Docker (PostgreSQL + core + Caddy) → http://localhost:8480
scripts/docker.sh up      # bauen (komplett in Docker) + starten
scripts/docker.sh demo    # Demo-Inhalte (Hausarztpraxis, DE/EN/Leichte Sprache, jeder Baustein) — Vorlage „demo“, nur auf leerer Website
scripts/docker.sh setup-code   # Code für die erste Admin-Person (Login mit Passkey, ohne Passkey mit Passwort + App-Code)
scripts/docker.sh recovery "Name"   # Notfall-Link, z. B. wenn der einzige Admin-Passkey verloren ist
scripts/docker.sh owner "Name"      # Notfall: diese Admin-Person wird Inhaber (wenn der Inhaber nicht mehr da ist)
scripts/docker.sh reset   # alles löschen (fragt nach, --yes: ohne Rückfrage; ebenso fresh)
scripts/docker.sh fresh   # reset + up + demo — nötig nach Änderung an V1__init.sql (bis zum ersten Release)

# Server (Linux mit Docker, Domain zeigt auf den Server): fragt Domain, SMTP, Admin-Zugriff → HTTPS automatisch
scripts/install.sh
scripts/install-test.sh start|shell|stop   # frischer „Server“ (Docker in Docker) zum Ausprobieren von install.sh, Domain cayu.localhost; start --clone: Code von Codeberg wie ein echter Server (lädt das fertige Image)
scripts/secure-server.sh              # Server absichern (install.sh bietet es an): Sicherheits-Updates automatisch, SSH nur mit Schlüssel, fail2ban
scripts/release.sh [0.1.0]            # fertiges Image des Commits (amd64 + arm64) nach Codeberg — Server laden es statt zu bauen; mit Nummer: Version freigeben (signierter Tag v0.1.0, CHANGELOG-Abschnitt und Schlüssel ~/.ssh/cayu-release nötig)
scripts/release-signature-test.sh     # Prüfung der Signatur von Versionen gegen Fälschungen (1 s, ohne Docker)
scripts/docker-sh-test.sh             # Prüfung von docker.sh ohne Docker (Sekunden): ein/aus im crontab, fehlgeschlagene und nicht versuchte Updates, immer nur ein Vorgang
scripts/docker.sh channel [release|main]   # was update bringt: nur freigegebene Versionen (neue Installationen) oder jeden Commit (Demo)
scripts/docker.sh auto-update on|off  # jede Nacht 4:15 die Fehlerkorrekturen der laufenden Version (nur Kanal release, 0.1.0 → 0.1.x), fehlgeschlagene nicht erneut
scripts/docker.sh update-requests on|off   # Updates aus der Verwaltung (Einstellungen → Version, „Jetzt aktualisieren“): alle 5 Min nachsehen, sicher einspielen
scripts/docker.sh update              # neue Version sicher: Verwaltung gesperrt, Sicherung, bauen, bereit? sonst automatisch zurück (--no-pull: der Stand hier)
scripts/update-test.sh                # gutes und kaputtes Update gegen das laufende Docker ausprobieren (Rückweg, Sperre, Inhalte)
scripts/handbook.sh [--en] [Adresse] ["wen fragen"]  # Benutzerbuch als PDF (deutsch, --en englisch) mit Bildern dieser Version → build/handbook/ (Wegwerf-Installation, Texte: e2e/handbook/handbook.de.html + handbook.en.html, immer beide ändern)
scripts/docker.sh backup [14]         # Datenbank + Medien nach backups/ (die neuesten 14 behalten)
scripts/docker.sh restore backups/cayu-….tar.gz   # alles durch die Sicherung ersetzen (fragt nach; sichert vorher den jetzigen Stand, beschädigte Sicherung ändert nichts)
scripts/fetch-backups.sh root@server  # auf dem eigenen Rechner: Sicherungen des Servers nach ~/CaYu-Sicherungen/ holen (nur neue)
scripts/docker.sh db-password         # neues zufälliges Datenbank-Passwort (docker/secrets/), nicht bereit → zurück zum alten
scripts/docker.sh admin-access on|off # Verwaltung von überall / nur aus privaten Netzen
scripts/docker.sh edge join|leave|list # mehrere Websites auf einem Server: diese hinter den gemeinsamen Eingang (../cayu-edge) / wieder allein
scripts/docker.sh admin-token on|off  # Token für Skripte (demo, E2E) an / aus — liegt mit den anderen Geheimnissen in docker/secrets/
scripts/docker.sh oidc-test on|off    # Test-Keycloak (Port 8180) für e2e/tests/oidc.spec.js dazu / weg
scripts/docker.sh logs                # Log von core mitlesen
scripts/docker.sh debug on|off        # mehr Details im Log (DEBUG, z. B. Grund abgelehnter Anfragen) / wieder normal
scripts/check-aborts.sh [10 150]      # vom Browser abgebrochene Anfragen dürfen keine Fehler im Log hinterlassen (common/Uninterrupted)

# admin-gui (Vanilla JS + Rollup) → core/src/main/resources/META-INF/resources/admin (nicht im Git)
cd services/admin-gui && npm run build   # bzw. npm run watch, npm test (Vitest)

# Farbpaletten neu erzeugen (prüft WCAG-Kontrast, bricht bei Fehlern ab)
node services/design-system/scripts/generate-site-colors.mjs

# E2E (Playwright, gegen Docker — legt eine eigene Test-Website an und räumt sie danach weg, die Inhalte dort bleiben)
cd e2e && npx playwright test
scripts/e2e-fresh.sh [forms.spec.js]   # dasselbe in einer Wegwerf-Installation des letzten Commits (eigener Port, das eigene Docker bleibt unberührt)
scripts/update-from-release-test.sh [v0.1.1] [--no-browser]   # Update von der letzten Version auf den letzten Commit in einer Wegwerf-Installation: Inhalte, Rückweg, Browser-Tests — vor jeder Version

# Tests bei GitHub (.github/workflows, Codeberg spiegelt dorthin): jeder Push auf main Tests + Image, nachts E2E + Update von der letzten Version, montags Mutationstests + Java-Image
scripts/java-image-check.sh            # läuft die neueste Version noch auf dem neuesten Java-Image? Nein = Korrektur-Version fällig
```

## Projekt-Struktur

```
CaYuCms/
├── services/
│   ├── core/           → Quarkus-Service (Port 8090) — Content-API, Medien, Generator, Login
│   ├── admin-gui/      → Verwaltung unter /admin (Vanilla JS + Rollup, lit-html, Vaadin-Router)
│   ├── themes/         → Themes (Qute-Templates + CSS auf Tokens): Liste in themes/index.json, alle bauen auf „basis“ auf
│   ├── design-system/  → Material Design 3: Tokens + Bausteine (übernommen von Praxisflow); design-choices.json = Design-Auswahlen
│   └── contracts/      → Namen, die core und Admin teilen: enums.json, forms.json, lists.json, editor.json (geprüft von ContractsTest + contracts.test.js)
├── e2e/              → Playwright-Tests (Admin, Website, Barrierefreiheit mit axe-core)
├── docker/           → docker-compose.yml, Caddyfile, Dockerfile (baut admin-gui + core)
├── scripts/          → docker.sh, install.sh (Bash; die Demo ist die versteckte Website-Vorlage „demo“)
├── buildSrc/           → Java-Conventions (Java 25, Gruppe de.cayu.cms)
├── gradle/             → Version Catalog
└── project_md/         → Alle Dokumentationsdateien
```

## Coding-Konventionen (identisch zu Praxisflow)

- Java 25, Quarkus, Hibernate Reactive + Mutiny
- Formatierung nach Yusufs IntelliJ-Schema: Zeilen bis 180 Zeichen (auch Javadoc), Imports in
  Blöcken andere (`com` …) + `java` → `javax`/`jakarta` → `org`/`io` → `de` → statische, je Block eine Leerzeile;
  reine Formatierungs-Commits in `.git-blame-ignore-revs` eintragen
- `this.` für alle Instanzmethoden/-felder
- `final` für alle Object-Parameter
- Immer `if () {}` mit Klammern
- Über ein Enum ein `switch` mit allen Fällen, ohne `default` (ein neuer Wert kompiliert erst, wenn jede Stelle
  entschieden hat); Fälle ohne Wirkung stehen ausdrücklich da, mit Kommentar warum. Ternary `a ? b : c` nur mit einer
  einfachen Bedingung — verschachtelt oder mit `&&`/`||` → `if/else` oder `switch`. Prüft `ArchitectureTest`
- Teile eines regulären Ausdrucks nie über ihre Nummer: in der Funktion `final int address = 2;` mit Kommentar, was
  darin steht, dann `link.group(address)`; eine Konstante nur, wenn derselbe Teil an mehreren Stellen gebraucht wird.
  Prüft `ArchitectureTest`
- Logs: jede Aktion, die etwas ändert, mit `Log.infof` (was, welche Id); Auffälliges mit `warnf`; Details für die
  Fehlersuche mit `debugf`. Nie Inhalte von Formularen, E-Mail-Adressen, Passwörter oder Tokens loggen.
- Ein Schritt einer `Uni`-Kette bekommt ein Lambda oder `this::…`, nie einen Aufruf: `.call(this.audit(id))` liefe sofort,
  beim Zusammenbauen der Kette — vor den Schritten davor; `.call(() -> this.audit(id))`. Prüft `ArchitectureTest`
- Keine Aufrufe als Argumente verschachteln: Zwischenergebnis in eine benannte Variable, dann die Variable übergeben
  (`final Uni<SiteModel> loaded = this.loader.load(run); return this.onWorker(loaded, …);`); längere Lambdas → eigene
  Methode (`this::renderPreview`)
- camelCase für alle Methodennamen (auch Tests)
- Kommentare auf Englisch, Doku auf Deutsch
- admin-gui wie die bridge-gui (`project_md/admin-gui-umbau.md`): `boundary/` nur Ansicht und Ereignisse,
  `control/` die Aufrufe an den Server mit `store.dispatch`, `entity/` der Slice (Redux Toolkit, `src/store/Store.js`)
  und reine Funktionen mit Vitest-Test. Ein Element liest den Store über `extractState(state)`. Aktionen heißen nach
  dem Ereignis (`pagesLoaded`, `draftChanged`), nie `setX`; Anfragen an den Server als `createAsyncThunk` (läuft/
  fertig/Fehler von selbst, nur die neueste Antwort zählt); Formular-Entwürfe liegen im Store (`draftChanged`), die
  Feld-Bausteine (`cayu-input` …) halten keinen eigenen. Nur Reines der Ansicht (offener Dialog, Fokus) bleibt im
  Element (`_set`). Höchstens 400 Zeilen je Datei (`fileSize.test.js`)
- Keine inline styles im Frontend — immer CSS-Klassen
- Alle sichtbaren Strings über i18n
- Design: nur Tokens + Bausteine aus `services/design-system/`, keine festen Farben/Schriftgrößen
- Admin-REST-Endpunkte immer unter `/api/admin/*` mit `@RolesAllowed`, Seiten-URLs der admin-gui unter `/admin/*`
- Datenbank-Sitzungen nur per Annotation an einer benannten Methode (`@WithSession`, `@WithTransaction`), nie
  `Panache.withSession(...)` im Code; Resources rufen Services, nie Repositories. Braucht ein Ablauf zwischendurch
  keine Sitzung (Dateien, Passkey-Prüfung, Mail), bekommt der Datenbank-Teil eine eigene annotierte Methode
  (nicht `private`). Prüft `ArchitectureTest`
- Reguläre Ausdrücke nur mit Kommentar: was sie durchlassen, je ein Beispiel ✓ und ✗. Gemeinsame Regeln (eine
  Zeile, E-Mail, Telefon, Farbe, Steuerzeichen, UUID, Adresse aus einem Namen) stehen einmal in `common/TextRules`;
  wo einfacher Code klarer ist (`startsWith`, `UUID.fromString`), kein Regex. Prüft `ArchitectureTest`
- Ein Text, der in einer Klasse zweimal vorkommt, wird eine benannte Konstante — eine je Bedeutung, nicht je
  Buchstabenfolge (`SAVED_CREATED` ≠ `CREATED`). Namen, die in mehreren Klassen dasselbe bedeuten, stehen einmal:
  Seiteninhalt `BlockJson`, Formular `FormJson`, Website-Einstellungen `SiteJson`, Vorlagen-Format `TemplateJson`,
  Namen für die Theme-Vorlagen `TemplateData`, Sprache `Languages.GERMAN`. Ausgenommen: `""`/Satzzeichen, Annotationen,
  Log- und Exception-Meldungen. Prüft `ArchitectureTest`
- Keine Exception still schlucken: der `catch` loggt, wirft weiter oder sagt in einem Kommentar, warum keins von
  beiden nötig ist („kein Datum: die Antwort ist ungültig“). Nie Geheimnisse loggen — auch nicht über die Meldung
  einer Exception, die den gelesenen Wert zitieren kann. Ebenso in einer `Uni`-Kette: durch einen Wert ersetzt nur mit
  der Art des Fehlers (`.onFailure(NotFoundException.class).recoverWithNull()`), sonst mit Log oder Kommentar — eine kurz
  gestörte Datenbank ist kein „gibt es nicht“. Prüft `ArchitectureTest`
- Listen aus einem Repository haben eine Reihenfolge (`order by`) oder einen Kommentar, warum jede recht ist
  (`// any order: a set of ids`) — sonst antwortet die Datenbank, wie sie will. Prüft `ArchitectureTest`
- Eine Methode hat höchstens 60 Zeilen; die wenigen längeren stehen mit ihrer Länge in `LONGER_FOR_NOW` und dürfen nur
  kürzer werden. Prüft `ArchitectureTest`
- admin-gui: kein Fehler verschwindet still — ein `catch` benutzt den Fehler oder sagt in einem Kommentar, warum er egal ist
  (`silentErrors.test.js`). Ein Slice nimmt nur die neueste Antwort (`meta.requestId` vergleichen) oder sagt mit
  `// a late answer …`, warum eine späte nicht schadet (`lateAnswers.test.js`)
- Jackson 3 (seit Quarkus 4), ohne Kompatibilitätsmodus (kein `builderWithJackson2Defaults`, kein
  `fail-on-null-for-primitives=false`): ein Record, der aus JSON gelesen wird (Request, Datei, Vorlage), hat `Boolean`/`Integer`
  statt `boolean`/`int`, im kompakten Konstruktor auf `false`/`0` gesetzt, wenn es fehlt. Anleitung mit allen Fehlerbildern:
  `../BiteflowPoct/project_md/QUARKUS_4_MIGRATION.md`
- Abfragen (HQL, Bedingungen wie `"id in ?1"`, Sortierungen) nur im Repository als benannte Methode — Dienste rufen
  `findWithUser(id)`, `listByName()` …, nie `find("from …")`; gelöscht wird per `deleteRow(id)` (`common/RowDelete`)
- Öffentliche Website = nur statische Dateien, kein dynamischer Code im öffentlichen Pfad
- Im HTML der Website kein ausführbares Skript außer den eigenen Dateien (CSP `script-src 'self'`); erlaubt sind
  Daten-Blöcke wie JSON-LD (`<script type="application/ld+json">`, schema.org) — nur aus `StructuredData`, als JSON von
  Jackson geschrieben und jedes `<` als `\u003c`, damit kein Text den Block beendet (`StructuredDataTest`)
- Dateiformate, die weitergegeben oder später wieder gelesen werden (Export, Website-Vorlagen), tragen eine eigene
  Format-Version im Code (nicht die Gradle-Version): Format geändert → Version erhöhen + Migrationsschritt dazu
- Nie .drawio / .*drawio.bkp committen
- Nie .claude/ committen

## Leitplanken (nicht verhandelbar ohne bewusste Entscheidung)

1. **Schlank vor vollständig** — jedes Feature muss für die Zielgruppe nötig sein. Im Zweifel weglassen.
2. **Sicher durch Architektur** — öffentlich nur HTML/CSS/Bilder; Admin getrennt; kein Upload ausführbarer Dateien.
3. **Keine Fremd-Plugins im Kern** — Erweiterungen erst nach stabilem Kern und nur in Sandbox.
4. **Datenschutz ab Werk** — keine externen Ressourcen (Fonts, CDNs, Tracking), cookie-frei.
5. **Ein Befehl zur Installation** — Docker + Caddy + HTTPS automatisch.
6. **Barrierefrei ab Werk** — WCAG 2.1 AA / BITV 2.0 in allen Themes, Komponenten, Formularen und im Admin;
   jede neue Komponente wird darauf geprüft (E2E mit axe-core).
