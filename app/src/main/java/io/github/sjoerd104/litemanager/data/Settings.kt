package io.github.sjoerd104.litemanager.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val AMOLED = booleanPreferencesKey("amoled")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val ACCENT = intPreferencesKey("accent")
        val TRACK_WAKELOCKS = booleanPreferencesKey("track_wakelocks")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    private fun Preferences.toSettings() = AppSettings(
        themeMode = this[Keys.THEME]?.let { name -> ThemeMode.entries.find { it.name == name } } ?: ThemeMode.System,
        amoled = this[Keys.AMOLED] ?: false,
        dynamicColor = this[Keys.DYNAMIC] ?: true,
        accent = this[Keys.ACCENT] ?: 0,
        trackWakelocks = this[Keys.TRACK_WAKELOCKS] ?: true,
    )

    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.THEME] = mode.name }
    suspend fun setAmoled(on: Boolean) = context.dataStore.edit { it[Keys.AMOLED] = on }
    suspend fun setDynamicColor(on: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC] = on }
    suspend fun setAccent(index: Int) = context.dataStore.edit { it[Keys.ACCENT] = index }
    suspend fun setTrackWakelocks(on: Boolean) = context.dataStore.edit { it[Keys.TRACK_WAKELOCKS] = on }
}
