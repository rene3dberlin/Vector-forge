package de.rene3d.vectorforge.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import de.rene3d.vectorforge.engine.VectorEngine
import de.rene3d.vectorforge.data.ProjectStore
import android.graphics.pdf.PdfDocument
import android.graphics.RectF

private enum class ConversionPreset(val title: String, val description: String) {
    PHOTO("Foto optimieren", "Schwarz-Weiß mit Floyd-Steinberg-Dithering"),
    DETAIL("Zeichnung & Details", "Kanten und feine Linien aus Fotos oder Skizzen"),
    SILHOUETTE("Silhouette", "Klare, geschlossene Schwarz-Weiß-Flächen"),
    CNC_3D("CNC / 3D-Druck", "Geschlossene Flächen mit einstellbarem Schwellwert – für Fräsen, Relief und 3D"),
    PLOTTER("Plotter-Silhouette", "Bereinigte, zusammenhängende Flächen für Folien- und Schneideplotter"),
    OUTLINE("Nur Umrandung", "Kantenansicht statt ausgefüllter Flächen"),
    STENCIL("Schablone", "Kontrastreiche Flächen für Schablonen und Masken"),
    CUSTOM("Eigene Einstellungen", "Schwellwert, Kontrast und Helligkeit selbst festlegen")
}

@Composable
fun EditorScreen(projectId: String? = null) {
    val context = LocalContext.current
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var preset by remember { mutableStateOf(ConversionPreset.PHOTO) }
    var presetMenuExpanded by remember { mutableStateOf(false) }
    var threshold by remember { mutableFloatStateOf(128f) }
    var contrast by remember { mutableFloatStateOf(1.15f) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var minArea by remember { mutableFloatStateOf(1f) }
    var simplify by remember { mutableFloatStateOf(0f) }
    var curveSmoothness by remember { mutableFloatStateOf(0.82f) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var latestPreview by remember { mutableStateOf<Bitmap?>(null) }
    val scope = rememberCoroutineScope()
    var activeProjectId by remember(projectId) { mutableStateOf(projectId) }

    LaunchedEffect(projectId) {
        if (!projectId.isNullOrBlank()) {
            val saved = withContext(Dispatchers.IO) { ProjectStore.list(context).firstOrNull { it.id == projectId } }
            if (saved != null) {
                val source = withContext(Dispatchers.IO) { ProjectStore.loadOriginal(saved) }
                if (source != null) {
                    original = source
                    preset = runCatching { ConversionPreset.valueOf(saved.preset) }.getOrDefault(ConversionPreset.PHOTO)
                    threshold = saved.threshold
                    contrast = saved.contrast
                    brightness = saved.brightness
                    minArea = saved.minArea
                    simplify = saved.simplify
                    status = "Projekt geladen – du kannst es weiterbearbeiten."
                    error = null
                } else error = "Das gespeicherte Originalbild konnte nicht geladen werden."
            } else error = "Das Projekt wurde nicht gefunden."
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { boundsStream -> BitmapFactory.decodeStream(boundsStream, null, bounds) }
                    val sample = calculateSample(bounds.outWidth, bounds.outHeight)
                    val decoded = BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
                    original = decoded
                }
                error = if (original == null) "Das Bild konnte nicht geöffnet werden." else null
                status = null
            } catch (e: Exception) {
                error = "Fehler beim Öffnen: ${e.localizedMessage ?: "Unbekannt"}"
            }
        }
    }

    val svgExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml")) { uri ->
        if (uri != null) {
            val bitmap = latestPreview
            scope.launch {
                try {
                    val svg = withContext(Dispatchers.Default) { VectorEngine.svg(bitmap ?: throw IllegalStateException("Keine Vorschau vorhanden"), minArea.toInt(), simplify.toDouble(), curveSmoothness.toDouble()) }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(svg.toByteArray(Charsets.UTF_8)) }
                            ?: throw IllegalStateException("Datei konnte nicht angelegt werden.")
                    }
                    status = "SVG erfolgreich gespeichert – echte Vektorpfade, kein eingebettetes Foto."
                    error = null
                } catch (e: Exception) { error = "SVG-Export fehlgeschlagen: ${e.localizedMessage ?: "Unbekannter Fehler"}" }
            }
        }
    }
    val dxfExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/dxf")) { uri ->
        if (uri != null) {
            val bitmap = latestPreview
            scope.launch {
                try {
                    val dxf = withContext(Dispatchers.Default) { VectorEngine.dxf(bitmap ?: throw IllegalStateException("Keine Vorschau vorhanden"), minArea.toInt(), simplify.toDouble()) }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(dxf.toByteArray(Charsets.UTF_8)) }
                            ?: throw IllegalStateException("Datei konnte nicht angelegt werden.")
                    }
                    status = "DXF erfolgreich gespeichert – geschlossene Konturpolylinien."
                    error = null
                } catch (e: Exception) { error = "DXF-Export fehlgeschlagen: ${e.localizedMessage ?: "Unbekannter Fehler"}" }
            }
        }
    }

    val pngExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) {
            val bitmap = latestPreview
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        (bitmap ?: throw IllegalStateException("Keine Vorschau vorhanden")).let { image ->
                            context.contentResolver.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                ?: throw IllegalStateException("Datei konnte nicht angelegt werden.")
                        }
                    }
                    status = "PNG erfolgreich gespeichert."
                    error = null
                } catch (e: Exception) { error = "PNG-Export fehlgeschlagen: ${e.localizedMessage ?: "Unbekannter Fehler"}" }
            }
        }
    }

    val jpgExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val image = latestPreview ?: throw IllegalStateException("Keine Vorschau vorhanden")
                    context.contentResolver.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                        ?: throw IllegalStateException("Datei konnte nicht angelegt werden.")
                }
                status = "JPG erfolgreich gespeichert."
                error = null
            } catch (e: Exception) { error = "JPG-Export fehlgeschlagen: ${e.localizedMessage ?: "Unbekannt"}" }
        }
    }

    val pdfExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val image = latestPreview ?: throw IllegalStateException("Keine Vorschau vorhanden")
                    val document = PdfDocument()
                    try {
                        val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
                        val scale = minOf(555f / image.width, 802f / image.height)
                        val width = image.width * scale
                        val height = image.height * scale
                        page.canvas.drawBitmap(image, null, RectF((595f - width) / 2f, (842f - height) / 2f, (595f + width) / 2f, (842f + height) / 2f), Paint(Paint.ANTI_ALIAS_FLAG))
                        document.finishPage(page)
                        context.contentResolver.openOutputStream(uri)?.use { document.writeTo(it) }
                            ?: throw IllegalStateException("Datei konnte nicht angelegt werden.")
                    } finally { document.close() }
                }
                status = "PDF erfolgreich gespeichert."
                error = null
            } catch (e: Exception) { error = "PDF-Export fehlgeschlagen: ${e.localizedMessage ?: "Unbekannt"}" }
        }
    }

    val preview by produceState<Bitmap?>(initialValue = null, original, threshold, contrast, brightness, preset) {
        value = if (original == null) null else withContext(Dispatchers.Default) {
            convertBitmap(original!!, preset, threshold.toInt(), contrast, brightness.toInt())
        }
    }
    val vectorizedPreview by produceState<Bitmap?>(initialValue = null, preview, minArea, simplify, curveSmoothness) {
        value = if (preview == null) null else withContext(Dispatchers.Default) {
            VectorEngine.vectorPreview(preview!!, minArea.toInt(), max(0.75, simplify.toDouble()), curveSmoothness.toDouble())
        }
    }
    latestPreview = preview
    val vectorStats = remember(preview, minArea, simplify) {
        preview?.let { bitmap ->
            VectorEngine.qualityReport(bitmap, minArea.toInt(), max(0.75, simplify.toDouble()))
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Bildwerkstatt", style = MaterialTheme.typography.headlineMedium)
        Text("Bild laden, Umwandlung wählen und das Ergebnis als echte SVG-Vektorgrafik oder PNG exportieren.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { imagePicker.launch(arrayOf("image/*")) }) { Text("Bild importieren") }
            OutlinedButton(onClick = {
                original = null
                preset = ConversionPreset.PHOTO
                threshold = 128f
                contrast = 1.15f
                brightness = 0f
                error = null
                status = null
                minArea = 1f
                simplify = 0f
                curveSmoothness = 0.82f
            }) { Text("Zurücksetzen") }
        }
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
        if (status != null) Text(status!!, color = MaterialTheme.colorScheme.primary)

        Text("Wie soll umgewandelt werden?", style = MaterialTheme.typography.titleLarge)
        Column {
            OutlinedButton(onClick = { presetMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Vorlage: " + preset.title + "  ▾")
            }
            DropdownMenu(
                expanded = presetMenuExpanded,
                onDismissRequest = { presetMenuExpanded = false },
                modifier = Modifier.fillMaxWidth(0.92f)
            ) {
                ConversionPreset.values().forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(option.title, style = MaterialTheme.typography.titleMedium)
                                Text(option.description, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        onClick = {
                            preset = option
                            presetMenuExpanded = false
                        }
                    )
                }
            }
            Text(preset.description, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }

        if (preset == ConversionPreset.CUSTOM || preset == ConversionPreset.CNC_3D) {
            Text("Eigene Umwandlung", style = MaterialTheme.typography.titleMedium)
            Text("Schwellwert: ${threshold.toInt()}")
            Slider(value = threshold, onValueChange = { threshold = it }, valueRange = 0f..255f)
            Text("Kontrast: ${"%.2f".format(contrast)}")
            Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.4f..2.5f)
            Text("Helligkeit: ${brightness.toInt()}")
            Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -100f..100f)
        }

        if (preview != null) {
            Text("Original und Vektor vergleichen", style = MaterialTheme.typography.titleLarge)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.fillMaxWidth(0.5f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Original", style = MaterialTheme.typography.titleSmall)
                            Image(bitmap = original!!.asImageBitmap(), contentDescription = "Originalbild", modifier = Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Fit)
                        }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("SVG-Vektor", style = MaterialTheme.typography.titleSmall)
                            if (vectorizedPreview != null) {
                                Image(bitmap = vectorizedPreview!!.asImageBitmap(), contentDescription = "Gerenderte SVG-Vektorkonturen", modifier = Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Fit)
                            } else {
                                Text("Vektor wird berechnet …")
                            }
                        }
                    }
                    Text("Rechts siehst du die aus den Konturen erzeugte und geglättete Vektorform.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Live-Vorschau", style = MaterialTheme.typography.titleLarge)
            Card(Modifier.fillMaxWidth()) {
                Image(
                    bitmap = preview!!.asImageBitmap(),
                    contentDescription = "Vorschau der umgewandelten Grafik",
                    modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 180.dp, maxHeight = 440.dp).padding(8.dp),
                    contentScale = ContentScale.Fit
                )
            }
            Text("Original: ${original!!.width} × ${original!!.height} Pixel")
            Text("Kleine Details entfernen: ${minArea.toInt()} Pixel Fläche")
            Slider(value = minArea, onValueChange = { minArea = it }, valueRange = 1f..100f)
            Text("Pfad vereinfachen: ${"%.1f".format(simplify)} px")
            Slider(value = simplify, onValueChange = { simplify = it }, valueRange = 0f..4f)
            Text("Kurvenglättung: ${"%.0f".format(curveSmoothness * 100)} %")
            Slider(value = curveSmoothness, onValueChange = { curveSmoothness = it }, valueRange = 0f..1f)
            vectorStats?.let { stats ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("SVG-Qualitätscheck", style = MaterialTheme.typography.titleMedium)
                        Text("${stats.contourCount} geschlossene Konturen erkannt")
                        Text("${stats.outerContours} Außenkonturen · ${stats.innerCutouts} Innenaussparungen")
                        Text("${stats.sourceNodes} Ausgangs-Knoten → ${stats.optimizedNodes} optimierte Knoten")
                        Text(if (stats.invalidContours == 0) "Geometrieprüfung: keine offenen oder degenerierten Konturen erkannt" else "Achtung: ${stats.invalidContours} Konturen bitte prüfen", color = if (stats.invalidContours == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        Text("Echte Vektorpfade · keine eingebettete Bitmap", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            OutlinedButton(onClick = {
                scope.launch {
                    try {
                        val source = original ?: throw IllegalStateException("Kein Originalbild vorhanden")
                        val image = latestPreview ?: throw IllegalStateException("Keine Vorschau vorhanden")
                        val saved = withContext(Dispatchers.IO) {
                            ProjectStore.save(context, source, image, preset.name, threshold, contrast, brightness, minArea, simplify, activeProjectId)
                        }
                        activeProjectId = saved.id
                        status = "Projekt mit Originalbild und Einstellungen gespeichert."
                        error = null
                    } catch (e: Exception) { error = "Speichern fehlgeschlagen: ${e.localizedMessage ?: "Unbekannt"}" }
                }
            }) { Text("Projekt speichern") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { svgExporter.launch("vectorforge-grafik.svg") }) { Text("SVG exportieren") }
                OutlinedButton(onClick = { dxfExporter.launch("vectorforge-grafik.dxf") }) { Text("DXF exportieren") }
                OutlinedButton(onClick = { pngExporter.launch("vectorforge-vorschau.png") }) { Text("PNG exportieren") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { jpgExporter.launch("vectorforge-vorschau.jpg") }) { Text("JPG exportieren") }
                OutlinedButton(onClick = { pdfExporter.launch("vectorforge-vorschau.pdf") }) { Text("PDF exportieren") }
            }
            Text("SVG enthält berechnete Vektorpfade – kein eingebettetes Foto.", style = MaterialTheme.typography.bodySmall)
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Noch kein Bild geladen", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("Wähle ein Foto, Logo oder eine Zeichnung und anschließend eine der acht Vorlagen – von CNC/3D und Plotter bis zur reinen Umrandung.")
                }
            }
        }
    }
}

private fun calculateSample(width: Int, height: Int): Int {
    var sample = 1
    while (max(width / sample, height / sample) > 1000) sample *= 2
    return sample
}

private fun convertBitmap(source: Bitmap, preset: ConversionPreset, threshold: Int, contrast: Float, brightness: Int): Bitmap {
    if (preset == ConversionPreset.SILHOUETTE ||
        preset == ConversionPreset.CNC_3D ||
        preset == ConversionPreset.STENCIL ||
        preset == ConversionPreset.CUSTOM
    ) {
        return de.rene3d.vectorforge.engine.AdvancedLogoProcessor.process(
            source, threshold, contrast, brightness
        )
    }
    val w = source.width
    val h = source.height
    val pixels = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)
    val gray = IntArray(pixels.size)
    for (i in pixels.indices) {
        val c = pixels[i]
        val value = (0.299f * android.graphics.Color.red(c) + 0.587f * android.graphics.Color.green(c) + 0.114f * android.graphics.Color.blue(c))
        gray[i] = ((value - 128f) * contrast + 128f + brightness).toInt().coerceIn(0, 255)
    }
    val output = IntArray(pixels.size)
    when (preset) {
        ConversionPreset.PHOTO -> {
            val work = gray.map { it.toFloat() }.toFloatArray()
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                val old = work[i].coerceIn(0f, 255f)
                val next = if (old >= 128f) 255f else 0f
                output[i] = if (next == 255f) android.graphics.Color.WHITE else android.graphics.Color.BLACK
                val err = old - next
                if (x + 1 < w) work[i + 1] += err * 7f / 16f
                if (y + 1 < h) {
                    if (x > 0) work[i + w - 1] += err * 3f / 16f
                    work[i + w] += err * 5f / 16f
                    if (x + 1 < w) work[i + w + 1] += err / 16f
                }
            }
        }
        ConversionPreset.DETAIL -> {
            for (y in 0 until h) for (x in 0 until w) {
                val left = gray[y * w + max(0, x - 1)]
                val right = gray[y * w + min(w - 1, x + 1)]
                val up = gray[max(0, y - 1) * w + x]
                val down = gray[min(h - 1, y + 1) * w + x]
                val edge = abs(right - left) + abs(down - up)
                output[y * w + x] = if (edge >  seventyFive) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        ConversionPreset.SILHOUETTE, ConversionPreset.STENCIL -> {
            val otsu = otsuThreshold(gray)
            for (i in gray.indices) output[i] = if (gray[i] < otsu) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        ConversionPreset.CNC_3D, ConversionPreset.CUSTOM -> {
            for (i in gray.indices) output[i] = if (gray[i] < threshold) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        ConversionPreset.PLOTTER -> {
            val otsu = otsuThreshold(gray)
            val mask = BooleanArray(gray.size) { gray[it] < otsu }
            for (y in 0 until h) for (x in 0 until w) {
                var black = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx in 0 until w && ny in 0 until h && mask[ny * w + nx]) black++
                }
                output[y * w + x] = if (black >= 5) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        ConversionPreset.OUTLINE -> {
            val otsu = otsuThreshold(gray)
            val mask = BooleanArray(gray.size) { gray[it] < otsu }
            for (y in 0 until h) for (x in 0 until w) {
                val current = mask[y * w + x]
                val boundary = (x > 0 && mask[y * w + x - 1] != current) ||
                    (x + 1 < w && mask[y * w + x + 1] != current) ||
                    (y > 0 && mask[(y - 1) * w + x] != current) ||
                    (y + 1 < h && mask[(y + 1) * w + x] != current)
                output[y * w + x] = if (boundary) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
    }
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(output, 0, w, 0, 0, w, h) }
}

private const val seventyFive = 75

private fun otsuThreshold(values: IntArray): Int {
    val hist = IntArray(256)
    values.forEach { hist[it]++ }
    val total = values.size.toDouble()
    var sum = 0.0
    for (i in 0..255) sum += i * hist[i]
    var sumB = 0.0
    var weightB = 0.0
    var best = 128
    var bestVariance = -1.0
    for (t in 0..255) {
        weightB += hist[t]
        if (weightB == 0.0) continue
        val weightF = total - weightB
        if (weightF == 0.0) break
        sumB += t * hist[t]
        val meanB = sumB / weightB
        val meanF = (sum - sumB) / weightF
        val variance = weightB * weightF * (meanB - meanF) * (meanB - meanF)
        if (variance > bestVariance) { bestVariance = variance; best = t }
    }
    return best
}

private fun buildSvg(bitmap: Bitmap): String {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    val active = BooleanArray(pixels.size) { android.graphics.Color.red(pixels[it]) < 128 }
    val runs = HashMap<String, MutableList<Int>>()
    for (y in 0 until h) {
        var x = 0
        while (x < w) {
            if (!active[y * w + x]) { x++; continue }
            val start = x
            while (x < w && active[y * w + x]) x++
            val key = "$start,${x - start}"
            runs.getOrPut(key) { mutableListOf() }.add(y)
        }
    }
    val body = StringBuilder()
    for ((key, rows) in runs) {
        val parts = key.split(",")
        val x = parts[0].toInt()
        val width = parts[1].toInt()
        var yStart = rows.first()
        var previous = yStart
        for (index in 1..rows.size) {
            val y = if (index < rows.size) rows[index] else Int.MIN_VALUE
            if (y != previous + 1) {
                val height = previous - yStart + 1
                body.append("M$x $yStart h$width v$height h-${width} z ")
                if (index < rows.size) yStart = y
            }
            previous = y
        }
    }
    return """<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h" viewBox="0 0 $w $h">
<path d="$body" fill="#000000" fill-rule="evenodd"/>
</svg>"""
}
