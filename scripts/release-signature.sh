# Is a version (git tag v0.3.0) really one of CaYu? Sourced by scripts/docker.sh (before a server takes it) and scripts/release.sh (after signing).
# The server gets code, tags and images from the same place; whoever takes that over could offer a version of their own. So the tag is signed
# with a key that never leaves the computer of the release, and names the image by its checksum. Read here with ssh-keygen, not "git verify-tag":
# works with every git, and the server needs no further tool. Tried out by scripts/release-signature-test.sh.

# the name the keys in scripts/release-keys stand for
RELEASE_SIGNER=cayu-release
# what ssh signs is bound to a purpose; git always takes this one for tags
SIGNATURE_PURPOSE=git

# signed_release v0.3.0 KEYS — prints "<commit> <checksum of the image>" of a version signed with one of the keys in the file KEYS (the checksum
# is missing if the tag names none); else says why not and returns 1. Commit and checksum come from the signed text, never from git's name of the tag.
signed_release() {
    local tag="$1" keys="$2" dir result=0
    dir=$(mktemp -d)
    read_signed_release "$tag" "$keys" "$dir" || result=$?
    rm -rf "$dir"
    return "$result"
}

read_signed_release() {
    local tag="$1" keys="$2" dir="$3" commit image
    if ! command -v ssh-keygen > /dev/null; then
        echo "ssh-keygen fehlt — ohne es lässt sich die Signatur von $tag nicht prüfen (Debian/Ubuntu: apt install openssh-client)." >&2
        return 1
    fi
    # a tag without a text of its own is only a name for a commit: nothing there to sign
    if ! git cat-file tag "refs/tags/$tag" > "$dir/tag" 2> /dev/null; then
        echo "Version $tag ist nicht signiert." >&2
        return 1
    fi
    # the signature is the end of the tag, everything before it is what was signed
    sed -n '/^-----BEGIN SSH SIGNATURE-----$/,$!p' "$dir/tag" > "$dir/text"
    sed -n '/^-----BEGIN SSH SIGNATURE-----$/,$p' "$dir/tag" > "$dir/signature"
    if [ ! -s "$dir/signature" ]; then
        echo "Version $tag ist nicht signiert." >&2
        return 1
    fi
    if ! ssh-keygen -Y verify -f "$keys" -I "$RELEASE_SIGNER" -n "$SIGNATURE_PURPOSE" -s "$dir/signature" < "$dir/text" > /dev/null 2>&1; then
        echo "Die Signatur von Version $tag ist falsch — sie stammt nicht von CaYu oder wurde verändert." >&2
        return 1
    fi
    # an older, really signed version under a new name would pass as new: the signed text holds its name (lines before the first empty one)
    if [ "$(sed -n '/^$/q;s/^tag //p' "$dir/text")" != "$tag" ] || [ "$(sed -n '/^$/q;s/^type //p' "$dir/text")" != commit ]; then
        echo "Die Signatur gehört nicht zu Version $tag, sondern zu einer anderen." >&2
        return 1
    fi
    commit=$(sed -n '/^$/q;s/^object //p' "$dir/text")
    # the line scripts/release.sh writes, 64 hex digits: ✓ Image: sha256:0f3a… ✗ Image: core:0.3.0
    image=$(sed -nE 's/^Image: (sha256:[0-9a-f]{64})$/\1/p' "$dir/text" | tail -1)
    echo "$commit${image:+ $image}"
}
