# Changelog

## v0.5.3
- Encrypted backups: Settings > Backups > Encrypt backups. APKs and app data of new backups are
  encrypted with the backup password (AES-256, streamed, so big apps work too). Restoring asks
  for the password when it isn't saved on the phone or when the backup was made with another
  one. Encrypted backups show an "Encrypted" badge. Older backups still restore as before
- Wakelocks: going back from an app's details shows the list straight away instead of reading
  everything again (the refresh button still does)
- Trackers (like App Manager): app details show which known trackers are in the app's code
  (Firebase Analytics, Facebook Ads, …; App Manager's list based on Exodus Privacy) and block
  their components with one tap. The Components tab marks tracker components and can filter them.
  Libraries Exodus hasn't confirmed as trackers (like Google Play Billing) are listed apart and
  never blocked, so in-app purchases keep working
- Components: tap an activity to open it (also hidden ones, with root) or add it to the home screen
- Storage and usage in app details: app, data and cache size, last used, Wi-Fi and mobile data
  of the last 30 days. Apps can be sorted by size
- System apps with updates: "Updates" button to go back to the version that came with the phone
- Batch results: a new result replaces the one still showing, and starting a new task closes it
- Settings > Tools: export your setup (settings and all blocks) to a file and import it again,
  for example after a clean flash
- Settings > Tools > Clear caches: clears the cache of all user apps, all system apps or both,
  and shows how much each frees first
- Apps: "Unused" filter: apps with an icon that weren't opened for 30+ days, longest unused first.
  New installs and a fresh flash (short usage history) don't count as unused, and an app whose
  clone is used doesn't either
- Wakelocks: the first tab is now called "Android" and says since when Android has been counting.
  Android (and some apps or system services) can start that count over at any time; it was
  wrongly called "Since unplug"
- Batch: Block trackers / Allow trackers for many selected apps at once (under Background)
- App details: scrolling back up no longer makes the Background, Storage and Trackers tiles
  shrink and grow (they kept loading again)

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
