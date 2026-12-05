package com.archnote.core.sketch

import kotlin.math.floor
import kotlin.math.hypot

data class ScribbleResult(
    val reversals: Int,
    val pathToDiagonal: Float,
    val overlapDensity: Float,
    val bounds: Rect2D,
)

/**
 * Geometric (non-ML) scribble-to-erase detector (PROJECT_SPEC Phase 2, ADR-11).
 *
 * A finished pen stroke is a scribble when it has
 *  - at least [minReversals] sharp direction reversals (turn angle > [reversalAngleDeg]),
 *  - a compact bounding box,
 *  - a high path-length / diagonal ratio, and
 *  - a high self-overlap density (the pen repeatedly re-visits its own earlier path).
 *
 * All units are world units (1.0 = 0.1 mm).
 */
class ScribbleDetector(
    private val minReversals: Int = 3,
    private val reversalAngleDeg: Float = 130f,
    private val minSegmentUnits: Float = 20f,
    private val resampleUnits: Float = 10f,
    private val rdpEpsilonUnits: Float = 8f,
    private val minPathToDiagonal: Float = 3.5f,
    private val minDiagonalUnits: Float = 60f,
    private val maxBoundsDimensionUnits: Float = 1000f,
    private val overlapRadiusUnits: Float = 15f,
    private val overlapMinIndexGap: Int = 8,
    private val minOverlapDensity: Float = 0.4f,
) {
    fun detect(points: List<Point2D>): ScribbleResult? {
        if (points.size < 6) return null
        val bounds = SketchGeometry.boundsOf(points) ?: return null
        val diagonal = hypot(bounds.width.toDouble(), bounds.height.toDouble()).toFloat()
        if (diagonal < minDiagonalUnits) return null
        if (bounds.width > maxBoundsDimensionUnits || bounds.height > maxBoundsDimensionUnits) return null

        val resampled = PolylineMath.resample(points, resampleUnits)
        if (resampled.size < 6) return null
        val pathLength = PolylineMath.pathLength(resampled)
        val ratio = pathLength / diagonal
        if (ratio < minPathToDiagonal) return null

        val reversals = countReversals(resampled)
        if (reversals < minReversals) return null

        val overlap = overlapDensity(resampled)
        if (overlap < minOverlapDensity) return null

        return ScribbleResult(reversals, ratio, overlap, bounds)
    }

    internal fun countReversals(resampled: List<Point2D>): Int {
        val idx = PolylineMath.rdpIndices(resampled, rdpEpsilonUnits)
        // Drop vertices closer than minSegmentUnits to the previous kept vertex (ignore tiny excursions).
        val verts = ArrayList<Point2D>(idx.size)
        for (i in idx) {
            val p = resampled[i]
            if (verts.isEmpty() || PolylineMath.dist(verts.last(), p) >= minSegmentUnits) verts.add(p)
        }
        var count = 0
        for (i in 1 until verts.lastIndex) {
            val a = verts[i - 1]
            val b = verts[i]
            val c = verts[i + 1]
            val turn = PolylineMath.angleBetweenDeg(b.x - a.x, b.y - a.y, c.x - b.x, c.y - b.y)
            if (turn > reversalAngleDeg) count++
        }
        return count
    }

    internal fun overlapDensity(resampled: List<Point2D>): Float {
        val cell = overlapRadiusUnits
        val grid = HashMap<Long, MutableList<Int>>()
        fun key(cx: Int, cy: Int): Long = (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
        for ((i, p) in resampled.withIndex()) {
            grid.getOrPut(key(floor(p.x / cell).toInt(), floor(p.y / cell).toInt())) { ArrayList(4) }.add(i)
        }
        var overlapping = 0
        for ((i, p) in resampled.withIndex()) {
            val cx = floor(p.x / cell).toInt()
            val cy = floor(p.y / cell).toInt()
            var hit = false
            loop@ for (dy in -1..1) {
                for (dx in -1..1) {
                    val bucket = grid[key(cx + dx, cy + dy)] ?: continue
                    for (j in bucket) {
                        if (kotlin.math.abs(j - i) >= overlapMinIndexGap &&
                            PolylineMath.dist(p, resampled[j]) <= overlapRadiusUnits
                        ) {
                            hit = true
                            break@loop
                        }
                    }
                }
            }
            if (hit) overlapping++
        }
        return overlapping.toFloat() / resampled.size.toFloat()
    }
}
