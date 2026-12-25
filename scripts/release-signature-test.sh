#!/usr/bin/env bash
# Tries scripts/release-signature.sh with keys and versions made only for this, in a folder of its own (takes a second, needs no Docker):
# a rightly signed version is taken, everything someone could offer instead is not.
set -euo pipefail
cd "$(dirname "$0")/.."
. scripts/release-signature.sh

IMAGE="sha256:$(printf 'a%.0s' {1..64})"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failures=0

for name in release spare stranger; do
    ssh-keygen -q -t ed25519 -N '' -f "$work/$name"
done
# two known keys, as in scripts/release-keys
for name in release spare; do
    echo "$RELEASE_SIGNER namespaces=\"git\" $(cut -d' ' -f1,2 "$work/$name.pub")"
done > "$work/keys"

git init -q "$work/repo"
cd "$work/repo"
git config user.name Test
git config user.email test@example.org
git config gpg.format ssh
git commit -q --allow-empty --no-gpg-sign -m first
first=$(git rev-parse HEAD)

# sign KEY TAG TEXT
sign() {
    git -c user.signingkey="$work/$1" tag -s "$2" -m "$3"
}

# expect WHAT TAG RESULT — RESULT: what signed_release prints, "" = refused
expect() {
    local got
    got=$(signed_release "$2" "$work/keys" 2> "$work/message" || true)
    if [ "$got" = "$3" ]; then
        echo "  ✓ $1"
    else
        echo "  ✗ $1: erwartet „$3“, war „${got}“ ($(cat "$work/message"))" >&2
        failures=$((failures + 1))
    fi
}

# changed TAG NEW SED — the signed tag TAG with its text changed, stored as version NEW
changed() {
    git update-ref "refs/tags/$2" "$(git cat-file tag "$1" | sed "$3" | git hash-object -t tag -w --stdin)"
}

sign release v1.0.0 "CaYu CMS 1.0.0

Image: $IMAGE"
expect "richtig signiert, mit Image" v1.0.0 "$first $IMAGE"

sign spare v1.0.1 "CaYu CMS 1.0.1

Image: $IMAGE"
expect "mit dem Reserve-Schlüssel signiert" v1.0.1 "$first $IMAGE"

sign release v1.0.2 "CaYu CMS 1.0.2"
expect "signiert, ohne Image (Server baut selbst)" v1.0.2 "$first"

sign release v1.0.3 "CaYu CMS 1.0.3

Image: ${IMAGE%a}"
expect "Prüfsumme ein Zeichen zu kurz: kein Image" v1.0.3 "$first"

sign stranger v1.1.0 "CaYu CMS 1.1.0

Image: $IMAGE"
expect "fremder Schlüssel abgelehnt" v1.1.0 ""

git tag -a v1.1.1 -m "CaYu CMS 1.1.1"
expect "ohne Signatur abgelehnt" v1.1.1 ""

git tag v1.1.2
expect "nur ein Name für einen Commit abgelehnt" v1.1.2 ""

expect "Version, die es nicht gibt, abgelehnt" v9.9.9 ""

changed v1.0.0 v1.1.3 "s/^tag v1.0.0/tag v1.1.3/"
expect "Name nachträglich geändert abgelehnt" v1.1.3 ""

git update-ref refs/tags/v1.1.4 "$(git rev-parse refs/tags/v1.0.0)"
expect "alte Version unter neuem Namen abgelehnt" v1.1.4 ""

git commit -q --allow-empty --no-gpg-sign -m second
second=$(git rev-parse HEAD)
sign release v1.2.0 "CaYu CMS 1.2.0

Image: $IMAGE"
expect "zweite Version" v1.2.0 "$second $IMAGE"
changed v1.2.0 v1.2.0 "s/^object .*/object $first/"
expect "anderer Commit untergeschoben abgelehnt" v1.2.0 ""

sign release v1.3.0 "CaYu CMS 1.3.0

Image: $IMAGE"
changed v1.3.0 v1.3.0 "s/^Image: sha256:a/Image: sha256:b/"
expect "anderes Image untergeschoben abgelehnt" v1.3.0 ""

: > "$work/keys"
expect "ohne bekannten Schlüssel abgelehnt" v1.0.0 ""

if [ "$failures" -gt 0 ]; then
    echo "$failures Prüfungen fehlgeschlagen." >&2
    exit 1
fi
echo "Die Prüfung der Signatur hält."
