package de.rene3d.vectorforge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import de.rene3d.vectorforge.data.ThemeMode
import de.rene3d.vectorforge.data.ThemePreference
import de.rene3d.vectorforge.ui.VectorForgeApp
import de.rene3d.vectorforge.ui.theme.VectorForgeTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = ThemePreference(applicationContext)
        setContent {
            val themeMode by preferences.data.collectAsState(initial = ThemeMode.SYSTEM)
            VectorForgeTheme(themeMode = themeMode) {
                VectorForgeApp(
                    themeMode = themeMode,
                    onThemeChange = { mode -> lifecycleScope.launch { preferences.setTheme(mode) } }
                )
            }
        }
    }
}
