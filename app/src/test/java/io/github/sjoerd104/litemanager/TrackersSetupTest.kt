package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.AppSettings
import io.github.sjoerd104.litemanager.data.DexClasses
import io.github.sjoerd104.litemanager.data.Setup
import io.github.sjoerd104.litemanager.data.SetupExport
import io.github.sjoerd104.litemanager.data.ThemeMode
import io.github.sjoerd104.litemanager.data.TrackerSignatures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TrackersSetupTest {
    private val sigs = TrackerSignatures(
        listOf(
            "# comment",
            "com.google.firebase.analytics.\tGoogle Firebase Analytics",
            "com.facebook.ads\tFacebook Ads",
            ".adswizz.\tAdsWizz",
            "com.abtasty\tABTasty",
            "com.android.billingclient.\t²Google Play Billing",
        ),
    )

    @Test fun matchesPrefixesAndAnywhere() {
        assertEquals("Google Firebase Analytics", sigs.match("com.google.firebase.analytics.FirebaseAnalytics"))
        assertEquals("Facebook Ads", sigs.match("com.facebook.ads.AudienceNetworkActivity"))
        assertEquals("AdsWizz", sigs.match("com.example.adswizz.Player"))
        assertEquals("ABTasty", sigs.match("com.abtasty.Sdk"))
        assertNull(sigs.match("com.google.firebase.messaging.FirebaseMessagingService"))
        assertNull(sigs.match("com.example.App"))
        // Stand-by list entries are found by a scan but never count as trackers to block.
        assertNull(sigs.match("com.android.billingclient.api.ProxyBillingActivity"))
    }

    @Test fun standByIsMarked() {
        val found = sigs.scan(sequenceOf("com.android.billingclient.api.A", "com.facebook.ads.B"))
        assertEquals(setOf(Triple("Google Play Billing", 1, false), Triple("Facebook Ads", 1, true)), found.map { Triple(it.name, it.classes, it.confirmed) }.toSet())
    }

    @Test fun scanCounts() {
        val found = sigs.scan(sequenceOf("com.facebook.ads.A", "com.facebook.ads.B", "com.abtasty.X", "com.example.Y"))
        assertEquals(listOf("Facebook Ads" to 2, "ABTasty" to 1), found.map { it.name to it.classes })
    }

    @Test fun bundledListLoads() {
        val file = listOf("src/main/assets/trackers.tsv", "app/src/main/assets/trackers.tsv").map(::File).first { it.exists() }
        val real = TrackerSignatures(file.readLines())
        assertEquals("Facebook Ads", real.match("com.facebook.ads.AdView"))
        assertTrue(real.match("com.google.firebase.crashlytics.FirebaseCrashlytics") != null)
    }

    @Test fun dexGarbageIsEmpty() {
        assertTrue(DexClasses.names(ByteArray(200)).isEmpty())
    }

    @Test fun setupRoundTrip() {
        val s = Setup(
            AppSettings(themeMode = ThemeMode.Dark, amoled = true, accent = 3, backupDir = "/data/media/0/X", encryptBackups = true, autoUpdateCheck = false),
            setOf("com.a"), setOf("com.b"), setOf("com.c"),
            mapOf("com.d" to mapOf("service" to setOf("com.d.Svc", "com.d.Svc\$Inner"), "broadcast" to setOf("com.d.R"))),
        )
        val back = SetupExport.fromJson(SetupExport.toJson(s))!!
        assertEquals(s, back)
        assertNull(SetupExport.fromJson("{\"other\":1}"))
        assertNull(SetupExport.fromJson("not json"))
    }
}
