package com.archnote.core.sketch

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

enum class RulerEdge {
    TOP,
    BOTTOM,
}

/**
 * Parametric state of the on-screen drafting ruler in world coordinates (1.0 = 0.1 mm).
 * Default size = 180 mm x 28 mm (DESIGN_SYSTEM §9.7).
 */
data class RulerState(
    val visible: Boolean = false,
    val centerX: Float = 1050f,
    val centerY: Float = 1485f,
    val angleDeg: Float = 0f,
    val isSnapped: Boolean = true,
    val lengthUnits: Float = DEFAULT_LENGTH_UNITS,
    val widthUnits: Float = DEFAULT_WIDTH_UNITS,
) {
    val halfLength: Float get() = lengthUnits * 0.5f
    val halfWidth: Float get() = widthUnits * 0.5f

    companion object {
        const val DEFAULT_LENGTH_UNITS: Float = 1800f // 180 mm
        const val DEFAULT_WIDTH_UNITS: Float = 280f   // 28 mm
    }
}

data class AngleSnapResult(
    val angleDeg: Float,
    val isSnapped: Boolean,
    val snappedTargetDeg: Float?,
)

/**
 * Pure-JVM geometry & magnetic angle snapping math for the drafting ruler (PROJECT_SPEC §7 Phase 2).
 */
object RulerMath {
    const val SNAP_STEP_DEG: Float = 15f
    const val SNAP_WINDOW_DEG: Float = 2.0f

    /** Normalizes any angle in degrees to `(-180f, 180f]`. */
    fun normalizeAngleDeg(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a <= -180f) a += 360f
        return a
    }

    /** Shortest signed angular delta in `[-180f, 180f]`. */
    fun normalizeDeltaDeg(deltaDeg: Float): Float {
        var d = deltaDeg % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    /**
     * Magnetically snaps [rawDeg] to the nearest multiple of 15° (0°, 15°, 30°, 45°, 60°, 75°, 90°, …
     * across all four quadrants) whenever within [windowDeg].
     */
    fun snapAngle(rawDeg: Float, windowDeg: Float = SNAP_WINDOW_DEG): AngleSnapResult {
        val norm = normalizeAngleDeg(rawDeg)
        val nearest = round(norm / SNAP_STEP_DEG) * SNAP_STEP_DEG
        return if (abs(norm - nearest) <= windowDeg) {
            val snapped = normalizeAngleDeg(nearest)
            AngleSnapResult(
                angleDeg = if (snapped == -0f) 0f else snapped,
                isSnapped = true,
                snappedTargetDeg = if (snapped == -0f) 0f else snapped,
            )
        } else {
            AngleSnapResult(
                angleDeg = norm,
                isSnapped = false,
                snappedTargetDeg = null,
            )
        }
    }

    /**
     * Formats screen-clockwise [angleDeg] into a clean `[0.0°, 180.0°)` drafting angle string
     * (math convention y-up), e.g., `"30.0°"`.
     */
    fun formatAngleLabel(angleDeg: Float): String {
        var display = ((-angleDeg) % 180f + 180f) % 180f
        if (display < 0.05f || abs(display - 180f) < 0.05f) display = 0f
        return String.format(Locale.ROOT, "%.1f°", display)
    }

    /** Formats a world length (`10 units = 1 mm`) as `"%.1f mm"` or `"%.2f cm"` when >= 100 mm. */
    fun formatLengthLabel(lengthUnits: Float): String {
        val mm = lengthUnits / 10f
        return if (mm >= 100f) {
            String.format(Locale.ROOT, "%.2f cm", mm / 10f)
        } else {
            String.format(Locale.ROOT, "%.1f mm", mm)
        }
    }

    /** Unit tangent vector along the ruler's long axis. */
    fun tangent(angleDeg: Float): Point2D {
        val rad = Math.toRadians(angleDeg.toDouble())
        return Point2D(cos(rad).toFloat(), sin(rad).toFloat())
    }

    /** Unit normal vector pointing toward the BOTTOM edge (`+across`). */
    fun normal(angleDeg: Float): Point2D {
        val t = tangent(angleDeg)
        return Point2D(-t.y, t.x)
    }

    /** Converts a world-space point into ruler-local `(along, across)` coordinates. */
    fun worldToLocal(ruler: RulerState, p: Point2D): Point2D {
        val dx = p.x - ruler.centerX
        val dy = p.y - ruler.centerY
        val t = tangent(ruler.angleDeg)
        val n = Point2D(-t.y, t.x)
        return Point2D(dx * t.x + dy * t.y, dx * n.x + dy * n.y)
    }

    /** Converts ruler-local `(along, across)` coordinates back into world space. */
    fun localToWorld(ruler: RulerState, along: Float, across: Float): Point2D {
        val t = tangent(ruler.angleDeg)
        val n = Point2D(-t.y, t.x)
        return Point2D(
            ruler.centerX + t.x * along + n.x * across,
            ruler.centerY + t.y * along + n.y * across,
        )
    }

    fun isPointInsideBody(ruler: RulerState, worldPoint: Point2D, marginUnits: Float = 0f): Boolean {
        val local = worldToLocal(ruler, worldPoint)
        return abs(local.x) <= ruler.halfLength + marginUnits &&
            abs(local.y) <= ruler.halfWidth + marginUnits
    }

    /**
     * Detects whether a stylus point lies within [captureToleranceUnits] of either long edge
     * (`TOP` at `-halfWidth`, `BOTTOM` at `+halfWidth`) within the ruler's longitudinal span.
     */
    fun detectEdgeCapture(
        ruler: RulerState,
        worldPoint: Point2D,
        captureToleranceUnits: Float,
    ): RulerEdge? {
        val local = worldToLocal(ruler, worldPoint)
        if (abs(local.x) > ruler.halfLength + captureToleranceUnits) return null
        val distTop = abs(local.y + ruler.halfWidth)
        val distBottom = abs(local.y - ruler.halfWidth)
        val minDist = minOf(distTop, distBottom)
        if (minDist > captureToleranceUnits) return null
        return if (distTop <= distBottom) RulerEdge.TOP else RulerEdge.BOTTOM
    }

    /** Orthogonally projects [worldPoint] onto the infinite line of [edge] (0.0 perpendicular error). */
    fun projectOntoEdge(ruler: RulerState, edge: RulerEdge, worldPoint: Point2D): Point2D {
        val local = worldToLocal(ruler, worldPoint)
        val across = if (edge == RulerEdge.TOP) -ruler.halfWidth else ruler.halfWidth
        return localToWorld(ruler, local.x, across)
    }

    /** Perpendicular distance from [worldPoint] to the infinite line of [edge]. */
    fun distanceToEdge(ruler: RulerState, edge: RulerEdge, worldPoint: Point2D): Float {
        val local = worldToLocal(ruler, worldPoint)
        val across = if (edge == RulerEdge.TOP) -ruler.halfWidth else ruler.halfWidth
        return abs(local.y - across)
    }

    /**
     * Applies a 1-finger translation or 2-finger centroid translation + pivot rotation with magnetic
     * 15° snapping. Returns `(updatedRuler, nextRawAngleDeg)` so unsnapping smoothly leaves the
     * magnetic detent without sudden jumps.
     */
    fun transformByTwoFingers(
        ruler: RulerState,
        rawAngleDeg: Float,
        prevCentroidWorld: Point2D,
        currCentroidWorld: Point2D,
        angleDeltaDeg: Float,
        snapWindowDeg: Float = SNAP_WINDOW_DEG,
    ): Pair<RulerState, Float> {
        val nextRawAngle = normalizeAngleDeg(rawAngleDeg + angleDeltaDeg)
        val snap = snapAngle(nextRawAngle, snapWindowDeg)
        val effectiveDeltaDeg = normalizeDeltaDeg(snap.angleDeg - ruler.angleDeg)

        val relX = ruler.centerX - prevCentroidWorld.x
        val relY = ruler.centerY - prevCentroidWorld.y
        val rad = Math.toRadians(effectiveDeltaDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val rotX = relX * c - relY * s
        val rotY = relX * s + relY * c

        val newCenterX = currCentroidWorld.x + rotX
        val newCenterY = currCentroidWorld.y + rotY

        return ruler.copy(
            centerX = newCenterX,
            centerY = newCenterY,
            angleDeg = snap.angleDeg,
            isSnapped = snap.isSnapped,
        ) to nextRawAngle
    }
}
