#!/usr/bin/env bash
# Verifies Ubuntu's GPG signature at build time and embeds the trusted hash in the APK.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
url=https://cdimage.ubuntu.com/ubuntu-base/releases/24.04.4/release
file=ubuntu-base-24.04.4-base-arm64.tar.gz
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
curl -fsSL "$url/SHA256SUMS" -o "$work/sums"
curl -fsSL "$url/SHA256SUMS.gpg" -o "$work/sig"
gpgv --keyring /usr/share/keyrings/ubuntu-archive-keyring.gpg "$work/sig" "$work/sums"
mkdir -p "$root/app/src/main/assets"
grep -F "$file" "$work/sums" | cut -d' ' -f1 > "$root/app/src/main/assets/ubuntu-24.04.sha256"
test -s "$root/app/src/main/assets/ubuntu-24.04.sha256"

# Debian publishes no detached signature, so the file is pinned by commit and hash.
debian=https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/cf1f4a45447842b45e9952e0f018ae734a7341c7/trixie/slim/oci/blobs/rootfs.tar.gz
hash=bbeda6b4abb749f743f4547ef5a28070a14de8caef211daa5afb78d5b5fa21ba
curl -fsSL "$debian" -o "$work/debian.tar.gz"
echo "$hash  $work/debian.tar.gz" | sha256sum -c -
echo "$hash" > "$root/app/src/main/assets/debian-13.sha256"
