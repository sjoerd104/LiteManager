# LiteManager

A lightweight, root-only app manager for Android 14 and newer.

LiteManager does a small set of things well, without the extras: no file manager,
no terminal, no code editor. It needs root (Magisk, KernelSU, KernelSU-Next or APatch).

## Features

### v0.1.0
- App list with search and filters (user / system / frozen / uninstalled)
- App details: version, package, UID, install paths
- Force stop, clear cache, clear data
- Freeze and unfreeze
- Uninstall, including system apps for the current user (can be restored)

### v0.2.0
- **Block background**: one switch that stops background running, wakelocks
  and background syncing (app ops, restricted standby bucket, battery whitelist)
- **Block background data**: no internet in the background
- Permissions: grant or revoke runtime permissions
- App ops: set any op to allow / ignore / deny / default

### v0.3.0
- New UI (floating bar, grouped tiles, tabs, animations), themes and accent colours
- **Running apps** with memory per app and force stop
- **Wakelocks** per app: since unplug, since last full charge, or since reset
- **Component blocking** with the Intent Firewall (no changes to the app itself)
- **APK tools**: install .apk / .apks / .xapk / .apkm, extract, share

### v0.4.0
- **App clones** (ColorOS App cloner, or any extra Android user): background blocks cover
  the main app and every clone; actions, permissions and app ops per copy;
  clones shown in the app list and on the Running screen

- **Bloatware info**: a "Bloatware" badge in app details for apps on android-debloat-list;
  tap it for the rating, warnings and description
- **Block wake-ups from other apps**; collapsible process list

### v0.5.0
- **Backup & restore**: APK + data (optional external data and OBB), batch backup/restore,
  clones included, own folder or a picked one;
  plus logins (Android accounts) encrypted with a backup password, which also come back after a clean flash
- **Batch selection** in the app list
- **Logcat viewer**: live log with pause, level filter, search, tap a line to copy, share;
  each app has a Logs button that shows only its lines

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
Bloatware descriptions from [android-debloat-list](https://github.com/MuntashirAkon/android-debloat-list)
by Muntashir Al-Islam (AGPL-3.0-or-later, bundled as `app/src/main/assets/debloat.json`;
GPLv3 section 13 allows combining it with this GPLv3 app). Refresh it with
`python3 scripts/update_debloat_list.py /path/to/android-debloat-list`.

## License
GPL-3.0-or-later. See [LICENSE](LICENSE).

Made by @Sjoerd104
