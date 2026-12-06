package com.archnote.core.ink

import androidx.ink.geometry.AffineTransform
import androidx.ink.geometry.Intersection.intersects
import androidx.ink.geometry.MutableParallelogram
import androidx.ink.geometry.MutableSegment
import androidx.ink.geometry.MutableVec
import androidx.ink.strokes.Stroke
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D

/**
 * Geometry-based whole-stroke eraser in world coordinates (PROJECT_SPEC §4.10, ADR-07, Ink skill).
 * Resets [previousPoint] on both start and end so consecutive strokes never connect across the page.
 */
class StrokeEraserEngine {
    private var previousPoint: MutableVec? = null
    private val currentPoint = MutableVec()
    private val segment = MutableSegment()
    private val parallelogram = MutableParallelogram()

    fun start(pointWorld: Point2D) {
        previousPoint = MutableVec(pointWorld.x, pointWorld.y)
    }

    fun end() {
        previousPoint = null
    }

    /**
     * Returns the world-space AABB covering the swept eraser capsule from the previous pointer
     * position to [pointWorld] expanded by [radiusUnits] (for accurate [SpatialIndex] queries).
     */
    fun sweptQueryBounds(pointWorld: Point2D, radiusUnits: Float): Rect2D {
        val pad = radiusUnits.coerceAtLeast(10f) * 1.5f
        val prev = previousPoint
        val minX = if (prev != null) minOf(prev.x, pointWorld.x) else pointWorld.x
        val minY = if (prev != null) minOf(prev.y, pointWorld.y) else pointWorld.y
        val maxX = if (prev != null) maxOf(prev.x, pointWorld.x) else pointWorld.x
        val maxY = if (prev != null) maxOf(prev.y, pointWorld.y) else pointWorld.y
        return Rect2D(
            left = minX - pad,
            top = minY - pad,
            right = maxX + pad,
            bottom = maxY + pad,
        )
    }

    /**
     * Returns IDs of strokes intersecting the swept eraser capsule from the previous point to [pointWorld].
     * Always advances [previousPoint] even when [candidates] is empty so consecutive queries never
     * span stale gaps across the page.
     */
    fun hitTestWorld(
        pointWorld: Point2D,
        radiusUnits: Float,
        candidates: List<Pair<String, Stroke>>,
    ): Set<String> {
        val prev = previousPoint
        currentPoint.x = pointWorld.x
        currentPoint.y = pointWorld.y

        if (candidates.isEmpty()) {
            previousPoint = MutableVec(pointWorld.x, pointWorld.y)
            return emptySet()
        }

        val pStart = prev ?: MutableVec(pointWorld.x, pointWorld.y)
        segment.start.x = pStart.x
        segment.start.y = pStart.y
        segment.end.x = currentPoint.x
        segment.end.y = currentPoint.y

        parallelogram.populateFromSegmentAndPadding(segment, radiusUnits.coerceAtLeast(10f))
        previousPoint = MutableVec(pointWorld.x, pointWorld.y)

        val hits = HashSet<String>()
        for ((id, stroke) in candidates) {
            if (stroke.shape.intersects(parallelogram, AffineTransform.IDENTITY)) {
                hits.add(id)
            }
        }
        return hits
    }

    /**
     * Pure-Kotlin swept-capsule hit test against world-space stroke polylines using the exact same
     * `[previousPoint -> pointWorld]` capsule and [radiusUnits] semantics as [hitTestWorld].
     * Enables deterministic JVM unit testing without Android JNI (`libink.so`).
     */
    fun hitTestPolylinesWorld(
        pointWorld: Point2D,
        radiusUnits: Float,
        candidates: List<Pair<String, List<Point2D>>>,
    ): Set<String> {
        val prev = previousPoint
        val startPt = if (prev != null) Point2D(prev.x, prev.y) else pointWorld
        val r = radiusUnits.coerceAtLeast(10f)
        val rSq = r * r
        previousPoint = MutableVec(pointWorld.x, pointWorld.y)

        if (candidates.isEmpty()) return emptySet()

        val hits = HashSet<String>()
        for ((id, poly) in candidates) {
            if (poly.isEmpty()) continue
            if (poly.size == 1) {
                if (pointToSegmentDistSq(poly[0], startPt, pointWorld) <= rSq) {
                    hits.add(id)
                }
                continue
            }
            for (i in 1 until poly.size) {
                if (segmentToSegmentDistSq(startPt, pointWorld, poly[i - 1], poly[i]) <= rSq) {
                    hits.add(id)
                    break
                }
            }
        }
        return hits
    }

    private fun pointToSegmentDistSq(p: Point2D, a: Point2D, b: Point2D): Float {
        val abx = b.x - a.x
        val aby = b.y - a.y
        val lenSq = abx * abx + aby * aby
        if (lenSq <= 1e-6f) {
            val dx = p.x - a.x
            val dy = p.y - a.y
            return dx * dx + dy * dy
        }
        val t = (((p.x - a.x) * abx + (p.y - a.y) * aby) / lenSq).coerceIn(0f, 1f)
        val cx = a.x + t * abx
        val cy = a.y + t * aby
        val dx = p.x - cx
        val dy = p.y - cy
        return dx * dx + dy * dy
    }

    private fun segmentsIntersect(a1: Point2D, a2: Point2D, b1: Point2D, b2: Point2D): Boolean {
        fun cross(o: Point2D, u: Point2D, v: Point2D): Float =
            (u.x - o.x) * (v.y - o.y) - (u.y - o.y) * (v.x - o.x)
        val d1 = cross(a1, a2, b1)
        val d2 = cross(a1, a2, b2)
        val d3 = cross(b1, b2, a1)
        val d4 = cross(b1, b2, a2)
        return ((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) &&
            ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))
    }

    private fun segmentToSegmentDistSq(a1: Point2D, a2: Point2D, b1: Point2D, b2: Point2D): Float {
        if (segmentsIntersect(a1, a2, b1, b2)) return 0f
        return minOf(
            pointToSegmentDistSq(a1, b1, b2),
            pointToSegmentDistSq(a2, b1, b2),
            pointToSegmentDistSq(b1, a1, a2),
            pointToSegmentDistSq(b2, a1, a2),
        )
    }
}
