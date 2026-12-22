#!/usr/bin/env bash
# Builds the ready-made image of core for the commit here — for amd64 and arm64 — and puts it into the registry, named after the commit
# (codeberg.org/cayu-cms/core:<commit>). Servers then fetch it instead of building (scripts/docker.sh up/update, fetch_core_image).
#   scripts/release.sh          the commit here (must be pushed: a server only knows pushed commits)
#   scripts/release.sh 0.1.0    a release: the version in the image, a second name :0.1.0 and the git tag v0.1.0 (push it afterwards) — only
#                               with a part "## 0.1.0" in CHANGELOG.md and docs/en/CHANGELOG.md. The tag names the image by its checksum and
#                               is signed (scripts/release-signature.sh): asks for the password of the key ~/.ssh/cayu-release at the end
# Once before: docker login codeberg.org (user name + a token with the right "package: write", Codeberg → Settings → Applications).
# Another registry: CAYU_IMAGE_REGISTRY=registry.gitlab.com/… scripts/release.sh (on the servers the same value in docker/.env).
# Run again for the same commit, it builds on the newest base images (security fixes of Java and the system) — for servers on main. The
# others only take the image their signed version names: security fixes of Java reach them with a new fix version (0.1.0 → 0.1.1).
set -euo pipefail
cd "$(dirname "$0")/.."

REGISTRY=${CAYU_IMAGE_REGISTRY:-codeberg.org/cayu-cms}
# the processors of the servers: usual ones and ARM (Raspberry Pi, cheap ARM servers)
PLATFORMS=linux/amd64,linux/arm64
# a builder of its own: the default one of Docker cannot build for two processors at once
BUILDER=cayu-release
# the key a release is signed with (its public part in scripts/release-keys) — never in git, never on a server or in a CI
KEY=${CAYU_RELEASE_KEY:-$HOME/.ssh/cayu-release}
KEYS=scripts/release-keys
. scripts/release-signature.sh
version="${1:-}"

fail() {
    echo "$1" >&2
    exit 1
}

if [ -n "$version" ]; then
    # three numbers with dots (semver without extras): ✓ 0.1.0, 1.12.3 ✗ v0.1.0, 0.1, 0.1.0-rc1
    [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || fail "Version wie 0.1.0 angeben (drei Zahlen, ohne v)."
    for changelog in CHANGELOG.md docs/en/CHANGELOG.md; do
        grep -q "^## $version " "$changelog" || fail "$changelog hat keinen Abschnitt „## $version …“ — erst eintragen, was neu ist."
    done
    if git rev-parse -q --verify "refs/tags/v$version" > /dev/null; then
        fail "Version $version gibt es schon (Tag v$version)."
    fi
    # now, not after building for minutes: without a known key every server would refuse the version
    [ -f "$KEY.pub" ] || fail "Der Schlüssel zum Signieren fehlt: $KEY (project_md/update-strategie.md, „Signierte Versionen“)."
    grep -v '^#' "$KEYS" | grep -qF "$(cut -d' ' -f1,2 "$KEY.pub")" || fail "Der Schlüssel $KEY.pub steht nicht in $KEYS — kein Server würde die Version annehmen."
fi

[ -z "$(git status --porcelain)" ] || fail "Hier sind Dateien geändert (git status) — das Image hieße nach einem Commit, den es so nicht gibt."
revision=$(git rev-parse HEAD)
git fetch --quiet origin
# on any branch of origin (also without an upstream set here)
[ -n "$(git branch -r --contains HEAD)" ] || fail "Commit ${revision:0:8} ist noch nicht gepusht — erst pushen, dann das Image."

if ! docker buildx inspect "$BUILDER" > /dev/null 2>&1; then
    docker buildx create --name "$BUILDER" --driver docker-container > /dev/null
fi

tags=(-t "$REGISTRY/core:$revision")
if [ -n "$version" ]; then
    tags+=(-t "$REGISTRY/core:$version")
fi

# what the registry got: the checksum over the images of all processors
metadata=$(mktemp)
trap 'rm -f "$metadata"' EXIT
echo "Baue ${revision:0:8} für $PLATFORMS …"
docker buildx build --builder "$BUILDER" --platform "$PLATFORMS" --pull \
    -f docker/Dockerfile --build-arg CAYU_REVISION="$revision" --build-arg CAYU_VERSION="$version" \
    --metadata-file "$metadata" "${tags[@]}" --push .
echo "Fertig: $REGISTRY/core:$revision${version:+ (und :$version)} — Server laden es bei up/update statt zu bauen."
if [ -n "$version" ]; then
    # after the image: a server that sees the tag finds its image already there
    image=$(sed -nE 's/.*"containerimage.digest": *"(sha256:[0-9a-f]{64})".*/\1/p' "$metadata" | head -1)
    [ -n "$image" ] || fail "Die Prüfsumme des Images fehlt in der Antwort von Docker — kein Tag angelegt."
    git -c gpg.format=ssh -c user.signingkey="$KEY" tag -s "v$version" -m "CaYu CMS $version

Image: $image"
    # as a server will read it; a tag it would refuse must not be pushed
    if [ "$(signed_release "v$version" "$KEYS")" != "$revision $image" ]; then
        git tag -d "v$version" > /dev/null
        fail "Die Signatur lässt sich nicht prüfen — Tag wieder gelöscht."
    fi
    echo "Tag v$version angelegt und signiert — jetzt pushen (IntelliJ: Push mit „Push Tags“, oder git push origin v$version)."
fi
