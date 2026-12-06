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
    private val holdMs: Long = 400L,
) {
    private var anchorX = 0f
    private var anchorY = 0f
    private var anchorTimeMs = 0L
    private var active = false
    var fired: Boolean = false
        private set

    fun start(x: Float, y: Float, timeMs: Long) {
        anchorX = x
        anchorY = y
        anchorTimeMs = timeMs
        active = true
        fired = false
    }

    fun move(x: Float, y: Float, timeMs: Long) {
        if (!active || fired) return
        if (hypot((x - anchorX).toDouble(), (y - anchorY).toDouble()) > radiusPx) {
            anchorX = x
            anchorY = y
            anchorTimeMs = timeMs
        }
    }

    /** True exactly once, when the dwell condition is first satisfied at [timeMs]. */
    fun poll(timeMs: Long): Boolean {
        if (!active || fired) return false
        if (timeMs - anchorTimeMs >= holdMs) {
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
    private val lineDeviationRatio: Float = 0.06f,
    private val ellipseCloseRatio: Float = 0.20f,
    private val polygonCloseRatio: Float = 0.20f,
    private val rdpRatio: Float = 0.04f,
    private val rightAngleToleranceDeg: Float = 30f,
    private val axisSnapToleranceDeg: Float = 5f,
) {
    fun recognize(raw: List<Point2D>): RecognizedShape? {
        val deduped = ArrayList<Point2D>(raw.size)
        for (p in raw) if (deduped.isEmpty() || PolylineMath.dist(deduped.last(), p) > 0.5f) deduped.add(p)
        if (deduped.size < 4) return null
        val pathLen = PolylineMath.pathLength(deduped)
        if (pathLen < minPathUnits) return null
        val pts = PolylineMath.resample(deduped, 6f)
        if (pts.size < 6) return null

        val diag = PolylineMath.boundsDiagonal(pts)
        if (diag < 1f) return null
        val chord = PolylineMath.dist(pts.first(), pts.last())
        val len = PolylineMath.pathLength(pts)

        // Tolerate overshoots at the end of a fast closed polygon/ellipse by trimming the tail
        // if the final ~22% passes close to the first ~22% of the stroke.
        val closedSlice = trimOvershootIfClosed(pts, diag, chord, len)
        if (closedSlice != null) {
            val sliceDiag = PolylineMath.boundsDiagonal(closedSlice)
            if (sliceDiag >= 1f) {
                detectPolygon(closedSlice, sliceDiag)?.let { return it }
                return detectEllipse(closedSlice)
            }
        }

        val ellipseClosed = chord <= ellipseCloseRatio * len
        val polygonClosed = chord <= polygonCloseRatio * len

        if (!ellipseClosed) {
            detectArrow(pts, diag)?.let { return it }
            detectLine(pts, chord)?.let { return it }
            ShapeToolEngine.detectCornerPolyline(deduped, angleSnapEnabled = true)?.let { return it }
            return null
        }
        if (polygonClosed) {
            detectPolygon(pts, diag)?.let { return it }
        }
        return detectEllipse(pts)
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
        for (i in minK..maxK) {
            val d = PolylineMath.dist(start, pts[i])
            if (d > maxDist) {
                maxDist = d
                kMax = i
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
                if (angL in 10f..78f && angR in 10f..78f) {
                    val head = ((leftD + rightD) * 0.5f).coerceIn(50f, 0.40f * shaft)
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
                if (ang in 12f..62f && barbD <= 0.45f * shaft && tailLen <= 0.75f * shaft) {
                    val head = barbD.coerceIn(50f, 0.35f * shaft)
                    return RecognizedShape(ShapeKind.ARROW, listOf(start, snapEndpoint(start, tip)), head)
                }
            }
        }
        return null
    }

    // ---- Closed shapes ----

    private fun detectPolygon(pts: List<Point2D>, diag: Float): RecognizedShape? {
        val idx = PolylineMath.rdpIndices(pts, rdpRatio * diag)
        val verts = idx.map { pts[it] }.toMutableList()
        // Drop the closing duplicate of the first vertex.
        if (verts.size > 3 && PolylineMath.dist(verts.first(), verts.last()) < 0.16f * diag) {
            verts.removeAt(verts.lastIndex)
        }
        // Merge vertices that are too close, and drop (nearly) collinear vertices cyclically.
        var changed = true
        while (changed && verts.size > 3) {
            changed = false
            for (i in verts.indices) {
                val prev = verts[(i + verts.size - 1) % verts.size]
                val cur = verts[i]
                val next = verts[(i + 1) % verts.size]
                val interior = PolylineMath.angleBetweenDeg(prev.x - cur.x, prev.y - cur.y, next.x - cur.x, next.y - cur.y)
                if (interior >= 150f || PolylineMath.dist(prev, cur) < 0.08f * diag) {
                    verts.removeAt(i)
                    changed = true
                    break
                }
            }
        }
        return when (verts.size) {
            3 -> buildTriangle(verts)
            4 -> buildRectangle(verts, pts, diag)
            in 5..10 -> {
                // Rounded-corner / fast rectangle simplification: iteratively collapse the flattest or
                // shortest-edge intermediate vertex down to 4 dominant corners, then verify rectangularity.
                val reduced = verts.toMutableList()
                while (reduced.size > 4) {
                    var bestRemove = -1
                    var bestScore = Float.NEGATIVE_INFINITY
                    for (i in reduced.indices) {
                        val prev = reduced[(i + reduced.size - 1) % reduced.size]
                        val cur = reduced[i]
                        val next = reduced[(i + 1) % reduced.size]
                        val interior = PolylineMath.angleBetweenDeg(
                            prev.x - cur.x,
                            prev.y - cur.y,
                            next.x - cur.x,
                            next.y - cur.y,
                        )
                        val minEdge = min(PolylineMath.dist(prev, cur), PolylineMath.dist(cur, next))
                        // Favor dropping vertices with large interior angles (~135..170°) or short bevel edges
                        val score = interior - (minEdge / diag) * 90f
                        if (score > bestScore) {
                            bestScore = score
                            bestRemove = i
                        }
                    }
                    if (bestRemove < 0) break
                    reduced.removeAt(bestRemove)
                }
                if (reduced.size == 4) buildRectangle(reduced, pts, diag) else null
            }
            else -> null
        }
    }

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

    private fun buildRectangle(v: List<Point2D>, rawPts: List<Point2D>, diag: Float): RecognizedShape? {
        for (i in 0..3) {
            val prev = v[(i + 3) % 4]
            val cur = v[i]
            val next = v[(i + 1) % 4]
            val ang = PolylineMath.angleBetweenDeg(prev.x - cur.x, prev.y - cur.y, next.x - cur.x, next.y - cur.y)
            if (abs(ang - 90f) > rightAngleToleranceDeg) return null
        }
        val cx = v.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = v.sumOf { it.y.toDouble() }.toFloat() / 4f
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
        var sumW = 0f
        var sumH = 0f
        for (p in v) {
            sumW += abs((p.x - cx) * ux + (p.y - cy) * uy)
            sumH += abs((p.x - cx) * vx + (p.y - cy) * vy)
        }
        var w = sumW / 4f
        var h = sumH / 4f
        if (w < 10f || h < 10f) return null

        // Verify raw stroke fits a rectangle rather than a rounded ellipse/circle:
        // Ellipse/circle has area ratio pi/4 (~0.785); fast hand rectangles have >= 0.82.
        val corners = ShapeGeometry.rectangleCorners(Point2D(cx, cy), ux, uy, w, h)
        val rawArea = polygonArea(rawPts)
        val rectArea = 4f * w * h
        if (rectArea > 1f && rawArea / rectArea < 0.82f) return null
        var sumPerimeterDist = 0f
        for (p in rawPts) {
            var bestD = Float.MAX_VALUE
            for (edge in 0..3) {
                val a = corners[edge]
                val b = corners[(edge + 1) % 4]
                bestD = min(bestD, PolylineMath.distancePointToSegment(p, a, b))
            }
            sumPerimeterDist += bestD
        }
        if (sumPerimeterDist / rawPts.size > 0.085f * diag) return null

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

    private fun detectEllipse(pts: List<Point2D>): RecognizedShape? {
        val n = pts.size
        var mx = 0f
        var my = 0f
        for (p in pts) {
            mx += p.x
            my += p.y
        }
        mx /= n
        my /= n
        var cxx = 0f
        var cyy = 0f
        var cxy = 0f
        for (p in pts) {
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
        for (p in pts) {
            val u = (p.x - mx) * ux + (p.y - my) * uy
            val v = (p.x - mx) * vx + (p.y - my) * vy
            minU = min(minU, u); maxU = max(maxU, u)
            minV = min(minV, v); maxV = max(maxV, v)
        }
        val a0 = (maxU - minU) * 0.5f
        val b0 = (maxV - minV) * 0.5f
        if (a0 < 25f || b0 < 25f) return null
        val cu = (maxU + minU) * 0.5f
        val cv = (maxV + minV) * 0.5f
        val center = Point2D(mx + ux * cu + vx * cv, my + uy * cu + vy * cv)

        var sumDev = 0f
        var maxDev = 0f
        for (p in pts) {
            val u = (p.x - center.x) * ux + (p.y - center.y) * uy
            val v = (p.x - center.x) * vx + (p.y - center.y) * vy
            val r = sqrt((u / a0) * (u / a0) + (v / b0) * (v / b0))
            val d = abs(r - 1f)
            sumDev += d
            maxDev = max(maxDev, d)
        }
        if (sumDev / n > 0.08f || maxDev > 0.22f) return null

        val major = max(a0, b0)
        val minor = min(a0, b0)
        return if (minor / major >= 0.85f) {
            val r = (a0 + b0) * 0.5f
            RecognizedShape(
                ShapeKind.CIRCLE,
                listOf(center, Point2D(center.x + r, center.y), Point2D(center.x, center.y + r)),
            )
        } else {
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
            val a = Math.toDegrees(atan2((start.y - end.y).toDouble(), (end.x - start.x).toDouble())).toFloat()
            return if (a < 0f) a + 360f else a
        }

        /**
         * Soft-snaps [end] around [anchor] so the segment angle becomes the nearest multiple of 15°
         * (0/15/30/45/60/90 and mirrored quadrants) when within [windowDeg]; length is preserved.
         */
        fun snapEndpoint(anchor: Point2D, end: Point2D, windowDeg: Float = SOFT_SNAP_WINDOW_DEG): Point2D {
            val dx = end.x - anchor.x
            val dy = end.y - anchor.y
            val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (len < 1e-3f) return end
            val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            val nearest = round(angle / SNAP_STEP_DEG) * SNAP_STEP_DEG
            if (abs(angle - nearest) > windowDeg) return end
            val r = Math.toRadians(nearest.toDouble())
            return Point2D(anchor.x + cos(r).toFloat() * len, anchor.y + sin(r).toFloat() * len)
        }

        /** Whether the segment is currently soft-snapped to a 15° step (within 0.05°). */
        fun isSnapped(anchor: Point2D, end: Point2D): Boolean {
            val angle = Math.toDegrees(atan2((end.y - anchor.y).toDouble(), (end.x - anchor.x).toDouble())).toFloat()
            return abs(angle - round(angle / SNAP_STEP_DEG) * SNAP_STEP_DEG) < 0.05f
        }

    }
}
