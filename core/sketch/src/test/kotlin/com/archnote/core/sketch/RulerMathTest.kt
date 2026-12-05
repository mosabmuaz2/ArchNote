package com.archnote.core.sketch

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RulerMathTest {

    @Test
    fun snapsAllCanonicalDraftingAnglesWithinWindow() {
        val canonicalAngles = listOf(0f, 15f, 30f, 45f, 60f, 90f, -30f, -45f, 135f, 180f)
        for (target in canonicalAngles) {
            val plusDelta = RulerMath.snapAngle(target + 1.8f)
            assertThat(plusDelta.isSnapped).isTrue()
            assertThat(plusDelta.angleDeg).isWithin(1e-3f).of(RulerMath.normalizeAngleDeg(target))

            val minusDelta = RulerMath.snapAngle(target - 1.9f)
            assertThat(minusDelta.isSnapped).isTrue()
            assertThat(minusDelta.angleDeg).isWithin(1e-3f).of(RulerMath.normalizeAngleDeg(target))
        }
    }

    @Test
    fun anglesOutsideMagneticWindowRemainUnsnapped() {
        val freeAngles = listOf(2.5f, 20f, 37.5f, -52f, 112f)
        for (raw in freeAngles) {
            val res = RulerMath.snapAngle(raw)
            assertThat(res.isSnapped).isFalse()
            assertThat(res.snappedTargetDeg).isNull()
            assertThat(res.angleDeg).isWithin(1e-3f).of(raw)
        }
    }

    @Test
    fun edgeCaptureDetectsTopAndBottomAndIgnoresMiddleOrFarAway() {
        val ruler = RulerState(
            visible = true,
            centerX = 1000f,
            centerY = 1000f,
            angleDeg = 0f,
            lengthUnits = 1800f,
            widthUnits = 280f, // halfWidth = 140
        )
        val tol = 60f

        // Near TOP edge (y = 860)
        assertThat(RulerMath.detectEdgeCapture(ruler, Point2D(1000f, 845f), tol)).isEqualTo(RulerEdge.TOP)
        assertThat(RulerMath.detectEdgeCapture(ruler, Point2D(1000f, 895f), tol)).isEqualTo(RulerEdge.TOP)

        // Near BOTTOM edge (y = 1140)
        assertThat(RulerMath.detectEdgeCapture(ruler, Point2D(1000f, 1175f), tol)).isEqualTo(RulerEdge.BOTTOM)

        // Center of ruler (140 units away from both edges > 60 tol) -> null
        assertThat(RulerMath.detectEdgeCapture(ruler, Point2D(1000f, 1000f), tol)).isNull()

        // Far outside ruler -> null
        assertThat(RulerMath.detectEdgeCapture(ruler, Point2D(1000f, 750f), tol)).isNull()

        // Beyond longitudinal span of ruler -> null
        assertThat(RulerMath.detectEdgeCapture(ruler, Point2D(2050f, 860f), tol)).isNull()
    }

    @Test
    fun edgeProjectionHasZeroPerpendicularDeviationAtAnyAngle() {
        val angles = listOf(0f, 15f, 30f, 45f, 60f, 90f, -37f, 128.4f)
        val probePoints = listOf(
            Point2D(820f, 910f),
            Point2D(1050f, 1485f),
            Point2D(1520f, 1210f),
            Point2D(400f, 1750f),
        )
        for (angle in angles) {
            val ruler = RulerState(visible = true, centerX = 1050f, centerY = 1485f, angleDeg = angle)
            for (edge in RulerEdge.entries) {
                for (pt in probePoints) {
                    val projected = RulerMath.projectOntoEdge(ruler, edge, pt)
                    val err = RulerMath.distanceToEdge(ruler, edge, projected)
                    assertThat(err).isLessThan(1e-3f)
                }
            }
        }
    }

    @Test
    fun twoFingerTransformTranslatesRotatesAndSnaps() {
        val ruler = RulerState(visible = true, centerX = 1000f, centerY = 1000f, angleDeg = 0f, isSnapped = true)
        val pivot = Point2D(1000f, 1000f)

        // Rotate +29.0° (within ±2° of 30°) and translate (+120, -40)
        val (snapped, raw) = RulerMath.transformByTwoFingers(
            ruler = ruler,
            rawAngleDeg = 0f,
            prevCentroidWorld = pivot,
            currCentroidWorld = Point2D(1120f, 960f),
            angleDeltaDeg = 29f,
        )
        assertThat(raw).isWithin(1e-3f).of(29f)
        assertThat(snapped.isSnapped).isTrue()
        assertThat(snapped.angleDeg).isWithin(1e-3f).of(30f)
        assertThat(snapped.centerX).isWithin(1e-3f).of(1120f)
        assertThat(snapped.centerY).isWithin(1e-3f).of(960f)

        // Continue rotating +8.5° -> raw becomes 37.5° -> cleanly leaves magnetic detent
        val (unsnapped, raw2) = RulerMath.transformByTwoFingers(
            ruler = snapped,
            rawAngleDeg = raw,
            prevCentroidWorld = Point2D(1120f, 960f),
            currCentroidWorld = Point2D(1120f, 960f),
            angleDeltaDeg = 8.5f,
        )
        assertThat(raw2).isWithin(1e-3f).of(37.5f)
        assertThat(unsnapped.isSnapped).isFalse()
        assertThat(unsnapped.angleDeg).isWithin(1e-3f).of(37.5f)
    }

    @Test
    fun formatsAngleAndLengthLabelsCleanly() {
        assertThat(RulerMath.formatAngleLabel(0f)).isEqualTo("0.0°")
        assertThat(RulerMath.formatAngleLabel(-30f)).isEqualTo("30.0°")
        assertThat(RulerMath.formatAngleLabel(180f)).isEqualTo("0.0°")
        assertThat(RulerMath.formatLengthLabel(425f)).isEqualTo("42.5 mm")
        assertThat(RulerMath.formatLengthLabel(1240f)).isEqualTo("12.40 cm")
    }
}
