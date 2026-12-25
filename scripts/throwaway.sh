# shellcheck shell=bash
# A throwaway installation of CaYu for tests: its own name, ports, database and folder, gone afterwards — your own Docker and its content stay as they
# are. Only for sourcing (scripts/e2e-fresh.sh, scripts/update-from-release-test.sh), from the root of the project, after setting:
#   INSTANCE, HTTP_PORT, HTTPS_PORT   away from the local installation (8480), those behind the shared entrance (from 8481), the user guide (8490)

URL="http://localhost:$HTTP_PORT"
# the port the test login sends people back to as it is in git (docker/oidc-test/realm.json)
REALM_PORT=8480
# there once the test login is ready; asked every second, at most so many times
KEYCLOAK_REALM=http://keycloak.localhost:8180/realms/cayu-e2e
KEYCLOAK_TRIES=90
# how much of a log is shown when a step fails
LOG_LINES=20

work=$(mktemp -d)
CAYU="$work/cayu"

throwaway_remove() {
    if [ -f "$CAYU/docker/.env" ]; then
        # only where it was switched on: else this would start core once more
        if grep -q "^CAYU_OIDC_TEST='yes'" "$CAYU/docker/.env"; then
            "$CAYU/scripts/docker.sh" oidc-test off > /dev/null 2>&1 || true
        fi
        "$CAYU/scripts/docker.sh" reset --yes > /dev/null 2>&1 || echo "Aufräumen hat nicht geklappt: docker compose -p $INSTANCE down -v" >&2
    fi
    rm -rf "$CAYU"
}

throwaway_exit() {
    throwaway_remove
    rm -rf "$work"
}
trap throwaway_exit EXIT

# $1 = where the code comes from (a folder or a bare repository)
throwaway_clone() {
    if docker volume inspect "${INSTANCE}_db" > /dev/null 2>&1; then
        echo "Es gibt noch eine Installation „${INSTANCE}“ (abgebrochener Lauf?) — erst löschen: docker compose -p $INSTANCE down -v" >&2
        exit 1
    fi
    git clone --quiet "$1" "$CAYU"
    (
        umask 077
        printf '%s\n' "CAYU_MAIL_MOCK=true" "CAYU_INSTANCE='$INSTANCE'" "CAYU_HTTP_PORT='$HTTP_PORT'" "CAYU_HTTPS_PORT='$HTTPS_PORT'" \
            "CAYU_BASE_URL='$URL'" "CAYU_ORIGINS='$URL'" > "$CAYU/docker/.env"
    )
}

# scripts/docker.sh of the throwaway installation; what it says only when it fails
throwaway_docker() {
    "$CAYU/scripts/docker.sh" "$@" > "$work/docker.log" 2>&1 || { tail -"$LOG_LINES" "$work/docker.log" >&2; return 1; }
}

throwaway_token() {
    sed -n 's/^CAYU_ADMIN_TOKEN=//p' "$CAYU/docker/secrets/core.properties"
}

# The browser tests against it; what follows goes to "playwright test". With the test login (Keycloak, OIDC) on port 8180 — switch your own off
# before (scripts/docker.sh oidc-test off).
throwaway_browser_tests() {
    local realm="$CAYU/docker/oidc-test/realm.json"
    # the test login must send people back to this installation
    sed "s/localhost:$REALM_PORT/localhost:$HTTP_PORT/" "$realm" > "$work/realm.json"
    cp "$work/realm.json" "$realm"
    E2E_SETUP_CODE=$("$CAYU/scripts/docker.sh" setup-code)
    E2E_ADMIN_TOKEN=$(throwaway_token)
    export E2E_SETUP_CODE E2E_ADMIN_TOKEN E2E_URL="$URL" E2E_CORE_CONTAINER="$INSTANCE-core-1"
    (cd e2e && node support/first-admin.mjs)
    throwaway_docker oidc-test on
    # docker.sh only waits for core; Keycloak needs a few seconds more
    curl -s -o /dev/null --retry "$KEYCLOAK_TRIES" --retry-delay 1 --retry-all-errors --fail "$KEYCLOAK_REALM" \
        || { echo "Der Test-Login (Keycloak) startet nicht." >&2; return 1; }
    (cd e2e && npx playwright test "$@")
}
