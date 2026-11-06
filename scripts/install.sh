#!/usr/bin/env bash
# One-command installation on a server (Linux with Docker): asks for the domain, mail server and admin access,
# generates the secrets, writes docker/.env and starts everything. Caddy then gets the HTTPS certificate from
# Let's Encrypt by itself.
#   git clone … cayu && cayu/scripts/install.sh
# Without questions (e.g. for automation): set the answers as environment variables beforehand —
#   CAYU_DOMAIN, CAYU_SMTP_HOST, CAYU_SMTP_PORT, CAYU_SMTP_USER, CAYU_SMTP_PASSWORD, CAYU_MAIL_FROM,
#   CAYU_ADMIN_OUTSIDE (j/n), CAYU_TIME_ZONE (e.g. Europe/Berlin). CAYU_SMTP_HOST=- skips the mail server.
set -euo pipefail
cd "$(dirname "$0")/.."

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

# 1) Requirements
if ! command -v docker > /dev/null; then
    say "Docker fehlt. Installieren lässt es sich mit dem offiziellen Skript von Docker:"
    say "  curl -fsSL https://get.docker.com | sh"
    say "Danach dieses Skript noch einmal starten."
    exit 1
fi
docker compose version > /dev/null 2>&1 || fail "Docker Compose fehlt (Paket docker-compose-plugin)."
docker info > /dev/null 2>&1 || fail "Docker läuft nicht oder ist nicht erlaubt — mit sudo starten oder den Nutzer in die Gruppe docker aufnehmen."
if [ -f docker/.env ]; then
    fail "CaYu CMS ist hier schon eingerichtet (docker/.env). Neue Version: scripts/docker.sh update — ganz von vorn: scripts/docker.sh reset && rm docker/.env"
fi
if command -v ss > /dev/null; then
    for port in 80 443; do
        if ss -Hltn "sport = :$port" | grep -q .; then
            fail "Port $port ist schon belegt (läuft ein anderer Webserver?). CaYu CMS braucht 80 und 443."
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

# Time zone of the website: where its day changes (events of today, the nightly run) — the server's by default
serverZone="$(timedatectl show -p Timezone --value 2>/dev/null || true)"
[ -n "$serverZone" ] && [ "$serverZone" != "UTC" ] || serverZone="Europe/Berlin"
say ""
# only the start value: it goes into the country of the new website, after that the admin changes it (Settings → Country)
ask CAYU_TIME_ZONE "Zeitzone der Website (z. B. Europe/Berlin, Europe/Vienna, America/New_York)" "$serverZone"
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

# 4) Admin access
say ""
say "Die Verwaltung (/admin) ist mit Passkeys geschützt. Zusätzlich lässt sie sich auf private Netze"
say "(dieser Server, LAN, VPN) beschränken — dann ist sie aus dem Internet gar nicht erreichbar."
say "Auf einem gemieteten Server (VPS) braucht man sie meist von außen."
ask CAYU_ADMIN_OUTSIDE "Verwaltung aus dem Internet erreichbar? (j/n)" "j"
case "$CAYU_ADMIN_OUTSIDE" in
    j|J|ja|Ja|y|Y|yes) adminFrom="0.0.0.0/0 ::/0" ;;
    n|N|nein|Nein|no)  adminFrom="private_ranges" ;;
    *) fail "Bitte j oder n." ;;
esac

# 5) docker/.env with fresh secrets — only readable by its owner
umask 077
trap 'rm -f docker/.env.new' EXIT
{
    say "# Written by scripts/install.sh — keep it secret, it contains passwords"
    envLine CAYU_SITE "$domain"
    envLine CAYU_BASE_URL "https://$domain"
    envLine CAYU_RP_ID "$domain"
    envLine CAYU_ORIGINS "https://$domain"
    envLine CAYU_TIME_ZONE "$CAYU_TIME_ZONE"
    envLine CAYU_HTTP_PORT "80"
    envLine CAYU_HTTPS_PORT "443"
    envLine CAYU_DB_PASSWORD "$(secret 40)"
    envLine CAYU_SESSION_KEY "$(secret 64)"
    envLine CAYU_SMTP_HOST "$CAYU_SMTP_HOST"
    envLine CAYU_SMTP_PORT "$CAYU_SMTP_PORT"
    envLine CAYU_SMTP_USER "$CAYU_SMTP_USER"
    envLine CAYU_SMTP_PASSWORD "$CAYU_SMTP_PASSWORD"
    envLine CAYU_MAIL_FROM "$CAYU_MAIL_FROM"
    envLine CAYU_ADMIN_FROM "$adminFrom"
} > docker/.env.new
mv docker/.env.new docker/.env

# 6) Build and start (the first build takes a few minutes)
say ""
say "Baue und starte CaYu CMS — beim ersten Mal dauert das einige Minuten …"
scripts/docker.sh up

# 7) Nightly backup at 3:30 (database + media, the newest 14 are kept) — in the crontab of this user
backupNote="Automatische Sicherung: jede Nacht nach backups/ (die letzten 14)."
mkdir -p backups
chmod 700 backups
if command -v crontab > /dev/null; then
    { crontab -l 2> /dev/null | grep -v 'scripts/docker.sh backup' || true
      echo "30 3 * * * cd '$PWD' && scripts/docker.sh backup 14 >> backups/backup.log 2>&1"
    } | crontab -
else
    backupNote="Keine automatische Sicherung (crontab fehlt) — von Hand: scripts/docker.sh backup"
fi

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
fi
