package com.archnote.core.ink

import android.os.Build
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.archnote.core.designsystem.ArchNoteMotion
import com.archnote.core.model.ShapeToolKind
import com.archnote.core.sketch.HoldDwellTracker
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.RecognizedShape
import com.archnote.core.sketch.RulerEdge
import com.archnote.core.sketch.RulerMath
import com.archnote.core.sketch.RulerState
import com.archnote.core.sketch.ShapeGeometry
import com.archnote.core.sketch.ShapeRecognizer
import com.archnote.core.sketch.ShapeState
import com.archnote.core.sketch.ShapeToolEngine
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Live hold-to-snap / shapes tool ghost: the snapped [shape], optional angle/length [badge], and magnetic snap rings. */
data class SnapPreview(
    val shape: RecognizedShape,
    val badge: String?,
    val snapIndicators: List<Point2D> = emptyList(),
)

/**
 * Pure, testable decision state for Spike S-1 / ADR-06 Hardware Palm Rejection & Input Routing.
 *
 * INVARIANT:
 * - Touch (`PointerType.Touch`) pointers are ALWAYS consumed in `PointerEventPass.Initial`
 *   so they can NEVER fall through to `InProgressStrokes`.
 * - Only `PointerType.Stylus` when [isStylusInkingTool] is true and neither eraser end nor
 *   primary barrel button is active falls through unconsumed to `InProgressStrokes`.
 * - Resting palm (`touchMajor >= 12 mm`), `FLAG_CANCELED`, or any touch during active stylus
 *   or within 500 ms stylus grace window is ignored for its entire pointer lifetime.
 */
enum class PointerRoute {
    STYLUS_INK_FALLTHROUGH,
    STYLUS_RULER_DRAW,
    STYLUS_SHAPE_DRAW,
    STYLUS_ERASER,
    STYLUS_LASSO,
    STYLUS_TEXT_TAP,
    LASER_POINTER,
    TOUCH_NAVIGATION,
    TOUCH_RULER_MANIPULATE,
    CHROME_BLOCKED,
    SELECTION_HANDLE_DRAG,
    IGNORED_PALM_OR_GRACE,
}

class InputRouterState(
    private val xdpi: Float,
    private val touchSlopPx: Float = 18f,
    stylusGraceWindowMs: Long = ArchNoteMotion.STYLUS_GRACE_WINDOW_MS,
    holdRadiusPx: Float = 18f,
    holdMs: Long = HOLD_TO_SNAP_MS,
    density: Float = xdpi / 160f,
) {
    @Volatile
    private var stylusGraceWindowMs: Long = stylusGraceWindowMs

    val multiFingerFilter: MultiFingerTapPalmFilter = MultiFingerTapPalmFilter(
        density = density,
        stylusCooldownMs = stylusGraceWindowMs,
    )
    val pageSwipeController: PageSwipeController = PageSwipeController(
        density = density,
        touchSlopPx = touchSlopPx,
        stylusCooldownMs = stylusGraceWindowMs,
    )
    // Hold-to-snap (PROJECT_SPEC Phase 2): never consumes events; observes the pen path while ink falls through.
    private val minHoldScreenDiagPx = MIN_HOLD_SCREEN_DIAG_DP * density
    private val holdTracker = HoldDwellTracker(holdRadiusPx, holdMs)

    fun updateHoldToShapeDelayMs(delayMs: Long) {
        holdTracker.holdMs = delayMs.coerceIn(350L, 800L)
    }

    fun updatePalmCooldownMs(cooldownMs: Long) {
        val safe = cooldownMs.coerceIn(300L, 2_000L)
        stylusGraceWindowMs = safe
        multiFingerFilter.stylusCooldownMs = safe
        pageSwipeController.stylusCooldownMs = safe
    }
    private val shapeRecognizer = ShapeRecognizer()
    private val holdPoints = ArrayList<Point2D>()
    private var holdScreenMinX = Float.POSITIVE_INFINITY
    private var holdScreenMaxX = Float.NEGATIVE_INFINITY
    private var holdScreenMinY = Float.POSITIVE_INFINITY
    private var holdScreenMaxY = Float.NEGATIVE_INFINITY
    private var holdActive = false
    private var snapShape: RecognizedShape? = null

    @Volatile
    private var committedSnap: RecognizedShape? = null

    @Volatile
    private var suppressNextFinishedWetStroke: Boolean = false

    /** True while a dwell timer is armed, so the caller should poll [tick] even without pointer events. */
    val needsTick: Boolean get() = holdActive && snapShape == null && !holdTracker.fired

    /** Returns (once) the shape committed by the last lift; the matching wet stroke must be discarded. */
    fun consumeSnappedShape(): RecognizedShape? {
        val s = committedSnap
        committedSnap = null
        return s
    }

    /** Returns (once) whether the next wet stroke finish callback came from a hold-to-snap cancellation. */
    fun consumeSuppressFinishedWetStroke(): Boolean {
        val v = suppressNextFinishedWetStroke
        suppressNextFinishedWetStroke = false
        return v
    }

    fun tick(nowMs: Long, callbacks: Callbacks) {
        if (holdActive && snapShape == null && holdTracker.poll(nowMs)) trySnap(callbacks)
    }

    private fun trySnap(callbacks: Callbacks) {
        if (!callbacks.isHoldToSnapEnabled()) return
        val screenDiag = hypot(
            (holdScreenMaxX - holdScreenMinX).toDouble(),
            (holdScreenMaxY - holdScreenMinY).toDouble(),
        ).toFloat()
        if (!screenDiag.isFinite() || screenDiag < minHoldScreenDiagPx) return
        // Fail-safe boundary: any unexpected geometry edge case leaves the raw wet ink stroke intact.
        val result = runCatching {
            val rawShape = shapeRecognizer.recognize(holdPoints) ?: return@runCatching null
            val snapped = if (callbacks.isSnapToShapesEnabled()) {
                ShapeToolEngine.snapShapeToNeighbors(rawShape, callbacks.getExistingShapesForSnap())
            } else {
                com.archnote.core.sketch.ShapeBuildResult(rawShape)
            }
            val pts = snapped.shape.points
            if (!ShapeGeometry.isValidPointCount(snapped.shape.kind, pts.size) ||
                pts.any { !it.x.isFinite() || !it.y.isFinite() }
            ) {
                return@runCatching null
            }
            snapped
        }.getOrNull() ?: return
        snapShape = result.shape
        // Do NOT cancel/discard the live wet stroke here — keep it intact until
        // onCommitSnappedShape actually inserts a replacement shape on pen lift.
        callbacks.onSnapHaptic()
        callbacks.onSnapPreview(SnapPreview(result.shape, badgeFor(result.shape), result.snapIndicators))
    }

    private fun badgeFor(shape: RecognizedShape): String? = when (shape.kind) {
        com.archnote.core.model.ShapeKind.LINE, com.archnote.core.model.ShapeKind.ARROW ->
            if (shape.points.size >= 2) ShapeGeometry.lineBadge(shape.points[0], shape.points[1]) else null
        else -> null
    }

    private fun adjustSnappedEndpoint(world: Point2D, callbacks: Callbacks) {
        if (!world.x.isFinite() || !world.y.isFinite()) return
        val shape = snapShape ?: return
        if (shape.kind != com.archnote.core.model.ShapeKind.LINE &&
            shape.kind != com.archnote.core.model.ShapeKind.ARROW
        ) {
            return
        }
        if (shape.points.size < 2) return
        val start = shape.points[0]
        val end = ShapeRecognizer.snapEndpoint(start, world)
        if (!end.x.isFinite() || !end.y.isFinite() || end == shape.points[1]) return
        val updated = shape.copy(points = listOf(start, end))
        snapShape = updated
        callbacks.onSnapPreview(SnapPreview(updated, badgeFor(updated)))
    }

    private fun beginHold(world: Point2D, position: Offset, nowMs: Long) {
        holdPoints.clear()
        holdPoints.add(world)
        holdScreenMinX = position.x
        holdScreenMaxX = position.x
        holdScreenMinY = position.y
        holdScreenMaxY = position.y
        snapShape = null
        committedSnap = null
        suppressNextFinishedWetStroke = false
        holdActive = true
        holdTracker.start(position.x, position.y, nowMs)
    }

    private fun continueHold(change: PointerInputChange, nowMs: Long, callbacks: Callbacks) {
        if (!holdActive) return
        for (h in change.historical) {
            val hp = h.position
            if (hp.x < holdScreenMinX) holdScreenMinX = hp.x
            if (hp.x > holdScreenMaxX) holdScreenMaxX = hp.x
            if (hp.y < holdScreenMinY) holdScreenMinY = hp.y
            if (hp.y > holdScreenMaxY) holdScreenMaxY = hp.y
            if (holdPoints.size < MAX_HOLD_POINTS) holdPoints.add(callbacks.screenToWorld(hp))
        }
        val pos = change.position
        if (pos.x < holdScreenMinX) holdScreenMinX = pos.x
        if (pos.x > holdScreenMaxX) holdScreenMaxX = pos.x
        if (pos.y < holdScreenMinY) holdScreenMinY = pos.y
        if (pos.y > holdScreenMaxY) holdScreenMaxY = pos.y
        val world = callbacks.screenToWorld(pos)
        if (holdPoints.size < MAX_HOLD_POINTS) holdPoints.add(world)
        if (snapShape == null) {
            holdTracker.move(pos.x, pos.y, nowMs)
            if (holdTracker.poll(nowMs)) trySnap(callbacks)
        } else {
            adjustSnappedEndpoint(world, callbacks)
        }
    }

    private fun endHold(callbacks: Callbacks): Boolean {
        val shape = snapShape
        var shapeInserted = false
        if (shape != null) {
            callbacks.onSnapPreview(null)
            val committed = callbacks.onCommitSnappedShape(shape)
            if (committed) {
                shapeInserted = true
                callbacks.onCancelWetStroke()
                callbacks.onSnapCommitHaptic()
            }
        }
        snapShape = null
        holdActive = false
        holdTracker.reset()
        return shapeInserted
    }
    // Dedicated Shapes Tool drag state
    private var shapeDrawStartWorld: Point2D? = null
    private val shapeDrawRawPoints = ArrayList<Point2D>(256)
    private var shapeDrawPreview: com.archnote.core.sketch.ShapeBuildResult? = null
    private var activeLaserPointerId: PointerId? = null

    private val pointerRoutes = HashMap<PointerId, PointerRoute>()
    private val activeStylusPointers = HashSet<PointerId>()
    private var activeHandlePointerId: PointerId? = null
    private var lastStylusUpTimeMs: Long = Long.MIN_VALUE
    var isStylusHovering: Boolean = false
        private set
    private val textTapDownPositions = HashMap<PointerId, Offset>()

    // Multi-touch tap & pinch-lift stability tracking
    private val activeNavTouchPositions = LinkedHashMap<PointerId, Offset>()
    private val activeNavTouchDownPositions = HashMap<PointerId, Offset>()
    private var navGestureStartTimeMs: Long = 0L
    private var navMaxPointerCount: Int = 0
    private var navMovedBeyondSlop: Boolean = false
    private var pinchOccurredInGesture: Boolean = false
    private var panSuppressedUntilMs: Long = Long.MIN_VALUE
    private var lastSingleTapUpTimeMs: Long = Long.MIN_VALUE
    private var lastSingleTapPos: Offset = Offset.Zero

    // Flywheel scroll fling velocity tracking (1-finger Read-Only / 1-finger mode & 2-finger Edit mode)
    private val panVelocityTracker = VelocityTracker()
    private var panVelocityTracked: Boolean = false
    private var latchedFlingVelocity: Offset = Offset.Zero
    private var zoomChangedInGesture: Boolean = false

    // Magnetic ruler manipulation & edge drawing tracking
    private val activeRulerTouchPositions = LinkedHashMap<PointerId, Offset>()
    private var rulerRawAngleDeg: Float = 0f
    private var rulerWasSnapped: Boolean = true
    private var activeRulerEdge: RulerEdge? = null
    private var activeRulerStateAtDrawStart: RulerState? = null
    private val rulerDrawSamples = ArrayList<ProjectedStrokeSample>()
    private var rulerDrawStartUptimeMs: Long = 0L
    private var rulerDrawStartWorld: Point2D? = null

    // Double-defense flag checked by InProgressStrokes.nextBrush
    @Volatile
    var allowNextStylusBrush: Boolean = false
        private set

    // Highlighter hold-to-straighten dwell tracking (PROJECT_SPEC §7 Phase 1)
    private var highlighterStartWorld: Point2D? = null
    private var highlighterAnchorWorld: Point2D? = null
    private var highlighterAnchorTimeMs: Long = 0L
    @Volatile
    var highlighterStraightenedEndpoints: Pair<Point2D, Point2D>? = null
        private set

    fun consumeStraightenedHighlighterEndpoints(): Pair<Point2D, Point2D>? {
        val result = highlighterStraightenedEndpoints
        highlighterStraightenedEndpoints = null
        highlighterStartWorld = null
        highlighterAnchorWorld = null
        return result
    }

    fun isPalmContact(motionEvent: MotionEvent?, pointerIndex: Int): Boolean {
        if (motionEvent == null || pointerIndex < 0 || pointerIndex >= motionEvent.pointerCount) {
            return false
        }
        val isCanceled = isMotionEventCanceled(motionEvent)
        val isPalmTool = isToolTypePalmAt(motionEvent, pointerIndex)
        val touchMajorMm = WritingLockPolicy.touchMajorPxToMm(motionEvent.getTouchMajor(pointerIndex), xdpi)
        val touchMinorMm = WritingLockPolicy.touchMajorPxToMm(motionEvent.getTouchMinor(pointerIndex), xdpi)
        return WritingLockPolicy.isPalmContact(
            touchMajorMm = touchMajorMm,
            touchMinorMm = touchMinorMm,
            isToolTypePalm = isPalmTool,
            isCanceled = isCanceled,
            thresholdMm = PALM_TOUCH_MAJOR_MM,
        )
    }

    fun isInStylusGraceWindow(nowMs: Long): Boolean {
        if (isStylusHovering || activeStylusPointers.isNotEmpty()) return true
        if (lastStylusUpTimeMs == Long.MIN_VALUE) return false
        return (nowMs - lastStylusUpTimeMs) in 0L..stylusGraceWindowMs
    }

    fun onStylusHoverEnter(nowMs: Long) {
        isStylusHovering = true
        multiFingerFilter.onStylusHoverEnter(nowMs)
        pageSwipeController.onStylusHoverEnter(nowMs)
    }

    fun onStylusHoverMove(nowMs: Long) {
        isStylusHovering = true
        multiFingerFilter.onStylusHoverMove(nowMs)
        pageSwipeController.onStylusHoverMove(nowMs)
    }

    fun onStylusHoverExit(nowMs: Long) {
        isStylusHovering = false
        multiFingerFilter.onStylusHoverExit(nowMs)
        pageSwipeController.onStylusHoverExit(nowMs)
    }

    fun classifyNewPointer(
        change: PointerInputChange,
        motionEvent: MotionEvent?,
        nowMs: Long,
        isStylusInkingTool: Boolean,
        isLassoTool: Boolean,
        isEraserTool: Boolean,
        isTextTool: Boolean = false,
        isLaserTool: Boolean = false,
        isShapesTool: Boolean = false,
        isWritingLockActive: Boolean = false,
        allowTwoFingerPanInWritingLock: Boolean = false,
    ): PointerRoute {
        val isStylus = change.type == PointerType.Stylus
        val isEraserTip = change.type == PointerType.Eraser

        if (isStylus || isEraserTip) {
            activeStylusPointers.add(change.id)
            val barrelButtonHeld = motionEvent != null &&
                (motionEvent.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0

            val route = when {
                isEraserTip || barrelButtonHeld || isEraserTool -> PointerRoute.STYLUS_ERASER
                isLaserTool -> PointerRoute.LASER_POINTER
                isShapesTool -> PointerRoute.STYLUS_SHAPE_DRAW
                isLassoTool -> PointerRoute.STYLUS_LASSO
                isTextTool -> PointerRoute.STYLUS_TEXT_TAP
                isStylusInkingTool -> PointerRoute.STYLUS_INK_FALLTHROUGH
                else -> PointerRoute.STYLUS_ERASER
            }
            allowNextStylusBrush = (route == PointerRoute.STYLUS_INK_FALLTHROUGH)
            return route
        }

        // Finger / touch / mouse: NEVER falls through to wet ink!
        // Only clear allowNextStylusBrush when no stylus pointer is actively down so a simultaneous
        // palm contact in the same PointerEvent cannot suppress InProgressStrokes.nextBrush for the stylus.
        if (activeStylusPointers.isEmpty()) {
            allowNextStylusBrush = false
        }
        val inCooldown = isInStylusGraceWindow(nowMs)
        val touchMajorMm = extractTouchMajorMm(motionEvent, change)
        val touchMinorMm = extractTouchMinorMm(motionEvent, change)
        val isPalmTool = isToolTypePalm(motionEvent, change)
        val isCanceled = isMotionEventCanceled(motionEvent)

        if (isWritingLockActive) {
            return if (WritingLockPolicy.shouldTrackTouchInWritingLock(
                    allowTwoFingerPanInWritingLock = allowTwoFingerPanInWritingLock,
                    isStylusHovering = isStylusHovering,
                    isInStylusCooldown = inCooldown,
                    touchMajorMm = touchMajorMm,
                    isCanceled = isCanceled,
                    touchMinorMm = touchMinorMm,
                    isToolTypePalm = isPalmTool,
                )
            ) {
                PointerRoute.TOUCH_NAVIGATION
            } else {
                PointerRoute.IGNORED_PALM_OR_GRACE
            }
        }

        if (inCooldown || WritingLockPolicy.isPalmContact(
                touchMajorMm = touchMajorMm,
                touchMinorMm = touchMinorMm,
                isToolTypePalm = isPalmTool,
                isCanceled = isCanceled,
                thresholdMm = PALM_TOUCH_MAJOR_MM,
            )
        ) {
            return PointerRoute.IGNORED_PALM_OR_GRACE
        }

        // Allow single-finger laser pointer directly under fingertip (2-finger touch still pans/zooms)
        if (isLaserTool && activeNavTouchPositions.isEmpty() && activeLaserPointerId == null) {
            return PointerRoute.LASER_POINTER
        }

        return PointerRoute.TOUCH_NAVIGATION
    }

    data class PageSwipeContext(
        val viewportWidthPx: Float = 0f,
        val zoom: Float = 1f,
        val fitZoom: Float = 1f,
        val atLeftBoundary: Boolean = true,
        val atRightBoundary: Boolean = true,
        val pageIndex: Int = 0,
        val pageCount: Int = 1,
        val allowPullToAddPage: Boolean = true,
    )

    data class Callbacks(
        val isStylusInkingTool: () -> Boolean,
        val isHighlighterTool: () -> Boolean,
        val isLassoTool: () -> Boolean,
        val isEraserTool: () -> Boolean,
        val isTextTool: () -> Boolean = { false },
        val isLaserTool: () -> Boolean = { false },
        val isShapesTool: () -> Boolean = { false },
        val getShapeToolKind: () -> ShapeToolKind = { ShapeToolKind.FREEFORM },
        val isSnapToShapesEnabled: () -> Boolean = { true },
        val getExistingShapesForSnap: () -> List<ShapeState> = { emptyList() },
        val onLaserDown: (Offset) -> Unit = {},
        val onLaserMove: (Offset) -> Unit = {},
        val onLaserUp: () -> Unit = {},
        val onStylusDownAt: (Offset) -> Unit = {},
        /** Invoked strictly on `STYLUS_INK_FALLTHROUGH` down so wet-stroke transform queues stay 1:1. */
        val onStylusInkDown: () -> Unit = {},
        /** Direct single-canvas wet-ink input callbacks (replaces dual-layer InProgressStrokes). */
        val onStylusInkDownAt: (position: Offset, uptimeMillis: Long, pressure: Float, tiltRadians: Float, orientationRadians: Float) -> Unit = { _, _, _, _, _ -> },
        val onStylusInkMove: (change: PointerInputChange, motionEvent: MotionEvent?) -> Unit = { _, _ -> },
        val onStylusInkUp: (position: Offset, uptimeMillis: Long, pressure: Float, tiltRadians: Float, orientationRadians: Float, isCancel: Boolean) -> Unit = { _, _, _, _, _, _ -> },
        val isHorizontalSwipeEnabled: () -> Boolean = { true },
        val isReadOnlyMode: () -> Boolean = { false },
        val isTwoFingerPanInEditMode: () -> Boolean = { false },
        val screenToWorld: (Offset) -> Point2D,
        val onInkOrEraseDown: () -> Unit = {},
        val onStylusDown: () -> Unit,
        /** Invoked STRICTLY on genuine [PointerType.Stylus] writing strokes (never on Touch/palm). */
        val onStylusWritingStart: () -> Unit = {},
        /** Invoked on stylus hover enter/move (screen position) and exit/down (`null`) for hover cursor overlay. */
        val onStylusHoverPosition: (Offset?) -> Unit = {},
        val onTextToolTap: (Offset) -> Unit = {},
        val onEraseStart: (Offset) -> Unit,
        val onEraseMove: (Offset) -> Unit,
        val onEraseEnd: () -> Unit,
        val onLassoDown: (Offset) -> Unit,
        val onLassoMove: (Offset) -> Unit,
        val onLassoUp: () -> Unit,
        val onPanZoomStart: () -> Unit,
        val onPanZoom: (prevCentroid: Offset, newCentroid: Offset, zoomFactor: Float) -> Unit,
        val onPanZoomEnd: () -> Unit,
        val onPanZoomEndWithVelocity: (velocityPxPerSec: Offset) -> Unit = {},
        val onSingleFingerTap: (Offset) -> Unit,
        val onDoubleFingerTap: () -> Unit,
        val onTwoFingerTapUndo: () -> Unit,
        val onThreeFingerTapRedo: () -> Unit,
        val isMultiFingerTapUndoRedoEnabled: () -> Boolean = { true },
        val isWritingLockActive: () -> Boolean = { false },
        val isTwoFingerPanAllowedInWritingLock: () -> Boolean = { false },
        val onCancelPanZoomVelocity: () -> Unit = {},
        val isHoldToSnapEnabled: () -> Boolean = { true },
        val onSnapPreview: (SnapPreview?) -> Unit = {},
        val onSnapHaptic: () -> Unit = {},
        val onSnapCommitHaptic: () -> Unit = {},
        val onCancelWetStroke: () -> Unit = {},
        val onCommitSnappedShape: (RecognizedShape) -> Boolean = { true },
        val onFallbackHoldStroke: (List<Point2D>) -> Unit = {},
        val isRulerVisible: () -> Boolean = { false },
        val getRulerState: () -> RulerState = { RulerState() },
        val rulerEdgeCaptureWorld: () -> Float = { 60f },
        val rulerTouchMarginWorld: () -> Float = { 48f },
        val onRulerManipulateStart: () -> Unit = {},
        val onRulerUpdate: (RulerState) -> Unit = {},
        val onRulerManipulateEnd: () -> Unit = {},
        val onRulerLiveStroke: (RulerLiveStroke?) -> Unit = {},
        val onRulerStrokeCommit: (List<ProjectedStrokeSample>) -> Unit = {},
        val isPointInChromeOverlay: (Offset) -> Boolean = { false },
        val hitTestSelectionHandle: (Offset) -> Boolean = { false },
        val onSelectionHandleDown: (Offset) -> Unit = {},
        val onSelectionHandleMove: (Offset) -> Unit = {},
        val onSelectionHandleUp: () -> Unit = {},
        val getPageSwipeContext: () -> PageSwipeContext = { PageSwipeContext() },
        val onPageSwipeVisualUpdate: (PageSwipeVisualState) -> Unit = {},
        val onPageSwipeAction: (PageSwipeAction) -> Unit = {},
    )

    fun processInitialPass(
        event: PointerEvent,
        nowMs: Long,
        callbacks: Callbacks,
    ) {
        val motionEvent = event.motionEvent

        val isWritingLocked = callbacks.isWritingLockActive()
        val allowTwoFingerPanInLock = callbacks.isTwoFingerPanAllowedInWritingLock()
        val isReadOnly = callbacks.isReadOnlyMode()
        val requireTwoFingerEditPan = callbacks.isTwoFingerPanInEditMode()
        val allowSingleFingerHorizontalSwipe = callbacks.isHorizontalSwipeEnabled() &&
            (isReadOnly || !requireTwoFingerEditPan)

        fun resetFlingVelocity() {
            panVelocityTracker.resetTracking()
            panVelocityTracked = false
            latchedFlingVelocity = Offset.Zero
            zoomChangedInGesture = false
        }

        fun cancelActiveTouchNavigation() {
            resetFlingVelocity()
            if (activeNavTouchPositions.isNotEmpty() || pageSwipeController.isCapturingHorizontalSwipe) {
                activeNavTouchPositions.clear()
                activeNavTouchDownPositions.clear()
                pinchOccurredInGesture = false
                multiFingerFilter.resetGesture()
                pageSwipeController.cancelGesture()
                callbacks.onPageSwipeVisualUpdate(PageSwipeVisualState())
                callbacks.onCancelPanZoomVelocity()
                callbacks.onPanZoomEnd()
            } else {
                pageSwipeController.cancelGesture()
                callbacks.onPageSwipeVisualUpdate(PageSwipeVisualState())
                callbacks.onCancelPanZoomVelocity()
            }
        }

        // Layer 1 Palm Rejection: track stylus hover enter/move/exit so touch pan/zoom,
        // page-turn swipes, and multi-finger Undo/Redo are strictly locked out while stylus hovers.
        val hoverAction = motionEvent?.actionMasked
        val hoverChange = event.changes.firstOrNull {
            !it.pressed && !it.previousPressed && (it.type == PointerType.Stylus || it.type == PointerType.Eraser)
        }
        val hasStylusHoverChange = hoverChange != null
        when {
            hoverAction == MotionEvent.ACTION_HOVER_ENTER ||
                (event.type == PointerEventType.Enter && hasStylusHoverChange) -> {
                onStylusHoverEnter(nowMs)
                callbacks.onStylusHoverPosition(hoverChange?.position)
                cancelActiveTouchNavigation()
            }
            hoverAction == MotionEvent.ACTION_HOVER_MOVE ||
                (event.type == PointerEventType.Move && hasStylusHoverChange) -> {
                onStylusHoverMove(nowMs)
                callbacks.onStylusHoverPosition(hoverChange?.position)
                cancelActiveTouchNavigation()
            }
            hoverAction == MotionEvent.ACTION_HOVER_EXIT ||
                (event.type == PointerEventType.Exit && hasStylusHoverChange) -> {
                onStylusHoverExit(nowMs)
                callbacks.onStylusHoverPosition(null)
            }
        }

        val prevNavCount = activeNavTouchPositions.size
        val prevNavCentroid = computeCentroid(activeNavTouchPositions.values)
        val prevNavSpread = computeSpread(activeNavTouchPositions.values, prevNavCentroid)

        val anyNavActiveBefore = prevNavCount > 0
        val prevRulerCount = activeRulerTouchPositions.size
        val prevRulerCentroid = computeCentroid(activeRulerTouchPositions.values)
        val prevRulerPositions = if (prevRulerCount >= 2) HashMap(activeRulerTouchPositions) else emptyMap()
        var stylusDownThisEvent = false

        for (change in event.changes) {
            val isNewDown = !change.previousPressed && change.pressed
            val isUp = change.previousPressed && !change.pressed
            if (!isNewDown && !isUp && !change.pressed) {
                continue
            }

            if (isNewDown && (change.type == PointerType.Stylus || change.type == PointerType.Eraser)) {
                callbacks.onStylusHoverPosition(null)
                multiFingerFilter.onStylusDown(change.id, nowMs)
                pageSwipeController.onStylusDown(change.id, nowMs)
                callbacks.onPageSwipeVisualUpdate(PageSwipeVisualState())
                callbacks.onCancelPanZoomVelocity()
            }

            val route = if (isNewDown) {
                var r = if (activeHandlePointerId != null) {
                    if (activeStylusPointers.isEmpty()) allowNextStylusBrush = false
                    PointerRoute.IGNORED_PALM_OR_GRACE
                } else if (callbacks.isPointInChromeOverlay(change.position)) {
                    if (activeStylusPointers.isEmpty()) allowNextStylusBrush = false
                    PointerRoute.CHROME_BLOCKED
                } else {
                    if (change.type == PointerType.Stylus || change.type == PointerType.Eraser) {
                        callbacks.onStylusDownAt(change.position)
                    }
                    classifyNewPointer(
                        change = change,
                        motionEvent = motionEvent,
                        nowMs = nowMs,
                        isStylusInkingTool = callbacks.isStylusInkingTool(),
                        isLassoTool = callbacks.isLassoTool(),
                        isEraserTool = callbacks.isEraserTool(),
                        isTextTool = callbacks.isTextTool(),
                        isLaserTool = callbacks.isLaserTool(),
                        isShapesTool = callbacks.isShapesTool(),
                        isWritingLockActive = isWritingLocked,
                        allowTwoFingerPanInWritingLock = allowTwoFingerPanInLock,
                    )
                }
                if (activeHandlePointerId == null &&
                    r != PointerRoute.CHROME_BLOCKED &&
                    r != PointerRoute.IGNORED_PALM_OR_GRACE &&
                    r != PointerRoute.STYLUS_ERASER &&
                    activeNavTouchPositions.isEmpty() &&
                    activeRulerTouchPositions.isEmpty() &&
                    callbacks.hitTestSelectionHandle(change.position)
                ) {
                    allowNextStylusBrush = false
                    activeHandlePointerId = change.id
                    r = PointerRoute.SELECTION_HANDLE_DRAG
                }
                if (r != PointerRoute.CHROME_BLOCKED &&
                    r != PointerRoute.SELECTION_HANDLE_DRAG &&
                    callbacks.isRulerVisible()
                ) {
                    val ruler = callbacks.getRulerState()
                    val worldPt = callbacks.screenToWorld(change.position)
                    if (r == PointerRoute.STYLUS_INK_FALLTHROUGH && !callbacks.isHighlighterTool()) {
                        val edge = RulerMath.detectEdgeCapture(ruler, worldPt, callbacks.rulerEdgeCaptureWorld())
                        if (edge != null) {
                            allowNextStylusBrush = false
                            activeRulerEdge = edge
                            activeRulerStateAtDrawStart = ruler
                            r = PointerRoute.STYLUS_RULER_DRAW
                        }
                    } else if (r == PointerRoute.TOUCH_NAVIGATION && !isWritingLocked && activeNavTouchPositions.isEmpty()) {
                        val margin = if (activeRulerTouchPositions.isEmpty()) {
                            callbacks.rulerTouchMarginWorld()
                        } else {
                            callbacks.rulerTouchMarginWorld() * 3.5f
                        }
                        if (RulerMath.isPointInsideBody(ruler, worldPt, margin)) {
                            r = PointerRoute.TOUCH_RULER_MANIPULATE
                        }
                    }
                }
                pointerRoutes[change.id] = r
                if (r != PointerRoute.CHROME_BLOCKED &&
                    (change.type == PointerType.Stylus || change.type == PointerType.Eraser)
                ) {
                    stylusDownThisEvent = true
                }
                r
            } else {
                pointerRoutes[change.id] ?: PointerRoute.IGNORED_PALM_OR_GRACE
            }

            // If stylus goes down while touches are panning, cancel touch navigation immediately
            if (stylusDownThisEvent && activeNavTouchPositions.isNotEmpty()) {
                cancelActiveTouchNavigation()
            }

            when (route) {
                PointerRoute.STYLUS_INK_FALLTHROUGH -> {
                    // Consume stylus ink directly in Initial pass so NO scroll/zoom/gesture detector
                    // can ever steal or cancel an active stylus stroke!
                    change.consume()
                    if (isNewDown) {
                        // Never allow a prior hold-to-snap cancellation flag to swallow a new stroke
                        suppressNextFinishedWetStroke = false
                        val (tiltRad, orientRad) = extractStylusTiltAndOrientation(motionEvent, change)
                        callbacks.onStylusInkDown()
                        callbacks.onStylusInkDownAt(
                            change.position,
                            change.uptimeMillis,
                            change.pressure,
                            tiltRad,
                            orientRad,
                        )
                        callbacks.onInkOrEraseDown()
                        callbacks.onStylusDown()
                        if (change.type == PointerType.Stylus) {
                            callbacks.onStylusWritingStart()
                        }
                        if (callbacks.isHighlighterTool()) {
                            val w = callbacks.screenToWorld(change.position)
                            highlighterStartWorld = w
                            highlighterAnchorWorld = w
                            highlighterAnchorTimeMs = nowMs
                            highlighterStraightenedEndpoints = null
                        } else {
                            highlighterStartWorld = null
                            highlighterAnchorWorld = null
                            highlighterStraightenedEndpoints = null
                            beginHold(callbacks.screenToWorld(change.position), change.position, nowMs)
                        }
                    } else if (change.pressed) {
                        callbacks.onStylusInkMove(change, motionEvent)
                        if (callbacks.isHighlighterTool()) {
                            val w = callbacks.screenToWorld(change.position)
                            val anchor = highlighterAnchorWorld
                            val start = highlighterStartWorld
                            if (anchor != null && start != null) {
                                val dist = hypot((w.x - anchor.x).toDouble(), (w.y - anchor.y).toDouble())
                                // 1.5 mm = 15 world units dwell radius (PROJECT_SPEC §7 Phase 1)
                                if (dist > 15.0) {
                                    highlighterAnchorWorld = w
                                    highlighterAnchorTimeMs = nowMs
                                } else if (nowMs - highlighterAnchorTimeMs >= ArchNoteMotion.HIGHLIGHTER_HOLD_MS) {
                                    val totalLen = hypot((w.x - start.x).toDouble(), (w.y - start.y).toDouble())
                                    if (totalLen >= 30.0) { // at least 3 mm
                                        highlighterStraightenedEndpoints = start to w
                                    }
                                }
                            }
                        } else {
                            continueHold(change, nowMs, callbacks)
                        }
                    }
                    if (isUp) {
                        val isCancel = isMotionEventCanceled(motionEvent)
                        val shapeInserted = if (holdActive && !isCancel) {
                            endHold(callbacks)
                        } else {
                            if (holdActive) {
                                callbacks.onSnapPreview(null)
                                snapShape = null
                                holdActive = false
                                holdTracker.reset()
                            }
                            false
                        }
                        if (!shapeInserted) {
                            val (tiltRad, orientRad) = extractStylusTiltAndOrientation(motionEvent, change)
                            callbacks.onStylusInkUp(
                                change.position,
                                change.uptimeMillis,
                                change.pressure,
                                tiltRad,
                                orientRad,
                                isCancel,
                            )
                        }
                        activeStylusPointers.remove(change.id)
                        lastStylusUpTimeMs = nowMs
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.STYLUS_RULER_DRAW -> {
                    change.consume()
                    val ruler = activeRulerStateAtDrawStart ?: callbacks.getRulerState()
                    val edge = activeRulerEdge
                    if (isNewDown) {
                        callbacks.onInkOrEraseDown()
                        callbacks.onStylusDown()
                        if (change.type == PointerType.Stylus) {
                            callbacks.onStylusWritingStart()
                        }
                        callbacks.onSnapHaptic()
                        rulerDrawSamples.clear()
                        rulerDrawStartUptimeMs = change.uptimeMillis
                        if (edge != null) {
                            val proj = RulerMath.projectOntoEdge(ruler, edge, callbacks.screenToWorld(change.position))
                            rulerDrawStartWorld = proj
                            rulerDrawSamples.add(
                                ProjectedStrokeSample(
                                    x = proj.x,
                                    y = proj.y,
                                    pressure = change.pressure,
                                    elapsedTimeMs = 0L,
                                ),
                            )
                            callbacks.onRulerLiveStroke(
                                RulerLiveStroke(
                                    edge = edge,
                                    startWorld = proj,
                                    endWorld = proj,
                                    lengthLabel = RulerMath.formatLengthLabel(0f),
                                ),
                            )
                        }
                    } else if (change.pressed && edge != null) {
                        for (h in change.historical) {
                            val hp = RulerMath.projectOntoEdge(ruler, edge, callbacks.screenToWorld(h.position))
                            rulerDrawSamples.add(
                                ProjectedStrokeSample(
                                    x = hp.x,
                                    y = hp.y,
                                    pressure = change.pressure,
                                    elapsedTimeMs = (h.uptimeMillis - rulerDrawStartUptimeMs).coerceAtLeast(0L),
                                ),
                            )
                        }
                        val proj = RulerMath.projectOntoEdge(ruler, edge, callbacks.screenToWorld(change.position))
                        rulerDrawSamples.add(
                            ProjectedStrokeSample(
                                x = proj.x,
                                y = proj.y,
                                pressure = change.pressure,
                                elapsedTimeMs = (change.uptimeMillis - rulerDrawStartUptimeMs).coerceAtLeast(0L),
                            ),
                        )
                        val start = rulerDrawStartWorld ?: proj
                        val len = hypot((proj.x - start.x).toDouble(), (proj.y - start.y).toDouble()).toFloat()
                        callbacks.onRulerLiveStroke(
                            RulerLiveStroke(
                                edge = edge,
                                startWorld = start,
                                endWorld = proj,
                                lengthLabel = RulerMath.formatLengthLabel(len),
                            ),
                        )
                    }
                    if (isUp) {
                        callbacks.onRulerLiveStroke(null)
                        if (rulerDrawSamples.isNotEmpty()) {
                            callbacks.onRulerStrokeCommit(rulerDrawSamples.toList())
                        }
                        rulerDrawSamples.clear()
                        rulerDrawStartWorld = null
                        activeRulerEdge = null
                        activeRulerStateAtDrawStart = null
                        activeStylusPointers.remove(change.id)
                        lastStylusUpTimeMs = nowMs
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.TOUCH_RULER_MANIPULATE -> {
                    change.consume()
                    if (isNewDown) {
                        if (activeRulerTouchPositions.isEmpty()) {
                            val r = callbacks.getRulerState()
                            rulerRawAngleDeg = r.angleDeg
                            rulerWasSnapped = r.isSnapped
                            callbacks.onRulerManipulateStart()
                        }
                        activeRulerTouchPositions[change.id] = change.position
                    } else if (change.pressed) {
                        activeRulerTouchPositions[change.id] = change.position
                    }
                    if (isUp) {
                        activeRulerTouchPositions.remove(change.id)
                        pointerRoutes.remove(change.id)
                        if (activeRulerTouchPositions.isEmpty()) {
                            callbacks.onRulerManipulateEnd()
                        }
                    }
                }

                PointerRoute.STYLUS_SHAPE_DRAW -> {
                    change.consume()
                    if (isNewDown) {
                        callbacks.onInkOrEraseDown()
                        callbacks.onStylusDown()
                        if (change.type == PointerType.Stylus) {
                            callbacks.onStylusWritingStart()
                        }
                        val w = callbacks.screenToWorld(change.position)
                        shapeDrawStartWorld = w
                        shapeDrawRawPoints.clear()
                        shapeDrawRawPoints.add(w)
                        shapeDrawPreview = null
                    } else if (change.pressed) {
                        val start = shapeDrawStartWorld
                        if (start != null) {
                            for (h in change.historical) {
                                if (shapeDrawRawPoints.size < MAX_HOLD_POINTS) {
                                    shapeDrawRawPoints.add(callbacks.screenToWorld(h.position))
                                }
                            }
                            val w = callbacks.screenToWorld(change.position)
                            if (shapeDrawRawPoints.size < MAX_HOLD_POINTS) {
                                shapeDrawRawPoints.add(w)
                            }
                            val result = runCatching {
                                ShapeToolEngine.buildGuidedShape(
                                    toolKind = callbacks.getShapeToolKind(),
                                    start = start,
                                    end = w,
                                    rawPoints = shapeDrawRawPoints,
                                    existingShapes = callbacks.getExistingShapesForSnap(),
                                    snapToShapes = callbacks.isSnapToShapesEnabled(),
                                    angleSnap = true,
                                )
                            }.getOrNull()
                            shapeDrawPreview = result
                            callbacks.onSnapPreview(
                                result?.let { SnapPreview(it.shape, badgeFor(it.shape), it.snapIndicators) },
                            )
                        }
                    }
                    if (isUp) {
                        val finalRes = shapeDrawPreview ?: shapeDrawStartWorld?.let { start ->
                            val w = callbacks.screenToWorld(change.position)
                            runCatching {
                                ShapeToolEngine.buildGuidedShape(
                                    toolKind = callbacks.getShapeToolKind(),
                                    start = start,
                                    end = w,
                                    rawPoints = shapeDrawRawPoints,
                                    existingShapes = callbacks.getExistingShapesForSnap(),
                                    snapToShapes = callbacks.isSnapToShapesEnabled(),
                                    angleSnap = true,
                                )
                            }.getOrNull()
                        }
                        callbacks.onSnapPreview(null)
                        if (finalRes != null) {
                            callbacks.onSnapCommitHaptic()
                            callbacks.onCommitSnappedShape(finalRes.shape)
                        }
                        shapeDrawStartWorld = null
                        shapeDrawRawPoints.clear()
                        shapeDrawPreview = null
                        activeStylusPointers.remove(change.id)
                        lastStylusUpTimeMs = nowMs
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.LASER_POINTER -> {
                    change.consume()
                    if (isNewDown) {
                        activeLaserPointerId = change.id
                        if (change.type == PointerType.Stylus || change.type == PointerType.Eraser) {
                            callbacks.onStylusDown()
                        }
                        callbacks.onLaserDown(change.position)
                    } else if (change.pressed) {
                        callbacks.onLaserMove(change.position)
                    }
                    if (isUp) {
                        if (activeLaserPointerId == change.id) {
                            activeLaserPointerId = null
                        }
                        callbacks.onLaserUp()
                        if (change.type == PointerType.Stylus || change.type == PointerType.Eraser) {
                            activeStylusPointers.remove(change.id)
                            lastStylusUpTimeMs = nowMs
                        }
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.STYLUS_ERASER -> {
                    change.consume()
                    if (isNewDown) {
                        callbacks.onInkOrEraseDown()
                        callbacks.onStylusDown()
                        callbacks.onEraseStart(change.position)
                    } else if (change.pressed) {
                        callbacks.onEraseMove(change.position)
                    }
                    if (isUp) {
                        callbacks.onEraseEnd()
                        activeStylusPointers.remove(change.id)
                        lastStylusUpTimeMs = nowMs
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.STYLUS_LASSO -> {
                    change.consume()
                    if (isNewDown) {
                        callbacks.onStylusDown()
                        callbacks.onLassoDown(change.position)
                    } else if (change.pressed) {
                        callbacks.onLassoMove(change.position)
                    }
                    if (isUp) {
                        callbacks.onLassoUp()
                        activeStylusPointers.remove(change.id)
                        lastStylusUpTimeMs = nowMs
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.STYLUS_TEXT_TAP -> {
                    change.consume()
                    if (isNewDown) {
                        textTapDownPositions[change.id] = change.position
                    }
                    if (isUp) {
                        val downPos = textTapDownPositions.remove(change.id) ?: change.position
                        val dist = hypot(
                            (change.position.x - downPos.x).toDouble(),
                            (change.position.y - downPos.y).toDouble(),
                        )
                        if (dist <= touchSlopPx * 2.5f) {
                            callbacks.onTextToolTap(change.position)
                        }
                        activeStylusPointers.remove(change.id)
                        lastStylusUpTimeMs = nowMs
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.CHROME_BLOCKED -> {
                    change.consume()
                    if (isUp) {
                        if (change.type == PointerType.Stylus || change.type == PointerType.Eraser) {
                            activeStylusPointers.remove(change.id)
                        }
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.SELECTION_HANDLE_DRAG -> {
                    change.consume()
                    if (isNewDown) {
                        callbacks.onSelectionHandleDown(change.position)
                    } else if (change.pressed) {
                        callbacks.onSelectionHandleMove(change.position)
                    }
                    if (isUp) {
                        if (activeHandlePointerId == change.id) {
                            activeHandlePointerId = null
                        }
                        callbacks.onSelectionHandleUp()
                        if (change.type == PointerType.Stylus || change.type == PointerType.Eraser) {
                            activeStylusPointers.remove(change.id)
                            lastStylusUpTimeMs = nowMs
                        }
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.IGNORED_PALM_OR_GRACE -> {
                    // Consume so it NEVER leaks into InProgressStrokes!
                    change.consume()
                    if (isNewDown) {
                        multiFingerFilter.invalidateCurrentGesture()
                        callbacks.onCancelPanZoomVelocity()
                    }
                    if (isUp) {
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.TOUCH_NAVIGATION -> {
                    // Always consume touch so it NEVER produces ink!
                    change.consume()
                    val touchMajorMm = extractTouchMajorMm(motionEvent, change)
                    val touchMinorMm = extractTouchMinorMm(motionEvent, change)
                    val isPalmTool = isToolTypePalm(motionEvent, change)
                    val isCanceled = isMotionEventCanceled(motionEvent)
                    val palmOrStylusCancel = WritingLockPolicy.shouldCancelActiveTouchNavigation(
                        isStylusHovering = isStylusHovering,
                        isInStylusCooldown = isInStylusGraceWindow(nowMs),
                        touchMajorMm = touchMajorMm,
                        isCanceled = isCanceled,
                        touchMinorMm = touchMinorMm,
                        isToolTypePalm = isPalmTool,
                    )
                    if (palmOrStylusCancel) {
                        cancelActiveTouchNavigation()
                        pointerRoutes[change.id] = PointerRoute.IGNORED_PALM_OR_GRACE
                        if (isUp) {
                            pointerRoutes.remove(change.id)
                        }
                        continue
                    }
                    if (isNewDown) {
                        if (activeNavTouchPositions.isEmpty()) {
                            navGestureStartTimeMs = nowMs
                            navMaxPointerCount = 1
                            navMovedBeyondSlop = false
                            pinchOccurredInGesture = false
                            resetFlingVelocity()
                            callbacks.onPanZoomStart()
                        }
                        activeNavTouchPositions[change.id] = change.position
                        activeNavTouchDownPositions[change.id] = change.position
                        if (!isWritingLocked) {
                            multiFingerFilter.onPointerDown(
                                pointerId = change.id,
                                pointerType = change.type,
                                position = change.position,
                                nowMs = nowMs,
                                touchMajorMm = touchMajorMm,
                                isCanceled = isCanceled,
                            )
                        }
                        if (activeNavTouchPositions.size > navMaxPointerCount) {
                            navMaxPointerCount = activeNavTouchPositions.size
                        }
                        if (isWritingLocked || activeNavTouchPositions.size >= 2 || !allowSingleFingerHorizontalSwipe) {
                            if (activeNavTouchPositions.size >= 2) {
                                pinchOccurredInGesture = true
                            }
                            pageSwipeController.cancelGesture()
                            callbacks.onPageSwipeVisualUpdate(PageSwipeVisualState())
                        } else {
                            pageSwipeController.onPointerDown(
                                pointerId = change.id,
                                pointerType = change.type,
                                position = change.position,
                                nowMs = nowMs,
                                activeTouchCount = activeNavTouchPositions.size,
                                touchMajorMm = touchMajorMm,
                                isCanceled = isCanceled,
                            )
                        }
                    } else if (change.pressed) {
                        activeNavTouchPositions[change.id] = change.position
                        if (!isWritingLocked) {
                            multiFingerFilter.onPointerMove(
                                pointerId = change.id,
                                position = change.position,
                                nowMs = nowMs,
                                touchMajorMm = touchMajorMm,
                                isCanceled = isCanceled,
                            )
                        }
                        if (!isWritingLocked && activeNavTouchPositions.size == 1 && !pinchOccurredInGesture && allowSingleFingerHorizontalSwipe) {
                            val ctx = callbacks.getPageSwipeContext()
                            val visual = pageSwipeController.onPointerMove(
                                pointerId = change.id,
                                position = change.position,
                                nowMs = nowMs,
                                viewportWidthPx = ctx.viewportWidthPx,
                                zoom = ctx.zoom,
                                fitZoom = ctx.fitZoom,
                                atLeftBoundary = ctx.atLeftBoundary,
                                atRightBoundary = ctx.atRightBoundary,
                                pageIndex = ctx.pageIndex,
                                pageCount = ctx.pageCount,
                                touchMajorMm = touchMajorMm,
                                isCanceled = isCanceled,
                                allowPullToAddPage = ctx.allowPullToAddPage,
                            )
                            callbacks.onPageSwipeVisualUpdate(visual)
                        }
                        val downPos = activeNavTouchDownPositions[change.id]
                        if (downPos != null) {
                            val d = hypot(
                                (change.position.x - downPos.x).toDouble(),
                                (change.position.y - downPos.y).toDouble(),
                            )
                            if (d > touchSlopPx) navMovedBeyondSlop = true
                        }
                    }
                    if (isUp) {
                        val upPos = change.position
                        val countBeforeRemove = activeNavTouchPositions.size
                        activeNavTouchPositions.remove(change.id)
                        activeNavTouchDownPositions.remove(change.id)
                        pointerRoutes.remove(change.id)
                        val multiFingerAction = if (isWritingLocked) {
                            MultiFingerTapAction.NONE
                        } else {
                            multiFingerFilter.onPointerUp(
                                pointerId = change.id,
                                position = upPos,
                                nowMs = nowMs,
                                touchMajorMm = touchMajorMm,
                                isCanceled = isCanceled,
                                enabled = callbacks.isMultiFingerTapUndoRedoEnabled(),
                            )
                        }
                        val swipeAction = if (!isWritingLocked && countBeforeRemove == 1 && !pinchOccurredInGesture && allowSingleFingerHorizontalSwipe) {
                            val ctx = callbacks.getPageSwipeContext()
                            pageSwipeController.onPointerUp(
                                pointerId = change.id,
                                position = upPos,
                                nowMs = nowMs,
                                viewportWidthPx = ctx.viewportWidthPx,
                                zoom = ctx.zoom,
                                fitZoom = ctx.fitZoom,
                                pageIndex = ctx.pageIndex,
                                pageCount = ctx.pageCount,
                                touchMajorMm = touchMajorMm,
                                isCanceled = isCanceled,
                                allowPullToAddPage = ctx.allowPullToAddPage,
                            )
                        } else {
                            pageSwipeController.cancelGesture()
                            PageSwipeAction.NONE
                        }
                        callbacks.onPageSwipeVisualUpdate(PageSwipeVisualState())

                        // Latch clean 2-finger scroll velocity right before dropping from 2 -> 1 finger
                        // so staggered human finger lift still launches buttery flywheel fling inertia!
                        if (countBeforeRemove >= 2 && activeNavTouchPositions.size == 1) {
                            if (panVelocityTracked && !zoomChangedInGesture) {
                                val v = panVelocityTracker.calculateVelocity()
                                latchedFlingVelocity = Offset(v.x, v.y)
                            }
                            panVelocityTracker.resetTracking()
                            panVelocityTracked = false
                            pinchOccurredInGesture = true
                            panSuppressedUntilMs = nowMs + PINCH_LIFT_GUARD_MS
                        }

                        if (activeNavTouchPositions.isEmpty()) {
                            val finalFlingVelocity = when {
                                zoomChangedInGesture || swipeAction != PageSwipeAction.NONE || multiFingerAction != MultiFingerTapAction.NONE -> Offset.Zero
                                latchedFlingVelocity != Offset.Zero -> latchedFlingVelocity
                                panVelocityTracked -> {
                                    val v = panVelocityTracker.calculateVelocity()
                                    Offset(v.x, v.y)
                                }
                                else -> Offset.Zero
                            }
                            resetFlingVelocity()
                            pinchOccurredInGesture = false
                            callbacks.onPanZoomEnd()
                            callbacks.onPanZoomEndWithVelocity(finalFlingVelocity)
                            if (!isWritingLocked) {
                                when {
                                    swipeAction != PageSwipeAction.NONE -> {
                                        callbacks.onPageSwipeAction(swipeAction)
                                    }
                                    multiFingerAction == MultiFingerTapAction.TWO_FINGER_UNDO -> {
                                        callbacks.onTwoFingerTapUndo()
                                    }
                                    multiFingerAction == MultiFingerTapAction.THREE_FINGER_REDO -> {
                                        callbacks.onThreeFingerTapRedo()
                                    }
                                    else -> {
                                        val duration = nowMs - navGestureStartTimeMs
                                        if (!navMovedBeyondSlop && duration < TAP_MAX_DURATION_MS && navMaxPointerCount == 1) {
                                            val isDoubleTap =
                                                (nowMs - lastSingleTapUpTimeMs) < DOUBLE_TAP_WINDOW_MS &&
                                                    hypot(
                                                        (upPos.x - lastSingleTapPos.x).toDouble(),
                                                        (upPos.y - lastSingleTapPos.y).toDouble(),
                                                    ) < touchSlopPx * 2.5f
                                            if (isDoubleTap) {
                                                lastSingleTapUpTimeMs = Long.MIN_VALUE
                                                callbacks.onDoubleFingerTap()
                                            } else {
                                                lastSingleTapUpTimeMs = nowMs
                                                lastSingleTapPos = upPos
                                                callbacks.onSingleFingerTap(upPos)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isUp && (change.type == PointerType.Stylus || change.type == PointerType.Eraser)) {
                multiFingerFilter.onStylusUp(change.id, nowMs)
                pageSwipeController.onStylusUp(change.id, nowMs)
            }
        }

        // Compute focal-point pan & pinch delta ONLY when active pointer count stayed constant
        // (pointer count transitions NEVER cause centroid-jump pan spikes!).
        val currentNavCount = activeNavTouchPositions.size
        val singleFingerAfterPinchBlocked =
            currentNavCount == 1 && (pinchOccurredInGesture || nowMs < panSuppressedUntilMs)
        val allowPanZoomThisFrame = WritingLockPolicy.shouldApplyPanZoom(
            isWritingLockActive = isWritingLocked,
            allowTwoFingerPanInWritingLock = allowTwoFingerPanInLock,
            activeTouchCount = currentNavCount,
            prevTouchCount = prevNavCount,
            isStylusHovering = isStylusHovering,
            isInStylusCooldown = isInStylusGraceWindow(nowMs),
            isReadOnlyMode = isReadOnly,
            requireTwoFingerPanInEditMode = requireTwoFingerEditPan,
        )

        if (anyNavActiveBefore &&
            allowPanZoomThisFrame &&
            !singleFingerAfterPinchBlocked &&
            !stylusDownThisEvent &&
            !pageSwipeController.isCapturingHorizontalSwipe
        ) {
            val newCentroid = computeCentroid(activeNavTouchPositions.values)
            val newSpread = computeSpread(activeNavTouchPositions.values, newCentroid)
            val zoomFactor = if (currentNavCount >= 2 && prevNavSpread > 20f && newSpread > 20f) {
                (newSpread / prevNavSpread).coerceIn(0.8f, 1.25f)
            } else {
                1f
            }
            if (abs(zoomFactor - 1f) > 0.015f) {
                zoomChangedInGesture = true
                panVelocityTracker.resetTracking()
                panVelocityTracked = false
                latchedFlingVelocity = Offset.Zero
            } else if (!zoomChangedInGesture && newCentroid != prevNavCentroid) {
                if (!panVelocityTracked) {
                    panVelocityTracker.addPosition((nowMs - 16L).coerceAtLeast(0L), prevNavCentroid)
                }
                panVelocityTracker.addPosition(nowMs, newCentroid)
                panVelocityTracked = true
            }
            if (newCentroid != prevNavCentroid || zoomFactor != 1f) {
                callbacks.onPanZoom(prevNavCentroid, newCentroid, zoomFactor)
            }
        }

        // Magnetic ruler 1-finger drag / 2-finger drag + rotate (only when touch pointer count is stable)
        val currentRulerCount = activeRulerTouchPositions.size
        if (prevRulerCount > 0 && currentRulerCount > 0 && currentRulerCount == prevRulerCount) {
            val currCentroid = computeCentroid(activeRulerTouchPositions.values)
            val prevWorld = callbacks.screenToWorld(prevRulerCentroid)
            val currWorld = callbacks.screenToWorld(currCentroid)
            val ruler = callbacks.getRulerState()
            if (currentRulerCount == 1) {
                val dx = currWorld.x - prevWorld.x
                val dy = currWorld.y - prevWorld.y
                if (dx != 0f || dy != 0f) {
                    callbacks.onRulerUpdate(
                        ruler.copy(
                            centerX = ruler.centerX + dx,
                            centerY = ruler.centerY + dy,
                        ),
                    )
                }
            } else {
                val ids = activeRulerTouchPositions.keys.toList()
                val id0 = ids[0]
                val id1 = ids[1]
                val p0 = prevRulerPositions[id0]
                val p1 = prevRulerPositions[id1]
                val c0 = activeRulerTouchPositions[id0]
                val c1 = activeRulerTouchPositions[id1]
                var angleDelta = 0f
                if (p0 != null && p1 != null && c0 != null && c1 != null) {
                    val prevDx = p1.x - p0.x
                    val prevDy = p1.y - p0.y
                    val currDx = c1.x - c0.x
                    val currDy = c1.y - c0.y
                    if (hypot(prevDx.toDouble(), prevDy.toDouble()) > 10.0 &&
                        hypot(currDx.toDouble(), currDy.toDouble()) > 10.0
                    ) {
                        val prevAng = Math.toDegrees(atan2(prevDy.toDouble(), prevDx.toDouble())).toFloat()
                        val currAng = Math.toDegrees(atan2(currDy.toDouble(), currDx.toDouble())).toFloat()
                        angleDelta = RulerMath.normalizeDeltaDeg(currAng - prevAng)
                    }
                }
                val (updated, nextRaw) = RulerMath.transformByTwoFingers(
                    ruler = ruler,
                    rawAngleDeg = rulerRawAngleDeg,
                    prevCentroidWorld = prevWorld,
                    currCentroidWorld = currWorld,
                    angleDeltaDeg = angleDelta,
                )
                rulerRawAngleDeg = nextRaw
                if ((!rulerWasSnapped && updated.isSnapped) ||
                    (rulerWasSnapped && updated.isSnapped && updated.angleDeg != ruler.angleDeg)
                ) {
                    callbacks.onSnapHaptic()
                }
                rulerWasSnapped = updated.isSnapped
                callbacks.onRulerUpdate(updated)
            }
        }
    }

    private fun isMotionEventCanceled(motionEvent: MotionEvent?): Boolean {
        if (motionEvent == null) return false
        if (motionEvent.actionMasked == MotionEvent.ACTION_CANCEL) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (motionEvent.flags and MotionEvent.FLAG_CANCELED) != 0
    }

    private fun resolvePointerIndex(motionEvent: MotionEvent, change: PointerInputChange): Int {
        val idxById = motionEvent.findPointerIndex(change.id.value.toInt())
        return when {
            idxById in 0 until motionEvent.pointerCount -> idxById
            motionEvent.actionIndex in 0 until motionEvent.pointerCount -> motionEvent.actionIndex
            else -> 0
        }
    }

    private fun extractStylusTiltAndOrientation(motionEvent: MotionEvent?, change: PointerInputChange): Pair<Float, Float> {
        if (motionEvent == null || motionEvent.pointerCount <= 0) {
            return Float.NaN to Float.NaN
        }
        val idx = resolvePointerIndex(motionEvent, change)
        val tilt = motionEvent.getAxisValue(MotionEvent.AXIS_TILT, idx)
        val orient = motionEvent.getOrientation(idx)
        return tilt to orient
    }

    private fun extractTouchMajorMm(motionEvent: MotionEvent?, change: PointerInputChange): Float {
        if (motionEvent == null || xdpi <= 0f || motionEvent.pointerCount <= 0) return 0f
        val idx = resolvePointerIndex(motionEvent, change)
        return WritingLockPolicy.touchMajorPxToMm(motionEvent.getTouchMajor(idx), xdpi)
    }

    private fun extractTouchMinorMm(motionEvent: MotionEvent?, change: PointerInputChange): Float {
        if (motionEvent == null || xdpi <= 0f || motionEvent.pointerCount <= 0) return 0f
        val idx = resolvePointerIndex(motionEvent, change)
        return WritingLockPolicy.touchMajorPxToMm(motionEvent.getTouchMinor(idx), xdpi)
    }

    private fun isToolTypePalmAt(motionEvent: MotionEvent, pointerIndex: Int): Boolean {
        // Android / OEM digitizers report palm contacts using toolType == 5 (TOOL_TYPE_PALM)
        return motionEvent.getToolType(pointerIndex) == TOOL_TYPE_PALM_RAW
    }

    private fun isToolTypePalm(motionEvent: MotionEvent?, change: PointerInputChange): Boolean {
        if (motionEvent == null || motionEvent.pointerCount <= 0) return false
        return isToolTypePalmAt(motionEvent, resolvePointerIndex(motionEvent, change))
    }

    private fun computeCentroid(points: Collection<Offset>): Offset {
        if (points.isEmpty()) return Offset.Zero
        var sx = 0f
        var sy = 0f
        for (p in points) {
            sx += p.x
            sy += p.y
        }
        return Offset(sx / points.size, sy / points.size)
    }

    private fun computeSpread(points: Collection<Offset>, centroid: Offset): Float {
        if (points.size < 2) return 0f
        var sum = 0f
        for (p in points) {
            sum += hypot((p.x - centroid.x).toDouble(), (p.y - centroid.y).toDouble()).toFloat()
        }
        return sum / points.size
    }

    companion object {
        const val PALM_TOUCH_MAJOR_MM = WritingLockPolicy.PALM_CANCEL_TOUCH_MAJOR_MM
        private const val TOOL_TYPE_PALM_RAW = 5
        const val TAP_MAX_DURATION_MS = 250L
        const val DOUBLE_TAP_WINDOW_MS = 320L
        const val PINCH_LIFT_GUARD_MS = 120L
        const val HOLD_TO_SNAP_MS = 480L
        const val MIN_HOLD_SCREEN_DIAG_DP = 36f
        private const val MAX_HOLD_POINTS = 6000
    }
}
