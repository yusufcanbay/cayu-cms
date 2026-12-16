> English translation of [project_md/weltweit.md](../../project_md/weltweit.md). The German original is authoritative.

# CaYu worldwide — what is currently hard-wired to Germany

As of: 04.11.2026. Goal: CaYu should be usable everywhere — lack of accessibility is not a German problem.

Principle: **Store neutrally** (ISO date `2026-11-04`, time `08:30`, language tags such as `de`, `en-x-easy`) —
**display per language and country**. German law (legal notice, BITV, DGS) is one variant, not an assumption.

## A. Bugs and small steps — done 04.11.2026

Time zone: since 06.11. part of the country (Settings → Country ("Einstellungen → Land"), suggestion per country from
the time zone database). Since 08.11. `install.sh` asks for the country itself (country code, trunk prefix, address
format from `countries.json`) and suggests its time zone; `CAYU_COUNTRY` … `CAYU_TIME_ZONE` are only the initial values
of a new website. Times via `clock(lang)` per language, phone link without "(0)", dot allowed in numbers, date of the
statement per language.

| # | What | Where | Proposal |
|---|-----|----|-----------|
| 1 | **Bug:** phone link from "+49 (0)30 123" becomes `tel:+49030123` — wrong number (the "(0)" must go) | `SiteTemplateExtensions.telHref` | remove "(0)" after a country code, add a test |
| 2 | Time is shown as stored: "08:30–17:00"; in the US, "8:30 AM–5:00 PM" is expected | `opening-hours.html`, events (`EventList`) | format time per language (like the date already), keep `<time datetime="08:30">` |
| 3 | Time zone fixed to `Europe/Berlin` (5 places: "today" for events, blocked form times, dates in templates, nightly run, date of the statement) | `EventList`, `FormBlockedService`, `TemplateContent`, `SiteStartup`, `StatementService` | website setting "Time zone" (installer asks, default from the server), one place in the code |
| 4 | Date in the statement fixed to German ("4. November 2026") | `StatementService` | format per language of the page |
| 5 | Phone number: dot ("555.123.4567") and extension ("ext. 12") not allowed | `TextRules.PHONE` | allow dot; check whether extension is needed |

## B. Medium

| # | What | Proposal |
|---|-----|-----------|
| 6 | Address fixed as "Street ⏎ Postcode City" (`contact-box`): US "City, State ZIP", UK postcode at the end, Japan reversed | order per country, or address as a single multi-line field |
| 7 | Admin area only in German and English (`admin-gui/src/lang`), website texts already in 7 languages | more admin languages as soon as someone translates (format is set) |
| 8 | Easy Language only `de` and `en` (`Languages.EASY_SUPPORTED`) | enable for more: "Lectura Fácil" (es), "Facile à lire" (fr), "Lettura facile" (it) … |
| 9 | No right-to-left languages (Arabic, Hebrew, Persian): no `dir="rtl"`, styles with `left`/`right` (in the shared CSS of `basis`) | `dir` per language, switch CSS to `inline-start`/`inline-end`, add languages |

## C. Large — law per country

| # | What | Proposal |
|---|-----|-----------|
| 10 | A website from a template only goes online with legal notice + privacy policy — "required in Germany" (`SiteLaunch`); a legal notice (Impressum) in this form only exists in DE/AT/CH | website setting **Country**: which legal pages are required comes from the country |
| 11 | Accessibility statement only in German, following the BITV/Berlin model (`StatementService`, `accessibility-statement/de.json`) | the basis is already the EU model 2018/1523 → in all EU languages; outside the EU (US: ADA/Section 508) voluntary statement |
| 12 | Sign language only DGS, address `gebaerdensprache` (`SignLanguageService`) | own sign language per language (ASL, BSL, LSF, TİD …), name and address from the texts |
| 13 | Sector templates with German examples (address, phone, "PLZ", law) | sample data per country, legal pages from no. 10 |

## D. Country file (Yusuf's idea, 04.11.)

One country = one file (`countries/de.json`): time zone, country code, address format, required legal pages, sign
language, statement model. In the admin area, select "Country" ("Land"), **download** the file as a template, fill it in
for your own country, **upload** it — CaYu checks it (format version, required fields, valid time zone) like website
templates and reports errors understandably. Good files go into the project, then everyone has the country.

## Proposed order

1. No. 1–5 (small, immediately noticeable, no. 1 is a bug)
2. Website setting **Country + time zone** — it carries no. 3, 6, 10–13
3. No. 9 (RTL), then no. 7, 8 as needed
