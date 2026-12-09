# Kalender (#32) und bessere Suche — Konzept

Stand: 08.12.2026, besprochen (Entscheidungen unten). Gebaut: Schritte 1 und 2 (Termine im Admin, Baustein, Export, Vorlagen).

## Warum

Schulen, Vereine und Gemeinden haben viele Termine: Ferien, Elternabende, Feste, Training, Versammlungen.
Ausschreibungen verlangen einen Kalender „mit Kategorien und Startseite“ (Regensburg 3.1.11) und eine Suche mit
Vorschlägen und Filtern (Spree-Neiße). Heute gibt es den Baustein „Termine“: Die Termine stehen **in einem Baustein auf einer
Seite**. Ein Termin lässt sich nicht auf zwei Seiten zeigen, es gibt keine Kategorien, keine Monatsübersicht, kein iCal.

## Was es heute gibt (bleibt nutzbar)

- Baustein „Termine“ (`blocks/events.html`): Datum, auch mehrtägig, Uhrzeit, Ort, Hinweis; nach Zeit sortiert,
  Vergangenes verschwindet (die Website wird jede Nacht neu erzeugt), im Editor mit „Vorbei“
- Suche: `…/search/` je Sprache + `index.json`, `site-assets/search.js`, ohne JavaScript Liste aller Seiten;
  je Seite höchstens 3.000 Zeichen im Index (`ExtraPages.SEARCH_TEXT_LENGTH`)

## Teil 1: Kalender

### Termine an einer Stelle

Termine werden ein eigener Bereich im Admin, **„Termine“** neben Seiten und Beiträgen (wie Beiträge: Liste, neu,
bearbeiten). Jeder Termin hat:

- Titel (je Sprache), Datum, auch mehrtägig, Uhrzeit von/bis (freiwillig), Ort (freiwillig), Hinweis (freiwillig),
  eine oder mehrere **Kategorien** (z. B. „Ferien“, „Eltern“, „Sport“)
- Entwurf/online und Freigabe wie bei Seiten (#8); Rechte je Bereich (#34) gelten auch hier: Redaktion darf
  z. B. nur Kategorie „Sport“ (Vorschlag, siehe offene Fragen)

Datenmodell (globale Regel: Felder immer gefüllt, Freiwilliges in eigene Tabellen):

| Tabelle | Inhalt |
|---|---|
| `event` | id, start_date, status |
| `event_translation` | event_id + language → title |
| `event_end` | event_id → end_date (nur mehrtägige) |
| `event_time` | event_id → from, to (nur mit Uhrzeit) |
| `event_detail_translation` | event_id + language → place, note (nur wo vorhanden) |
| `event_category`, `event_category_translation` | Kategorie + Name je Sprache |
| `event_in_category` | m:n |

Listen laden je Block eine Abfrage (kein N+1). Neue Migration (V-Nummer, nicht V1: Demo hat Daten).

### Auf der Website

1. **Kalender-Seite** `…/termine/` je Sprache (wie die Suchseite vom Generator erzeugt, Link im Menü wählbar):
   kommende Termine **als Liste nach Monaten** gruppiert (Überschrift je Monat). Eine Liste ist für Screenreader
   und kleine Bildschirme am besten lesbar.
2. **Filter nach Kategorie** ohne JavaScript: je Kategorie eine eigene statische Seite (`…/termine/ferien/`),
   oben Links als Filter mit `aria-current`.
3. **Monatsansicht** (Raster wie ein Wandkalender), als zusätzliche Ansicht je Monat, statisch, als echte
   `<table>` mit Wochentags-Überschriften, Termine als Links in der Zelle, vor/zurück als Links. Erst nach der
   Liste und nur für die nächsten 12 Monate, damit die Website nicht unendlich wächst.
4. **iCal**: `termine.ics` je Sprache und je Kategorie (Abo im Handy-Kalender: „Ferien unserer Schule“) und je
   Termin ein Link „In meinen Kalender“ (`.ics`). Statische Dateien, nichts Dynamisches.
5. **Baustein „Termine“** zeigt Termine aus dem Kalender: Auswahl „alle“ oder Kategorien, Anzahl (z. B. die
   nächsten 5), Link „Alle Termine“. Damit erfüllt er „Kalender auf der Startseite“.
6. **Strukturierte Daten** schema.org `Event` je Termin (in Ausschreibungen gefordert, Roadmap-Punkt Open Graph/
   strukturierte Daten).
7. Vergangene Termine: auf der Website weg (wie heute); im Admin bleiben sie mit „Vorbei“; ein Archiv
   „Vergangene Termine“ nur, falls gewünscht (offene Frage).

### Bestehende Bausteine (Entscheidung 08.12.2026: keine Migration)

Der Baustein „Termine“ kann beides: **„Termine aus dem Kalender“** (Kategorien, Anzahl) oder **„eigene Liste“** wie bisher. Bestehende
Bausteine haben die Auswahl nicht gespeichert und bleiben damit „eigene Liste“, unverändert, Byte für Byte. Neue Bausteine nehmen ab Werk den
Kalender. Keine Migration: Termine stehen heute in Online-Fassung, Entwurf, Versionen und Seitenvorlagen, die sich unterscheiden können; ein
Umzug müsste je Termin eine Fassung wählen, und zurückgeholte Versionen verlören ihre Termine. Später möglich: Knopf „in den Kalender übernehmen“.
Im Editor öffnet ein Klick auf einen Kalender-Termin denselben Termin-Dialog wie unter „Termine“, „+ Termin“ legt einen in der Kategorie des
Bausteins an (Entscheidung 08.12.2026).

### Export, Vorlagen, neue Fassung (gebaut 08.12.2026)

- **Export** (Version 6): Kategorien und Termine unter ihren Ids; der Import prüft jeden Termin wie eine Eingabe und ersetzt den
  Kalender. Eine Kategorie, die wieder kommt, behält ihre Zeile — und damit, wer aus der Redaktion ihre Termine ändern darf.
- **Website-Vorlagen** (Format 9): die kommenden Termine in der Hauptsprache, Tage ab heute (`$date:+21`), Kategorien als `$category:c1`.
  Übernommen kommen sie als Entwürfe und nur in einen leeren Kalender; „Website online stellen“ stellt sie mit online.
- **Neue Fassung**: Den Kalender teilen sich beide Fassungen wie die Medien (nicht geleert, nicht zurückgeholt), sonst gingen die Rechte je
  Kategorie verloren. Eine Vorlage in der neuen Fassung bringt ihre Termine deshalb nur, wenn der Kalender leer ist.

## Teil 2: Suche

1. **Ganzer Text im Index**: statt der ersten 3.000 Zeichen der ganze Text jeder Seite. Damit der Index nicht zu
   groß wird: Text ohne Doppeltes, Grenze je Website (z. B. 2 MB) mit Warnung im Admin statt stillem Abschneiden.
   Erst an der Demo und der Schul-Vorlage messen, wie groß es wirklich wird.
2. **Termine im Index** mit Datum, Art je Eintrag: Seite, Beitrag, Termin.
3. **Filter**: „Alles / Seiten / Beiträge / Termine“ als Auswahl über den Treffern (Radiogruppe, ohne JS
   bedeutungslos, deshalb nur mit JS gezeigt).
4. **Vorschläge beim Tippen**: die ersten Treffer unter dem Feld, nach dem
   ARIA-Muster „Combobox mit Liste“ (Pfeiltasten, Esc, `aria-activedescendant`), Anzahl Treffer per `role=status`.
   Erst ab 2 Zeichen, mit kurzer Verzögerung.
5. Optional: kleines Suchfeld direkt im Kopf statt nur Link zur Suchseite (eigener Schritt, Platz in allen Stilen).

Weiter: nichts wird verschickt, kein Server-Code; `search.js` bleibt das einzige Skript, nur auf der Suchseite
(bei Punkt 5 auf allen Seiten, dann bewusst entscheiden).

## Barrierefreiheit (für alles)

- E2E mit axe für Kalender-Liste, Monatsansicht, Filter, Suche mit Vorschlägen, in allen Stilen, 320 px
- Monatsansicht: `<table>` mit `<caption>`, `scope` an Wochentagen, heutiger Tag mit `aria-current="date"`
- Datum immer als `<time datetime>` ausgeschrieben, nie nur als Zahl im Raster
- Leichte Sprache: Kalender-Seite + Baustein-Texte in `de-x-easy`

## Reihenfolge (Vorschlag)

1. Datenmodell + Admin-Bereich „Termine“ mit Kategorien
2. ~~Baustein „Termine“ mit Auswahl Kalender / eigene Liste, Editor-Klick öffnet den Termin-Dialog; Vorlagen + Export mit Kalender-Terminen~~ (08.12.)
3. Kalender-Seite mit Liste, Kategorie-Filter, iCal
4. Suche: ganzer Text, Termine, Filter, Vorschläge
5. Monatsansicht, schema.org
6. E2E (an → aus → wieder an), Doku deutsch + englisch, Demo und Schul-Vorlage zeigen es

## Entscheidungen (Yusuf, 08.12.2026)

1. **Wiederkehrende Termine: ja** — einfache Wiederholung (wöchentlich/monatlich bis Datum), eigene Tabelle `event_repeat`
2. **Rechte je Kategorie für die Redaktion: ja** — #34 auf Kategorien erweitern
3. **Archiv vergangener Termine: ja** — eigene Seite „Vergangene Termine“ je Sprache
4. **Monatsansicht: ja**, als Schritt 5
5. **Suchfeld im Kopf: jetzt** — mit Teil 2 zusammen, `search.js` dann auf allen Seiten (klein halten)
6. **Freiwillige Felder in eigene Tabellen** wie oben
