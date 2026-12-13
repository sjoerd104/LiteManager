package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun comparesVersions() {
        assertTrue(Updater.isNewer("0.5.1", "0.5.0"))
        assertTrue(Updater.isNewer("v0.10.0", "0.9.3"))
        assertTrue(Updater.isNewer("1.0", "0.99.99"))
        assertFalse(Updater.isNewer("0.5.0", "0.5.0-preview"))
        assertFalse(Updater.isNewer("0.4.9", "0.5.0"))
        assertFalse(Updater.isNewer("0.5", "0.5.0"))
        assertFalse(Updater.isNewer("latest", "0.5.0"))
    }

    @Test fun parsesGithubRelease() {
        val json = """
            {"tag_name":"v0.5.1","draft":false,"prerelease":false,
             "html_url":"https://github.com/sjoerd104/LiteManager/releases/tag/v0.5.1",
             "body":"- Fix: something\r\n",
             "assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt","size":3},
                       {"name":"LiteManager-v0.5.1.apk","browser_download_url":"https://github.com/a.apk","size":12345}]}
        """.trimIndent()
        val r = Updater.parseRelease(json)!!
        assertEquals("0.5.1", r.version)
        assertEquals("- Fix: something", r.notes)
        assertEquals("https://github.com/a.apk", r.apkUrl)
        assertEquals(12345L, r.apkSize)
    }

    @Test fun ignoresPreReleasesAndOddTags() {
        assertNull(Updater.parseRelease("""{"tag_name":"v0.6.0","prerelease":true,"assets":[]}"""))
        assertNull(Updater.parseRelease("""{"tag_name":"dev","assets":[]}"""))
        assertNull(Updater.parseRelease("""{"tag_name":"v0.6.0","assets":[]}""")!!.apkUrl)
    }
}

class WhatsNewTest {
    private val log = "# Changelog\n\n## v0.5.2\n- One\n- Two\n\n## v0.5.1 (13 Dec)\n- Old\n\n## v0.5.0\nFirst release.\n"

    @Test fun findsSection() {
        org.junit.Assert.assertEquals("- One\n- Two", io.github.sjoerd104.litemanager.data.WhatsNew.section(log, "0.5.2"))
        org.junit.Assert.assertEquals("- Old", io.github.sjoerd104.litemanager.data.WhatsNew.section(log, "0.5.1"))
        org.junit.Assert.assertEquals("First release.", io.github.sjoerd104.litemanager.data.WhatsNew.section(log, "0.5.0"))
        org.junit.Assert.assertNull(io.github.sjoerd104.litemanager.data.WhatsNew.section(log, "0.5.20"))
    }
}

class ChangelogItemsTest {
    @Test fun bulletsJoinWrappedLines() {
        val items = io.github.sjoerd104.litemanager.ui.components.changelogItems(
            "First release.\n\n- **Apps**: list\n- Fixes: smoother scrolling, Wakelocks\n  shows straight away\n",
        )
        org.junit.Assert.assertEquals(
            listOf(false to "First release.", true to "Apps: list", true to "Fixes: smoother scrolling, Wakelocks shows straight away"),
            items,
        )
    }
}
