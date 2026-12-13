package io.github.sjoerd104.litemanager.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.sjoerd104.litemanager.root.BackupParts
import io.github.sjoerd104.litemanager.root.Backups
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode(val title: String) { System("System"), Light("Light"), Dark("Dark") }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    /** Pure black backgrounds in dark mode. */
    val amoled: Boolean = false,
    /** Material You colours from the wallpaper. */
    val dynamicColor: Boolean = true,
    /** Index into [io.github.sjoerd104.litemanager.ui.theme.Accents] when dynamic colour is off. */
    val accent: Int = 0,
    /** Background job that snapshots wakelock stats every 15 minutes. */
    val trackWakelocks: Boolean = true,
    /** Where backups go, as a root-readable path (default Internal storage/LiteManager/Backups). */
    val backupDir: String = Backups.DEFAULT_DIR,
    /** Also back up Android/data/<pkg> (APK and app data are always included). */
    val backupExternal: Boolean = false,
    /** Also back up Android/obb/<pkg>. */
    val backupObb: Boolean = false,
    /** Encrypt the APKs and data of new backups with the backup password. */
    val encryptBackups: Boolean = false,
    /** Look for a new LiteManager release each time the app starts (release builds only). */
    val autoUpdateCheck: Boolean = true,
) {
    val backupParts get() = BackupParts(apk = true, data = true, external = backupExternal, obb = backupObb)
}

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val AMOLED = booleanPreferencesKey("amoled")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val ACCENT = intPreferencesKey("accent")
        val TRACK_WAKELOCKS = booleanPreferencesKey("track_wakelocks")
        val BACKUP_DIR = stringPreferencesKey("backup_dir")
        val BACKUP_EXTERNAL = booleanPreferencesKey("backup_external")
        val BACKUP_OBB = booleanPreferencesKey("backup_obb")
        val AUTO_UPDATE = booleanPreferencesKey("auto_update_check")
        val ENCRYPT = booleanPreferencesKey("encrypt_backups")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    private fun Preferences.toSettings() = AppSettings(
        themeMode = this[Keys.THEME]?.let { name -> ThemeMode.entries.find { it.name == name } } ?: ThemeMode.System,
        amoled = this[Keys.AMOLED] ?: false,
        dynamicColor = this[Keys.DYNAMIC] ?: true,
        accent = this[Keys.ACCENT] ?: 0,
        trackWakelocks = this[Keys.TRACK_WAKELOCKS] ?: true,
        backupDir = this[Keys.BACKUP_DIR] ?: Backups.DEFAULT_DIR,
        backupExternal = this[Keys.BACKUP_EXTERNAL] ?: false,
        backupObb = this[Keys.BACKUP_OBB] ?: false,
        autoUpdateCheck = this[Keys.AUTO_UPDATE] ?: true,
        encryptBackups = this[Keys.ENCRYPT] ?: false,
    )

    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.THEME] = mode.name }
    suspend fun setAmoled(on: Boolean) = context.dataStore.edit { it[Keys.AMOLED] = on }
    suspend fun setDynamicColor(on: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC] = on }
    suspend fun setAccent(index: Int) = context.dataStore.edit { it[Keys.ACCENT] = index }
    suspend fun setTrackWakelocks(on: Boolean) = context.dataStore.edit { it[Keys.TRACK_WAKELOCKS] = on }
    suspend fun setBackupDir(path: String?) = context.dataStore.edit {
        if (path == null) it.remove(Keys.BACKUP_DIR) else it[Keys.BACKUP_DIR] = path
    }
    suspend fun setBackupExternal(on: Boolean) = context.dataStore.edit { it[Keys.BACKUP_EXTERNAL] = on }
    suspend fun setBackupObb(on: Boolean) = context.dataStore.edit { it[Keys.BACKUP_OBB] = on }
    suspend fun setEncryptBackups(on: Boolean) = context.dataStore.edit { it[Keys.ENCRYPT] = on }
    suspend fun setAutoUpdateCheck(on: Boolean) = context.dataStore.edit { it[Keys.AUTO_UPDATE] = on }
}
