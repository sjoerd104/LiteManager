# Changelog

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
