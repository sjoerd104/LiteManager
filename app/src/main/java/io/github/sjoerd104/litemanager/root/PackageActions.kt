package io.github.sjoerd104.litemanager.root

/**
 * Root package operations. Most take a user id: 0 is the main user,
 * ColorOS app clones are users 997-999. Each returns the shell result so the
 * UI can show what went wrong.
 */
object PackageActions {

    /**
     * `am force-stop` in every user (main app and all clones), then checks that
     * no process of the app is left (main process and `pkg:xyz` sub-processes,
     * in any user). Leftovers get `kill -9`.
     * Note: the app's card stays in Recents; that's normal Android behaviour.
     */
    suspend fun forceStop(pkg: String): CmdResult {
        val p = Root.checkPackage(pkg)
        val stop = Root.exec("am force-stop --user all $p")
        if (!stop.isSuccess) return stop

        var left = pids(p)
        if (left.isEmpty()) return CmdResult(0, listOf("Stopped"), emptyList())

        val killed = left.size
        Root.exec("kill -9 ${left.joinToString(" ")}")
        left = pids(p)
        return if (left.isEmpty()) {
            CmdResult(0, listOf("Stopped (killed $killed leftover process${if (killed == 1) "" else "es"})"), emptyList())
        } else {
            CmdResult(1, emptyList(), listOf("Still running, pid ${left.joinToString(", ")}"))
        }
    }

    /**
     * Kills one process (SIGKILL). Only for app processes: the name must match the
     * package, so a stale PID that now belongs to something else is left alone.
     */
    suspend fun killProcess(pkg: String, pid: Int): CmdResult {
        val p = Root.checkPackage(pkg)
        val name = Root.exec("cat /proc/$pid/cmdline | tr '\\0' '\\n' | head -n1").out.firstOrNull().orEmpty()
        if (name != p && !name.startsWith("$p:")) {
            return CmdResult(0, listOf("Process $pid already gone"), emptyList())
        }
        val r = Root.exec("kill -9 $pid")
        return if (r.isSuccess) CmdResult(0, listOf("Killed $name"), emptyList()) else r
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
    suspend fun clearCache(pkg: String, user: Int = 0): CmdResult {
        val p = Root.checkPackage(pkg)
        return Root.exec(
            emptyScript(
                listOf("/data/user/$user/$p", "/data/user_de/$user/$p").flatMap { listOf("$it/cache", "$it/code_cache") } +
                    "/data/media/$user/Android/data/$p/cache",
            ),
        )
    }

    /**
     * Empties [dirs] (hidden files too) but keeps the folders; ones that don't exist are fine.
     * Each is tried twice, because a running app can write a file while its folder is being deleted.
     */
    fun emptyScript(dirs: List<String>): String =
        "( s=0; for d in ${dirs.joinToString(" ")}; do [ -d \"\$d\" ] || continue; " +
            "set -- \"\$d\"/* \"\$d\"/.[!.]* \"\$d\"/..?*; rm -rf \"\$@\" 2>/dev/null || rm -rf \"\$@\" || s=1; done; exit \$s )"

    suspend fun clearData(pkg: String, user: Int = 0) =
        Root.exec("pm clear --user $user ${Root.checkPackage(pkg)}")

    /** Freeze = disable for this user. The app disappears from the launcher and can't run. */
    suspend fun freeze(pkg: String, user: Int = 0) =
        Root.exec("pm disable-user --user $user ${Root.checkPackage(pkg)}")

    suspend fun unfreeze(pkg: String, user: Int = 0) =
        Root.exec("pm enable --user $user ${Root.checkPackage(pkg)}")

    /**
     * Main user: user apps are removed completely (clones too). System apps are
     * removed for user 0 only, the APK stays on /system so [restore] can bring them back.
     * Clone user: only that clone is removed.
     */
    suspend fun uninstall(pkg: String, isSystem: Boolean, user: Int = 0): CmdResult {
        val p = Root.checkPackage(pkg)
        return if (isSystem || user != 0) {
            Root.exec("pm uninstall --user $user $p")
        } else {
            Root.exec("pm uninstall $p")
        }
    }

    /** Re-installs a system app that was uninstalled for user 0. */
    /**
     * Removes the updates of a system app, so the version that came with the phone is used
     * again (like Settings > Uninstall updates; its data may be cleared). Falls back to a plain
     * `pm uninstall`, which does the same for an updated system app.
     */
    suspend fun uninstallUpdates(pkg: String): CmdResult {
        val p = Root.checkPackage(pkg)
        val r = Root.exec("pm uninstall-system-updates $p 2>&1")
        val failed = !r.isSuccess || r.out.any { it.contains("Failure") || it.contains("Error") || it.contains("Unknown") }
        return if (failed) Root.exec("pm uninstall $p") else r
    }

    suspend fun restore(pkg: String) =
        Root.exec("cmd package install-existing --user 0 ${Root.checkPackage(pkg)}")
}
