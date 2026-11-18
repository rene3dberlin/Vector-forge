package de.rene3d.vectorforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun HomeScreen(onOpenEditor: () -> Unit, onOpenProjects: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Top
    ) {
        Text("VectorForge", style = MaterialTheme.typography.headlineLarge)
        Text("Bilder in echte Vektorgrafiken verwandeln.", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text("Deine Werkstatt", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text("Importiere ein Foto, Logo oder eine Zeichnung und bereite es für 3D-Druck, Plotter, Gravur oder Laserschnitt vor.")
                Spacer(Modifier.height(16.dp))
                Button(onClick = onOpenEditor) { Text("Bild importieren") }
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenProjects) { Text("Projekte öffnen") }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Bildaufbereitung · Schwarz-Weiß-Umwandlung · SVG-Vektorisierung · Pfadbearbeitung · Export")
    }
}
