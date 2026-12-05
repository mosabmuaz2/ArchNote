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
}
