package com.archnote.core.sketch

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Small pure-JVM polyline helpers shared by [ScribbleDetector] and [ShapeRecognizer].
 * All units are world units (1.0 = 0.1 mm).
 */
internal object PolylineMath {
    fun dist(a: Point2D, b: Point2D): Float =
        hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()

    fun pathLength(points: List<Point2D>): Float {
        var sum = 0f
        for (i in 1 until points.size) sum += dist(points[i - 1], points[i])
        return sum
    }

    /** Resamples [points] so consecutive samples are [spacing] apart along the path (first/last kept). */
    fun resample(points: List<Point2D>, spacing: Float): List<Point2D> {
        if (points.size < 2) return points
        val out = ArrayList<Point2D>(points.size)
        out.add(points.first())
        var last = points.first()
        var carry = 0f
        for (i in 1 until points.size) {
            var cur = points[i]
            var segLen = dist(last, cur)
            while (carry + segLen >= spacing && segLen > 1e-6f) {
                val t = (spacing - carry) / segLen
                val np = Point2D(last.x + (cur.x - last.x) * t, last.y + (cur.y - last.y) * t)
                out.add(np)
                last = np
                segLen = dist(last, cur)
                carry = 0f
            }
            carry += segLen
            last = cur
            cur = points[i]
        }
        val end = points.last()
        if (dist(out.last(), end) > 1e-3f) out.add(end)
        return out
    }

    fun distancePointToSegment(p: Point2D, a: Point2D, b: Point2D): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-9f) return dist(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0f, 1f)
        return dist(p, Point2D(a.x + dx * t, a.y + dy * t))
    }

    /** Perpendicular distance of [p] from the infinite line through [a] and [b]. */
    fun distancePointToLine(p: Point2D, a: Point2D, b: Point2D): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = sqrt(dx * dx + dy * dy)
        if (len < 1e-6f) return dist(p, a)
        return abs((p.x - a.x) * dy - (p.y - a.y) * dx) / len
    }

    /** Ramer–Douglas–Peucker; returns the indices of retained vertices (always includes first and last). */
    fun rdpIndices(points: List<Point2D>, epsilon: Float): List<Int> {
        if (points.size < 3) return points.indices.toList()
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, points.lastIndex))
        while (stack.isNotEmpty()) {
            val (s, e) = stack.removeLast().let { it[0] to it[1] }
            var maxD = 0f
            var idx = -1
            for (i in s + 1 until e) {
                val d = distancePointToSegment(points[i], points[s], points[e])
                if (d > maxD) {
                    maxD = d
                    idx = i
                }
            }
            if (idx >= 0 && maxD > epsilon) {
                keep[idx] = true
                stack.addLast(intArrayOf(s, idx))
                stack.addLast(intArrayOf(idx, e))
            }
        }
        return points.indices.filter { keep[it] }
    }

    fun boundsDiagonal(points: List<Point2D>): Float {
        val b = SketchGeometry.boundsOf(points) ?: return 0f
        return hypot(b.width.toDouble(), b.height.toDouble()).toFloat()
    }

    /** Unsigned angle (degrees, 0..180) between vectors (ax,ay) and (bx,by). */
    fun angleBetweenDeg(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val la = hypot(ax.toDouble(), ay.toDouble())
        val lb = hypot(bx.toDouble(), by.toDouble())
        if (la < 1e-9 || lb < 1e-9) return 0f
        val cos = ((ax * bx + ay * by) / (la * lb)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(Math.acos(cos)).toFloat()
    }
}
