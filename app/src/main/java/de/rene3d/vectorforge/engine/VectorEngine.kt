package de.rene3d.vectorforge.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.hypot

object VectorEngine {
    data class Point(val x: Int, val y: Int)
    private data class Edge(val from: Point, val to: Point, val direction: Int)

    fun svg(bitmap: Bitmap, minAreaPixels: Int = 1, simplifyTolerance: Double = 0.0): String {
        val pathData = contours(bitmap, minAreaPixels).joinToString(" ") { raw ->
            val points = if (simplifyTolerance > 0.0) simplifyClosed(raw, simplifyTolerance) else raw
            if (points.size < 3) "" else buildString {
                append("M ").append(points[0].x).append(" ").append(points[0].y)
                points.drop(1).forEach { append(" L ").append(it.x).append(" ").append(it.y) }
                append(" Z")
            }
        }
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(bitmap.width)
                .append("\" height=\"").append(bitmap.height).append("\" viewBox=\"0 0 ")
                .append(bitmap.width).append(" ").append(bitmap.height).append("\">\n")
            append("<path d=\"").append(pathData).append("\" fill=\"#000000\" fill-rule=\"evenodd\" stroke=\"none\"/>\n</svg>")
        }
    }

    fun dxf(bitmap: Bitmap, minAreaPixels: Int = 1, simplifyTolerance: Double = 0.0): String {
        val shapes = contours(bitmap, minAreaPixels).map {
            if (simplifyTolerance > 0.0) simplifyClosed(it, simplifyTolerance) else it
        }
        return buildString {
            append("0\nSECTION\n2\nHEADER\n9\n\$INSUNITS\n70\n4\n0\nENDSEC\n")
            append("0\nSECTION\n2\nENTITIES\n")
            shapes.filter { it.size >= 3 }.forEach { points ->
                append("0\nLWPOLYLINE\n8\nVECTORFORGE\n90\n").append(points.size).append("\n70\n1\n")
                points.forEach { point -> append("10\n").append(point.x).append("\n20\n").append(bitmap.height - point.y).append("\n") }
            }
            append("0\nENDSEC\n0\nEOF\n")
        }
    }

    fun contours(bitmap: Bitmap, minAreaPixels: Int = 1): List<List<Point>> {
        val width = bitmap.width; val height = bitmap.height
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
            val contour = ArrayList<Point>(); var current = start; val first = edges[start].from
            var guard = 0; var closed = false
            while (!used[current] && guard++ <= edges.size + 1) {
                val edge = edges[current]; used[current] = true; contour += edge.from
                if (edge.to == first) { closed = true; break }
                val candidates = outgoing[edge.to].orEmpty().filter { !used[it] }
                if (candidates.isEmpty()) break
                current = candidates.minByOrNull { candidate ->
                    when ((edges[candidate].direction - edge.direction + 4) % 4) { 1 -> 0; 0 -> 1; 3 -> 2; else -> 3 }
                } ?: break
            }
            if (closed && contour.size >= 3 && area(contour) >= minAreaPixels) {
                val compact = removeCollinear(contour)
                if (compact.size >= 3) result += compact
            }
        }
        return result
    }

    fun simplifyClosed(points: List<Point>, tolerance: Double): List<Point> {
        if (points.size <= 4 || tolerance <= 0.0) return points
        val pivot = points.indices.maxByOrNull { i ->
            val p = points[i]; val a = points[0]
            hypot((p.x - a.x).toDouble(), (p.y - a.y).toDouble())
        } ?: return points
        val left = simplifyOpen(points.subList(0, pivot + 1), tolerance)
        val right = simplifyOpen(points.subList(pivot, points.size) + points[0], tolerance)
        val joined = left.dropLast(1) + right.dropLast(1)
        return if (joined.size >= 3) joined else points
    }

    private fun simplifyOpen(points: List<Point>, tolerance: Double): List<Point> {
        if (points.size <= 2) return points
        val first = points.first(); val last = points.last()
        var maxDistance = 0.0; var index = 0
        for (i in 1 until points.lastIndex) {
            val distance = perpendicularDistance(points[i], first, last)
            if (distance > maxDistance) { maxDistance = distance; index = i }
        }
        if (maxDistance <= tolerance) return listOf(first, last)
        return simplifyOpen(points.subList(0, index + 1), tolerance).dropLast(1) +
            simplifyOpen(points.subList(index, points.size), tolerance)
    }

    private fun perpendicularDistance(p: Point, a: Point, b: Point): Double {
        val dx = (b.x - a.x).toDouble(); val dy = (b.y - a.y).toDouble()
        if (dx == 0.0 && dy == 0.0) return hypot((p.x - a.x).toDouble(), (p.y - a.y).toDouble())
        return abs(dy * p.x - dx * p.y + b.x.toDouble() * a.y - b.y.toDouble() * a.x) / hypot(dx, dy)
    }

    private fun area(points: List<Point>): Double {
        var sum = 0.0
        points.indices.forEach { i ->
            val a = points[i]; val b = points[(i + 1) % points.size]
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
