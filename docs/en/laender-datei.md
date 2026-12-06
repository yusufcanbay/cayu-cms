> English translation of [project_md/laender-datei.md](../../project_md/laender-datei.md). The German original is authoritative.

# Draft: country file

As of: 04.11.2026. Background: `project_md/weltweit.md` ([English](weltweit.md)).

**Decided (Yusuf 04.11.):** The country governs **only presentation**: phone (country code, digit before the area
code — links work from abroad), address (postcode before/after city) and — without a selection, from language +
country — date and time (English in Germany = `en-DE`: "4 November 2026, 17:00"). Law, required pages, sign language,
accessibility statement are **up to the people** — the templates only make suggestions. A first build with legal
bases and required pages in the country (af12aae) was reverted for this (63ad4aa).

**Since the evening of 04.11.:** no more country file to download and upload. Settings → Country ("Einstellungen →
Land"): at the top a **searchable selection** of all countries (names in the admin language, `<cayu-combobox>` from
Praxisflow); below it, CaYu fills in its **suggestion** from `services/core/src/main/resources/countries.json` (country
code, digit before the area code, postcode before/after city), everything editable, stored as the setting `country`.
Where CaYu is unsure, the country is missing from the table — then people fill it in themselves.

**Adding a country:** one line in `countries.json` with the ISO 3166 code. It is validated at startup like the
form; a faulty line stops the startup.

The rest below is the original draft — much of it has thereby been discarded.

Idea: **One country is one file.** CaYu ships `countries/de.json`. Anyone using CaYu in another country downloads
a country file as a template, fills it in and uploads it again. CaYu checks it, after which the country is available
for selection. Good files go back into the project.

## Separating language and country

| Depends on the **language** (already exists: `messages/site_<lang>.properties`, `accessibility-statement/<lang>.json`) | Depends on the **country** (new: `countries/<code>.json`) |
|---|---|
| weekdays, date and time format, "Report barriers", headings | time zone, country code, address format, required legal pages |
| | accessibility laws and where to file complaints |
| | sign language, sample data of the templates |

A country can have several languages (Switzerland: de, fr, it). That is why texts in the country file are **per
language**, just like in the blocks: `{"de": "…", "fr": "…"}`.

## Example `countries/de.json`

```json
{
  "format": "cayu-country",
  "version": 1,
  "code": "DE",
  "name": { "de": "Deutschland", "en": "Germany" },
  "languages": ["de"],
  "timeZones": ["Europe/Berlin"],

  "phone": { "countryCode": "+49", "trunkPrefix": "0", "example": "030 1234567" },

  "address": {
    "format": "{street}\n{postalCode} {city}",
    "example": { "street": "Lindenstraße 12", "postalCode": "10115", "city": "Berlin" }
  },

  "legalPages": [
    { "key": "imprint", "required": true, "template": "imprint", "slug": { "de": "impressum", "en": "legal-notice" } },
    { "key": "privacy", "required": true, "template": "privacy", "slug": { "de": "datenschutz", "en": "privacy" } }
  ],

  "accessibility": {
    "statement": "eu-2018-1523",
    "jurisdictions": [
      {
        "key": "federal",
        "name": { "de": "Bund (BGG, BITV 2.0)" },
        "law": { "de": "<p>Die Erklärung zur Barrierefreiheit wird im Behindertengleichstellungsgesetz (BGG) verlangt …</p>" },
        "enforcement": { "de": "<p>Schlichtungsstelle nach dem Behindertengleichstellungsgesetz …</p>" }
      },
      {
        "key": "berlin",
        "name": { "de": "Berlin (BIKTG Bln)" },
        "law": { "de": "<p>… Gesetz über die barrierefreie Informations- und Kommunikationstechnik Berlin …</p>" },
        "enforcement": { "de": "<p>Landesbeauftragte für digitale Barrierefreiheit …</p>" },
        "exemptions": { "school": { "de": "<p>Websites von Schulen … nach § 4 Absatz 5 BIKTG Bln …</p>" } }
      },
      { "key": "voluntary", "name": { "de": "freiwillig (keine Pflicht)" } }
    ]
  },

  "signLanguage": {
    "code": "gsg",
    "abbreviation": "DGS",
    "name": { "de": "Deutsche Gebärdensprache", "en": "German Sign Language" },
    "slug": { "de": "gebaerdensprache", "en": "sign-language" }
  }
}
```

For comparison, how short another country can be (`us.json`, excerpt):

```json
{
  "format": "cayu-country", "version": 1, "code": "US",
  "name": { "en": "United States" }, "languages": ["en", "es"],
  "timeZones": ["America/New_York", "America/Chicago", "America/Denver", "America/Los_Angeles"],
  "phone": { "countryCode": "+1", "trunkPrefix": "", "example": "555.123.4567" },
  "address": { "format": "{street}\n{city}, {region} {postalCode}" },
  "legalPages": [{ "key": "privacy", "required": false, "template": "privacy" }],
  "accessibility": { "statement": "voluntary", "jurisdictions": [{ "key": "voluntary", "name": { "en": "voluntary (ADA, Section 508)" } }] },
  "signLanguage": { "code": "ase", "abbreviation": "ASL", "name": { "en": "American Sign Language" } }
}
```

(The German strings inside the JSON are sample data of the German country file and stay German.)

## What the fields do

| Field | Effect | Currently hard-coded |
|---|---|---|
| `timeZones` | suggestion during installation; `CAYU_TIME_ZONE` stays in case a country has several | since 08.11. `install.sh` asks for the country and suggests the server's zone if it belongs to it, otherwise the country's first one |
| `phone.countryCode`, `trunkPrefix` | phone links work from abroad too: "030 123" → `tel:+4930123` | link uses the number as written |
| `address.format` | order in the contact box and footer; `{region}` needs a new field (no migration step needed, just new) | fixed "Street ⏎ Postcode City" |
| `legalPages` | which pages a new website needs before launch (`SiteLaunch`) | legal notice + privacy policy fixed |
| `accessibility.jurisdictions` | selection "Who does the statement apply to?" including law and complaints body; **more federal states = just entries in the file** | enum `FEDERAL, BERLIN, VOLUNTARY` |
| `signLanguage` | name and address of the sign language page | fixed "Deutsche Gebärdensprache", `gebaerdensprache` |
| `address.example`, `phone.example` | sample data of the sector templates | German examples |

## Flow in the admin area

1. **Settings → Country** ("Einstellungen → Land"): selection from the shipped and uploaded countries (today:
   Germany). Then, where needed, the legal basis (federal, Berlin, voluntary …).
2. **"Download as template"** ("Als Vorlage herunterladen"): the file of the selected country — the starting point
   for a new country.
3. **"Upload country"** ("Land hochladen"): CaYu checks and reports understandably what is missing or wrong:
   - format and version (as with website templates: newer version → "update CaYu first")
   - required fields, valid time zones, country code (ISO 3166), sign language (ISO 639-3)
   - address format only with known fields
   - texts sanitized like all formatted texts (`RichTextSanitizer`), no script
4. Uploaded countries are stored next to the custom website templates in the data folder and are included in backups.

## Questions for Yusuf

1. **Law texts in the country file** (as above) or still in `accessibility-statement/<lang>.json`, separated per
   country? Proposal: in the country file — then a country really is one file.
2. **One country per installation or per website?** Today one installation is one website → proposal: website
   setting, default from the installation.
3. **Upload in the admin area**, or is "put the file into the `countries/` folder" enough to start with? Uploading is
   more convenient but needs validation and UI; the folder can be built in a day.
4. Create **more federal states** right away (e.g. Bavaria, NRW), or only when someone asks?
