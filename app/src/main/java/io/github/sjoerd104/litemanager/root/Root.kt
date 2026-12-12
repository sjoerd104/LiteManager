package io.github.sjoerd104.litemanager.root

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Output of one root command (or a batch of commands). */
data class CmdResult(
    val code: Int,
    val out: List<String>,
    val err: List<String>,
) {
    val isSuccess get() = code == 0

    /** Short text for a snackbar or dialog when something failed. */
    val message: String
        get() = (err + out).firstOrNull { it.isNotBlank() } ?: "exit code $code"
}

/**
 * Thin wrapper around libsu. One persistent root shell is shared by the whole app.
 *
 * Output always goes through libsu's pipes, never through a file redirect:
 * on ColorOS, `cmd` services fail with FAILED_TRANSACTION when they have to
 * write directly to a file on /sdcard.
 */
object Root {

    // One or more dot-separated parts: the core system package is just "android"
    // (and ColorOS has "oplus"), so a single part must be allowed too.
    private val PACKAGE_NAME = Regex("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*$")

    fun init() {
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(15),
        )
    }

    /**
     * Opens the shell if needed and returns true when it has root.
     *
     * libsu caches the first shell it opens. When root was not granted yet
     * (KernelSU hides `su` until the app is allowed), that cached shell is a
     * plain non-root one, so it is closed first and a new one is opened.
     */
    suspend fun request(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Shell.getCachedShell()?.let { if (!it.isRoot) it.close() }
            Shell.getShell().isRoot
        }.getOrDefault(false)
    }

    suspend fun exec(vararg commands: String): CmdResult = withContext(Dispatchers.IO) {
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        val result = Shell.cmd(*commands).to(out, err).exec()
        CmdResult(result.code, out, err)
    }

    /**
     * Package names are put straight into shell commands, so only accept
     * names that look like real package names (no spaces, quotes or `;`).
     * Throws [IllegalArgumentException] otherwise.
     */
    fun checkPackage(pkg: String): String {
        require(PACKAGE_NAME.matches(pkg)) { "Invalid package name: $pkg" }
        return pkg
    }
}
