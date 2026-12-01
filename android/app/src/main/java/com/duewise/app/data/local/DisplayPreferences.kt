package com.duewise.app.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.duewise.app.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DisplayPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val themeKey = stringPreferencesKey("theme")

    val theme: Flow<ThemePreference> = dataStore.data.map { preferences ->
        ThemePreference.fromWire(preferences[themeKey] ?: ThemePreference.SYSTEM.wireValue)
    }

    suspend fun setTheme(theme: ThemePreference) {
        dataStore.edit { it[themeKey] = theme.wireValue }
    }
}
