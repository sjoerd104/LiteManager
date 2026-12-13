package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.AppUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class UsageDumpTest {
    // Lines as `dumpsys usagestats` prints them on Henk's phone (user 0 and a clone user).
    private val lines = listOf(
        """      package=com.riotgames.mobile.leagueconnect totalTimeUsed="24:42" lastTimeUsed="2026-10-13 19:52:28" totalTimeVisible="25:00" lastTimeVisible="2026-10-13 19:52:30" lastTimeComponentUsed="2026-10-13 19:52:28" appLaunchCount=3 errorCount=0 """,
        """      package=com.riotgames.mobile.leagueconnect totalTimeUsed="01:02" lastTimeUsed="2026-09-18 12:58:29" totalTimeVisible="01:02" lastTimeVisible="2026-09-18 12:58:29" appLaunchCount=1 errorCount=0 """,
        """      package=com.google.ar.lens totalTimeUsed="00:00" lastTimeUsed="1970-01-01 01:00:00" totalTimeVisible="00:00" lastTimeVisible="1970-01-01 01:00:00" appLaunchCount=0 errorCount=0 """,
        """      package=com.google.ar.lens errorCount=0 """,
    )

    @Test fun newestPerPackageAndNeverSkipped() {
        val r = AppUsage.parseLastUsed(lines)
        val expected = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse("2026-10-13 19:52:30")!!.time
        assertEquals(expected, r["com.riotgames.mobile.leagueconnect"])
        assertFalse("com.google.ar.lens" in r)
    }
}

class StartClockTest {
    @Test fun readsStartClock() {
        val s = io.github.sjoerd104.litemanager.wakelocks.WakelockParser.parse(
            listOf("  Time on battery: 3m 19s 369ms (100.0%) realtime, 2m 17s 602ms (69.0%) uptime", "  Start clock time: 2026-12-13-18-05-28"),
            0L,
        )
        val c = java.util.Calendar.getInstance().apply { timeInMillis = s.startedAt!! }
        assertEquals(18, c.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(5, c.get(java.util.Calendar.MINUTE))
        assertEquals(199_369L, s.timeOnBatteryMs)
    }
}
