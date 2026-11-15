#!/usr/bin/env bash
# Fetches the backups of a server to this computer — so they are not lost with the server (gone, broken into, deleted by the provider).
# Takes only the ones not here yet (needs only ssh and tar); the server keeps its newest 14 (cron), here nothing is deleted. Runs on your own computer, not on the server:
#   scripts/fetch-backups.sh root@203.0.113.7                 → ~/CaYu-Sicherungen/203.0.113.7/
#   scripts/fetch-backups.sh root@203.0.113.7 /Volumes/Platte  → /Volumes/Platte/203.0.113.7/
#   CAYU_DIR=/srv/cayu scripts/fetch-backups.sh …              when CaYu is not in /opt/cayu on the server
# The backups hold the whole database (accounts, passkeys, form settings): the folder is only for you (700), each file too (600).
set -euo pipefail

server="${1:-}"
if [ -z "$server" ]; then
    echo "usage: scripts/fetch-backups.sh benutzer@server [ordner]" >&2
    exit 1
fi
remoteDir="${CAYU_DIR:-/opt/cayu}/backups"
target="${2:-$HOME/CaYu-Sicherungen}/${server#*@}"

mkdir -p "$target"
chmod 700 "$target"
# Only ssh and tar — rsync is not on every server (Debian has none by default). Which ones the server has: names only, letters and
# digits from docker.sh backup (cayu-20261115-120752.tar.gz), so safe to hand back to the shell over there
# no connection = stop with ssh's message (not "0 new"); no backup there yet = an empty list
remote=$(ssh "$server" "cd '$remoteDir' && { ls -1 cayu-*.tar.gz 2> /dev/null || true; }")
missing=()
for name in $remote; do
    case "$name" in
        # only names as docker.sh backup writes them — nothing else goes back into the command over there
        cayu-[0-9]*-[0-9]*.tar.gz) [ -f "$target/$name" ] || missing+=("$name") ;;
        *) echo "Übersprungen (unbekannter Name): $name" >&2 ;;
    esac
done
before=$(find "$target" -name 'cayu-*.tar.gz' | wc -l | tr -d ' ')
if [ ${#missing[@]} -gt 0 ]; then
    # a backup never changes after it is made — what is here stays as it is; in one connection, as a tar stream
    ssh "$server" "cd '$remoteDir' && tar -cf - ${missing[*]}" | tar -xf - -C "$target"
fi
find "$target" -name 'cayu-*.tar.gz' -exec chmod 600 {} +
after=$(find "$target" -name 'cayu-*.tar.gz' | wc -l | tr -d ' ')
newest=$(find "$target" -name 'cayu-*.tar.gz' | sort | tail -1)

echo "$((after - before)) neue Sicherung(en) geholt, jetzt $after in $target"
if [ -n "$newest" ]; then
    # a file that does not unpack is no backup — check the newest one
    if tar -tzf "$newest" > /dev/null 2>&1; then
        echo "Neueste: $(basename "$newest") ($(du -h "$newest" | cut -f1)) — lässt sich lesen."
    else
        echo "Achtung: $(basename "$newest") lässt sich nicht lesen — bitte auf dem Server prüfen." >&2
        exit 1
    fi
fi
