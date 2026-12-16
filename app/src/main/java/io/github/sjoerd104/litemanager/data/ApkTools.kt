package io.github.sjoerd104.litemanager.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What an APK (or split bundle) the user picked contains, shown before installing. */
data class ApkPreview(
    val label: String,
    val packageName: String,
    val versionName: String,
    /** Extracted APK files in our cache, base first. */
    val files: List<File>,
) {
    val isSplit get() = files.size > 1
}

object ApkTools {

    private const val MIME_APK = "application/vnd.android.package-archive"

    private fun safeName(s: String) = s.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_')

    /** "GitHub_1.288.0.apk" or ".apks" for split apps. */
    fun exportName(app: AppInfo, split: Boolean) =
        "${safeName(app.label)}_${safeName(app.versionName)}.${if (split) "apks" else "apk"}"

    private fun apkFiles(context: Context, pkg: String): List<File> {
        val ai = context.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
        return listOfNotNull(ai.sourceDir).map(::File) + ai.splitSourceDirs.orEmpty().map(::File)
    }

    /** Writes the APK (or an .apks zip of base + splits) to [out]. [onProgress] gets 0..1. */
    private fun writeApp(files: List<File>, out: OutputStream, onProgress: (Float) -> Unit) {
        val total = files.sumOf { it.length() }.coerceAtLeast(1)
        var done = 0L
        var shown = -1
        fun copy(f: File, to: OutputStream) = f.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                to.write(buf, 0, n)
                done += n
                // Only whole percents, so the screen isn't asked to redraw thousands of times.
                val pct = (done * 100 / total).toInt()
                if (pct != shown) {
                    shown = pct
                    onProgress(pct / 100f)
                }
            }
        }
        if (files.size == 1) {
            copy(files[0], out)
            return
        }
        ZipOutputStream(out).use { zip ->
            files.forEachIndexed { i, f ->
                zip.putNextEntry(ZipEntry(if (i == 0) "base.apk" else f.name))
                copy(f, zip)
                zip.closeEntry()
            }
        }
    }

    private const val EXTRACT_DIR = "LiteManager"

    /** Result of [extract]: the file name, and whether it was already there from an earlier extract. */
    data class Saved(val name: String, val existed: Boolean)

    /**
     * An earlier extract of this exact install in Downloads/LiteManager: same name, finished,
     * made after the app's last update, and (for a single APK) the same size. Null if there's none.
     * Only files LiteManager made itself are visible to it, so a reinstall of LiteManager starts over.
     */
    private fun findExtracted(context: Context, app: AppInfo, name: String, files: List<File>): Uri? = runCatching {
        val col = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DATE_MODIFIED, MediaStore.Downloads.SIZE)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.IS_PENDING} = 0"
        val args = arrayOf(name, "${Environment.DIRECTORY_DOWNLOADS}/$EXTRACT_DIR/")
        val expectedSize = if (files.size == 1) files[0].length() else null
        context.contentResolver.query(col, projection, selection, args, "${MediaStore.Downloads.DATE_MODIFIED} DESC")?.use { c ->
            while (c.moveToNext()) {
                val modifiedMs = c.getLong(1) * 1000
                val size = c.getLong(2)
                if (size > 0 && modifiedMs >= app.lastUpdateTime && (expectedSize == null || size == expectedSize)) {
                    return@use ContentUris.withAppendedId(col, c.getLong(0))
                }
            }
            null
        }
    }.getOrNull()

    /** Saves the app to Downloads/LiteManager, unless the same install is already there. */
    suspend fun extract(context: Context, app: AppInfo, onProgress: (Float) -> Unit = {}): Saved = withContext(Dispatchers.IO) {
        val files = apkFiles(context, app.packageName)
        val name = exportName(app, files.size > 1)
        if (findExtracted(context, app, name, files) != null) return@withContext Saved(name, existed = true)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, if (files.size > 1) "application/zip" else MIME_APK)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$EXTRACT_DIR")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Couldn't create the file in Downloads")
        try {
            resolver.openOutputStream(uri)!!.use { writeApp(files, it, onProgress) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        Saved(name, existed = false)
    }

    /**
     * Share sheet with the APK. An earlier extract of the same install is shared as it is;
     * otherwise it's copied to our cache and shared through FileProvider.
     */
    suspend fun shareIntent(context: Context, app: AppInfo, onProgress: (Float) -> Unit = {}): Intent = withContext(Dispatchers.IO) {
        val files = apkFiles(context, app.packageName)
        val name = exportName(app, files.size > 1)
        val uri: Uri = findExtracted(context, app, name, files) ?: run {
            val dir = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
            val file = File(dir, name)
            file.outputStream().use { writeApp(files, it, onProgress) }
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType(if (files.size > 1) "application/zip" else MIME_APK)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Intent.createChooser(send, "Share ${app.label}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * True for a split bundle (.apks / .xapk / .apkm): a zip holding .apk files.
     * A normal APK is a zip too and may carry an .apk in its assets (e.g. an embedded
     * Wear OS app), so anything with its own AndroidManifest.xml at the root is an APK.
     */
    fun isBundle(entryNames: Sequence<String>): Boolean {
        var hasApk = false
        for (name in entryNames) {
            if (name == "AndroidManifest.xml") return false
            if (name.endsWith(".apk", ignoreCase = true)) hasApk = true
        }
        return hasApk
    }

    /**
     * Copies a picked .apk / .apks / .xapk / .apkm into our cache and reads what's inside.
     * Bundles are zips with several .apk files; OBB data in .xapk files is skipped.
     */
    suspend fun prepare(context: Context, uri: Uri): ApkPreview = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "install").apply { deleteRecursively(); mkdirs() }
        val picked = File(dir, "picked")
        context.contentResolver.openInputStream(uri)!!.use { input -> picked.outputStream().use { input.copyTo(it) } }

        val isZipBundle = ZipInputStream(picked.inputStream()).use { zip -> isBundle(generateSequence { zip.nextEntry }.map { it.name }) }
        val files = if (isZipBundle) {
            val out = mutableListOf<File>()
            ZipInputStream(picked.inputStream()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { e ->
                    val n = e.name.substringAfterLast('/')
                    if (!e.isDirectory && n.endsWith(".apk", ignoreCase = true)) {
                        val f = File(dir, safeName(n))
                        f.outputStream().use { zip.copyTo(it) }
                        out += f
                    }
                }
            }
            picked.delete()
            // base.apk (or the one without "split" / "config." in its name) first.
            out.sortedBy { f ->
                val n = f.name.lowercase()
                if (n == "base.apk" || (!n.startsWith("split") && !n.startsWith("config."))) 0 else 1
            }
        } else {
            listOf(File(dir, "app.apk").also { picked.renameTo(it) })
        }
        require(files.isNotEmpty()) { "No APK found in this file" }

        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(files[0].path, PackageManager.PackageInfoFlags.of(0))
            ?: error("This doesn't look like a valid APK")
        val ai = info.applicationInfo
        val label = ai?.let {
            it.sourceDir = files[0].path
            it.publicSourceDir = files[0].path
            it.loadLabel(pm).toString()
        } ?: info.packageName
        ApkPreview(label, info.packageName, info.versionName ?: "", files)
    }

    /** Installs (or updates) with root. Split bundles use an install session. */
    suspend fun install(preview: ApkPreview): CmdResult {
        val tmp = "/data/local/tmp/litemanager_install"
        Root.exec("rm -rf $tmp && mkdir -p $tmp")
        try {
            val paths = preview.files.mapIndexed { i, f ->
                val dest = "$tmp/$i.apk"
                val cp = Root.exec("cp '${f.path}' $dest && chmod 644 $dest")
                if (!cp.isSuccess) return cp
                dest to f.length()
            }
            if (paths.size == 1) return Root.exec("pm install -r --user 0 ${paths[0].first}")

            val create = Root.exec("pm install-create -r --user 0 -S ${paths.sumOf { it.second }}")
            val session = Regex("""\[(\d+)]""").find(create.out.joinToString(" "))?.groupValues?.get(1)
                ?: return CmdResult(1, create.out, create.err.ifEmpty { listOf("Couldn't create install session") })
            for ((i, p) in paths.withIndex()) {
                val w = Root.exec("pm install-write -S ${p.second} $session $i.apk ${p.first}")
                if (!w.isSuccess) {
                    Root.exec("pm install-abandon $session")
                    return w
                }
            }
            return Root.exec("pm install-commit $session")
        } finally {
            Root.exec("rm -rf $tmp")
        }
    }
}
