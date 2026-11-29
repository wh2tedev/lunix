# Lunix
Run an Ubuntu 24.04 ARM64 userspace on Android without root. This is not a virtual machine: it shares the Android kernel. License: GPL-3.0.

## Features
Install Ubuntu, Bash and APT, touch cursor, custom cursor image, background session,
backup and restore, optional /sdcard sharing.

## Build
Push to GitHub and download an artifact from Actions. Locally (Ubuntu, JDK 17, Android SDK 35,
Gradle 8.9): `bash scripts/pin-rootfs.sh && bash scripts/fetch-proot.sh && gradle assembleDebug`.

Commit the `proot.lock` artifact as `scripts/proot.lock` to pin binaries. Termux may remove old
packages; delete the lock to update.

## Release signing
    keytool -genkeypair -keystore lunix-release.keystore -alias lunix -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 lunix-release.keystore
Add repository secrets `KEYSTORE_B64` (that output) and `KEYSTORE_PASSWORD`. Keep an offline copy of
the key. Pushing a tag such as `v0.8.0` publishes a release. See THIRD_PARTY_NOTICES.md.

## Design
- PRoot (Termux build, GPL-2.0) runs from nativeLibraryDir with an external loader.
- Termux terminal-emulator and terminal-view 0.118.0 provide the PTY and rendering.
- The build verifies Ubuntu's GPG signature; the app checks the download against that hash.

## Touch cursor
Drag to move, tap to click, tap twice to double-click, two-finger tap to right-click,
two-finger swipe to scroll, hold then move to drag. Clicks reach only programs that enable
terminal mouse tracking (htop, mc, vim with `:set mouse=a`). Back returns to the home screen.

## Not implemented yet
Moving the root filesystem to another location (shared storage lacks the symlink and
execute support it needs), latency and per-app battery measurements.

## Known risks
- The terminal native library may not load on devices with 16 KB memory pages.
- Android may still kill background sessions.
- The committed debug key is public; never use it for releases.

## Device test checklist
Install; interrupt an install and retry; `cat /etc/os-release`; `apt update && apt install -y nano`;
Unicode and colors; rotate; restart the app and confirm files persist.
