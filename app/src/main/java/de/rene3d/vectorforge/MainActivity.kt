package de.rene3d.vectorforge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import de.rene3d.vectorforge.data.ThemeMode
import de.rene3d.vectorforge.data.themePreference
import de.rene3d.vectorforge.ui.VectorForgeApp
import de.rene3d.vectorforge.ui.theme.VectorForgeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val themeMode by themePreference.data.collectAsState(initial = ThemeMode.SYSTEM)
            VectorForgeTheme(themeMode = themeMode) {
                VectorForgeApp(
                    themeMode = themeMode,
                    onThemeChange = { mode -> themePreference.setTheme(mode) }
                )
            }
        }
    }
}
