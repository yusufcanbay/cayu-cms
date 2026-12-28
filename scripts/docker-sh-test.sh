#!/usr/bin/env bash
# Tries scripts/docker.sh without Docker, in a folder of its own (takes seconds): "docker" and "crontab" are stand-ins that only write down what
# they were asked. What needs real containers is tried by scripts/update-from-release-test.sh.
set -euo pipefail
cd "$(dirname "$0")/.."
. scripts/release-signature.sh

# how update ends when the new version did not work (DID_NOT_WORK in docker.sh)
DID_NOT_WORK=3
source_dir=$PWD
work=$(cd "$(mktemp -d)" && pwd -P)
trap 'rm -rf "$work"' EXIT
failures=0

check() {
    if [ "$2" = "$3" ]; then
        echo "  ✓ $1"
    else
        echo "  ✗ $1: erwartet „$3“, war „$2“" >&2
        sed 's/^/      /' "$work/output" | tail -5 >&2
        failures=$((failures + 1))
    fi
}

# --- the stand-ins ---
mkdir "$work/bin"
cat > "$work/bin/docker" <<'STUB'
#!/usr/bin/env bash
echo "$*" >> "$STUB_DIR/docker.log"
if [ -n "${STUB_FAIL:-}" ] && [[ "$*" =~ $STUB_FAIL ]]; then exit 1; fi
case "$*" in
    *"ps -q core"*)                   echo core-container ;;
    *Health.Status*)                  echo healthy ;;
    *image.revision*)                 cat "$STUB_DIR/running" ;;
    *"cat /srv/state/update-wanted"*) cat "$STUB_DIR/wanted" 2> /dev/null ;;
    *"rm -f /srv/state/update-wanted"*) rm -f "$STUB_DIR/wanted" ;;
    *" -cf - ."*)                     tar -C "$STUB_DIR/bin" -cf - . ;;
    *pg_dump*)                        echo content ;;
    *" sh -c mkdir -p /srv/state/update "*) cat > /dev/null ;;
    *psql*)                           cat > /dev/null; echo 1 ;;
esac
STUB
cat > "$work/bin/crontab" <<'STUB'
#!/usr/bin/env bash
if [ "$1" = -l ]; then cat "$STUB_DIR/crontab"; else cat > "$STUB_DIR/crontab.new" && mv "$STUB_DIR/crontab.new" "$STUB_DIR/crontab"; fi
STUB
# waits for nothing; after pause number $STUB_HEAL origin answers again
cat > "$work/bin/sleep" <<'STUB'
#!/usr/bin/env bash
echo "$1" >> "$STUB_DIR/pauses"
if [ "$(wc -l < "$STUB_DIR/pauses" | tr -d ' ')" = "${STUB_HEAL:-}" ]; then git remote set-url origin "$STUB_DIR/origin"; fi
STUB
chmod +x "$work/bin/docker" "$work/bin/crontab" "$work/bin/sleep"
export STUB_DIR="$work" PATH="$work/bin:$PATH"

# --- an installation at v1.0.0, whose origin has the fix v1.0.1, signed with a key of its own ---
ssh-keygen -q -t ed25519 -N '' -f "$work/key"
git init -q "$work/origin"
cd "$work/origin"
git config user.name Test
git config user.email test@example.org
git config commit.gpgsign false
git config gpg.format ssh
git config user.signingkey "$work/key"
mkdir -p scripts docker docs/en
cp "$source_dir/scripts/docker.sh" "$source_dir/scripts/release-signature.sh" scripts/
cp "$source_dir/docker/Dockerfile" docker/
cp "$source_dir/.gitignore" .
echo "$RELEASE_SIGNER namespaces=\"git\" $(cut -d' ' -f1,2 "$work/key.pub")" > scripts/release-keys
echo "## 1.0.0" > CHANGELOG.md
cp CHANGELOG.md docs/en/
git add .
git commit -q -m first
git tag -s v1.0.0 -m "CaYu CMS 1.0.0"
git clone -q "$work/origin" "$work/cayu"
echo "## 1.0.1" > CHANGELOG.md
git commit -q -a -m fix
git tag -s v1.0.1 -m "CaYu CMS 1.0.1"
cd "$work/cayu"
git checkout -q --detach v1.0.0
printf '%s\n' "CAYU_MAIL_MOCK=true" "CAYU_CHANNEL='release'" > docker/.env

# run COMMAND … — its end in $result, what it said in the file output
run() {
    result=0
    scripts/docker.sh "$@" > "$work/output" 2>&1 < /dev/null || result=$?
}

# back to v1.0.0 as at the beginning
fresh_installation() {
    git checkout -q --force --detach v1.0.0
    git rev-parse HEAD > "$work/running"
    git remote set-url origin "$work/origin"
    rm -rf docker/update-failed docker/update-checked backups "$work/wanted"
    : > "$work/pauses"
    : > "$work/docker.log"
}

echo "Ein und aus im crontab …"
other="0 1 * * * something of another website"
echo "$other" > "$work/crontab"
for command in auto-update update-requests; do
    run "$command" on
    check "$command on klappt" "$result" 0
    check "$command steht im crontab" "$(grep -c "scripts/docker.sh" "$work/crontab")" 1
    run "$command" off
    check "$command off klappt" "$result" 0
    check "nur die fremde Zeile bleibt" "$(cat "$work/crontab")" "$other"
done

echo "Nächtliches Update …"
fresh_installation
echo "# by hand" >> docker/Dockerfile
run auto-update
check "von Hand geänderte Datei: nicht möglich" "$result" 1
check "… gilt nicht als fehlgeschlagen" "$(cat docker/update-failed 2> /dev/null)" ""
fresh_installation
STUB_FAIL=' build core$' run auto-update
check "lässt sich nicht bauen: fehlgeschlagen" "$result" "$DID_NOT_WORK"
check "… wird nachts nicht noch einmal versucht" "$(cat docker/update-failed 2> /dev/null)" v1.0.1
check "… und der Stand davor ist ausgecheckt" "$(git describe --tags)" v1.0.0
fresh_installation
STUB_FAIL=pg_dump run auto-update
check "ohne Sicherung kein Update" "$(git describe --tags)" v1.0.0
check "… gilt nicht als fehlgeschlagen" "$(cat docker/update-failed 2> /dev/null)" ""
fresh_installation
run auto-update
check "klappt" "$result" 0
check "die Fehlerkorrektur ist da" "$(git describe --tags)" v1.0.1
check "die Sicherung davor auch" "$(ls backups/cayu-*.tar.gz | wc -l | tr -d ' ')" 1

echo "Versionen nicht zu holen …"
# as when Codeberg does not answer
origin_away() { git remote set-url origin "$work/nowhere"; }
pauses() { wc -l < "$work/pauses" | tr -d ' '; }
fresh_installation
origin_away
STUB_HEAL=3 run auto-update
check "antwortet erst beim vierten Versuch: Update klappt" "$result $(git describe --tags) $(pauses)" "0 v1.0.1 3"
check "… und der Zeitpunkt steht da" "$(grep -cE '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$' docker/update-checked)" 1
fresh_installation
echo 2026-12-27T03:15:00Z > docker/update-checked
origin_away
run auto-update
check "antwortet nie: nach vier Versuchen Schluss" "$result $(git describe --tags) $(pauses)" "1 v1.0.0 3"
check "… gilt nicht als fehlgeschlagen" "$(cat docker/update-failed 2> /dev/null)" ""
check "… und der Zeitpunkt bleibt der alte" "$(cat docker/update-checked)" 2026-12-27T03:15:00Z
fresh_installation
echo v1.0.1 > "$work/wanted"
origin_away
run update-requested
check "Wunsch aus der Verwaltung: bleibt liegen" "$result $(cat "$work/wanted" 2> /dev/null)" "1 v1.0.1"
git remote set-url origin "$work/origin"
run update-requested
check "… und wird beim nächsten Nachsehen erfüllt" "$result $(git describe --tags) $(cat "$work/wanted" 2> /dev/null)" "0 v1.0.1 "

echo "Images nicht zu holen …"
fresh_installation
git checkout -q --force --detach v1.0.1
git rev-parse HEAD > "$work/running"
STUB_FAIL='^pull' run update
check "der Code ist aktuell: kein Fehler" "$result" 0
check "… aber es sagt nicht, die Images seien es auch" "$(grep -c "die Images auch" "$work/output")" 0
check "… sondern dass sie nicht zu holen waren" "$(grep -c "nicht zu holen" "$work/output")" 1
run update
check "geholt: die Images sind aktuell" "$(grep -c "die Images auch" "$work/output")" 1

echo "Zurückspielen und Löschen …"
fresh_installation
run backup
good=$(ls backups/cayu-*.tar.gz)
mv "$good" "$work/good.tar.gz"
: > "$work/docker.log"
# read out of the calls of docker: was the database of now dropped, was core stopped?
replaced() { grep -c "force cayu &&" "$work/docker.log" || true; }
STUB_FAIL='pg_restore -U cayu' run restore "$work/good.tar.gz" --yes
check "unvollständige Datenbank: abgelehnt, nichts ersetzt" "$result $(replaced) $(grep -c " stop core" "$work/docker.log")" "1 0 0"
check "… der jetzige Stand ist gesichert" "$(ls backups/cayu-*.tar.gz | wc -l | tr -d ' ')" 1
STUB_FAIL=pg_dump run restore "$work/good.tar.gz" --yes
check "jetziger Stand nicht zu sichern: nichts ersetzt" "$result $(replaced)" "1 0"
run restore "$work/good.tar.gz"
check "ohne Antwort: abgebrochen" "$result $(replaced)" "1 0"
# made by the version after this one
mkdir "$work/newer"
tar -C "$work/newer" -xzf "$work/good.tar.gz"
git rev-parse --short v1.0.1 > "$work/newer/version"
tar -C "$work/newer" -czf "$work/newer.tar.gz" db.dump media.tar version
run restore "$work/newer.tar.gz" --yes
check "Sicherung einer neueren Version: abgelehnt" "$result $(replaced)" "1 0"
run restore "$work/good.tar.gz" --yes
check "heile Sicherung: eingespielt" "$result $(replaced)" "0 1"
for command in reset fresh; do
    : > "$work/docker.log"
    run "$command"
    check "$command fragt erst" "$result $(grep -c "down -v" "$work/docker.log")" "1 0"
done
run reset --yes
check "reset --yes löscht" "$result $(grep -c "down -v" "$work/docker.log")" "0 1"

echo "Immer nur ein Vorgang …"
if command -v flock > /dev/null; then
    fresh_installation
    echo v1.0.1 > "$work/wanted"
    exec 8>> docker/command.lock
    flock -n 8
    for command in up update db-password; do
        run "$command"
        check "$command wartet nicht, sondern sagt es" "$result $(grep -c "anderer Vorgang" "$work/output")" "1 1"
    done
    run update-requested
    check "der Wunsch aus der Verwaltung bleibt liegen" "$result $(cat "$work/wanted")" "0 v1.0.1"
    flock -u 8
    exec 8>&-
    run update-requested
    check "danach wird er erfüllt" "$result $(git describe --tags)" "0 v1.0.1"
    check "… und ist weg" "$(cat "$work/wanted" 2> /dev/null)" ""
else
    echo "  – übersprungen: flock gibt es hier nicht (macOS)"
fi

if [ "$failures" -gt 0 ]; then
    echo "$failures Prüfungen fehlgeschlagen." >&2
    exit 1
fi
echo "docker.sh hält, was es sagt."
