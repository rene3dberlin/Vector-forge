package de.rene3d.vectorforge.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Raster-to-vector conversion for binary artwork.
 *
 * Contours follow pixel boundaries (rather than tracing pixel centres), which keeps
 * exported paths closed and gives DXF/CNC consumers predictable geometry.
 */
object VectorEngine {
    data class Point(val x: Int, val y: Int)
    data class ContourInfo(
        val points: List<Point>,
        val areaPixels: Double,
        val perimeterPixels: Double,
        val isClockwise: Boolean
    )

    private data class Edge(val from: Point, val to: Point, val direction: Int)

    fun svg(bitmap: Bitmap, minAreaPixels: Int = 1, simplifyTolerance: Double = 0.0): String {
        val pathData = contours(bitmap, minAreaPixels).mapNotNull { raw ->
            val points = if (simplifyTolerance > 0.0) simplifyClosed(raw, simplifyTolerance) else raw
            if (points.size < 3) null else buildString {
                append("M ").append(points[0].x).append(" ").append(points[0].y)
                points.drop(1).forEach { append(" L ").append(it.x).append(" ").append(it.y) }
                append(" Z")
            }
        }.joinToString(" ")

        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(bitmap.width)
                .append("\" height=\"").append(bitmap.height).append("\" viewBox=\"0 0 ")
                .append(bitmap.width).append(" ").append(bitmap.height).append("\">\n")
            append("<path d=\"").append(pathData)
                .append("\" fill=\"#000000\" fill-rule=\"evenodd\" clip-rule=\"evenodd\" ")
                .append("stroke=\"none\" shape-rendering=\"geometricPrecision\"/>\n</svg>")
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
                points.forEach { point ->
                    append("10\n").append(point.x).append("\n20\n").append(bitmap.height - point.y).append("\n")
                }
            }
            append("0\nENDSEC\n0\nEOF\n")
        }
    }

    /** Returns closed outer and inner boundaries. Even-odd fill preserves holes. */
    fun contours(bitmap: Bitmap, minAreaPixels: Int = 1): List<List<Point>> {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return emptyList()

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        // Use perceived luminance and ignore transparent pixels. Red-only thresholding
        // incorrectly classified saturated red/blue artwork and transparent PNG edges.
        val mask = BooleanArray(pixels.size) { index ->
            val color = pixels[index]
            Color.alpha(color) > 16 && luminance(color) < 128
        }
        fun isBlack(x: Int, y: Int): Boolean =
            x in 0 until width && y in 0 until height && mask[y * width + x]

        val edges = ArrayList<Edge>()
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (!isBlack(x, y)) continue
                if (!isBlack(x, y - 1)) edges += Edge(Point(x, y), Point(x + 1, y), 0)
                if (!isBlack(x + 1, y)) edges += Edge(Point(x + 1, y), Point(x + 1, y + 1), 1)
                if (!isBlack(x, y + 1)) edges += Edge(Point(x + 1, y + 1), Point(x, y + 1), 2)
                if (!isBlack(x - 1, y)) edges += Edge(Point(x, y + 1), Point(x, y), 3)
            }
        }
        if (edges.isEmpty()) return emptyList()

        val outgoing = HashMap<Point, MutableList<Int>>()
        edges.forEachIndexed { index, edge ->
            outgoing.getOrPut(edge.from) { ArrayList(2) }.add(index)
        }

        val used = BooleanArray(edges.size)
        val result = ArrayList<List<Point>>()
        for (start in edges.indices) {
            if (used[start]) continue
            val contour = ArrayList<Point>()
            var current = start
            val first = edges[start].from
            var guard = 0
            var closed = false

            while (!used[current] && guard++ <= edges.size) {
                val edge = edges[current]
                used[current] = true
                contour += edge.from
                if (edge.to == first) {
                    closed = true
                    break
                }

                val candidates = outgoing[edge.to].orEmpty().filterNot { used[it] }
                if (candidates.isEmpty()) break

                // At diagonal contacts multiple edges may share a vertex. Prefer the
                // tightest right-hand boundary so separate regions do not get spliced.
                current = candidates.minByOrNull { candidate ->
                    when ((edges[candidate].direction - edge.direction + 4) % 4) {
                        1 -> 0
                        0 -> 1
                        3 -> 2
                        else -> 3
                    }
                } ?: break
            }

            if (closed && contour.size >= 3 && area(contour) >= minAreaPixels) {
                val compact = removeCollinear(contour)
                if (compact.size >= 3) result += compact
            }
        }
        return result
    }

    fun analyze(bitmap: Bitmap, minAreaPixels: Int = 1): List<ContourInfo> =
        contours(bitmap, minAreaPixels).map { points ->
            var perimeter = 0.0
            points.indices.forEach { index ->
                val a = points[index]
                val b = points[(index + 1) % points.size]
                perimeter += hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
            }
            ContourInfo(points, area(points), perimeter, signedArea(points) < 0.0)
        }

    /** Closed Douglas-Peucker simplification; keeps the original contour if it degenerates. */
    fun simplifyClosed(points: List<Point>, tolerance: Double): List<Point> {
        if (points.size <= 4 || tolerance <= 0.0) return points
        val pivot = points.indices.maxByOrNull { index ->
            val point = points[index]
            hypot((point.x - points[0].x).toDouble(), (point.y - points[0].y).toDouble())
        } ?: return points

        val firstHalf = simplifyOpen(points.subList(0, pivot + 1), tolerance)
        val secondHalf = simplifyOpen(points.subList(pivot, points.size) + points[0], tolerance)
        val joined = firstHalf.dropLast(1) + secondHalf.dropLast(1)
        return if (joined.size >= 3 && area(joined) > 0.0) joined else points
    }

    private fun simplifyOpen(points: List<Point>, tolerance: Double): List<Point> {
        if (points.size <= 2) return points
        val first = points.first()
        val last = points.last()
        var maxDistance = 0.0
        var index = 0
        for (i in 1 until points.lastIndex) {
            val distance = perpendicularDistance(points[i], first, last)
            if (distance > maxDistance) {
                maxDistance = distance
                index = i
            }
        }
        if (maxDistance <= tolerance) return listOf(first, last)
        return simplifyOpen(points.subList(0, index + 1), tolerance).dropLast(1) +
            simplifyOpen(points.subList(index, points.size), tolerance)
    }

    private fun perpendicularDistance(point: Point, a: Point, b: Point): Double {
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        if (dx == 0.0 && dy == 0.0) {
            return hypot((point.x - a.x).toDouble(), (point.y - a.y).toDouble())
        }
        return abs(dy * point.x - dx * point.y + b.x.toDouble() * a.y - b.y.toDouble() * a.x) /
            hypot(dx, dy)
    }

    private fun luminance(color: Int): Int =
        (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)).toInt()

    private fun area(points: List<Point>): Double = abs(signedArea(points))

    private fun signedArea(points: List<Point>): Double {
        var sum = 0.0
        points.indices.forEach { index ->
            val a = points[index]
            val b = points[(index + 1) % points.size]
            sum += a.x.toDouble() * b.y - b.x.toDouble() * a.y
        }
        return sum / 2.0
    }

    private fun removeCollinear(points: List<Point>): List<Point> {
        if (points.size < 4) return points
        return points.filterIndexed { index, point ->
            val previous = points[(index - 1 + points.size) % points.size]
            val next = points[(index + 1) % points.size]
            (point.x - previous.x).toLong() * (next.y - point.y).toLong() -
                (point.y - previous.y).toLong() * (next.x - point.x).toLong() != 0L
        }
    }
}
