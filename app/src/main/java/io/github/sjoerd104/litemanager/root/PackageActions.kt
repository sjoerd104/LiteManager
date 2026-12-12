package io.github.sjoerd104.litemanager.root

/**
 * Root package operations for user 0. Each returns the shell result so the
 * UI can show what went wrong.
 */
object PackageActions {

    suspend fun forceStop(pkg: String) =
        Root.exec("am force-stop --user 0 ${Root.checkPackage(pkg)}")

    /** Removes cache and code_cache in internal and external storage. App data stays. */
    suspend fun clearCache(pkg: String): CmdResult {
        val p = Root.checkPackage(pkg)
        return Root.exec(
            "rm -rf /data/user/0/$p/cache/* /data/user/0/$p/code_cache/* " +
                "/data/user_de/0/$p/cache/* /data/user_de/0/$p/code_cache/* " +
                "/data/media/0/Android/data/$p/cache/*; true",
        )
    }

    suspend fun clearData(pkg: String) =
        Root.exec("pm clear --user 0 ${Root.checkPackage(pkg)}")

    /** Freeze = disable for this user. The app disappears from the launcher and can't run. */
    suspend fun freeze(pkg: String) =
        Root.exec("pm disable-user --user 0 ${Root.checkPackage(pkg)}")

    suspend fun unfreeze(pkg: String) =
        Root.exec("pm enable --user 0 ${Root.checkPackage(pkg)}")

    /**
     * User apps are removed completely. System apps are removed for user 0 only,
     * the APK stays on /system so [restore] can bring them back.
     */
    suspend fun uninstall(pkg: String, isSystem: Boolean): CmdResult {
        val p = Root.checkPackage(pkg)
        return if (isSystem) {
            Root.exec("pm uninstall --user 0 $p")
        } else {
            Root.exec("pm uninstall $p")
        }
    }

    /** Re-installs a system app that was uninstalled for user 0. */
    suspend fun restore(pkg: String) =
        Root.exec("cmd package install-existing --user 0 ${Root.checkPackage(pkg)}")
}
