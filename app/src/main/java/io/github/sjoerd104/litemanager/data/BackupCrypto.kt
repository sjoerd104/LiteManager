package io.github.sjoerd104.litemanager.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password encryption for backup parts that hold secrets (login tokens).
 *
 * File layout: "LMENC1" | iterations (4 bytes) | salt (16) | IV (12) | AES-256-GCM ciphertext + tag.
 * The key comes from the password with PBKDF2-HMAC-SHA256 and a fresh salt per file, so the
 * file can be restored on any phone (after a clean flash too) with only the password.
 */
object BackupCrypto {

    private val MAGIC = "LMENC1".toByteArray()
    const val ITERATIONS = 310_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val HEADER = 6 + 4 + SALT_BYTES + IV_BYTES

    fun encrypt(plain: ByteArray, password: String, iterations: Int = ITERATIONS): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER).put(MAGIC).putInt(iterations).put(salt).put(iv).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, derive(password, salt, iterations), GCMParameterSpec(128, iv))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    /** The plain bytes, or null when the password is wrong or the file was changed. */
    fun decrypt(blob: ByteArray, password: String): ByteArray? {
        if (blob.size <= HEADER || !blob.copyOfRange(0, 6).contentEquals(MAGIC)) return null
        val buf = ByteBuffer.wrap(blob, 6, HEADER - 6)
        val iterations = buf.int
        if (iterations !in 1_000..10_000_000) return null
        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        val iv = ByteArray(IV_BYTES).also { buf.get(it) }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, derive(password, salt, iterations), GCMParameterSpec(128, iv))
            cipher.updateAAD(blob, 0, HEADER)
            cipher.doFinal(blob, HEADER, blob.size - HEADER)
        } catch (_: AEADBadTagException) {
            null
        }
    }

    private fun derive(password: String, salt: ByteArray, iterations: Int): SecretKey =
        SecretKeySpec(deriveRaw(password, salt, iterations), "AES")

    /** 256-bit key from the password (PBKDF2-HMAC-SHA256). Also used by [StreamKeys]. */
    fun deriveRaw(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

/**
 * The backup password, kept on this phone so backups don't ask for it every time. It's
 * encrypted with a key in LiteManager's own Android Keystore entry. After a clean flash that
 * key is gone, so the password is simply asked again (it's never needed from this store to
 * read a backup: the backup only needs the password itself).
 */
object BackupPassword {

    private const val ALIAS = "backup_password"
    private const val PREFS = "secrets"
    private const val KEY = "backup_password"
    const val MIN_LENGTH = 6

    fun get(context: Context): String? = runCatching {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return null
        val bytes = Base64.getDecoder().decode(stored)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }.getOrNull()

    fun isSet(context: Context) = get(context) != null

    fun set(context: Context, password: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(password.toByteArray())
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, Base64.getEncoder().encodeToString(out)).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }
}
