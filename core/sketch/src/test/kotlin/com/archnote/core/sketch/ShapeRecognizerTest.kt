package com.archnote.core.sketch

import com.archnote.core.model.ShapeKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ShapeRecognizerTest {
    private val recognizer = ShapeRecognizer()

    private fun path(vararg v: Point2D, step: Float = 5f): List<Point2D> {
        val out = ArrayList<Point2D>()
        for (i in 1 until v.size) {
            val seg = SketchGeometry.sampleLineSegment(v[i - 1], v[i], step)
            out.addAll(if (i == 1) seg else seg.drop(1))
        }
        return out
    }

    private fun p(x: Float, y: Float) = Point2D(x, y)

    private fun rotate(points: List<Point2D>, deg: Double, cx: Float = 0f, cy: Float = 0f): List<Point2D> {
        val r = Math.toRadians(deg)
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        return points.map {
            val dx = it.x - cx
            val dy = it.y - cy
            Point2D(cx + dx * c - dy * s, cy + dx * s + dy * c)
        }
    }

    private fun ellipsePath(cx: Float, cy: Float, a: Float, b: Float, n: Int = 160) = List(n + 1) {
        val t = 2.0 * PI * it / n
        Point2D(cx + a * cos(t).toFloat(), cy + b * sin(t).toFloat())
    }

    private fun angleDeg(a: Point2D, b: Point2D) =
        Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())).toFloat()

    // ---- Line ----

    @Test
    fun noisyHorizontalLineSnapsToZeroDegrees() {
        val pts = path(p(0f, 0f), p(400f, 6f)).mapIndexed { i, q -> Point2D(q.x, q.y + (i % 3 - 1)) }
        val shape = recognizer.recognize(pts)
        assertThat(shape?.kind).isEqualTo(ShapeKind.LINE)
        assertThat(shape!!.points[1].y).isWithin(1e-3f).of(shape.points[0].y)
    }

    @Test
    fun lineNearFortyFiveSnapsToFortyFive() {
        val r = Math.toRadians(44.0)
        val shape = recognizer.recognize(path(p(0f, 0f), p(400f * cos(r).toFloat(), 400f * sin(r).toFloat())))
        assertThat(shape?.kind).isEqualTo(ShapeKind.LINE)
        assertThat(angleDeg(shape!!.points[0], shape.points[1])).isWithin(0.01f).of(45f)
    }

    @Test
    fun lineAtTwentyDegreesIsNotSnapped() {
        val r = Math.toRadians(20.0)
        val shape = recognizer.recognize(path(p(0f, 0f), p(400f * cos(r).toFloat(), 400f * sin(r).toFloat())))
        assertThat(shape?.kind).isEqualTo(ShapeKind.LINE)
        assertThat(angleDeg(shape!!.points[0], shape.points[1])).isWithin(0.1f).of(20f)
    }

    @Test
    fun wavyLineIsNotSnapped() {
        val wave = List(80) { Point2D(it * 5f, 40f * sin(it * 5f / 40f)) }
        assertThat(recognizer.recognize(wave)).isNull()
    }

    // ---- Arrow ----

    @Test
    fun shaftWithVHeadIsArrow() {
        val tip = p(400f, 0f)
        val rad = Math.toRadians(35.0)
        val legA = p(tip.x - 80f * cos(rad).toFloat(), tip.y - 80f * sin(rad).toFloat())
        val legB = p(tip.x - 80f * cos(rad).toFloat(), tip.y + 80f * sin(rad).toFloat())
        val shape = recognizer.recognize(path(p(0f, 0f), tip, legA, tip, legB))
        assertThat(shape?.kind).isEqualTo(ShapeKind.ARROW)
        assertThat(shape!!.points[1].x).isWithin(8f).of(400f)
        assertThat(shape.arrowHeadUnits).isNotNull()
    }

    @Test
    fun fastBowedAsymmetricArrowIsDetected() {
        // Bowed shaft + asymmetric V-head drawn in one rapid stroke
        val pts = path(
            p(0f, 0f),
            p(160f, -18f),
            p(320f, 3f),
            p(255f, -45f),
            p(318f, 4f),
            p(235f, 65f),
        )
        val shape = recognizer.recognize(pts)
        assertThat(shape?.kind).isEqualTo(ShapeKind.ARROW)
        assertThat(shape!!.points[1].x).isWithin(12f).of(320f)
    }

    @Test
    fun loopedTriangularHeadArrowIsDetected() {
        // Shaft -> upper barb -> across to lower barb -> back near tip
        val pts = path(
            p(50f, 300f),
            p(420f, 300f),
            p(350f, 240f),
            p(360f, 355f),
            p(418f, 304f),
        )
        val shape = recognizer.recognize(pts)
        assertThat(shape?.kind).isEqualTo(ShapeKind.ARROW)
    }

    @Test
    fun oneSidedHarpoonHookArrowIsDetected() {
        // Fast single-stroke harpoon/hook arrow (shaft + one backward barb)
        val pts = path(
            p(100f, 200f),
            p(450f, 200f),
            p(375f, 150f),
        )
        val shape = recognizer.recognize(pts)
        assertThat(shape?.kind).isEqualTo(ShapeKind.ARROW)
        assertThat(shape!!.points[1].x).isWithin(8f).of(450f)
    }

    @Test
    fun rightAngleLCornerIsNotMisclassifiedAsArrow() {
        // 90-degree corner (not an acute backward hook) must not become an arrow
        val pts = path(
            p(100f, 100f),
            p(400f, 100f),
            p(400f, 300f),
        )
        val shape = recognizer.recognize(pts)
        assertThat(shape?.kind).isNotEqualTo(ShapeKind.ARROW)
    }

    // ---- Circle / Ellipse ----

    @Test
    fun roundLoopIsCircle() {
        val shape = recognizer.recognize(ellipsePath(500f, 500f, 200f, 200f))
        assertThat(shape?.kind).isEqualTo(ShapeKind.CIRCLE)
        val c = shape!!.points[0]
        assertThat(c.x).isWithin(5f).of(500f)
        assertThat(c.y).isWithin(5f).of(500f)
        val radius = hypot((shape.points[1].x - c.x).toDouble(), (shape.points[1].y - c.y).toDouble()).toFloat()
        assertThat(radius).isWithin(8f).of(200f)
    }

    @Test
    fun elongatedLoopIsEllipse() {
        val shape = recognizer.recognize(ellipsePath(500f, 500f, 200f, 100f))
        assertThat(shape?.kind).isEqualTo(ShapeKind.ELLIPSE)
        val c = shape!!.points[0]
        val ra = hypot((shape.points[1].x - c.x).toDouble(), (shape.points[1].y - c.y).toDouble()).toFloat()
        val rb = hypot((shape.points[2].x - c.x).toDouble(), (shape.points[2].y - c.y).toDouble()).toFloat()
        assertThat(ra).isWithin(8f).of(200f)
        assertThat(rb).isWithin(8f).of(100f)
    }

    // ---- Rectangle ----

    @Test
    fun cornersPathIsAxisAlignedRectangle() {
        val shape = recognizer.recognize(path(p(0f, 0f), p(300f, 3f), p(298f, 200f), p(0f, 201f), p(0f, 0f)))
        assertThat(shape?.kind).isEqualTo(ShapeKind.RECTANGLE)
        val xs = shape!!.points.map { it.x }
        val ys = shape.points.map { it.y }
        assertThat(xs.min()).isWithin(6f).of(0f)
        assertThat(xs.max()).isWithin(6f).of(300f)
        assertThat(ys.min()).isWithin(6f).of(0f)
        assertThat(ys.max()).isWithin(6f).of(200f)
        assertThat(ShapeGeometry.rotationDeg(ShapeKind.RECTANGLE, shape.points)).isWithin(0.01f).of(0f)
    }

    @Test
    fun rectangleStartedMidEdgeIsStillRectangle() {
        val shape = recognizer.recognize(path(p(150f, 0f), p(300f, 0f), p(300f, 200f), p(0f, 200f), p(0f, 0f), p(150f, 0f)))
        assertThat(shape?.kind).isEqualTo(ShapeKind.RECTANGLE)
    }

    @Test
    fun rotatedRectangleKeepsRotation() {
        val base = path(p(0f, 0f), p(300f, 0f), p(300f, 200f), p(0f, 200f), p(0f, 0f))
        val shape = recognizer.recognize(rotate(base, 20.0, 150f, 100f))
        assertThat(shape?.kind).isEqualTo(ShapeKind.RECTANGLE)
        val rot = ShapeGeometry.rotationDeg(ShapeKind.RECTANGLE, shape!!.points)
        assertThat(abs(rot - 20f)).isLessThan(2f)
    }

    @Test
    fun nearlySquareBecomesExactSquare() {
        val shape = recognizer.recognize(path(p(0f, 0f), p(250f, 0f), p(250f, 242f), p(0f, 242f), p(0f, 0f)))
        assertThat(shape?.kind).isEqualTo(ShapeKind.RECTANGLE)
        val pts = shape!!.points
        val w = hypot((pts[1].x - pts[0].x).toDouble(), (pts[1].y - pts[0].y).toDouble())
        val h = hypot((pts[3].x - pts[0].x).toDouble(), (pts[3].y - pts[0].y).toDouble())
        assertThat(w).isWithin(0.5).of(h)
    }

    @Test
    fun fastRoundedCornerRectangleSnapsToExactNinetyDegrees() {
        // Fast hand-drawn rectangle with bevelled/rounded corners (8 vertices)
        val pts = path(
            p(25f, 0f),
            p(275f, 0f),
            p(300f, 25f),
            p(300f, 175f),
            p(275f, 200f),
            p(25f, 200f),
            p(0f, 175f),
            p(0f, 25f),
            p(25f, 0f),
        )
        val shape = recognizer.recognize(pts)
        assertThat(shape?.kind).isEqualTo(ShapeKind.RECTANGLE)
    }

    @Test
    fun fastRectangleWithOpenGapAndOvershootSnapsCleanly() {
        // Open gap at closure + overshoot tail past start corner
        val openGap = recognizer.recognize(
            path(p(0f, 0f), p(320f, 4f), p(315f, 210f), p(5f, 205f), p(8f, 35f)),
        )
        assertThat(openGap?.kind).isEqualTo(ShapeKind.RECTANGLE)

        val overshoot = recognizer.recognize(
            path(p(0f, 0f), p(300f, 0f), p(300f, 200f), p(0f, 200f), p(0f, 0f), p(90f, 2f)),
        )
        assertThat(overshoot?.kind).isEqualTo(ShapeKind.RECTANGLE)
    }

    @Test
    fun skewedFourSidedRectangleWithSeventyToOneTenAnglesSnapsToRectangle() {
        val shape = recognizer.recognize(
            path(p(0f, 0f), p(320f, 10f), p(290f, 220f), p(15f, 215f), p(0f, 0f)),
        )
        assertThat(shape?.kind).isEqualTo(ShapeKind.RECTANGLE)
    }

    @Test
    fun nearSquareWithinFifteenPercentSnapsToExactSquare() {
        val shape = recognizer.recognize(
            path(p(0f, 0f), p(260f, 0f), p(260f, 230f), p(0f, 230f), p(0f, 0f)),
        )
        assertThat(shape?.kind).isEqualTo(ShapeKind.RECTANGLE)
        val pts = shape!!.points
        val w = hypot((pts[1].x - pts[0].x).toDouble(), (pts[1].y - pts[0].y).toDouble())
        val h = hypot((pts[3].x - pts[0].x).toDouble(), (pts[3].y - pts[0].y).toDouble())
        assertThat(w).isWithin(0.5).of(h)
    }

    // ---- Triangle ----

    @Test
    fun generalTriangleIsTriangle() {
        val shape = recognizer.recognize(path(p(0f, 200f), p(150f, 0f), p(300f, 200f), p(0f, 200f)))
        assertThat(shape?.kind).isEqualTo(ShapeKind.TRIANGLE)
        assertThat(shape!!.points).hasSize(3)
    }

    @Test
    fun nearRightTriangleSnapsToExactNinetyDegrees() {
        val shape = recognizer.recognize(path(p(0f, 0f), p(300f, 12f), p(10f, 200f), p(0f, 0f)))
        assertThat(shape?.kind).isEqualTo(ShapeKind.TRIANGLE)
        val (c, a, b) = shape!!.points
        val dot = (a.x - c.x) * (b.x - c.x) + (a.y - c.y) * (b.y - c.y)
        assertThat(dot).isWithin(0.05f).of(0f)
    }

    // ---- Negatives ----

    @Test
    fun zigzagAndTinyMarksAreNotShapes() {
        val zig = List(60) { Point2D(it * 5f, if ((it / 6) % 2 == 0) 0f else 60f) }
        assertThat(recognizer.recognize(zig)).isNull()
        assertThat(recognizer.recognize(listOf(p(0f, 0f), p(5f, 5f), p(8f, 2f), p(1f, 1f)))).isNull()
    }

    // ---- Hold dwell ----

    @Test
    fun dwellFiresOnceAfterHoldWindow() {
        val t = HoldDwellTracker(radiusPx = 10f, holdMs = 400L)
        t.start(100f, 100f, 0L)
        t.move(103f, 101f, 200L)
        assertThat(t.poll(399L)).isFalse()
        assertThat(t.poll(400L)).isTrue()
        assertThat(t.poll(800L)).isFalse()
    }

    @Test
    fun movementBeyondRadiusRestartsDwell() {
        val t = HoldDwellTracker(radiusPx = 10f, holdMs = 400L)
        t.start(0f, 0f, 0L)
        t.move(50f, 0f, 300L)
        assertThat(t.poll(500L)).isFalse()
        assertThat(t.poll(700L)).isTrue()
    }

    // ---- Editing ----

    @Test
    fun rectangleCornerDragKeepsOppositeCornerFixed() {
        val rect = ShapeState(ShapeKind.RECTANGLE, ShapeGeometry.rectangleCorners(p(150f, 100f), 1f, 0f, 150f, 100f))
        val opposite = rect.points[0]
        val edited = ShapeEditor.dragHandle(rect, 2, p(400f, 300f))
        assertThat(edited.points[0].x).isWithin(1e-3f).of(opposite.x)
        assertThat(edited.points[0].y).isWithin(1e-3f).of(opposite.y)
        assertThat(edited.points[2].x).isWithin(1e-3f).of(400f)
        assertThat(edited.points[2].y).isWithin(1e-3f).of(300f)
    }

    @Test
    fun circleSideHandleTurnsIntoEllipse() {
        val circle = ShapeState(ShapeKind.CIRCLE, listOf(p(0f, 0f), p(100f, 0f), p(0f, 100f)))
        val edited = ShapeEditor.dragHandle(circle, 2, p(0f, 60f))
        assertThat(edited.kind).isEqualTo(ShapeKind.ELLIPSE)
        assertThat(edited.points[2].y).isWithin(1e-3f).of(60f)
        val radiusEdit = ShapeEditor.dragHandle(circle, 1, p(150f, 0f))
        assertThat(radiusEdit.kind).isEqualTo(ShapeKind.CIRCLE)
        assertThat(radiusEdit.points[2].y).isWithin(1e-3f).of(150f)
    }

    @Test
    fun lineEndpointDragSnapsToFifteenDegreeStepsWithinTwoDegrees() {
        val line = ShapeState(ShapeKind.LINE, listOf(p(0f, 0f), p(100f, 0f)))
        val snapped = ShapeEditor.dragHandle(line, 1, p(100f, 2f))
        assertThat(snapped.points[1].y).isWithin(1e-3f).of(0f)
        val free = ShapeEditor.dragHandle(line, 1, p(100f, 10f))
        assertThat(free.points[1].y).isWithin(1e-3f).of(10f)
    }

    @Test
    fun translateMovesAllControlPoints() {
        val moved = ShapeEditor.translate(ShapeState(ShapeKind.TRIANGLE, listOf(p(0f, 0f), p(10f, 0f), p(0f, 10f))), 5f, -5f)
        assertThat(moved.points[2]).isEqualTo(p(5f, 5f))
    }
}
