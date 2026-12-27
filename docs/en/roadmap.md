> English translation of [project_md/roadmap.md](../../project_md/roadmap.md). The German original is authoritative.

# CaYu CMS — Roadmap

As of: 2026-10-24, last checked off 2026-12-23

## Phase 0 — Foundation ✅ / ⏳

- [x] Project set up (Gradle, buildSrc, version catalog, design-system from Praxisflow)
- [x] `services/core` with status endpoint `/api/status` + test
- [x] Concept, architecture, roadmap
- [x] License: AGPL-3.0
- [x] Database: PostgreSQL, login: passkeys without Keycloak
- [ ] Check name/trademark — see concept.md §8

## Phase 1 — Content & generator (MVP core)

- [x] Database + Flyway `V1__init.sql` (Page, Media, MenuItem, SiteSetting) + repositories
- [x] Content API `/api/admin/pages` (CRUD, draft/published, versions, log)
- [x] Multilingualism + Easy Language (views per page, switcher, hreflang) — concept.md §12
- [x] Component format: schema per component + validation in the backend, missing texts per view
- [x] Components wave 1 (core + hero, opening hours, contact box, call to action) — concept.md §9;
      the "Form" component comes with the forms (phase 3)
- [x] Generator: Qute → `site/` (atomic via releases + symlink), sitemap, robots.txt, 404, languages
- [x] First theme "Klar" on tokens (`services/themes/klar`), mobile menu without JS

## Phase 2 — Admin UI

- [x] API for website settings, home page, menus (`/api/admin/settings/*`, `/api/admin/menus/*`)
- [x] Components wave 2a: team, FAQ, quote/review, gallery, divider/spacing
- [x] Latest posts + post date + overview `/blog/` per language
- [x] Video: own file (MP4/MOV/WebM up to 100 MB, location data removed), subtitles per language, poster image, text version
- [x] Media in releases via hard link instead of copy, media files streamed
- [x] Map (directions): map image fetched once by the server from OpenStreetMap, plan route, attribution
- [x] Map: notice in the editor when the address was changed after creation
- [x] Editor notice: video without subtitles
- [x] Post overview `/blog/`: language switcher and hreflang between the languages
- [x] Page templates: 5 bundled (Contact & directions, Services, Team, About us, FAQ) + "Save as template"

- [x] admin-gui scaffold (Rollup, router, i18n, design-system) — structure like Praxisflow
- [x] Page list: language status, publish/unpublish/delete, "New page"
- [x] E2E tests (Playwright): admin, website without third-party resources/JS, accessibility (axe-core)
- [x] Editor directly in the page (iframe, language switcher, missing texts, component toolbar, sidebar, autosave)
- [x] Move components via drag & drop (native HTML drag & drop, no library; keyboard still via ↑ ↓)
- [x] Show and restore versions in the editor (saves by one person within 10 minutes = one version)
- [x] Media management (upload with magic bytes, re-encoding, EXIF rotation, versions + srcset, alt texts per language, image picker in the editor)
- [x] WebP output (libwebp via the Foreign Function API, `<picture>` with JPEG/PNG as fallback)
- [x] Image cropping for team photos: drag and zoom in the editor, the website gets the crop as a separate file (original stays)
- [ ] Image cropping also for cards, text and image, hero — same module (CropHandle.js), only when requested — #19
- [x] Menu + footer (UI)
- [x] Settings: name, home page, languages (de, en, tr, fr, es, it, pl), Easy Language
- [x] Design settings: 14 checked color palettes, 4 navigation variants, corners, font, logo
- [x] Footer from blocks in the editor, columns selectable, draft + publish (#45; replaces the simple / multi-column variants)
- [x] Sticky header (large screens only)
- [x] Button in the menu (one main item as a button, e.g. "Request appointment")
- [x] Contact bar above the header — #24 (2026-12-14): switched on in the design, off by default; phone, email, link to the opening hours
- [x] Five more styles: Elegant, Frisch, Klassisch, Minimal, Freundlich
- [x] More local fonts (OFL) to choose from — #11 (2026-12-14): Lexend, Open Sans, Fira Sans, Merriweather

## Phase 3 — Security & operations

- [x] Login with passkeys (WebAuthn), setup code, invitations, roles ADMIN/EDITOR, user management, admin token for scripts
- [x] Emergency access (lost passkey of the only admin) via command line
- [x] Endpoints without an access rule are closed instead of open (`deny-unannotated-endpoints`); a test finds all endpoints itself
      and checks 401/403, only known ones are public
- [x] "My sign-in" ("Meine Anmeldung"): see your own devices, add one yourself, remove a lost one (never the last); admins block
      individual devices of others; help for computers without a fingerprint reader; guide `anleitung-anmeldung.md`
- [x] Repeated passkey confirmation for rare, dangerous actions (people, roles, devices, export, mail server,
      AI access, form recipients and targets), valid for 15 minutes in the same browser; deliberately cannot be turned off
- [x] Sign out everywhere: sessions carry a generation (`app_user.session_generation`); "Sign out on all other devices"
      and every blocked device increment it → old sessions immediately invalid (401); sign-in via
      `/api/auth/login` instead of the extension's endpoint
- [x] Forms MVP (concept.md §10): form editor, field types, required fields, recipient per form,
      mandatory consent, sending mail, all backend checks each with its own test
- [x] Spam protection without a captcha service: honeypot, origin check, rate limit per IP and form (without time check, see §10)
- [x] Docker Compose: Caddy + core + PostgreSQL, security headers, admin only from private networks (tested locally)
- [x] One-command installation for servers (`scripts/install.sh`: HTTPS via Let's Encrypt, SMTP, keys, admin access switchable)
- [x] Mail server for forms configurable in the admin (password sealed, test mail before saving, without restart)
- [x] Form to an endpoint (webhook, signed JSON) instead of by mail — if it doesn't respond, by mail with a notice
- [x] Try the installation on a real server (VPS with domain) — rehearsed beforehand with `scripts/install-test.sh`
      (fresh "server" via Docker in Docker, 11-08: runs through, country Austria, without Java on the server);
      2026-11-12 on netcup (Debian 13) → https://demo.cayu.de, several updates with `docker.sh update` since
- [x] `install.sh` offers to set up Docker if it is missing (official script, curl gets installed; as a
      normal user via sudo and the docker group) — tried on Debian 12 (11-08)
- [x] Server health: `/q/health/ready` for Docker, "Server health" card ("Zustand des Servers") in the admin (database, space,
      last website build) — also during a new version (build in memory)
- [x] `docker.sh up` reports a failed build instead of saying "running" with the old state
- [x] `install.sh` asks for the country (default DE; calling code, trunk prefix, address format from `countries.json`) and suggests
  its time zone (the server's, if it belongs to it, otherwise the first from `country-time-zones.json`); everything via
  Flyway placeholders into the country setting of a new website (`CAYU_COUNTRY`, `CAYU_PHONE_CODE`, `CAYU_TRUNK_PREFIX` — "-" = none —,
  `CAYU_ADDRESS_ORDER`, `CAYU_TIME_ZONE`)
- [x] Harden the server (`scripts/secure-server.sh`, `install.sh` offers it): security updates automatic
      (`unattended-upgrades`, reboot if needed at 4:30 after the backup), SSH only with a key, root only with a key —
      **only if the current session itself came in with a key** (otherwise `ssh-copy-id` instructions, nothing changed);
      log limits for Docker (`docker-compose.yml`, 3 × 10 MB); `fail2ban` (11-14: 5 failed attempts in 10 min. → blocked 1 hour,
      longer on repetition up to 1 week, never private networks; reads the journal of `ssh.service`, because Debian 13 logs via
      `sshd-session`). Reason for fail2ban: ~21,000 failed attempts in 48 hours on the demo, harmless without passwords,
      but noise in the log. Deliberately left out: firewall (Docker opens its ports bypassing
      `ufw`, only 22/80/443 are open anyway), banning root entirely
      (own user with sudo = one more step for the target audience). Reason: 9,600 password attempts on the demo's first day
- [x] Warning mail via the configured SMTP: website not reachable from outside, HTTPS certificate expiring, backup missing
      or older than 26 h, disk almost full (under 2 GB / 10 %), plus the existing checks; mail on new issues, on resolved ones and
      daily as a reminder; recipient under email sending ("Warnings to" / „Warnungen an“, empty = main address). Not possible: server completely
      off — that would need a check from outside
- [x] Automatic CaYu updates — #25 (2026-12-21, see `update-strategie.md`): fixes at night, new versions at the push of a button in the admin; stays manual: major OS upgrades,
      Docker itself, reacting to warnings
- [x] CSP/security headers, E2E test "no external resources" (demo pages and every component)
- [x] E2E accessibility check (axe-core) for themes, components (all 14 color palettes), admin including dialogs
- [x] Editor aids: notice for missing alt text and skipped heading levels (contrast: only checked palettes, all tested via E2E)
- [x] Alt text truly mandatory with the option "decorative image" (per use; without a description the language does not go online)
- [x] Show the log in the admin (audit_event, with names even after deletion; autosave only once per session);
      since 11-05 with search, filters, sorting and paging
- [x] Log: delete entries automatically after 365 days (GDPR, contains personal data)

## Phase 4 — Switchers & release

- [ ] **Downloadable files (Atanas's idea, 11-16) — before the pilot schools in December:** #1 — PDFs are already in the
      media but can't be offered anywhere. 1) "File" as a target in the link dialog (PDF from the media, link shows type and
      size, e.g. "Parents' letter (PDF, 240 KB)", notice "Link to a PDF" as before, nothing blocked); 2) "Downloads" block
      (list with title, type, size) for the school template. PDF only; only linked PDFs go onto the website.
      Not to be confused with: the **PDF check against PDF/UA** is in the funding application (module 2) and will only be built with the funding.
- [x] WordPress import (WXR): pages, posts, images with alt texts as drafts, report on what was left out
- [x] WordPress import tested with real exports (11-08: official theme test data, OceanWP demos, WordPress.com,
      Twenty Twenty-Five): becomes its own template ("WordPress: <Name>"), the website stays untouched; menus
      (nav_menu_item and wp_navigation of block themes), links to the old website → new addresses, post lists
      (wp:query) → "Latest posts", color from wp_global_styles; fixed: https namespace of current exports,
      base_blog_url, text in square brackets, &amp;
- [ ] WordPress images from another subdomain (files.wordpress.com) and via redirects — #7 — security rule
      (SSRF), Yusuf decides
- [x] Backup + restore (`docker.sh backup`/`restore`, automatically every night, the last 14)
- [x] Export in the admin (ZIP: content.json in an open format + original media + LIESMICH.txt)
- [x] Import of a CaYu export (moving without server access, sharing with others, basis for the parallel version): replaces the website under the ids of the export, everything validated like an input, backup on the server beforehand; export with menu button, additional recipients, without AI key, earlier versions on request (format 4)
- [x] Try out a new version (website templates): the website online stays out there (generator waits) together with its forms (hidden in the admin), the admin starts empty (template or blank); "Put this version online" (old one as a backup) or "Discard and go back" (new one as its own template, old one back under its ids); media, people, page templates shared
- [x] Form builder like in Praxisflow, with steps, hint texts and conditional fields
- [x] Legal notice/privacy policy templates + "Accessibility statement" with a feedback option (placeholders [[…]] keep pages offline until they are filled in)
- [x] Website templates: 5 industries (practice, vet, trades, club, café/shop), view as a whole website beforehand (also phone width); online only with legal notice, privacy policy and confirmed responsibility
- [x] Custom website templates: save the website as a template, view, apply, delete
- [x] Update a custom website template (the website remembers its template: update or save as new)
- [x] Edit a website template: the website becomes the template, the current state is saved beforehand in its template or as a new one
- [x] Download a website template as ZIP and upload it into another CaYu (format version, validated like input/upload); WordPress import on the same page
- [x] Search on the website via a static index (per language, without JavaScript a list of all pages)
- [x] Switch "Search engines may find the website" (2026-11-12): off → robots.txt `Disallow`, `noindex` in every page
- [x] 2 more themes: "Sanft" (warm) and "Solide" (matter-of-fact), selectable under Design — all checked with all palettes
- [x] Website width under Design (2026-11-13): Normal / Wide / Very wide (page ≈ 1150 / 1450 / 1900 px, body text along with it) —
      levels instead of percent so lines stay readable; E2E measures all 8 styles with large and small windows
- [x] Sign language (DGS) on the home page — mandatory for public bodies (municipalities, authorities; BITV 2.0 /
      state law, in Berlin BIKTG — schools/daycare largely exempt there, except for "essential information"): e.g. a "Video in sign language" component with a link in the header like "Easy Language";
      content according to BITV: what the website is about, how to find your way around, where the accessibility statement is
      → implemented 2026-11-02: page template "German Sign Language" („Deutsche Gebärdensprache“, offline until the video is there), "Sign language" link in the
        header of every page and at the top of the accessibility statement; official DGS logo still open (clarify usage rights)
- [ ] "Technical check" page ("Technische Prüfung") — #12 (admins, under Accessibility): axe-core in the person's browser across all pages
      and languages of the website as they are online — downloadable report (date, tool, pages, result),
      as evidence for authorities or an annex to the accessibility statement; no check on publishing
      (content is checked by the content check, technology and colors are checked — custom colors already on save)
- [ ] Self-assessment / accessibility conformance report — #13 (ACR according to EN 301 549, VPAT template "INT", self-written,
      free of charge): website and admin, incl. chapter 11.8 (authoring tools: mandatory alt text,
      heading notice, subtitle notice, checked palettes, axe E2E) — evidence for schools/municipalities,
      link in README and project page
- [ ] Template for a data processing agreement (DPA/AVV, Art. 28 GDPR) — #14 including technical and organizational measures —
      needed as soon as CaYu is hosted for schools/clubs (no code, a document)
- [x] "Events" block („Termine“): date (also multi-day), time, location, note; sorted by time, past ones disappear
      (website is regenerated every night), in the editor it stays marked as "Past"
- [x] Multi-day events: the time is shown on its day ("Fr., 6. November 2026, 18:00 – So., 8. November 2026, 14:00"),
      same time every day → into the note; template dates from the day of opening (`$date:+21:fri`, template format 3)
- [x] Website templates with Easy Language (`"easyLanguage": true`, texts in `de-x-easy`, `easyTitle` per page)
- [x] Website template "School" — done (home, Our school, For parents, school meals, events with all cases,
      enrollment, contact, two parents' letters as posts, home + contact in Easy Language, four CC0 photos).
      Originally planned: (general, Berlin notes as placeholders): legal notice with the school authority ("Bezirksamt … von Berlin, vertreten durch …"),
      head of school + deputy, contact of the data protection officer (mandatory according to the data protection letter of the
      school data protection officers, Nov. 2022) as placeholder [[…]]; blocks for events, cancellations, parents' evenings
      (= "essential information" that must be accessible even at schools according to BIKTG Bln § 4); fits the DPA template
- [x] Design of the "Praxis" (practice) template like good doctors' websites — #15 (research 2026-11-20, built 11-28): style Sanft, color `violet` (muted
      lilac instead of practice blue), white background, font `source` (serif headings)
- [x] WCAG 2.2 (axe tags `wcag22aa`) and 320 px width (WCAG 1.4.10) in the E2E tests, fix errors found
- [ ] BIK BITV test of the demo website — #16 (ideally all three styles) — costs money, at the latest before CaYu is offered
      to municipalities/authorities; link the result publicly
- [x] **Implement the update strategy** (before v0.1, Yusuf 2026-11-02: "otherwise nothing makes sense") — see
      `update-strategie.md`: ~~format version for page content~~ (11-04), ~~safe update procedure with lock,
      backup, health check and automatic rollback~~ (11-06, `scripts/update-test.sh`), an aborted
      update is detected (11-28), ready-made images instead of building on the server — #17 (12-18), signed versions (12-23)
- [x] Update test from the previous version automatically, every night (2026-12-23, `scripts/update-from-release-test.sh`)
- [ ] Second place for the images — #53
- [x] README, installation guide, public repo (Codeberg, public since 2026-11-25), `CONTRIBUTING.md` with DCO,
      `SECURITY.md`, `CHANGELOG.md`, issue templates; open tasks have been tickets on Codeberg since 2026-11-28
- [x] Publish v0.1 — #18 (2026-12-18; latest 0.4.0 on 12-27)

## Later

- [x] **Gallery: many images, space-saving** (Yusuf, 2026-11-26, built 11-27): new gallery setting "Display" („Anzeige“) — *all* (as today),
      *2 rows + "Show all N images"* (HTML `<details>`, no script) or *one row to scroll through* (CSS
      `scroll-snap`; arrows with `::scroll-button` where the browser supports it, otherwise swipe/scroll; named region operable
      with Tab and arrow keys; no motion with `prefers-reduced-motion`). In `basis`, so for all styles; E2E with
      axe. No JavaScript on the website. Estimated 3–4 hours.

- [x] **Without Python** (Yusuf, 2026-11-26, done 11-26: template format 8, template "demo", JSON is the source): Python is currently in `scripts/demo.py` (demo content via the API),
      `scripts/site-templates.py` (generates the `site.json` of the website templates, developers only) and one line each in
      `check-aborts.sh`/`update-test.sh` (reading JSON). Plan: the demo becomes a **website template** (shows every block
      once, DE/EN/Easy Language, with photos and video), `docker.sh demo` applies it with one `curl` — no duplicate
      maintenance anymore, switch E2E (`test-site.js`, `design-state.js`) to it. `site-templates.py`: maintain the templates directly as JSON
      or as a Java test that writes them. Then remove `python3` from the installation prerequisites.

- [x] **Extract a style base** (Yusuf, 2026-11-25, done 11-26): `services/themes/basis/` with all HTML templates and
      all shared CSS, not selectable; `klar` a style like the others (`"base": "basis"`, own `theme.css`,
      now with a frosted-glass header). All nine styles checked to be pixel-identical. Deliberately **not**: taking klar's look out of
      `basis` (Yusuf) — the other styles build on it; a style changes only in its own file
- [x] **Roles as a table, user ↔ role m:n, with owner** — #2 (built 2026-12-07 as V6; the mail to all admins on a
      change is still missing: people have no email address) (Yusuf, 2026-11-23, after the application, with the
      security review): table `role` (fixed by CaYu: ADMIN, EDITOR, OWNER — cannot be created in the
      admin) + mapping `user_role` (user_id, role_id), column `app_user.role` goes away; migration V3
      takes over the existing roles (demo, Kenan). **Owner** = role OWNER in addition to ADMIN, exactly one
      (rule in the database), by default whoever set up CaYu: other admins cannot delete them, cannot take away
      ADMIN, cannot remove their passkeys; handed over only by themselves; emergency: command on the
      server (like `docker.sh recovery`). Mail to all admins when someone becomes admin or stops being one. Later
      a mapping can be limited to a section ("rights per section", gap from the tender analysis)
- [x] **Rights per area** — #34 (built 2026-12-07 as V7, Yusuf's decisions): area = a menu item with its sub-items,
      anchored on the page (`user_area`), new sub-pages belong to it by themselves. Editorial team only; without an area
      the whole website. New pages only in the own area, as a sub-item in the menu; the page at the top of the area
      stays. Media: everyone sees and uploads, changes/deletes only their own (`media_uploader`). Menu, settings,
      addresses, page templates, posts stay closed. The server checks every request (`AreaService`)
- [x] **Four-eyes principle (approval)** — #8 on top of the m:n roles (Yusuf, 2026-11-23, built 12-08; admins may also publish their own changes): off by default, a
      switch under Settings. When it's on, editors may only "Submit for approval"; only someone who
      has the Approval role (or ADMIN) **and did not make the last change to the page themselves** may publish; mail to the approvers,
      reject with a short reason, everything in the log. Appears in almost every tender (analysis 11-23)
- [x] Automatic metadata, without new fields — #9 (2026-11-23, built 12-17): **preview when sharing** (Open Graph:
      title, description, first image of the page — parents' letters/events get shared in messenger groups) and
      **structured data** (schema.org from address, phone, opening hours, events, posts; required in
      tenders). There is a sitemap (`sitemap.xml`). Keywords deliberately not (ignored by search engines)
- [x] Custom CSS for professionals — #20 (2026-12-21, `eigenes-css.md`): admins only, under Design, validated on save (no url()/@import/@font-face, up to 20 KB), own file after the style, accessibility checked with axe-core in the browser, off switch; stable class names documented
- [x] Editor aid (done with the accessibility notices, 11-01): notice for meaningless link texts ("click here", "more", "link", bare URL) and for several identical link texts with different targets (WCAG 2.4.4) — like the alt text/heading notices, does not block
- [x] AI accessibility check (2026-11-02): off by default, admins switch it on (Mistral/EU, Ollama/local, OpenAI,
      Anthropic, custom address — directly via HTTP, no SDK), key encrypted, photos only with a separate checkbox;
      at the push of a button per page (overview, editor, before publishing), warning before sending, result as
      "AI" notices, nothing stored
- [ ] **AI website assistant — #21 — big item (Yusuf, 2026-11-02):** "A finished, accessible website in 5 minutes".
      Someone says what they do for a living and what they want — the AI builds a whole website from it as a **draft**.
      - Flow: a few simple questions (What do you do? Where? For whom? What matters? Calm/bold look?) →
        AI generates a website template in the existing format (pages, blocks, menu, style, color, font; on request
        an Easy Language version) → **preview of the whole website** (already exists for templates) → apply
        or regenerate → keep working in the editor
      - The AI only chooses from checked blocks, styles and colors; its result is validated like any input
        (schema, contrast, accessibility notices) — it cannot break accessibility
      - **Invent nothing:** phone, opening hours, years, qualifications, names → placeholders [[…]]; such
        pages only go online once a human has filled them in
      - Legal notice, privacy policy, accessibility statement **never from the AI**, always from the templates
      - Photos: own or neutral free photos, no AI images of "our team"
      - Off by default; only what the person writes into the questions goes to the chosen service (like the AI check)
      - Builds on: website template format + preview + validation, AI connection of the AI check (Claude, Mistral, Ollama)
      - Estimated effort 1–2 weeks; a strong argument against website builders for clubs, practices, trades
- [ ] AI help in the admin — #27 — (after v0.1, decided 2026-10-31): **off by default**, only in the admin, never
      on the website (stays static), the result is always only a **draft** that a human checks; own API key
      or EU provider/local model
      - Before use a notice: what goes to which provider, "please don't enter patient/personal data"
      - The customer decides on and is responsible for the content: AI texts only go online after confirmed responsibility (as with
        the website templates), placeholders [[…]] stay until a human fills them in
      - If our hosting provides the AI access: DPA with the AI provider, passed on to the customers; own key →
        the customer is responsible themselves
      1. **Suggest a design** (first): from a short description ("GP practice, calm, friendly") choose style,
         palette, font, background, menu variant — only from the checked options, accessibility stays
         safe; deriving the color from the logo also works entirely without AI (locally)
      2. Website from a description → its own big item "AI website assistant" (above)
      3. Easy Language suggestion for a text (draft)
- [x] Website country (2026-11-04, 42ea0c0, d79f658): controls **only the presentation** — phone (calling code), address
      (postal code before/after city), date and time from language and country; chosen from a searchable list. Law,
      mandatory pages, sign language and the statement are up to the people, templates only suggest (the plan "law
      per country" was built and deliberately reverted, 63ad4aa)
- [x] Menu with three levels (2026-11-04, aa7f915, ccfc08e, 5161165): data and API, second tab row and breadcrumbs
      on the website, admin
- [ ] Idea: publish the website to cheap web space — #22 — CaYu runs on your own PC/Mac (Docker), a button
      "Publish to web space" uploads only the finished static files (SFTP/FTP); the web space needs no
      PHP/no database, nothing to hack. **Open: forms** (the only dynamic part, `/api/form/*` needs the
      backend online). Java/Docker don't run on web space (usually only PHP there). Possible solution: **central
      form service** on our server for all web space customers — the form part of core as its own small service
      (Quarkus, possibly native): form ID per customer, only registered domains, validation/spam protection/mail/webhook as in
      core, stores nothing; DPA needed; as a paid service; open source → can also be self-hosted; possibly the same
      service as the "relay" of the appointment booking idea. Editing only from that PC, backups local
- [x] Open feed — #10 (2026-12-17): news as Atom, events as iCal, as static files so other services can fetch the content
      of a website
- [ ] Idea (low priority, 23 December 2026): read-only interface for content — other programs (an app, a screen on site)
      fetch content as JSON without being able to change anything. Two separate ways: **public** — JSON files, generated
      on publishing, no login, only what is on the website anyway; **partners only** — a separate address in the
      backend, read-only, one token per partner, each can be revoked, only released content. Not through `/api/admin/*`
      (write access, drafts, internal format). With a format version and a description of the fields. Only when a
      customer asks for it
- [ ] Register the form endpoint with a client certificate (mTLS) — #23 — only when someone needs it (banks, authorities, large practice systems)
- Forms: store submissions (with automatic deletion), file upload
- Optional, off by default: login via LDAP/AD/SAML (OIDC exists since 2026-12-16 — #33)

- Preview links (a draft for people without a login)
- "Appointment booking" block for practices (booking via Praxisflow, concept: `../Praxisflow/project_md/konzept-terminbuchung.md`)
- Extensions in a sandbox
