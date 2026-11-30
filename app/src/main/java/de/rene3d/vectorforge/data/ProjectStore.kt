package de.rene3d.vectorforge.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedProject(
    val id: String, val name: String, val createdAt: Long, val width: Int, val height: Int,
    val imageFile: File, val originalFile: File, val preset: String, val threshold: Float,
    val contrast: Float, val brightness: Float, val minArea: Float, val simplify: Float
)

object ProjectStore {
    private fun folder(context: Context) = File(context.filesDir, "vectorforge_projects").apply { mkdirs() }

    fun save(context: Context, original: Bitmap, preview: Bitmap, preset: String, threshold: Float,
        contrast: Float, brightness: Float, minArea: Float, simplify: Float,
        existingId: String? = null, name: String = ""): SavedProject {
        val id = existingId ?: System.currentTimeMillis().toString()
        val dir = folder(context)
        val image = File(dir, "${id}.png")
        val originalImage = File(dir, "${id}-original.png")
        image.outputStream().use { check(preview.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        originalImage.outputStream().use { check(original.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val metadataFile = File(dir, "${id}.json")
        val old = metadataFile.takeIf { it.exists() }?.let { runCatching { JSONObject(it.readText(Charsets.UTF_8)) }.getOrNull() }
        val stamp = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date())
        val safeName = name.trim().ifBlank { old?.optString("name")?.takeIf { it.isNotBlank() } ?: "Projekt $stamp" }.take(60)
        val createdAt = old?.optLong("createdAt")?.takeIf { it > 0L } ?: System.currentTimeMillis()
        val json = JSONObject().put("id", id).put("name", safeName).put("createdAt", createdAt)
            .put("width", original.width).put("height", original.height).put("preset", preset)
            .put("threshold", threshold.toDouble()).put("contrast", contrast.toDouble())
            .put("brightness", brightness.toDouble()).put("minArea", minArea.toDouble())
            .put("simplify", simplify.toDouble())
        metadataFile.writeText(json.toString(), Charsets.UTF_8)
        return list(context).first { it.id == id }
    }

    fun list(context: Context): List<SavedProject> = folder(context).listFiles()
        ?.filter { it.extension == "json" }?.mapNotNull { file ->
            runCatching {
                val json = JSONObject(file.readText(Charsets.UTF_8))
                val id = json.getString("id")
                val preview = File(folder(context), "${id}.png")
                if (!preview.exists()) return@runCatching null
                val original = File(folder(context), "${id}-original.png").takeIf { it.exists() } ?: preview
                SavedProject(id, json.optString("name", "Projekt"), json.optLong("createdAt", file.lastModified()),
                    json.optInt("width", 0), json.optInt("height", 0), preview, original,
                    json.optString("preset", "PHOTO"), json.optDouble("threshold", 128.0).toFloat(),
                    json.optDouble("contrast", 1.15).toFloat(), json.optDouble("brightness", 0.0).toFloat(),
                    json.optDouble("minArea", 1.0).toFloat(), json.optDouble("simplify", 0.0).toFloat())
            }.getOrNull()
        }?.sortedByDescending { it.createdAt } ?: emptyList()

    fun delete(context: Context, project: SavedProject) {
        project.imageFile.delete()
        if (project.originalFile != project.imageFile) project.originalFile.delete()
        File(folder(context), "${project.id}.json").delete()
    }
    fun load(project: SavedProject): Bitmap? = BitmapFactory.decodeFile(project.imageFile.absolutePath)
    fun loadOriginal(project: SavedProject): Bitmap? = BitmapFactory.decodeFile(project.originalFile.absolutePath)
}
