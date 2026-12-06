package com.archnote.core.ink

import androidx.compose.ui.input.pointer.PointerType

/**
 * Pure, JVM-testable policy governing Manual Writing Lock ("Paper & Stylus Only")
 * and Normal Mode palm-rejection / stylus hover & cooldown guards.
 */
object WritingLockPolicy {
    const val UNLOCK_PILL_MAX_TOUCH_MAJOR_MM: Float = 14.0f
    const val PALM_CANCEL_TOUCH_MAJOR_MM: Float = 15.0f
    const val STYLUS_POST_LIFT_COOLDOWN_MS: Long = 500L

    /**
     * Whether a new [PointerType.Touch] pointer may be tracked for navigation while Writing Lock is active.
     * - Default (`allowTwoFingerPanInWritingLock = false`): strictly blocks ALL touch pointers.
     * - When `allowTwoFingerPanInWritingLock = true`: only allows non-palm touch pointers outside
     *   stylus hover and the 500 ms post-stylus cooldown, strictly for 2-finger pinch/pan.
     */
    fun shouldTrackTouchInWritingLock(
        allowTwoFingerPanInWritingLock: Boolean,
        isStylusHovering: Boolean,
        isInStylusCooldown: Boolean,
        touchMajorMm: Float,
        isCanceled: Boolean,
    ): Boolean {
        if (!allowTwoFingerPanInWritingLock) return false
        if (isStylusHovering || isInStylusCooldown || isCanceled) return false
        if (touchMajorMm > PALM_CANCEL_TOUCH_MAJOR_MM) return false
        return true
    }

    /**
     * Whether focal pan/zoom deltas should be applied for the current touch frame.
     * - In Writing Lock: ONLY strict 2-finger pinch/pan when enabled and outside hover/cooldown.
     * - In Normal Mode: 1- or 2-finger pan/zoom when outside hover/cooldown.
     */
    fun shouldApplyPanZoom(
        isWritingLockActive: Boolean,
        allowTwoFingerPanInWritingLock: Boolean,
        activeTouchCount: Int,
        prevTouchCount: Int,
        isStylusHovering: Boolean,
        isInStylusCooldown: Boolean,
    ): Boolean {
        if (activeTouchCount <= 0 || activeTouchCount != prevTouchCount) return false
        if (isStylusHovering || isInStylusCooldown) return false
        if (isWritingLockActive) {
            return allowTwoFingerPanInWritingLock && activeTouchCount == 2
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
    ): Boolean = isStylusHovering ||
        isInStylusCooldown ||
        isCanceled ||
        touchMajorMm > PALM_CANCEL_TOUCH_MAJOR_MM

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
