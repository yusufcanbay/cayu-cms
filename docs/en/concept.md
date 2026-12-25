> English translation of [project_md/concept.md](../../project_md/concept.md). The German original is authoritative.

# CaYu CMS — Concept

As of: 2026-10-23, extended 2026-11-08 (§5 status, §8 name, §13 new version and moving)

## 1. The idea in one sentence

**The website you don't have to worry about.** A lean, secure open-source CMS that lets
small organizations maintain a beautiful, fast, GDPR-compliant website — without plugins, without
security-update stress, without technical knowledge.

## 2. Why? (The problem)

WordPress runs a large part of the web, but for small websites it brings a lot of baggage:

- **Security**: Most vulnerabilities are in plugins and themes. Every page is built dynamically
  (PHP + database) on every request → large attack surface. `/wp-admin` is constantly under brute-force attack.
- **Maintenance effort**: Core, plugin and theme updates, otherwise it gets dangerous. Updates break sites.
- **Complexity**: Contact form, SEO, caching, security, cookie banner each need their own plugin.
- **Privacy**: Google Fonts, external scripts, tracking — often added unnoticed by themes/plugins.

Important: The problem is not "PHP" but the **architecture** (dynamic + open plugins).
That is why CaYu CMS is not promoted as "Java instead of PHP" but as **"secure by architecture"**.

## 3. Target audience

- Medical practices, therapists, law firms
- Tradespeople, small shops, restaurants
- Clubs and associations, municipalities, small organizations
- Agencies/freelancers who look after such sites for clients and want little maintenance effort

**Not** the target audience: shops, communities, large portals, developers who want to program everything themselves.

## 4. Positioning: less, but better

| WordPress | CaYu CMS |
|---|---|
| Every page is built dynamically on every request | Pages are **generated statically** on save — publicly only HTML files |
| Plugins for everything (main source of vulnerabilities) | Important features **built in and reviewed**, no third-party plugins in the core |
| Public site constantly needs updates | Public site has no executable code → nothing to patch |
| Password login at a well-known URL | **Passkeys**, admin optionally reachable only internally/via VPN |
| Web space, DB, FTP, caching plugin, security plugin | **One Docker command** incl. HTTPS |
| GDPR via plugins | **Out of the box**: no external resources, cookie-free, legal notice/privacy policy templates |
| Accessibility via plugins/themes, often incomplete | **Out of the box** WCAG 2.1 AA / BITV 2.0, the editor helps (alt text, headings, contrast) |
| Thousands of themes of varying quality | 3–5 good templates, customizable via design tokens (logo, colors, font) |

### Deliberately left out

- Plugin and theme marketplace
- Comments, shop, forums, members' areas
- Multisite — deliberately: one installation = one website. Many websites (a service for schools, clubs, municipalities,
  school authorities with several schools) = many installations, managed e.g. with Kubernetes. This keeps data
  separate, export/moving simple, and an error affects only one website (decided 2026-11-12)
- Custom template programming by end users

## 5. MVP scope

1. **Pages** and **posts/news**
2. **Block editor**: text, heading, image, gallery, button, columns, map (without Google), contact form
3. **Media**: upload, automatically resized, WebP, alt texts
4. **Navigation**: menu + footer
5. **Design**: logo, colors, font (tokens), 3 templates
6. **SEO basics**: title, description, clean URLs, sitemap, robots.txt
7. **Contact form → email** (the only dynamic public endpoint, with spam protection without a captcha service)
8. **Legal**: legal notice (Impressum) and privacy policy templates
9. **Import from WordPress** (WXR export) — strongest argument for people switching; since 2026-11-08: becomes its own template,
   the website stays untouched (see §13)
10. **Backup/export** with one click (content + media as an archive) — and **import** of the same format (2026-11-08)
11. **Login with passkeys**, roles: admin, editor

Later (after MVP): preview links, appointments/opening-hours block,
extensions in a sandbox.

## 6. What is taken over from Praxisflow

| Praxisflow | CaYu CMS |
|---|---|
| Form builder (Sortable.js, JSON schema rendering) | Basis for the block editor |
| design-system (M3 tokens) | Basis for templates/themes |
| White label (logo/colors per practice) | Design settings of the website |
| i18n DE/EN/TR | Multilingual admin UI, later multilingual pages |
| Docker + Caddy + Let's Encrypt (deSEC) | One-command installation with HTTPS |
| Playwright E2E | Tests for the editor and generated pages |
| Gradle/buildSrc/conventions | identical |

Keycloak is **not** taken over — too heavy for "lean". Login directly in Quarkus (WebAuthn/passkeys),
emergency access via a one-time link (email or command line). Decided 2026-10-23.

## 7. Open source

- Public repo (GitHub), name **CaYu CMS**
- License: **AGPL-3.0** (decided 2026-10-23, file `LICENSE`)
  - Hosters/providers must give back changes; protects against "cloud freeloading"
  - Users and website content are not affected
  - Switching to Apache-2.0 later is possible as long as Yusuf is the sole author (no way back)
  - Outside contributions: **DCO** instead of CLA (decided 2026-11-04, see `CONTRIBUTING.md`) — every commit carries
    `Signed-off-by:`. CaYu is meant to help, not to make money; the AGPL fits that permanently. Consequence: a later
    change of license needs the consent of all contributors
- Possible business model later: hosted variant, setup/migration as a service, support

## 8. Open decisions

- [x] License → AGPL-3.0
- [x] Contributions → DCO instead of CLA (2026-11-04)
- [ ] Check name/trademark (DPMA/EUIPO, domain) — until then "CaYu" is a working title; the repo goes public
      once the name is cleared (details in the private documents)
- [x] Database → PostgreSQL (like Praxisflow; Hibernate Reactive cannot do H2/SQLite in production, runs as a container in Docker Compose)
- [x] Login → passkeys directly in Quarkus, no Keycloak
- [x] Editor data format → own block JSON, see architecture.md
- [x] Page building → see §9
- [x] Forms → see §10
- [x] Public sector requirements (core/optional) → see §11
- [x] Multilingualism + Easy Language (Leichte Sprache) → one page, language as a view, see §12

## 9. Page building (decided 2026-10-23)

**Flow for the user**

1. **Website design first** (once, changeable at any time): navigation in four variants — top (logo left,
   menu right; default), top centered, side left, always hamburger —, footer (blocks in the editor, since #45),
   logo, colors, font. On mobile always an automatic hamburger menu. Every variant is tested on desktop and
   phone.
2. **Create a page**: title, address, "show in menu"; choice of **blank page or page template**
   (e.g. contact, team) with sample texts as a starting point — freely editable afterwards.
   **Custom templates** already in the MVP: "save this page as a template".
3. **Place components**. Components are **stacked one below the other**, columns only **inside** a
   component — no free placement, so the page never breaks on a phone.

**Components in the MVP (19, in two waves)**

| Wave | Components |
|---|---|
| 1 | Core: heading, text, image, text+image, tiles, button, form — plus hero, opening hours, contact box, call to action |
| 2 | Team, FAQ (`<details>`, no JS), gallery, quote/review, divider/spacing, latest posts, map (directions), video |

- **Video**: only self-uploaded (no YouTube), with a subtitle file (`.vtt`) for accessibility;
  the media upload allows videos with a size limit for this.
- **Map**: no embedded third-party map. On save, the server generates a map image once from
  OpenStreetMap (with attribution) + a "Plan route" link — visitors load nothing from third-party servers. Decided 2026-10-24: this
  one-time fetch by the server is acceptable.
- **Gallery**: enlarge via a small script, also works without it (link to the image).

**Editing directly in the page**

- The editor looks like the real website (same theme, header, footer).
- Click a text and type (only bold/italic/link), click an image → media picker,
  on hover a toolbar for move/variant/delete.
- Clicking the header opens the menu or design settings; the footer is edited in the editor itself (global, not per page).
- Invisible things (SEO title/description) in a small page settings window; FAQ expanded in the editor;
  placeholders for empty fields; strict filter on paste (e.g. from Word).

**Technology**

- Per component **one** Qute template + data schema + CSS. Website = pure HTML without JS.
- Editor: the same output with markers (`data-cayu-field="…"`) in an `iframe` with the real theme CSS;
  a small editor script makes those spots editable. On adding/changing a variant the
  server re-renders only that component.
- No web components for page components (otherwise everything twice, in JS and Qute). Web components only
  in the admin UI (page list, media, settings).
- Frame in `site_setting` (e.g. `layout = {"nav": "top", "footer": "simple"}`),
  page = list of components in `content`.
- **Themes**: There are core components every theme must support (e.g. heading, text, image,
  text+image, tiles, button, form). A theme may bring its own additional components. When
  switching themes, the content of unknown components stays saved but is not displayed;
  the editor warns ("3 pages use components the new theme doesn't know").
- **Page templates** (bundled and custom) = saved list of components with sample content.

**Customization in three levels**

| Level | For whom | What |
|---|---|---|
| Design settings | everyone | colors, font, corners, spacing → tokens |
| Variants per component | everyone | background, alignment, number of columns |
| Custom CSS | professionals only, under "Advanced" | fixed, documented class names; `@import`/external `url()` blocked |

## 10. Forms (decided 2026-10-23)

Users should be able to build their own forms (appointment request, membership application,
callback request …) — based on the form builder from Praxisflow, with more possibilities.

**Integration**

- Dedicated form editor (field list with settings, like Praxisflow); on the page as the
  "Form" component.
- Website: pure HTML from the generator, browser validation via HTML attributes, no JS needed.
- Submission goes to the only public endpoint `POST /api/form/{formId}`.

**Expansion stages**

| Feature | Stage |
|---|---|
| Field types text, email, phone, choice, date, number, checkbox; required fields | MVP |
| Mandatory consent with a link to the privacy policy (automatic) | MVP |
| Recipient per form | MVP |
| Spam protection without a captcha service (honeypot, time check, rate limit) | MVP |
| Conditional fields (small script, also works without it) | later |
| Multiple steps | later |
| Store submissions (list in admin, CSV export), only with automatic deletion after X days | later |
| File upload by visitors | at the very end, only if really needed |
| Confirmation email to the sender — fixed text only, without the inputs | optional |

Deliberately not: calculations, payments, surveys with evaluation.

**Checks in the backend — everything that comes from the browser is untrusted**

1. **Before reading**: request size limit (e.g. 256 KB without upload), only `POST`, only allowed content types,
   `Origin` = own domain.
2. **Form**: form ID exists and is published; then rate limit per sender (IPv6 per /64), overall limit
   per form and for the whole website (made-up IDs don't count and don't fill the counter); unknown fields → reject.
3. **Spam**: honeypot empty; bots still get "Thank you". *Implemented without a time check* (2026-10-23): pages
   are static and often generated days earlier — without JavaScript the server doesn't know when the page was loaded.
   Instead: honeypot + rate limit + `Origin` check + strict field validation.
4. **Every field against the schema**: required, type/format, maximum length, choice value only from allowed
   options, consent given, evaluate conditional fields on the server (hidden = empty),
   remove control characters, normalize Unicode, never interpret HTML.
5. **Further processing**: no line breaks in subject/Reply-To (header injection); mail as
   text or cleanly escaped HTML; recipient only from the admin setting, never from the request
   (no spam relay); confirmation email only with fixed text.
6. **Response/log**: error messages per field without internals; log only "form, accepted/
   rejected, reason" — never content.

**Additionally for file uploads**: only images/PDF by magic bytes, size limit per file and in total,
re-encode images, never open PDFs, never store publicly, only pass on as a mail attachment and delete.

**Tests**: Every check gets its own test that specifically tries to bypass it.

## 11. Public sector requirements (decided 2026-10-23)

No sales to public authorities planned — but CaYu should meet their requirements
(as a quality benchmark; authorities can deploy it themselves e.g. via openCode.de).
Accessibility is guardrail 6 in CLAUDE.md.

**Fixed in the core (for everyone)**

- Accessibility WCAG 2.1 AA / BITV 2.0 in themes, components, forms, admin
- Editor aids: mandatory alt text, warning on skipped heading levels and weak contrast
- Page template "Accessibility statement" (like legal notice/privacy policy) with a feedback option
- Versions of a page with restore
- Log: who changed/published what and when (events only, no content)
- Search on the website via a static index
- Language per page (`lang`) and Easy Language — implemented as views, see §12

**Optional, off by default**

- Approval by the four-eyes principle (status "In review")
- Login via LDAP/Active Directory/SAML in addition to passkeys
- Finer-grained roles (e.g. only one section editable)

**Already prepared now so it will be easy later**: `page.language`, `page_revision`, `audit_event`
(see architecture.md). Page status stored as text → "In review" later without restructuring.

## 12. Multilingualism and Easy Language (decided 2026-10-23)

**One page, language is just a view** — same principle on the website and in the editor:

- Settings: choose website languages (e.g. German = default, English); switch
  "Offer Easy Language" (default: off).
- Website: language switcher in the navigation, leads to the same page in the other language.
  "Easy Language" (Leichte Sprache) button in the header (only on pages that have such a version), back via
  "Normal language".
- Editor: the same switcher, e.g. `DE | DE Leicht | EN`; you see the same page and fill in the texts
  of the selected view directly. Missing translations are visibly marked.
- Structure (components, images, order) exists only once — texts, title, description per view,
  address per language. Menu labels also per view.
- Per component: "show in: normal / easy / both" — so the Easy Language version can omit
  sections or get additional explanations.
- A page appears in a view only once it is translated there (no half-German-half-English).
- Easy Language is technically a **variant of a language** (`de-x-easy`), HTML stays `lang="de"`.
  The same principle later also supports "Easy Read" for English.
- Every view is its own static page (e.g. `/leichte-sprache/leistungen/`) — no JavaScript,
  works with every screen reader, found by search engines.
- Same principle as the forms in Praxisflow (texts per language, same structure).

## 13. New version, export/import, moving (decided 2026-11-08)

- **Try out a new version:** The website that is online is set aside as an export, its forms stay (hidden in the
  admin) and keep accepting requests; meanwhile the generator writes nothing out. The admin starts
  empty (template or blank). "Put online" (old website kept as a backup) or "Discard and go back" (the new one as
  its own template, the old one back under its ids). Only one version at a time — everyone understands two, nobody five.
- **Export/import:** open format with a version number; import replaces the website under the ids of the export, everything
  validated like an input, with an automatic backup on the server beforehand. People, passkeys, mail server, AI and country
  stay. Earlier versions only on request (may contain things deliberately deleted).
- **WordPress:** becomes its own template ("WordPress: <Name>"), the website stays untouched — people look
  at it and try it out as a new version. Menus (classic and block themes), links, post lists, color.
  Some rework is part of it ("people have to do a little work too").
