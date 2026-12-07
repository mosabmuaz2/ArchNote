package com.archnote.core.sketch

import com.archnote.core.model.ShapeKind
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Editable shape state: kind + control points (see [RecognizedShape] for layout). */
data class ShapeState(
    val kind: ShapeKind,
    val points: List<Point2D>,
)

/**
 * Parametric geometry of [com.archnote.core.model.ShapeKind]s. The control points are the
 * source of truth; a polyline is derived for rendering (ADR-09) and hit testing.
 */
object ShapeGeometry {
    private const val ELLIPSE_SEGMENTS = 160
    private const val ARROW_WING_DEG = 28.0

    fun defaultArrowHead(shaftLength: Float): Float {
        if (!shaftLength.isFinite() || shaftLength <= 0f) return 18f
        val maxHead = (shaftLength * 0.55f).coerceAtLeast(1f)
        val raw = (shaftLength * 0.18f).coerceIn(18f.coerceAtMost(maxHead), 250f.coerceAtLeast(18f))
        return raw.coerceAtMost(maxHead).coerceAtLeast(1f)
    }

    fun rectangleCorners(center: Point2D, ux: Float, uy: Float, w: Float, h: Float): List<Point2D> {
        val vx = -uy
        val vy = ux
        fun corner(sx: Float, sy: Float) = Point2D(
            center.x + ux * w * sx + vx * h * sy,
            center.y + uy * w * sx + vy * h * sy,
        )
        return listOf(corner(-1f, -1f), corner(1f, -1f), corner(1f, 1f), corner(-1f, 1f))
    }

    private fun isFinite(pt: Point2D): Boolean = pt.x.isFinite() && pt.y.isFinite()

    /** Continuous polyline tracing the whole shape (closed shapes return to the start). */
    fun polyline(kind: ShapeKind, p: List<Point2D>, arrowHeadUnits: Float? = null): List<Point2D> {
        val finite = p.filter(::isFinite)
        if (finite.isEmpty()) return emptyList()
        return when (kind) {
            ShapeKind.LINE -> {
                if (finite.size < 2) listOf(finite[0]) else listOf(finite[0], finite[1])
            }
            ShapeKind.ARROW -> {
                if (finite.size < 2) return listOf(finite[0])
                val start = finite[0]
                val tip = finite[1]
                val len = hypot((tip.x - start.x).toDouble(), (tip.y - start.y).toDouble()).toFloat()
                if (!len.isFinite() || len < 1e-3f) {
                    listOf(start)
                } else {
                    val requestedHead = arrowHeadUnits?.takeIf { it.isFinite() && it > 0f }
                        ?: defaultArrowHead(len)
                    val head = requestedHead.coerceAtMost(len * 0.85f).coerceAtLeast(0.5f)
                    val bx = (start.x - tip.x) / len
                    val by = (start.y - tip.y) / len
                    val wing = Math.toRadians(ARROW_WING_DEG)
                    val c = cos(wing).toFloat()
                    val s = sin(wing).toFloat()
                    val l = Point2D(tip.x + (bx * c - by * s) * head, tip.y + (bx * s + by * c) * head)
                    val r = Point2D(tip.x + (bx * c + by * s) * head, tip.y + (-bx * s + by * c) * head)
                    if (!isFinite(l) || !isFinite(r)) {
                        listOf(start, tip)
                    } else {
                        listOf(start, tip, l, tip, r)
                    }
                }
            }
            ShapeKind.CIRCLE, ShapeKind.ELLIPSE -> {
                if (finite.size < 3) return finite
                val c = finite[0]
                val ax = finite[1].x - c.x
                val ay = finite[1].y - c.y
                val bx = finite[2].x - c.x
                val by = finite[2].y - c.y
                List(ELLIPSE_SEGMENTS + 1) { i ->
                    val t = 2.0 * Math.PI * i / ELLIPSE_SEGMENTS
                    val ct = cos(t).toFloat()
                    val st = sin(t).toFloat()
                    Point2D(c.x + ax * ct + bx * st, c.y + ay * ct + by * st)
                }.filter(::isFinite)
            }
            ShapeKind.TRIANGLE -> {
                if (finite.size < 3) finite else listOf(finite[0], finite[1], finite[2], finite[0])
            }
            ShapeKind.RECTANGLE -> {
                if (finite.size < 4) finite else listOf(finite[0], finite[1], finite[2], finite[3], finite[0])
            }
            ShapeKind.DIAMOND -> {
                if (finite.size < 4) finite else listOf(finite[0], finite[1], finite[2], finite[3], finite[0])
            }
            ShapeKind.POLYLINE -> finite
        }
    }

    fun isClosed(kind: ShapeKind): Boolean = when (kind) {
        ShapeKind.CIRCLE, ShapeKind.ELLIPSE, ShapeKind.TRIANGLE, ShapeKind.RECTANGLE, ShapeKind.DIAMOND -> true
        ShapeKind.LINE, ShapeKind.ARROW, ShapeKind.POLYLINE -> false
    }

    fun expectedPointCount(kind: ShapeKind): Int = when (kind) {
        ShapeKind.LINE, ShapeKind.ARROW -> 2
        ShapeKind.CIRCLE, ShapeKind.ELLIPSE, ShapeKind.TRIANGLE -> 3
        ShapeKind.RECTANGLE, ShapeKind.DIAMOND -> 4
        ShapeKind.POLYLINE -> -1 // variable >= 2
    }

    fun isValidPointCount(kind: ShapeKind, count: Int): Boolean = when (kind) {
        ShapeKind.POLYLINE -> count >= 2
        else -> count == expectedPointCount(kind)
    }

    fun rotationDeg(kind: ShapeKind, p: List<Point2D>): Float = when (kind) {
        ShapeKind.TRIANGLE, ShapeKind.DIAMOND, ShapeKind.POLYLINE -> 0f
        else -> if (p.size >= 2 && isFinite(p[0]) && isFinite(p[1])) {
            val deg = Math.toDegrees(atan2((p[1].y - p[0].y).toDouble(), (p[1].x - p[0].x).toDouble())).toFloat()
            if (deg.isFinite()) deg else 0f
        } else {
            0f
        }
    }

    fun distanceToOutline(kind: ShapeKind, p: List<Point2D>, at: Point2D, arrowHeadUnits: Float? = null): Float {
        if (!isFinite(at)) return Float.MAX_VALUE
        val line = polyline(kind, p, arrowHeadUnits)
        if (line.isEmpty()) return Float.MAX_VALUE
        if (line.size == 1) return PolylineMath.dist(at, line[0])
        var best = Float.MAX_VALUE
        for (i in 1 until line.size) {
            best = min(best, PolylineMath.distancePointToSegment(at, line[i - 1], line[i]))
        }
        return best
    }

    fun bounds(kind: ShapeKind, p: List<Point2D>, arrowHeadUnits: Float? = null): Rect2D =
        SketchGeometry.boundsOf(polyline(kind, p, arrowHeadUnits)) ?: Rect2D(0f, 0f, 0f, 0f)

    /** "42° · 31.5 mm" badge for LINE/ARROW adjustment (angle: math convention, y up). */
    fun lineBadge(start: Point2D, end: Point2D): String {
        val angle = ShapeRecognizer.displayAngleDeg(start, end)
        val lenMm = PolylineMath.dist(start, end) / 10f
        return String.format(java.util.Locale.ROOT, "%.0f° · %.1f mm", angle, lenMm)
    }
}

/** Handle editing for [ShapeState]s (move, resize, endpoints, corners). Handle index == control point index. */
object ShapeEditor {
    private const val MIN_RADIUS = 10f
    private const val CIRCLE_STICKY_RATIO = 0.04f

    fun handles(state: ShapeState): List<Point2D> = state.points

    fun translate(state: ShapeState, dx: Float, dy: Float): ShapeState {
        if (!dx.isFinite() || !dy.isFinite()) return state
        return state.copy(points = state.points.map { Point2D(it.x + dx, it.y + dy) })
    }

    fun dragHandle(state: ShapeState, index: Int, to: Point2D, snap: Boolean = true): ShapeState {
        if (index !in state.points.indices || !to.x.isFinite() || !to.y.isFinite()) return state
        val p = state.points
        return when (state.kind) {
            ShapeKind.LINE, ShapeKind.ARROW -> {
                if (p.size < 2) return state
                val other = p[1 - index]
                val np = if (snap) ShapeRecognizer.snapEndpoint(other, to, 2f) else to
                state.copy(points = if (index == 0) listOf(np, other) else listOf(other, np))
            }
            ShapeKind.TRIANGLE, ShapeKind.DIAMOND, ShapeKind.POLYLINE ->
                state.copy(points = p.toMutableList().also { it[index] = to })
            ShapeKind.RECTANGLE -> if (p.size < 4) state else state.copy(points = dragRectCorner(p, index, to))
            ShapeKind.CIRCLE, ShapeKind.ELLIPSE -> if (p.size < 3) state else dragEllipse(state, index, to)
        }
    }

    private fun dragEllipse(state: ShapeState, index: Int, to: Point2D): ShapeState {
        val c = state.points[0]
        val ax = state.points[1].x - c.x
        val ay = state.points[1].y - c.y
        val bx = state.points[2].x - c.x
        val by = state.points[2].y - c.y
        val ra = hypot(ax.toDouble(), ay.toDouble()).toFloat().coerceAtLeast(MIN_RADIUS)
        val rb = hypot(bx.toDouble(), by.toDouble()).toFloat().coerceAtLeast(MIN_RADIUS)
        val sign = if (ax * by - ay * bx >= 0f) 1f else -1f
        when (index) {
            0 -> return translate(state, to.x - c.x, to.y - c.y)
            1 -> {
                val dx = to.x - c.x
                val dy = to.y - c.y
                val newRa = max(hypot(dx.toDouble(), dy.toDouble()).toFloat(), MIN_RADIUS)
                val ux = dx / newRa.coerceAtLeast(1e-3f)
                val uy = dy / newRa.coerceAtLeast(1e-3f)
                val newRb = if (state.kind == ShapeKind.CIRCLE) newRa else rb
                val px = -uy * sign
                val py = ux * sign
                return ShapeState(
                    state.kind,
                    listOf(c, Point2D(c.x + ux * newRa, c.y + uy * newRa), Point2D(c.x + px * newRb, c.y + py * newRb)),
                )
            }
            else -> {
                val ux = ax / ra
                val uy = ay / ra
                val px = -uy * sign
                val py = ux * sign
                var newRb = max(abs((to.x - c.x) * px + (to.y - c.y) * py), MIN_RADIUS)
                var kind = ShapeKind.ELLIPSE
                if (abs(newRb - ra) <= CIRCLE_STICKY_RATIO * ra) {
                    newRb = ra
                    kind = ShapeKind.CIRCLE
                }
                return ShapeState(
                    kind,
                    listOf(c, state.points[1], Point2D(c.x + px * newRb, c.y + py * newRb)),
                )
            }
        }
    }

    /** Drags rectangle corner [index] while the opposite corner stays fixed; rotation is preserved. */
    private fun dragRectCorner(p: List<Point2D>, index: Int, to: Point2D): List<Point2D> {
        val origin = p[0]
        var ux = p[1].x - p[0].x
        var uy = p[1].y - p[0].y
        val w = hypot(ux.toDouble(), uy.toDouble()).toFloat()
        if (w < 1e-3f) return p
        ux /= w
        uy /= w
        val vx = -uy
        val vy = ux
        val h = ((p[3].x - p[0].x) * vx + (p[3].y - p[0].y) * vy)
        // local frame coords of corners: (0,0),(w,0),(w,h),(0,h)
        val lx = floatArrayOf(0f, w, w, 0f)
        val ly = floatArrayOf(0f, 0f, h, h)
        val qx = (to.x - origin.x) * ux + (to.y - origin.y) * uy
        val qy = (to.x - origin.x) * vx + (to.y - origin.y) * vy
        val opp = (index + 2) % 4
        val ox = lx[opp]
        val oy = ly[opp]
        return List(4) { j ->
            val sameX = lx[j] == lx[index]
            val sameY = ly[j] == ly[index]
            val x = if (sameX) qx else ox
            val y = if (sameY) qy else oy
            Point2D(origin.x + ux * x + vx * y, origin.y + uy * x + vy * y)
        }
    }
}
