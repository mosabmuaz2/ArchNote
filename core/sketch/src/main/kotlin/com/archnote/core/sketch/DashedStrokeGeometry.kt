package com.archnote.core.sketch

import com.archnote.core.model.LineStyle
import kotlin.math.hypot

/**
 * Pure-JVM ISO 128-20 dashed & dash-dot stroke interval and tangent-aligned segment geometry.
 *
 * Ensures dashes and dash-dot segments ALWAYS follow the stroke tangent direction along
 * horizontal, vertical, diagonal, and curved strokes (never horizontal rungs on vertical strokes).
 */
object DashedStrokeGeometry {

    /**
     * Returns dash-pattern intervals in world units `(on, off, ...)` for [lineStyle] at
     * [strokeWidthUnits], or `null` for `SOLID` / `DOTTED`.
     * Designed for `Cap.ROUND`: each round cap adds `0.5 * w` at both ends (`+1.0 * w` total).
     */
    fun dashIntervals(lineStyle: LineStyle, strokeWidthUnits: Float): FloatArray? {
        val w = strokeWidthUnits.coerceAtLeast(1.0f)
        return when (lineStyle) {
            LineStyle.DASHED -> floatArrayOf(7.5f * w, 4.5f * w)
            LineStyle.DASH_DOT -> floatArrayOf(12.0f * w, 4.2f * w, 0.05f * w, 4.2f * w)
            LineStyle.SOLID, LineStyle.DOTTED -> null
        }
    }

    /**
     * Walks [points] by arc length and emits the tangent-aligned "on" sub-polylines for
     * [lineStyle] at [strokeWidthUnits]. Used by unit tests and software verification.
     */
    fun computeDashSegments(
        points: List<Point2D>,
        lineStyle: LineStyle,
        strokeWidthUnits: Float,
    ): List<List<Point2D>> {
        if (points.size < 2) return emptyList()
        val intervals = dashIntervals(lineStyle, strokeWidthUnits) ?: return listOf(points)

        val out = ArrayList<List<Point2D>>()
        var patternIdx = 0
        var remainingInInterval = intervals[0]
        var isOn = true
        var currentRun = if (isOn) ArrayList<Point2D>().apply { add(points[0]) } else null

        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val segLen = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            if (segLen < 1e-4f) continue

            var walked = 0f
            while (walked < segLen - 1e-4f) {
                val segLeft = segLen - walked
                val step = minOf(segLeft, remainingInInterval)
                val nextWalked = walked + step
                val t = (nextWalked / segLen).coerceIn(0f, 1f)
                val pt = Point2D(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

                if (isOn) {
                    val run = currentRun ?: ArrayList<Point2D>().also { currentRun = it }
                    if (run.isEmpty()) {
                        val t0 = (walked / segLen).coerceIn(0f, 1f)
                        run.add(Point2D(a.x + (b.x - a.x) * t0, a.y + (b.y - a.y) * t0))
                    }
                    run.add(pt)
                }

                walked = nextWalked
                remainingInInterval -= step
                if (remainingInInterval <= 1e-4f) {
                    if (isOn && currentRun != null && currentRun!!.size >= 2) {
                        out.add(currentRun!!)
                    }
                    currentRun = null
                    patternIdx = (patternIdx + 1) % intervals.size
                    isOn = (patternIdx % 2 == 0)
                    remainingInInterval = intervals[patternIdx]
                }
            }
        }

        val tail = currentRun
        if (isOn && tail != null && tail.size >= 2) {
            out.add(tail)
        }
        return out
    }
}
