package io.github.sjoerd104.litemanager.data

import android.content.Context
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Proc(val pid: Int, val name: String, val rssKb: Long)

data class RunningApp(val packageName: String, val uid: Int, val processes: List<Proc>) {
    val rssKb: Long get() = processes.sumOf { it.rssKb }

    /** 0 for the main app, 997-999 for ColorOS app clones. */
    val userId: Int get() = uid / 100_000

    /** Unique per app copy, for list keys. */
    val key: String get() = "$packageName@$userId"
}

object RunningApps {

    /** One `ps` line: "UID PID RSS NAME". UID may be numeric or a name like u0_a386. */
    data class PsLine(val uid: Int, val pid: Int, val rssKb: Long, val name: String)

    fun parsePs(lines: List<String>): List<PsLine> = lines.mapNotNull { raw ->
        val parts = raw.trim().split(Regex("\\s+"), limit = 4)
        if (parts.size < 4) return@mapNotNull null
        val uid = parseUid(parts[0]) ?: return@mapNotNull null
        val pid = parts[1].toIntOrNull() ?: return@mapNotNull null
        val rss = parts[2].toLongOrNull() ?: return@mapNotNull null
        PsLine(uid, pid, rss, parts[3])
    }

    /** "10386" → 10386, "u0_a386" → 10386, "u997_a344" → 99710344, "system" → null (not an app). */
    fun parseUid(s: String): Int? {
        s.toIntOrNull()?.let { return it }
        val m = Regex("""^u(\d+)_a(\d+)$""").find(s) ?: return null
        return m.groupValues[1].toInt() * 100_000 + 10_000 + m.groupValues[2].toInt()
    }

    /**
     * Groups app processes (uid ≥ 10000) by package and user, so an app and its
     * clones are separate entries. The process name decides the package
     * ("pkg" or "pkg:service"); sandboxed processes without a package name are skipped.
     */
    fun group(lines: List<PsLine>, knownPackages: Set<String>): List<RunningApp> =
        lines.asSequence()
            .filter { it.uid % 100_000 >= 10_000 }
            .mapNotNull { line ->
                val pkg = line.name.substringBefore(':')
                if (pkg in knownPackages) (pkg to line.uid / 100_000) to line else null
            }
            .groupBy({ it.first }, { it.second })
            .map { (key, procs) ->
                val pkg = key.first
                RunningApp(pkg, procs.first().uid, procs.map { Proc(it.pid, it.name, it.rssKb) }.sortedByDescending { it.rssKb })
            }
            .sortedByDescending { it.rssKb }

    suspend fun load(context: Context, knownPackages: Set<String>): List<RunningApp> = withContext(Dispatchers.IO) {
        val out = Root.exec("ps -A -o UID=,PID=,RSS=,NAME=").out
        group(parsePs(out), knownPackages)
    }
}
