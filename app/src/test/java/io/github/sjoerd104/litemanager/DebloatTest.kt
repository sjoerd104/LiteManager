package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.Debloat
import io.github.sjoerd104.litemanager.data.Removal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DebloatTest {

    /** The bundled list parses, and a known OnePlus/ColorOS entry comes out right. */
    @Test
    fun bundledList() {
        val file = listOf("src/main/assets/debloat.json", "app/src/main/assets/debloat.json").map(::File).first { it.exists() }
        val apps = Debloat.parse(file.readText())
        assertTrue(apps.size > 4000)
        val aiUnit = apps.getValue("com.oplus.aiunit")
        assertEquals(Removal.Replace, aiUnit.removal)
        assertEquals("OEM", aiUnit.listTitle)
        assertTrue(aiUnit.description.contains("AIUnit"))
        assertEquals(Removal.Delete, apps.getValue("com.google.android.adservices.api").removal)
    }

    @Test
    fun optionalFields() {
        val json = """{"apps":{"a.b":{"list":"google","removal":"unsafe","warning":"Breaks boot","web":["https://x"],"dependencies":["c.d"]},
            "e.f":{"label":"e.f","removal":"weird"}}}"""
        val apps = Debloat.parse(json)
        val ab = apps.getValue("a.b")
        assertEquals(Removal.Unsafe, ab.removal)
        assertEquals("Breaks boot", ab.warning)
        assertEquals(listOf("https://x"), ab.links)
        assertEquals(listOf("c.d"), ab.dependencies)
        assertEquals("Google", ab.listTitle)
        val ef = apps.getValue("e.f")
        assertNull(ef.label) // same as the package name, so not repeated
        assertEquals(Removal.Caution, ef.removal) // unknown rating falls back to the careful one
    }
}
