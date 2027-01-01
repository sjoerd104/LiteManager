package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.BackupMeta
import io.github.sjoerd104.litemanager.root.Backups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupsTest {

    @Test
    fun quoting() {
        assertEquals("'/data/media/0/My Backups'", Backups.q("/data/media/0/My Backups"))
        assertEquals("'it'\\''s'", Backups.q("it's"))
    }

    @Test
    fun folderNames() {
        assertEquals("com.discord", Backups.folderName("com.discord", 0))
        assertEquals("com.discord@997", Backups.folderName("com.discord", 997))
    }

    @Test
    fun pickedFolders() {
        val ext = "com.android.externalstorage.documents"
        assertEquals("/data/media/0/Backups/Apps", Backups.pathFromTreeDocId(ext, "primary:Backups/Apps"))
        assertEquals("/data/media/0", Backups.pathFromTreeDocId(ext, "primary:"))
        assertEquals("/mnt/media_rw/1A2B-3C4D/x", Backups.pathFromTreeDocId(ext, "1A2B-3C4D:x"))
        assertNull(Backups.pathFromTreeDocId("com.google.android.apps.docs.storage", "abc"))
        assertNull(Backups.pathFromTreeDocId(ext, "home:x"))
        assertEquals("Internal storage/LiteManager/Backups", Backups.displayPath(Backups.DEFAULT_DIR))
    }

    @Test
    fun usableLocations() {
        listOf(Backups.DEFAULT_DIR, "/data/media/0/X", "/mnt/media_rw/1A2B-3C4D/x", "/data/media/0/Android/media/x").forEach {
            assertTrue(it, Backups.isUsableDir(it))
        }
        listOf(
            "", "/", "/data/media/0", "/data/media/0/", "/mnt/media_rw/1A2B-3C4D", "/data/data", "/data/user/0/x",
            "/data/media/0/../../data", "/data/media/0/Android/data", "/data/media/0/android/obb/x", "x",
        ).forEach { assertFalse(it, Backups.isUsableDir(it)) }
    }

    @Test
    fun metaRoundTrip() {
        val meta = BackupMeta(
            "com.discord", "Discord", "357.17 - Stable", 357017, 997, 1_797_000_000_000,
            listOf("base.apk", "split_config.arm64_v8a.apk"), listOf("data", "user_de", "external"),
            listOf("android.permission.CAMERA"), 123_456_789,
        )
        val back = Backups.metaFromJson(Backups.metaToJson(meta), "/data/media/0/LiteManager/Backups/com.discord@997")!!
        assertEquals(meta.copy(dir = "/data/media/0/LiteManager/Backups/com.discord@997"), back)
        assertTrue(back.parts.apk && back.parts.data && back.parts.external)
        assertFalse(back.parts.obb)
        assertNull(Backups.metaFromJson("not json", "/x"))
    }

    @Test
    fun listingSplit() {
        val lines = listOf(
            "##DIR /b/com.a/", "{\"package\":\"com.a\",", "\"time\":2}",
            "##DIR /b/com.b@997/", "{\"package\":\"com.b\",\"user\":997}",
        )
        val parts = Backups.splitListing(lines)
        assertEquals(listOf("/b/com.a", "/b/com.b@997"), parts.map { it.first })
        assertEquals("com.a", Backups.metaFromJson(parts[0].second, parts[0].first)!!.packageName)
        assertEquals(997, Backups.metaFromJson(parts[1].second, parts[1].first)!!.user)
    }
}
