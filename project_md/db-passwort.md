# Datenbank-Passwort und andere Geheimnisse (Stand 26.11.2026)

## Wie es jetzt ist

- Das Passwort ist zufällig (40 Hex-Zeichen). `scripts/docker.sh` erzeugt es beim ersten Start.
- Es liegt als Datei in `docker/secrets/`, nicht mehr in `docker/.env`:
  - `db_password` liest PostgreSQL (`POSTGRES_PASSWORD_FILE`), aber nur beim ersten Start, wenn die Datenbank angelegt wird.
  - `db.properties` liest core (`QUARKUS_CONFIG_LOCATIONS=/run/secrets/db.properties`).
- Der Ordner hat die Rechte 700 (nur der Besitzer). Die Dateien darin haben 644, weil die Container sie als eigene Benutzer
  lesen (postgres 999, core 1001).
- Warum nicht mehr in `.env`: Umgebungsvariablen zeigt `docker inspect`, und sie stehen in `/proc/*/environ`.
- `docker/secrets/` ist in `.gitignore` und in `Dockerfile.dockerignore` eingetragen. Es ist auch nicht in den
  Sicherungen (wie `.env`): Ein neuer Server bekommt ein eigenes Passwort.
- Die Datenbank ist von außen nicht erreichbar. Nur Caddy öffnet Ports, PostgreSQL läuft nur im internen Docker-Netz.

## Umstellung bestehender Installationen

Beim ersten Aufruf von `docker.sh` (egal welcher Befehl), wenn `docker/secrets/db_password` fehlt:

1. Steht `CAYU_DB_PASSWORD` in `docker/.env`, zieht der Wert in die Dateien um und die Zeile verschwindet aus `.env`.
   Die Datenbank behält ihr Passwort.
2. Sonst, wenn es das Volume `cayu_db` schon gibt: `cayu` (das alte Standard-Passwort der lokalen Umgebung).
3. Sonst: ein neues Zufallspasswort.

## Passwort wechseln

`scripts/docker.sh db-password`:

1. Neues Passwort per `ALTER USER cayu PASSWORD …` in der Datenbank setzen.
2. Die Dateien neu schreiben.
3. core neu anlegen (`--force-recreate`): Eine eingebundene Datei behält sonst ihren alten Inhalt.
4. Wird core nicht bereit, kommt das alte Passwort zurück, in der Datenbank und in den Dateien.

PostgreSQL braucht dafür keinen Neustart.

Hinweis: Eine Änderung nur an der Datei wirkt nicht auf eine Datenbank, die es schon gibt. Immer `db-password` benutzen.

## Passwort ansehen, in die Datenbank schauen

Auf dem Server in `/opt/cayu`:

```bash
cat docker/secrets/db_password; echo     # das Passwort (die Datei hat kein Zeilenende, darum "; echo")
cat docker/secrets/db.properties         # dasselbe, so wie core es liest
```

`echo docker/secrets/db_password` zeigt nur den Dateinamen, nicht den Inhalt.

In die Datenbank geht es auch ohne Passwort (im Container ist der lokale Zugang ohne Passwort erlaubt):

```bash
docker compose -f docker/docker-compose.yml exec db psql -U cayu cayu
```

Das Passwort nirgends hineinkopieren (Chat, Mail, Notizen). Ist es doch passiert: `scripts/docker.sh db-password` setzt ein neues.

## ⚠ Noch offen / nicht vergessen

- [x] **Demo-Server einmal von Hand** (erledigt 15.11.: auf 8741c24, danach `db-password`): `scripts/docker.sh update` läuft dort noch mit dem alten Skript, das die
      Umstellung nicht kennt. Das Update würde scheitern und automatisch zurückgehen. Darum: neuen Stand holen (git bundle)
      und dann `scripts/docker.sh up`. Danach prüfen, ob `docker/secrets/` da ist und ob `CAYU_DB_PASSWORD` aus `.env` weg ist.
- [x] **Rückweg von `db-password` testen** (erledigt 15.11.): Eine Kopie des Skripts schrieb ein falsches Passwort. core scheiterte
      („password authentication failed“), das alte Passwort kam in Datenbank und Dateien zurück, core war wieder bereit.
- [x] **Update-Skript für die Zukunft** (erledigt 15.11.): `update` macht nach dem `git merge` mit der neuen Fassung weiter
      (`exec "$0" update-merged …`). Gilt ab dem Update, das von dieser Fassung aus startet.
- [x] `update-test.sh` prüft „Website online“ jetzt über `robots.txt` (erledigt 15.11.). Die Datei ist in jeder
      veröffentlichten Fassung, auch wenn die Startseite ein Entwurf ist.
- [ ] Rest-Risiko (bewusst so gelassen): Wer root auf dem Server ist, kann die Datei lesen. Im PostgreSQL-Container
      bleibt `POSTGRES_PASSWORD` nach dem Start in der Umgebung des Prozesses (das macht das offizielle Image so).
      Ein externer Secret-Manager (Vault) ist für eine Installation pro Server zu viel.

## Getestet am 15.11.2026

- Lokal: Umstellung aus `.env` (gleiches Passwort, Zeile weg, `.env` mit Rechten 600) und zweimal `db-password`
  hintereinander. Danach antwortet die Verwaltung.
- `docker inspect` von core und db zeigt kein Passwort mehr.
- Linux (Docker in Docker, Ordner gehört root): frische Installation mit Zufallspasswort, dann `db-password`. Klappt.
- `scripts/update-test.sh`: gutes Update, kaputtes Update mit Rückweg und Sperre grün (außer der 404 oben).
- Unterwegs behoben: `tr < /dev/urandom | head` beendete das Skript wegen `pipefail` ohne Meldung. Jetzt `openssl rand -hex`.

## Die anderen Geheimnisse von core (seit 26.11.2026)

Sitzungs-Schlüssel, Admin-Token und SMTP-Passwort liegen genauso als Datei: `docker/secrets/core.properties`.

```
CAYU_SESSION_KEY=…      hält Leute angemeldet und verschlüsselt gespeicherte Passwörter (Mail, KI, TOTP)
CAYU_ADMIN_TOKEN=…      für Skripte (Demo-Inhalte, E2E-Tests); leer = aus
CAYU_SMTP_PASSWORD=…    das Passwort des Mail-Servers der Installation
```

- Lokal legt `scripts/docker.sh` die Datei beim ersten Start an (neuer Schlüssel, neues Token).
  Auf einem Server schreibt sie `scripts/install.sh` (das Token bleibt aus).
- Ältere Installationen hatten die Werte in `docker/.env`. Beim ersten Aufruf von `docker.sh` werden sie in die Datei kopiert,
  niemand wird abgemeldet. Aus `.env` verschwinden sie erst, wenn core mit der Datei bereit ist (nach `up` oder einem
  erfolgreichen `update`). Geht ein Update zurück, liest die alte Version sie weiter aus `.env`.
- **Admin-Token an und aus** (nicht mehr `.env` von Hand bearbeiten):
  ```bash
  scripts/docker.sh admin-token on    # neues Token, wird einmal angezeigt
  scripts/docker.sh admin-token off   # wieder aus — auf einem Server nach getaner Arbeit immer
  ```
- **Den Sitzungs-Schlüssel nie ändern oder verlieren:** Damit wären alle abgemeldet, und die verschlüsselt gespeicherten
  Passwörter (Mail-Server in der Verwaltung, KI-Schlüssel, App-Codes beim Passwort-Login) nicht mehr lesbar. Bei einem Umzug auf
  einen neuen Server `docker/secrets/` mitnehmen, sonst müssen diese neu eingegeben werden.
