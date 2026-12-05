package com.subnexa.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.subnexa.app.core.designsystem.ThemeMode
import com.subnexa.app.data.model.SubtitleStyle
import com.subnexa.app.data.repo.ProjectSort
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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
    val defaultStyleJson: String = SubtitleStyle.defaultJson,
    val updateChannel: String = "stable",
    val dailyUpdateCheck: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val skippedVersionCode: Int = 0,
    val cachedUpdateJson: String = "",
    val pendingWhatsNewCode: Int = 0,
    val pendingWhatsNewNotes: String = ""
)

private object Keys {
    val FIRST_RUN = booleanPreferencesKey("first_run_done")
    val SORT = stringPreferencesKey("project_sort")
    val THEME = stringPreferencesKey("theme_mode")
    val WIFI_ONLY = booleanPreferencesKey("wifi_only")
    val SNAPPING = booleanPreferencesKey("snapping")
    val MODEL = stringPreferencesKey("default_model")
    val LANGUAGE = stringPreferencesKey("language")
    val STYLE = stringPreferencesKey("default_style_json")
    val CHANNEL = stringPreferencesKey("update_channel")
    val DAILY_CHECK = booleanPreferencesKey("daily_update_check")
    val LAST_CHECK = longPreferencesKey("last_update_check")
    val SKIPPED = intPreferencesKey("skipped_version")
    val CACHED_UPDATE = stringPreferencesKey("cached_update_json")
    val WHATS_NEW_CODE = intPreferencesKey("whats_new_code")
    val WHATS_NEW_NOTES = stringPreferencesKey("whats_new_notes")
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
            defaultStyleJson = prefs[Keys.STYLE] ?: SubtitleStyle.defaultJson,
            updateChannel = prefs[Keys.CHANNEL] ?: "stable",
            dailyUpdateCheck = prefs[Keys.DAILY_CHECK] ?: true,
            lastUpdateCheckMs = prefs[Keys.LAST_CHECK] ?: 0L,
            skippedVersionCode = prefs[Keys.SKIPPED] ?: 0,
            cachedUpdateJson = prefs[Keys.CACHED_UPDATE] ?: "",
            pendingWhatsNewCode = prefs[Keys.WHATS_NEW_CODE] ?: 0,
            pendingWhatsNewNotes = prefs[Keys.WHATS_NEW_NOTES] ?: ""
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
    suspend fun setDefaultStyleJson(json: String) = edit { it[Keys.STYLE] = json }
    suspend fun setUpdateChannel(channel: String) = edit { it[Keys.CHANNEL] = channel }
    suspend fun setDailyUpdateCheck(enabled: Boolean) = edit { it[Keys.DAILY_CHECK] = enabled }

    /** Timestamp of the last update check, including automatic checks. */
    suspend fun setLastUpdateCheck(ms: Long) = edit { it[Keys.LAST_CHECK] = ms }

    /** The version code the person chose to skip, or 0. */
    suspend fun skippedVersionCode(): Int = settings.first().skippedVersionCode

    /** Remembers the version the person skipped so it is not offered again. */
    suspend fun skipVersion(code: Int) = edit { it[Keys.SKIPPED] = code }

    /** Caches the last successful `update.json` so throttled checks still work offline. */
    suspend fun setCachedUpdate(json: String) = edit { it[Keys.CACHED_UPDATE] = json }

    /** Stores release notes so they can be shown once after the update installs. */
    suspend fun setPendingWhatsNew(code: Int, notes: String) = edit {
        it[Keys.WHATS_NEW_CODE] = code
        it[Keys.WHATS_NEW_NOTES] = notes
    }

    /** Clears the one-time What's new payload. */
    suspend fun clearPendingWhatsNew() = edit {
        it.remove(Keys.WHATS_NEW_CODE)
        it.remove(Keys.WHATS_NEW_NOTES)
    }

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
