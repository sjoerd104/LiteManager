package io.github.sjoerd104.litemanager.root

import android.content.Context
import java.io.File

/**
 * One-time move from the old app ID (`io.github.sjoerd104.litemanager`) to the new one
 * (`io.github.litemanager`).
 *
 * Android sees a new app ID as a different app, so the new install starts empty. On its first
 * start with root, this copies the old install's settings, the list of blocked apps (which the
 * boot receiver re-applies) and the wakelock history into the new app's own folder.
 * Returns true when something was copied; the app then has to restart, because settings and
 * preferences may already be loaded in memory.
 */
object Migration {

    private const val OLD_ID = "io.github.sjoerd104.litemanager"
    private const val NEW_ID = "io.github.litemanager"
    private const val MARKER = "migration_checked"

    /** Files inside the app's data folder that are worth carrying over. */
    val FILES = listOf(
        "shared_prefs/background_control.xml",
        "files/datastore/settings.preferences_pb",
        "files/wakelock_ledger.json",
    )

    /**
     * Old app IDs to look for, best match first: the same build kind (".debug" for test
     * builds) before the other one.
     */
    fun candidates(packageName: String): List<String> {
        if (!packageName.startsWith(NEW_ID)) return emptyList()
        val suffix = packageName.removePrefix(NEW_ID)
        return listOf(OLD_ID + suffix, "$OLD_ID.debug", OLD_ID).distinct()
    }

    /** Once per install: adopt blocks that exist on the phone but aren't in the saved lists. */
    suspend fun adoptOnce(context: Context) {
        val marker = File(context.noBackupFilesDir, "adopt_checked")
        if (marker.exists()) return
        runCatching { BackgroundControl.adoptCurrentState(context) }
        runCatching { marker.createNewFile() }
    }

    suspend fun runOnce(context: Context): Boolean {
        val marker = File(context.noBackupFilesDir, MARKER)
        if (marker.exists()) return false
        val copied = runCatching { copyFromOldApp(context) }.getOrDefault(false)
        runCatching { marker.createNewFile() }
        return copied
    }

    private suspend fun copyFromOldApp(context: Context): Boolean {
        val own = context.dataDir.absolutePath
        // Something of our own already exists: never overwrite it.
        if (FILES.any { File(own, it).exists() }) return false

        val old = candidates(context.packageName).firstOrNull { pkg ->
            Root.exec("[ -d /data/user/0/${Root.checkPackage(pkg)}/shared_prefs ]").isSuccess
        } ?: return false
        val from = "/data/user/0/$old"

        val uid = context.applicationInfo.uid
        // The label of our own folder, so the copied files get exactly the same one
        // (including this app's SELinux categories).
        val label = Root.exec("stat -c %C '$own'").out.firstOrNull()?.trim().orEmpty()
        if (label.isEmpty() || label.contains("'")) return false

        val script = buildString {
            append("n=0; ")
            for (file in FILES) {
                val dir = file.substringBeforeLast('/')
                append("if [ -f '$from/$file' ]; then ")
                append("mkdir -p '$own/$dir' && cp -f '$from/$file' '$own/$file' && n=\$((n+1)); fi; ")
            }
            append("chown -R $uid:$uid '$own/shared_prefs' '$own/files' 2>/dev/null; ")
            append("chcon -R '$label' '$own/shared_prefs' '$own/files' 2>/dev/null; ")
            append("echo \$n")
        }
        val copied = Root.exec(script).out.lastOrNull()?.trim()?.toIntOrNull() ?: 0
        return copied > 0
    }
}
