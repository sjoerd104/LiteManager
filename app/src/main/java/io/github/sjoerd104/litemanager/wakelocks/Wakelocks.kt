package io.github.sjoerd104.litemanager.wakelocks

/** Total time and count for one (uid, tag) wakelock. */
data class WakeStat(val ms: Long, val count: Int) {
    operator fun plus(o: WakeStat) = WakeStat(ms + o.ms, count + o.count)
    operator fun minus(o: WakeStat) = WakeStat((ms - o.ms).coerceAtLeast(0), (count - o.count).coerceAtLeast(0))
    val isZero get() = ms == 0L && count == 0
}

/** Key "uid|tag". */
typealias WakeMap = Map<String, WakeStat>

fun wakeKey(uid: Int, tag: String) = "$uid|$tag"

/** Pseudo uid for kernel wakelocks ("Kernel Wake lock" lines); their tag is the kernel's name. */
const val KERNEL_UID = -2

/** Pseudo uid for totals kept alongside the wakelocks (screen-off time on battery). */
const val TOTALS_UID = -3
/** Time on battery with the screen off, and the part of it the phone was awake (not in deep sleep). */
val SCREEN_OFF_KEY = wakeKey(TOTALS_UID, "screenOff")
val SCREEN_OFF_AWAKE_KEY = wakeKey(TOTALS_UID, "screenOffAwake")

/**
 * Pseudo uid for wake-up alarms: tag "<app uid>|<package>|<alarm tag>", count = times they went
 * off (also when the phone was already awake), ms = time spent handling them. Android counts
 * these since boot, not since its battery stats reset.
 */
const val ALARM_UID = -4

fun alarmKey(uid: Int, pkg: String, tag: String) = wakeKey(ALARM_UID, "$uid|$pkg|$tag")

/** (app uid, package, alarm tag) of an [alarmKey]. */
fun alarmParts(key: String): Triple<Int, String, String>? {
    val p = keyTag(key).split('|', limit = 3)
    if (p.size < 3) return null
    return Triple(p[0].toIntOrNull() ?: return null, p[1], p[2])
}

/** The kernel wakelock that stands for all app (userspace) wakelocks together. */
const val ALL_APPS_KERNEL_TAG = "PowerManagerService.WakeLocks"
fun keyUid(key: String): Int = key.substringBefore('|').toIntOrNull() ?: -1
fun keyTag(key: String): String = key.substringAfter('|')

/** What `dumpsys batterystats --charged` says right now. */
data class Snapshot(
    val time: Long,
    /** "Time on battery" since Android's counter last reset; goes down when Android resets its stats. */
    val timeOnBatteryMs: Long,
    val stats: WakeMap,
    /** When Android last started its count over ("Start clock time"); null if not shown. */
    val startedAt: Long? = null,
    /**
     * Pseudo uids this reading covers, also when it found nothing for them (no alarms yet is a
     * count of zero, not a missing count). Null: older readings, which only tell by their keys.
     */
    val read: Set<Int>? = null,
    /** Which start of Android the alarm counts belong to (they start over with it); null if unknown. */
    val boot: String? = null,
) {
    val covers: Set<Int> get() = read ?: stats.keys.map(::keyUid).filter { it < 0 }.toSet()
}

object WakelockParser {

    // "  Wake lock u0a399 AudioMix: 5m 57s 358ms (1 times) max=467510 actual=542934 realtime"
    // The tag may itself contain ": ", so the tag is matched lazily up to the last ": <duration> (".
    private val LINE = Regex("""^ {2}Wake lock (\S+) (.+?): ((?:\d+d )?(?:\d+h )?(?:\d+m )?(?:\d+s )?\d+ms) \((\d+) times\)""")
    // "  Kernel Wake lock qcom_rx_wakelock: 6m 24s 101ms (5379 times) realtime"
    private val KERNEL_LINE = Regex("""^ {2}Kernel Wake lock (.+?): ((?:\d+d )?(?:\d+h )?(?:\d+m )?(?:\d+s )?\d+ms) \((\d+) times\)""")
    // "  Time on battery screen off: 44m 42s 465ms (26.0%) realtime, 7m 38s 319ms (4.4%) uptime"
    private val SCREEN_OFF = Regex("""^\s*Time on battery screen off: (.+?) \(.*?\) realtime, (.+?) \(.*?\) uptime""")
    private val TIME_ON_BATTERY = Regex("""^\s*Time on battery: (.+?) \(""")
    private val START_CLOCK = Regex("""^\s*Start clock time: (\d{4})-(\d\d)-(\d\d)-(\d\d)-(\d\d)-(\d\d)""")
    private val PART = Regex("""(\d+)(ms|d|h|m|s)""")

    /** "4h 46m 49s 416ms" → milliseconds. */
    fun parseDuration(s: String): Long = PART.findAll(s).sumOf { m ->
        val n = m.groupValues[1].toLong()
        when (m.groupValues[2]) {
            "d" -> n * 86_400_000
            "h" -> n * 3_600_000
            "m" -> n * 60_000
            "s" -> n * 1_000
            else -> n
        }
    }

    /**
     * "u0a399" → 10399, "u0i36" (isolated) → 99036, "u0ai3" (isolated, app zygote) → 90003,
     * "1002" → 1002, "u10a5" → 1010005, "u10s1000" (system in another user) → 1001000.
     */
    fun parseUid(s: String): Int? {
        s.toIntOrNull()?.let { return it }
        val m = Regex("""^u(\d+)(ai|[ais])(\d+)$""").find(s) ?: return null
        val user = m.groupValues[1].toInt()
        val n = m.groupValues[3].toInt()
        val app = when (m.groupValues[2]) {
            "a" -> 10_000 + n
            "ai" -> 90_000 + n
            "s" -> n
            else -> 99_000 + n
        }
        return user * 100_000 + app
    }

    /**
     * Parses the "All partial wake locks:" lines (exactly two leading spaces) and
     * "Time on battery". Works on the full dump or on a grep of those lines.
     */
    fun parse(lines: List<String>, time: Long): Snapshot {
        var tob = 0L
        var started: Long? = null
        val stats = HashMap<String, WakeStat>()
        for (line in lines) {
            if (tob == 0L) TIME_ON_BATTERY.find(line)?.let { tob = parseDuration(it.groupValues[1]) }
            if (started == null) START_CLOCK.find(line)?.let { m ->
                val (y, mo, d, h, mi, s) = m.destructured
                started = java.util.Calendar.getInstance().apply {
                    set(y.toInt(), mo.toInt() - 1, d.toInt(), h.toInt(), mi.toInt(), s.toInt())
                    set(java.util.Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
            SCREEN_OFF.find(line)?.let { m ->
                stats[SCREEN_OFF_KEY] = WakeStat(parseDuration(m.groupValues[1]), 0)
                stats[SCREEN_OFF_AWAKE_KEY] = WakeStat(parseDuration(m.groupValues[2]), 0)
                continue
            }
            val k = KERNEL_LINE.find(line)
            if (k != null) {
                val key = wakeKey(KERNEL_UID, k.groupValues[1])
                val stat = WakeStat(parseDuration(k.groupValues[2]), k.groupValues[3].toInt())
                stats[key] = stats[key]?.plus(stat) ?: stat
                continue
            }
            val m = LINE.find(line) ?: continue
            val uid = parseUid(m.groupValues[1]) ?: continue
            val key = wakeKey(uid, m.groupValues[2])
            val stat = WakeStat(parseDuration(m.groupValues[3]), m.groupValues[4].toInt())
            stats[key] = stats[key]?.plus(stat) ?: stat
        }
        return Snapshot(time, tob, stats, started)
    }
}

/** One step in the history: what changed between two snapshots. */
data class LedgerEntry(
    val time: Long,
    val batteryLevel: Int,
    val plugged: Boolean,
    /** Battery was full (100% or "full" status) at this snapshot. */
    val full: Boolean,
    val delta: WakeMap,
)

/** Everything LiteManager remembers about wakelocks between app runs. */
data class Ledger(
    val last: Snapshot? = null,
    val entries: List<LedgerEntry> = emptyList(),
    /** When the user tapped Reset, 0 = never. */
    val resetAt: Long = 0,
) {
    companion object {
        const val KEEP_MS = 10L * 24 * 3600 * 1000
    }
}

object LedgerMath {

    /** Change from [old] to [new]. If Android reset its counters in between, everything in [new] is new. */
    fun delta(old: Snapshot?, new: Snapshot): WakeMap {
        if (old == null) return emptyMap()
        // Android started its battery stats over: everything in [new] is new (except alarms). The
        // time on battery alone doesn't show it once it has passed the old one again.
        val statsReset = new.timeOnBatteryMs < old.timeOnBatteryMs || (new.startedAt != null && new.startedAt > old.time)
        val restarted = old.boot != null && new.boot != null && old.boot != new.boot
        // Snapshots from before kernel wakelocks and screen-off totals were read have none:
        // the first one that has them is the starting point, not a change (else everything
        // since Android's reset would land in this one step).
        val oldPseudo = old.covers
        val out = HashMap<String, WakeStat>()
        for ((k, v) in new.stats) {
            val uid = keyUid(k)
            if (uid < 0 && uid !in oldPseudo) continue
            if (uid == ALARM_UID) {
                // Alarm counts have their own reset (reboot), not Android's battery stats one.
                val o = old.stats[k]
                val d = if (o == null || restarted || v.count < o.count) v else v - o
                if (!d.isZero) out[k] = d
                continue
            }
            val d = if (statsReset) v else v - (old.stats[k] ?: WakeStat(0, 0))
            if (!d.isZero) out[k] = d
        }
        return out
    }

    fun sum(maps: Sequence<WakeMap>): WakeMap {
        val out = HashMap<String, WakeStat>()
        for (m in maps) for ((k, v) in m) out[k] = out[k]?.plus(v) ?: v
        return out
    }

    /**
     * [new] as the starting point for the next reading. Alarm counts that are missing from it
     * keep their last known value, or the whole count since boot would be added again when they
     * are back: all of them when the alarms couldn't be read, or single ones in the same boot.
     */
    fun baseline(old: Snapshot?, new: Snapshot): Snapshot {
        if (old == null) return new
        val alarms = old.stats.filterKeys { keyUid(it) == ALARM_UID }
        return when {
            ALARM_UID !in new.covers ->
                new.copy(stats = new.stats + alarms, read = new.covers + old.covers.filter { it == ALARM_UID }, boot = old.boot)
            old.boot != null && old.boot == new.boot -> new.copy(stats = alarms + new.stats)
            else -> new
        }
    }

    /** Adds a snapshot to the ledger and drops entries older than [Ledger.KEEP_MS]. */
    fun tick(ledger: Ledger, snap: Snapshot, level: Int, plugged: Boolean, full: Boolean): Ledger {
        val entry = LedgerEntry(snap.time, level, plugged, full, delta(ledger.last, snap))
        val cutoff = snap.time - Ledger.KEEP_MS
        return ledger.copy(last = baseline(ledger.last, snap), entries = (ledger.entries + entry).filter { it.time >= cutoff })
    }

    /** Totals since [from]: saved steps after it plus the live change since the last snapshot. */
    fun since(ledger: Ledger, from: Long, now: Snapshot): WakeMap =
        sum(ledger.entries.asSequence().filter { it.time > from }.map { it.delta } + sequenceOf(delta(ledger.last, now)))

    /** Time of the last snapshot where the battery was full, or null when none is known. */
    fun lastFullCharge(ledger: Ledger): Long? = ledger.entries.lastOrNull { it.full }?.time
}

object StuckCounts {
    /** Slack before an app's count counts as impossible (rounding between the two readings). */
    private const val SLACK_MS = 60_000L

    /**
     * Keys of app wakelocks whose time in [stats] is longer than all app wakelocks together
     * held the phone awake in the same period (the kernel's [ALL_APPS_KERNEL_TAG]). That can't
     * be real: Android's count was left running, as happens with AudioMix after a video.
     * Empty when the kernel total isn't known.
     */
    fun find(stats: WakeMap): Set<String> {
        val all = stats[wakeKey(KERNEL_UID, ALL_APPS_KERNEL_TAG)]?.ms ?: return emptySet()
        return stats.filter { (k, v) -> keyUid(k) >= 0 && v.ms > all + SLACK_MS }.keys
    }
}

object AlarmStatsParser {
    // "  u0a123:com.google.android.gms +2s884ms running, 23 wakeups:"
    // While an alarm is being handled the line starts with "*ACTIVE* "; no time at all is a bare "0".
    private val APP = Regex("""^ {2}(?:\*ACTIVE\* )?(\S+?):(\S+) \+?(\S+) running, (\d+) wakeups:""")
    // "    +520ms 14 wakes 14 alarms, last -8m13s639ms:"
    private val STAT = Regex("""^ {4}(?:\*ACTIVE\* )?\+?(\S+) (\d+) wakes (\d+) alarms""")
    /** Any other line at the level of an app line: what follows isn't the previous app's. */
    private val OTHER_APP = Regex("""^ {2}\S""")
    // "      *walarm*:com.oplus.oidt.hourly_timer"
    private val TAG = Regex("""^ {6}(\S.*)$""")

    private val BOOT = Regex("""^@@boot (\S+ \d+)\s*$""")

    /** The "@@boot <boot id> <system_server pid>" line: changes whenever Android starts again. */
    fun boot(lines: List<String>): String? = lines.firstNotNullOfOrNull { BOOT.find(it)?.groupValues?.get(1) }

    /**
     * The "Alarm Stats:" part of `dumpsys alarm`: wake-up alarms per app and tag. Null when that
     * part isn't there (reading failed), empty when there were no such alarms yet.
     */
    fun parse(lines: List<String>): WakeMap? {
        val out = HashMap<String, WakeStat>()
        var inStats = false
        var app: Pair<Int, String>? = null
        var pending: WakeStat? = null
        for (line in lines) {
            if (line.startsWith("  Alarm Stats:")) {
                inStats = true
                continue
            }
            if (!inStats) continue
            if (line.isNotEmpty() && !line.startsWith("  ")) break
            val appMatch = APP.find(line)
            if (appMatch != null) {
                val uid = WakelockParser.parseUid(appMatch.groupValues[1])
                app = uid?.let { it to appMatch.groupValues[2] }
                pending = null
                continue
            }
            if (OTHER_APP.containsMatchIn(line)) {
                app = null
                pending = null
                continue
            }
            val statMatch = STAT.find(line)
            if (statMatch != null) {
                pending = WakeStat(WakelockParser.parseDuration(statMatch.groupValues[1]), statMatch.groupValues[2].toInt())
                continue
            }
            val t = TAG.find(line)
            val a = app
            val st = pending
            if (t != null && a != null && st != null) {
                if (st.count > 0) {
                    val key = alarmKey(a.first, a.second, t.groupValues[1].trim())
                    out[key] = out[key]?.plus(st) ?: st
                }
                pending = null
            }
        }
        return if (inStats) out else null
    }
}
