> English translation of [project_md/architecture.md](../../project_md/architecture.md). The German original is authoritative.

# CaYu CMS — Architecture

As of: 2026-10-23 (DB: PostgreSQL, login: passkeys — decided)

## Overview

```
                 Internet
                    │
               ┌────▼────┐
               │  Caddy  │  HTTPS (Let's Encrypt), serves static pages
               └┬───────┬┘
   /*  (static) │       │ /admin/*, /api/admin/*  (optionally internal/VPN only)
                 │       │ /api/form/*            (contact form, rate-limited)
                 │       │ /api/registration/*    (registration for dates, rate-limited)
        ┌────────▼──┐  ┌─▼──────────────────────┐
        │ site/     │◄─┤ core (Quarkus, :8090)  │
        │ (HTML,CSS,│  │ Content API, media,    │
        │  images)  │  │ generator, login, mail │
        └───────────┘  └─┬──────────────────────┘
                         │
                    ┌────▼─────┐
                    │PostgreSQL│
                    └──────────┘
```

**Core principle:** The public website consists only of files in the `site/` folder (more precisely `site/current`, see Generator). `core` rewrites them
on publishing. If `core` goes down, the website stays online.

## Services

### services/core (Quarkus)

A single service — deliberately not split into microservices.

| Package | Purpose |
|---|---|
| `content` | Pages, posts, blocks (draft / published) |
| `media` | Upload, check (magic bytes), re-encoding, versions for `srcset`, alt texts per language |
| `navigation` | Menu, footer |
| `setting` | Website settings as key/value (`site_setting`) |
| `design` | Logo, colors, font, chosen template → generates the website's `tokens.css` |
| `publish` | Generator: renders all pages with Qute into `site/`, sitemap, robots.txt |
| `form` | Forms (admin), public endpoint `POST /api/form/{id}` → mail, all checks from concept.md §10 |
| `mail` | Mail server for forms: configurable in the admin (`/api/admin/settings/mail`, admins only), otherwise the installation's (`CAYU_SMTP_*`) |
| `auth` | Login with passkeys (WebAuthn), invitations, roles ADMIN/EDITOR, admin token for scripts |
| `wordpress` | WordPress WXR import: becomes a website template of its own (pages, posts, media, menus, color) |
| `export` | Export and import of the whole website (`content.json` + media), backups before replacing (`SiteBackups`) |
| `version` | New version: the online website set aside (`ParkedSite`), the new one in the admin; put online / go back |
| `audit` | Log: who changed/published what and when |
| `health` | Server status: database, website and media folders (writable, ≥ 100 MB free) — `/q/health/ready` for Docker (server-internal only), `GET /api/admin/health` for the admin (admins only) |

Technology as in Praxisflow: Hibernate Reactive + Panache, Mutiny, Flyway (`V1__init.sql`, since demo data new steps
`V2` … `V4`), MapStruct, UUIDs via uuid-creator.

### services/admin-gui (Vanilla JS + Rollup)

- Structure like the Praxisflow admin-gui: Vaadin Router, web components `<cayu-*>` on `BaseElement` (lit-html),
  i18n with lit-translate (`src/lang/de.js`, `en.js` — language of the admin, independent of the
  website languages), design-system (`tokens.css`, `components.css`), layout/navigation/tables from Praxisflow.
- Rollup writes to `core/src/main/resources/META-INF/resources/admin/` (build artifact, not in Git);
  core serves it under `/admin/`, `AdminSpaFallbackResource` answers router paths with `index.html`.
- Domain folders like the bridge-gui (`admin-gui-umbau.md`): `domains/<area>/boundary` (view and events only),
  `control` (server calls with `store.dispatch`, `createAsyncThunk`) and `entity` (slice with Redux Toolkit in
  `src/store/Store.js` + pure functions with a Vitest test); at most 400 lines per file (`fileSize.test.js`).
- Page list (`/admin/pages`) with language status, publish/unpublish/delete, "New page" („Neue Seite“) dialog
  (address from the title, "show in main menu" („im Hauptmenü anzeigen“)).
- **Menu** (`/admin/menu`): only the main menu (the footer is built in the editor), entries with a page or link, label per language
  (Easy Language falls back to its language), order with ↑ ↓, save per menu.
- **Sub-items** (main menu only, up to three levels): → makes an entry a sub-item of the main item above it, ← turns it back
  into a main item; a main item moves together with its sub-items (`MenuModel.js`, unit tests). Sub-pages are also created
  when creating a page ("In main menu: as sub-item of …" („Im Hauptmenü: als Unterpunkt von …“)).
- **Menu in the editor**: A menu item (main, sub, footer) in the preview opens its page in the editor. Only the
  menu item of the open page is editable (dashed; admins only): on the right labels, position, sub-items
  (sort, remove, attach an existing page, create a new sub-page) — every change is saved
  immediately (`MenuEntryPanel.js`). Arrow and menu button also open in the preview. For this, links carry
  `data-cayu-page` in the editor, menus `data-cayu-menu`.
- **Settings** (`/admin/settings`): name, home page, main language, further languages, Easy Language.
- **Editor** (`/admin/pages/:id`):
  - `GET /api/admin/pages/{id}/preview?view=` renders the draft with the real theme plus markers
    (`EditMarks`: `data-cayu-block`, `data-cayu-field="items[1].title"`), empty fields are rendered as well.
    Publicly, `EditMarks.OFF` renders none of this. Theme CSS, fonts and media are served by
    `/api/admin/preview/assets|media/*` (allowed files only).
  - `GET /api/admin/pages/{id}/preview/website?view=` shows the same draft without markers, the way the website will
    show it (mode `AS_ON_WEBSITE`) — for the preview under "Design", which has no editor around it (otherwise it would show
    empty fields, e.g. a card link without text). `POST` to the same address with a design (ADMIN only) shows it with that design without
    saving it: checked as when saving, its stylesheets are kept briefly in memory by `PreviewDesigns` (found by `?v=`).
  - The preview is a `srcdoc` iframe (same origin, no script in the iframe); `FrameEditor` makes
    texts editable (`contenteditable`, pasting plain text only), adds a toolbar per component
    (↑ ↓ settings insert delete) and marks missing texts; `editor-frame.css` only in the editor.
  - `EditorModel` (no DOM, with unit tests): read/write fields by path, translatable values per view.
  - Sidebar from the schema: everything not typed into the page (links, times, choices,
    list entries, appearance, "Show in" („Zeigen in“)) and page settings (title, description, address, languages).
  - The draft is saved automatically (sequentially, local content is kept — typing is never disturbed);
    structural changes save and reload the preview. Publishing reports which languages went
    online and which still need texts.
- Block editor based on the form-builder principle (Sortable.js, blocks as JSON)
- Live preview: the admin renders the page via `core` with the same template as the generator

### services/themes

- A theme = folder `services/themes/<id>/` with `theme.json` and `theme.css` (tokens only), plus own templates where
  needed (`layout.html`, `search.html`, `registration.html`, `blocks/<component>.html`, `footer/*.html`); all themes
  are listed in `services/themes/index.json` (`ThemeRegistry`).
- **`basis`**: brings every template and the shared CSS (layout, menu, forms, focus, contrast, widths), cannot be
  chosen (`"selectable": false`). The nine styles (Klar, Sanft, Solide, Elegant, Frisch, Klassisch, Minimal, Freundlich,
  Amtlich) build on it and today only bring their own `theme.css`.
- **Building on another theme**: `"base": "basis"` in `theme.json` — the theme then only brings what is different.
  Missing templates come from the base theme, `assets/theme.css` = CSS of the base + own CSS. One level only.
  Independent of the style there is only `core/src/main/resources/templates/site/sitemap.xml` (looks the same in every style).
- The build copies templates to `templates/themes/<id>/`, CSS to `site-assets/themes/<id>/` and
  `index.json`/`theme.json` to `themes/` in core.
- Selection under **Design** (`design.theme`, default `klar`; an unknown or non-selectable theme is rejected or → `klar`).
- **Widths**: only `basis` sets `--cayu-page-width` (page, 72rem) and `--cayu-text-width` (body text, forms, FAQ, 48rem);
  all themes build on it. Under Design, "Website width" („Breite der Website“, `design.width`): `normal`, `wide` (90rem / 54rem),
  `wider` (120rem / 60rem) as class `cayu-width-…` on `<body>` — always "at most", small screens stay the same;
  body text grows less than the page (long lines are hard to read).
- No JavaScript in themes, except small helpers reviewed within the project (e.g. gallery). The mobile menu
  works without JS via `<details>`. Sub-items of the main menu: at the top only the main items; when you are in a section
  with sub-pages (main item or one of its sub-pages), its pages appear as tabs below the header
  (`<nav class="cayu-subnav" aria-label="Untermenü …">`, first tab "Overview" („Übersicht“) = the main item, like M3 tabs,
  horizontally swipeable). The main item above the current page gets `cayu-nav__link--section`; side navigation
  (no tabs there) and the mobile menu show the sub-items indented.
- All themes follow the **logic of Material 3** (as on m3.material.io): areas stand out through tonal surfaces instead
  of lines (cards/FAQ = `surface-container-low`, no borders); color comes in containers — background
  "Main color" („Hauptfarbe“) = primary container, "Accent" („Akzent“) = tertiary container, both as rounded cards; the current
  menu item is a pill in the secondary container (plus bold); buttons: filled (primary) for the most important, tonal
  (secondary container) for the next; large, light headings. On a card, muted texts take its
  text color, cards take the lightest surface.
- **Icons** (field kind `icon`: cards, button `icon`, hero and call to action `buttonIcon`; menu items `menu_item.icon` — in the button before the text,
  the text there is in `.cayu-button__label` so it stays editable in the editor): 237 selected Tabler Icons in 11 groups, General and Health first (MIT,
  `design-system/icons/site-icons.json` = `{groups, icons}`,
  generated by `scripts/generate-site-icons.mjs` — only drawing elements and geometry are taken over). Only the
  name is stored (checked against the list), the website gets the SVG inline (`aria-hidden`, decoration — the title
  says what it is about) in the round secondary container as in M3. Admin: selection dialog with search (name and search terms such as "Kontakt" in the
  admin language and the English name), group headings and a grid of named buttons (arrow keys); list via
  `GET /api/admin/components/icons`. Brands are only included where buttons need them (`whatsapp`). New icons: add names in the script and in `lang/*.js`, never remove
  existing ones (stored names).
- **Hero with background image** (option `imageStyle: cover`): the image fills the hero, overlaid with a darkening of 62 % of the
  scrim color (black) — so light text is WCAG AA even on a white photo. Size `coverSize`: `full` (full
  width, ~85 % of the window height, large heading; default) or `tile` (card). `textWidth: half` keeps the text on half the width
  from 64rem on (default `full`), so the other half of the photo stays free. Motion `motion`: `zoom`, `pan`,
  `none` — pure CSS, once for 5 seconds (WCAG 2.2.2, no pause button needed), none with "reduce motion".
  With the list `slides` (up to 7 more, i.e. 8 images — each one is loaded) the images alternate: ~6 s each, 1 s
  cross-fade, gentle zoom (with `none` only cross-fade), endless — hence a "Pause slideshow" („Bildwechsel anhalten“) button (checkbox,
  works via CSS `:has(:checked)` without JavaScript). The CSS counts the images itself (`:has(> picture:nth-of-type(n):last-of-type)`,
  cycle n × 6 s, image k starts at (k−1) × 6 s − 1 s). "Reduce motion": only the first image, no button. In the
  editor the images stand still (the first one); the others are chosen in the list on the right.
  Options `hideHeading`, `hideText`, `hideButton` (e.g. hero with images only): the heading is only visually
  hidden (`cayu-visually-hidden`, stays h1 for screen readers and search engines), text and button are dropped; in the
  editor all three appear faded (`cayu-hero__part--hidden`) so they can be switched back on.
- **Klar** (calm, tonal), **Sanft** (warm: tinted page, serif headings from the system, raised cards
  with shadow, accent in the secondary container) and **Solide** (matter-of-fact: dark header and footer = M3 inverse surface,
  straight edges, bars in the main color); Sanft and Solide build on Klar and consist of CSS only.
- E2E checks every theme with each of the 16 colors in both color moods and all components (axe, also mobile with
  the menu open).

### services/design-system

Taken over from Praxisflow (M3 tokens, components, Roboto locally, flags). Used for the admin-gui and as the
basis of the templates.

## Data model

```
Page            id, type(PAGE|POST), status(DRAFT|PUBLISHED), content(jsonb), publishedContent(jsonb), publishedAt
PageTranslation pageId, language, slug, title, description, publishedTitle, publishedDescription
                — one row per view: "de", "en", "de-x-easy" (Easy Language, without its own slug)
PageRevision    id, pageId, reason(SAVED|PUBLISHED|RESTORED), translations(jsonb), content(jsonb), userId, dateCreated
Media           id, fileName, mimeType, sizeBytes, width, height, altTexts(jsonb per view), variants(jsonb)
MenuItem        id, menu(MAIN|FOOTER), labels(jsonb per view), pageId|url (exactly one, DB check), icon, position,
                parentId (sub-item; API: flat list with sub=true; ON DELETE SET NULL → becomes main item)
SiteSetting     key, value(jsonb)        → site, homePage, design, mail (mail server, password sealed), …
User            id, name, email, role
Passkey         id, userId, credentialId, publicKey, signCount
AuditEvent      id, action, entityType, entityId, label, userId, occurredAt — events only, no content; label = name at the time
```

All tables with mutable data additionally have `date_created`, `date_modified`, `version`
(optimistic locking). `userId` in PageRevision/AuditEvent references `app_user` (stays as null on removal).

### Views (languages + Easy Language) — concept.md §12

- Key of a view: language (`de`, `en`, `pt-BR`) or its Easy Language variant
  (`de-x-easy`, valid BCP 47, HTML stays `lang="de"`). Helper: `common.Languages`.
- Website languages in `site = {"name", "defaultLanguage", "languages": [...], "easyLanguages": [...]}`.
  Without a setting: German only. Only languages with website texts can be switched on (`Languages.SUPPORTED`:
  de, en, tr, fr, es, it, pl — each `messages/site_<language>.properties`); Easy Language only for de and en.
  Right-to-left languages (e.g. Arabic) first need `dir="rtl"` in the theme.
- When a language is switched off, pages keep their texts in it (they stay editable), they just no longer
  appear on the website; new views can only be created in enabled languages.
- The structure (`content` = `{"blocks": [...]}`) exists once; texts in blocks per view:
  `"text": {"de": "...", "en": "...", "de-x-easy": "..."}`. Block field `show` = `all|normal|easy`.
- Title/description per view in `page_translation` (draft + published); address (`slug`)
  per language — Easy Language uses the address of its language.
- Publishing freezes structure + texts of all views. Only these take effect live without republishing:
  changing the address and removing a view (the generator then runs immediately).
- Addresses are unique per type and language (checked in `PageService`).

### Content API `/api/admin/pages`

| Method | Path | Purpose |
|---|---|---|
| GET | `?type=PAGE\|POST` | List without content |
| GET / PUT / DELETE | `/{id}` | Read page / save draft (with `version`) / delete |
| POST | `/` | Create page (`translations` per view, content empty by default) |
| POST | `/{id}/publish`, `/{id}/unpublish` | publish / unpublish (draft stays) |
| GET | `/{id}/linked-from` | Pages linking to this page (notice before deleting) |
| GET | `/{id}/preview?view=…` | Draft of a view as HTML for the editor (real theme + edit marks) |
| GET | `/{id}/preview/website?view=…` | Draft as the website will show it (preview beside the own CSS) |
| POST | `/{id}/preview/website?view=…` | the same with a design that is only tried out (preview under Design) |
| GET | `/{id}/revisions`, `/{id}/revisions/{rid}` | Revisions |
| GET | `/{id}/revisions/{rid}/preview` | A revision as HTML |
| POST | `/{id}/revisions/{rid}/restore` | Restore a revision into the draft |

- Every change writes a revision (`page_revision`) and an `audit_event` in the same transaction. Saves
  by one person within 10 minutes end up in the same revision and appear only once in the log (autosave).
- Log in the admin (`/admin/audit`, admins only): newest first, paged via `?before=<id>` (ids are
  time-ordered). `AuditRetention` deletes entries older than 365 days daily (GDPR — the log names people).
- Concurrent saving (pages, forms): `version` does not match → `409 {"code": "versionConflict"}`. The webhook of a form is saved
  on its own, in a table of its own (`form_webhook`, V3), and so is no change of the form.
- Errors as `{"code": "…"}` (stable keys, translated in the admin-gui), e.g. `page.slugTaken`,
  `page.content.invalid`, `page.languageNotEnabled`, `page.easyWithoutLanguage`.
- Content is checked strictly: only `{"blocks": [...]}`, a block only `type`/`id`/`data`, IDs unique,
  max. 200 blocks; `data`/options of each block against the schema of its component (`ComponentValidator`, see below).
- Signed in only: `@RolesAllowed` ADMIN and EDITOR (sign-in see below). Images and style files of the preview are served by
  `/api/admin/preview/assets/…` and `/api/admin/preview/media/{id}/{name}`.

### Generator (`publish`)

- On every publish/unpublish/delete (and when saving a published page) rebuilds the
  **complete** website — fast for small websites and always consistent (menu, links, sitemap).
  Manually: `POST /api/admin/site/generate`.
- **Also rebuilt without changes** (`SiteStartup`): on **every start** (a new installation has no website yet,
  after an update new templates and scripts must reach the published pages) and **as soon as a new day
  begins** in the website's time zone (a date comparison every minute, `SiteStartup.newDay`). The time zone belongs
  to the country (Settings → Country, stored in the setting `country`); a new website gets the country and zone of the
  installation (`install.sh` asks for the country, `CAYU_COUNTRY` … `CAYU_TIME_ZONE` → Flyway placeholders in `V1__init.sql`); after that
  only the admin changes it.
  `SiteClock` keeps it in memory and is the only place for "today". Reason for the rebuild: the website is pure HTML and does not know the
  day — only a rebuild makes past events disappear from the "Events" („Termine“) component. Takes milliseconds;
  unchanged media are not rewritten.
- **Atomic**: writes to `<cayu.site.dir>/releases/<id>/`, then switches the symlink `current` in one
  step. Caddy serves `<cayu.site.dir>/current`. The last 3 releases are kept.
- **Addresses**: default language under `/<slug>/`, other languages under `/<language>/<slug>/`, Easy
  Language under `<language-prefix>/leichte-sprache/<slug>/` (segment from `site_<language>.properties`),
  posts under `…/blog/<slug>/`, home page under `/` or `/<language>/`. Blocked as page addresses
  (`SitePaths.reservedForPages()`): the website's sections (`blog`, `search`, `form`), what Caddy serves outside
  (`assets`, `media`, `admin`, `api`, `q`), every language code and every Easy Language path.
- **Per view** a separate static page; a view only appears when it is published.
  Language switcher (only languages in which the page exists), "Easy Language" / "Standard
  Language" button („Leichte Sprache“ / „Normale Sprache“), `hreflang` + `x-default` between real language versions, menu per view.
- **Output**: `index.html` per page, `404.html`, `sitemap.xml`, `robots.txt`, `assets/` (tokens + local
  fonts from the design-system, `site.css`).
- **Frame for other pages** (`assets/frame-<language>.json`, `SiteFrame`, format 1): for programs that write their own
  pages under the same domain and should look like the website. Per language (not Easy Language): `format`, `lang`,
  `siteName`, `htmlClasses`, `bodyClasses`, `stylesheets`, `scripts`, `header` (with "Skip to content" before it),
  `footer` as finished HTML. Nothing is marked as the current page; the links of the language menu are placeholders
  `{{lang-href:<language>}}`, which the program replaces with its own pages. It puts its `<main>` in between.
  Off by default (Settings → "Frame for other programs", setting `frame`, `FrameSettings`): CaYu runs as usual without
  such a program and then writes no frame files; switching makes the website again.
- **Legal texts for the program** (`assets/legal-<language>.json`, `SiteLegal`, format 1): only with the frame switched
  on; in the same card one page each can be chosen for terms, withdrawal, privacy. Per language `format`, `lang`, then
  `terms` and `withdrawal` with `href`, `title`, `text`, and `privacy` with `href`, `title` only. `text` is the content
  (`<main>`) of the page just made, as plain text: paragraphs separated by a blank line, headings on their own line,
  list items with "- ", links with the address in brackets — e.g. for the order mail of a shop. No page chosen, or not
  published in that language → the entry is missing.
- **Other programs next to CaYu** (`docker/extensions/`, not in git, `extension/`): CaYu knows none of them. Their install
  script puts `*.caddy` (read by the Caddyfile with `import extensions/*.caddy`, own path, own CSP inside its `handle`) and
  `docker-compose.*.yml` (added by `scripts/docker.sh` with `-f`) there. Only while the frame is on: entries in the side bar for
  admins from `CAYU_EXTENSIONS` (`Name|/path/`, split by `;`, only paths of the same website, `GET /api/admin/extensions`) and
  `GET /api/auth/check` for Caddy's `forward_auth` (200 with `X-Cayu-User`, `X-Cayu-Name` UTF-8 percent-encoded, `X-Cayu-Roles`;
  401 without a session; 404 while the frame is off; 404 from outside through Caddy).
- **Blocks of extension programs** (`ExtensionBlocks`, `ExtensionContent`, `ExtensionHtml`): only while the frame is on. A program
  names itself in `CAYU_EXTENSION_BLOCKS` (`Name|http://host:port/path/`, an address in the Docker network), its secret lies in
  `/run/secrets/extension-<name>` and is sent as `X-Cayu-Extension-Secret`. CaYu asks `<address>blocks` (the description, kept for a
  minute; only field kinds without CaYu ids, so no media, forms, pages; every field with a `label` per language, every choice with
  labels — else the block is left out) and offers each block as a type of its own
  `extension:<name>:<key>` in the editor (group "Extensions", `GET /api/admin/extension-blocks`). On save checked against the
  description, without an answer only by shape. Required fields still empty keep the page from being published, as with CaYu's own blocks — not while the program does not answer. Before the website (and the preview) is built, CaYu asks `<address>render` per block and
  language (`{"block", "language", "values"}`, at most 4 at once, 5 s, 1 MB) and cleans the HTML: headings, text, lists, links, pictures
  only of the same website (path with `/`), classes only `cayu-…`, nothing that runs. If the program does not answer, only its block is
  missing. Site templates leave such blocks out; the export (backup) keeps them.
  When the program publishes a change, it calls `POST /api/extensions/<name>/stale` with its secret (only inside the Docker network,
  Caddy answers 404 from outside): CaYu builds the website again at once if a published page shows one of its blocks — nobody has to
  press anything in CaYu as well. Frame off, unknown name or wrong secret → 404.
  Links in the header of the website (`ExtensionLinks`): while building, CaYu also asks `<address>site` (`[{"name": {"de": …},
  "href": "/shop/", "icon": "shopping-bag"}]`, at most 2 per program, only paths of the same website, icon from the website icons) and
  shows them beside "Search" — e.g. "Shop". If the program does not answer, there is no link.
- **Search engines** (Settings → Website, `site.searchEngines`, missing = yes): off → `robots.txt` with `Disallow: /` and
  `<meta name="robots" content="noindex">` in every page, e.g. while a website is under construction (also the demo).
- **Accessibility in the layout**: `lang`, "Skip to content" („Zum Inhalt springen“), landmarks, `aria-current`, visible focus.
- **Security**: everything escaped; blocks per type via `services/themes/basis/blocks/<type>.html` (the style can have its own), unknown or
  faulty blocks are skipped (a broken block never takes down the website); menu links only
  `http(s)`, `mailto`, `tel` or relative paths.
- **Website texts** (e.g. "Skip to content") per language in `messages/site_<language>.properties`.
- **Settings**: `site` (see Views), `homePage = {"pageId"}` in `site_setting`.
- Configuration: `cayu.site.dir`, `cayu.site.base-url` (for canonical and sitemap).
- Layout and the `heading`/`text` blocks are **preliminary** — theme "Klar" and components follow.

### Component format (`component`)

A block on a page:

```json
{ "type": "heading", "id": "b7", "show": "all", "data": { "text": { "de": "…", "en": "…" }, "level": 2 },
  "options": { "background": "accent" } }
```

Every component has a **schema** `components/<type>.json` (list in `components/index.json`) and a
Qute template `services/themes/basis/blocks/<type>.html` (the style can have its own). The schema describes `fields` (content → `data`) and
`options` (design variants → `options`):

| Field property | Meaning |
|---|---|
| `kind` | `text`, `multiline`, `richtext`, `number`, `boolean`, `choice`, `url`, `email`, `phone`, `time`, `date`, `media`, `list` |
| `translatable` | Value per view: `{"de": …, "en": …, "de-x-easy": …}` |
| `required` | must be filled before a view can be published |
| `maxLength`, `min`, `max`, `choices`, `fields` (for `list`), `default` | Limits, choices, sub-fields, default value |

- **Saving**: strict check against the schema — unknown fields/types, wrong values, languages
  that are not enabled → `400 {"code": "block.…", "details": {"blockId", "field"}}`.
  `richtext` is cleaned via an allowlist (OWASP: `p br strong em b i ul ol li a[href]`, links only
  http(s)/mailto/tel, `rel="noopener"`). Empty values are removed. Required fields do **not** block
  saving — a draft may be unfinished.
- **Missing texts**: `PageDto.views.<view>.missing` lists `{blockId, field}` per view (e.g.
  `cards[1].title`). Easy Language may use the text of its language.
- **Publishing**: only complete views go online, incomplete ones are taken offline;
  if none is complete → `400 page.incomplete`.
- **Theme change**: a block of unknown type is only accepted if it was saved unchanged;
  the generator skips it.
- **Rendering**: fields/options get their `default` values, `richtext` is cleaned once more and output via
  `.raw` — everything else is escaped. Translatable values in the template: `{data.text.or('').tr(view)}`.
- `GET /api/admin/components` returns all schemas for the editor.
- `GET /api/admin/editor/{id}` returns everything the editor needs for a page in one answer (#47): page, website,
  pages, components, icons, forms, media, addresses, events, review, AI — the footer only for admins. Each part as its
  own endpoint (same rights, areas via `@InArea`), always read fresh, no cache. Reason: on a server further away each
  request costs the way there and back (before 26 per page switch, now 7).
- Wave 1 available: `heading`, `text`, `image`, `text-image`, `cards`, `button`, `hero`, `opening-hours`,
  `contact-box`, `call-to-action`, `form`.
- **Website addresses** (`address`, setting `addresses = {"list": [{id, name, street, postalCode, city, phone,
  email}]}`): typed once, shown by every contact box — changed once, changed everywhere, online immediately
  (`/api/admin/addresses`, also for editors). The first one is the main address: the footer shows it, as does every
  contact box that names none (field kind `address`; a deleted one counts as none). The contact box picks the
  address in the page panel or creates a new one, below it all fields of the address; under "Design" the
  presentation (`standard`, `plain` like text lines for the imprint, `buttons` to call/write), what it
  hides (`hideName` …) and the background. An address is only deleted if no page shows it
  (draft or online). Content of version 1 had the address in every box: `ContentSteps` (1 → 2,
  `MoveToAddress`) creates them as addresses — identical ones only once, what was online first (that is what the footer showed).
- **QR code of the contact box** (#48, option `showQr` under "Design", off = as before): the shown address as a QR code
  (SVG, dark on its own white with a quiet zone; a button opens it large in a window without script) and next to it always the button "As a file" (a small form, so both are the same kind of button; above them "Add the contact to your address book:") — whoever reads
  the website on the phone cannot scan their own screen. On publishing, `ContactCards` writes per shown card
  `/vcard/<name>.vcf` (vCard 3.0 per RFC 2426 — Android reads no 4.0) and `/vcard/<name>.svg`; the name is 16 hex
  digits of the card's SHA-256, so two pages showing the same address with different hours get two cards; without
  such a box there are none. Content: name (else the website's name), postal address, phone in international form,
  email, the website's address and, as `NOTE`, the opening hours (RFC 2426 has no field for them): from the first
  `opening-hours` block of the same page, without one those of the footer (only if it shows `footer-hours`), else
  none — in the page's language, day names and times like the block ("Opening hours: Monday 8:00 AM–12:00 PM; …"),
  without its note. The `.vcf` always has them; the QR code only while the card has at most 412 bytes (QR version 15,
  error correction M — still easy to scan in the window), otherwise the short form if it fits (short day names
  `monShort` … of the page language, days with the same times together in the order of the week: "Opening hours: Mon,
  Tue, Thu 08:00–12:00, 15:00–18:00; Wed, Fri 08:00–12:00"), otherwise without `NOTE`. Every publishing (the footer's
  too) writes the whole website anew: changed hours change the card, old cards disappear. Missing lines are left
  out, texts escaped per RFC (`VCard`). Caddy serves `.vcf` as
  `text/vcard`. `vcard` is reserved as a section (no page may be called that). In the editor both are `data:`
  addresses in the page. A new option defaulting to "off" needs no step in `ContentSteps` and no new format version:
  old content and templates do not have it and stay as they are.
- Wave 2 available: `team`, `faq` (`<details>`, always open in the editor, the editor intercepts clicks on `<summary>`),
  `quote` (stars 1–5 with text for screen readers, quotation marks via `open-quote` in the page language),
  `gallery` (every image links to its large version — no script; without alt text the link gets a fixed
  name), `divider` (line or spacing only), `latest-posts` (3/6/9 newest posts of the view + link "All
  posts" („Alle Beiträge“); invisible publicly as long as there are none), `video`, `map` (see below). This completes wave 2.
- **Map** (`map`): in the editor, "Create map from address" („Landkarte aus Adresse erstellen“, `POST /api/admin/maps`) creates an image once — the
  only contact to a third-party server (`OsmClient`), only at the push of a button: address lookup via Nominatim (at most
  1/s), then 12–20 tiles from `tile.openstreetmap.org` (zoom 16) one after another, combined into 960 × 540 px with
  a marker (`MapImage`), stored as a normal medium (versions, alt text "Map: location of …" („Landkarte: Lage von …“)). Own
  user agent with the website address. Website: image, address, link "Plan route" („Route planen“) (OSM route planner with the
  coordinates), mandatory attribution "© OpenStreetMap contributors" („© OpenStreetMap-Mitwirkende“) — visitors load nothing from OSM. Coordinates
  are stored in the block (`lat`/`lon`, fields with `internal`: not visible in the page panel). Errors: `400 map.notFound`,
  `503 map.unavailable`. In tests `FakeOsmClient` (`@Mock`) replaces the client — no test goes to the internet.
- **Posts** (`type = POST`) live under `…/blog/<slug>/`. `page.post_date` is the displayed date: set on first
  publishing, unchanged on republishing, editable in the editor (`postDate` in the PUT, empty =
  stays). For each view with posts the generator writes an overview `…/blog/` (with the template of
  `latest-posts`, `index = true`) and adds it to the sitemap. Date in the page language
  (`FormatStyle.LONG`: "24. Oktober 2026", "October 24, 2026"). For this, templates get `posts` and `blogHref`.
- **Watch out, Qute**: field/option names that are methods of `Map` (`size`, `empty`, `keys` …) yield
  the method instead of the value in the template — do not use such names.
- **Images**: field `media` = id of a medium. The generator replaces it with `{src, alt, width, height}`,
  copies the file from `cayu.media.dir/<id>` to `/media/<id>/<filename>`; alt text: the block's own `alt` field,
  otherwise the medium's alt text (per view). Unknown media are omitted.
- **One h1 per page**: if a hero is at the top, its heading is the h1 and the page title is dropped;
  otherwise the page title is the h1. For this, templates get `first`.

### Page templates (`template`)

- **Built-in**: `page-templates/index.json` + `<id>.json` (`contact`, `services`, `team`, `about`, `faq`), each
  `{"blocks": [...]}` with sample texts in German and English. Names/descriptions in the admin's language files
  (`pages.templates.<id>`). Unknown component → startup aborts.
- **Custom**: table `page_template` (name, `content`) — "Save as template" („Als Vorlage speichern“) in the editor copies the page's current
  draft (`POST /api/admin/page-templates {name, pageId}`), only custom ones can be deleted (`DELETE …/{id}`).
- `GET /api/admin/page-templates`: built-in first, then custom by name; with `blockTypes` for the description.
- **New page**: `POST /api/admin/pages` with `template` (word or UUID) instead of `content` → copy of the blocks;
  translatable texts only in the website's language views (German website → no English sample texts), then
  the usual check. Unknown → `400 page.templateNotFound`. Required fields without a meaningful example (names,
  address) stay empty — the editor marks them as missing.

### Website templates (`sitetemplate`)

A whole website to start with — can only be applied to an empty website (no page), viewable beforehand as a whole
website. Managed under `/admin/site-templates` (admins only), also selectable above the empty page list.

- **Built-in**: `site-templates/index.json` + `<key>/site.json` (pages, menus, forms, design, photos next to it,
  sources in `LIZENZEN.md`), maintained by hand (the JSON is the source). Names/descriptions in the admin's
  language files (`siteTemplates.items.<key>`).
- **Format version**: every template carries `"format": "cayu-site-template", "version": n` (`TemplateFormat`), custom ones
  additionally `cayuVersion` (the version from Gradle, for information only). When reading, older templates are migrated step by
  step to the current state, no version = version 1; a template from a newer CaYu version is
  rejected. Format changed → increase `VERSION`, add a migration step to `STEPS`.
- **Since version 8**: further languages (`"languages": ["en"]`, texts `{"de": …, "en": …}`, pages with `"views"`, menu
  label and alt text as text or per language) — applied if the website has the same main language, otherwise only
  the main texts; videos and subtitles (`.webm`, `.mp4`, `.vtt`, built-in templates only), posts with
  `"postDate": "$date:-12"`, links to pages of the template `"$page:kontakt"` (only to pages earlier in `pages`),
  `"hidden": true` (not in the collection). The hidden template **demo** is the demo of `scripts/docker.sh demo`.
- **Since version 9**: calendar (`"calendar"`: `categories` with `key` + `name`, `events` with `date`, `until`, `from`, `to`,
  `title`, `place`, `note`, `repeat` `{every, until}`, `categories` as keys), days from today (`"$date:+21"`); an
  "events" block names categories as `"$category:c1"` (`TemplateCalendar`). Custom templates take the coming dates
  along in the main language (not what is over or more than 999 days away). Applied, they come as drafts and **only
  into an empty calendar** (in a new version the real dates stay among themselves, the block then shows all);
  "Put the website online" (`SiteLaunch`) puts the drafts of the calendar online too. The preview shows the template's dates.
- **Format**: texts in `language` (default `de`) as `{"de": …}`; the six basic details as `[[Name]]`,
  `[[Straße und Hausnummer]]`, `[[PLZ]]`, `[[Ort]]`, `[[Telefon]]`, `[[E-Mail]]` (name, street and number, postcode, city, phone, email) — asked for and
  filled in when applying; `example` = sample values for the preview. Photos/forms as `$media:<key>`/`$form:<key>`, links to
  pages as address, pages with `"legal": true` (imprint, privacy policy) keep the website offline until they are
  filled in and someone has confirmed their own responsibility with a checkbox (`SiteLaunch`, log entry).
- **Custom** (`POST /api/admin/site-templates {name, description}`, `DELETE …/{key}`): the website as it is in the editor
  (drafts), in the same format under `<media>/site-templates/<uuid>/` — and thus in every backup. Only the
  main language, without Easy Language blocks, logo, further form targets and hand-picked posts. Name,
  address, phone, email (website name + main address) become `[[…]]` again (whole words only — the postcode
  not in the middle of a phone number), their previous value becomes `example`. Further addresses shown by pages
  come along as `addresses` (keys `a1` …, the box names `$address:a1`); when applying, the
  main address is created from what was typed, then these. When passed on as a ZIP they become the neutral example. Imprint/privacy policy are recognized by their address (`impressum`, `datenschutz`, `imprint`, `privacy` …).
- **Associated template** (setting `siteTemplate = {"key"}`): when the website was saved as it or created from it (custom
  template). "Save" then offers to update it (`PUT …/{key}`: new version written alongside, then
  swapped) or to create a new one. `GET /api/admin/site-templates` returns it as `current`.
- **Editing** (`POST …/{key}/edit {backupName}`, `TemplateEditing`): the website becomes the template — with its
  sample details, as saved. Beforehand the website is kept: its own template is updated, otherwise saved as a new
  template `backupName`. Pages and forms are deleted, photos stay in the media.
- **ZIP** (`GET …/{key}/download`, `POST …/import` multipart, `TemplateArchive`): `site.json` + photos (+ `LIZENZEN.md`
  for built-in ones). A custom template gets a neutral `example` on download (sample values from
  `site_<language>.properties`) — the details of the website it came from are not included. Uploading = third-party
  material, checked like input and uploads: only `site.json`, images and notes (`.md`/`.txt`) without folders, at most
  100 files, `site.json` up to 5 MB, photos up to 50 MB (at most 1 byte more than allowed is read), together up to
  200 MB; every photo regenerated as on upload (`MediaProcessor`); format version (newer → `siteTemplate.newerFormat`);
  blocks with `ComponentValidator`, forms with `FormDefinition.validate`, menu addresses with `Urls.isSafe`, design with
  `checkedDesign`, addresses/keys/names by pattern. Added to the collection as a new custom template. Caddy lets
  101 MB through for `/api/admin/site-templates/import`.
- **WordPress import** also has its button on the "Website templates" („Website-Vorlagen“) page ("Upload" („Hochladen“) section) — but it
  imports directly into the website, not into the collection.
- **Preview** (`GET …/{key}/preview/pages`, `…/preview?path=/team/`, `…/preview/assets/…`, `…/preview/media/<key>/…`):
  `SiteTemplatePreview` builds a `SiteModel` in memory from the template (nothing is created), `SiteRenderer`
  draws it without edit markers. The admin shows it as a `srcdoc` frame; links to pages of the template
  open them in the frame, all other links and forms do nothing. Width: desktop or mobile (390 px).

### Header and footer (Design)

- **Sticky header** (`design.stickyHeader`): class `cayu-header-sticky` on `<body>`; the header only stays at the top from 64rem
  width and 40rem height (on a phone it would cover too much), never with side navigation.
  `scroll-padding-top`, so that jump targets and focus are not hidden under it (WCAG 2.4.11).
- **Colour of the menu** (`design.headerTone`: `theme`, `white`, `tinted`, `primary`, `dark`): the header apart from the background of the
  page. Class `cayu-header-tone-…` on `<body>`, none for `theme` (default, also when the value is missing — everything looks the same after
  an update). `basis/theme.css` turns it into surface, text, lines and focus ring for all styles; opened menus stay light. With the colour
  mood `brand` + `primary`, `cayu-header-tone-brand` is added: the header in the chosen colour itself instead of the darker main colour of
  the palette. Contrast of every colour in every style: `e2e/tests/theme-contrast.spec.js`.
  **See-through over the start image** (`design.headerOnPhoto`, class `cayu-header-on-photo`): see-through on the photo the page starts with. `SiteRenderer.headerLiesOnPhoto` sets the class per
  page: the first block is a hero with a background image over the whole width (not `tile`), the menu is not at the side, no tabs of a
  section in between — all other pages in the chosen colour. The header keeps its place and its dark surface, photo and veil reach up over it by
  CSS (`--cayu-hero-above`): so it never covers the text of the hero, and the light text is on dark even before the photo has loaded. It does
  not stay at the top (no `cayu-header-sticky` there). There is no second, light logo on purpose; the design page says so.
- **Button in the menu** (`menu_item.button`, in the menu "Show as button" („Als Knopf zeigen“)): a main item of the main menu as a filled
  M3 button in the main color (`cayu-nav__link--button`), in every style and in the mobile menu; on its own
  page a menu item like the others, marked as usual in the style. Footer and sub-items: `menu.buttonOnlyMain`. Included in website templates.
- **Footer** (#45): blocks like a page, edited in the editor below every page (admins only, `/api/admin/footer`).
  Stored in `site_setting` as `footer` (draft) and `footerPublished` (online), JSON
  `{blocks:[{id,type,data,options}], legal:{imprint,privacy,statement}, columns?, social?}`. Components with
  `"place":"footer"` (`components/footer/*.json`: `footer-text`, `-contact`, `-hours`, `-links`, `-social`, `-image`,
  `-button`, all with option `span` = column/full row), templates in `themes/basis/footer/`; `FooterRenderer` builds the
  HTML, the loader reads `footerPublished`. Publishing checks that imprint and privacy pages are online and takes
  `social` from the draft into the `social` setting. A footer never saved is built on reading from the old settings
  (`FooterBlocks.fromBefore`: former design choice, footer menu, `footerText`, social media) — the website looks the same
  after the update. The design choice `design.footer` and the footer menu are gone. For tests:
  `GET/PUT /api/admin/footer/stored` reads and puts back draft, online state and the profiles unchanged. Only the footer
  changes the social media profiles (no endpoint of their own); a WordPress import brings them only where there are none
  yet, neither online nor in the draft, and the draft takes them over.

### Media (`media`)

- `POST /api/admin/media` (multipart `file`). Type determined only from the first bytes: JPEG, PNG, WebP, PDF (up to 50 MB),
  video MP4/MOV and WebM (up to 100 MB), subtitles WebVTT (up to 512 KB) — SVG and everything else is rejected, no matter what
  the file is called. HEIC/AVIF photos sit in the same container as MP4 and are recognized via the brand (`ftyp`)
  and rejected.
- Images are decoded and re-encoded (removes metadata such as GPS and anything hidden), rotated upright according to EXIF
  orientation, without transparency as JPEG (quality 0.85), with transparency as PNG. More than 250 megapixels → rejected before
  decoding; large photos are read coarser right away (every n-th pixel, at most 5120 px) so that
  memory stays small. At most 2560 px on the longest side is stored (larger photos are scaled down on
  upload, `MAX_SIDE`), plus versions of 480/960/1600 px (only smaller than the original). PDFs are never opened.
- **Videos** are never loaded into memory (file → storage). MP4/MOV: `udta`/`meta` boxes (recording location, device)
  become `free` boxes of the same size filled with zeros (`Mp4Metadata`) — nothing shifts, the video plays as
  before; broken box structure → rejected. MOV is served as `video/mp4`. WebM stays unchanged. No
  transcoding (no ffmpeg in the core); which codecs the browser plays is up to the uploader.
- **Subtitles** (`.vtt`): strictly UTF-8, no BOM, no control characters.
- Media fields of components have `accept` (`image` default, `video`, `captions`, `map` = image, but generated instead of
  selected); the renderer omits media
  of the wrong kind, the picker in the editor only shows matching ones. Translatable media fields (subtitles per language)
  are `{"de": id, "en": id}`; Easy Language takes those of its language.
- The admin serves files streamed (`/api/admin/media/<id>/file`, preview) — nothing is loaded entirely.
- Reading via TwelveMonkeys (WebP, robust JPEG). **Writing WebP** with the system's libwebp, directly via Java's
  Foreign Function API (`WebpEncoder`, no Java library, no external program; in the Docker image the
  package `libwebp7`). Photos lossy (quality 80), images with transparency lossless. WebP exists for every
  size up to 1600 px (`<id>.webp`, `<id>-960.webp`) — for all or for none; `variants.webp = true`. Without libwebp
  (e.g. Mac without the Homebrew package) everything keeps working, just without WebP. Native access is allowed via
  `Enable-Native-Access: ALL-UNNAMED` in the manifest (tests/dev: `--enable-native-access`).
- Storage: `<cayu.media.dir>/<id>` and `<id>-<width>`; `variants = {"sizes": [{"width", "height"}]}`.
- Website: `/media/<id>/<name>.jpg` + `<name>-960.jpg`; `src` = largest version up to 1600 px, `srcset` with all,
  `sizes` matching the component. With WebP: `<picture>` with `<source type="image/webp">` in front — old devices
  (e.g. iPads with iOS 13) keep using JPEG/PNG; `picture { display: contents }` leaves the layout unchanged.
  The editor preview shows only JPEG/PNG. Alt text: the block's own `alt` field, otherwise the medium's (per language).
  **Mandatory** (WCAG 1.1.1): an image in a component with an `alt` field and neither counts as a missing text of the
  language (does not go online) — unless it is marked as `decorative` (per use; then `alt=""`). For this,
  `PageService` loads the alt texts of all media and passes them to the check.
- Delete only if no page (draft or published) uses the medium (`409 media.inUse`).
- **Releases**: media are not copied every time — an unchanged file (same path, same size; files
  never change under their id) is taken over from the previous release via hardlink, new ones are copied streamed.
  So a video does not take up space four times (storage + 3 releases).
- **Size limits**: Quarkus up to 101 MB; Caddy allows this only for `POST /api/admin/media`, all other
  `/api/admin/*` up to 4 MB, forms up to 256 KB.
- Admin: media page (upload via button or drag & drop, "Alt text missing" („Alt-Text fehlt“), details with alt text per language),
  image picker in the editor (click on the image/placeholder or in the sidebar, upload directly in the dialog).

### Design (`setting` + generator)

- Setting `design = {"color", "scheme", "corners", "font", "nav", "logoId", "showName", "theme"}`; every missing
  or broken value falls back individually to the default (blue, calm, round, Roboto, top, no logo, Klar).
- **Color palettes** following Material 3: `services/design-system/scripts/generate-site-colors.mjs` generates from 16
  base colors two complete M3 color schemes each — "Calm" („Ruhig“) = M3 Tonal Spot (`colors/<key>.css`, the M3 default:
  muted main color, pastel containers) and "Vivid" („Lebendig“) = M3 Vibrant (`colors/<key>-vivid.css`, stronger, same
  hue; "Expressive" would be unusable, it rotates the hue — blue would become green) — and **checks all color pairs
  used by the themes for WCAG AA** — if one fails, the script aborts. Library:
  `@material/material-color-utilities` 0.4.0 (bundled in `design-system/js/libs`).
  Base colors = those of Google's official M3 demo (`flutter/samples` material_3_demo: M3 baseline `#6750A4`,
  Indigo, Blue, Teal, Green, Yellow, Orange, Deep Orange, Pink — Material palette, tone 500) plus Red, Purple, Cyan,
  Amber, Lime, Brown, Blue Grey from the same palette. The M3 Theme Builder itself has no fixed list.
- **Custom color** (last color field "Custom" („Eigene“), the circle is the browser's color picker): the admin computes both
  M3 palettes immediately (`design-system/js/sitePalette.js` — the same logic as the palette script) and sends them
  along (`design.color = "custom"`, `customColor`, `customPalettes`). The server (`CustomPalette`) checks them as during
  the build: every role a color `#rrggbb`, every color pair of the themes WCAG AA (roles and pairs from
  `css/colors/check.json`, written by the script) — otherwise `design.lowContrast`/`design.invalidColor`. The custom
  color stays stored when a fixed one is chosen. The website gets finished
  CSS, no JavaScript. For the color fields in the admin, `color-swatches.css` is generated (classes instead of inline styles).
- The generator writes `assets/design.css` = palette + corners (round/slight/square) + font (Roboto/system);
  `<body class="cayu-nav-<variant>">` controls the navigation (top, top centered, side left from 64rem,
  always menu button). On a phone always a menu button without JS.
- Logo from the media library (480 px version), with or without the name; without the name, the name is the alt text.
- Admin `/admin/design`: colors as real radio buttons, sketches of the variants, preview of the home page.

### Sign-in (`auth`)

- **Passkeys only** (Quarkus WebAuthn, discoverable credentials, user verification required). WebAuthn username =
  user id (no personal data on devices). Session cookie (8 h without use, at most 12 h after sign-in,
  SameSite Strict), encrypted with `CAYU_SESSION_KEY`. The session name is `<user-id>.<generation>.<sign-in-time>`; "Sign out"
  also invalidates the session on the server (`SessionService`, in memory until the end of its 12 h).
- **Registration by invitation only**: the extension's registration endpoint is off; `POST /api/auth/register?token=`
  checks the invitation (one-time, 7 days, only the SHA-256 hash is stored in the DB) and then signs in.
  Invitation link `/admin/invite#<token>` — the token is in the fragment, so it never reaches server logs.
- **Setup**: as long as no admin person with a passkey exists, core writes a
  setup code to the log on startup (`scripts/docker.sh setup-code`); it is used to create an admin person. An aborted
  attempt or editors invited early lock nobody out.
- **Roles** come from the DB on every request (`RoleAugmentor`) — removed people or changed roles take effect
  immediately. ADMIN: everything; EDITOR: pages, media (settings read-only). Always at least one admin person, nobody
  removes themselves. Login endpoint of the extension: `/q/webauthn/login`.
- **Admin token** (`CAYU_ADMIN_TOKEN`, ≥ 32 characters, constant-time comparison) for scripts/E2E — acts as ADMIN,
  off by default in production. Locally, `scripts/docker.sh` generates the token and session key in
  `docker/secrets/core.properties`; on/off with `scripts/docker.sh admin-token on|off`.
- Revisions and the log now record the person (`CurrentUser`).
- There always remains **another admin person with a passkey** (admins with only a pending invitation do not count).
- **Emergency access** only from the server: `scripts/docker.sh recovery "Name"` starts core once in command mode
  (`CayuMain`, web server off) and prints an invitation link — for the admin person with this name (new device)
  or a new admin person.
- Without sign-in: admin APIs 401, the UI shows login or setup.

### Forms (`form`)

- Form = name (subject, one line), recipient (only from the admin, never from the request; optional when saving,
  required only when publishing a page with the form: address or endpoint, V3), definition
  `{"steps": [{"id", "title", "fields": [...]}], "consentPageId", "submitLabel", "successMessage"}` (up to 10 steps,
  30 fields; the older form `{"fields": [...]}` counts as one step); field kinds text, email, phone, textarea,
  select, checkbox, date, number, `note` (notice text, no input) and `consent` (privacy consent:
  id always `consent`, at most once, always required, without condition; its own group "Privacy" („Datenschutz“) in the builder;
  if it is missing, publishing asks about it; V4 appended it to existing forms); labels per language; `autocomplete`
  from a fixed list (WCAG 1.3.5).
- **Conditions**: `condition = {"field", "type": equals|in|filled|empty, "value"/"values"}` only on an earlier
  field (equals/in only for choices). A field is visible without a condition or if its reference field is visible and
  the answer matches (hidden = unanswered). On submit only visible fields are checked and mailed —
  regardless of what the browser sends.
- Website: steps as groups with a heading (h3), conditions as `data-show-*`; required for conditional fields as
  `data-required`. `assets/forms.js` only on pages with steps/conditions: shows steps one after another (Next/
  Back, checks the step with browser validation, progress via `aria-live`), shows/hides fields and sets
  `required`/`disabled`. Without JavaScript: everything stacked, the server checks what applies.
- **Form builder** in the admin (`/admin/forms/:id`), taken over from Praxisflow: field palette on the left, the form as
  on the website in the middle (steps as tabs, progress), settings of the selected item on the right (form,
  step or field); side columns resizable with mouse/keyboard (`ColumnWidths`, localStorage). Fields and
  steps sortable by dragging, for the keyboard via buttons (WCAG 2.5.7); fields in the preview are buttons; texts per
  language (tabs in the header). Left out compared to Praxisflow: signature, age notices, PDF notices, Quill.
  Notice texts are formatted text (small text editor, see below; the server cleans with `RichTextSanitizer`, up to 3000
  characters), all other labels plain text — short, because they are the field's name for screen readers.
  Instead, every field has an optional **help text** (`hint`, formatted like a notice text, up to 1000 characters):
  on the website below the label, the input points to it via `aria-describedby`. A checkbox can link to its own page
  (`linkPageId`, `linkLabel` per language, e.g. terms and conditions) — link after the label, target in the respective language.
  Logic without DOM in `FormModel.js` (unit tests).
  Field ids are HTML names (restricted, `website`/`view` reserved, `consent` only for the consent). Delete only if no page uses it.
- Component `form` (field kind `form` = form id) → plain HTML form with labels, required notice, honeypot
  (outside the viewport, `aria-hidden`, `tabindex=-1`); the `consent` field as a required checkbox with a link to the
  privacy page in the respective language. The browser checks required/format via HTML attributes, works without JavaScript.
- `POST /api/form/{id}` (public, Caddy: max. 256 KB): `Origin`/`Referer` = own website → form → rate limit
  (only for a form that exists: 5 per 10 min per sender and form, IPv6 per /64 network; 30/h per form; 100/h
  for the whole website. With too many senders it forgets only those, never the counters of the forms and the website,
  `RateLimiter`) → unknown/duplicate fields → honeypot (then silently
  "Thank you") → every field against the definition (required, format, length, option, no control characters/line breaks
  except message, Unicode NFC; `consent` must be checked) → mail (without the consent) (text, Reply-To only from a checked email field).
  Response: relative redirect to static pages `…/form/<id>/sent/` or `…/failed/` (per language, `noindex`).
  Log only form + result, never content. Nothing is stored.
- Mail via SMTP (`CAYU_SMTP_*`, `CAYU_MAIL_FROM`). The mock (mails only in the log — with content!) is only for dev/test and
  the local Docker environment (`CAYU_MAIL_MOCK=true` in `docker/.env`); off by default in production.

## Text editor (formatting)

A small editor for all formatted texts (text blocks in the page editor, notice and help texts in forms), logic in
`shared/utils/richText.js`, as the field `<cayu-rich-text>`. Deliberately only what the server allows
(`RichTextSanitizer`: p, br, strong, em, ul, ol, li, a[href]):

- Bold, italic, bullet list, numbered list, insert/change link, remove link, clear formatting.
- Keyboard: Ctrl/⌘+B, I, K; the toolbar is an ARIA toolbar (arrow keys, one tab stop), active
  formats via `aria-pressed`. Pasting plain text only.
- In the page editor the toolbar sits above the edited component (never over its text), horizontally at the
  click position (keyboard: at the cursor); if the beginning of a long component is scrolled away, it stays at the top of the view.
  `FrameEditor` sets the coordinates as CSS variables — the only computed value, otherwise classes.
- Formattable (`richtext`) is every body text: text, text with image, hero text, cards, FAQ answers, team,
  call to action, notes in contact and opening hours. Single-line texts (headings, names, labels),
  quotes and video transcripts stay plain text. Values previously stored as plain text become paragraphs on
  output (`RichTextSanitizer.fromPlain`: blank line = paragraph, line break = `<br>`).

## Security

- **Cryptography**: all methods and their status regarding quantum safety in [kryptografie.md](kryptografie.md) (BSI recommendation 03.12.2026)
- **Public is static only** — no template rendering, no DB query per visitor
- **Public dynamic endpoints**: `POST /api/form/{formId}` (origin check, rate limit, honeypot,
  size limit, strict field check, no storage — mail delivery only) and the registration for dates (#31) under
  `/api/registration/*`: the same checks, only name, email, persons and chosen days are stored
  (double opt-in, unconfirmed deleted after 24 hours, confirmed a settable time after the last day of the date,
  default 30 days — daily, `RegistrationRetention`). Admins set who sees the list (everybody who may change the date,
  or admins only); the mail to the website names only the date and how many. The links of the mails (`GET …/confirm/{token}`, `…/cancel/{token}`)
  only show a ready-made page with a button into which the server puts the secret; only the button (`POST`) changes anything.
  The secret is kept only as SHA-256 in the database, Caddy hides it in the log
- **Admin** under `/admin` + `/api/admin/*`, optionally restrictable to internal IPs/VPN via Caddy
- **Login** passkeys only; registration only via invitation or setup code
- **Uploads**: check type via magic bytes, re-encode images (removes metadata and embedded
  code), no SVG, pixel limit against "pixel bombs", storage outside executable paths
- **HTML in the editor**: only allowed markup (allowlist sanitizer), no script/event attributes
- **Headers**: strict CSP, HSTS, X-Content-Type-Options via Caddy
- **No external resources** in generated pages (verifiable by E2E test)


## Placeholders and legal texts

- A text with `[[…]]` (e.g. `[[Name der Praxis]]`) counts as a missing text of this language — marked red,
  does not go online (`ComponentValidator`). Applies to all text fields of all components.
- Built-in templates "Imprint" („Impressum“, § 5 DDG), "Privacy policy" („Datenschutzerklärung“, describes what CaYu actually
  processes: no access logs, no cookies, nothing from third-party servers, forms only by email, IP
  in memory for at most 10 minutes) and "Accessibility statement" („Erklärung zur Barrierefreiheit“, BITV 2.0 / BFSG, with a contact for reporting
  barriers). Every spot that must be filled in or decided is a placeholder; no legal advice.


## Moving from WordPress

- `POST /api/admin/import/wordpress` (admins only, file up to 64 MB — own limit in Caddy): WordPress export (WXR).
  **Becomes a website template of its own** ("WordPress: <name of the old website>", `WordPressTemplateImport`): the website
  is briefly set aside as with a new version, the export is loaded there, saved as a template, the
  website returned; afterwards the images exist only in the template. If a new version is already running, it goes directly into it.
- `WxrParser` reads via StAX **without DTD and external entities** (no XXE); namespace `http://` and `https://wordpress.org/export/`
  (newer WordPress). Website address: `base_blog_url`, otherwise `base_site_url` (WordPress.com/multisite: the network).
  Pages and posts with status publish/draft/pending/future/private are taken over — always as drafts, in the
  default language; posts keep their date, the featured image is at the top. Addresses are kept (decoded, by CaYu rules),
  taken ones get `-2`, `-3` … — all are assigned **in advance** so that links between the pages know them.
- `HtmlToBlocks` (jsoup): headings → `heading` (h1/h2 → 2, h5/h6 → 4), paragraphs/lists/quotes → `text`, images
  (also in `figure` with caption) → `image`, `hr` → `divider`, tables → text, post lists (`wp:query`,
  `wp:latest-posts`) → once per page `latest-posts` (3/6/9). Classic content without `<p>` gets paragraphs as in
  WordPress. Links to the old website lead to the page's new address (path, `?p=`, `?page_id=`, `/%postname%/`);
  links to something that did not come along (category, attachment page, file) become text. Left out and named in the report:
  shortcodes (only lower-case names — "[Name]" stays text), embedded content (iframe, video, script …).
- Menus (`WxrMenus`): classic ones (`nav_menu_item`) and those of block themes (`wp_navigation`, `WxrNavigation`: links,
  submenus, page list) — the main menu is the one with the most imported pages that fits into CaYu (at most 15
  main items), footer by name ("Footer", "Social" …); "#" headings lead to the first sub-item, categories
  are dropped, more than three levels move up. Only into an empty menu.
- Color (`WxrColors`): from `wp_global_styles` the link color, otherwise the strongest of the palette; in the report, in a
  new version with the button "Use this color" („Diese Farbe übernehmen“) (custom color, palettes and contrast as under Design).
- Images: `ImageDownloader` downloads each image once — **only from the old website's domain** (with/without `www.`),
  only http(s), without redirects, at most 20 MB, and never from addresses in the own network (SSRF; tests allow
  localhost via `cayu.import.allow-private-hosts`). Scaled copies (`-1024x683`) lead to the original; alt text from
  WordPress (`_wp_attachment_image_alt`). Then the normal check as for an upload (re-encoded, WebP). Open: subdomains
  (files.wordpress.com) and redirects.
- Not taken over: home page, comments, categories, plugins/forms — the report says so.


## Export and import

- `GET /api/admin/export` (admins only, passkey confirmation; button in the settings): ZIP with `content.json`
  (format `cayu-export`, version 11: settings that are content — only those of `ContentSettings` —, pages with all language views including draft and published
  state, menus with button, forms with further recipients, custom page templates, media info, calendar with
  categories and dates — `ExportCalendar`, dates in the format of `EventDto`), `media/<id>/<file>`
  and `LIESMICH.txt`. Without users, passkeys, log, mail server and other settings of the server; of a webhook only `"webhook": true` (address and secret are entered again after the import);
  earlier revisions only with `?revisions=true` (without author).
- `POST /api/admin/import/cayu` (admins only, passkey confirmation, up to 1 GB — own limit in Caddy): `ImportArchive`
  reads only `content.json`, `LIESMICH.txt` and `media/<id>/<file>` (sizes limited, never written under the name from the
  file), `ImportService` checks everything like input (pages and blocks as in the editor, forms, menus,
  design, media like an upload, dates as in the admin) and then replaces pages, menus, forms, page templates, calendar and
  settings in one transaction **under the ids of the export** (a category that comes again keeps its row and so the
  rights of the editorial team; an export before version 6 brings an empty calendar). One error → nothing changed. Beforehand `SiteBackups` stores the current
  state as an export under `media/site-backups/` (the newest 5). Kept: people, passkeys, mail server, AI, country,
  existing media. References to deleted items, unsafe menu links and broken earlier revisions are dropped as on
  the website; blocks of another style remain. Locked while a new version is running.

## New version

- `POST /api/admin/site-version` (admins): the website is stored as an export at `media/site-versions/online.zip`,
  `ParkedSite` (setting `parkedSite`) remembers its forms and website settings; pages, menus and
  page-related settings are cleared, the forms stay (hidden in the admin) and keep accepting
  submissions — with the name and languages of the online website. During this time `SiteGenerator.generate()` builds only in
  memory (the `BuildCheck` stays honest), nothing goes out.
- `POST …/online` (passkey): forms of the old website deleted, its export goes to the backups, all finished
  pages published, website built. `POST …/back` (passkey, `name`): the new version as a custom template, the old one
  back via `ImportService.restore` (its forms and the page templates stay as they are).
- Both versions share the **calendar** like the media: not emptied, not brought back (otherwise the rights per
  category would be lost). A template brings its dates only into an empty calendar.
- Banner on every admin page (`cayu-site-version-banner`, also visible to editors, buttons only for admins).


## Search on the website

- On generation, each language view gets `…/search/` (`/search/`, `/en/search/`, `/leichte-sprache/search/`; the
  address `search` is blocked for pages): the theme's `search.html` template with a search field and the list of all
  pages — so it also works without JavaScript — and `index.json` next to it (title, address, description and up to
  3000 characters of text per page, from the generated HTML of `main` without the heading, i.e. for each component as
  it is displayed).
- `assets/search.js` is the **only script of the public website** and is loaded only on the search page
  (own server, CSP `script-src 'self'`). It loads the index, searches ignoring case, accents and ß, every
  word must occur, hits in the title count most. Results inserted as text only (`textContent`), count
  announced via `role="status"`, search term in the address (`?q=`). Nothing is sent to the server.
- Every page links to the search in the header; themes without `search.html` have no search.

## Operations

- **Logs** (`scripts/docker.sh logs`): every change is in the log with its id (page, menu, design, settings, medium,
  form, person, sign-in with passkey, emergency link as WARN), website generation with its duration. Rejected or
  failed requests are shown by `RequestErrorLog` with method, path, status and error code
  (`POST /api/admin/pages → 409 page.slugTaken`) — client errors at DEBUG, server errors at WARN.
  `scripts/docker.sh debug on|off` switches DEBUG on/off (`CAYU_LOG_LEVEL`, default in dev mode). Never in the log:
  form contents, email addresses, passwords, tokens.

- **One installation = one website** (no `site_id` in the tables, concept.md "Deliberately left out"). Several
  websites run as several installations side by side (e.g. Kubernetes), each with its own database and its own volumes.
- `docker/docker-compose.yml`: PostgreSQL + core + Caddy; volumes `db`, `site` (core writes, Caddy only
  reads), `media`, Caddy data. DB and core are not published, everything goes through Caddy.
- **Building only with Docker**: `docker/Dockerfile` builds admin-gui (Node) and core (Gradle/JDK) in separate stages,
  the runtime image contains only JRE + Quarkus app. On the server, Docker and git are enough.
- Locally: `scripts/docker.sh up` → http://localhost:8480, `scripts/docker.sh demo` applies the hidden template "demo" via the
  admin API (only on an empty website) and puts it online.
- **Server installation**: `git clone … && scripts/install.sh` — asks for the domain, mail server (SMTP) and whether the
  admin should be reachable from the internet, checks ports 80/443 and the DNS entry, generates
  the session key and writes the settings to `docker/.env`, the secrets (session key,
  SMTP password, no admin token) to `docker/secrets/core.properties` (both readable only by the owner). Caddy obtains the certificate itself (Let's Encrypt) and renews it. Without prompts: answers
  as environment variables (`CAYU_DOMAIN`, `CAYU_SMTP_*`, `CAYU_MAIL_FROM`, `CAYU_ADMIN_OUTSIDE`).
- **DB password**: random (40 characters), generated by `scripts/docker.sh` on first start, as a file in `docker/secrets/`
  (folder for the owner only) — `db_password` for PostgreSQL (`POSTGRES_PASSWORD_FILE`), `db.properties` for core
  (`QUARKUS_CONFIG_LOCATIONS`). Not as an environment variable, which `docker inspect` would show. Older installations with
  `CAYU_DB_PASSWORD` in `docker/.env`: on the next call it moves into the files, the database keeps it.
  Changing: `scripts/docker.sh db-password` (first in the database, then in the files, core restarted; not ready → back).
- **Further secrets of core** (`CAYU_SESSION_KEY`, `CAYU_ADMIN_TOKEN`, `CAYU_SMTP_PASSWORD`) also as a file:
  `docker/secrets/core.properties`, read by core via `QUARKUS_CONFIG_LOCATIONS`. Older installations with the values in
  `docker/.env`: `docker.sh` copies them into the file; they disappear from `.env` only once core is ready with them (after `up`
  or a successful `update`) — an update that rolls back starts the old version, which still reads them there.
- Updates: `scripts/docker.sh update` — safe with lock, backup, health check and automatic rollback
  (procedure in [update-strategie.md](update-strategie.md)), tried out with `scripts/update-test.sh`. Prebuilt images from a registry only once the
  repo is public.
- **Caddy**: serves `site/current`, `404.html` for unknown paths; `/admin*`, `/api/admin/*`, `/api/auth/*`
  and `/q/webauthn/*` → core;
  `/api/form/*` → core (public, max. 256 KB); otherwise `/api/*` → 404. Headers: strict CSP (only `'self'`; in the admin additionally `data:` images for icons of the
  design system), `X-Frame-Options DENY`, `nosniff`, Referrer/Permissions policy, HSTS with HTTPS, no
  `Server` header.
- **Admin access** (in addition to login): `CAYU_ADMIN_FROM` = `private_ranges` (this computer, LAN, VPN —
  default locally) or `0.0.0.0/0 ::/0` (everywhere); switch with `scripts/docker.sh admin-access on|off`. The lock
  is a separate `handle` block before the others — a simple `respond` would only run afterwards in Caddy's order.
  The Compose network has IPv6 enabled, otherwise Docker routes IPv6 visitors through a proxy and Caddy would only see an internal
  (private) address.
- On every start core regenerates the website (`SiteStartup`): the first time, and after an update this brings new theme templates and scripts to the published pages.
- **Server status** (`health`): `/q/health/ready` checks the database (`DatabaseCheck`, our own instead of the
  Quarkus check so that all names are CaYu's), website and media folders (`FolderHealth`: writable, at least
  100 MB free) and whether the website could be built last time (`BuildCheck`, `SiteBuilds`). Docker queries it via `curl` (healthcheck in `docker-compose.yml`: every 30 s, every 2 s at startup);
  `docker ps` shows `healthy`/`unhealthy`, `scripts/docker.sh up`/`update` wait for `healthy`. `/q/*` stays
  closed from outside (Caddy) — the people running a website usually have no server access, so the admin shows
  the same under Settings → "Server status" („Zustand des Servers“) (`GET /api/admin/health`, admins only), in words and with
  the free space. Caddy deliberately does not wait for core: the static website stays online even while core
  is restarting.
- **Warnings** (`ServerWatch`, `ServerWarnings`): checks that only warn and never decide on "ready" (an old
  backup must not roll back an update): disk space (below 2 GB or 10 % free, measured at the media folder = Docker's
  disk); only on a server (address with `https://`, not locally) also the backup (`/srv/state/backup-done`, volume
  `state`, touched by `docker.sh backup` after every successful backup; older than 26 h or missing → warning; `install.sh` makes
  the first one right away), the website from outside (`WebsiteProbe`: `HEAD` on the own address via DNS, Caddy and certificate — counts
  only when it fails to answer twice in a row) and the HTTPS certificate (valid for less than 14 days: Caddy renews
  30 days ahead, so the renewal is stuck). The card shows all of it; every 15 minutes `ServerWarnings` compares with the
  last mail: mail on something new, on something fixed, and daily as long as something is open — in the website's language
  (`site_*.properties`, `warning*`). What was mailed is kept only in memory (after a restart an open problem is reported
  once more). Recipient: Settings → Email sending → "Warnings to" („E-Mail-Versand“ → „Warnungen an“) (setting `warnings`, `PUT
  /api/admin/settings/warnings`, with confirmation; not in the export), empty = email address of the main address. Limit: if the
  server is off or core is not running, it cannot report anything itself — that would need a check from outside.
- **Backup**: `scripts/docker.sh backup [N]` → `backups/cayu-<time>.tar.gz` with `db.dump` (`pg_dump -Fc`, including
  accounts and passkeys), `media.tar` and the version; with `N` only the newest N are kept. `site/` is deliberately missing
  (generated from the DB), `docker/.env` and `docker/secrets/` too (secrets — a new server gets its own from `install.sh`).
  `install.sh` adds a nightly backup (3:30, the last 14) to the crontab.
  Off the server: `scripts/fetch-backups.sh root@server` on your own computer fetches the backups still
  missing there into `~/CaYu-Sicherungen/<server>/` (folder 700, files 600, deletes nothing) and checks that the newest one can be read.
- **Hardening the server**: `scripts/secure-server.sh` (offered by `install.sh`, repeatable at any time, Debian/Ubuntu):
  `unattended-upgrades` with its default setting (security updates, on Debian also the fixes of the stable release
  13.x; Docker itself and Debian 13 → 14 stay manual), reboot when needed at 4:30 (after the backup; the containers come
  back via `restart: unless-stopped`). SSH: `/etc/ssh/sshd_config.d/10-cayu.conf` (`PasswordAuthentication no`,
  `PermitRootLogin prohibit-password`, `MaxAuthTries 3`; `10-` before the provider's files such as `50-cloud-init.conf`, in
  sshd the first value wins) — only if the current session came in with a key: the SSH log contains
  `sshd-session[pid]: Accepted publickey …` with the PID of an ancestor of the script (also works through sudo), in tmux/screen
  via address + port from `SSH_CONNECTION`. Then `sshd -t`, check with `sshd -T`, `reload` (running sessions stay).
  No firewall: Docker publishes ports bypassing `ufw`. Container logs: at most 3 × 10 MB (`x-logging` in
  `docker-compose.yml`).
- **Restore**: `scripts/docker.sh restore <file>` (asks for confirmation; `--yes` without prompt) — backs up the
  current state first, puts the backup into a second database (`cayu_restore`) and replaces only once that is whole: core
  stopped, database renamed, media replaced, `site/current` deleted; on start core regenerates the website (`SiteStartup`).
  With a damaged backup everything stays as it is; one from a newer version is refused. Also works on a freshly installed server (migration).

## Ports

| Service | Port |
|---|---|
| core (dev) | 8090 |
| Docker (Caddy) | 8480 (HTTP), 8443 (HTTPS) |
| admin-gui (dev) | 3090 |

Deliberately different ports from Praxisflow (8080/8081/3000/3001), so that both can run in parallel.

## Email sending (mail server for forms)

- Configured in the admin under **Settings → Email sending** („Einstellungen → E-Mail-Versand“, admins only): server, encryption
  (STARTTLS or SSL/TLS only — never unencrypted), port, user, password, sender. Takes effect immediately, without restart:
  every mail builds its Vert.x `MailClient` from the setting (`MailSender`); the certificate must match the server name.
- Without a custom setting, the installation's mail server applies (`CAYU_SMTP_*` from `install.sh`, Quarkus Mailer) —
  "Use the installation's setting" („Einstellung der Installation verwenden“) returns to it.
- The password is stored sealed with AES-GCM (`SecretBox`), key derived from `CAYU_SESSION_KEY`;
  the admin never gets it back ("saved — leave empty to keep it" („gespeichert — leer lassen, um es zu behalten“)). A new key makes it
  unreadable → it is entered again. Without a key (production) no password is stored (`mail.noKey`).
- **Test mail** with the entered values, even before saving; errors as an understandable message
  (login rejected, unreachable, encryption, sender rejected), details only in the log.
- **Test mode** (`CAYU_MAIL_MOCK=true`, locally): mails — including test mails — go only to the log, regardless of the settings.
- The export (ZIP) does not contain the mail setting: credentials belong to the installation, not to the content.

## Form to an endpoint (webhook)

Selectable per form (form builder → Delivery („Zustellung“)): **by email** to the recipient or **to an endpoint**
(`GET/PUT /api/admin/forms/{id}/delivery`, `POST …/delivery/secret`, `POST …/delivery/test`, admins only). Nothing is
stored: CaYu checks the input as always and forwards it immediately.

- **Address:** only `https://` to addresses on the internet. The server's own network (127.0.0.1, 10/8, 172.16/12,
  192.168/16, 169.254/16, 100.64/10, ::1, fc00::/7) is blocked, otherwise the form would be a way in (SSRF) — unless
  the installation allows it with `CAYU_WEBHOOK_ALLOW_PRIVATE=true` (then also `http://`, e.g. Praxisflow next door).
  Checked on saving and before every delivery; redirects are not followed; timeout 10 s.
- **If the endpoint does not respond** (no 2xx, timeout, connection): the submission goes **by email** to the form's
  recipient, with the notice "The endpoint … did not respond" („Der Endpunkt … hat nicht geantwortet“) at the top. The visitor sees "Thank you!" („Vielen Dank!“).
- **Signature:** key per form (64 hex characters, sealed like the mail password, visible in the admin,
  regenerable). Headers: `X-CaYu-Timestamp` (seconds), `X-CaYu-Delivery` (delivery id),
  `X-CaYu-Signature: sha256=<hex>` = HMAC-SHA256(key, `<timestamp>.<body>`). The receiver computes the same,
  compares in constant time and discards old timestamps (e.g. older than 5 minutes).
- **Authentication at the endpoint** (`auth` in `…/delivery` and on every further target, `WebhookAuth`): none, token
  (`Authorization: Bearer …`), API key (own header, name selectable, e.g. `X-API-Key`) or username +
  password (`Authorization: Basic …`). Stored sealed as JSON in `form_webhook.auth` (further targets: `form_target.webhook_auth`); the secret never comes
  back (only `secretSet`), never into the log, never into the export. Left empty, the stored one stays — unless the kind
  changes or the address leads to another server (scheme, host, port): then it must be entered again,
  so that a changed address does not carry a stored secret elsewhere. No line breaks, no
  headers that CaYu sets itself (`Host`, `Content-Type`, `X-CaYu-*` …). If the endpoint answers with 401/403:
  `form.webhookAuth` ("Login rejected" („Anmeldung abgelehnt“)). The signature is always sent in addition.
- **Payload (version 1):**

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

  `label` in the main language, `value` as sent, `text` as humans read it; hidden fields are missing.
- The export contains the endpoint's address, not the key.

### Further targets of a form (one form, several purposes)

- On the form, admins create **further targets** (table `form_target`: name, email, optional endpoint with its own
  sealed key; `/api/admin/forms/{id}/targets`). Same rules as the form itself (endpoint does not respond
  → mail with notice to the target's email).
- The form component of a page has the field `target` (field kind `target`); in the editor below the form
  "Responses go to …" („Antworten gehen an …“). **Only admins** choose it — locked for others, and `PageService` rejects any change to the target
  by non-admins (`form.targetAdminOnly`); they may remove the component.
- The page passes the target as a hidden field `target`; the server only accepts a target of **this** form,
  anything else counts as its own recipient. A target used by a page cannot be removed
  (`form.targetInUse`).
