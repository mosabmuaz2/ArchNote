package com.archnote.core.sketch

import kotlin.math.PI
import kotlin.math.hypot

/**
 * Timed stylus input sample in world units (1.0 = 0.1 mm).
 * [pressure] < 0 indicates an unspecified/unavailable pressure channel.
 */
data class TimedPoint2D(
    val x: Float,
    val y: Float,
    val elapsedTimeMillis: Long,
    val pressure: Float = -1f,
)

/**
 * Zero-phase bidirectional adaptive 1€ stroke stabilizer (Streamline).
 *
 * Eliminates high-frequency hand micro-jitter on cursive loops while:
 * - introducing zero directional phase lag (forward + backward 1€ pass averaged),
 * - pinning stroke start/end endpoints strictly,
 * - preserving crisp sharp corners (e.g. checkmarks `✓`, `V`, `M`, `W` with turn > 105°), and
 * - gently damping interior pressure ripples while keeping entry/exit taper samples intact.
 */
object StrokeStabilizer {
    const val DEFAULT_STABILIZATION_PERCENT: Int = 35

    private const val TWO_PI = 2.0 * PI

    fun stabilize(
        points: List<TimedPoint2D>,
        stabilizationPercent: Int,
    ): List<TimedPoint2D> {
        val clamped = stabilizationPercent.coerceIn(0, 100)
        if (clamped <= 0 || points.size < 4) return points

        val s = clamped / 100f
        val minCutoff = 5.0 + 35.0 * (1.0 - s) * (1.0 - s)
        val beta = 0.10 + 0.38 * (1.0 - s)
        val dCutoff = 3.0

        val n = points.size
        val fwdX = DoubleArray(n)
        val fwdY = DoubleArray(n)
        val bwdX = DoubleArray(n)
        val bwdY = DoubleArray(n)

        // Forward 1€ pass
        runOneEuroPass(
            points = points,
            indices = 0 until n,
            minCutoff = minCutoff,
            beta = beta,
            dCutoff = dCutoff,
            outX = fwdX,
            outY = fwdY,
        )

        // Backward 1€ pass
        runOneEuroPass(
            points = points,
            indices = (n - 1) downTo 0,
            minCutoff = minCutoff,
            beta = beta,
            dCutoff = dCutoff,
            outX = bwdX,
            outY = bwdY,
        )

        val result = ArrayList<TimedPoint2D>(n)
        for (i in 0 until n) {
            val raw = points[i]
            if (i == 0 || i == n - 1) {
                result.add(raw)
                continue
            }

            val fx = (0.5 * (fwdX[i] + bwdX[i])).toFloat()
            val fy = (0.5 * (fwdY[i] + bwdY[i])).toFloat()

            // Preserve crisp sharp corners (> 90° over +-2 samples)
            val cornerBlend = if (i in 2..(n - 3)) {
                val pPrev = points[i - 2]
                val pNext = points[i + 2]
                val turnDeg = PolylineMath.angleBetweenDeg(
                    raw.x - pPrev.x,
                    raw.y - pPrev.y,
                    pNext.x - raw.x,
                    pNext.y - raw.y,
                )
                if (turnDeg > 90f) {
                    val t = ((turnDeg - 90f) / 35f).coerceIn(0f, 1f)
                    0.92f * t // ramps up to 92% raw preservation at >= 125°
                } else {
                    0f
                }
            } else {
                0f
            }

            val outX = fx + (raw.x - fx) * cornerBlend
            val outY = fy + (raw.y - fy) * cornerBlend

            val outPressure = if (i in 2..(n - 3) &&
                raw.pressure >= 0f &&
                points[i - 1].pressure >= 0f &&
                points[i + 1].pressure >= 0f
            ) {
                val smoothedP = 0.25f * points[i - 1].pressure + 0.5f * raw.pressure + 0.25f * points[i + 1].pressure
                (raw.pressure + (smoothedP - raw.pressure) * s).coerceIn(0f, 1f)
            } else {
                raw.pressure
            }

            result.add(
                TimedPoint2D(
                    x = outX,
                    y = outY,
                    elapsedTimeMillis = raw.elapsedTimeMillis,
                    pressure = outPressure,
                ),
            )
        }
        return result
    }

    private fun runOneEuroPass(
        points: List<TimedPoint2D>,
        indices: IntProgression,
        minCutoff: Double,
        beta: Double,
        dCutoff: Double,
        outX: DoubleArray,
        outY: DoubleArray,
    ) {
        var initialized = false
        var prevIdx = -1
        var xHat = 0.0
        var yHat = 0.0
        var dxHat = 0.0
        var dyHat = 0.0

        for (i in indices) {
            val p = points[i]
            val rx = p.x.toDouble()
            val ry = p.y.toDouble()
            if (!initialized) {
                xHat = rx
                yHat = ry
                dxHat = 0.0
                dyHat = 0.0
                outX[i] = rx
                outY[i] = ry
                prevIdx = i
                initialized = true
                continue
            }

            val dtMs = kotlin.math.abs(p.elapsedTimeMillis - points[prevIdx].elapsedTimeMillis).coerceAtLeast(1L)
            val dtSec = dtMs / 1000.0

            val alphaD = smoothingAlpha(dtSec, dCutoff)
            val rawDx = (rx - xHat) / dtSec
            val rawDy = (ry - yHat) / dtSec
            dxHat = alphaD * rawDx + (1.0 - alphaD) * dxHat
            dyHat = alphaD * rawDy + (1.0 - alphaD) * dyHat

            // Speed in mm/s (10 world units = 1 mm)
            val speedMmPerSec = hypot(dxHat, dyHat) / 10.0
            val cutoff = minCutoff + beta * speedMmPerSec
            val alpha = smoothingAlpha(dtSec, cutoff)

            xHat = alpha * rx + (1.0 - alpha) * xHat
            yHat = alpha * ry + (1.0 - alpha) * yHat

            outX[i] = xHat
            outY[i] = yHat
            prevIdx = i
        }
    }

    private fun smoothingAlpha(dtSec: Double, cutoffHz: Double): Double {
        val tau = 1.0 / (TWO_PI * cutoffHz.coerceAtLeast(1e-3))
        return 1.0 / (1.0 + tau / dtSec)
    }
}
