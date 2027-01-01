package io.github.sjoerd104.litemanager.wakelocks

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Reads live stats and keeps the ledger in a small JSON file. One writer at a time. */
object WakelockStore {

    private val lock = Mutex()
    private const val FILE = "wakelock_ledger.json"

    /** Only the lines we need, so the big dump never goes through the pipe. */
    private const val COMMAND = """dumpsys batterystats --charged | grep -E '^  (Time on battery:|Time on battery screen off:|Start clock time:|Wake lock |Kernel Wake lock )'"""

    /** Only the "Alarm Stats:" part of the alarm dump (wake-up alarms), and which boot it's from. */
    private const val ALARM_COMMAND =
        """echo "@@boot $(cat /proc/sys/kernel/random/boot_id) $(pidof system_server)"; dumpsys alarm | sed -n '/^  Alarm Stats:/,/^[^ ]/p'"""

    suspend fun readNow(): Snapshot? {
        val r = Root.exec(COMMAND)
        if (r.out.isEmpty()) return null
        val snap = WakelockParser.parse(r.out, System.currentTimeMillis())
        val out = Root.exec(ALARM_COMMAND).out
        val alarms = AlarmStatsParser.parse(out)
        return snap.copy(
            stats = snap.stats + alarms.orEmpty(),
            read = setOfNotNull(KERNEL_UID, TOTALS_UID, if (alarms == null) null else ALARM_UID),
            boot = AlarmStatsParser.boot(out),
        )
    }

    data class Battery(val level: Int, val plugged: Boolean, val full: Boolean)

    fun battery(context: Context): Battery {
        val i: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return Battery(pct, plugged, pct >= 100 || status == BatteryManager.BATTERY_STATUS_FULL)
    }

    suspend fun load(context: Context): Ledger = lock.withLock { read(context) }

    /** Takes a snapshot now and stores it. Returns the updated ledger and the snapshot. */
    suspend fun tick(context: Context): Pair<Ledger, Snapshot>? = lock.withLock {
        val snap = readNow() ?: return@withLock null
        val b = battery(context)
        val ledger = LedgerMath.tick(read(context), snap, b.level, b.plugged, b.full)
        write(context, ledger)
        ledger to snap
    }

    /** "Reset" in the UI: snapshot now and count from here. */
    suspend fun reset(context: Context): Pair<Ledger, Snapshot>? {
        val (ledger, snap) = tick(context) ?: return null
        val updated = ledger.copy(resetAt = snap.time)
        lock.withLock { write(context, updated) }
        return updated to snap
    }

    // ---- JSON ----

    private suspend fun read(context: Context): Ledger = withContext(Dispatchers.IO) {
        val f = File(context.filesDir, FILE)
        if (!f.exists()) return@withContext Ledger()
        runCatching { fromJson(JSONObject(f.readText())) }.getOrDefault(Ledger())
    }

    private suspend fun write(context: Context, ledger: Ledger) = withContext(Dispatchers.IO) {
        val f = File(context.filesDir, FILE)
        val tmp = File(context.filesDir, "$FILE.tmp")
        tmp.writeText(toJson(ledger).toString())
        tmp.renameTo(f)
    }

    private fun mapToJson(m: WakeMap) = JSONObject().apply {
        for ((k, v) in m) put(k, JSONArray().put(v.ms).put(v.count))
    }

    private fun mapFromJson(o: JSONObject?): WakeMap {
        if (o == null) return emptyMap()
        val out = HashMap<String, WakeStat>()
        for (k in o.keys()) {
            val a = o.getJSONArray(k)
            out[k] = WakeStat(a.getLong(0), a.getInt(1))
        }
        return out
    }

    internal fun toJson(l: Ledger) = JSONObject().apply {
        l.last?.let {
            put(
                "last",
                JSONObject().put("t", it.time).put("tob", it.timeOnBatteryMs).put("s", mapToJson(it.stats))
                    .putOpt("read", it.read?.let(::JSONArray)).putOpt("boot", it.boot),
            )
        }
        put("resetAt", l.resetAt)
        put("entries", JSONArray().apply {
            for (e in l.entries) {
                put(
                    JSONObject().put("t", e.time).put("lvl", e.batteryLevel).put("plug", e.plugged)
                        .put("full", e.full).put("d", mapToJson(e.delta)),
                )
            }
        })
    }

    internal fun fromJson(o: JSONObject): Ledger {
        val last = o.optJSONObject("last")?.let {
            Snapshot(
                it.getLong("t"), it.getLong("tob"), mapFromJson(it.optJSONObject("s")),
                read = it.optJSONArray("read")?.let { a -> (0 until a.length()).map(a::getInt).toSet() },
                boot = it.optString("boot").ifEmpty { null },
            )
        }
        val arr = o.optJSONArray("entries") ?: JSONArray()
        val entries = (0 until arr.length()).map { i ->
            val e = arr.getJSONObject(i)
            LedgerEntry(e.getLong("t"), e.optInt("lvl", -1), e.optBoolean("plug"), e.optBoolean("full"), mapFromJson(e.optJSONObject("d")))
        }
        return Ledger(last, entries, o.optLong("resetAt", 0))
    }
}
