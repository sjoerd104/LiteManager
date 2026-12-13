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
     * Returns (version, notes) when this build is newer than the last one whose notes were seen;
     * null on a fresh install or when there's nothing to show. The notes keep coming back until
     * [markSeen] (the dialog was closed): if the screen is rebuilt right after an update (the
     * updater starts the app again), they mustn't be counted as seen after a split second.
     */
    fun pending(context: Context): Pair<String, String>? {
        val prefs = prefs(context)
        val seen = prefs.getLong(KEY, -1L)
        val current = BuildConfig.VERSION_CODE.toLong()
        if (seen == current) return null
        if (seen > current) {
            markSeen(context)
            return null
        }
        if (seen < 0) {
            // First start of a build with this feature: only an update (not a fresh install) counts.
            val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
            if (info == null || info.firstInstallTime == info.lastUpdateTime) {
                markSeen(context)
                return null
            }
        }
        val version = Updater.currentVersion
        val text = runCatching { context.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() } }.getOrNull()
        val notes = text?.let { section(it, version) }
        if (notes == null) {
            markSeen(context)
            return null
        }
        return version to notes
    }

    /** This build's notes were shown and closed. */
    fun markSeen(context: Context) {
        prefs(context).edit().putLong(KEY, BuildConfig.VERSION_CODE.toLong()).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private const val KEY = "seen_version_code"
}
