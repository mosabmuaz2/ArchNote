package com.archnote.core.sketch

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ScribbleDetectorTest {
    private val detector = ScribbleDetector()

    /** Back-and-forth zigzag: [passes] horizontal sweeps of [width] units, [rise] units apart. */
    private fun zigzag(passes: Int, width: Float = 200f, rise: Float = 12f, step: Float = 5f): List<Point2D> {
        val pts = ArrayList<Point2D>()
        for (pass in 0 until passes) {
            val y0 = pass * rise
            val y1 = (pass + 1) * rise
            val n = (width / step).toInt()
            for (i in 0..n) {
                val t = i / n.toFloat()
                val x = if (pass % 2 == 0) width * t else width * (1f - t)
                pts.add(Point2D(x, y0 + (y1 - y0) * t))
            }
        }
        return pts
    }

    @Test
    fun denseZigzagIsScribble() {
        val result = detector.detect(zigzag(passes = 8))
        assertThat(result).isNotNull()
        assertThat(result!!.reversals).isAtLeast(3)
        assertThat(result.overlapDensity).isAtLeast(0.4f)
    }

    @Test
    fun noisyScribbleIsStillDetected() {
        val noisy = zigzag(passes = 9).mapIndexed { i, p ->
            Point2D(p.x + ((i * 7) % 5 - 2), p.y + ((i * 11) % 5 - 2))
        }
        assertThat(detector.detect(noisy)).isNotNull()
    }

    @Test
    fun straightLineIsNotScribble() {
        val line = List(60) { Point2D(it * 10f, it * 2f) }
        assertThat(detector.detect(line)).isNull()
    }

    @Test
    fun circleIsNotScribble() {
        val circle = List(121) {
            val a = 2.0 * PI * it / 120
            Point2D(300f + 150f * cos(a).toFloat(), 300f + 150f * sin(a).toFloat())
        }
        assertThat(detector.detect(circle)).isNull()
    }

    @Test
    fun pointedWLetterIsNotScribble() {
        val w = listOf(
            Point2D(0f, 0f), Point2D(40f, 60f), Point2D(80f, 0f), Point2D(120f, 60f), Point2D(160f, 0f),
        )
        val dense = PolylineMath.resample(w, 4f)
        assertThat(detector.detect(dense)).isNull()
    }

    @Test
    fun slowWaveHandwritingIsNotScribble() {
        val wave = List(200) {
            val x = it * 5f
            Point2D(x, 40f * sin(x / 40f))
        }
        assertThat(detector.detect(wave)).isNull()
    }

    @Test
    fun twoReversalsAreNotEnough() {
        assertThat(detector.detect(zigzag(passes = 3))).isNull()
    }

    @Test
    fun tinyMarkIsIgnored() {
        assertThat(detector.detect(zigzag(passes = 8, width = 20f, rise = 3f, step = 2f))).isNull()
    }

    @Test
    fun oversizedZigzagIsNotCompact() {
        assertThat(detector.detect(zigzag(passes = 8, width = 1800f, rise = 40f, step = 10f))).isNull()
    }
}
