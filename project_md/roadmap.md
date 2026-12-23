# CaYu CMS — Roadmap

Stand: 2026-10-24, zuletzt abgehakt 2026-12-23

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
- [x] Komponenten-Format: Schema pro Komponente + Prüfung im Backend, fehlende Texte pro Ansicht
- [x] Komponenten Welle 1 (Kern + Hero, Öffnungszeiten, Kontakt-Box, Kontakt-Aufruf) — concept.md §9;
      Komponente „Formular“ kommt mit den Formularen (Phase 3)
- [x] Generator: Qute → `site/` (atomar über Releases + Symlink), Sitemap, robots.txt, 404, Sprachen
- [x] Erstes Theme „Klar“ auf Tokens (`services/themes/klar`), Handy-Menü ohne JS

## Phase 2 — Admin-Oberfläche

- [x] API für Website-Einstellungen, Startseite, Menüs (`/api/admin/settings/*`, `/api/admin/menus/*`)
- [x] Komponenten Welle 2a: Team, FAQ, Zitat/Bewertung, Galerie, Trennlinie/Abstand
- [x] Neueste Beiträge + Beitragsdatum + Übersicht `/blog/` pro Sprache
- [x] Video: eigene Datei (MP4/MOV/WebM bis 100 MB, Ortsdaten entfernt), Untertitel pro Sprache, Vorschaubild, Textfassung
- [x] Medien in Releases per Hardlink statt Kopie, Medien-Dateien gestreamt
- [x] Karte (Anfahrt): Kartenbild einmal vom Server aus OpenStreetMap, Route planen, Quellenangabe
- [x] Karte: Hinweis im Editor, wenn die Adresse nach dem Erstellen geändert wurde
- [x] Editor-Hinweis: Video ohne Untertitel
- [x] Beitragsübersicht `/blog/`: Sprachumschalter und hreflang zwischen den Sprachen
- [x] Seitenvorlagen: 5 mitgelieferte (Kontakt & Anfahrt, Leistungen, Team, Über uns, Häufige Fragen) + „Als Vorlage speichern“

- [x] admin-gui-Gerüst (Rollup, Router, i18n, design-system) — Aufbau wie Praxisflow
- [x] Seitenliste: Sprachen-Status, Veröffentlichen/Zurückziehen/Löschen, „Neue Seite“
- [x] E2E-Tests (Playwright): Admin, Website ohne fremde Ressourcen/JS, Barrierefreiheit (axe-core)
- [x] Editor direkt in der Seite (iframe, Sprachumschalter, fehlende Texte, Komponenten-Leiste, Seitenleiste, Autosave)
- [x] Komponenten per Drag & Drop verschieben (natives HTML-Drag-&-Drop, ohne Bibliothek; Tastatur weiter über ↑ ↓)
- [x] Versionen im Editor anzeigen und wiederherstellen (Speichern einer Person innerhalb von 10 Minuten = eine Version)
- [x] Medienverwaltung (Upload mit Magic-Bytes, neu kodieren, EXIF-Drehung, Versionen + srcset, Alt-Texte pro Sprache, Bildauswahl im Editor)
- [x] WebP-Ausgabe (libwebp über die Foreign Function API, `<picture>` mit JPEG/PNG als Rückfall)
- [x] Bildausschnitt für Team-Fotos: im Editor ziehen und zoomen, die Website bekommt den Ausschnitt als eigene Datei (Original bleibt)
- [ ] Bildausschnitt auch für Karten, Text und Bild, Hero — gleiches Modul (CropHandle.js), erst wenn gewünscht — #19
- [x] Menü + Footer (Oberfläche)
- [x] Einstellungen: Name, Startseite, Sprachen (de, en, tr, fr, es, it, pl), Leichte Sprache
- [x] Design-Einstellungen: 14 geprüfte Farbpaletten, 4 Navigations-Varianten, Ecken, Schrift, Logo
- [x] Fußzeile aus Bausteinen im Editor, Spalten wählbar, Entwurf + Veröffentlichen (#45; ersetzt die Varianten einfach / mehrspaltig)
- [x] Mitlaufender Kopf (nur große Bildschirme)
- [x] Knopf im Menü (ein Hauptpunkt als Knopf, z. B. „Termin anfragen“)
- [x] Kontaktleiste über dem Kopf — #24 (14.12.2026): im Design einschaltbar, Standard aus; Telefon, E-Mail, Link zu den Öffnungszeiten
- [x] Fünf weitere Stile: Elegant, Frisch, Klassisch, Minimal, Freundlich
- [x] Weitere lokale Schriften (OFL) zur Auswahl — #11 (14.12.2026): Lexend, Open Sans, Fira Sans, Merriweather

## Phase 3 — Sicherheit & Betrieb

- [x] Login mit Passkeys (WebAuthn), Einrichtungs-Code, Einladungen, Rollen ADMIN/EDITOR, Benutzerverwaltung, Admin-Token für Skripte
- [x] Notfallzugang (verlorener Passkey der einzigen Admin-Person) per Kommandozeile
- [x] Endpunkte ohne Zugriffsregel sind zu statt offen (`deny-unannotated-endpoints`); Test findet alle Endpunkte selbst
      und prüft 401/403, nur bekannte sind öffentlich
- [x] „Meine Anmeldung“: eigene Geräte sehen, selbst hinzufügen, verlorenes entfernen (nie das letzte); Admins sperren
      einzelne Geräte anderer; Hilfe für Rechner ohne Fingerabdruck; Anleitung `anleitung-anmeldung.md`
- [x] Erneute Passkey-Bestätigung bei seltenen, gefährlichen Aktionen (Personen, Rollen, Geräte, Export, Mail-Server,
      KI-Zugang, Formular-Empfänger und -Ziele), gilt 15 Minuten im selben Browser; bewusst nicht abschaltbar
- [x] Überall abmelden: Sitzungen tragen eine Generation (`app_user.session_generation`); „Auf allen anderen Geräten
      abmelden“ und jedes gesperrte Gerät zählen sie hoch → alte Sitzungen sofort ungültig (401); Anmeldung über
      `/api/auth/login` statt des Endpunkts der Erweiterung
- [x] Formulare MVP (concept.md §10): Formular-Editor, Feldtypen, Pflichtfelder, Empfänger pro Formular,
      Pflicht-Einwilligung, Mailversand, alle Backend-Prüfungen mit je eigenem Test
- [x] Spam-Schutz ohne Captcha-Dienst: Honeypot, Origin-Prüfung, Rate-Limit pro IP und Formular (ohne Zeitprüfung, s. §10)
- [x] Docker Compose: Caddy + core + PostgreSQL, Sicherheits-Header, Admin nur aus privaten Netzen (lokal getestet)
- [x] Ein-Befehl-Installation für Server (`scripts/install.sh`: HTTPS über Let's Encrypt, SMTP, Schlüssel, Admin-Zugriff schaltbar)
- [x] Mailserver der Formulare in der Verwaltung einstellbar (Passwort versiegelt, Test-Mail vor dem Speichern, ohne Neustart)
- [x] Formular an einen Endpunkt (Webhook, signiertes JSON) statt per Mail — antwortet er nicht, per Mail mit Hinweis
- [x] Installation auf einem echten Server ausprobieren (VPS mit Domain) — vorher geprobt mit `scripts/install-test.sh`
      (frischer „Server“ per Docker in Docker, 08.11.: läuft durch, Land Österreich, ohne Java auf dem Server);
      12.11.2026 auf netcup (Debian 13) → https://demo.cayu.de, seitdem mehrere Updates mit `docker.sh update`
- [x] `install.sh` bietet an, Docker einzurichten, wenn es fehlt (offizielles Skript, curl wird nachinstalliert; als
      normaler Benutzer über sudo und Gruppe docker) — auf Debian 12 geprobt (08.11.)
- [x] Zustand des Servers: `/q/health/ready` für Docker, Karte „Zustand des Servers“ im Admin (Datenbank, Platz,
      letzter Bau der Website) — auch während einer neuen Fassung (Bau im Speicher)
- [x] `docker.sh up` meldet einen gescheiterten Bau, statt mit dem alten Stand „läuft“ zu sagen
- [x] `install.sh` fragt das Land (Standard DE; Vorwahl, Verkehrsausscheidungsziffer, Adressform aus `countries.json`) und schlägt
  dessen Zeitzone vor (die des Servers, wenn sie dazugehört, sonst die erste aus `country-time-zones.json`); alles über
  Flyway-Platzhalter in die Land-Einstellung einer neuen Website (`CAYU_COUNTRY`, `CAYU_PHONE_CODE`, `CAYU_TRUNK_PREFIX` — „-“ = keine —,
  `CAYU_ADDRESS_ORDER`, `CAYU_TIME_ZONE`)
- [x] Server absichern (`scripts/secure-server.sh`, `install.sh` bietet es an): Sicherheits-Updates automatisch
      (`unattended-upgrades`, Neustart bei Bedarf um 4:30 nach der Sicherung), SSH nur mit Schlüssel, root nur mit Schlüssel —
      **nur wenn die laufende Sitzung selbst mit Schlüssel kam** (sonst Anleitung `ssh-copy-id`, nichts geändert);
      Log-Grenzen für Docker (`docker-compose.yml`, 3 × 10 MB); `fail2ban` (14.11.: 5 Fehlversuche in 10 Min. → 1 Std. gesperrt,
      bei Wiederholung länger bis 1 Woche, private Netze nie; liest das Journal von `ssh.service`, weil Debian 13 über
      `sshd-session` loggt). Anlass für fail2ban: ~21.000 Fehlversuche in 48 Std. auf der Demo, ohne Passwörter ungefährlich,
      aber Rauschen im Log. Bewusst weggelassen: Firewall (Docker öffnet seine Ports an
      `ufw` vorbei, offen sind ohnehin nur 22/80/443), root ganz verbieten
      (eigener Nutzer mit sudo = ein Schritt mehr für die Zielgruppe). Anlass: 9.600 Passwort-Versuche am ersten Tag der Demo
- [x] Warn-Mail über den eingestellten SMTP: Website von außen nicht erreichbar, HTTPS-Zertifikat läuft ab, Sicherung fehlt
      oder älter als 26 h, Platte fast voll (unter 2 GB / 10 %), dazu die bisherigen Prüfungen; Mail bei Neuem, bei Behobenem und
      täglich als Erinnerung; Empfänger unter E-Mail-Versand („Warnungen an“, leer = Hauptadresse). Nicht möglich: Server ganz
      aus — das bräuchte eine Prüfung von außen
- [x] CaYu-Updates automatisch — #25 (21.12.2026, siehe `update-strategie.md`): Fehlerkorrekturen nachts, neue Versionen auf Knopfdruck in der Verwaltung; bleibt von Hand: große OS-Upgrades,
      Docker selbst, auf Warnungen reagieren
- [x] CSP/Security-Header, E2E-Test „keine externen Ressourcen“ (Demo-Seiten und jede Komponente)
- [x] E2E-Barrierefreiheits-Check (axe-core) für Themes, Komponenten (alle 14 Farbpaletten), Admin samt Dialogen
- [x] Editor-Hilfen: Hinweis bei fehlendem Alt-Text und Überschriften-Sprüngen (Kontrast: nur geprüfte Paletten, alle per E2E getestet)
- [x] Alt-Text als echte Pflicht mit Option „dekoratives Bild“ (pro Verwendung; ohne Beschreibung geht die Sprache nicht online)
- [x] Protokoll im Admin anzeigen (audit_event, mit Namen auch nach dem Löschen; Autosave nur einmal pro Sitzung);
      seit 05.11. mit Suche, Filtern, Sortierung und Seiten
- [x] Protokoll: Einträge nach 365 Tagen automatisch löschen (DSGVO, enthält Personenbezug)

## Phase 4 — Umsteiger & Release

- [ ] **Dateien zum Herunterladen (Idee von Atanas, 16.11.) — vor den Pilotschulen im Dezember:** #1 — PDFs liegen schon in den
      Medien, lassen sich aber nirgends anbieten. 1) „Datei“ als Ziel im Link-Dialog (PDF aus den Medien, Link zeigt Art und
      Größe, z. B. „Elternbrief (PDF, 240 KB)“, Hinweis „Link auf ein PDF“ wie bisher, nichts blockiert); 2) Baustein „Downloads“
      (Liste mit Titel, Art, Größe) für die Schul-Vorlage. Nur PDF; auf die Website kommen nur verlinkte PDFs.
      Nicht verwechseln: die **PDF-Prüfung nach PDF/UA** steht im Förderantrag (Modul 2) und wird erst in der Förderung gebaut.
- [x] WordPress-Import (WXR): Seiten, Beiträge, Bilder mit Alt-Texten als Entwürfe, Bericht über Weggelassenes
- [x] WordPress-Import mit echten Exporten geprüft (08.11.: offizielle Theme-Testdaten, OceanWP-Demos, WordPress.com,
      Twenty Twenty-Five): wird eine eigene Vorlage („WordPress: <Name>“), die Website bleibt unberührt; Menüs
      (nav_menu_item und wp_navigation der Block-Themes), Links auf die alte Website → neue Adressen, Beitragslisten
      (wp:query) → „Neueste Beiträge“, Farbe aus wp_global_styles; behoben: https-Namensraum aktueller Exporte,
      base_blog_url, Text in eckigen Klammern, &amp;
- [ ] WordPress-Bilder von einer anderen Subdomain (files.wordpress.com) und über Weiterleitungen — #7 — Sicherheitsregel
      (SSRF), Yusuf entscheidet
- [x] Sicherung + Wiederherstellen (`docker.sh backup`/`restore`, nächtlich automatisch, die letzten 14)
- [x] Export im Admin (ZIP: content.json in offenem Format + Medien-Originale + LIESMICH.txt)
- [x] Import eines CaYu-Exports (Umzug ohne Server-Zugang, Teilen mit anderen, Grundlage für die parallele Fassung): ersetzt die Website unter den Ids des Exports, alles geprüft wie eine Eingabe, vorher Sicherung auf dem Server; Export mit Menü-Knopf, weiteren Empfängern, ohne KI-Schlüssel, frühere Versionen auf Wunsch (Format 4)
- [x] Neue Fassung ausprobieren (Website-Vorlagen): die Website online bleibt draußen stehen (Generator wartet) samt ihren Formularen (im Admin ausgeblendet), die Verwaltung beginnt leer (Vorlage oder leer); „Diese Fassung online stellen“ (alte als Sicherung) oder „Verwerfen und zurück“ (neue als eigene Vorlage, alte unter ihren Ids zurück); Medien, Personen, Seitenvorlagen gemeinsam
- [x] Formular-Builder wie in Praxisflow, mit Schritten, Hinweistexten und bedingten Feldern
- [x] Impressum-/Datenschutz-Vorlagen + „Erklärung zur Barrierefreiheit“ mit Feedback-Möglichkeit (Platzhalter [[…]] halten Seiten offline, bis sie ausgefüllt sind)
- [x] Website-Vorlagen: 5 Branchen (Praxis, Tierarzt, Handwerk, Verein, Café/Laden), vorher als ganze Website ansehen (auch Handy-Breite); online erst mit Impressum, Datenschutz und bestätigter Verantwortung
- [x] Eigene Website-Vorlagen: Website als Vorlage speichern, ansehen, übernehmen, löschen
- [x] Eigene Website-Vorlage aktualisieren (die Website merkt sich ihre Vorlage: aktualisieren oder als neue speichern)
- [x] Website-Vorlage bearbeiten: die Website wird zur Vorlage, der jetzige Stand vorher in seiner Vorlage bzw. als neue gesichert
- [x] Website-Vorlage als ZIP herunterladen und in einem anderen CaYu hochladen (Format-Version, geprüft wie Eingabe/Upload); WordPress-Import auf derselben Seite
- [x] Suche auf der Website über statischen Index (je Sprache, ohne JavaScript Liste aller Seiten)
- [x] Schalter „Suchmaschinen dürfen die Website finden“ (12.11.2026): aus → robots.txt `Disallow`, `noindex` in jeder Seite
- [x] 2 weitere Themes: „Sanft“ (warm) und „Solide“ (sachlich), Auswahl unter Design — alle mit allen Paletten geprüft
- [x] Breite der Website unter Design (13.11.2026): Normal / Breit / Sehr breit (Seite ≈ 1150 / 1450 / 1900 px, Fließtext mit) —
      Stufen statt Prozent, damit Zeilen lesbar bleiben; E2E misst alle 8 Stile bei großem und kleinem Fenster
- [x] Gebärdensprache (DGS) auf der Startseite — Pflicht für öffentliche Stellen (Gemeinden, Behörden; BITV 2.0 /
      Landesrecht, in Berlin BIKTG — Schulen/Kitas dort weitgehend ausgenommen, außer „wesentlichen Informationen“): z. B. Komponente „Video in Gebärdensprache“ mit Link im Kopf wie „Leichte Sprache“;
      Inhalt laut BITV: worum es auf der Website geht, wie man sich zurechtfindet, wo die Erklärung zur Barrierefreiheit steht
      → umgesetzt 02.11.2026: Seitenvorlage „Deutsche Gebärdensprache“ (offline bis Video da), Link „Gebärdensprache“ im
        Kopf jeder Seite und oben in der Erklärung zur Barrierefreiheit; offizielles DGS-Logo noch offen (Nutzungsrechte klären)
- [ ] Seite „Technische Prüfung“ — #12 (Admins, unter Barrierefreiheit): axe-core im Browser der Person über alle Seiten
      und Sprachen der Website, wie sie online sind — Bericht zum Herunterladen (Datum, Werkzeug, Seiten, Ergebnis),
      als Nachweis für Behörden bzw. Anlage zur Erklärung zur Barrierefreiheit; keine Prüfung beim Veröffentlichen
      (Inhalt prüft die Inhalts-Prüfung, Technik und Farben sind geprüft — eigene Farben schon beim Speichern)
- [ ] Selbstauskunft / Konformitätsbericht Barrierefreiheit — #13 (ACR nach EN 301 549, VPAT-Vorlage „INT“, selbst
      geschrieben, kostenlos): Website und Verwaltung, inkl. Kapitel 11.8 (Autorenwerkzeuge: Pflicht-Alt-Text,
      Überschriften-Hinweis, Untertitel-Hinweis, geprüfte Paletten, axe-E2E) — Nachweis für Schulen/Gemeinden,
      in README und Projektseite verlinken
- [ ] Vorlage Vertrag zur Auftragsverarbeitung (AVV, Art. 28 DSGVO) — #14 samt technisch-organisatorischer Maßnahmen —
      nötig, sobald CaYu für Schulen/Vereine gehostet wird (kein Code, Dokument)
- [x] Baustein „Termine“: Datum (auch mehrtägig), Uhrzeit, Ort, Hinweis; nach Zeit sortiert, Vergangenes verschwindet
      (Website wird jede Nacht neu erzeugt), im Editor bleibt es mit „Vorbei“ markiert
- [x] Termine über mehrere Tage: Uhrzeit steht an ihrem Tag („Fr., 6. November 2026, 18:00 – So., 8. November 2026, 14:00“),
      jeden Tag gleiche Zeit → in den Hinweis; Vorlagen-Daten ab dem Tag des Öffnens (`$date:+21:fri`, Vorlagen-Format 3)
- [x] Website-Vorlagen mit Leichter Sprache (`"easyLanguage": true`, Texte in `de-x-easy`, `easyTitle` je Seite)
- [x] Website-Vorlage „Schule“ — fertig (Start, Unsere Schule, Für Eltern, Schulessen, Termine mit allen Fällen,
      Anmeldung, Kontakt, zwei Elternbriefe als Beiträge, Start + Kontakt in Leichter Sprache, vier CC0-Fotos).
      Ursprünglich geplant: (allgemein, Berlin-Hinweise als Platzhalter): Impressum mit Schulträger („Bezirksamt … von Berlin, vertreten durch …“),
      Schulleitung + Stellvertretung, Kontakt des Datenschutzbeauftragten (Pflicht laut Datenschutzbrief der
      Schul-Datenschutzbeauftragten, Nov. 2022) als Platzhalter [[…]]; Bausteine für Termine, Ausfälle, Elternabende
      (= „wesentliche Informationen“, die nach BIKTG Bln § 4 auch bei Schulen barrierefrei sein müssen); passt zur AVV-Vorlage
- [x] Design der Vorlage „Praxis“ wie gute Arzt-Websites — #15 (Recherche 20.11.2026, gebaut 28.11.): Stil Sanft, Farbe `violet` (gedecktes
      Flieder statt Praxisblau), Hintergrund Weiß, Schrift `source` (Serifen-Überschriften)
- [x] WCAG 2.2 (axe-Tags `wcag22aa`) und 320 px Breite (WCAG 1.4.10) in die E2E-Tests, gefundene Fehler beheben
- [ ] BIK BITV-Test der Demo-Website — #16 (möglichst alle drei Stile) — kostet, spätestens bevor CaYu Gemeinden/Behörden
      angeboten wird; Ergebnis öffentlich verlinken
- [x] **Update-Strategie umsetzen** (vor v0.1, Yusuf 02.11.2026: „sonst gibt alles keinen Sinn“) — siehe
      `update-strategie.md`: ~~Formatversion für Seiteninhalte~~ (04.11.), ~~sicherer Update-Ablauf mit Sperre,
      Sicherung, Gesundheitsprüfung und automatischem Rückweg~~ (06.11., `scripts/update-test.sh`), abgebrochenes
      Update wird erkannt (28.11.), fertige Images statt Bauen auf dem Server — #17 (18.12.), signierte Versionen (23.12.)
- [x] Update-Test von der vorigen Version automatisch, jede Nacht (23.12.2026, `scripts/update-from-release-test.sh`)
- [ ] Zweiter Ablageort für die Images — #53
- [x] README, Installationsanleitung, öffentliches Repo (Codeberg, öffentlich seit 25.11.2026), `CONTRIBUTING.md` mit DCO,
      `SECURITY.md`, `CHANGELOG.md`, Ticket-Vorlagen; offene Aufgaben stehen seit 28.11.2026 als Tickets auf Codeberg
- [x] v0.1 veröffentlichen — #18 (18.12.2026; seit 23.12. läuft 0.3.0)

## Später

- [x] **Galerie: viele Bilder platzsparend** (Yusuf, 26.11.2026, gebaut 27.11.): neue Einstellung der Galerie „Anzeige“ — *alle* (wie heute),
      *2 Reihen + „Alle N Bilder zeigen“* (HTML `<details>`, ohne Skript) oder *eine Reihe zum Durchblättern* (CSS
      `scroll-snap`; Pfeile mit `::scroll-button`, wo der Browser es kann, sonst wischen/scrollen; benannter, mit Tab und
      Pfeiltasten bedienbarer Bereich; keine Bewegung bei `prefers-reduced-motion`). In `basis`, also für alle Stile; E2E mit
      axe. Ohne JavaScript auf der Website. Geschätzt 3–4 Stunden.

- [x] **Ohne Python** (Yusuf, 26.11.2026, erledigt 26.11.: Vorlagen-Format 8, Vorlage „demo“, JSON ist die Quelle): Python steckt heute in `scripts/demo.py` (Demo-Inhalte über die API),
      `scripts/site-templates.py` (erzeugt die `site.json` der Website-Vorlagen, nur für Entwickler) und je einer Zeile in
      `check-aborts.sh`/`update-test.sh` (JSON lesen). Plan: die Demo wird eine **Website-Vorlage** (zeigt jeden Baustein
      einmal, DE/EN/Leichte Sprache, mit Fotos und Video), `docker.sh demo` wendet sie mit einem `curl` an — keine doppelte
      Pflege mehr, E2E (`test-site.js`, `design-state.js`) darauf umstellen. `site-templates.py`: die Vorlagen direkt als JSON
      pflegen oder als Java-Test, der sie schreibt. Danach `python3` aus den Voraussetzungen der Installation streichen.

- [x] **Stil-Basis auslagern** (Yusuf, 25.11.2026, erledigt 26.11.): `services/themes/basis/` mit allen HTML-Vorlagen und
      dem ganzen gemeinsamen CSS, nicht wählbar; `klar` ein Stil wie die anderen (`"base": "basis"`, eigenes `theme.css`,
      jetzt mit Milchglas-Kopfzeile). Alle neun Stile pixelgleich geprüft. Bewusst **nicht**: das Aussehen von klar aus
      `basis` herausnehmen (Yusuf) — die anderen Stile bauen darauf auf; ein Stil ändert sich nur in seiner eigenen Datei
- [x] **Rollen als Tabelle, Benutzer ↔ Rolle m:n, mit Inhaber** — #2 (gebaut 07.12.2026 als V6; die Mail an alle Admins bei
      Änderung fehlt noch: Personen haben keine Mail-Adresse) (Yusuf, 23.11.2026, nach dem Antrag, mit der
      Sicherheits-Durchsicht): Tabelle `role` (fest von CaYu vorgegeben: ADMIN, EDITOR, OWNER — nicht in der
      Verwaltung anlegbar) + Zuordnung `user_role` (user_id, role_id), Spalte `app_user.role` entfällt; Migration V3
      übernimmt die vorhandenen Rollen (Demo, Kenan). **Inhaber** = Rolle OWNER zusätzlich zu ADMIN, genau einer
      (Regel in der Datenbank), standardmäßig wer CaYu eingerichtet hat: andere Admins können ihn nicht löschen, ihm
      ADMIN nicht nehmen, seine Passkeys nicht entfernen; übergeben nur durch ihn selbst; Notfall: Befehl auf dem
      Server (wie `docker.sh recovery`). Mail an alle Admins, wenn jemand Admin wird oder es nicht mehr ist. Später
      kann eine Zuordnung auf einen Bereich begrenzt werden („Rechte je Bereich“, Lücke aus der Ausschreibungs-Analyse)
- [x] **Rechte je Bereich** — #34 (gebaut 07.12.2026 als V7, Entscheidungen Yusuf): Bereich = Menüpunkt mit seinen
      Unterpunkten, festgemacht an der Seite (`user_area`), neue Unterseiten gehören automatisch dazu. Nur für die
      Redaktion; ohne Bereich die ganze Website. Neue Seiten nur im eigenen Bereich, als Unterpunkt im Menü; die Seite
      oben im Bereich bleibt. Medien: alle sehen und hochladen, nur eigene ändern/löschen (`media_uploader`). Menü,
      Einstellungen, Adressen, Seitenvorlagen, Beiträge bleiben verschlossen. Der Server prüft jede Anfrage (`AreaService`)
- [x] **Vier-Augen-Prinzip (Freigabe)** — #8 auf den m:n-Rollen (Yusuf, 23.11.2026, gebaut 08.12.; Admins dürfen auch eigene Änderungen veröffentlichen): ab Werk aus, ein
      Schalter unter Einstellungen. Ist er an, darf die Redaktion nur „Zur Freigabe geben“; veröffentlichen darf nur, wer
      die Rolle Freigabe (oder ADMIN) hat **und die Seite nicht selbst zuletzt geändert hat**; Mail an die Freigebenden,
      Ablehnen mit kurzem Grund, alles im Protokoll. Steht in fast jeder Ausschreibung (Analyse 23.11.)
- [x] Metadaten automatisch, ohne neue Felder — #9 (23.11.2026, gebaut 17.12.): **Vorschau beim Teilen** (Open Graph:
      Titel, Beschreibung, erstes Bild der Seite — Elternbriefe/Termine werden in Messenger-Gruppen geteilt) und
      **strukturierte Daten** (schema.org aus Adresse, Telefon, Öffnungszeiten, Terminen, Beiträgen; in Ausschreibungen
      gefordert). Eine Sitemap gibt es (`sitemap.xml`). Keywords bewusst nicht (von Suchmaschinen ignoriert)
- [x] Eigenes CSS für Fachleute — #20 (21.12.2026, `eigenes-css.md`): nur Admins, unter Design, beim Speichern geprüft (kein url()/@import/@font-face, bis 20 KB), eigene Datei nach dem Stil, Barrierefreiheit mit axe-core im Browser geprüft, Ausschalter; stabile Klassennamen dokumentiert
- [x] Editor-Hilfe (erledigt mit den Barrierefreiheits-Hinweisen, 01.11.): Hinweis bei nichtssagenden Linktexten („hier klicken“, „mehr“, „Link“, nackte URL) und bei mehreren gleichen Linktexten mit verschiedenen Zielen (WCAG 2.4.4) — wie die Hinweise zu Alt-Text/Überschriften, blockiert nicht
- [x] KI-Prüfung der Barrierefreiheit (02.11.2026): ab Werk aus, Admins schalten ein (Mistral/EU, Ollama/lokal, OpenAI,
      Anthropic, eigene Adresse — direkt per HTTP, ohne SDK), Schlüssel verschlüsselt, Fotos nur mit eigenem Häkchen;
      auf Knopfdruck je Seite (Übersicht, Editor, vor dem Veröffentlichen), Warnung vor dem Senden, Ergebnis als
      „KI“-Hinweise, nichts gespeichert
- [ ] **KI-Website-Assistent — #21 — großer Punkt (Yusuf, 02.11.2026):** „In 5 Minuten zur fertigen, barrierefreien Website“.
      Jemand sagt, was er beruflich macht und was er will — die KI baut daraus eine ganze Website als **Entwurf**.
      - Ablauf: wenige einfache Fragen (Was machen Sie? Wo? Für wen? Was ist wichtig? Wirkung ruhig/kräftig?) →
        KI erzeugt eine Website-Vorlage im vorhandenen Format (Seiten, Bausteine, Menü, Stil, Farbe, Schrift; auf Wunsch
        Fassung in Leichter Sprache) → **Vorschau der ganzen Website** (gibt es schon bei den Vorlagen) → übernehmen
        oder neu erzeugen → im Editor weiterarbeiten
      - Die KI wählt nur aus geprüften Bausteinen, Stilen und Farben; ihr Ergebnis wird geprüft wie jede Eingabe
        (Schema, Kontrast, Barrierefreiheits-Hinweise) — sie kann die Barrierefreiheit nicht kaputt machen
      - **Nichts erfinden:** Telefon, Öffnungszeiten, Jahreszahlen, Abschlüsse, Namen → Platzhalter [[…]]; solche
        Seiten gehen erst online, wenn ein Mensch sie ausgefüllt hat
      - Impressum, Datenschutz, Erklärung zur Barrierefreiheit **nie von der KI**, immer aus den Mustern
      - Fotos: eigene oder neutrale freie Fotos, keine KI-Bilder von „unserem Team“
      - Ab Werk aus; nur das, was die Person in die Fragen schreibt, geht an den gewählten Dienst (wie KI-Prüfung)
      - Baut auf: Website-Vorlagen-Format + Vorschau + Prüfung, KI-Anbindung der KI-Prüfung (Claude, Mistral, Ollama)
      - Aufwand geschätzt 1–2 Wochen; für Vereine, Praxen, Handwerk ein starkes Argument gegenüber Baukästen
- [ ] KI-Hilfe in der Verwaltung — #27 — (nach v0.1, entschieden 31.10.2026): **standardmäßig aus**, nur in der Verwaltung, nie
      auf der Website (bleibt statisch), Ergebnis immer nur **Entwurf**, den ein Mensch prüft; eigener API-Schlüssel
      oder EU-Anbieter/lokales Modell
      - Vor der Nutzung Hinweis: was an welchen Anbieter geht, „bitte keine Patienten-/Personendaten eingeben“
      - Kunde entscheidet und verantwortet die Inhalte: KI-Texte erst online nach bestätigter Verantwortung (wie bei
        den Website-Vorlagen), Platzhalter [[…]] bleiben, bis ein Mensch sie ausfüllt
      - Stellt unser Hosting den KI-Zugang: AVV mit dem KI-Anbieter, an die Kunden weitergeben; eigener Schlüssel →
        Kunde selbst verantwortlich
      1. **Design vorschlagen** (zuerst): aus einer kurzen Beschreibung („Hausarztpraxis, ruhig, freundlich“) Stil,
         Palette, Schrift, Hintergrund, Menü-Variante wählen — nur aus den geprüften Optionen, Barrierefreiheit bleibt
         sicher; Farbe aus dem Logo ableiten geht auch ganz ohne KI (lokal)
      2. Website aus Beschreibung → eigener großer Punkt „KI-Website-Assistent“ (oben)
      3. Vorschlag in Leichter Sprache für einen Text (Entwurf)
- [x] Land der Website (04.11.2026, 42ea0c0, d79f658): regelt **nur die Darstellung** — Telefon (Vorwahl), Adresse
      (PLZ vor/nach Ort), Datum und Uhrzeit aus Sprache und Land; Auswahl aus einer Liste mit Suche. Recht,
      Pflicht-Seiten, Gebärdensprache und Erklärung sind Sache der Leute, Vorlagen schlagen nur vor (der Plan „Recht
      je Land“ wurde gebaut und bewusst zurückgenommen, 63ad4aa)
- [x] Menü mit drei Ebenen (04.11.2026, aa7f915, ccfc08e, 5161165): Daten und API, zweite Tab-Reihe und Brotkrumen
      auf der Website, Verwaltung
- [ ] Idee: Website auf billigen Webspace veröffentlichen — #22 — CaYu läuft auf dem eigenen PC/Mac (Docker), Knopf
      „Auf Webspace veröffentlichen“ lädt nur die fertigen statischen Dateien hoch (SFTP/FTP); Webspace braucht kein
      PHP/keine Datenbank, nichts zu hacken. **Offen: Formulare** (einziger dynamischer Teil, `/api/form/*` braucht das
      Backend online). Java/Docker laufen auf Webspace nicht (dort meist nur PHP). Mögliche Lösung: **zentraler
      Formular-Dienst** auf unserem Server für alle Webspace-Kunden — Formular-Teil von core als eigener kleiner Dienst
      (Quarkus, evtl. native): Formular-ID je Kunde, nur eingetragene Domains, Prüfung/Spam-Schutz/Mail/Webhook wie in
      core, speichert nichts; AVV nötig; als bezahlter Dienst; Open Source → auch selbst betreibbar; evtl. derselbe
      Dienst wie das „Relay“ der Terminbuchungs-Idee. Bearbeiten nur von diesem PC, Backups lokal
- [x] Offener Feed — #10 (17.12.2026): Neuigkeiten als Atom, Termine als iCal, als statische Dateien, damit andere Dienste
      Inhalte einer Website abholen können
- [ ] Idee (niedrige Priorität, 23.12.2026): Lese-Schnittstelle für Inhalte — andere Programme (App, Bildschirm vor Ort)
      holen Inhalte als JSON ab, ohne etwas ändern zu können. Zwei getrennte Wege: **öffentlich** — JSON-Dateien, beim
      Veröffentlichen erzeugt, ohne Login, nur was ohnehin auf der Website steht; **nur für Partner** — eigene Adresse
      im Backend, nur lesen, ein Token je Partner, einzeln sperrbar, nur freigegebene Inhalte. Nicht über `/api/admin/*`
      (Schreibrechte, Entwürfe, internes Format). Mit Format-Version und Beschreibung der Felder. Erst, wenn ein Kunde
      es verlangt
- [ ] Formular-Endpunkt mit Client-Zertifikat (mTLS) anmelden — #23 — erst, wenn jemand es braucht (Banken, Behörden, große Praxis-Systeme)
- Formulare: Eingänge speichern (mit automatischem Löschen), Datei-Upload
- Optional, standardmäßig aus: Login über LDAP/AD/SAML (OIDC gibt es seit 16.12.2026 — #33)

- Vorschau-Links (Entwurf für Personen ohne Login)
- Baustein „Terminbuchung“ für Praxen (Buchung über Praxisflow, Konzept: `../Praxisflow/project_md/konzept-terminbuchung.md`)
- Erweiterungen in Sandbox
