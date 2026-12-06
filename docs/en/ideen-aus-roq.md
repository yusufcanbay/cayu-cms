> English translation of [project_md/ideen-aus-roq.md](../../project_md/ideen-aus-roq.md). The German original is authoritative.

# Ideas from Roq (from January 2027)

As of: 02.12.2026. Source: https://github.com/quarkiverse/quarkus-roq (Apache-2.0, Quarkiverse, maintained by ia3andy),
website https://iamroq.dev/.

## What Roq is

A static site generator on Quarkus + Qute — same basis as CaYu, but for developers: content as
Markdown/AsciiDoc in Git, built in CI, uploaded to GitHub Pages/Netlify. No admin area with login, roles,
forms, mail, backups, updates. Not a competitor for our target group, rather a confirmation of the technology.

## License

Apache-2.0 → may be adopted into CaYu (AGPL): keep the license and copyright notice of adopted files,
list them in a NOTICE/THIRD-PARTY list. The reverse (CaYu code in Roq) is not possible.

## The editor (`roq-editor`)

- Runs only in Quarkus dev mode (Dev UI), not in production → no replacement for our admin area.
- Technology: Lit + Vaadin dialogs (like us) + **Tiptap** (ProseMirror) with Markdown, image, link, table,
  bubble menu, drag handle, slash menu ("/" for a new block), raw block.
- Saves Markdown files with front matter; Git sync (commit/push from the editor) with a conflict dialog.
- AI widget (`ai-prompt-widget.js`) via `quarkus-assistant-dev`.
- Accessibility: hardly any `aria-`/`role` in the code → not a model for WCAG.

## What we could look at from January

| Idea | Where in Roq | Benefit for CaYu | Ticket |
|---|---|---|---|
| Slash menu "/" and bubble menu in running text | `roq-editor/.../visual-editor/extensions/slash-*.js`, `bubble-menu.js` | choose components/formatting faster | new |
| Search without a server (Lunr) | `roq-plugin/lunr` | search on the static website without dynamic code (fits guardrail 2) | new |
| Social media preview image (OG card) | `roq-plugin/og-card` | generated share image per page | to #28 Social Media |
| Table of contents | `roq-plugin/toc` | long pages (school, club) | new |
| QR code | `roq-plugin/qrcode` | e.g. for notices in a practice/school | new |
| AI help in the editor | `ai-prompt-widget.js` | comparison for #27 AI help | #27 |
| Conflict dialog when saving | `conflict-dialog.js`, `sync-manager.js` | two people edit the same page | new |

Approach: discuss each idea with Yusuf first, then a ticket on Codeberg; adopt ideas rather than dependencies
(no third-party plugins in the core), license notice for copied code.
