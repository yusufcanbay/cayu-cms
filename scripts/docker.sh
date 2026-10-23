#!/usr/bin/env bash
# Local Docker environment: PostgreSQL + core + Caddy → http://localhost:8480 (admin: /admin/)
#   scripts/docker.sh up      build core and start (default)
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

# Local secrets in docker/.env (not in git): session key and the admin token for scripts and E2E tests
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
        # admin-gui → core's static resources, then core
        (cd services/admin-gui && { [ -d node_modules ] || npm ci --no-audit --no-fund; } && npm run build --silent)
        ./gradlew :services:core:build -x test -q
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
        echo "CaYu CMS läuft: http://localhost:${CAYU_HTTP_PORT:-8480}"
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
        echo "usage: scripts/docker.sh [up|demo|logs|setup-code|recovery|down|reset|fresh]" >&2
        exit 1
        ;;
esac
