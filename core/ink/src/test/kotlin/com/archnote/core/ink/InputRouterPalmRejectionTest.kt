package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.archnote.core.model.ShapeKind
import com.archnote.core.sketch.Point2D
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

    @Test
    fun pinchToSingleFingerLiftoffProducesZeroPanJumpAndSuppressesPostPinchDrift() {
        val router = InputRouterState(xdpi = 290f)
        val camera = CameraState(pxPerUnit = 290f / 254f)
        camera.ensureInitializedForPage("p1", 1840f, 2944f)

        var panZoomCallCount = 0
        val callbacks = InputRouterState.Callbacks(
            isStylusInkingTool = { true },
            isHighlighterTool = { false },
            isLassoTool = { false },
            isEraserTool = { false },
            screenToWorld = { camera.screenToWorld(it.x, it.y) },
            onStylusDown = {},
            onEraseStart = {},
            onEraseMove = {},
            onEraseEnd = {},
            onLassoDown = {},
            onLassoMove = {},
            onLassoUp = {},
            onPanZoomStart = { camera.beginGesture() },
            onPanZoom = { prevC, newC, zf ->
                panZoomCallCount++
                camera.applyFocalPanZoom(prevC, newC, zf, 1840f, 2944f, 2100f, 2970f)
            },
            onPanZoomEnd = { camera.endGesture() },
            onSingleFingerTap = {},
            onDoubleFingerTap = {},
            onTwoFingerTapUndo = {},
            onThreeFingerTapRedo = {},
        )

        // Step 1: Finger 1 down at (400, 800), Finger 2 down at (1000, 800)
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(1L, PointerType.Touch, Offset(400f, 800f), pressed = true, prevPressed = false),
                    fakeChange(2L, PointerType.Touch, Offset(1000f, 800f), pressed = true, prevPressed = false),
                ),
            ),
            nowMs = 1000L,
            callbacks = callbacks,
        )

        // Step 2: Two-finger pinch outward (spread 300 -> 450, centroid fixed at (700, 800))
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(1L, PointerType.Touch, Offset(250f, 800f), pressed = true, prevPressed = true),
                    fakeChange(2L, PointerType.Touch, Offset(1150f, 800f), pressed = true, prevPressed = true),
                ),
            ),
            nowMs = 1016L,
            callbacks = callbacks,
        )
        assertThat(panZoomCallCount).isEqualTo(1)
        val zoomAfterPinch = camera.zoom
        val panXAfterPinch = camera.panX
        val panYAfterPinch = camera.panY

        // Step 3: Finger 2 lifts while Finger 1 stays down (previously caused a 450 px centroid jump!)
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(1L, PointerType.Touch, Offset(250f, 800f), pressed = true, prevPressed = true),
                    fakeChange(2L, PointerType.Touch, Offset(1150f, 800f), pressed = false, prevPressed = true),
                ),
            ),
            nowMs = 1032L,
            callbacks = callbacks,
        )
        assertThat(camera.zoom).isWithin(0.0001f).of(zoomAfterPinch)
        assertThat(camera.panX).isWithin(0.0001f).of(panXAfterPinch)
        assertThat(camera.panY).isWithin(0.0001f).of(panYAfterPinch)

        // Step 4: Remaining Finger 1 drags 80 px within 120 ms AND even after 120 ms before lifting ->
        // single-finger pan stays suppressed until a fresh gesture starts!
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(1L, PointerType.Touch, Offset(330f, 860f), pressed = true, prevPressed = true),
                ),
            ),
            nowMs = 1060L,
            callbacks = callbacks,
        )
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(1L, PointerType.Touch, Offset(390f, 900f), pressed = true, prevPressed = true),
                ),
            ),
            nowMs = 1200L,
            callbacks = callbacks,
        )
        assertThat(panZoomCallCount).isEqualTo(1)
        assertThat(camera.panX).isWithin(0.0001f).of(panXAfterPinch)
        assertThat(camera.panY).isWithin(0.0001f).of(panYAfterPinch)

        // Step 5: Finger 1 lifts -> gesture ends cleanly with zero drift
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(1L, PointerType.Touch, Offset(390f, 900f), pressed = false, prevPressed = true),
                ),
            ),
            nowMs = 1216L,
            callbacks = callbacks,
        )
        assertThat(camera.panX).isWithin(0.0001f).of(panXAfterPinch)
        assertThat(camera.panY).isWithin(0.0001f).of(panYAfterPinch)
    }

    @Test
    fun holdToSnapCancelsWetStrokeConsumesAdjustmentsAndCommitsOnLift() {
        val router = InputRouterState(xdpi = 264f, holdRadiusPx = 18f, holdMs = 400L)
        var cancelWetCount = 0
        var latestPreview: SnapPreview? = null
        val committed = ArrayList<com.archnote.core.sketch.RecognizedShape>()

        val callbacks = InputRouterState.Callbacks(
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
            onTwoFingerTapUndo = {},
            onThreeFingerTapRedo = {},
            onSnapPreview = { latestPreview = it },
            onCancelWetStroke = { cancelWetCount++ },
            onCommitSnappedShape = { committed.add(it) },
        )

        // Stylus DOWN + moves along horizontal line >= 100 units (falls through unconsumed to InProgressStrokes)
        val down = fakeChange(1L, PointerType.Stylus, Offset(100f, 200f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(down)), nowMs = 1000L, callbacks = callbacks)
        assertThat(down.isConsumed).isFalse()

        for (step in 1..4) {
            val move = fakeChange(1L, PointerType.Stylus, Offset(100f + step * 50f, 200f), pressed = true, prevPressed = true)
            router.processInitialPass(PointerEvent(listOf(move)), nowMs = 1000L + step * 16L, callbacks = callbacks)
            assertThat(move.isConsumed).isFalse()
        }

        // Stylus dwells for 400 ms -> snap locks in, wet stroke is cancelled immediately, ghost appears
        router.tick(nowMs = 1064L + 400L, callbacks = callbacks)
        assertThat(cancelWetCount).isEqualTo(1)
        assertThat(latestPreview?.shape?.kind).isEqualTo(ShapeKind.LINE)

        // Adjusting endpoint after lock-in is consumed so InProgressStrokes cancels/ignores it, while ghost updates
        val adjust = fakeChange(1L, PointerType.Stylus, Offset(400f, 204f), pressed = true, prevPressed = true)
        router.processInitialPass(PointerEvent(listOf(adjust)), nowMs = 1500L, callbacks = callbacks)
        assertThat(adjust.isConsumed).isTrue()
        assertThat(latestPreview?.shape?.points?.get(1)?.x).isWithin(1f).of(400f)

        // Lifting stylus consumes UP, clears ghost, and commits the VectorShape once
        val up = fakeChange(1L, PointerType.Stylus, Offset(400f, 204f), pressed = false, prevPressed = true)
        router.processInitialPass(PointerEvent(listOf(up)), nowMs = 1520L, callbacks = callbacks)
        assertThat(up.isConsumed).isTrue()
        assertThat(latestPreview).isNull()
        assertThat(committed).hasSize(1)
        assertThat(committed.first().kind).isEqualTo(ShapeKind.LINE)
        assertThat(router.consumeSuppressFinishedWetStroke()).isTrue()
        assertThat(router.consumeSuppressFinishedWetStroke()).isFalse()
    }

    @Test
    fun stylusTapInsideChromeOverlayDoesNotDismissPopoverOrStartInkWhileBareCanvasTapDismisses() {
        val router = InputRouterState(xdpi = 264f)
        var stylusDownCount = 0
        val chromeRect = androidx.compose.ui.geometry.Rect(100f, 100f, 500f, 500f)

        val callbacks = InputRouterState.Callbacks(
            isStylusInkingTool = { true },
            isHighlighterTool = { false },
            isLassoTool = { false },
            isEraserTool = { false },
            screenToWorld = { Point2D(it.x, it.y) },
            isPointInChromeOverlay = { pos -> chromeRect.contains(pos) },
            onStylusDown = { stylusDownCount++ },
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
            onTwoFingerTapUndo = {},
            onThreeFingerTapRedo = {},
        )

        // Stylus down INSIDE popover/chrome bounds: consumed (never hits wet ink) and NEVER calls onStylusDown
        val insideDown = fakeChange(10L, PointerType.Stylus, Offset(250f, 250f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(insideDown)), nowMs = 2000L, callbacks = callbacks)
        assertThat(insideDown.isConsumed).isTrue()
        assertThat(router.allowNextStylusBrush).isFalse()
        assertThat(stylusDownCount).isEqualTo(0)

        val insideUp = fakeChange(10L, PointerType.Stylus, Offset(250f, 250f), pressed = false, prevPressed = true)
        router.processInitialPass(PointerEvent(listOf(insideUp)), nowMs = 2030L, callbacks = callbacks)
        assertThat(insideUp.isConsumed).isTrue()

        // Stylus down on bare canvas OUTSIDE chrome bounds: falls through to wet ink AND dismisses popover
        val outsideDown = fakeChange(11L, PointerType.Stylus, Offset(700f, 700f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(outsideDown)), nowMs = 2100L, callbacks = callbacks)
        assertThat(outsideDown.isConsumed).isFalse()
        assertThat(router.allowNextStylusBrush).isTrue()
        assertThat(stylusDownCount).isEqualTo(1)
    }

    @Test
    fun selectionHandlesRespondToBothStylusAndTouchWithoutDrawingInk() {
        val router = InputRouterState(xdpi = 264f)
        val handleCenter = Offset(400f, 400f)
        var handleDowns = 0
        var handleMoves = 0
        var handleUps = 0
        var stylusDownDismissCalls = 0

        val callbacks = InputRouterState.Callbacks(
            isStylusInkingTool = { true },
            isHighlighterTool = { false },
            isLassoTool = { false },
            isEraserTool = { false },
            screenToWorld = { Point2D(it.x, it.y) },
            hitTestSelectionHandle = { pos ->
                kotlin.math.hypot((pos.x - handleCenter.x).toDouble(), (pos.y - handleCenter.y).toDouble()) <= 48.0
            },
            onSelectionHandleDown = { handleDowns++ },
            onSelectionHandleMove = { handleMoves++ },
            onSelectionHandleUp = { handleUps++ },
            onStylusDown = { stylusDownDismissCalls++ },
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
            onTwoFingerTapUndo = {},
            onThreeFingerTapRedo = {},
        )

        // 1. Stylus drags selection handle -> routed to handle, NOT ink, and does NOT dismiss selection bar
        val sDown = fakeChange(20L, PointerType.Stylus, Offset(405f, 402f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(sDown)), nowMs = 3000L, callbacks = callbacks)
        assertThat(sDown.isConsumed).isTrue()
        assertThat(router.allowNextStylusBrush).isFalse()
        assertThat(stylusDownDismissCalls).isEqualTo(0)

        val sMove = fakeChange(20L, PointerType.Stylus, Offset(520f, 410f), pressed = true, prevPressed = true)
        router.processInitialPass(PointerEvent(listOf(sMove)), nowMs = 3016L, callbacks = callbacks)
        val sUp = fakeChange(20L, PointerType.Stylus, Offset(520f, 410f), pressed = false, prevPressed = true)
        router.processInitialPass(PointerEvent(listOf(sUp)), nowMs = 3032L, callbacks = callbacks)
        assertThat(handleDowns).isEqualTo(1)
        assertThat(handleMoves).isEqualTo(1)
        assertThat(handleUps).isEqualTo(1)

        // 2. Finger/Touch drags selection handle after 1200 ms grace window -> also works seamlessly
        val tDown = fakeChange(21L, PointerType.Touch, Offset(398f, 396f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(tDown)), nowMs = 4500L, callbacks = callbacks)
        assertThat(tDown.isConsumed).isTrue()
        assertThat(router.allowNextStylusBrush).isFalse()

        val tMove = fakeChange(21L, PointerType.Touch, Offset(460f, 420f), pressed = true, prevPressed = true)
        router.processInitialPass(PointerEvent(listOf(tMove)), nowMs = 4516L, callbacks = callbacks)
        val tUp = fakeChange(21L, PointerType.Touch, Offset(460f, 420f), pressed = false, prevPressed = true)
        router.processInitialPass(PointerEvent(listOf(tUp)), nowMs = 4532L, callbacks = callbacks)
        assertThat(handleDowns).isEqualTo(2)
        assertThat(handleMoves).isEqualTo(2)
        assertThat(handleUps).isEqualTo(2)
    }

    @Test
    fun inkAndEraserStylusDownOutsideHandlesImmediatelyClearsSelectionWhileHandlesAndChromeDoNot() {
        val router = InputRouterState(xdpi = 264f)
        var autoDeselectCalls = 0
        var inHandleZone = false
        var inChromeZone = false
        var handleDownCount = 0

        val callbacks = InputRouterState.Callbacks(
            isStylusInkingTool = { true },
            isHighlighterTool = { false },
            isLassoTool = { false },
            isEraserTool = { false },
            screenToWorld = { Point2D(it.x, it.y) },
            isPointInChromeOverlay = { inChromeZone },
            hitTestSelectionHandle = { inHandleZone },
            onSelectionHandleDown = { handleDownCount++ },
            onInkOrEraseDown = { autoDeselectCalls++ },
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
            onTwoFingerTapUndo = {},
            onThreeFingerTapRedo = {},
        )

        // 1. Tapping inside chrome pill -> does NOT trigger auto-deselect
        inChromeZone = true
        val chromeDown = fakeChange(30L, PointerType.Stylus, Offset(120f, 120f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(chromeDown)), nowMs = 5000L, callbacks = callbacks)
        router.processInitialPass(
            PointerEvent(listOf(fakeChange(30L, PointerType.Stylus, Offset(120f, 120f), pressed = false, prevPressed = true))),
            nowMs = 5020L,
            callbacks = callbacks,
        )
        assertThat(autoDeselectCalls).isEqualTo(0)
        inChromeZone = false

        // 2. Tapping a selection handle (and concurrent second pointer during handle drag) -> does NOT trigger auto-deselect
        inHandleZone = true
        val hDown = fakeChange(31L, PointerType.Stylus, Offset(300f, 300f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(hDown)), nowMs = 5100L, callbacks = callbacks)
        val strayPalm = fakeChange(32L, PointerType.Touch, Offset(350f, 350f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(strayPalm)), nowMs = 5110L, callbacks = callbacks)
        assertThat(strayPalm.isConsumed).isTrue()
        assertThat(handleDownCount).isEqualTo(1)
        assertThat(autoDeselectCalls).isEqualTo(0)
        router.processInitialPass(
            PointerEvent(
                listOf(
                    fakeChange(31L, PointerType.Stylus, Offset(310f, 310f), pressed = false, prevPressed = true),
                    fakeChange(32L, PointerType.Touch, Offset(350f, 350f), pressed = false, prevPressed = true),
                ),
            ),
            nowMs = 5130L,
            callbacks = callbacks,
        )
        inHandleZone = false

        // 3. Stylus pen down on bare paper -> fires onInkOrEraseDown synchronously on frame 0 and falls through to ink!
        val inkDown = fakeChange(33L, PointerType.Stylus, Offset(600f, 600f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(inkDown)), nowMs = 5200L, callbacks = callbacks)
        assertThat(autoDeselectCalls).isEqualTo(1)
        assertThat(inkDown.isConsumed).isFalse()
        assertThat(router.allowNextStylusBrush).isTrue()
        router.processInitialPass(
            PointerEvent(listOf(fakeChange(33L, PointerType.Stylus, Offset(610f, 610f), pressed = false, prevPressed = true))),
            nowMs = 5220L,
            callbacks = callbacks,
        )

        // 4. Stylus eraser end down on bare paper -> also fires onInkOrEraseDown synchronously
        val eraserDown = fakeChange(34L, PointerType.Eraser, Offset(650f, 650f), pressed = true, prevPressed = false)
        router.processInitialPass(PointerEvent(listOf(eraserDown)), nowMs = 5300L, callbacks = callbacks)
        assertThat(autoDeselectCalls).isEqualTo(2)
    }
}
