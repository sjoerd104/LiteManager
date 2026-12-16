# LiteManager

[![Latest release](https://img.shields.io/github/v/release/sjoerd104/LiteManager?label=release)](https://github.com/sjoerd104/LiteManager/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/sjoerd104/LiteManager/total)](https://github.com/sjoerd104/LiteManager/releases)
[![Android 14+](https://img.shields.io/badge/Android-14%2B-3DDC84?logo=android&logoColor=white)](#requirements)
[![License: GPL-3.0](https://img.shields.io/github/license/sjoerd104/LiteManager)](LICENSE)

![LiteManager](docs/images/banner.jpg)

A lightweight, root-only app manager for Android 14+.

LiteManager does a small set of things well, without the extras: no file manager,
no terminal, no code editor.

## Features
- **Apps**: search, filters (user / system / frozen / uninstalled / unused for 30+ days / blocked /
  bloatware by safety level) and
  sorting (name, last updated, install date, size), details, bloatware info from android-debloat-list
- **Actions**: force stop, clear cache or data, freeze, uninstall (system apps too, restorable),
  uninstall updates of system apps; for one app or many selected apps at once. Clear the cache
  of all apps in one go. Optimise apps (dexopt), one, selected or all
- **Background control**: block background running, wakelocks and syncing; block background
  data; block wake-ups from other apps. Set again after every reboot
- **App clones** (ColorOS app cloner or any extra Android user): blocks cover every clone;
  actions, permissions and app ops per copy
- **Permissions and app ops**: grant, revoke or set any op
- **Components**: block with the Intent Firewall (no changes to the app itself); open any
  activity or add it to the home screen
- **Trackers**: see which known trackers an app contains and block their components in one tap
- **Storage and usage**: app/data/cache size, last used, Wi-Fi and mobile data per app; sort by size
- **Export/import setup**: all settings and blocks to one file, e.g. for after a clean flash
- **Running apps and processes** with memory, force stop and kill
- **Wakelocks** while the screen is off, per app and per tag, plus kernel wakelocks, deep sleep % and the alarms that woke the phone: Android's own count, since last full charge or since reset
- **APK tools**: install .apk / .apks / .xapk / .apkm, extract, share
- **Backup & restore**: APK, data, optional external data and OBB, permissions, battery and
  background settings, device ID; batch backup and restore, to internal storage or any folder
- **Logins**: Android accounts backed up encrypted with a password, so they come back
  after a clean flash
- **Encrypted backups** (optional): APKs and data encrypted with the same password
- **Logcat viewer**: live log with filters and search; a Logs button per app
- **Updates**: optional check for a new release on GitHub each time it starts, installed with root
- Material 3 Expressive look: light / dark / AMOLED, Material You or accent colours. Made for
  one hand: no buttons in the top bar, pull down to refresh

No ads, no analytics, no trackers. Internet is only used for the update check.

![Screens: apps, app details, running, wakelocks, logcat, backups, settings](docs/images/gallery.png)

## Requirements
- Android 14 (API 34) or newer
- Root with Magisk, KernelSU, KernelSU-Next or APatch. Grant LiteManager root when it asks;
  on KernelSU (-Next) and APatch, allow it in the manager app
- Works on any skin; on ColorOS / OxygenOS / realme UI it also shows ColorOS's own battery
  setting per app and handles the app cloner's clones

## Download
Get the latest APK from [Releases](../../releases). LiteManager checks for new releases itself
(can be turned off in Settings), or add it to [Obtainium](https://github.com/ImranR98/Obtainium)
in one tap:

[![Add to Obtainium](https://img.shields.io/badge/Obtainium-Add%20LiteManager-6750A4)](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2Fsjoerd104%2FLiteManager)

Release APKs are signed with this certificate (SHA-256), so you can check that an APK is the real one:
```
EF:F8:0B:D8:F5:45:83:A3:23:73:6F:7C:79:49:DB:72:DC:41:68:0C:61:DF:D5:6A:E4:55:B5:81:2B:8D:0E:C8
```

## Reporting a problem
Open an [issue](../../issues/new) with:
- your phone, Android version and skin (e.g. OxygenOS 16, One UI 8, HyperOS 3)
- your root manager and its version
- what you did, what you expected and what happened
- if you can, a log: open Settings > Tools > Logcat (or the app's Logs button), do the thing
  again, then tap Share

## Building
Needs JDK 17 or newer.
```
./gradlew assembleDebug
```
Release builds are made by GitHub Actions when a `v*` tag is pushed (creating a release on
GitHub does that).

## Credits
Inspired by [App Manager](https://github.com/MuntashirAkon/AppManager) by Muntashir Al-Islam.
LiteManager is written from scratch and shares no code with it.
Tracker list from App Manager (GPL-3.0-or-later), based on [Exodus Privacy](https://exodus-privacy.eu.org);
refresh it with `python3 scripts/update_trackers.py /path/to/AppManager/app/src/main/res/values/trackers.xml`.
Root access through [libsu](https://github.com/topjohnwu/libsu) by topjohnwu.
Bloatware descriptions from [android-debloat-list](https://github.com/MuntashirAkon/android-debloat-list)
by Muntashir Al-Islam (AGPL-3.0-or-later, bundled as `app/src/main/assets/debloat.json`;
GPLv3 section 13 allows combining it with this GPLv3 app). Refresh it with
`python3 scripts/update_debloat_list.py /path/to/android-debloat-list`.

## License
GPL-3.0-or-later. See [LICENSE](LICENSE).
