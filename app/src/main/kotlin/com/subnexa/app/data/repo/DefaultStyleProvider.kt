package com.subnexa.app.data.repo

import com.subnexa.app.data.prefs.SettingsDataStore
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** Supplies the persisted default subtitle style for new projects. */
interface DefaultStyleProvider {
    suspend fun defaultStyleJson(): String
}

/** Reads the style from DataStore; tests can substitute a simple fake. */
@Singleton
class SettingsDefaultStyleProvider @Inject constructor(
    private val settings: SettingsDataStore
) : DefaultStyleProvider {
    override suspend fun defaultStyleJson(): String = settings.settings.first().defaultStyleJson
}
