package io.github.sjoerd104.litemanager.data

import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File

/** One logcat line ("threadtime" format). Lines that continue a message keep its level. */
data class LogLine(
    val id: Long,
    val time: String,
    val pid: Int,
    val tid: Int,
    /** V, D, I, W, E, F (or A for assert). */
    val level: Char,
    val tag: String,
    val message: String,
) {
    fun asText() = if (time.isEmpty()) message else "$time $pid $tid $level $tag: $message"
}

enum class LogLevel(val letter: Char, val title: String) {
    Verbose('V', "Verbose"), Debug('D', "Debug"), Info('I', "Info"), Warn('W', "Warning"), Error('E', "Error");

    companion object {
        /** Rank of a level letter, so "Warning and up" can be filtered. */
        fun rank(c: Char): Int = when (c) {
            'V' -> 0
            'D' -> 1
            'I' -> 2
            'W' -> 3
            'E' -> 4
            'F', 'A' -> 5
            else -> 2
        }
    }
}

object LogcatParser {
    // "12-13 13:00:44.376  3350  5003 D Tag name: message". Braces are escaped on purpose:
    // Android's regex engine (ICU) rejects bare ones.
    private val LINE = Regex("""^(\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEFA])\s+(.*?)\s*: (.*)$""")

    /** Parses [raw]; a line without a header (a continued message) gets [previous]'s level. */
    fun parse(raw: String, id: Long, previous: LogLine?): LogLine? {
        if (raw.startsWith("--------- ")) return null // "beginning of main" markers
        val m = LINE.find(raw)
        return if (m != null) {
            val g = m.groupValues
            LogLine(id, g[1], g[2].toIntOrNull() ?: 0, g[3].toIntOrNull() ?: 0, g[4][0], g[5].trim(), g[6])
        } else {
            LogLine(id, "", previous?.pid ?: 0, previous?.tid ?: 0, previous?.level ?: 'I', previous?.tag ?: "", raw)
        }
    }
}

/**
 * Follows logcat through its own root process (not LiteManager's shared root shell, which a
 * never-ending command would block). New lines go to [lines]. [stop] ends the process.
 */
class LogcatStream(private val scope: CoroutineScope) {

    /** Raw lines as they arrive; the screen reads them in batches. */
    val lines = Channel<String>(capacity = 20_000)
    private var process: Process? = null
    private var pid: Int? = null
    private var job: Job? = null

    /**
     * Starts following. [uid] limits it to one app (Android's `logcat --uid`); [buffers] is a
     * comma list like "main,system,crash". The last [backlog] lines are shown first.
     */
    fun start(uid: Int?, buffers: String, backlog: Int = 1000) {
        stop()
        require(buffers.matches(Regex("^[a-z,]+$"))) { "Bad buffer list" }
        val filter = if (uid != null) " --uid=$uid" else ""
        val cmd = "echo LMPID:$$; exec logcat -v threadtime -b $buffers -T $backlog$filter 2>&1"
        job = scope.launch(Dispatchers.IO) {
            val p = runCatching { ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start() }
                .getOrElse {
                    lines.trySend("LiteManager: can't start logcat (${it.message})")
                    return@launch
                }
            process = p
            // Reading ends with an error when stop() closes the process; that's expected.
            runCatching {
                p.inputStream.bufferedReader().useLines { seq ->
                    for (line in seq) {
                        if (!isActive) break
                        if (pid == null && line.startsWith("LMPID:")) {
                            pid = line.removePrefix("LMPID:").trim().toIntOrNull()
                            continue
                        }
                        lines.trySend(line)
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        process?.destroy()
        process = null
        // With some root solutions (a su daemon) the su process isn't logcat itself. Not tied
        // to the screen's scope, which may already be gone when the screen closes.
        pid?.let { p -> Thread { runBlocking { Root.exec("kill $p 2>/dev/null") } }.start() }
        pid = null
    }

    companion object {
        /** Writes [lines] to a file in the share folder, for the share sheet. */
        suspend fun writeForSharing(cacheDir: File, name: String, lines: List<LogLine>): File = withContext(Dispatchers.IO) {
            val dir = File(cacheDir, "share").apply { mkdirs() }
            File(dir, name).apply { bufferedWriter().use { w -> lines.forEach { w.appendLine(it.asText()) } } }
        }
    }
}
