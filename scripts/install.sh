#!/usr/bin/env bash
# One-command installation on a server (Linux with Docker): asks for the domain, mail server and admin access,
# generates the secrets, writes docker/.env and starts everything. Caddy then gets the HTTPS certificate from
# Let's Encrypt by itself.
#   git clone … cayu && cayu/scripts/install.sh
# Without questions (e.g. for automation): set the answers as environment variables beforehand —
#   CAYU_DOMAIN, CAYU_SMTP_HOST, CAYU_SMTP_PORT, CAYU_SMTP_USER, CAYU_SMTP_PASSWORD, CAYU_MAIL_FROM,
#   CAYU_ADMIN_OUTSIDE (j/n), CAYU_COUNTRY (e.g. DE, AT, US), CAYU_TIME_ZONE (e.g. Europe/Berlin), CAYU_INSTALL_DOCKER (j/n, if Docker
#   is missing), CAYU_SECURE_SERVER (j/n: automatic security updates, SSH only with a key — scripts/secure-server.sh),
#   CAYU_SHARED (j/n: more websites on this server — each its own folder, all behind one entrance, scripts/docker.sh edge).
#   CAYU_SMTP_HOST=- skips the mail server. CAYU_CHANNEL=main: every new commit instead of released versions (scripts/docker.sh channel).
set -euo pipefail
cd "$(dirname "$0")/.."

# A new website starts on the newest released version (git tag v0.1.0 …), not on what is in work on main — and its updates bring only released
# versions (CAYU_CHANNEL in docker/.env). The script goes on with the one of that version: it may ask other questions.
CAYU_CHANNEL=${CAYU_CHANNEL:-release}
if [ "$CAYU_CHANNEL" = release ] && [ -d .git ] && [ ! -f docker/.env ]; then
    git fetch --quiet --tags origin 2> /dev/null || true
    # tags v<number>.<number>.<number> (✓ v0.1.0 ✗ v0.2.0-rc1), the highest first — the same as scripts/docker.sh newest_release
    release=$(git tag -l 'v*' --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | head -1 || true)
    if [ -n "$release" ] && [ "$(git rev-parse HEAD)" != "$(git rev-parse "$release^{commit}")" ]; then
        printf 'CaYu CMS %s wird installiert (die neueste freigegebene Version).\n' "$release"
        git checkout --quiet --detach "$release"
        exec scripts/install.sh "$@"
    fi
fi

say() { printf '%s\n' "$*"; }
fail() { printf 'Fehler: %s\n' "$*" >&2; exit 1; }

# ask VAR "question" "default" [secret] — keeps a value already set in the environment
ask() {
    local var="$1" question="$2" default="${3:-}" secret="${4:-}" answer
    if [ -n "${!var:-}" ]; then
        return
    fi
    if [ -n "$default" ]; then
        question="$question [$default]"
    fi
    if [ -n "$secret" ]; then
        read -rsp "$question: " answer || true
        echo
    else
        read -rp "$question: " answer || true
    fi
    printf -v "$var" '%s' "${answer:-$default}"
}

# random secret from the kernel's generator, only letters and digits (safe in docker/.env)
secret() {
    LC_ALL=C tr -dc 'A-Za-z0-9' < /dev/urandom | head -c "$1"
}

# values are written in single quotes (taken literally by Docker Compose) — so no single quote inside
envLine() {
    case "$2" in
        *"'"*) fail "$1 darf kein Hochkomma (') enthalten." ;;
    esac
    printf "%s='%s'\n" "$1" "$2"
}

say "CaYu CMS — Installation"
say ""

# 1) Requirements — Docker is all a server needs (Java and Node are only inside the build of the images)
if ! command -v docker > /dev/null; then
    say "Docker fehlt — CaYu CMS läuft in Docker (mehr braucht der Server nicht)."
    ask CAYU_INSTALL_DOCKER "Docker jetzt installieren? (j/n)" "j"
    case "$CAYU_INSTALL_DOCKER" in
        j|J|ja|Ja|y|Y|yes) ;;
        *) say "Von Hand: curl -fsSL https://get.docker.com | sh — danach dieses Skript noch einmal starten."; exit 1 ;;
    esac
    # root installs itself, anyone else through sudo
    sudo=""
    if [ "$(id -u)" -ne 0 ]; then
        command -v sudo > /dev/null || fail "Zum Installieren braucht es root — als root starten oder sudo einrichten."
        sudo="sudo"
    fi
    if ! command -v curl > /dev/null; then
        if command -v apt-get > /dev/null; then
            $sudo apt-get update -qq && $sudo apt-get install -y -qq curl ca-certificates > /dev/null
        else
            fail "curl fehlt — bitte installieren (z. B. dnf install curl) und das Skript noch einmal starten."
        fi
    fi
    # the official script of Docker: Docker Engine with Compose, for Debian, Ubuntu, Fedora, CentOS …
    curl -fsSL https://get.docker.com | $sudo sh || fail "Docker ließ sich nicht installieren — die Meldungen stehen oben."
    $sudo systemctl enable --now docker > /dev/null 2>&1 || true
    if [ -n "$sudo" ]; then
        # without being in the group "docker" every docker command would need sudo — it counts from the next login
        $sudo usermod -aG docker "$(id -un)"
        say ""
        say "Docker ist installiert. Bitte einmal ab- und wieder anmelden (damit $(id -un) Docker benutzen darf)"
        say "und dann dieses Skript noch einmal starten: scripts/install.sh"
        exit 0
    fi
    say "Docker ist installiert."
fi
docker compose version > /dev/null 2>&1 || fail "Docker Compose fehlt (Paket docker-compose-plugin)."
docker info > /dev/null 2>&1 || fail "Docker läuft nicht oder ist nicht erlaubt — mit sudo starten oder den Nutzer in die Gruppe docker aufnehmen."
# updates check with it whether a version is really one of CaYu (scripts/release-signature.sh) — on nearly every server already there
if ! command -v ssh-keygen > /dev/null; then
    sudo=""
    [ "$(id -u)" -eq 0 ] || sudo="sudo"
    if command -v apt-get > /dev/null; then
        $sudo apt-get update -qq && $sudo apt-get install -y -qq openssh-client > /dev/null
    fi
    command -v ssh-keygen > /dev/null || fail "ssh-keygen fehlt — bitte installieren (z. B. dnf install openssh-clients) und das Skript noch einmal starten."
fi
if [ -f docker/.env ]; then
    fail "CaYu CMS ist hier schon eingerichtet (docker/.env). Neue Version: scripts/docker.sh update — ganz von vorn: scripts/docker.sh reset && rm docker/.env"
fi

# Several websites on one server: each its own installation (this folder), all behind one shared entrance that has the ports 80 and 443
# (docker/edge/). Is there one already, this website joins it.
edgeRunning=""
if [ -n "$(docker ps -q --filter label=com.docker.compose.project=cayu-edge)" ]; then
    edgeRunning=yes
fi
if [ -n "$edgeRunning" ]; then
    say "Auf diesem Server laufen schon CaYu-Websites hinter dem gemeinsamen Eingang — diese kommt dazu."
    CAYU_SHARED=j
fi
say "Mehrere Websites auf einem Server: jede in einem eigenen Ordner (z. B. /opt/cayu-schule1, /opt/cayu-verein2),"
say "alle hinter einem gemeinsamen Eingang. Für eine einzige Website: n."
ask CAYU_SHARED "Sollen auf diesem Server mehrere CaYu-Websites laufen? (j/n)" "n"
case "$CAYU_SHARED" in
    j|J|ja|Ja|y|Y|yes) shared=yes ;;
    n|N|nein|Nein|no)  shared="" ;;
    *) fail "Bitte j oder n." ;;
esac
# alone the website needs 80 and 443 for itself; with an entrance already there, it has them
if [ -z "$edgeRunning" ] && command -v ss > /dev/null; then
    for port in 80 443; do
        if ss -Hltn "sport = :$port" | grep -q .; then
            fail "Port $port ist schon belegt (läuft ein anderer Webserver oder eine CaYu-Website allein? Die dann erst mit scripts/docker.sh edge join an den gemeinsamen Eingang)."
        fi
    done
fi

# 2) Domain
ask CAYU_DOMAIN "Domain der Website (z. B. praxis-muster.de)"
domain="${CAYU_DOMAIN#http://}"
domain="${domain#https://}"
domain="${domain%%/*}"
domain=$(printf '%s' "$domain" | tr '[:upper:]' '[:lower:]')
if ! [[ "$domain" =~ ^([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,}$ ]]; then
    fail "„${CAYU_DOMAIN}“ ist keine gültige Domain."
fi
# The name of this installation (containers, volumes, image — docker-compose.yml) from its domain: schule1.de → schule1-de
instance=""
if [ -n "$shared" ]; then
    instance=$(printf '%s' "$domain" | tr '.' '-')
    if docker volume inspect "${instance}_db" > /dev/null 2>&1; then
        fail "Es gibt auf diesem Server schon eine Installation für $domain ($instance)."
    fi
fi
# Let's Encrypt only works if the domain already points to this server — warn early instead of failing later
if command -v getent > /dev/null && command -v ip > /dev/null; then
    resolved=$(getent ahosts "$domain" | awk '{print $1}' | sort -u)
    own=$(ip -o addr show | awk '{split($4, a, "/"); print a[1]}')
    if [ -z "$resolved" ]; then
        say "Achtung: $domain ist (noch) nicht im DNS eingetragen — ohne Eintrag gibt es kein HTTPS-Zertifikat."
    elif ! grep -qxFf <(printf '%s\n' "$own") <(printf '%s\n' "$resolved"); then
        say "Achtung: $domain zeigt auf $(echo $resolved) — das ist keine Adresse dieses Servers."
        say "Für das HTTPS-Zertifikat muss der DNS-Eintrag (A/AAAA) auf diesen Server zeigen."
        say "(Hinter einer NAT-Firewall ist das normal — dann Ports 80 und 443 hierher weiterleiten.)"
    fi
fi

# Country of the website: how phone numbers and addresses are shown, and its time zone — as the admin suggests them (countries.json,
# country-time-zones.json). Only the start values: they go into the country of the new website, then the admin changes them (Settings → Country).
COUNTRIES=services/core/src/main/resources/countries.json
ZONES=services/core/src/main/resources/country-time-zones.json
say ""
ask CAYU_COUNTRY "Land der Website (Kürzel, z. B. DE, AT, CH, NL, FR, US)" "DE"
CAYU_COUNTRY="$(printf '%s' "$CAYU_COUNTRY" | tr '[:lower:]' '[:upper:]')"
# its line in countries.json: "AT": {"phone": {"countryCode": "+43", "trunkPrefix": "0"}, "addressOrder": "POSTAL_CODE_FIRST"},
countryLine="$(grep -E "^[[:space:]]*\"$CAYU_COUNTRY\": \{" "$COUNTRIES" || true)"
if [ -z "$countryLine" ] || ! printf '%s' "$CAYU_COUNTRY" | grep -qE '^[A-Z]{2}$'; then
    fail "Für das Land „${CAYU_COUNTRY}“ hat CaYu keinen Vorschlag — wähle eins aus $COUNTRIES (oder DE) und stelle es später unter Einstellungen → Land ein."
fi
CAYU_PHONE_CODE="$(printf '%s' "$countryLine" | sed -E 's/.*"countryCode": "([^"]*)".*/\1/')"
trunk="$(printf '%s' "$countryLine" | sed -E 's/.*"trunkPrefix": "([^"]*)".*/\1/')"
# "-" = none (an empty value would count as missing and become Germany's "0")
CAYU_TRUNK_PREFIX="${trunk:--}"
CAYU_ADDRESS_ORDER="$(printf '%s' "$countryLine" | sed -E 's/.*"addressOrder": "([^"]*)".*/\1/')"
if [ "$CAYU_ADDRESS_ORDER" = POSTAL_CODE_FIRST ]; then order="Postleitzahl vor dem Ort"; else order="Ort vor der Postleitzahl"; fi
say "  Telefon-Vorwahl $CAYU_PHONE_CODE, Adressen: $order"

# Time zone of the website: where its day changes (events of today, the nightly run) — the server's if it is one of the country's, else the
# country's main one (the first in country-time-zones.json)
countryZones="$(awk -v start="\"$CAYU_COUNTRY\": [" 'index($0, start) { found = 1; next } found && /\]/ { exit } found { gsub(/[ ",]/, ""); print }' "$ZONES")"
serverZone="$(timedatectl show -p Timezone --value 2>/dev/null || true)"
if [ -n "$serverZone" ] && printf '%s\n' "$countryZones" | grep -qx "$serverZone"; then
    zone="$serverZone"
else
    zone="$(printf '%s\n' "$countryZones" | head -1)"
fi
[ -n "$zone" ] || zone="Europe/Berlin"
ask CAYU_TIME_ZONE "Zeitzone der Website (z. B. Europe/Berlin, Europe/Vienna, America/New_York)" "$zone"
if [ -d /usr/share/zoneinfo ] && [ ! -f "/usr/share/zoneinfo/$CAYU_TIME_ZONE" ]; then
    fail "Unbekannte Zeitzone: $CAYU_TIME_ZONE"
fi

# 3) Mail server for the forms
say ""
say "Formulare schicken Mails über einen Mailserver (SMTP), z. B. den deines E-Mail-Anbieters."
say "Leer lassen = später eintragen — auch jederzeit in der Verwaltung unter Einstellungen → E-Mail-Versand"
say "(bis dahin melden Formulare „hat nicht geklappt“)."
ask CAYU_SMTP_HOST "SMTP-Server (z. B. smtp.example.de)" ""
if [ -z "$CAYU_SMTP_HOST" ] || [ "$CAYU_SMTP_HOST" = "-" ]; then
    CAYU_SMTP_HOST="localhost"
    CAYU_SMTP_PORT="${CAYU_SMTP_PORT:-587}"
    CAYU_SMTP_USER="${CAYU_SMTP_USER:--}"
    CAYU_SMTP_PASSWORD="${CAYU_SMTP_PASSWORD:--}"
    CAYU_MAIL_FROM="${CAYU_MAIL_FROM:-website@$domain}"
fi
ask CAYU_SMTP_PORT "SMTP-Port (STARTTLS)" "587"
ask CAYU_SMTP_USER "SMTP-Benutzername" ""
ask CAYU_SMTP_PASSWORD "SMTP-Passwort (wird nicht angezeigt)" "" secret
ask CAYU_MAIL_FROM "Absender-Adresse der Mails" "website@$domain"
[ "$CAYU_SMTP_USER" = "-" ] && CAYU_SMTP_USER=""
[ "$CAYU_SMTP_PASSWORD" = "-" ] && CAYU_SMTP_PASSWORD=""
[[ "$CAYU_SMTP_PORT" =~ ^[0-9]+$ ]] || fail "SMTP-Port muss eine Zahl sein."
# Many hosting providers block the usual mail ports (25, 465, 587) on new servers — better to know now than at the first form
if [ "$CAYU_SMTP_HOST" != "localhost" ] && command -v timeout > /dev/null; then
    # typed values as arguments, never inside the command: there "$(…)" or ";" in the host name would be run
    while ! timeout 8 bash -c 'exec 3<> "/dev/tcp/$1/$2"' _ "$CAYU_SMTP_HOST" "$CAYU_SMTP_PORT" 2> /dev/null; do
        say "Achtung: $CAYU_SMTP_HOST ist über Port $CAYU_SMTP_PORT von diesem Server aus nicht erreichbar."
        say "Manche Server-Anbieter sperren die Mail-Ports 25, 465 und 587 — viele Versanddienste (z. B. Brevo) nehmen auch Port 2525."
        other=""
        ask other "Anderen Port versuchen (leer = $CAYU_SMTP_PORT lassen, später unter Einstellungen → E-Mail-Versand ändern)" ""
        if [ -z "$other" ]; then
            break
        fi
        [[ "$other" =~ ^[0-9]+$ ]] || fail "SMTP-Port muss eine Zahl sein."
        CAYU_SMTP_PORT="$other"
    done
fi

# 4) Admin access
# Not asked: a rented server has no private network, so the admin must be reachable from outside. Only private networks makes sense
# with a VPN or an own intranet — said at the end, set with CAYU_ADMIN_OUTSIDE=n or later with scripts/docker.sh admin-access off
CAYU_ADMIN_OUTSIDE="${CAYU_ADMIN_OUTSIDE:-j}"
case "$CAYU_ADMIN_OUTSIDE" in
    j|J|ja|Ja|y|Y|yes) adminFrom="0.0.0.0/0 ::/0" ;;
    n|N|nein|Nein|no)  adminFrom="private_ranges" ;;
    *) fail "Bitte j oder n." ;;
esac
# Rootless Docker (and Docker Desktop) pass connections on from inside: Caddy sees a private address for everyone, so "only from private
# networks" would let the whole internet in — say it instead of promising a lock that is not there
if [ "$adminFrom" = "private_ranges" ] && docker info --format '{{.SecurityOptions}}' 2>/dev/null | grep -q rootless; then
    say "Achtung: Docker läuft hier ohne root (rootless). Dann sieht CaYu nicht, woher eine Anfrage kommt — „nur aus privaten Netzen“"
    say "würde für alle gelten. Die Verwaltung ist trotzdem mit Passkey bzw. Passwort + App-Code geschützt."
    say "Für die Sperre: Docker mit root betreiben (übliche Installation) und dieses Skript noch einmal starten."
fi

# 5) docker/.env with the settings — only readable by its owner; the secrets in docker/secrets/ (the database password: scripts/docker.sh)
umask 077
trap 'rm -f docker/.env.new' EXIT
{
    say "# Written by scripts/install.sh — keep it secret, it contains passwords"
    envLine CAYU_SITE "$domain"
    envLine CAYU_BASE_URL "https://$domain"
    envLine CAYU_RP_ID "$domain"
    envLine CAYU_ORIGINS "https://$domain"
    envLine CAYU_TIME_ZONE "$CAYU_TIME_ZONE"
    envLine CAYU_COUNTRY "$CAYU_COUNTRY"
    envLine CAYU_PHONE_CODE "$CAYU_PHONE_CODE"
    envLine CAYU_TRUNK_PREFIX "$CAYU_TRUNK_PREFIX"
    envLine CAYU_ADDRESS_ORDER "$CAYU_ADDRESS_ORDER"
    envLine CAYU_HTTP_PORT "80"
    envLine CAYU_HTTPS_PORT "443"
    envLine CAYU_SMTP_HOST "$CAYU_SMTP_HOST"
    envLine CAYU_SMTP_PORT "$CAYU_SMTP_PORT"
    envLine CAYU_SMTP_USER "$CAYU_SMTP_USER"
    envLine CAYU_MAIL_FROM "$CAYU_MAIL_FROM"
    envLine CAYU_ADMIN_FROM "$adminFrom"
    envLine CAYU_CHANNEL "$CAYU_CHANNEL"
    if [ -n "$instance" ]; then
        envLine CAYU_INSTANCE "$instance"
    fi
} > docker/.env.new
mv docker/.env.new docker/.env
# the secrets of core as a file (scripts/docker.sh reads and writes it the same way; the admin token stays off on a server)
mkdir -p docker/secrets
chmod 700 docker/secrets
{
    printf 'CAYU_SESSION_KEY=%s\n' "$(secret 64)"
    printf 'CAYU_ADMIN_TOKEN=\n'
    printf 'CAYU_SMTP_PASSWORD=%s\n' "$(printf '%s' "$CAYU_SMTP_PASSWORD" | sed 's/\\/\\\\/g')"
} > docker/secrets/core.properties
chmod 644 docker/secrets/core.properties

# 6) Nightly backup at 3:30 (database + media, the newest 14 are kept) — in the crontab of this user. Before the first build: docker/.env
# exists from here on and a second run of this script is refused, so a build that breaks off must not leave the server without backups
backupNote="Automatische Sicherung: jede Nacht nach backups/ (die letzten 14)."
mkdir -p backups
chmod 700 backups
if command -v crontab > /dev/null; then
    # only this folder's line replaced: the other websites of the server keep theirs
    { crontab -l 2> /dev/null | grep -vF "cd '$PWD' && scripts/docker.sh backup" || true
      echo "30 3 * * * cd '$PWD' && scripts/docker.sh backup 14 >> backups/backup.log 2>&1"
    } | crontab -
    # and the fixes of the installed version every night after it (scripts/docker.sh auto-update) — for a school without IT the normal case
    scripts/docker.sh auto-update on > /dev/null
    # and the updates an admin starts in the administration (new features need a person)
    scripts/docker.sh update-requests on > /dev/null
    backupNote="$backupNote Fehlerkorrekturen kommen nachts automatisch (aus: scripts/docker.sh auto-update off)."
else
    backupNote="Keine automatische Sicherung (crontab fehlt) — von Hand: scripts/docker.sh backup"
fi

# 7) Build and start (the first build takes a few minutes)
say ""
say "Baue und starte CaYu CMS — beim ersten Mal dauert das einige Minuten …"
start=(scripts/docker.sh up)
if [ -n "$shared" ]; then
    # behind the shared entrance (made the first time): it gets the HTTPS certificate, this website only speaks HTTP to it
    start=(scripts/docker.sh edge join)
fi
if ! "${start[@]}"; then
    say ""
    say "Der Start hat nicht geklappt (Meldung oben). Die Einstellungen sind gespeichert, die nächtliche Sicherung ist eingerichtet."
    say "Weiter mit: ${start[*]} — danach den Server absichern: scripts/secure-server.sh"
    exit 1
fi
# the first backup right away: the website starts with one, and core knows that backups work (it warns when the last one is old)
scripts/docker.sh backup 14 > /dev/null || backupNote="Die erste Sicherung hat nicht geklappt — bitte prüfen: scripts/docker.sh backup"

# 8) Secure the server: automatic security updates, SSH only with a key (only if this session came in with one)
say ""
say "Der Server lässt sich absichern: Sicherheits-Updates automatisch, SSH nur noch mit Schlüssel"
say "(nur wenn Sie gerade mit einem Schlüssel angemeldet sind — sonst ändert sich an SSH nichts)."
ask CAYU_SECURE_SERVER "Server absichern? (j/n)" "j"
case "$CAYU_SECURE_SERVER" in
    j|J|ja|Ja|y|Y|yes)
        say ""
        # the website already runs — a failed step does not undo the installation
        scripts/secure-server.sh || say "Absichern hat nicht ganz geklappt (Meldung oben) — später noch einmal: scripts/secure-server.sh"
        ;;
    *) say "Später: scripts/secure-server.sh" ;;
esac

say ""
code=""
for _ in $(seq 1 30); do
    code=$(scripts/docker.sh setup-code 2> /dev/null || true)
    [ -n "$code" ] && break
    sleep 2
done
say "Fertig. Die Website: https://$domain"
say "Erste Admin-Person anlegen: https://$domain/admin/ — mit diesem Einrichtungs-Code:"
say "  ${code:-(noch nicht da — später: scripts/docker.sh setup-code)}"
say "$backupNote Zurückholen: scripts/docker.sh restore backups/cayu-….tar.gz"
say "Tipp: Kopieren Sie die Sicherungen regelmäßig auch auf einen anderen Rechner."
if [ "$adminFrom" = "private_ranges" ]; then
    say "Die Verwaltung ist nur aus privaten Netzen erreichbar. Ändern: scripts/docker.sh admin-access on"
else
    say "Arbeiten Sie mit VPN oder im eigenen Netz (Intranet)? Dann kann die Verwaltung nur von dort erreichbar sein:"
    say "  scripts/docker.sh admin-access off"
fi
