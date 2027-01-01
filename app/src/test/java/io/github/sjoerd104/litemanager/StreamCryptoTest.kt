package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.StreamCrypto
import io.github.sjoerd104.litemanager.root.BackupEncryption
import io.github.sjoerd104.litemanager.root.BackupMeta
import io.github.sjoerd104.litemanager.root.BackupStream
import io.github.sjoerd104.litemanager.root.Backups
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlin.random.Random

class StreamCryptoTest {
    private val key = ByteArray(32) { it.toByte() }

    private fun enc(plain: ByteArray, k: ByteArray = key) =
        ByteArrayOutputStream().also { StreamCrypto.encrypt(ByteArrayInputStream(plain), it, k) }.toByteArray()

    private fun dec(blob: ByteArray, k: ByteArray = key) =
        ByteArrayOutputStream().also { StreamCrypto.decrypt(ByteArrayInputStream(blob), it, k) }.toByteArray()

    @Test fun roundTripsAllSizes() {
        val c = StreamCrypto.CHUNK
        for (size in listOf(0, 1, 1000, c - 1, c, c + 1, 3 * c + 5)) {
            val plain = Random(size).nextBytes(size)
            assertArrayEquals("size $size", plain, dec(enc(plain)))
        }
    }

    @Test fun sameInputGivesDifferentFiles() {
        val plain = ByteArray(100)
        assertFalse(enc(plain).contentEquals(enc(plain)))
    }

    @Test fun wrongKeyFails() {
        val blob = enc(ByteArray(5000))
        expectFailure { dec(blob, ByteArray(32)) }
    }

    @Test fun cutOffFails() {
        val blob = enc(Random(1).nextBytes(StreamCrypto.CHUNK * 2 + 10))
        // Drop the last chunk entirely: the one before is not marked as the last.
        val lastChunk = 10 + 16 + 5
        expectFailure { dec(blob.copyOf(blob.size - lastChunk)) }
        expectFailure { dec(blob.copyOf(blob.size - 1)) }
    }

    @Test fun changedByteFails() {
        val blob = enc(Random(2).nextBytes(3000))
        blob[blob.size - 20] = (blob[blob.size - 20].toInt() xor 1).toByte()
        expectFailure { dec(blob) }
    }

    /** What a restore does before it touches anything: read the archive to the end. */
    @Test fun archiveTest() {
        val plain = Random(3).nextBytes(300_000)
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
        BackupStream.test(ByteArrayInputStream(gz), null)
        BackupStream.test(ByteArrayInputStream(enc(gz)), key)
        expectFailure { BackupStream.test(ByteArrayInputStream(gz.copyOf(gz.size - 1)), null) }
        expectFailure { BackupStream.test(ByteArrayInputStream(gz.copyOf(gz.size / 2)), null) }
        expectFailure { BackupStream.test(ByteArrayInputStream(ByteArray(0)), null) }
        expectFailure { BackupStream.test(ByteArrayInputStream(gz.clone().also { it[9000] = (it[9000] + 1).toByte() }), null) }
        expectFailure { BackupStream.test(ByteArrayInputStream(enc(gz).let { it.copyOf(it.size - 1) }), key) }
    }

    @Test fun keyCheck() {
        val check = StreamCrypto.keyCheck(key)
        assertEquals(32, check.length)
        assertTrue(StreamCrypto.checkMatches(key, check))
        assertFalse(StreamCrypto.checkMatches(ByteArray(32), check))
    }

    @Test fun metaKeepsEncryption() {
        val m = BackupMeta("a.b", "A", "1", 1, 0, 0, listOf("base.apk"), listOf("data"), emptyList(), 1,
            encryption = BackupEncryption("c2FsdA==", 310000, "abcd"))
        val back = Backups.metaFromJson(Backups.metaToJson(m), "/x")!!
        assertEquals(m.encryption, back.encryption)
        assertNull(Backups.metaFromJson(Backups.metaToJson(m.copy(encryption = null)), "/x")!!.encryption)
        assertEquals("data.tar.gz.enc", Backups.fileName("data.tar.gz", true))
        assertEquals("base.apk", Backups.fileName("base.apk", false))
    }

    private fun expectFailure(block: () -> Unit) {
        try {
            block()
            fail("expected a failure")
        } catch (_: Exception) {
        }
    }
}
