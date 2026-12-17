package de.rene3d.vectorforge.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Deterministic first-pass logo isolation.
 *
 * The outer background is identified by its similarity to sampled border colors
 * and is removed only when connected to the canvas edge. Every remaining source
 * pixel becomes solid black. This deliberately avoids thresholding metallic
 * highlights, gradients and shadows inside the artwork into unwanted holes.
 *
 * This stage preserves the source pixel geometry; contour smoothing belongs to
 * the vector stage and must remain a separately reviewable operation.
 */
object AdvancedLogoProcessor {
    fun process(source: Bitmap, threshold: Int, contrast: Float, brightness: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 3 || h < 3) return source.copy(Bitmap.Config.ARGB_8888, true)

        val count = w * h
        val pixels = IntArray(count)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        // Robust representative background color from all four canvas borders.
        val reds = ArrayList<Int>()
        val greens = ArrayList<Int>()
        val blues = ArrayList<Int>()
        val stride = max(1, (w + h) / 900)
        for (x in 0 until w step stride) {
            add(pixels[x], reds, greens, blues)
            add(pixels[(h - 1) * w + x], reds, greens, blues)
        }
        for (y in 0 until h step stride) {
            add(pixels[y * w], reds, greens, blues)
            add(pixels[y * w + w - 1], reds, greens, blues)
        }
        val br = median(reds)
        val bg = median(greens)
        val bb = median(blues)

        // Candidate background pixels are flooded from the outside only.
        // Enclosed dark logo details (speaker cones, letter counters) stay intact.
        val tolerance = (24 + (threshold - 128) / 8).coerceIn(12, 48).toFloat()
        val candidate = BooleanArray(count)
        for (i in pixels.indices) {
            val p = pixels[i]
            val dr = Color.red(p) - br
            val dg = Color.green(p) - bg
            val db = Color.blue(p) - bb
            candidate[i] = sqrt((dr * dr + dg * dg + db * db).toFloat()) <= tolerance
        }

        val background = BooleanArray(count)
        val queue = IntArray(count)
        var head = 0
        var tail = 0
        fun seed(index: Int) {
            if (candidate[index] && !background[index]) {
                background[index] = true
                queue[tail++] = index
            }
        }
        for (x in 0 until w) {
            seed(x)
            seed((h - 1) * w + x)
        }
        for (y in 0 until h) {
            seed(y * w)
            seed(y * w + w - 1)
        }
        while (head < tail) {
            val p = queue[head++]
            val x = p % w
            val y = p / w
            if (x > 0) seed(p - 1)
            if (x + 1 < w) seed(p + 1)
            if (y > 0) seed(p - w)
            if (y + 1 < h) seed(p + w)
        }

        // Preserve all non-background artwork as one exact black silhouette.
        // Alpha zero is the real transparent background, not a white raster layer.
        val output = IntArray(count)
        for (i in output.indices) {
            output[i] = if (background[i]) Color.TRANSPARENT else Color.BLACK
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(output, 0, w, 0, 0, w, h)
        }
    }

    private fun add(color: Int, r: MutableList<Int>, g: MutableList<Int>, b: MutableList<Int>) {
        r += Color.red(color)
        g += Color.green(color)
        b += Color.blue(color)
    }

    private fun median(values: List<Int>): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}
