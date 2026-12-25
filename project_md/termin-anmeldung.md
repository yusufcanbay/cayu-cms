# Anmeldung zu Terminen (#31) — Konzept

Stand: 09.12.2026, besprochen. Gebaut: Schritt 1 (V10, Einstellung im Termin-Dialog, Export Version 7, Vorlagen Format 10), Schritt 2 (Anmeldeseite,
Bestätigung, Abmelden, Mails, Link „Anmelden“ im Baustein). Die Links der Mails führen auf eine Seite mit Knopf, erst der Knopf
bestätigt bzw. meldet ab (Mail-Programme öffnen Links oft selbst). „Meine Anmeldung ändern“ (einzelne Tage nachträglich) kommt später.
Schritt 4 vorgezogen (09.12.): Bereich „Anmeldungen“ in der Verwaltung — alle Termine mit Anmeldung (belegt je Tag, wartende), Liste der Personen,
Abmelden von Hand (ohne Mail), CSV (in der Verwaltung erzeugt, Formeln entschärft). Sichtbar für alle, die den Termin bearbeiten dürfen; die
Schritt 5 (10.12.): Einstellung „Anmeldung zu Terminen“ (nur Admins ändern): Löschfrist (Standard 30 Tage, täglich gelöscht),
Mail an die Website bei bestätigter Anmeldung (nur Termin und Anzahl), „nur Admins sehen die Anmeldungen“ (Standard: alle, die den
Termin ändern dürfen — die Betreiber wissen, wie heikel ihre Daten sind), Seite der Datenschutzerklärung. Das Formular nennt die
Löschfrist und verlinkt die Datenschutzerklärung; ohne gewählte Seite warnt der Termin-Dialog. Den Text der Datenschutzerklärung
schreiben die Betreiber, CaYu fügt nichts ein.

Schon entschieden (09.12.):
- **Erst Konzept**, dann bauen
- **Double-Opt-in**: Ein Platz zählt erst nach dem Klick in der Mail
- **Eigene Anmeldeseite je Termin**, kein neuer Baustein
- **Löschfrist** einstellbar, Standard 30 Tage nach dem Termin
- **Mail an Betreiber** bei neuer Anmeldung: einstellbar (an/aus, Adresse)
- **Zustand** als Spalte `status` (PENDING/CONFIRMED), keine Tabelle `event_registration_confirmed`
- **Wer die Liste sieht**, stellt der Admin ein: nur Admins oder alle, die den Termin bearbeiten dürfen
- **Wiederholte Termine**: Anmeldung für die Reihe, einzelne Tage abwählbar oder nur einzelne Tage wählbar; Plätze zählen je Tag

## Warum

Für Kurse, Infoabende, Vereinsfeste und den Tag der offenen Tür fehlt eine Anmeldung. Heute bleibt nur ein Formular, das eine Mail schickt. Plätze zählt dann
jemand von Hand. Schulen, Vereine und Volkshochschulen fragen danach.

## Was neu ist: CaYu speichert Daten von Besuchern

Bisher hat CaYu nichts von Besuchern gespeichert. Formulare gehen per Mail oder Webhook weiter, in der Datenbank bleibt nichts. Bei Plätzen geht das nicht:
Wer angemeldet ist, muss gezählt und wieder abgemeldet werden können. Deshalb gilt:

- So wenig wie möglich: Name, E-Mail, Anzahl Personen. Mehr nicht (eigene Felder: später, siehe unten)
- So kurz wie möglich: alles wird eine einstellbare Zeit nach dem Termin gelöscht (Standard 30 Tage), unbestätigte Anmeldungen nach 24 Stunden
- Nur für die, die es brauchen: Die Liste sieht, wer den Termin bearbeiten darf (Rechte je Kategorie, #34)
- Nie im Log: kein Name, keine Adresse (Regel aus CLAUDE.md)
- Die Datenschutzerklärung beschreibt die Anmeldung zu Terminen. Den Text schreiben die Betreiber; das Formular verlinkt die in den Einstellungen
  gewählte Seite, ohne gewählte Seite warnt der Termin-Dialog (geändert 10.12.: kein Textvorschlag, nichts eingefügt)

## Ablauf für Besucher

1. Im Baustein „Termine“ und auf der Kalender-Seite steht beim Termin **„Anmelden“** und **„noch 12 Plätze frei“**, oder „ausgebucht“ bzw.
   „Anmeldeschluss vorbei“
2. Der Link führt zur **Anmeldeseite** des Termins: `…/termine/anmeldung/<id>/` je Sprache, vom Generator erzeugt (statisch). Oben steht der Termin, darunter das
   Formular: Name, E-Mail, Anzahl Personen, Einwilligung (Feldart wie bei Formularen)
3. Absenden: dieselben Grenzen gegen Spam wie bei Formularen (`RateLimiter`, Honeypot, kein Cookie, kein JavaScript nötig). Antwort-Seite „Fast geschafft:
   Bitte bestätigen Sie in der Mail“. Gezählt wird erst, was gespeichert würde: erfundene, geschlossene oder ausgebuchte Termine verbrauchen die Grenze nicht.
   Mehr Personen als Plätze gehen nie, auch wenn beim Termin mehr „Personen je Anmeldung“ eingetragen sind (`EventRegistrationSetup.personsAllowed`)
4. **Mail 1** mit Link „Anmeldung bestätigen“. Erst der Klick belegt Plätze. Sind sie inzwischen weg, steht das auf der Seite hinter dem Link
5. **Mail 2** „Sie sind angemeldet“ mit Datum, Ort und **Link zum Abmelden**. Abmelden geht ohne Login, ein Klick und eine Nachfrage
6. Die Anzeige „noch X Plätze“ wird beim nächsten Erzeugen der Website neu geschrieben (siehe unten)

Die Links in den Mails tragen ein Zufalls-Token. In der Datenbank steht nur sein Hash (wie bei Einladungen und Notfall-Links).

## Ablauf für Betreiber

- Im Termin-Dialog ein Abschnitt **„Anmeldung“** zum Aufklappen: an/aus, Anzahl Plätze, höchstens Personen je Anmeldung (Standard 1), Anmeldeschluss
  (letzter Tag zum Anmelden, freiwillig; ohne: bis zum Beginn; nicht nach dem Ende des Termins)
- Beim Termin in der Liste: „8 von 20 Plätzen“, Klick öffnet die **Liste der Anmeldungen** (Name, E-Mail, Personen, angemeldet am). Dort: abmelden,
  **CSV herunterladen**, Mail-Adressen kopieren (für eine Rundmail aus dem eigenen Mailprogramm. CaYu verschickt keine Rundmails)
- Website-Einstellungen, Abschnitt „Anmeldungen“: Löschfrist in Tagen (Standard 30), Mail bei neuer Anmeldung an/aus + Adresse, wer die Liste sieht
  (nur Admins / alle, die den Termin bearbeiten dürfen)

## Wiederholte Termine

Ein Termin mit Wiederholung (Yoga jeden Dienstag) hat eine Anmeldung, die Plätze zählen aber **je Tag**:

- Die Anmeldeseite zeigt alle kommenden Tage als Kästchen (`<fieldset>` mit Checkboxen), alle angehakt. Wer nicht an jedem Tag kann, nimmt Haken weg;
  wer nur an einzelnen Tagen will, hakt nur diese an. Ausgebuchte Tage sind nicht wählbar („ausgebucht“ steht dabei)
- Nach der Anmeldung: In der Mail ein Link „Meine Anmeldung ändern“. Dort lassen sich einzelne Tage abmelden (oder wieder dazunehmen, wenn frei)
- Die Betreiber können je Termin **„Einzelne Tage wählbar“** ausschalten: dann nur die ganze Reihe (Kurs mit festen Leuten)
- Verwaltung: Liste je Tag („Di 13.01.: 12 von 15“) und alle zusammen
- Anzeige auf der Website je Tag: „noch 3 Plätze“ / „ausgebucht“

Gespeichert wird nur die Ausnahme (Regel: Felder immer gefüllt): Ohne Zeilen in `event_registration_day` gilt die Anmeldung für die ganze Reihe; mit Zeilen nur
für diese Tage. Ein Termin ohne Wiederholung hat nie Zeilen dort.

## „Noch X Plätze“ auf einer statischen Website

Die Website besteht aus fertigen Dateien. Die Zahl stimmt also nur bis zur nächsten Anmeldung. Vorschlag:

- Nach einer Bestätigung oder Abmeldung wird die Website neu erzeugt, aber höchstens einmal je Minute (der vorhandene Takt von `SiteStartup`). Kommen zehn
  Anmeldungen in einer Minute, wird einmal neu erzeugt
- Die Zahl kann also kurz zu hoch sein. Das ist harmlos: Die Bestätigung prüft die Plätze in der Datenbank (Sperre auf die Zeile des Termins), überbucht
  wird nie. Wer zu spät klickt, liest „leider ausgebucht“
- Kein JavaScript, das die Zahl live holt: Öffentlich bleibt alles statisch (Leitplanke 2)

## Datenmodell (V10)

Felder immer gefüllt, Freiwilliges in eigene Tabellen (globale Regel):

| Tabelle | Inhalt |
|---|---|
| `event_registration_setup` | event_id (PK, FK) → places, persons_max, days_selectable (bei Terminen ohne Wiederholung ohne Wirkung). Nur Termine mit Anmeldung |
| `event_registration_deadline` | event_id (PK, FK → setup) → last_day (Datum, letzter Tag zum Anmelden). Nur mit Anmeldeschluss |
| `event_registration_day` | registration_id + day (PK). Nur Anmeldungen, die nicht für alle Tage gelten |
| `event_registration` | id, event_id (FK), name, email, persons, language (für die Mails), status (PENDING, CONFIRMED), token_hash, date_created |

- Plätze belegt je Tag = Summe `persons` der bestätigten Anmeldungen für die ganze Reihe + der für diesen Tag, eine Abfrage je Website-Erzeugung für alle Termine (kein N+1)
- Abmelden löscht die Zeile (`deleteRow`), nichts bleibt zurück
- Termin gelöscht → Anmeldungen per `ON DELETE CASCADE` weg. Vorher fragt der Dialog: „20 Personen sind angemeldet. Sie bekommen keine Mail. Trotzdem löschen?“
- Löschen nach Frist: täglicher Job wie `AuditRetention`, Frist in den Website-Einstellungen
- **Export/Vorlagen**: Anmeldungen kommen **nie** mit (Daten von Personen). Die Einstellung (Plätze, Schluss) kommt mit, Export-Version 7, Vorlagen-Format 10

## Später (nicht im ersten Schritt)

- **Warteliste** mit Nachrücken per Mail
- **Freigabe durch Betreiber** (Anmeldung erst nach OK)
- **Eigene Felder** (Verein, Essenswunsch) wie im Formular-Generator
- Erinnerungsmail vor dem Termin

Alles davon baut auf den Tabellen oben auf, ohne sie umzubauen.

## Warteliste (#42, gebaut 16./17.12.)

Ist ein Termin voll, steht heute „ausgebucht“, und wer zu spät bestätigt, liest „leider ausgebucht“. Mit Warteliste kommt man stattdessen auf die Liste und
rückt nach, wenn jemand absagt.

- **Je Termin einschaltbar:** im Abschnitt „Anmeldung“ des Termin-Dialogs ein Kästchen „Warteliste, wenn alle Plätze vergeben sind“ (Standard aus)
- **Website:** statt „ausgebucht“ steht „ausgebucht, Warteliste offen“, das Formular bleibt offen und sagt oben, dass man auf die Warteliste kommt
- **Ablauf:** wie bisher mit Mail 1 und Bestätigung (Double-Opt-in). Ist beim Klick kein Platz frei, kommt die Anmeldung auf die Warteliste: Seite und Mail
  „Sie stehen auf der Warteliste (Platz 3)“ mit Link zum Abmelden
- **Nachrücken:** Wird ein Platz frei (Abmelden, Abmelden von Hand, Plätze erhöht), rückt automatisch nach, wer am längsten wartet und hineinpasst, und
  bekommt Mail 2 „Sie sind angemeldet“. Wer nicht mehr will, meldet sich mit dem Link ab, dann rückt die nächste Person nach
- **Verwaltung:** in der Liste der Anmeldungen ein eigener Teil „Warteliste“ mit Reihenfolge; Abmelden von Hand wie bei den anderen
- **Wiederholte Termine:** eine wartende Anmeldung rückt nach, wenn an allen ihren Tagen genug frei ist
- **Löschen:** wie alle Anmeldungen nach der Frist; nach dem Termin bekommt niemand mehr eine Mail

Datenmodell (V13): `event_registration_setup.waitlist` (BOOLEAN, in jeder Zeile gefüllt); wartende Anmeldungen haben den Status `WAITING` (keine eigene
Tabelle, entschieden 16.12.), die Reihenfolge ist `date_created`. Export und Vorlagen nehmen den Schalter mit (Export-Version 8, Vorlagen-Format 11),
nie die Anmeldungen.

Entschieden (16.12.): Nachrücken automatisch; passt die erste wartende Anmeldung nicht, rückt die nächste nach, die passt; der Platz auf der Warteliste
steht in Mail und Seite.

## Offene Fragen

Keine (Stand 09.12.).

## Schritte (wenn das Konzept steht)

1. V10 + Entitäten + Einstellung im Termin-Dialog (Plätze, Schluss), Export/Vorlagen
2. Anmeldeseite (Generator), Absenden, Mail 1 + Bestätigung + Mail 2 + Abmelden
3. „noch X Plätze“ im Baustein und auf der Kalender-Seite, neu erzeugen nach Änderung
4. Liste der Anmeldungen + CSV im Admin
5. Löschen nach Frist, Abschnitt Datenschutzerklärung + Warnung beim Veröffentlichen
6. E2E: anmelden → bestätigen → ausgebucht → abmelden → wieder frei (mit Mail-Mock), axe auf der Anmeldeseite
