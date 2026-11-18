package de.rene3d.vectorforge.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

private val Context.vectorForgeStore by preferencesDataStore(name = "vectorforge_settings")

class ThemePreference(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")

    val data: Flow<ThemeMode> = context.vectorForgeStore.data.map { preferences ->
        runCatching { ThemeMode.valueOf(preferences[themeKey] ?: ThemeMode.SYSTEM.name) }
            .getOrDefault(ThemeMode.SYSTEM)
    }

    suspend fun setTheme(mode: ThemeMode) {
        context.vectorForgeStore.edit { it[themeKey] = mode.name }
    }
}

lateinit var themePreference: ThemePreference
