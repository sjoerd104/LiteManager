package io.github.sjoerd104.litemanager.data

import android.content.Context
import io.github.sjoerd104.litemanager.BuildConfig

/**
 * "What's new" once after LiteManager was updated (in-app, by hand or through another app):
 * shows this version's part of CHANGELOG.md, which the build puts in the assets.
 */
object WhatsNew {

    /** The lines under "## v[version]" up to the next "## " heading, or null. */
    fun section(changelog: String, version: String): String? {
        val head = "## v$version"
        val lines = changelog.lines()
        val start = lines.indexOfFirst { it == head || it.startsWith("$head ") }
        if (start < 0) return null
        val body = lines.drop(start + 1).takeWhile { !it.startsWith("## ") }
        return body.joinToString("\n").trim().ifEmpty { null }
    }

    /**
     * Returns (version, notes) when this build is newer than the one that last opened;
     * null on a fresh install or when there's nothing to show. Remembers this build either way.
     */
    fun pending(context: Context): Pair<String, String>? {
        val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val seen = prefs.getLong("seen_version_code", -1L)
        val current = BuildConfig.VERSION_CODE.toLong()
        if (seen == current) return null
        prefs.edit().putLong("seen_version_code", current).apply()
        if (seen > current) return null
        if (seen < 0) {
            // First start of a build with this feature: only an update (not a fresh install) counts.
            val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() ?: return null
            if (info.firstInstallTime == info.lastUpdateTime) return null
        }
        val version = Updater.currentVersion
        val text = runCatching { context.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() } }.getOrNull()
            ?: return null
        return section(text, version)?.let { version to it }
    }
}
