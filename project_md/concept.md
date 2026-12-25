# CaYu CMS — Konzept

Stand: 2026-10-23, ergänzt 2026-11-08 (§5 Stand, §8 Name, §13 neue Fassung und Umzug)

## 1. Idee in einem Satz

**Die Website, um die man sich nicht kümmern muss.** Ein schlankes, sicheres Open-Source-CMS, mit dem
kleine Organisationen eine schöne, schnelle, DSGVO-konforme Website pflegen — ohne Plugins, ohne
Sicherheitsupdates-Stress, ohne Technikwissen.

## 2. Warum? (Problem)

WordPress betreibt einen großen Teil des Webs, bringt für kleine Websites aber viel Ballast mit:

- **Sicherheit**: Der Großteil der Lücken steckt in Plugins und Themes. Jede Seite wird bei jedem Aufruf
  dynamisch (PHP + Datenbank) gebaut → große Angriffsfläche. `/wp-admin` wird ständig per Brute-Force angegriffen.
- **Pflegeaufwand**: Kern-, Plugin- und Theme-Updates, sonst wird es gefährlich. Updates brechen Seiten.
- **Komplexität**: Für Kontaktformular, SEO, Caching, Sicherheit, Cookie-Banner braucht man je ein Plugin.
- **Datenschutz**: Google Fonts, externe Skripte, Tracking — oft unbemerkt durch Themes/Plugins.

Wichtig: Das Problem ist nicht „PHP“, sondern die **Architektur** (dynamisch + offene Plugins).
CaYu CMS wird deshalb nicht mit „Java statt PHP“ beworben, sondern mit **„sicher durch Architektur“**.

## 3. Zielgruppe

- Arztpraxen, Therapeuten, Kanzleien
- Handwerker, kleine Läden, Restaurants
- Vereine, Gemeinden, kleine Organisationen
- Agenturen/Freelancer, die solche Seiten für Kunden betreuen und wenig Wartungsaufwand wollen

**Nicht** die Zielgruppe: Shops, Communities, große Portale, Entwickler, die alles selbst programmieren wollen.

## 4. Abgrenzung: weniger, aber besser

| WordPress | CaYu CMS |
|---|---|
| Jede Seite wird bei jedem Aufruf dynamisch gebaut | Seiten werden beim Speichern **statisch erzeugt** — öffentlich nur HTML-Dateien |
| Plugins für alles (Hauptquelle der Lücken) | Wichtige Funktionen **eingebaut und geprüft**, keine Fremd-Plugins im Kern |
| Öffentliche Seite braucht ständig Updates | Öffentliche Seite hat keinen ausführbaren Code → nichts zu patchen |
| Login mit Passwort unter bekannter URL | **Passkeys**, Admin optional nur intern/VPN erreichbar |
| Webspace, DB, FTP, Caching-, Security-Plugin | **Ein Docker-Befehl** inkl. HTTPS |
| DSGVO über Plugins | **Ab Werk**: keine externen Ressourcen, cookie-frei, Impressum-/Datenschutz-Vorlagen |
| Barrierefreiheit über Plugins/Themes, oft lückenhaft | **Ab Werk** WCAG 2.1 AA / BITV 2.0, Editor hilft (Alt-Text, Überschriften, Kontrast) |
| Tausende Themes unterschiedlicher Qualität | 3–5 gute Vorlagen, anpassbar über Design-Tokens (Logo, Farben, Schrift) |

### Bewusst weggelassen

- Plugin- und Theme-Marktplatz
- Kommentare, Shop, Foren, Mitgliederbereiche
- Multisite — bewusst: eine Installation = eine Website. Viele Websites (Dienst für Schulen, Vereine, Gemeinden,
  Schulträger mit mehreren Schulen) = viele Installationen, verwaltet z. B. mit Kubernetes. So bleiben Daten
  getrennt, Export/Umzug einfach, und ein Fehler trifft nur eine Website (entschieden 12.11.2026)
- Eigene Template-Programmierung durch Endnutzer

## 5. MVP-Umfang

1. **Seiten** und **Beiträge/News**
2. **Block-Editor**: Text, Überschrift, Bild, Galerie, Button, Spalten, Karte (ohne Google), Kontaktformular
3. **Medien**: Upload, automatisch verkleinert, WebP, Alt-Texte
4. **Navigation**: Menü + Footer
5. **Design**: Logo, Farben, Schrift (Tokens), 3 Vorlagen
6. **SEO-Basics**: Titel, Beschreibung, saubere URLs, Sitemap, robots.txt
7. **Kontaktformular → E-Mail** (einziger dynamischer öffentlicher Endpunkt, mit Spam-Schutz ohne Captcha-Dienst)
8. **Rechtliches**: Impressum- und Datenschutz-Vorlagen
9. **Import aus WordPress** (WXR-Export) — stärkstes Argument für Umsteiger; seit 2026-11-08: wird eine eigene Vorlage,
   die Website bleibt unberührt (siehe §13)
10. **Backup/Export** mit einem Klick (Inhalte + Medien als Archiv) — und **Import** desselben Formats (2026-11-08)
11. **Login mit Passkeys**, Rollen: Admin, Redakteur

Später (nach MVP): Vorschau-Links, Termine/Öffnungszeiten-Block,
Erweiterungen in Sandbox.

## 6. Was von Praxisflow übernommen wird

| Praxisflow | CaYu CMS |
|---|---|
| Form Builder (Sortable.js, JSON-Schema-Rendering) | Grundlage für den Block-Editor |
| design-system (M3-Tokens) | Basis für Vorlagen/Themes |
| White-Label (Logo/Farben pro Praxis) | Design-Einstellungen der Website |
| i18n DE/EN/TR | Admin-Oberfläche mehrsprachig, später mehrsprachige Seiten |
| Docker + Caddy + Let's Encrypt (deSEC) | Ein-Befehl-Installation mit HTTPS |
| Playwright-E2E | Tests für Editor und erzeugte Seiten |
| Gradle/buildSrc/Konventionen | identisch |

Keycloak wird **nicht** übernommen — zu schwer für „schlank“. Login direkt in Quarkus (WebAuthn/Passkeys),
Notfallzugang per Einmal-Link (Mail oder Kommandozeile). Entschieden 2026-10-23.

## 7. Open Source

- Öffentliches Repo (GitHub), Name **CaYu CMS**
- Lizenz: **AGPL-3.0** (entschieden 2026-10-23, Datei `LICENSE`)
  - Hoster/Anbieter müssen Änderungen zurückgeben; schützt vor „Cloud-Abgreifen“
  - Nutzer und Website-Inhalte sind nicht betroffen
  - Wechsel zu Apache-2.0 später möglich, solange Yusuf alleiniger Urheber ist (Rückweg nicht möglich)
  - Beiträge von außen: **DCO** statt CLA (entschieden 2026-11-04, siehe `CONTRIBUTING.md`) — jeder Commit trägt
    `Signed-off-by:`. CaYu soll helfen, nicht Geld verdienen; die AGPL passt dazu dauerhaft. Folge: ein späterer
    Wechsel der Lizenz braucht die Zustimmung aller Beitragenden
- Mögliches Geschäftsmodell später: gehostete Variante, Einrichtung/Umzug als Dienstleistung, Support

## 8. Offene Entscheidungen

- [x] Lizenz → AGPL-3.0
- [x] Beiträge → DCO statt CLA (2026-11-04)
- [ ] Name/Marke prüfen (DPMA/EUIPO, Domain) — „CaYu“ ist bis dahin ein Arbeitstitel; das Repo wird öffentlich,
      wenn der Name geklärt ist (Details in den privaten Unterlagen)
- [x] Datenbank → PostgreSQL (wie Praxisflow; Hibernate Reactive kann kein H2/SQLite produktiv, läuft als Container in Docker Compose mit)
- [x] Login → Passkeys direkt in Quarkus, kein Keycloak
- [x] Editor-Datenformat → eigenes Block-JSON, siehe architecture.md
- [x] Seitenbau → siehe §9
- [x] Formulare → siehe §10
- [x] Anforderungen öffentliche Hand (Kern/optional) → siehe §11
- [x] Mehrsprachigkeit + Leichte Sprache → eine Seite, Sprache als Ansicht, siehe §12

## 9. Seitenbau (entschieden 2026-10-23)

**Ablauf für den Nutzer**

1. **Website-Design zuerst** (einmal, jederzeit änderbar): Navigation in vier Varianten — oben (Logo links,
   Menü rechts; Standard), oben zentriert, seitlich links, immer Hamburger —, Footer (Bausteine im Editor, seit #45),
   Logo, Farben, Schrift. Mobil immer automatisch Hamburger-Menü. Jede Variante wird auf Desktop und Handy
   getestet.
2. **Seite anlegen**: Titel, Adresse, „im Menü anzeigen“; Auswahl **leere Seite oder Seitenvorlage**
   (z. B. Kontakt, Team) mit Beispieltexten als Startpunkt — danach frei bearbeitbar.
   **Eigene Vorlagen** schon im MVP: „diese Seite als Vorlage speichern“.
3. **Komponenten setzen**. Komponenten werden **untereinander gestapelt**, Spalten nur **innerhalb** einer
   Komponente — kein freies Platzieren, damit die Seite auf dem Handy nie kaputtgeht.

**Komponenten im MVP (19, in zwei Wellen)**

| Welle | Komponenten |
|---|---|
| 1 | Kern: Überschrift, Text, Bild, Text+Bild, Kacheln, Button, Formular — dazu Hero, Öffnungszeiten, Kontakt-Box, Kontakt-Aufruf |
| 2 | Team, FAQ (`<details>`, ohne JS), Galerie, Zitat/Bewertung, Trennlinie/Abstand, Neueste Beiträge, Landkarte (Anfahrt), Video |

- **Video**: nur selbst hochgeladen (kein YouTube), mit Untertitel-Datei (`.vtt`) für Barrierefreiheit;
  Medien-Upload erlaubt dafür Videos mit Größenlimit.
- **Landkarte**: keine eingebettete Fremdkarte. Der Server erzeugt beim Speichern einmal ein Kartenbild aus
  OpenStreetMap (mit Quellenangabe) + Link „Route planen“ — Besucher laden nichts von fremden Servern. Entschieden 2026-10-24: Dieser
  einmalige Abruf durch den Server ist in Ordnung.
- **Galerie**: Vergrößern per kleinem Skript, funktioniert auch ohne (Link aufs Bild).

**Bearbeiten direkt in der Seite**

- Der Editor sieht aus wie die echte Website (gleiches Theme, Header, Footer).
- Text anklicken und tippen (nur fett/kursiv/Link), Bild anklicken → Medienauswahl,
  beim Darüberfahren Leiste für Verschieben/Variante/Löschen.
- Header anklicken öffnet Menü- bzw. Design-Einstellungen; der Footer wird im Editor selbst bearbeitet (global, nicht pro Seite).
- Unsichtbares (SEO-Titel/-Beschreibung) in kleinem Seiten-Einstellungsfenster; FAQ im Editor aufgeklappt;
  Platzhalter für leere Felder; strenger Filter beim Einfügen (z. B. aus Word).

**Technik**

- Pro Komponente **ein** Qute-Template + Daten-Schema + CSS. Website = reines HTML ohne JS.
- Editor: dieselbe Ausgabe mit Markierungen (`data-cayu-field="…"`) im `iframe` mit echtem Theme-CSS;
  ein kleines Editor-Skript macht die Stellen bearbeitbar. Beim Hinzufügen/Variantenwechsel rendert der
  Server nur diese Komponente neu.
- Keine Web Components für Seiten-Komponenten (sonst alles doppelt in JS und Qute). Web Components nur
  in der Admin-Oberfläche (Seitenliste, Medien, Einstellungen).
- Rahmen in `site_setting` (z. B. `layout = {"nav": "top", "footer": "simple"}`),
  Seite = Liste von Komponenten in `content`.
- **Themes**: Es gibt Kern-Komponenten, die jedes Theme unterstützen muss (z. B. Überschrift, Text, Bild,
  Text+Bild, Kacheln, Button, Formular). Ein Theme darf zusätzlich eigene Komponenten mitbringen. Beim
  Theme-Wechsel bleibt der Inhalt unbekannter Komponenten gespeichert, sie werden aber nicht angezeigt;
  der Editor warnt („3 Seiten nutzen Komponenten, die das neue Theme nicht kennt“).
- **Seitenvorlagen** (mitgeliefert und eigene) = gespeicherte Liste von Komponenten mit Beispielinhalt.

**Anpassen in drei Stufen**

| Stufe | Für wen | Was |
|---|---|---|
| Design-Einstellungen | alle | Farben, Schrift, Ecken, Abstände → Tokens |
| Varianten pro Komponente | alle | Hintergrund, Ausrichtung, Spaltenzahl |
| Eigenes CSS | nur Profis, unter „Erweitert“ | feste, dokumentierte Klassennamen; `@import`/externe `url()` gesperrt |

## 10. Formulare (entschieden 2026-10-23)

Nutzer sollen eigene Formulare bauen können (Terminanfrage, Mitgliedsantrag,
Rückrufwunsch …) — Basis ist der Form Builder aus Praxisflow, mit mehr Möglichkeiten.

**Einbindung**

- Eigener Formular-Editor (Feldliste mit Einstellungen, wie Praxisflow); auf der Seite als
  Komponente „Formular“.
- Website: reines HTML aus dem Generator, Browser-Validierung über HTML-Attribute, kein JS nötig.
- Absenden an den einzigen öffentlichen Endpunkt `POST /api/form/{formId}`.

**Ausbaustufen**

| Funktion | Stufe |
|---|---|
| Feldtypen Text, E-Mail, Telefon, Auswahl, Datum, Zahl, Checkbox; Pflichtfelder | MVP |
| Pflicht-Einwilligung mit Link zum Datenschutz (automatisch) | MVP |
| Empfänger pro Formular | MVP |
| Spam-Schutz ohne Captcha-Dienst (Honeypot, Zeitprüfung, Rate-Limit) | MVP |
| Bedingte Felder (kleines Skript, funktioniert auch ohne) | später |
| Mehrere Schritte | später |
| Eingänge speichern (Liste im Admin, CSV-Export), nur mit automatischem Löschen nach X Tagen | später |
| Datei-Upload von Besuchern | ganz zum Schluss, nur bei echtem Bedarf |
| Bestätigungsmail an Absender — nur fester Text, ohne Eingaben | optional |

Bewusst nicht: Berechnungen, Zahlungen, Umfragen mit Auswertung.

**Prüfungen im Backend — alles, was vom Browser kommt, ist nicht vertrauenswürdig**

1. **Vor dem Lesen**: Größenlimit der Anfrage (z. B. 256 KB ohne Upload), nur `POST`, nur erlaubte Content-Types,
   `Origin` = eigene Domain.
2. **Formular**: Formular-ID existiert und ist veröffentlicht; dann Rate-Limit pro Absender (IPv6 je /64), Gesamtlimit
   pro Formular und für die ganze Website (erfundene IDs zählen nicht und füllen den Zähler nicht); unbekannte Felder → ablehnen.
3. **Spam**: Honeypot leer; Bots bekommen trotzdem „Danke“. *Umgesetzt ohne Zeitprüfung* (2026-10-23): Seiten
   sind statisch und oft Tage alt erzeugt — ohne JavaScript weiß der Server nicht, wann die Seite geladen wurde.
   Stattdessen: Honeypot + Rate-Limit + `Origin`-Prüfung + strenge Feldprüfung.
4. **Jedes Feld gegen das Schema**: Pflicht, Typ/Format, Maximallänge, Auswahlwert nur aus erlaubten
   Optionen, Einwilligung gesetzt, bedingte Felder serverseitig auswerten (versteckt = leer),
   Steuerzeichen entfernen, Unicode normalisieren, nie HTML interpretieren.
5. **Weiterverarbeitung**: keine Zeilenumbrüche in Betreff/Reply-To (Header-Injection); Mail als
   Text oder sauber escaptes HTML; Empfänger nur aus der Admin-Einstellung, nie aus der Anfrage
   (kein Spam-Relay); Bestätigungsmail nur mit festem Text.
6. **Antwort/Protokoll**: Fehlermeldungen pro Feld ohne Interna; Log nur „Formular, angenommen/
   abgelehnt, Grund“ — nie Inhalte.

**Bei Datei-Upload zusätzlich**: nur Bilder/PDF per Magic-Bytes, Größenlimit pro Datei und gesamt,
Bilder neu kodieren, PDF nie öffnen, nie öffentlich ablegen, nur als Mail-Anhang weitergeben und löschen.

**Tests**: Jede Prüfung bekommt einen eigenen Test, der sie gezielt zu umgehen versucht.

## 11. Anforderungen der öffentlichen Hand (entschieden 2026-10-23)

Kein Vertrieb an Behörden geplant — aber CaYu soll deren Anforderungen erfüllen
(Qualitätsmaßstab; Behörden können es z. B. über openCode.de selbst einsetzen).
Barrierefreiheit ist Leitplanke 6 in CLAUDE.md.

**Fest im Kern (für alle)**

- Barrierefreiheit WCAG 2.1 AA / BITV 2.0 in Themes, Komponenten, Formularen, Admin
- Editor-Hilfen: Alt-Text-Pflicht, Warnung bei Überschriften-Sprüngen und schwachem Kontrast
- Seitenvorlage „Erklärung zur Barrierefreiheit“ (wie Impressum/Datenschutz) mit Feedback-Möglichkeit
- Versionen einer Seite mit Wiederherstellen
- Protokoll: wer hat wann was geändert/veröffentlicht (nur Ereignisse, keine Inhalte)
- Suche auf der Website über statischen Index
- Sprache pro Seite (`lang`) und Leichte Sprache — umgesetzt als Ansichten, siehe §12

**Optional, standardmäßig aus**

- Freigabe nach Vier-Augen-Prinzip (Status „In Prüfung“)
- Login über LDAP/Active Directory/SAML zusätzlich zu Passkeys
- Feinere Rollen (z. B. nur ein Bereich bearbeitbar)

**Jetzt schon angelegt, damit es später einfach wird**: `page.language`, `page_revision`, `audit_event`
(siehe architecture.md). Seitenstatus als Text gespeichert → „In Prüfung“ später ohne Umbau.

## 12. Mehrsprachigkeit und Leichte Sprache (entschieden 2026-10-23)

**Eine Seite, Sprache ist nur eine Ansicht** — gleiches Prinzip auf der Website und im Editor:

- Einstellungen: Website-Sprachen auswählen (z. B. Deutsch = Standard, Englisch); Schalter
  „Leichte Sprache anbieten“ (Standard: aus).
- Website: Sprachumschalter in der Navigation, führt zur selben Seite in der anderen Sprache.
  Knopf „Leichte Sprache“ in der Kopfzeile (nur auf Seiten, die eine Fassung haben), zurück über
  „Normale Sprache“.
- Editor: derselbe Umschalter, z. B. `DE | DE Leicht | EN`; man sieht dieselbe Seite und füllt die Texte
  der gewählten Ansicht direkt aus. Fehlende Übersetzungen sind sichtbar markiert.
- Aufbau (Komponenten, Bilder, Reihenfolge) gibt es nur einmal — Texte, Titel, Beschreibung pro Ansicht,
  Adresse pro Sprache. Menü-Beschriftungen ebenfalls pro Ansicht.
- Pro Komponente: „zeigen in: normal / leicht / beide“ — so kann die Fassung in Leichter Sprache
  Abschnitte weglassen oder zusätzliche Erklärungen bekommen.
- Eine Seite erscheint in einer Ansicht erst, wenn sie dort übersetzt ist (kein Halb-deutsch-halb-englisch).
- Leichte Sprache ist technisch eine **Variante einer Sprache** (`de-x-easy`), HTML bleibt `lang="de"`.
  Dasselbe Prinzip trägt später auch „Easy Read“ für Englisch.
- Jede Ansicht ist eine eigene statische Seite (z. B. `/leichte-sprache/leistungen/`) — kein JavaScript,
  funktioniert mit jedem Screenreader, wird von Suchmaschinen gefunden.
- Gleiches Prinzip wie bei den Formularen in Praxisflow (Texte pro Sprache, gleiche Struktur).

## 13. Neue Fassung, Export/Import, Umzug (entschieden 2026-11-08)

- **Neue Fassung ausprobieren:** Die Website online wird als Export beiseitegelegt, ihre Formulare bleiben (im Admin
  ausgeblendet) und nehmen weiter Anfragen an; der Generator schreibt so lange nichts hinaus. Die Verwaltung beginnt
  leer (Vorlage oder leer). „Online stellen“ (alte Website als Sicherung) oder „Verwerfen und zurück“ (neue als
  eigene Vorlage, alte unter ihren Ids zurück). Nur eine Fassung zur Zeit — zwei versteht jeder, fünf nicht.
- **Export/Import:** offenes Format mit Versionsnummer; Import ersetzt die Website unter den Ids des Exports, alles
  geprüft wie eine Eingabe, vorher automatische Sicherung auf dem Server. Personen, Passkeys, Mailserver, KI und Land
  bleiben. Frühere Versionen nur auf Wunsch (können bewusst Gelöschtes enthalten).
- **WordPress:** wird eine eigene Vorlage („WordPress: <Name>“), die Website bleibt unberührt — die Leute sehen sie
  sich an und probieren sie als neue Fassung aus. Menüs (klassisch und Block-Themes), Links, Beitragslisten, Farbe.
  Nacharbeiten gehört dazu („die Leute müssen auch ein bisschen arbeiten“).
