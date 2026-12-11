package de.rene3d.vectorforge.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Deterministic logo cleanup for difficult AI-generated artwork.
 * Removes edge-connected background, compensates slow illumination/shadow changes,
 * then creates a clean binary mask without changing the source geometry deliberately.
 */
object AdvancedLogoProcessor {
    fun process(source: Bitmap, threshold: Int, contrast: Float, brightness: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 3 || h < 3) return source.copy(Bitmap.Config.ARGB_8888, true)
        val count = w * h
        val pixels = IntArray(count)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        // Robust background color estimate from all four image borders.
        val borderR = ArrayList<Int>()
        val borderG = ArrayList<Int>()
        val borderB = ArrayList<Int>()
        val stride = max(1, (w + h) / 700)
        for (x in 0 until w step stride) {
            addColor(pixels[x], borderR, borderG, borderB)
            addColor(pixels[(h - 1) * w + x], borderR, borderG, borderB)
        }
        for (y in 0 until h step stride) {
            addColor(pixels[y * w], borderR, borderG, borderB)
            addColor(pixels[y * w + w - 1], borderR, borderG, borderB)
        }
        val bgR = median(borderR)
        val bgG = median(borderG)
        val bgB = median(borderB)

        // Background candidate is based on color distance, not simply darkness.
        // Flooding only from the canvas edge preserves enclosed dark logo details
        // such as speaker cones, letter counters and dark inner artwork.
        val candidate = BooleanArray(count)
        val distance = FloatArray(count)
        val limit = 34f
        for (i in pixels.indices) {
            val c = pixels[i]
            val dr = Color.red(c) - bgR
            val dg = Color.green(c) - bgG
            val db = Color.blue(c) - bgB
            val d = sqrt((dr * dr + dg * dg + db * db).toFloat())
            distance[i] = d
            candidate[i] = d < limit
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
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
        while (head < tail) {
            val p = queue[head++]
            val x = p % w
            val y = p / w
            if (x > 0) seed(p - 1)
            if (x + 1 < w) seed(p + 1)
            if (y > 0) seed(p - w)
            if (y + 1 < h) seed(p + w)
        }

        // Local illumination estimate removes broad shadows and gradients.
        // Integral images make the adaptive threshold linear in image size.
        val gray = IntArray(count)
        for (i in pixels.indices) {
            val c = pixels[i]
            val raw = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)).toInt()
            gray[i] = ((raw - 128) * contrast + 128 + brightness).toInt().coerceIn(0, 255)
        }
        val integral = DoubleArray((w + 1) * (h + 1))
        val integralSq = DoubleArray((w + 1) * (h + 1))
        val iw = w + 1
        for (y in 1..h) {
            var row = 0.0
            var rowSq = 0.0
            for (x in 1..w) {
                val value = gray[(y - 1) * w + x - 1].toDouble()
                row += value
                rowSq += value * value
                val at = y * iw + x
                integral[at] = integral[at - iw] + row
                integralSq[at] = integralSq[at - iw] + rowSq
            }
        }
        val radius = (minOf(w, h) / 28).coerceIn(9, 41)
        val out = IntArray(count) { Color.WHITE }
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = minOf(h, y + radius + 1)
            for (x in 0 until w) {
                val i = y * w + x
                if (background[i]) continue
                val x0 = max(0, x - radius)
                val x1 = minOf(w, x + radius + 1)
                val a = y0 * iw + x0
                val b = y0 * iw + x1
                val c = y1 * iw + x0
                val d = y1 * iw + x1
                val area = ((x1 - x0) * (y1 - y0)).toDouble()
                val sum = integral[d] - integral[b] - integral[c] + integral[a]
                val sumSq = integralSq[d] - integralSq[b] - integralSq[c] + integralSq[a]
                val mean = sum / area
                val variance = max(0.0, sumSq / area - mean * mean)
                val deviation = sqrt(variance)
                // Sauvola-like adaptive threshold: local shadow gradients are normalized.
                val adaptive = mean * (1.0 - 0.20 * (deviation / 128.0 - 1.0))
                val cut = (threshold + (adaptive - 128.0) * 0.55).coerceIn(35.0, 225.0)
                if (gray[i] < cut) out[i] = Color.BLACK
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun addColor(color: Int, r: MutableList<Int>, g: MutableList<Int>, b: MutableList<Int>) {
        r += Color.red(color); g += Color.green(color); b += Color.blue(color)
    }

    private fun median(values: List<Int>): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}
