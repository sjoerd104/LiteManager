package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.ApkTools
import io.github.sjoerd104.litemanager.data.BatchRunner
import io.github.sjoerd104.litemanager.root.AppOps
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.Dexopt
import io.github.sjoerd104.litemanager.root.Rom
import io.github.sjoerd104.litemanager.root.RomFamily
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewFixesTest {

    @Test
    fun batchSummary() {
        fun s(total: Int, handled: Int, failed: List<String> = emptyList(), skipped: Int = 0, perApp: Boolean = true) =
            BatchRunner.summary("Restore", total, handled, skipped, failed, perApp)
        // Stop during the only or the last app: it still ran, so its real result is shown.
        assertEquals("Restore: done for 1 app", s(1, 1))
        assertEquals("Restore: 0 done, failed for X (no space)", s(1, 1, listOf("X (no space)")))
        assertEquals("Restore: done for 3 apps", s(3, 3))
        assertEquals("Restore: stopped", s(1, 0))
        assertEquals("Restore: stopped after 2 of 5", s(5, 2))
        assertEquals("Restore: stopped after 1 of 5, 1 unchanged, failed for X", s(5, 3, listOf("X"), skipped = 1))
        assertEquals("Restore: done", s(1, 1, perApp = false))
    }

    /** A cancel that comes before the job has started is asked again, and none comes after the end. */
    @Test
    fun stopReachesTheJob() = runBlocking {
        var calls = 0
        var cancelled = false
        val r = BatchRunner.stoppable({ true }, { calls++; if (calls >= 3) cancelled = true }, everyMs = 20) {
            while (!cancelled) delay(5)
            "stopped"
        }
        assertEquals("stopped", r)
        val after = calls
        delay(100)
        assertEquals(after, calls)
        // Not asked: never called.
        BatchRunner.stoppable({ false }, { calls = -1 }, everyMs = 1) { delay(300) }
        assertEquals(after, calls)
    }

    /** Android's job exits with 0 when it was cancelled too. */
    @Test
    fun optimiseAllResult() {
        fun job(last: String) = Dexopt.jobResult(CmdResult(0, listOf("Job running...  To cancel it, run 'pm bg-dexopt-job --cancel'.", last), emptyList()))
        assertTrue(job("Job finished. See logs for details").isSuccess)
        assertFalse(job("Job cancelled. See logs for details").isSuccess)
        assertEquals("Job encountered a fatal error", job("Job encountered a fatal error").message)
    }

    @Test
    fun rememberedExtracts() {
        val e = ApkTools.Extracted("5:99", 1234, "content://media/external/downloads/7", "App_1.0 (1).apk")
        assertEquals(e, ApkTools.Extracted.decode(e.encode()))
        // Saved before the name was kept.
        assertEquals(e.copy(name = null), ApkTools.Extracted.decode("5:99|1234|content://media/external/downloads/7"))
        assertNull(ApkTools.Extracted.decode("5:99"))
    }

    @Test
    fun noDenyForWakelocks() {
        assertFalse("deny" in AppOps.modesFor("WAKE_LOCK"))
        assertTrue("ignore" in AppOps.modesFor("WAKE_LOCK"))
        assertEquals(AppOps.MODES, AppOps.modesFor("RUN_IN_BACKGROUND"))
    }

    /** "android" (Android System) and "oplus" are real one-part package names. */
    @Test
    fun packageNames() {
        listOf("android", "oplus", "com.github.android", "com.FarDriver.MotorNet", "a_b.c1").forEach {
            assertEquals(it, Root.checkPackage(it))
        }
        listOf("", "a b", "a;rm", "com.x'y", ".a", "a.", "a..b", "com.x/y", "\$x").forEach { bad ->
            val failed = runCatching { Root.checkPackage(bad) }.isFailure
            assertTrue("should reject '$bad'", failed)
        }
    }

    @Test
    fun bundleDetection() {
        assertTrue(ApkTools.isBundle(sequenceOf("manifest.json", "com.app.apk", "config.arm64_v8a.apk")))
        assertTrue(ApkTools.isBundle(sequenceOf("info.json", "base.apk", "split_config.en.apk")))
        // A normal APK that carries another APK in its assets is still one APK.
        assertFalse(ApkTools.isBundle(sequenceOf("AndroidManifest.xml", "classes.dex", "assets/wear.apk")))
        assertFalse(ApkTools.isBundle(sequenceOf("assets/wear.apk", "AndroidManifest.xml")))
        assertFalse(ApkTools.isBundle(sequenceOf("AndroidManifest.xml", "classes.dex")))
        assertFalse(ApkTools.isBundle(emptySequence()))
    }

    @Test
    fun romDetection() {
        val props = Rom.parseProps(
            listOf(
                "[ro.build.version.oplusrom]: [V16.0.0]",
                "[ro.product.model]: [PJZ110]",
                "[empty.value]: []",
                "garbage line",
            ),
        )
        assertEquals("V16.0.0", props["ro.build.version.oplusrom"])
        assertEquals("", props["empty.value"])
        assertEquals(RomFamily.ColorOS, Rom.fromProps(props).family)
        assertEquals("ColorOS / OxygenOS V16.0.0", Rom.fromProps(props).description)

        // Real props from a OnePlus 13 on ColorOS 17.0.1: the display version wins.
        val cos17 = mapOf("ro.build.version.oplusrom" to "V17.0.0", "ro.build.version.oplusrom.display" to "17.0.1")
        assertEquals("ColorOS / OxygenOS 17.0.1", Rom.fromProps(cos17).description)
        assertEquals(RomFamily.ColorOS, Rom.fromProps(emptyMap(), hasOplusBattery = true).family)
        assertEquals(RomFamily.HyperOS, Rom.fromProps(mapOf("ro.mi.os.version.name" to "OS2.0", "ro.miui.ui.version.name" to "V816")).family)
        assertEquals(RomFamily.Miui, Rom.fromProps(mapOf("ro.miui.ui.version.name" to "V14")).family)
        assertEquals(RomFamily.OneUI, Rom.fromProps(mapOf("ro.build.version.oneui" to "70000")).family)
        assertEquals(RomFamily.Other, Rom.fromProps(mapOf("ro.build.version.oplusrom" to " ")).family)
        assertEquals("Android", Rom.fromProps(emptyMap()).description)
    }

    @Test
    fun routesSurviveSaving() {
        val routes = listOf(Route.Apps, Route.Running, Route.Wakelocks, Route.Settings, Route.App("android"), Route.App("com.discord"))
        routes.forEach { assertEquals(it, Route.decode(Route.encode(it))) }
        assertNull(Route.decode("nonsense"))
    }
}
