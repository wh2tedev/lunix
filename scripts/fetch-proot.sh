#!/usr/bin/env bash
# Downloads PRoot and its libraries from the Termux repository into jniLibs.
set -euo pipefail
repo=https://packages.termux.dev/apt/termux-main
out="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/jniLibs/arm64-v8a"
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir -p "$out"; cd "$work"
lock="${out%/app/src/*}/scripts/proot.lock"
[ -f "$lock" ] && cp "$lock" used.lock || : > used.lock
curl -fsSL "$repo/dists/stable/main/binary-aarch64/Packages" -o Packages
for pkg in proot libtalloc libandroid-shmem; do
  read -r file sum < <(awk -v p="$pkg" 'BEGIN{RS="";FS="\n"} {n=f=s="";for(i=1;i<=NF;i++){split($i,a,": ");if(a[1]=="Package")n=a[2];if(a[1]=="Filename")f=a[2];if(a[1]=="SHA256")s=a[2]} if(n==p){print f,s;exit}}' Packages)
  # A committed lock entry overrides the latest version.
  pinned=$(awk -v p="$pkg" '$1==p{print $2,$3}' used.lock)
  if [ -n "$pinned" ]; then read -r file sum <<< "$pinned"; else echo "$pkg $file $sum" >> used.lock; fi
  curl -fsSL "$repo/$file" -o "$pkg.deb"
  echo "$sum  $pkg.deb" | sha256sum -c -
  mkdir "$pkg"; (cd "$pkg" && ar x "../$pkg.deb" && tar -xf data.tar.*)
done
usr=data/data/com.termux/files/usr
cp "proot/$usr/bin/proot" "$out/libproot.so"
cp "proot/$usr/libexec/proot/loader" "$out/libproot_loader.so"
cp -L "libtalloc/$usr/lib/libtalloc.so.2" "$out/libtalloc.so"
cp -L "libandroid-shmem/$usr/lib/libandroid-shmem.so" "$out/"
# Fail the build if any required library would be missing on the device.
for need in $(readelf -d "$out"/*.so | sed -n 's/.*(NEEDED).*\[\(.*\)\]/\1/p' | sort -u); do
  case "$need" in libc.so|libm.so|libdl.so|liblog.so) continue ;; libtalloc.so.2) need=libtalloc.so ;; esac
  [ -f "$out/$need" ] || { echo "Missing library: $need" >&2; exit 1; }
done
cp used.lock "$lock"
echo "PRoot binaries written to $out"
