package de.rene3d.vectorforge.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

/** Pixel-boundary vectorizer. Output consists of closed editable paths, not embedded raster images. */
object VectorEngine {
    data class Point(val x: Int, val y: Int)
    private data class Edge(val from: Point, val to: Point, val direction: Int)

    fun svg(bitmap: Bitmap, minAreaPixels: Int = 1): String {
        val d = contours(bitmap, minAreaPixels).joinToString(" ") { points ->
            if (points.isEmpty()) "" else buildString {
                append("M").append(points.first().x).append(" ").append(points.first().y)
                points.drop(1).forEach { append(" L").append(it.x).append(" ").append(it.y) }
                append(" Z")
            }
        }
        return """<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="${bitmap.width}" height="${bitmap.height}" viewBox="0 0 ${bitmap.width} ${bitmap.height}">
<path d="$d" fill="#000000" fill-rule="evenodd" stroke="none"/>
</svg>"""
    }

    fun dxf(bitmap: Bitmap, minAreaPixels: Int = 1): String {
        val shapes = contours(bitmap, minAreaPixels)
        return buildString {
            append("0\\nSECTION\\n2\\nHEADER\\n9\\n").append(36).append("INSUNITS\\n70\\n4\\n0\\nENDSEC\\n")
            append("0\nSECTION\n2\nENTITIES\n")
            shapes.filter { it.size >= 3 }.forEach { points ->
                append("0\nLWPOLYLINE\n8\nVECTORFORGE\n90\n").append(points.size).append("\n70\n1\n")
                points.forEach { point ->
                    append("10\n").append(point.x).append("\n20\n").append(bitmap.height - point.y).append("\n")
                }
            }
            append("0\nENDSEC\n0\nEOF\n")
        }
    }

    fun contours(bitmap: Bitmap, minAreaPixels: Int = 1): List<List<Point>> {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return emptyList()
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val mask = BooleanArray(pixels.size) { Color.red(pixels[it]) < 128 }
        fun black(x: Int, y: Int) = x in 0 until width && y in 0 until height && mask[y * width + x]
        val edges = ArrayList<Edge>()
        for (y in 0 until height) for (x in 0 until width) {
            if (!black(x, y)) continue
            if (!black(x, y - 1)) edges += Edge(Point(x, y), Point(x + 1, y), 0)
            if (!black(x + 1, y)) edges += Edge(Point(x + 1, y), Point(x + 1, y + 1), 1)
            if (!black(x, y + 1)) edges += Edge(Point(x + 1, y + 1), Point(x, y + 1), 2)
            if (!black(x - 1, y)) edges += Edge(Point(x, y + 1), Point(x, y), 3)
        }
        val outgoing = HashMap<Point, MutableList<Int>>()
        edges.forEachIndexed { index, edge -> outgoing.getOrPut(edge.from) { mutableListOf() }.add(index) }
        val used = BooleanArray(edges.size)
        val result = ArrayList<List<Point>>()
        for (start in edges.indices) {
            if (used[start]) continue
            val contour = ArrayList<Point>()
            var current = start
            val first = edges[start].from
            var guard = 0
            while (!used[current] && guard++ <= edges.size + 1) {
                val edge = edges[current]
                used[current] = true
                contour += edge.from
                if (edge.to == first) break
                val candidates = outgoing[edge.to].orEmpty().filter { !used[it] }
                if (candidates.isEmpty()) break
                current = candidates.minByOrNull { candidate ->
                    when ((edges[candidate].direction - edge.direction + 4) % 4) {
                        1 -> 0
                        0 -> 1
                        3 -> 2
                        else -> 3
                    }
                } ?: break
            }
            if (contour.size >= 3 && area(contour) >= minAreaPixels) {
                val compact = removeCollinear(contour)
                if (compact.size >= 3) result += compact
            }
        }
        return result
    }

    private fun area(points: List<Point>): Double {
        var sum = 0.0
        points.indices.forEach { i ->
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += a.x.toDouble() * b.y - b.x.toDouble() * a.y
        }
        return abs(sum) / 2.0
    }

    private fun removeCollinear(points: List<Point>): List<Point> {
        if (points.size < 4) return points
        return points.filterIndexed { index, p ->
            val a = points[(index - 1 + points.size) % points.size]
            val b = points[(index + 1) % points.size]
            (p.x - a.x) * (b.y - p.y) - (p.y - a.y) * (b.x - p.x) != 0
        }
    }
}
