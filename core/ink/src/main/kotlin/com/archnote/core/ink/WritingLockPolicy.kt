package com.archnote.core.ink

import androidx.compose.ui.input.pointer.PointerType
import kotlin.math.PI

/**
 * Pure, JVM-testable policy governing Manual Writing Lock ("Paper & Stylus Only"),
 * Edit-Mode 2-Finger Pan & Zoom, physical-mm palm rejection, and 1200 ms post-stylus cooldown.
 */
object WritingLockPolicy {
    const val UNLOCK_PILL_MAX_TOUCH_MAJOR_MM: Float = 14.0f
    const val PALM_CANCEL_TOUCH_MAJOR_MM: Float = 9.5f
    const val PALM_CONTACT_AREA_MM2: Float = 72.0f
    const val STYLUS_POST_LIFT_COOLDOWN_MS: Long = 1200L

    /**
     * Converts Android `MotionEvent.getTouchMajor()` (which is reported in PIXELS, not millimeters)
     * into accurate physical millimeters using `pxPerMm = xdpi / 25.4f`.
     */
    fun touchMajorPxToMm(touchMajorPx: Float, xdpi: Float): Float {
        if (touchMajorPx <= 0f || xdpi <= 0f) return 0f
        val pxPerMm = xdpi / 25.4f
        return touchMajorPx / pxPerMm
    }

    /**
     * Evaluates whether a touch contact represents a palm / wrist / canceled touch:
     * - `TOOL_TYPE_PALM`
     * - `FLAG_CANCELED` / `ACTION_CANCEL`
     * - Physical contact diameter `touchMajorMm > thresholdMm` (default `9.5 mm`)
     * - Suspiciously large elliptical contact area `(π/4) * majorMm * minorMm > 72 mm²`
     */
    fun isPalmContact(
        touchMajorMm: Float,
        touchMinorMm: Float = 0f,
        isToolTypePalm: Boolean = false,
        isCanceled: Boolean = false,
        thresholdMm: Float = PALM_CANCEL_TOUCH_MAJOR_MM,
    ): Boolean {
        if (isToolTypePalm || isCanceled) return true
        if (touchMajorMm > thresholdMm) return true
        if (touchMajorMm > 0f && touchMinorMm > 0f) {
            val ellipseAreaMm2 = (PI / 4.0) * touchMajorMm.toDouble() * touchMinorMm.toDouble()
            if (ellipseAreaMm2 > PALM_CONTACT_AREA_MM2) return true
        }
        return false
    }

    /**
     * Whether a new [PointerType.Touch] pointer may be tracked for navigation while Writing Lock is active.
     * - Default (`allowTwoFingerPanInWritingLock = false`): strictly blocks ALL touch pointers.
     * - When `allowTwoFingerPanInWritingLock = true`: only allows non-palm touch pointers outside
     *   stylus hover and the 1200 ms post-stylus cooldown, strictly for 2-finger pinch/pan.
     */
    fun shouldTrackTouchInWritingLock(
        allowTwoFingerPanInWritingLock: Boolean,
        isStylusHovering: Boolean,
        isInStylusCooldown: Boolean,
        touchMajorMm: Float,
        isCanceled: Boolean,
        touchMinorMm: Float = 0f,
        isToolTypePalm: Boolean = false,
    ): Boolean {
        if (!allowTwoFingerPanInWritingLock) return false
        if (isStylusHovering || isInStylusCooldown) return false
        if (isPalmContact(touchMajorMm, touchMinorMm, isToolTypePalm, isCanceled)) return false
        return true
    }

    /**
     * Whether focal pan/zoom deltas should be applied for the current touch frame.
     * - While stylus is hovering or inside 1200 ms post-stylus cooldown: ALWAYS blocked.
     * - In Writing Lock: ONLY strict 2-finger pinch/pan when enabled.
     * - In Edit Mode (`!isReadOnlyMode`) when `requireTwoFingerPanInEditMode` is true (default ON):
     *   strictly requires 2+ clean fingertips so a resting palm or wrist can NEVER shift the page.
     * - In Read-Only Mode (or when user opts into 1-finger Edit Mode pan): allows 1- and 2-finger pan/zoom.
     */
    fun shouldApplyPanZoom(
        isWritingLockActive: Boolean,
        allowTwoFingerPanInWritingLock: Boolean,
        activeTouchCount: Int,
        prevTouchCount: Int,
        isStylusHovering: Boolean,
        isInStylusCooldown: Boolean,
        isReadOnlyMode: Boolean = false,
        requireTwoFingerPanInEditMode: Boolean = false,
    ): Boolean {
        if (activeTouchCount <= 0 || activeTouchCount != prevTouchCount) return false
        if (isStylusHovering || isInStylusCooldown) return false
        if (isWritingLockActive) {
            return allowTwoFingerPanInWritingLock && activeTouchCount == 2
        }
        if (!isReadOnlyMode && requireTwoFingerPanInEditMode) {
            return activeTouchCount >= 2
        }
        return true
    }

    /**
     * Whether an active touch navigation/scroll gesture must be immediately canceled.
     */
    fun shouldCancelActiveTouchNavigation(
        isStylusHovering: Boolean,
        isInStylusCooldown: Boolean,
        touchMajorMm: Float,
        isCanceled: Boolean,
        touchMinorMm: Float = 0f,
        isToolTypePalm: Boolean = false,
    ): Boolean = isStylusHovering ||
        isInStylusCooldown ||
        isPalmContact(touchMajorMm, touchMinorMm, isToolTypePalm, isCanceled)

    /**
     * Whether the top-right Writing Lock unlock pill (`🔓`) should accept a tap.
     * - Stylus / Eraser: always accepted.
     * - Touch: rejects palm contacts (`touchMajorMm > 14 mm`) and `FLAG_CANCELED`.
     */
    fun shouldUnlockPillAcceptPointer(
        pointerType: PointerType,
        touchMajorMm: Float,
        isCanceled: Boolean,
    ): Boolean {
        if (pointerType == PointerType.Stylus || pointerType == PointerType.Eraser) {
            return true
        }
        if (isCanceled) return false
        if (pointerType == PointerType.Touch && touchMajorMm > UNLOCK_PILL_MAX_TOUCH_MAJOR_MM) {
            return false
        }
        return true
    }
}
