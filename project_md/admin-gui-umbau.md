# Umbau der admin-gui nach dem Muster der bridge-gui

Stand: 24.11.2026 · Anstoß: Atanas · Entscheidung: Yusuf und Atanas · Beginn: nach Einreichung des Antrags

## Warum

Die admin-gui läuft, ist aber auf Dauer schwer weiterzuentwickeln:

- **Kein gemeinsamer Zustand.** Jede Seite hält ihren eigenen `this.state` und lädt selbst. Die Website-Einstellungen
  (`loadSite`) werden in 10 Dateien einzeln geladen. Ändert eine Seite etwas, wissen die anderen nichts davon.
- **Keine entity-Schicht.** Es gibt nur `boundary/` (Ansicht) und `control/` (Aufrufe). Die Logik, also was gilt,
  was angezeigt wird und was fehlt, steckt in den Ansichten und lässt sich nur schwer allein testen.
- **Sehr große Dateien.** `EditorPage.js` hat 1246 Zeilen und 63 Methoden (Seite, Menü, Versionen, Medien, Logo,
  Fußtext …), `FrameEditor.js` hat 1045 und `FormBuilderPage.js` 792 Zeilen, `BlockPanel.js` 505.
- **Wenige Bausteine.** Eingabefelder, Auswahlfelder und Formularzeilen werden in jeder Seite neu geschrieben,
  statt als eigenes Element (wie `input`, `select` in der bridge-gui).

## Was wir von der bridge-gui übernehmen

| bridge-gui (`bridge-gui`) | in der admin-gui |
|---|---|
| `store/Store.js` mit einem Slice je Bereich | `src/store/Store.js`, Slices in `domains/*/entity/` |
| `domains/*/entity/`: Reducer + reine Funktionen (z. B. `expiryBadge`) | neu, mit Vitest-Tests ohne DOM |
| `BaseElement`: `extractState(state)` → `view()`, meldet sich am Store an und ab | `BaseElement` erweitert, `_set()` bleibt für den Übergang |
| `control/`: nur Aufrufe an den Server, Ergebnis per `dispatch` in den Store | `control/` gibt es schon, wird auf `dispatch` umgestellt |
| `shared/components/`: Input, Select, Form, Modal, Tabs … als Custom Elements | `shared/components/Field/`: `cayu-input`, `cayu-select`, `cayu-checkbox` |

Gleich bleiben: Vanilla JS, Rollup, lit-html, lit-translate, Vaadin Router, Design-System-Tokens, i18n, keine
Inline-Styles, Barrierefreiheit (axe in den E2E-Tests).

Nicht übernehmen: alles, was die admin-gui nicht braucht (Plotly, Flatpickr). In der bridge-gui nutzen auch nur
18 von 31 Bereichen den Store. Der Store ist für gemeinsamen Zustand da, nicht für jedes Eingabefeld.

## Entscheidungen (24.11.2026)

1. **Redux Toolkit**, lokal in `src/libs/` wie in der bridge-gui, damit beide Projekte gleich gebaut sind.
2. **Praxisflow zieht nach**, die Aufgabe dort ist schon vergeben (23.11.).
3. **Eigener Branch `gui-umbau`** (als Worktree), nach jedem fertigen Schritt nach `main` zusammengeführt.
4. **Höchstens 400 Zeilen je Datei**, ohne `src/libs/` und `src/lang/`. Ein Vitest-Test prüft das. Die heute
   größeren Dateien stehen dort in einer Ausnahmeliste mit ihrer jetzigen Länge. Sie dürfen nur kürzer werden und
   fallen aus der Liste, sobald sie geteilt sind. Am Ende ist die Liste leer.

## Sicherung

- Tag `vor-gui-umbau` (`7b6d70b`, der Stand der Demo vom 24.11.). Eilige Fehlerbehebung während des Umbaus:
  `git switch -c hotfix vor-gui-umbau`, beheben, auf die Demo bringen, danach `git cherry-pick` nach `main`.
- Solange der Umbau im eigenen Branch läuft, bleibt `main` stabil, und kleine Änderungen gehen dort wie bisher.

## Schritte

Stand: Schritt 1 + 2 fertig (0d44d31). Schritt 3 gebaut: Sitzung, Website-Einstellungen, Startseite und Seitenliste
liegen im Store, `loadSite` gibt es nur noch einmal (SettingsControl), die Seitenleiste liest die rote Zahl aus dem
Store statt über das Ereignis `cayu-pages-changed`. Die Seiten laden beim Öffnen weiter selbst (jemand anderes kann
etwas geändert haben); dass sie aus dem Store lesen, kommt mit ihrem Bereich in Schritt 5.

Jeder Schritt endet mit `npm test`, `npm run build`, den E2E-Tests (`cd e2e && npx playwright test`, vorher mit Yusuf
abstimmen) und wird danach nach `main` zusammengeführt. So bleiben die Konflikte klein.

| # | Schritt | Inhalt | Größe |
|---|---|---|---|
| 0 | Vorbereitung | Branch/Worktree `gui-umbau` | klein |
| 1 | Grundgerüst | `store/Store.js`, `BaseElement` mit `extractState` (das alte `_set` geht weiter), Test für die Dateigröße mit Ausnahmeliste, Regeln in `CLAUDE.md` | klein |
| 2 | Muster-Bereich | `audit` oder `users` komplett umgestellt: entity + Slice, control mit dispatch, boundary nur Ansicht. **Atanas und Yusuf schauen es an, bevor es weitergeht.** | klein |
| 3 | Gemeinsamer Zustand | `session`, `site` (Website-Einstellungen, Sprachen), `pages` in den Store, die 10 einzelnen `loadSite` fallen weg | mittel |
| 4 | Bausteine | `cayu-input`, `cayu-select`, `cayu-checkbox` auf `FieldElement` (Label, Hinweis, Fehler, für Screenreader verknüpft); als Beispiel Protokoll-Filter und Einstellungen, die übrigen Seiten mit ihrem Bereich in Schritt 5. Kein `cayu-field`: ohne Shadow DOM kann es keinen fremden Inhalt umschließen | mittel |
| 5 | Übrige Bereiche | settings, design, menu, media, accessibility, forms (Liste), pages, je ein Bereich pro Schritt | mittel |
| 6 | Formular-Baukasten | `FormBuilderPage.js` teilen: Vorschau, Einstellungen Formular, Schritt, Feld, Sichtbarkeit, Spaltenbreite | mittel |
| 7 | Editor | `EditorPage.js` teilen: Speichern/Vorschau, Menü neben der Seite, Versionen, Medien- und Link-Auswahl, Website-Felder (Name, Logo, Fußtext). `FrameEditor.js` teilen: Menü, Blöcke und Einträge, Felder, Werkzeugleiste für Text, Ziehen/Ablegen, Größe/Ausschnitt | groß |

Der Editor kommt zuletzt, weil er am größten ist und am meisten Tests hat. Bis dahin ist das Muster erprobt.

## Regeln nach dem Umbau

- `boundary/`: nur Ansicht und Ereignisse. Kein `fetch`/`axios`, keine Geschäftslogik.
- `control/`: nur Aufrufe an `/api/admin/*`, als `createAsyncThunk` (`pending`/`fulfilled`/`rejected` entstehen von
  selbst, statt eigener `loadStarted`/`loaded`/`loadFailed`). Eine neuere Anfrage bricht die ältere ab (`abort()`),
  und der Slice nimmt nur die Antwort der neuesten (`meta.requestId`). Muster: `domains/audit/control/AuditRequests.js`.
- `entity/`: Slice und reine Funktionen, ohne DOM. Jede Funktion bekommt einen Vitest-Test, Reducer auch.
- Aktionen heißen nach dem Ereignis (`pagesLoaded`, `draftChanged`), nicht `setX`. Ein Ereignis darf mehrere Slices
  ändern (`extraReducers`), statt mehrere Aufrufe hintereinander aus `control/`.
- Formular-Entwürfe liegen im Store (Ereignis `draftChanged`), nicht im Element. Die Feld-Bausteine halten keinen
  eigenen Entwurf, sie melden `field-change`. Kind-Elemente bekommen keine Objekte zum Ändern (`.form=…`), sondern
  lesen den Store selbst oder bekommen nur IDs. Im Element bleibt nur die Ansicht (offener Dialog, Fokus).
- Listen, deren Einträge einzeln geändert werden, nach ID mit `createEntityAdapter`. Kein RTK Query (zweiter Weg zum
  Server neben axios).

Diese Regeln kommen aus Praxisflow (`../Praxisflow/project_md/roadmap-frontend-store.md`), das sie bewusst anders als
die bridge-gui macht: dort gibt es viele `set…`-Aktionen und Ladezähler je Seite.
- Eine Datei höchstens 400 Zeilen (Test).

## Risiken

- **Konflikte mit `main`**, vor allem im Editor. Darum Bereich für Bereich zusammenführen und während Schritt 7 keine
  größeren Editor-Änderungen auf `main`.
- **Verhalten ändert sich unbemerkt** (Speichern beim Tippen, Fokus für Tastatur-Nutzer, Vorschau). Die E2E-Tests
  decken viel ab. Wo sie fehlen, schreiben wir den Test vor dem Umbau.
- **Doppelte Wege im Übergang** (`_set` und Store nebeneinander). Am Ende fällt `_set` weg.
