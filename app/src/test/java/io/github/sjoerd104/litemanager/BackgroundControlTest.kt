package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.root.BackgroundState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundControlTest {

    @Test
    fun userWhitelistOnly() {
        val lines = listOf(
            "system-excidle,com.android.vending,10124",
            "system,com.google.android.gms,10123",
            "user,com.whatsapp,10415",
            "user,com.tailscale.ipn,10482",
        )
        assertTrue(BackgroundControl.isUserWhitelisted(lines, "com.whatsapp"))
        assertFalse(BackgroundControl.isUserWhitelisted(lines, "com.google.android.gms"))
        assertFalse(BackgroundControl.isUserWhitelisted(lines, "com.whats"))
    }

    @Test
    fun netpolicyUids() {
        assertEquals(setOf(10386, 10400), BackgroundControl.parseUids(listOf("Restrict background blacklisted UIDs: 10386 10400")))
        assertTrue(BackgroundControl.parseUids(listOf("Restrict background blacklisted UIDs: none")).isEmpty())
    }

    private fun state(
        runAny: String = "default",
        run: String = "default",
        wake: String = "default",
        bucket: Int? = 10,
        whitelisted: Boolean = false,
    ) = BackgroundState(runAny, run, wake, bucket, "adaptive_bucket", whitelisted, false)

    @Test
    fun blockedNeedsEveryPart() {
        assertTrue(state("ignore", "ignore", "ignore", 45).isBlocked)
        // Opening the app moves it to the active bucket; it's still blocked.
        assertTrue(state("ignore", "ignore", "ignore", 10).isBlocked)
        assertFalse(state("ignore", "ignore", "ignore", 45, whitelisted = true).isBlocked)
        assertFalse(state("ignore", "ignore", "allow", 45).isBlocked)
        assertTrue(state("ignore", "ignore", "allow", 45).isPartlyBlocked)
        assertFalse(state().isPartlyBlocked)
        // ColorOS restricts the bucket on its own; that alone isn't "partly blocked by us".
        assertFalse(state(bucket = 45).isPartlyBlocked)
        assertEquals("Active", state().bucketName)
    }

    /** Shape of /data/oplus/os/battery/allow_prohibit_app.xml on ColorOS. */
    @Test
    fun colorOsMode() {
        val xml = "<gs><filter-name>allow_prohibit</filter-name><allow>com.tailscale.ipn</allow>" +
            "<prohibit>com.alibaba.aliexpresshd</prohibit><prohibit>com.twitter.android</prohibit></gs>"
        assertEquals("Allowed", BackgroundControl.parseColorOsMode(xml, "com.tailscale.ipn"))
        assertEquals("Restricted", BackgroundControl.parseColorOsMode(xml, "com.twitter.android"))
        assertEquals("Smart", BackgroundControl.parseColorOsMode(xml, "com.github.android"))
        // A package name that is a prefix of another must not match.
        assertEquals("Smart", BackgroundControl.parseColorOsMode(xml, "com.alibaba"))
    }
}

class BackgroundSectionsTest {
    @org.junit.Test fun splitsParallelOutput() {
        val parts = io.github.sjoerd104.litemanager.root.BackgroundControl.splitSections(
            listOf("@@LM:bucket_0", "40", "", "@@LM:wakeups", "yes", "", "@@LM:level_0", "RESTRICTED_BUCKET", ""),
        )
        org.junit.Assert.assertEquals(listOf("40", ""), parts["bucket_0"])
        org.junit.Assert.assertTrue("wakeups" in parts)
        org.junit.Assert.assertEquals("RESTRICTED_BUCKET", parts["level_0"]?.firstOrNull())
        org.junit.Assert.assertFalse("coloros" in parts)
    }
}
