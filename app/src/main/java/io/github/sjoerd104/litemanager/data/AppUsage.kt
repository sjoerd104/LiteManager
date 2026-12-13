package io.github.sjoerd104.litemanager.data

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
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
    val total get() = appBytes + dataBytes + cacheBytes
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
        // dataBytes includes the cache; Settings shows them apart.
        AppStorage(s.appBytes, (s.dataBytes - s.cacheBytes).coerceAtLeast(0), s.cacheBytes)
    }.getOrNull()

    /** Total size (app + data + cache) of each package, for sorting the app list. */
    suspend fun sizes(context: Context, packages: List<String>): Map<String, Long> =
        storages(context, packages).mapValues { it.value.total }

    suspend fun storages(context: Context, packages: List<String>): Map<String, AppStorage> = withContext(Dispatchers.IO) {
        if (!ensureAccess(context)) return@withContext emptyMap()
        packages.mapNotNull { p -> storage(context, p)?.let { p to it } }.toMap()
    }

    suspend fun info(context: Context, pkg: String, uid: Int, user: Int): AppUsageInfo = withContext(Dispatchers.IO) {
        ensureAccess(context)
        val now = System.currentTimeMillis()
        val startOfDay = startOfDay()
        val usm = context.getSystemService(UsageStatsManager::class.java)
        // Screen time is only kept for the user LiteManager runs as.
        val forMain = user == 0
        // "Last 7 days" like Settings: today plus the 6 days before, from midnight (not 168 hours
        // back). Events are read from a day earlier, so a session already running at midnight
        // counts from midnight on.
        val weekStart = startOfDay - 6 * DAY
        val week = if (forMain) runCatching { foreground(usm, pkg, weekStart - DAY, now) }.getOrNull() else null
        AppUsageInfo(
            storage = storage(context, pkg, user),
            todayMs = week?.let { w -> w.sessions.sumOf { overlap(it, startOfDay, now) } },
            weekMs = week?.let { w -> w.sessions.sumOf { overlap(it, weekStart, now) } },
            lastUsed = week?.lastUsed,
            wifi30d = traffic(context, wifi = true, uid, now - 30 * DAY, now),
            mobile30d = traffic(context, wifi = false, uid, now - 30 * DAY, now),
        )
    }

    private class Foreground(val sessions: List<LongRange>, val lastUsed: Long?)

    /** Per app: screen time and when it was last used, for sorting and the Unused filter. */
    class ListUsage(val screenTime7d: Map<String, Long>, val lastUsed: Map<String, Long>, val launchable: Set<String>)

    suspend fun forList(context: Context): ListUsage = withContext(Dispatchers.IO) {
        ensureAccess(context)
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val weekStart = startOfDay() - 6 * DAY
        val all = runCatching { foregroundAll(usm, weekStart - DAY, now) }.getOrDefault(emptyMap())
        val screen = all.mapValues { (_, f) -> f.sessions.sumOf { overlap(it, weekStart, now) } }.filterValues { it > 0 }
        // Android keeps a yearly summary, so "last used" goes back far enough to call an app unused.
        val last = runCatching { usm.queryAndAggregateUsageStats(now - 365 * DAY, now) }.getOrNull().orEmpty()
            .mapValues { maxOf(it.value.lastTimeUsed, all[it.key]?.lastUsed ?: 0L) }
            .filterValues { it > 0 }
        val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val launchable = runCatching {
            context.packageManager.queryIntentActivities(launcher, android.content.pm.PackageManager.ResolveInfoFlags.of(0L))
                .map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())
        ListUsage(screen, last, launchable)
    }

    private fun startOfDay() = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun overlap(r: LongRange, start: Long, end: Long) = (minOf(r.last, end) - maxOf(r.first, start)).coerceAtLeast(0)

    /**
     * Time on screen, from Android's usage events (screens of the app shown / hidden), the way
     * Digital Wellbeing counts it. The summed-up statistics include whole days or weeks around
     * the asked period, so they come out far too high.
     */
    private fun foreground(usm: UsageStatsManager, pkg: String, start: Long, end: Long): Foreground =
        foregroundAll(usm, start, end, only = pkg)[pkg] ?: Foreground(emptyList(), null)

    /** Sessions per app (or only [only]) from the usage events. */
    private fun foregroundAll(usm: UsageStatsManager, start: Long, end: Long, only: String? = null): Map<String, Foreground> {
        class State {
            val shown = HashSet<String>()
            val sessions = ArrayList<LongRange>()
            var since = -1L
            var last: Long? = null
        }
        val states = HashMap<String, State>()
        val events = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            if (only != null && pkg != only) continue
            val type = e.eventType
            if (type != UsageEvents.Event.ACTIVITY_RESUMED && type != UsageEvents.Event.ACTIVITY_PAUSED &&
                type != UsageEvents.Event.ACTIVITY_STOPPED
            ) continue
            val st = states.getOrPut(pkg) { State() }
            val cls = e.className ?: ""
            if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                if (st.shown.isEmpty()) st.since = e.timeStamp
                st.shown += cls
            } else if (st.shown.remove(cls) && st.shown.isEmpty() && st.since >= 0) {
                st.sessions += st.since..e.timeStamp
                st.since = -1
            }
            st.last = e.timeStamp
        }
        return states.mapValues { (_, st) ->
            if (st.shown.isNotEmpty() && st.since >= 0) st.sessions += st.since..end // still on screen
            Foreground(st.sessions, st.last)
        }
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
