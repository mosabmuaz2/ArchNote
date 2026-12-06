package com.archnote.core.sketch

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class StrokeStabilizerTest {

    @Test
    fun zeroPercentReturnsInputUnchanged() {
        val pts = List(12) { i ->
            TimedPoint2D(
                x = i * 5f,
                y = (i % 2) * 3f,
                elapsedTimeMillis = i * 4L,
                pressure = 0.5f,
            )
        }
        val out = StrokeStabilizer.stabilize(pts, stabilizationPercent = 0)
        assertThat(out).isEqualTo(pts)
    }

    @Test
    fun endpointsAreStrictlyPinned() {
        val pts = List(30) { i ->
            val jitter = if (i % 2 == 0) 2.5f else -2.5f
            TimedPoint2D(
                x = i * 4f,
                y = 20f + jitter,
                elapsedTimeMillis = i * 4L,
                pressure = 0.2f + 0.6f * (i / 29f),
            )
        }
        val out = StrokeStabilizer.stabilize(pts, stabilizationPercent = 60)
        assertThat(out.first()).isEqualTo(pts.first())
        assertThat(out.last()).isEqualTo(pts.last())
    }

    @Test
    fun attenuatesMicroJitterOnCursiveLoopWithNearZeroPhaseLag() {
        val clean = ArrayList<TimedPoint2D>(80)
        val jittered = ArrayList<TimedPoint2D>(80)
        for (i in 0 until 80) {
            val t = i / 79f
            val angle = t * 2.0 * PI
            val cx = 100f + 40f * cos(angle).toFloat()
            val cy = 100f + 60f * sin(angle).toFloat()
            val jx = if (i in 1..78) ((i % 2) * 2 - 1) * 2.2f else 0f
            val jy = if (i in 1..78) (((i + 1) % 2) * 2 - 1) * 2.2f else 0f
            clean.add(TimedPoint2D(cx, cy, i * 4L, pressure = 0.6f))
            jittered.add(TimedPoint2D(cx + jx, cy + jy, i * 4L, pressure = 0.6f))
        }

        val stab35 = StrokeStabilizer.stabilize(jittered, 35)
        val stab80 = StrokeStabilizer.stabilize(jittered, 80)

        fun rmsError(a: List<TimedPoint2D>, b: List<TimedPoint2D>): Double {
            var sumSq = 0.0
            for (i in a.indices) {
                val d = hypot((a[i].x - b[i].x).toDouble(), (a[i].y - b[i].y).toDouble())
                sumSq += d * d
            }
            return kotlin.math.sqrt(sumSq / a.size)
        }

        val rawErr = rmsError(jittered, clean)
        val err35 = rmsError(stab35, clean)
        val err80 = rmsError(stab80, clean)

        assertThat(err35).isLessThan(rawErr * 0.75)
        assertThat(err80).isLessThan(err35)

        // Zero-phase bidirectional averaging preserves centroid without lag drift
        val rawCx = clean.map { it.x }.average()
        val stabCx = stab35.map { it.x }.average()
        assertThat(kotlin.math.abs(stabCx - rawCx)).isLessThan(0.5)
    }

    @Test
    fun sharpCheckmarkCornerIsPreserved() {
        val pts = ArrayList<TimedPoint2D>()
        var t = 0L
        // Downstroke (0,0) -> (30,40)
        for (i in 0..10) {
            val f = i / 10f
            pts.add(TimedPoint2D(30f * f, 40f * f, t, pressure = 0.7f))
            t += 4L
        }
        val cornerIndex = pts.lastIndex
        // Upstroke (30,40) -> (90,-30)
        for (i in 1..15) {
            val f = i / 15f
            pts.add(TimedPoint2D(30f + 60f * f, 40f - 70f * f, t, pressure = 0.4f))
            t += 4L
        }

        val out = StrokeStabilizer.stabilize(pts, stabilizationPercent = 50)
        val rawCorner = pts[cornerIndex]
        val outCorner = out[cornerIndex]
        val cornerDrift = hypot((outCorner.x - rawCorner.x).toDouble(), (outCorner.y - rawCorner.y).toDouble())
        assertThat(cornerDrift).isLessThan(3.0)
    }

    @Test
    fun interiorPressureJitterDampedWhileEntryAndExitTailsPreserved() {
        val pts = List(16) { i ->
            val p = when {
                i < 2 -> 0.12f
                i > 13 -> 0.08f
                i % 2 == 0 -> 0.85f
                else -> 0.35f
            }
            TimedPoint2D(i * 5f, 10f, i * 4L, pressure = p)
        }
        val out = StrokeStabilizer.stabilize(pts, stabilizationPercent = 60)
        // Entry & exit taper samples untouched
        assertThat(out[0].pressure).isWithin(1e-5f).of(0.12f)
        assertThat(out[1].pressure).isWithin(1e-5f).of(0.12f)
        assertThat(out[14].pressure).isWithin(1e-5f).of(0.08f)
        assertThat(out[15].pressure).isWithin(1e-5f).of(0.08f)
        // Interior spike at index 6 (0.85 surrounded by 0.35) is damped
        assertThat(out[6].pressure).isLessThan(0.75f)
    }
}
