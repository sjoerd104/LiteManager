package io.github.sjoerd104.litemanager.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** How safe it is to remove an app, as rated by android-debloat-list. */
enum class Removal(val key: String, val title: String, val explanation: String) {
    Delete("delete", "Safe to remove", "It's safe to just get rid of this app."),
    Replace("replace", "Replace", "Remove it, but replace it with something else first."),
    Caution("caution", "Caution", "It might not be safe to remove this app."),
    Unsafe("unsafe", "Unsafe", "Removing this app is unsafe."),
}

/** What the bloatware list says about one package. */
data class BloatInfo(
    val packageName: String,
    val label: String?,
    val list: String,
    val removal: Removal,
    val description: String,
    val warning: String?,
    val dependencies: List<String>,
    val requiredBy: List<String>,
    val links: List<String>,
) {
    /** "OEM", "Google", "AOSP", "Carrier" or "Misc". */
    val listTitle: String
        get() = when (list) {
            "oem" -> "OEM"
            "aosp" -> "AOSP"
            else -> list.replaceFirstChar { it.uppercase() }
        }
}

/**
 * Bloatware descriptions from android-debloat-list by Muntashir Al-Islam (the list App Manager
 * uses), bundled as assets/debloat.json. AGPL-3.0-or-later; GPLv3 section 13 allows combining it
 * with LiteManager. Refresh with scripts/update_debloat_list.py.
 */
object Debloat {

    private const val ASSET = "debloat.json"
    private val lock = Mutex()
    @Volatile private var apps: Map<String, BloatInfo>? = null

    suspend fun info(context: Context, packageName: String): BloatInfo? = all(context)[packageName]

    /** Loads the list once (about 1 MB of JSON) off the main thread. */
    suspend fun all(context: Context): Map<String, BloatInfo> {
        apps?.let { return it }
        return lock.withLock {
            apps ?: withContext(Dispatchers.IO) {
                runCatching {
                    parse(context.assets.open(ASSET).bufferedReader().use { it.readText() })
                }.getOrDefault(emptyMap())
            }.also { apps = it }
        }
    }

    fun parse(json: String): Map<String, BloatInfo> {
        val root = JSONObject(json).getJSONObject("apps")
        val out = HashMap<String, BloatInfo>(root.length() * 2)
        for (id in root.keys()) {
            val o = root.getJSONObject(id)
            out[id] = BloatInfo(
                packageName = id,
                label = o.optString("label").takeIf { it.isNotBlank() && it != id },
                list = o.optString("list", "misc"),
                removal = Removal.entries.find { it.key == o.optString("removal") } ?: Removal.Caution,
                description = o.optString("description").trim(),
                warning = o.optString("warning").trim().ifEmpty { null },
                dependencies = o.optJSONArray("dependencies").strings(),
                requiredBy = o.optJSONArray("required_by").strings(),
                links = o.optJSONArray("web").strings(),
            )
        }
        return out
    }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }
}
