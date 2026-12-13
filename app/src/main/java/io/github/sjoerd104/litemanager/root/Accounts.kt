package io.github.sjoerd104.litemanager.root

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.Base64

/** One Android account (Settings > Accounts) of an app, as saved in a backup. */
data class SavedAccount(
    val name: String,
    val type: String,
    val password: String?,
    /** Auth token type → token, e.g. "GitHub OAuth" → the GitHub app's login. */
    val tokens: Map<String, String>,
    /** The app's own extra values for the account (AccountManager user data). */
    val extras: Map<String, String?>,
    /** Which other apps may see the account (package → AccountManager visibility value). */
    val visibility: Map<String, Int>,
)

/**
 * Backup and restore of an app's Android accounts. Many apps keep their login there (the
 * GitHub app keeps its OAuth token as an account's auth token), and Android deletes those
 * accounts when the app is uninstalled, so app data alone doesn't bring the login back.
 *
 * Reading: a copy of Android's account database (/data/system_ce/<user>/accounts_ce.db,
 * plus visibility from accounts_de.db) is opened and the accounts of the app's own account
 * types are taken out. Writing the database back doesn't work (Android keeps accounts in
 * memory and checks them at boot), so restoring goes through Android's account service:
 * [AccountRestorer] runs as the app's own uid, so Android accepts it as the app that owns
 * those account types, and adds the accounts the normal way. The values aren't tied to
 * this phone, so they also come back after a clean flash.
 */
object Accounts {

    private const val AUTHENTICATOR_ACTION = "android.accounts.AccountAuthenticator"
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    // ---- pure helpers (unit tested) ----

    fun toJson(accounts: List<SavedAccount>): String = JSONArray().apply {
        for (a in accounts) {
            put(
                JSONObject()
                    .put("name", a.name)
                    .put("type", a.type)
                    .put("password", a.password ?: JSONObject.NULL)
                    .put("tokens", JSONObject(a.tokens as Map<*, *>))
                    .put("extras", JSONObject().apply { a.extras.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) } })
                    .put("visibility", JSONObject(a.visibility as Map<*, *>)),
            )
        }
    }.toString()

    fun fromJson(json: String): List<SavedAccount> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            fun obj(key: String) = o.optJSONObject(key) ?: JSONObject()
            fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key)
            val tokens = obj("tokens")
            val extras = obj("extras")
            val vis = obj("visibility")
            SavedAccount(
                name = o.getString("name"),
                type = o.getString("type"),
                password = o.str("password"),
                tokens = tokens.keys().asSequence().associateWith { tokens.getString(it) },
                extras = extras.keys().asSequence().associateWith { extras.str(it) },
                visibility = vis.keys().asSequence().associateWith { vis.getInt(it) },
            )
        }
    }

    // "}" must be escaped: Android's regex engine (ICU) rejects a bare one, the JVM doesn't.
    private val ACCOUNT_LINE = Regex("""^\s*Account \{name=.*, type=([^}]+)\}\s*$""")

    /** Number of accounts per account type in `dumpsys account` output (all users). */
    fun typeCounts(dumpsys: List<String>): Map<String, Int> =
        dumpsys.mapNotNull { ACCOUNT_LINE.find(it)?.groupValues?.get(1)?.trim() }.groupingBy { it }.eachCount()

    // ---- reading ----

    /** The account types [pkg] provides (from its account authenticator services). */
    fun accountTypes(context: Context, pkg: String): Set<String> {
        val pm = context.packageManager
        val flags = PackageManager.GET_META_DATA.toLong() or PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
        val services = runCatching {
            pm.queryIntentServices(Intent(AUTHENTICATOR_ACTION).setPackage(pkg), PackageManager.ResolveInfoFlags.of(flags))
        }.getOrDefault(emptyList())
        val types = mutableSetOf<String>()
        for (ri in services) {
            val si = ri.serviceInfo ?: continue
            val parser = runCatching { si.loadXmlMetaData(pm, AUTHENTICATOR_ACTION) }.getOrNull() ?: continue
            parser.use { p -> readType(p, pm, si.applicationInfo)?.let(types::add) }
        }
        return types
    }

    private fun readType(p: XmlResourceParser, pm: PackageManager, ai: android.content.pm.ApplicationInfo): String? {
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG || p.name != "account-authenticator") continue
            val res = p.getAttributeResourceValue(ANDROID_NS, "accountType", 0)
            return if (res != 0) runCatching { pm.getResourcesForApplication(ai).getString(res) }.getOrNull()
            else p.getAttributeValue(ANDROID_NS, "accountType")
        }
        return null
    }

    /** How many accounts each account type has right now, on all users. */
    suspend fun typeCounts(): Map<String, Int> = typeCounts(Root.exec("dumpsys account").out)

    /** The accounts of [pkg]'s account types on [user], read from a copy of Android's database. */
    suspend fun read(context: Context, pkg: String, user: Int): List<SavedAccount> = withContext(Dispatchers.IO) {
        val types = accountTypes(context, pkg)
        if (types.isEmpty()) return@withContext emptyList()
        val dir = File(context.cacheDir, "accounts-${System.nanoTime()}").apply { mkdirs() }
        val d = Backups.q(dir.path)
        try {
            val own = context.applicationInfo.uid
            // The copies get this app's own owner and SELinux label, so it can open them.
            val label = Root.exec("stat -c %C $d").out.firstOrNull()?.trim().orEmpty()
            if (label.isEmpty() || label.contains("'")) return@withContext emptyList()
            val copy = Root.exec(
                "cp /data/system_ce/$user/accounts_ce.db* $d/ && " +
                    "{ cp /data/system_de/$user/accounts_de.db* $d/ 2>/dev/null; true; } && " +
                    "chown $own:$own $d/* && chmod 600 $d/* && chcon '$label' $d/*",
            )
            if (!copy.isSuccess) throw IllegalStateException("Can't read the account list: ${copy.message}")
            readCopies(File(dir, "accounts_ce.db"), File(dir, "accounts_de.db"), types)
        } finally {
            if (!dir.deleteRecursively()) Root.exec("rm -rf $d")
        }
    }

    private fun readCopies(ce: File, de: File, types: Set<String>): List<SavedAccount> {
        val flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        val visibility = mutableMapOf<Long, MutableMap<String, Int>>()
        if (de.exists()) runCatching {
            SQLiteDatabase.openDatabase(de.path, null, flags).use { db ->
                db.rawQuery("select accounts_id, _package, value from visibility", null).use { c ->
                    while (c.moveToNext()) visibility.getOrPut(c.getLong(0)) { mutableMapOf() }[c.getString(1)] = c.getInt(2)
                }
            }
        }
        return SQLiteDatabase.openDatabase(ce.path, null, flags).use { db ->
            val marks = types.joinToString(",") { "?" }
            val out = mutableListOf<SavedAccount>()
            db.rawQuery("select _id, name, type, password from accounts where type in ($marks)", types.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val tokens = mutableMapOf<String, String>()
                    db.rawQuery("select type, authtoken from authtokens where accounts_id = ?", arrayOf(id.toString())).use { t ->
                        while (t.moveToNext()) t.getString(1)?.let { tokens[t.getString(0)] = it }
                    }
                    val extras = mutableMapOf<String, String?>()
                    db.rawQuery("select key, value from extras where accounts_id = ?", arrayOf(id.toString())).use { e ->
                        while (e.moveToNext()) extras[e.getString(0)] = if (e.isNull(1)) null else e.getString(1)
                    }
                    out += SavedAccount(
                        name = c.getString(1),
                        type = c.getString(2),
                        password = if (c.isNull(3)) null else c.getString(3),
                        tokens = tokens,
                        extras = extras,
                        visibility = visibility[id].orEmpty(),
                    )
                }
            }
            out
        }
    }

    // ---- restoring ----

    /**
     * Adds [accounts] back for [pkg] on [user] (the app must be installed there). Accounts that
     * still exist get their password, tokens and values updated.
     */
    suspend fun restore(context: Context, pkg: String, user: Int, accounts: List<SavedAccount>): CmdResult {
        val p = Root.checkPackage(pkg)
        if (accounts.isEmpty()) return CmdResult(0, emptyList(), emptyList())
        val appId = runCatching {
            context.packageManager.getApplicationInfo(p, PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong())).uid % 100_000
        }.getOrNull() ?: return CmdResult(1, emptyList(), listOf("App not installed"))
        val uid = user * 100_000 + appId
        val apk = context.applicationInfo.sourceDir
        // The plain accounts only touch disk in a root-only file that the helper deletes
        // as soon as it has read it.
        val file = "/data/local/tmp/litemanager_accounts_${System.nanoTime()}.json"
        val b64 = Base64.getEncoder().encodeToString(toJson(accounts).toByteArray())
        // Subshells "( … )": libsu shares one shell, so umask/exit must not leak into it.
        val write = Root.exec("( umask 077; echo $b64 | base64 -d > $file )")
        if (!write.isSuccess) return CmdResult(1, emptyList(), listOf("Can't prepare accounts: ${write.message}"))
        val run = Root.exec(
            "( CLASSPATH=${Backups.q(apk)} app_process /system/bin ${AccountRestorer::class.java.name} $file $uid $p 2>&1; r=\$?; rm -f $file; exit \$r )",
        )
        val errors = run.out.filter { it.startsWith("error ") }.map { it.removePrefix("error ") }
        val done = run.out.count { it.startsWith("added ") || it.startsWith("updated ") }
        return if (run.isSuccess && errors.isEmpty()) CmdResult(0, listOf("$done account(s)"), emptyList())
        else CmdResult(1, emptyList(), errors.ifEmpty { listOf(run.message.ifBlank { "Account helper failed" }) })
    }
}
