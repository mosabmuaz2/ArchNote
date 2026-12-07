package com.archnote.core.sketch

import com.archnote.core.model.ShapeKind
import com.archnote.core.model.ShapeToolKind
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

enum class SnapAnchorKind {
    VERTEX,
    EDGE,
}

/**
 * Magnetic snap hit on an existing shape's vertex or edge.
 */
data class SnapAnchorMatch(
    val snappedPoint: Point2D,
    val kind: SnapAnchorKind,
    val distanceUnits: Float,
)

/**
 * Result of building or snapping a precision shape in [ShapeToolEngine].
 */
data class ShapeBuildResult(
    val shape: RecognizedShape,
    val snapIndicators: List<Point2D> = emptyList(),
)

/**
 * Pure, JVM-testable Precision Shapes, Right-Angle Corners & Magnetic Vertex Snap Engine (Phase 5C).
 *
 * Capabilities:
 * - Corner & Multi-Segment Polyline Detection ("الأركان والزوايا"): automatically splits open
 *   L-corners (`┐`, `└`), U-brackets, and multi-edge polylines into crisp straight segments joined
 *   at sharp vertices, with magnetic `0° / 45° / 90°` angle snapping per leg.
 * - Magnetic Snap-to-Other-Shapes: snaps start/end vertices to nearby existing shape vertices
 *   (prioritized) or edges within [DEFAULT_VERTEX_SNAP_RADIUS_UNITS] (`4.5 mm` = `45` world units)
 *   so connected engineering diagrams and boxes join with zero gaps.
 * - Dedicated Shapes Tool guided builders (`Freeform`, `Line`, `Corner/Polyline`, `Rectangle`,
 *   `Triangle`, `Circle/Ellipse`, `Diamond`).
 */
object ShapeToolEngine {
    const val DEFAULT_VERTEX_SNAP_RADIUS_UNITS: Float = 45f
    const val DEFAULT_EDGE_SNAP_RADIUS_UNITS: Float = 36f
    const val CORNER_ANGLE_SNAP_STEP_DEG: Float = 45f
    const val CORNER_ANGLE_SNAP_WINDOW_DEG: Float = 14f
    const val FILL_ALPHA_FRACTION: Float = 0.18f

    /**
     * Computes a semi-transparent fill ARGB matching [strokeColorArgb] at ~18% alpha.
     */
    fun computeFillArgb(strokeColorArgb: Int, alphaFraction: Float = FILL_ALPHA_FRACTION): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
        return (a shl 24) or (strokeColorArgb and 0x00FFFFFF)
    }

    /**
     * Detects open L-corners (`┐`, `└`), U-brackets, and multi-segment polylines in a single stroke.
     *
     * Algorithm:
     * 1. Deduplicate & resample raw world points.
     * 2. Run Ramer-Douglas-Peucker simplification (`rdpIndices`) to extract dominant corner vertices.
     * 3. Merge tiny degenerate legs and prune near-collinear bends (interior angle > 152°).
     * 4. Optionally apply sequential `0° / 45° / 90°` magnetic angle snapping to each leg while
     *    preserving leg lengths so L-corners and U-brackets become exact crisp engineering geometry.
     */
    fun detectCornerPolyline(
        raw: List<Point2D>,
        angleSnapEnabled: Boolean = true,
        minPathUnits: Float = 80f,
    ): RecognizedShape? = runCatching {
        detectCornerPolylineInternal(raw, angleSnapEnabled, minPathUnits)
    }.getOrNull()

    private fun detectCornerPolylineInternal(
        raw: List<Point2D>,
        angleSnapEnabled: Boolean,
        minPathUnits: Float,
    ): RecognizedShape? {
        if (raw.size < 3) return null
        val deduped = ArrayList<Point2D>(raw.size)
        for (p in raw) {
            if (!p.x.isFinite() || !p.y.isFinite()) continue
            if (deduped.isEmpty() || PolylineMath.dist(deduped.last(), p) > 1.0f) {
                deduped.add(p)
            }
        }
        if (deduped.size < 3) return null
        val totalLen = PolylineMath.pathLength(deduped)
        if (!totalLen.isFinite() || totalLen < minPathUnits) return null

        val pts = PolylineMath.resample(deduped, 6f)
        if (pts.size < 4) return null
        val diag = PolylineMath.boundsDiagonal(pts)
        if (diag < 20f) return null

        // RDP tolerance tuned to cleanly capture sharp corners while ignoring hand jitter
        val eps = (0.045f * diag).coerceIn(10f, 45f)
        val rdpIdx = PolylineMath.rdpIndices(pts, eps)
        val verts = rdpIdx.map { pts[it] }.toMutableList()
        if (verts.size < 3) return null

        // Remove tiny stub legs and near-collinear intermediate vertices
        val minLegLen = max(25f, 0.08f * diag)
        var changed = true
        while (changed && verts.size >= 3) {
            changed = false
            for (i in 1 until verts.lastIndex) {
                val prev = verts[i - 1]
                val cur = verts[i]
                val next = verts[i + 1]
                val d1 = PolylineMath.dist(prev, cur)
                val d2 = PolylineMath.dist(cur, next)
                val interior = PolylineMath.angleBetweenDeg(
                    prev.x - cur.x,
                    prev.y - cur.y,
                    next.x - cur.x,
                    next.y - cur.y,
                )
                if (interior >= 152f || d1 < minLegLen || d2 < minLegLen) {
                    verts.removeAt(i)
                    changed = true
                    break
                }
            }
        }

        // Must have at least 2 legs (3 vertices: start, corner, end) and at most 8 vertices
        if (verts.size < 3 || verts.size > 8) return null

        // Verify raw stroke follows the extracted polyline closely (not a random scribble)
        var maxDev = 0f
        for (p in pts) {
            var best = Float.MAX_VALUE
            for (seg in 1 until verts.size) {
                best = min(best, PolylineMath.distancePointToSegment(p, verts[seg - 1], verts[seg]))
            }
            maxDev = max(maxDev, best)
        }
        if (maxDev > 0.14f * diag) return null

        val finalVerts = if (angleSnapEnabled) {
            snapPolylineLegsToCardinalAngles(verts)
        } else {
            verts
        }

        return RecognizedShape(
            kind = ShapeKind.POLYLINE,
            points = finalVerts,
        )
    }

    /**
     * Sequentially snaps each leg `(v[i-1] -> v[i])` to the nearest multiple of `45°`
     * (`0° / 45° / 90° / 135° / 180° ...`) when within [CORNER_ANGLE_SNAP_WINDOW_DEG].
     */
    fun snapPolylineLegsToCardinalAngles(
        vertices: List<Point2D>,
        stepDeg: Float = CORNER_ANGLE_SNAP_STEP_DEG,
        windowDeg: Float = CORNER_ANGLE_SNAP_WINDOW_DEG,
    ): List<Point2D> {
        if (vertices.size < 2) return vertices
        val out = ArrayList<Point2D>(vertices.size)
        out.add(vertices.first())
        for (i in 1 until vertices.size) {
            val rawPrev = vertices[i - 1]
            val rawCur = vertices[i]
            val dx = rawCur.x - rawPrev.x
            val dy = rawCur.y - rawPrev.y
            val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            val anchor = out.last()
            if (len < 1e-3f) {
                out.add(anchor)
                continue
            }
            val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            val nearest = round(angleDeg / stepDeg) * stepDeg
            val finalAngleDeg = if (abs(angleDeg - nearest) <= windowDeg) nearest else angleDeg
            val rad = Math.toRadians(finalAngleDeg.toDouble())
            out.add(
                Point2D(
                    x = anchor.x + cos(rad).toFloat() * len,
                    y = anchor.y + sin(rad).toFloat() * len,
                ),
            )
        }
        return out
    }

    /**
     * Searches all vertices and edges of [existingShapes] for the nearest magnetic snap target
     * to [point]. Vertices are strictly prioritized over edges when both are within radius.
     */
    fun findMagneticSnap(
        point: Point2D,
        existingShapes: List<ShapeState>,
        vertexSnapRadiusUnits: Float = DEFAULT_VERTEX_SNAP_RADIUS_UNITS,
        edgeSnapRadiusUnits: Float = DEFAULT_EDGE_SNAP_RADIUS_UNITS,
    ): SnapAnchorMatch? {
        if (existingShapes.isEmpty()) return null

        var bestVertex: SnapAnchorMatch? = null
        var bestEdge: SnapAnchorMatch? = null

        for (shape in existingShapes) {
            val vertices = extractSnapVertices(shape)
            for (v in vertices) {
                val d = PolylineMath.dist(point, v)
                if (d <= vertexSnapRadiusUnits && (bestVertex == null || d < bestVertex.distanceUnits)) {
                    bestVertex = SnapAnchorMatch(v, SnapAnchorKind.VERTEX, d)
                }
            }
            if (bestVertex != null) continue

            val poly = ShapeGeometry.polyline(shape.kind, shape.points)
            for (i in 1 until poly.size) {
                val a = poly[i - 1]
                val b = poly[i]
                val projected = closestPointOnSegment(point, a, b)
                val d = PolylineMath.dist(point, projected)
                if (d <= edgeSnapRadiusUnits && (bestEdge == null || d < bestEdge.distanceUnits)) {
                    bestEdge = SnapAnchorMatch(projected, SnapAnchorKind.EDGE, d)
                }
            }
        }

        return bestVertex ?: bestEdge
    }

    /**
     * Snaps the start and/or end vertices of a [RecognizedShape] onto nearby existing shape
     * vertices or edges, returning the adjusted shape and the list of snapped anchor points
     * for visual snap-ring feedback.
     */
    fun snapShapeToNeighbors(
        shape: RecognizedShape,
        existingShapes: List<ShapeState>,
        vertexSnapRadiusUnits: Float = DEFAULT_VERTEX_SNAP_RADIUS_UNITS,
        edgeSnapRadiusUnits: Float = DEFAULT_EDGE_SNAP_RADIUS_UNITS,
    ): ShapeBuildResult {
        if (existingShapes.isEmpty() || shape.points.isEmpty()) {
            return ShapeBuildResult(shape, emptyList())
        }
        val pts = shape.points.toMutableList()
        val indicators = ArrayList<Point2D>(2)

        when (shape.kind) {
            ShapeKind.LINE, ShapeKind.ARROW, ShapeKind.POLYLINE -> {
                findMagneticSnap(pts.first(), existingShapes, vertexSnapRadiusUnits, edgeSnapRadiusUnits)?.let { m ->
                    pts[0] = m.snappedPoint
                    indicators.add(m.snappedPoint)
                }
                if (pts.size >= 2) {
                    findMagneticSnap(pts.last(), existingShapes, vertexSnapRadiusUnits, edgeSnapRadiusUnits)?.let { m ->
                        pts[pts.lastIndex] = m.snappedPoint
                        indicators.add(m.snappedPoint)
                    }
                }
            }
            ShapeKind.RECTANGLE, ShapeKind.TRIANGLE, ShapeKind.DIAMOND -> {
                // Snap entire shape translation if one of its corners is within snap radius of a neighbor vertex
                var bestDelta: Point2D? = null
                var bestDist = Float.MAX_VALUE
                var bestAnchor: Point2D? = null
                for (v in pts) {
                    val m = findMagneticSnap(v, existingShapes, vertexSnapRadiusUnits, edgeSnapRadiusUnits)
                    if (m != null && m.distanceUnits < bestDist) {
                        bestDist = m.distanceUnits
                        bestDelta = Point2D(m.snappedPoint.x - v.x, m.snappedPoint.y - v.y)
                        bestAnchor = m.snappedPoint
                    }
                }
                if (bestDelta != null && bestAnchor != null) {
                    for (i in pts.indices) {
                        pts[i] = Point2D(pts[i].x + bestDelta.x, pts[i].y + bestDelta.y)
                    }
                    indicators.add(bestAnchor)
                }
            }
            ShapeKind.CIRCLE, ShapeKind.ELLIPSE -> Unit
        }

        return ShapeBuildResult(
            shape = shape.copy(points = pts),
            snapIndicators = indicators,
        )
    }

    /**
     * Builds a precision shape for the dedicated Shapes Tool (`ActiveTool.SHAPES`) given the
     * selected [ShapeToolKind], drag endpoints `(start, end)`, raw path points, and neighbor shapes.
     */
    fun buildGuidedShape(
        toolKind: ShapeToolKind,
        start: Point2D,
        end: Point2D,
        rawPoints: List<Point2D>,
        existingShapes: List<ShapeState>,
        snapToShapes: Boolean = true,
        angleSnap: Boolean = true,
    ): ShapeBuildResult? = runCatching {
        if (!start.x.isFinite() || !start.y.isFinite() || !end.x.isFinite() || !end.y.isFinite()) {
            return@runCatching null
        }
        buildGuidedShapeInternal(
            toolKind = toolKind,
            start = start,
            end = end,
            rawPoints = rawPoints,
            existingShapes = existingShapes,
            snapToShapes = snapToShapes,
            angleSnap = angleSnap,
        )
    }.getOrNull()

    private fun buildGuidedShapeInternal(
        toolKind: ShapeToolKind,
        start: Point2D,
        end: Point2D,
        rawPoints: List<Point2D>,
        existingShapes: List<ShapeState>,
        snapToShapes: Boolean,
        angleSnap: Boolean,
    ): ShapeBuildResult? {
        val snappedStartMatch = if (snapToShapes) findMagneticSnap(start, existingShapes) else null
        val effStart = snappedStartMatch?.snappedPoint ?: start

        val rawShape: RecognizedShape = when (toolKind) {
            ShapeToolKind.FREEFORM -> {
                val recognizer = ShapeRecognizer()
                val recognized = recognizer.recognize(rawPoints)
                    ?: detectCornerPolyline(rawPoints, angleSnapEnabled = angleSnap)
                    ?: return null
                return if (snapToShapes) {
                    snapShapeToNeighbors(recognized, existingShapes)
                } else {
                    ShapeBuildResult(recognized)
                }
            }
            ShapeToolKind.CORNER_POLYLINE -> {
                val detected = detectCornerPolyline(rawPoints, angleSnapEnabled = angleSnap)
                    ?: run {
                        if (PolylineMath.dist(effStart, end) < 25f) return null
                        val snappedEnd = if (angleSnap) ShapeRecognizer.snapEndpoint(effStart, end, 8f) else end
                        RecognizedShape(ShapeKind.LINE, listOf(effStart, snappedEnd))
                    }
                return if (snapToShapes) {
                    snapShapeToNeighbors(detected, existingShapes)
                } else {
                    ShapeBuildResult(detected)
                }
            }
            ShapeToolKind.LINE -> {
                val snappedEndMatch = if (snapToShapes) findMagneticSnap(end, existingShapes) else null
                val effEnd = snappedEndMatch?.snappedPoint
                    ?: if (angleSnap) ShapeRecognizer.snapEndpoint(effStart, end, 8f) else end
                if (PolylineMath.dist(effStart, effEnd) < 15f) return null
                val indicators = buildList {
                    snappedStartMatch?.let { add(it.snappedPoint) }
                    snappedEndMatch?.let { add(it.snappedPoint) }
                }
                return ShapeBuildResult(
                    shape = RecognizedShape(ShapeKind.LINE, listOf(effStart, effEnd)),
                    snapIndicators = indicators,
                )
            }
            ShapeToolKind.RECTANGLE -> {
                val snappedEndMatch = if (snapToShapes) findMagneticSnap(end, existingShapes) else null
                val effEnd = snappedEndMatch?.snappedPoint ?: end
                val left = min(effStart.x, effEnd.x)
                val top = min(effStart.y, effEnd.y)
                val right = max(effStart.x, effEnd.x)
                val bottom = max(effStart.y, effEnd.y)
                if (right - left < 15f && bottom - top < 15f) return null
                RecognizedShape(
                    kind = ShapeKind.RECTANGLE,
                    points = listOf(
                        Point2D(left, top),
                        Point2D(right, top),
                        Point2D(right, bottom),
                        Point2D(left, bottom),
                    ),
                )
            }
            ShapeToolKind.TRIANGLE -> {
                val left = min(effStart.x, end.x)
                val top = min(effStart.y, end.y)
                val right = max(effStart.x, end.x)
                val bottom = max(effStart.y, end.y)
                if (right - left < 15f && bottom - top < 15f) return null
                val midX = (left + right) * 0.5f
                RecognizedShape(
                    kind = ShapeKind.TRIANGLE,
                    points = listOf(
                        Point2D(midX, top),
                        Point2D(right, bottom),
                        Point2D(left, bottom),
                    ),
                )
            }
            ShapeToolKind.CIRCLE_ELLIPSE -> {
                val left = min(effStart.x, end.x)
                val top = min(effStart.y, end.y)
                val right = max(effStart.x, end.x)
                val bottom = max(effStart.y, end.y)
                val rx = (right - left) * 0.5f
                val ry = (bottom - top) * 0.5f
                if (rx < 10f && ry < 10f) return null
                val cx = (left + right) * 0.5f
                val cy = (top + bottom) * 0.5f
                val isCircle = abs(rx - ry) <= 0.12f * max(rx, ry)
                val r = (rx + ry) * 0.5f
                if (isCircle) {
                    RecognizedShape(
                        kind = ShapeKind.CIRCLE,
                        points = listOf(Point2D(cx, cy), Point2D(cx + r, cy), Point2D(cx, cy + r)),
                    )
                } else {
                    RecognizedShape(
                        kind = ShapeKind.ELLIPSE,
                        points = listOf(Point2D(cx, cy), Point2D(cx + rx, cy), Point2D(cx, cy + ry)),
                    )
                }
            }
            ShapeToolKind.DIAMOND -> {
                val left = min(effStart.x, end.x)
                val top = min(effStart.y, end.y)
                val right = max(effStart.x, end.x)
                val bottom = max(effStart.y, end.y)
                if (right - left < 15f && bottom - top < 15f) return null
                val cx = (left + right) * 0.5f
                val cy = (top + bottom) * 0.5f
                RecognizedShape(
                    kind = ShapeKind.DIAMOND,
                    points = listOf(
                        Point2D(cx, top),
                        Point2D(right, cy),
                        Point2D(cx, bottom),
                        Point2D(left, cy),
                    ),
                )
            }
        }

        val indicators = buildList {
            snappedStartMatch?.let { add(it.snappedPoint) }
        }
        return ShapeBuildResult(rawShape, indicators)
    }

    private fun extractSnapVertices(shape: ShapeState): List<Point2D> = when (shape.kind) {
        ShapeKind.CIRCLE, ShapeKind.ELLIPSE -> {
            if (shape.points.size >= 3) {
                val c = shape.points[0]
                val ax = shape.points[1].x - c.x
                val ay = shape.points[1].y - c.y
                val bx = shape.points[2].x - c.x
                val by = shape.points[2].y - c.y
                listOf(
                    c,
                    Point2D(c.x + ax, c.y + ay),
                    Point2D(c.x - ax, c.y - ay),
                    Point2D(c.x + bx, c.y + by),
                    Point2D(c.x - bx, c.y - by),
                )
            } else {
                shape.points
            }
        }
        else -> shape.points
    }

    private fun closestPointOnSegment(p: Point2D, a: Point2D, b: Point2D): Point2D {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return a
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return Point2D(a.x + t * dx, a.y + t * dy)
    }
}
