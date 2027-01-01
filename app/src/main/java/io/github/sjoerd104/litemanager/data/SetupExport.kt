package io.github.sjoerd104.litemanager.data

import android.content.Context
import android.content.pm.PackageManager
import io.github.sjoerd104.litemanager.BuildConfig
import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.root.Backups
import io.github.sjoerd104.litemanager.root.Components
import io.github.sjoerd104.litemanager.root.Users
import org.json.JSONArray
import org.json.JSONObject

/** Everything LiteManager set up, as written to / read from an export file. */
data class Setup(
    val settings: AppSettings,
    val background: Set<String>,
    val backgroundData: Set<String>,
    val wakeups: Set<String>,
    /** package → IFW tag (activity / service / broadcast) → class names. */
    val components: Map<String, Map<String, Set<String>>>,
)

/**
 * Export and import of LiteManager's setup: settings and every block (background, background
 * data, wake-ups, components), so it can be brought back after a clean flash. The backup
 * password is never in the file. Providers turned off with pm disable aren't either: Android
 * doesn't record who turned them off.
 */
object SetupExport {

    fun toJson(s: Setup): String = JSONObject()
        .put("liteManagerSetup", 1)
        .put("version", BuildConfig.VERSION_NAME)
        .put("time", System.currentTimeMillis())
        .put(
            "settings",
            JSONObject()
                .put("theme", s.settings.themeMode.name)
                .put("amoled", s.settings.amoled)
                .put("dynamicColor", s.settings.dynamicColor)
                .put("accent", s.settings.accent)
                .put("trackWakelocks", s.settings.trackWakelocks)
                .put("backupDir", s.settings.backupDir)
                .put("backupExternal", s.settings.backupExternal)
                .put("backupObb", s.settings.backupObb)
                .put("encryptBackups", s.settings.encryptBackups)
                .put("autoUpdateCheck", s.settings.autoUpdateCheck),
        )
        .put("background", JSONArray(s.background.sorted()))
        .put("backgroundData", JSONArray(s.backgroundData.sorted()))
        .put("wakeups", JSONArray(s.wakeups.sorted()))
        .put(
            "components",
            JSONObject().apply {
                s.components.toSortedMap().forEach { (pkg, rules) ->
                    put(pkg, JSONObject().apply { rules.forEach { (tag, names) -> put(tag, JSONArray(names.sorted())) } })
                }
            },
        )
        .toString(1)

    /** Null when the text isn't a LiteManager setup file. */
    fun fromJson(json: String): Setup? = runCatching {
        val o = JSONObject(json)
        if (o.optInt("liteManagerSetup") != 1) return null
        fun set(a: JSONArray?) = a?.let { (0 until it.length()).map(it::getString).toSet() }.orEmpty()
        val st = o.optJSONObject("settings") ?: JSONObject()
        val d = AppSettings()
        val settings = AppSettings(
            themeMode = ThemeMode.entries.find { it.name == st.optString("theme") } ?: d.themeMode,
            amoled = st.optBoolean("amoled", d.amoled),
            dynamicColor = st.optBoolean("dynamicColor", d.dynamicColor),
            accent = st.optInt("accent", d.accent),
            trackWakelocks = st.optBoolean("trackWakelocks", d.trackWakelocks),
            backupDir = st.optString("backupDir", d.backupDir).ifBlank { d.backupDir },
            backupExternal = st.optBoolean("backupExternal", d.backupExternal),
            backupObb = st.optBoolean("backupObb", d.backupObb),
            encryptBackups = st.optBoolean("encryptBackups", d.encryptBackups),
            autoUpdateCheck = st.optBoolean("autoUpdateCheck", d.autoUpdateCheck),
        )
        val comps = o.optJSONObject("components") ?: JSONObject()
        val components = comps.keys().asSequence().associateWith { pkg ->
            val r = comps.getJSONObject(pkg)
            r.keys().asSequence().filter { it in setOf("activity", "service", "broadcast") }.associateWith { set(r.getJSONArray(it)) }
        }
        Setup(settings, set(o.optJSONArray("background")), set(o.optJSONArray("backgroundData")), set(o.optJSONArray("wakeups")), components)
    }.getOrNull()

    suspend fun collect(context: Context): Setup = Setup(
        SettingsStore(context).current(),
        BackgroundControl.blockedPackages(context),
        BackgroundControl.dataBlockedPackages(context),
        BackgroundControl.wakeupsBlockedPackages(context),
        Components.allOwnRules(),
    )

    /**
     * Applies [setup]. Blocks for apps that aren't installed are skipped (restore the apps first,
     * then import). Returns a short summary for the user.
     */
    suspend fun apply(context: Context, setup: Setup): String {
        val store = SettingsStore(context)
        val s = setup.settings
        store.setThemeMode(s.themeMode)
        store.setAmoled(s.amoled)
        store.setDynamicColor(s.dynamicColor)
        store.setAccent(s.accent)
        store.setTrackWakelocks(s.trackWakelocks)
        val dirOk = Backups.isUsableDir(s.backupDir)
        if (dirOk) store.setBackupDir(s.backupDir)
        store.setBackupExternal(s.backupExternal)
        store.setBackupObb(s.backupObb)
        store.setAutoUpdateCheck(s.autoUpdateCheck)
        // Stays on without a password on this phone: backups then wait for one, instead of
        // quietly being made unencrypted.
        store.setEncryptBackups(s.encryptBackups)
        val needsPassword = s.encryptBackups && !BackupPassword.isSet(context)

        val pm = context.packageManager
        fun uid(pkg: String) = runCatching { pm.getPackageUid(pkg, PackageManager.PackageInfoFlags.of(0)) }.getOrNull()
        val all = setup.background + setup.backgroundData + setup.wakeups + setup.components.keys
        val missing = all.filter { uid(it) == null }.toSet()
        var applied = 0
        var failed = 0
        fun count(ok: Boolean) = if (ok) applied++ else failed++

        for (pkg in setup.background - missing) {
            val u = uid(pkg) ?: continue
            val states = BackgroundControl.states(pkg, u, Users.usersWith(pkg))
            count(states.values.all { it.isBlocked } || BackgroundControl.block(context, pkg, states).isSuccess)
        }
        for (pkg in setup.backgroundData - missing) {
            val u = uid(pkg) ?: continue
            count(BackgroundControl.setBackgroundData(context, pkg, u, Users.usersWith(pkg), true).isSuccess)
        }
        for (pkg in setup.wakeups - missing) count(BackgroundControl.setWakeupsBlocked(context, pkg, true).isSuccess)
        for ((pkg, rules) in setup.components) {
            if (pkg in missing) continue
            count(runCatching { Components.addRules(pkg, rules).isSuccess }.getOrDefault(false))
        }
        return buildString {
            append("Setup imported: $applied block${if (applied == 1) "" else "s"} set")
            if (failed > 0) append(", $failed failed")
            if (missing.isNotEmpty()) append(", ${missing.size} app${if (missing.size == 1) "" else "s"} not installed (skipped)")
            if (!dirOk) append(". The backup location in the file can't be used, so it wasn't changed")
            if (needsPassword) append(". Backups are encrypted: set your backup password before making new ones")
        }
    }
}
