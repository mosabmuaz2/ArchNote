package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Focused JVM unit tests for Part B:
 * 1. Writing Lock blocks ALL `PointerType.Touch` inputs by default (100% frozen page) while passing `PointerType.Stylus`.
 * 2. When `allowTwoFingerPanInWritingLock = true`, allows ONLY strict palm-rejected 2-finger pinch/pan outside hover + 500 ms cooldown.
 * 3. Unlock pill (`🔓`) rejects palm hits (`touchMajor > 14 mm`) & `FLAG_CANCELED`, accepts stylus & crisp fingertip taps.
 * 4. Normal Mode blocks touch pan/swipe during stylus hover (`ACTION_HOVER_MOVE`) and within `500 ms` post-stylus cooldown,
 *    and cancels active scroll/pan on `touchMajor > 15 mm` or `FLAG_CANCELED`.
 */
class WritingLockPolicyTest {

    @Test
    fun writingLock_defaultBlocksAllTouchWhileStylusStaysActive() {
        val router = InputRouterState(xdpi = 264f)

        // Stylus passes straight through for writing
        val stylusDown = syntheticPointerChange(id = 1L, type = PointerType.Stylus, pos = Offset(400f, 400f))
        val stylusRoute = router.classifyNewPointer(
            change = stylusDown,
            motionEvent = null,
            nowMs = 2000L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
            isWritingLockActive = true,
            allowTwoFingerPanInWritingLock = false,
        )
        assertThat(stylusRoute).isEqualTo(PointerRoute.STYLUS_INK_FALLTHROUGH)

        // Touch is strictly blocked when allowTwoFingerPanInWritingLock = false
        val touchDown = syntheticPointerChange(id = 2L, type = PointerType.Touch, pos = Offset(500f, 500f))
        val touchRoute = router.classifyNewPointer(
            change = touchDown,
            motionEvent = null,
            nowMs = 5000L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
            isWritingLockActive = true,
            allowTwoFingerPanInWritingLock = false,
        )
        assertThat(touchRoute).isEqualTo(PointerRoute.IGNORED_PALM_OR_GRACE)

        assertThat(
            WritingLockPolicy.shouldApplyPanZoom(
                isWritingLockActive = true,
                allowTwoFingerPanInWritingLock = false,
                activeTouchCount = 2,
                prevTouchCount = 2,
                isStylusHovering = false,
                isInStylusCooldown = false,
            ),
        ).isFalse()
    }

    @Test
    fun writingLock_twoFingerPanSettingAllowsOnlyTwoFingerOutsideHoverAndCooldown() {
        // 1-finger drag is ALWAYS blocked in Writing Lock even when 2-finger pan setting is ON
        assertThat(
            WritingLockPolicy.shouldApplyPanZoom(
                isWritingLockActive = true,
                allowTwoFingerPanInWritingLock = true,
                activeTouchCount = 1,
                prevTouchCount = 1,
                isStylusHovering = false,
                isInStylusCooldown = false,
            ),
        ).isFalse()

        // 2-finger pinch/pan is allowed outside hover & cooldown
        assertThat(
            WritingLockPolicy.shouldApplyPanZoom(
                isWritingLockActive = true,
                allowTwoFingerPanInWritingLock = true,
                activeTouchCount = 2,
                prevTouchCount = 2,
                isStylusHovering = false,
                isInStylusCooldown = false,
            ),
        ).isTrue()

        // Blocked while stylus is hovering
        assertThat(
            WritingLockPolicy.shouldApplyPanZoom(
                isWritingLockActive = true,
                allowTwoFingerPanInWritingLock = true,
                activeTouchCount = 2,
                prevTouchCount = 2,
                isStylusHovering = true,
                isInStylusCooldown = false,
            ),
        ).isFalse()

        // Blocked during 500 ms post-stylus cooldown
        assertThat(
            WritingLockPolicy.shouldApplyPanZoom(
                isWritingLockActive = true,
                allowTwoFingerPanInWritingLock = true,
                activeTouchCount = 2,
                prevTouchCount = 2,
                isStylusHovering = false,
                isInStylusCooldown = true,
            ),
        ).isFalse()

        // Palm contact > 15 mm rejected even with setting ON
        assertThat(
            WritingLockPolicy.shouldTrackTouchInWritingLock(
                allowTwoFingerPanInWritingLock = true,
                isStylusHovering = false,
                isInStylusCooldown = false,
                touchMajorMm = 16.5f,
                isCanceled = false,
            ),
        ).isFalse()
    }

    @Test
    fun unlockPill_rejectsPalmAbove14mmAndAcceptsStylusOrCrispFingertip() {
        assertThat(
            WritingLockPolicy.shouldUnlockPillAcceptPointer(
                pointerType = PointerType.Touch,
                touchMajorMm = 14.5f,
                isCanceled = false,
            ),
        ).isFalse()

        assertThat(
            WritingLockPolicy.shouldUnlockPillAcceptPointer(
                pointerType = PointerType.Touch,
                touchMajorMm = 8.0f,
                isCanceled = true,
            ),
        ).isFalse()

        assertThat(
            WritingLockPolicy.shouldUnlockPillAcceptPointer(
                pointerType = PointerType.Touch,
                touchMajorMm = 9.5f,
                isCanceled = false,
            ),
        ).isTrue()

        assertThat(
            WritingLockPolicy.shouldUnlockPillAcceptPointer(
                pointerType = PointerType.Stylus,
                touchMajorMm = 20.0f,
                isCanceled = false,
            ),
        ).isTrue()
    }

    @Test
    fun normalMode_blocksTouchDuringStylusHoverAnd500msCooldownAndCancelsOnPalm() {
        val router = InputRouterState(xdpi = 264f, stylusGraceWindowMs = 500L)

        // Stylus hovering blocks new touch navigation immediately
        router.onStylusHoverMove(nowMs = 1000L)
        assertThat(router.isStylusHovering).isTrue()
        assertThat(router.isInStylusGraceWindow(nowMs = 1000L)).isTrue()

        val touchDuringHover = syntheticPointerChange(id = 10L, type = PointerType.Touch, pos = Offset(300f, 300f))
        assertThat(
            router.classifyNewPointer(
                change = touchDuringHover,
                motionEvent = null,
                nowMs = 1050L,
                isStylusInkingTool = true,
                isLassoTool = false,
                isEraserTool = false,
            ),
        ).isEqualTo(PointerRoute.IGNORED_PALM_OR_GRACE)

        // Hover exits -> touch allowed again
        router.onStylusHoverExit(nowMs = 1100L)
        assertThat(router.isStylusHovering).isFalse()
        assertThat(
            router.classifyNewPointer(
                change = touchDuringHover,
                motionEvent = null,
                nowMs = 1200L,
                isStylusInkingTool = true,
                isLassoTool = false,
                isEraserTool = false,
            ),
        ).isEqualTo(PointerRoute.TOUCH_NAVIGATION)

        // Active navigation cancels immediately on palm (> 15 mm) or FLAG_CANCELED
        assertThat(
            WritingLockPolicy.shouldCancelActiveTouchNavigation(
                isStylusHovering = false,
                isInStylusCooldown = false,
                touchMajorMm = 15.5f,
                isCanceled = false,
            ),
        ).isTrue()
        assertThat(
            WritingLockPolicy.shouldCancelActiveTouchNavigation(
                isStylusHovering = false,
                isInStylusCooldown = false,
                touchMajorMm = 6.0f,
                isCanceled = true,
            ),
        ).isTrue()
        assertThat(
            WritingLockPolicy.shouldCancelActiveTouchNavigation(
                isStylusHovering = false,
                isInStylusCooldown = false,
                touchMajorMm = 8.0f,
                isCanceled = false,
            ),
        ).isFalse()
    }

    private fun syntheticPointerChange(
        id: Long,
        type: PointerType,
        pos: Offset,
    ): androidx.compose.ui.input.pointer.PointerInputChange =
        androidx.compose.ui.input.pointer.PointerInputChange(
            id = PointerId(id),
            uptimeMillis = 1000L,
            position = pos,
            pressed = true,
            pressure = 0.5f,
            previousUptimeMillis = 990L,
            previousPosition = pos,
            previousPressed = false,
            isInitiallyConsumed = false,
            type = type,
            scrollDelta = Offset.Zero,
        )
}
