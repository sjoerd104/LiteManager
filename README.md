# LiteManager

A lightweight, root-only app manager for Android 14 and newer.

LiteManager does a small set of things well, without the extras: no file manager,
no terminal, no code editor. It needs root (Magisk, KernelSU, KernelSU-Next or APatch).

## Features

### v0.1.0
- App list with search and filters (user / system / frozen)
- App details: version, package, UID, install paths
- Force stop, clear cache, clear data
- Freeze and unfreeze
- Uninstall, including system apps for the current user (can be restored)

### Planned
- **v0.2.0:** Permissions and app ops, one-tap "Block background"
  (background running, wakelocks, standby bucket, battery whitelist)
- **v0.3.0:** Running apps, wakelock overview, component blocking,
  APK install / extract / share
- **v0.4.0:** Backup and restore with data, logcat viewer

## Requirements
- Android 14 (API 34) or newer
- Root access

## Download
Get the latest APK from [Releases](../../releases).

## Building
```
./gradlew assembleDebug
```
Release builds are made by GitHub Actions when a `v*` tag is pushed.

## Credits
Inspired by [App Manager](https://github.com/MuntashirAkon/AppManager) by Muntashir Al-Islam.
LiteManager is written from scratch and shares no code with it.
Root access through [libsu](https://github.com/topjohnwu/libsu) by topjohnwu.

## License
GPL-3.0-or-later. See [LICENSE](LICENSE).

Made by @Sjoerd104
