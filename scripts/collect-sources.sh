#!/usr/bin/env bash
# Gathers source code and build recipes matching the binaries listed in proot.lock.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir "$work/sources"
git clone -q --filter=blob:none https://github.com/termux/termux-packages "$work/recipes"
recipe_info() { # prints: full version, source URL, source SHA-256
  ( set +eu; TERMUX_PKG_REVISION=; source "$1" >/dev/null 2>&1
    v=${TERMUX_PKG_VERSION#*:}; echo "$v${TERMUX_PKG_REVISION:+-$TERMUX_PKG_REVISION} ${TERMUX_PKG_SRCURL} ${TERMUX_PKG_SHA256}" )
}
while read -r pkg file _; do
  want=$(basename "$file"); want=${want#"${pkg}_"}; want=${want%_aarch64.deb}; want=${want#*:}
  found=
  cd "$work/recipes"
  for commit in $(git log -n 100 --format=%H -- "packages/$pkg/build.sh"); do
    git show "$commit:packages/$pkg/build.sh" > "$work/build.sh"
    read -r have url sum <<< "$(recipe_info "$work/build.sh")"
    if [ "$have" = "$want" ]; then found=$commit; break; fi
  done
  [ -n "$found" ] || { echo "No recipe for $pkg $want" >&2; exit 1; }
  git archive "$found" "packages/$pkg" | tar -x -C "$work/sources"
  curl -fsSL "$url" -o "$work/sources/$pkg-$want-$(basename "$url")"
  echo "$sum  $work/sources/$pkg-$want-$(basename "$url")" | sha256sum -c -
done < "$root/scripts/proot.lock"
curl -fsSL https://github.com/termux/termux-app/archive/refs/tags/v0.118.0.tar.gz -o "$work/sources/termux-app-0.118.0.tar.gz"
cp "$root/scripts/proot.lock" "$root/scripts/build-terminal.sh" "$work/sources/"
tar -czf "$root/lunix-third-party-sources.tar.gz" -C "$work" sources
