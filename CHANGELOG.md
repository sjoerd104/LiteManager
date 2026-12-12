# Changelog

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
