package io.github.sjoerd104.litemanager.data

import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/** One tracker found in an app: its name, and how many of the app's classes belong to it. */
data class FoundTracker(val name: String, val classes: Int)

/**
 * Tracker detection like App Manager's: class names in the app's code (and component names)
 * are matched against known tracker packages (assets/trackers.tsv: App Manager's list, based on
 * the Exodus Privacy database).
 */
class TrackerSignatures(lines: List<String>) {
    private class Sig(val prefix: String, val name: String)

    /** Signatures by their first two name parts ("com.facebook"), matched with startsWith. */
    private val byKey = HashMap<String, MutableList<Sig>>()
    /** Signatures starting with "." (like ".adswizz."), matched anywhere in the name. */
    private val anywhere = ArrayList<Sig>()

    init {
        for (line in lines) {
            if (line.isBlank() || line.startsWith("#")) continue
            val sig = line.substringBefore('\t').trim()
            val name = line.substringAfter('\t', "").trim()
            if (sig.isEmpty() || name.isEmpty()) continue
            if (sig.startsWith(".")) anywhere += Sig(sig, name)
            else byKey.getOrPut(key(sig)) { mutableListOf() } += Sig(sig, name)
        }
    }

    private fun key(name: String): String {
        val first = name.indexOf('.')
        if (first < 0) return name
        val second = name.indexOf('.', first + 1)
        return if (second < 0) name else name.substring(0, second)
    }

    /** The tracker [className] belongs to, or null. */
    fun match(className: String): String? {
        byKey[key(className)]?.let { list -> list.firstOrNull { className.startsWith(it.prefix) }?.let { return it.name } }
        return anywhere.firstOrNull { className.contains(it.prefix) }?.name
    }

    /** Trackers in [classNames], most classes first. */
    fun scan(classNames: Sequence<String>): List<FoundTracker> {
        val counts = HashMap<String, Int>()
        for (c in classNames) match(c)?.let { counts[it] = (counts[it] ?: 0) + 1 }
        return counts.map { FoundTracker(it.key, it.value) }.sortedWith(compareByDescending<FoundTracker> { it.classes }.thenBy { it.name })
    }
}

object Trackers {
    private val DEX_NAME = Regex("classes\\d*\\.dex")
    @Volatile private var signatures: TrackerSignatures? = null
    private val cache = HashMap<String, List<FoundTracker>>()

    fun signatures(context: Context): TrackerSignatures = signatures ?: synchronized(this) {
        signatures ?: TrackerSignatures(context.assets.open("trackers.tsv").bufferedReader().readLines()).also { signatures = it }
    }

    /**
     * Trackers in the code of [apks] (base and split APKs; all classes*.dex files). Cached per
     * [cacheKey] (package and version), because big apps take a few seconds.
     */
    fun scanApks(context: Context, cacheKey: String, apks: List<String>): List<FoundTracker> {
        synchronized(cache) { cache[cacheKey] }?.let { return it }
        val sigs = signatures(context)
        val names = sequence {
            for (apk in apks) {
                val zip = runCatching { ZipFile(apk) }.getOrNull() ?: continue
                zip.use { z ->
                    val dexes = z.entries().asSequence().filter { DEX_NAME.matches(it.name) }.toList()
                    for (e in dexes) {
                        val bytes = z.getInputStream(e).use { it.readBytes() }
                        yieldAll(DexClasses.names(bytes))
                    }
                }
            }
        }
        val found = sigs.scan(names)
        synchronized(cache) { cache[cacheKey] = found }
        return found
    }
}

/** Reads the class names defined in a .dex file (only the parts of the format needed for that). */
object DexClasses {
    fun names(dex: ByteArray): List<String> {
        if (dex.size < 0x70 || dex[0] != 'd'.code.toByte() || dex[1] != 'e'.code.toByte() || dex[2] != 'x'.code.toByte()) return emptyList()
        val b = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        val stringIdsOff = b.getInt(0x3C)
        val typeIdsOff = b.getInt(0x44)
        val classDefsSize = b.getInt(0x60)
        val classDefsOff = b.getInt(0x64)
        if (classDefsSize < 0 || classDefsOff < 0 || classDefsOff.toLong() + classDefsSize * 32L > dex.size) return emptyList()
        val out = ArrayList<String>(classDefsSize)
        for (i in 0 until classDefsSize) {
            runCatching {
                val typeIdx = b.getInt(classDefsOff + i * 32)
                val stringIdx = b.getInt(typeIdsOff + typeIdx * 4)
                val dataOff = b.getInt(stringIdsOff + stringIdx * 4)
                // ULEB128 length (in UTF-16 units), then MUTF-8 bytes ending with 0.
                var p = dataOff
                while (dex[p].toInt() and 0x80 != 0) p++
                p++
                var end = p
                while (dex[end] != 0.toByte()) end++
                val desc = String(dex, p, end - p, Charsets.UTF_8) // "Lcom/foo/Bar;"
                if (desc.startsWith("L") && desc.endsWith(";")) out += desc.substring(1, desc.length - 1).replace('/', '.')
            }
        }
        return out
    }
}
