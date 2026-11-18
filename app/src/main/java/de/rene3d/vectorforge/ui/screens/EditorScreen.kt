package de.rene3d.vectorforge.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class PreviewMode { ORIGINAL, GRAYSCALE, BLACK_WHITE }

@Composable
fun EditorScreen() {
    val context = LocalContext.current
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var threshold by remember { mutableFloatStateOf(128f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var mode by remember { mutableStateOf(PreviewMode.ORIGINAL) }
    var error by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    original = BitmapFactory.decodeStream(stream)?.copy(Bitmap.Config.ARGB_8888, false)
                }
                error = if (original == null) "Das Bild konnte nicht geöffnet werden." else null
            } catch (e: Exception) {
                error = "Fehler beim Öffnen: ${e.localizedMessage ?: "Unbekannt"}"
            }
        }
    }

    val preview by produceState<Bitmap?>(initialValue = null, original, threshold, contrast, brightness, mode) {
        value = if (original == null) null else withContext(Dispatchers.Default) {
            processPreview(original!!, threshold.toInt(), contrast, brightness.toInt(), mode)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Bildwerkstatt", style = MaterialTheme.typography.headlineMedium)
        Text("Importiere ein Foto, Logo oder eine Zeichnung und bereite es für die Vektorisierung vor.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { imagePicker.launch(arrayOf("image/*")) }) { Text("Bild importieren") }
            OutlinedButton(onClick = {
                original = null
                threshold = 128f
                contrast = 1f
                brightness = 0f
                mode = PreviewMode.ORIGINAL
                error = null
            }) { Text("Zurücksetzen") }
        }
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
        if (preview != null) {
            Card(Modifier.fillMaxWidth()) {
                Image(
                    bitmap = preview!!.asImageBitmap(),
                    contentDescription = "Bildvorschau",
                    modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 180.dp, maxHeight = 420.dp).padding(8.dp),
                    contentScale = ContentScale.Fit
                )
            }
            Text("Ansicht", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == PreviewMode.ORIGINAL, onClick = { mode = PreviewMode.ORIGINAL }, label = { Text("Original") })
                FilterChip(selected = mode == PreviewMode.GRAYSCALE, onClick = { mode = PreviewMode.GRAYSCALE }, label = { Text("Graustufen") })
                FilterChip(selected = mode == PreviewMode.BLACK_WHITE, onClick = { mode = PreviewMode.BLACK_WHITE }, label = { Text("S/W") })
            }
            Text("Schwellwert: ${threshold.toInt()}")
            Slider(value = threshold, onValueChange = { threshold = it }, valueRange = 0f..255f)
            Text("Kontrast: ${"%.2f".format(contrast)}")
            Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.25f..2.5f)
            Text("Helligkeit: ${brightness.toInt()}")
            Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -100f..100f)
            Text("Bildgröße: ${original!!.width} × ${original!!.height} Pixel", style = MaterialTheme.typography.bodySmall)
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Noch kein Bild geladen", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("Unterstützt werden gängige Bildformate wie JPG, PNG und WebP.")
                }
            }
        }
    }
}

private fun processPreview(
    source: Bitmap,
    threshold: Int,
    contrast: Float,
    brightness: Int,
    mode: PreviewMode
): Bitmap {
    if (mode == PreviewMode.ORIGINAL && contrast == 1f && brightness == 0) return source
    val width = source.width
    val height = source.height
    val input = IntArray(width * height)
    source.getPixels(input, 0, width, 0, 0, width, height)
    for (i in input.indices) {
        val color = input[i]
        val alpha = android.graphics.Color.alpha(color)
        val r = android.graphics.Color.red(color).toFloat()
        val g = android.graphics.Color.green(color).toFloat()
        val b = android.graphics.Color.blue(color).toFloat()
        var gray = 0.299f * r + 0.587f * g + 0.114f * b
        gray = ((gray - 128f) * contrast + 128f + brightness).coerceIn(0f, 255f)
        val out = when (mode) {
            PreviewMode.ORIGINAL -> android.graphics.Color.rgb(
                ((r - 128f) * contrast + 128f + brightness).toInt().coerceIn(0, 255),
                ((g - 128f) * contrast + 128f + brightness).toInt().coerceIn(0, 255),
                ((b - 128f) * contrast + 128f + brightness).toInt().coerceIn(0, 255)
            )
            PreviewMode.GRAYSCALE -> android.graphics.Color.rgb(gray.toInt(), gray.toInt(), gray.toInt())
            PreviewMode.BLACK_WHITE -> if (gray >= threshold) android.graphics.Color.WHITE else android.graphics.Color.BLACK
        }
        input[i] = (out and 0x00ffffff) or (alpha shl 24)
    }
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        setPixels(input, 0, width, 0, 0, width, height)
    }
}
