#!/usr/bin/env bash
# Builds the ready-made image of core for the commit here — for amd64 and arm64 — and puts it into the registry, named after the commit
# (codeberg.org/cayu-cms/core:<commit>). Servers then fetch it instead of building (scripts/docker.sh up/update, fetch_core_image).
#   scripts/release.sh          the commit here (must be pushed: a server only knows pushed commits)
#   scripts/release.sh 0.1.0    the same, with a version as a second name
# Once before: docker login codeberg.org (user name + a token with the right "package: write", Codeberg → Settings → Applications).
# Another registry: CAYU_IMAGE_REGISTRY=registry.gitlab.com/… scripts/release.sh (on the servers the same value in docker/.env).
# Run again for the same commit, it builds on the newest base images (security fixes of Java and the system) — servers get it at their
# next update.
set -euo pipefail
cd "$(dirname "$0")/.."

REGISTRY=${CAYU_IMAGE_REGISTRY:-codeberg.org/cayu-cms}
# the processors of the servers: usual ones and ARM (Raspberry Pi, cheap ARM servers)
PLATFORMS=linux/amd64,linux/arm64
# a builder of its own: the default one of Docker cannot build for two processors at once
BUILDER=cayu-release
version="${1:-}"

fail() {
    echo "$1" >&2
    exit 1
}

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

echo "Baue ${revision:0:8} für $PLATFORMS …"
docker buildx build --builder "$BUILDER" --platform "$PLATFORMS" --pull \
    -f docker/Dockerfile --build-arg CAYU_REVISION="$revision" \
    "${tags[@]}" --push .
echo "Fertig: $REGISTRY/core:$revision${version:+ (und :$version)} — Server laden es bei up/update statt zu bauen."
