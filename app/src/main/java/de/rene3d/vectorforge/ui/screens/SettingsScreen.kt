package de.rene3d.vectorforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.rene3d.vectorforge.data.ThemeMode

@Composable
fun SettingsScreen(themeMode: ThemeMode, onThemeChange: (ThemeMode) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Einstellungen", style = MaterialTheme.typography.headlineMedium)
        Text("Darstellung", style = MaterialTheme.typography.titleMedium)
        listOf(
            ThemeMode.SYSTEM to "Systemstandard",
            ThemeMode.LIGHT to "Hell",
            ThemeMode.DARK to "Dunkel"
        ).forEach { (mode, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = themeMode == mode, onClick = { onThemeChange(mode) })
                Text(label)
            }
        }
        Text("Die Auswahl wird auf diesem Gerät gespeichert.")
    }
}
