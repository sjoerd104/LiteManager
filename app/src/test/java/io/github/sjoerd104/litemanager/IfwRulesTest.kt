package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.IfwRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IfwRulesTest {

    @Test
    fun roundTrip() {
        val pkg = "com.github.android"
        val rules = mapOf(
            "service" to setOf("com.github.android.pushnotifications.PushNotificationsService"),
            "broadcast" to setOf("androidx.work.impl.background.systemalarm.RescheduleReceiver", "a.B\$Inner"),
        )
        val xml = IfwRules.build(pkg, rules)
        val parsed = IfwRules.parse(xml)
        assertEquals(rules.mapValues { (_, v) -> v.map { "$pkg/$it" }.toSet() }, parsed)
    }

    @Test
    fun emptyRules() {
        assertTrue(IfwRules.parse(IfwRules.build("a.b", emptyMap())).isEmpty())
    }

    /** Shape of a file written by another tool, one rule per line, extra attributes. */
    @Test
    fun foreignFile() {
        val xml = """
            <rules>
              <activity block="true" log="false"><component-filter name="com.tencent.mm/com.tencent.mm.ui.A" /></activity>
              <service log="true" block="true">
                <component-filter name="com.tencent.mm/com.tencent.mm.S1"/>
                <component-filter name="com.tencent.mm/com.tencent.mm.S2"/>
              </service>
              <broadcast block="false"><component-filter name="com.tencent.mm/x.Y" /></broadcast>
            </rules>
        """.trimIndent()
        val parsed = IfwRules.parse(xml)
        assertEquals(setOf("com.tencent.mm/com.tencent.mm.ui.A"), parsed["activity"])
        assertEquals(setOf("com.tencent.mm/com.tencent.mm.S1", "com.tencent.mm/com.tencent.mm.S2"), parsed["service"])
        assertTrue(parsed["broadcast"] == null)
    }

    /** Bug from the first test: a foreign file without a final newline swallowed our marker. */
    @Test
    fun foreignFileWithoutTrailingNewline() {
        val pkg = "com.github.android"
        val own = IfwRules.fileFor(pkg)
        val ownXml = IfwRules.build(pkg, mapOf("broadcast" to setOf("a.One", "a.Two")))
        val lines = buildList {
            add("")
            add("##FILE /data/system/ifw/com.tencent.mm.xml")
            add("<rules><service block=\"true\"><component-filter name=\"$pkg/x.Other\"/></service></rules>##FILE $own")
            addAll(ownXml.trimEnd().lines())
        }
        val (mine, others) = IfwRules.ownAndOthers(lines, pkg, own)
        assertEquals(setOf("a.One", "a.Two"), mine["broadcast"])
        assertEquals(setOf("x.Other"), others)
    }

    /** The wake-up rule only blocks other senders, so it must not count as a full block. */
    @Test
    fun wakeupRuleIsNotAFullBlock() {
        val xml = IfwRules.buildWakeups("com.x", listOf("com.x.PushService"), listOf("com.x.PushReceiver", "com.x.A\$B"))
        // AOSP SenderFilter only knows "system", "signature", "system|signature" and "userId".
        assertTrue(xml.contains("<not><sender type=\"system|signature\" /></not>"))
        assertTrue(xml.contains("<service block=\"true\""))
        assertTrue(xml.contains("<broadcast block=\"true\""))
        assertTrue(xml.contains("com.x/com.x.A\$B"))
        assertTrue(IfwRules.parse(xml).isEmpty())

        val lines = ("##FILE /data/system/ifw/litemanager_wakeups_com.x.xml\n" + xml).lines()
        val (mine, others) = IfwRules.ownAndOthers(lines, "com.x", IfwRules.fileFor("com.x"))
        assertTrue(mine.isEmpty())
        assertTrue(others.isEmpty())
    }

    @Test
    fun wakeupRuleSkipsEmptyTypes() {
        val xml = IfwRules.buildWakeups("com.x", emptyList(), listOf("com.x.R"))
        assertFalse(xml.contains("<service"))
        assertTrue(xml.contains("<broadcast"))
    }
}
