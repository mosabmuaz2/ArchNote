package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.archnote.core.sketch.Point2D
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Verifies the 4-layer palm rejection filter for 2-finger Undo and 3-finger Redo gestures:
 * 1. Stylus hover & 500 ms post-stylus cooldown lock
 * 2. Strict simultaneous crisp-tap timing (<= 90 ms stagger, <= 220 ms total duration)
 * 3. Zero drift (<= 12 dp), palm contact area (<= 18 mm), cancellation flag, and human finger-span (<= 140 dp)
 * 4. Settings toggle gate
 */
class MultiFingerGesturePalmFilterTest {

    private val density = 2.0f // 1 dp = 2 px; 12 dp = 24 px; 140 dp = 280 px

    private fun fakeChange(
        id: Long,
        type: PointerType,
        pos: Offset,
        pressed: Boolean,
        prevPressed: Boolean,
        uptimeMs: Long = 1000L,
    ): PointerInputChange = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = uptimeMs,
        position = pos,
        pressed = pressed,
        pressure = if (pressed) 0.5f else 0f,
        previousUptimeMillis = uptimeMs - 10L,
        previousPosition = pos,
        previousPressed = prevPressed,
        isInitiallyConsumed = false,
        type = type,
    )

    private fun testCallbacks(
        onUndo: () -> Unit = {},
        onRedo: () -> Unit = {},
        enabled: () -> Boolean = { true },
    ) = InputRouterState.Callbacks(
        isStylusInkingTool = { true },
        isHighlighterTool = { false },
        isLassoTool = { false },
        isEraserTool = { false },
        screenToWorld = { Point2D(it.x, it.y) },
        onStylusDown = {},
        onEraseStart = {},
        onEraseMove = {},
        onEraseEnd = {},
        onLassoDown = {},
        onLassoMove = {},
        onLassoUp = {},
        onPanZoomStart = {},
        onPanZoom = { _, _, _ -> },
        onPanZoomEnd = {},
        onSingleFingerTap = {},
        onDoubleFingerTap = {},
        onTwoFingerTapUndo = onUndo,
        onThreeFingerTapRedo = onRedo,
        isMultiFingerTapUndoRedoEnabled = enabled,
    )

    @Test
    fun crispSimultaneousTwoFingerTapTriggersUndo() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val p1 = PointerId(1L)
        val p2 = PointerId(2L)

        // Two fingers land 30 ms apart (<= 90 ms), 60 dp (120 px) apart (<= 140 dp), lift at 140 ms (<= 220 ms)
        filter.onPointerDown(p1, PointerType.Touch, Offset(300f, 400f), nowMs = 5_000L, touchMajorMm = 7.5f)
        filter.onPointerDown(p2, PointerType.Touch, Offset(420f, 405f), nowMs = 5_030L, touchMajorMm = 8.0f)

        val mid = filter.onPointerUp(p1, Offset(304f, 402f), nowMs = 5_120L, touchMajorMm = 7.5f)
        assertThat(mid).isEqualTo(MultiFingerTapAction.NONE)

        val result = filter.onPointerUp(p2, Offset(424f, 407f), nowMs = 5_140L, touchMajorMm = 8.0f)
        assertThat(result).isEqualTo(MultiFingerTapAction.TWO_FINGER_UNDO)
    }

    @Test
    fun crispSimultaneousThreeFingerTapTriggersRedo() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val p1 = PointerId(1L)
        val p2 = PointerId(2L)
        val p3 = PointerId(3L)

        // Three fingers land within 60 ms, max span 100 dp (200 px <= 140 dp), lift at 160 ms
        filter.onPointerDown(p1, PointerType.Touch, Offset(300f, 400f), nowMs = 8_000L, touchMajorMm = 7f)
        filter.onPointerDown(p2, PointerType.Touch, Offset(400f, 395f), nowMs = 8_030L, touchMajorMm = 7f)
        filter.onPointerDown(p3, PointerType.Touch, Offset(500f, 405f), nowMs = 8_060L, touchMajorMm = 7f)

        assertThat(filter.onPointerUp(p1, Offset(302f, 400f), nowMs = 8_140L)).isEqualTo(MultiFingerTapAction.NONE)
        assertThat(filter.onPointerUp(p2, Offset(402f, 396f), nowMs = 8_150L)).isEqualTo(MultiFingerTapAction.NONE)
        assertThat(filter.onPointerUp(p3, Offset(503f, 406f), nowMs = 8_160L)).isEqualTo(MultiFingerTapAction.THREE_FINGER_REDO)
    }

    @Test
    fun sequentialPalmLandingOver90msIsRejected() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val p1 = PointerId(1L)
        val p2 = PointerId(2L)

        // Staggered by 95 ms (> 90 ms threshold)
        filter.onPointerDown(p1, PointerType.Touch, Offset(300f, 400f), nowMs = 5_000L)
        filter.onPointerDown(p2, PointerType.Touch, Offset(380f, 400f), nowMs = 5_095L)

        filter.onPointerUp(p1, Offset(300f, 400f), nowMs = 5_160L)
        val result = filter.onPointerUp(p2, Offset(380f, 400f), nowMs = 5_170L)
        assertThat(result).isEqualTo(MultiFingerTapAction.NONE)
    }

    @Test
    fun longRestingTouchOver220msIsRejected() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val p1 = PointerId(1L)
        val p2 = PointerId(2L)

        filter.onPointerDown(p1, PointerType.Touch, Offset(300f, 400f), nowMs = 5_000L)
        filter.onPointerDown(p2, PointerType.Touch, Offset(380f, 400f), nowMs = 5_020L)

        filter.onPointerUp(p1, Offset(300f, 400f), nowMs = 5_210L)
        // Total duration 235 ms (> 220 ms)
        val result = filter.onPointerUp(p2, Offset(380f, 400f), nowMs = 5_235L)
        assertThat(result).isEqualTo(MultiFingerTapAction.NONE)
    }

    @Test
    fun oversizedTouchMajorPalmContactOver18mmIsRejected() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val p1 = PointerId(1L)
        val p2 = PointerId(2L)

        filter.onPointerDown(p1, PointerType.Touch, Offset(300f, 400f), nowMs = 5_000L, touchMajorMm = 7f)
        // Second contact is a 21 mm palm edge (> 18 mm)
        filter.onPointerDown(p2, PointerType.Touch, Offset(380f, 400f), nowMs = 5_020L, touchMajorMm = 21.0f)

        filter.onPointerUp(p1, Offset(300f, 400f), nowMs = 5_100L, touchMajorMm = 7f)
        val result = filter.onPointerUp(p2, Offset(380f, 400f), nowMs = 5_110L, touchMajorMm = 21.0f)
        assertThat(result).isEqualTo(MultiFingerTapAction.NONE)
    }

    @Test
    fun androidPalmFlagCanceledIsRejected() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val p1 = PointerId(1L)
        val p2 = PointerId(2L)

        filter.onPointerDown(p1, PointerType.Touch, Offset(300f, 400f), nowMs = 5_000L)
        filter.onPointerDown(p2, PointerType.Touch, Offset(380f, 400f), nowMs = 5_020L)

        filter.onPointerUp(p1, Offset(300f, 400f), nowMs = 5_100L, isCanceled = true)
        val result = filter.onPointerUp(p2, Offset(380f, 400f), nowMs = 5_110L, isCanceled = true)
        assertThat(result).isEqualTo(MultiFingerTapAction.NONE)
    }

    @Test
    fun fingerDriftBeyond12dpIsRejected() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val p1 = PointerId(1L)
        val p2 = PointerId(2L)

        filter.onPointerDown(p1, PointerType.Touch, Offset(300f, 400f), nowMs = 5_000L)
        filter.onPointerDown(p2, PointerType.Touch, Offset(380f, 400f), nowMs = 5_020L)
        // Move finger 1 by 30 px = 15 dp (> 12 dp)
        filter.onPointerMove(p1, Offset(330f, 400f), nowMs = 5_060L)

        filter.onPointerUp(p1, Offset(330f, 400f), nowMs = 5_100L)
        val result = filter.onPointerUp(p2, Offset(380f, 400f), nowMs = 5_110L)
        assertThat(result).isEqualTo(MultiFingerTapAction.NONE)
    }

    @Test
    fun wideHandWristSpanOver140dpIsRejected() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val p1 = PointerId(1L)
        val p2 = PointerId(2L)

        // 340 px = 170 dp apart (> 140 dp)
        filter.onPointerDown(p1, PointerType.Touch, Offset(200f, 400f), nowMs = 5_000L)
        filter.onPointerDown(p2, PointerType.Touch, Offset(540f, 400f), nowMs = 5_020L)

        filter.onPointerUp(p1, Offset(200f, 400f), nowMs = 5_100L)
        val result = filter.onPointerUp(p2, Offset(540f, 400f), nowMs = 5_110L)
        assertThat(result).isEqualTo(MultiFingerTapAction.NONE)
    }

    @Test
    fun touchDuringStylusHoverIsStrictlyRejected() {
        val filter = MultiFingerTapPalmFilter(density = density)
        filter.onStylusHoverEnter(nowMs = 4_900L)

        val p1 = PointerId(1L)
        val p2 = PointerId(2L)
        filter.onPointerDown(p1, PointerType.Touch, Offset(300f, 400f), nowMs = 5_000L)
        filter.onPointerDown(p2, PointerType.Touch, Offset(380f, 400f), nowMs = 5_020L)
        filter.onPointerUp(p1, Offset(300f, 400f), nowMs = 5_090L)
        val duringHover = filter.onPointerUp(p2, Offset(380f, 400f), nowMs = 5_100L)
        assertThat(duringHover).isEqualTo(MultiFingerTapAction.NONE)

        // Once stylus exits hover, crisp 2-finger tap passes
        filter.onStylusHoverExit(nowMs = 5_200L)
        filter.onPointerDown(PointerId(3L), PointerType.Touch, Offset(300f, 400f), nowMs = 5_300L)
        filter.onPointerDown(PointerId(4L), PointerType.Touch, Offset(380f, 400f), nowMs = 5_320L)
        filter.onPointerUp(PointerId(3L), Offset(300f, 400f), nowMs = 5_390L)
        val afterHover = filter.onPointerUp(PointerId(4L), Offset(380f, 400f), nowMs = 5_400L)
        assertThat(afterHover).isEqualTo(MultiFingerTapAction.TWO_FINGER_UNDO)
    }

    @Test
    fun touchWithin500msPostStylusCooldownIsRejectedAndPassesAfterCooldown() {
        val filter = MultiFingerTapPalmFilter(density = density)
        val stylus = PointerId(99L)

        filter.onStylusDown(stylus, nowMs = 1_000L)
        filter.onStylusUp(stylus, nowMs = 1_200L)

        // 300 ms after stylus lift (< 500 ms cooldown) -> REJECTED
        filter.onPointerDown(PointerId(1L), PointerType.Touch, Offset(300f, 400f), nowMs = 1_500L)
        filter.onPointerDown(PointerId(2L), PointerType.Touch, Offset(380f, 400f), nowMs = 1_520L)
        filter.onPointerUp(PointerId(1L), Offset(300f, 400f), nowMs = 1_580L)
        val insideCooldown = filter.onPointerUp(PointerId(2L), Offset(380f, 400f), nowMs = 1_590L)
        assertThat(insideCooldown).isEqualTo(MultiFingerTapAction.NONE)

        // 550 ms after stylus lift (> 500 ms cooldown) -> PASSES
        filter.onPointerDown(PointerId(3L), PointerType.Touch, Offset(300f, 400f), nowMs = 1_750L)
        filter.onPointerDown(PointerId(4L), PointerType.Touch, Offset(380f, 400f), nowMs = 1_770L)
        filter.onPointerUp(PointerId(3L), Offset(300f, 400f), nowMs = 1_830L)
        val afterCooldown = filter.onPointerUp(PointerId(4L), Offset(380f, 400f), nowMs = 1_840L)
        assertThat(afterCooldown).isEqualTo(MultiFingerTapAction.TWO_FINGER_UNDO)
    }

    @Test
    fun disabledSettingSuppressesUndoAndRedo() {
        val filter = MultiFingerTapPalmFilter(density = density)
        filter.onPointerDown(PointerId(1L), PointerType.Touch, Offset(300f, 400f), nowMs = 5_000L)
        filter.onPointerDown(PointerId(2L), PointerType.Touch, Offset(380f, 400f), nowMs = 5_020L)
        filter.onPointerUp(PointerId(1L), Offset(300f, 400f), nowMs = 5_090L, enabled = false)
        val res = filter.onPointerUp(PointerId(2L), Offset(380f, 400f), nowMs = 5_100L, enabled = false)
        assertThat(res).isEqualTo(MultiFingerTapAction.NONE)
    }

    @Test
    fun inputRouterEndToEndCrispTwoAndThreeFingerTapsFireUndoAndRedoAndRespectCooldown() {
        val router = InputRouterState(xdpi = 320f, density = 2.0f)
        var undoCount = 0
        var redoCount = 0
        val callbacks = testCallbacks(
            onUndo = { undoCount++ },
            onRedo = { redoCount++ },
        )

        // 1. Crisp 2-finger tap -> fires Undo
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(1L, PointerType.Touch, Offset(300f, 400f), pressed = true, prevPressed = false),
                    fakeChange(2L, PointerType.Touch, Offset(390f, 400f), pressed = true, prevPressed = false),
                ),
            ),
            nowMs = 2_000L,
            callbacks = callbacks,
        )
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(1L, PointerType.Touch, Offset(302f, 401f), pressed = false, prevPressed = true),
                    fakeChange(2L, PointerType.Touch, Offset(391f, 401f), pressed = false, prevPressed = true),
                ),
            ),
            nowMs = 2_110L,
            callbacks = callbacks,
        )
        assertThat(undoCount).isEqualTo(1)
        assertThat(redoCount).isEqualTo(0)

        // 2. Crisp 3-finger tap -> fires Redo
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(10L, PointerType.Touch, Offset(300f, 400f), pressed = true, prevPressed = false),
                    fakeChange(11L, PointerType.Touch, Offset(380f, 400f), pressed = true, prevPressed = false),
                    fakeChange(12L, PointerType.Touch, Offset(460f, 405f), pressed = true, prevPressed = false),
                ),
            ),
            nowMs = 3_000L,
            callbacks = callbacks,
        )
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(10L, PointerType.Touch, Offset(300f, 400f), pressed = false, prevPressed = true),
                    fakeChange(11L, PointerType.Touch, Offset(380f, 400f), pressed = false, prevPressed = true),
                    fakeChange(12L, PointerType.Touch, Offset(460f, 405f), pressed = false, prevPressed = true),
                ),
            ),
            nowMs = 3_120L,
            callbacks = callbacks,
        )
        assertThat(undoCount).isEqualTo(1)
        assertThat(redoCount).isEqualTo(1)

        // 3. Stylus stroke followed 200 ms later by 2-finger tap -> REJECTED by 500 ms cooldown
        router.processInitialPass(
            PointerEvent(listOf(fakeChange(50L, PointerType.Stylus, Offset(500f, 500f), pressed = true, prevPressed = false))),
            nowMs = 4_000L,
            callbacks = callbacks,
        )
        router.processInitialPass(
            PointerEvent(listOf(fakeChange(50L, PointerType.Stylus, Offset(520f, 500f), pressed = false, prevPressed = true))),
            nowMs = 4_100L,
            callbacks = callbacks,
        )
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(60L, PointerType.Touch, Offset(300f, 400f), pressed = true, prevPressed = false),
                    fakeChange(61L, PointerType.Touch, Offset(380f, 400f), pressed = true, prevPressed = false),
                ),
            ),
            nowMs = 4_300L,
            callbacks = callbacks,
        )
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(60L, PointerType.Touch, Offset(300f, 400f), pressed = false, prevPressed = true),
                    fakeChange(61L, PointerType.Touch, Offset(380f, 400f), pressed = false, prevPressed = true),
                ),
            ),
            nowMs = 4_380L,
            callbacks = callbacks,
        )
        assertThat(undoCount).isEqualTo(1)
    }
}
