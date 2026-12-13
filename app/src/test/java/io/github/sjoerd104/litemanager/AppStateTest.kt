package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.AppState
import io.github.sjoerd104.litemanager.root.BackupMeta
import io.github.sjoerd104.litemanager.root.Backups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppStateTest {
    @Test fun onlyUserExemptionsCount() {
        val out = listOf(
            "system-excidle,com.android.providers.downloads,10045",
            "system,com.google.android.gms,10123",
            "user,com.github.android,10441",
            "user,com.whatsapp,10200",
            "",
        )
        assertEquals(setOf("com.github.android", "com.whatsapp"), AppState.parseUserWhitelist(out))
    }

    @Test fun metaKeepsKeystoreCountAndBatterySetting() {
        val meta = BackupMeta("p", "P", "1", 1, 0, 5, listOf("base.apk"), listOf("data"), emptyList(), 0, keystoreKeys = 9, batteryUnrestricted = true)
        val back = Backups.metaFromJson(Backups.metaToJson(meta), "/x")!!
        assertEquals(9, back.keystoreKeys)
        assertEquals(true, back.batteryUnrestricted)
    }

    @Test fun oldBackupsWithoutTheFieldsStillRead() {
        val old = """{"format":1,"package":"p","label":"P","user":0,"apks":[],"archives":["data"]}"""
        val m = Backups.metaFromJson(old, "/x")!!
        assertEquals(0, m.keystoreKeys)
        assertFalse(m.batteryUnrestricted)
    }

    @Test fun metaKeepsBackgroundModeAndColorOsChoice() {
        val meta = BackupMeta("p", "P", "1", 1, 0, 5, emptyList(), listOf("data"), emptyList(), 0, backgroundMode = "allow", colorOsBattery = "Allowed")
        val back = Backups.metaFromJson(Backups.metaToJson(meta), "/x")!!
        assertEquals("allow", back.backgroundMode)
        assertEquals("Allowed", back.colorOsBattery)
    }

    @Test fun colorOsModeFromSnapshot() {
        val xml = "<allow>com.github.android</allow><prohibit>com.alibaba.x</prohibit>"
        val snap = io.github.sjoerd104.litemanager.root.SystemSnapshot(emptySet(), emptyMap(), xml)
        assertEquals("Allowed", snap.colorOsMode("com.github.android"))
        assertEquals("Restricted", snap.colorOsMode("com.alibaba.x"))
        assertEquals("Smart", snap.colorOsMode("other"))
        assertEquals(null, io.github.sjoerd104.litemanager.root.SystemSnapshot.EMPTY.colorOsMode("other"))
    }
}
