# Änderungen

Was in CaYu CMS neu ist, in Alltags-Sprache. Die Einzelheiten stehen in der Git-Historie, offene Aufgaben in den
[Tickets](https://codeberg.org/cayu-cms/cayu-cms/issues).

## Noch nicht veröffentlicht

- Neuer Bereich „Aushänge“ und Baustein „Pinnwand“: kurze Zettel wie „Pullover gefunden“ oder „Helfer gesucht“, mit Titel, Text und
  „Sichtbar bis“, dazu ein Foto und ein Link, wenn Sie möchten. Vorgeschlagen sind vier Wochen, Sie können jeden Tag wählen. Nach dem
  letzten Tag verschwindet der Zettel von selbst von der Website. In der Verwaltung bleibt er stehen und lässt sich wieder aufhängen.
  Die Pinnwand zeigt alle Zettel auf einer eigenen Seite oder die neuesten drei, zum Beispiel auf der Startseite.
  Ändern und einzeln löschen geht auch direkt in der Seite. Aufhängen können nur Ihre eigenen Leute, das Vier-Augen-Prinzip gilt
  auch hier.
- Design: Die Vorschau rechts zeigt jede Auswahl sofort, ohne zu speichern. Die Website ändert sich erst mit „Übernehmen“. Wer die Seite
  vorher verlässt, wird gefragt. Wählen Sie bei der Akzentfarbe wieder „Automatisch“, zeigen auch die Farbskizzen nicht mehr die alte Farbe.
- Design, „Farbe des Menüs“: Der Kopf mit Logo und Menü hat auf Wunsch seine eigene Farbe, unabhängig vom Hintergrund der Seite: weiß,
  hell getönt, in Ihrer Hauptfarbe oder dunkel. Ohne Auswahl bleibt er, wie der Stil ihn zeigt. Ihre Website sieht nach dem Update also
  gleich aus.
- Design, „Über dem Startbild durchsichtig“: Beginnt eine Seite mit einem großen Hintergrundbild, liegen Logo und Menü durchsichtig
  darauf. Dafür braucht es ein helles Logo. Auf allen anderen Seiten zeigt der Kopf die „Farbe des Menüs“.
- Baustein „Hero“ mit Hintergrundbild: Der Text kann auf der halben Breite bleiben. So verdeckt er am großen Bildschirm nicht, was das Foto
  auf der anderen Seite zeigt.
- Karten: Hohe und breite Fotos nebeneinander lassen sich auf dieselbe Form zuschneiden („Form der Bilder“). Dann stehen die Titel
  darunter auf einer Höhe.
- Symbole: WhatsApp gibt es jetzt auch für Knöpfe, Karten und das Menü.
- Kontaktleiste: Am Handy stehen Telefon, E-Mail und Öffnungszeiten etwas weiter auseinander und lassen sich sicherer antippen.

## 0.4.1 — 28.12.2026

- Sicherheit: Der Baustein, der formatierte Texte von schädlichem Code säubert, ist auf dem neuesten Stand (CVE-2025-66021). Dazu
  strengere Vorgaben für den Browser, und der Server lehnt zwei Arten von Anfragen ab, die eine Website nie braucht.
- Updates: Antwortet Codeberg nachts nicht, versucht es der Server noch dreimal, statt bis zur nächsten Nacht zu warten. Ein Klick auf
  „Jetzt aktualisieren“ geht dabei nicht mehr verloren.
- Einstellungen, „Version“: Dort steht jetzt, wann der Server zuletzt nach neuen Versionen gesehen hat. Ist das zu lange her, heißt es
  nicht mehr „Das ist die neueste Version“.
- Bild auswählen: Der Dialog hat oben einen Knopf zum Schließen.

## 0.4.0 — 27.12.2026

- Baustein „Spenden“: das Spendenkonto mit Kontoinhaber, IBAN und Verwendungszweck, daneben ein QR-Code. Wer ihn mit der Bank-App
  scannt, hat die Überweisung schon ausgefüllt und vertippt sich nicht. Den Betrag wählt jeder selbst, oder Sie geben einen vor. Am Handy
  hilft der Knopf „IBAN kopieren“. Eine IBAN mit Tippfehler nimmt CaYu nicht an. Der Code gilt für Überweisungen in Euro (SEPA).
  Eine eigene Website-Vorlage enthält die IBAN nicht, damit niemand aus Versehen für ein fremdes Konto sammelt.
- Rechte der Redaktion bleiben erhalten: Wird die Seite eines Bereichs gelöscht, eine Website importiert oder eine neue Fassung
  begonnen, durfte eine Person mit Bereich danach die ganze Website ändern. Jetzt bleibt sie eingeschränkt, und kommt die Seite
  zurück, gilt ihr Bereich wieder. Ebenso bei Termin-Kategorien. **Bitte einmal nachsehen:** Bereiche, die schon vor diesem
  Update verloren gingen, lassen sich nicht wiederherstellen. Unter „Benutzer“ steht bei Betroffenen „Ganze Website“ oder „Alle Termine“.
- Niemand sperrt sich mehr aus: Ist die Anmeldung mit Passwort und Code ausgeschaltet, zählt sie nicht mehr als Weg hinein.
  Der letzte Passkey und die letzte Verbindung mit dem Login der Schule oder Firma lassen sich dann nicht entfernen. Auch die
  letzte Admin-Person, die wirklich hineinkommt, bleibt.
- Vier-Augen-Prinzip: Das Datum eines veröffentlichten Beitrags und eine Anschrift, die auf der Website steht, gingen bisher ohne
  Freigabe sofort online. Jetzt ändern sie nur Personen, die freigeben dürfen. Eine neue Anschrift für einen Entwurf kann die
  Redaktion weiter vorbereiten.
- Mediathek: Eine geänderte Bildbeschreibung oder ein neuer Dateiname steht jetzt sofort auf der Website. Bisher blieb die alte Beschreibung
  dort, bis wieder etwas veröffentlicht wurde. Mit dem Vier-Augen-Prinzip ändern das bei Bildern, die auf der Website zu sehen sind, nur
  Personen, die freigeben dürfen. Bei allen anderen Bildern darf es die Redaktion weiter.
- Mediathek: Das Logo und Bilder in der Fußzeile lassen sich nicht mehr löschen, solange sie dort verwendet werden. Bisher verschwanden sie
  dann ohne Hinweis von der Website.
- Protokoll: „Vorlage bearbeiten“ und „Neue Fassung“ sichern die bisherige Website als eigene Vorlage. Das steht jetzt auch im Protokoll.
- Menü und Anschriften: Nach dem Speichern zeigt die Verwaltung genau das, was gespeichert wurde.
- Updates: Ließen sich neue Images nicht laden, hieß es trotzdem, alles sei auf dem neuesten Stand. Jetzt steht es dabei.
- Export: Die Datei enthält nur noch Einstellungen, die zum Inhalt der Website gehören. Die Mail-Adressen für Warnungen und für Anmeldungen
  zu Terminen standen bisher mit darin. Von einem Webhook steht nur noch da, dass es ihn gab: In seiner Adresse kann ein Schlüssel stehen.
  Nach einem Import richten Sie ihn neu ein. Ältere Export-Dateien lassen sich weiter einspielen. **Haben Sie einen Export weitergegeben?**
  Dann sehen Sie nach, ob in einer Webhook-Adresse ein Schlüssel stand, und tauschen Sie ihn aus.
- Protokoll: Meldet die Verwaltung jemanden von einem Termin ab, steht das jetzt im Protokoll, mit dem Termin und ohne den Namen der Person.
- Social Media: Bringt ein WordPress-Import Profile mit, übernimmt sie jetzt auch ein schon gespeicherter Entwurf der Fußzeile. Bisher
  verschwanden sie wieder, sobald die Fußzeile veröffentlicht wurde. Stehen im Entwurf schon Profile, bleiben diese.
- Formulare: Haben zwei Personen dasselbe Formular offen, überschreibt die zweite nicht mehr unbemerkt die Änderungen der ersten. Beim
  Speichern sagt CaYu, dass das Formular inzwischen geändert wurde. Bei Seiten war das schon so.
- Kurze Störungen: Antwortet die Datenbank einen Moment nicht, sagt CaYu das jetzt. Bisher sah es an einigen Stellen so aus, als gäbe es
  eine Seite oder ein Formular nicht mehr, und bei der Erklärung zur Barrierefreiheit konnte eine zweite Fassung entstehen. Beim ersten
  „Website online stellen“ blieben Seiten dann ohne Hinweis Entwurf. Ist der Speicherplatz voll, heißt es nicht mehr, das Video sei kaputt.
- Vier-Augen-Prinzip: Ließ sich die Website nach dem Veröffentlichen nicht neu erzeugen, stand die Seite weiter auf „wartet auf Freigabe“,
  obwohl sie schon freigegeben war. Jetzt ist die Freigabe dann erledigt. Die Mail „ist online“ kommt nur, wenn die Seite es wirklich ist.
  Dasselbe gilt jetzt, wenn die ganze Website oder eine neue Fassung online geht: Eingereichte Seiten warten dann nicht weiter auf Freigabe,
  und wer sie eingereicht hat, bekommt die Mail.
- Import und „Neue Fassung“: Die Termin-Anmeldung und der Rahmen für andere Programme verweisen danach nicht mehr auf Seiten, die es nicht
  mehr gibt. Eine neue Fassung beginnt jetzt auch ohne die alte Fußzeile. Gehen Sie zurück, ist sie wieder da.
- Protokoll: Die Suche nimmt `%` und `_` jetzt wörtlich. Bisher fand `_` fast alle Einträge.
- Termine: Solange Leute angemeldet sind, lässt sich die Anmeldung zu einem Termin nicht mehr ausschalten. Bisher blieben Namen und
  E-Mail-Adressen dann gespeichert, ohne dass sie jemand sehen oder löschen konnte, bis sie nach dem Termin von selbst gelöscht wurden.
  **Haben Sie eine Anmeldung schon einmal ausgeschaltet?** Schalten Sie sie bei dem Termin wieder ein, dann sehen Sie die Liste.
- Zusatzprogramme: Ist in einem ihrer Bausteine ein Pflichtfeld leer, lässt sich die Seite nicht veröffentlichen, wie bei den eigenen
  Bausteinen. Antwortet das Programm gerade nicht, hält das niemanden auf.
- Zusatzprogramme: In `CAYU_EXTENSIONS` darf jeder Eintrag auf einer eigenen Zeile stehen, wie schon in `CAYU_EXTENSION_BLOCKS`.
- Formulare: Legt die Redaktion eine Seite aus einer eigenen Seitenvorlage an, übernimmt sie kein Ziel, das eine Admin-Person für
  das Formular gewählt hatte. Die Antworten gehen dann an den Empfänger des Formulars, bis eine Admin-Person ein Ziel wählt.
- Personen mit Bereich sehen auch bei den Hinweisen zur Barrierefreiheit und bei wartenden Freigaben nur ihre eigenen Seiten.
- Import: Anmeldungen zu Terminen bleiben erhalten, wenn der Termin auch in der Datei ist. Bisher löschte jeder Import alle
  Anmeldungen und Wartelisten. Nur ein Termin, der in der Datei fehlt, wird mit seinen Anmeldungen gelöscht. Das steht jetzt auch
  in der Rückfrage vor dem Import.
- Import: Fehlte auf dem Server die Datei eines einzigen Bildes, ließ sich der ganze Export nicht mehr einspielen, auch nicht die
  automatische Sicherung. Jetzt kommt alles andere herein, und die Verwaltung sagt, wie viele Bilder oder Dateien fehlen.
- „Vorlage bearbeiten“: Ist die Vorlage fehlerhaft, bleibt die Website, wie sie war. Bisher wurde sie zuerst geleert und blieb dann
  leer. Eine hochgeladene Vorlage (ZIP) wird außerdem genauer geprüft: Unbekannte Seitenarten und Seitenvorlagen fallen schon
  beim Hochladen auf.
- Eigene Vorlagen: Geht beim Aktualisieren einer Vorlage auf dem Server etwas schief, bleibt die bisherige Vorlage erhalten. Bisher
  konnte sie aus der Liste verschwinden.
- E-Mail-Versand: Wer die Angaben aus der Installation zum ersten Mal in der Verwaltung speicherte, verlor dabei das Passwort, und die
  Formulare konnten keine Mails mehr schicken. Jetzt bleibt es erhalten. Bei einem anderen Server oder Port verlangt die Verwaltung das
  Passwort noch einmal. **Bitte einmal nachsehen:** Kommen keine Formular-Mails an, geben Sie unter „Einstellungen“ beim E-Mail-Versand das
  Passwort neu ein und schicken Sie eine Test-Mail.
- Warnungen des Servers: War keine Adresse für Warnungen eingetragen, galt ein Problem trotzdem als gemeldet. Wer die Adresse später
  eintrug, erfuhr lange nichts davon. Jetzt kommt die Mail bei der nächsten Prüfung, spätestens nach etwa 15 Minuten.
- Updates: Solange ein Update läuft, nimmt CaYu auch keine Anmeldungen zu Terminen an, und niemand richtet ein Passwort oder die Verbindung
  mit dem Login der Schule oder Firma ein. Ginge das Update zurück, wäre das verloren. Die Website bittet, es später noch einmal zu
  versuchen. Bestätigungs-Links aus Mails gelten danach weiter.
- Updates: Eine beschädigte Sperre sperrt die Verwaltung nicht mehr für immer, sondern höchstens 30 Minuten.
- Updates: Sicherung, Update und Wiederherstellen laufen nie mehr gleichzeitig. Konnte ein nächtliches Update gar nicht erst beginnen, zum
  Beispiel ohne Netz, kommt es in der nächsten Nacht wieder. Bisher galt die Version dann für immer als fehlgeschlagen.
- Sicherung zurückspielen: Der jetzige Stand wird vorher gesichert und erst ersetzt, wenn die Sicherung vollständig eingespielt ist. Eine
  beschädigte Sicherung ändert nichts mehr. Bisher war der alte Stand dann schon gelöscht. `reset` und `fresh` fragen jetzt nach, bevor sie
  alles löschen (ohne Rückfrage: `--yes`).
- „Jetzt aktualisieren“: Kann der Server die Anfrage nicht speichern, zum Beispiel weil der Speicher voll ist, sagt die Verwaltung das jetzt.
  Bisher stand dort, die Version werde nicht angeboten.
- Website: Im Stil „Freundlich“ sind Telefon und E-Mail in der Kontaktleiste oben wieder lesbar. Sie standen in Dunkel auf der Hauptfarbe.
- Website: Wer mit der Tastatur bedient, sieht jetzt überall, wo er gerade ist, auch in der Kontaktleiste, im dunklen Kopf von „Solide“, in
  einer dunklen Fußzeile, auf farbigen Kacheln und großen Bildern. Der Rahmen hatte dort oft fast dieselbe Farbe wie der Hintergrund. Um
  Knöpfe ist er jetzt in der Hauptfarbe statt schwarz, wie bei Links.
- Suche der Website: Lässt sich die Suche nicht laden, zum Beispiel ohne Netz, sagt sie das jetzt. Bisher blieb die Seite einfach stehen.
  Zwei schnelle Suchen hintereinander zeigen keine Treffer mehr doppelt oder gemischt, und der kurze Text unter einem Treffer zeigt auch in
  langen Texten mit „ß“ die richtige Stelle.
- Formulare mit Schritten: Die Eingabetaste führt jetzt zum nächsten Schritt. Bisher passierte nichts, wenn ein späterer Schritt ein
  Pflichtfeld hatte.
- Öffnungszeiten: Die Fußzeile schreibt die Uhrzeiten jetzt wie der Baustein auf der Seite. Auf einer englischen Seite in den USA stand
  bisher unten „09:00“ und oben „9:00 AM“.
- Kopf, der oben stehen bleibt: Er verdeckt nicht mehr die Stelle, zu der ein Link springt, und auch nicht das Bild neben einem langen Text.
- Stile „Elegant“, „Sanft“ und „Freundlich“: Auch Zwischenüberschriften in Texten, Titel von Terminen und Formular-Schritten und die
  Überschriften der Fußzeile haben jetzt die Schrift der übrigen Überschriften.
- Ein Bild über die ganze Breite geht jetzt wirklich bis zum Rand und hat in keinem Stil mehr runde Ecken oder einen Rahmen.
- Website ausdrucken: Alles ist auf Papier gut lesbar, auch Titelbilder, farbige Kacheln und dunkle Fußzeilen. Antworten unter Fragen und
  Textfassungen von Videos kommen mit aufs Papier, Menü und Suche nicht.
- Im Kontrastmodus von Windows haben Knöpfe, Karten und Fragen einen Rand. Vorleseprogramme ordnen den Titel eines Videos richtig zu.
- Menü und Formulare: Wer die Seite verlässt, ohne zu speichern, wird jetzt vorher gefragt. Bisher waren die Änderungen ohne Rückfrage weg.
  Was Sie noch tippen, während gespeichert wird, bleibt stehen, auch beim eigenen CSS. Weitere Ziele und die Adresse für Antworten
  gehen nicht mehr verloren, wenn Sie zwischendurch ein Feld ansehen.
- Formulare: Eine Bedingung „Nur wenn …“, die nicht mehr passt, wird jetzt entfernt, und der Formular-Baukasten sagt, welches Feld nun
  immer sichtbar ist. Das passiert zum Beispiel, wenn Sie die Antwort löschen, auf die sie schaut, oder das Feld weiter nach oben
  schieben. Bisher ließ sich das Formular dann nicht speichern, und manche Feld-Einstellungen zeigten nur eine Fehlermeldung.
- Formulare: Ein Doppelklick auf „Neues Formular“ legt nur noch ein Formular an.
- Barrierefreiheit: Eigene Wörter, die noch nicht gespeichert sind, bleiben stehen, wenn Sie bei einem Hinweis „nicht mehr melden“ wählen
  oder beim Speichern weitertippen.
- Einstellungen: Nach „Export einspielen“ stehen dort gleich Name, Sprachen und Startseite aus der Datei. Bisher blieb der alte Stand
  stehen, und „Speichern“ schrieb ihn über die eingespielte Website.
- Editor: Wer schnell zu einer anderen Seite wechselt, verliert die letzte Änderung nicht mehr, auch nicht an der Fußzeile. Klappt das
  Speichern nicht, fragt CaYu vor dem Verlassen. „Veröffentlichen“ geht erst weiter, wenn Seite und Fußzeile gespeichert sind. Bisher
  konnte dort „Veröffentlicht“ stehen, obwohl die letzte Änderung fehlte.
- Editor: Bei schnellem Wechsel der Sprache zeigt die Vorschau immer die zuletzt gewählte, und ein getippter Text landet in der Sprache,
  in der er steht. Zwei Felder einer Adresse, die Sie kurz nacheinander ändern, bleiben beide erhalten.
- Neue Seite: Lässt sich nur der Menüpunkt nicht anlegen, etwa weil das Menü voll ist, sagt CaYu jetzt, dass die Seite da ist und nur im
  Menü fehlt. Bisher stand dort ein Fehler, und beim zweiten Versuch war die Adresse schon vergeben. Hat jemand das Menü inzwischen
  geändert, kommt die Seite trotzdem unter den gewählten Menüpunkt.
- Benutzer: Wird eine neue Rolle oder „darf freigeben“ nicht gespeichert, zum Beispiel weil Sie die Bestätigung mit dem Passkey abbrechen,
  zeigt die Liste wieder den gespeicherten Stand.
- Design und eigenes CSS: Lässt sich die Vorschau nicht laden, sagt CaYu das und bietet „Vorschau neu laden“ an. Bisher blieb sie leer.
- Verwaltung: Antwortet der Server einmal langsam, überschreibt eine ältere Antwort nicht mehr die neuere. Das betrifft Vorschau, Termine,
  Anmeldungen, Benutzer, Seitenliste und die Prüfung der Barrierefreiheit. Bei der Prüfung mit KI konnte sogar das Ergebnis einer
  anderen Seite erscheinen. Alte Meldungen und Fehler stehen beim nächsten Öffnen auch nicht mehr da.
- Verwaltung: Mehr Fehler werden angezeigt, statt dass einfach nichts passiert, zum Beispiel beim Ablehnen einer Seite, beim Löschen einer
  Seitenvorlage oder wenn die Medien nicht laden. Antwortet der Server nicht, steht das da, statt der Anmeldung oder „Einladung ungültig“.
- Website-Vorlagen: Nach „Bearbeiten“ einer Vorlage blieben die Knöpfe gesperrt, bis man die Seite neu lud. Das ist behoben.
- Kopieren: Lässt der Browser es nicht zu, etwa ohne HTTPS, sagt CaYu das und markiert den Text. Bisher stand trotzdem „Link kopiert“ da.
- Anmelden mit Code: Ein Code mit Leerzeichen („123 456“), wie ihn viele Apps zeigen und kopieren, wird angenommen.
- Zeitzonen und Länder: Die Liste zeigt alle Einträge. Bisher hörte sie ohne Hinweis nach 50 auf.
- Seitenliste mit Vier-Augen-Prinzip: Wer nicht freigeben darf, sieht „Veröffentlichen“ nicht mehr, und „Löschen“ nur bei Seiten, die nicht
  online sind. Bisher endeten die Knöpfe immer mit einem Fehler. Ein Doppelklick schickt außerdem nichts mehr doppelt.
- Menü neben der Seite: „Vorhandene Seite als Unterpunkt“ tat manchmal nichts, obwohl eine Seite gewählt war. Das ist behoben.
- Einstellungen: Beim Speichern wird die Website nur noch einmal neu erzeugt, außer Sie wählen eine andere Startseite.
- Website-Vorlagen: „Als neue Vorlage speichern“ verlangt jetzt einen Namen, bevor etwas geschickt wird.
- Dateien hochladen: Ist die Anmeldung inzwischen abgelaufen, erscheint die Anmeldung statt nur einer Fehlermeldung.
- Benutzer: Wird eine Person entfernt, klappt nicht mehr die nächste in der Liste auf.
- Verwaltung ohne Maus: Die Tab-Taste bleibt in einem offenen Fenster und springt nicht mehr dahinter. Die Menüs oben rechts lassen sich mit
  den Pfeiltasten bedienen. Beim Verschieben im Menü, bei den Anmeldungen und beim Umbenennen eines Formulars bleibt der Cursor, wo man ist.
- Verwaltung vergrößert oder im Kontrastmodus: Der Formular-Baukasten ist auch bei 200 % Zoom ganz zu bedienen, und im Kontrastmodus von
  Windows sieht man, welches Feld gerade dran ist.
- Editor: „Formular wählen“ in der Vorschau geht auch mit der Tastatur.
- Verwaltung auf Englisch: Anführungszeichen, Tastenkürzel („Ctrl“ statt „Strg“) und das Datumsmuster im Formular-Baukasten sind jetzt auch
  englisch. Der Dateiname einer Karte und die Beispiel-Antworten beim Testen eines Endpunkts richten sich nach der Sprache der Website.
- Verwaltung: Nach einem Fehler beim Anzeigen einer Seite erscheint sie wieder, sobald es geht, ohne Neuladen.
- Anmeldung zu Terminen: Anfragen mit erfundenen Terminen sperren nicht mehr alle Formulare der Website für eine Stunde.
- Anmeldung zu Terminen: Wer mehrmals auf „Bestätigen“ klickt, bekommt nur eine Mail, und die Website wird nicht jedes Mal neu erzeugt.
- Anmeldung zu Terminen: Sind je Anmeldung mehr Personen erlaubt, als es Plätze gibt, gelten die Plätze als Grenze. Bisher hieß es bei
  zu vielen Personen „ausgebucht“, obwohl alles frei war, oder die Anmeldung wartete für immer auf der Warteliste.
- Warteliste: Kommt nach dem Nachrücken keine Mail an, weil der Mail-Server ausfällt, funktioniert der bisherige Link zum Abmelden weiter.
- Formulare: Sehr lange Antworten (über 7.000 Zeichen) in Schriften wie Chinesisch oder Hindi kommen jetzt auch an. Bisher scheiterten sie, obwohl das Formular die
  Länge erlaubte.
- WordPress-Import: Ein Prozentzeichen in der Adresse einer Seite („100%-bio“) oder ein leeres Datum bricht den Import nicht mehr ab.
- Fehlerhafte Dateien und Eingaben werden mit einer verständlichen Meldung abgelehnt statt mit „Fehler auf dem Server“: Logos (SVG), Videos,
  Website-Vorlagen und die Karte, wenn OpenStreetMap gerade keine brauchbare Antwort gibt.
- Website: Ein einzelner fehlerhafter Eintrag, etwa ein Beitrag ohne Datum aus einer von Hand geänderten Export-Datei, verhindert nicht mehr,
  dass die ganze Website neu erzeugt wird. Nur dieser Teil fehlt dann.
- Termine: Liegt „bis“ vor dem ersten Tag, nennt CaYu den Suchmaschinen jetzt dasselbe Ende wie auf der Seite.
- Sicherheit: Die KI-Prüfung und der WordPress-Import verbinden sich nur noch mit der Adresse, die vorher geprüft wurde, wie schon die
  Webhooks. Ein Name, der gleich danach woanders hinführt, bringt CaYu nicht mehr in das eigene Netz des Servers.
- Sicherheit: Quarkus, die technische Grundlage von CaYu, ist auf 4.0.2.1 aktualisiert. Das schließt zwei Lücken bei Regeln, die Adressen
  schützen (CVE-2026-121844, CVE-2026-121840). Die Verwaltung prüft die Rechte unabhängig davon bei jeder Anfrage selbst.

## 0.3.0 — 23.12.2026

- Updates sind jetzt gegen Fälschung geschützt: Jede Version ist signiert, und der Server prüft das, bevor er sie übernimmt.
  Stimmt die Signatur nicht, bleibt alles, wie es ist, und es kommt eine Mail. Gilt für alle Updates nach dieser Version.
- Benutzerbuch als PDF, auf Deutsch und Englisch: Schritt für Schritt mit Bildern, von der ersten Anmeldung bis zur
  Website, die online ist. `scripts/handbook.sh` baut es passend zur Version (`--en` auf Englisch), auf Wunsch mit eigener
  Adresse und Ansprechperson.

## 0.2.0 — 22.12.2026

- „Website online stellen“ fragt nach, wenn Impressum oder Datenschutz noch nicht ausgefüllt sind. Online stellen geht
  trotzdem, die Entscheidung bleibt bei Ihnen.
- Im Editor heißt es überall „Baustein“, vorher stand an manchen Stellen „Komponente“.
- Verwaltung: die Schrift auf hellen Knöpfen ist etwas dunkler und bleibt auch unter dem Mauszeiger und beim Klicken gut
  lesbar (Kontrast 4,5:1 nach WCAG 2.2 AA in jedem Zustand).
- Fehlerkorrekturen kommen nachts von selbst (neue Installationen): nur Korrekturen der laufenden Version, mit Sicherung und
  Rückweg; eine Version, die nicht klappt, wird nicht noch einmal versucht. Ein- und ausschalten: `scripts/docker.sh auto-update on|off`.
- Unter Einstellungen → „Version“ steht, welche Version läuft und was neu ist. Neue Funktionen kommen, wenn eine Admin-Person
  „Jetzt aktualisieren“ wählt; der Server sichert vorher und geht von selbst zurück, wenn etwas nicht klappt. Eine neue Version
  und ein fehlgeschlagenes Update kommen auch per Mail. Bestehende Installationen: einmal `scripts/docker.sh channel release`,
  `scripts/docker.sh auto-update on` und `scripts/docker.sh update-requests on`.
- Eigenes CSS für Fachleute: unter Design → „Eigenes CSS bearbeiten“ auf einer eigenen Seite mit Vorschau, nur für
  Admin-Personen und mit Ausschalter. Nichts von fremden Adressen (kein `url(`, `@import`, `@font-face`), höchstens 20 KB.
  Die Klassen, auf die man sich verlassen kann, und Beispiele stehen in `project_md/eigenes-css.md`. Die Vorschau wird
  mit dem CSS auf Barrierefreiheit geprüft (axe-core, WCAG 2.2 AA); gezeigt wird, was das CSS neu an Problemen bringt.
  Unter Barrierefreiheit prüft „Alle Seiten mit eigenem CSS prüfen“ jede Seite auf dieselbe Weise.

## 0.1.1 — 18.12.2026

- Neue Installationen bekommen nur noch freigegebene Versionen: `scripts/docker.sh update` holt die neueste Version, nie den
  Stand, an dem gerade gearbeitet wird. Wer jeden neuen Stand möchte: `scripts/docker.sh channel main`.
- Installation und Update laden CaYu fertig gebaut von Codeberg, statt es auf dem Server zu bauen — in Sekunden statt
  Minuten, auch auf kleinen Servern.

## 0.1.0 — 18.12.2026

Die erste Version mit Nummer. CaYu ist seit dem 23. Oktober 2026 in Arbeit; hier steht, was bis dahin entstanden ist,
nach Bereichen geordnet.

### Grundidee

- Die Website besteht nur aus fertigen Dateien (HTML, CSS, Bilder). Kein Programm läuft im öffentlichen Teil, nichts
  lässt sich dort angreifen oder ausnutzen.
- Verwaltung und Website sind getrennt. Keine Fremd-Plugins, keine externen Schriften oder Dienste, keine Cookies.
- Barrierefrei nach WCAG 2.1 AA / BITV 2.0 ab Werk, in allen Stilen, Bausteinen und Formularen und in der Verwaltung.

### Bearbeiten, wo man es sieht

- Der Editor ist die Seite selbst: Texte, Bilder, Titel, Telefon, Öffnungszeiten, Name und Logo werden direkt dort
  geändert, wo sie auf der Website stehen.
- Bausteine per Ziehen verschieben; „Baustein einfügen“ zeigt jeden als Skizze, nach Gruppen geordnet.
- Entwurf und Veröffentlichen getrennt; was noch nicht online ist, ist sichtbar markiert. Änderungen lassen sich
  verwerfen, jede frühere Version ansehen und wiederherstellen.
- Links auf Seiten, Telefon, E-Mail oder Website — am Knopf, an der Karte und im Fließtext mit demselben Dialog.

### Bausteine

- Hero (mit wechselnden Bildern, wählbarem unterem Rand, wichtiger Stelle im Bild), Text, Text und Bild, Karten,
  Team, Fragen und Antworten, Zitat, Galerie, Video mit Untertiteln, Karte zur Anfahrt (OpenStreetMap), Kontakt,
  Öffnungszeiten, Termine, Neueste Beiträge, Formular, Trennlinie.
- Termine sortieren sich nach Zeit, auch über mehrere Tage; Vergangenes verschwindet nachts von selbst.
- Warteliste bei der Anmeldung zu Terminen: je Termin einschaltbar; ist alles voll, kommt man auf die Warteliste (Platz in
  der Mail) und rückt automatisch nach, wenn ein Platz frei wird.
- Monatsansicht für Termine: je Baustein einschaltbar; jeder Termin führt neben „Anmelden“ auf die Tabelle seines Monats
  (blättern bis zum letzten Termin), die Woche beginnt wie im Land
  der Website; ohne Skript, die Liste bleibt der Hauptweg.
- Termine zum Abonnieren: je Baustein einschaltbar; „Im Kalender abonnieren“ führt auf eine iCal-Datei, die Termine
  erscheinen im Kalender am Handy oder PC und bleiben dort aktuell. Mit QR-Code: Kamera auf den Code, das Handy abonniert.
- Baustein „Logos“: Partner, Förderer oder Siegel in einer Reihe, gleich hoch, auf dem Handy umgebrochen; auf Wunsch
  grau und farbig beim Zeigen, mit Namen darunter und Link. Der Name ist die Beschreibung des Bildes, kein Laufband.
- Stil „Elegant“ mit leichteren Überschriften.
- Vorlage „Geschäft oder Boutique“: Sortiment, Beratung mit Termin und Öffnungszeiten, für Mode, Brautmoden, Blumen,
  Geschenke oder Schmuck. Stil Elegant in Terrakotta, schwarze Fußzeile mit Kontakt und Öffnungszeiten; Fotos frei (CC0).
- Strukturierte Daten (schema.org): die Startseite nennt Name, Adresse, Telefon, E-Mail, Logo und Öffnungszeiten der
  Website (mit Öffnungszeiten als Ort, sonst als Organisation), jeder Beitrag Titel, Datum, Bild und Sprache, jeder
  gezeigte Termin Tag, Uhrzeit und Ort. Aus dem, was schon da ist. (fixes #9)
- Vorschau beim Teilen (Open Graph): Titel, Beschreibung, Adresse, Sprache und das erste Foto der Seite (sonst das
  Logo, nie eine Zeichnung) stehen im Kopf jeder Seite — Messenger und soziale Netzwerke zeigen damit eine Karte.
  Ohne neues Feld.
- Neuigkeiten als Feed (Atom) je Sprache: `/blog/feed.xml`, `/en/blog/feed.xml` … mit den neuesten 20 Beiträgen; jede
  Seite nennt ihn im Kopf, Feed-Apps finden ihn mit der Adresse der Website. Statisch, ohne Einstellung. (fixes #10)
- Fußzeile hell, dunkel oder schwarz: im Editor bei der Fußzeile wählbar, online mit „Fußzeile veröffentlichen“. Dunkel
  nimmt einen dunklen Ton der eigenen Farbe, Schwarz ist reines Schwarz mit weißer Schrift; in jedem Stil, Kontrast geprüft.
- Neue Farbe „Terrakotta“: warmes Rotbraun mit Rosé-Flächen, für Läden, Cafés und alles, was warm wirken soll.
- Termine in Website-Vorlagen in jeder Sprache (Vorlagen-Format 14): Titel, Ort und Hinweis auch in Englisch und Leichter
  Sprache. Die Vorlagen „Schule“ und die Demo zeigen ihre Termine aus dem Kalender, mit Monatsansicht und Abo.
- Galerie mit vielen Bildern: zwei Reihen mit „Alle Bilder zeigen“ oder eine Reihe zum Durchblättern; ein Bild öffnet
  sich groß über der Seite — alles ohne Skript.
- 225 Symbole in Gruppen, mit Suche.

### Menü und Sprachen

- Menü mit bis zu drei Ebenen, als Reiter, Leiste rechts oder oben; ein Hauptpunkt kann ein Knopf sein.
- Mehrere Sprachen und Leichte Sprache als Ansichten einer Seite; fehlende Texte werden je Sprache gezählt.
- Seite für Deutsche Gebärdensprache, im Kopf jeder Seite verlinkt.
- Land der Website bestimmt nur die Darstellung: Telefon, Adresse, Datum, Uhrzeit und Zeitzone.

### Design

- Neun Stile (Klar, Sanft, Solide, Elegant, Frisch, Klassisch, Minimal, Freundlich, Amtlich) auf gemeinsamer Basis.
- Farben nach Material 3, jede Palette auf Kontrast geprüft, auch eine eigene Farbe; hoher Kontrast (7:1) für
  Besucher, die ihn eingestellt haben.
- Schriften lokal ausgeliefert, Hintergrund, Akzentfarbe, Breite der Website und Form der Personenbilder wählbar.
- Symbol im Browser-Tab und auf dem Startbildschirm (Favicon) entsteht von selbst aus dem Logo, ohne Logo aus dem
  Anfangsbuchstaben des Namens in der Hauptfarbe; die Verwaltung hat ein eigenes Symbol.
- Das Logo darf eine SVG-Zeichnung sein: Beim Hochladen wird sie gesäubert (nur Formen, Farben, Text; Skripte und
  Verweise nach außen fallen weg), was nicht sicher lesbar ist, wird mit Begründung abgelehnt.
- Vier weitere Schriften (alle mit offener Lizenz, lokal ausgeliefert): Lexend, Open Sans, Fira Sans und Merriweather.
- Kontaktleiste über dem Kopf (im Design einschaltbar, Standard aus): Telefon und E-Mail der Hauptadresse und ein Link
  zur Seite mit den Öffnungszeiten, aus den Angaben, die es schon gibt.
- Fußzeile im Editor aus Bausteinen (Text, Kontakt, Öffnungszeiten, Links, Bild, Button, Social Media), als Spalten
  oder ganze Zeilen, 1–4 Spalten oder automatisch; Entwurf, bis „Fußzeile veröffentlichen“; Impressum und Datenschutz
  immer verlinkt. Die Wahl „Einfach/Mehrspaltig“ im Design und das Fußzeilen-Menü sind weg, bestehende Websites sehen
  gleich aus. Export (Format 8) und Website-Vorlagen (Format 12) nehmen die Fußzeile mit. (fixes #45)
- Seitenwechsel im Editor schneller: alles für eine Seite kommt in einer Anfrage statt in über zwanzig. (fixes #47)
- Social-Media-Links in der Fußzeile: Im Baustein Social Media die Adresse des Profils hineinkopieren, die Plattform ist
  schon vorausgewählt. Nur Links mit eigenen Symbolen, von den Plattformen wird nichts geladen. Eigene Vorlagen und der
  WordPress-Import (Menü „Social“) nehmen sie mit, eine weitergegebene Vorlage nicht.

### Barrierefreiheit prüfen und erklären

- Hinweise beim Bearbeiten: fehlende Bildbeschreibung (Pflicht, außer bei Schmuck-Bildern), Sprünge bei
  Überschriften, schwer lesbare Wörter, Text auf unruhigen Fotos.
- Prüfung vor dem Veröffentlichen und Übersicht über alle Seiten.
- Erklärung zur Barrierefreiheit aus der Übersicht erzeugt, nach EU-Muster.
- KI-Prüfung der Inhalte, ab Werk aus, nur auf Knopfdruck und mit einem selbst gewählten Anbieter oder eigenem Modell.

### Website-Vorlagen und Umzug

- Eine leere Website startet mit einer fertigen Vorlage: Praxis, Tierarztpraxis, Schule, Handwerksbetrieb, Verein,
  Café oder Laden — jede vorher als ganze Website ansehen.
- Die eigene Website als Vorlage speichern, als ZIP weitergeben und in einem anderen CaYu laden.
- Vorlagen für Impressum, Datenschutz und Barrierefreiheit.
- Umzug von WordPress: Seiten, Beiträge, Bilder mit Beschreibung, Menüs und Farbe werden eine eigene Vorlage.
- Export aller Inhalte als ZIP in offenem Format; einen Export als neue Fassung ausprobieren, während die Website
  draußen unverändert bleibt.

### Formulare

- Baukasten mit Schritten, Hinweistexten, Hilfetexten und Bedingungen; Einwilligung zum Datenschutz als eigenes Feld.
- Antworten per Mail oder als signiertes JSON an einen eigenen Endpunkt; nichts wird auf dem Server gespeichert.
- Spam-Schutz ohne Captcha und Grenzen je Formular und Website.
- Mailserver in der Verwaltung einstellen, mit Test-Mail.

### Anmeldung und Rechte

- Anmeldung mit dem Login der Schule oder Firma (OpenID Connect): einrichten unter „Benutzer“ oder fest in der
  Installation, verbinden über die Einladung oder „Meine Anmeldung“, nur eingeladene Personen, der Inhaber behält
  einen Passkey, erneute Bestätigung auch über den Login.
- Wege zur Anmeldung: Passwort + App-Code und Login der Schule je erlauben oder ausschalten, frei kombinierbar; Passkey geht
  immer; ausschalten nur, wenn danach jede Person noch einen Weg hat.
- Offene Einladungen zeigen in der Personenliste, bis wann der Link gilt, abgelaufene sind markiert; eine offene
  Einladung lässt sich zurückziehen, die Person bleibt.
- Passwort und App-Code lassen sich jederzeit in „Meine Anmeldung“ einrichten, ändern (neues Passwort, neues
  Handy) und wieder entfernen, solange ein Passkey bleibt.
- Anmeldung mit Passkeys; ohne Passkey mit Passwort und Code aus einer Authenticator-App, mit Notfall-Codes.
- Einladungen, Rollen Admin und Redaktion (als eigene Tabelle), Inhaber der Website: andere Admins können ihn nicht
  entfernen oder sein Konto ändern, übergeben nur er selbst oder ein Befehl auf dem Server; eigene Geräte verwalten, überall abmelden, erneute Bestätigung vor
  gefährlichen Aktionen, Notfall-Link über den Server.
- Rechte je Bereich: Eine Person der Redaktion lässt sich auf Menüpunkte mit ihren Unterpunkten begrenzen. Sie ändert
  nur diese Seiten, legt neue Seiten nur dort an (im Menü darunter), sieht alle Medien und ändert oder löscht nur ihre
  eigenen. Menü und Einstellungen bleiben ihr verschlossen.
- Protokoll aller Änderungen mit Suche und Filtern, Einträge nach einem Jahr gelöscht.

### Installation und Betrieb

- Installation mit einem Befehl (`scripts/install.sh`): Docker, HTTPS automatisch, fragt Domain, Mail und Land.
- Server absichern auf Wunsch: Sicherheits-Updates automatisch, SSH nur mit Schlüssel, fail2ban.
- Sicheres Update: Verwaltung kurz gesperrt, Sicherung vorher, neue Version geprüft, sonst automatisch zurück; holt
  auch die neuesten Images von PostgreSQL, Caddy und Java. Ein abgebrochenes Update wird beim nächsten erkannt.
- Nächtliche Sicherung, Wiederherstellen, Sicherungen auf den eigenen Rechner holen.
- Mehrere Websites auf einem Server: jede eine eigene Installation mit eigener Datenbank und eigenem Update, vorne ein
  gemeinsamer Eingang für HTTPS (`install.sh` fragt danach, `scripts/docker.sh edge`).
- Geheimnisse (Datenbank-Passwort, Schlüssel) als Dateien in `docker/secrets/`, nicht in Umgebungsvariablen.
- Zustand des Servers in der Verwaltung; Warnungen per Mail bei voller Platte, fehlender Sicherung, ablaufendem
  Zertifikat oder wenn die Website von außen nicht erreichbar ist.
- Schalter „Suchmaschinen dürfen die Website finden“ für Websites im Aufbau.
- Quarkus 4.0.2 (vorher 3.40.2): neue Hauptversion mit Jackson 3, Vert.x 5 und Hibernate 8. Für die Leute ändert sich nichts,
  alte Sicherungen und Vorlagen werden gelesen wie bisher.
