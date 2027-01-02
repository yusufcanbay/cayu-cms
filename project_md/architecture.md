# CaYu CMS — Architektur

Stand: 2026-10-23 (DB: PostgreSQL, Login: Passkeys — entschieden)

## Überblick

```
                 Internet
                    │
               ┌────▼────┐
               │  Caddy  │  HTTPS (Let's Encrypt), liefert statische Seiten aus
               └┬───────┬┘
   /*  (statisch)│       │ /admin/*, /api/admin/*  (optional nur intern/VPN)
                 │       │ /api/form/*            (Kontaktformular, rate-limited)
                 │       │ /api/registration/*    (Anmeldung zu Terminen, rate-limited)
        ┌────────▼──┐  ┌─▼──────────────────────┐
        │ site/     │◄─┤ core (Quarkus, :8090)  │
        │ (HTML,CSS,│  │ Content-API, Medien,   │
        │  Bilder)  │  │ Generator, Login, Mail │
        └───────────┘  └─┬──────────────────────┘
                         │
                    ┌────▼─────┐
                    │PostgreSQL│
                    └──────────┘
```

**Kernprinzip:** Die öffentliche Website besteht nur aus Dateien im Ordner `site/` (genauer: `site/current`, siehe Generator). `core` schreibt sie
beim Veröffentlichen neu. Fällt `core` aus, bleibt die Website online.

## Services

### services/core (Quarkus)

Ein einziger Service — bewusst kein Microservice-Schnitt.

| Paket | Aufgabe |
|---|---|
| `content` | Seiten, Beiträge, Blöcke (Entwurf / veröffentlicht) |
| `media` | Upload, Prüfung (Magic-Bytes), neu kodieren, Versionen für `srcset`, Alt-Texte pro Sprache |
| `navigation` | Menü, Footer |
| `setting` | Website-Einstellungen als Schlüssel/Wert (`site_setting`) |
| `design` | Logo, Farben, Schrift, gewählte Vorlage → erzeugt `tokens.css` der Website |
| `publish` | Generator: rendert alle Seiten mit Qute nach `site/`, Sitemap, robots.txt |
| `form` | Formulare (Admin), öffentlicher Endpunkt `POST /api/form/{id}` → Mail, alle Prüfungen aus concept.md §10 |
| `mail` | Mailserver der Formulare: in der Verwaltung einstellbar (`/api/admin/settings/mail`, nur Admins), sonst der der Installation (`CAYU_SMTP_*`) |
| `auth` | Login mit Passkeys (WebAuthn), Einladungen, Rollen ADMIN/EDITOR, Admin-Token für Skripte |
| `wordpress` | WordPress-WXR-Import: wird eine eigene Website-Vorlage (Seiten, Beiträge, Medien, Menüs, Farbe) |
| `export` | Export und Import der ganzen Website (`content.json` + Medien), Sicherungen vor dem Ersetzen (`SiteBackups`) |
| `version` | Neue Fassung: die Website online beiseitegelegt (`ParkedSite`), die neue in der Verwaltung; online stellen / zurück |
| `audit` | Protokoll: wer hat wann was geändert/veröffentlicht |
| `health` | Zustand des Servers: Datenbank, Ordner von Website und Medien (beschreibbar, ≥ 100 MB frei) — `/q/health/ready` für Docker (nur im Server), `GET /api/admin/health` für die Verwaltung (nur Admins) |

Technik wie Praxisflow: Hibernate Reactive + Panache, Mutiny, Flyway (`V1__init.sql`, seit Demo-Daten neue Schritte
`V2` … `V4`), MapStruct, UUIDs über uuid-creator.

### services/admin-gui (Vanilla JS + Rollup)

- Aufbau wie Praxisflow admin-gui: Vaadin-Router, Web Components `<cayu-*>` auf `BaseElement` (lit-html),
  i18n mit lit-translate (`src/lang/de.js`, `en.js` — Sprache der Verwaltung, unabhängig von den
  Website-Sprachen), design-system (`tokens.css`, `components.css`), Layout/Navigation/Tabellen aus Praxisflow.
- Rollup schreibt nach `core/src/main/resources/META-INF/resources/admin/` (Build-Artefakt, nicht im Git);
  core liefert es unter `/admin/` aus, `AdminSpaFallbackResource` beantwortet Router-Pfade mit `index.html`.
- Domänen-Ordner wie die bridge-gui (`admin-gui-umbau.md`): `domains/<bereich>/boundary` (nur Ansicht und Ereignisse),
  `control` (Aufrufe an den Server mit `store.dispatch`, `createAsyncThunk`) und `entity` (Slice mit Redux Toolkit in
  `src/store/Store.js` + reine Funktionen mit Vitest-Test); höchstens 400 Zeilen je Datei (`fileSize.test.js`).
- Seitenliste (`/admin/pages`) mit Sprachen-Status, Veröffentlichen/Zurückziehen/Löschen, Dialog „Neue Seite“
  (Adresse aus dem Titel, „im Hauptmenü anzeigen“).
- **Menü** (`/admin/menu`): nur das Hauptmenü (die Fußzeile wird im Editor gebaut), Einträge mit Seite oder Link, Beschriftung pro Sprache
  (Leichte Sprache fällt auf ihre Sprache zurück), Reihenfolge mit ↑ ↓, Speichern pro Menü.
- **Unterpunkte** (nur Hauptmenü, bis drei Ebenen): → macht einen Eintrag zum Unterpunkt des Hauptpunkts darüber, ← wieder
  zum Hauptpunkt; ein Hauptpunkt wandert mit seinen Unterpunkten (`MenuModel.js`, Unit-Tests). Unterseiten entstehen
  auch beim Anlegen einer Seite („Im Hauptmenü: als Unterpunkt von …“).
- **Menü im Editor**: Ein Menüpunkt (Haupt-, Unter-, Fußzeile) in der Vorschau öffnet seine Seite im Editor. Nur der
  Menüpunkt der offenen Seite ist bearbeitbar (gestrichelt; nur Admins): rechts Beschriftungen, Platz, Unterpunkte
  (sortieren, entfernen, vorhandene Seite einhängen, neue Unterseite anlegen) — jede Änderung wird sofort
  gespeichert (`MenuEntryPanel.js`). Pfeil und Menü-Knopf gehen auch in der Vorschau auf. Links tragen dafür im
  Editor `data-cayu-page`, die Menüs `data-cayu-menu`.
- **Einstellungen** (`/admin/settings`): Name, Startseite, Hauptsprache, weitere Sprachen, Leichte Sprache.
- **Editor** (`/admin/pages/:id`):
  - `GET /api/admin/pages/{id}/preview?view=` rendert den Entwurf mit dem echten Theme plus Markierungen
    (`EditMarks`: `data-cayu-block`, `data-cayu-field="items[1].title"`), leere Felder werden mit ausgegeben.
    Öffentlich rendert `EditMarks.OFF` nichts davon. Theme-CSS, Schriften und Medien liefert
    `/api/admin/preview/assets|media/*` (nur erlaubte Dateien).
  - `GET /api/admin/pages/{id}/preview/website?view=` zeigt denselben Entwurf ohne Markierungen, so wie die Website ihn
    zeigen wird (Modus `AS_ON_WEBSITE`) — für die Vorschau unter „Design“, um die kein Editor steht (sonst stünden dort
    leere Felder, z. B. ein Karten-Link ohne Text). `POST` auf dieselbe Adresse mit einem Design (nur ADMIN) zeigt ihn mit diesem Design, ohne
    es zu speichern: geprüft wie beim Speichern, die Stil-Dateien dazu merkt sich `PreviewDesigns` kurz im Speicher (gefunden über `?v=`).
  - Die Vorschau steht als `srcdoc`-iframe (gleicher Ursprung, kein Skript im iframe); `FrameEditor` macht
    Texte bearbeitbar (`contenteditable`, beim Einfügen nur reiner Text), setzt pro Komponente eine Leiste
    (↑ ↓ Einstellungen Einfügen Löschen) und markiert fehlende Texte; `editor-frame.css` nur im Editor.
  - `EditorModel` (ohne DOM, mit Unit-Tests): Felder per Pfad lesen/schreiben, übersetzbare Werte pro Ansicht.
  - Seitenleiste aus dem Schema: alles, was nicht in der Seite getippt wird (Links, Uhrzeiten, Auswahl,
    Listen-Einträge, Aussehen, „Zeigen in“) bzw. Seiteneinstellungen (Titel, Beschreibung, Adresse, Sprachen).
  - Entwurf wird automatisch gespeichert (nacheinander, lokaler Inhalt bleibt — Tippen wird nie gestört);
    Strukturänderungen speichern und laden die Vorschau neu. Veröffentlichen meldet, welche Sprachen online
    gingen und welche noch Texte brauchen.
- Block-Editor auf Basis des Form-Builder-Prinzips (Sortable.js, Blöcke als JSON)
- Live-Vorschau: Admin rendert die Seite über `core` mit derselben Vorlage wie der Generator

### services/themes

- Ein Theme = Ordner `services/themes/<id>/` mit `theme.json` und `theme.css` (nur Tokens), dazu bei Bedarf eigene
  Vorlagen (`layout.html`, `search.html`, `registration.html`, `blocks/<komponente>.html`, `footer/*.html`); alle Themes
  stehen in `services/themes/index.json` (`ThemeRegistry`).
- **`basis`**: bringt alle Vorlagen und das gemeinsame CSS (Aufbau, Menü, Formulare, Fokus, Kontrast, Breiten), ist nicht
  wählbar (`"selectable": false`). Die neun Stile (Klar, Sanft, Solide, Elegant, Frisch, Klassisch, Minimal, Freundlich,
  Amtlich) bauen darauf auf und bringen heute nur ihr eigenes `theme.css`.
- **Aufbauen auf einem anderen Theme**: `"base": "basis"` in `theme.json` — das Theme bringt dann nur, was anders ist.
  Fehlende Vorlagen kommen vom Basis-Theme, `assets/theme.css` = CSS der Basis + eigenes CSS. Nur eine Ebene.
  Unabhängig vom Stil liegt nur `core/src/main/resources/templates/site/sitemap.xml` (sieht in jedem Stil gleich aus).
- Der Build kopiert Templates nach `templates/themes/<id>/`, CSS nach `site-assets/themes/<id>/` und
  `index.json`/`theme.json` nach `themes/` in core.
- Auswahl unter **Design** (`design.theme`, Standard `klar`; unbekanntes oder nicht wählbares Theme wird abgelehnt bzw. → `klar`).
- **Breiten**: nur `basis` setzt `--cayu-page-width` (Seite, 72rem) und `--cayu-text-width` (Fließtext, Formulare, FAQ, 48rem);
  alle Themes bauen darauf auf. Unter Design „Breite der Website“ (`design.width`): `normal`, `wide` (90rem / 54rem),
  `wider` (120rem / 60rem) als Klasse `cayu-width-…` auf `<body>` — immer „höchstens“, kleine Bildschirme bleiben gleich;
  der Fließtext wächst weniger als die Seite (lange Zeilen lesen sich schwer).
- Kein JavaScript in Themes, außer kleinen, im Projekt geprüften Helfern (z. B. Galerie). Das Handy-Menü
  läuft ohne JS über `<details>`. Unterpunkte des Hauptmenüs: oben nur die Hauptpunkte; ist man in einem Bereich
  mit Unterseiten (Hauptpunkt oder eine seiner Unterseiten), stehen dessen Seiten als Reiter unter dem Kopf
  (`<nav class="cayu-subnav" aria-label="Untermenü …">`, erster Reiter „Übersicht“ = der Hauptpunkt, wie M3-Tabs,
  seitlich wischbar). Hauptpunkt über der aktuellen Seite bekommt `cayu-nav__link--section`; seitliche Navigation
  (dort keine Reiter) und Handy-Menü zeigen die Unterpunkte eingerückt.
- Alle Themes folgen der **Logik von Material 3** (wie m3.material.io): Bereiche heben sich durch Tonflächen ab statt
  durch Linien (Kacheln/FAQ = `surface-container-low`, keine Rahmen); Farbe kommt in Containern — Hintergrund
  „Hauptfarbe“ = Primär-Container, „Akzent“ = Tertiär-Container, beide als abgerundete Kacheln; der aktuelle
  Menüpunkt ist eine Pille im Sekundär-Container (plus fett); Knöpfe: gefüllt (Primär) für das Wichtigste, tonal
  (Sekundär-Container) für das Nächste; große, leichte Überschriften. Auf einer Kachel nehmen gedämpfte Texte deren
  Textfarbe, Kacheln die hellste Fläche.
- **Symbole** (Feldart `icon`: Kacheln, Knopf `icon`, Hero und Handlungsaufruf `buttonIcon`; Menüpunkte `menu_item.icon` — im Knopf vor dem Text,
  der Text steht dort in `.cayu-button__label`, damit er im Editor bearbeitbar bleibt): 237 ausgewählte Tabler Icons in 11 Gruppen, Allgemein und Gesundheit zuerst (MIT,
  `design-system/icons/site-icons.json` = `{groups, icons}`,
  erzeugt von `scripts/generate-site-icons.mjs` — nur Zeichen-Elemente und Geometrie werden übernommen). Gespeichert
  wird nur der Name (geprüft gegen die Liste), die Website bekommt das SVG inline (`aria-hidden`, Schmuck — der Titel
  sagt, worum es geht) im runden Sekundär-Container wie bei M3. Admin: Auswahl-Dialog mit Suche (Name und Suchbegriffe wie „Kontakt“ in der
  Admin-Sprache und englischer Name), Gruppen-Überschriften und Raster benannter Knöpfe (Pfeiltasten); Liste über
  `GET /api/admin/components/icons`. Marken sind nur dabei, wo sie auf Knöpfen gebraucht werden (`whatsapp`). Neue Symbole: Namen im Skript und in `lang/*.js` ergänzen, bestehende nie
  entfernen (gespeicherte Namen).
- **Hero mit Hintergrundbild** (Option `imageStyle: cover`): Bild füllt den Hero, darüber eine Abdunklung aus 62 % der
  Scrim-Farbe (schwarz) — so ist helle Schrift auch auf einem weißen Foto WCAG AA. Größe `coverSize`: `full` (ganze
  Breite, ~85 % der Fensterhöhe, große Überschrift; Standard) oder `tile` (Kachel). `textWidth: half` hält den Text ab 64rem auf der halben
  Breite (Standard `full`), die andere Hälfte des Fotos bleibt frei. Bewegung `motion`: `zoom`, `pan`,
  `none` — reines CSS, einmal 5 Sekunden (WCAG 2.2.2, kein Pause-Knopf nötig), bei „Bewegung reduzieren“ keine.
  Mit der Liste `slides` (bis 7 weitere, also 8 Bilder — jedes wird geladen) wechseln die Bilder: je ~6 s, 1 s
  Überblendung, sanfter Zoom (bei `none` nur Überblendung), endlos — daher ein Knopf „Bildwechsel anhalten“ (Checkbox,
  wirkt per CSS `:has(:checked)` ohne JavaScript). Das CSS zählt die Bilder selbst (`:has(> picture:nth-of-type(n):last-of-type)`,
  Zyklus n × 6 s, Bild k startet bei (k−1) × 6 s − 1 s). „Bewegung reduzieren“: nur das erste Bild, kein Knopf. Im
  Editor stehen die Bilder still (das erste), die weiteren wählt man in der Liste rechts.
  Optionen `hideHeading`, `hideText`, `hideButton` (z. B. Hero nur mit Bildern): die Überschrift wird nur optisch
  ausgeblendet (`cayu-visually-hidden`, bleibt h1 für Screenreader und Suchmaschinen), Text und Button fallen weg; im
  Editor erscheinen alle drei blass (`cayu-hero__part--hidden`), damit man sie wieder einschalten kann.
- **Klar** (ruhig, tonal), **Sanft** (warm: getönte Seite, Serifen-Überschriften aus dem System, angehobene Kacheln
  mit Schatten, Akzent im Sekundär-Container) und **Solide** (sachlich: dunkler Kopf und Fuß = M3 Inverse Surface,
  gerade Kanten, Balken in der Hauptfarbe); Sanft und Solide bauen auf Klar auf und bestehen nur aus CSS.
- E2E prüft jedes Theme mit jeder der 16 Farben in beiden Farbwirkungen und allen Komponenten (axe, auch Handy mit
  offenem Menü).

### services/design-system

Übernommen aus Praxisflow (M3-Tokens, Bausteine, Roboto lokal, Flaggen). Wird für admin-gui und als
Grundlage der Vorlagen genutzt.

## Datenmodell

```
Page            id, type(PAGE|POST), status(DRAFT|PUBLISHED), content(jsonb), publishedContent(jsonb), publishedAt
PageTranslation pageId, language, slug, title, description, publishedTitle, publishedDescription
                — eine Zeile pro Ansicht: "de", "en", "de-x-easy" (Leichte Sprache, ohne eigenen slug)
PageRevision    id, pageId, reason(SAVED|PUBLISHED|RESTORED), translations(jsonb), content(jsonb), userId, dateCreated
Media           id, fileName, mimeType, sizeBytes, width, height, altTexts(jsonb pro Ansicht), variants(jsonb)
MenuItem        id, menu(MAIN|FOOTER), labels(jsonb pro Ansicht), pageId|url (genau eins, DB-Check), icon, position,
                parentId (Unterpunkt; API: flache Liste mit sub=true; ON DELETE SET NULL → wird Hauptpunkt)
SiteSetting     key, value(jsonb)        → site, homePage, design, mail (Mailserver, Passwort versiegelt), …
User            id, name, email, role
Passkey         id, userId, credentialId, publicKey, signCount
AuditEvent      id, action, entityType, entityId, label, userId, occurredAt — nur Ereignisse, keine Inhalte; label = Name zur Zeit
```

Alle Tabellen mit veränderlichen Daten haben zusätzlich `date_created`, `date_modified`, `version`
(Optimistic Locking). `userId` in PageRevision/AuditEvent verweist auf `app_user` (bleibt beim Entfernen als null).

### Ansichten (Sprachen + Leichte Sprache) — concept.md §12

- Schlüssel einer Ansicht: Sprache (`de`, `en`, `pt-BR`) oder ihre Variante in Leichter Sprache
  (`de-x-easy`, gültiges BCP-47, HTML bleibt `lang="de"`). Helfer: `common.Languages`.
- Website-Sprachen in `site = {"name", "defaultLanguage", "languages": [...], "easyLanguages": [...]}`.
  Ohne Einstellung: nur Deutsch. Einschaltbar sind nur Sprachen mit Website-Texten (`Languages.SUPPORTED`:
  de, en, tr, fr, es, it, pl — je `messages/site_<sprache>.properties`); Leichte Sprache nur für de und en.
  Rechts-nach-links-Sprachen (z. B. Arabisch) brauchen erst `dir="rtl"` im Theme.
- Wird eine Sprache ausgeschaltet, behalten Seiten ihre Texte darin (bleiben bearbeitbar), sie erscheinen nur
  nicht mehr auf der Website; neue Ansichten gehen nur in eingeschalteten Sprachen.
- Aufbau (`content` = `{"blocks": [...]}`) gibt es einmal; Texte in Blöcken pro Ansicht:
  `"text": {"de": "...", "en": "...", "de-x-easy": "..."}`. Block-Feld `show` = `all|normal|easy`.
- Titel/Beschreibung pro Ansicht in `page_translation` (Entwurf + veröffentlicht); Adresse (`slug`)
  pro Sprache — die Leichte Sprache nutzt die Adresse ihrer Sprache.
- Veröffentlichen friert Aufbau + Texte aller Ansichten ein. Live ohne erneutes Veröffentlichen
  wirken nur: Adresse ändern und eine Ansicht entfernen (Generator läuft dann sofort).
- Adressen sind pro Typ und Sprache eindeutig (Prüfung im `PageService`).

### Content-API `/api/admin/pages`

| Methode | Pfad | Zweck |
|---|---|---|
| GET | `?type=PAGE\|POST` | Liste ohne Inhalt |
| GET / PUT / DELETE | `/{id}` | Seite lesen / Entwurf speichern (mit `version`) / löschen |
| POST | `/` | Seite anlegen (`translations` pro Ansicht, Inhalt Standard leer) |
| POST | `/{id}/publish`, `/{id}/unpublish` | veröffentlichen / zurückziehen (Entwurf bleibt) |
| GET | `/{id}/linked-from` | Seiten, die auf diese Seite verlinken (Hinweis vor dem Löschen) |
| GET | `/{id}/preview?view=…` | Entwurf einer Ansicht als HTML für den Editor (echtes Theme + Bearbeiten-Marken) |
| GET | `/{id}/preview/website?view=…` | Entwurf, wie die Website ihn zeigen wird (Vorschau beim eigenen CSS) |
| POST | `/{id}/preview/website?view=…` | dasselbe mit einem Design, das nur ausprobiert wird (Vorschau unter Design) |
| GET | `/{id}/revisions`, `/{id}/revisions/{rid}` | Versionen |
| GET | `/{id}/revisions/{rid}/preview` | eine Version als HTML |
| POST | `/{id}/revisions/{rid}/restore` | Version in den Entwurf zurückholen |

- Jede Änderung schreibt in derselben Transaktion eine Version (`page_revision`) und ein `audit_event`. Speicherungen
  einer Person innerhalb von 10 Minuten landen in derselben Version und stehen nur einmal im Protokoll (Autosave).
- Protokoll im Admin (`/admin/audit`, nur Admins): neueste zuerst, seitenweise über `?before=<id>` (ids sind
  zeitlich geordnet). Einträge älter als 365 Tage löscht `AuditRetention` täglich (DSGVO — das Protokoll nennt Personen).
- Gleichzeitiges Speichern (Seiten, Formulare): `version` passt nicht → `409 {"code": "versionConflict"}`. Der Webhook eines
  Formulars wird für sich gespeichert, in einer eigenen Tabelle (`form_webhook`, V3), und ist deshalb keine Änderung am Formular.
- Fehler als `{"code": "…"}` (stabile Schlüssel, Übersetzung in der admin-gui), z. B. `page.slugTaken`,
  `page.content.invalid`, `page.languageNotEnabled`, `page.easyWithoutLanguage`.
- Inhalt wird streng geprüft: nur `{"blocks": [...]}`, Block nur `type`/`id`/`data`, IDs eindeutig,
  max. 200 Blöcke; `data`/Optionen jedes Blocks gegen das Schema seiner Komponente (`ComponentValidator`, s. u.).
- Nur angemeldet: `@RolesAllowed` ADMIN und EDITOR (Anmeldung s. u.). Bilder und Stil-Dateien der Vorschau liefert
  `/api/admin/preview/assets/…` und `/api/admin/preview/media/{id}/{name}`.

### Generator (`publish`)

- Baut bei jedem Veröffentlichen/Zurückziehen/Löschen (und beim Speichern einer veröffentlichten Seite) die
  **komplette** Website neu — bei kleinen Websites schnell und immer konsistent (Menü, Links, Sitemap).
  Manuell: `POST /api/admin/site/generate`.
- **Auch ohne Änderung neu** (`SiteStartup`): bei **jedem Start** (eine neue Installation hat noch keine Website,
  nach einem Update müssen neue Templates und Skripte auf die veröffentlichten Seiten) und **sobald ein neuer Tag
  beginnt** in der Zeitzone der Website (jede Minute ein Datumsvergleich, `SiteStartup.newDay`). Die Zeitzone gehört
  zum Land (Einstellungen → Land, gespeichert in der Einstellung `country`); eine neue Website bekommt Land und Zone der
  Installation (`install.sh` fragt das Land, `CAYU_COUNTRY` … `CAYU_TIME_ZONE` → Flyway-Platzhalter in `V1__init.sql`), danach ändert
  sie nur noch das Admin.
  `SiteClock` hält sie im Speicher und ist die einzige Stelle für „heute“. Grund für den Neubau: Die Website ist reines HTML und kennt den
  Tag nicht — nur ein Neubau lässt vergangene Termine aus dem Baustein „Termine“ verschwinden. Dauert Millisekunden;
  unveränderte Medien werden nicht neu geschrieben.
- **Atomar**: schreibt nach `<cayu.site.dir>/releases/<id>/`, schaltet dann den Symlink `current` in einem
  Schritt um. Caddy liefert `<cayu.site.dir>/current` aus. Die letzten 3 Stände bleiben liegen.
- **Adressen**: Standardsprache unter `/<slug>/`, andere Sprachen unter `/<sprache>/<slug>/`, Leichte
  Sprache unter `<sprach-präfix>/leichte-sprache/<slug>/` (Segment aus `site_<sprache>.properties`),
  Beiträge unter `…/blog/<slug>/`, Startseite unter `/` bzw. `/<sprache>/`. Als Seiten-Adresse gesperrt
  (`SitePaths.reservedForPages()`): die Bereiche der Website (`blog`, `search`, `form`), was Caddy außerhalb
  bedient (`assets`, `media`, `admin`, `api`, `q`), jedes Sprachkürzel und jeder Pfad der Leichten Sprache.
- **Pro Ansicht** eine eigene statische Seite; eine Ansicht erscheint nur, wenn sie veröffentlicht ist.
  Sprachumschalter (nur Sprachen, in denen die Seite existiert), Knopf „Leichte Sprache“ / „Normale
  Sprache“, `hreflang` + `x-default` zwischen echten Sprachversionen, Menü pro Ansicht.
- **Ausgabe**: `index.html` je Seite, `404.html`, `sitemap.xml`, `robots.txt`, `assets/` (Tokens + lokale
  Schriften aus dem design-system, `site.css`).
- **Rahmen für fremde Seiten** (`assets/frame-<sprache>.json`, `SiteFrame`, Format 1): für Programme, die eigene Seiten
  unter derselben Domain schreiben und wie die Website aussehen sollen. Je Sprache (nicht Leichte Sprache): `format`,
  `lang`, `siteName`, `htmlClasses`, `bodyClasses`, `stylesheets`, `scripts`, `header` (mit „Zum Inhalt springen“
  davor), `footer` als fertiges HTML. Nichts ist als aktuelle Seite markiert; die Links im Sprachmenü sind Platzhalter
  `{{lang-href:<sprache>}}`, die das Programm durch seine eigenen Seiten ersetzt. Ihr `<main>` setzt es dazwischen.
  Ab Werk aus (Einstellungen → „Rahmen für andere Programme“, Einstellung `frame`, `FrameSettings`): CaYu läuft ohne
  solches Programm ganz normal und legt dann keine Rahmen-Dateien ab; umschalten erstellt die Website neu.
- **Rechtliche Texte für das Programm** (`assets/legal-<sprache>.json`, `SiteLegal`, Format 1): nur bei eingeschaltetem
  Rahmen, in derselben Karte je eine Seite für AGB, Widerruf, Datenschutz wählbar. Je Sprache `format`, `lang`, dann
  `terms` und `withdrawal` mit `href`, `title`, `text` und `privacy` nur mit `href`, `title`. `text` ist der Inhalt
  (`<main>`) der eben erzeugten Seite als reiner Text: Absätze durch eine Leerzeile getrennt, Überschriften eigene Zeile,
  Listenpunkte mit „- “, Links mit Adresse in Klammern — z. B. für die Bestell-Mail eines Shops. Keine Seite gewählt
  oder in der Sprache nicht veröffentlicht → der Eintrag fehlt.
- **Zusatzprogramme daneben** (`docker/extensions/`, nicht im Git, `extension/`): CaYu kennt keins. Ihr Installationsskript
  legt `*.caddy` (im Caddyfile per `import extensions/*.caddy`, eigener Pfad, eigene CSP im `handle`) und
  `docker-compose.*.yml` (nimmt `scripts/docker.sh` mit `-f` dazu) ab. Nur bei eingeschaltetem Rahmen: Einträge in der
  Seitenleiste für Admins aus `CAYU_EXTENSIONS` (`Name|/pfad/` oder `Name|/pfad/|symbol`, `;`-getrennt, nur Pfade derselben Website,
  `GET /api/admin/extensions`) und `GET /api/auth/check` für Caddys `forward_auth` (200 mit `X-Cayu-User`, `X-Cayu-Name`
  UTF-8 Prozent-kodiert, `X-Cayu-Roles`; 401 ohne Sitzung; 404 bei ausgeschaltetem Rahmen; von außen per Caddy 404).
- **Bausteine aus Zusatzprogrammen** (`ExtensionBlocks`, `ExtensionContent`, `ExtensionHtml`): nur bei eingeschaltetem Rahmen. Ein
  Programm nennt sich in `CAYU_EXTENSION_BLOCKS` (`Name|http://host:port/pfad/`, Adresse im Docker-Netz), sein Geheimnis liegt in
  `/run/secrets/extension-<name>` und geht als `X-Cayu-Extension-Secret` mit. CaYu fragt `<adresse>blocks` (Beschreibung, eine Minute
  behalten; nur Feldarten ohne CaYu-Ids, also keine Medien, Formulare, Seiten; jedes Feld mit `label` je Sprache, jede Auswahl mit
  Bezeichnungen — sonst wird der Baustein weggelassen) und bietet jeden Baustein als eigenen Typ
  `extension:<name>:<key>` im Editor an (Gruppe „Erweiterungen“, `GET /api/admin/extension-blocks`). Beim Speichern Prüfung gegen die
  Beschreibung, ohne Antwort nur nach Form. Leere Pflichtfelder halten das Veröffentlichen auf wie bei den eigenen Bausteinen — antwortet das Programm nicht, nicht. Vor dem Bauen der Website (und der Vorschau) fragt CaYu je Baustein und Sprache
  `<adresse>render` (`{"block", "language", "values"}`, höchstens 4 gleichzeitig, 5 s, 1 MB) und reinigt das HTML: Überschriften, Text,
  Listen, Links, Bilder nur von derselben Website (Pfad mit `/`), Klassen nur `cayu-…`, nichts Ausführbares. Antwortet das Programm nicht,
  fehlt nur sein Baustein. Website-Vorlagen nehmen solche Bausteine nicht mit; der Export (Sicherung) behält sie.
  Veröffentlicht das Programm eine Änderung, meldet es `POST /api/extensions/<name>/stale` mit seinem Geheimnis (nur im Docker-Netz,
  Caddy antwortet von außen 404): CaYu baut die Website sofort neu, wenn eine veröffentlichte Seite einen seiner Bausteine zeigt —
  niemand muss in CaYu noch einmal klicken. Rahmen aus, unbekannter Name oder falsches Geheimnis → 404.
  Links im Kopf der Website (`ExtensionLinks`): CaYu fragt beim Bauen auch `<adresse>site` (`[{"name": {"de": …}, "href": "/shop/",
  "icon": "shopping-bag"}]`, höchstens 2 je Programm, nur Pfade derselben Website, Symbol aus den Website-Symbolen) und zeigt sie neben
  „Suche“ — z. B. „Shop“. Antwortet das Programm nicht, gibt es keinen Link.
- **Suchmaschinen** (Einstellungen → Website, `site.searchEngines`, fehlt = ja): aus → `robots.txt` mit `Disallow: /` und
  `<meta name="robots" content="noindex">` in jeder Seite, z. B. solange eine Website im Aufbau ist (auch die Demo).
- **Barrierefreiheit im Layout**: `lang`, „Zum Inhalt springen“, Landmarks, `aria-current`, sichtbarer Fokus.
- **Sicherheit**: alles escaped; Blöcke je Typ über `services/themes/basis/blocks/<typ>.html` (der Stil kann eine eigene haben), unbekannte oder
  fehlerhafte Blöcke werden übersprungen (ein kaputter Block legt nie die Website lahm); Menü-Links nur
  `http(s)`, `mailto`, `tel` oder relative Pfade.
- **Texte der Website** (z. B. „Zum Inhalt springen“) pro Sprache in `messages/site_<sprache>.properties`.
- **Einstellungen**: `site` (siehe Ansichten), `homePage = {"pageId"}` in `site_setting`.
- Konfiguration: `cayu.site.dir`, `cayu.site.base-url` (für canonical und Sitemap).
- Layout und Blöcke `heading`/`text` sind **vorläufig** — Theme „Klar“ und Komponenten folgen.

### Komponenten-Format (`component`)

Ein Block auf einer Seite:

```json
{ "type": "heading", "id": "b7", "show": "all", "data": { "text": { "de": "…", "en": "…" }, "level": 2 },
  "options": { "background": "accent" } }
```

Jede Komponente hat ein **Schema** `components/<typ>.json` (Liste in `components/index.json`) und ein
Qute-Template `services/themes/basis/blocks/<typ>.html` (der Stil kann eine eigene haben). Das Schema beschreibt `fields` (Inhalt → `data`) und
`options` (Design-Varianten → `options`):

| Feld-Eigenschaft | Bedeutung |
|---|---|
| `kind` | `text`, `multiline`, `richtext`, `number`, `boolean`, `choice`, `url`, `email`, `phone`, `time`, `date`, `media`, `list` |
| `translatable` | Wert pro Ansicht: `{"de": …, "en": …, "de-x-easy": …}` |
| `required` | muss gefüllt sein, bevor eine Ansicht veröffentlicht werden kann |
| `maxLength`, `min`, `max`, `choices`, `fields` (bei `list`), `default` | Grenzen, Auswahl, Unterfelder, Standardwert |

- **Speichern**: strenge Prüfung gegen das Schema — unbekannte Felder/Typen, falsche Werte, Sprachen,
  die nicht eingeschaltet sind → `400 {"code": "block.…", "details": {"blockId", "field"}}`.
  `richtext` wird über eine Allowlist bereinigt (OWASP: `p br strong em b i ul ol li a[href]`, Links nur
  http(s)/mailto/tel, `rel="noopener"`). Leere Werte werden entfernt. Pflichtfelder blockieren das
  Speichern **nicht** — ein Entwurf darf unfertig sein.
- **Fehlende Texte**: `PageDto.views.<ansicht>.missing` listet pro Ansicht `{blockId, field}` (z. B.
  `cards[1].title`). Die Leichte Sprache darf den Text ihrer Sprache nutzen.
- **Veröffentlichen**: nur vollständige Ansichten gehen online, unvollständige werden offline genommen;
  ist keine vollständig → `400 page.incomplete`.
- **Theme-Wechsel**: ein Block unbekannten Typs wird nur akzeptiert, wenn er unverändert gespeichert war;
  der Generator überspringt ihn.
- **Rendern**: Felder/Optionen bekommen ihre `default`-Werte, `richtext` wird noch einmal bereinigt und per
  `.raw` ausgegeben — alles andere wird escaped. Übersetzbare Werte im Template: `{data.text.or('').tr(view)}`.
- `GET /api/admin/components` liefert alle Schemas für den Editor.
- `GET /api/admin/editor/{id}` liefert alles, was der Editor zu einer Seite braucht, in einer Antwort (#47): Seite,
  Website, Seiten, Bausteine, Symbole, Formulare, Medien, Adressen, Termine, Freigabe, KI — die Fußzeile nur für
  Admins. Jeder Teil wie sein eigener Endpunkt (gleiche Rechte, Bereiche über `@InArea`), immer frisch gelesen, kein
  Cache. Grund: auf einem entfernten Server kostet jede Anfrage den Weg hin und zurück (vorher 26 je Seitenwechsel,
  jetzt 7).
- Welle 1 vorhanden: `heading`, `text`, `image`, `text-image`, `cards`, `button`, `hero`, `opening-hours`,
  `contact-box`, `call-to-action`, `form`.
- **Adressen der Website** (`address`, Einstellung `addresses = {"list": [{id, name, street, postalCode, city, phone,
  email}]}`): einmal getippt, von jeder Kontakt-Box gezeigt — einmal geändert, überall geändert, sofort online
  (`/api/admin/addresses`, auch für Redakteure). Die erste ist die Hauptadresse: die Fußzeile zeigt sie und jede
  Kontakt-Box, die keine nennt (Feldart `address`, eine gelöschte zählt wie keine). Die Kontakt-Box wählt im
  Seitenbereich die Adresse oder legt eine neue an, darunter alle Felder der Adresse; unter „Design“ die
  Darstellung (`standard`, `plain` wie Textzeilen fürs Impressum, `buttons` zum Anrufen/Schreiben), was sie
  ausblendet (`hideName` …) und den Hintergrund. Gelöscht wird eine Adresse nur, wenn keine Seite sie zeigt
  (Entwurf oder online). Inhalte der Version 1 hatten die Adresse in jeder Box: `ContentSteps` (1 → 2,
  `MoveToAddress`) legt sie als Adressen an — gleiche nur einmal, was online war zuerst (das zeigte die Fußzeile).
- **QR-Code der Kontakt-Box** (#48, Option `showQr` unter „Design“, aus = wie vorher): die gezeigte Adresse als QR-Code
  (SVG, dunkel auf eigenem Weiß mit Ruhezone; ein Knopf öffnet ihn groß in einem Fenster ohne Script) und daneben immer der Knopf „Als Datei“ (ein kleines Formular, damit beide gleiche Knöpfe sind; darüber „Kontakt in Ihr Adressbuch übernehmen:“) — wer die Website
  am Handy liest, kann den eigenen Bildschirm nicht scannen. Beim Veröffentlichen schreibt `ContactCards` je gezeigter
  Karte `/vcard/<Name>.vcf` (vCard 3.0 nach RFC 2426 — Android liest kein 4.0) und `/vcard/<Name>.svg`; der Name sind
  16 Hex-Ziffern des SHA-256 der Karte, so bekommen zwei Seiten mit derselben Adresse, aber anderen Zeiten zwei Karten;
  ohne eine solche Box gibt es keine. Inhalt: Name (sonst Name der Website), Anschrift, Telefon international,
  E-Mail, Adresse der Website und als `NOTE` die Öffnungszeiten (RFC 2426 kennt kein Feld dafür): vom ersten Baustein
  `opening-hours` derselben Seite, ohne einen die der Fußzeile (nur wenn sie `footer-hours` zeigt), sonst keine — in der
  Sprache der Seite, Tagesnamen und Uhrzeit wie der Baustein („Öffnungszeiten: Montag 08:00–12:00, 15:00–18:00;
  Dienstag …“), ohne dessen Hinweis. Die `.vcf` hat sie immer; der QR-Code nur, solange die Karte höchstens 412 Byte
  hat (QR-Version 15, Fehlerkorrektur M — im Fenster noch gut lesbar), sonst die kurze Fassung, wenn sie passt
  (Kurznamen `monShort` … der Seitensprache, Tage mit gleichen Zeiten zusammen in Wochenfolge: „Öffnungszeiten: Mo,
  Di, Do 08:00–12:00, 15:00–18:00; Mi, Fr 08:00–12:00“), sonst ohne `NOTE`. Jede Veröffentlichung (auch
  der Fußzeile) schreibt die ganze Website neu: geänderte Zeiten ändern die Karte, alte Karten verschwinden.
  Fehlende Zeilen fallen weg, Texte nach RFC maskiert (`VCard`). Caddy liefert `.vcf`
  als `text/vcard`. `vcard` ist als Abschnitt reserviert (keine Seite darf so heißen). Im Editor stehen beide als
  `data:`-Adressen in der Seite. Eine neue Option mit Standard „aus“ braucht keinen Schritt in `ContentSteps` und
  keine neue Format-Version: alte Inhalte und Vorlagen haben sie nicht und bleiben, wie sie sind.
- Welle 2 vorhanden: `team`, `faq` (`<details>`, im Editor immer offen, Klicks auf `<summary>` fängt der Editor ab),
  `quote` (Sterne 1–5 mit Text für Screenreader, Anführungszeichen per `open-quote` in der Seitensprache),
  `gallery` (jedes Bild verlinkt seine große Version — kein Skript; ohne Alt-Text bekommt der Link einen festen
  Namen), `divider` (Linie oder nur Abstand), `latest-posts` (3/6/9 neueste Beiträge der Ansicht + Link „Alle
  Beiträge“; öffentlich unsichtbar, solange es keine gibt), `video`, `map` (siehe unten). Damit ist Welle 2 komplett.
- **Landkarte** (`map`): Im Editor erzeugt „Landkarte aus Adresse erstellen“ (`POST /api/admin/maps`) einmal ein Bild — der
  einzige Kontakt zu einem fremden Server (`OsmClient`), nur auf Knopfdruck: Adresssuche über Nominatim (höchstens
  1/s), dann 12–20 Kacheln von `tile.openstreetmap.org` (Zoom 16) nacheinander, zusammengesetzt zu 960 × 540 px mit
  Markierung (`MapImage`), gespeichert als normales Medium (Versionen, Alt-Text „Landkarte: Lage von …“). Eigener
  User-Agent mit der Website-Adresse. Website: Bild, Adresse, Link „Route planen“ (OSM-Routenplaner mit den
  Koordinaten), Pflicht-Quellenangabe „© OpenStreetMap-Mitwirkende“ — Besucher laden nichts von OSM. Koordinaten
  liegen im Block (`lat`/`lon`, Felder mit `internal`: im Seitenpanel nicht sichtbar). Fehler: `400 map.notFound`,
  `503 map.unavailable`. In Tests ersetzt `FakeOsmClient` (`@Mock`) den Client — kein Test geht ins Internet.
- **Beiträge** (`type = POST`) liegen unter `…/blog/<slug>/`. `page.post_date` ist das angezeigte Datum: beim ersten
  Veröffentlichen gesetzt, beim erneuten Veröffentlichen unverändert, im Editor änderbar (`postDate` im PUT, leer =
  bleibt). Der Generator schreibt pro Ansicht mit Beiträgen eine Übersicht `…/blog/` (mit dem Template von
  `latest-posts`, `index = true`) und nimmt sie in die Sitemap auf. Datum in der Seitensprache
  (`FormatStyle.LONG`: „24. Oktober 2026“, „October 24, 2026“). Templates bekommen dafür `posts` und `blogHref`.
- **Achtung Qute**: Feld-/Optionsnamen, die Methoden von `Map` sind (`size`, `empty`, `keys` …), liefern im Template
  die Methode statt des Werts — solche Namen nicht verwenden.
- **Bilder**: Feld `media` = Id eines Mediums. Der Generator ersetzt sie durch `{src, alt, width, height}`,
  kopiert die Datei aus `cayu.media.dir/<id>` nach `/media/<id>/<dateiname>`; Alt-Text: eigenes Feld `alt`
  des Blocks, sonst Alt-Text des Mediums (pro Ansicht). Unbekannte Medien werden weggelassen.
- **Eine h1 pro Seite**: steht ein Hero oben, ist seine Überschrift die h1 und der Seitentitel entfällt;
  sonst ist der Seitentitel die h1. Templates bekommen dafür `first`.

### Seitenvorlagen (`template`)

- **Mitgeliefert**: `page-templates/index.json` + `<id>.json` (`contact`, `services`, `team`, `about`, `faq`), je
  `{"blocks": [...]}` mit Beispieltexten auf Deutsch und Englisch. Namen/Beschreibungen in den Sprachdateien des Admins
  (`pages.templates.<id>`). Unbekannte Komponente → Start bricht ab.
- **Eigene**: Tabelle `page_template` (Name, `content`) — „Als Vorlage speichern“ im Editor kopiert den aktuellen
  Entwurf der Seite (`POST /api/admin/page-templates {name, pageId}`), löschen nur eigene (`DELETE …/{id}`).
- `GET /api/admin/page-templates`: mitgelieferte zuerst, dann eigene nach Name; mit `blockTypes` für die Beschreibung.
- **Neue Seite**: `POST /api/admin/pages` mit `template` (Wort oder UUID) statt `content` → Kopie der Blöcke;
  übersetzbare Texte nur in den Sprachansichten der Website (deutsche Website → keine englischen Beispieltexte), dann
  die übliche Prüfung. Unbekannt → `400 page.templateNotFound`. Pflichtfelder ohne sinnvolles Beispiel (Namen,
  Adresse) bleiben leer — der Editor markiert sie als fehlend.

### Website-Vorlagen (`sitetemplate`)

Eine ganze Website zum Anfangen — nur auf einer leeren Website (keine Seite) übernehmbar, vorher als ganze Website
anzusehen. Verwaltung unter `/admin/site-templates` (nur Admins), Auswahl auch über der leeren Seitenliste.

- **Mitgeliefert**: `site-templates/index.json` + `<key>/site.json` (Seiten, Menüs, Formulare, Design, Fotos daneben,
  Quellen in `LIZENZEN.md`), von Hand gepflegt (die JSON ist die Quelle). Namen/Beschreibungen in den Sprachdateien des
  Admins (`siteTemplates.items.<key>`).
- **Format-Version**: jede Vorlage trägt `"format": "cayu-site-template", "version": n` (`TemplateFormat`), eigene
  zusätzlich `cayuVersion` (die Version aus Gradle, nur zur Info). Beim Lesen werden ältere Vorlagen Schritt für
  Schritt auf den Stand von jetzt migriert, ohne Angabe = Version 1; eine Vorlage einer neueren CaYu-Version wird
  abgelehnt. Format geändert → `VERSION` erhöhen, Migrationsschritt in `STEPS` dazu.
- **Seit Version 8**: weitere Sprachen (`"languages": ["en"]`, Texte `{"de": …, "en": …}`, Seiten mit `"views"`, Menü-
  Beschriftung und Alt-Text als Text oder je Sprache) — angewendet, wenn die Website dieselbe Hauptsprache hat, sonst nur
  die Haupttexte; Videos und Untertitel (`.webm`, `.mp4`, `.vtt`, nur eingebaute Vorlagen), Beiträge mit
  `"postDate": "$date:-12"`, Links auf Seiten der Vorlage `"$page:kontakt"` (nur auf Seiten davor in `pages`),
  `"hidden": true` (nicht in der Sammlung). Die versteckte Vorlage **demo** ist die Demo von `scripts/docker.sh demo`.
- **Seit Version 9**: Kalender (`"calendar"`: `categories` mit `key` + `name`, `events` mit `date`, `until`, `from`, `to`,
  `title`, `place`, `note`, `repeat` `{every, until}`, `categories` als Schlüssel), Tage ab heute (`"$date:+21"`); ein
  Baustein „Termine“ nennt Kategorien als `"$category:c1"` (`TemplateCalendar`). Eigene Vorlagen nehmen die kommenden
  Termine in der Hauptsprache mit (Vergangenes und mehr als 999 Tage entfernt nicht). Übernommen kommen sie als
  Entwürfe und **nur in einen leeren Kalender** (in einer neuen Fassung bleiben die echten Termine unter sich, der
  Baustein zeigt dann alle); „Website online stellen“ (`SiteLaunch`) stellt die Entwürfe des Kalenders mit online.
  Die Vorschau zeigt die Termine der Vorlage.
- **Format**: Texte in `language` (Standard `de`) als `{"de": …}`; die sechs Grunddaten als `[[Name]]`,
  `[[Straße und Hausnummer]]`, `[[PLZ]]`, `[[Ort]]`, `[[Telefon]]`, `[[E-Mail]]` — beim Übernehmen abgefragt und
  eingesetzt; `example` = Beispielwerte für die Vorschau. Fotos/Formulare als `$media:<key>`/`$form:<key>`, Links auf
  Seiten als Adresse, Seiten mit `"legal": true` (Impressum, Datenschutz) halten die Website offline, bis sie
  ausgefüllt sind und jemand mit Häkchen die eigene Verantwortung bestätigt hat (`SiteLaunch`, Protokoll-Eintrag).
- **Eigene** (`POST /api/admin/site-templates {name, description}`, `DELETE …/{key}`): die Website, wie sie im Editor
  steht (Entwürfe), im selben Format unter `<media>/site-templates/<uuid>/` — damit in jeder Sicherung. Nur die
  Hauptsprache, ohne Leichte-Sprache-Blöcke, Logo, weitere Formular-Ziele und von Hand gewählte Beiträge. Name,
  Adresse, Telefon, E-Mail (Website-Name + Hauptadresse) werden wieder zu `[[…]]` (nur als ganzes Wort — die PLZ
  nicht mitten in einer Telefonnummer), ihr bisheriger Wert wird `example`. Weitere Adressen, die Seiten zeigen,
  kommen als `addresses` mit (Schlüssel `a1` …, die Box nennt `$address:a1`); beim Übernehmen entsteht die
  Hauptadresse aus dem Getippten, dann diese. Als ZIP weitergegeben werden sie zum neutralen Beispiel. Impressum/Datenschutz an der Adresse erkannt (`impressum`, `datenschutz`, `imprint`, `privacy` …).
- **Zugehörige Vorlage** (Einstellung `siteTemplate = {"key"}`): als sie gespeichert oder aus ihr entstanden (eigene
  Vorlage). Dann bietet „Speichern“ an, sie zu aktualisieren (`PUT …/{key}`: neue Fassung daneben geschrieben, dann
  getauscht) oder eine neue anzulegen. `GET /api/admin/site-templates` liefert sie als `current`.
- **Bearbeiten** (`POST …/{key}/edit {backupName}`, `TemplateEditing`): die Website wird zur Vorlage — mit deren
  Beispielangaben, so wie gespeichert. Vorher wird sie behalten: ihre eigene Vorlage aktualisiert, sonst als neue
  Vorlage `backupName`. Seiten und Formulare werden gelöscht, Fotos bleiben in den Medien.
- **ZIP** (`GET …/{key}/download`, `POST …/import` multipart, `TemplateArchive`): `site.json` + Fotos (+ `LIZENZEN.md`
  bei mitgelieferten). Eine eigene Vorlage bekommt beim Herunterladen ein neutrales `example` (Musterwerte aus
  `site_<sprache>.properties`) — die Angaben der Website, aus der sie entstand, gehen nicht mit. Hochladen = fremdes
  Material, geprüft wie Eingabe und Upload: nur `site.json`, Bilder und Notizen (`.md`/`.txt`) ohne Ordner, höchstens
  100 Dateien, `site.json` bis 5 MB, Fotos bis 50 MB (gelesen wird höchstens 1 Byte mehr als erlaubt), zusammen bis
  200 MB; jedes Foto neu erzeugt wie beim Upload (`MediaProcessor`); Format-Version (neuere → `siteTemplate.newerFormat`);
  Blöcke mit `ComponentValidator`, Formulare mit `FormDefinition.validate`, Menü-Adressen mit `Urls.isSafe`, Design mit
  `checkedDesign`, Adressen/Schlüssel/Namen nach Muster. Kommt als neue eigene Vorlage in die Sammlung. Caddy lässt
  für `/api/admin/site-templates/import` 101 MB durch.
- **WordPress-Import** hat seinen Knopf ebenfalls auf der Seite „Website-Vorlagen“ (Bereich „Hochladen“) — er
  übernimmt aber direkt in die Website, nicht in die Sammlung.
- **Vorschau** (`GET …/{key}/preview/pages`, `…/preview?path=/team/`, `…/preview/assets/…`, `…/preview/media/<key>/…`):
  `SiteTemplatePreview` baut aus der Vorlage ein `SiteModel` im Speicher (nichts wird angelegt), `SiteRenderer`
  zeichnet es ohne Bearbeiten-Markierungen. Der Admin zeigt es als `srcdoc`-Rahmen; Links auf Seiten der Vorlage
  öffnen diese im Rahmen, alle anderen Links und Formulare bleiben stehen. Breite: Computer oder Handy (390 px).

### Kopf und Fußzeile (Design)

- **Mitlaufender Kopf** (`design.stickyHeader`): Klasse `cayu-header-sticky` am `<body>`; der Kopf bleibt nur ab 64rem
  Breite und 40rem Höhe oben (auf dem Handy würde er zu viel verdecken), nie bei der seitlichen Navigation.
  `scroll-padding-top`, damit Sprungziele und Fokus nicht unter ihm liegen (WCAG 2.4.11).
- **Farbe des Menüs** (`design.headerTone`: `theme`, `white`, `tinted`, `primary`, `dark`): der Kopf unabhängig vom Hintergrund der
  Seite. Klasse `cayu-header-tone-…` am `<body>`, keine bei `theme` (Standard, auch wenn der Wert fehlt — nach einem Update sieht alles
  gleich aus). `basis/theme.css` setzt daraus Fläche, Schrift, Linien und Fokusring für alle Stile; geöffnete Menüs bleiben hell. Bei
  Farbwirkung `brand` + `primary` kommt `cayu-header-tone-brand` dazu: der Kopf in der gewählten Farbe selbst statt in der dunkleren
  Hauptfarbe der Palette. Kontrast jeder Farbe in jedem Stil: `e2e/tests/theme-contrast.spec.js`.
  **Über dem Startbild durchsichtig** (`design.headerOnPhoto`, Klasse `cayu-header-on-photo`): durchsichtig auf dem Foto, mit dem die Seite beginnt. Die Klasse setzt `SiteRenderer.headerLiesOnPhoto`
  je Seite: erster Baustein ist ein Hero mit Hintergrundbild über die ganze Breite (nicht `tile`), Menü nicht seitlich, keine Reiter eines
  Bereichs dazwischen — alle anderen Seiten in der gewählten Farbe. Der Kopf behält seinen Platz und seine dunkle Fläche, Foto und Schleier reichen per CSS
  nach oben darüber (`--cayu-hero-above`): so verdeckt er nie den Text des Heros, und die helle Schrift steht auch ohne geladenes Foto auf
  Dunkel. Er läuft nicht mit (`cayu-header-sticky` fehlt dort). Ein zweites, helles Logo gibt es mit Absicht nicht, der Hinweis steht im Design.
- **Knopf im Menü** (`menu_item.button`, im Menü „Als Knopf zeigen“): ein Hauptpunkt des Hauptmenüs als gefüllter
  M3-Knopf in der Hauptfarbe (`cayu-nav__link--button`), in jedem Stil und im Handy-Menü; auf seiner eigenen
  Seite ein Menüpunkt wie die anderen, markiert wie im Stil üblich. Fußzeile und Unterpunkte: `menu.buttonOnlyMain`. Kommt mit in Website-Vorlagen.
- **Fußzeile** (#45): Bausteine wie eine Seite, im Editor unter jeder Seite bearbeitet (nur Admins, `/api/admin/footer`).
  Gespeichert in `site_setting` als `footer` (Entwurf) und `footerPublished` (online), JSON
  `{blocks:[{id,type,data,options}], legal:{imprint,privacy,statement}, columns?, social?}`. Komponenten mit
  `"place":"footer"` (`components/footer/*.json`: `footer-text`, `-contact`, `-hours`, `-links`, `-social`, `-image`,
  `-button`, alle mit Option `span` = Spalte/ganze Zeile), Vorlagen in `themes/basis/footer/`; `FooterRenderer` baut das
  HTML, der Loader liest `footerPublished`. Veröffentlichen prüft, dass Impressum und Datenschutz online sind, und
  übernimmt `social` aus dem Entwurf in die Einstellung `social`. Eine nie gespeicherte Fußzeile entsteht beim Lesen aus
  dem Alten (`FooterBlocks.fromBefore`: frühere Design-Wahl, Fußzeilen-Menü, `footerText`, Social Media) — die Website
  sieht nach dem Update gleich aus. Die Design-Wahl `design.footer` und das Fußzeilen-Menü sind weg. Für Tests:
  `GET/PUT /api/admin/footer/stored` liest und setzt Entwurf, Online-Stand und die Profile unverändert zurück. Die
  Social-Media-Profile ändert nur die Fußzeile (kein eigener Endpunkt); ein WordPress-Import bringt sie nur, wenn weder
  online noch im Entwurf welche stehen, und der Entwurf übernimmt sie.

### Medien (`media`)

- `POST /api/admin/media` (multipart `file`). Typ nur aus den ersten Bytes: JPEG, PNG, WebP, PDF (bis 50 MB),
  Video MP4/MOV und WebM (bis 100 MB), Untertitel WebVTT (bis 512 KB) — SVG und alles andere wird abgelehnt, egal wie
  die Datei heißt. HEIC/AVIF-Fotos stecken im selben Container wie MP4 und werden über die Marke (`ftyp`) erkannt
  und abgelehnt.
- Bilder werden dekodiert und neu kodiert (entfernt Metadaten wie GPS und alles Versteckte), nach EXIF-Orientierung
  aufgerichtet, ohne Transparenz als JPEG (Qualität 0,85), mit Transparenz als PNG. Mehr als 250 Megapixel → vor dem
  Dekodieren abgelehnt; große Fotos werden gleich gröber gelesen (jedes n-te Pixel, höchstens 5120 px), damit
  der Speicher klein bleibt. Gespeichert wird höchstens 2560 px an der längsten Seite (größere Fotos werden beim
  Hochladen verkleinert, `MAX_SIDE`), dazu Versionen 480/960/1600 px (nur kleiner als das Original). PDFs werden nie geöffnet.
- **Videos** werden nie in den Speicher geladen (Datei → Ablage). MP4/MOV: `udta`/`meta`-Boxen (Aufnahmeort, Gerät)
  werden zu gleich großen `free`-Boxen mit Nullen (`Mp4Metadata`) — nichts verschiebt sich, das Video spielt wie
  vorher; kaputte Box-Struktur → abgelehnt. MOV wird als `video/mp4` ausgeliefert. WebM bleibt unverändert. Kein
  Umkodieren (kein ffmpeg im Kern); welche Codecs der Browser abspielt, liegt beim Hochladenden.
- **Untertitel** (`.vtt`): streng UTF-8, ohne BOM, ohne Steuerzeichen.
- Medienfelder der Komponenten haben `accept` (`image` Standard, `video`, `captions`, `map` = Bild, aber erzeugt statt
  ausgewählt); der Renderer lässt Medien
  der falschen Art weg, die Auswahl im Editor zeigt nur passende. Übersetzbare Medienfelder (Untertitel pro Sprache)
  sind `{"de": id, "en": id}`; Leichte Sprache nimmt die ihrer Sprache.
- Admin liefert Dateien gestreamt (`/api/admin/media/<id>/file`, Vorschau) — nichts wird ganz geladen.
- Lesen über TwelveMonkeys (WebP, robustes JPEG). **WebP schreiben** mit der libwebp des Systems, direkt über die
  Foreign Function API von Java (`WebpEncoder`, keine Java-Bibliothek, kein externes Programm; im Docker-Image das
  Paket `libwebp7`). Fotos verlustbehaftet (Qualität 80), Bilder mit Transparenz verlustfrei. WebP gibt es für jede
  Größe bis 1600 px (`<id>.webp`, `<id>-960.webp`) — für alle oder für keine; `variants.webp = true`. Ohne libwebp
  (z. B. Mac ohne Homebrew-Paket) läuft alles weiter, nur ohne WebP. Native Zugriffe sind per
  `Enable-Native-Access: ALL-UNNAMED` im Manifest erlaubt (Tests/Dev: `--enable-native-access`).
- Ablage: `<cayu.media.dir>/<id>` und `<id>-<breite>`; `variants = {"sizes": [{"width", "height"}]}`.
- Website: `/media/<id>/<name>.jpg` + `<name>-960.jpg`; `src` = größte Version bis 1600 px, `srcset` mit allen,
  `sizes` passend zur Komponente. Mit WebP: `<picture>` mit `<source type="image/webp">` davor — alte Geräte
  (z. B. iPads mit iOS 13) nehmen weiter JPEG/PNG; `picture { display: contents }` lässt das Layout unverändert.
  Die Editor-Vorschau zeigt nur JPEG/PNG. Alt-Text: eigenes `alt`-Feld des Blocks, sonst der des Mediums (pro Sprache).
  **Pflicht** (WCAG 1.1.1): Ein Bild in einer Komponente mit `alt`-Feld ohne beides zählt als fehlender Text der
  Sprache (geht nicht online) — außer es ist als `decorative` markiert (pro Verwendung; dann `alt=""`). Dafür lädt
  `PageService` die Alt-Texte aller Medien und gibt sie an die Prüfung.
- Löschen nur, wenn keine Seite (Entwurf oder veröffentlicht) das Medium nutzt (`409 media.inUse`).
- **Releases**: Medien werden nicht jedes Mal kopiert — eine unveränderte Datei (gleicher Pfad, gleiche Größe; Dateien
  ändern sich unter ihrer Id nie) wird per Hardlink aus dem vorigen Release übernommen, neue werden gestreamt kopiert.
  Ein Video belegt so nicht viermal Platz (Ablage + 3 Releases).
- **Größengrenzen**: Quarkus bis 101 MB; Caddy erlaubt das nur für `POST /api/admin/media`, alle anderen
  `/api/admin/*` bis 4 MB, Formulare bis 256 KB.
- Admin: Medien-Seite (Upload per Knopf oder Drag & Drop, „Alt-Text fehlt“, Details mit Alt-Text pro Sprache),
  Bildauswahl im Editor (Klick aufs Bild/den Platzhalter oder in der Seitenleiste, Upload direkt im Dialog).

### Design (`setting` + Generator)

- Einstellung `design = {"color", "scheme", "corners", "font", "nav", "logoId", "showName", "theme"}`; jeder fehlende
  oder kaputte Wert fällt einzeln auf den Standard zurück (blau, ruhig, rund, Roboto, oben, ohne Logo, Klar).
- **Farbpaletten** nach Material 3: `services/design-system/scripts/generate-site-colors.mjs` erzeugt aus 16
  Grundfarben je zwei komplette M3-Farbschemata — „Ruhig“ = M3 Tonal Spot (`colors/<key>.css`, der M3-Standard:
  gedämpfte Hauptfarbe, Pastell-Container) und „Lebendig“ = M3 Vibrant (`colors/<key>-vivid.css`, kräftiger, gleicher
  Farbton; „Expressive“ wäre unbrauchbar, es dreht den Farbton — aus Blau würde Grün) — und **prüft alle Farbpaare,
  die die Themes verwenden, auf WCAG AA** — fällt eine durch, bricht das Skript ab. Bibliothek:
  `@material/material-color-utilities` 0.4.0 (gebündelt in `design-system/js/libs`).
  Grundfarben = die der offiziellen M3-Demo von Google (`flutter/samples` material_3_demo: M3 Baseline `#6750A4`,
  Indigo, Blue, Teal, Green, Yellow, Orange, Deep Orange, Pink — Material-Palette, Ton 500) plus Rot, Lila, Cyan,
  Amber, Lime, Braun, Blaugrau aus derselben Palette. Der M3 Theme Builder selbst hat keine feste Liste.
- **Eigene Farbe** (letztes Farbfeld „Eigene“, der Kreis ist der Farbwähler des Browsers): Der Admin rechnet beide
  M3-Paletten sofort aus (`design-system/js/sitePalette.js` — dieselbe Logik wie das Paletten-Skript) und schickt sie
  mit (`design.color = "custom"`, `customColor`, `customPalettes`). Der Server (`CustomPalette`) prüft sie wie beim
  Bauen: jede Rolle eine Farbe `#rrggbb`, jedes Farbpaar der Themes WCAG AA (Rollen und Paare aus
  `css/colors/check.json`, vom Skript geschrieben) — sonst `design.lowContrast`/`design.invalidColor`. Die eigene
  Farbe bleibt gespeichert, wenn eine feste gewählt wird. Die Website bekommt fertiges
  CSS, kein JavaScript. Für die Farbfelder im Admin entsteht `color-swatches.css` (Klassen statt Inline-Styles).
- Generator schreibt `assets/design.css` = Palette + Ecken (rund/leicht/eckig) + Schrift (Roboto/System);
  `<body class="cayu-nav-<variante>">` steuert die Navigation (oben, oben zentriert, seitlich links ab 64rem,
  immer Menü-Knopf). Auf dem Handy immer Menü-Knopf ohne JS.
- Logo aus der Medienverwaltung (480-px-Version), mit oder ohne Namen; ohne Namen ist der Name der Alt-Text.
- Admin `/admin/design`: Farben als echte Radio-Buttons, Skizzen der Varianten, Vorschau der Startseite.

### Anmeldung (`auth`)

- **Nur Passkeys** (Quarkus WebAuthn, discoverable credentials, User Verification Pflicht). WebAuthn-Benutzername =
  Benutzer-Id (keine persönlichen Daten auf Geräten). Session-Cookie (8 h ohne Benutzung, höchstens 12 h nach der Anmeldung,
  SameSite Strict), verschlüsselt mit `CAYU_SESSION_KEY`. Der Name der Sitzung ist `<user-id>.<generation>.<anmeldezeit>`; „Abmelden“
  macht die Sitzung auch auf dem Server ungültig (`SessionService`, im Speicher bis zum Ende ihrer 12 h).
- **Registrieren nur mit Einladung**: der Registrierungs-Endpunkt der Erweiterung ist aus; `POST /api/auth/register?token=`
  prüft die Einladung (einmalig, 7 Tage, nur der SHA-256-Hash liegt in der DB) und meldet danach an.
  Einladungslink `/admin/invite#<token>` — der Token steht im Fragment, erreicht also keine Server-Logs.
- **Einrichtung**: Solange keine Admin-Person mit Passkey existiert, schreibt core beim Start einen
  Einrichtungs-Code ins Log (`scripts/docker.sh setup-code`); damit wird eine Admin-Person angelegt. Ein abgebrochener
  Versuch oder früh eingeladene Redakteure sperren nichts aus.
- **Rollen** kommen bei jeder Anfrage aus der DB (`RoleAugmentor`) — entfernte Personen oder geänderte Rollen wirken
  sofort. ADMIN: alles; EDITOR: Seiten, Medien (Einstellungen nur lesen). Immer mindestens eine Admin-Person, niemand
  entfernt sich selbst. Login-Endpunkt der Erweiterung: `/q/webauthn/login`.
- **Admin-Token** (`CAYU_ADMIN_TOKEN`, ≥ 32 Zeichen, Vergleich in konstanter Zeit) für Skripte/E2E — wirkt als ADMIN,
  in Produktion standardmäßig aus. Lokal erzeugt `scripts/docker.sh` Token und Session-Schlüssel in
  `docker/secrets/core.properties`; an/aus mit `scripts/docker.sh admin-token on|off`.
- Versionen und Protokoll tragen jetzt die Person ein (`CurrentUser`).
- Es bleibt immer eine **andere Admin-Person mit Passkey** übrig (Admins mit nur offener Einladung zählen nicht).
- **Notfallzugang** nur vom Server aus: `scripts/docker.sh recovery "Name"` startet core einmalig im Kommando-Modus
  (`CayuMain`, Webserver aus) und gibt einen Einladungslink aus — für die Admin-Person dieses Namens (neues Gerät)
  oder eine neue Admin-Person.
- Ohne Anmeldung: Admin-APIs 401, die Oberfläche zeigt Login bzw. Einrichtung.

### Formulare (`form`)

- Formular = Name (Betreff, eine Zeile), Empfänger (nur vom Admin, nie aus der Anfrage; freiwillig beim Speichern,
  nötig erst beim Veröffentlichen einer Seite mit dem Formular: Adresse oder Endpunkt, V3), Definition
  `{"steps": [{"id", "title", "fields": [...]}], "consentPageId", "submitLabel", "successMessage"}` (bis 10 Schritte,
  30 Felder; die ältere Form `{"fields": [...]}` gilt als ein Schritt); Feldarten text, email, phone, textarea,
  select, checkbox, date, number, `note` (Hinweistext, keine Eingabe) und `consent` (Einwilligung zum Datenschutz:
  Id immer `consent`, höchstens einmal, immer Pflicht, ohne Bedingung; im Baukasten eigene Gruppe „Datenschutz“;
  fehlt sie, fragt das Veröffentlichen nach; V4 hat sie bestehenden Formularen ans Ende gesetzt); Beschriftungen pro Sprache; `autocomplete`
  aus fester Liste (WCAG 1.3.5).
- **Bedingungen**: `condition = {"field", "type": equals|in|filled|empty, "value"/"values"}` nur auf ein früheres
  Feld (equals/in nur bei Auswahl). Ein Feld ist sichtbar ohne Bedingung oder wenn sein Bezugsfeld sichtbar ist und
  die Antwort passt (ausgeblendet = unbeantwortet). Beim Absenden werden nur sichtbare Felder geprüft und gemailt —
  egal, was der Browser schickt.
- Website: Schritte als Gruppen mit Überschrift (h3), Bedingungen als `data-show-*`; Pflicht bei bedingten Feldern als
  `data-required`. `assets/forms.js` nur auf Seiten mit Schritten/Bedingungen: zeigt Schritte nacheinander (Weiter/
  Zurück, prüft den Schritt mit der Browser-Validierung, Fortschritt per `aria-live`), blendet Felder ein/aus und setzt
  `required`/`disabled`. Ohne JavaScript: alles untereinander, der Server prüft, was gilt.
- **Formular-Builder** im Admin (`/admin/forms/:id`), übernommen aus Praxisflow: Feld-Palette links, das Formular wie
  auf der Website in der Mitte (Schritte als Reiter, Fortschritt), Einstellungen des Gewählten rechts (Formular,
  Schritt oder Feld); Seitenspalten mit der Maus/Tastatur verstellbar (`ColumnWidths`, localStorage). Felder und
  Schritte per Ziehen sortierbar, für die Tastatur über Knöpfe (WCAG 2.5.7); Felder der Vorschau sind Knöpfe; Texte je
  Sprache (Reiter im Kopf). Weggelassen gegenüber Praxisflow: Unterschrift, Altershinweise, PDF-Hinweise, Quill.
  Hinweistexte sind formatierter Text (kleiner Text-Editor, s. u.; Server bereinigt mit `RichTextSanitizer`, bis 3000
  Zeichen), alle anderen Beschriftungen schlichter Text — kurz, denn sie sind der Name des Feldes für Screenreader.
  Dafür hat jedes Feld einen freiwilligen **Hilfetext** (`hint`, formatiert wie ein Hinweistext, bis 1000 Zeichen):
  auf der Website unter der Beschriftung, das Eingabefeld zeigt per `aria-describedby` darauf. Ein Ankreuzfeld kann auf eine eigene Seite verlinken
  (`linkPageId`, `linkLabel` je Sprache, z. B. AGB) — Link hinter der Beschriftung, Ziel in der jeweiligen Sprache.
  Logik ohne DOM in `FormModel.js` (Unit-Tests).
  Feld-Ids sind HTML-Namen (eingeschränkt, `website`/`view` reserviert, `consent` nur für die Einwilligung). Löschen nur, wenn keine Seite es nutzt.
- Komponente `form` (Feldart `form` = Formular-Id) → reines HTML-Formular mit Labels, Pflicht-Hinweis, Honeypot
  (außerhalb des Sichtbereichs, `aria-hidden`, `tabindex=-1`); das Feld `consent` als Pflicht-Ankreuzfeld mit Link zur
  Datenschutzseite in der jeweiligen Sprache. Browser prüft Pflicht/Format per HTML-Attribut, funktioniert ohne JavaScript.
- `POST /api/form/{id}` (öffentlich, Caddy: max. 256 KB): `Origin`/`Referer` = eigene Website → Formular → Rate-Limit
  (nur für ein Formular, das es gibt: 5 je 10 min je Absender und Formular, IPv6 je /64-Netz; 30/h je Formular; 100/h
  für die ganze Website. Bei zu vielen Absendern vergisst es nur diese, nie die Zähler der Formulare und der Website,
  `RateLimiter`) → unbekannte/mehrfache Felder → Honeypot (dann still
  „Danke“) → jedes Feld gegen die Definition (Pflicht, Format, Länge, Option, keine Steuerzeichen/Zeilenumbrüche
  außer Nachricht, Unicode NFC; `consent` muss angekreuzt sein) → Mail (ohne die Einwilligung) (Text, Reply-To nur aus geprüftem E-Mail-Feld).
  Antwort: relative Weiterleitung auf statische Seiten `…/form/<id>/sent/` bzw. `…/failed/` (pro Sprache, `noindex`).
  Log nur Formular + Ergebnis, nie Inhalte. Nichts wird gespeichert.
- Mail über SMTP (`CAYU_SMTP_*`, `CAYU_MAIL_FROM`). Der Mock (Mails nur im Log — mit Inhalt!) ist nur für dev/test und
  die lokale Docker-Umgebung (`CAYU_MAIL_MOCK=true` in `docker/.env`); in Produktion standardmäßig aus.

## Text-Editor (Formatierung)

Ein kleiner Editor für alle formatierten Texte (Textblöcke im Seiten-Editor, Hinweis- und Hilfetexte im Formular), Logik in
`shared/utils/richText.js`, als Feld `<cayu-rich-text>`. Bewusst nur, was der Server erlaubt
(`RichTextSanitizer`: p, br, strong, em, ul, ol, li, a[href]):

- Fett, Kursiv, Aufzählung, nummerierte Liste, Link einfügen/ändern, Link entfernen, Formatierung entfernen.
- Tastatur: Strg/⌘+B, I, K; die Werkzeugleiste ist eine ARIA-Toolbar (Pfeiltasten, ein Tab-Stopp), aktive
  Formate per `aria-pressed`. Einfügen nur als reiner Text.
- Im Seiten-Editor steht die Leiste über der bearbeiteten Komponente (nie über ihrem Text), seitlich an der
  Klickstelle (Tastatur: am Cursor); ist der Anfang einer langen Komponente weggescrollt, bleibt sie oben im Bild.
  Die Koordinaten setzt `FrameEditor` als CSS-Variablen — die einzige berechnete Angabe, sonst Klassen.
- Formatierbar (`richtext`) ist jeder Fließtext: Text, Text mit Bild, Hero-Text, Kacheln, FAQ-Antworten, Team,
  Handlungsaufruf, Hinweise bei Kontakt und Öffnungszeiten. Einzeilige Texte (Überschriften, Namen, Beschriftungen),
  Zitate und Video-Abschriften bleiben schlichter Text. Früher als schlichter Text gespeicherte Werte werden beim
  Ausgeben zu Absätzen (`RichTextSanitizer.fromPlain`: Leerzeile = Absatz, Zeilenumbruch = `<br>`).

## Sicherheit

- **Kryptografie**: alle Verfahren und ihr Stand bei Quantensicherheit in `project_md/kryptografie.md` (BSI-Empfehlung 03.12.2026)
- **Öffentlich nur statisch** — kein Template-Rendering, keine DB-Abfrage pro Besucher
- **Öffentliche dynamische Endpunkte**: `POST /api/form/{formId}` (Origin-Prüfung, Rate-Limit, Honeypot,
  Größenlimit, strenge Feldprüfung, keine Speicherung — nur Mailversand) und die Anmeldung zu Terminen (#31) unter
  `/api/registration/*`: dieselben Prüfungen, gespeichert werden nur Name, E-Mail, Personen und gewählte Tage
  (Double-Opt-in, unbestätigt nach 24 Stunden gelöscht, bestätigt eine einstellbare Frist nach dem letzten Tag des Termins,
  Standard 30 Tage — täglich, `RegistrationRetention`). Wer die Liste sieht, stellen Admins ein (alle, die den Termin ändern
  dürfen, oder nur Admins); die Mail an die Website nennt nur Termin und Anzahl. Die Links der Mails (`GET …/confirm/{token}`, `…/cancel/{token}`)
  zeigen nur eine fertige Seite mit Knopf, in die der Server den Schlüssel einsetzt; erst der Knopf (`POST`) ändert etwas.
  Der Schlüssel liegt nur als SHA-256 in der Datenbank, Caddy blendet ihn im Log aus
- **Admin** unter `/admin` + `/api/admin/*`, per Caddy optional auf interne IPs/VPN beschränkbar
- **Login** nur Passkeys; Registrierung nur per Einladung bzw. Einrichtungs-Code
- **Uploads**: Typ über Magic-Bytes prüfen, Bilder neu kodieren (entfernt Metadaten und eingebetteten
  Code), kein SVG, Pixel-Grenze gegen „Pixelbomben“, Ablage außerhalb von ausführbaren Pfaden
- **HTML im Editor**: nur erlaubte Auszeichnungen (Allowlist-Sanitizer), keine Script-/Event-Attribute
- **Header**: strikte CSP, HSTS, X-Content-Type-Options über Caddy
- **Keine externen Ressourcen** in erzeugten Seiten (prüfbar per E2E-Test)


## Platzhalter und Rechtstexte

- Ein Text mit `[[…]]` (z. B. `[[Name der Praxis]]`) zählt als fehlender Text dieser Sprache — rot markiert,
  geht nicht online (`ComponentValidator`). Gilt für alle Text-Felder aller Komponenten.
- Mitgelieferte Vorlagen „Impressum“ (§ 5 DDG), „Datenschutzerklärung“ (beschreibt, was CaYu tatsächlich
  verarbeitet: keine Zugriffsprotokolle, keine Cookies, nichts von fremden Servern, Formulare nur per E-Mail, IP
  höchstens 10 Minuten im Speicher) und „Erklärung zur Barrierefreiheit“ (BITV 2.0 / BFSG, mit Kontakt zum Melden
  von Barrieren). Jede Stelle, die ausgefüllt oder entschieden werden muss, ist ein Platzhalter; keine Rechtsberatung.


## Umzug von WordPress

- `POST /api/admin/import/wordpress` (nur Admins, Datei bis 64 MB — eigene Grenze in Caddy): WordPress-Export (WXR).
  **Wird eine eigene Website-Vorlage** („WordPress: <Name der alten Website>“, `WordPressTemplateImport`): die Website
  wird kurz beiseitegelegt wie bei einer neuen Fassung, der Export dort eingespielt, als Vorlage gespeichert, die
  Website zurück; die Bilder liegen danach nur in der Vorlage. Läuft schon eine neue Fassung, geht er direkt dort hinein.
- `WxrParser` liest per StAX **ohne DTD und externe Entities** (kein XXE); Namensraum `http://` und `https://wordpress.org/export/`
  (neuere WordPress). Adresse der Website: `base_blog_url`, sonst `base_site_url` (WordPress.com/Multisite: das Netzwerk).
  Übernommen werden Seiten und Beiträge mit Status publish/draft/pending/future/private — immer als Entwurf, in der
  Standardsprache; Beiträge behalten ihr Datum, das Beitragsbild steht oben. Adressen bleiben (dekodiert, nach CaYu-Regel),
  belegte bekommen `-2`, `-3` … — alle werden **vorab** vergeben, damit Links zwischen den Seiten sie kennen.
- `HtmlToBlocks` (jsoup): Überschriften → `heading` (h1/h2 → 2, h5/h6 → 4), Absätze/Listen/Zitate → `text`, Bilder
  (auch in `figure` mit Bildunterschrift) → `image`, `hr` → `divider`, Tabellen → Text, Beitragslisten (`wp:query`,
  `wp:latest-posts`) → einmal je Seite `latest-posts` (3/6/9). Klassischer Inhalt ohne `<p>` bekommt Absätze wie in
  WordPress. Links auf die alte Website führen zur neuen Adresse der Seite (Pfad, `?p=`, `?page_id=`, `/%postname%/`);
  Links auf etwas, das nicht mitkam (Kategorie, Anhang-Seite, Datei), werden Text. Weggelassen und im Bericht genannt:
  Shortcodes (nur klein geschriebene Namen — „[Name]“ bleibt Text), eingebettete Inhalte (iframe, video, script …).
- Menüs (`WxrMenus`): klassische (`nav_menu_item`) und die der Block-Themes (`wp_navigation`, `WxrNavigation`: Links,
  Untermenüs, Seitenliste) — Hauptmenü ist das mit den meisten übernommenen Seiten, das in CaYu passt (höchstens 15
  Hauptpunkte), Fußzeile nach Namen („Footer“, „Social“ …); „#“-Überschriften führen zum ersten Unterpunkt, Kategorien
  fallen weg, mehr als drei Ebenen rücken hoch. Nur in ein leeres Menü.
- Farbe (`WxrColors`): aus `wp_global_styles` die Linkfarbe, sonst die kräftigste der Palette; im Bericht, in einer
  neuen Fassung mit Knopf „Diese Farbe übernehmen“ (eigene Farbe, Paletten und Kontrast wie unter Design).
- Bilder: `ImageDownloader` lädt jedes Bild einmal — **nur von der Domain der alten Website** (mit/ohne `www.`),
  nur http(s), ohne Weiterleitungen, höchstens 20 MB, und nie von Adressen im eigenen Netz (SSRF; Tests erlauben
  localhost über `cayu.import.allow-private-hosts`). Skalierte Kopien (`-1024x683`) führen zum Original; Alt-Text aus
  WordPress (`_wp_attachment_image_alt`). Danach normale Prüfung wie ein Upload (neu kodiert, WebP). Offen: Subdomains
  (files.wordpress.com) und Weiterleitungen.
- Nicht übernommen: Startseite, Kommentare, Kategorien, Plugins/Formulare — der Bericht sagt es.


## Export und Import

- `GET /api/admin/export` (nur Admins, Passkey-Bestätigung; Knopf in den Einstellungen): ZIP mit `content.json`
  (Format `cayu-export`, Version 11: Einstellungen, die Inhalt sind — nur die aus `ContentSettings` —, Seiten mit allen Sprachansichten samt Entwurf und veröffentlichtem
  Stand, Menüs mit Knopf, Formulare mit weiteren Empfängern, eigene Seitenvorlagen, Medien-Infos, Kalender mit
  Kategorien und Terminen — `ExportCalendar`, Termine im Format von `EventDto`), `media/<id>/<datei>`
  und `LIESMICH.txt`. Ohne Benutzer, Passkeys, Protokoll, Mailserver und andere Einstellungen des Servers; von einem Webhook nur `"webhook": true` (Adresse und Geheimnis nach dem Import neu eintragen);
  frühere Versionen nur mit `?revisions=true` (ohne Autor).
- `POST /api/admin/import/cayu` (nur Admins, Passkey-Bestätigung, bis 1 GB — eigene Grenze in Caddy): `ImportArchive`
  liest nur `content.json`, `LIESMICH.txt` und `media/<id>/<datei>` (Größen begrenzt, nie unter dem Namen aus der
  Datei geschrieben), `ImportService` prüft alles wie eine Eingabe (Seiten und Blöcke wie im Editor, Formulare, Menüs,
  Design, Medien wie ein Upload, Termine wie im Admin) und ersetzt dann in einer Transaktion Seiten, Menüs, Formulare,
  Seitenvorlagen, Kalender und Einstellungen **unter den Ids des Exports** (eine Kategorie, die wieder kommt, behält
  ihre Zeile und damit die Rechte der Redaktion; ein Export vor Version 6 bringt einen leeren Kalender). Ein Fehler → nichts geändert. Vorher legt `SiteBackups` den jetzigen
  Stand als Export unter `media/site-backups/` ab (die neuesten 5). Bleiben: Personen, Passkeys, Mailserver, KI, Land,
  vorhandene Medien. Verweise auf Gelöschtes, unsichere Menü-Links und kaputte frühere Versionen fallen weg wie auf
  der Website; Blöcke eines anderen Stils bleiben stehen. Gesperrt, solange eine neue Fassung läuft.

## Neue Fassung

- `POST /api/admin/site-version` (Admins): die Website wird als Export nach `media/site-versions/online.zip` gelegt,
  `ParkedSite` (Einstellung `parkedSite`) merkt sich ihre Formulare und Website-Einstellungen; Seiten, Menüs und
  seitenbezogene Einstellungen werden geleert, die Formulare bleiben (im Admin ausgeblendet) und nehmen weiter
  Anfragen an — mit Name und Sprachen der Website online. `SiteGenerator.generate()` baut in dieser Zeit nur im
  Speicher (der `BuildCheck` bleibt ehrlich), nichts geht hinaus.
- `POST …/online` (Passkey): Formulare der alten Website gelöscht, deren Export unter die Sicherungen, alle fertigen
  Seiten veröffentlicht, Website gebaut. `POST …/back` (Passkey, `name`): die neue Fassung als eigene Vorlage, die alte
  per `ImportService.restore` zurück (ihre Formulare und die Seitenvorlagen bleiben, wie sie sind).
- Den **Kalender** teilen sich beide Fassungen wie die Medien: nicht geleert, nicht zurückgeholt (sonst gingen die
  Rechte je Kategorie verloren). Eine Vorlage bringt ihre Termine nur in einen leeren Kalender.
- Banner auf jeder Seite der Verwaltung (`cayu-site-version-banner`, auch für Redakteure sichtbar, Knöpfe nur für Admins).


## Suche auf der Website

- Beim Erzeugen entsteht je Sprachansicht `…/search/` (`/search/`, `/en/search/`, `/leichte-sprache/search/`; die
  Adresse `search` ist für Seiten gesperrt): die Vorlage `search.html` des Themes mit Suchfeld und der Liste aller
  Seiten — funktioniert so auch ohne JavaScript — und `index.json` daneben (Titel, Adresse, Beschreibung und bis zu
  3000 Zeichen Text je Seite, aus dem erzeugten HTML von `main` ohne die Überschrift, also für jede Komponente so, wie
  sie angezeigt wird).
- `assets/search.js` ist das **einzige Skript der öffentlichen Website** und wird nur auf der Suchseite geladen
  (eigener Server, CSP `script-src 'self'`). Es lädt den Index, sucht ohne Groß-/Kleinschreibung, Akzente und ß, jedes
  Wort muss vorkommen, Treffer im Titel zählen am meisten. Ergebnisse nur als Text eingefügt (`textContent`), Anzahl
  über `role="status"` angesagt, Suchbegriff in der Adresse (`?q=`). Nichts wird an den Server geschickt.
- Jede Seite verlinkt die Suche im Kopf; Themes ohne `search.html` haben keine Suche.

## Betrieb

- **Logs** (`scripts/docker.sh logs`): Jede Änderung steht mit Id im Log (Seite, Menü, Design, Einstellungen, Medium,
  Formular, Person, Anmeldung mit Passkey, Notfall-Link als WARN), die Website-Erzeugung mit Dauer. Abgelehnte oder
  fehlgeschlagene Anfragen zeigt `RequestErrorLog` mit Methode, Pfad, Status und Fehlercode
  (`POST /api/admin/pages → 409 page.slugTaken`) — Client-Fehler auf DEBUG, Server-Fehler auf WARN.
  `scripts/docker.sh debug on|off` schaltet DEBUG ein/aus (`CAYU_LOG_LEVEL`, im Dev-Modus Standard). Nie im Log:
  Formularinhalte, E-Mail-Adressen, Passwörter, Tokens.

- **Eine Installation = eine Website** (keine `site_id` in den Tabellen, concept.md „Bewusst weggelassen“). Mehrere
  Websites laufen als mehrere Installationen nebeneinander (z. B. Kubernetes), jede mit eigener Datenbank und eigenen Volumes.
- `docker/docker-compose.yml`: PostgreSQL + core + Caddy; Volumes `db`, `site` (core schreibt, Caddy liest
  nur), `media`, Caddy-Daten. DB und core sind nicht veröffentlicht, alles läuft über Caddy.
- **Bauen nur mit Docker**: `docker/Dockerfile` baut admin-gui (Node) und core (Gradle/JDK) in eigenen Stufen,
  das Laufzeit-Image enthält nur JRE + Quarkus-App. Auf dem Server reichen Docker und git.
- Lokal: `scripts/docker.sh up` → http://localhost:8480, `scripts/docker.sh demo` wendet die versteckte Vorlage „demo“ über die
  Admin-API an (nur auf einer leeren Website) und stellt sie online.
- **Server-Installation**: `git clone … && scripts/install.sh` — fragt Domain, Mailserver (SMTP) und ob die
  Verwaltung aus dem Internet erreichbar sein soll, prüft Ports 80/443 und den DNS-Eintrag, erzeugt
  den Session-Schlüssel und schreibt die Einstellungen nach `docker/.env`, die Geheimnisse (Session-Schlüssel,
  SMTP-Passwort, kein Admin-Token) nach `docker/secrets/core.properties` (beides nur für den Besitzer lesbar). Caddy holt das Zertifikat selbst (Let's Encrypt) und verlängert es. Ohne Rückfragen: Antworten
  als Umgebungsvariablen (`CAYU_DOMAIN`, `CAYU_SMTP_*`, `CAYU_MAIL_FROM`, `CAYU_ADMIN_OUTSIDE`).
- **DB-Passwort**: zufällig (40 Zeichen), von `scripts/docker.sh` beim ersten Start erzeugt, als Datei in `docker/secrets/`
  (Ordner nur für den Besitzer) — `db_password` für PostgreSQL (`POSTGRES_PASSWORD_FILE`), `db.properties` für core
  (`QUARKUS_CONFIG_LOCATIONS`). Nicht als Umgebungsvariable, die zeigt `docker inspect`. Ältere Installationen mit
  `CAYU_DB_PASSWORD` in `docker/.env`: beim nächsten Aufruf zieht es in die Dateien um, die Datenbank behält es.
  Wechseln: `scripts/docker.sh db-password` (erst in der Datenbank, dann in den Dateien, core neu; nicht bereit → zurück).
- **Weitere Geheimnisse von core** (`CAYU_SESSION_KEY`, `CAYU_ADMIN_TOKEN`, `CAYU_SMTP_PASSWORD`) ebenso als Datei:
  `docker/secrets/core.properties`, von core über `QUARKUS_CONFIG_LOCATIONS` gelesen. Ältere Installationen mit den Werten in
  `docker/.env`: `docker.sh` kopiert sie in die Datei; aus `.env` verschwinden sie erst, wenn core damit bereit ist (nach `up`
  oder einem erfolgreichen `update`) — ein Update, das zurückgeht, startet die alte Version, die sie noch dort liest.
- Updates: `scripts/docker.sh update` — sicher mit Sperre, Sicherung, Gesundheitsprüfung und automatischem Rückweg
  (Ablauf in `update-strategie.md`), ausprobiert mit `scripts/update-test.sh`. Fertige Images aus einer Registry erst mit
  öffentlichem Repo.
- **Caddy**: liefert `site/current` aus, `404.html` bei unbekannten Pfaden; `/admin*`, `/api/admin/*`, `/api/auth/*`
  und `/q/webauthn/*` → core;
  `/api/form/*` → core (öffentlich, max. 256 KB); sonst `/api/*` → 404. Header: strikte CSP (nur `'self'`; im Admin zusätzlich `data:`-Bilder für Icons des
  Design-Systems), `X-Frame-Options DENY`, `nosniff`, Referrer-/Permissions-Policy, HSTS bei HTTPS, kein
  `Server`-Header.
- **Admin-Zugriff** (zusätzlich zum Login): `CAYU_ADMIN_FROM` = `private_ranges` (dieser Rechner, LAN, VPN —
  Standard lokal) oder `0.0.0.0/0 ::/0` (überall); umschalten mit `scripts/docker.sh admin-access on|off`. Die Sperre
  ist ein eigener `handle`-Block vor den anderen — ein einfaches `respond` liefe in Caddys Reihenfolge erst danach.
  Das Compose-Netz hat IPv6 an, sonst leitet Docker IPv6-Besucher über einen Proxy und Caddy sähe nur eine interne
  (private) Adresse.
- Bei jedem Start erzeugt core die Website neu (`SiteStartup`): beim ersten Mal, und nach einem Update kommen so neue Theme-Vorlagen und Skripte auf die veröffentlichten Seiten.
- **Zustand des Servers** (`health`): `/q/health/ready` prüft Datenbank (`DatabaseCheck`, eigener statt des
  Quarkus-Checks, damit alle Namen CaYus sind), Website- und Medien-Ordner (`FolderHealth`: beschreibbar, mindestens
  100 MB frei) und ob sich die Website zuletzt erstellen ließ (`BuildCheck`, `SiteBuilds`). Docker fragt sie per `curl` (Healthcheck in `docker-compose.yml`: alle 30 s, beim Start alle 2 s);
  `docker ps` zeigt `healthy`/`unhealthy`, `scripts/docker.sh up`/`update` warten auf `healthy`. `/q/*` bleibt
  von außen zu (Caddy) — die Leute einer Website haben meist keinen Server-Zugang, deshalb zeigt die Verwaltung
  dasselbe unter Einstellungen → „Zustand des Servers“ (`GET /api/admin/health`, nur Admins), in Worten und mit
  dem freien Platz. Caddy wartet bewusst nicht auf core: die statische Website bleibt online, auch wenn core
  gerade neu startet.
- **Warnungen** (`ServerWatch`, `ServerWarnings`): Prüfungen, die nur warnen und nie über „bereit“ entscheiden (eine alte
  Sicherung darf ein Update nicht zurückrollen): Speicherplatz (unter 2 GB oder 10 % frei, gemessen am Medien-Ordner = Platte
  von Docker); nur auf einem Server (Adresse mit `https://`, lokal nicht) auch die Sicherung (`/srv/state/backup-done`, Volume
  `state`, von `docker.sh backup` nach jeder gelungenen Sicherung angefasst; älter als 26 h oder fehlt → Warnung; `install.sh` macht
  gleich die erste), die Website von außen (`WebsiteProbe`: `HEAD` auf die eigene Adresse über DNS, Caddy und Zertifikat — zählt
  erst, wenn sie zweimal hintereinander nicht antwortet) und das HTTPS-Zertifikat (weniger als 14 Tage gültig: Caddy erneuert
  30 Tage vorher, die Erneuerung hängt also). Die Karte zeigt alles mit; alle 15 Minuten vergleicht `ServerWarnings` mit der
  letzten Mail: Mail bei Neuem, bei Behobenem und täglich, solange etwas offen ist — in der Sprache der Website
  (`site_*.properties`, `warning*`). Was gemailt wurde, steht nur im Speicher (nach einem Neustart kommt ein offenes Problem
  einmal mehr). Empfänger: Einstellungen → E-Mail-Versand → „Warnungen an“ (Einstellung `warnings`, `PUT
  /api/admin/settings/warnings`, mit Bestätigung; nicht im Export), leer = Mail-Adresse der Hauptadresse. Grenze: Ist der
  Server aus oder läuft core nicht, kann er selbst nichts melden — dafür bräuchte es eine Prüfung von außen.
- **Sicherung**: `scripts/docker.sh backup [N]` → `backups/cayu-<Zeit>.tar.gz` mit `db.dump` (`pg_dump -Fc`, samt
  Zugängen und Passkeys), `media.tar` und der Version; mit `N` bleiben nur die neuesten N. `site/` fehlt bewusst
  (wird aus der DB erzeugt), `docker/.env` und `docker/secrets/` auch (Geheimnisse — ein neuer Server bekommt eigene von `install.sh`).
  `install.sh` trägt eine nächtliche Sicherung (3:30, die letzten 14) in die crontab ein.
  Außerhalb des Servers: `scripts/fetch-backups.sh root@server` auf dem eigenen Rechner holt die Sicherungen, die dort noch
  fehlen, nach `~/CaYu-Sicherungen/<server>/` (Ordner 700, Dateien 600, löscht nichts) und prüft, ob sich die neueste lesen lässt.
- **Server absichern**: `scripts/secure-server.sh` (von `install.sh` angeboten, jederzeit wiederholbar, Debian/Ubuntu):
  `unattended-upgrades` mit seiner Voreinstellung (Sicherheits-Updates, unter Debian auch die Korrekturen der stabilen Version
  13.x; Docker selbst und Debian 13 → 14 bleiben von Hand), Neustart bei Bedarf um 4:30 (nach der Sicherung; die Container kommen
  über `restart: unless-stopped` wieder). SSH: `/etc/ssh/sshd_config.d/10-cayu.conf` (`PasswordAuthentication no`,
  `PermitRootLogin prohibit-password`, `MaxAuthTries 3`; `10-` vor den Dateien des Anbieters wie `50-cloud-init.conf`, bei
  sshd gilt der erste Wert) — nur, wenn die laufende Sitzung mit Schlüssel kam: im SSH-Log steht
  `sshd-session[pid]: Accepted publickey …` mit der PID eines Vorfahren des Skripts (klappt auch durch sudo), in tmux/screen
  über Adresse + Port aus `SSH_CONNECTION`. Danach `sshd -t`, Prüfung mit `sshd -T`, `reload` (laufende Sitzungen bleiben).
  Keine Firewall: Docker veröffentlicht Ports an `ufw` vorbei. Container-Logs: höchstens 3 × 10 MB (`x-logging` in
  `docker-compose.yml`).
- **Wiederherstellen**: `scripts/docker.sh restore <Datei>` (fragt nach; `--yes` ohne Rückfrage) — sichert erst den
  jetzigen Stand, spielt die Sicherung in eine zweite Datenbank (`cayu_restore`) ein und ersetzt erst, wenn sie ganz ist:
  core gestoppt, Datenbank umbenannt, Medien ersetzt, `site/current` gelöscht; beim Start erzeugt core die Website neu
  (`SiteStartup`). Ist die Sicherung beschädigt, bleibt alles, wie es ist; eine aus einer neueren Version wird abgelehnt. Funktioniert auch auf einem frisch installierten Server (Umzug).

## Ports

| Service | Port |
|---|---|
| core (dev) | 8090 |
| Docker (Caddy) | 8480 (HTTP), 8443 (HTTPS) |
| admin-gui (dev) | 3090 |

Bewusst andere Ports als Praxisflow (8080/8081/3000/3001), damit beide parallel laufen.

## E-Mail-Versand (Mailserver der Formulare)

- Eingestellt in der Verwaltung unter **Einstellungen → E-Mail-Versand** (nur Admins): Server, Verschlüsselung
  (nur STARTTLS oder SSL/TLS — nie unverschlüsselt), Port, Benutzer, Passwort, Absender. Gilt sofort, ohne Neustart:
  jede Mail baut ihren Vert.x-`MailClient` aus der Einstellung (`MailSender`); Zertifikat muss zum Servernamen passen.
- Ohne eigene Einstellung gilt der Mailserver der Installation (`CAYU_SMTP_*` aus `install.sh`, Quarkus-Mailer) —
  „Einstellung der Installation verwenden“ führt dorthin zurück.
- Das Passwort wird mit AES-GCM versiegelt gespeichert (`SecretBox`), Schlüssel abgeleitet aus `CAYU_SESSION_KEY`;
  die Verwaltung bekommt es nie zurück („gespeichert — leer lassen, um es zu behalten“). Ein neuer Schlüssel macht es
  unlesbar → es wird neu eingegeben. Ohne Schlüssel (Produktion) wird kein Passwort gespeichert (`mail.noKey`).
- **Test-Mail** mit den eingegebenen Werten, schon vor dem Speichern; Fehler als verständliche Meldung
  (Anmeldung abgelehnt, nicht erreichbar, Verschlüsselung, Absender abgelehnt), Details nur im Log.
- **Testbetrieb** (`CAYU_MAIL_MOCK=true`, lokal): Mails — auch Test-Mails — nur ins Log, egal was eingestellt ist.
- Der Export (ZIP) enthält die Mail-Einstellung nicht: Zugänge gehören zur Installation, nicht zu den Inhalten.

## Formular an einen Endpunkt (Webhook)

Pro Formular wählbar (Formular-Baukasten → Zustellung): **per E-Mail** an den Empfänger oder **an einen Endpunkt**
(`GET/PUT /api/admin/forms/{id}/delivery`, `POST …/delivery/secret`, `POST …/delivery/test`, nur Admins). Nichts wird
gespeichert: CaYu prüft die Eingaben wie immer und schickt sie sofort weiter.

- **Adresse:** nur `https://` an Adressen im Internet. Das eigene Netz des Servers (127.0.0.1, 10/8, 172.16/12,
  192.168/16, 169.254/16, 100.64/10, ::1, fc00::/7) ist gesperrt, sonst wäre das Formular ein Weg hinein (SSRF) — außer
  die Installation erlaubt es mit `CAYU_WEBHOOK_ALLOW_PRIVATE=true` (dann auch `http://`, z. B. Praxisflow nebenan).
  Geprüft beim Speichern und vor jeder Sendung; Weiterleitungen werden nicht verfolgt; Zeitlimit 10 s.
- **Antwortet der Endpunkt nicht** (kein 2xx, Zeitlimit, Verbindung): Die Anfrage geht **per E-Mail** an den Empfänger
  des Formulars, oben der Hinweis „Der Endpunkt … hat nicht geantwortet“. Der Besucher sieht „Vielen Dank!“.
- **Signatur:** Schlüssel je Formular (64 Hex-Zeichen, versiegelt wie das Mail-Passwort, in der Verwaltung sichtbar,
  neu erzeugbar). Kopfzeilen: `X-CaYu-Timestamp` (Sekunden), `X-CaYu-Delivery` (Kennung der Sendung),
  `X-CaYu-Signature: sha256=<hex>` = HMAC-SHA256(Schlüssel, `<timestamp>.<body>`). Der Empfänger rechnet dasselbe,
  vergleicht zeitkonstant und verwirft alte Zeitstempel (z. B. älter als 5 Minuten).
- **Anmeldung am Endpunkt** (`auth` in `…/delivery` und an jedem weiteren Ziel, `WebhookAuth`): keine, Token
  (`Authorization: Bearer …`), API-Schlüssel (eigene Kopfzeile, Name wählbar, z. B. `X-API-Key`) oder Benutzername +
  Passwort (`Authorization: Basic …`). Versiegelt als JSON in `form_webhook.auth` (weitere Ziele: `form_target.webhook_auth`) gespeichert; das Geheimnis kommt nie
  zurück (nur `secretSet`), nie ins Log, nie in den Export. Leer gelassen bleibt das gespeicherte — außer die Art
  wechselt oder die Adresse führt zu einem anderen Server (Schema, Host, Port): dann muss es neu eingegeben werden,
  damit eine geänderte Adresse kein gespeichertes Geheimnis woandershin mitnimmt. Keine Zeilenumbrüche, keine
  Kopfzeilen, die CaYu selbst setzt (`Host`, `Content-Type`, `X-CaYu-*` …). Antwortet der Endpunkt mit 401/403:
  `form.webhookAuth` („Anmeldung abgelehnt“). Die Signatur geht immer zusätzlich mit.
- **Inhalt (Version 1):**

```json
{
  "version": 1,
  "id": "9b2f…",
  "sentAt": "2026-10-28T19:04:14Z",
  "language": "de",
  "form": { "id": "01a1…", "name": "Kontakt" },
  "fields": [
    { "id": "name", "label": "Ihr Name", "type": "text", "value": "Anna Beispiel", "text": "Anna Beispiel" },
    { "id": "subject", "label": "Anliegen", "type": "select", "value": "termin", "text": "Termin" },
    { "id": "callback", "label": "Rückruf", "type": "checkbox", "value": "on", "text": "ja" }
  ]
}
```

  `label` in der Hauptsprache, `value` wie gesendet, `text` wie Menschen es lesen; ausgeblendete Felder fehlen.
- Der Export enthält die Adresse des Endpunkts, nicht den Schlüssel.

### Weitere Ziele eines Formulars (ein Formular, mehrere Zwecke)

- Am Formular legen Admins **weitere Ziele** an (Tabelle `form_target`: Name, E-Mail, optional Endpunkt mit eigenem
  versiegeltem Schlüssel; `/api/admin/forms/{id}/targets`). Gleiche Regeln wie das Formular selbst (Endpunkt antwortet
  nicht → Mail mit Hinweis an die E-Mail des Ziels).
- Die Formular-Komponente einer Seite hat das Feld `target` (Feldart `target`); im Editor unter dem Formular
  „Antworten gehen an …“. **Nur Admins** wählen es — für andere gesperrt, und `PageService` lehnt jede Änderung am Ziel
  durch Nicht-Admins ab (`form.targetAdminOnly`); entfernen dürfen sie die Komponente.
- Die Seite gibt das Ziel als verstecktes Feld `target` mit; der Server nimmt nur ein Ziel **dieses** Formulars,
  alles andere zählt als dessen eigener Empfänger. Ein Ziel, das eine Seite benutzt, lässt sich nicht entfernen
  (`form.targetInUse`).
