#!/usr/bin/env bash
# Docker environment: PostgreSQL + core + Caddy → locally http://localhost:8480 (admin: /admin/)
# On a server first scripts/install.sh — afterwards the same commands work there.
#   scripts/docker.sh up      build core (inside Docker) and start (default)
#   scripts/docker.sh update  the newest version, safely: backup first, back to it if the new one is not ready (--no-pull: the code here)
#   scripts/docker.sh admin-access on|off   admin reachable from everywhere / only from private networks
#   scripts/docker.sh demo    fill with demo content (start first)
#   scripts/docker.sh logs    follow core's log
#   scripts/docker.sh setup-code   show the one-time code for creating the first admin
#   scripts/docker.sh recovery "Name"   emergency link for an admin (lost passkey) — only on the server
#   scripts/docker.sh db-password   a new random database password (back to the old one if core does not get ready with it)
#   scripts/docker.sh backup [N]   back up database + media to backups/ (keep only the newest N, if given)
#   scripts/docker.sh restore FILE  replace everything with a backup (asks first)
#   scripts/docker.sh down    stop (data stays)
#   scripts/docker.sh reset   stop and delete all data
#   scripts/docker.sh fresh   reset + up + demo (needed after a change of V1__init.sql until the first release)
set -euo pipefail
# absolute: "$0" is relative to the folder it was called from, which the cd below leaves
SELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
cd "$(dirname "$0")/.."
COMPOSE=(docker compose -f docker/docker-compose.yml)
# every build marks its image with the commit of the code (docker/Dockerfile, at the end) — update compares it with git
CAYU_REVISION=$(git rev-parse HEAD 2> /dev/null || echo unknown)
export CAYU_REVISION

# Local settings in docker/.env (not in git); the secrets go to docker/secrets/ (below). On a server scripts/install.sh writes both.
if [ ! -f docker/.env ]; then
    echo "CAYU_MAIL_MOCK=true" > docker/.env
    chmod 600 docker/.env
fi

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
        if docker volume inspect cayu_db > /dev/null 2>&1; then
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

# a value of docker/.env (written in single quotes by install.sh, without any inside)
env_value() {
    sed -n "s/^$1=//p" docker/.env | tail -1 | tr -d "'"
}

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

# The images CaYu runs on: PostgreSQL and Caddy (docker-compose.yml) and the bases core is built from (FROM in docker/Dockerfile).
# Docker never fetches a newer one by itself — without this the security fixes of PostgreSQL, Caddy, Java and the system in them
# would never arrive (secure-server.sh only updates the server itself).
images() {
    echo postgres:18
    echo caddy:2
    sed -n 's/^FROM \([^ ]*\).*/\1/p' docker/Dockerfile
}

image_ids() {
    local image
    for image in $(images); do
        docker image inspect -f '{{.Id}}' "$image" 2> /dev/null || echo none
    done
}

# Fetches the newest of each image — 0 if one of them changed (then an update is worth it even without new code), 1 if not
pull_images() {
    local before image
    before=$(image_ids)
    for image in $(images); do
        docker pull --quiet "$image" > /dev/null
    done
    [ "$before" != "$(image_ids)" ]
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

# Database and media from a backup, core stopped meanwhile. "keep-site": the published website stays (a way back after an update — the
# website from before is still there); otherwise it is removed and core makes it anew from the restored database.
restore_data() {
    local file="$1" site="${2:-}" tmp
    # next to the backups, not in /tmp: on Debian 13 that is a tmpfs in RAM, too small for the media of a small server
    mkdir -p backups
    tmp=$(mktemp -d backups/.tmp.XXXXXX)
    local removeSite='rm -f /srv/site/current'
    [ "$site" = keep-site ] && removeSite=true
    # each step checked by hand: called as "if ! restore_data", where bash ignores set -e
    local result=0
    tar -C "$tmp" -xzf "$file" db.dump media.tar \
        && "${COMPOSE[@]}" up -d db \
        && "${COMPOSE[@]}" stop core \
        && "${COMPOSE[@]}" exec -T db sh -c 'dropdb -U cayu --if-exists cayu && createdb -U cayu cayu' \
        && "${COMPOSE[@]}" exec -T db pg_restore -U cayu -d cayu --no-owner < "$tmp/db.dump" \
        && "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint sh core -c \
            "find /srv/media -mindepth 1 -delete && tar -C /srv/media -xf - && $removeSite" < "$tmp/media.tar" \
        || result=$?
    rm -rf "$tmp"
    return "$result"
}

case "${1:-up}" in
    up)
        # admin-gui and core are built inside Docker (docker/Dockerfile)
        before=$("${COMPOSE[@]}" ps -q core 2>/dev/null || true)
        # a build that fails must say so — else the old version keeps running and this said "läuft" all the same
        if ! "${COMPOSE[@]}" up -d --build; then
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
        url=$(sed -n 's/^CAYU_BASE_URL=//p' docker/.env | tr -d "'")
        echo "CaYu CMS läuft: ${url:-http://localhost:8480}"
        warn_admin_token
        ;;
    update)
        # A safe update (project_md/update-strategie.md): admin locked → backup → the new version built while the old one keeps running →
        # switched → ready (database, folders, website built)? Else back to the version before and to the backup, nothing lost.
        #   scripts/docker.sh update             the newest version (git)
        #   scripts/docker.sh update --no-pull   the code as it is here (scripts/update-test.sh, own changes)
        pull=yes
        [ "${2:-}" = --no-pull ] && pull=""
        old=$(git rev-parse HEAD)
        # the way back resets git to $old: changes made here by hand (e.g. the Caddyfile) would be lost without a word
        if [ -n "$pull" ] && [ -n "$(git status --porcelain --untracked-files=no)" ]; then
            echo "Hier sind Dateien von Hand geändert (git status) — erst sichern oder zurücknehmen, dann das Update." >&2
            exit 1
        fi
        # without an upstream (e.g. a copy for development, pushed by hand) git does not know where the new version comes from
        if [ -n "$pull" ] && ! git rev-parse --abbrev-ref '@{u}' > /dev/null 2>&1; then
            echo "Dieser Zweig ($(git branch --show-current)) holt von nirgends (kein Upstream) — entweder einmal:" >&2
            echo "  git branch -u origin/main" >&2
            echo "oder den Stand hier bauen: scripts/docker.sh update --no-pull" >&2
            exit 1
        fi
        if [ -n "$pull" ]; then
            git fetch --quiet
            echo "Hole die neuesten Images (Sicherheits-Updates von PostgreSQL, Caddy, Java) …"
            newImages=""
            pull_images && newImages=yes
            behind=""
            [ "$(running_revision)" != "$old" ] && behind=yes
            if [ "$old" = "$(git rev-parse '@{u}')" ]; then
                if [ -n "$behind" ]; then
                    echo "Der Code ist aktuell ($(git rev-parse --short HEAD)), läuft aber noch nicht (voriges Update abgebrochen?) — das Update baut ihn."
                elif [ -n "$newImages" ]; then
                    echo "Der Code ist aktuell, aber es gibt neue Images — das Update baut damit neu."
                else
                    echo "CaYu ist schon auf dem neuesten Stand ($(git rev-parse --short HEAD)), die Images auch."
                    warn_admin_token
                    exit 0
                fi
            else
                echo "Neu seit $(git rev-parse --short HEAD):"
                git log --oneline "HEAD..@{u}" | sed 's/^/  /'
            fi
        fi
        echo "Verwaltung gesperrt — Ansehen geht, Ändern erst nach dem Update."
        lock_admin
        trap unlock_admin EXIT
        saved=$("$SELF" backup | tail -1)
        echo "$saved"
        backup=${saved#Sicherung: }
        backup=${backup%% (*}
        # the image running now: the way back
        docker tag cayu/core:local cayu/core:previous
        # a fast-forward also when only the images are new (then nothing to merge)
        [ -n "$pull" ] && git merge --ff-only --quiet "@{u}"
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
        trap unlock_admin EXIT
        echo "Die neue Version wird gebaut — Website und Verwaltung laufen weiter …"
        if ! "${COMPOSE[@]}" build core; then
            # the old version still runs: only git goes back, else the next update would find nothing new
            [ -n "$pull" ] && git reset --hard --quiet "$old"
            echo "Die neue Version ließ sich nicht bauen — die vorige läuft weiter, nichts geändert. Sicherung: $backup" >&2
            exit 1
        fi
        # anew from now: the lock counts 30 minutes from its start, a slow build on a small server must not end it before the switch
        lock_admin
        if "${COMPOSE[@]}" up -d --no-build && "${COMPOSE[@]}" restart caddy >/dev/null && wait_core_ready; then
            unlock_admin
            trap - EXIT
            docker image prune -f --filter "label=org.opencontainers.image.title=cayu-core" >/dev/null
            forget_moved_secrets
            echo "Update fertig: $(git rev-parse --short HEAD) läuft, die Verwaltung ist wieder frei. Sicherung von vorher: $backup"
            warn_admin_token
            exit 0
        fi
        echo "Die neue Version ist nicht bereit — zurück zur vorigen und zur Sicherung $backup …" >&2
        [ -n "$pull" ] && git reset --hard --quiet "$old"
        docker tag cayu/core:previous cayu/core:local
        # anew for the way back too (it may take as long again)
        lock_admin || true
        # PostgreSQL and Caddy stay on the images just fetched: within the same major version (18, 2) they work with the data as before
        # the website from before is still there: it stays online the whole time
        # set -e would end the script here without the hint where the backup is
        if ! restore_data "$backup" keep-site; then
            echo "Die Sicherung ließ sich nicht zurückspielen — core ist gestoppt. Sicherung: $backup (scripts/docker.sh restore)." >&2
            exit 1
        fi
        if "${COMPOSE[@]}" up -d --no-build --force-recreate && "${COMPOSE[@]}" restart caddy >/dev/null && wait_core_ready; then
            unlock_admin
            trap - EXIT
            echo "Zurück auf $(git rev-parse --short "$old"): alles wie vor dem Update, die Verwaltung ist wieder frei. Sicherung: $backup" >&2
        else
            echo "Auch die vorige Version wird nicht bereit — die Sicherung von vorher ist $backup (scripts/docker.sh restore)." >&2
        fi
        exit 1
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
        url="http://localhost:${CAYU_HTTP_PORT:-8480}"
        wait_core_ready || exit 1
        basics='{"name": "Hausarztpraxis Dr. Muster", "street": "Lindenstraße 12", "postalCode": "12345", "city": "Musterstadt",
                 "phone": "+49 1234 56789", "email": "praxis@example.org"}'
        answer=$(curl -s -w '\n%{http_code}' -X POST -H "Authorization: Bearer $token" -H "Content-Type: application/json" \
            -d "$basics" "$url/api/admin/site-templates/demo/apply")
        status=${answer##*$'\n'}
        case "$status" in
            200) ;;
            409) echo "Die Website hat schon Seiten — die Demo braucht eine leere: scripts/docker.sh fresh (löscht alles)" >&2; exit 1 ;;
            *)   echo "Demo nicht angelegt (HTTP $status): ${answer%$'\n'*}" >&2; exit 1 ;;
        esac
        curl -sf -o /dev/null -X POST -H "Authorization: Bearer $token" "$url/api/admin/site-templates/launch"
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
    setup-code)
        "${COMPOSE[@]}" logs --no-log-prefix core 2>&1 | grep -A1 "Einrichtungs-Code" | tail -1 | grep -oE '[A-Z0-9]{16}' || echo "kein Code — es gibt schon eine Admin-Person" >&2
        ;;
    db-password)
        # A new password: first in the database, then in the files, then core anew with it (a file mounted into a container keeps its old
        # content when replaced — so recreate). Not ready → the old one back in both places. PostgreSQL reads its file only at the first
        # start, so it needs no new start. Hex digits only, so the quotes in the SQL hold.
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
        mkdir -p backups
        chmod 700 backups
        # not in /tmp (RAM on Debian 13), see restore_data
        tmp=$(mktemp -d backups/.tmp.XXXXXX)
        trap 'rm -rf "$tmp"' EXIT
        "${COMPOSE[@]}" exec -T db pg_dump -U cayu -Fc cayu > "$tmp/db.dump"
        # through a one-off container: a backup also when core does not start (before an update that fixes it)
        "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint tar core -C /srv/media -cf - . > "$tmp/media.tar"
        git rev-parse --short HEAD > "$tmp/version" 2> /dev/null || echo unknown > "$tmp/version"
        file="backups/cayu-$(date +%Y%m%d-%H%M%S).tar.gz"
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
        if [ "${3:-}" != "--yes" ]; then
            read -rp "Alle jetzigen Inhalte, Medien und Zugänge werden durch die Sicherung ersetzt. Weiter? (ja/nein) " answer
            [ "$answer" = "ja" ] || { echo "Abgebrochen."; exit 1; }
        fi
        # media replaced; the published website is removed, core generates it from the restored database on start
        restore_data "$file"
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
        echo "usage: scripts/docker.sh [up|update|demo|logs|setup-code|recovery|admin-access|db-password|backup|restore|down|reset|fresh]" >&2
        exit 1
        ;;
esac
