package com.archnote.core.sketch

import com.archnote.core.model.StampKind
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class StampPolyline(
    val points: List<Point2D>,
    val widthMultiplier: Float = 1.0f,
)

/**
 * Parametric architectural & mechanics vector stamp definitions (PROJECT_SPEC §7 Phase 2, ADR-09).
 * Local coordinates are in world units (10 units = 1 mm) centered around `(0, 0)` at scale 1.0.
 */
object StampLibrary {
    private const val CIRCLE_SEGMENTS = 32
    private const val ARC_SEGMENTS = 36

    fun localPolylines(kind: StampKind): List<StampPolyline> = when (kind) {
        StampKind.FESTLAGER -> buildFestlager()
        StampKind.LOSLAGER -> buildLoslager()
        StampKind.EINSPANNUNG -> buildEinspannung()
        StampKind.GELENK -> buildGelenk()
        StampKind.STUETZE -> buildStuetze()
        StampKind.STRECKENLAST -> buildStreckenlast()
        StampKind.MOMENT -> buildMoment()
        StampKind.MASSLINIE -> buildMasslinie()
        StampKind.AXES -> buildAxes()
        StampKind.SCHNITT -> buildSchnitt()
    }

    fun transformPoint(
        p: Point2D,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
    ): Point2D {
        val sx = (if (mirrored) -p.x else p.x) * scale
        val sy = p.y * scale
        val rad = Math.toRadians(rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return Point2D(
            anchor.x + sx * c - sy * s,
            anchor.y + sx * s + sy * c,
        )
    }

    fun worldPolylines(
        kind: StampKind,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
    ): List<StampPolyline> = localPolylines(kind).map { poly ->
        poly.copy(points = poly.points.map { transformPoint(it, anchor, rotationDeg, scale, mirrored) })
    }

    fun localBounds(kind: StampKind): Rect2D {
        val allPts = localPolylines(kind).flatMap { it.points }
        return SketchGeometry.boundsOf(allPts) ?: Rect2D(-50f, -50f, 50f, 50f)
    }

    fun worldBounds(
        kind: StampKind,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
    ): Rect2D {
        val allPts = worldPolylines(kind, anchor, rotationDeg, scale, mirrored).flatMap { it.points }
        return SketchGeometry.boundsOf(allPts) ?: Rect2D(anchor.x - 50f, anchor.y - 50f, anchor.x + 50f, anchor.y + 50f)
    }

    fun distanceToStamp(
        kind: StampKind,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
        worldPoint: Point2D,
    ): Float {
        var best = Float.MAX_VALUE
        for (poly in worldPolylines(kind, anchor, rotationDeg, scale, mirrored)) {
            val pts = poly.points
            for (i in 1 until pts.size) {
                best = min(best, PolylineMath.distancePointToSegment(worldPoint, pts[i - 1], pts[i]))
            }
        }
        return best
    }

    // ---- Helpers ----

    private fun circle(cx: Float, cy: Float, r: Float, segments: Int = CIRCLE_SEGMENTS): List<Point2D> =
        List(segments + 1) { i ->
            val a = 2.0 * Math.PI * i / segments
            Point2D(cx + r * cos(a).toFloat(), cy + r * sin(a).toFloat())
        }

    private fun hatchLinesBelow(
        xStart: Float,
        xEnd: Float,
        yGround: Float,
        drop: Float = 22f,
        step: Float = 20f,
    ): List<StampPolyline> {
        val out = ArrayList<StampPolyline>()
        var x = xStart
        while (x <= xEnd + 0.5f) {
            out.add(
                StampPolyline(
                    points = listOf(Point2D(x, yGround), Point2D(x - drop, yGround + drop)),
                    widthMultiplier = 0.7f,
                ),
            )
            x += step
        }
        return out
    }

    private fun arrowHeadV(tip: Point2D, backUnitX: Float, backUnitY: Float, headLen: Float): StampPolyline {
        val angle = Math.toRadians(28.0)
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        val left = Point2D(
            tip.x + (backUnitX * c - backUnitY * s) * headLen,
            tip.y + (backUnitX * s + backUnitY * c) * headLen,
        )
        val right = Point2D(
            tip.x + (backUnitX * c + backUnitY * s) * headLen,
            tip.y + (-backUnitX * s + backUnitY * c) * headLen,
        )
        return StampPolyline(listOf(left, tip, right))
    }

    // ---- 10 Engineering Stamps ----

    private fun buildFestlager(): List<StampPolyline> = buildList {
        add(StampPolyline(circle(0f, -45f, 12.5f)))
        add(StampPolyline(listOf(Point2D(0f, -32.5f), Point2D(-50f, 45f), Point2D(50f, 45f), Point2D(0f, -32.5f))))
        add(StampPolyline(listOf(Point2D(-70f, 45f), Point2D(70f, 45f))))
        addAll(hatchLinesBelow(-52f, 68f, 45f))
    }

    private fun buildLoslager(): List<StampPolyline> = buildList {
        add(StampPolyline(circle(0f, -50f, 12.5f)))
        add(StampPolyline(listOf(Point2D(0f, -37.5f), Point2D(-48f, 32f), Point2D(48f, 32f), Point2D(0f, -37.5f))))
        // Parallel roller gap = 1.5 mm (15 units) below triangle base -> ground line at y = 47
        add(StampPolyline(listOf(Point2D(-70f, 47f), Point2D(70f, 47f))))
        addAll(hatchLinesBelow(-52f, 68f, 47f))
    }

    private fun buildEinspannung(): List<StampPolyline> = buildList {
        add(StampPolyline(listOf(Point2D(0f, -80f), Point2D(0f, 80f)), widthMultiplier = 1.3f))
        var y = -72f
        while (y <= 72f) {
            add(StampPolyline(listOf(Point2D(0f, y), Point2D(-24f, y + 24f)), widthMultiplier = 0.7f))
            y += 20f
        }
    }

    private fun buildGelenk(): List<StampPolyline> = listOf(
        StampPolyline(circle(0f, 0f, 20f)),
        StampPolyline(listOf(Point2D(-45f, 0f), Point2D(-20f, 0f))),
        StampPolyline(listOf(Point2D(20f, 0f), Point2D(45f, 0f))),
    )

    private fun buildStuetze(): List<StampPolyline> = buildList {
        add(StampPolyline(circle(0f, -85f, 15f)))
        add(StampPolyline(listOf(Point2D(0f, -70f), Point2D(0f, 50f))))
        add(StampPolyline(circle(0f, 65f, 15f)))
        add(StampPolyline(listOf(Point2D(-60f, 80f), Point2D(60f, 80f))))
        addAll(hatchLinesBelow(-42f, 58f, 80f, drop = 20f))
    }

    private fun buildStreckenlast(): List<StampPolyline> = buildList {
        add(StampPolyline(listOf(Point2D(-100f, -35f), Point2D(100f, -35f))))
        add(StampPolyline(listOf(Point2D(-100f, 35f), Point2D(100f, 35f))))
        for (x in listOf(-100f, -50f, 0f, 50f, 100f)) {
            add(StampPolyline(listOf(Point2D(x, -35f), Point2D(x, 35f))))
            add(arrowHeadV(Point2D(x, 35f), backUnitX = 0f, backUnitY = -1f, headLen = 18f))
        }
    }

    private fun buildMoment(): List<StampPolyline> {
        val r = 55f
        val startDeg = -130.0
        val sweepDeg = 260.0
        val arc = List(ARC_SEGMENTS + 1) { i ->
            val a = Math.toRadians(startDeg + sweepDeg * i / ARC_SEGMENTS)
            Point2D(r * cos(a).toFloat(), r * sin(a).toFloat())
        }
        val endRad = Math.toRadians(startDeg + sweepDeg)
        // Back tangent along clockwise arc (direction of increasing angle is (-sin, cos), so back is (sin, -cos))
        val backX = sin(endRad).toFloat()
        val backY = (-cos(endRad)).toFloat()
        return listOf(
            StampPolyline(arc),
            arrowHeadV(arc.last(), backX, backY, headLen = 22f),
            StampPolyline(listOf(Point2D(-8f, 0f), Point2D(8f, 0f)), widthMultiplier = 0.7f),
            StampPolyline(listOf(Point2D(0f, -8f), Point2D(0f, 8f)), widthMultiplier = 0.7f),
        )
    }

    private fun buildMasslinie(): List<StampPolyline> = listOf(
        StampPolyline(listOf(Point2D(-120f, 0f), Point2D(120f, 0f))),
        StampPolyline(listOf(Point2D(-100f, -25f), Point2D(-100f, 45f)), widthMultiplier = 0.75f),
        StampPolyline(listOf(Point2D(100f, -25f), Point2D(100f, 45f)), widthMultiplier = 0.75f),
        StampPolyline(listOf(Point2D(-115f, 15f), Point2D(-85f, -15f)), widthMultiplier = 1.3f),
        StampPolyline(listOf(Point2D(85f, 15f), Point2D(115f, -15f)), widthMultiplier = 1.3f),
    )

    private fun buildAxes(): List<StampPolyline> = listOf(
        // X axis
        StampPolyline(listOf(Point2D(-75f, 55f), Point2D(95f, 55f))),
        arrowHeadV(Point2D(95f, 55f), backUnitX = -1f, backUnitY = 0f, headLen = 20f),
        // Vector 'x' glyph
        StampPolyline(listOf(Point2D(80f, 75f), Point2D(96f, 95f)), widthMultiplier = 0.8f),
        StampPolyline(listOf(Point2D(96f, 75f), Point2D(80f, 95f)), widthMultiplier = 0.8f),
        // Y axis
        StampPolyline(listOf(Point2D(-55f, 75f), Point2D(-55f, -95f))),
        arrowHeadV(Point2D(-55f, -95f), backUnitX = 0f, backUnitY = 1f, headLen = 20f),
        // Vector 'y' glyph
        StampPolyline(listOf(Point2D(-95f, -95f), Point2D(-85f, -80f), Point2D(-75f, -95f)), widthMultiplier = 0.8f),
        StampPolyline(listOf(Point2D(-85f, -80f), Point2D(-93f, -65f)), widthMultiplier = 0.8f),
    )

    private fun buildSchnitt(): List<StampPolyline> = listOf(
        StampPolyline(listOf(Point2D(-105f, 0f), Point2D(-55f, 0f)), widthMultiplier = 1.3f),
        StampPolyline(listOf(Point2D(-25f, 0f), Point2D(25f, 0f)), widthMultiplier = 0.85f),
        StampPolyline(listOf(Point2D(55f, 0f), Point2D(105f, 0f)), widthMultiplier = 1.3f),
        StampPolyline(listOf(Point2D(-105f, 0f), Point2D(-105f, -45f)), widthMultiplier = 1.2f),
        arrowHeadV(Point2D(-105f, -45f), backUnitX = 0f, backUnitY = 1f, headLen = 18f),
        StampPolyline(listOf(Point2D(105f, 0f), Point2D(105f, -45f)), widthMultiplier = 1.2f),
        arrowHeadV(Point2D(105f, -45f), backUnitX = 0f, backUnitY = 1f, headLen = 18f),
    )
}
