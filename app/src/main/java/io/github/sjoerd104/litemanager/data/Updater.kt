package io.github.sjoerd104.litemanager.data

import android.content.Context
import android.content.pm.PackageManager
import io.github.sjoerd104.litemanager.BuildConfig
import io.github.sjoerd104.litemanager.MainActivity
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A published LiteManager release on GitHub. */
data class Release(
    val version: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?,
    val apkSize: Long,
)

/**
 * Update check against GitHub releases. Internet is only used here. Only release builds update
 * themselves; test builds (debug / preview) have another app ID and key, so they only show what
 * the latest release is.
 */
object Updater {
    const val REPO = "sjoerd104/LiteManager"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    /** Set once this process checked; a screen rebuild (dark mode, rotation) doesn't check again. */
    @Volatile private var checkedThisLaunch = false

    val canInstall: Boolean get() = BuildConfig.BUILD_TYPE == "release"
    val currentVersion: String get() = BuildConfig.VERSION_NAME.substringBefore('-')

    /** The release the update dialog shows; null hides it. */
    val dialog = MutableStateFlow<Release?>(null)

    /** "v1.2.3" or "1.2.3-preview" → [1, 2, 3]; null when it isn't a version. */
    fun parseVersion(v: String): List<Int>? {
        val parts = v.trim().removePrefix("v").substringBefore('-').split('.')
        if (parts.isEmpty()) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }

    fun isNewer(latest: String, current: String): Boolean {
        val a = parseVersion(latest) ?: return false
        val b = parseVersion(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Reads GitHub's "latest release" JSON. Drafts and pre-releases don't count. */
    fun parseRelease(json: String): Release? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val tag = o.optString("tag_name").takeIf { parseVersion(it) != null } ?: return null
        val assets = o.optJSONArray("assets")
        var url: String? = null
        var size = 0L
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) {
                    url = a.optString("browser_download_url").takeIf { it.startsWith("https://") }
                    size = a.optLong("size")
                    break
                }
            }
        }
        return Release(
            version = tag.removePrefix("v"),
            notes = o.optString("body").trim(),
            pageUrl = o.optString("html_url").ifEmpty { "https://github.com/$REPO/releases" },
            apkUrl = url,
            apkSize = size,
        )
    }

    /** Latest release, or null when there's none yet. Throws on network errors. */
    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val c = (URL(API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "LiteManager/${BuildConfig.VERSION_NAME}")
        }
        try {
            when (c.responseCode) {
                404 -> null
                200 -> parseRelease(c.inputStream.bufferedReader().use { it.readText() })
                else -> error("GitHub answered ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    /** For the automatic check: once each time LiteManager starts, and only in release builds. */
    fun autoCheckDue(): Boolean {
        if (!canInstall || checkedThisLaunch) return false
        checkedThisLaunch = true
        return true
    }

    /** Checks and returns the release if it's newer than this build. */
    suspend fun checkNewer(context: Context): Release? {
        val r = latest()
        prefs(context).edit().putLong("last_check", System.currentTimeMillis()).apply()
        return r?.takeIf { isNewer(it.version, currentVersion) }
    }

    /** Downloads the release APK into our cache. [onProgress] gets 0..1 (or -1 if the size is unknown). */
    suspend fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val url = release.apkUrl ?: error("This release has no APK")
        val dir = File(context.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "LiteManager-v${release.version}.apk")
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "LiteManager/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (c.responseCode != 200) error("Download failed (${c.responseCode})")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress(if (total > 0) (done.toFloat() / total).coerceAtMost(1f) else -1f)
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        file
    }

    /**
     * Checks the downloaded APK before root installs it: same app, newer, and signed with the
     * same key as this install. Returns an error message, or null when it's fine.
     */
    fun verify(context: Context, file: File): String? {
        val pm = context.packageManager
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        val apk = pm.getPackageArchiveInfo(file.path, flags) ?: return "The download isn't a valid APK"
        val own = pm.getPackageInfo(context.packageName, flags)
        if (apk.packageName != context.packageName) return "The download is a different app (${apk.packageName})"
        if (apk.longVersionCode <= own.longVersionCode) return "The download isn't newer than this version"
        val theirs = apk.signingInfo?.apkContentsSigners?.toSet()
        val ours = own.signingInfo?.apkContentsSigners?.toSet()
        if (theirs.isNullOrEmpty() || theirs != ours) return "The download isn't signed with LiteManager's key"
        return null
    }

    /**
     * Installs with root from a script that leaves LiteManager's process group first, so it keeps
     * going when Android closes the old version, and opens the new one afterwards. Returns the
     * reason if it failed; on success Android closes this app (null if it somehow didn't).
     */
    suspend fun install(context: Context, file: File): String? {
        val tmp = "/data/local/tmp/litemanager_update"
        val component = "${context.packageName}/${MainActivity::class.java.name}"
        val script = """
            echo $$ > /sys/fs/cgroup/cgroup.procs 2>/dev/null || echo $$ > /acct/cgroup.procs 2>/dev/null
            pm install -r $tmp/update.apk > $tmp/log 2>&1
            r=$?
            rm -f $tmp/update.apk
            [ ${'$'}r = 0 ] && am start -n $component > /dev/null 2>&1
            echo "LM_EXIT:${'$'}r" >> $tmp/log
        """.trimIndent()
        // One chain, so nothing starts when copying fails.
        val prep = Root.exec(
            "rm -rf $tmp && mkdir -p $tmp && cp '${file.path}' $tmp/update.apk && chmod 644 $tmp/update.apk && " +
                "cat > $tmp/run.sh <<'LMEOF'\n$script\nLMEOF",
        )
        if (!prep.isSuccess) return prep.err.firstOrNull() ?: "Couldn't prepare the install"
        Root.exec("nohup sh $tmp/run.sh < /dev/null > /dev/null 2>&1 &")
        // On success Android closes this app before the loop ends.
        repeat(240) {
            delay(500)
            val log = Root.exec("cat $tmp/log 2>/dev/null").out
            val exit = log.lastOrNull { it.startsWith("LM_EXIT:") } ?: return@repeat
            if (exit == "LM_EXIT:0") return null
            return log.firstOrNull { it.contains("Failure") } ?: log.firstOrNull() ?: "Install failed"
        }
        return "The install didn't finish in time"
    }
}
