# CaYu CMS — Konzept

Stand: 2026-10-23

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
| Tausende Themes unterschiedlicher Qualität | 3–5 gute Vorlagen, anpassbar über Design-Tokens (Logo, Farben, Schrift) |

### Bewusst weggelassen

- Plugin- und Theme-Marktplatz
- Kommentare, Shop, Foren, Mitgliederbereiche
- Multisite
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
9. **Import aus WordPress** (WXR-Export) — stärkstes Argument für Umsteiger
10. **Backup/Export** mit einem Klick (Inhalte + Medien als Archiv)
11. **Login mit Passkeys**, Rollen: Admin, Redakteur

Später (nach MVP): Mehrsprachigkeit, Revisionen/Vorschau-Links, Termine/Öffnungszeiten-Block,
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
  - Daher vor externen Beiträgen: CLA einführen (hält Wechsel/Dual-Licensing offen)
- Mögliches Geschäftsmodell später: gehostete Variante, Einrichtung/Umzug als Dienstleistung, Support

## 8. Offene Entscheidungen

- [x] Lizenz → AGPL-3.0
- [ ] Name/Marke auf Verfügbarkeit prüfen (GitHub, DPMA/EUIPO, Domain)
- [x] Datenbank → PostgreSQL (wie Praxisflow; Hibernate Reactive kann kein H2/SQLite produktiv, läuft als Container in Docker Compose mit)
- [x] Login → Passkeys direkt in Quarkus, kein Keycloak
- [ ] Editor-Datenformat (eigenes Block-JSON, siehe architecture.md)
