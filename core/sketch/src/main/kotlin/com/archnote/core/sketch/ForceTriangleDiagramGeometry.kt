package com.archnote.core.sketch

import com.archnote.core.model.LineStyle
import com.archnote.core.model.StampParams
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-JVM parametric geometry & upright edge-parallel label layout for unified
 * Force Decomposition (`FORCE_DIAGRAM`) and Right-Triangle (`RIGHT_TRIANGLE_DIAGRAM`) diagrams.
 *
 * Default visual width is ~60 mm (`600f` world units) at `scale = 1f`, centered on local `(0, 0)`
 * so rotation, corner scaling, and horizontal mirroring pivot cleanly around the diagram center.
 */
object ForceTriangleDiagramGeometry {
    const val DEFAULT_WIDTH_UNITS: Float = 600f // 60 mm
    const val MAX_DEFAULT_HEIGHT_UNITS: Float = 540f // 54 mm
    const val MIN_DEFAULT_SPAN_UNITS: Float = 280f
    private const val ARC_SEGMENTS: Int = 20

    data class DiagramDimensions(
        val widthUnits: Float,
        val heightUnits: Float,
        val signX: Float,
        val signY: Float,
    )

    /**
     * Computes well-proportioned local dimensions (~60 mm wide) for a force decomposition diagram
     * while preserving the exact quadrant signs of `Fx` and `Fy`.
     */
    fun computeForceDimensions(angleRad: Double): DiagramDimensions {
        val safeAngle = if (angleRad.isFinite()) angleRad else 0.0
        val ux = cos(safeAngle).toFloat()
        val uy = -sin(safeAngle).toFloat() // world Y points down
        val hasX = abs(ux) > 1e-4f
        val hasY = abs(uy) > 1e-4f
        return when {
            hasX && hasY -> {
                val aspect = (abs(uy) / abs(ux)).coerceIn(0.32f, 1.85f)
                var w = DEFAULT_WIDTH_UNITS
                var h = w * aspect
                if (h > MAX_DEFAULT_HEIGHT_UNITS) {
                    h = MAX_DEFAULT_HEIGHT_UNITS
                    w = (h / aspect).coerceAtLeast(MIN_DEFAULT_SPAN_UNITS)
                }
                DiagramDimensions(
                    widthUnits = w,
                    heightUnits = h,
                    signX = if (ux >= 0f) 1f else -1f,
                    signY = if (uy >= 0f) 1f else -1f,
                )
            }
            hasX -> DiagramDimensions(
                widthUnits = DEFAULT_WIDTH_UNITS,
                heightUnits = 0f,
                signX = if (ux >= 0f) 1f else -1f,
                signY = -1f,
            )
            else -> DiagramDimensions(
                widthUnits = 0f,
                heightUnits = 500f,
                signX = 1f,
                signY = if (uy >= 0f) 1f else -1f,
            )
        }
    }

    /**
     * Computes well-proportioned local dimensions (~60 mm wide) for a right triangle (`a` vertical, `b` horizontal).
     */
    fun computeRightTriangleDimensions(a: Double, b: Double): DiagramDimensions {
        val ratio = if (b > 1e-6) (a / b).toFloat().coerceIn(0.35f, 1.85f) else 0.75f
        var w = DEFAULT_WIDTH_UNITS
        var h = w * ratio
        if (h > MAX_DEFAULT_HEIGHT_UNITS) {
            h = MAX_DEFAULT_HEIGHT_UNITS
            w = (h / ratio).coerceAtLeast(MIN_DEFAULT_SPAN_UNITS)
        }
        return DiagramDimensions(
            widthUnits = w,
            heightUnits = h,
            signX = 1f,
            signY = -1f, // pA bottom-left, pC bottom-right (90°), pB top-right
        )
    }

    private data class LocalVertices(
        val origin: Point2D, // A / force tail
        val corner: Point2D, // C / 90° right-angle corner / Fx tip
        val tip: Point2D,    // B / force tip
        val dx: Float,
        val dy: Float,
    )

    private fun localVertices(scale: Float, params: StampParams): LocalVertices {
        val safeScale = if (scale.isFinite()) scale.coerceIn(0.1f, 10f) else 1f
        val rawW = params.diagramWidthUnits?.takeIf { it.isFinite() } ?: DEFAULT_WIDTH_UNITS
        val rawH = params.diagramHeightUnits?.takeIf { it.isFinite() } ?: (DEFAULT_WIDTH_UNITS * 0.72f)
        val w = rawW.coerceIn(0f, 4000f) * safeScale
        val h = rawH.coerceIn(0f, 4000f) * safeScale
        val sx = if ((params.diagramSignX ?: 1f) >= 0f) 1f else -1f
        val sy = if ((params.diagramSignY ?: -1f) >= 0f) 1f else -1f
        val dx = w * sx
        val dy = h * sy
        val origin = Point2D(-dx * 0.5f, -dy * 0.5f)
        val corner = Point2D(dx * 0.5f, -dy * 0.5f)
        val tip = Point2D(dx * 0.5f, dy * 0.5f)
        return LocalVertices(origin, corner, tip, dx, dy)
    }

    fun buildForcePolylines(scale: Float, params: StampParams): List<StampPolyline> {
        val safeScale = if (scale.isFinite()) scale.coerceIn(0.1f, 10f) else 1f
        val v = localVertices(safeScale, params)
        val out = ArrayList<StampPolyline>(10)
        val hypLen = hypot(v.dx.toDouble(), v.dy.toDouble()).toFloat()
        val hasX = abs(v.dx) >= 20f
        val hasY = abs(v.dy) >= 20f
        val arrowHeadMain = (min(hypLen * 0.14f, 42f * safeScale)).coerceIn(16f, 70f)
        val arrowHeadComp = (arrowHeadMain * 0.76f).coerceIn(14f, 54f)

        // Dashed horizontal Fx component + solid arrowhead
        if (hasX) {
            out.add(
                StampPolyline(
                    points = listOf(v.origin, v.corner),
                    widthMultiplier = 0.85f,
                    lineStyleOverride = LineStyle.DASHED,
                ),
            )
            addArrowHead(out, v.origin, v.corner, arrowHeadComp, widthMultiplier = 0.85f)
        }

        // Dashed vertical Fy component + solid arrowhead
        if (hasY) {
            out.add(
                StampPolyline(
                    points = listOf(v.corner, v.tip),
                    widthMultiplier = 0.85f,
                    lineStyleOverride = LineStyle.DASHED,
                ),
            )
            addArrowHead(out, v.corner, v.tip, arrowHeadComp, widthMultiplier = 0.85f)
        }

        // Solid resultant force F hypotenuse + arrowhead
        if (hypLen >= 10f) {
            out.add(
                StampPolyline(
                    points = listOf(v.origin, v.tip),
                    widthMultiplier = 1.15f,
                    lineStyleOverride = LineStyle.SOLID,
                ),
            )
            addArrowHead(out, v.origin, v.tip, arrowHeadMain, widthMultiplier = 1.15f)
        }

        // Right-angle mark at corner & α angle arc at origin when both components exist
        if (hasX && hasY) {
            addRightAngleMark(out, v.corner, v.origin, v.tip, safeScale)
            addAngleArc(out, v.origin, v.corner, v.tip, safeScale)
        }

        return out
    }

    fun buildRightTrianglePolylines(scale: Float, params: StampParams): List<StampPolyline> {
        val safeScale = if (scale.isFinite()) scale.coerceIn(0.1f, 10f) else 1f
        val v = localVertices(safeScale, params)
        val out = ArrayList<StampPolyline>(6)

        // Closed right triangle outline
        out.add(
            StampPolyline(
                points = listOf(v.origin, v.corner, v.tip, v.origin),
                widthMultiplier = 1.0f,
                lineStyleOverride = LineStyle.SOLID,
            ),
        )

        if (abs(v.dx) >= 24f && abs(v.dy) >= 24f) {
            addRightAngleMark(out, v.corner, v.origin, v.tip, safeScale)
            addAngleArc(out, v.origin, v.corner, v.tip, safeScale)
            addAngleArc(out, v.tip, v.corner, v.origin, safeScale)
        }

        return out
    }

    fun buildWorldLabels(
        isForceDiagram: Boolean,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
        params: StampParams,
    ): List<StampTextLabel> {
        if (!params.showEdgeLabels) return emptyList()

        val v = localVertices(scale, params)
        fun toWorld(local: Point2D): Point2D {
            val lx = if (mirrored) -local.x else local.x
            val ly = local.y
            val rad = Math.toRadians(rotationDeg.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            return Point2D(
                anchor.x + lx * c - ly * s,
                anchor.y + lx * s + ly * c,
            )
        }

        val wOrigin = toWorld(v.origin)
        val wCorner = toWorld(v.corner)
        val wTip = toWorld(v.tip)

        val hasX = abs(v.dx) >= 20f
        val hasY = abs(v.dy) >= 20f
        val fontSize = (34f * scale.coerceIn(0.65f, 1.85f))
        val angleFontSize = (28f * scale.coerceIn(0.65f, 1.85f))
        val edgeOffset = (42f * scale).coerceIn(28f, 110f)
        val out = ArrayList<StampTextLabel>(5)

        // Hypotenuse label (F or c)
        params.labelHypotenuse?.takeIf { it.isNotBlank() }?.let { text ->
            val opp = if (hasX && hasY) wCorner else Point2D(wOrigin.x, wOrigin.y + 100f)
            out.add(
                edgeParallelLabel(
                    text = text,
                    edgeStart = wOrigin,
                    edgeEnd = wTip,
                    oppositeVertex = opp,
                    outwardOffset = edgeOffset,
                    fontSizeUnits = fontSize,
                ),
            )
        }

        // Horizontal leg label (Fx or b)
        if (hasX) {
            params.labelHorizontal?.takeIf { it.isNotBlank() }?.let { text ->
                val opp = if (hasY) wTip else Point2D(wOrigin.x, wOrigin.y - 100f)
                out.add(
                    edgeParallelLabel(
                        text = text,
                        edgeStart = wOrigin,
                        edgeEnd = wCorner,
                        oppositeVertex = opp,
                        outwardOffset = edgeOffset,
                        fontSizeUnits = fontSize,
                    ),
                )
            }
        }

        // Vertical leg label (Fy or a)
        if (hasY) {
            params.labelVertical?.takeIf { it.isNotBlank() }?.let { text ->
                val opp = if (hasX) wOrigin else Point2D(wCorner.x - 100f, wCorner.y)
                out.add(
                    edgeParallelLabel(
                        text = text,
                        edgeStart = wCorner,
                        edgeEnd = wTip,
                        oppositeVertex = opp,
                        outwardOffset = edgeOffset,
                        fontSizeUnits = fontSize,
                    ),
                )
            }
        }

        // Angle α nestled near origin arc
        if (hasX && hasY) {
            params.labelAlpha?.takeIf { it.isNotBlank() }?.let { text ->
                out.add(
                    angleBisectorLabel(
                        text = text,
                        vertex = wOrigin,
                        armA = wCorner,
                        armB = wTip,
                        scale = scale,
                        fontSizeUnits = angleFontSize,
                    ),
                )
            }
            // Angle β nestled near tip arc (Right Triangle mode)
            if (!isForceDiagram) {
                params.labelBeta?.takeIf { it.isNotBlank() }?.let { text ->
                    out.add(
                        angleBisectorLabel(
                            text = text,
                            vertex = wTip,
                            armA = wCorner,
                            armB = wOrigin,
                            scale = scale,
                            fontSizeUnits = angleFontSize,
                        ),
                    )
                }
            }
        }

        return out
    }

    /**
     * Computes a label parallel to `edgeStart -> edgeEnd`, offset strictly OUTWARD away from
     * `oppositeVertex`, and normalized to `(-90°, +90°]` so text is NEVER upside-down.
     */
    internal fun edgeParallelLabel(
        text: String,
        edgeStart: Point2D,
        edgeEnd: Point2D,
        oppositeVertex: Point2D,
        outwardOffset: Float,
        fontSizeUnits: Float,
    ): StampTextLabel {
        val ex = edgeEnd.x - edgeStart.x
        val ey = edgeEnd.y - edgeStart.y
        val len = hypot(ex.toDouble(), ey.toDouble()).toFloat().coerceAtLeast(1f)
        val midX = (edgeStart.x + edgeEnd.x) * 0.5f
        val midY = (edgeStart.y + edgeEnd.y) * 0.5f

        var nx = -ey / len
        var ny = ex / len
        val toOppX = oppositeVertex.x - midX
        val toOppY = oppositeVertex.y - midY
        if (nx * toOppX + ny * toOppY > 0f) {
            nx = -nx
            ny = -ny
        }

        val rawDeg = Math.toDegrees(atan2(ey.toDouble(), ex.toDouble())).toFloat()
        val uprightDeg = normalizeUprightDeg(rawDeg)

        return StampTextLabel(
            text = text,
            position = Point2D(midX + nx * outwardOffset, midY + ny * outwardOffset),
            rotationDeg = uprightDeg,
            fontSizeUnits = fontSizeUnits,
            isInteractiveLabel = false,
            useHighContrastColor = true,
        )
    }

    private fun angleBisectorLabel(
        text: String,
        vertex: Point2D,
        armA: Point2D,
        armB: Point2D,
        scale: Float,
        fontSizeUnits: Float,
    ): StampTextLabel {
        val lenA = hypot((armA.x - vertex.x).toDouble(), (armA.y - vertex.y).toDouble()).toFloat().coerceAtLeast(1f)
        val lenB = hypot((armB.x - vertex.x).toDouble(), (armB.y - vertex.y).toDouble()).toFloat().coerceAtLeast(1f)
        val uxA = (armA.x - vertex.x) / lenA
        val uyA = (armA.y - vertex.y) / lenA
        val uxB = (armB.x - vertex.x) / lenB
        val uyB = (armB.y - vertex.y) / lenB
        val bx = uxA + uxB
        val by = uyA + uyB
        val bLen = hypot(bx.toDouble(), by.toDouble()).toFloat().coerceAtLeast(0.01f)
        val arcR = min(min(lenA, lenB) * 0.24f, 90f * scale).coerceAtLeast(24f * scale)
        val dist = (arcR + 46f * scale).coerceAtMost(min(lenA, lenB) * 0.55f)
        val pos = Point2D(
            vertex.x + (bx / bLen) * dist,
            vertex.y + (by / bLen) * dist,
        )
        return StampTextLabel(
            text = text,
            position = pos,
            rotationDeg = 0f,
            fontSizeUnits = fontSizeUnits,
            isInteractiveLabel = false,
            useHighContrastColor = true,
        )
    }

    internal fun normalizeUprightDeg(rawDeg: Float): Float {
        var deg = RulerMath.normalizeAngleDeg(rawDeg)
        if (deg > 90f) deg -= 180f
        if (deg <= -90f) deg += 180f
        return if (abs(deg) < 1e-3f) 0f else deg
    }

    private fun addArrowHead(
        out: MutableList<StampPolyline>,
        start: Point2D,
        tip: Point2D,
        headLen: Float,
        widthMultiplier: Float,
    ) {
        if (!start.x.isFinite() || !start.y.isFinite() || !tip.x.isFinite() || !tip.y.isFinite() || !headLen.isFinite() || headLen <= 0f) return
        val dx = start.x - tip.x
        val dy = start.y - tip.y
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (!len.isFinite() || len < 6f) return
        val safeHeadLen = headLen.coerceAtMost(len * 0.85f)
        val ux = dx / len
        val uy = dy / len
        val wingRad = Math.toRadians(27.0)
        val c = cos(wingRad).toFloat()
        val s = sin(wingRad).toFloat()
        val p1 = Point2D(tip.x + (ux * c - uy * s) * safeHeadLen, tip.y + (ux * s + uy * c) * safeHeadLen)
        val p2 = Point2D(tip.x + (ux * c + uy * s) * safeHeadLen, tip.y + (-ux * s + uy * c) * safeHeadLen)
        if (!p1.x.isFinite() || !p1.y.isFinite() || !p2.x.isFinite() || !p2.y.isFinite()) return
        out.add(
            StampPolyline(
                points = listOf(p1, tip, p2),
                widthMultiplier = widthMultiplier,
                lineStyleOverride = LineStyle.SOLID,
            ),
        )
    }

    private fun addRightAngleMark(
        out: MutableList<StampPolyline>,
        corner: Point2D,
        armA: Point2D,
        armB: Point2D,
        scale: Float,
    ) {
        val lenA = hypot((armA.x - corner.x).toDouble(), (armA.y - corner.y).toDouble()).toFloat()
        val lenB = hypot((armB.x - corner.x).toDouble(), (armB.y - corner.y).toDouble()).toFloat()
        if (lenA < 10f || lenB < 10f) return
        val sq = min(min(lenA, lenB) * 0.16f, 44f * scale).coerceAtLeast(14f * scale)
        val uxA = (armA.x - corner.x) / lenA
        val uyA = (armA.y - corner.y) / lenA
        val uxB = (armB.x - corner.x) / lenB
        val uyB = (armB.y - corner.y) / lenB
        val p1 = Point2D(corner.x + uxA * sq, corner.y + uyA * sq)
        val p2 = Point2D(p1.x + uxB * sq, p1.y + uyB * sq)
        val p3 = Point2D(corner.x + uxB * sq, corner.y + uyB * sq)
        out.add(
            StampPolyline(
                points = listOf(p1, p2, p3),
                widthMultiplier = 0.65f,
                lineStyleOverride = LineStyle.SOLID,
            ),
        )
    }

    private fun addAngleArc(
        out: MutableList<StampPolyline>,
        vertex: Point2D,
        armA: Point2D,
        armB: Point2D,
        scale: Float,
    ) {
        val lenA = hypot((armA.x - vertex.x).toDouble(), (armA.y - vertex.y).toDouble()).toFloat()
        val lenB = hypot((armB.x - vertex.x).toDouble(), (armB.y - vertex.y).toDouble()).toFloat()
        if (lenA < 16f || lenB < 16f) return
        val arcR = min(min(lenA, lenB) * 0.24f, 88f * scale).coerceAtLeast(22f * scale)
        val aStart = atan2((armA.y - vertex.y).toDouble(), (armA.x - vertex.x).toDouble())
        val aEnd = atan2((armB.y - vertex.y).toDouble(), (armB.x - vertex.x).toDouble())
        var sweep = aEnd - aStart
        while (sweep > PI) sweep -= 2.0 * PI
        while (sweep < -PI) sweep += 2.0 * PI
        val pts = List(ARC_SEGMENTS + 1) { i ->
            val a = aStart + sweep * (i.toDouble() / ARC_SEGMENTS)
            Point2D(vertex.x + arcR * cos(a).toFloat(), vertex.y + arcR * sin(a).toFloat())
        }
        out.add(
            StampPolyline(
                points = pts,
                widthMultiplier = 0.65f,
                lineStyleOverride = LineStyle.SOLID,
            ),
        )
    }
}
