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
grep -F "$file" "$work/sums" | cut -d' ' -f1 > "$root/app/src/main/assets/rootfs.sha256"
test -s "$root/app/src/main/assets/rootfs.sha256"
