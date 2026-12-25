#!/usr/bin/env bash
# The user guide as a PDF, German or English, with pictures of the version here: starts a throwaway installation of the last commit, walks through it
# in a browser (e2e/handbook/shots.mjs), builds the PDF and removes the installation again. Your own Docker and its content stay as they are.
#   scripts/handbook.sh                                             the general guide in German
#   scripts/handbook.sh --en                                        in English (the templates, so also the pictured café, are in German)
#   scripts/handbook.sh [--en] https://verein-muster.de "Maria Muster"   for one website: its address and whom to ask
# Text: e2e/handbook/handbook.de.html and handbook.en.html — new texts in the admin or a changed step: adapt both. Result:
# build/handbook/CaYu-Benutzerbuch.pdf or CaYu-User-Guide.pdf (a build result, not in git). Needs Docker and the browser of the E2E tests (cd e2e && npm install && npx playwright install chromium).
set -euo pipefail
cd "$(dirname "$0")/.."

HANDBOOK_LANGUAGE=de
DEFAULT_ADDRESS=https://ihre-website.de
DEFAULT_CONTACT="die Betreuung Ihres Servers"
PDF_NAME=CaYu-Benutzerbuch.pdf
if [ "${1:-}" = "--en" ]; then
    HANDBOOK_LANGUAGE=en
    DEFAULT_ADDRESS=https://your-website.example
    DEFAULT_CONTACT="the person who looks after your server"
    PDF_NAME=CaYu-User-Guide.pdf
    shift
fi
ADDRESS=${1:-$DEFAULT_ADDRESS}
CONTACT=${2:-$DEFAULT_CONTACT}
# its own name and ports, away from the local installation (8480) and those behind the shared entrance (from 8481)
INSTANCE=cayu-handbook
HTTP_PORT=8490
HTTPS_PORT=8493
PDF="$PWD/build/handbook/$PDF_NAME"
# the pictures and the filled-in text, one folder per language
OUT="$PWD/build/handbook/$HANDBOOK_LANGUAGE"

if docker volume inspect "${INSTANCE}_db" > /dev/null 2>&1; then
    echo "Es gibt noch eine Installation „${INSTANCE}“ (abgebrochener Lauf?) — erst löschen: docker compose -p $INSTANCE down -v" >&2
    exit 1
fi
[ -z "$(git status --porcelain)" ] || echo "Achtung: Die Bilder zeigen den letzten Commit, nicht die Änderungen, die hier noch offen sind."

work=$(mktemp -d)
cleanup() {
    if [ -f "$work/cayu/docker/.env" ]; then
        "$work/cayu/scripts/docker.sh" reset --yes > /dev/null 2>&1 || echo "Aufräumen hat nicht geklappt: docker compose -p $INSTANCE down -v" >&2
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
# the latest version, v0.2.0 → 0.2.0: a commit number would mean nothing to the readers
HANDBOOK_VERSION=$(git describe --tags --abbrev=0 --match 'v*.*.*' | sed 's/^v//')
export HANDBOOK_LANGUAGE HANDBOOK_CODE HANDBOOK_VERSION HANDBOOK_URL="http://localhost:$HTTP_PORT" HANDBOOK_OUT="$OUT" HANDBOOK_PDF="$PDF"
export HANDBOOK_ADDRESS="${ADDRESS%/}" HANDBOOK_CONTACT="$CONTACT"
echo "Fotografiere …"
node e2e/handbook/shots.mjs
node e2e/handbook/pdf.mjs
echo "Fertig: $PDF"
