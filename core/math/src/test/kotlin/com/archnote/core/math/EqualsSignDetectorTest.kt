package com.archnote.core.math

import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EqualsSignDetectorTest {

    private fun bar(
        id: String,
        x1: Float,
        x2: Float,
        y: Float,
        createdAtMs: Long,
    ): MathStrokeGeometry {
        val pts = listOf(Point2D(x1, y), Point2D((x1 + x2) * 0.5f, y + 1f), Point2D(x2, y))
        return MathStrokeGeometry(
            id = id,
            points = pts,
            bounds = Rect2D(minOf(x1, x2), y - 2f, maxOf(x1, x2), y + 2f),
            createdAtMs = createdAtMs,
        )
    }

    private fun digitStroke(
        id: String,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        createdAtMs: Long,
    ): MathStrokeGeometry = MathStrokeGeometry(
        id = id,
        points = listOf(Point2D(left, top), Point2D(right, bottom)),
        bounds = Rect2D(left, top, right, bottom),
        createdAtMs = createdAtMs,
    )

    @Test
    fun detectsTrailingEqualsAndGroupsSameHorizontalLineOnly() {
        val strokes = listOf(
            // Earlier line above — should NOT be grouped
            digitStroke("above_1", 200f, 100f, 240f, 170f, 1000L),
            digitStroke("above_2", 260f, 100f, 300f, 170f, 1200L),
            // Far-left unrelated column on same Y — separated by huge horizontal gap
            digitStroke("far_left", 50f, 300f, 90f, 380f, 1400L),
            // Target expression: "1 + 5 ="
            digitStroke("expr_1", 400f, 300f, 430f, 380f, 2000L),
            digitStroke("expr_plus_h", 460f, 338f, 505f, 342f, 2200L),
            digitStroke("expr_plus_v", 480f, 315f, 485f, 365f, 2300L),
            digitStroke("expr_5", 535f, 300f, 575f, 380f, 2500L),
            bar("eq_top", 610f, 670f, 326f, 2700L),
            bar("eq_bot", 610f, 670f, 354f, 2900L),
        )

        val detected = EqualsSignDetector.detectTrailingEquals(strokes)
        assertThat(detected).isNotNull()
        assertThat(detected!!.equalsStrokeIds).containsExactly("eq_top", "eq_bot").inOrder()
        assertThat(detected.expressionStrokeIds).containsExactly(
            "expr_1",
            "expr_plus_h",
            "expr_plus_v",
            "expr_5",
        ).inOrder()
    }

    @Test
    fun rejectsNonEqualsPairs() {
        val vertical = MathStrokeGeometry(
            id = "v",
            points = listOf(Point2D(500f, 200f), Point2D(500f, 280f)),
            bounds = Rect2D(498f, 200f, 502f, 280f),
            createdAtMs = 2000L,
        )
        val expr = digitStroke("expr", 400f, 200f, 440f, 280f, 1000L)
        val h1 = bar("h1", 500f, 560f, 230f, 1500L)
        val h2TooFarY = bar("h2_far", 500f, 560f, 400f, 1700L)
        val h2NoXOverlap = bar("h2_nox", 650f, 710f, 255f, 1700L)

        assertThat(EqualsSignDetector.detectTrailingEquals(listOf(expr, h1, vertical))).isNull()
        assertThat(EqualsSignDetector.detectTrailingEquals(listOf(expr, h1, h2TooFarY))).isNull()
        assertThat(EqualsSignDetector.detectTrailingEquals(listOf(expr, h1, h2NoXOverlap))).isNull()
    }

    @Test
    fun preparesLassoSelectionWithAndWithoutTrailingEquals() {
        val withEquals = listOf(
            digitStroke("a", 200f, 300f, 240f, 380f, 1000L),
            digitStroke("plus", 260f, 320f, 290f, 360f, 1100L),
            digitStroke("b", 310f, 300f, 350f, 380f, 1200L),
            bar("eq1", 380f, 440f, 326f, 1300L),
            bar("eq2", 380f, 440f, 354f, 1400L),
        )
        val prepWithEq = EqualsSignDetector.prepareLassoSelection(withEquals)!!
        assertThat(prepWithEq.trailingEqualsIds).containsExactly("eq1", "eq2")
        assertThat(prepWithEq.expressionStrokeIds).containsExactly("a", "plus", "b").inOrder()

        val withoutEquals = withEquals.take(3)
        val prepNoEq = EqualsSignDetector.prepareLassoSelection(withoutEquals)!!
        assertThat(prepNoEq.trailingEqualsIds).isEmpty()
        assertThat(prepNoEq.expressionStrokeIds).containsExactly("a", "plus", "b").inOrder()
    }

    @Test
    fun findsInlineAssignmentLinesAboveCurrentExpression() {
        val strokes = listOf(
            // Line 1 (y = 140): F = 100
            digitStroke("f_char", 120f, 100f, 160f, 180f, 1000L),
            bar("eq1_top", 190f, 240f, 130f, 1100L),
            bar("eq1_bot", 190f, 240f, 152f, 1200L),
            digitStroke("val_100", 270f, 100f, 350f, 180f, 1300L),
            // Line 2 (y = 340): F * cos(30) =
            digitStroke("f2", 120f, 300f, 160f, 380f, 2000L),
            digitStroke("cos30", 190f, 300f, 320f, 380f, 2100L),
            bar("eq2_top", 360f, 410f, 330f, 2200L),
            bar("eq2_bot", 360f, 410f, 352f, 2300L),
        )

        val lines = EqualsSignDetector.findInlineAssignmentLinesAbove(
            strokesInOrder = strokes,
            aboveY = 330f,
            excludeStrokeIds = setOf("f2", "cos30", "eq2_top", "eq2_bot"),
        )
        assertThat(lines).hasSize(1)
        assertThat(lines.first().lineStrokeIds)
            .containsExactly("f_char", "eq1_top", "eq1_bot", "val_100")
            .inOrder()
    }
}
