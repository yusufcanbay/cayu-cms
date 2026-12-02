# Mitmachen bei CaYu CMS

Danke, dass du helfen willst. CaYu soll kleinen Websites helfen (Praxen, Handwerker, Vereine, Schulen) und bleibt
dauerhaft offen unter der [AGPL-3.0](LICENSE). Beiträge stehen unter derselben Lizenz.

## Bevor du anfängst

- Lies `CLAUDE.md` (Coding-Konventionen, Leitplanken) und `project_md/concept.md`.
- Größere Änderungen bitte erst in einem Issue besprechen. CaYu ist bewusst schlank, nicht jede gute Idee gehört in
  den Kern.
- `./gradlew test` muss grün sein (mindestens 95 % Zeilen-Abdeckung), neue Komponenten sind barrierefrei (WCAG 2.1 AA,
  E2E mit axe-core).

## Ticket anlegen

Fehler und Ideen gehören in ein Ticket auf [Codeberg](https://codeberg.org/cayu-cms/cayu-cms/issues). Unter
„Neues Issue“ gibt es zwei Vorlagen:

- **Fehler melden**: was passiert ist, was du erwartet hast, die Schritte, mit denen es sich zeigt, und wo
  (Website oder Verwaltung, Browser, Version).
- **Idee vorschlagen**: wofür du es brauchst, wer es nutzt und wie du es dir vorstellst.

Bitte vorher kurz suchen, ob es das Ticket schon gibt. Sicherheitslücken nie als Ticket, sondern per Mail wie in
[SECURITY.md](SECURITY.md) beschrieben.

## Wie entwickelt wird

Architektur, Entscheidungen und Prüfung des Codes liegen beim Maintainer. KI-Werkzeuge werden unterstützend genutzt,
etwa beim Schreiben von Code, Commit-Texten und Dokumentation. Jeder Beitrag wird vor dem Commit von einem Menschen
geprüft.

## Developer Certificate of Origin (DCO)

Wir verlangen keine Rechteübertragung (CLA). Mit jedem Commit bestätigst du nur, dass du den Code beitragen darfst
— nach dem [Developer Certificate of Origin](https://developercertificate.org/). Dazu trägt jeder Commit eine Zeile

```
Signed-off-by: Vorname Nachname <adresse@example.org>
```

Die Zeile setzt Git automatisch:

```bash
git commit -s
```

Vergessen? `git commit --amend -s` für den letzten Commit, `git rebase --signoff main` für mehrere.

Der Text des DCO (Version 1.1):

```
Developer Certificate of Origin
Version 1.1

Copyright (C) 2004, 2006 The Linux Foundation and its contributors.

Everyone is permitted to copy and distribute verbatim copies of this
license document, but changing it is not allowed.


Developer's Certificate of Origin 1.1

By making a contribution to this project, I certify that:

(a) The contribution was created in whole or in part by me and I
    have the right to submit it under the open source license
    indicated in the file; or

(b) The contribution is based upon previous work that, to the best
    of my knowledge, is covered under an appropriate open source
    license and I have the right under that license to submit that
    work with modifications, whether created in whole or in part
    by me, under the same open source license (unless I am
    permitted to submit under a different license), as indicated
    in the file; or

(c) The contribution was provided directly to me by some other
    person who certified (a), (b) or (c) and I have not modified
    it.

(d) I understand and agree that this project and the contribution
    are public and that a record of the contribution (including all
    personal information I submit with it, including my sign-off) is
    maintained indefinitely and may be redistributed consistent with
    this project or the open source license(s) involved.
```
