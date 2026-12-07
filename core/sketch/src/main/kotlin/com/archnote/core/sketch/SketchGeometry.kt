package com.archnote.core.sketch

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.PI

data class Point2D(
    val x: Float,
    val y: Float,
)

data class Rect2D(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun intersects(other: Rect2D): Boolean =
        left <= other.right && right >= other.left && top <= other.bottom && bottom >= other.top

    fun translated(dx: Float, dy: Float): Rect2D =
        Rect2D(left + dx, top + dy, right + dx, bottom + dy)

    companion object {
        fun unionOf(rects: List<Rect2D>): Rect2D? {
            if (rects.isEmpty()) return null
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (r in rects) {
                if (r.left < minX) minX = r.left
                if (r.top < minY) minY = r.top
                if (r.right > maxX) maxX = r.right
                if (r.bottom > maxY) maxY = r.bottom
            }
            return Rect2D(minX, minY, maxX, maxY)
        }
    }
}

/**
 * Pure JVM geometry helpers for Highlighter hold-to-straighten (PROJECT_SPEC §7 Phase 1)
 * and Lasso even-odd hit testing (PROJECT_SPEC §7 Phase 2 / Phase 1 basic lasso).
 */
object SketchGeometry {
    /**
     * Straightens a highlighter segment between [start] and [end].
     * If |angle| <= 3 degrees from horizontal, snaps to exact horizontal (y = average or start.y).
     */
    fun straightenHighlighterEndpoints(start: Point2D, end: Point2D): Pair<Point2D, Point2D> {
        val dx = end.x - start.x
        val dy = end.y - start.y
        if (hypot(dx.toDouble(), dy.toDouble()) < 1e-3) return start to end
        val angleDeg = abs(atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI)
        val nearHorizontal = angleDeg <= 3.0 || abs(angleDeg - 180.0) <= 3.0
        return if (nearHorizontal) {
            start to Point2D(end.x, start.y)
        } else {
            start to end
        }
    }

    /**
     * Samples a straight segment every [stepUnits] (default 5.0 units = 0.5 mm per PROJECT_SPEC §4.10).
     * Guards against non-finite endpoints, invalid step sizes, and degenerate zero-length segments.
     */
    fun sampleLineSegment(start: Point2D, end: Point2D, stepUnits: Float = 5f): List<Point2D> {
        if (!start.x.isFinite() || !start.y.isFinite() || !end.x.isFinite() || !end.y.isFinite()) {
            return emptyList()
        }
        val safeStep = if (stepUnits.isFinite() && stepUnits > 1e-2f) stepUnits else 5f
        val dist = hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()).toFloat()
        if (!dist.isFinite() || dist < 1e-3f) return listOf(start)
        if (dist <= safeStep) return listOf(start, end)
        val count = (dist / safeStep).toInt().coerceIn(1, 4096)
        val result = ArrayList<Point2D>(count + 1)
        for (i in 0..count) {
            val t = i.toFloat() / count.toFloat()
            result.add(
                Point2D(
                    x = start.x + (end.x - start.x) * t,
                    y = start.y + (end.y - start.y) * t,
                ),
            )
        }
        return result
    }

    /**
     * Even-odd rule point-in-polygon test for freehand Lasso selection.
     */
    fun isPointInPolygon(point: Point2D, polygon: List<Point2D>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val xi = polygon[i].x
            val yi = polygon[i].y
            val xj = polygon[j].x
            val yj = polygon[j].y
            val intersects = ((yi > point.y) != (yj > point.y)) &&
                (point.x < (xj - xi) * (point.y - yi) / ((yj - yi).takeIf { it != 0f } ?: 1e-6f) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * An object is selected by a closed lasso if >= 60% of its sampled points lie inside the polygon.
     */
    fun isStrokeSelectedByLasso(
        sampledPoints: List<Point2D>,
        lassoPolygon: List<Point2D>,
        threshold: Float = 0.60f,
    ): Boolean {
        if (sampledPoints.isEmpty() || lassoPolygon.size < 3) return false
        var insideCount = 0
        for (p in sampledPoints) {
            if (isPointInPolygon(p, lassoPolygon)) insideCount++
        }
        return insideCount.toFloat() / sampledPoints.size.toFloat() >= threshold
    }

    /**
     * Translates a sequence of world-space stroke coordinates by `(dx, dy)`.
     */
    fun translatePoints(points: List<Point2D>, dx: Float, dy: Float): List<Point2D> =
        points.map { Point2D(it.x + dx, it.y + dy) }

    /**
     * Computes the axis-aligned bounding box of a non-empty list of finite points.
     */
    fun boundsOf(points: List<Point2D>): Rect2D? {
        if (points.isEmpty()) return null
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var any = false
        for (p in points) {
            if (!p.x.isFinite() || !p.y.isFinite()) continue
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
            any = true
        }
        return if (any) Rect2D(minX, minY, maxX, maxY) else null
    }
}
