package io.github.sjoerd104.litemanager.root

import android.content.Context
import android.content.pm.PackageManager
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.data.BackupCrypto
import io.github.sjoerd104.litemanager.data.Permissions
import io.github.sjoerd104.litemanager.data.StreamKey
import io.github.sjoerd104.litemanager.data.StreamKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/** Which parts of an app go into a backup (or come back on restore). */
data class BackupParts(
    val apk: Boolean = true,
    val data: Boolean = true,
    /** Android/data/<pkg> on internal storage. */
    val external: Boolean = false,
    /** Android/obb/<pkg>, mostly game files. */
    val obb: Boolean = false,
    /** The app's Android accounts (logins), encrypted with the backup password. */
    val accounts: Boolean = false,
    /** Batch backups: leave apps whose backup is still up to date (see [Backups.isUpToDate]). */
    val onlyChanged: Boolean = false,
) {
    val isEmpty get() = !apk && !data && !external && !obb && !accounts
}

/**
 * How an encrypted backup was made: the salt and PBKDF2 iterations for the key, and a short
 * check value that tells a wrong password apart before anything is restored.
 */
data class BackupEncryption(val salt: String, val iterations: Int, val check: String)

/** What one backup folder holds, read from its meta.json. */
data class BackupMeta(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    /** 0 = main app, 997-999 = ColorOS app clone. */
    val user: Int,
    val time: Long,
    /** APK file names in the folder, base.apk first. */
    val apks: List<String>,
    /** data, user_de, external, obb, accounts: the archives that exist. */
    val archives: List<String>,
    /** Runtime permissions that were granted, granted again on restore. */
    val permissions: List<String>,
    val sizeBytes: Long,
    /** Folder of this backup; filled in when listing, not stored. */
    val dir: String = "",
    /**
     * Android Keystore keys the app had (locked to the phone, never in a backup). More than 0
     * means it may ask to sign in again after a reinstall or clean flash.
     */
    val keystoreKeys: Int = 0,
    /** Exempt from battery optimization ("Unrestricted"); set again on restore. */
    val batteryUnrestricted: Boolean = false,
    /** The app's Android ID (SSAID) on this user; written back after a clean flash. */
    val ssaid: String? = null,
    /** "Run in background" app op when it was set (allow / ignore); set again on restore. */
    val backgroundMode: String? = null,
    /** Set when the APKs and archives are encrypted with the backup password (files end in .enc). */
    val encryption: BackupEncryption? = null,
) {
    val parts get() = BackupParts(
        apk = apks.isNotEmpty(),
        data = "data" in archives || "user_de" in archives,
        external = "external" in archives,
        obb = "obb" in archives,
        accounts = ACCOUNTS in archives,
    )

    companion object {
        /** Archive name (file accounts.enc) of the encrypted Android accounts. */
        const val ACCOUNTS = "accounts"
    }
}

/**
 * Backup and restore of apps with root, one version per app (a new backup replaces the old
 * one only after it finished). A backup is a folder per app (and per clone user):
 *
 * - meta.json, base.apk + split APKs
 * - data.tar.gz (/data/user/<u>/<pkg>), user_de.tar.gz (/data/user_de/<u>/<pkg>),
 *   both without cache, code_cache and oat
 * - optional external.tar.gz (Android/data/<pkg> without cache) and obb.tar.gz
 * - optional accounts.enc: the app's Android accounts, encrypted with the backup password
 *
 * Restore follows Neo Backup's approach: keep the app's own data folder (so Android's
 * owner and SELinux label stay right), empty it apart from the caches, unpack, then give
 * everything the folder's owner and label again. The data that was there is set aside inside
 * the folder until every archive is in place, and put back when something fails.
 */
object Backups {

    /** Default location: Internal storage/LiteManager/Backups, written below FUSE. */
    const val DEFAULT_DIR = "/data/media/0/LiteManager/Backups"

    private const val MEDIA_RW_GID = 1023
    private const val EXT_DATA_RW_GID = 1078
    private const val EXT_OBB_RW_GID = 1079
    private const val MEDIA_CONTEXT = "u:object_r:media_rw_data_file:s0"
    /**
     * Top-level entries never saved (and left alone on restore): caches, and "oat" (ART's
     * compiled copy of code the app loads itself; rebuilt by Android, and stale after an update).
     */
    private val CACHE_DIRS = listOf("cache", "code_cache", "oat")

    /** Inside an app's folder during a restore: its data while being set aside, and once all of it is. */
    private const val MOVING = ".litemanager_moving"
    private const val ASIDE = ".litemanager_old"

    /** `find` filter for what a backup holds: everything but the caches and the two folders above. */
    private val OWN_DATA = (CACHE_DIRS + MOVING + ASIDE).joinToString(" ", prefix = "-mindepth 1 -maxdepth 1 ") { "! -name $it" }

    /** In the backup location: a backup being made, and the previous one while it's replaced. */
    private const val TMP_PREFIX = ".litemanager_tmp_"
    private const val OLD_PREFIX = ".litemanager_old_"

    // ---- pure helpers (unit tested) ----

    /** Shell single-quoting, for paths the user picked (they may contain spaces). */
    fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"

    /** Folder name: the package, plus "@997" for a clone. */
    fun folderName(pkg: String, user: Int) = if (user == 0) pkg else "$pkg@$user"

    /**
     * Turns a folder picked with Android's folder picker into a path root can write to.
     * "primary:Backups/Apps" → /data/media/0/Backups/Apps; "1A2B-3C4D:x" → /mnt/media_rw/1A2B-3C4D/x.
     * Null for anything else (cloud folders and so on).
     */
    fun pathFromTreeDocId(authority: String?, docId: String?): String? {
        if (authority != "com.android.externalstorage.documents" || docId == null) return null
        val volume = docId.substringBefore(':')
        val rel = docId.substringAfter(':', "").trim('/')
        val base = when {
            volume == "primary" -> "/data/media/0"
            volume.matches(Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) -> "/mnt/media_rw/$volume"
            else -> return null
        }
        return if (rel.isEmpty()) base else "$base/$rel"
    }

    /**
     * Whether backups may go to [path]: a folder on internal storage or an SD card, not the whole
     * storage and not the folders Android keeps for apps. Checked for picked and imported locations.
     */
    fun isUsableDir(path: String): Boolean {
        val rel = Regex("^(?:/data/media/0|/mnt/media_rw/[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})/(.+)$").find(path)?.groupValues?.get(1)?.trim('/')
        if (rel.isNullOrBlank() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return false
        return listOf("android/data", "android/obb").none { rel.lowercase() == it || rel.lowercase().startsWith("$it/") }
    }

    /** "/data/media/0/x" → "Internal storage/x" for showing to people. */
    fun displayPath(path: String): String = when {
        path == "/data/media/0" -> "Internal storage"
        path.startsWith("/data/media/0/") -> "Internal storage/" + path.removePrefix("/data/media/0/")
        path.startsWith("/mnt/media_rw/") -> "SD card " + path.removePrefix("/mnt/media_rw/")
        else -> path
    }

    fun metaToJson(m: BackupMeta): String = JSONObject()
        .put("format", 1)
        .put("package", m.packageName)
        .put("label", m.label)
        .put("versionName", m.versionName)
        .put("versionCode", m.versionCode)
        .put("user", m.user)
        .put("time", m.time)
        .put("apks", JSONArray(m.apks))
        .put("archives", JSONArray(m.archives))
        .put("permissions", JSONArray(m.permissions))
        .put("size", m.sizeBytes)
        .put("keystoreKeys", m.keystoreKeys)
        .put("batteryUnrestricted", m.batteryUnrestricted)
        .apply { m.ssaid?.let { put("ssaid", it) } }
        .apply { m.backgroundMode?.let { put("backgroundMode", it) } }
        .apply {
            m.encryption?.let { e ->
                put("encryption", JSONObject().put("salt", e.salt).put("iterations", e.iterations).put("check", e.check))
            }
        }
        .toString(1)

    fun metaFromJson(json: String, dir: String): BackupMeta? = runCatching {
        val o = JSONObject(json)
        fun list(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        BackupMeta(
            packageName = o.getString("package"),
            label = o.optString("label", o.getString("package")),
            versionName = o.optString("versionName"),
            versionCode = o.optLong("versionCode"),
            user = o.optInt("user", 0),
            time = o.optLong("time"),
            apks = list("apks"),
            archives = list("archives"),
            permissions = list("permissions"),
            sizeBytes = o.optLong("size"),
            dir = dir,
            keystoreKeys = o.optInt("keystoreKeys"),
            batteryUnrestricted = o.optBoolean("batteryUnrestricted"),
            ssaid = o.optString("ssaid").takeIf { it.isNotEmpty() },
            backgroundMode = o.optString("backgroundMode").takeIf { it == "allow" || it == "ignore" },
            encryption = o.optJSONObject("encryption")?.let { e ->
                BackupEncryption(e.getString("salt"), e.getInt("iterations"), e.getString("check"))
            },
        )
    }.getOrNull()

    /** Splits the output of [list]'s shell loop into (folder, meta.json text) pairs. */
    fun splitListing(lines: List<String>): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        var dir: String? = null
        val sb = StringBuilder()
        for (line in lines) {
            if (line.startsWith("##DIR ")) {
                dir?.let { out += it to sb.toString() }
                dir = line.removePrefix("##DIR ").trim().trimEnd('/')
                sb.clear()
            } else {
                sb.append(line).append('\n')
            }
        }
        dir?.let { out += it to sb.toString() }
        return out
    }

    /**
     * Puts the finished backup [tmp] at [dir]. The previous backup moves to [old] first and is only
     * deleted once the new one is in place; when that fails it's moved back.
     */
    fun swapScript(dir: String, tmp: String, old: String): String =
        "( if [ -e ${q(dir)} ]; then rm -rf ${q(old)} && mv ${q(dir)} ${q(old)} || exit 1; fi; " +
            "if mv ${q(tmp)} ${q(dir)}; then rm -rf ${q(old)}; exit 0; fi; " +
            "[ ! -e ${q(dir)} ] && [ -e ${q(old)} ] && mv ${q(old)} ${q(dir)}; exit 1 )"

    /** Brings back previous backups of a swap that was cut off halfway (phone off, app killed). */
    private fun finishSwaps(root: String) =
        "for o in ${q(root)}/$OLD_PREFIX*/; do o=\"\${o%/}\"; d=${q(root)}/\"\${o##*/$OLD_PREFIX}\"; " +
            "if [ -d \"\$o\" ] && [ ! -e \"\$d\" ]; then mv \"\$o\" \"\$d\"; fi; done; "

    /** Sets the app's data in [target] aside (caches stay). Fails when anything is left behind. */
    fun setAsideScript(target: String): String =
        "( cd ${q(target)} && mkdir $MOVING && find . $OWN_DATA -exec mv -f {} $MOVING/ \\; && " +
            "[ -z \"\$(find . $OWN_DATA)\" ] && mv $MOVING $ASIDE )"

    /**
     * Undoes [setAsideScript] and whatever was unpacked after it. Does nothing when no data is set
     * aside, so it's also right after a restore that was cut off halfway.
     */
    fun putBackScript(target: String): String =
        "( cd ${q(target)} || exit 1; " +
            "if [ -d $ASIDE ]; then find . $OWN_DATA -exec rm -rf {} + ; mv $ASIDE $MOVING || exit 1; fi; " +
            "if [ -d $MOVING ]; then find $MOVING -mindepth 1 -maxdepth 1 -exec mv -f {} . \\; ; rmdir $MOVING || exit 1; fi )"

    // ---- data folders ----

    private fun dataDir(user: Int, pkg: String) = "/data/user/$user/$pkg"
    private fun deDir(user: Int, pkg: String) = "/data/user_de/$user/$pkg"
    private fun extDir(user: Int, pkg: String) = "/data/media/$user/Android/data/$pkg"
    private fun obbDir(user: Int, pkg: String) = "/data/media/$user/Android/obb/$pkg"

    private fun sourceFor(archive: String, user: Int, pkg: String) = when (archive) {
        "data" -> dataDir(user, pkg)
        "user_de" -> deDir(user, pkg)
        "external" -> extDir(user, pkg)
        else -> obbDir(user, pkg)
    }

    // ---- backup ----

    /**
     * Which optional parts [pkg] has for [user]: external data (Android/data with more than
     * a cache folder) and OBB files. APK and app data always exist for an installed app.
     */
    /** File name on disk: encrypted backups add ".enc". */
    fun fileName(name: String, encrypted: Boolean) = if (encrypted) "$name.enc" else name

    /** Runs [BackupStream] with root inside a shell pipe ("enc", "dec" or "test" with the key file). */
    private fun streamCmd(context: Context, mode: String, keyFile: String) =
        "CLASSPATH=${q(context.applicationInfo.sourceDir)} app_process /system/bin ${BackupStream::class.java.name} $mode $keyFile"

    /** Writes the key to a root-only file for [BackupStream]; null when that fails. */
    private suspend fun writeKey(key: StreamKey): String? {
        val file = "/data/local/tmp/litemanager_key_${System.nanoTime()}"
        return file.takeIf { Root.exec("( umask 077; echo ${key.hex} > $file )").isSuccess }
    }

    suspend fun available(pkg: String, user: Int = 0): BackupParts {
        val p = Root.checkPackage(pkg)
        val out = Root.exec(
            "e=0; o=0; [ -n \"\$(ls -A ${q(extDir(user, p))} 2>/dev/null | grep -v -x cache)\" ] && e=1; " +
                "[ -n \"\$(ls -A ${q(obbDir(user, p))} 2>/dev/null)\" ] && o=1; echo \$e \$o",
        ).out.firstOrNull()?.trim()?.split(' ')
        return BackupParts(apk = true, data = true, external = out?.getOrNull(0) == "1", obb = out?.getOrNull(1) == "1")
    }

    /** Lists the backups in [root], newest first. */
    suspend fun list(root: String): List<BackupMeta> {
        val r = Root.exec(finishSwaps(root) + "for d in ${q(root)}/*/; do [ -f \"\$d/meta.json\" ] && echo \"##DIR \$d\" && cat \"\$d/meta.json\" && echo; done")
        return splitListing(r.out).mapNotNull { (dir, json) -> metaFromJson(json, dir) }.sortedByDescending { it.time }
    }

    /**
     * True when [app]'s backup for [user] in [root] still matches it, so backing up again would
     * give the same result: same version, not updated since, the same parts and encryption,
     * and nothing in its data folders written since the backup was made (caches don't count).
     * With [BackupParts.accounts] the saved logins must be the ones the app has now. A backup made
     * with another [password], or with files missing, doesn't count as up to date.
     */
    suspend fun isUpToDate(
        context: Context, app: AppInfo, user: Int, parts: BackupParts, root: String, encrypted: Boolean, password: String?,
    ): Boolean {
        val pkg = Root.checkPackage(app.packageName)
        val meta = find(root, pkg, user) ?: return false
        if (meta.versionCode != app.versionCode || app.lastUpdateTime > meta.time) return false
        if ((meta.encryption != null) != encrypted) return false
        if (meta.encryption != null && !opens(meta.encryption, password)) return false
        if (parts.apk && meta.apks.isEmpty()) return false
        if (parts.data && "data" !in meta.archives) return false
        val avail = available(pkg, user)
        if (parts.external && avail.external && "external" !in meta.archives) return false
        if (parts.obb && user == 0 && avail.obb && "obb" !in meta.archives) return false
        val dirs = buildList {
            if (parts.data) { add(dataDir(user, pkg)); add(deDir(user, pkg)) }
            if (parts.external) add(extDir(user, pkg))
            if (parts.obb && user == 0) add(obbDir(user, pkg))
        }
        val files = meta.apks.map { fileName(it, encrypted) } +
            meta.archives.map { if (it == BackupMeta.ACCOUNTS) "accounts.enc" else fileName("$it.tar.gz", encrypted) }
        // Only this exact answer means unchanged; a check that failed means: back it up again.
        if (Root.exec(unchangedScript(meta.dir, files, dirs)).out != listOf(UNCHANGED)) return false
        return !parts.accounts || password == null || loginsSaved(context, meta, pkg, user, password)
    }

    private const val NOTHING = "@@nothing"

    /**
     * Writes what's in [src] to the file [list]. Prints [NOTHING] when the folder isn't there or
     * is empty; fails when it can't be read, so a backup never leaves it out without a word.
     */
    fun listScript(src: String, list: String): String =
        "( if [ ! -d ${q(src)} ]; then echo $NOTHING; exit 0; fi; " +
            "cd ${q(src)} && find . $OWN_DATA -print0 > ${q(list)} || exit 1; [ -s ${q(list)} ] || echo $NOTHING )"

    private const val UNCHANGED = "@@unchanged"

    /**
     * Prints [UNCHANGED] when the backup in [dir] has all its [files] and nothing (file or folder)
     * in [sources] is newer than its meta.json, skipping cache folders. Sources that don't exist
     * are fine; a source that can't be read counts as changed.
     */
    fun unchangedScript(dir: String, files: List<String>, sources: List<String>): String {
        val d = dir.trimEnd('/')
        val complete = (files + "meta.json").joinToString(" && ") { "[ -s ${q("$d/$it")} ]" }
        val scan = sources.joinToString("; ") {
            "[ ! -d ${q(it)} ] || find ${q(it)} \\( -name cache -o -name code_cache \\) -prune -o -newer ${q("$d/meta.json")} -print 2>/dev/null || echo unreadable"
        }.ifEmpty { "true" }
        return "if $complete && [ -z \"\$( { $scan; } | head -n 1)\" ]; then echo $UNCHANGED; else echo changed; fi"
    }

    /** Whether [password] is the one a backup was encrypted with. */
    private suspend fun opens(e: BackupEncryption, password: String?): Boolean = withContext(Dispatchers.Default) {
        val salt = runCatching { Base64.getDecoder().decode(e.salt) }.getOrNull()
        password != null && salt != null && StreamKeys.forRestore(password, salt, e.iterations, e.check) != null
    }

    /** True when the app has no logins now, or [meta] holds the same ones, readable with [password]. */
    private suspend fun loginsSaved(context: Context, meta: BackupMeta, pkg: String, user: Int, password: String): Boolean {
        val now = runCatching { Accounts.read(context, pkg, user) }.getOrNull() ?: return false
        if (now.isEmpty()) return true
        if (BackupMeta.ACCOUNTS !in meta.archives) return false
        val read = Root.exec("base64 -w 0 ${q("${meta.dir.trimEnd('/')}/accounts.enc")}")
        val saved = withContext(Dispatchers.Default) {
            runCatching {
                BackupCrypto.decrypt(Base64.getDecoder().decode(read.out.joinToString("").trim()), password)?.let { Accounts.fromJson(String(it)) }
            }.getOrNull()
        }
        return saved?.toSet() == now.toSet()
    }

    suspend fun find(root: String, pkg: String, user: Int): BackupMeta? {
        val dir = "$root/${folderName(Root.checkPackage(pkg), user)}"
        val r = Root.exec("cat ${q("$dir/meta.json")}")
        return if (r.isSuccess) metaFromJson(r.out.joinToString("\n"), dir) else null
    }

    /**
     * Backs up [app] for [user] into [root]. Works in a hidden folder of its own and swaps it in
     * at the end, so a failed backup never destroys the previous one. A folder with the app's
     * name that isn't a LiteManager backup (say, another backup app's) is never replaced.
     */
    suspend fun backup(
        context: Context,
        app: AppInfo,
        user: Int,
        parts: BackupParts,
        root: String,
        password: String? = null,
        system: SystemSnapshot = SystemSnapshot.EMPTY,
        /** Encrypts the APKs and archives when set (see [StreamCrypto]). */
        key: StreamKey? = null,
    ): CmdResult {
        val pkg = Root.checkPackage(app.packageName)
        val dir = "$root/${folderName(pkg, user)}"
        val tmp = "$root/$TMP_PREFIX${folderName(pkg, user)}"
        Root.exec(finishSwaps(root))
        if (!isOurs(dir, pkg)) {
            return CmdResult(1, emptyList(), listOf("${displayPath(dir)} holds other files, pick another backup location in Settings"))
        }
        val prepare = Root.exec("rm -rf ${q(tmp)} && mkdir -p ${q(tmp)}")
        if (!prepare.isSuccess) return prepare
        val keyFile = if (key != null) writeKey(key) ?: return fail(tmp, "Can't prepare encryption") else null
        try {
            return backupInto(context, app, pkg, user, parts, root, dir, tmp, password, system, key, keyFile)
        } finally {
            keyFile?.let { Root.exec("rm -f $it") }
        }
    }

    /** True when [dir] is free to (re)place: not there, empty, or a LiteManager backup of [pkg]. */
    private suspend fun isOurs(dir: String, pkg: String): Boolean {
        val r = Root.exec(
            "if [ ! -e ${q(dir)} ]; then echo @@free; elif l=\$(ls -A ${q(dir)}) && [ -z \"\$l\" ]; then echo @@free; " +
                "else cat ${q("$dir/meta.json")}; fi",
        )
        return r.out.firstOrNull() == "@@free" || metaFromJson(r.out.joinToString("\n"), dir)?.packageName == pkg
    }

    private suspend fun backupInto(
        context: Context,
        app: AppInfo,
        pkg: String,
        user: Int,
        parts: BackupParts,
        root: String,
        dir: String,
        tmp: String,
        password: String?,
        system: SystemSnapshot,
        key: StreamKey?,
        keyFile: String?,
    ): CmdResult {
        val encrypted = keyFile != null

        // APKs: base.apk plus splits under their own names (split_config.arm64_v8a.apk, ...).
        val apks = mutableListOf<String>()
        if (parts.apk) {
            val ai = runCatching { context.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)) }.getOrNull()
                ?: return fail(tmp, "App not found")
            val files = listOf(ai.sourceDir to "base.apk") + ai.splitSourceDirs.orEmpty().map { it to it.substringAfterLast('/') }
            for ((src, name) in files) {
                val dest = q("$tmp/${fileName(name, encrypted)}")
                val cp = Root.exec(if (keyFile != null) "${streamCmd(context, "enc", keyFile)} < ${q(src)} > $dest" else "cp ${q(src)} $dest")
                if (!cp.isSuccess) return fail(tmp, "Copying $name failed: ${cp.message}")
                apks += name
            }
        }

        // Archives. "cd" + a find list keeps cache folders out and paths relative.
        val wanted = buildList {
            if (parts.data) { add("data"); add("user_de") }
            if (parts.external) add("external")
            if (parts.obb && user == 0) add("obb")
        }
        val archives = mutableListOf<String>()
        for (name in wanted) {
            val src = sourceFor(name, user, pkg)
            val list = "$tmp/.$name.list"
            val archive = "$tmp/${fileName("$name.tar.gz", encrypted)}"
            // Everything runs in a subshell "( … )": libsu keeps one shell open, so a plain
            // "exit" or "cd" would end or move that shared shell.
            val find = Root.exec(listScript(src, list))
            if (!find.isSuccess) return fail(tmp, "Reading $name failed: ${find.message}")
            if (NOTHING in find.out) {
                // Android makes both data folders for every app, so only one of them means the other is locked.
                if (name == "data" && Root.exec("[ -d ${q(deDir(user, pkg))} ]").isSuccess && !Root.exec("[ -d ${q(src)} ]").isSuccess) {
                    return fail(tmp, "The app's data can't be reached (is this profile locked?)")
                }
                Root.exec("rm -f ${q(list)}")
                continue // folder missing or empty: nothing to save
            }
            val pack = if (keyFile != null) {
                "set -o pipefail; cd ${q(src)} && tar -czf - --null -T ${q(list)} | ${streamCmd(context, "enc", keyFile)} > ${q(archive)}"
            } else {
                "cd ${q(src)} && tar -czf ${q(archive)} --null -T ${q(list)}"
            }
            val tar = Root.exec("( $pack; r=\$?; rm -f ${q(list)}; exit \$r )")
            if (!tar.isSuccess) return fail(tmp, "Packing $name failed: ${tar.message}")
            archives += name
        }

        // Android accounts: only the app's own account types, encrypted with the password.
        val notes = mutableListOf<String>()
        if (parts.accounts && password != null) {
            val saved = runCatching { Accounts.read(context, pkg, user) }
            saved.onFailure { notes += "logins not saved: ${it.message}" }
            val list = saved.getOrDefault(emptyList())
            if (list.isNotEmpty()) {
                val enc = BackupCrypto.encrypt(Accounts.toJson(list).toByteArray(), password)
                val b64 = Base64.getEncoder().encodeToString(enc)
                val w = Root.exec("echo $b64 | base64 -d > ${q("$tmp/accounts.enc")}")
                if (!w.isSuccess) return fail(tmp, "Saving logins failed: ${w.message}")
                archives += BackupMeta.ACCOUNTS
            }
        }

        val grants = Permissions.parseUserGrants(Root.exec("dumpsys package $pkg").out, user)
            ?.filterValues { it }?.keys?.toList().orEmpty()
        val size = Root.exec("du -sk ${q(tmp)}").out.firstOrNull()?.trim()?.substringBefore('\t')?.substringBefore(' ')?.toLongOrNull()?.times(1024) ?: 0
        val uid = user * 100_000 + app.uid % 100_000
        val meta = BackupMeta(
            pkg, app.label, app.versionName, app.versionCode, user, System.currentTimeMillis(), apks, archives, grants, size,
            keystoreKeys = system.keystoreKeys[uid] ?: 0,
            batteryUnrestricted = user == 0 && pkg in system.batteryUnrestricted,
            ssaid = runCatching { Ssaid.get(pkg, user) }.getOrNull(),
            backgroundMode = runCatching {
                AppOps.get(pkg, user).firstOrNull { it.name == "RUN_ANY_IN_BACKGROUND" }?.mode
            }.getOrNull()?.takeIf { it == "allow" || it == "ignore" },
            encryption = key?.let { BackupEncryption(Base64.getEncoder().encodeToString(it.salt), it.iterations, it.check) },
        )
        val b64 = Base64.getEncoder().encodeToString(metaToJson(meta).toByteArray())
        val write = Root.exec("echo $b64 | base64 -d > ${q("$tmp/meta.json")}")
        if (!write.isSuccess) return fail(tmp, "Writing meta.json failed: ${write.message}")

        val swap = Root.exec(swapScript(dir, tmp, "$root/$OLD_PREFIX${folderName(pkg, user)}"))
        if (!swap.isSuccess) return fail(tmp, "Replacing the previous backup failed: ${swap.message}")
        fixOwnership(context, root, dir)
        return CmdResult(0, listOf("Backed up ${app.label}" + if (notes.isEmpty()) "" else " (${notes.joinToString()})"), emptyList())
    }

    private suspend fun fail(tmp: String, message: String): CmdResult {
        Root.exec("rm -rf ${q(tmp)}")
        return CmdResult(1, emptyList(), listOf(message))
    }

    /**
     * Files written by root below FUSE belong to root, which file managers can't always read.
     * On internal storage they get LiteManager's uid and the media_rw group, like files an app
     * writes itself, plus the normal storage SELinux label. Only the backup just written
     * ([dir]) is changed recursively; [root] and LiteManager's own parent folder only on their
     * own, so a picked folder like Download is never taken over.
     */
    private suspend fun fixOwnership(context: Context, root: String, dir: String) {
        if (!root.startsWith("/data/media/")) return
        val uid = context.applicationInfo.uid
        val owner = "$uid:$MEDIA_RW_GID"
        val parents = listOfNotNull(root, root.substringBeforeLast('/').takeIf { root == DEFAULT_DIR })
        Root.exec(
            "chown -R $owner ${q(dir)}; find ${q(dir)} -type d -exec chmod 2770 {} +; find ${q(dir)} -type f -exec chmod 660 {} +; " +
                "chcon -R $MEDIA_CONTEXT ${q(dir)} 2>/dev/null; " +
                parents.joinToString("; ") { "chown $owner ${q(it)}; chmod 2770 ${q(it)}; chcon $MEDIA_CONTEXT ${q(it)} 2>/dev/null" } + "; true",
        )
    }

    suspend fun delete(meta: BackupMeta): CmdResult {
        if (meta.dir.isBlank() || !meta.dir.contains(meta.packageName)) return CmdResult(1, emptyList(), listOf("Unknown folder"))
        // Also what a cut-off swap may have left, or it would come back as the previous backup.
        val dir = meta.dir.trimEnd('/')
        val old = "${dir.substringBeforeLast('/')}/$OLD_PREFIX${dir.substringAfterLast('/')}"
        return Root.exec("rm -rf ${q(dir)} ${q(old)}")
    }

    // ---- restore ----

    /**
     * Restores [meta]: installs the APKs when the app is missing or older, then the chosen
     * archives, then the saved permissions. Data from a newer app version than the one
     * installed is not restored, because older apps can't read newer data. The archives are read
     * in full before anything changes; when unpacking still fails, the app's own data is put back.
     */
    suspend fun restore(context: Context, meta: BackupMeta, parts: BackupParts, password: String? = null): CmdResult {
        val enc = meta.encryption ?: return restoreWith(context, meta, parts, password, null)
        if (password == null) return CmdResult(1, emptyList(), listOf("${meta.label}: encrypted, needs the backup password"))
        val salt = runCatching { Base64.getDecoder().decode(enc.salt) }.getOrNull()
            ?: return CmdResult(1, emptyList(), listOf("${meta.label}: damaged meta.json"))
        val key = withContext(Dispatchers.Default) { StreamKeys.forRestore(password, salt, enc.iterations, enc.check) }
            ?: return CmdResult(1, emptyList(), listOf("${meta.label}: wrong backup password"))
        val keyFile = writeKey(key) ?: return CmdResult(1, emptyList(), listOf("Can't prepare decryption"))
        try {
            return restoreWith(context, meta, parts, password, keyFile)
        } finally {
            Root.exec("rm -f $keyFile")
        }
    }

    private suspend fun restoreWith(context: Context, meta: BackupMeta, parts: BackupParts, password: String?, keyFile: String?): CmdResult {
        val pkg = Root.checkPackage(meta.packageName)
        val user = meta.user
        val notes = mutableListOf<String>()

        val archives = meta.archives.filter {
            when (it) {
                "data", "user_de" -> parts.data
                "external" -> parts.external
                "obb" -> parts.obb
                else -> false
            }
        }
        for (name in archives) {
            val archive = archivePath(meta, name, keyFile)
            val test = Root.exec("${streamCmd(context, "test", keyFile ?: "-")} < ${q(archive)}")
            if (!test.isSuccess) {
                return CmdResult(1, emptyList(), listOf("The backup's $name can't be read, nothing was changed: ${test.message}"))
            }
        }

        var installed = installedVersion(context, pkg, user)
        if (parts.apk && meta.apks.isNotEmpty() && (installed == null || installed < meta.versionCode)) {
            val r = installApks(context, meta, user, isUpdate = installed != null, keyFile)
            if (!r.isSuccess) return r
            installed = installedVersion(context, pkg, user) ?: meta.versionCode
        }
        if (installed == null) return CmdResult(1, emptyList(), listOf("${meta.label} isn't installed and the backup has no APK"))

        if (archives.isNotEmpty() && installed < meta.versionCode) {
            notes += "data skipped: installed version is older than the backup"
        } else if (archives.isNotEmpty()) {
            val stop = Root.exec("am force-stop --user $user $pkg")
            if (!stop.isSuccess) return CmdResult(1, emptyList(), listOf("Couldn't stop ${meta.label}, its data wasn't changed: ${stop.message}"))
            val touched = mutableListOf<String>()
            for (name in archives) {
                touched += sourceFor(name, user, pkg)
                val r = restoreArchive(context, meta, name, user, pkg, keyFile)
                if (r.isSuccess) continue
                val back = touched.map { Root.exec("[ ! -d ${q(it)} ] || ${putBackScript(it)}") }.all { it.isSuccess }
                return CmdResult(
                    1, r.out,
                    listOf(r.message + if (back) ". The app's own data was put back" else ". The app's own data is still in $ASIDE in its data folder"),
                )
            }
            Root.exec("rm -rf ${touched.joinToString(" ") { q("$it/$ASIDE") }}")
        }

        for (perm in meta.permissions) {
            if (perm.matches(Regex("^[A-Za-z0-9_.]+$"))) Root.exec("pm grant --user $user $pkg $perm")
        }

        meta.backgroundMode?.let { mode ->
            if (!AppOps.set(pkg, "RUN_ANY_IN_BACKGROUND", mode, user).isSuccess) notes += "background setting not restored"
        }
        // Battery optimization exemption is per package, so only the main user's backup sets it.
        if (meta.batteryUnrestricted && user == 0 && !AppState.setBatteryUnrestricted(pkg).isSuccess) {
            notes += "battery setting not restored"
        }

        // The app's Android ID goes with its data. Only differs after a clean flash.
        if (parts.data && meta.ssaid != null) {
            runCatching { Ssaid.restore(context, pkg, user, meta.ssaid) }
                .onSuccess { written -> if (written) notes += "old device ID back, ${Ssaid.REBOOT_NOTE} it" }
                .onFailure { notes += "device ID not restored: ${it.message}" }
        }

        if (parts.accounts && BackupMeta.ACCOUNTS in meta.archives) {
            notes += restoreAccounts(context, meta, pkg, user, password)
        }
        return CmdResult(0, listOf("Restored ${meta.label}" + if (notes.isEmpty()) "" else " (${notes.joinToString()})"), emptyList())
    }

    /** Restores the encrypted accounts; returns a short note for the result line. */
    private suspend fun restoreAccounts(context: Context, meta: BackupMeta, pkg: String, user: Int, password: String?): String {
        if (password == null) return "logins skipped: no backup password"
        val read = Root.exec("base64 -w 0 ${q("${meta.dir}/accounts.enc")}")
        val blob = runCatching { Base64.getDecoder().decode(read.out.joinToString("").trim()) }.getOrNull()
        if (!read.isSuccess || blob == null) return "logins skipped: can't read accounts.enc"
        val plain = BackupCrypto.decrypt(blob, password) ?: return "logins skipped: wrong backup password"
        val accounts = runCatching { Accounts.fromJson(String(plain)) }.getOrNull() ?: return "logins skipped: damaged file"
        val r = Accounts.restore(context, pkg, user, accounts)
        return if (r.isSuccess) "logins restored" else "logins failed: ${r.message}"
    }

    private suspend fun installedVersion(context: Context, pkg: String, user: Int): Long? {
        if (user == 0) {
            return runCatching { context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)).longVersionCode }.getOrNull()
        }
        // Clone users: ask pm; the version is the same APK as the main user's.
        val listed = Root.exec("pm list packages --user $user --show-versioncode $pkg").out
            .firstOrNull { it.startsWith("package:$pkg ") || it == "package:$pkg" }
        return listed?.substringAfter("versionCode:", "")?.trim()?.toLongOrNull()
    }

    private suspend fun installApks(context: Context, meta: BackupMeta, user: Int, isUpdate: Boolean, keyFile: String?): CmdResult {
        val tmp = "/data/local/tmp/litemanager_restore"
        Root.exec("rm -rf $tmp && mkdir -p $tmp")
        try {
            val files = meta.apks.mapIndexed { i, name ->
                val dest = "$tmp/$i.apk"
                val src = q("${meta.dir}/${fileName(name, keyFile != null)}")
                val copy = if (keyFile != null) "${streamCmd(context, "dec", keyFile)} < $src > $dest" else "cp $src $dest"
                val cp = Root.exec("$copy && chmod 644 $dest")
                if (!cp.isSuccess) return cp
                dest
            }
            val sizes = Root.exec("stat -c %s ${files.joinToString(" ")}").out.mapNotNull { it.trim().toLongOrNull() }
            val create = Root.exec("pm install-create -r --user $user -S ${sizes.sum()}")
            val session = Regex("""\[(\d+)]""").find(create.out.joinToString(" "))?.groupValues?.get(1)
                ?: return CmdResult(1, create.out, create.err.ifEmpty { listOf("Couldn't create install session") })
            files.forEachIndexed { i, f ->
                val w = Root.exec("pm install-write -S ${sizes.getOrElse(i) { 0 }} $session $i.apk $f")
                if (!w.isSuccess) {
                    Root.exec("pm install-abandon $session")
                    return w
                }
            }
            val commit = Root.exec("pm install-commit $session")
            if (!commit.isSuccess && !isUpdate && user != 0) {
                // A clone user can only get an app the main user already has.
                return Root.exec("cmd package install-existing --user $user ${meta.packageName}")
            }
            return commit
        } finally {
            Root.exec("rm -rf $tmp")
        }
    }

    /**
     * Unpacks one archive into the app's existing folder. Owner, group and SELinux label are
     * taken from that folder (Android set them when the app was installed); for external
     * storage folders that don't exist yet they're created like Android does. What was in the
     * folder is set aside in it ([setAsideScript]); the caller deletes that or puts it back.
     */
    private suspend fun restoreArchive(context: Context, meta: BackupMeta, name: String, user: Int, pkg: String, keyFile: String?): CmdResult {
        val target = sourceFor(name, user, pkg)
        val archive = archivePath(meta, name, keyFile)
        if (name == "external" || name == "obb") {
            val uid = Root.exec("stat -c %u ${dataDir(user, pkg)}").out.firstOrNull()?.trim()
                ?: return CmdResult(1, emptyList(), listOf("App folder missing"))
            val gid = if (name == "obb") EXT_OBB_RW_GID else EXT_DATA_RW_GID
            Root.exec("[ -d ${q(target)} ] || { mkdir -p ${q(target)} && chown $uid:$gid ${q(target)} && chmod 2770 ${q(target)} && chcon $MEDIA_CONTEXT ${q(target)}; }")
        }
        val info = Root.exec("stat -c '%u %g %C' ${q(target)}").out.firstOrNull()?.trim()?.split(' ')
        if (info == null || info.size < 3) return CmdResult(1, emptyList(), listOf("Can't read $target"))
        val (uid, gid, label) = info
        // An earlier restore that was cut off halfway left the app's real data aside: back first.
        val aside = Root.exec("${putBackScript(target)} && ${setAsideScript(target)}")
        if (!aside.isSuccess) return CmdResult(1, aside.out, listOf("Restoring $name failed: ${aside.message}"))
        val unpack = if (keyFile != null) {
            "${streamCmd(context, "dec", keyFile)} < ${q(archive)} | tar -xzf - -C ${q(target)}"
        } else {
            "tar -xzf ${q(archive)} -C ${q(target)}"
        }
        return Root.exec(
            "( set -o pipefail; cd ${q(target)} && $unpack && " +
                "find . $OWN_DATA -exec chown -R $uid:$gid {} + && " +
                "find . $OWN_DATA -exec chcon -R $label {} + )",
        ).let { if (it.isSuccess) it else CmdResult(it.code, it.out, listOf("Restoring $name failed: ${it.message}")) }
    }

    private fun archivePath(meta: BackupMeta, name: String, keyFile: String?) =
        "${meta.dir}/${fileName("$name.tar.gz", keyFile != null)}"
}
