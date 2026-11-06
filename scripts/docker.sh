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
#   scripts/docker.sh backup [N]   back up database + media to backups/ (keep only the newest N, if given)
#   scripts/docker.sh restore FILE  replace everything with a backup (asks first)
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
        before=$("${COMPOSE[@]}" ps -q core 2>/dev/null || true)
        "${COMPOSE[@]}" up -d --build
        # Caddy keeps its config until restarted (admin API is off) — pick up Caddyfile changes
        "${COMPOSE[@]}" restart caddy >/dev/null
        # old versions of the core image (left without a name by the build) take gigabytes after a while
        docker image prune -f --filter "label=org.opencontainers.image.title=cayu-core" >/dev/null
        # wait until core is ready (Docker's health check: database, folders) or has failed — a container that restarts over and over looks "up" too
        started=""
        # nothing changed for core (same container, still running): it needs no new start
        after=$("${COMPOSE[@]}" ps -q core 2>/dev/null || true)
        if [ -n "$before" ] && [ "$before" = "$after" ] && [ "$(docker inspect -f '{{.State.Running}}' "$after" 2>/dev/null)" = true ]; then
            started=yes
        fi
        health=""
        for _ in $(seq 1 45); do
            [ -n "$started" ] && break
            log=$("${COMPOSE[@]}" logs --since 2m core 2>&1 || true)
            health=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{end}}' "$after" 2>/dev/null || true)
            if [ "$health" = healthy ]; then
                started=yes
                break
            fi
            if echo "$log" | grep -q "Failed to start"; then
                break
            fi
            sleep 2
            after=$("${COMPOSE[@]}" ps -q core 2>/dev/null || true)
        done
        if [ -z "$started" ]; then
            # known causes in the log first: a core that fails restarts over and over and looks "starting" all the time
            if echo "$log" | grep -q FlywayValidateException; then
                echo "V1__init.sql hat sich geändert — die Datenbank passt nicht mehr: scripts/docker.sh fresh" >&2
            elif echo "$log" | grep -q "No space left on device"; then
                echo "core startet nicht: Der Speicher von Docker ist voll (docker system df zeigt, was Platz belegt)." >&2
            elif echo "$log" | grep -q "started in" && { [ "$health" = unhealthy ] || [ "$health" = starting ]; }; then
                # it runs, but a check fails: which one, as the health check answered
                echo "core läuft, ist aber nicht bereit (Datenbank oder Ordner) — Einstellungen → Zustand des Servers, oder:" >&2
                docker inspect -f '{{range .State.Health.Log}}{{.Output}}{{end}}' "$after" 2>/dev/null | tail -c 600 >&2
                echo >&2
            else
                echo "core startet nicht:" >&2
                echo "$log" | grep -E "ERROR|Caused by|SRCFG" | sort -u | head -5 >&2
            fi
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
    debug)
        # more detail in "scripts/docker.sh logs" for finding errors (DEBUG), or back to normal (INFO)
        case "${2:-}" in
            on)  level=DEBUG ;;
            off) level=INFO ;;
            *)   echo "usage: scripts/docker.sh debug on|off" >&2; exit 1 ;;
        esac
        grep -v '^CAYU_LOG_LEVEL=' docker/.env > docker/.env.new || true
        echo "CAYU_LOG_LEVEL=$level" >> docker/.env.new
        chmod 600 docker/.env.new
        mv docker/.env.new docker/.env
        # recreates core with the new setting
        "${COMPOSE[@]}" up -d core
        echo "Log-Stufe: $level — ansehen mit: scripts/docker.sh logs"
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
    backup)
        # Database (pg_dump, incl. accounts and passkeys) and media — not docker/.env: it holds the secrets, a new
        # server gets its own from install.sh. The website itself is generated again from the database.
        keep="${2:-}"
        mkdir -p backups
        chmod 700 backups
        tmp=$(mktemp -d)
        trap 'rm -rf "$tmp"' EXIT
        "${COMPOSE[@]}" exec -T db pg_dump -U cayu -Fc cayu > "$tmp/db.dump"
        "${COMPOSE[@]}" exec -T core tar -C /srv/media -cf - . > "$tmp/media.tar"
        git rev-parse --short HEAD > "$tmp/version" 2> /dev/null || echo unknown > "$tmp/version"
        file="backups/cayu-$(date +%Y%m%d-%H%M%S).tar.gz"
        tar -C "$tmp" -czf "$file" db.dump media.tar version
        chmod 600 "$file"
        if [ -n "$keep" ]; then
            ls -1t backups/cayu-*.tar.gz | tail -n +"$((keep + 1))" | xargs rm -f
        fi
        echo "Sicherung: $file ($(du -h "$file" | cut -f1))"
        ;;
    restore)
        file="${2:-}"
        if [ ! -f "$file" ]; then
            echo "usage: scripts/docker.sh restore backups/cayu-….tar.gz" >&2
            exit 1
        fi
        if [ "${3:-}" != "--yes" ]; then
            read -rp "Alle jetzigen Inhalte, Medien und Zugänge werden durch die Sicherung ersetzt. Weiter? (ja/nein) " answer
            [ "$answer" = "ja" ] || { echo "Abgebrochen."; exit 1; }
        fi
        tmp=$(mktemp -d)
        trap 'rm -rf "$tmp"' EXIT
        tar -C "$tmp" -xzf "$file" db.dump media.tar
        "${COMPOSE[@]}" up -d db
        "${COMPOSE[@]}" stop core
        "${COMPOSE[@]}" exec -T db sh -c 'dropdb -U cayu --if-exists cayu && createdb -U cayu cayu'
        "${COMPOSE[@]}" exec -T db pg_restore -U cayu -d cayu --no-owner < "$tmp/db.dump"
        # media replaced; the published website is removed, core generates it from the restored database on start
        "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint sh core -c \
            'find /srv/media -mindepth 1 -delete && tar -C /srv/media -xf - && rm -f /srv/site/current' < "$tmp/media.tar"
        "${COMPOSE[@]}" start core
        echo "Wiederhergestellt aus $file."
        ;;
    down)
        "${COMPOSE[@]}" down
        ;;
    reset)
        "${COMPOSE[@]}" down -v
        ;;
    *)
        echo "usage: scripts/docker.sh [up|update|demo|logs|setup-code|recovery|admin-access|backup|restore|down|reset|fresh]" >&2
        exit 1
        ;;
esac
