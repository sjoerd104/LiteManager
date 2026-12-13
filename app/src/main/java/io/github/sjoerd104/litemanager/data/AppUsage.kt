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

/** Size of an app on internal storage. */
data class AppStorage(val appBytes: Long, val dataBytes: Long, val cacheBytes: Long) {
    val total get() = appBytes + dataBytes + cacheBytes
}

/** Size, last use and data use; null parts couldn't be read. */
data class AppUsageInfo(
    val storage: AppStorage?,
    val lastUsed: Long?,
    val wifi30d: Long?,
    val mobile30d: Long?,
)

/**
 * App size, last use and data use through Android's own statistics (the numbers Settings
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
        val usm = context.getSystemService(UsageStatsManager::class.java)
        // Usage history is only kept for the user LiteManager runs as.
        val forMain = user == 0
        AppUsageInfo(
            storage = storage(context, pkg, user),
            lastUsed = if (forMain) lastUsedAll(usm, now, only = pkg).first[pkg] else null,
            wifi30d = traffic(context, wifi = true, uid, now - 30 * DAY, now),
            mobile30d = traffic(context, wifi = false, uid, now - 30 * DAY, now),
        )
    }

    private class Foreground(val sessions: List<LongRange>, val lastUsed: Long?)

    /**
     * Per app: when it was last used, and which apps have an icon. [historyStart] is how far
     * back Android's usage history goes (it starts over after a clean flash).
     */
    class ListUsage(val lastUsed: Map<String, Long>, val launchable: Set<String>, val historyStart: Long?)

    suspend fun forList(context: Context): ListUsage = withContext(Dispatchers.IO) {
        ensureAccess(context)
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val (last, historyStart) = lastUsedAll(usm, now)
        val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val launchable = runCatching {
            context.packageManager.queryIntentActivities(launcher, android.content.pm.PackageManager.ResolveInfoFlags.of(0L))
                .map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())
        ListUsage(last, launchable, historyStart)
    }

    /**
     * Last use of [packages] in any user, from `dumpsys usagestats` (root). Android only lets an
     * app read its own user's history, so this is how a clone that's used counts too.
     */
    suspend fun lastUsedAnyUser(packages: Collection<String>): Map<String, Long> = withContext(Dispatchers.IO) {
        val names = packages.filter { Regex("^[A-Za-z0-9_.]+$").matches(it) }
        if (names.isEmpty()) return@withContext emptyMap()
        val pattern = names.joinToString("|") { it.replace(".", "\\.") }
        val lines = Root.exec("dumpsys usagestats | grep -E 'package=($pattern) .*lastTimeUsed'").out
        parseLastUsed(lines)
    }

    private val DUMP_LINE = Regex("""package=(\S+) .*?lastTimeUsed="([^"]+)".*?lastTimeVisible="([^"]+)""")

    /** Newest lastTimeUsed / lastTimeVisible per package from `dumpsys usagestats` lines (local time). */
    fun parseLastUsed(lines: List<String>): Map<String, Long> {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        val out = HashMap<String, Long>()
        for (line in lines) {
            val m = DUMP_LINE.find(line) ?: continue
            val t = listOf(m.groupValues[2], m.groupValues[3]).mapNotNull { runCatching { fmt.parse(it)?.time }.getOrNull() }
                .maxOrNull() ?: continue
            if (t < 24L * 60 * 60 * 1000) continue // "1970-01-01": never
            out[m.groupValues[1]] = maxOf(out[m.groupValues[1]] ?: 0L, t)
        }
        return out
    }

    /** Last use per app from every usage summary Android keeps, plus how far back they go. */
    private fun lastUsedAll(usm: UsageStatsManager, now: Long, only: String? = null): Pair<Map<String, Long>, Long?> {
        val last = HashMap<String, Long>()
        fun note(pkg: String, t: Long) {
            if (t > 0 && t <= now) last[pkg] = maxOf(last[pkg] ?: 0L, t)
        }
        var historyStart: Long? = null
        // Days, weeks, months and years each on their own: the combined query skips some,
        // which made apps look unused that weren't.
        for (interval in listOf(UsageStatsManager.INTERVAL_DAILY, UsageStatsManager.INTERVAL_WEEKLY, UsageStatsManager.INTERVAL_MONTHLY, UsageStatsManager.INTERVAL_YEARLY)) {
            val list = runCatching { usm.queryUsageStats(interval, now - 2 * 365 * DAY, now) }.getOrNull().orEmpty()
            for (st in list) {
                if (st.firstTimeStamp > 0) historyStart = minOf(historyStart ?: st.firstTimeStamp, st.firstTimeStamp)
                if (only != null && st.packageName != only) continue
                note(st.packageName, st.lastTimeUsed)
                note(st.packageName, st.lastTimeVisible)
            }
        }
        // The last days from the detailed events too (most up to date).
        runCatching { foregroundAll(usm, now - 8 * DAY, now, only) }.getOrNull()?.forEach { (pkg, f) -> f.lastUsed?.let { note(pkg, it) } }
        return last to historyStart
    }



    /**
     * Time on screen, from Android's usage events (screens of the app shown / hidden), the way
     * Digital Wellbeing counts it. The summed-up statistics include whole days or weeks around
     * the asked period, so they come out far too high.
     */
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
