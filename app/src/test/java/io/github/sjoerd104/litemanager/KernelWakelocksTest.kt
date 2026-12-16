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
}
