#!/usr/bin/env bash
# Docker environment: PostgreSQL + core + Caddy → locally http://localhost:8480 (admin: /admin/)
# On a server first scripts/install.sh — afterwards the same commands work there.
#   scripts/docker.sh up      build core (inside Docker) and start (default)
#   scripts/docker.sh update  fetch the latest version (git pull) and restart
#   scripts/docker.sh admin-access on|off   admin reachable from everywhere / only from private networks
#   scripts/docker.sh demo    fill with demo content (start first)
#   scripts/docker.sh logs    follow core's log
#   scripts/docker.sh setup-code   show the one-time code for creating the first admin
#   scripts/docker.sh recovery "Name"   emergency link for an admin (lost passkey) — only on the server
#   scripts/docker.sh down    stop (data stays)
#   scripts/docker.sh reset   stop and delete all data
#   scripts/docker.sh fresh   reset + up + demo (needed after a change of V1__init.sql until the first release)
set -euo pipefail
cd "$(dirname "$0")/.."
COMPOSE=(docker compose -f docker/docker-compose.yml)

# Local secrets in docker/.env (not in git): session key and the admin token for scripts and E2E tests.
# On a server scripts/install.sh writes it instead.
if [ ! -f docker/.env ]; then
    {
        echo "CAYU_SESSION_KEY=$(openssl rand -base64 48 | tr -d '\n')"
        echo "CAYU_ADMIN_TOKEN=$(openssl rand -hex 32)"
        echo "CAYU_MAIL_MOCK=true"
    } > docker/.env
    chmod 600 docker/.env
fi

case "${1:-up}" in
    up)
        # admin-gui and core are built inside Docker (docker/Dockerfile)
        "${COMPOSE[@]}" up -d --build
        # Caddy keeps its config until restarted (admin API is off) — pick up Caddyfile changes
        "${COMPOSE[@]}" restart caddy >/dev/null
        sleep 8
        if "${COMPOSE[@]}" logs --tail 50 core 2>&1 | grep -q FlywayValidateException; then
            echo "V1__init.sql hat sich geändert — die Datenbank passt nicht mehr: scripts/docker.sh fresh" >&2
            exit 1
        fi
        if "${COMPOSE[@]}" ps core --format '{{.Status}}' | grep -q Restarting; then
            echo "core startet nicht:" >&2
            "${COMPOSE[@]}" logs --tail 80 core 2>&1 | grep -E "ERROR|Caused by|SRCFG" | sort -u | head -5 >&2
            exit 1
        fi
        url=$(sed -n 's/^CAYU_BASE_URL=//p' docker/.env | tr -d "'")
        echo "CaYu CMS läuft: ${url:-http://localhost:8480}"
        ;;
    update)
        git pull --ff-only
        "$0" up
        ;;
    admin-access)
        case "${2:-}" in
            on)  from="0.0.0.0/0 ::/0" ;;
            off) from="private_ranges" ;;
            *)   echo "usage: scripts/docker.sh admin-access on|off" >&2; exit 1 ;;
        esac
        grep -v '^CAYU_ADMIN_FROM=' docker/.env > docker/.env.new || true
        echo "CAYU_ADMIN_FROM='$from'" >> docker/.env.new
        chmod 600 docker/.env.new
        mv docker/.env.new docker/.env
        # recreates Caddy with the new setting
        "${COMPOSE[@]}" up -d caddy
        if [ "$2" = on ]; then
            echo "Verwaltung von überall erreichbar (Anmeldung nur mit Passkey)."
        else
            echo "Verwaltung nur noch aus privaten Netzen erreichbar (dieser Rechner, LAN, VPN)."
        fi
        ;;
    fresh)
        "${COMPOSE[@]}" down -v
        "$0" up
        "$0" demo
        ;;
    demo)
        python3 scripts/demo.py "http://localhost:${CAYU_HTTP_PORT:-8480}"
        ;;
    logs)
        "${COMPOSE[@]}" logs -f core
        ;;
    recovery)
        if [ -z "${2:-}" ]; then
            echo "usage: scripts/docker.sh recovery \"Name der Admin-Person\"" >&2
            exit 1
        fi
        # one-off run of core inside its container: no web server, prints the link and exits
        "${COMPOSE[@]}" exec -T core sh -c 'exec java -Dquarkus.http.host-enabled=false -Dquarkus.log.level=WARN -jar quarkus-run.jar recovery "$1"' _ "$2"
        ;;
    setup-code)
        "${COMPOSE[@]}" logs --no-log-prefix core 2>&1 | grep -A1 "Einrichtungs-Code" | tail -1 | grep -oE '[A-Z0-9]{16}' || echo "kein Code — es gibt schon eine Admin-Person" >&2
        ;;
    down)
        "${COMPOSE[@]}" down
        ;;
    reset)
        "${COMPOSE[@]}" down -v
        ;;
    *)
        echo "usage: scripts/docker.sh [up|update|demo|logs|setup-code|recovery|admin-access|down|reset|fresh]" >&2
        exit 1
        ;;
esac
