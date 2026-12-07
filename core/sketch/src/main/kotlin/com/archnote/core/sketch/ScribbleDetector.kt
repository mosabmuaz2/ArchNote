package com.archnote.core.sketch

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

data class ScribbleResult(
    val reversals: Int,
    val pathToDiagonal: Float,
    val overlapDensity: Float,
    val bounds: Rect2D,
    val selfIntersections: Int = 0,
    val pathToMaxDimension: Float = 0f,
    val centralBandPasses: Int = 0,
)

data class ScribbleTarget(
    val id: String,
    val polylines: List<List<Point2D>>,
    val bounds: Rect2D,
)

/**
 * Geometric (non-ML) cursive-safe scribble-to-erase classifier (PROJECT_SPEC Phase 2, ADR-11).
 *
 * A finished pen stroke is classified as a deliberate scribble ONLY when it passes all gates:
 *  - compact bounding box,
 *  - high in-place retracing ratio (`pathLength / max(width, height) >= minPathToMaxDimension`),
 *  - at least [minReversals] sharp antiparallel reversals (`>= reversalAngleDeg` with sharp local turn,
 *    rejecting rounded cursive loops such as `a`, `o`, `e`, `l`, `m`, `n`, `w`, or Arabic `س/ش`),
 *  - at least [minCentralBandPasses] overlapping back-and-forth passes across the principal-axis central band,
 *  - at least [minSelfIntersections] true non-adjacent segment self-intersections, and
 *  - high self-overlap density.
 *
 * Target erasure is evaluated by [findScrubbedTargetIds], requiring >= 2 distinct segment crossings
 * or >= 35% bounding-box coverage with real contact so a single incidental grazing touch never erases.
 *
 * All units are world units (1.0 = 0.1 mm).
 */
class ScribbleDetector(
    private val minReversals: Int = 5,
    private val reversalAngleDeg: Float = 145f,
    private val minLocalTurnDeg: Float = 120f,
    private val minSegmentUnits: Float = 20f,
    private val resampleUnits: Float = 10f,
    private val rdpEpsilonUnits: Float = 8f,
    private val minPathToDiagonal: Float = 3.2f,
    private val minPathToMaxDimension: Float = 4.5f,
    private val minCentralBandPasses: Int = 4,
    private val minSelfIntersections: Int = 3,
    private val minDiagonalUnits: Float = 60f,
    private val maxBoundsDimensionUnits: Float = 850f,
    private val overlapRadiusUnits: Float = 22f,
    private val overlapMinIndexGap: Int = 8,
    private val minOverlapDensity: Float = 0.45f,
) {
    fun detect(points: List<Point2D>): ScribbleResult? {
        if (points.size < 8) return null
        val bounds = SketchGeometry.boundsOf(points) ?: return null
        val diagonal = hypot(bounds.width.toDouble(), bounds.height.toDouble()).toFloat()
        if (diagonal < minDiagonalUnits) return null
        if (bounds.width > maxBoundsDimensionUnits || bounds.height > maxBoundsDimensionUnits) return null

        val resampled = PolylineMath.resample(points, resampleUnits)
        if (resampled.size < 8) return null

        val pathLength = PolylineMath.pathLength(resampled)
        val maxDim = maxOf(bounds.width, bounds.height).coerceAtLeast(1e-3f)
        val pathToMaxDim = pathLength / maxDim
        if (pathToMaxDim < minPathToMaxDimension) return null

        val ratio = pathLength / diagonal
        if (ratio < minPathToDiagonal) return null

        val reversals = countReversals(resampled)
        if (reversals < minReversals) return null

        val centralBandPasses = countCentralBandPasses(resampled)
        if (centralBandPasses < minCentralBandPasses) return null

        val selfIntersections = countSelfIntersections(resampled)
        if (selfIntersections < minSelfIntersections) return null

        val overlap = overlapDensity(resampled)
        if (overlap < minOverlapDensity) return null

        return ScribbleResult(
            reversals = reversals,
            pathToDiagonal = ratio,
            overlapDensity = overlap,
            bounds = bounds,
            selfIntersections = selfIntersections,
            pathToMaxDimension = pathToMaxDim,
            centralBandPasses = centralBandPasses,
        )
    }

    /**
     * Convenience entry point combining [detect] and [findScrubbedTargetIds].
     */
    fun evaluateScribbleErase(
        scribblePoints: List<Point2D>,
        targets: List<ScribbleTarget>,
    ): Set<String> {
        detect(scribblePoints) ?: return emptySet()
        return findScrubbedTargetIds(scribblePoints, targets)
    }

    /**
     * Identifies only the specific target strokes/shapes that are genuinely scrubbed by [scribblePoints]:
     * requires `>= minTargetCrossings` (default 2) distinct segment crossings, OR
     * `coverageRatio >= minTargetCoverageRatio` (default 0.35) with real contact.
     * Single incidental grazing touches never trigger erasure.
     */
    fun findScrubbedTargetIds(
        scribblePoints: List<Point2D>,
        targets: List<ScribbleTarget>,
        minTargetCrossings: Int = 2,
        minTargetCoverageRatio: Float = 0.35f,
        crossingProximityUnits: Float = 8f,
        minCrossingSeparationUnits: Float = 12f,
    ): Set<String> {
        if (scribblePoints.size < 2 || targets.isEmpty()) return emptySet()
        val scribbleBounds = SketchGeometry.boundsOf(scribblePoints) ?: return emptySet()
        val paddedScribbleBounds = Rect2D(
            left = scribbleBounds.left - crossingProximityUnits,
            top = scribbleBounds.top - crossingProximityUnits,
            right = scribbleBounds.right + crossingProximityUnits,
            bottom = scribbleBounds.bottom + crossingProximityUnits,
        )
        val scribbleVerts = simplifyForIntersection(scribblePoints, epsilon = 4f)
        if (scribbleVerts.size < 2) return emptySet()

        val hits = HashSet<String>()
        val dedupedCrossings = ArrayList<Point2D>()

        for (target in targets) {
            if (!paddedScribbleBounds.intersects(target.bounds)) continue

            dedupedCrossings.clear()
            var minDist = Float.POSITIVE_INFINITY

            for (poly in target.polylines) {
                if (poly.isEmpty()) continue
                if (poly.size == 1) {
                    val pt = poly[0]
                    for (si in 0 until scribbleVerts.lastIndex) {
                        val d = PolylineMath.distancePointToSegment(pt, scribbleVerts[si], scribbleVerts[si + 1])
                        if (d < minDist) minDist = d
                        if (d <= crossingProximityUnits) {
                            addUniquePoint(dedupedCrossings, pt, minCrossingSeparationUnits)
                        }
                    }
                    continue
                }
                val targetVerts = simplifyForIntersection(poly, epsilon = 4f)
                if (targetVerts.size < 2) continue

                for (si in 0 until scribbleVerts.lastIndex) {
                    val a1 = scribbleVerts[si]
                    val a2 = scribbleVerts[si + 1]
                    for (ti in 0 until targetVerts.lastIndex) {
                        val b1 = targetVerts[ti]
                        val b2 = targetVerts[ti + 1]
                        val ix = segmentIntersectionPoint(a1, a2, b1, b2)
                        if (ix != null) {
                            minDist = 0f
                            addUniquePoint(dedupedCrossings, ix, minCrossingSeparationUnits)
                        } else {
                            val d = minSegmentDistance(a1, a2, b1, b2)
                            if (d < minDist) minDist = d
                        }
                    }
                }
            }

            val distinctCrossings = dedupedCrossings.size
            val hasRealContact = distinctCrossings >= 1 || minDist <= crossingProximityUnits
            if (!hasRealContact) continue

            // Ultra-conservative gate: MUST overlap >= 35% of the existing stroke's bounding box
            // with real geometric contact (never erase normal handwriting on incidental crossings).
            val coverage = paddedBoundsCoverageRatio(scribbleBounds, target.bounds, padUnits = 5f)
            if (coverage >= minTargetCoverageRatio) {
                hits.add(target.id)
            }
        }
        return hits
    }

    internal fun countReversals(resampled: List<Point2D>): Int {
        if (resampled.size < 5) return 0
        // 1 pass light [0.25, 0.5, 0.25] smoothing preserves sharp cusps while suppressing jitter
        val smoothed = ArrayList<Point2D>(resampled.size)
        smoothed.add(resampled.first())
        for (i in 1 until resampled.lastIndex) {
            val prev = resampled[i - 1]
            val cur = resampled[i]
            val next = resampled[i + 1]
            smoothed.add(
                Point2D(
                    x = 0.25f * prev.x + 0.5f * cur.x + 0.25f * next.x,
                    y = 0.25f * prev.y + 0.5f * cur.y + 0.25f * next.y,
                ),
            )
        }
        smoothed.add(resampled.last())

        val idx = PolylineMath.rdpIndices(smoothed, rdpEpsilonUnits)
        // Drop vertices closer than minSegmentUnits to the previous kept vertex while retaining source indices.
        val keptIndices = ArrayList<Int>(idx.size)
        for (i in idx) {
            if (keptIndices.isEmpty() || PolylineMath.dist(smoothed[keptIndices.last()], smoothed[i]) >= minSegmentUnits) {
                keptIndices.add(i)
            }
        }
        if (keptIndices.size < 3) return 0

        var count = 0
        val localWindow = 3 // 3 * 10 = 30 world units (3 mm) before & after vertex
        for (k in 1 until keptIndices.lastIndex) {
            val ia = keptIndices[k - 1]
            val ib = keptIndices[k]
            val ic = keptIndices[k + 1]
            val a = smoothed[ia]
            val b = smoothed[ib]
            val c = smoothed[ic]
            val macroTurn = PolylineMath.angleBetweenDeg(b.x - a.x, b.y - a.y, c.x - b.x, c.y - b.y)
            if (macroTurn <= reversalAngleDeg) continue

            val pPrev = resampled[(ib - localWindow).coerceAtLeast(0)]
            val pNext = resampled[(ib + localWindow).coerceAtMost(resampled.lastIndex)]
            val vCenter = resampled[ib]
            val localTurn = PolylineMath.angleBetweenDeg(
                vCenter.x - pPrev.x,
                vCenter.y - pPrev.y,
                pNext.x - vCenter.x,
                pNext.y - vCenter.y,
            )
            if (localTurn >= minLocalTurnDeg) {
                count++
            }
        }
        return count
    }

    internal fun countCentralBandPasses(resampled: List<Point2D>): Int {
        if (resampled.size < 4) return 0
        var mx = 0.0
        var my = 0.0
        for (p in resampled) {
            mx += p.x
            my += p.y
        }
        mx /= resampled.size
        my /= resampled.size

        var cxx = 0.0
        var cyy = 0.0
        var cxy = 0.0
        for (p in resampled) {
            val dx = p.x - mx
            val dy = p.y - my
            cxx += dx * dx
            cyy += dy * dy
            cxy += dx * dy
        }
        val theta = 0.5 * atan2(2.0 * cxy, cxx - cyy)
        val ux = cos(theta).toFloat()
        val uy = sin(theta).toFloat()

        val proj = FloatArray(resampled.size)
        var sMin = Float.POSITIVE_INFINITY
        var sMax = Float.NEGATIVE_INFINITY
        for (i in resampled.indices) {
            val p = resampled[i]
            val s = (p.x - mx.toFloat()) * ux + (p.y - my.toFloat()) * uy
            proj[i] = s
            if (s < sMin) sMin = s
            if (s > sMax) sMax = s
        }
        val span = sMax - sMin
        if (span < 40f) return 0

        val lo = sMin + 0.30f * span
        val hi = sMin + 0.70f * span
        var side = 0
        var passes = 0
        for (s in proj) {
            val nextSide = when {
                s <= lo -> -1
                s >= hi -> 1
                else -> side
            }
            if (side != 0 && nextSide != 0 && nextSide != side) {
                passes++
            }
            if (nextSide != 0) {
                side = nextSide
            }
        }
        return passes
    }

    internal fun countSelfIntersections(resampled: List<Point2D>): Int {
        val verts = simplifyForIntersection(resampled, epsilon = 4f)
        if (verts.size < 4) return 0
        val found = ArrayList<Point2D>()
        val segCount = verts.lastIndex
        for (i in 0 until segCount - 2) {
            val a1 = verts[i]
            val a2 = verts[i + 1]
            for (j in i + 2 until segCount) {
                val b1 = verts[j]
                val b2 = verts[j + 1]
                val ix = segmentIntersectionPoint(a1, a2, b1, b2) ?: continue
                addUniquePoint(found, ix, minSeparation = 6f)
            }
        }
        return found.size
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
                        if (abs(j - i) >= overlapMinIndexGap &&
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

    private fun simplifyForIntersection(points: List<Point2D>, epsilon: Float): List<Point2D> {
        if (points.size < 3) return points
        val idx = PolylineMath.rdpIndices(points, epsilon)
        return idx.map { points[it] }
    }

    private fun addUniquePoint(list: MutableList<Point2D>, candidate: Point2D, minSeparation: Float) {
        for (existing in list) {
            if (PolylineMath.dist(existing, candidate) < minSeparation) return
        }
        list.add(candidate)
    }

    private fun paddedBoundsCoverageRatio(scribbleBounds: Rect2D, targetBounds: Rect2D, padUnits: Float): Float {
        val tLeft = targetBounds.left - padUnits
        val tTop = targetBounds.top - padUnits
        val tRight = targetBounds.right + padUnits
        val tBottom = targetBounds.bottom + padUnits
        val tArea = (tRight - tLeft).coerceAtLeast(1e-3f) * (tBottom - tTop).coerceAtLeast(1e-3f)

        val ixLeft = maxOf(scribbleBounds.left - padUnits, tLeft)
        val ixTop = maxOf(scribbleBounds.top - padUnits, tTop)
        val ixRight = minOf(scribbleBounds.right + padUnits, tRight)
        val ixBottom = minOf(scribbleBounds.bottom + padUnits, tBottom)
        if (ixRight <= ixLeft || ixBottom <= ixTop) return 0f
        val ixArea = (ixRight - ixLeft) * (ixBottom - ixTop)
        return (ixArea / tArea).coerceIn(0f, 1f)
    }

    private fun minSegmentDistance(a1: Point2D, a2: Point2D, b1: Point2D, b2: Point2D): Float {
        val d1 = PolylineMath.distancePointToSegment(a1, b1, b2)
        val d2 = PolylineMath.distancePointToSegment(a2, b1, b2)
        val d3 = PolylineMath.distancePointToSegment(b1, a1, a2)
        val d4 = PolylineMath.distancePointToSegment(b2, a1, a2)
        return minOf(minOf(d1, d2), minOf(d3, d4))
    }

    private fun segmentIntersectionPoint(a1: Point2D, a2: Point2D, b1: Point2D, b2: Point2D): Point2D? {
        if (maxOf(a1.x, a2.x) < minOf(b1.x, b2.x) ||
            maxOf(b1.x, b2.x) < minOf(a1.x, a2.x) ||
            maxOf(a1.y, a2.y) < minOf(b1.y, b2.y) ||
            maxOf(b1.y, b2.y) < minOf(a1.y, a2.y)
        ) {
            return null
        }
        val rX = (a2.x - a1.x).toDouble()
        val rY = (a2.y - a1.y).toDouble()
        val sX = (b2.x - b1.x).toDouble()
        val sY = (b2.y - b1.y).toDouble()
        val denom = rX * sY - rY * sX
        val qmpX = (b1.x - a1.x).toDouble()
        val qmpY = (b1.y - a1.y).toDouble()

        if (abs(denom) < 1e-6) {
            // Collinear check
            val cross = qmpX * rY - qmpY * rX
            if (abs(cross) > 1e-3) return null
            val rLen2 = rX * rX + rY * rY
            if (rLen2 < 1e-6) return null
            val t0 = (qmpX * rX + qmpY * rY) / rLen2
            val t1 = ((b2.x - a1.x) * rX + (b2.y - a1.y) * rY) / rLen2
            val lo = maxOf(0.0, minOf(t0, t1))
            val hi = minOf(1.0, maxOf(t0, t1))
            if (lo > hi) return null
            val tMid = 0.5 * (lo + hi)
            return Point2D((a1.x + rX * tMid).toFloat(), (a1.y + rY * tMid).toFloat())
        }

        val t = (qmpX * sY - qmpY * sX) / denom
        val u = (qmpX * rY - qmpY * rX) / denom
        if (t in -1e-4..1.0001 && u in -1e-4..1.0001) {
            val tc = t.coerceIn(0.0, 1.0)
            return Point2D((a1.x + rX * tc).toFloat(), (a1.y + rY * tc).toFloat())
        }
        return null
    }
}
