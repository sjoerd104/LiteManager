package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.BackupCrypto
import io.github.sjoerd104.litemanager.root.Accounts
import io.github.sjoerd104.litemanager.root.BackupMeta
import io.github.sjoerd104.litemanager.root.SavedAccount
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginBackupTest {

    private val plain = "GitHub OAuth token ünïcode".toByteArray()

    @Test fun encryptThenDecrypt() {
        val enc = BackupCrypto.encrypt(plain, "hunter22", iterations = 2_000)
        assertFalse(String(enc).contains("GitHub"))
        assertArrayEquals(plain, BackupCrypto.decrypt(enc, "hunter22"))
    }

    @Test fun wrongPasswordGivesNull() {
        val enc = BackupCrypto.encrypt(plain, "hunter22", iterations = 2_000)
        assertNull(BackupCrypto.decrypt(enc, "hunter23"))
    }

    @Test fun changedFileGivesNull() {
        val enc = BackupCrypto.encrypt(plain, "hunter22", iterations = 2_000)
        enc[enc.size - 1] = (enc[enc.size - 1].toInt() xor 1).toByte()
        assertNull(BackupCrypto.decrypt(enc, "hunter22"))
        // The header (iterations, salt, IV) is protected too.
        val enc2 = BackupCrypto.encrypt(plain, "hunter22", iterations = 2_000)
        enc2[12] = (enc2[12].toInt() xor 1).toByte()
        assertNull(BackupCrypto.decrypt(enc2, "hunter22"))
    }

    @Test fun eachFileHasItsOwnSalt() {
        val a = BackupCrypto.encrypt(plain, "hunter22", iterations = 2_000)
        val b = BackupCrypto.encrypt(plain, "hunter22", iterations = 2_000)
        assertFalse(a.contentEquals(b))
    }

    @Test fun notOurFileGivesNull() {
        assertNull(BackupCrypto.decrypt("hello".toByteArray(), "x"))
        assertNull(BackupCrypto.decrypt(ByteArray(64), "x"))
    }

    // Like the GitHub app on Henk's phone: no password, one "GitHub OAuth" token, no extras.
    private val github = SavedAccount(
        name = "someone",
        type = "com.github.android",
        password = null,
        tokens = mapOf("GitHub OAuth" to "gho_abc"),
        extras = emptyMap(),
        visibility = emptyMap(),
    )

    @Test fun accountsJsonRoundTrip() {
        val other = SavedAccount(
            name = "me@example.com",
            type = "com.example",
            password = "p'w\"d",
            tokens = mapOf("a" to "1", "b" to "2"),
            extras = mapOf("k" to "v", "empty" to null),
            visibility = mapOf("com.example.companion" to 1, "android:accounts:key_legacy_visible" to 2),
        )
        assertEquals(listOf(github, other), Accounts.fromJson(Accounts.toJson(listOf(github, other))))
    }

    @Test fun countsAccountsPerTypeFromDumpsys() {
        val dump = listOf(
            "User UserInfo{0:Owner:c13}:",
            "  Accounts: 3",
            "    Account {name=someone, type=com.github.android}",
            "    Account {name=a@b.c, type=com.google}",
            "    Account {name=d@e.f, type=com.google}",
            "  RegisteredServicesCache: 2 services",
            "    ServiceInfo: AuthenticatorDescription {type=com.github.android}, ComponentInfo{com.github.android/x.Auth}, uid 10441",
        )
        assertEquals(mapOf("com.github.android" to 1, "com.google" to 2), Accounts.typeCounts(dump))
    }

    @Test fun accountsArchiveShowsAsLoginsPart() {
        val meta = BackupMeta("p", "P", "1", 1, 0, 0, listOf("base.apk"), listOf("data", BackupMeta.ACCOUNTS), emptyList(), 0)
        assertTrue(meta.parts.accounts)
        assertFalse(meta.parts.external)
        assertFalse(meta.copy(archives = listOf("data")).parts.accounts)
    }
}
