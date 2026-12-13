package io.github.sjoerd104.litemanager.root

import android.content.Context
import android.content.pm.PackageManager
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.data.BackupCrypto
import io.github.sjoerd104.litemanager.data.Permissions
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
) {
    val isEmpty get() = !apk && !data && !external && !obb && !accounts
}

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
    /** ColorOS's own battery choice (Allowed / Smart / Restricted); can't be set from outside. */
    val colorOsBattery: String? = null,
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
 * everything the folder's owner and label again.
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
        .apply { m.colorOsBattery?.let { put("colorOsBattery", it) } }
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
            colorOsBattery = o.optString("colorOsBattery").takeIf { it.isNotEmpty() },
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
        val r = Root.exec("for d in ${q(root)}/*/; do [ -f \"\$d/meta.json\" ] && echo \"##DIR \$d\" && cat \"\$d/meta.json\" && echo; done")
        return splitListing(r.out).mapNotNull { (dir, json) -> metaFromJson(json, dir) }.sortedByDescending { it.time }
    }

    suspend fun find(root: String, pkg: String, user: Int): BackupMeta? {
        val dir = "$root/${folderName(Root.checkPackage(pkg), user)}"
        val r = Root.exec("cat ${q("$dir/meta.json")}")
        return if (r.isSuccess) metaFromJson(r.out.joinToString("\n"), dir) else null
    }

    /**
     * Backs up [app] for [user] into [root]. Works in "<folder>.tmp" and swaps it in at the
     * end, so a failed backup never destroys the previous one.
     */
    suspend fun backup(
        context: Context,
        app: AppInfo,
        user: Int,
        parts: BackupParts,
        root: String,
        password: String? = null,
        system: SystemSnapshot = SystemSnapshot.EMPTY,
    ): CmdResult {
        val pkg = Root.checkPackage(app.packageName)
        val dir = "$root/${folderName(pkg, user)}"
        val tmp = "$dir.tmp"
        val prepare = Root.exec("rm -rf ${q(tmp)} && mkdir -p ${q(tmp)}")
        if (!prepare.isSuccess) return prepare

        // APKs: base.apk plus splits under their own names (split_config.arm64_v8a.apk, ...).
        val apks = mutableListOf<String>()
        if (parts.apk) {
            val ai = runCatching { context.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)) }.getOrNull()
                ?: return fail(tmp, "App not found")
            val files = listOf(ai.sourceDir to "base.apk") + ai.splitSourceDirs.orEmpty().map { it to it.substringAfterLast('/') }
            for ((src, name) in files) {
                val cp = Root.exec("cp ${q(src)} ${q("$tmp/$name")}")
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
            val archive = "$tmp/$name.tar.gz"
            // Everything runs in a subshell "( … )": libsu keeps one shell open, so a plain
            // "exit" or "cd" would end or move that shared shell.
            val find = Root.exec(
                "( [ -d ${q(src)} ] && cd ${q(src)} && find . -mindepth 1 -maxdepth 1 ${CACHE_DIRS.joinToString(" ") { "! -name $it" }} -print0 > ${q(list)} && [ -s ${q(list)} ] )",
            )
            if (!find.isSuccess) {
                Root.exec("rm -f ${q(list)}")
                continue // folder missing or empty: nothing to save
            }
            val tar = Root.exec("( cd ${q(src)} && tar -czf ${q(archive)} --null -T ${q(list)}; r=\$?; rm -f ${q(list)}; exit \$r )")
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
            colorOsBattery = if (user == 0) system.colorOsMode(pkg) else null,
        )
        val b64 = Base64.getEncoder().encodeToString(metaToJson(meta).toByteArray())
        val write = Root.exec("echo $b64 | base64 -d > ${q("$tmp/meta.json")}")
        if (!write.isSuccess) return fail(tmp, "Writing meta.json failed: ${write.message}")

        val swap = Root.exec("rm -rf ${q(dir)} && mv ${q(tmp)} ${q(dir)}")
        if (!swap.isSuccess) return fail(tmp, swap.message)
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
        return Root.exec("rm -rf ${q(meta.dir)}")
    }

    // ---- restore ----

    /**
     * Restores [meta]: installs the APKs when the app is missing or older, then the chosen
     * archives, then the saved permissions. Data from a newer app version than the one
     * installed is not restored, because older apps can't read newer data.
     */
    suspend fun restore(context: Context, meta: BackupMeta, parts: BackupParts, password: String? = null): CmdResult {
        val pkg = Root.checkPackage(meta.packageName)
        val user = meta.user
        val notes = mutableListOf<String>()

        var installed = installedVersion(context, pkg, user)
        if (parts.apk && meta.apks.isNotEmpty() && (installed == null || installed < meta.versionCode)) {
            val r = installApks(meta, user, isUpdate = installed != null)
            if (!r.isSuccess) return r
            installed = installedVersion(context, pkg, user) ?: meta.versionCode
        }
        if (installed == null) return CmdResult(1, emptyList(), listOf("${meta.label} isn't installed and the backup has no APK"))

        val archives = meta.archives.filter {
            when (it) {
                "data", "user_de" -> parts.data
                "external" -> parts.external
                "obb" -> parts.obb
                else -> false
            }
        }
        if (archives.isNotEmpty() && installed < meta.versionCode) {
            notes += "data skipped: installed version is older than the backup"
        } else if (archives.isNotEmpty()) {
            Root.exec("am force-stop --user $user $pkg")
            for (name in archives) {
                val r = restoreArchive(meta, name, user, pkg)
                if (!r.isSuccess) return r
            }
        }

        for (perm in meta.permissions) {
            if (perm.matches(Regex("^[A-Za-z0-9_.]+$"))) Root.exec("pm grant --user $user $pkg $perm")
        }

        meta.backgroundMode?.let { mode ->
            if (!AppOps.set(pkg, "RUN_ANY_IN_BACKGROUND", mode, user).isSuccess) notes += "background setting not restored"
        }
        // ColorOS's own Allow / Smart / Restrict choice: Allow can be set through its battery
        // app (OplusBattery); Restrict can't, so the result says to set it again.
        if (user == 0 && meta.colorOsBattery != null && meta.colorOsBattery != "Smart") {
            val now = Root.exec("cat ${BackgroundControl.COLOROS_BATTERY_FILE}").takeIf { it.isSuccess }
                ?.let { BackgroundControl.parseColorOsMode(it.out.joinToString("\n"), pkg) }
            if (now != meta.colorOsBattery) {
                val allowedBack = meta.colorOsBattery == "Allowed" && OplusBattery.setAllowed(context, pkg, true).isSuccess
                if (!allowedBack) {
                    notes += if (meta.colorOsBattery == "Allowed") "set ColorOS battery to Allow background activity again"
                    else "set ColorOS battery to Restrict again"
                }
            }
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

    private suspend fun installApks(meta: BackupMeta, user: Int, isUpdate: Boolean): CmdResult {
        val tmp = "/data/local/tmp/litemanager_restore"
        Root.exec("rm -rf $tmp && mkdir -p $tmp")
        try {
            val files = meta.apks.mapIndexed { i, name ->
                val dest = "$tmp/$i.apk"
                val cp = Root.exec("cp ${q("${meta.dir}/$name")} $dest && chmod 644 $dest")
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
     * storage folders that don't exist yet they're created like Android does.
     */
    private suspend fun restoreArchive(meta: BackupMeta, name: String, user: Int, pkg: String): CmdResult {
        val target = sourceFor(name, user, pkg)
        val archive = "${meta.dir}/$name.tar.gz"
        if (name == "external" || name == "obb") {
            val uid = Root.exec("stat -c %u ${dataDir(user, pkg)}").out.firstOrNull()?.trim()
                ?: return CmdResult(1, emptyList(), listOf("App folder missing"))
            val gid = if (name == "obb") EXT_OBB_RW_GID else EXT_DATA_RW_GID
            Root.exec("[ -d ${q(target)} ] || { mkdir -p ${q(target)} && chown $uid:$gid ${q(target)} && chmod 2770 ${q(target)} && chcon $MEDIA_CONTEXT ${q(target)}; }")
        }
        val info = Root.exec("stat -c '%u %g %C' ${q(target)}").out.firstOrNull()?.trim()?.split(' ')
        if (info == null || info.size < 3) return CmdResult(1, emptyList(), listOf("Can't read $target"))
        val (uid, gid, context) = info
        val keep = CACHE_DIRS.joinToString(" ") { "! -name $it" }
        return Root.exec(
            "( cd ${q(target)} && find . -mindepth 1 -maxdepth 1 $keep -exec rm -rf {} + && " +
                "tar -xzf ${q(archive)} -C ${q(target)} && " +
                "find . -mindepth 1 -maxdepth 1 $keep -exec chown -R $uid:$gid {} + && " +
                "find . -mindepth 1 -maxdepth 1 $keep -exec chcon -R $context {} + )",
        ).let { if (it.isSuccess) it else CmdResult(it.code, it.out, listOf("Restoring $name failed: ${it.message}")) }
    }
}
