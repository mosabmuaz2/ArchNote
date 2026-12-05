package com.archnote.core.sketch

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SketchGeometryTest {

    @Test
    fun highlighterSnapsToHorizontalWithin3Degrees() {
        val start = Point2D(100f, 200f)
        // ~1.7 degrees slope (dy=3, dx=100)
        val end = Point2D(200f, 203f)
        val (s, e) = SketchGeometry.straightenHighlighterEndpoints(start, end)
        assertThat(s).isEqualTo(start)
        assertThat(e.x).isWithin(0.01f).of(200f)
        assertThat(e.y).isWithin(0.01f).of(200f)
    }

    @Test
    fun highlighterPreservesDiagonalBeyond3Degrees() {
        val start = Point2D(100f, 200f)
        val end = Point2D(200f, 240f) // ~21.8 degrees
        val (_, e) = SketchGeometry.straightenHighlighterEndpoints(start, end)
        assertThat(e.y).isWithin(0.01f).of(240f)
    }

    @Test
    fun lassoSelectsStrokeWithAtLeast60PercentPointsInside() {
        val square = listOf(
            Point2D(0f, 0f),
            Point2D(100f, 0f),
            Point2D(100f, 100f),
            Point2D(0f, 100f),
        )
        val mostlyInside = listOf(
            Point2D(20f, 50f),
            Point2D(40f, 50f),
            Point2D(60f, 50f),
            Point2D(80f, 50f),
            Point2D(150f, 50f),
        ) // 80% inside
        val mostlyOutside = listOf(
            Point2D(20f, 50f),
            Point2D(120f, 50f),
            Point2D(140f, 50f),
            Point2D(160f, 50f),
            Point2D(180f, 50f),
        ) // 20% inside

        assertThat(SketchGeometry.isStrokeSelectedByLasso(mostlyInside, square)).isTrue()
        assertThat(SketchGeometry.isStrokeSelectedByLasso(mostlyOutside, square)).isFalse()
    }

    @Test
    fun lassoTranslationUpdatesPointsAndBoundingBox() {
        val original = listOf(
            Point2D(100f, 150f),
            Point2D(220f, 260f),
            Point2D(340f, 190f),
        )
        val originalBounds = requireNotNull(SketchGeometry.boundsOf(original))
        assertThat(originalBounds).isEqualTo(Rect2D(100f, 150f, 340f, 260f))

        val moved = SketchGeometry.translatePoints(original, dx = 125.5f, dy = -40.25f)
        val movedBounds = requireNotNull(SketchGeometry.boundsOf(moved))

        assertThat(moved[0].x).isWithin(0.001f).of(225.5f)
        assertThat(moved[0].y).isWithin(0.001f).of(109.75f)
        assertThat(movedBounds.left).isWithin(0.001f).of(225.5f)
        assertThat(movedBounds.top).isWithin(0.001f).of(109.75f)
        assertThat(movedBounds.right).isWithin(0.001f).of(465.5f)
        assertThat(movedBounds.bottom).isWithin(0.001f).of(219.75f)
    }
}
