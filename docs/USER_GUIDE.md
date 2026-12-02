# User guide
## Install
Tap **Install Ubuntu** and keep the app in recent apps until it finishes.

## Distributions and sessions
Choose Ubuntu or Debian on the home screen. Each has its own files. **New session** opens another shell.
In the terminal, volume up + N or the optional ⇄ key switches sessions. Backups and deletion apply to the
selected distribution.

## Cursor gestures
| Gesture | Action |
|---|---|
| Drag | Move, with acceleration |
| Tap, tap twice | Click, double click |
| Tap, then drag | Drag; selects text in Bash |
| Two-finger tap | Right click: menu in Bash, sent to mouse-aware programs |
| Two-finger swipe | Scroll, with momentum |
| Three-finger tap | Middle click: pastes the selected text |
| Four-finger tap | Show or hide the keyboard |

In Bash, double tap selects a word and a triple tap a line. Programs with mouse support, such as
htop or Neovim, receive the clicks instead. Hover motion without a button is not reported.

## Keyboard
Tap the terminal to open it. Back returns to the home screen. Optional volume shortcuts: down is Ctrl;
up with E, T, W, A, S, D sends Esc, Tab and arrows. Extra keys are set up in Settings.

## Updates
Settings > About Lunix > Check for updates. Allow Lunix to install apps when asked, then confirm in
Android's installer. Open sessions close. Only releases signed with the same key can be installed.

## Backup
Settings > Storage > Back up. Restoring replaces the current system. Uninstalling Lunix erases Ubuntu,
so back up first. Only restore archives you created.

## Phone files
Enable sharing in Settings > Storage (Android 11+), then restart the session. Files appear in `/sdcard`.
Deleting there deletes real files.

## Troubleshooting
- `apt` errors: check the connection, then restart the session to refresh DNS.
- Session ends in the background: exclude Lunix from battery optimization.
