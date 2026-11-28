# Lunix
Run an Ubuntu 24.04 ARM64 userspace on Android without root. This is not a virtual machine: it shares the Android kernel. License: GPL-3.0.

## Status: 0.1.0, not yet compiled or tested on a device

## Build
Push to GitHub and download the `lunix-debug` artifact from Actions, or run
`bash scripts/fetch-proot.sh && gradle assembleDebug` (JDK 17, Android SDK 35, Gradle 8.9).

## Design
- PRoot (Termux build, GPL-2.0) runs from nativeLibraryDir with an external loader.
- Termux terminal-emulator and terminal-view 0.118.0 provide the PTY and rendering.
- The rootfs is checked against SHA256SUMS over HTTPS (GPG signature is not verified).

## Not implemented yet
Touch cursor and gestures, foreground service, stop/restart/reinstall controls, storage settings,
extra keys, download resume.

## Known risks
- The 0.118.0 native library may not load on devices with 16 KB memory pages.
- Closing the activity ends the session.
- PRoot binaries come from a rolling repository, so builds are not reproducible.

## Device test checklist
Install; interrupt an install and retry; `cat /etc/os-release`; `apt update && apt install -y nano`;
Unicode and colors; rotate; restart the app and confirm files persist.
