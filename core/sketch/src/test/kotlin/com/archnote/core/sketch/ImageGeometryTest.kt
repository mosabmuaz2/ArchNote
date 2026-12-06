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

    @Test
    fun rotationIsMonotonicWithoutOscillationAndPreservesExactAspectRatio() {
        val original = ImageFrame(x = 200f, y = 300f, width = 640f, height = 360f, rotationDeg = 0f)
        val originalAspect = original.width / original.height
        val center = ImageGeometry.center(original)

        // Grab handle at top (270° in screen-space atan2)
        val startAngle = ImageGeometry.computePointerAngleDeg(center, Point2D(center.x, center.y - 260f))!!

        val testOffsets = listOf(0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f, 360f)
        for (targetDeg in testOffsets) {
            val rad = Math.toRadians((startAngle + targetDeg).toDouble())
            val ptr = Point2D(
                center.x + 260f * kotlin.math.cos(rad).toFloat(),
                center.y + 260f * kotlin.math.sin(rad).toFloat(),
            )
            val curAngle = ImageGeometry.computePointerAngleDeg(center, ptr)!!
            val (rotated, snap) = ImageGeometry.rotateFrame(original, startAngle, curAngle)

            assertThat(rotated.x).isEqualTo(original.x)
            assertThat(rotated.y).isEqualTo(original.y)
            assertThat(rotated.width).isEqualTo(original.width)
            assertThat(rotated.height).isEqualTo(original.height)
            assertThat(rotated.width / rotated.height).isWithin(1e-5f).of(originalAspect)
            assertThat(snap.isSnapped).isTrue()
        }

        // Magnetic ±3° snap window around 45°: snaps at 43° and 47°, unsnaps at 49° and 51°
        for ((offsetDeg, expectSnap) in listOf(43f to true, 47f to true, 49f to false, 51f to false)) {
            val rad = Math.toRadians((startAngle + offsetDeg).toDouble())
            val ptr = Point2D(
                center.x + 260f * kotlin.math.cos(rad).toFloat(),
                center.y + 260f * kotlin.math.sin(rad).toFloat(),
            )
            val curAngle = ImageGeometry.computePointerAngleDeg(center, ptr)!!
            val (rotated, snap) = ImageGeometry.rotateFrame(original, startAngle, curAngle)
            assertThat(snap.isSnapped).isEqualTo(expectSnap)
            if (expectSnap) {
                assertThat(rotated.rotationDeg).isWithin(0.01f).of(45f)
            } else {
                assertThat(rotated.rotationDeg).isWithin(0.1f).of(offsetDeg)
            }
        }

        // Center deadzone returns null (no singularity jitter)
        assertThat(ImageGeometry.computePointerAngleDeg(center, Point2D(center.x + 4f, center.y - 3f))).isNull()
    }

    @Test
    fun freehandCropTrimsEmptyMarginsAndLocksNaturalBitmapAspectRatio() {
        val original = ImageFrame(x = 100f, y = 100f, width = 1000f, height = 500f, rotationDeg = 0f)
        val polygon = listOf(
            Point2D(0.2f, 0.2f),
            Point2D(0.7f, 0.2f),
            Point2D(0.7f, 0.8f),
            Point2D(0.2f, 0.8f),
        )
        // Intentionally pass un-trimmed [0, 0, 1, 1] box with freehand polygon
        val rawCrop = ImageCrop(left = 0f, top = 0f, right = 1f, bottom = 1f, freehandPolygon = polygon)
        val (croppedFrame, trimmedCrop) = ImageGeometry.applyCropAdjustingFrame(
            frame = original,
            oldCrop = ImageCrop(),
            newCrop = rawCrop,
            naturalBitmapWidthPx = 2000,
            naturalBitmapHeightPx = 1000,
        )
        assertThat(trimmedCrop.left).isWithin(0.001f).of(0.2f)
        assertThat(trimmedCrop.top).isWithin(0.001f).of(0.2f)
        assertThat(trimmedCrop.right).isWithin(0.001f).of(0.7f)
        assertThat(trimmedCrop.bottom).isWithin(0.001f).of(0.8f)
        assertThat(croppedFrame.width).isWithin(0.5f).of(500f)
        assertThat(croppedFrame.height).isWithin(0.5f).of(300f)

        val fit = ImageGeometry.fitDestRectPreservingAspect(
            srcRect = Rect2D(-400f, -200f, 400f, 600f),
            bitmapWidth = 2000,
            bitmapHeight = 1000,
        )
        assertThat(fit.width / fit.height).isWithin(0.001f).of(2.0f)
    }
}
