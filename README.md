# Lunix
Run an Ubuntu 24.04 ARM64 userspace on Android without root. This is not a virtual machine: it shares the Android kernel. License: GPL-3.0.

## Status: 0.6.0
0.2.0 installed Ubuntu and ran apt on a device. 0.6.0 is untested.

Android denies access to /proc/stat. Lunix binds a placeholder so tools such as htop can
start: CPU usage shown by them is NOT real (always zero).

## Build
Push to GitHub and download the `lunix-debug` artifact from Actions, or run
`bash scripts/fetch-proot.sh && gradle assembleDebug` (JDK 17, Android SDK 35, Gradle 8.9).

## Design
- PRoot (Termux build, GPL-2.0) runs from nativeLibraryDir with an external loader.
- Termux terminal-emulator and terminal-view 0.118.0 provide the PTY and rendering.
- The rootfs is checked against SHA256SUMS over HTTPS (GPG signature is not verified).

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
