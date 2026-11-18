package de.rene3d.vectorforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ProjectsScreen() {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Projekte", style = MaterialTheme.typography.headlineMedium)
        Text("Hier erscheinen deine gespeicherten VectorForge-Projekte.")
        Text("Der Projektimport und die lokale Projektverwaltung folgen im nächsten Entwicklungspaket.")
    }
}
