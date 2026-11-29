#!/usr/bin/env bash
# Rebuilds Termux's libtermux.so with 16 KB page alignment.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$root/app/src/main/jniLibs/arm64-v8a"
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
curl -fsSL https://raw.githubusercontent.com/termux/termux-app/v0.118.0/terminal-emulator/src/main/jni/termux.c -o "$work/termux.c"
cc="${ANDROID_NDK_LATEST_HOME:-$ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"
mkdir -p "$out"
"$cc" -std=c11 -Os -fPIC -shared -Wl,-z,max-page-size=16384 "$work/termux.c" -o "$out/libtermux.so"
