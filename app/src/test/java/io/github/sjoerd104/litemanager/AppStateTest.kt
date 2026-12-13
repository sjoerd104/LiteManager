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

    @Test fun metaKeepsBackgroundMode() {
        val meta = BackupMeta("p", "P", "1", 1, 0, 5, emptyList(), listOf("data"), emptyList(), 0, backgroundMode = "allow")
        val back = Backups.metaFromJson(Backups.metaToJson(meta), "/x")!!
        assertEquals("allow", back.backgroundMode)
    }

    @Test fun oldColorOsFieldIsIgnored() {
        val json = """{"format":1,"package":"p","label":"P","user":0,"apks":[],"archives":["data"],"colorOsBattery":"Allowed"}"""
        assertEquals("p", Backups.metaFromJson(json, "/x")!!.packageName)
    }
}
