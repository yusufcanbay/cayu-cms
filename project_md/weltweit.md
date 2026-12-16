# CaYu weltweit — was heute fest auf Deutschland eingestellt ist

Stand: 04.11.2026. Ziel: CaYu soll überall nutzbar sein — fehlende Barrierefreiheit ist kein deutsches Problem.

Grundsatz: **Gespeichert wird neutral** (ISO-Datum `2026-11-04`, Uhrzeit `08:30`, Sprach-Tags wie `de`, `en-x-easy`) —
**angezeigt wird je Sprache und Land**. Deutsches Recht (Impressum, BITV, DGS) ist eine Ausprägung, keine Annahme.

## A. Fehler und kleine Schritte — erledigt 04.11.2026

Zeitzone: gehört seit 06.11. zum Land (Einstellungen → Land, Vorschlag je Land aus der Zeitzonen-Datenbank). Seit 08.11.
fragt `install.sh` das Land selbst (Vorwahl, Verkehrsausscheidungsziffer, Adressform aus `countries.json`) und schlägt
dessen Zeitzone vor; `CAYU_COUNTRY` … `CAYU_TIME_ZONE` sind nur die Startwerte einer neuen Website. Uhrzeiten über `clock(lang)` je Sprache,
Telefon-Link ohne „(0)“, Punkt in Nummern erlaubt, Datum der Erklärung je Sprache.

| # | Was | Wo | Vorschlag |
|---|-----|----|-----------|
| 1 | **Fehler:** Telefon-Link aus „+49 (0)30 123“ wird `tel:+49030123` — falsche Nummer (die „(0)“ gehört weg) | `SiteTemplateExtensions.telHref` | „(0)“ nach einer Ländervorwahl entfernen, Test dazu |
| 2 | Uhrzeit wird so gezeigt, wie sie gespeichert ist: „08:30–17:00“, in den USA erwartet „8:30 AM–5:00 PM“ | `opening-hours.html`, Termine (`EventList`) | Uhrzeit je Sprache formatieren (wie das Datum schon), `<time datetime="08:30">` behalten |
| 3 | Zeitzone fest `Europe/Berlin` (5 Stellen: „heute“ bei Terminen, gesperrte Formular-Zeiten, Daten in Vorlagen, nächtlicher Lauf, Datum der Erklärung) | `EventList`, `FormBlockedService`, `TemplateContent`, `SiteStartup`, `StatementService` | Einstellung „Zeitzone“ der Website (Installer fragt, Standard vom Server), eine Stelle im Code |
| 4 | Datum in der Erklärung fest deutsch („4. November 2026“) | `StatementService` | je Sprache der Seite formatieren |
| 5 | Telefonnummer: Punkt („555.123.4567“) und Durchwahl („ext. 12“) nicht erlaubt | `TextRules.PHONE` | Punkt erlauben; Durchwahl prüfen, ob nötig |

## B. Mittel

| # | Was | Vorschlag |
|---|-----|-----------|
| 6 | Adresse fest „Straße ⏎ PLZ Ort“ (`contact-box`): USA „City, State ZIP“, UK Postleitzahl am Ende, Japan umgekehrt | Reihenfolge je Land, oder Adresse als ein mehrzeiliges Feld |
| 7 | Verwaltung nur Deutsch und Englisch (`admin-gui/src/lang`), die Website-Texte schon in 7 Sprachen | weitere Sprachen der Verwaltung, sobald jemand übersetzt (Format steht) |
| 8 | Leichte Sprache nur `de` und `en` (`Languages.EASY_SUPPORTED`) | freigeben für weitere: „Lectura Fácil“ (es), „Facile à lire“ (fr), „Lettura facile“ (it) … |
| 9 | Keine Sprachen von rechts nach links (Arabisch, Hebräisch, Persisch): kein `dir="rtl"`, Stile mit `left`/`right` (im gemeinsamen CSS von `basis`) | `dir` je Sprache, CSS auf `inline-start`/`inline-end` umstellen, Sprachen dazu |

## C. Groß — Recht je Land

| # | Was | Vorschlag |
|---|-----|-----------|
| 10 | Website aus Vorlage geht erst online mit Impressum + Datenschutz — „Pflicht in Deutschland“ (`SiteLaunch`); Impressum gibt es so nur in DE/AT/CH | Einstellung **Land** der Website: welche Rechtsseiten Pflicht sind, kommt aus dem Land |
| 11 | Erklärung zur Barrierefreiheit nur Deutsch, nach BITV/Berliner Muster (`StatementService`, `accessibility-statement/de.json`) | Grundlage ist schon das EU-Muster 2018/1523 → in allen EU-Sprachen; außerhalb der EU (USA: ADA/Section 508) freiwillige Erklärung |
| 12 | Gebärdensprache nur DGS, Adresse `gebaerdensprache` (`SignLanguageService`) | je Sprache eigene Gebärdensprache (ASL, BSL, LSF, TİD …), Name und Adresse aus den Texten |
| 13 | Branchen-Vorlagen mit deutschen Beispielen (Adresse, Telefon, „PLZ“, Recht) | Beispieldaten je Land, Rechtsseiten aus Nr. 10 |

## D. Länder-Datei (Idee Yusuf, 04.11.)

Ein Land = eine Datei (`countries/de.json`): Zeitzone, Vorwahl, Adressformat, Pflicht-Rechtsseiten, Gebärdensprache,
Muster der Erklärung. In der Verwaltung „Land“ auswählen, die Datei als Vorlage **herunterladen**, für das eigene Land
ausfüllen, **hochladen** — CaYu prüft sie (Formatversion, Pflichtfelder, gültige Zeitzone) wie Website-Vorlagen und
meldet Fehler verständlich. Gute Dateien kommen ins Projekt, dann haben alle das Land.

## Vorschlag zur Reihenfolge

1. Nr. 1–5 (klein, sofort spürbar, Nr. 1 ist ein Fehler)
2. Einstellung **Land + Zeitzone** der Website — sie trägt Nr. 3, 6, 10–13
3. Nr. 9 (RTL), dann Nr. 7, 8 nach Bedarf
