#!/usr/bin/env bash
# Docker environment: PostgreSQL + core + Caddy → locally http://localhost:8480 (admin: /admin/)
# On a server first scripts/install.sh — afterwards the same commands work there.
#   scripts/docker.sh up      build core (inside Docker) and start (default)
#   scripts/docker.sh update  the newest version, safely: backup first, back to it if the new one is not ready (--no-pull: the code here)
#   scripts/docker.sh channel [release|main]   which code an update brings: released versions or every new commit (shows it without a value)
#   scripts/docker.sh auto-update on|off   every night the fixes of the running version (v0.1.0 → v0.1.1, channel release); without a value: that run
#   scripts/docker.sh update-requests on|off   updates a person starts in the admin (Settings → Version), looked for every 5 minutes
#   scripts/docker.sh admin-access on|off   admin reachable from everywhere / only from private networks
#   scripts/docker.sh demo    fill with demo content (start first)
#   scripts/docker.sh logs    follow core's log
#   scripts/docker.sh setup-code   show the one-time code for creating the first admin
#   scripts/docker.sh recovery "Name"   emergency link for an admin (lost passkey) — only on the server
#   scripts/docker.sh owner "Name"      emergency: this admin becomes the owner (when the owner is gone) — only on the server
#   scripts/docker.sh db-password   a new random database password (back to the old one if core does not get ready with it)
#   scripts/docker.sh backup [N]   back up database + media to backups/ (keep only the newest N, if given)
#   scripts/docker.sh restore FILE  replace everything with a backup (asks first, --yes: not; the state of now is backed up before)
#   scripts/docker.sh down    stop (data stays)
#   scripts/docker.sh reset   stop and delete all data (asks first, --yes: not)
#   scripts/docker.sh fresh   reset + up + demo (needed after a change of V1__init.sql until the first release)
#   scripts/docker.sh edge join|leave|list   several websites on one server: this one behind the shared entrance (docker/edge/) or alone again
set -euo pipefail
# absolute: "$0" is relative to the folder it was called from, which the cd below leaves
SELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
cd "$(dirname "$0")/.."
# every build marks its image with the commit of the code (docker/Dockerfile, at the end) — update compares it with git
CAYU_REVISION=$(git rev-parse HEAD 2> /dev/null || echo unknown)
export CAYU_REVISION

# signed_release: is a version really one of CaYu? — and the keys this server knows
. scripts/release-signature.sh
RELEASE_KEYS=scripts/release-keys

# Local settings in docker/.env (not in git); the secrets go to docker/secrets/ (below). On a server scripts/install.sh writes both.
if [ ! -f docker/.env ]; then
    echo "CAYU_MAIL_MOCK=true" > docker/.env
    chmod 600 docker/.env
fi

# a value of docker/.env (written in single quotes by install.sh, without any inside)
env_value() {
    sed -n "s/^$1=//p" docker/.env | tail -1 | tr -d "'"
}

# sets one value in docker/.env (in single quotes, as install.sh writes them)
set_env() {
    grep -v "^$1=" docker/.env > docker/.env.new || true
    printf "%s='%s'\n" "$1" "$2" >> docker/.env.new
    chmod 600 docker/.env.new
    mv docker/.env.new docker/.env
}

# Several websites on one server (docker-compose.yml, at the top): the name of this installation — its containers, volumes and image.
# "cayu" for the one installation as before; its image keeps the tag it always had.
INSTANCE=$(env_value CAYU_INSTANCE)
INSTANCE=${INSTANCE:-cayu}
if [ "$INSTANCE" = cayu ]; then
    CAYU_CORE_TAG=local
    PREVIOUS_TAG=previous
else
    CAYU_CORE_TAG="$INSTANCE"
    PREVIOUS_TAG="$INSTANCE-previous"
    # in docker/.env too: docker compose called by hand then also takes this installation's image, not the one of "cayu"
    if [ "$(env_value CAYU_CORE_TAG)" != "$CAYU_CORE_TAG" ]; then
        set_env CAYU_CORE_TAG "$CAYU_CORE_TAG"
    fi
fi
export CAYU_CORE_TAG

# The shared entrance (docker/edge/): copied next to the installations, so it stays when one of them is removed
EDGE_DIR="${CAYU_EDGE_DIR:-$(dirname "$PWD")/cayu-edge}"
EDGE_COMPOSE=(docker compose -f "$EDGE_DIR/docker-compose.yml")

compose_files() {
    COMPOSE=(docker compose -f docker/docker-compose.yml)
    if [ "$(env_value CAYU_EDGE)" = yes ]; then
        COMPOSE+=(-f docker/docker-compose.edge.yml)
    fi
    # only for the E2E tests of signing in over a login (scripts/docker.sh oidc-test on|off): a Keycloak next to core
    if [ "$(env_value CAYU_OIDC_TEST)" = yes ]; then
        COMPOSE+=(-f docker/docker-compose.oidc-test.yml)
    fi
    # other programs next to CaYu: their own Compose files, put into docker/extensions/ by their install script (not in git)
    local extension
    for extension in docker/extensions/docker-compose.*.yml; do
        if [ -f "$extension" ]; then
            COMPOSE+=(-f "$extension")
        fi
    done
}
compose_files

# The database password as two files in docker/secrets/ (not in git): db_password for PostgreSQL, db.properties for core. Not in
# docker/.env: variables of a container show in docker inspect. The folder is only open to its owner; the files inside are readable
# for all, because the containers read them as their own users (postgres 999, core 1001).
write_db_secret() {
    mkdir -p docker/secrets
    chmod 700 docker/secrets
    printf '%s' "$1" > docker/secrets/db_password.new
    printf 'quarkus.datasource.password=%s\n' "$1" > docker/secrets/db.properties.new
    chmod 644 docker/secrets/db_password.new docker/secrets/db.properties.new
    mv docker/secrets/db_password.new docker/secrets/db_password
    mv docker/secrets/db.properties.new docker/secrets/db.properties
}

# random secret of $1 hex digits (safe in SQL and in a properties file) — not tr < /dev/urandom | head: tr then dies of SIGPIPE and
# pipefail ends the script without a word
random_secret() {
    openssl rand -hex "$(($1 / 2))"
}

if [ ! -f docker/secrets/db_password ]; then
    # Installations before the files had it in docker/.env (install.sh) — it moves over, the database keeps it. Without one: a database that
    # exists already got Compose's default "cayu" at its first start (locally); a new one gets a random password.
    password=$(sed -n 's/^CAYU_DB_PASSWORD=//p' docker/.env | tr -d "'")
    if [ -z "$password" ]; then
        if docker volume inspect "${INSTANCE}_db" > /dev/null 2>&1; then
            password=cayu
        else
            password=$(random_secret 40)
        fi
    fi
    write_db_secret "$password"
    grep -v '^CAYU_DB_PASSWORD=' docker/.env > docker/.env.new || true
    chmod 600 docker/.env.new
    mv docker/.env.new docker/.env
    echo "Datenbank-Passwort liegt jetzt in docker/secrets/."
fi

# core's own secrets in docker/secrets/core.properties: the session key (keeps people signed in, seals the stored passwords), the admin
# token for scripts and E2E tests (empty = off) and the password of the mail server. Not in docker/.env for the same reason as the
# database password: variables of a container show in docker inspect.
CORE_SECRETS=(CAYU_SESSION_KEY CAYU_ADMIN_TOKEN CAYU_SMTP_PASSWORD)

# a value of docker/secrets/core.properties
core_secret() {
    sed -n "s/^$1=//p" docker/secrets/core.properties 2>/dev/null | tail -1 | sed 's/\\\\/\\/g'
}

# writes core.properties anew: each secret from the variable of its name (a backslash doubled, as a properties file reads it)
write_core_secrets() {
    local name
    mkdir -p docker/secrets
    chmod 700 docker/secrets
    for name in "${CORE_SECRETS[@]}"; do
        printf '%s=%s\n' "$name" "$(printf '%s' "${!name:-}" | sed 's/\\/\\\\/g')"
    done > docker/secrets/core.properties.new
    chmod 644 docker/secrets/core.properties.new
    mv docker/secrets/core.properties.new docker/secrets/core.properties
}

if [ ! -f docker/secrets/core.properties ]; then
    # Installations before the file had them in docker/.env — they move over, so nobody is signed out and the sealed mail password stays
    # readable. They stay in .env until core is ready with the file (forget_moved_secrets): an update that goes back starts the version
    # before, which still reads them there. Without one (a new local environment): a new session key and admin token.
    CAYU_SESSION_KEY=$(env_value CAYU_SESSION_KEY)
    CAYU_ADMIN_TOKEN=$(env_value CAYU_ADMIN_TOKEN)
    CAYU_SMTP_PASSWORD=$(env_value CAYU_SMTP_PASSWORD)
    if [ -z "$CAYU_SESSION_KEY" ]; then
        CAYU_SESSION_KEY=$(random_secret 64)
        grep -q '^CAYU_ADMIN_TOKEN=' docker/.env || CAYU_ADMIN_TOKEN=$(random_secret 64)
    fi
    write_core_secrets
    echo "Schlüssel der Sitzungen, Admin-Token und Mail-Passwort liegen jetzt in docker/secrets/core.properties."
fi

# core is ready with docker/secrets/core.properties: the copies in docker/.env go (none there: nothing changes)
forget_moved_secrets() {
    local pattern
    pattern="^($(IFS='|'; echo "${CORE_SECRETS[*]}"))="
    if grep -qE "$pattern" docker/.env; then
        grep -vE "$pattern" docker/.env > docker/.env.new || true
        chmod 600 docker/.env.new
        mv docker/.env.new docker/.env
        echo "Die Kopien der Geheimnisse in docker/.env sind entfernt."
    fi
}

# Waits until core is ready (Docker's health check: database, folders, website built) — 0 when it is; else 1, with what the log or the
# health check says. A container that restarts over and over looks "up" too, so only "healthy" counts.
wait_core_ready() {
    local container health log
    for _ in $(seq 1 90); do
        container=$("${COMPOSE[@]}" ps -q core 2>/dev/null || true)
        health=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{end}}' "$container" 2>/dev/null || true)
        if [ "$health" = healthy ]; then
            return 0
        fi
        log=$("${COMPOSE[@]}" logs --since 3m core 2>&1 || true)
        if grep -q -e "Failed to start" <<< "$log"; then
            break
        fi
        sleep 2
    done
    # known causes in the log first: a core that fails restarts over and over and looks "starting" all the time
    if grep -q -e FlywayValidateException <<< "$log"; then
        echo "V1__init.sql hat sich geändert — die Datenbank passt nicht mehr: scripts/docker.sh fresh" >&2
    elif grep -q -e "No space left on device" <<< "$log"; then
        echo "core startet nicht: Der Speicher von Docker ist voll (docker system df zeigt, was Platz belegt)." >&2
    elif grep -q -e "started in" <<< "$log"; then
        # it runs, but a check fails: which one, as the health check answered
        echo "core läuft, ist aber nicht bereit (Datenbank, Ordner oder Erstellen der Website) — Einstellungen → Zustand des Servers, oder:" >&2
        docker inspect -f '{{range .State.Health.Log}}{{.Output}}{{end}}' "$container" 2>/dev/null | tail -c 600 >&2
        echo >&2
    else
        echo "core startet nicht:" >&2
        echo "$log" | grep -E "ERROR|Caused by|SRCFG" | sort -u | head -5 >&2
    fi
    return 1
}

# The images CaYu runs on: PostgreSQL and Caddy (docker-compose.yml) and the base core runs on (the last FROM in docker/Dockerfile:
# Java and the system). Docker never fetches a newer one by itself — without this the security fixes in them would never arrive
# (secure-server.sh only updates the server itself). Not the bases of the build steps (Node, JDK): nothing of them is in the image that
# runs, and a server with ready-made images does not need them at all.
images() {
    echo postgres:18
    echo caddy:2
    # FROM [--platform=…] image AS name — the image, without the option
    sed -n 's/^FROM \(--platform=[^ ]* \)\{0,1\}\([^ ]*\).*/\2/p' docker/Dockerfile | tail -1
}

image_ids() {
    local image
    for image in $(images); do
        docker image inspect -f '{{.Id}}' "$image" 2> /dev/null || echo none
    done
}

# Fetches the newest of each image — 0 if one of them changed (then an update is worth it even without new code), 1 if not.
# One that cannot be fetched (no network, the registry down) stays as it is here: IMAGES_MISSED=yes, so nobody reads that all are up to date.
IMAGES_MISSED=""
pull_images() {
    local before image
    before=$(image_ids)
    for image in $(images); do
        docker pull --quiet "$image" > /dev/null || IMAGES_MISSED=yes
    done
    [ "$before" != "$(image_ids)" ]
}

# Ready-made images of core (scripts/release.sh): one per commit, named after it. Another place (GitLab, GitHub, an own registry):
# CAYU_IMAGE_REGISTRY in docker/.env — scripts/release.sh takes the same.
REGISTRY=$(env_value CAYU_IMAGE_REGISTRY)
REGISTRY=${REGISTRY:-codeberg.org/cayu-cms}

# Fetches the ready-made image of the code here instead of building it — 0 if there is one, 1 if this must build: changed files
# (own development, a hand-made change) or no image for this commit yet (just pushed, not released, no network).
# In channel release only the very image the signed version names by its checksum: under a name anyone who gets into the registry could put
# another one, a checksum fits only one (Docker checks it). Without such an image the server builds from the code, which is signed too.
fetch_core_image() {
    local ready="$REGISTRY/core:$CAYU_REVISION" image
    if [ "$(channel)" = release ]; then
        image=$(signed_image)
        [ -n "$image" ] || return 1
        ready="$REGISTRY/core@$image"
    fi
    # untracked files count too: the build copies whole folders (services/, docker/)
    [ -z "$(git status --porcelain -- services docker/Dockerfile buildSrc gradle 2> /dev/null)" ] || return 1
    docker pull --quiet "$ready" > /dev/null 2>&1 || return 1
    docker tag "$ready" "cayu/core:$CAYU_CORE_TAG"
    # only the second name goes, the image stays (cayu/core:… has it) — else every update left one more name behind
    docker rmi "$ready" > /dev/null
    echo "Fertiges Image geladen (${CAYU_REVISION:0:8}) — nichts zu bauen."
}

# Which code an update brings (CAYU_CHANNEL in docker/.env): "release" — the newest released version (git tag v0.1.0 …, scripts/release.sh),
# what install.sh sets; "main" — every new commit (the demo, development). Not set: "main", as every installation before versions.
channel() {
    local value
    value=$(env_value CAYU_CHANNEL)
    echo "${value:-main}"
}

# the newest released version: tags v<number>.<number>.<number> (✓ v0.1.0, v1.12.3 ✗ v0.1, v0.2.0-rc1), the highest number first
newest_release() {
    git tag -l 'v*' --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | head -1
}

# the checksum of the image of the version checked out here, or nothing: not a version, not signed, or it names no image
signed_image() {
    local tag commit image
    tag=$(git tag -l 'v*' --points-at HEAD --sort=-v:refname 2> /dev/null | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | head -1 || true)
    [ -n "$tag" ] || return 0
    read -r commit image < <(signed_release "$tag" "$RELEASE_KEYS") || return 0
    if [ "$commit" = "$CAYU_REVISION" ]; then
        echo "$image"
    fi
}

# what runs here, for messages: the version, or the commit between two versions
current_version() {
    git describe --tags --exact-match HEAD 2> /dev/null || git rev-parse --short HEAD
}

# Automatic updates at night (scripts/docker.sh auto-update): only fixes of the version running here — v0.1.0 → v0.1.2, never v0.2.0 (new
# features need a person, project_md/update-strategie.md §4). A version whose update failed is written to this file and not tried again.
UPDATE_FAILED=docker/update-failed
# when the list of released versions was last fetched (UTC, e.g. 2026-12-28T03:15:07Z) — the admin shows it, so "newest version" is not said
# from an old list
UPDATE_CHECKED=docker/update-checked
# At night Codeberg may be away for a moment (504 …): the nightly run tries the fetch this often, with this pause in seconds — half an hour in all
FETCH_TRIES=4
FETCH_PAUSE=600
# how update ends when the new version itself did not work (not built, not ready, not signed) — any other end: not even tried (no network …)
DID_NOT_WORK=3
# 4:15 every night: after the nightly backup at 3:30 (install.sh), when hardly anyone edits
AUTO_UPDATE_TIME="15 4 * * *"
# the crontab line of this folder (other websites of the server keep theirs)
auto_update_line() {
    echo "$AUTO_UPDATE_TIME cd '$PWD' && scripts/docker.sh auto-update >> backups/update.log 2>&1"
}

# fetches the released versions and notes when; 1 = origin did not answer (git says why)
fetch_versions() {
    # --force: a tag moved on the server (should not happen) is taken as it is there
    git fetch --quiet --tags --force origin || return 1
    date -u +%Y-%m-%dT%H:%M:%SZ > "$UPDATE_CHECKED"
}

# the same for the nightly run, which nobody watches: tries again after a pause
fetch_versions_patiently() {
    local try
    for ((try = 1; try <= FETCH_TRIES; try++)); do
        if fetch_versions; then return 0; fi
        if [ "$try" -lt "$FETCH_TRIES" ]; then
            echo "Neue Versionen nicht zu holen (Versuch $try von $FETCH_TRIES) — noch einmal in $((FETCH_PAUSE / 60)) Minuten." >&2
            sleep "$FETCH_PAUSE"
        fi
    done
    return 1
}

# update_not_done VERSION RESULT — after an automatic update that failed: a version that did not work is not tried again by itself (a person looks
# first, scripts/docker.sh update tries it by hand); one not even tried comes again
update_not_done() {
    if [ "$2" = "$DID_NOT_WORK" ]; then
        grep -qxF "$1" "$UPDATE_FAILED" 2> /dev/null || echo "$1" >> "$UPDATE_FAILED"
        echo "Update auf $1 fehlgeschlagen — wird nachts nicht noch einmal versucht (Liste: $UPDATE_FAILED)." >&2
    else
        echo "Update auf $1 nicht möglich, Grund siehe oben — nichts geändert, beim nächsten Mal wieder." >&2
    fi
    publish_update_status
}

# the newest fix of the version running here that was not tried in vain, or nothing: tags v<major>.<minor>.<patch> of the same major and
# minor as the newest version in the code here (✓ v0.1.0 → v0.1.3, ✗ v0.2.0, ✗ v0.1.3 in update-failed)
patch_release() {
    local base series newest
    base=$(git describe --tags --abbrev=0 --match 'v[0-9]*.[0-9]*.[0-9]*' HEAD 2> /dev/null) || return 0
    series=${base%.*}
    newest=$(git tag -l "$series.*" --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | grep -vxF -f <(cat "$UPDATE_FAILED" 2> /dev/null; echo "$base") \
        | head -1 || true)
    # only a newer one: a fix contains the version running here
    if [ -n "$newest" ] && git merge-base --is-ancestor HEAD "$newest^{commit}" && [ "$(git rev-parse "$newest^{commit}")" != "$(git rev-parse HEAD)" ]; then
        echo "$newest"
    fi
}

# What core shows the admin (Settings → Version, UpdateState in core): plain files in /srv/state/update/ — the version running here, the newest
# released one newer than it with what is new (CHANGELOG, German and English), the versions whose update failed and when the versions were last
# fetched. Plain text, no JSON: the server needs no tool for it. Written after each update and each night; only in channel
# release (main has no versions to offer).
UPDATE_STATE=/srv/state/update
# A person in the admin asked for an update (UpdateAdminResource writes the version there); update-requested takes it up
UPDATE_WANTED=/srv/state/update-wanted
# every 5 minutes the server looks whether someone asked for an update in the admin — so it starts soon, without core running commands here
UPDATE_REQUESTS_TIME="*/5 * * * *"
update_requests_line() {
    echo "$UPDATE_REQUESTS_TIME cd '$PWD' && scripts/docker.sh update-requested >> backups/update.log 2>&1"
}

# the sections of a CHANGELOG (of version $1) from version $2 (without "v") down to — not with — version $3: what is new since $3
changes_between() {
    git show "$1:$4" 2> /dev/null | awk -v from="## ${2#v} " -v to="## ${3#v} " '
        index($0, to) == 1 { exit }
        index($0, from) == 1 { on = 1 }
        on { print }'
}

publish_update_status() {
    local dir base newest
    [ "$(channel)" = release ] || return 0
    dir=$(mktemp -d)
    current_version > "$dir/running"
    : > "$dir/available"
    # no version below this code: everything of the CHANGELOG down to its end
    base=$(git describe --tags --abbrev=0 --match 'v[0-9]*.[0-9]*.[0-9]*' HEAD 2> /dev/null || echo none)
    newest=$(newest_release)
    # only a signed one: what is new comes from it too, and the admin would offer it
    if [ -n "$newest" ] && [ "$(git rev-parse "$newest^{commit}")" != "$(git rev-parse HEAD)" ] \
        && git merge-base --is-ancestor HEAD "$newest^{commit}" && signed_release "$newest" "$RELEASE_KEYS" > /dev/null; then
        echo "$newest" > "$dir/available"
        changes_between "$newest" "$newest" "$base" CHANGELOG.md > "$dir/changes.de.md"
        changes_between "$newest" "$newest" "$base" docs/en/CHANGELOG.md > "$dir/changes.en.md"
    fi
    cp "$UPDATE_FAILED" "$dir/failed" 2> /dev/null || : > "$dir/failed"
    cp "$UPDATE_CHECKED" "$dir/checked" 2> /dev/null || : > "$dir/checked"
    chmod 644 "$dir"/*
    # through a one-off container, as lock_admin: also when core does not run
    tar -C "$dir" -c . | "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint sh core -c "mkdir -p $UPDATE_STATE && tar -x -C $UPDATE_STATE" \
        > /dev/null || echo "Stand der Versionen für die Verwaltung nicht geschrieben." >&2
    rm -rf "$dir"
}

# Before version 0.1 the steps V1 to V13 of the database became one V1 (services/core/src/main/resources/db/migration). A database that ran them
# keeps its tables — they are the same — only Flyway's list of steps is told: V1 with the checksum of the new file, V2 to V13 gone. Without this
# Flyway would stop core ("checksum mismatch"). Only a database at exactly V13 (older ones would lack tables): else update to 9266e2f1 first.
# Can go once every installation ran it.
MERGED_V1_CHECKSUM=1928389053
# the last step before the merge
MERGED_LAST_VERSION=13
merge_migrations() {
    local newest
    "${COMPOSE[@]}" up -d --wait db > /dev/null
    # with the merged V1 (its checksum) nothing is to do, however many new steps (V2 …) came after it
    newest=$("${COMPOSE[@]}" exec -T db psql -U cayu -d cayu -Atc \
        "SELECT CASE WHEN bool_or(version = '1' AND checksum = $MERGED_V1_CHECKSUM) THEN 1 ELSE coalesce(max(version::int), 0) END
         FROM flyway_schema_history WHERE success" 2> /dev/null || echo 0)
    # a new database (no list yet) or already merged
    if [ "$newest" -le 1 ]; then
        return 0
    fi
    if [ "$newest" -ne "$MERGED_LAST_VERSION" ]; then
        echo "Die Datenbank steht auf Schritt V$newest — erst auf 9266e2f1 aktualisieren (V$MERGED_LAST_VERSION), dann auf diese Version." >&2
        return 1
    fi
    "${COMPOSE[@]}" exec -T db psql -U cayu -d cayu -v ON_ERROR_STOP=1 -q <<< "BEGIN;
DELETE FROM flyway_schema_history WHERE version::int > 1;
UPDATE flyway_schema_history SET checksum = $MERGED_V1_CHECKSUM, description = 'init' WHERE version = '1';
COMMIT;"
    echo "Datenbank-Schritte V1 bis V$MERGED_LAST_VERSION zu V1 zusammengefasst (Tabellen unverändert)."
}

# The commit the running core was built from ("" if none runs or it is from before the label): differs from git after an update
# broken off between git merge and the build (power off, SSH gone) — the code is new then, the image still the old one
running_revision() {
    local container
    container=$("${COMPOSE[@]}" ps -q core 2> /dev/null || true)
    [ -n "$container" ] || return 0
    docker inspect -f '{{ index .Config.Labels "org.opencontainers.image.revision" }}' "$container" 2> /dev/null || true
}

# A token on a server: whoever has it gets into the admin without a passkey — meant only for a short task (demo content), then empty
warn_admin_token() {
    local url token
    url=$(sed -n 's/^CAYU_BASE_URL=//p' docker/.env | tr -d "'")
    token=$(core_secret CAYU_ADMIN_TOKEN)
    if [[ "$url" == https://* ]] && [ -n "$token" ]; then
        echo "Achtung: Das Admin-Token ist an — damit kommt man ohne Passkey in die Verwaltung. Wenn nicht mehr gebraucht:" >&2
        echo "  scripts/docker.sh admin-token off" >&2
    fi
}

# While an update runs the admin takes no changes (core: UpdateLock) — a change after the backup would be lost if the update goes back.
# The file holds the start, so a lock left behind by a broken-off update no longer counts after 30 minutes.
lock_admin() {
    # through a one-off container, as unlock_admin: core may be just the one that does not start (an update that fixes it)
    "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint sh core -c 'date +%s > /srv/site/update-running' >/dev/null
}

unlock_admin() {
    # through a one-off container: core may be just the one that does not start
    "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint sh core -c 'rm -f /srv/site/update-running' >/dev/null 2>&1 || true
}

# --no-owner gives every restored object to cayu. A program next to CaYu (CAYU_EXTENSIONS) has its own database user and could no longer read its
# tables ("permission denied for schema …"): its owners are taken from the backup again — every "ALTER … OWNER TO" there that is not cayu's.
# A user that does not exist (any more) only gives a warning; CaYu's own data is restored either way.
restore_owners() {
    local dump="$1" database="$2"
    "${COMPOSE[@]}" exec -T db pg_restore --schema-only -f - < "$dump" \
        | { grep -E '^ALTER .+ OWNER TO ' || true; } \
        | { grep -vE ' OWNER TO cayu;$' || true; } \
        | "${COMPOSE[@]}" exec -T db psql -q -U cayu -d "$database"
}

backup_name() {
    echo "backups/cayu-$(date +%Y%m%d-%H%M%S).tar.gz"
}

# A backup is first put into this database beside the real one: only a whole one takes its place
RESTORE_DB=cayu_restore
# how restore_data ends when it broke off after the old state was replaced — any other failure: nothing was changed yet
RESTORE_HALF=2

# Database and media from a backup. "keep-site": the published website stays (a way back after an update — the website from before is
# still there); otherwise it is removed and core makes it anew from the restored database. core is stopped only for the last step, starting it
# again is up to the caller.
restore_data() {
    local file="$1" site="${2:-}" tmp result=0
    # next to the backups, not in /tmp: on Debian 13 that is a tmpfs in RAM, too small for the media of a small server
    mkdir -p backups
    tmp=$(mktemp -d backups/.tmp.XXXXXX)
    # each step checked by hand: called as "if ! restore_data", where bash ignores set -e
    if restore_beside "$file" "$tmp"; then
        restore_swap "$tmp" "$site" || result=$RESTORE_HALF
    else
        result=1
        "${COMPOSE[@]}" exec -T db dropdb -U cayu --if-exists --force "$RESTORE_DB" > /dev/null 2>&1 || true
    fi
    rm -rf "$tmp"
    return "$result"
}

# the backup unpacked and checked, its database whole beside the real one — the website runs on, nothing is replaced yet
restore_beside() {
    local file="$1" tmp="$2"
    tar -C "$tmp" -xzf "$file" db.dump media.tar \
        && tar -tf "$tmp/media.tar" > /dev/null \
        && "${COMPOSE[@]}" up -d --wait db \
        && "${COMPOSE[@]}" exec -T db sh -c "dropdb -U cayu --if-exists --force $RESTORE_DB && createdb -U cayu $RESTORE_DB" \
        && "${COMPOSE[@]}" exec -T db pg_restore -U cayu -d "$RESTORE_DB" --no-owner < "$tmp/db.dump" \
        && restore_owners "$tmp/db.dump" "$RESTORE_DB"
}

# the old state replaced. dropdb --force: an extension (CAYU_EXTENSIONS) may still be connected to the database, it would block dropping it
restore_swap() {
    local tmp="$1" site="$2" removeSite='rm -f /srv/site/current'
    [ "$site" = keep-site ] && removeSite=true
    "${COMPOSE[@]}" stop core \
        && "${COMPOSE[@]}" exec -T db sh -c \
            "dropdb -U cayu --if-exists --force cayu && psql -q -U cayu -d postgres -v ON_ERROR_STOP=1 -c 'ALTER DATABASE $RESTORE_DB RENAME TO cayu'" \
        && "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint sh core -c \
            "find /srv/media -mindepth 1 -delete && tar -C /srv/media -xf - && $removeSite" < "$tmp/media.tar"
}

# Is the backup from a newer CaYu than the code here? Its database would have steps this version does not know, core would not start.
backup_is_newer() {
    local version
    version=$(tar -xzOf "$1" version 2> /dev/null) || return 1
    # a commit git does not know (older installations, own changes): cannot be told
    git cat-file -e "$version^{commit}" 2> /dev/null || return 1
    [ "$(git rev-parse "$version^{commit}")" != "$(git rev-parse HEAD)" ] && git merge-base --is-ancestor HEAD "$version"
}

# confirmed TEXT [--yes] — asks before something is deleted; without anybody to answer (a script) the answer is no
confirmed() {
    local answer=""
    [ "${2:-}" != --yes ] || return 0
    read -rp "$1 Weiter? (ja/nein) " answer || true
    if [ "$answer" != ja ]; then
        echo "Abgebrochen."
        return 1
    fi
}

# One command at a time that changes this installation: the nightly backup, an update from the admin and one by hand would get in each other's way.
# The lock (flock) goes with the process, so one that broke off leaves nothing behind. Not on macOS (no flock): only for development there.
COMMAND_LOCK=docker/command.lock
# commands of the night wait for each other, at most this long (seconds): a backup of many videos takes a while
NIGHT_WAIT=3600

# alone [SECONDS] — goes on once no other command runs, waiting that long; 1 = another one still runs
alone() {
    local seconds="${1:-0}" waiting=(-n)
    # called by a command that has the lock (update → backup, fresh → up)
    [ -z "${CAYU_ALONE:-}" ] || return 0
    command -v flock > /dev/null || return 0
    [ "$seconds" = 0 ] || waiting=(-w "$seconds")
    exec 9>> "$COMMAND_LOCK"
    flock "${waiting[@]}" 9 || return 1
    export CAYU_ALONE=yes
}

# the same for a command by hand: says so and ends
alone_or_exit() {
    if ! alone "${1:-0}"; then
        echo "Hier läuft gerade ein anderer Vorgang (Sicherung, Update, Wiederherstellen) — bitte danach noch einmal." >&2
        exit 1
    fi
}

# --- Several websites on one server: the shared entrance (docker/edge/, docker-compose.edge.yml) ---

# The first port for scripts on this server (127.0.0.1 only) of an installation behind the entrance; 8480 stays for the local one
EDGE_FIRST_PORT=8481

# true if something listens on port $1 of this machine
port_taken() {
    if command -v ss > /dev/null; then
        ss -Hltn "sport = :$1" | grep -q .
    else
        lsof -nP -iTCP:"$1" -sTCP:LISTEN > /dev/null 2>&1
    fi
}

# A port for this installation that no other one has — also not one that is stopped right now (its docker/.env next to this folder)
free_port() {
    local port=$EDGE_FIRST_PORT used
    used=$(cat ../*/docker/.env 2> /dev/null | sed -n "s/^CAYU_HTTP_PORT=//p" | tr -d "'")
    while grep -qx "$port" <<< "$used" || port_taken "$port"; do
        port=$((port + 1))
    done
    echo "$port"
}

# The entrance (its own Docker project "cayu-edge", next to the installations) started — made the first time; its files from this checkout
edge_setup() {
    mkdir -p "$EDGE_DIR/sites"
    cp docker/edge/docker-compose.yml docker/edge/Caddyfile "$EDGE_DIR/"
    "${EDGE_COMPOSE[@]}" up -d
    edge_reload
}

# The entrance reads its sites anew — through its admin API inside the container, connections stay
edge_reload() {
    local said
    if ! said=$("${EDGE_COMPOSE[@]}" exec -T caddy caddy reload --config /etc/caddy/Caddyfile 2>&1); then
        echo "Der gemeinsame Eingang übernimmt die Änderung nicht:" >&2
        echo "$said" | tail -5 >&2
        return 1
    fi
}

# Where the requests of the entrance come from: its network — only from there X-Forwarded-For counts (docker/Caddyfile)
edge_subnets() {
    docker network inspect cayu-edge -f '{{range .IPAM.Config}}{{.Subnet}} {{end}}' | xargs
}

# This website at the entrance: its domain (the one of the passkeys, install.sh) to the Caddy of this installation
edge_add_site() {
    local domain
    domain=$(env_value CAYU_RP_ID)
    if [ -z "$domain" ] || [ "$domain" = localhost ]; then
        echo "Keine Domain in docker/.env (CAYU_RP_ID) — erst scripts/install.sh." >&2
        return 1
    fi
    {
        echo "# $INSTANCE — written by scripts/docker.sh edge join in $PWD"
        echo "$domain {"
        # HSTS here: the Caddy of the installation only sees HTTP. One year, as docker/Caddyfile sends it when alone
        echo '	header Strict-Transport-Security "max-age=31536000; includeSubDomains"'
        echo '	header -Server'
        # reverse_proxy adds a "Via: 1.1 Caddy" header that names the proxy in front (ZAP "Proxy Disclosure") — drop it like the Server header
        echo '	header -Via'
        echo "	reverse_proxy $INSTANCE:80"
        echo "}"
    } > "$EDGE_DIR/sites/$INSTANCE.caddy"
    edge_reload
}

edge_remove_site() {
    rm -f "$EDGE_DIR/sites/$INSTANCE.caddy"
    if [ -n "$("${EDGE_COMPOSE[@]}" ps -q caddy 2> /dev/null)" ]; then
        edge_reload
    fi
}

# After an update: the entrance on the newest Caddy image too (pull_images fetched it) — not fatal, the website itself is updated
refresh_edge() {
    if [ "$(env_value CAYU_EDGE)" = yes ] && [ -f "$EDGE_DIR/docker-compose.yml" ]; then
        "${EDGE_COMPOSE[@]}" up -d > /dev/null 2>&1 || echo "Der gemeinsame Eingang ließ sich nicht neu starten: scripts/docker.sh edge join" >&2
    fi
}

case "${1:-up}" in
    up)
        alone_or_exit
        # admin-gui and core are built inside Docker (docker/Dockerfile)
        before=$("${COMPOSE[@]}" ps -q core 2>/dev/null || true)
        # a build that fails must say so — else the old version keeps running and this said "läuft" all the same
        merge_migrations || exit 1
        build=(--build)
        fetch_core_image && build=(--no-build)
        if ! "${COMPOSE[@]}" up -d "${build[@]}"; then
            echo "Bauen fehlgeschlagen — es läuft weiter der Stand davor." >&2
            exit 1
        fi
        # Caddy keeps its config until restarted (admin API is off) — pick up Caddyfile changes
        "${COMPOSE[@]}" restart caddy >/dev/null
        # old versions of the core image (left without a name by the build) take gigabytes after a while
        docker image prune -f --filter "label=org.opencontainers.image.title=cayu-core" >/dev/null
        # nothing changed for core (same container, still running): it needs no new start
        after=$("${COMPOSE[@]}" ps -q core 2>/dev/null || true)
        if ! { [ -n "$before" ] && [ "$before" = "$after" ] && [ "$(docker inspect -f '{{.State.Running}}' "$after" 2>/dev/null)" = true ]; }; then
            wait_core_ready || exit 1
        fi
        # running with the file, also when nothing changed for core (it was started with it before)
        if [ -n "$("${COMPOSE[@]}" ps -q core 2>/dev/null)" ]; then
            forget_moved_secrets
        fi
        # what the admin shows under Settings → Version (channel release only)
        publish_update_status
        url=$(sed -n 's/^CAYU_BASE_URL=//p' docker/.env | tr -d "'")
        echo "CaYu CMS läuft: ${url:-http://localhost:8480}"
        warn_admin_token
        ;;
    update)
        # A safe update (project_md/update-strategie.md): admin locked → backup → the new version built while the old one keeps running →
        # switched → ready (database, folders, website built)? Else back to the version before and to the backup, nothing lost.
        #   scripts/docker.sh update             the newest version (git)
        #   scripts/docker.sh update --no-pull   the code as it is here (scripts/update-test.sh, own changes)
        alone_or_exit
        pull=yes
        [ "${2:-}" = --no-pull ] && pull=""
        old=$(git rev-parse HEAD)
        # the way back resets git to $old: changes made here by hand (e.g. the Caddyfile) would be lost without a word
        if [ -n "$pull" ] && [ -n "$(git status --porcelain --untracked-files=no)" ]; then
            echo "Hier sind Dateien von Hand geändert (git status) — erst sichern oder zurücknehmen, dann das Update." >&2
            exit 1
        fi
        # without an upstream (e.g. a copy for development, pushed by hand) git does not know where the new version comes from
        if [ -n "$pull" ] && [ "$(channel)" = main ] && ! git rev-parse --abbrev-ref '@{u}' > /dev/null 2>&1; then
            if [ -z "$(git branch --show-current)" ]; then
                echo "Hier ist eine Version ausgecheckt (Kanal release vorher?) — zurück auf main: git checkout main" >&2
            else
                echo "Dieser Zweig ($(git branch --show-current)) holt von nirgends (kein Upstream) — entweder einmal:" >&2
                echo "  git branch -u origin/main" >&2
            fi
            echo "oder den Stand hier bauen: scripts/docker.sh update --no-pull" >&2
            exit 1
        fi
        target="$old"
        release=""
        if [ -n "$pull" ]; then
            case "$(channel)" in
                main)
                    git fetch --quiet
                    target=$(git rev-parse '@{u}')
                    ;;
                release)
                    fetch_versions
                    # auto-update names the version (a fix only), else the newest
                    release=${CAYU_UPDATE_TO:-$(newest_release)}
                    if [ -z "$release" ]; then
                        echo "Es gibt noch keine freigegebene Version (Tag v…) — nichts zu tun." >&2
                        exit 1
                    fi
                    target=$(git rev-parse "$release^{commit}")
                    # code newer than the newest version (e.g. from main before the switch): never back to an older one by an update
                    if [ "$target" != "$old" ] && git merge-base --is-ancestor "$target" "$old"; then
                        echo "Hier läuft ein neuerer Stand ($(git rev-parse --short HEAD)) als die neueste Version $release — sie kommt mit der nächsten Version."
                        target="$old"
                    fi
                    # before anything of the new version is used: is it signed with a key this server already has? The commit from the signed
                    # text, not from git's name of the tag
                    if [ "$target" != "$old" ]; then
                        if ! signed=$(signed_release "$release" "$RELEASE_KEYS"); then
                            echo "Kein Update auf $release — $(current_version) läuft weiter, nichts geändert." >&2
                            exit "$DID_NOT_WORK"
                        fi
                        target=${signed%% *}
                    fi
                    ;;
                *)
                    echo "CAYU_CHANNEL in docker/.env: release oder main (scripts/docker.sh channel release|main)." >&2
                    exit 1
                    ;;
            esac
            echo "Hole die neuesten Images (Sicherheits-Updates von PostgreSQL, Caddy, Java) …"
            newImages=""
            pull_images && newImages=yes
            behind=""
            [ "$(running_revision)" != "$old" ] && behind=yes
            if [ "$old" = "$target" ]; then
                if [ -n "$behind" ]; then
                    echo "Der Code ist aktuell ($(git rev-parse --short HEAD)), läuft aber noch nicht (voriges Update abgebrochen?) — das Update baut ihn."
                elif [ -n "$newImages" ]; then
                    echo "Der Code ist aktuell, aber es gibt neue Images — das Update baut damit neu."
                else
                    if [ -n "$IMAGES_MISSED" ]; then
                        echo "CaYu ist schon auf dem neuesten Stand ($(current_version)). Neue Images waren nicht zu holen — bitte später noch einmal versuchen."
                    else
                        echo "CaYu ist schon auf dem neuesten Stand ($(current_version)), die Images auch."
                    fi
                    warn_admin_token
                    exit 0
                fi
            else
                echo "Neu seit $(current_version)${release:+ — Version $release}:"
                git log --oneline "HEAD..$target" | sed 's/^/  /'
            fi
        fi
        echo "Verwaltung gesperrt — Ansehen geht, Ändern erst nach dem Update."
        # the trap first: broken off while locking (the disk full), the lock goes too
        trap unlock_admin EXIT
        lock_admin
        backup=$(backup_name)
        CAYU_BACKUP_FILE="$backup" "$SELF" backup
        # the way back needs it: without it nothing is changed
        [ -s "$backup" ] || { echo "Die Sicherung $backup fehlt — kein Update, nichts geändert." >&2; exit 1; }
        # the image running now: the way back
        docker tag "cayu/core:$CAYU_CORE_TAG" "cayu/core:$PREVIOUS_TAG"
        # a fast-forward also when only the images are new (then nothing to merge); a version: just that state (no branch)
        if [ -n "$pull" ] && [ "$target" != "$old" ]; then
            case "$(channel)" in
                main)    git merge --ff-only --quiet "$target" ;;
                release) git checkout --quiet --detach "$target" ;;
            esac
        fi
        # Go on with the new version of this script: bash keeps reading the file it started with, so without this the script of the
        # version before would build the new one — and know nothing of what the new one changed here (e.g. docker/secrets/ in 8741c24)
        trap - EXIT
        exec "$SELF" update-merged "$old" "$backup" "$pull"
        ;;
    update-merged)
        # The second half of update, already with the new script (only called by update): build, switch, ready? Else back.
        old="$2"
        backup="$3"
        pull="${4:-}"
        # the update may have begun with a script of before, which has no such lock
        trap unlock_admin EXIT
        alone_or_exit "$NIGHT_WAIT"
        if ! fetch_core_image; then
            echo "Die neue Version wird gebaut — Website und Verwaltung laufen weiter …"
            if ! "${COMPOSE[@]}" build core; then
                # the old version still runs: only git goes back, else the next update would find nothing new
                [ -n "$pull" ] && git reset --hard --quiet "$old"
                echo "Die neue Version ließ sich nicht bauen — die vorige läuft weiter, nichts geändert. Sicherung: $backup" >&2
                exit "$DID_NOT_WORK"
            fi
        fi
        # anew from now: the lock counts 30 minutes from its start, a slow build on a small server must not end it before the switch
        lock_admin
        # the way back (restore_data) brings Flyway's list of before back with the backup
        if merge_migrations && "${COMPOSE[@]}" up -d --no-build && "${COMPOSE[@]}" restart caddy >/dev/null && wait_core_ready; then
            unlock_admin
            trap - EXIT
            docker image prune -f --filter "label=org.opencontainers.image.title=cayu-core" >/dev/null
            forget_moved_secrets
            refresh_edge
            echo "Update fertig: $(current_version) läuft, die Verwaltung ist wieder frei. Sicherung von vorher: $backup"
            publish_update_status
            warn_admin_token
            exit 0
        fi
        echo "Die neue Version ist nicht bereit — zurück zur vorigen und zur Sicherung $backup …" >&2
        [ -n "$pull" ] && git reset --hard --quiet "$old"
        docker tag "cayu/core:$PREVIOUS_TAG" "cayu/core:$CAYU_CORE_TAG"
        # anew for the way back too (it may take as long again)
        lock_admin || true
        # PostgreSQL and Caddy stay on the images just fetched: within the same major version (18, 2) they work with the data as before
        # the website from before is still there: it stays online the whole time
        # the new version must not go on working on the database while it is replaced
        "${COMPOSE[@]}" stop core || true
        # set -e would end the script here without the hint where the backup is
        if ! restore_data "$backup" keep-site; then
            echo "Die Sicherung ließ sich nicht zurückspielen — core ist gestoppt. Sicherung: $backup (scripts/docker.sh restore)." >&2
            exit "$DID_NOT_WORK"
        fi
        if "${COMPOSE[@]}" up -d --no-build --force-recreate && "${COMPOSE[@]}" restart caddy >/dev/null && wait_core_ready; then
            unlock_admin
            trap - EXIT
            echo "Zurück auf $(git rev-parse --short "$old"): alles wie vor dem Update, die Verwaltung ist wieder frei. Sicherung: $backup" >&2
            publish_update_status
        else
            echo "Auch die vorige Version wird nicht bereit — die Sicherung von vorher ist $backup (scripts/docker.sh restore)." >&2
        fi
        exit "$DID_NOT_WORK"
        ;;
    channel)
        # Which code an update brings (channel(), above): the next update switches — never back to an older state
        case "${2:-}" in
            release|main) set_env CAYU_CHANNEL "$2" ;;
            "")           echo "Kanal: $(channel) — läuft: $(current_version)"; exit 0 ;;
            *)            echo "usage: scripts/docker.sh channel [release|main]" >&2; exit 1 ;;
        esac
        if [ "$2" = release ]; then
            echo "Kanal release: Updates bringen nur noch freigegebene Versionen. Jetzt umsteigen: scripts/docker.sh update"
        else
            echo "Kanal main: Updates bringen jeden neuen Stand. Jetzt umsteigen: git checkout main && scripts/docker.sh update"
        fi
        ;;
    auto-update)
        # on|off: the nightly run in the crontab of this user; without a value: the nightly run itself (patch_release, above)
        case "${2:-}" in
            on|off)
                command -v crontab > /dev/null || { echo "crontab fehlt — automatische Updates gehen hier nicht." >&2; exit 1; }
                { crontab -l 2> /dev/null | grep -vF "cd '$PWD' && scripts/docker.sh auto-update" || true
                  if [ "$2" = on ]; then auto_update_line; fi
                } | crontab -
                if [ "$2" = on ]; then
                    echo "Automatische Updates an: jede Nacht die Fehlerkorrekturen der laufenden Version (Kanal release), Protokoll backups/update.log."
                else
                    echo "Automatische Updates aus — von Hand: scripts/docker.sh update"
                fi
                exit 0
                ;;
            "") ;;
            *) echo "usage: scripts/docker.sh auto-update [on|off]" >&2; exit 1 ;;
        esac
        echo "== $(date '+%Y-%m-%d %H:%M') automatisches Update"
        alone_or_exit "$NIGHT_WAIT"
        # every commit (main) is for development and the demo: a person updates there
        if [ "$(channel)" != release ]; then
            echo "Kanal $(channel): automatische Updates nur im Kanal release — nichts zu tun."
            exit 0
        fi
        if ! fetch_versions_patiently; then
            echo "Neue Versionen nicht zu holen, Grund siehe oben — nichts geändert, in der nächsten Nacht wieder." >&2
            exit 1
        fi
        fix=$(patch_release)
        if [ -z "$fix" ]; then
            echo "Keine neue Fehlerkorrektur für $(current_version)."
            # a newer version with new features is shown in the admin (and mailed by core)
            publish_update_status
            exit 0
        fi
        echo "Fehlerkorrektur $fix für $(current_version) — Update mit Sicherung und Rückweg …"
        result=0
        CAYU_UPDATE_TO="$fix" "$SELF" update || result=$?
        [ "$result" = 0 ] || update_not_done "$fix" "$result"
        exit "$result"
        ;;
    update-requests)
        # on|off: the look every 5 minutes whether a person asked for an update in the admin (Settings → Version)
        case "${2:-}" in
            on|off) ;;
            *) echo "usage: scripts/docker.sh update-requests on|off" >&2; exit 1 ;;
        esac
        command -v crontab > /dev/null || { echo "crontab fehlt — Updates aus der Verwaltung gehen hier nicht." >&2; exit 1; }
        { crontab -l 2> /dev/null | grep -vF "cd '$PWD' && scripts/docker.sh update-requested" || true
          if [ "$2" = on ]; then update_requests_line; fi
        } | crontab -
        echo "Updates aus der Verwaltung: $2"
        ;;
    update-requested)
        # The update a person asked for in the admin: only a released version newer than the one running here (whatever the file says)
        wanted=$("${COMPOSE[@]}" exec -T core cat "$UPDATE_WANTED" 2> /dev/null || true)
        [ -n "$wanted" ] || exit 0
        # another command runs (the nightly backup): the wish stays, the next look in 5 minutes takes it
        alone || exit 0
        echo "== $(date '+%Y-%m-%d %H:%M') Update aus der Verwaltung: $wanted"
        # before the wish is taken away: without an answer it stays, the next look in 5 minutes tries again
        if ! fetch_versions; then
            echo "Neue Versionen nicht zu holen, Grund siehe oben — der Wunsch bleibt, in 5 Minuten wieder." >&2
            exit 1
        fi
        "${COMPOSE[@]}" exec -T core rm -f "$UPDATE_WANTED" > /dev/null 2>&1 || true
        # a version as release.sh names it (✓ v0.2.0 ✗ v0.2, ✗ main, ✗ anything else)
        if ! [[ "$wanted" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || [ "$(channel)" != release ]; then
            echo "Keine freigegebene Version oder nicht im Kanal release — nichts getan." >&2
            exit 1
        fi
        if ! git rev-parse --verify --quiet "$wanted^{commit}" > /dev/null || ! git merge-base --is-ancestor HEAD "$wanted^{commit}" \
            || [ "$(git rev-parse "$wanted^{commit}")" = "$(git rev-parse HEAD)" ]; then
            echo "$wanted ist keine neuere Version als $(current_version) — nichts getan." >&2
            publish_update_status
            exit 1
        fi
        result=0
        CAYU_UPDATE_TO="$wanted" "$SELF" update || result=$?
        [ "$result" = 0 ] || update_not_done "$wanted" "$result"
        exit "$result"
        ;;
    admin-access)
        case "${2:-}" in
            on)  from="0.0.0.0/0 ::/0" ;;
            off) from="private_ranges" ;;
            *)   echo "usage: scripts/docker.sh admin-access on|off" >&2; exit 1 ;;
        esac
        set_env CAYU_ADMIN_FROM "$from"
        # recreates Caddy with the new setting
        "${COMPOSE[@]}" up -d caddy
        if [ "$2" = on ]; then
            echo "Verwaltung von überall erreichbar (Anmeldung nur mit Passkey)."
        else
            echo "Verwaltung nur noch aus privaten Netzen erreichbar (dieser Rechner, LAN, VPN)."
        fi
        ;;
    admin-token)
        # A token for scripts (demo content, E2E tests): whoever has it gets into the admin without a passkey — on a server only for a
        # short task, then off again. "on" makes a new one and shows it once.
        CAYU_SESSION_KEY=$(core_secret CAYU_SESSION_KEY)
        CAYU_SMTP_PASSWORD=$(core_secret CAYU_SMTP_PASSWORD)
        case "${2:-}" in
            on)  CAYU_ADMIN_TOKEN=$(random_secret 64) ;;
            off) CAYU_ADMIN_TOKEN="" ;;
            *)   echo "usage: scripts/docker.sh admin-token on|off" >&2; exit 1 ;;
        esac
        write_core_secrets
        # a mounted file keeps its old content in a running container: core anew
        "${COMPOSE[@]}" up -d --no-build --force-recreate core >/dev/null
        wait_core_ready || exit 1
        if [ "$2" = on ]; then
            echo "Admin-Token an: $CAYU_ADMIN_TOKEN"
            echo "Danach wieder aus: scripts/docker.sh admin-token off"
        else
            echo "Admin-Token aus."
        fi
        ;;
    oidc-test)
        # Only locally, for the E2E tests of signing in over a login (OIDC): a Keycloak next to core, given to core by the installation —
        # "off" removes it and core runs as before. Never on a server: the test user's password is in git.
        case "${2:-}" in
            on)
                set_env CAYU_OIDC_TEST yes
                compose_files
                "${COMPOSE[@]}" up -d --no-build keycloak >/dev/null
                "${COMPOSE[@]}" up -d --no-build --force-recreate core >/dev/null
                wait_core_ready || exit 1
                echo "Test-Login an: Keycloak unter http://keycloak.localhost:8180 (Realm cayu-e2e). Danach wieder aus: scripts/docker.sh oidc-test off"
                ;;
            off)
                docker compose -f docker/docker-compose.yml -f docker/docker-compose.oidc-test.yml rm -sf keycloak >/dev/null 2>&1 || true
                set_env CAYU_OIDC_TEST no
                compose_files
                "${COMPOSE[@]}" up -d --no-build --force-recreate core >/dev/null
                wait_core_ready || exit 1
                echo "Test-Login aus."
                ;;
            *)
                echo "usage: scripts/docker.sh oidc-test on|off" >&2
                exit 1
                ;;
        esac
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
    edge)
        # Several websites on one server (each its own installation in its own folder): this one behind the shared entrance, or alone again
        case "${2:-}" in
            join)
                if [ "$INSTANCE" = cayu ]; then
                    echo "Diese Installation hat keinen eigenen Namen — erst in docker/.env eintragen, z. B. CAYU_INSTANCE='traeger1-de'" >&2
                    echo "(Name nachträglich ändern heißt neue Volumes: vorher scripts/docker.sh backup, danach restore.)" >&2
                    exit 1
                fi
                # alone it has the ports 80 and 443 — free them for the entrance
                if [ "$(env_value CAYU_EDGE)" != yes ]; then
                    "${COMPOSE[@]}" rm -sf caddy > /dev/null 2>&1 || true
                    set_env CAYU_EDGE yes
                    set_env CAYU_SITE ":80"
                    set_env CAYU_HTTP_PORT "$(free_port)"
                fi
                edge_setup
                set_env CAYU_TRUSTED_PROXIES "$(edge_subnets)"
                compose_files
                "$SELF" up
                edge_add_site
                echo "$(env_value CAYU_RP_ID) läuft hinter dem gemeinsamen Eingang ($EDGE_DIR). Alle Websites dort: scripts/docker.sh edge list"
                ;;
            leave)
                if [ "$(env_value CAYU_EDGE)" != yes ]; then
                    echo "Diese Installation läuft schon allein." >&2
                    exit 1
                fi
                others=$(find "$EDGE_DIR/sites" -name '*.caddy' ! -name "$INSTANCE.caddy" | wc -l | tr -d ' ')
                if [ "$others" -gt 0 ]; then
                    echo "Am Eingang hängen noch $others andere Websites — allein bräuchte diese die Ports 80 und 443 für sich." >&2
                    exit 1
                fi
                edge_remove_site
                # this Caddy off the network first: Docker keeps a network that a container still uses (and the next install would find it)
                "${COMPOSE[@]}" rm -sf caddy > /dev/null 2>&1 || true
                "${EDGE_COMPOSE[@]}" down
                set_env CAYU_EDGE no
                set_env CAYU_SITE "$(env_value CAYU_RP_ID)"
                set_env CAYU_HTTP_PORT 80
                set_env CAYU_TRUSTED_PROXIES "127.0.0.1/32"
                compose_files
                "$SELF" up
                echo "Die Website läuft wieder allein (Ports 80 und 443)."
                ;;
            list)
                if [ ! -d "$EDGE_DIR/sites" ]; then
                    echo "Kein gemeinsamer Eingang auf diesem Server."
                    exit 0
                fi
                for site in "$EDGE_DIR"/sites/*.caddy; do
                    [ -e "$site" ] || continue
                    printf '%-30s %s\n' "$(sed -n '2s/ {$//p' "$site")" "$(sed -n '1s/^# [^ ]* — written by scripts\/docker.sh edge join in //p' "$site")"
                done
                ;;
            *)
                echo "usage: scripts/docker.sh edge join|leave|list" >&2
                exit 1
                ;;
        esac
        ;;
    fresh)
        confirmed "Alle Inhalte, Medien und Zugänge von „${INSTANCE}“ werden gelöscht, danach kommt die Demo. Sicherungen in backups/ bleiben." "${2:-}" || exit 1
        alone_or_exit
        "${COMPOSE[@]}" down -v
        "$SELF" up
        "$SELF" demo
        ;;
    demo)
        # The hidden template "demo" (services/core/src/main/resources/site-templates/demo): a family practice in German, English and easy
        # language, every component once — applied on an empty website, then put online. Through the admin API, with the admin token.
        token=$(core_secret CAYU_ADMIN_TOKEN)
        if [ -z "$token" ]; then
            echo "Das Admin-Token ist aus — erst: scripts/docker.sh admin-token on" >&2
            exit 1
        fi
        # the port of this installation (docker/.env — behind the shared entrance each has its own), else the local default
        port=$(env_value CAYU_HTTP_PORT)
        url="http://localhost:${CAYU_HTTP_PORT:-${port:-8480}}"
        reach=()
        # a server with its own domain: Caddy sends http on to https (308) — ask there, on this machine, with its real certificate
        site=$(env_value CAYU_SITE)
        if [ -n "$site" ] && [ "${site#:}" = "$site" ]; then
            url="https://$site"
            reach=(--resolve "$site:443:127.0.0.1")
        fi
        wait_core_ready || exit 1
        basics='{"name": "Hausarztpraxis Dr. Muster", "street": "Lindenstraße 12", "postalCode": "12345", "city": "Musterstadt",
                 "phone": "+49 1234 56789", "email": "praxis@example.org"}'
        answer=$(curl -s ${reach[@]+"${reach[@]}"} -w '\n%{http_code}' -X POST -H "Authorization: Bearer $token" -H "Content-Type: application/json" \
            -d "$basics" "$url/api/admin/site-templates/demo/apply")
        status=${answer##*$'\n'}
        case "$status" in
            200) ;;
            409) echo "Die Website hat schon Seiten — die Demo braucht eine leere: scripts/docker.sh fresh (löscht alles)" >&2; exit 1 ;;
            *)   echo "Demo nicht angelegt (HTTP $status): ${answer%$'\n'*}" >&2; exit 1 ;;
        esac
        curl -sf ${reach[@]+"${reach[@]}"} -o /dev/null -X POST -H "Authorization: Bearer $token" "$url/api/admin/site-templates/launch"
        echo "Demo fertig: $url/  ·  $url/en/  ·  $url/leichte-sprache/"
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
    owner)
        # emergency: this admin becomes the owner of the website (when the owner is gone) — only on the server
        if [ -z "${2:-}" ]; then
            echo "usage: scripts/docker.sh owner \"Name der Admin-Person\"" >&2
            exit 1
        fi
        "${COMPOSE[@]}" exec -T core sh -c 'exec java -Dquarkus.http.host-enabled=false -Dquarkus.log.level=WARN -jar quarkus-run.jar owner "$1"' _ "$2"
        ;;
    setup-code)
        "${COMPOSE[@]}" logs --no-log-prefix core 2>&1 | grep -A1 "Einrichtungs-Code" | tail -1 | grep -oE '[A-Z0-9]{16}' || echo "kein Code — es gibt schon eine Admin-Person" >&2
        ;;
    db-password)
        # A new password: first in the database, then in the files, then core anew with it (a file mounted into a container keeps its old
        # content when replaced — so recreate). Not ready → the old one back in both places. PostgreSQL reads its file only at the first
        # start, so it needs no new start. Hex digits only, so the quotes in the SQL hold.
        alone_or_exit
        old=$(cat docker/secrets/db_password)
        new=$(random_secret 40)
        # the SQL through stdin, not as an argument: there the passwords would show in the process list of the host
        "${COMPOSE[@]}" up -d --wait db
        "${COMPOSE[@]}" exec -T db psql -U cayu -d cayu -v ON_ERROR_STOP=1 -q <<< "ALTER USER cayu PASSWORD '$new'"
        write_db_secret "$new"
        "${COMPOSE[@]}" up -d --no-build --force-recreate --no-deps core
        if wait_core_ready; then
            echo "Neues Datenbank-Passwort gilt, core läuft damit."
            exit 0
        fi
        echo "core wird mit dem neuen Passwort nicht bereit — zurück zum alten …" >&2
        "${COMPOSE[@]}" exec -T db psql -U cayu -d cayu -v ON_ERROR_STOP=1 -q <<< "ALTER USER cayu PASSWORD '$old'"
        write_db_secret "$old"
        "${COMPOSE[@]}" up -d --no-build --force-recreate --no-deps core
        wait_core_ready || true
        exit 1
        ;;
    backup)
        # Database (pg_dump, incl. accounts and passkeys) and media — not docker/.env and docker/secrets/: they hold the secrets, a new
        # server gets its own from install.sh. The website itself is generated again from the database.
        keep="${2:-}"
        # a number of at least 1: "backup 0" would delete them all, the one just made too
        if [ -n "$keep" ] && ! [[ $keep =~ ^[1-9][0-9]*$ ]]; then
            echo "Wie viele behalten? Eine Zahl ab 1, z. B. scripts/docker.sh backup 14" >&2
            exit 1
        fi
        alone_or_exit "$NIGHT_WAIT"
        mkdir -p backups
        chmod 700 backups
        # not in /tmp (RAM on Debian 13), see restore_data
        tmp=$(mktemp -d backups/.tmp.XXXXXX)
        trap 'rm -rf "$tmp"' EXIT
        "${COMPOSE[@]}" exec -T db pg_dump -U cayu -Fc cayu > "$tmp/db.dump"
        # through a one-off container: a backup also when core does not start (before an update that fixes it)
        "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint tar core -C /srv/media -cf - . > "$tmp/media.tar"
        git rev-parse --short HEAD > "$tmp/version" 2> /dev/null || echo unknown > "$tmp/version"
        file="${CAYU_BACKUP_FILE:-$(backup_name)}"
        tar -C "$tmp" -czf "$file" db.dump media.tar version
        chmod 600 "$file"
        # core warns when this is older than a day (Settings → State of the server, mail). Not fatal: during the update to the version that
        # has the folder, the backup is made while the one before still runs
        "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint touch core /srv/state/backup-done 2> /dev/null || echo "(core hat noch keinen Ordner /srv/state — ab der nächsten Sicherung)" >&2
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
        if backup_is_newer "$file"; then
            echo "Die Sicherung stammt von einer neueren Version als der hier — erst: scripts/docker.sh update" >&2
            exit 1
        fi
        confirmed "Alle jetzigen Inhalte, Medien und Zugänge von „${INSTANCE}“ werden durch die Sicherung ersetzt." "${3:-}" || exit 1
        alone_or_exit
        # the wrong file, or changes made since: the state of now stays as a backup too
        before=$(backup_name)
        echo "Der jetzige Stand wird vorher gesichert …"
        if ! CAYU_BACKUP_FILE="$before" "$SELF" backup; then
            echo "Der jetzige Stand ließ sich nicht sichern." >&2
            # a damaged database may be the very reason to restore: a person may go on, a script (--yes) not
            [ "${3:-}" != --yes ] || exit 1
            confirmed "Ohne diese Sicherung ist er danach weg." || exit 1
            before="keine"
        fi
        # media replaced; the published website is removed, core generates it from the restored database on start
        result=0
        restore_data "$file" || result=$?
        if [ "$result" = "$RESTORE_HALF" ]; then
            echo "Das Wiederherstellen ist mittendrin abgebrochen (Speicher voll?), core ist gestoppt — Grund beheben, dann noch einmal." >&2
            echo "Sicherung des Stands davor: $before" >&2
            exit 1
        elif [ "$result" != 0 ]; then
            echo "Die Sicherung $file ließ sich nicht einspielen (beschädigt?) — nichts geändert, der jetzige Stand läuft weiter." >&2
            exit 1
        fi
        "${COMPOSE[@]}" start core
        if ! wait_core_ready; then
            echo "Die Sicherung ist eingespielt, aber CaYu startet damit nicht. Sicherung des Stands davor: $before" >&2
            exit 1
        fi
        echo "Wiederhergestellt aus $file. Sicherung des Stands davor: $before"
        ;;
    down)
        "${COMPOSE[@]}" down
        ;;
    reset)
        confirmed "Alle Inhalte, Medien und Zugänge von „${INSTANCE}“ werden gelöscht. Sicherungen in backups/ bleiben." "${2:-}" || exit 1
        alone_or_exit
        # its domain out of the entrance too — the entrance would otherwise send it to nothing
        if [ "$(env_value CAYU_EDGE)" = yes ]; then
            edge_remove_site
        fi
        "${COMPOSE[@]}" down -v
        # several installations on one server: the image of this one goes with it (the one of "cayu" stays, as always)
        if [ "$INSTANCE" != cayu ]; then
            docker image rm "cayu/core:$CAYU_CORE_TAG" "cayu/core:$PREVIOUS_TAG" > /dev/null 2>&1 || true
        fi
        ;;
    *)
        echo "usage: scripts/docker.sh [up|update|demo|logs|setup-code|recovery|owner|admin-access|db-password|backup|restore|down|reset|fresh|edge]" >&2
        exit 1
        ;;
esac
