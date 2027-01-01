package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.Dexopt
import io.github.sjoerd104.litemanager.wakelocks.ALL_APPS_KERNEL_TAG
import io.github.sjoerd104.litemanager.wakelocks.KERNEL_UID
import io.github.sjoerd104.litemanager.wakelocks.LedgerMath
import io.github.sjoerd104.litemanager.wakelocks.Snapshot
import io.github.sjoerd104.litemanager.wakelocks.StuckCounts
import io.github.sjoerd104.litemanager.wakelocks.WakeStat
import io.github.sjoerd104.litemanager.wakelocks.WakelockParser
import io.github.sjoerd104.litemanager.wakelocks.wakeKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KernelWakelocksTest {
    // Lines from Henk's phone (OnePlus 13, ColorOS 17), 14 Dec 2026.
    private val lines = listOf(
        "  Time on battery: 2h 51m 53s 671ms (100.0%) realtime, 2h 14m 49s 528ms (78.4%) uptime",
        "  Time on battery screen off: 44m 42s 465ms (26.0%) realtime, 7m 38s 319ms (4.4%) uptime",
        "  Kernel Wake lock PowerManagerService.WakeLocks: 4m 59s 104ms (198 times) realtime",
        "  Kernel Wake lock 898000.qcom,qup_uart: 1m 0s 12ms (145 times) realtime",
        "  Wake lock u0a468 AudioMix: 41m 48s 0ms (0 times) max=1 actual=1 (running for 1ms) realtime",
        "  Wake lock u0a415 *alarm*: 1s 0ms (3 times) realtime",
    )

    @Test fun parsesKernelLines() {
        val s = WakelockParser.parse(lines, 0)
        assertEquals(WakeStat(299_104, 198), s.stats[wakeKey(KERNEL_UID, ALL_APPS_KERNEL_TAG)])
        assertEquals(60_012L, s.stats[wakeKey(KERNEL_UID, "898000.qcom,qup_uart")]?.ms)
        assertEquals(41 * 60_000L + 48_000, s.stats[wakeKey(10468, "AudioMix")]?.ms)
        assertEquals(44 * 60_000L + 42_465, s.stats[io.github.sjoerd104.litemanager.wakelocks.SCREEN_OFF_KEY]?.ms)
        assertEquals(7 * 60_000L + 38_319, s.stats[io.github.sjoerd104.litemanager.wakelocks.SCREEN_OFF_AWAKE_KEY]?.ms)
    }

    @Test fun findsStuckCounts() {
        val s = WakelockParser.parse(lines, 0)
        assertEquals(setOf(wakeKey(10468, "AudioMix")), StuckCounts.find(s.stats))
        // Without the kernel total nothing is called stuck.
        assertTrue(StuckCounts.find(s.stats.filterKeys { !it.startsWith("$KERNEL_UID|") }).isEmpty())
    }

    @Test fun firstKernelReadingIsTheStart() {
        val old = Snapshot(0, 1000, mapOf(wakeKey(10415, "*alarm*") to WakeStat(500, 1)))
        val new = WakelockParser.parse(lines, 1)
        val d = LedgerMath.delta(old, new)
        assertTrue(d.keys.none { io.github.sjoerd104.litemanager.wakelocks.keyUid(it) < 0 })
        assertEquals(WakeStat(500, 2), d[wakeKey(10415, "*alarm*")])
    }

    @Test fun dexoptStatus() {
        assertEquals("speed-profile (bg-dexopt)", Dexopt.parseStatus("status=speed-profile] [reason=bg-dexopt"))
        assertEquals("verify", Dexopt.parseStatus("status=verify"))
    }

    // From Henk's `dumpsys alarm`, 14 Dec 2026.
    private val alarmLines = listOf(
        "  Alarm Stats:",
        "  1000:com.oplus.powermonitor +1s115ms running, 24 wakeups:",
        "    +520ms 14 wakes 14 alarms, last -8m13s639ms:",
        "      *walarm*:com.oplus.oidt.hourly_timer",
        "    +244ms 0 wakes 5 alarms, last -3h28m13s639ms:",
        "      *alarm*:oplus.intent.action.ACTION_PWST_PERIODIC_UPDATE",
        "  u0a415:com.whatsapp +3s67ms running, 2 wakeups:",
        "    +40ms 2 wakes 13 alarms, last -1h:",
        "      *walarm*:com.whatsapp.action.HOURLY_CRON",
        "mWlVersionNum=20260114",
        "  1000:android +1s running, 9 wakeups:",
    )

    @Test fun parsesAlarmWakeups() {
        val m = io.github.sjoerd104.litemanager.wakelocks.AlarmStatsParser.parse(alarmLines)
        val pm = io.github.sjoerd104.litemanager.wakelocks.alarmKey(1000, "com.oplus.powermonitor", "*walarm*:com.oplus.oidt.hourly_timer")
        val wa = io.github.sjoerd104.litemanager.wakelocks.alarmKey(10415, "com.whatsapp", "*walarm*:com.whatsapp.action.HOURLY_CRON")
        assertEquals(WakeStat(520, 14), m!![pm])
        assertEquals(WakeStat(40, 2), m[wa])
        // Alarms that never woke the phone and anything after the section are left out.
        assertEquals(2, m.size)
        assertEquals(Triple(10415, "com.whatsapp", "*walarm*:com.whatsapp.action.HOURLY_CRON"), io.github.sjoerd104.litemanager.wakelocks.alarmParts(wa))
    }

    /** An app handling an alarm right now, or with no time at all, keeps its own alarms. */
    @Test fun alarmsOfActiveAppsStayWithTheirApp() {
        fun parse(header: String, stat: String = "+40ms") = io.github.sjoerd104.litemanager.wakelocks.AlarmStatsParser.parse(
            listOf(
                "  Alarm Stats:",
                "  1000:android +1s running, 9 wakeups:",
                "    +5ms 9 wakes 9 alarms, last -1h:",
                "      *walarm*:sys",
                "  $header running, 200 wakeups:",
                "    $stat 200 wakes 200 alarms, last -1h:",
                "      *walarm*:cron",
            ),
        )
        val sys = io.github.sjoerd104.litemanager.wakelocks.alarmKey(1000, "android", "*walarm*:sys")
        val cron = io.github.sjoerd104.litemanager.wakelocks.alarmKey(10415, "com.whatsapp", "*walarm*:cron")
        val right = mapOf(sys to WakeStat(5, 9), cron to WakeStat(40, 200))
        assertEquals(right, parse("u0a415:com.whatsapp +3s67ms"))
        assertEquals(right, parse("*ACTIVE* u0a415:com.whatsapp +3s67ms"))
        assertEquals(right, parse("*ACTIVE* u0a415:com.whatsapp +3s67ms", "*ACTIVE* +40ms"))
        assertEquals(mapOf(sys to WakeStat(5, 9), cron to WakeStat(0, 200)), parse("u0a415:com.whatsapp 0", "0"))
        // An app line in a form we don't know: left out, not added to the app above it.
        assertEquals(mapOf(sys to WakeStat(5, 9)), parse("something else"))
    }

    @Test fun alarmCountsSurviveBatteryStatsReset() {
        val k = io.github.sjoerd104.litemanager.wakelocks.alarmKey(10415, "com.whatsapp", "x")
        val old = Snapshot(0, 5000, mapOf(k to WakeStat(100, 10)))
        // Battery stats reset (time on battery went down), alarm count kept going: only the change counts.
        val new = Snapshot(1, 10, mapOf(k to WakeStat(150, 13)))
        assertEquals(WakeStat(50, 3), LedgerMath.delta(old, new)[k])
        // Reboot: the alarm count starts over, so the new value is all new.
        val reboot = Snapshot(2, 20, mapOf(k to WakeStat(5, 1)))
        assertEquals(WakeStat(5, 1), LedgerMath.delta(new, reboot)[k])
    }

    private val alarm = io.github.sjoerd104.litemanager.wakelocks.alarmKey(10415, "com.whatsapp", "x")
    private val alarmUid = io.github.sjoerd104.litemanager.wakelocks.ALARM_UID
    private fun reading(time: Long, count: Int?, read: Boolean = true, boot: String? = "a 1", tob: Long = time, startedAt: Long? = null) = Snapshot(
        time, tob, if (count == null) emptyMap() else mapOf(alarm to WakeStat(count * 10L, count)), startedAt,
        read = if (read) setOf(alarmUid) else emptySet(), boot = boot,
    )
    private fun ledger(vararg s: Snapshot) = s.fold(io.github.sjoerd104.litemanager.wakelocks.Ledger()) { l, snap -> LedgerMath.tick(l, snap, 50, false, false) }
    private fun counted(vararg s: Snapshot) = ledger(*s).let { l -> LedgerMath.since(l, s.first().time, s.last())[alarm]?.count ?: 0 }

    /** No alarms yet is a count of zero; a failed reading isn't a count at all. */
    @Test fun emptyAndFailedAlarmReadings() {
        assertEquals(3, counted(reading(1, null), reading(2, 3)))
        assertEquals(3, counted(reading(1, 10), reading(2, null, read = false, boot = null), reading(3, 13)))
        // One alarm missing from a single reading doesn't count from zero again.
        assertEquals(3, counted(reading(1, 10), reading(2, null), reading(3, 13)))
        // The very first reading with alarms is the start, not a change.
        assertEquals(0, counted(reading(1, null, read = false), reading(2, 50)))
        val parser = io.github.sjoerd104.litemanager.wakelocks.AlarmStatsParser
        assertEquals(null, parser.parse(emptyList()))
        assertEquals(emptyMap<String, WakeStat>(), parser.parse(listOf("  Alarm Stats:")))
        assertEquals("12-ab 1834", parser.boot(listOf("@@boot 12-ab 1834", "  Alarm Stats:")))
        assertEquals(null, parser.boot(listOf("@@boot 12-ab ")))
    }

    /** After a reboot everything is new, also when the new count is already past the old one. */
    @Test fun alarmsAfterReboot() {
        assertEquals(5, counted(reading(1, 2), reading(2, 5, boot = "b 1")))
        assertEquals(3, counted(reading(1, 2), reading(2, 5)))
        // Unknown boot: only a lower count shows it, as before.
        assertEquals(3, counted(reading(1, 2, boot = null), reading(2, 5)))
        // A count from before the reboot isn't carried over.
        assertEquals(4, counted(reading(1, 9), reading(2, null, boot = "b 1"), reading(3, 4, boot = "b 1")))
    }

    /** Android's battery stats started over after the last reading, and have passed it again. */
    @Test fun batteryStatsResetThatCaughtUp() {
        val k = wakeKey(10415, "sync")
        fun s(time: Long, tob: Long, ms: Long, startedAt: Long) = Snapshot(time, tob, mapOf(k to WakeStat(ms, 1)), startedAt)
        assertEquals(700L, LedgerMath.delta(s(1_000, 500, 600, 100), s(9_000, 800, 700, 2_000))[k]?.ms)
        assertEquals(100L, LedgerMath.delta(s(1_000, 500, 600, 100), s(9_000, 800, 700, 100))[k]?.ms)
    }

    @Test fun ledgerKeepsWhatWasRead() {
        val l = ledger(reading(1, 10), reading(2, null))
        val store = io.github.sjoerd104.litemanager.wakelocks.WakelockStore
        val back = store.fromJson(org.json.JSONObject(store.toJson(l).toString()))
        assertEquals(l.last, back.last)
        // Saved by an older version: no such fields.
        val old = store.fromJson(org.json.JSONObject("""{"last":{"t":1,"tob":2,"s":{"$alarm":[10,1]}}}""")).last!!
        assertEquals(null, old.boot)
        assertEquals(setOf(alarmUid), old.covers)
    }

    @Test fun alarmNames() {
        val n = io.github.sjoerd104.litemanager.wakelocks.TagNames.describeAlarm("*walarm*:com.whatsapp.action.HOURLY_CRON")
        assertEquals("HOURLY_CRON" to "Alarm • com.whatsapp.action", n.title to n.detail)
        val c = io.github.sjoerd104.litemanager.wakelocks.TagNames.describeAlarm("*walarm*:com.oplus.olc/.service.AlarmService")
        assertEquals("AlarmService", c.title)
        assertEquals("CameraMonitor" to "Alarm", io.github.sjoerd104.litemanager.wakelocks.TagNames.describeAlarm("*walarm*:CameraMonitor").let { it.title to it.detail })
        fun t(tag: String) = io.github.sjoerd104.litemanager.wakelocks.TagNames.describeAlarm(tag).let { it.title to it.detail }
        assertEquals("mcs.action" to "Alarm • com.heytap", t("*walarm*:com.heytap.mcs.action"))
        assertEquals("deepsleep.step" to "Alarm • oplus.intent.action", t("*walarm*:oplus.intent.action.deepsleep.step"))
        assertEquals("hourly_timer" to "Alarm • com.oplus.oidt", t("*walarm*:com.oplus.oidt.hourly_timer"))
        assertEquals("Job deadline", t("*walarm*:*job.deadline*").first)
        assertEquals("Doze (deep)", t("*walarm*:DeviceIdleController.deep").first)
    }
}
