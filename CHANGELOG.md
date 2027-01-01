# Changelog

## v0.5.9

## v0.5.8
- Restore checks that the whole backup can be read before it changes anything, and puts the app's own data back when something still fails
- Skip unchanged apps also looks at logins, missing files and a changed backup password
- Importing a setup keeps backup encryption on; backups wait until you set the password
- Bloatware: uninstalling or freezing several apps shows the list's warnings, and the rating stays visible when sorted by size
- Wake-up alarms: counts stay right after a reboot, Android's daily reset or a failed reading
- Wakelocks and Running open the details of the clone you tapped
- Fixes: a failed backup can't take the previous one with it, folders that aren't LiteManager backups are never replaced, app details follow a changed backup location and ask before deleting a backup, another filter clears the selection and apps hidden by the search are pointed out before a batch, alarm wake-ups no longer counted for the wrong app, Stop right at the end of a task no longer blocks new ones, tapping the search box no longer scrolls the list to the top, uninstalling from app details goes back to the list, a backup fails instead of leaving out a folder it can't read, Stop shows what really happened, Clear cache says so when it fails, a failed block isn't shown as on, Share and Extract use the version installed now, no more "deny" for WAKE_LOCK

## v0.5.7
- App details: buttons in groups (app, storage, files, info) with thin lines between, Cache and Data next to each other
- Extract and Share show how far they are while copying; Share reuses an earlier extract or share of the same version, and Extract doesn't save it twice
- Block all trackers and force stop in Running show a spinner while working
- Fixes: split apps are saved as .apks again, not .apks.zip; a new message replaces the old one right away instead of waiting for it to go

## v0.5.6
- Optimise apps (dexopt): per app in app details (like Android at night, full, or undo), for selected apps, or all apps at once in Settings > Tools (keeps running with the screen off, screen stays on while LiteManager is open)
- Tasks that take a while show how long they've been running, can be stopped (bar or notification), and send a notification when they're done
- Wakelocks: deep sleep % with the screen off, an Apps / Kernel / Alarms switch (kernel wakelocks like Wi-Fi, Bluetooth and modem; alarms that woke the phone, per app), and how long apps together kept the phone awake; stuck counts (like AudioMix after a video) are marked and left out, and audio wakelocks are named
- Bloatware filter in Apps, by safety level (Safe to remove, Replace, Caution, Unsafe), to remove or freeze many at once
- Fixes: Block background no longer shows as off after opening a blocked app

## v0.5.5
- Permission overview (Settings > Tools): which apps may use location, camera, microphone and more, with a switch per app
- Blocked filter in Apps: every app you blocked something for, and what
- Backing up several apps can skip the ones that didn't change since their last backup
- Checks for updates each time it starts instead of once a day
- Fixes: What's new no longer closes by itself right after an update

## v0.5.4
- One-handed layout: no buttons in the top bar. Pull down to refresh, sort above the app list, select all in the bottom bar, Logcat controls at the bottom
- Install APK moved to Settings > Tools
- Wakelocks: easier to read tag list, tap a tag to copy it
- Smoother app details and Wakelocks
- Fixes: tidier What's new and update notes

## v0.5.3
- Encrypted backups (optional): APKs and data encrypted with your backup password
- Trackers: see which trackers an app contains and block them, per app or for many apps at once
- Storage and usage in app details (size, cache, last used, data use); sort apps by size
- "Unused" filter: apps you haven't opened for 30+ days
- Clear caches of all user and/or system apps (Settings > Tools)
- Export and import your setup, e.g. after a clean flash (Settings > Tools)
- Components: open any activity or add it to the home screen
- "Updates" button to uninstall updates of system apps
- Wakelocks: first tab is now "Android" and shows since when Android has been counting
- Fixes: smoother scrolling in app details, result messages replace each other, Wakelocks
  shows straight away when going back

## v0.5.2
- Wakelocks: tap an app's icon to open its details
- Updater: nothing is started when copying the download fails
- What's new: after an update, LiteManager shows once what changed in that version

## v0.5.1
- App icons are shown as rounded squares, so old-style icons with square corners (e.g. a white
  background) look like the rest
- Light theme while the phone is in dark mode: the status bar icons are dark now instead of
  white on white

## v0.5.0
First release.

- **Apps**: list with search and filters (user, system, frozen, uninstalled), app details with
  version, UID, SDK levels, dates and paths; bloatware info from android-debloat-list
- **Actions**: force stop, clear cache or data, freeze, uninstall (system apps for the current
  user too, restorable), per app or for many selected apps at once
- **Background control**: block background running (app ops, standby bucket, battery
  whitelist), background data, and wake-ups from other apps; set again after every reboot
- **App clones** (ColorOS app cloner or any extra user): blocks cover every clone; actions,
  permissions and app ops per copy
- **Permissions and app ops**: grant, revoke or set any op, with search
- **Components**: block activities, services and receivers with the Intent Firewall,
  providers with pm disable
- **Running apps and processes** with memory, force stop and kill
- **Wakelocks** per app: since unplug, since last full charge or since reset
- **APK tools**: install .apk / .apks / .xapk / .apkm, extract, share
- **Backup & restore**, like Swift Backup: APK, data, optional external data and OBB,
  permissions, battery and background settings, device ID (SSAID); clones included;
  batch backup and restore with a progress notification
- **Logins**: Android accounts in backups, encrypted with a backup password, so they also come
  back after a clean flash. Apps whose keys are locked to the phone get a "May need sign-in" badge
- **Logcat viewer**: live log with level filter, search, copy and share; a Logs button per app
- **Updates**: checks GitHub for a new release about once a day (can be turned off) and
  installs it with root after checking it's signed with the same key
- Themes: System / Light / Dark, AMOLED black, Material You or an accent colour
- Shows the last crash in Settings, to share it without logcat

Earlier versions (0.1–0.4) were test builds and weren't released; see the git history.
