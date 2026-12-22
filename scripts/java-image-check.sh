#!/usr/bin/env bash
# Does the newest version still stand on the newest Java image? A version is bound to its image (scripts/release-signature.sh), so security fixes of
# Java and the system reach the servers on channel release only with a new fix version (0.3.0 → 0.3.1). Every week by .github/workflows/weekly.yml.
#   scripts/java-image-check.sh     0 = nothing to do, 1 = a new fix version is due (or the images cannot be read)
# An image keeps the layers of the one it was built on, unchanged and first: if those of the Java image of today are not there, it is an older one.
set -euo pipefail
cd "$(dirname "$0")/.."

REGISTRY=${CAYU_IMAGE_REGISTRY:-codeberg.org/cayu-cms}
# the Java images of all processors are made together: one is enough to compare
PLATFORM=linux/amd64

# the layers of an image, one checksum per line — read from the registry, nothing is downloaded
layers() {
    docker buildx imagetools inspect "$1" --format "{{range (index .Image \"$PLATFORM\").RootFS.DiffIDs}}{{println .}}{{end}}" | sed '/^$/d'
}

# released versions only: ✓ v0.3.0 ✗ v0.3.0-rc1
tag=$(git tag -l 'v*' --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | head -1 || true)
if [ -z "$tag" ]; then
    echo "Hier gibt es keine Version (git fetch --tags?)." >&2
    exit 1
fi
version=${tag#v}
# the last FROM is what core runs on
java=$(sed -n 's/^FROM \(--platform=[^ ]* \)\{0,1\}\([^ ]*\).*/\2/p' docker/Dockerfile | tail -1)

java_layers=$(layers "$java")
version_layers=$(layers "$REGISTRY/core:$version")
if [ -z "$java_layers" ] || [ -z "$version_layers" ]; then
    echo "Die Images $java und $REGISTRY/core:$version lassen sich nicht vergleichen." >&2
    exit 1
fi
count=$(wc -l <<< "$java_layers")
if [ "$(head -n "$count" <<< "$version_layers")" = "$java_layers" ]; then
    echo "Version $version läuft auf dem neuesten Java-Image ($java) — nichts zu tun."
    exit 0
fi
echo "Es gibt ein neueres Java-Image ($java) als das in Version $version — Zeit für eine Korrektur-Version (scripts/release.sh)." >&2
exit 1
