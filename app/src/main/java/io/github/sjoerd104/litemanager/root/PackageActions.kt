package io.github.sjoerd104.litemanager.root

/**
 * Root package operations for user 0. Each returns the shell result so the
 * UI can show what went wrong.
 */
object PackageActions {

    /**
     * `am force-stop`, then checks that no process of the app is left
     * (main process and `pkg:xyz` sub-processes). Leftovers get `kill -9`.
     * Note: the app's card stays in Recents; that's normal Android behaviour.
     */
    suspend fun forceStop(pkg: String): CmdResult {
        val p = Root.checkPackage(pkg)
        val stop = Root.exec("am force-stop --user 0 $p")
        if (!stop.isSuccess) return stop

        var left = pids(p)
        if (left.isEmpty()) return CmdResult(0, listOf("Stopped"), emptyList())

        val killed = left.size
        Root.exec("kill -9 ${left.joinToString(" ")}")
        left = pids(p)
        return if (left.isEmpty()) {
            CmdResult(0, listOf("Stopped (killed $killed leftover process)"), emptyList())
        } else {
            CmdResult(1, emptyList(), listOf("Still running, pid ${left.joinToString(", ")}"))
        }
    }

    /** PIDs of every process named `pkg` or `pkg:something`. */
    private suspend fun pids(pkg: String): List<String> {
        val ps = Root.exec("sleep 0.3; ps -A -o PID=,NAME=")
        return ps.out.mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            val name = parts.getOrNull(1) ?: return@mapNotNull null
            if (name == pkg || name.startsWith("$pkg:")) parts[0] else null
        }
    }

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
