#!/usr/bin/env bash
# Does a website running the last released version survive the update to the last commit here? In a throwaway installation, your own Docker stays as
# it is. Every night by .github/workflows/nightly.yml, and by hand before a version is released (scripts/release.sh).
#   scripts/update-from-release-test.sh                  from the newest version before this commit
#   scripts/update-from-release-test.sh v0.1.1           from an older one
#   scripts/update-from-release-test.sh --no-browser     without the browser tests at the end (with or without a version)
#   scripts/update-from-release-test.sh --only schule    only this template (schule or demo) — without it both, side by side
# For the content of the demo and of the template "schule": the old version starts and is filled → an update that fails must bring the old version
# and all content back (demo only) → the real update, begun by the old version's own script as on a server → everything still there, every page
# online → the browser tests (demo only). Not here: the signature of a version (scripts/release-signature-test.sh).
# Needs once: cd e2e && npm install && npx playwright install chromium firefox
set -euo pipefail
cd "$(dirname "$0")/.."

old=""
browser=yes
only=""
while [ $# -gt 0 ]; do
    case "$1" in
        --no-browser) browser="" ;;
        --only)       only="${2:-unknown}"; shift ;;
        v*)           old="$1" ;;
        *)            only=unknown ;;
    esac
    shift || true
done
case "$only" in
    # an installation of its own for each, so both can run at the same time
    ""|demo) INSTANCE=cayu-update;        HTTP_PORT=8492; HTTPS_PORT=8495 ;;
    schule)  INSTANCE=cayu-update-schule; HTTP_PORT=8493; HTTPS_PORT=8496 ;;
    *)       echo "usage: scripts/update-from-release-test.sh [v0.1.1] [--no-browser] [--only schule|demo]" >&2; exit 1 ;;
esac
. scripts/throwaway.sh

MIGRATIONS=services/core/src/main/resources/db/migration
BASICS='{"name": "Update-Test", "street": "Lindenstraße 12", "postalCode": "12345", "city": "Musterstadt", "phone": "+49 1234 56789",
         "email": "update-test@example.org"}'
origin="$work/origin.git"
inventory="$PWD/e2e/support/inventory.mjs"
new=$(git rev-parse HEAD)
failures=0

if [ -z "$old" ]; then
    # the newest version this commit builds on (✓ v0.1.0 ✗ v0.2.0-rc1) — not the commit itself: released just now, there is nothing to update
    old=$({ git tag -l 'v*' --merged HEAD --no-contains HEAD --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' || true; } | head -1)
fi
if [ -z "$old" ] || ! git rev-parse --quiet --verify "$old^{commit}" > /dev/null; then
    echo "Keine freigegebene Version ${old:-vor diesem Commit} gefunden (git fetch --tags?)." >&2
    exit 1
fi
[ -z "$(git status --porcelain)" ] || echo "Achtung: Getestet wird CaYu im letzten Commit, nicht mit den Änderungen, die hier noch offen sind."

check() {
    if [ "$2" = "$3" ]; then
        echo "  ✓ $1"
    else
        echo "  ✗ $1: erwartet $3, war $2" >&2
        failures=$((failures + 1))
    fi
}

health() {
    docker inspect -f '{{.State.Health.Status}}' "$INSTANCE-core-1"
}

running_commit() {
    docker inspect -f '{{index .Config.Labels "org.opencontainers.image.revision"}}' "$INSTANCE-core-1"
}

locked() {
    docker exec "$INSTANCE-core-1" sh -c 'test -f /srv/site/update-running && echo yes || echo no'
}

# what is there (content through the admin, pages of the website) into the file $1
take_stock() {
    CAYU_URL="$URL" CAYU_TOKEN="$(throwaway_token)" node "$inventory" save "$1"
}

# is all of the file $1 still there? What is missing is listed
nothing_lost() {
    if CAYU_URL="$URL" CAYU_TOKEN="$(throwaway_token)" node "$inventory" compare "$1"; then echo yes; else echo no; fi
}

post() {
    curl -sS --fail-with-body -o "$work/answer.json" -X POST -H "Authorization: Bearer $(throwaway_token)" -H 'Content-Type: application/json' -d "$2" \
        "$URL/api/admin/site-templates/$1" || { cat "$work/answer.json" >&2; return 1; }
}

# The first form gets a webhook, which no template has: its address and key must survive the update too. An address on the internet nothing is sent to
form_with_webhook() {
    local form
    form=$(curl -sf -H "Authorization: Bearer $(throwaway_token)" "$URL/api/admin/forms" | node -e "console.log(JSON.parse(require('fs').readFileSync(0, 'utf8'))[0].id)")
    curl -sS --fail-with-body -o "$work/answer.json" -X PUT -H "Authorization: Bearer $(throwaway_token)" -H 'Content-Type: application/json' \
        -d '{"webhookUrl": "https://93.184.215.14/update-test", "auth": {"kind": "token", "secret": "update-test"}}' "$URL/api/admin/forms/$form/delivery" \
        || { cat "$work/answer.json" >&2; return 1; }
}

# which commit the installation finds as the newest one when it updates
offer() {
    git -C "$origin" update-ref "refs/heads/main" "$1"
}

# the new version plus a database step that fails; prints its commit
broken_commit() {
    local next broken="$work/broken"
    git clone --quiet "$origin" "$broken"
    next=$(( $(ls "$broken/$MIGRATIONS" | sed -n 's/^V\([0-9]*\)__.*/\1/p' | sort -n | tail -1) + 1 ))
    echo "THIS IS NOT SQL;" > "$broken/$MIGRATIONS/V${next}__update_test_broken.sql"
    git -C "$broken" add "$MIGRATIONS"
    git -C "$broken" -c user.name=test -c user.email=test@example.org -c commit.gpgsign=false commit --quiet -m "broken database step"
    git -C "$broken" push --quiet origin HEAD:refs/heads/broken
    git -C "$broken" rev-parse HEAD
    rm -rf "$broken"
}

# $1 = the template the website is filled with
old_version_with() {
    echo "$old mit der Vorlage „$1“ …"
    throwaway_clone "$origin"
    git -C "$CAYU" reset --hard --quiet "$old"
    throwaway_docker up
    post "$1/apply" "$BASICS"
    post launch '{}'
    form_with_webhook
    take_stock "$work/$1.json"
}

update_works() {
    local result=0
    echo "Update von $old auf ${new:0:8} …"
    offer "$new"
    "$CAYU/scripts/docker.sh" update > "$work/update.log" 2>&1 || result=$?
    # without Docker's lines about each container ("Container cayu-update-db-1 Started"): they hide the reason
    [ "$result" = 0 ] || { grep -vE '^ *(Container|Network|Volume) ' "$work/update.log" || true; } | tail -"$LOG_LINES" >&2
    check "Update meldet Erfolg" "$result" 0
    check "neue Version läuft" "$(running_commit)" "$new"
    check "core bereit" "$(health)" healthy
    check "Verwaltung wieder frei" "$(locked)" no
    check "alle Inhalte da, jede Seite online" "$(nothing_lost "$work/$1.json")" yes
}

# The database now has the steps of the new version: the update after this one must work with them too
next_update_works() {
    local result=0
    echo "Noch ein Update danach …"
    "$CAYU/scripts/docker.sh" update --no-pull > "$work/update.log" 2>&1 || result=$?
    [ "$result" = 0 ] || { grep -vE '^ *(Container|Network|Volume) ' "$work/update.log" || true; } | tail -"$LOG_LINES" >&2
    check "auch das nächste Update klappt" "$result" 0
    check "core bereit" "$(health)" healthy
    check "alle Inhalte da, jede Seite online" "$(nothing_lost "$work/$1.json")" yes
}

# A damaged backup changes nothing, a whole one brings everything back
restore_works() {
    local result=0 backup page unpacked="$work/unpacked"
    echo "Sicherung zurückspielen …"
    backup="$work/backup.tar.gz"
    (cd "$CAYU" && CAYU_BACKUP_FILE="$backup" scripts/docker.sh backup > "$work/restore.log" 2>&1)
    # half of the database in a whole archive: tar alone does not notice
    mkdir "$unpacked"
    tar -C "$unpacked" -xzf "$backup"
    head -c "$(( $(wc -c < "$unpacked/db.dump") / 2 ))" "$unpacked/db.dump" > "$unpacked/half" && mv "$unpacked/half" "$unpacked/db.dump"
    tar -C "$unpacked" -czf "$work/damaged.tar.gz" db.dump media.tar version
    "$CAYU/scripts/docker.sh" restore "$work/damaged.tar.gz" --yes >> "$work/restore.log" 2>&1 || result=$?
    check "beschädigte Sicherung abgelehnt" "$result" 1
    check "alle Inhalte noch da" "$(nothing_lost "$work/$1.json")" yes

    page=$(curl -sf -H "Authorization: Bearer $(throwaway_token)" "$URL/api/admin/pages" | node -e "console.log(JSON.parse(require('fs').readFileSync(0, 'utf8'))[0].id)")
    curl -sf -o /dev/null -X DELETE -H "Authorization: Bearer $(throwaway_token)" "$URL/api/admin/pages/$page"
    result=0
    "$CAYU/scripts/docker.sh" restore "$backup" --yes >> "$work/restore.log" 2>&1 || result=$?
    [ "$result" = 0 ] || tail -"$LOG_LINES" "$work/restore.log" >&2
    check "heile Sicherung eingespielt" "$result" 0
    check "core bereit" "$(health)" healthy
    check "auch die gelöschte Seite ist wieder da" "$(nothing_lost "$work/$1.json")" yes
}

update_goes_back() {
    local result=0
    echo "Update, das scheitert (ein Datenbank-Schritt) …"
    offer "$(broken_commit)"
    "$CAYU/scripts/docker.sh" update > "$work/update.log" 2>&1 || result=$?
    # 3: the new version did not work (DID_NOT_WORK in docker.sh)
    check "Update meldet den Rückweg" "$result" 3
    check "$old läuft wieder" "$(running_commit)" "$(git rev-parse "$old^{commit}")"
    check "core bereit" "$(health)" healthy
    check "Verwaltung wieder frei" "$(locked)" no
    check "alle Inhalte da, jede Seite online" "$(nothing_lost "$work/$1.json")" yes
}

# its own repository between: the installation updates from its branch main, as on a server — which commit is there, this test decides
git init --quiet --bare --initial-branch=main "$origin"
git push --quiet "$origin" "HEAD:refs/heads/main" "refs/tags/$old"

if [ "$only" = schule ]; then
    # the browser tests make a website of their own: once is enough, with the demo
    browser=""
    old_version_with schule
    update_works schule
    next_update_works schule
    restore_works schule
else
    if [ -z "$only" ]; then
        scripts/update-from-release-test.sh "$old" --only schule > "$work/schule.log" 2>&1 &
        schule=$!
    fi
    old_version_with demo
    update_goes_back demo
    update_works demo
    if [ -z "$only" ]; then
        wait "$schule" || failures=$((failures + 1))
        cat "$work/schule.log"
    fi
fi

if [ "$failures" -gt 0 ]; then
    echo "$failures Prüfungen fehlgeschlagen — so darf ${new:0:8} nicht als Version freigegeben werden." >&2
    exit 1
fi
if [ -n "$browser" ]; then
    echo "Browser-Tests in der aktualisierten Installation …"
    throwaway_browser_tests
fi
echo "Das Update von $old auf ${new:0:8} funktioniert."
