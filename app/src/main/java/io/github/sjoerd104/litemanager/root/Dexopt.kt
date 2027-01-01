package io.github.sjoerd104.litemanager.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What "Optimise" does for one app. */
enum class DexoptMode(val title: String, val description: String) {
    Optimise("Optimise", "What Android does at night: compiles the parts you use (speed-profile)"),
    Full("Full", "Compiles all of the app (speed). Starts and runs a bit faster, takes more storage"),
    Reset("Undo", "Back to how it was installed; Android optimises it again later"),
}

/**
 * App optimisation (dexopt): ART compiling an app's code ahead of time. Long runs go through
 * their own root process, so the shared root shell stays free for the rest of the app meanwhile.
 */
object Dexopt {

    /** Current compiler filter and why, e.g. "speed-profile (bg-dexopt)"; null when unknown. */
    suspend fun status(pkg: String): String? {
        val p = Root.checkPackage(pkg)
        val line = Root.exec("dumpsys package $p | grep -m1 -oE 'status=[a-z-]+\\] ?\\[reason=[a-z-]+'").out.firstOrNull()
            ?: Root.exec("dumpsys package $p | grep -m1 -oE 'status=[a-z-]+'").out.firstOrNull()
            ?: return null
        return parseStatus(line)
    }

    /** "status=speed-profile] [reason=bg-dexopt" → "speed-profile (bg-dexopt)". */
    fun parseStatus(line: String): String? {
        val status = Regex("status=([a-z-]+)").find(line)?.groupValues?.get(1) ?: return null
        val reason = Regex("reason=([a-z-]+)").find(line)?.groupValues?.get(1)
        return if (reason.isNullOrEmpty() || reason == "unknown") status else "$status ($reason)"
    }

    suspend fun run(pkg: String, mode: DexoptMode): CmdResult {
        val p = Root.checkPackage(pkg)
        val cmd = when (mode) {
            DexoptMode.Optimise -> "cmd package compile -r bg-dexopt -f $p"
            DexoptMode.Full -> "cmd package compile -m speed -f $p"
            DexoptMode.Reset -> "cmd package compile --reset $p"
        }
        return checked(apart(cmd))
    }

    /**
     * Android's nightly optimisation job for every app, run now. Takes minutes; Android skips
     * apps that are already done.
     */
    suspend fun all(): CmdResult = jobResult(apart("cmd package bg-dexopt-job"))

    /** The job exits with 0 whatever happened; only its last line says it was cancelled or broke off. */
    fun jobResult(r: CmdResult): CmdResult {
        val bad = r.out.firstOrNull { it.startsWith("Job cancelled") || it.startsWith("Job encountered") }
        return if (r.isSuccess && bad != null) CmdResult(1, r.out, listOf(bad)) else checked(r)
    }

    /** Stops a running [all]; it then returns early. */
    suspend fun cancelAll(): CmdResult = Root.exec("cmd package bg-dexopt-job --cancel")

    /** `cmd package compile` can print "Failure: …" and still exit 0. */
    private fun checked(r: CmdResult): CmdResult =
        if (r.isSuccess && r.out.any { it.startsWith("Failure") || it.startsWith("Error") }) CmdResult(1, r.out, r.err) else r

    /** Runs [cmd] in its own root process (not the shared shell) and waits for it. */
    private suspend fun apart(cmd: String): CmdResult = withContext(Dispatchers.IO) {
        val p = runCatching { ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start() }.getOrElse {
            return@withContext CmdResult(1, emptyList(), listOf(it.message ?: "Couldn't start su"))
        }
        val out = p.inputStream.bufferedReader().readLines()
        CmdResult(p.waitFor(), out, emptyList())
    }
}
