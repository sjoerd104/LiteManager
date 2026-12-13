package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.root.Ssaid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SsaidTest {
    // Same layout as abx2xml prints on Henk's phone (values made up).
    private val xml = listOf(
        """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>""",
        """<settings version="-1">""",
        """  <setting id="0" name="userkey" value="00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff" package="android" defaultValue="x" defaultSysSet="true" tag="null" />""",
        """  <setting id="32" name="10399" value="0123456789abcdef" package="com.spotify.music" defaultValue="0123456789abcdef" defaultSysSet="false" tag="null" />""",
        """</settings>""",
    )

    @Test fun parsesEntries() {
        val e = Ssaid.parse(xml)
        assertEquals(listOf("userkey", "10399"), e.map { it.name })
        assertEquals("0123456789abcdef", e.first { it.pkg == "com.spotify.music" }.value)
    }

    @Test fun addsNewEntryBeforeTheEnd() {
        val out = Ssaid.withEntry(xml, 10441, "com.github.android", "fedcba9876543210")
        val e = Ssaid.parse(out).first { it.pkg == "com.github.android" }
        assertEquals("10441", e.name)
        assertEquals(33L, e.id)
        assertEquals("</settings>", out.last().trim())
        assertEquals(3, Ssaid.parse(out).size)
    }

    @Test fun replacesExistingEntryOfThePackageOrUid() {
        // Clean flash: Spotify got a new uid and a new value; the old one goes back under the new uid.
        val out = Ssaid.withEntry(xml, 10500, "com.spotify.music", "aaaaaaaaaaaaaaaa")
        val spotify = Ssaid.parse(out).filter { it.pkg == "com.spotify.music" }
        assertEquals(1, spotify.size)
        assertEquals("10500", spotify[0].name)
        assertEquals("aaaaaaaaaaaaaaaa", spotify[0].value)
        // Another package now holding uid 10399 would be replaced too, never duplicated.
        val out2 = Ssaid.withEntry(xml, 10399, "com.other", "bbbbbbbbbbbbbbbb")
        assertEquals(listOf("userkey", "10399"), Ssaid.parse(out2).map { it.name })
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesNonSsaidValues() {
        Ssaid.withEntry(xml, 1, "a.b", "\" /><evil")
    }

    @Test fun generatedLooksLikeAndroidsAndIsStable() {
        val sig = ByteArray(700) { it.toByte() }
        val a = Ssaid.generated("00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff", sig)
        assertTrue(a.matches(Regex("^[0-9a-f]{16}$")))
        assertEquals(a, Ssaid.generated("00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff", sig))
    }

    @Test fun findsWakeupRuleFiles() {
        val ls = listOf("litemanager_wakeups_com.alibaba.intl.android.apps.poseidon.xml", "litemanager.xml", "other.xml")
        assertEquals(setOf("com.alibaba.intl.android.apps.poseidon"), BackgroundControl.parseWakeupFiles(ls))
    }
}
