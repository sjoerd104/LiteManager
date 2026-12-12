package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.AppOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppOpsTest {

    private fun fixture(name: String): List<String> =
        javaClass.getResource("/fixtures/$name")!!.readText().lines()

    /** Real output of `cmd appops get com.github.android` on a OnePlus 13 (PJZ110). */
    @Test
    fun parsesRealOutput() {
        val ops = AppOps.parse(fixture("appops_get_github.txt"))
        val byName = ops.associateBy { it.name }

        assertEquals("ignore", byName.getValue("COARSE_LOCATION").mode) // first line has "Uid mode:" prefix
        assertEquals("ignore", byName.getValue("POST_NOTIFICATION").mode)
        assertEquals("allow", byName.getValue("WAKE_LOCK").mode)
        assertTrue(byName.getValue("WAKE_LOCK").detail.startsWith("time="))
        assertEquals("default", byName.getValue("SYSTEM_ALERT_WINDOW").mode)
        assertEquals(51, ops.size)
    }

    @Test
    fun firstEntryWins() {
        val ops = AppOps.parse(listOf("Uid mode: WAKE_LOCK: ignore", "WAKE_LOCK: allow; time=+1s ago"))
        assertEquals(1, ops.size)
        assertEquals("ignore", ops[0].mode)
    }

    @Test
    fun noOperations() {
        assertTrue(AppOps.parse(listOf("No operations.")).isEmpty())
    }

    @Test
    fun commonOpsAreAddedAsDefault() {
        val ops = AppOps.withCommon(AppOps.parse(listOf("WAKE_LOCK: allow")))
        val byName = ops.associateBy { it.name }
        assertEquals("allow", byName.getValue("WAKE_LOCK").mode)
        assertEquals("default", byName.getValue("RUN_ANY_IN_BACKGROUND").mode)
        assertEquals(ops.sortedBy { it.name }, ops)
    }
}
