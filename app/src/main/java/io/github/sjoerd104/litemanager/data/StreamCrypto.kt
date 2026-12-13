package io.github.sjoerd104.litemanager.data

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption for whole backup files (APKs and data archives), as a stream, so files of any
 * size never sit in memory or unencrypted on storage.
 *
 * File: "LMSTR1" | file id (8 random bytes) | chunks. Each chunk: last-flag (1) | length (4) |
 * AES-256-GCM of up to 1 MiB, nonce = file id + chunk number, with magic, file id, chunk number
 * and flag as associated data. So chunks can't be reordered, swapped between files or cut
 * off at the end without decryption failing. The key comes from the backup password
 * (PBKDF2, see [BackupCrypto]) with a salt kept in the backup's meta.json.
 */
object StreamCrypto {

    private val MAGIC = "LMSTR1".toByteArray()
    const val CHUNK = 1 shl 20
    private const val ID_BYTES = 8
    private const val TAG_BYTES = 16

    /** Short value stored in meta.json to tell a wrong password apart before anything is touched. */
    fun keyCheck(key: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal("LiteManager backup key check".toByteArray()).copyOf(16).joinToString("") { "%02x".format(it) }
    }

    fun checkMatches(key: ByteArray, check: String) =
        MessageDigest.isEqual(keyCheck(key).toByteArray(), check.toByteArray())

    fun encrypt(input: InputStream, output: OutputStream, key: ByteArray) {
        val id = ByteArray(ID_BYTES).also(SecureRandom()::nextBytes)
        output.write(MAGIC)
        output.write(id)
        val spec = SecretKeySpec(key, "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val buf = ByteArray(CHUNK)
        var counter = 0
        var n = readFull(input, buf)
        while (true) {
            // Look ahead one byte to know whether this chunk is the last one.
            val next = if (n == CHUNK) input.read() else -1
            val last = next < 0
            cipher.init(Cipher.ENCRYPT_MODE, spec, GCMParameterSpec(TAG_BYTES * 8, nonce(id, counter)))
            cipher.updateAAD(aad(id, counter, last))
            val ct = cipher.doFinal(buf, 0, n)
            output.write(if (last) 1 else 0)
            output.write(ByteBuffer.allocate(4).putInt(ct.size).array())
            output.write(ct)
            if (last) break
            counter++
            buf[0] = next.toByte()
            n = 1 + readFull(input, buf, 1)
        }
        output.flush()
    }

    /** Throws [java.security.GeneralSecurityException] for a wrong key or changed file, [EOFException] when cut off. */
    fun decrypt(input: InputStream, output: OutputStream, key: ByteArray) {
        val head = ByteArray(MAGIC.size + ID_BYTES)
        if (readFull(input, head) != head.size || !head.copyOf(MAGIC.size).contentEquals(MAGIC)) {
            throw IllegalArgumentException("Not a LiteManager encrypted file")
        }
        val id = head.copyOfRange(MAGIC.size, head.size)
        val spec = SecretKeySpec(key, "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val lenBuf = ByteArray(5)
        val ct = ByteArray(CHUNK + TAG_BYTES)
        var counter = 0
        while (true) {
            if (readFull(input, lenBuf) != 5) throw EOFException("File is cut off")
            val last = lenBuf[0].toInt() == 1
            val len = ByteBuffer.wrap(lenBuf, 1, 4).int
            if (len < TAG_BYTES || len > ct.size) throw IllegalArgumentException("Damaged file")
            if (readFull(input, ct, 0, len) != len) throw EOFException("File is cut off")
            cipher.init(Cipher.DECRYPT_MODE, spec, GCMParameterSpec(TAG_BYTES * 8, nonce(id, counter)))
            cipher.updateAAD(aad(id, counter, last))
            output.write(cipher.doFinal(ct, 0, len))
            if (last) break
            counter++
        }
        output.flush()
    }

    private fun nonce(id: ByteArray, counter: Int) = ByteBuffer.allocate(12).put(id).putInt(counter).array()

    private fun aad(id: ByteArray, counter: Int, last: Boolean) =
        ByteBuffer.allocate(MAGIC.size + ID_BYTES + 5).put(MAGIC).put(id).putInt(counter).put(if (last) 1 else 0).array()

    private fun readFull(input: InputStream, buf: ByteArray, off: Int = 0, len: Int = buf.size - off): Int {
        var total = 0
        while (total < len) {
            val r = input.read(buf, off + total, len - total)
            if (r < 0) break
            total += r
        }
        return total
    }
}

/** A key for encrypting backups: derived from the password with a salt kept in meta.json. */
class StreamKey(val salt: ByteArray, val iterations: Int, val key: ByteArray) {
    val check: String get() = StreamCrypto.keyCheck(key)
    val hex: String get() = key.joinToString("") { "%02x".format(it) }
}

/**
 * Deriving a key takes about a second on purpose (PBKDF2), so keys are kept for as long as
 * LiteManager runs: one for new backups per password, and one per salt for restoring.
 */
object StreamKeys {
    private val forBackup = HashMap<String, StreamKey>()
    private val forRestore = HashMap<String, StreamKey>()

    private fun id(password: String) =
        MessageDigest.getInstance("SHA-256").digest(password.toByteArray()).joinToString("") { "%02x".format(it) }

    @Synchronized
    fun forBackup(password: String): StreamKey = forBackup.getOrPut(id(password)) {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        StreamKey(salt, BackupCrypto.ITERATIONS, BackupCrypto.deriveRaw(password, salt, BackupCrypto.ITERATIONS))
    }

    /** The key for an encrypted backup, or null when [password] isn't the one it was made with. */
    @Synchronized
    fun forRestore(password: String, salt: ByteArray, iterations: Int, check: String): StreamKey? {
        val cacheKey = id(password) + salt.joinToString("") { "%02x".format(it) } + iterations
        val key = forRestore.getOrPut(cacheKey) { StreamKey(salt, iterations, BackupCrypto.deriveRaw(password, salt, iterations)) }
        return key.takeIf { StreamCrypto.checkMatches(it.key, check) }
    }
}
