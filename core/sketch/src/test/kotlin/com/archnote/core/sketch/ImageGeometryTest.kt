package com.archnote.core.sketch

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.hypot

class ImageGeometryTest {

    @Test
    fun rotatedBoundsAndHitTestMatchRotatedFrame() {
        val frame = ImageFrame(x = 200f, y = 300f, width = 400f, height = 200f, rotationDeg = 30f)
        val corners = ImageGeometry.cornersWorld(frame)
        assertThat(corners).hasSize(4)

        val bounds = ImageGeometry.worldBounds(frame)
        assertThat(bounds.width).isGreaterThan(400f)
        assertThat(bounds.height).isGreaterThan(200f)

        // Center is always inside; far point is outside
        assertThat(ImageGeometry.hitTestWorld(frame, Point2D(400f, 400f))).isTrue()
        assertThat(ImageGeometry.hitTestWorld(frame, Point2D(50f, 50f))).isFalse()
    }

    @Test
    fun cornerResizePreservesAspectRatioAndPinsOppositeCornerAtAnyAngle() {
        val frame = ImageFrame(x = 100f, y = 100f, width = 400f, height = 200f, rotationDeg = 25f)
        val beforeCorners = ImageGeometry.cornersWorld(frame)
        val pinnedTopLeft = beforeCorners[0]

        // Drag BR corner (index 2) outward
        val resized = ImageGeometry.resizeByCorner(frame, cornerIndex = 2, targetWorld = Point2D(900f, 700f))
        assertThat(resized.width / resized.height).isWithin(0.01f).of(2.0f)

        val afterCorners = ImageGeometry.cornersWorld(resized)
        val oppDist = hypot(
            (afterCorners[0].x - pinnedTopLeft.x).toDouble(),
            (afterCorners[0].y - pinnedTopLeft.y).toDouble(),
        )
        assertThat(oppDist).isLessThan(0.5)
    }

    @Test
    fun nonDestructiveCropAndResetRoundTripRestoreOriginalFrame() {
        val original = ImageFrame(x = 100f, y = 200f, width = 800f, height = 600f, rotationDeg = 15f)
        val crop = ImageGeometry.normalizeCropRect(0.25f, 0.2f, 0.75f, 0.7f)

        val (croppedFrame, appliedCrop) = ImageGeometry.applyCropAdjustingFrame(original, ImageCrop(), crop)
        assertThat(croppedFrame.width).isWithin(0.5f).of(400f)
        assertThat(croppedFrame.height).isWithin(0.5f).of(300f)

        val (restored, resetCrop) = ImageGeometry.applyCropAdjustingFrame(croppedFrame, appliedCrop, ImageCrop())
        assertThat(resetCrop.isFullImage).isTrue()
        assertThat(restored.x).isWithin(1f).of(original.x)
        assertThat(restored.y).isWithin(1f).of(original.y)
        assertThat(restored.width).isWithin(1f).of(original.width)
        assertThat(restored.height).isWithin(1f).of(original.height)
    }

    @Test
    fun freehandPolygonSimplifiesAndRejectsDegenerateLoops() {
        val degenerate = listOf(Point2D(0.1f, 0.1f), Point2D(0.2f, 0.2f))
        assertThat(ImageGeometry.simplifyAndNormalizeFreehandPolygon(degenerate)).isNull()

        val loop = List(60) { i ->
            val a = 2.0 * Math.PI * i / 60
            Point2D(0.5f + 0.35f * kotlin.math.cos(a).toFloat(), 0.5f + 0.30f * kotlin.math.sin(a).toFloat())
        }
        val simplified = ImageGeometry.simplifyAndNormalizeFreehandPolygon(loop)
        assertThat(simplified).isNotNull()
        assertThat(simplified!!.size).isAtLeast(6)
        assertThat(simplified.size).isLessThan(60)
    }
}
