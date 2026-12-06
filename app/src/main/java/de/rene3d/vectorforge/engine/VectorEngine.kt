package de.rene3d.vectorforge.engine

import android.graphics.Bitmap
import android.graphics.Color
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Raster-to-vector conversion for binary artwork.
 *
 * Contours follow pixel boundaries. SVG output converts simplified contours into
 * cubic Bezier segments while preserving detected corners. DXF remains closed
 * polyline geometry so existing CAD/CAM workflows stay compatible.
 */
object VectorEngine {
    data class Point(val x: Int, val y: Int)
    data class ContourInfo(
        val points: List<Point>,
        val areaPixels: Double,
        val perimeterPixels: Double,
        val isClockwise: Boolean
    )
    data class QualityReport(
        val contourCount: Int,
        val outerContours: Int,
        val innerCutouts: Int,
        val sourceNodes: Int,
        val optimizedNodes: Int,
        val invalidContours: Int
    )

    private data class Edge(val from: Point, val to: Point, val direction: Int)

    /**
     * Exports real vector paths. A small baseline simplification removes pixel
     * stair-stepping; the requested tolerance can simplify more aggressively.
     * curveSmoothness is clamped to 0..1 and defaults to a conservative value.
     */
    fun svg(
        bitmap: Bitmap,
        minAreaPixels: Int = 1,
        simplifyTolerance: Double = 0.0,
        curveSmoothness: Double = 0.82
    ): String {
        val smoothness = curveSmoothness.coerceIn(0.0, 1.0)
        val tolerance = max(0.75, simplifyTolerance.coerceAtLeast(0.0))
        val pathData = contours(bitmap, minAreaPixels).mapNotNull { raw ->
            val points = simplifyClosed(raw, tolerance)
            if (points.size < 3) null else toBezierPath(points, smoothness)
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

    /**
     * DXF uses straight closed polylines. Bezier SVG smoothing is intentionally
     * not applied here because DXF consumers need explicit CAM-friendly vertices.
     */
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

            while (!used[current] && guard++ < edges.size + 1) {
                val edge = edges[current]
                used[current] = true
                contour += edge.from
                if (edge.to == first) {
                    closed = true
                    break
                }

                val candidates = outgoing[edge.to].orEmpty().filterNot { used[it] }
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

            if (closed && contour.size >= 3 && area(contour) >= minAreaPixels) {
                val compact = removeCollinear(removeDuplicateNeighbors(contour))
                if (compact.size >= 3 && area(compact) > 0.0) result += compact
            }
        }
        // Identical rings can be emitted at shared raster junctions. Keep one copy,
        // treating a reversed traversal as the same geometric contour.
        return result.distinctBy { canonicalContourKey(it) }
    }

    /** Geometry-focused report used by the editor before exporting an SVG. */
    fun qualityReport(bitmap: Bitmap, minAreaPixels: Int = 1, simplifyTolerance: Double = 0.0): QualityReport {
        val rings = contours(bitmap, minAreaPixels)
        var invalid = 0
        var outer = 0
        var holes = 0
        var sourceNodes = 0
        var optimizedNodes = 0
        rings.forEach { ring ->
            sourceNodes += ring.size
            val hasZeroLengthEdge = ring.indices.any { i ->
                ring[i] == ring[(i + 1) % ring.size]
            }
            if (ring.size < 3 || area(ring) <= 0.0 || hasZeroLengthEdge) invalid++
            if (signedArea(ring) > 0.0) outer++ else holes++
            optimizedNodes += simplifyClosed(ring, simplifyTolerance.coerceAtLeast(0.0)).size
        }
        return QualityReport(
            contourCount = rings.size,
            outerContours = outer,
            innerCutouts = holes,
            sourceNodes = sourceNodes,
            optimizedNodes = optimizedNodes,
            invalidContours = invalid
        )
    }

    private fun removeDuplicateNeighbors(points: List<Point>): List<Point> {
        if (points.isEmpty()) return points
        val compact = ArrayList<Point>(points.size)
        points.forEach { point -> if (compact.lastOrNull() != point) compact += point }
        if (compact.size > 1 && compact.first() == compact.last()) compact.removeAt(compact.lastIndex)
        return compact
    }

    private fun canonicalContourKey(points: List<Point>): String {
        if (points.isEmpty()) return ""
        val start = points.indices.minWithOrNull(compareBy<Int>({ points[it].x }, { points[it].y })) ?: 0
        val forward = (points.indices).map { points[(start + it) % points.size] }
        val reverseStart = points.indices.minWithOrNull(compareBy<Int>({ points[it].x }, { points[it].y })) ?: 0
        val reverse = (points.indices).map { points[(reverseStart - it + points.size) % points.size] }
        fun encode(ring: List<Point>) = ring.joinToString(";") { "${it.x},${it.y}" }
        val a = encode(forward)
        val b = encode(reverse)
        return if (a <= b) a else b
    }

    /** Counts connected vector regions and their source contour vertices. */
    fun analyze(bitmap: Bitmap, minAreaPixels: Int = 1): List<ContourInfo> =
        contours(bitmap, minAreaPixels).map { points ->
            var perimeter = 0.0
            points.indices.forEach { index ->
                val a = points[index]
                val b = points[(index + 1) % points.size]
                perimeter += hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
            }
            ContourInfo(points, area(points), perimeter, signedArea(points) > 0.0)
        }

    /**
     * Closed Douglas-Peucker simplification. The contour is split at a farthest
     * point to avoid treating the closed path's duplicated start/end as a line.
     */
    fun simplifyClosed(points: List<Point>, tolerance: Double): List<Point> {
        if (points.size <= 4 || tolerance <= 0.0) return points
        val pivot = points.indices.maxByOrNull { index ->
            hypot(
                (points[index].x - points[0].x).toDouble(),
                (points[index].y - points[0].y).toDouble()
            )
        } ?: return points

        val firstHalf = simplifyOpen(points.subList(0, pivot + 1), tolerance)
        val secondHalf = simplifyOpen(points.subList(pivot, points.size) + points[0], tolerance)
        val joined = firstHalf.dropLast(1) + secondHalf.dropLast(1)
        return if (joined.size >= 3 && area(joined) > 0.0) joined else points
    }

    /**
     * Builds one cubic segment per edge. Tangents are estimated from neighboring
     * vertices; at detected corners they are constrained to the edge direction,
     * preventing rounded-off logo corners and pointed letter features.
     */
    private fun toBezierPath(points: List<Point>, smoothness: Double): String {
        if (points.size < 3) return ""
        if (smoothness <= 0.001 || points.size < 5) return toLinePath(points)
        val count = points.size
        val cornerIndices = points.indices.filter { isCorner(points, it) }
        if (cornerIndices.size < 2) return smoothRingPath(points, smoothness)
        return buildString {
            val first = cornerIndices.first()
            append("M ").append(points[first].x).append(" ").append(points[first].y)
            for (cornerPosition in cornerIndices.indices) {
                val startIndex = cornerIndices[cornerPosition]
                val endIndex = cornerIndices[(cornerPosition + 1) % cornerIndices.size]
                val span = ArrayList<Point>()
                var index = startIndex
                span += points[index]
                while (index != endIndex) {
                    index = (index + 1) % count
                    span += points[index]
                    if (span.size > count + 1) break
                }
                if (span.size < 2) continue
                val a = span.first()
                val b = span.last()
                val before = points[(startIndex - 1 + count) % count]
                val after = points[(endIndex + 1) % count]
                val chord = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
                val handle = chord * smoothness.coerceIn(0.0, 1.0) * 0.36
                val startDx = (span[1].x - before.x).toDouble()
                val startDy = (span[1].y - before.y).toDouble()
                val endDx = (after.x - span[span.lastIndex - 1].x).toDouble()
                val endDy = (after.y - span[span.lastIndex - 1].y).toDouble()
                val startLength = hypot(startDx, startDy).coerceAtLeast(0.001)
                val endLength = hypot(endDx, endDy).coerceAtLeast(0.001)
                val c1x = a.x + startDx / startLength * handle
                val c1y = a.y + startDy / startLength * handle
                val c2x = b.x - endDx / endLength * handle
                val c2y = b.y - endDy / endLength * handle
                append(" C ").append(number(c1x)).append(" ").append(number(c1y)).append(" ")
                    .append(number(c2x)).append(" ").append(number(c2y)).append(" ")
                    .append(b.x).append(" ").append(b.y)
            }
            append(" Z")
        }
    }

    private fun smoothRingPath(points: List<Point>, smoothness: Double): String =
        buildString {
            append("M ").append(points.first().x).append(" ").append(points.first().y)
            for (i in points.indices) {
                val a = points[i]
                val b = points[(i + 1) % points.size]
                val prev = points[(i - 1 + points.size) % points.size]
                val next = points[(i + 2) % points.size]
                val dx1 = (b.x - prev.x) * smoothness / 6.0
                val dy1 = (b.y - prev.y) * smoothness / 6.0
                val dx2 = (next.x - a.x) * smoothness / 6.0
                val dy2 = (next.y - a.y) * smoothness / 6.0
                append(" C ").append(number(a.x + dx1)).append(" ").append(number(a.y + dy1)).append(" ")
                    .append(number(b.x - dx2)).append(" ").append(number(b.y - dy2)).append(" ")
                    .append(b.x).append(" ").append(b.y)
            }
            append(" Z")
        }

    /** Rasterizes the same fitted contour geometry used by SVG export for visual comparison. */
    fun vectorPreview(
        bitmap: Bitmap,
        minAreaPixels: Int = 1,
        simplifyTolerance: Double = 0.0,
        curveSmoothness: Double = 0.82
    ): Bitmap {
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = android.graphics.Paint.Style.FILL
        }
        val path = android.graphics.Path().apply { fillType = android.graphics.Path.FillType.EVEN_ODD }
        contours(bitmap, minAreaPixels).forEach { raw ->
            val points = simplifyClosed(raw, max(0.75, simplifyTolerance))
            if (points.size >= 3) appendBezierToPath(path, points, curveSmoothness)
        }
        canvas.drawPath(path, paint)
        return output
    }

    private fun appendBezierToPath(path: android.graphics.Path, points: List<Point>, smoothness: Double) {
        val count = points.size
        val corners = points.indices.filter { isCorner(points, it) }
        val start = if (corners.isNotEmpty()) corners.first() else 0
        path.moveTo(points[start].x.toFloat(), points[start].y.toFloat())
        if (smoothness <= 0.001 || points.size < 5) {
            for (step in 1..count) {
                val point = points[(start + step) % count]
                path.lineTo(point.x.toFloat(), point.y.toFloat())
            }
        } else if (corners.size >= 2) {
            corners.forEachIndexed { ci, startIndex ->
                val endIndex = corners[(ci + 1) % corners.size]
                val span = ArrayList<Point>()
                var index = startIndex
                span += points[index]
                while (index != endIndex) {
                    index = (index + 1) % count
                    span += points[index]
                    if (span.size > count + 1) break
                }
                val a = span.first()
                val b = span.last()
                val before = points[(startIndex - 1 + count) % count]
                val after = points[(endIndex + 1) % count]
                val handle = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * smoothness.coerceIn(0.0, 1.0) * 0.36
                val sx = (span[1].x - before.x).toDouble()
                val sy = (span[1].y - before.y).toDouble()
                val ex = (after.x - span[span.lastIndex - 1].x).toDouble()
                val ey = (after.y - span[span.lastIndex - 1].y).toDouble()
                val sl = hypot(sx, sy).coerceAtLeast(0.001)
                val el = hypot(ex, ey).coerceAtLeast(0.001)
                path.cubicTo(
                    (a.x + sx / sl * handle).toFloat(), (a.y + sy / sl * handle).toFloat(),
                    (b.x - ex / el * handle).toFloat(), (b.y - ey / el * handle).toFloat(),
                    b.x.toFloat(), b.y.toFloat()
                )
            }
        } else {
            for (i in points.indices) {
                val a = points[i]
                val b = points[(i + 1) % count]
                val previous = points[(i - 1 + count) % count]
                val next = points[(i + 2) % count]
                path.cubicTo(
                    (a.x + (b.x - previous.x) * smoothness / 6.0).toFloat(),
                    (a.y + (b.y - previous.y) * smoothness / 6.0).toFloat(),
                    (b.x - (next.x - a.x) * smoothness / 6.0).toFloat(),
                    (b.y - (next.y - a.y) * smoothness / 6.0).toFloat(),
                    b.x.toFloat(), b.y.toFloat()
                )
            }
        }
        path.close()
    }

    private fun isCorner(points: List<Point>, index: Int): Boolean {
        val count = points.size
        val previous = points[(index - 1 + count) % count]
        val current = points[index]
        val next = points[(index + 1) % count]
        val ax = (current.x - previous.x).toDouble()
        val ay = (current.y - previous.y).toDouble()
        val bx = (next.x - current.x).toDouble()
        val by = (next.y - current.y).toDouble()
        val al = hypot(ax, ay)
        val bl = hypot(bx, by)
        if (al < 0.001 || bl < 0.001) return true
        val cosine = ((ax * bx + ay * by) / (al * bl)).coerceIn(-1.0, 1.0)
        // Preserve pronounced corners (> about 65 degrees); smooth shallow raster steps.
        return cosine < 0.423
    }

    private fun toLinePath(points: List<Point>): String = buildString {
        append("M ").append(points[0].x).append(" ").append(points[0].y)
        points.drop(1).forEach { append(" L ").append(it.x).append(" ").append(it.y) }
        append(" Z")
    }

    private fun number(value: Double): String {
        val rounded = (value * 1000.0).toLong() / 1000.0
        return String.format(Locale.US, "%.3f", rounded).trimEnd('0').trimEnd('.')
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
