package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.wakelocks.Ledger
import io.github.sjoerd104.litemanager.wakelocks.LedgerMath
import io.github.sjoerd104.litemanager.wakelocks.Snapshot
import io.github.sjoerd104.litemanager.wakelocks.WakeStat
import io.github.sjoerd104.litemanager.wakelocks.WakelockParser
import io.github.sjoerd104.litemanager.wakelocks.wakeKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakelocksTest {

    private fun fixture(name: String) = javaClass.getResource("/fixtures/$name")!!.readText().lines()

    @Test
    fun durations() {
        assertEquals(17_209_416L, WakelockParser.parseDuration("4h 46m 49s 416ms"))
        assertEquals(11L, WakelockParser.parseDuration("11ms"))
        assertEquals(90_061_001L, WakelockParser.parseDuration("1d 1h 1m 1s 1ms"))
    }

    @Test
    fun uids() {
        assertEquals(10399, WakelockParser.parseUid("u0a399"))
        assertEquals(1002, WakelockParser.parseUid("1002"))
        assertEquals(99_036, WakelockParser.parseUid("u0i36"))
        assertEquals(99_710_123, WakelockParser.parseUid("u997a123"))
        assertEquals(1_001_000, WakelockParser.parseUid("u10s1000"))
        assertEquals(90_003, WakelockParser.parseUid("u0ai3"))
        assertNull(WakelockParser.parseUid("system"))
    }

    /** Real "All partial wake locks" output from a OnePlus 13 (PJZ110). */
    @Test
    fun realDump() {
        val snap = WakelockParser.parse(fixture("batterystats_wakelocks.txt"), time = 0)
        assertEquals(17_209_416L, snap.timeOnBatteryMs)
        assertEquals(WakeStat(357_358, 1), snap.stats[wakeKey(10399, "AudioMix")])
        // Tag containing ": " stays whole.
        assertEquals(WakeStat(18_782, 74), snap.stats[wakeKey(10178, "OplusBlackScreenGestureControllExImpl: sensorWakeLock")])
        assertTrue(snap.stats.size > 200)
    }

    private fun snap(t: Long, tob: Long, vararg s: Pair<String, WakeStat>) = Snapshot(t, tob, mapOf(*s))

    @Test
    fun ledgerSinceFullChargeAndReset() {
        val k = wakeKey(10386, "sync")
        var l = Ledger()
        l = LedgerMath.tick(l, snap(1_000, 100, k to WakeStat(10, 1)), 80, plugged = true, full = false)
        l = LedgerMath.tick(l, snap(2_000, 100, k to WakeStat(10, 1)), 100, plugged = true, full = true)
        l = LedgerMath.tick(l, snap(3_000, 50, k to WakeStat(5, 1)), 99, plugged = false, full = false) // Android reset its stats
        l = LedgerMath.tick(l, snap(4_000, 60, k to WakeStat(25, 3)), 97, plugged = false, full = false)

        assertEquals(2_000L, LedgerMath.lastFullCharge(l))
        val now = snap(5_000, 70, k to WakeStat(30, 4))
        // After the full charge: 5 (new stats after reset) + 20 + live 5 = 30 ms, 1 + 2 + 1 = 4 times.
        assertEquals(WakeStat(30, 4), LedgerMath.since(l, 2_000, now)[k])
        // Since the 4th snapshot: only the live part.
        assertEquals(WakeStat(5, 1), LedgerMath.since(l, 4_000, now)[k])
    }

    @Test
    fun deltaIgnoresUnchanged() {
        val k = wakeKey(1000, "a")
        val d = LedgerMath.delta(snap(0, 10, k to WakeStat(5, 1)), snap(1, 20, k to WakeStat(5, 1)))
        assertTrue(d.isEmpty())
    }
}
