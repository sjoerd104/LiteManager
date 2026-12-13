package io.github.sjoerd104.litemanager.data

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import android.os.UserHandle
import android.os.storage.StorageManager
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Size of an app on internal storage. */
data class AppStorage(val appBytes: Long, val dataBytes: Long, val cacheBytes: Long) {
    val total get() = appBytes + dataBytes
}

/** Screen time and data use; null parts couldn't be read. */
data class AppUsageInfo(
    val storage: AppStorage?,
    val todayMs: Long?,
    val weekMs: Long?,
    val lastUsed: Long?,
    val wifi30d: Long?,
    val mobile30d: Long?,
)

/**
 * App size, screen time and data use through Android's own statistics (the numbers Settings
 * shows). They need "usage access", which LiteManager gives itself with root once.
 */
object AppUsage {
    private const val DAY = 24L * 60 * 60 * 1000

    /** Turns on usage access for LiteManager if needed. */
    suspend fun ensureAccess(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (hasAccess(context)) return@withContext true
        Root.exec("appops set --user 0 ${Root.checkPackage(context.packageName)} GET_USAGE_STATS allow")
        hasAccess(context)
    }

    @Suppress("DEPRECATION") // its replacement needs API 36; this one works on all supported versions
    private fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    fun storage(context: Context, pkg: String, user: Int = 0): AppStorage? = runCatching {
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, UserHandle.getUserHandleForUid(user * 100_000))
        AppStorage(s.appBytes, s.dataBytes, s.cacheBytes)
    }.getOrNull()

    /** Total size (app + data) of each package, for sorting the app list. */
    suspend fun sizes(context: Context, packages: List<String>): Map<String, Long> = withContext(Dispatchers.IO) {
        if (!ensureAccess(context)) return@withContext emptyMap()
        packages.mapNotNull { p -> storage(context, p)?.let { p to it.total } }.toMap()
    }

    suspend fun info(context: Context, pkg: String, uid: Int, user: Int): AppUsageInfo = withContext(Dispatchers.IO) {
        ensureAccess(context)
        val now = System.currentTimeMillis()
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val usm = context.getSystemService(UsageStatsManager::class.java)
        fun fg(start: Long) = runCatching { usm.queryAndAggregateUsageStats(start, now)[pkg] }.getOrNull()
        val today = fg(startOfDay)
        val week = fg(now - 7 * DAY)
        // Screen time is only kept for the user LiteManager runs as.
        val forMain = user == 0
        AppUsageInfo(
            storage = storage(context, pkg, user),
            todayMs = if (forMain) today?.totalTimeInForeground ?: 0L else null,
            weekMs = if (forMain) week?.totalTimeInForeground ?: 0L else null,
            lastUsed = if (forMain) week?.lastTimeUsed?.takeIf { it > 0 } else null,
            wifi30d = traffic(context, wifi = true, uid, now - 30 * DAY, now),
            mobile30d = traffic(context, wifi = false, uid, now - 30 * DAY, now),
        )
    }

    /** Bytes sent + received by [uid] on a network type, or null when Android won't say. */
    @Suppress("DEPRECATION") // TYPE_WIFI / TYPE_MOBILE are still what NetworkStatsManager takes.
    private fun traffic(context: Context, wifi: Boolean, uid: Int, start: Long, end: Long): Long? = runCatching {
        val type = if (wifi) ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_MOBILE
        val nsm = context.getSystemService(NetworkStatsManager::class.java)
        nsm.queryDetailsForUid(type, null, start, end, uid).use { stats ->
            var total = 0L
            val b = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                stats.getNextBucket(b)
                total += b.rxBytes + b.txBytes
            }
            total
        }
    }.getOrNull()
}
