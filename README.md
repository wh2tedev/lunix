# Lunix
Run an Ubuntu 24.04 ARM64 userspace on Android without root. This is not a virtual machine: it shares the Android kernel. License: GPL-3.0.

## Screenshots
<p>
<img src="docs/screenshots/home.jpg" width="200" alt="Home screen">
<img src="docs/screenshots/terminal.jpg" width="200" alt="Ubuntu terminal">
<img src="docs/screenshots/settings.jpg" width="200" alt="Settings">
</p>
<img src="docs/screenshots/landscape.jpg" width="620" alt="Home screen in landscape">

## Features
- Ubuntu 24.04 LTS and Debian 13 ARM64 with Bash and APT, no root
- Up to six concurrent sessions
- Touch cursor with gestures, custom cursor image, mouse support
- Customizable extra keys and color themes
- Background session, backup and restore, optional /sdcard sharing

## Requirements
An ARM64 device with Android 8.0 or later, 600 MB free to install, and internet access.

## Documentation
- [User guide](docs/USER_GUIDE.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Privacy](PRIVACY.md), [Credits](CREDITS.md), [Third-party notices](THIRD_PARTY_NOTICES.md), [Changelog](CHANGELOG.md)

## Build
Push to GitHub and download an artifact from Actions. Locally (Ubuntu, JDK 17, Android SDK 35 and NDK,
Gradle 8.9):

    bash scripts/pin-rootfs.sh
    bash scripts/fetch-proot.sh
    bash scripts/build-terminal.sh
    gradle assembleDebug

`scripts/proot.lock` pins the PRoot binaries. Termux may remove old packages; delete the lock to update.

## Release signing
    keytool -genkeypair -keystore lunix-release.keystore -alias lunix -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 lunix-release.keystore
Add repository secrets `KEYSTORE_B64` (that output) and `KEYSTORE_PASSWORD`. Keep an offline copy of
the key. Pushing a new `versionName` to `main` publishes its release automatically. See THIRD_PARTY_NOTICES.md.

## Limitations
- At most six sessions. Sessions end if Android kills the app.
- No desktop environment, kernel modules or systemd.
- CPU counters in /proc/stat are placeholders on devices that block it.
- 16 KB page support is untested on real hardware.

## License
GPL-3.0. See [LICENSE](LICENSE).
