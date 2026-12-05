package com.subnexa.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.subnexa.app.core.designsystem.ThemeMode
import com.subnexa.app.data.repo.ProjectSort
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Small, typed view over DataStore preferences. */
data class AppSettings(
    val firstRunDone: Boolean = false,
    val sort: ProjectSort = ProjectSort.RECENT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val wifiOnly: Boolean = true,
    val snapping: Boolean = true,
    val defaultModelId: String = "base-q5_1",
    val language: String = "auto",
    val updateChannel: String = "stable"
)

private object Keys {
    val FIRST_RUN = booleanPreferencesKey("first_run_done")
    val SORT = stringPreferencesKey("project_sort")
    val THEME = stringPreferencesKey("theme_mode")
    val WIFI_ONLY = booleanPreferencesKey("wifi_only")
    val SNAPPING = booleanPreferencesKey("snapping")
    val MODEL = stringPreferencesKey("default_model")
    val LANGUAGE = stringPreferencesKey("language")
    val CHANNEL = stringPreferencesKey("update_channel")
    val INTERRUPTED = intPreferencesKey(SettingsDataStore.INTERRUPTED_WINDOW_KEY)
}

/** Persists settings and model/update state without a database. */
@Singleton
class SettingsDataStore @Inject constructor(@ApplicationContext private val context: Context) {
    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            firstRunDone = prefs[Keys.FIRST_RUN] ?: false,
            sort = runCatching { ProjectSort.valueOf(prefs[Keys.SORT] ?: ProjectSort.RECENT.name) }
                .getOrDefault(ProjectSort.RECENT),
            themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME] ?: ThemeMode.SYSTEM.name) }
                .getOrDefault(ThemeMode.SYSTEM),
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: true,
            snapping = prefs[Keys.SNAPPING] ?: true,
            defaultModelId = prefs[Keys.MODEL] ?: "base-q5_1",
            language = prefs[Keys.LANGUAGE] ?: "auto",
            updateChannel = prefs[Keys.CHANNEL] ?: "stable"
        )
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.settingsDataStore.edit { preferences -> block(preferences) }
    }

    suspend fun setFirstRunDone() = edit { it[Keys.FIRST_RUN] = true }
    suspend fun setSort(sort: ProjectSort) = edit { it[Keys.SORT] = sort.name }
    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.THEME] = mode.name }
    suspend fun setWifiOnly(enabled: Boolean) = edit { it[Keys.WIFI_ONLY] = enabled }
    suspend fun setSnapping(enabled: Boolean) = edit { it[Keys.SNAPPING] = enabled }
    suspend fun setDefaultModel(id: String) = edit { it[Keys.MODEL] = id }
    suspend fun setLanguage(code: String) = edit { it[Keys.LANGUAGE] = code }
    suspend fun setUpdateChannel(channel: String) = edit { it[Keys.CHANNEL] = channel }

    /** Number of completed windows from an interrupted transcription. */
    val interruptedWindow: Flow<Int> = context.settingsDataStore.data.map { it[Keys.INTERRUPTED] ?: 0 }

    suspend fun setInterruptedWindow(index: Int) = edit { it[Keys.INTERRUPTED] = index }
    suspend fun clearInterruptedWindow() = edit { it.remove(Keys.INTERRUPTED) }

    companion object {
        const val SKIPPED_VERSION_KEY = "skipped_version"
        const val LAST_UPDATE_CHECK_KEY = "last_update_check"
        const val INTERRUPTED_WINDOW_KEY = "interrupted_window_count"
    }
}
