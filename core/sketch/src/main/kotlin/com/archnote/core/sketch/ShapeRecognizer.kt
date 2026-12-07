package com.archnote.core.sketch

import com.archnote.core.model.ShapeKind
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Result of [ShapeRecognizer.recognize]. [points] are the editable control points (world units):
 *  - LINE / ARROW: start, end
 *  - CIRCLE / ELLIPSE: center, major-axis end, minor-axis end
 *  - TRIANGLE: 3 vertices
 *  - RECTANGLE: 4 corners in order
 */
data class RecognizedShape(
    val kind: ShapeKind,
    val points: List<Point2D>,
    val arrowHeadUnits: Float? = null,
)

/**
 * Pure dwell tracker for hold-to-snap: the pointer must stay within [radiusPx] of the anchor
 * for [holdMs] without lifting. Leaving the radius re-anchors at the new position.
 */
class HoldDwellTracker(
    private val radiusPx: Float,
    @Volatile var holdMs: Long = 400L,
) {
    private var anchorX = 0f
    private var anchorY = 0f
    private var anchorTimeMs = 0L
    private var active = false
    var fired: Boolean = false
        private set

    fun start(x: Float, y: Float, timeMs: Long) {
        if (!x.isFinite() || !y.isFinite()) return
        anchorX = x
        anchorY = y
        anchorTimeMs = timeMs
        active = true
        fired = false
    }

    fun move(x: Float, y: Float, timeMs: Long) {
        if (!active || fired || !x.isFinite() || !y.isFinite()) return
        if (hypot((x - anchorX).toDouble(), (y - anchorY).toDouble()) > radiusPx) {
            anchorX = x
            anchorY = y
            anchorTimeMs = timeMs
        }
    }

    /** True exactly once, when the dwell condition is first satisfied at [timeMs]. */
    fun poll(timeMs: Long): Boolean {
        if (!active || fired) return false
        val targetMs = holdMs.coerceIn(150L, 2_000L)
        if (timeMs - anchorTimeMs >= targetMs) {
            fired = true
            return true
        }
        return false
    }

    fun reset() {
        active = false
        fired = false
    }
}

/**
 * Geometric (non-ML) shape classifier for hold-to-snap (PROJECT_SPEC Phase 2, ADR-11).
 * Input is the finished-so-far pen path in world units (1.0 = 0.1 mm).
 */
class ShapeRecognizer(
    private val minPathUnits: Float = 80f,
    private val minDiagonalUnits: Float = 120f,       // 12.0 mm minimum bounding-box diagonal
    private val lineDeviationRatio: Float = 0.06f,
    private val ellipseCloseRatio: Float = 0.22f,
    private val polygonCloseRatio: Float = 0.22f,
    private val rdpRatio: Float = 0.04f,
    private val rightAngleToleranceDeg: Float = 20f,  // Strict 70°..110° corners for rectangles
    private val axisSnapToleranceDeg: Float = 5f,
) {
    private data class ClosedLoopAnalysis(
        val loop: List<Point2D>,
        val perimeter: Float,
        val diag: Float,
        val centroid: Point2D,
        val meanRadius: Float,
        val radialCV: Float,
        val ellipseCenter: Point2D,
        val ux: Float,
        val uy: Float,
        val a0: Float,
        val b0: Float,
        val ellipseFitError: Float,
        val ellipseMaxDev: Float,
        val sharpCornerIndices: List<Int>,
        val rectCenter: Point2D,
        val rectUx: Float,
        val rectUy: Float,
        val rectHalfW: Float,
        val rectHalfH: Float,
        val fillRatio: Float,
        val rectRms: Float,
        val ellipseRms: Float,
        val rightAngleCornerCount: Int,
    )

    fun recognize(raw: List<Point2D>): RecognizedShape? = runCatching {
        recognizeInternal(raw)?.takeIf { shape ->
            shape.points.isNotEmpty() &&
                shape.points.all { it.x.isFinite() && it.y.isFinite() } &&
                (shape.arrowHeadUnits == null || (shape.arrowHeadUnits.isFinite() && shape.arrowHeadUnits > 0f))
        }
    }.getOrNull()

    private fun recognizeInternal(raw: List<Point2D>): RecognizedShape? {
        val deduped = ArrayList<Point2D>(raw.size)
        for (p in raw) {
            if (!p.x.isFinite() || !p.y.isFinite()) continue
            if (deduped.isEmpty() || PolylineMath.dist(deduped.last(), p) > 0.5f) deduped.add(p)
        }
        if (deduped.size < 4) return null
        val pathLen = PolylineMath.pathLength(deduped)
        if (!pathLen.isFinite() || pathLen < minPathUnits) return null
        val rawDiag = PolylineMath.boundsDiagonal(deduped)
        if (!rawDiag.isFinite() || rawDiag < minDiagonalUnits) return null

        val resampleStep = (pathLen / 64f).coerceIn(2.5f, 6f)
        val pts = PolylineMath.resample(deduped, resampleStep)
        if (pts.size < 6) return null

        val diag = PolylineMath.boundsDiagonal(pts)
        if (diag < minDiagonalUnits) return null
        val chord = PolylineMath.dist(pts.first(), pts.last())
        val len = PolylineMath.pathLength(pts)

        // Tolerate overshoots at the end of a fast closed polygon/ellipse by trimming the tail
        // if the final ~22% passes close to the first ~22% of the stroke.
        val closedSlice = trimOvershootIfClosed(pts, diag, chord, len)
        if (closedSlice != null) {
            val sliceDiag = PolylineMath.boundsDiagonal(closedSlice)
            if (sliceDiag >= minDiagonalUnits) {
                return classifyClosedLoop(closedSlice, sliceDiag)
            }
        }

        val ellipseClosed = chord <= ellipseCloseRatio * len
        val polygonClosed = chord <= polygonCloseRatio * len

        if (!ellipseClosed && !polygonClosed) {
            detectArrow(pts, diag)?.let { return it }
            detectLine(pts, chord)?.let { return it }
            ShapeToolEngine.detectCornerPolyline(deduped, angleSnapEnabled = true)?.let { return it }
            return null
        }
        return classifyClosedLoop(pts, diag)
    }

    private fun classifyClosedLoop(rawClosedPts: List<Point2D>, diag: Float): RecognizedShape? {
        val analysis = analyzeClosedLoop(rawClosedPts, diag) ?: return null
        val sharpCount = analysis.sharpCornerIndices.size

        // 1. Triangle ONLY if 3 distinct sharp corners, low rectangular fillRatio, and clearly non-circular.
        if (sharpCount == 3 && analysis.fillRatio < 0.72f && analysis.radialCV > 0.12f) {
            val triVerts = analysis.sharpCornerIndices.map { analysis.loop[it] }
            val triErr = polygonFitError(analysis.loop, triVerts, analysis.meanRadius)
            val curveErr = min(analysis.radialCV, analysis.ellipseFitError)
            if (triErr < curveErr && triErr < 0.095f) {
                buildTriangle(triVerts)?.let { return it }
            }
        }

        // 2. Rectangle / Square:
        //    Classify as Rectangle / Square when RMS distance to the 4 bounding-box edges (`rectRms`)
        //    beats the inscribed ellipse (`rectRms < ellipseRms * 1.08f`) OR when polygon area fillRatio
        //    is >= 0.84 with >= 3 ~90° corners / straight sides.
        val rectScale = max(analysis.rectHalfW, analysis.rectHalfH).coerceAtLeast(1f)
        val isRectByRms = analysis.rectRms < analysis.ellipseRms * 1.08f &&
            analysis.fillRatio >= 0.78f &&
            analysis.rectRms <= 0.18f * rectScale
        val isRectByFillAndCorners = analysis.fillRatio >= 0.84f &&
            analysis.rightAngleCornerCount >= 3 &&
            analysis.rectRms <= 0.22f * rectScale
        if (isRectByRms || isRectByFillAndCorners) {
            buildOrientedRectangle(analysis)?.let { return it }
        }

        // 3. Circle / Ellipse when ellipseRms is strictly lower (smooth curved sides, fillRatio ~0.70–0.83).
        return detectEllipse(analysis)
    }

    private fun analyzeClosedLoop(pts: List<Point2D>, diag: Float): ClosedLoopAnalysis? {
        // Drop duplicate closing point so cyclic neighbor indexing has no zero-length wrap edge.
        val loop = if (pts.size > 6 && PolylineMath.dist(pts.first(), pts.last()) < 0.06f * diag) {
            pts.dropLast(1)
        } else {
            pts
        }
        val n = loop.size
        if (n < 6) return null

        var perimeter = 0f
        for (i in 0 until n) {
            perimeter += PolylineMath.dist(loop[i], loop[(i + 1) % n])
        }
        if (perimeter < minPathUnits * 0.5f) return null

        // Centroid & radial deviation (radialCV = stdDev / meanR)
        var mx = 0f
        var my = 0f
        for (p in loop) {
            mx += p.x
            my += p.y
        }
        mx /= n
        my /= n
        val centroid = Point2D(mx, my)

        val dists = FloatArray(n)
        var sumR = 0.0
        for (i in 0 until n) {
            val d = hypot((loop[i].x - mx).toDouble(), (loop[i].y - my).toDouble())
            dists[i] = d.toFloat()
            sumR += d
        }
        val meanR = (sumR / n).toFloat()
        if (meanR < 10f) return null

        var sumSqDiff = 0.0
        for (i in 0 until n) {
            val diff = dists[i] - meanR
            sumSqDiff += diff * diff
        }
        val radialCV = (sqrt(sumSqDiff / n) / meanR).toFloat()

        // PCA principal axes + elliptical fit error
        var cxx = 0f
        var cyy = 0f
        var cxy = 0f
        for (p in loop) {
            val dx = p.x - mx
            val dy = p.y - my
            cxx += dx * dx
            cyy += dy * dy
            cxy += dx * dy
        }
        val theta = 0.5f * atan2(2f * cxy, cxx - cyy)
        val ux = cos(theta)
        val uy = sin(theta)
        val vx = -uy
        val vy = ux

        var minU = Float.MAX_VALUE
        var maxU = -Float.MAX_VALUE
        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        for (p in loop) {
            val u = (p.x - mx) * ux + (p.y - my) * uy
            val v = (p.x - mx) * vx + (p.y - my) * vy
            if (u < minU) minU = u
            if (u > maxU) maxU = u
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val a0 = ((maxU - minU) * 0.5f).coerceAtLeast(1f)
        val b0 = ((maxV - minV) * 0.5f).coerceAtLeast(1f)
        val cu = (maxU + minU) * 0.5f
        val cv = (maxV + minV) * 0.5f
        val ellipseCenter = Point2D(mx + ux * cu + vx * cv, my + uy * cu + vy * cv)

        // RMS-calibrated semi-axes so an exact ellipse has error 0 while a square has ~0.095
        var sumU2 = 0.0
        var sumV2 = 0.0
        for (p in loop) {
            val u = (p.x - ellipseCenter.x) * ux + (p.y - ellipseCenter.y) * uy
            val v = (p.x - ellipseCenter.x) * vx + (p.y - ellipseCenter.y) * vy
            sumU2 += (u * u).toDouble()
            sumV2 += (v * v).toDouble()
        }
        val aFit = sqrt(2.0 * sumU2 / n).toFloat().coerceAtLeast(1f)
        val bFit = sqrt(2.0 * sumV2 / n).toFloat().coerceAtLeast(1f)

        var sumEllipseDev = 0f
        var maxEllipseDev = 0f
        for (p in loop) {
            val u = (p.x - ellipseCenter.x) * ux + (p.y - ellipseCenter.y) * uy
            val v = (p.x - ellipseCenter.x) * vx + (p.y - ellipseCenter.y) * vy
            val rNorm = sqrt((u / aFit) * (u / aFit) + (v / bFit) * (v / bFit))
            val dev = abs(rNorm - 1f)
            sumEllipseDev += dev
            if (dev > maxEllipseDev) maxEllipseDev = dev
        }
        val ellipseFitError = sumEllipseDev / n

        // RMS geometric distance (world units) to the inscribed ellipse (u/a0)^2 + (v/b0)^2 = 1
        var sumEllipseSq = 0.0
        for (p in loop) {
            val u = (p.x - ellipseCenter.x) * ux + (p.y - ellipseCenter.y) * uy
            val v = (p.x - ellipseCenter.x) * vx + (p.y - ellipseCenter.y) * vy
            val ua = u / a0
            val vb = v / b0
            val f = ua * ua + vb * vb - 1f
            val gx = 2f * u / (a0 * a0)
            val gy = 2f * v / (b0 * b0)
            val grad = hypot(gx.toDouble(), gy.toDouble()).toFloat()
            val d = if (grad > 1e-6f) abs(f) / grad else min(a0, b0)
            sumEllipseSq += (d * d).toDouble()
        }
        val ellipseRms = sqrt(sumEllipseSq / n).toFloat()

        val sharpCorners = detectSharpCorners(loop, perimeter, min(2f * a0, 2f * b0))
        val rawArea = polygonArea(loop)

        // Evaluate candidate rectangle orientations (axis-aligned 0°, PCA angle, and longest sharp-corner edge)
        // so isotropic squares never suffer from 45° PCA diagonal ambiguity.
        val candidateAngles = ArrayList<Float>(4)
        candidateAngles.add(0f)
        candidateAngles.add(theta)
        if (sharpCorners.size >= 2) {
            var bestEdgeLen = 0f
            var bestEdgeAngle = 0f
            for (ci in sharpCorners.indices) {
                val pA = loop[sharpCorners[ci]]
                val pB = loop[sharpCorners[(ci + 1) % sharpCorners.size]]
                val len = PolylineMath.dist(pA, pB)
                if (len > bestEdgeLen) {
                    bestEdgeLen = len
                    bestEdgeAngle = atan2((pB.y - pA.y).toDouble(), (pB.x - pA.x).toDouble()).toFloat()
                }
            }
            if (bestEdgeLen > 1f) {
                candidateAngles.add(bestEdgeAngle)
            }
        }

        var bestRectCenter = ellipseCenter
        var bestRectUx = ux
        var bestRectUy = uy
        var bestRectHalfW = a0
        var bestRectHalfH = b0
        var bestRectRms = Float.MAX_VALUE
        var bestFillRatio = 0f

        for (ang in candidateAngles) {
            val cUx = cos(ang)
            val cUy = sin(ang)
            val cVx = -cUy
            val cVy = cUx
            var cMinU = Float.MAX_VALUE
            var cMaxU = -Float.MAX_VALUE
            var cMinV = Float.MAX_VALUE
            var cMaxV = -Float.MAX_VALUE
            for (p in loop) {
                val pu = p.x * cUx + p.y * cUy
                val pv = p.x * cVx + p.y * cVy
                if (pu < cMinU) cMinU = pu
                if (pu > cMaxU) cMaxU = pu
                if (pv < cMinV) cMinV = pv
                if (pv > cMaxV) cMaxV = pv
            }
            val hw = ((cMaxU - cMinU) * 0.5f).coerceAtLeast(1f)
            val hh = ((cMaxV - cMinV) * 0.5f).coerceAtLeast(1f)
            val cCu = (cMinU + cMaxU) * 0.5f
            val cCv = (cMinV + cMaxV) * 0.5f
            val cCenter = Point2D(cUx * cCu + cVx * cCv, cUy * cCu + cVy * cCv)

            var sumRectSq = 0.0
            for (p in loop) {
                val pu = (p.x - cCenter.x) * cUx + (p.y - cCenter.y) * cUy
                val pv = (p.x - cCenter.x) * cVx + (p.y - cCenter.y) * cVy
                val du = abs(abs(pu) - hw)
                val dv = abs(abs(pv) - hh)
                val d = min(du, dv)
                sumRectSq += (d * d).toDouble()
            }
            val rms = sqrt(sumRectSq / n).toFloat()
            if (rms < bestRectRms) {
                bestRectRms = rms
                bestRectCenter = cCenter
                bestRectUx = cUx
                bestRectUy = cUy
                bestRectHalfW = hw
                bestRectHalfH = hh
                val boxArea = 4f * hw * hh
                bestFillRatio = if (boxArea > 1f) (rawArea / boxArea).coerceIn(0f, 1.2f) else 0f
            }
        }

        // Count ~90° corners among detected sharp corners
        var rightAngleCorners = 0
        if (sharpCorners.size >= 3) {
            val kCorner = (n * 0.08f).toInt().coerceIn(2, max(2, n / 8))
            for (idx in sharpCorners) {
                val prev = loop[(idx - kCorner + n) % n]
                val cur = loop[idx]
                val next = loop[(idx + kCorner) % n]
                val turn = PolylineMath.angleBetweenDeg(
                    cur.x - prev.x,
                    cur.y - prev.y,
                    next.x - cur.x,
                    next.y - cur.y,
                )
                if (turn in 55f..125f) {
                    rightAngleCorners++
                }
            }
        }

        return ClosedLoopAnalysis(
            loop = loop,
            perimeter = perimeter,
            diag = diag,
            centroid = centroid,
            meanRadius = meanR,
            radialCV = radialCV,
            ellipseCenter = ellipseCenter,
            ux = ux,
            uy = uy,
            a0 = a0,
            b0 = b0,
            ellipseFitError = ellipseFitError,
            ellipseMaxDev = maxEllipseDev,
            sharpCornerIndices = sharpCorners,
            rectCenter = bestRectCenter,
            rectUx = bestRectUx,
            rectUy = bestRectUy,
            rectHalfW = bestRectHalfW,
            rectHalfH = bestRectHalfH,
            fillRatio = bestFillRatio,
            rectRms = bestRectRms,
            ellipseRms = ellipseRms,
            rightAngleCornerCount = rightAngleCorners,
        )
    }

    /**
     * Counts distinct sharp corners on a closed loop using smoothed cyclic turning-angle peaks
     * (`turningAngle > 55°`) separated by straight segments.
     * Smooth circles and ovals produce 0–2 peaks and NEVER produce 3+ right-angle corners.
     */
    private fun detectSharpCorners(
        loop: List<Point2D>,
        perimeter: Float,
        minSideHint: Float = perimeter * 0.25f,
    ): List<Int> {
        val n = loop.size
        if (n < 8) return emptyList()

        // Cumulative arc length around the closed loop for accurate perimeter spacing
        val cumLen = FloatArray(n + 1)
        for (i in 0 until n) {
            cumLen[i + 1] = cumLen[i] + PolylineMath.dist(loop[i], loop[(i + 1) % n])
        }

        // Smoothed chord window (~8% of perimeter on each side):
        // On a smooth circle, turning angle across 8% each side is constant ~29° (<< 55°).
        // On a 4-sided square/rectangle (even with beveled corners), turning angle at corners is ~70°..95°.
        val k = (n * 0.08f).toInt().coerceIn(2, max(2, n / 8))
        val turns = FloatArray(n)
        for (i in 0 until n) {
            val prev = loop[(i - k + n) % n]
            val cur = loop[i]
            val next = loop[(i + k) % n]
            val ax = cur.x - prev.x
            val ay = cur.y - prev.y
            val bx = next.x - cur.x
            val by = next.y - cur.y
            turns[i] = PolylineMath.angleBetweenDeg(ax, ay, bx, by)
        }

        // Collect local maxima with turning angle > 55°
        val peakCandidates = ArrayList<Int>()
        for (i in 0 until n) {
            val t = turns[i]
            if (t <= 55f) continue
            var isPeak = true
            for (d in 1..k) {
                if (turns[(i - d + n) % n] > t || turns[(i + d) % n] > t) {
                    isPeak = false
                    break
                }
            }
            if (isPeak) peakCandidates.add(i)
        }

        if (peakCandidates.isEmpty()) return emptyList()

        // Greedily pick strongest peaks separated by enough arc length to support tall/wide rectangles
        val minArcSpacing = min(perimeter * 0.12f, (minSideHint * 0.65f).coerceAtLeast(perimeter * 0.05f))
        val sortedByStrength = peakCandidates.sortedByDescending { turns[it] }
        val chosen = ArrayList<Int>()
        for (idx in sortedByStrength) {
            val sIdx = cumLen[idx]
            val tooClose = chosen.any { other ->
                val diff = abs(sIdx - cumLen[other])
                val cyclicDist = min(diff, perimeter - diff)
                cyclicDist < minArcSpacing
            }
            if (!tooClose) {
                chosen.add(idx)
            }
        }
        chosen.sort()
        return chosen
    }

    private fun polygonFitError(
        loop: List<Point2D>,
        vertices: List<Point2D>,
        meanRadius: Float,
    ): Float {
        if (loop.isEmpty() || vertices.size < 3 || meanRadius < 1f) return Float.MAX_VALUE
        var sumDist = 0f
        val m = vertices.size
        for (p in loop) {
            var bestD = Float.MAX_VALUE
            for (edge in 0 until m) {
                val a = vertices[edge]
                val b = vertices[(edge + 1) % m]
                val d = PolylineMath.distancePointToSegment(p, a, b)
                if (d < bestD) bestD = d
            }
            sumDist += bestD
        }
        return (sumDist / loop.size) / meanRadius
    }

    private fun trimOvershootIfClosed(
        pts: List<Point2D>,
        diag: Float,
        chord: Float,
        len: Float,
    ): List<Point2D>? {
        if (chord <= polygonCloseRatio * len) return null
        if (pts.size < 12) return null
        val headLimit = (pts.size * 0.22f).toInt().coerceAtLeast(2)
        val tailStart = (pts.size * 0.65f).toInt().coerceAtMost(pts.lastIndex - 1)
        val threshold = 0.18f * diag
        var bestDist = threshold
        var bestI = -1
        var bestJ = -1
        for (i in 0..headLimit) {
            for (j in tailStart until pts.size) {
                if (j - i < (pts.size * 0.55f).toInt()) continue
                val d = PolylineMath.dist(pts[i], pts[j])
                if (d < bestDist) {
                    bestDist = d
                    bestI = i
                    bestJ = j
                }
            }
        }
        if (bestI >= 0 && bestJ > bestI + 5) {
            return pts.subList(bestI, bestJ + 1)
        }
        return null
    }

    // ---- Line / Arrow ----

    private fun detectLine(pts: List<Point2D>, chord: Float): RecognizedShape? {
        if (chord < minPathUnits) return null
        val a = pts.first()
        val b = pts.last()
        var maxDev = 0f
        for (p in pts) maxDev = max(maxDev, PolylineMath.distancePointToLine(p, a, b))
        if (maxDev > lineDeviationRatio * chord) return null
        return RecognizedShape(ShapeKind.LINE, listOf(a, snapEndpoint(a, b)))
    }

    private fun detectArrow(pts: List<Point2D>, diag: Float): RecognizedShape? {
        val simplified = PolylineMath.rdpIndices(pts, 0.03f * diag)
        val start = pts.first()

        // Candidate tip indices: RDP vertices plus the point farthest from start (handles looped/rounded tips)
        var kMax = -1
        var maxDist = 0f
        val minK = (pts.size * 0.30f).toInt().coerceAtLeast(2)
        val maxK = (pts.size * 0.94f).toInt().coerceAtMost(pts.lastIndex - 1)
        if (minK <= maxK) {
            for (i in minK..maxK) {
                val d = PolylineMath.dist(start, pts[i])
                if (d > maxDist) {
                    maxDist = d
                    kMax = i
                }
            }
        }

        val candidates = LinkedHashSet<Int>()
        for (k in simplified.drop(1).dropLast(1)) candidates.add(k)
        if (kMax in 2 until pts.lastIndex) candidates.add(kMax)
        if (candidates.isEmpty()) return null

        for (k in candidates) {
            val tip = pts[k]
            val shaft = PolylineMath.dist(start, tip)
            if (shaft < 90f) continue

            var maxDev = 0f
            for (i in 0..k) maxDev = max(maxDev, PolylineMath.distancePointToLine(pts[i], start, tip))
            if (maxDev > 0.13f * shaft) continue
            val shaftPathLen = PolylineMath.pathLength(pts.subList(0, k + 1))
            if (shaftPathLen > 1.25f * shaft) continue

            val dirX = (tip.x - start.x) / shaft
            val dirY = (tip.y - start.y) / shaft
            val backX = -dirX
            val backY = -dirY
            var leftLeg: Point2D? = null
            var rightLeg: Point2D? = null
            var leftD = 0f
            var rightD = 0f
            var ok = true
            for (i in k + 1 until pts.size) {
                val r = pts[i]
                val d = PolylineMath.dist(tip, r)
                if (d > 0.55f * shaft) {
                    ok = false
                    break
                }
                val forwardProj = (r.x - tip.x) * dirX + (r.y - tip.y) * dirY
                if (forwardProj > 0.16f * shaft) {
                    ok = false
                    break
                }
                if (forwardProj >= 0f) continue
                val side = dirX * (r.y - tip.y) - dirY * (r.x - tip.x)
                if (side > 0f && d > leftD) {
                    leftD = d
                    leftLeg = r
                } else if (side < 0f && d > rightD) {
                    rightD = d
                    rightLeg = r
                }
            }
            if (!ok) continue

            val l = leftLeg
            val r = rightLeg
            // Case A: two-sided arrowhead (V-chevron, looped triangle, or asymmetric head)
            if (l != null && r != null && leftD >= 0.06f * shaft && rightD >= 0.06f * shaft) {
                val angL = PolylineMath.angleBetweenDeg(backX, backY, l.x - tip.x, l.y - tip.y)
                val angR = PolylineMath.angleBetweenDeg(backX, backY, r.x - tip.x, r.y - tip.y)
                if (angL.isFinite() && angR.isFinite() && angL in 10f..78f && angR in 10f..78f) {
                    val maxHead = (0.40f * shaft).coerceAtLeast(18f)
                    val minHead = min(50f, maxHead)
                    val head = ((leftD + rightD) * 0.5f).coerceIn(minHead, maxHead)
                    return RecognizedShape(ShapeKind.ARROW, listOf(start, snapEndpoint(start, tip)), head)
                }
            }

            // Case B: single-sided harpoon / hook at tip (acute backward hook 12..62 deg, rejecting 90 deg L-corners)
            val singleBarb = when {
                l != null && leftD >= 0.10f * shaft && rightD < 0.06f * shaft -> l to leftD
                r != null && rightD >= 0.10f * shaft && leftD < 0.06f * shaft -> r to rightD
                else -> null
            }
            if (singleBarb != null) {
                val (barb, barbD) = singleBarb
                val ang = PolylineMath.angleBetweenDeg(backX, backY, barb.x - tip.x, barb.y - tip.y)
                val tailLen = PolylineMath.pathLength(pts.subList(k, pts.size))
                if (ang.isFinite() && ang in 12f..62f && barbD <= 0.45f * shaft && tailLen <= 0.75f * shaft) {
                    val maxHead = (0.35f * shaft).coerceAtLeast(18f)
                    val minHead = min(50f, maxHead)
                    val head = barbD.coerceIn(minHead, maxHead)
                    return RecognizedShape(ShapeKind.ARROW, listOf(start, snapEndpoint(start, tip)), head)
                }
            }
        }
        return null
    }

    // ---- Closed shapes ----

    private fun buildTriangle(v: List<Point2D>): RecognizedShape? {
        val angles = List(3) { i ->
            val prev = v[(i + 2) % 3]
            val cur = v[i]
            val next = v[(i + 1) % 3]
            PolylineMath.angleBetweenDeg(prev.x - cur.x, prev.y - cur.y, next.x - cur.x, next.y - cur.y)
        }
        if (angles.any { it < 15f }) return null
        var bestIdx = -1
        var bestDev = Float.MAX_VALUE
        for (i in 0..2) {
            val dev = abs(angles[i] - 90f)
            if (dev < bestDev) {
                bestDev = dev
                bestIdx = i
            }
        }
        if (bestDev > 10f) return RecognizedShape(ShapeKind.TRIANGLE, v)

        // Right triangle: make corner C exactly 90° (keep leg CA, rebuild CB perpendicular).
        val c = v[bestIdx]
        val a = v[(bestIdx + 1) % 3]
        val b = v[(bestIdx + 2) % 3]
        val lenA = PolylineMath.dist(c, a)
        val lenB = PolylineMath.dist(c, b)
        if (lenA < 1e-3f || lenB < 1e-3f || !lenA.isFinite() || !lenB.isFinite()) return null
        var ux = (a.x - c.x) / lenA
        var uy = (a.y - c.y) / lenA
        // Optional rigid rotation so the leg becomes axis-aligned.
        val legAngle = Math.toDegrees(atan2(uy.toDouble(), ux.toDouble())).toFloat()
        val nearest = round(legAngle / 90f) * 90f
        if (abs(legAngle - nearest) <= axisSnapToleranceDeg) {
            val r = Math.toRadians(nearest.toDouble())
            ux = cos(r).toFloat()
            uy = sin(r).toFloat()
        }
        var px = -uy
        var py = ux
        val side = (b.x - c.x) * px + (b.y - c.y) * py
        if (side < 0f) {
            px = -px
            py = -py
        }
        val na = Point2D(c.x + ux * lenA, c.y + uy * lenA)
        val nb = Point2D(c.x + px * lenB, c.y + py * lenB)
        val result = ArrayList<Point2D>(3)
        result.add(c)
        result.add(na)
        result.add(nb)
        return RecognizedShape(ShapeKind.TRIANGLE, result)
    }

    private fun buildOrientedRectangle(analysis: ClosedLoopAnalysis): RecognizedShape? {
        var ux = analysis.rectUx
        var uy = analysis.rectUy
        var w = analysis.rectHalfW
        var h = analysis.rectHalfH
        if (w < 10f || h < 10f) return null

        var thetaDeg = Math.toDegrees(atan2(uy.toDouble(), ux.toDouble())).toFloat()
        val nearest = round(thetaDeg / 90f) * 90f
        if (abs(thetaDeg - nearest) <= axisSnapToleranceDeg) {
            thetaDeg = nearest
            val r = Math.toRadians(thetaDeg.toDouble())
            ux = cos(r).toFloat()
            uy = sin(r).toFloat()
        }
        if (abs(w - h) <= 0.15f * max(w, h)) {
            val s = (w + h) * 0.5f
            w = s
            h = s
        }
        return RecognizedShape(
            ShapeKind.RECTANGLE,
            ShapeGeometry.rectangleCorners(analysis.rectCenter, ux, uy, w, h),
        )
    }

    private fun buildRectangle(
        v: List<Point2D>,
        analysis: ClosedLoopAnalysis,
    ): RecognizedShape? {
        if (v.size != 4) return null
        // Strict 70°..110° check at all 4 distinct sharp corners
        for (i in 0..3) {
            val prev = v[(i + 3) % 4]
            val cur = v[i]
            val next = v[(i + 1) % 4]
            val ang = PolylineMath.angleBetweenDeg(prev.x - cur.x, prev.y - cur.y, next.x - cur.x, next.y - cur.y)
            if (abs(ang - 90f) > rightAngleToleranceDeg) return null
        }

        val rawPts = analysis.loop
        var ux = (v[1].x - v[0].x) + (v[2].x - v[3].x)
        var uy = (v[1].y - v[0].y) + (v[2].y - v[3].y)
        val ul = hypot(ux.toDouble(), uy.toDouble()).toFloat()
        if (ul < 1e-3f) return null
        ux /= ul
        uy /= ul
        var theta = Math.toDegrees(atan2(uy.toDouble(), ux.toDouble())).toFloat()
        val nearest = round(theta / 90f) * 90f
        if (abs(theta - nearest) <= axisSnapToleranceDeg) theta = nearest
        val r = Math.toRadians(theta.toDouble())
        ux = cos(r).toFloat()
        uy = sin(r).toFloat()
        val vx = -uy
        val vy = ux

        // Compute oriented extent from the full loop + 4 corners so beveled corners fit outer sides accurately
        var minU = Float.MAX_VALUE
        var maxU = -Float.MAX_VALUE
        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        for (p in rawPts) {
            val u = p.x * ux + p.y * uy
            val vv = p.x * vx + p.y * vy
            if (u < minU) minU = u
            if (u > maxU) maxU = u
            if (vv < minV) minV = vv
            if (vv > maxV) maxV = vv
        }
        val cu = (minU + maxU) * 0.5f
        val cv = (minV + maxV) * 0.5f
        val cx = ux * cu + vx * cv
        val cy = uy * cu + vy * cv

        var sumCornerW = 0f
        var sumCornerH = 0f
        for (p in v) {
            sumCornerW += abs((p.x - cx) * ux + (p.y - cy) * uy)
            sumCornerH += abs((p.x - cx) * vx + (p.y - cy) * vy)
        }
        val halfSpanU = (maxU - minU) * 0.5f
        val halfSpanV = (maxV - minV) * 0.5f
        var w = max(sumCornerW / 4f, halfSpanU * 0.96f)
        var h = max(sumCornerH / 4f, halfSpanV * 0.96f)
        if (w < 10f || h < 10f) return null

        val fittedCorners = ShapeGeometry.rectangleCorners(Point2D(cx, cy), ux, uy, w, h)
        // Polyline-to-4-sides residual error MUST be strictly lower than circle/ellipse fit error
        val rectResidual = polygonFitError(rawPts, fittedCorners, analysis.meanRadius)
        val quadResidual = polygonFitError(rawPts, v, analysis.meanRadius)
        val bestRectError = min(rectResidual, quadResidual)
        val curveError = min(analysis.radialCV, analysis.ellipseFitError)
        if (bestRectError >= curveError) return null
        if (rectResidual > 0.14f) return null

        // Area check against true fitted bounding rectangle (a circle inscribed in its bbox has area ratio pi/4 = 0.785)
        val rawArea = polygonArea(rawPts)
        val rectArea = 4f * w * h
        if (rectArea > 1f && rawArea / rectArea < 0.81f) return null

        if (abs(w - h) <= 0.15f * max(w, h)) {
            val s = (w + h) * 0.5f
            w = s
            h = s
        }
        return RecognizedShape(ShapeKind.RECTANGLE, ShapeGeometry.rectangleCorners(Point2D(cx, cy), ux, uy, w, h))
    }

    private fun polygonArea(pts: List<Point2D>): Float {
        if (pts.size < 3) return 0f
        var sum = 0.0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.x.toDouble() * b.y.toDouble()) - (b.x.toDouble() * a.y.toDouble())
        }
        return abs(sum * 0.5).toFloat()
    }

    private fun detectEllipse(analysis: ClosedLoopAnalysis): RecognizedShape? {
        val a0 = analysis.a0
        val b0 = analysis.b0
        if (a0 < 20f || b0 < 20f) return null

        // Accept smooth circular loops (radialCV <= 0.14) and smooth ellipses cleanly without rejecting
        // slightly wobbly hand-drawn circles.
        val isSmoothCircle = analysis.radialCV <= 0.14f
        val isSmoothEllipse = analysis.ellipseFitError <= 0.16f && analysis.ellipseMaxDev <= 0.38f
        if (!isSmoothCircle && !isSmoothEllipse) return null

        val center = analysis.ellipseCenter
        val major = max(a0, b0)
        val minor = min(a0, b0)
        val aspectThreshold = if (isSmoothCircle) 0.82f else 0.85f
        return if (minor / major >= aspectThreshold) {
            val r = (a0 + b0) * 0.5f
            RecognizedShape(
                ShapeKind.CIRCLE,
                listOf(center, Point2D(center.x + r, center.y), Point2D(center.x, center.y + r)),
            )
        } else {
            val ux = analysis.ux
            val uy = analysis.uy
            val vx = -uy
            val vy = ux
            val (ax, ay, bx, by) = if (a0 >= b0) {
                listOf(ux * a0, uy * a0, vx * b0, vy * b0)
            } else {
                // make the first axis the major one
                listOf(vx * b0, vy * b0, -ux * a0, -uy * a0)
            }
            RecognizedShape(
                ShapeKind.ELLIPSE,
                listOf(center, Point2D(center.x + ax, center.y + ay), Point2D(center.x + bx, center.y + by)),
            )
        }
    }

    companion object {
        const val SOFT_SNAP_WINDOW_DEG = 4f
        const val SNAP_STEP_DEG = 15f

        /** Math-convention angle (degrees, y up) in [0, 360) of the vector start→end in screen/world coords (y down). */
        fun displayAngleDeg(start: Point2D, end: Point2D): Float {
            if (!PolylineMath.isFinite(start) || !PolylineMath.isFinite(end)) return 0f
            val a = Math.toDegrees(atan2((start.y - end.y).toDouble(), (end.x - start.x).toDouble())).toFloat()
            if (!a.isFinite()) return 0f
            return if (a < 0f) a + 360f else a
        }

        /**
         * Soft-snaps [end] around [anchor] so the segment angle becomes the nearest multiple of 15°
         * (0/15/30/45/60/90 and mirrored quadrants) when within [windowDeg]; length is preserved.
         */
        fun snapEndpoint(anchor: Point2D, end: Point2D, windowDeg: Float = SOFT_SNAP_WINDOW_DEG): Point2D {
            if (!PolylineMath.isFinite(anchor) || !PolylineMath.isFinite(end)) return end
            val dx = end.x - anchor.x
            val dy = end.y - anchor.y
            val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (!len.isFinite() || len < 1e-3f) return end
            val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            if (!angle.isFinite()) return end
            val nearest = round(angle / SNAP_STEP_DEG) * SNAP_STEP_DEG
            if (abs(angle - nearest) > windowDeg) return end
            val r = Math.toRadians(nearest.toDouble())
            val nx = anchor.x + cos(r).toFloat() * len
            val ny = anchor.y + sin(r).toFloat() * len
            return if (nx.isFinite() && ny.isFinite()) Point2D(nx, ny) else end
        }

        /** Whether the segment is currently soft-snapped to a 15° step (within 0.05°). */
        fun isSnapped(anchor: Point2D, end: Point2D): Boolean {
            if (!PolylineMath.isFinite(anchor) || !PolylineMath.isFinite(end)) return false
            val angle = Math.toDegrees(atan2((end.y - anchor.y).toDouble(), (end.x - anchor.x).toDouble())).toFloat()
            if (!angle.isFinite()) return false
            return abs(angle - round(angle / SNAP_STEP_DEG) * SNAP_STEP_DEG) < 0.05f
        }

    }
}
