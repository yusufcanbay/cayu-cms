#!/usr/bin/env bash
# The E2E tests (Playwright) in a fresh installation of the last commit that is gone afterwards — your own Docker and its content stay as they are.
# Every night by .github/workflows/nightly.yml. Needs once: cd e2e && npm install && npx playwright install chromium firefox
#   scripts/e2e-fresh.sh                     all tests
#   scripts/e2e-fresh.sh forms.spec.js       what follows goes to "playwright test"
#   E2E_HTTP_PORT=8480 scripts/e2e-fresh.sh  also the tests of the login (OIDC): the test login only knows this port, so it must be free
set -euo pipefail
cd "$(dirname "$0")/.."

# its own name and ports, away from the local installation (8480), those behind the shared entrance (from 8481) and the user guide (8490)
INSTANCE=cayu-e2e
HTTP_PORT=${E2E_HTTP_PORT:-8491}
HTTPS_PORT=8494
# the port the test login sends people back to (docker/oidc-test/realm.json)
OIDC_PORT=8480
URL="http://localhost:$HTTP_PORT"

if docker volume inspect "${INSTANCE}_db" > /dev/null 2>&1; then
    echo "Es gibt noch eine Installation „$INSTANCE“ (abgebrochener Lauf?) — erst löschen: docker compose -p $INSTANCE down -v" >&2
    exit 1
fi
[ -z "$(git status --porcelain)" ] || echo "Achtung: Getestet wird CaYu im letzten Commit, nicht mit den Änderungen, die hier noch offen sind."

work=$(mktemp -d)
cleanup() {
    if [ -f "$work/cayu/docker/.env" ]; then
        "$work/cayu/scripts/docker.sh" oidc-test off > /dev/null 2>&1 || true
        "$work/cayu/scripts/docker.sh" reset > /dev/null 2>&1 || echo "Aufräumen hat nicht geklappt: docker compose -p $INSTANCE down -v" >&2
    fi
    rm -rf "$work"
}
trap cleanup EXIT

git clone --quiet . "$work/cayu"
(
    umask 077
    printf '%s\n' "CAYU_MAIL_MOCK=true" "CAYU_INSTANCE='$INSTANCE'" "CAYU_HTTP_PORT='$HTTP_PORT'" "CAYU_HTTPS_PORT='$HTTPS_PORT'" \
        "CAYU_BASE_URL='$URL'" "CAYU_ORIGINS='$URL'" > "$work/cayu/docker/.env"
)
echo "Starte eine Wegwerf-Installation …"
"$work/cayu/scripts/docker.sh" up > "$work/up.log" 2>&1 || { tail -20 "$work/up.log" >&2; exit 1; }

E2E_SETUP_CODE=$("$work/cayu/scripts/docker.sh" setup-code)
export E2E_SETUP_CODE E2E_URL="$URL" E2E_CORE_CONTAINER="$INSTANCE-core-1"
E2E_ADMIN_TOKEN=$(sed -n 's/^CAYU_ADMIN_TOKEN=//p' "$work/cayu/docker/secrets/core.properties")
export E2E_ADMIN_TOKEN
(cd e2e && node support/first-admin.mjs)
if [ "$HTTP_PORT" = "$OIDC_PORT" ]; then
    "$work/cayu/scripts/docker.sh" oidc-test on > /dev/null
fi
(cd e2e && npx playwright test "$@")
