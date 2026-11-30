package de.rene3d.vectorforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.rene3d.vectorforge.data.ProjectStore
import de.rene3d.vectorforge.data.SavedProject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectsScreen(onOpenProject: (String) -> Unit) {
    val context = LocalContext.current
    var projects by remember { mutableStateOf(ProjectStore.list(context)) }
    var selected by remember { mutableStateOf<SavedProject?>(null) }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Meine Projekte", style = MaterialTheme.typography.headlineMedium)
        Text("${projects.size} lokal gespeicherte Projekte")
        OutlinedButton(onClick = { projects = ProjectStore.list(context) }) { Text("Aktualisieren") }
        if (projects.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("Noch keine Projekte gespeichert", style = MaterialTheme.typography.titleMedium)
                    Text("Öffne die Bildwerkstatt und tippe nach dem Umwandeln auf „Projekt speichern“.")
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(projects, key = { it.id }) { project ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(project.name, style = MaterialTheme.typography.titleMedium)
                            Text("${project.width} × ${project.height} Pixel")
                            Text(SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(project.createdAt)),
                                style = MaterialTheme.typography.bodySmall)
                            Text("Originalbild und Bearbeitungseinstellungen gespeichert.", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onOpenProject(project.id) }) { Text("Öffnen & bearbeiten") }
                                TextButton(onClick = { selected = project }) { Text("Details") }
                                TextButton(onClick = {
                                    ProjectStore.delete(context, project)
                                    projects = ProjectStore.list(context)
                                }) { Text("Löschen") }
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { project ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(project.name) },
            text = { Text("Original: ${project.originalFile.name}\nVorschau: ${project.imageFile.name}\nAuflösung: ${project.width} × ${project.height} Pixel\nUmwandlung: ${project.preset}\nSpeicherort: interner App-Speicher") },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Schließen") } })
    }
}
