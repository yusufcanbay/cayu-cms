# Entwurf: Länder-Datei

Stand: 04.11.2026. Hintergrund: `project_md/weltweit.md`.

**Entschieden (Yusuf 04.11.):** Das Land regelt **nur die Darstellung**: Telefon (Vorwahl, Ziffer vor der Vorwahl —
Links funktionieren aus dem Ausland), Adresse (PLZ vor/nach Ort) und — ohne Auswahl, aus Sprache + Land — Datum und
Uhrzeit (Englisch in Deutschland = `en-DE`: „4 November 2026, 17:00“). Recht, Pflicht-Seiten, Gebärdensprache,
Erklärung zur Barrierefreiheit sind **Sache der Leute** — die Vorlagen machen nur Vorschläge. Ein erster Bau mit
Rechtsgrundlagen und Pflicht-Seiten im Land (af12aae) wurde dafür zurückgenommen (63ad4aa).

**Seit 04.11. abends:** keine Länder-Datei mehr zum Herunter- und Hochladen. Einstellungen → Land: oben eine
**Auswahl mit Suche** über alle Länder (Namen in der Sprache der Verwaltung, `<cayu-combobox>` aus Praxisflow); CaYu
füllt darunter seinen **Vorschlag** aus `services/core/src/main/resources/countries.json` ein (Vorwahl, Ziffer vor der
Vorwahl, PLZ vor/nach Ort), alles änderbar, gespeichert als Einstellung `country`. Wo CaYu unsicher ist, fehlt das
Land in der Tabelle — dann füllen die Leute es selbst aus.

**Ein Land ergänzen:** eine Zeile in `countries.json` mit dem ISO-3166-Code. Sie wird beim Start geprüft wie das
Formular; eine fehlerhafte Zeile stoppt den Start.

Der Rest unten ist der ursprüngliche Entwurf — vieles davon ist damit verworfen.

Idee: **Ein Land ist eine Datei.** CaYu bringt `countries/de.json` mit. Wer CaYu in einem anderen Land nutzt, lädt
eine Länder-Datei als Vorlage herunter, füllt sie aus und lädt sie wieder hoch. CaYu prüft sie, danach steht das Land
zur Auswahl. Gute Dateien kommen zurück ins Projekt.

## Sprache und Land trennen

| Hängt an der **Sprache** (gibt es schon: `messages/site_<lang>.properties`, `accessibility-statement/<lang>.json`) | Hängt am **Land** (neu: `countries/<code>.json`) |
|---|---|
| Wochentage, Datums- und Uhrzeitformat, „Barrieren melden“, Überschriften | Zeitzone, Vorwahl, Adressform, Pflicht-Rechtsseiten |
| | Gesetze zur Barrierefreiheit und wohin man sich beschweren kann |
| | Gebärdensprache, Beispieldaten der Vorlagen |

Ein Land kann mehrere Sprachen haben (Schweiz: de, fr, it). Deshalb stehen Texte in der Länder-Datei **je Sprache**,
genau wie in den Blöcken: `{"de": "…", "fr": "…"}`.

## Beispiel `countries/de.json`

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

Zum Vergleich, wie kurz ein anderes Land sein kann (`us.json`, Auszug):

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

## Was die Felder bewirken

| Feld | Bewirkt | Heute fest im Code |
|---|---|---|
| `timeZones` | Vorschlag bei der Installation; `CAYU_TIME_ZONE` bleibt, falls ein Land mehrere hat | `install.sh` fragt seit 08.11. das Land und schlägt die Zone des Servers vor, wenn sie dazugehört, sonst die erste des Landes |
| `phone.countryCode`, `trunkPrefix` | Telefon-Links funktionieren auch aus dem Ausland: „030 123“ → `tel:+4930123` | Link nimmt die Nummer, wie sie dasteht |
| `address.format` | Reihenfolge in der Kontakt-Box und im Fuß; `{region}` braucht ein neues Feld (kein Schritt nötig, nur neu) | fest „Straße ⏎ PLZ Ort“ |
| `legalPages` | Welche Seiten eine neue Website vor dem Start braucht (`SiteLaunch`) | Impressum + Datenschutz fest |
| `accessibility.jurisdictions` | Auswahl „Für wen gilt die Erklärung?“ samt Gesetz und Beschwerdestelle; **weitere Bundesländer = nur Einträge in der Datei** | Enum `FEDERAL, BERLIN, VOLUNTARY` |
| `signLanguage` | Name und Adresse der Seite in Gebärdensprache | fest „Deutsche Gebärdensprache“, `gebaerdensprache` |
| `address.example`, `phone.example` | Beispieldaten der Branchen-Vorlagen | deutsche Beispiele |

## Ablauf in der Verwaltung

1. **Einstellungen → Land**: Auswahl aus den mitgebrachten und hochgeladenen Ländern (heute: Deutschland). Danach,
   wo nötig, die Rechtsgrundlage (Bund, Berlin, freiwillig …).
2. **„Als Vorlage herunterladen“**: die Datei des gewählten Landes — der Startpunkt für ein neues Land.
3. **„Land hochladen“**: CaYu prüft und meldet verständlich, was fehlt oder falsch ist:
   - Format und Version (wie bei Website-Vorlagen: neuere Version → „erst CaYu aktualisieren“)
   - Pflichtfelder, gültige Zeitzonen, Ländercode (ISO 3166), Gebärdensprache (ISO 639-3)
   - Adressform nur mit bekannten Feldern
   - Texte wie alle formatierten Texte bereinigt (`RichTextSanitizer`), kein Skript
4. Hochgeladene Länder liegen neben den eigenen Website-Vorlagen im Datenordner und kommen in die Sicherung.

## Fragen an Yusuf

1. **Texte der Gesetze in der Länder-Datei** (wie oben) oder weiter in `accessibility-statement/<lang>.json`, je Land
   getrennt? Vorschlag: in der Länder-Datei — dann ist ein Land wirklich eine Datei.
2. **Ein Land je Installation oder je Website?** Heute ist eine Installation eine Website → Vorschlag: Einstellung der
   Website, Standard aus der Installation.
3. **Hochladen in der Verwaltung** oder reicht für den Anfang „Datei in den Ordner `countries/` legen“? Hochladen ist
   bequemer, braucht aber Prüfung und Oberfläche; der Ordner ist in einem Tag gebaut.
4. **Weitere Bundesländer** gleich mit anlegen (z. B. Bayern, NRW), oder erst, wenn jemand fragt?
