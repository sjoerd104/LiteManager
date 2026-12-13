package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.LogLevel
import io.github.sjoerd104.litemanager.data.LogcatParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogcatTest {
    @Test fun parsesThreadtime() {
        val l = LogcatParser.parse("12-13 13:00:44.376  3350  5003 D OplusBattery: level=80 {a=1}", 1, null)!!
        assertEquals("12-13 13:00:44.376", l.time)
        assertEquals(3350, l.pid)
        assertEquals(5003, l.tid)
        assertEquals('D', l.level)
        assertEquals("OplusBattery", l.tag)
        assertEquals("level=80 {a=1}", l.message)
    }

    @Test fun tagWithSpacesAndColons() {
        val l = LogcatParser.parse("01-02 03:04:05.678 100 200 E Some Tag: java.lang.Error: boom", 1, null)!!
        assertEquals("Some Tag", l.tag)
        assertEquals("java.lang.Error: boom", l.message)
    }

    @Test fun continuationKeepsLevel() {
        val first = LogcatParser.parse("01-02 03:04:05.678 100 200 E AndroidRuntime: FATAL EXCEPTION", 1, null)!!
        val next = LogcatParser.parse("\tat com.example.Main.run(Main.kt:12)", 2, first)!!
        assertEquals('E', next.level)
        assertEquals("", next.time)
        assertTrue(next.asText().startsWith("\tat "))
    }

    @Test fun skipsBufferMarkers() {
        assertNull(LogcatParser.parse("--------- beginning of main", 1, null))
    }

    @Test fun levelRanks() {
        assertTrue(LogLevel.rank('E') > LogLevel.rank('W'))
        assertTrue(LogLevel.rank('F') >= LogLevel.rank(LogLevel.Error.letter))
        assertEquals(0, LogLevel.rank(LogLevel.Verbose.letter))
    }
}
