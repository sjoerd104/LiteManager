package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.ApkTools
import io.github.sjoerd104.litemanager.root.Rom
import io.github.sjoerd104.litemanager.root.RomFamily
import io.github.sjoerd104.litemanager.root.Root
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewFixesTest {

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
