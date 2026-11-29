# Architecture
| File | Role |
|---|---|
| Distro.kt | Distribution description |
| Installer.kt | Download, verification, extraction, configuration |
| Runtime.kt | PRoot command line and environment |
| SessionService.kt | Foreground service and running session |
| Terminal.kt | Termux terminal callbacks |
| CursorLayer.kt | Gestures and mouse events |
| ExtraKeys.kt | Optional key row and its editor |
| Backup.kt | Archive export and restore |
| MainActivity.kt | Navigation and lifecycle |
| Home.kt, SettingsScreen.kt, About.kt, Prefs.kt, Diagnostics.kt, Welcome.kt | Interface and preferences |

PRoot is executed from `nativeLibraryDir` with an external loader, which satisfies Android's ban on
executing files from app data. The installer extracts into a staging directory and renames it on success.
A distribution is one entry in Distro.kt plus its pinned hash in scripts/pin-rootfs.sh. Sessions.kt holds the open sessions.
