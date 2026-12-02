# Ideen aus Roq (ab Januar 2027)

Stand: 02.12.2026. Quelle: https://github.com/quarkiverse/quarkus-roq (Apache-2.0, Quarkiverse, Wartung ia3andy),
Website https://iamroq.dev/.

## Was Roq ist

Generator für statische Websites auf Quarkus + Qute — gleiche Basis wie CaYu, aber für Entwickler: Inhalte als
Markdown/AsciiDoc im Git, Bauen in CI, Hochladen auf GitHub Pages/Netlify. Keine Verwaltung mit Login, Rollen,
Formularen, Mail, Sicherungen, Updates. Kein Konkurrent für unsere Zielgruppe, eher Bestätigung der Technik.

## Lizenz

Apache-2.0 → darf in CaYu (AGPL) übernommen werden: Lizenz- und Urheberhinweis der übernommenen Dateien behalten,
in einer NOTICE/THIRD-PARTY-Liste aufführen. Umgekehrt (CaYu-Code in Roq) geht nicht.

## Der Editor (`roq-editor`)

- Läuft nur im Quarkus-Dev-Modus (Dev-UI), nicht im Betrieb → kein Ersatz für unsere Verwaltung.
- Technik: Lit + Vaadin-Dialoge (wie wir) + **Tiptap** (ProseMirror) mit Markdown, Bild, Link, Tabelle,
  Bubble-Menü, Drag-Handle, Slash-Menü („/“ für neuen Block), Raw-Block.
- Speichert Markdown-Dateien mit Frontmatter; Git-Sync (Commit/Push aus dem Editor) mit Konflikt-Dialog.
- KI-Widget (`ai-prompt-widget.js`) über `quarkus-assistant-dev`.
- Barrierefreiheit: kaum `aria-`/`role` im Code → nicht als Vorbild für WCAG.

## Was wir uns ab Januar anschauen könnten

| Idee | Wo in Roq | Nutzen für CaYu | Ticket |
|---|---|---|---|
| Slash-Menü „/“ und Bubble-Menü im Fließtext | `roq-editor/.../visual-editor/extensions/slash-*.js`, `bubble-menu.js` | Schneller Bausteine/Formatierung wählen | neu |
| Suche ohne Server (Lunr) | `roq-plugin/lunr` | Suche auf der statischen Website, ohne dynamischen Code (passt zu Leitplanke 2) | neu |
| Vorschaubild für Social Media (OG-Card) | `roq-plugin/og-card` | erzeugtes Teilen-Bild je Seite | zu #28 Social Media |
| Inhaltsverzeichnis | `roq-plugin/toc` | lange Seiten (Schule, Verein) | neu |
| QR-Code | `roq-plugin/qrcode` | z. B. für Aushang in Praxis/Schule | neu |
| KI-Hilfe im Editor | `ai-prompt-widget.js` | Vergleich für #27 KI-Hilfe | #27 |
| Konflikt-Dialog beim Speichern | `conflict-dialog.js`, `sync-manager.js` | zwei Personen bearbeiten dieselbe Seite | neu |

Vorgehen: je Idee erst mit Yusuf besprechen, dann Ticket auf Codeberg; Ideen übernehmen statt Abhängigkeiten
(keine Fremd-Plugins im Kern), bei kopiertem Code Lizenzhinweis.
