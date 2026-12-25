# Installation unter Linux

Diese Anleitung führt Schritt für Schritt durch die Installation. Es gibt zwei Wege:

- **A. Auf dem eigenen Linux-Rechner ausprobieren.** Die Website läuft dann unter http://localhost:8480, nur auf diesem
  Rechner. Für den Anfang ist das der richtige Weg.
- **B. Auf einem Server mit eigener Domain.** Die Website ist dann im Internet erreichbar, mit HTTPS.

Unter Windows: erst [Installation unter Windows](installation-windows.md) (WSL 2 und Docker), dann geht es hier weiter.

Beide Wege brauchen dasselbe: Linux, Docker und den Code. CaYu läuft komplett in Docker. Java, Node oder PostgreSQL
musst du nicht selbst installieren.

## Was der Rechner braucht

- Linux: Debian, Ubuntu, Fedora oder ähnlich. Getestet mit Debian 12/13 und Ubuntu 24.04.
- Mindestens 4 GB Arbeitsspeicher, 8 GB sind besser. Beim ersten Start baut Docker das Programm selbst, das braucht
  Speicher. Danach reichen etwa 1 GB.
- Etwa 10 GB freier Platz auf der Platte.
- Internet beim ersten Start: Docker lädt PostgreSQL, Caddy, Java und Node.
- Die Programme `git`, `curl` und `openssl`. Meistens sind sie schon da. Wenn nicht:
  ```bash
  sudo apt install git curl openssl      # Debian, Ubuntu
  sudo dnf install git curl openssl      # Fedora
  ```

## Schritt 1: Docker installieren

Prüfen, ob Docker schon da ist:

```bash
docker compose version
```

Wenn eine Version erscheint (z. B. `Docker Compose version v2.…`), weiter mit Schritt 2. Sonst Docker installieren:

```bash
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER
```

Der zweite Befehl erlaubt deinem Benutzer, Docker ohne `sudo` zu benutzen. Das gilt erst nach einer **neuen Anmeldung**.
Also einmal abmelden und wieder anmelden, oder den Rechner neu starten. Danach prüfen:

```bash
docker run --rm hello-world
```

Es muss „Hello from Docker!“ erscheinen.

## Schritt 2: Den Code holen

Der Code liegt öffentlich auf Codeberg: https://codeberg.org/cayu-cms/cayu-cms

```bash
cd ~
git clone https://codeberg.org/cayu-cms/cayu-cms.git cayu
cd cayu
```

Ab jetzt laufen alle Befehle im Ordner `~/cayu`.

Einen neuen Stand holt später `scripts/docker.sh update` selbst von Codeberg (siehe unten).

## A. Auf dem eigenen Rechner ausprobieren

### Starten

```bash
scripts/docker.sh up
```

Beim ersten Mal dauert das 5 bis 15 Minuten, weil Docker das Programm baut. Am Ende steht:

```
CaYu CMS läuft: http://localhost:8480
```

Dabei legt das Skript selbst an, was es braucht:

- `docker/.env` mit den Einstellungen. Mails gehen hier nicht wirklich hinaus, sie stehen nur im Log.
- `docker/secrets/` mit einem zufälligen Passwort für die Datenbank, einem Sitzungs-Schlüssel und einem Admin-Token für
  Skripte (`core.properties`). Das Token schaltest du mit `scripts/docker.sh admin-token on|off` an oder aus.

Beide gehören nicht ins Git und bleiben auf deinem Rechner.

### Als erste Admin-Person anmelden

Die Anmeldung geht mit einem Passkey oder, wo das nicht klappt, mit Passwort und Code aus einer Authenticator-App.

1. Den Einrichtungs-Code holen:
   ```bash
   scripts/docker.sh setup-code
   ```
   Es erscheint ein Code aus 16 Zeichen.
2. Im Browser http://localhost:8480/admin/ öffnen.
3. Den Code und deinen Namen eingeben, dann „Weiter“.
4. „Passkey einrichten“ und mit Fingerabdruck, Geräte-PIN, Handy oder Sicherheitsschlüssel bestätigen.
   Geht das nicht (unter Linux oft so): „Passwort und Code einrichten“, mit einer Authenticator-App auf dem Handy
   (Google Authenticator, Microsoft Authenticator, FreeOTP …) den QR-Code scannen, dann die Notfall-Codes aufschreiben.

Passkeys unter Linux: Bietet der Browser einen QR-Code an, geht es mit dem Handy (der Rechner braucht Bluetooth).
Bietet er nur einen Sicherheitsschlüssel an, nimm Passwort und Code. Mehr dazu steht in `anleitung-anmeldung.md`.

### Demo-Inhalte laden (wenn du willst)

```bash
scripts/docker.sh demo
```

Das füllt eine **leere** Website mit einer Beispiel-Praxis in Deutsch, Englisch und Leichter Sprache (jeder Baustein einmal,
mit Video und Karte) und stellt sie online. Danach unter http://localhost:8480/ ansehen. Hat die Website schon Seiten:
`scripts/docker.sh fresh` (fragt nach, löscht alles und lädt die Demo neu).

### Wichtige Befehle

```bash
scripts/docker.sh up          # starten (oder nach einer Änderung neu bauen)
scripts/docker.sh down        # anhalten, die Daten bleiben
scripts/docker.sh logs        # das Log von core mitlesen (beenden mit Strg+C)
scripts/docker.sh backup      # Sicherung nach backups/
scripts/docker.sh reset       # anhalten und ALLE Daten löschen (fragt nach)
```

### Wenn etwas nicht klappt

| Meldung | Was tun |
|---|---|
| `permission denied … docker.sock` | Der Benutzer darf Docker noch nicht benutzen. Schritt 1: `usermod`, dann neu anmelden. |
| `port is already allocated` (8480 oder 8443) | Ein anderes Programm benutzt den Port. In `docker/.env` z. B. `CAYU_HTTP_PORT=8580` **und** `CAYU_ORIGINS=http://localhost:8580` eintragen, sonst geht der Passkey nicht. Dann `scripts/docker.sh up`. |
| `No space left on device` | Docker hat keinen Platz mehr. `docker system df` zeigt, was Platz belegt, `docker system prune` räumt alte Reste weg. |
| `V1__init.sql hat sich geändert` | Nach einem neuen Stand passt die Datenbank nicht mehr (nur bis zum ersten Release). `scripts/docker.sh fresh` |
| Der Passkey-Dialog erscheint nicht | Die Adresse muss genau `http://localhost:8480` sein, nicht `127.0.0.1` oder die IP des Rechners. |
| Bau bricht mit „Killed“ ab | Zu wenig Arbeitsspeicher. Andere Programme schließen oder mehr Speicher geben. |

Die Website lässt sich so nur auf diesem Rechner öffnen. Von einem anderen Gerät im WLAN geht die Website, die
Anmeldung nicht: Passkeys sind an die Adresse `localhost` gebunden. Für den Zugriff von überall ist Weg B da.

## B. Auf einem Server mit eigener Domain

Voraussetzungen zusätzlich zu oben:

- Ein Server mit fester IP-Adresse, auf dem die Ports **80 und 443** frei sind (kein anderer Webserver).
- Eine Domain oder Subdomain (z. B. `test.example.de`), deren **DNS-Eintrag (A, gern auch AAAA) auf diesen Server
  zeigt**. Ohne diesen Eintrag gibt es kein HTTPS-Zertifikat. Den Eintrag vorher setzen, er braucht manchmal eine Stunde.
- Für die Mails der Formulare: die Zugangsdaten eines Mailservers (SMTP). Das kann auch später in der Verwaltung
  eingetragen werden.

Dann, nach Schritt 1 und 2:

```bash
scripts/install.sh
```

Das Skript fragt nacheinander:

1. Docker installieren, falls es fehlt.
2. Die **Domain** der Website. Es prüft gleich, ob der DNS-Eintrag auf den Server zeigt.
3. Das **Land** (z. B. `DE`) und die **Zeitzone** (z. B. `Europe/Berlin`). Das bestimmt, wie Telefonnummern, Adressen
   und Datum aussehen.
4. Den **Mailserver** (SMTP-Server, Port, Benutzer, Passwort, Absender). Leer lassen geht, dann später unter
   Einstellungen → E-Mail-Versand. Sperrt der Anbieter die Mail-Ports, schlägt das Skript Port 2525 vor.
5. Ob der **Server abgesichert** werden soll: automatische Sicherheits-Updates, SSH nur mit Schlüssel, fail2ban.
   Empfohlen: ja. SSH wird nur umgestellt, wenn du gerade selbst mit einem SSH-Schlüssel angemeldet bist, damit du dich
   nicht aussperrst.

Danach baut und startet es alles. Caddy holt das HTTPS-Zertifikat von Let's Encrypt selbst. Außerdem trägt das Skript
eine nächtliche Sicherung ein (3:30 Uhr, die neuesten 14 bleiben).

Die Verwaltung ist danach aus dem Internet erreichbar, geschützt mit Passkey. Wer mit VPN oder im eigenen Netz (Intranet)
arbeitet, kann sie auf private Netze beschränken: `scripts/docker.sh admin-access off`.

Anmelden wie bei A: `scripts/docker.sh setup-code`, dann `https://<deine-domain>/admin/` öffnen.

### Auf dem Server später

```bash
scripts/docker.sh update                 # neue Version: sperrt die Verwaltung, sichert, baut, prüft; geht es schief, automatisch zurück
scripts/docker.sh backup                 # Sicherung jetzt
scripts/docker.sh admin-access on|off    # Verwaltung von überall / nur aus privaten Netzen
scripts/docker.sh db-password            # neues Passwort für die Datenbank
scripts/docker.sh recovery "Name"        # Notfall-Link, wenn die einzige Admin-Person ihren Passkey verloren hat
```

Den Login der Schule oder Firma (OpenID Connect) trägt eine Admin-Person im Admin ein (siehe
`anleitung-anmeldung.md`). Soll er für die Installation fest sein, in `docker/.env` `CAYU_OIDC_ISSUER`,
`CAYU_OIDC_CLIENT_ID`, `CAYU_OIDC_SECRET` und `CAYU_OIDC_NAME` setzen; dann gilt er und ist im Admin nur zu lesen.

### Mehrere Websites auf einem Server

Auf einem Server können mehrere CaYu-Websites laufen, z. B. für zwei Vereine. Jede ist eine eigene Installation in einem
eigenen Ordner, mit eigener Datenbank, eigenen Medien, eigenen Sicherungen und eigener Version. Ein Update trifft nur
diese eine. Vorne steht ein gemeinsamer **Eingang** (ein Caddy in `../cayu-edge`): Nur er hat die Ports 80 und 443, holt
die HTTPS-Zertifikate für alle Domains und schickt jede Domain an ihre Installation.

```bash
git clone https://codeberg.org/cayu-cms/cayu-cms.git /opt/cayu-schule1
/opt/cayu-schule1/scripts/install.sh        # „Sollen auf diesem Server mehrere CaYu-Websites laufen?“ → j
git clone https://codeberg.org/cayu-cms/cayu-cms.git /opt/cayu-verein2
/opt/cayu-verein2/scripts/install.sh        # findet den Eingang und hängt sich selbst daran
```

Jede Domain braucht ihren DNS-Eintrag auf diesen Server. Speicher: je Website etwa 2,5 GB (mit `CAYU_CORE_MEMORY=1g`
in `docker/.env` weniger); auf 8 GB passen zwei bis drei.

```bash
scripts/docker.sh edge list       # alle Websites am Eingang und ihr Ordner
scripts/docker.sh edge join       # eine Website, die bisher allein lief, an den Eingang (vorher CAYU_INSTANCE in docker/.env, siehe unten)
scripts/docker.sh edge leave      # die letzte Website wieder allein (Ports 80 und 443)
scripts/docker.sh reset           # eine Website ganz löschen — ihre Domain geht auch aus dem Eingang
```

Eine Website, die schon allein läuft (z. B. in `/opt/cayu`), heißt intern `cayu`. Bekommt sie einen eigenen Namen,
beginnt sie mit leeren Volumes. Darum in dieser Reihenfolge (die Website ist dabei einige Minuten offline):

```bash
scripts/docker.sh backup
scripts/docker.sh down                                    # unter dem alten Namen — sonst hält sie die Ports 80 und 443 fest
echo "CAYU_INSTANCE='schule1-de'" >> docker/.env
scripts/docker.sh edge join
scripts/docker.sh restore backups/cayu-….tar.gz           # die Sicherung von eben
scripts/docker.sh backup                                  # sonst meldet „Zustand des Servers“, dass es noch keine Sicherung gibt
```

Die alten Volumes (`cayu_db`, `cayu_media` …) bleiben als Rückweg liegen, bis Sie sie selbst löschen.

Die Verwaltungs-Sperre („nur aus privaten Netzen“) und die Grenzen für Anmeldung und Formulare sehen auch hinter dem
Eingang die Adresse der Besucher, nicht die des Eingangs: Jede Installation glaubt `X-Forwarded-For` nur, wenn die
Anfrage aus dem Netz des Eingangs kommt.

Die Sicherungen auch außerhalb des Servers aufbewahren. Auf dem eigenen Rechner (nicht auf dem Server):
`scripts/fetch-backups.sh root@<server>` holt alle, die noch fehlen.

Nicht vergessen: Docker selbst wird nicht automatisch aktualisiert. Ab und zu `sudo apt update && sudo apt upgrade`.

## Rückmeldung

Was nicht geklappt hat oder unklar war, bitte mit der genauen Meldung an Yusuf. Die meisten Hinweise stehen am Ende
von `scripts/docker.sh logs` oder in der Ausgabe von `scripts/docker.sh up`.
