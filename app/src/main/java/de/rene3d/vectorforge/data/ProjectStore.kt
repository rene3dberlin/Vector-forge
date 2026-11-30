package de.rene3d.vectorforge.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedProject(val id: String, val name: String, val createdAt: Long, val width: Int, val height: Int, val imageFile: File)

object ProjectStore {
    private fun folder(context: Context) = File(context.filesDir, "vectorforge_projects").apply { mkdirs() }

    fun save(context: Context, bitmap: Bitmap, name: String = ""): SavedProject {
        val id = System.currentTimeMillis().toString()
        val stamp = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date())
        val safeName = name.trim().ifBlank { "Projekt $stamp" }.take(60)
        val dir = folder(context)
        val image = File(dir, "\${id}.png")
        image.outputStream().use { output -> check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) }
        val metadata = JSONObject().put("id", id).put("name", safeName)
            .put("createdAt", System.currentTimeMillis()).put("width", bitmap.width).put("height", bitmap.height)
        File(dir, "\${id}.json").writeText(metadata.toString(), Charsets.UTF_8)
        return SavedProject(id, safeName, metadata.getLong("createdAt"), bitmap.width, bitmap.height, image)
    }

    fun list(context: Context): List<SavedProject> = folder(context).listFiles()
        ?.filter { it.extension == "json" }?.mapNotNull { file ->
            runCatching {
                val json = JSONObject(file.readText(Charsets.UTF_8))
                val id = json.getString("id")
                val image = File(folder(context), "\${id}.png")
                if (!image.exists()) return@runCatching null
                SavedProject(id, json.getString("name"), json.getLong("createdAt"),
                    json.getInt("width"), json.getInt("height"), image)
            }.getOrNull()
        }?.sortedByDescending { it.createdAt } ?: emptyList()

    fun delete(context: Context, project: SavedProject) {
        project.imageFile.delete()
        File(folder(context), "\${project.id}.json").delete()
    }
    fun load(project: SavedProject): Bitmap? = BitmapFactory.decodeFile(project.imageFile.absolutePath)
}
