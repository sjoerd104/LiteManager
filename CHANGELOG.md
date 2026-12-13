# Changelog

## v0.5.0 (unreleased)
- New app ID: `io.github.litemanager` (test builds: `io.github.litemanager.debug`). This
  installs as a new app next to the old one; on first start it copies the old app's
  settings, blocked-apps list and wakelock history over, then the old app can be removed
- Backup & restore (Swift Backup style), new Backups tab:
  - APK (with splits) and app data by default; optional external data (Android/data) and OBB
  - App clones: their data is backed up too and restored into the same clone
  - One backup per app; a new one only replaces the old one once it finished
  - Back up from the app list (batch) or app details; restore or delete from the Backups tab
    (one or many) or app details; pick which parts to restore
  - Restore installs the app if it's missing or older, never downgrades, keeps the app's own
    folder owner and SELinux label, and grants the saved permissions again
  - Saved to Internal storage/LiteManager/Backups, or a folder you pick in Settings
- Back up asks what to include: APK and app data are ticked, external data and OBB are offered
  only when the selected apps have them
- Logins: an app's Android accounts (Settings > Accounts; e.g. the GitHub app keeps its login
  there) can be backed up, encrypted with a backup password (PBKDF2 + AES-256-GCM). Restore
  adds them back through Android's account service as the app itself, so they also come back
  after a clean flash or on another phone. Set the password in Settings > Backup password
  (kept on the phone with LiteManager's own Keystore key); after a clean flash you type it
  when restoring
- Backups also save whether the app is exempt from battery optimization ("Unrestricted") and set
  it again on restore, like Swift Backup
- Device ID (SSAID) per app, like Swift Backup: saved with the app data and written back when
  it differs (only after a clean flash; on the same phone Android gives the same one back).
  Needs a reboot before opening the app; the result has a Reboot button
- Logcat viewer (Settings > Tools > Logcat): live log with pause, level filter (All, Debug+,
  Info+, Warning+, Error+), search on tag or text, events and radio buffers on request; tap a
  line to copy it, share what's shown as a text file. App details have a Logs button that shows
  only that app's lines (clones too). Says so when no lines arrive (logging turned off)
- Batch results show per-app notes (logins restored, wrong password, device ID, …)
- After switching app ID or reinstalling LiteManager, apps that are still blocked are added to
  the saved lists again once, so their blocks keep being re-applied after reboots
- Backups also keep the "Run in background" setting (allow / ignore) and set it again. ColorOS's
  own Allow / Smart / Restrict choice isn't part of backups: nothing outside ColorOS can set it
- The ColorOS battery row in app details opens ColorOS's Allow / Smart / Restrict page for that app
- Bloatware badge lines up with the other badges again
- Going back is faster, and the leaving screen no longer catches taps: it shows a still picture
  of itself while it animates out, so a tap on the list right after going back works the first time
- Light mode: green and amber badges (Running, Frozen, Bloatware, …) have darker text
- Sign-in warning: apps that keep keys locked to the phone (Keystore) get a "May need sign-in"
  badge and a note when backing up and restoring, because those keys can't be in any backup
- Settings > About shows the last crash (if any) with Share and Delete, so crashes can be
  reported without logcat; CI also keeps the preview build's R8 mapping to read them
- Restoring an app that isn't installed explains which logins come back and that logins locked
  to the phone's security chip (Keystore) can't move with any backup
- Batches run in the background with a progress notification; the result shows wherever you are
- Batch bar: the six background on/off actions are grouped under one "Background" button
- Selected apps show a full check tile instead of a circle over the icon
- The search box stays at the top while scrolling (Apps and Backups)
- Smoother: new optimised "preview" build in CI (R8, not debuggable); LiteManager compiles
  itself ahead of time with root after each update; lighter list rows (cached icons show in
  the first frame, no per-row content animation); app details build the neighbouring tabs
  only after the open animation; the bloatware list is read at start-up

## v0.4.0 (unreleased)
- App clones: ColorOS app clones are separate Android users (997-999), so a block
  on the main app alone let the clones keep running
  - Block background and Block background data now cover the main app and every clone,
    also when they're set again after a reboot
  - App details: pick Main or a clone; freeze, clear cache/data, remove, permissions
    and app ops then act on that copy
  - Force stop stops the main app and all clones
  - App list and app details show how many clones an app has; Running shows clones separately
- Block wake-ups from other apps: new switch in Background. Other apps can't start or bind
  the app's services or send broadcasts straight to it; Android and the app itself still can.
  Set again after every reboot, so components added by an update are covered
- Batch selection: long-press an app in the list to start selecting, tap more apps, or select
  everything shown (handy with a filter or search). Then force stop, freeze, unfreeze, clear
  cache, block/allow background, background data or wake-ups, or uninstall them all at once.
  Uninstalling, and risky actions on system apps, ask first; LiteManager never acts on itself
- Bloatware: app details show a "Bloatware" badge for apps on android-debloat-list (the list
  App Manager uses); tap it for the rating (safe / replace / caution / unsafe), warnings,
  description, dependencies and links
- Processes in app details are collapsed by default; tap the header to show them
- Components: parts that the app itself leaves off in its manifest (e.g. WorkManager's) show
  as "Off by app" and no longer count as blocked; allowing a blocked one no longer forces
  such parts on
- Components: receivers note that the Intent Firewall only stops broadcasts sent to them by name
- Processes: app details show each running process (name, PID, memory) with a kill button
- Background: shows ColorOS's own battery choice for the app (Allowed / Smart / Restricted),
  only on ColorOS / OxygenOS; a restricted standby bucket set by ColorOS no longer shows as
  "partly blocked"
- Settings → About shows the detected system (ColorOS / OxygenOS, HyperOS, MIUI, One UI)
- Fix: opening Android System (package "android") or other one-word packages crashed the app
- Fix: allowing a component that was both disabled and blocked by LiteManager needed two taps
- Fix: components of very big apps (e.g. Google Play services) could show as empty
- Fix: an APK with another APK inside its assets was treated as a split bundle
- Fix: app details showed an old "Running" state and process list
- Fix: wakelocks of app clones showed as "UID 99710344" instead of the app name
- Fix: switching dark mode (or rotating) jumped back to the app list
- The action buttons in app details no longer swipe to the next tab when you scroll past the end
- Fix: blocking a second component unblocked the first one when another app's
  Intent Firewall file had no line break at the end
- Fix: messages on the Running, Apps and Wakelocks screens were hidden behind the floating bar

## v0.3.0 (unreleased)
- New UI, a mix of KernelPilot and App Manager: floating pill bar, grouped tiles,
  app rows with badges, app details with action buttons and swipeable tabs,
  smoother animations and predictive back
- Settings: System / Light / Dark theme, AMOLED black, dynamic colour or accent colour
- Running apps: processes and memory per app, force stop from the list
- Wakelocks: time and count per app, since unplug, since last full charge or since reset
- Components: block activities, services and receivers with the Intent Firewall,
  providers with pm disable
- APK tools: install .apk / .apks / .xapk / .apkm, extract to Downloads, share
- Background blocks are set again after every reboot
- Search in permissions and app ops
- Newer build tools (AGP 9.5, Kotlin 2.4, Material 3 1.5)

## v0.2.0 (unreleased)
- Block background: one switch for no background running, no wakelocks,
  restricted standby bucket and off the battery whitelist; turning it off undoes everything
- Block background data: separate switch (also stops push messages)
- Permissions screen: grant or revoke runtime permissions
- App ops screen: set any op to allow / ignore / deny / default
- Force stop checks that the app is really gone
- Try again on the root screen works without restarting the app
- Test builds can update each other (fixed debug key)

## v0.1.0 (unreleased)
- App list with search and filters: user, system, frozen, uninstalled
- App details: version, UID, SDK levels, install dates, paths
- Force stop, clear cache, clear data
- Freeze and unfreeze
- Uninstall user apps, uninstall system apps for the current user, restore them later
- Root through libsu (KernelSU, KernelSU-Next, Magisk, APatch)
