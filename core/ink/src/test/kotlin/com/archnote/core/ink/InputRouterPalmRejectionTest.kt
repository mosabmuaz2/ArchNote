package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Spike S-1 / AC-1.2 & AC-1.3 unit verification for Hardware Palm Rejection in InputRouterState.
 */
class InputRouterPalmRejectionTest {

    private fun fakeChange(
        id: Long,
        type: PointerType,
        pos: Offset = Offset(100f, 100f),
        pressed: Boolean = true,
        prevPressed: Boolean = false,
    ): PointerInputChange = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 1000L,
        position = pos,
        pressed = pressed,
        pressure = 0.5f,
        previousUptimeMillis = 990L,
        previousPosition = pos,
        previousPressed = prevPressed,
        isInitiallyConsumed = false,
        type = type,
    )

    @Test
    fun twoHundredFingerSequencesNeverRouteToInkFallthrough() {
        val router = InputRouterState(xdpi = 264f)
        for (i in 1..200) {
            val touchChange = fakeChange(id = i.toLong(), type = PointerType.Touch)
            val route = router.classifyNewPointer(
                change = touchChange,
                motionEvent = null,
                nowMs = 10_000L + i * 100L,
                isStylusInkingTool = true,
                isLassoTool = false,
                isEraserTool = false,
            )
            assertThat(route).isNotEqualTo(PointerRoute.STYLUS_INK_FALLTHROUGH)
            assertThat(router.allowNextStylusBrush).isFalse()
        }
    }

    @Test
    fun stylusWithPenToolRoutesToInkFallthroughAndEnablesNextBrush() {
        val router = InputRouterState(xdpi = 264f)
        val stylus = fakeChange(id = 1L, type = PointerType.Stylus)
        val route = router.classifyNewPointer(
            change = stylus,
            motionEvent = null,
            nowMs = 5_000L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
        )
        assertThat(route).isEqualTo(PointerRoute.STYLUS_INK_FALLTHROUGH)
        assertThat(router.allowNextStylusBrush).isTrue()
    }

    @Test
    fun concurrentTouchWhileStylusActiveIsIgnoredAsPalmOrGrace() {
        val router = InputRouterState(xdpi = 264f)
        router.classifyNewPointer(
            change = fakeChange(id = 1L, type = PointerType.Stylus),
            motionEvent = null,
            nowMs = 5_000L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
        )
        val palmTouch = fakeChange(id = 2L, type = PointerType.Touch)
        val route = router.classifyNewPointer(
            change = palmTouch,
            motionEvent = null,
            nowMs = 5_050L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
        )
        assertThat(route).isEqualTo(PointerRoute.IGNORED_PALM_OR_GRACE)
    }

    @Test
    fun stylusEraserEndRoutesToEraserEvenWhenPenToolSelected() {
        val router = InputRouterState(xdpi = 264f)
        val eraserEnd = fakeChange(id = 3L, type = PointerType.Eraser)
        val route = router.classifyNewPointer(
            change = eraserEnd,
            motionEvent = null,
            nowMs = 6_000L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
        )
        assertThat(route).isEqualTo(PointerRoute.STYLUS_ERASER)
        assertThat(router.allowNextStylusBrush).isFalse()
    }

    @Test
    fun cameraFocalPointRemainsLockedDuringPinchZoom() {
        val camera = CameraState(pxPerUnit = 1.0f, initialZoom = 1.0f, initialPanX = 100f, initialPanY = 200f)
        val focal = Offset(450f, 320f)
        val worldBefore = camera.screenToWorld(focal.x, focal.y)

        camera.applyPanZoom(
            centroid = focal,
            panDelta = Offset.Zero,
            zoomFactor = 2.5f,
            viewportWidth = 2000f,
            viewportHeight = 1400f,
            pageWidthUnits = 2100f,
            pageHeightUnits = 2970f,
        )

        val screenAfter = camera.worldToScreen(worldBefore.x, worldBefore.y)
        assertThat(screenAfter.x).isWithin(0.5f).of(focal.x)
        assertThat(screenAfter.y).isWithin(0.5f).of(focal.y)
        assertThat(camera.zoom).isWithin(0.01f).of(2.5f)
    }
}
