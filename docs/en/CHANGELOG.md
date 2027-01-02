> English translation of [CHANGELOG.md](../../CHANGELOG.md). The German original is authoritative.

# Changes

What is new in CaYu CMS, in everyday language. The details are in the Git history, open tasks in the
[tickets](https://codeberg.org/cayu-cms/cayu-cms/issues).

## Not yet released

- New area "Notices" and block "Pinboard": short notes such as "Jumper found" or "Helpers wanted", with title, text and "Visible until",
  plus a photo and a link if you like. Four weeks are suggested, you can choose any day. After its last day the note disappears from the
  website by itself. It stays in the admin area and can be put up again. The pinboard shows all notes on a page of its own, or the latest
  three, for example on the home page. Notes can also be changed and deleted one by one right in the page.
  Only your own people can put up notes, and the four-eyes principle applies here too.
- Design: the preview on the right shows every choice at once, without saving. The website only changes with "Apply". Leaving the page
  before that asks first. When you set the accent colour back to "Automatic", the colour sketches no longer show the old colour either.
- Design, "Colour of the menu": the header with logo and menu can have a colour of its own, whatever the background of the page: white,
  lightly tinted, in your main colour or dark. Without a choice it stays the way the style shows it, so your website looks the same after
  the update.
- Design, "See-through over the start image": when a page starts with a large background image, logo and menu lie see-through on
  it. This needs a light logo. On all other pages the header shows the "Colour of the menu".
- Block "Hero" with a background image: the text can stay on half the width. On a large screen it then no longer covers what the photo
  shows on the other side.
- Cards: upright and wide photos side by side can be cropped to the same shape ("Shape of the images"). The titles below then stand
  in one line.
- Icons: WhatsApp is now available for buttons, cards and the menu too.
- Contact bar: on a phone, telephone, email and opening hours are a little further apart and easier to tap.

## 0.4.1 — 2026-12-28

- Security: the part that cleans formatted texts of harmful code is up to date (CVE-2025-66021). Also stricter rules for the
  browser, and the server refuses two kinds of requests a website never needs.
- Updates: if Codeberg does not answer at night, the server tries three more times instead of waiting for the next night. A click on
  "Update now" is no longer lost then.
- Settings, "Version": it now says when the server last looked for new versions. If that is too long ago, it no longer says
  "This is the newest version".
- Choosing a picture: the dialog has a button to close it at the top.

## 0.4.0 — 2026-12-27

- Block "Donations": the bank account with holder, IBAN and reference, beside it a QR code. Whoever scans it with their banking app gets
  the transfer already filled in, without typing errors. Everyone chooses the amount themselves, or you set one. On the phone the button
  "Copy IBAN" helps. CaYu does not accept an IBAN with a typing error. The code is for transfers in euros (SEPA).
  An own website template does not contain the IBAN, so nobody collects for the account of another by mistake.
- Rights of the editorial team are kept: when the page of an area was deleted, a website imported or a new version started, a
  person with an area could afterwards change the whole website. Now they stay limited, and if the page comes back, their area
  counts again. The same for categories of dates. **Please check once:** areas already lost before this update cannot be
  restored. Under "Users" those people show "Whole website" or "All dates".
- Nobody locks themselves out any more: while signing in with password and code is switched off, it no longer counts as a way in.
  The last passkey and the last connection with the login of the school or company can then not be removed. The last admin who can
  really sign in stays as well.
- Four-eyes principle: the date of a published post and a postal address shown on the website used to go online at once without
  approval. Now only people who may approve change them. The editorial team can still prepare a new address for a draft.
- Media library: a changed picture description or a new file name is now on the website at once. Until now the old description stayed there
  until something was published again. With the four-eyes principle, only people who may approve change them for pictures the website shows.
  For all other pictures the editorial team still may.
- Media library: the logo and pictures in the footer can no longer be deleted while they are used there. Until now they disappeared from the
  website without a word.
- Log: "Edit template" and "New version" keep the previous website as an own template. Now the log says so, too.
- Menu and addresses: after saving, the admin shows exactly what was stored.
- Updates: if new images could not be fetched, the update still said everything was up to date. Now it says that they could not.
- Export: the file only holds settings that belong to the content of the website. The mail addresses for warnings and for registrations for
  dates used to be in it. Of a webhook it only says that there was one: its address can hold a key. After an import you set it up again.
  Older export files can still be brought in. **Did you pass on an export?** Then check whether a webhook address held a key, and replace it.
- Log: when the admin signs somebody off from a date, the log now says so, with the date and without the name of the person.
- Social media: when a WordPress import brings profiles, a draft of the footer saved before now takes them over, too. Until now they
  disappeared again as soon as the footer was published. If the draft has profiles already, those stay.
- Forms: when two people have the same form open, the second one no longer overwrites the changes of the first without noticing. On saving,
  CaYu says that the form was changed in the meantime. For pages this was so already.
- Short faults: when the database does not answer for a moment, CaYu now says so. Until now it looked in some places as if a page or a form
  no longer existed, and a second version of the accessibility statement could come into being. When putting the website online for the
  first time, pages stayed drafts without a word. When the disk is full, the video is no longer said to be broken.
- Four-eyes principle: when the website could not be generated after publishing, the page kept "waiting for approval" although it had been
  approved. Now the approval is done. The "is online" mail is only sent when the page really is online.
  The same now holds when the whole website or a new version goes online: pages handed in then no longer wait for approval, and whoever handed
  them in gets the mail.
- Import and "new version": afterwards, the registration for dates and the frame for other programs no longer refer to pages that do not
  exist any more. A new version now also starts without the old footer. If you go back, it is there again.
- Log: the search now takes `%` and `_` literally. Until now `_` found almost every entry.
- Dates: while people are signed up, registration for a date can no longer be switched off. Until now names and e-mail addresses then stayed
  stored without anybody being able to see or delete them, until they were deleted by themselves after the date. **Have you switched
  registration off before?** Switch it on again for that date, then you see the list.
- Additional programs: while a required field of one of their blocks is empty, the page cannot be published, as with CaYu's own blocks. If the
  program does not answer at the moment, that holds nobody up.
- Additional programs: in `CAYU_EXTENSIONS` each entry may stand on a line of its own, as in `CAYU_EXTENSION_BLOCKS` already.
- Forms: when the editorial team makes a page from an own page template, it no longer takes over a target an admin had chosen for
  the form. The answers then go to the recipient of the form until an admin chooses a target.
- People with areas now see only their own pages in the accessibility hints and among the pages waiting for review, too.
- Import: registrations for dates are kept if the date is in the file, too. Until now every import deleted all registrations and
  waiting lists. Only a date that is missing in the file is deleted with its registrations. The question before the import says so.
- Import: if the file of a single picture was missing on the server, the whole export could not be brought back, not even the
  automatic backup. Now everything else comes in, and the admin says how many pictures or files are missing.
- "Edit template": if the template is faulty, the website stays as it was. Until now it was emptied first and then stayed empty. An
  uploaded template (ZIP) is also checked more closely: unknown kinds of pages and unknown page templates are noticed while
  uploading.
- Own templates: if something goes wrong on the server while a template is brought up to date, the previous template is kept. Until now
  it could disappear from the list.
- Sending e-mail: whoever saved the details of the installation in the admin for the first time lost the password, and the forms could no
  longer send mails. Now it is kept. For another server or port the admin asks for the password again. **Please check once:** if no mails
  of the forms arrive, type the password again under "Settings" in the e-mail section and send a test mail.
- Warnings of the server: without an address for warnings, a problem still counted as reported. Whoever entered the address later heard
  nothing of it for a long time. Now the mail comes with the next check, after about 15 minutes at the latest.
- Updates: while an update runs, CaYu takes no registrations for dates either, and nobody sets up a password or the connection with the
  login of the school or company. If the update went back, that would be lost. The website asks to try again later. Links to confirm from
  mails still work afterwards.
- Updates: a damaged lock no longer locks the admin for good, but for 30 minutes at most.
- Updates: backup, update and restore never run at the same time any more. If an update at night could not even begin, for example without
  a network, it comes again the next night. Until now that version counted as failed for good.
- Bringing back a backup: the current state is backed up first and only replaced once the backup is completely in. A damaged backup no longer
  changes anything. Until now the old state was already deleted then. `reset` and `fresh` now ask before they delete everything (without
  asking: `--yes`).
- “Update now”: if the server cannot store the request, for example because the disk is full, the admin now says so. Until now it said the
  version was not offered.
- Website: in the style “Freundlich” phone and e-mail in the contact bar at the top can be read again. They were dark on the main colour.
- Website: whoever uses the keyboard now sees everywhere where they are, also in the contact bar, in the dark header of “Solide”, in a dark
  footer, on coloured tiles and on large images. The frame there often had almost the colour of the background. Around buttons it is now in
  the main colour instead of black, like for links.
- Search of the website: if the search cannot be loaded, for example without network, it now says so. Until now the page just stayed as it was.
  Two quick searches in a row no longer show hits twice or mixed, and the short text below a hit shows the right place also in long texts with
  “ß”.
- Forms with steps: the Enter key now leads to the next step. Until now nothing happened when a later step had a required field.
- Opening hours: the footer now writes the times like the block on the page. On an English page in the USA the bottom said “09:00” and the
  top “9:00 AM”.
- Header that stays at the top: it no longer covers the place a link jumps to, nor the image beside a long text.
- Styles “Elegant”, “Sanft” and “Freundlich”: subheadings in texts, titles of events and form steps and the headings of the footer now have the
  font of the other headings too.
- An image over the whole width now really reaches the edges and no longer has round corners or a frame in any style.
- Printing the website: everything can be read well on paper, also title images, coloured tiles and dark footers. Answers below questions and
  text versions of videos are printed too, menu and search are not.
- In the contrast mode of Windows buttons, cards and questions have a border. Screen readers relate the title of a video correctly.
- Menu and forms: whoever leaves the page without saving is now asked first. Until now the changes were gone without a question. What you
  go on typing while it is being saved stays, for your own CSS too. More targets and the address for the answers are no longer lost when
  you look at a field in between.
- Forms: a condition “Only when …” that no longer fits is now removed, and the form builder says which field is now always visible. This
  happens for example when you delete the answer it looks at or move the field further up. Until now the form could then not be saved,
  and some field settings only showed an error message.
- Forms: a double click on “New form” makes only one form.
- Accessibility: own words not saved yet stay when you choose not to have a word of a hint reported any more, or go on typing while saving.
- Settings: after an export was brought in they show the name, languages and start page of the file at once. Until now the old ones stayed
  there, and “Save” wrote them over the website brought in.
- Editor: whoever quickly goes to another page no longer loses the last change, nor one of the footer. If saving does not work, CaYu asks
  before leaving. “Publish” only goes on once page and footer are saved. Until now it could say “Published” although the last change was
  missing.
- Editor: when the language is switched quickly, the preview always shows the one chosen last, and a text typed goes into the language it is
  shown in. Two fields of an address changed one shortly after the other are both kept.
- New page: if only the menu entry cannot be created, for example because the menu is full, CaYu now says that the page exists and is only
  missing in the menu. Until now it showed an error, and on the second try the address was already taken. If somebody changed the menu
  meanwhile, the page still goes below the entry you chose.
- Users: if a new role or “may review” is not saved, for example because you cancel the confirmation with the passkey, the list shows the
  saved state again.
- Design and own CSS: if the preview cannot be loaded, CaYu says so and offers “Load the preview again”. Until now it stayed empty.
- Admin: if the server answers slowly, an older answer no longer overwrites the newer one. This concerns preview, dates, registrations,
  users, the list of pages and the accessibility check. In the check with AI, even the result of another page could appear. Old messages
  and errors are also gone the next time you open a page.
- Admin: more errors are shown instead of nothing happening, for example when sending a page back, deleting a page template or when the media
  do not load. If the server does not answer, that is said, instead of showing the login or “Invitation invalid”.
- Website templates: after “Edit” of a template the buttons stayed disabled until the page was reloaded. This is fixed.
- Copying: if the browser does not allow it, for example without HTTPS, CaYu says so and selects the text. Until now it still said “Link copied”.
- Signing in with a code: a code with a space (“123 456”), as many apps show and copy it, is accepted.
- Time zones and countries: the list shows all entries. Until now it stopped after 50 without saying so.
- List of pages with the four-eyes principle: people who may not approve no longer see “Publish”, and “Delete” only for pages that are not
  online. Until now the buttons always ended with an error. A double click no longer sends anything twice.
- Menu beside the page: “Existing page as a sub entry” sometimes did nothing although a page was chosen. This is fixed.
- Settings: saving builds the website only once, unless you choose another start page.
- Website templates: “Save as new template” now asks for a name before anything is sent.
- Uploading files: if you are no longer signed in, the login appears instead of only an error message.
- Users: when a person is removed, the next one in the list no longer opens.
- Admin without a mouse: the Tab key stays in an open window and no longer jumps behind it. The menus at the top right follow the arrow keys.
  When moving entries in the menu, in the registrations and when renaming a form, the cursor stays where you are.
- Admin enlarged or in contrast mode: the form builder can be used completely at 200 % zoom, and in the contrast mode of Windows you can see
  which field is active.
- Editor: “Choose form” in the preview also works with the keyboard.
- Admin in English: quotation marks, keyboard shortcuts (“Ctrl” instead of “Strg”) and the date pattern in the form builder are now English,
  too. The file name of a map and the example answers when testing an endpoint follow the language of the website.
- Admin: after an error while showing a page it appears again as soon as possible, without reloading.
- Registration for events: requests for made-up events no longer block all forms of the website for an hour.
- Registration for events: clicking “Confirm” several times sends only one mail, and the website is not built again each time.
- Registration for events: if more persons per registration are allowed than there are places, the places are the limit. Until now too many
  persons read “fully booked” although everything was free, or waited on the waiting list for ever.
- Waiting list: if no mail goes out after moving up because the mail server fails, the link to sign off you already have still works.
- Forms: very long answers (over 7,000 characters) in scripts such as Chinese or Hindi now arrive, too. Until now they failed although the form allowed the length.
- WordPress import: a percent sign in the address of a page ("100%-bio") or an empty date no longer ends the import.
- Faulty files and input are refused with a message that explains it instead of "error on the server": logos (SVG), videos, website
  templates, and the map when OpenStreetMap gives no usable answer.
- Website: a single faulty entry, such as a post without a date from an export file changed by hand, no longer keeps the whole website from
  being generated. Only that part is missing then.
- Dates: if "until" lies before the first day, CaYu now tells search engines the same end as the page shows.
- Security: the AI check and the WordPress import only connect to the address that was checked before, as webhooks already do. A name that
  leads elsewhere a moment later no longer takes CaYu into the server's own network.
- Security: Quarkus, the technical basis of CaYu, is updated to 4.0.2.1. This closes two gaps in rules that protect addresses
  (CVE-2026-121844, CVE-2026-121840). Independently of them, the admin checks the rights itself on every request.

## 0.3.0 — 2026-12-23

- Updates are now protected against forgery: every version is signed, and the server checks this before taking it. If the
  signature is wrong, everything stays as it is and a mail is sent. Counts for all updates after this version.
- User guide as a PDF, in German and English: step by step with pictures, from the first sign-in to the
  website being online. `scripts/handbook.sh --en` builds it to match the version, with your own address and contact person
  if you like.

## 0.2.0 — 2026-12-22

- "Put the website online" asks first when the legal notice or privacy policy is not filled in yet. Going online still
  works, the decision stays yours.
- The German admin says "Baustein" everywhere in the editor, before some places said "Komponente".
- Admin: the text on light buttons is a little darker and stays easy to read under the mouse pointer and while clicking
  (contrast 4.5:1 after WCAG 2.2 AA in every state).
- Fixes arrive by themselves at night (new installations): only fixes of the running version, with backup and way back; a
  version that fails is not tried again. Turn on and off: `scripts/docker.sh auto-update on|off`.
- Settings → "Version" shows which version runs and what is new. New features arrive when an admin chooses "Update now"; the
  server backs up first and goes back by itself if something fails. A new version and a failed update also come by mail.
  Existing installations: once `scripts/docker.sh channel release`, `scripts/docker.sh auto-update on` and
  `scripts/docker.sh update-requests on`.
- Own CSS for experts: under Design → "Edit own CSS", on a page of its own with a preview, admins only and with a switch to
  turn it off. Nothing from other addresses (no `url(`, `@import`, `@font-face`), at most 20 KB. The classes you can rely on
  and examples are in `docs/en/eigenes-css.md`. The preview is checked for accessibility with the CSS (axe-core,
  WCAG 2.2 AA); what the CSS adds as problems is shown. Under Accessibility, "Check all pages with own CSS" checks every
  page the same way.

## 0.1.1 — 2026-12-18

- New installations only get released versions: `scripts/docker.sh update` fetches the newest version, never the state
  being worked on. Who wants every new state: `scripts/docker.sh channel main`.
- Installation and update load CaYu ready-built from Codeberg instead of building it on the server — in seconds instead of
  minutes, on small servers too.

## 0.1.0 — 2026-12-18

The first numbered version. CaYu has been in development since 23 October 2026; this lists what has been built up to
then, sorted by area.

### Basic idea

- The website consists only of finished files (HTML, CSS, images). No program runs in the public part, nothing
  there can be attacked or exploited.
- Admin area and website are separate. No third-party plugins, no external fonts or services, no cookies.
- Accessible according to WCAG 2.1 AA / BITV 2.0 out of the box, in all styles, components and forms and in the admin area.

### Edit where you see it

- The editor is the page itself: texts, images, title, phone, opening hours, name and logo are changed directly
  where they appear on the website.
- Move components by dragging; "Insert component" ("Baustein einfügen") shows each one as a sketch, sorted by group.
- Draft and publishing are separate; what is not yet online is visibly marked. Changes can be discarded,
  every earlier version viewed and restored.
- Links to pages, phone, email or website — on the button, on the card and in running text with the same dialog.

### Components

- Hero (with rotating images, selectable bottom edge, important area in the image), text, text and image, cards,
  team, questions and answers, quote, gallery, video with subtitles, directions map (OpenStreetMap), contact,
  opening hours, events, latest posts, form, divider.
- Events sort themselves by time, even across several days; past ones disappear automatically overnight.
- Waiting list for registration to dates: switched on per date; when everything is full, people go on the waiting list (place
  in the mail) and move up automatically when a place becomes free.
- Month view for dates: switched on per block; each date links beside "sign up" to the table of its month (leaf through
  up to the last date), the week begins as in the
  country of the website; without script, the list stays the main way.
- Dates to subscribe to: switched on per block; "Subscribe in your calendar" leads to an iCal file, the dates appear in
  the calendar on phone or PC and stay up to date there. With a QR code: point the camera at it, the phone subscribes.
- Block "Logos": partners, sponsors or seals in a row, the same height, wrapping on phones; optionally grey and in colour
  when pointed at, with names below and a link. The name is the image's description, no carousel.
- Style "Elegant" with lighter headings.
- Template "Shop or boutique" ("Geschäft oder Boutique"): range, appointments for advice and opening hours, for fashion,
  bridal wear, flowers, gifts or jewellery. Style Elegant in terracotta, black footer with contact and opening hours; free photos (CC0).
- Structured data (schema.org): the home page names the website's name, address, phone, email, logo and opening hours
  (with opening hours as a place, else as an organisation), every post its title, date, image and language, every date
  shown its day, time and place. From what is already there. (fixes #9)
- Preview when sharing (Open Graph): title, description, address, language and the first photo of the page (else the
  logo, never a drawing) are in the head of every page — messengers and social networks show a card from them. No new
  field.
- News as a feed (Atom) per language: `/blog/feed.xml`, `/en/blog/feed.xml` … with the newest 20 posts; every page names
  it in its head, feed apps find it from the website's address. Static, no setting. (fixes #10)
- Footer light, dark or black: chosen in the editor's footer panel, online with "Fußzeile veröffentlichen". Dark takes a
  dark shade of your own colour, black is pure black with white text; in every style, contrast checked.
- New colour "Terracotta": a warm red-brown with rosé areas, for shops, cafés and anything that should feel warm.
- Dates in website templates in every language (template format 14): title, place and note in English and easy language
  too. The templates "Schule" (school) and the demo show their dates from the calendar, with month view and subscription.
- Gallery with many images: two rows with "Show all images" ("Alle Bilder zeigen") or one row to scroll through; an
  image opens large over the page — all without script.
- 225 icons in groups, with search.

### Menu and languages

- Menu with up to three levels, as tabs, sidebar on the right or at the top; a main item can be a button.
- Multiple languages and Easy Language as views of one page; missing texts are counted per language.
- Page for German Sign Language, linked in the header of every page.
- The website's country only determines presentation: phone, address, date, time and time zone.

### Design

- Nine styles (Clear, Gentle, Solid, Elegant, Fresh, Classic, Minimal, Friendly, Official — "Klar", "Sanft",
  "Solide", "Elegant", "Frisch", "Klassisch", "Minimal", "Freundlich", "Amtlich") on a shared base.
- Colors according to Material 3, every palette checked for contrast, including a custom color; high contrast (7:1)
  for visitors who have enabled it.
- Fonts served locally; background, accent color, website width and shape of portrait images selectable.
- The icon in the browser tab and on the home screen (favicon) is made automatically from the logo, without a logo
  from the first letter of the name in the main color; the admin has an icon of its own.
- The logo may be an SVG drawing: it is cleaned on upload (only shapes, colors, text; scripts and links to other
  servers are removed); what cannot be read safely is refused with the reason.
- Four more fonts (all with an open license, served locally): Lexend, Open Sans, Fira Sans and Merriweather.
- Contact bar above the header (switched on in the design, off by default): phone and email of the main address and a
  link to the page with the opening hours, from what the website already has.
- Footer in the editor from blocks (text, contact, opening hours, links, image, button, social media), as columns or
  full rows, 1–4 columns or automatic; a draft until "Fußzeile veröffentlichen"; imprint and privacy always linked.
  The "simple/multi-column" design choice and the footer menu are gone, existing websites look the same. Export
  (format 8) and website templates (format 12) take the footer along. (fixes #45)
- Faster page switching in the editor: everything for a page comes in one request instead of more than twenty. (fixes #47)
- Social media links in the footer: paste the address of the profile in the social media block, the platform is already chosen.
  Only links with icons of their own, nothing is loaded from the platforms. Own templates and the WordPress import
  (menu "Social") take them along, a template passed on does not.

### Checking and explaining accessibility

- Hints while editing: missing image description (required, except for decorative images), skipped
  heading levels, hard-to-read words, text on busy photos.
- Check before publishing and overview of all pages.
- Accessibility statement generated from the overview, following the EU model.
- AI check of the content, off by default, only at the push of a button and with a provider of your choice or your own model.

### Website templates and migration

- An empty website starts with a ready-made template: practice, veterinary practice, school, trade business, club,
  café or shop — each can be viewed beforehand as a complete website.
- Save your own website as a template, share it as a ZIP and load it into another CaYu.
- Templates for legal notice, privacy policy and accessibility.
- Migration from WordPress: pages, posts, images with descriptions, menus and color become a custom template.
- Export of all content as a ZIP in an open format; try out an export as a new version while the live website
  stays unchanged.

### Forms

- Builder with steps, notice texts, help texts and conditions; privacy consent as a separate field.
- Answers by email or as signed JSON to your own endpoint; nothing is stored on the server.
- Spam protection without captcha and limits per form and website.
- Configure the mail server in the admin area, with a test email.

### Sign-in and permissions

- Sign-in with the login of the school or company (OpenID Connect): set up under "Users" or fixed in the
  installation, connected through the invitation or "My sign-in", only invited people, the owner keeps a passkey,
  confirming important changes also through the login.
- Ways to sign in: password + app code and the login of the school each allowed or switched off, freely combined; a passkey
  always works; switching off only while everyone keeps a way in.
- Open invitations show in the list of people until when the link is valid, expired ones are marked; an open
  invitation can be withdrawn, the person stays.
- Password and app code can be set up, changed (new password, new phone) and removed at any time in "My sign-in",
  as long as a passkey is left.
- Sign-in with passkeys; without a passkey, with password and code from an authenticator app, with recovery codes.
- Invitations, roles Admin and Editor (as a table of their own), owner of the website: other admins cannot remove the
  owner or change their account, only the owner or a command on the server hands it over; manage your own devices, sign out everywhere, re-confirmation before
  dangerous actions, emergency link via the server.
- Rights per area: a person of the editorial team can be limited to menu items with their sub-items. They change only
  these pages, add new pages only there (below them in the menu), see all media and change or delete only their own.
  Menu and settings stay closed to them.
- Log of all changes with search and filters, entries deleted after one year.

### Installation and operations

- Installation with one command (`scripts/install.sh`): Docker, HTTPS automatically, asks for domain, mail and country.
- Server hardening on request: automatic security updates, SSH with keys only, fail2ban.
- Safe update: admin area briefly locked, backup beforehand, new version checked, otherwise automatic rollback; also
  pulls the latest images of PostgreSQL, Caddy and Java. An aborted update is detected on the next one.
- Nightly backup, restore, fetch backups to your own computer.
- Several websites on one server: each its own installation with its own database and its own update, a shared
  entrance for HTTPS in front (`install.sh` asks for it, `scripts/docker.sh edge`).
- Secrets (database password, keys) as files in `docker/secrets/`, not in environment variables.
- Server status in the admin area; warnings by email for a full disk, missing backup, expiring
  certificate or when the website cannot be reached from outside.
- Switch "Search engines may find the website" ("Suchmaschinen dürfen die Website finden") for websites under construction.
- Quarkus 4.0.2 (before 3.40.2): new major version with Jackson 3, Vert.x 5 and Hibernate 8. Nothing changes for the people,
  older backups and templates are read as before.
