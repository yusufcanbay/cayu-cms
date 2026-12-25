#!/bin/bash
# Tries the safe update (scripts/docker.sh update) for real, against the running Docker with its content:
#   1. a good update: core ready afterwards, every page and medium still there, the admin free again
#   2. a broken update (a database step that fails, put in only for this test and removed again): the way back must bring the version
#      before and all content back, the website online all the time — and while the update runs, the admin takes no changes
# Needs Docker running (scripts/docker.sh up) with content (scripts/docker.sh demo). Replaces nothing: the content ends as it began.
set -euo pipefail
cd "$(dirname "$0")/.."

COMPOSE=(docker compose -f docker/docker-compose.yml)
URL="${CAYU_URL:-http://localhost:8480}"
# the admin token scripts/docker.sh wrote (docker/secrets/core.properties; before: docker/.env)
TOKEN=$(sed -n 's/^CAYU_ADMIN_TOKEN=//p' docker/secrets/core.properties 2>/dev/null || true)
[ -n "$TOKEN" ] || TOKEN=$(grep '^CAYU_ADMIN_TOKEN=' docker/.env | cut -d= -f2- | tr -d "'")
AUTH="Authorization: Bearer $TOKEN"
MIGRATIONS=services/core/src/main/resources/db/migration
# the step after the newest one (V10__… → V11): an existing version number would stop Flyway before the step even runs
NEXT=$(( $(ls "$MIGRATIONS" | sed -n 's/^V\([0-9]*\)__.*/\1/p' | sort -n | tail -1) + 1 ))
BROKEN="$MIGRATIONS/V${NEXT}__update_test_broken.sql"
failures=0

# the broken step never stays behind, whatever happens
trap 'rm -f "$BROKEN"' EXIT

check() {
    if [ "$2" = "$3" ]; then
        echo "  ✓ $1"
    else
        echo "  ✗ $1: erwartet $3, war $2" >&2
        failures=$((failures + 1))
    fi
}

# how many pages and media there are — the same before and after, else content got lost
content() {
    local pages media
    # JSON read with node (installed for the admin and the E2E tests anyway)
    pages=$(curl -sf -H "$AUTH" "$URL/api/admin/pages" | node -e "console.log(JSON.parse(require('fs').readFileSync(0, 'utf8')).length)")
    media=$(curl -sf -H "$AUTH" "$URL/api/admin/media" | node -e "console.log(JSON.parse(require('fs').readFileSync(0, 'utf8')).length)")
    echo "$pages pages, $media media"
}

health() {
    docker inspect -f '{{.State.Health.Status}}' "$("${COMPOSE[@]}" ps -q core)"
}

locked() {
    "${COMPOSE[@]}" exec -T core sh -c 'test -f /srv/site/update-running && echo yes || echo no'
}

before=$(content)
echo "Vorher: $before"

echo "1. Gutes Update …"
if scripts/docker.sh update --no-pull > /tmp/cayu-update-good.log 2>&1; then good=0; else good=$?; fi
check "Update meldet Erfolg" "$good" 0
check "core bereit" "$(health)" healthy
check "alle Inhalte da" "$(content)" "$before"
check "Verwaltung wieder frei" "$(locked)" no

echo "2. Kaputtes Update (ein Datenbank-Schritt, der scheitert) …"
echo "THIS IS NOT SQL;" > "$BROKEN"
scripts/docker.sh update --no-pull > /tmp/cayu-update-broken.log 2>&1 &
update=$!
# while it builds: the admin may look, but not change anything
for _ in $(seq 1 60); do
    [ "$(locked)" = yes ] && break
    sleep 1
done
check "Verwaltung gesperrt während des Updates" "$(locked)" yes
country=$(curl -s -H "$AUTH" "$URL/api/admin/settings/country")
check "Ändern abgelehnt (503 update.running)" \
    "$(curl -s -o /dev/null -w '%{http_code}' -X PUT -H "$AUTH" -H 'Content-Type: application/json' -d "$country" "$URL/api/admin/settings/country")" 503
check "Ansehen geht weiter" "$(curl -s -o /dev/null -w '%{http_code}' -H "$AUTH" "$URL/api/admin/pages")" 200
# robots.txt: in every published version, also without a published page (the start page may be a draft) — so 200 = Caddy serves the website
check "Website online während des Updates" "$(curl -s -o /dev/null -w '%{http_code}' "$URL/robots.txt")" 200
if wait "$update"; then broken=0; else broken=$?; fi
rm -f "$BROKEN"
# 3: the new version did not work (DID_NOT_WORK in docker.sh)
check "Update meldet den Rückweg" "$broken" 3
check "core bereit (vorige Version)" "$(health)" healthy
check "alle Inhalte da" "$(content)" "$before"
check "Verwaltung wieder frei" "$(locked)" no
check "Website online" "$(curl -s -o /dev/null -w '%{http_code}' "$URL/robots.txt")" 200
check "kein halber Datenbank-Schritt" \
    "$("${COMPOSE[@]}" exec -T db psql -U cayu -d cayu -tAc "select count(*) from flyway_schema_history where version = '$NEXT'")" 0

if [ "$failures" -gt 0 ]; then
    echo "$failures Prüfungen fehlgeschlagen — Protokolle: /tmp/cayu-update-good.log, /tmp/cayu-update-broken.log" >&2
    exit 1
fi
echo "Update und Rückweg funktionieren."
