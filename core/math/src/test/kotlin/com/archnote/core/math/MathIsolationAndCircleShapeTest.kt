package com.archnote.core.math

import com.archnote.core.model.ShapeKind
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.ShapeRecognizer
import com.archnote.core.sketch.SketchGeometry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MathIsolationAndCircleShapeTest {

    private fun bar(
        id: String,
        x1: Float,
        x2: Float,
        y: Float,
        createdAtMs: Long,
    ): MathStrokeGeometry {
        val midX = (x1 + x2) * 0.5f
        val halfH = ((x2 - x1) * 0.04f).coerceAtLeast(0.5f)
        return MathStrokeGeometry(
            id = id,
            points = listOf(Point2D(x1, y), Point2D(midX, y + halfH * 0.3f), Point2D(x2, y)),
            bounds = Rect2D(minOf(x1, x2), y - halfH, maxOf(x1, x2), y + halfH),
            createdAtMs = createdAtMs,
        )
    }

    private fun digit(
        id: String,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        createdAtMs: Long,
    ): MathStrokeGeometry = MathStrokeGeometry(
        id = id,
        points = listOf(
            Point2D(left, top),
            Point2D((left + right) * 0.5f, (top + bottom) * 0.5f),
            Point2D(right, bottom),
        ),
        bounds = Rect2D(left, top, right, bottom),
        createdAtMs = createdAtMs,
    )

    @Test
    fun stackedEquationsProduceStrictlyDisjointStrokeClusters() {
        // Equation 1 centered at y = 200 (8 mm tall digits -> y = 160..240): "1 + 2 + 3 ="
        val eq1Strokes = listOf(
            digit("eq1_1", 100f, 160f, 130f, 240f, 1000L),
            bar("eq1_p1h", 155f, 195f, 200f, 1100L),
            digit("eq1_p1v", 173f, 178f, 177f, 222f, 1150L),
            digit("eq1_2", 220f, 160f, 260f, 240f, 1200L),
            bar("eq1_p2h", 285f, 325f, 200f, 1300L),
            digit("eq1_p2v", 303f, 178f, 307f, 222f, 1350L),
            digit("eq1_3", 350f, 160f, 390f, 240f, 1400L),
            bar("eq1_eq_top", 420f, 475f, 188f, 1500L),
            bar("eq1_eq_bot", 420f, 475f, 212f, 1600L),
        )

        val detected1 = EqualsSignDetector.detectTrailingEquals(eq1Strokes)
        assertThat(detected1).isNotNull()
        assertThat(detected1!!.expressionStrokeIds).containsExactly(
            "eq1_1", "eq1_p1h", "eq1_p1v", "eq1_2", "eq1_p2h", "eq1_p2v", "eq1_3",
        ).inOrder()

        // Synthesized answer "6" for Equation 1 + registered link
        val eq1Answer = digit("eq1_ans_6", 505f, 160f, 545f, 240f, 2000L)
        val linkManager = MathEquationLinkManager()
        linkManager.registerLink(
            MathEquationLink(
                groupId = "grp_eq1",
                pageId = "page_1",
                equalsStrokeIds = detected1.equalsStrokeIds,
                expressionStrokeIds = detected1.expressionStrokeIds.toSet(),
                answerStrokeIds = setOf(eq1Answer.id),
                equalsBounds = detected1.equalsBounds,
                expressionBounds = detected1.expressionBounds,
                lastEvaluatedExpression = "1+2+3",
                lastFormattedResult = "6",
            ),
        )

        // Equation 2 centered at y = 400 (8 mm tall digits -> y = 360..440): "4 + 5 ="
        val eq2Strokes = listOf(
            digit("eq2_4", 100f, 360f, 140f, 440f, 3000L),
            bar("eq2_ph", 165f, 205f, 400f, 3100L),
            digit("eq2_pv", 183f, 378f, 187f, 422f, 3150L),
            digit("eq2_5", 230f, 360f, 270f, 440f, 3200L),
            bar("eq2_eq_top", 300f, 355f, 388f, 3300L),
            bar("eq2_eq_bot", 300f, 355f, 412f, 3400L),
        )

        val allStrokes = eq1Strokes + eq1Answer + eq2Strokes

        // 1. Even WITHOUT solved-stroke exclusion, vertical corridor isolates Equation 2 cleanly
        val detected2Raw = EqualsSignDetector.detectTrailingEquals(allStrokes)
        assertThat(detected2Raw).isNotNull()
        assertThat(detected2Raw!!.expressionStrokeIds).containsExactly("eq2_4", "eq2_ph", "eq2_pv", "eq2_5").inOrder()
        assertThat(detected2Raw.expressionStrokeIds.toSet().intersect(detected1.expressionStrokeIds.toSet())).isEmpty()

        // 2. WITH solved-stroke exclusion, zero Equation 1 strokes or answers can ever leak
        val solvedIds = linkManager.solvedStrokeIdsForPage("page_1")
        val detected2Isolated = EqualsSignDetector.detectTrailingEquals(allStrokes, excludeStrokeIds = solvedIds)
        assertThat(detected2Isolated).isNotNull()
        assertThat(detected2Isolated!!.expressionStrokeIds).containsExactly("eq2_4", "eq2_ph", "eq2_pv", "eq2_5").inOrder()
        assertThat(detected2Isolated.expressionStrokeIds.toSet().intersect(solvedIds)).isEmpty()

        // 3. Writing Equation 2 below Equation 1 must NOT hijack Equation 1's link
        val hijacked = linkManager.findLinkEditedByNewStrokes(
            pageId = "page_1",
            newStrokes = listOf(eq2Strokes.first()),
            allStrokeIds = allStrokes.map { it.id }.toSet(),
        )
        assertThat(hijacked).isNull()
    }

    @Test
    fun tallVerticalSeparatorAndWideHorizontalDividerAreExcludedFromEquation() {
        // Tall vertical separator line (height = 120 mm = 1200 world units) right next to "4 + 5 ="
        val tallSeparator = MathStrokeGeometry(
            id = "sep_vertical_120mm",
            points = listOf(Point2D(280f, 100f), Point2D(282f, 700f), Point2D(280f, 1300f)),
            bounds = Rect2D(278f, 100f, 284f, 1300f),
            createdAtMs = 500L,
        )
        // Wide horizontal divider line (width = 120 mm = 1200 world units) passing through the same Y band
        val wideDivider = MathStrokeGeometry(
            id = "sep_horizontal_120mm",
            points = listOf(Point2D(50f, 430f), Point2D(650f, 432f), Point2D(1250f, 430f)),
            bounds = Rect2D(50f, 428f, 1250f, 434f),
            createdAtMs = 600L,
        )

        val equationStrokes = listOf(
            tallSeparator,
            wideDivider,
            digit("d4", 310f, 360f, 350f, 440f, 1000L),
            bar("plus_h", 375f, 415f, 400f, 1100L),
            digit("plus_v", 393f, 378f, 397f, 422f, 1150L),
            digit("d5", 440f, 360f, 480f, 440f, 1200L),
            bar("eq_top", 510f, 565f, 388f, 1300L),
            bar("eq_bot", 510f, 565f, 412f, 1400L),
        )

        val detected = EqualsSignDetector.detectTrailingEquals(equationStrokes)
        assertThat(detected).isNotNull()
        assertThat(detected!!.expressionStrokeIds).containsExactly("d4", "plus_h", "plus_v", "d5").inOrder()
        assertThat(detected.expressionStrokeIds).doesNotContain("sep_vertical_120mm")
        assertThat(detected.expressionStrokeIds).doesNotContain("sep_horizontal_120mm")
    }

    @Test
    fun scaleInvariantEqualsAndNormalizerHandleTiny3mmAndNormal12mmEquationsIdentically() {
        // Tiny zoomed-in equation: 3 mm tall (= 30 world units), '=' bar width 1.6 mm (= 16 world units)
        val tinyStrokes = listOf(
            digit("t_3", 100f, 200f, 115f, 230f, 1000L),
            bar("t_ph", 123f, 137f, 215f, 1100L),
            digit("t_pv", 129f, 208f, 131f, 222f, 1150L),
            digit("t_2", 145f, 200f, 160f, 230f, 1200L),
            bar("t_eq1", 170f, 186f, 211f, 1300L),
            bar("t_eq2", 170f, 186f, 219f, 1400L),
        )
        val tinyDetected = EqualsSignDetector.detectTrailingEquals(tinyStrokes)
        assertThat(tinyDetected).isNotNull()
        assertThat(tinyDetected!!.expressionStrokeIds).containsExactly("t_3", "t_ph", "t_pv", "t_2").inOrder()

        // Normal 12 mm tall equation (= 120 world units), exact 4x scale of tinyStrokes
        val normalStrokes = listOf(
            digit("n_3", 400f, 800f, 460f, 920f, 1000L),
            bar("n_ph", 492f, 548f, 860f, 1100L),
            digit("n_pv", 516f, 832f, 524f, 888f, 1150L),
            digit("n_2", 580f, 800f, 640f, 920f, 1200L),
            bar("n_eq1", 680f, 744f, 844f, 1300L),
            bar("n_eq2", 680f, 744f, 876f, 1400L),
        )
        val normalDetected = EqualsSignDetector.detectTrailingEquals(normalStrokes)
        assertThat(normalDetected).isNotNull()
        assertThat(normalDetected!!.expressionStrokeIds).containsExactly("n_3", "n_ph", "n_pv", "n_2").inOrder()

        // Normalize both expression clusters for ML Kit -> must produce identical ~120px height at (10f, 10f)
        fun toTimed(list: List<MathStrokeGeometry>): List<TimedInkStroke> = list.mapIndexed { idx, s ->
            TimedInkStroke(
                s.points.mapIndexed { pi, p ->
                    TimedInkPoint(p.x, p.y, idx * 100L + pi * 10L)
                },
            )
        }

        val tinyNorm = OfflineMathEngine.normalizeStrokesForMlKit(toTimed(tinyStrokes.take(4)))!!
        val normalNorm = OfflineMathEngine.normalizeStrokesForMlKit(toTimed(normalStrokes.take(4)))!!

        val tinyMinX = tinyNorm.strokes.flatMap { it.points }.minOf { it.x }
        val tinyMinY = tinyNorm.strokes.flatMap { it.points }.minOf { it.y }
        val tinyMaxX = tinyNorm.strokes.flatMap { it.points }.maxOf { it.x }
        val tinyMaxY = tinyNorm.strokes.flatMap { it.points }.maxOf { it.y }

        val normMinX = normalNorm.strokes.flatMap { it.points }.minOf { it.x }
        val normMinY = normalNorm.strokes.flatMap { it.points }.minOf { it.y }
        val normMaxX = normalNorm.strokes.flatMap { it.points }.maxOf { it.x }
        val normMaxY = normalNorm.strokes.flatMap { it.points }.maxOf { it.y }

        assertThat(tinyMinX).isWithin(0.01f).of(10f)
        assertThat(tinyMinY).isWithin(0.01f).of(10f)
        assertThat(tinyMaxY - tinyMinY).isWithin(0.5f).of(120f)
        assertThat(normMinX).isWithin(0.01f).of(10f)
        assertThat(normMinY).isWithin(0.01f).of(10f)
        assertThat(normMaxY - normMinY).isWithin(0.5f).of(120f)
        // Exact aspect ratio preserved across 4x zoom difference
        assertThat(tinyMaxX - tinyMinX).isWithin(0.5f).of(normMaxX - normMinX)
    }

    @Test
    fun handDrawnSmallAndWobblyCirclesAlwaysClassifyAsCircleNeverSquareWhileGenuineSquareClassifiesAsRectangle() {
        val recognizer = ShapeRecognizer()

        // 1. Small 15 mm diameter circles (radius = 75 world units) with 12, 20, and 40 sample points + hand wobble
        for (sampleCount in listOf(12, 20, 40)) {
            val wobblyCircle = List(sampleCount + 1) { i ->
                val t = 2.0 * PI * i / sampleCount
                val wobble = 1.0 + 0.06 * sin(3.0 * t) + 0.04 * cos(2.0 * t)
                val r = 75.0 * wobble
                Point2D(300f + (r * cos(t)).toFloat(), 300f + (r * sin(t)).toFloat())
            }
            val shape = recognizer.recognize(wobblyCircle)
            assertThat(shape).isNotNull()
            assertThat(shape!!.kind).isAnyOf(ShapeKind.CIRCLE, ShapeKind.ELLIPSE)
            assertThat(shape.kind).isNotEqualTo(ShapeKind.RECTANGLE)
        }

        // 2. Slightly flattened small oval (15 mm x 12 mm) with 24 samples -> Circle/Ellipse, NEVER Rectangle
        val smallOval = List(25) { i ->
            val t = 2.0 * PI * i / 24
            Point2D(400f + 75f * cos(t).toFloat(), 400f + 60f * sin(t).toFloat())
        }
        val ovalShape = recognizer.recognize(smallOval)
        assertThat(ovalShape).isNotNull()
        assertThat(ovalShape!!.kind).isAnyOf(ShapeKind.CIRCLE, ShapeKind.ELLIPSE)
        assertThat(ovalShape.kind).isNotEqualTo(ShapeKind.RECTANGLE)

        // 3. Tiny 6 mm TM pin-joint circle (diameter 60 units -> diag ~85 < 120 mm threshold) -> NEVER auto-snaps!
        val tinyHinge = List(25) { i ->
            val t = 2.0 * PI * i / 24
            Point2D(200f + 30f * cos(t).toFloat(), 200f + 30f * sin(t).toFloat())
        }
        assertThat(recognizer.recognize(tinyHinge)).isNull()

        // 4. Genuine 4-corner square (200 x 200 world units = 20 mm x 20 mm) -> still classifies cleanly as RECTANGLE
        val squarePts = ArrayList<Point2D>()
        val corners = listOf(
            Point2D(100f, 100f),
            Point2D(300f, 100f),
            Point2D(300f, 300f),
            Point2D(100f, 300f),
            Point2D(100f, 100f),
        )
        for (i in 1 until corners.size) {
            val seg = SketchGeometry.sampleLineSegment(corners[i - 1], corners[i], 5f)
            squarePts.addAll(if (i == 1) seg else seg.drop(1))
        }
        val squareShape = recognizer.recognize(squarePts)
        assertThat(squareShape).isNotNull()
        assertThat(squareShape!!.kind).isEqualTo(ShapeKind.RECTANGLE)
    }
}
