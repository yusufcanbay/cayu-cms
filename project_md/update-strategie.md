# CaYu – Update-Strategie

Stand: 2. November 2026, ergänzt 8. November 2026 · vor Version 0.1 umzusetzen

## Ziel

Jede CaYu-Installation bekommt neue Versionen **sicher, ohne Technikwissen und ohne dass Inhalte verloren gehen**.
Eine Schule darf nie vor der Wahl stehen „Update mit Risiko“ oder „alte Version mit Sicherheitslücken“.

## Was es heute schon gibt

- `scripts/docker.sh update`: holt den neuen Code (`git pull`) und baut auf dem Server neu
- Datenbank-Umstellung mit Flyway beim Start (bisher nur `V1__init.sql`, bis zur ersten Version wird sie direkt geändert)
- Formatversionen für Website-Vorlagen (`TemplateFormat`) und den Export, mit Umstellungsschritten
- Sicherung jede Nacht und auf Befehl (`backup`/`restore`)
- Die Website besteht aus fertigen Dateien: Sie bleibt erreichbar, auch wenn die Verwaltung gerade neu startet

## Die fünf Teile

### 1. Versionen und fertige Pakete

- Versionen nach **Semantic Versioning**: `1.4.2` = Hauptversion . neue Funktionen . Fehlerkorrektur
- Zu jeder Version ein **fertiges Docker-Image** in einer öffentlichen Registry (GitHub oder Codeberg), signiert —
  der Server baut nichts mehr selbst, er lädt nur das fertige Image
- Zu jeder Version ein **Änderungsprotokoll in einfacher Sprache**: Was ist neu, was muss ich tun (meist: nichts)
- Ab Version 0.1 wird `V1__init.sql` nie mehr geändert; jede Änderung an der Datenbank ist eine neue Datei
  (`V2__…`, `V3__…`)

**Zusammengefasst (18.12.2026):** Vor Version 0.1 wurden V1 bis V13 zu einer V1 zusammengefasst (gleiche Tabellen, mit
`pg_dump` verglichen). Bestehende Datenbanken behalten alles: `docker.sh up`/`update` schreiben nur Flyways Liste um
(`merge_migrations`, nur bei genau V13), der Rückweg bringt mit der Sicherung die alte Liste zurück.

**Kanäle (18.12.2026, Teil 2 von #25):** `CAYU_CHANNEL` in `docker/.env`. `release` (neue Installationen): `update` holt die
neueste freigegebene Version (Tag `v0.1.0` …) und wechselt dorthin, nie zurück auf eine ältere; `install.sh` installiert gleich
die neueste Version. `main` (Demo, Entwicklung, alle Installationen von vorher): jeder neue Commit wie bisher. Umschalten:
`scripts/docker.sh channel release|main`. Freigeben: `scripts/release.sh 0.1.0` (Image, dann Tag; Abschnitt im CHANGELOG nötig).

**Automatische Fehlerkorrekturen (21.12.2026, Teil 3 von #25):** `scripts/docker.sh auto-update` läuft jede Nacht um 4:15
(nach der Sicherung um 3:30, crontab; `install.sh` schaltet es ein, `auto-update on|off`). Nur im Kanal `release` und nur
Fehlerkorrekturen der laufenden Version (`0.1.0` → `0.1.2`, nie `0.2.0`), mit dem ganzen sicheren Ablauf unten. Klappt ein
Update nicht, kommt die Version nach `docker/update-failed` und wird nachts nicht noch einmal versucht — von Hand geht
`scripts/docker.sh update` weiter. Protokoll: `backups/update.log`.

**Hinweis in der Verwaltung (21.12.2026, Teil 4 von #25):** Nach jedem Update, jeder Nacht und jedem `up` schreibt
`docker.sh` (`publish_update_status`, nur Kanal `release`) einfache Textdateien nach `/srv/state/update/`: laufende
Version, neueste neuere Version, ihr CHANGELOG-Abschnitt (de + en), fehlgeschlagene Versionen. core liest sie
(`UpdateState`) und zeigt unter Einstellungen → „Version“, was läuft und was neu ist. Neue Funktionen startet eine
Admin-Person mit „Jetzt aktualisieren“ (Passkey-Bestätigung): core legt nur `/srv/state/update-wanted` ab, führt selbst
nichts aus; `docker.sh update-requested` schaut alle 5 Minuten nach (crontab, `update-requests on|off`, `install.sh`
schaltet es ein), prüft die Version noch einmal und startet das sichere Update. `UpdateNotice` mailt an die Adresse für
Warnungen, je einmal: eine Version mit neuen Funktionen und ein fehlgeschlagenes Update (gemerkt in
`/srv/state/update-mailed`). Eine geglückte Fehlerkorrektur bekommt keine Mail.

### 2. Ein sicherer Update-Ablauf

`scripts/docker.sh update` (und später automatisch) macht immer dasselbe:

1. Prüfen, ob es eine neue Version gibt, und das Änderungsprotokoll zeigen
2. **Automatisch sichern** (Datenbank und Medien), bevor irgendetwas geändert wird
3. Neues Image laden und starten — die Datenbank stellt sich selbst um (Flyway), alte Inhalte werden umgestellt
4. **Gesundheitsprüfung**: Startet CaYu, ist die Verwaltung erreichbar, lässt sich die Website erzeugen?
5. Klappt etwas nicht: **automatisch zurück** auf das alte Image und die Sicherung von Schritt 2, mit verständlicher
   Meldung

Die öffentliche Website bleibt währenddessen erreichbar (fertige Dateien).

**Gebaut (06.11.2026):** `scripts/docker.sh update` sperrt die Verwaltung (Datei `update-running` im Website-Ordner,
core: `UpdateLock` — Ansehen geht, Ändern gibt 503 `update.running`; nach 30 Minuten zählt eine liegengebliebene Sperre
nicht mehr), sichert, merkt das laufende Image als `cayu/core:previous`, baut die neue Version, während die alte
weiterläuft, schaltet um und wartet bis zu 3 Minuten auf „healthy“ (Datenbank, Ordner, **Erstellen der Website** —
`BuildCheck`). Sonst: Code (`git reset`), Image und Daten (`restore_data … keep-site`) zurück, die Website bleibt die ganze
Zeit online, dann die Sperre gelöst. `--no-pull` spielt den Stand ein, der hier liegt. `scripts/update-test.sh` probiert
beides gegen das laufende Docker: ein gutes Update und ein kaputtes (ein scheiternder Datenbank-Schritt, nur für den Test)
— Inhalte gezählt vor und nach, Sperre, Website online, kein halber Schritt. Noch offen: fertige Images (Registry, nach der
Repo-Entscheidung GitHub/Codeberg), Update-Test von der *vorigen* Version (ab v0.1, wenn V1 eingefroren ist).

**Ergänzt (15.11.2026):** Nach dem `git merge` macht `update` mit der neuen Fassung des Skripts weiter (`exec … update-merged`),
sonst kennt das alte Skript die Änderungen der neuen Version an sich selbst nicht. Außerdem holt `update` vorher die
neuesten Images (`postgres:18`, `caddy:2` und die `FROM`-Images aus `docker/Dockerfile`). Docker holt sie nie von selbst,
ohne das kämen die Sicherheits-Updates von PostgreSQL, Caddy und Java nie an. Gibt es keinen neuen Code, aber neue Images,
läuft das Update trotzdem (gleicher Ablauf, Sicherung, Rückweg). Der Rückweg nimmt nur core zurück. PostgreSQL und Caddy
bleiben auf dem neuen Image, Patch-Versionen innerhalb derselben Hauptversion (18, 2) sind kompatibel.
`up` und `update` warnen auf einem Server (`https://`), wenn das Admin-Token an ist (`scripts/docker.sh admin-token off`).

**Ergänzt (26.11.2026):** Die Geheimnisse von core liegen in `docker/secrets/core.properties`. Beim Umstieg kopiert
`docker.sh` sie aus `docker/.env` und entfernt sie dort erst nach einem erfolgreichen Update: Geht das Update zurück, liest
die alte Version sie weiter aus `.env`.

**Ergänzt (08.11.2026):** Ein gescheiterter Bau bei `docker.sh up` wird gemeldet (vorher lief unbemerkt der alte Stand
weiter). Während einer „neuen Fassung“ baut der Generator die Website im Speicher, ohne sie hinauszuschreiben — sonst
hätte der `BuildCheck` nach einem Neustart „Bau fehlgeschlagen“ gemeldet und ein Update zurückgerollt.

**Fertige Images — Plan (08.11.2026), wartet auf das öffentliche Repo:** (1) Registry von Codeberg, (2) CI baut zu jeder
Version amd64 + arm64, Tags `0.1.0` und `latest`, (3) `docker-compose.yml` lädt das Image oder baut selbst (Entwickler),
(4) `install.sh` und `docker.sh update` laden statt bauen, der Rückweg ist das alte Image. Gewinn: Installation und Update
in Sekunden statt Minuten, kleine Server (1 GB) scheitern nicht am Bau, alle haben dasselbe geprüfte Image. Proben mit
`scripts/install-test.sh`.

**Fertige Images gebaut (18.12.2026, #17):** Ein Image je Commit statt Versionen: `scripts/release.sh` baut auf dem eigenen
Rechner für amd64 und arm64 und legt es als `codeberg.org/cayu-cms/core:<commit>` ab (einmal vorher `docker login codeberg.org`
mit einem Token „package: write“). `docker.sh up` und `update` laden das Image zum Commit, der gerade ausgecheckt ist; gibt es
keins (noch nicht gebaut, Dateien von Hand geändert, kein Netz), bauen sie wie bisher selbst. Rückweg, Sperre und Sicherung
bleiben gleich. Admin-Oberfläche und Java werden nur einmal gebaut (`--platform=$BUILDPLATFORM`), nur die letzte Stufe je
Prozessor. Eine Version (`scripts/release.sh 0.1.0`) ist ein zweiter Name am selben Image. Andere Registry (GitLab, GitHub):
`CAYU_IMAGE_REGISTRY` in `docker/.env` und beim Aufruf von `release.sh`. Probe: `scripts/install-test.sh start --clone` (Code von Codeberg mit `.git`, wie ein echter Server). Bei
`update` prüfen die Server nur noch die Basis, auf der core läuft (Java), nicht die Bau-Images (Node, JDK). Noch offen: Bau
durch Codeberg-CI statt von Hand, Signatur.

### 3. Alte Inhalte bleiben gültig

- **Seiteninhalte bekommen eine eigene Formatversion** (wie die Vorlagen): Wird ein Baustein geändert (Option
  umbenannt, Feld aufgeteilt), gibt es einen Umstellungsschritt, der beim Start alle Seiten umstellt — nie stilles
  Weglassen (siehe auch die Regel „Optionen umstellen“)
  - **Gebaut (04.11.2026):** Schritte stehen in `ContentSteps.STEPS` (`renameType`, `removeType`, `renameField`,
    `removeField`, `convertField`), die Version der Inhalte ist die Zahl der Schritte + 1. Nach Flyway stellt
    `ContentMigration` alle Blöcke um (`page`, `page_revision`, `page_template`) — in einer Transaktion, die Version
    steht in `content_format`; eine Datenbank einer neueren CaYu stoppt den Start. Danach warnt sie im Log vor Blöcken
    mit unbekanntem Typ. Website-Vorlagen tragen `contentVersion` und werden beim Lesen umgestellt, der Export trägt sie mit
  - **Vergessen geht nicht:** `ComponentCompatibilityTest` vergleicht die Bausteine mit `component-snapshot.json`;
    verschwindet ein Baustein oder Feld oder ändern sich seine Werte ohne Schritt, schlägt der Test fehl und schlägt den
    Schritt vor („renamed? → renameType(…)“). Neues trägt er selbst in den Schnappschuss ein (mit committen)
- Export- und Vorlagenformat bleiben versioniert; eine ältere Datei lässt sich immer in einer neueren Version öffnen
- Nach jedem Update wird die Website einmal neu erzeugt, damit neue Stile und Korrekturen ankommen
- **Von jeder Version direkt auf die neueste** — kein Zwang, Zwischenversionen einzuspielen

### 4. Automatische Updates und Benachrichtigung

- **Fehlerkorrekturen und Sicherheitsupdates** (`1.4.1` → `1.4.2`): auf Wunsch automatisch nachts, mit Sicherung und
  Rückweg wie oben — für Schulen ohne IT der Normalfall
- **Neue Funktionen und Hauptversionen**: nur nach Bestätigung durch eine Admin-Person
- In der Verwaltung: Hinweis „Neue Version verfügbar“ mit dem Änderungsprotokoll. Die Prüfung macht der Server, nicht
  der Browser der Besucher; abschaltbar, ohne Zähler und ohne Kennung der Installation (Datenschutz)
- Das Betriebssystem des Servers bekommt automatische Sicherheitsupdates (`scripts/secure-server.sh`, von `install.sh` angeboten)

### 5. Tests und Zusagen

- **Update-Test vor jeder Version**: eine Datenbank der vorigen Version (mit Demo- und Schul-Inhalten) laden, neue
  Version starten, alle Browser-Tests laufen lassen. So fällt eine kaputte Umstellung auf, bevor sie eine Schule trifft
- **Unterstützte Versionen**: die neueste Version und Sicherheitskorrekturen für die vorige noch [[X]] Monate
- Für den Betrieb vieler Websites (unser Hosting): **gestaffelt** — erst die eigenen Test-Installationen, dann ein
  kleiner Teil, dann alle; mit dem täglichen Prüf-Skript (Erreichbarkeit, Zertifikat, Sicherung, Fehler im Log)

## Reihenfolge

1. Vor Version 0.1: ~~Formatversion für Seiteninhalte~~ (04.11.), ~~Update-Ablauf mit Sicherung, Gesundheitsprüfung und
   Rückweg~~ (06.11.), fertige Images in einer Registry, Update-Test von der vorigen Version im Test-Lauf
2. Mit Version 0.1: Änderungsprotokoll, Regel „V1 wird nicht mehr geändert“
3. Danach: Hinweis in der Verwaltung, automatische Fehlerkorrekturen, gestaffeltes Ausrollen im Hosting

## Offene Fragen

- Wo liegen die Images und Versionen — Tendenz Codeberg (hängt an der Repo-Entscheidung und am Namen, siehe concept.md §8)
- Wie lange bekommt eine ältere Version Sicherheitskorrekturen?
- Automatische Fehlerkorrekturen ab Werk an oder aus?
