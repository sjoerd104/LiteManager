package io.github.sjoerd104.litemanager.root

import io.github.sjoerd104.litemanager.data.StreamCrypto
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.system.exitProcess

/**
 * Small helper that LiteManager starts with root through `app_process`, inside a shell pipe:
 * `tar … | BackupStream enc <keyfile> > data.tar.gz.enc` and
 * `BackupStream dec <keyfile> < data.tar.gz.enc | tar -x …`. It reads the key (hex) from a
 * root-only file and streams stdin to stdout. Errors go to stderr with exit code 1, so the
 * pipe (run with pipefail) fails too.
 */
object BackupStream {

    @JvmStatic
    fun main(args: Array<String>) {
        val code = try {
            require(args.size == 2 && args[0] in setOf("enc", "dec")) { "usage: enc|dec <keyfile>" }
            val key = File(args[1]).readText().trim().chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            require(key.size == 32) { "bad key file" }
            val input = BufferedInputStream(FileInputStream(FileDescriptor.`in`), 1 shl 16)
            val output = BufferedOutputStream(FileOutputStream(FileDescriptor.out), 1 shl 16)
            if (args[0] == "enc") StreamCrypto.encrypt(input, output, key) else StreamCrypto.decrypt(input, output, key)
            output.flush()
            0
        } catch (t: Throwable) {
            System.err.println("BackupStream: ${t.javaClass.simpleName}: ${t.message}")
            1
        }
        exitProcess(code)
    }
}
