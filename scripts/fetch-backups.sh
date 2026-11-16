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
    # only names exactly as docker.sh backup writes them — nothing else goes back into the command over there.
    # "cayu-20261115-120752.tar.gz" ✓, "cayu-1x-2.tar.gz" ✗, "cayu-20261115-120752.tar.gz;rm" ✗
    if [[ $name =~ ^cayu-[0-9]{8}-[0-9]{6}\.tar\.gz$ ]]; then
        [ -f "$target/$name" ] || missing+=("$name")
    else
        echo "Übersprungen (unbekannter Name): $name" >&2
    fi
done
before=$(find "$target" -maxdepth 1 -name 'cayu-*.tar.gz' | wc -l | tr -d ' ')
broken=0
if [ ${#missing[@]} -gt 0 ]; then
    # in one connection, as a tar stream — first into a folder of its own: a connection broken off leaves no half file under a backup's name
    # (it would never be fetched again), and a server broken into cannot overwrite the backups here with what it sends
    incoming=$(mktemp -d "$target/.incoming.XXXXXX")
    trap 'rm -rf "$incoming"' EXIT
    ssh "$server" "cd '$remoteDir' && tar -cf - ${missing[*]}" | tar -xf - -C "$incoming" || echo "Die Übertragung brach ab — nur vollständige Sicherungen werden behalten." >&2
    for name in "${missing[@]}"; do
        file="$incoming/$name"
        # a file that does not unpack is no backup: not kept, fetched again next time
        if [ -f "$file" ] && [ ! -L "$file" ] && tar -tzf "$file" > /dev/null 2>&1; then
            mv -n "$file" "$target/$name"
        else
            echo "Nicht vollständig, beim nächsten Mal noch einmal: $name" >&2
            broken=1
        fi
    done
    rm -rf "$incoming"
fi
find "$target" -maxdepth 1 -name 'cayu-*.tar.gz' -exec chmod 600 {} +
after=$(find "$target" -maxdepth 1 -name 'cayu-*.tar.gz' | wc -l | tr -d ' ')
newest=$(find "$target" -maxdepth 1 -name 'cayu-*.tar.gz' | sort | tail -1)

echo "$((after - before)) neue Sicherung(en) geholt, jetzt $after in $target"
if [ -n "$newest" ]; then
    # each new one was checked before it was kept
    echo "Neueste: $(basename "$newest") ($(du -h "$newest" | cut -f1)) — lässt sich lesen."
fi
exit "$broken"
