package com.archnote.core.sketch

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Small pure-JVM polyline helpers shared by [ScribbleDetector] and [ShapeRecognizer].
 * All units are world units (1.0 = 0.1 mm).
 */
internal object PolylineMath {
    private const val MAX_RESAMPLED_POINTS = 4096

    fun isFinite(p: Point2D): Boolean = p.x.isFinite() && p.y.isFinite()

    fun dist(a: Point2D, b: Point2D): Float {
        if (!isFinite(a) || !isFinite(b)) return 0f
        val d = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()
        return if (d.isFinite()) d else 0f
    }

    fun pathLength(points: List<Point2D>): Float {
        var sum = 0f
        for (i in 1 until points.size) {
            val d = dist(points[i - 1], points[i])
            if (d.isFinite()) sum += d
        }
        return if (sum.isFinite()) sum else 0f
    }

    /** Resamples [points] so consecutive samples are [spacing] apart along the path (first/last kept). */
    fun resample(points: List<Point2D>, spacing: Float): List<Point2D> {
        val finite = points.filter(::isFinite)
        if (finite.size < 2 || !spacing.isFinite() || spacing <= 1e-3f) return finite
        val out = ArrayList<Point2D>(finite.size.coerceAtMost(MAX_RESAMPLED_POINTS))
        out.add(finite.first())
        var last = finite.first()
        var carry = 0f
        for (i in 1 until finite.size) {
            if (out.size >= MAX_RESAMPLED_POINTS - 1) break
            val cur = finite[i]
            var segLen = dist(last, cur)
            while (carry + segLen >= spacing && segLen > 1e-4f && out.size < MAX_RESAMPLED_POINTS - 1) {
                val t = ((spacing - carry) / segLen).coerceIn(0f, 1f)
                val nx = last.x + (cur.x - last.x) * t
                val ny = last.y + (cur.y - last.y) * t
                if (!nx.isFinite() || !ny.isFinite()) break
                val np = Point2D(nx, ny)
                out.add(np)
                val nextSegLen = dist(np, cur)
                if (nextSegLen >= segLen - 1e-5f) break
                last = np
                segLen = nextSegLen
                carry = 0f
            }
            carry += segLen
            last = cur
        }
        val end = finite.last()
        if (dist(out.last(), end) > 1e-3f) out.add(end)
        return out
    }

    fun distancePointToSegment(p: Point2D, a: Point2D, b: Point2D): Float {
        if (!isFinite(p) || !isFinite(a) || !isFinite(b)) return 0f
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (!len2.isFinite() || len2 < 1e-9f) return dist(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0f, 1f)
        return dist(p, Point2D(a.x + dx * t, a.y + dy * t))
    }

    /** Perpendicular distance of [p] from the infinite line through [a] and [b]. */
    fun distancePointToLine(p: Point2D, a: Point2D, b: Point2D): Float {
        if (!isFinite(p) || !isFinite(a) || !isFinite(b)) return 0f
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (!len.isFinite() || len < 1e-6f) return dist(p, a)
        val d = abs((p.x - a.x) * dy - (p.y - a.y) * dx) / len
        return if (d.isFinite()) d else 0f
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
