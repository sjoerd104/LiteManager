package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.IfwRules
import org.junit.Assert.assertEquals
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
}
