#!/usr/bin/env bash
# Local Docker environment: PostgreSQL + core + Caddy → http://localhost:8480
#   scripts/docker.sh up      build core and start (default)
#   scripts/docker.sh demo    fill with demo content (start first)
#   scripts/docker.sh logs    follow core's log
#   scripts/docker.sh down    stop (data stays)
#   scripts/docker.sh reset   stop and delete all data
set -euo pipefail
cd "$(dirname "$0")/.."
COMPOSE=(docker compose -f docker/docker-compose.yml)

case "${1:-up}" in
    up)
        ./gradlew :services:core:build -x test -q
        "${COMPOSE[@]}" up -d --build
        echo "CaYu CMS läuft: http://localhost:${CAYU_HTTP_PORT:-8480}"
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
        echo "usage: scripts/docker.sh [up|demo|logs|down|reset]" >&2
        exit 1
        ;;
esac
