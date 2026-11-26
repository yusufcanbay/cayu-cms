#!/bin/bash
# Checks that requests the browser gives up on leave no errors in the log of core (see common/Uninterrupted):
# many requests of the editor preview, each dropped after 10-39 ms, as when the preview reloads after a change.
#   scripts/check-aborts.sh                 images of the preview: 10 rounds of 150 requests at once
#   scripts/check-aborts.sh 20 300          more load
#   scripts/check-aborts.sh 10 150 page     the preview of a page itself (many lists from the database)
#   scripts/check-aborts.sh 10 150 css      the stylesheet of the chosen design in the preview
# Needs Docker running (scripts/docker.sh up) with at least one image (scripts/docker.sh demo).
set -euo pipefail
cd "$(dirname "$0")/.."

ROUNDS="${1:-10}"
AT_ONCE="${2:-150}"
WHAT="${3:-image}"
COMPOSE=(docker compose -f docker/docker-compose.yml -p cayu)
URL="${CAYU_URL:-http://localhost:8480}"

# the admin token scripts/docker.sh wrote (docker/secrets/core.properties; before: docker/.env)
TOKEN=$(sed -n 's/^CAYU_ADMIN_TOKEN=//p' docker/secrets/core.properties 2>/dev/null || true)
[ -n "$TOKEN" ] || TOKEN=$(grep '^CAYU_ADMIN_TOKEN=' docker/.env | cut -d= -f2- | tr -d "'")
AUTH="Authorization: Bearer $TOKEN"
MEDIUM=$(curl -sf -H "$AUTH" "$URL/api/admin/media" \
    | node -e "const m = JSON.parse(require('fs').readFileSync(0, 'utf8')).find(m => m.mimeType.startsWith('image/')); console.log(m ? m.id : '')")
if [ -z "$MEDIUM" ]; then
    echo "Kein Bild in der Mediathek — erst scripts/docker.sh demo" >&2
    exit 1
fi
case "$WHAT" in
    image) TARGET="$URL/api/admin/preview/media/$MEDIUM/x.jpg" ;;
    page)
        PAGE=$(curl -sf -H "$AUTH" "$URL/api/admin/pages" | node -e "const d = JSON.parse(require('fs').readFileSync(0, 'utf8')); console.log((Array.isArray(d) ? d : d.items ?? [])[0].id)")
        TARGET="$URL/api/admin/pages/$PAGE/preview?view=de" ;;
    css) TARGET="$URL/api/admin/preview/assets/design.css" ;;
    *) echo "usage: scripts/check-aborts.sh [rounds] [at once] [image|page|css]" >&2; exit 1 ;;
esac

errors() {
    "${COMPOSE[@]}" logs core 2>/dev/null | grep -cE " ERROR |HR000089|HR000090" || true
}

before=$(errors)
echo "$ROUNDS × $AT_ONCE abgebrochene Anfragen ($WHAT) …"
for _ in $(seq 1 "$ROUNDS"); do
    for _ in $(seq 1 "$AT_ONCE"); do
        # 0.010 to 0.039 seconds: long enough to reach core, too short for the answer
        curl -s -o /dev/null -H "$AUTH" --max-time "0.0$((RANDOM % 3 + 1))$((RANDOM % 10))" "$TARGET" &
    done
    wait
done
# the log of the last requests may come a moment later
sleep 1
found=$(( $(errors) - before ))
if [ "$found" -gt 0 ]; then
    echo "$found neue Fehler im Log von core — ansehen mit: scripts/docker.sh logs" >&2
    exit 1
fi
echo "Keine neuen Fehler im Log von core."
