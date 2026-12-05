package com.archnote.core.sketch

import com.archnote.core.model.LineStyle
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class DashedStrokeGeometryTest {

    @Test
    fun verticalDashedStrokeProducesStrictlyVerticalDashesWithZeroHorizontalRungs() {
        val pts = listOf(Point2D(100f, 100f), Point2D(100f, 600f))
        val segments = DashedStrokeGeometry.computeDashSegments(
            points = pts,
            lineStyle = LineStyle.DASHED,
            strokeWidthUnits = 3.5f,
        )

        assertThat(segments.size).isAtLeast(6)
        for (seg in segments) {
            assertThat(seg.size).isAtLeast(2)
            val a = seg.first()
            val b = seg.last()
            // Zero horizontal rung artifact: dx == 0, dy > 0 along stroke tangent
            assertThat(abs(b.x - a.x)).isLessThan(1e-3f)
            assertThat(b.y - a.y).isGreaterThan(10f)
        }
    }

    @Test
    fun verticalDashDotAlternatesLongDashesAndShortDotsStrictlyVertically() {
        val pts = listOf(Point2D(250f, 100f), Point2D(250f, 800f))
        val segments = DashedStrokeGeometry.computeDashSegments(
            points = pts,
            lineStyle = LineStyle.DASH_DOT,
            strokeWidthUnits = 4.0f,
        )

        assertThat(segments.size).isAtLeast(6)
        val lengths = segments.map { seg ->
            val a = seg.first()
            val b = seg.last()
            assertThat(abs(b.x - a.x)).isLessThan(1e-3f)
            b.y - a.y
        }
        // Even indices are long dashes (~48 units), odd indices are short dots (~0.2 units)
        assertThat(lengths[0]).isGreaterThan(30f)
        assertThat(lengths[1]).isLessThan(2f)
        assertThat(lengths[2]).isGreaterThan(30f)
    }

    @Test
    fun diagonalStrokeDashesAlignAlongFortyFiveDegreeTangent() {
        val pts = listOf(Point2D(0f, 0f), Point2D(400f, 400f))
        val segments = DashedStrokeGeometry.computeDashSegments(
            points = pts,
            lineStyle = LineStyle.DASHED,
            strokeWidthUnits = 3.5f,
        )

        assertThat(segments.size).isAtLeast(5)
        for (seg in segments) {
            val a = seg.first()
            val b = seg.last()
            val dx = b.x - a.x
            val dy = b.y - a.y
            assertThat(dx).isGreaterThan(5f)
            assertThat(abs(dx - dy)).isLessThan(1e-3f)
        }
    }
}
