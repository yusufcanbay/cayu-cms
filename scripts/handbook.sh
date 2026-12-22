#!/usr/bin/env bash
# The user guide (German) as a PDF, with pictures of the version here: starts a throwaway installation of the last commit, walks through it
# in a browser (e2e/handbook/shots.mjs), builds the PDF and removes the installation again. Your own Docker and its content stay as they are.
#   scripts/handbook.sh                                             the general guide
#   scripts/handbook.sh https://verein-muster.de "Maria Muster"     for one website: its address and whom to ask
# Text: e2e/handbook/handbook.html — new texts in the admin or a changed step: adapt it there. Result: build/handbook/CaYu-Benutzerbuch.pdf
# (a build result, not in git). Needs Docker and the browser of the E2E tests (cd e2e && npm install && npx playwright install chromium).
set -euo pipefail
cd "$(dirname "$0")/.."

ADDRESS=${1:-https://ihre-website.de}
CONTACT=${2:-die Betreuung Ihres Servers}
# its own name and ports, away from the local installation (8480) and those behind the shared entrance (from 8481)
INSTANCE=cayu-handbook
HTTP_PORT=8490
HTTPS_PORT=8493
OUT="$PWD/build/handbook"
PDF="$OUT/CaYu-Benutzerbuch.pdf"

if docker volume inspect "${INSTANCE}_db" > /dev/null 2>&1; then
    echo "Es gibt noch eine Installation „$INSTANCE“ (abgebrochener Lauf?) — erst löschen: docker compose -p $INSTANCE down -v" >&2
    exit 1
fi
[ -z "$(git status --porcelain)" ] || echo "Achtung: Die Bilder zeigen den letzten Commit, nicht die Änderungen, die hier noch offen sind."

work=$(mktemp -d)
cleanup() {
    if [ -f "$work/cayu/docker/.env" ]; then
        "$work/cayu/scripts/docker.sh" reset > /dev/null 2>&1 || echo "Aufräumen hat nicht geklappt: docker compose -p $INSTANCE down -v" >&2
    fi
    rm -rf "$work"
}
trap cleanup EXIT

git clone --quiet . "$work/cayu"
(
    umask 077
    printf '%s\n' "CAYU_MAIL_MOCK=true" "CAYU_INSTANCE='$INSTANCE'" "CAYU_HTTP_PORT='$HTTP_PORT'" "CAYU_HTTPS_PORT='$HTTPS_PORT'" \
        "CAYU_BASE_URL='http://localhost:$HTTP_PORT'" "CAYU_ORIGINS='http://localhost:$HTTP_PORT'" > "$work/cayu/docker/.env"
)
echo "Starte eine Wegwerf-Installation …"
"$work/cayu/scripts/docker.sh" up > "$work/up.log" 2>&1 || { tail -20 "$work/up.log" >&2; exit 1; }

mkdir -p "$OUT"
HANDBOOK_CODE=$("$work/cayu/scripts/docker.sh" setup-code)
# v0.2.0 → 0.2.0; between two versions with the commit: 0.2.0-3-gabc1234
HANDBOOK_VERSION=$(git describe --tags --match 'v*.*.*' | sed 's/^v//')
export HANDBOOK_CODE HANDBOOK_VERSION HANDBOOK_URL="http://localhost:$HTTP_PORT" HANDBOOK_OUT="$OUT" HANDBOOK_PDF="$PDF"
export HANDBOOK_ADDRESS="${ADDRESS%/}" HANDBOOK_CONTACT="$CONTACT"
echo "Fotografiere …"
node e2e/handbook/shots.mjs
node e2e/handbook/pdf.mjs
echo "Fertig: $PDF"
