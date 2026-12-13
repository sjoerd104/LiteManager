package io.github.sjoerd104.litemanager.root

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * System state of apps that lives outside their own folders, read once per batch:
 * - which apps are exempt from battery optimization ("Unrestricted"; Swift Backup saves this too)
 * - how many Android Keystore keys each uid has. Those keys are locked to this phone's security
 *   chip, are deleted on uninstall and can't survive a clean flash, so an app that has them may
 *   ask to sign in again after a restore. LiteManager only counts them, to warn about that.
 */
data class SystemSnapshot(
    val batteryUnrestricted: Set<String>,
    /** uid → number of Keystore keys. */
    val keystoreKeys: Map<Int, Int>,
    /** ColorOS's allow/prohibit file, null on other skins. */
    val colorOsBatteryXml: String? = null,
) {
    /** ColorOS battery choice of [pkg] (Allowed / Smart / Restricted), null off ColorOS. */
    fun colorOsMode(pkg: String): String? = colorOsBatteryXml?.let { BackgroundControl.parseColorOsMode(it, pkg) }

    companion object {
        val EMPTY = SystemSnapshot(emptySet(), emptyMap())
    }
}

object AppState {

    private const val KEYSTORE_DB = "/data/misc/keystore/persistent.sqlite"

    /** Packages the user exempted from battery optimization, from `cmd deviceidle whitelist`. */
    fun parseUserWhitelist(lines: List<String>): Set<String> =
        lines.mapNotNull { line ->
            val parts = line.trim().split(',')
            if (parts.size >= 2 && parts[0] == "user") parts[1] else null
        }.toSet()

    suspend fun snapshot(context: Context): SystemSnapshot = SystemSnapshot(
        batteryUnrestricted = runCatching { parseUserWhitelist(Root.exec("cmd deviceidle whitelist").out) }.getOrDefault(emptySet()),
        keystoreKeys = runCatching { keystoreKeyCounts(context) }.getOrDefault(emptyMap()),
        colorOsBatteryXml = if (Rom.detect().isColorOS) {
            Root.exec("cat ${BackgroundControl.COLOROS_BATTERY_FILE}").takeIf { it.isSuccess }?.out?.joinToString("\n")
        } else {
            null
        },
    )

    /** Exempts [pkg] from battery optimization again (it applies to all users). */
    suspend fun setBatteryUnrestricted(pkg: String): CmdResult =
        Root.exec("cmd deviceidle whitelist +${Root.checkPackage(pkg)}")

    /** App keys per uid (keystore2 keeps app keys with domain 0 and the uid as namespace). */
    private suspend fun keystoreKeyCounts(context: Context): Map<Int, Int> = withContext(Dispatchers.IO) {
        val copy = copyForReading(context, KEYSTORE_DB) ?: return@withContext emptyMap()
        try {
            SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
                db.rawQuery("select namespace, count(*) from keyentry where domain = 0 group by namespace", null).use { c ->
                    buildMap { while (c.moveToNext()) put(c.getInt(0), c.getInt(1)) }
                }
            }
        } finally {
            copy.parentFile?.deleteRecursively()
        }
    }

    /**
     * Copies a root-only file into this app's cache, owned by this app and with its SELinux label,
     * so it can be opened normally. Returns the copy, or null when it couldn't be copied.
     */
    suspend fun copyForReading(context: Context, source: String): File? {
        val dir = File(context.cacheDir, "read-${System.nanoTime()}").apply { mkdirs() }
        val d = Backups.q(dir.path)
        val label = Root.exec("stat -c %C $d").out.firstOrNull()?.trim().orEmpty()
        val uid = context.applicationInfo.uid
        val target = File(dir, source.substringAfterLast('/'))
        val ok = label.isNotEmpty() && !label.contains("'") && Root.exec(
            "cp ${Backups.q(source)} $d/ && chown $uid:$uid $d/* && chmod 600 $d/* && chcon '$label' $d/*",
        ).isSuccess
        if (!ok) {
            if (!dir.deleteRecursively()) Root.exec("rm -rf $d")
            return null
        }
        return target
    }
}
