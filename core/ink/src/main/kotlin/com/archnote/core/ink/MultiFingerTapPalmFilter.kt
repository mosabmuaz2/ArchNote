package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import kotlin.math.hypot

enum class MultiFingerTapAction {
    NONE,
    TWO_FINGER_UNDO,
    THREE_FINGER_REDO,
}

/**
 * 4-Layer Palm-Proof Filter for 2-Finger Undo and 3-Finger Redo tap gestures.
 *
 * Layer 1 — Stylus Hover & Cooldown Lock:
 *   Strictly ignores all 2-finger and 3-finger Undo/Redo taps while the stylus is hovering,
 *   touching down, or within [stylusCooldownMs] (500 ms) after any stylus contact/lift.
 *
 * Layer 2 — Simultaneous Crisp-Tap Timing:
 *   All 2 (or 3) pointers must be [PointerType.Touch], land within [maxStaggerMs] (<= 90 ms)
 *   of the first finger down, and lift within [maxDurationMs] (<= 220 ms) total duration.
 *
 * Layer 3 — Drift, Palm Contact Area, Cancellation & Finger-Span Geometry:
 *   Every finger must travel <= [maxTravelDp] (12 dp), have touchMajor <= [maxPalmTouchMajorMm] (18 mm),
 *   never be flagged as Android palm-canceled (`FLAG_CANCELED`), and all fingers must stay within
 *   a human finger-span spacing <= [maxFingerSpanDp] (140 dp) pairwise.
 *
 * Layer 4 — User Setting Gate:
 *   Honors the persisted "Two/Three-Finger Tap Undo & Redo" toggle passed to [onPointerUp].
 */
class MultiFingerTapPalmFilter(
    density: Float,
    @Volatile var stylusCooldownMs: Long = STYLUS_COOLDOWN_MS,
    private val maxStaggerMs: Long = MAX_SIMULTANEOUS_STAGGER_MS,
    private val maxDurationMs: Long = MAX_TAP_DURATION_MS,
    maxTravelDp: Float = MAX_FINGER_TRAVEL_DP,
    private val maxPalmTouchMajorMm: Float = MAX_PALM_TOUCH_MAJOR_MM,
    maxFingerSpanDp: Float = MAX_FINGER_SPAN_DP,
) {
    private val safeDensity = density.coerceAtLeast(0.5f)
    private val maxTravelPx = maxTravelDp * safeDensity
    private val maxFingerSpanPx = maxFingerSpanDp * safeDensity

    private val activeStylusPointers = HashSet<PointerId>()
    private var lastStylusUpTimeMs: Long = Long.MIN_VALUE
    var isStylusHovering: Boolean = false
        private set

    private val activePointers = LinkedHashMap<PointerId, Offset>()
    private val downPositions = HashMap<PointerId, Offset>()
    private val allGesturePointers = HashSet<PointerId>()
    private var firstDownTimeMs: Long = 0L
    private var lastDownTimeMs: Long = 0L
    private var peakSimultaneousCount: Int = 0
    private var invalidated: Boolean = false

    fun onStylusHoverEnter(nowMs: Long) {
        isStylusHovering = true
        invalidateCurrentGesture()
    }

    fun onStylusHoverMove(nowMs: Long) {
        isStylusHovering = true
        invalidateCurrentGesture()
    }

    fun onStylusHoverExit(nowMs: Long) {
        isStylusHovering = false
    }

    fun onStylusDown(pointerId: PointerId, nowMs: Long) {
        activeStylusPointers.add(pointerId)
        invalidateCurrentGesture()
    }

    fun onStylusUp(pointerId: PointerId, nowMs: Long) {
        activeStylusPointers.remove(pointerId)
        lastStylusUpTimeMs = nowMs
        invalidateCurrentGesture()
    }

    fun isStylusLocked(nowMs: Long): Boolean {
        if (isStylusHovering || activeStylusPointers.isNotEmpty()) return true
        if (lastStylusUpTimeMs == Long.MIN_VALUE) return false
        return (nowMs - lastStylusUpTimeMs) in 0L..stylusCooldownMs
    }

    fun invalidateCurrentGesture() {
        invalidated = true
    }

    fun resetGesture() {
        activePointers.clear()
        downPositions.clear()
        allGesturePointers.clear()
        firstDownTimeMs = 0L
        lastDownTimeMs = 0L
        peakSimultaneousCount = 0
        invalidated = false
    }

    fun onPointerDown(
        pointerId: PointerId,
        pointerType: PointerType,
        position: Offset,
        nowMs: Long,
        touchMajorMm: Float = 0f,
        isCanceled: Boolean = false,
    ) {
        if (activePointers.isEmpty()) {
            downPositions.clear()
            allGesturePointers.clear()
            firstDownTimeMs = nowMs
            lastDownTimeMs = nowMs
            peakSimultaneousCount = 0
            invalidated = false
        }

        if (pointerType != PointerType.Touch ||
            isStylusLocked(nowMs) ||
            isCanceled ||
            touchMajorMm > maxPalmTouchMajorMm
        ) {
            invalidated = true
        }

        activePointers[pointerId] = position
        downPositions[pointerId] = position
        allGesturePointers.add(pointerId)
        lastDownTimeMs = nowMs

        if (activePointers.size > peakSimultaneousCount) {
            peakSimultaneousCount = activePointers.size
        }

        if (allGesturePointers.size > 3) {
            invalidated = true
        }

        if ((lastDownTimeMs - firstDownTimeMs) > maxStaggerMs) {
            invalidated = true
        }

        if (!withinFingerSpan(downPositions.values)) {
            invalidated = true
        }
    }

    fun onPointerMove(
        pointerId: PointerId,
        position: Offset,
        nowMs: Long,
        touchMajorMm: Float = 0f,
        isCanceled: Boolean = false,
    ) {
        if (pointerId !in activePointers) return

        if (isStylusLocked(nowMs) || isCanceled || touchMajorMm > maxPalmTouchMajorMm) {
            invalidated = true
        }

        activePointers[pointerId] = position

        val down = downPositions[pointerId]
        if (down != null && distance(down, position) > maxTravelPx) {
            invalidated = true
        }

        if (!withinFingerSpan(activePointers.values)) {
            invalidated = true
        }
    }

    fun onPointerUp(
        pointerId: PointerId,
        position: Offset,
        nowMs: Long,
        touchMajorMm: Float = 0f,
        isCanceled: Boolean = false,
        enabled: Boolean = true,
    ): MultiFingerTapAction {
        if (pointerId !in activePointers) return MultiFingerTapAction.NONE

        if (isStylusLocked(nowMs) || isCanceled || touchMajorMm > maxPalmTouchMajorMm) {
            invalidated = true
        }

        val down = downPositions[pointerId]
        if (down != null && distance(down, position) > maxTravelPx) {
            invalidated = true
        }

        activePointers.remove(pointerId)
        if (activePointers.isNotEmpty()) {
            return MultiFingerTapAction.NONE
        }

        val duration = nowMs - firstDownTimeMs
        val stagger = lastDownTimeMs - firstDownTimeMs
        val distinctCount = allGesturePointers.size
        val peak = peakSimultaneousCount
        val valid = enabled &&
            !invalidated &&
            !isStylusLocked(nowMs) &&
            duration in 0L..maxDurationMs &&
            stagger in 0L..maxStaggerMs &&
            peak == distinctCount &&
            (peak == 2 || peak == 3)

        val action = when {
            !valid -> MultiFingerTapAction.NONE
            peak == 2 -> MultiFingerTapAction.TWO_FINGER_UNDO
            else -> MultiFingerTapAction.THREE_FINGER_REDO
        }

        resetGesture()
        return action
    }

    private fun withinFingerSpan(points: Collection<Offset>): Boolean {
        if (points.size < 2) return true
        val list = if (points is List<Offset>) points else points.toList()
        for (i in 0 until list.size) {
            for (j in i + 1 until list.size) {
                if (distance(list[i], list[j]) > maxFingerSpanPx) {
                    return false
                }
            }
        }
        return true
    }

    private fun distance(a: Offset, b: Offset): Float =
        hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()

    companion object {
        const val STYLUS_COOLDOWN_MS = 500L
        const val MAX_SIMULTANEOUS_STAGGER_MS = 90L
        const val MAX_TAP_DURATION_MS = 220L
        const val MAX_FINGER_TRAVEL_DP = 12f
        const val MAX_PALM_TOUCH_MAJOR_MM = 18f
        const val MAX_FINGER_SPAN_DP = 140f
    }
}
