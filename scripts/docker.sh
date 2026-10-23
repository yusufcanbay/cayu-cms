#!/usr/bin/env bash
# Local Docker environment: PostgreSQL + core + Caddy → http://localhost:8480 (admin: /admin/)
#   scripts/docker.sh up      build core and start (default)
#   scripts/docker.sh demo    fill with demo content (start first)
#   scripts/docker.sh logs    follow core's log
#   scripts/docker.sh down    stop (data stays)
#   scripts/docker.sh reset   stop and delete all data
#   scripts/docker.sh fresh   reset + up + demo (needed after a change of V1__init.sql until the first release)
set -euo pipefail
cd "$(dirname "$0")/.."
COMPOSE=(docker compose -f docker/docker-compose.yml)

case "${1:-up}" in
    up)
        # admin-gui → core's static resources, then core
        (cd services/admin-gui && { [ -d node_modules ] || npm ci --no-audit --no-fund; } && npm run build --silent)
        ./gradlew :services:core:build -x test -q
        "${COMPOSE[@]}" up -d --build
        # Caddy keeps its config until restarted (admin API is off) — pick up Caddyfile changes
        "${COMPOSE[@]}" restart caddy >/dev/null
        sleep 5
        if "${COMPOSE[@]}" logs --tail 50 core 2>&1 | grep -q FlywayValidateException; then
            echo "V1__init.sql hat sich geändert — die Datenbank passt nicht mehr: scripts/docker.sh fresh" >&2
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
    down)
        "${COMPOSE[@]}" down
        ;;
    reset)
        "${COMPOSE[@]}" down -v
        ;;
    *)
        echo "usage: scripts/docker.sh [up|demo|logs|down|reset|fresh]" >&2
        exit 1
        ;;
esac
