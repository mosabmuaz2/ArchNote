package com.archnote.core.ink

import android.os.Build
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.archnote.core.designsystem.ArchNoteMotion
import com.archnote.core.sketch.Point2D
import kotlin.math.hypot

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
    STYLUS_ERASER,
    STYLUS_LASSO,
    TOUCH_NAVIGATION,
    IGNORED_PALM_OR_GRACE,
}

class InputRouterState(
    private val xdpi: Float,
    private val touchSlopPx: Float = 18f,
    private val stylusGraceWindowMs: Long = ArchNoteMotion.STYLUS_GRACE_WINDOW_MS,
) {
    private val pointerRoutes = HashMap<PointerId, PointerRoute>()
    private val activeStylusPointers = HashSet<PointerId>()
    private var lastStylusUpTimeMs: Long = Long.MIN_VALUE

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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if ((motionEvent.flags and MotionEvent.FLAG_CANCELED) != 0) return true
        }
        val touchMajorPx = motionEvent.getTouchMajor(pointerIndex)
        if (touchMajorPx <= 0f || xdpi <= 0f) return false
        val touchMajorMm = (touchMajorPx / xdpi) * 25.4f
        return touchMajorMm >= PALM_TOUCH_MAJOR_MM
    }

    fun isInStylusGraceWindow(nowMs: Long): Boolean {
        if (activeStylusPointers.isNotEmpty()) return true
        if (lastStylusUpTimeMs == Long.MIN_VALUE) return false
        return (nowMs - lastStylusUpTimeMs) in 0L..stylusGraceWindowMs
    }

    fun classifyNewPointer(
        change: PointerInputChange,
        motionEvent: MotionEvent?,
        nowMs: Long,
        isStylusInkingTool: Boolean,
        isLassoTool: Boolean,
        isEraserTool: Boolean,
    ): PointerRoute {
        val isStylus = change.type == PointerType.Stylus
        val isEraserTip = change.type == PointerType.Eraser

        if (isStylus || isEraserTip) {
            activeStylusPointers.add(change.id)
            val barrelButtonHeld = motionEvent != null &&
                (motionEvent.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0

            val route = when {
                isEraserTip || barrelButtonHeld || isEraserTool -> PointerRoute.STYLUS_ERASER
                isLassoTool -> PointerRoute.STYLUS_LASSO
                isStylusInkingTool -> PointerRoute.STYLUS_INK_FALLTHROUGH
                else -> PointerRoute.STYLUS_ERASER
            }
            allowNextStylusBrush = (route == PointerRoute.STYLUS_INK_FALLTHROUGH)
            return route
        }

        // Finger / touch / mouse: NEVER falls through to wet ink!
        allowNextStylusBrush = false
        if (isInStylusGraceWindow(nowMs)) {
            return PointerRoute.IGNORED_PALM_OR_GRACE
        }

        val pointerIndex = motionEvent?.let { me ->
            val actionIdx = me.actionIndex
            if (actionIdx in 0 until me.pointerCount) actionIdx else 0
        } ?: -1
        if (isPalmContact(motionEvent, pointerIndex)) {
            return PointerRoute.IGNORED_PALM_OR_GRACE
        }

        return PointerRoute.TOUCH_NAVIGATION
    }

    data class Callbacks(
        val isStylusInkingTool: () -> Boolean,
        val isHighlighterTool: () -> Boolean,
        val isLassoTool: () -> Boolean,
        val isEraserTool: () -> Boolean,
        val screenToWorld: (Offset) -> Point2D,
        val onStylusDown: () -> Unit,
        val onEraseStart: (Offset) -> Unit,
        val onEraseMove: (Offset) -> Unit,
        val onEraseEnd: () -> Unit,
        val onLassoDown: (Offset) -> Unit,
        val onLassoMove: (Offset) -> Unit,
        val onLassoUp: () -> Unit,
        val onPanZoomStart: () -> Unit,
        val onPanZoom: (prevCentroid: Offset, newCentroid: Offset, zoomFactor: Float) -> Unit,
        val onPanZoomEnd: () -> Unit,
        val onSingleFingerTap: (Offset) -> Unit,
        val onDoubleFingerTap: () -> Unit,
        val onTwoFingerTapUndo: () -> Unit,
        val onThreeFingerTapRedo: () -> Unit,
    )

    fun processInitialPass(
        event: PointerEvent,
        nowMs: Long,
        callbacks: Callbacks,
    ) {
        val motionEvent = event.motionEvent
        val prevNavCount = activeNavTouchPositions.size
        val prevNavCentroid = computeCentroid(activeNavTouchPositions.values)
        val prevNavSpread = computeSpread(activeNavTouchPositions.values, prevNavCentroid)

        val anyNavActiveBefore = prevNavCount > 0
        var stylusDownThisEvent = false

        for (change in event.changes) {
            val isNewDown = !change.previousPressed && change.pressed
            val isUp = change.previousPressed && !change.pressed

            val route = if (isNewDown) {
                val r = classifyNewPointer(
                    change = change,
                    motionEvent = motionEvent,
                    nowMs = nowMs,
                    isStylusInkingTool = callbacks.isStylusInkingTool(),
                    isLassoTool = callbacks.isLassoTool(),
                    isEraserTool = callbacks.isEraserTool(),
                )
                pointerRoutes[change.id] = r
                if (change.type == PointerType.Stylus || change.type == PointerType.Eraser) {
                    stylusDownThisEvent = true
                }
                r
            } else {
                pointerRoutes[change.id] ?: PointerRoute.IGNORED_PALM_OR_GRACE
            }

            // If stylus goes down while touches are panning, cancel touch navigation immediately
            if (stylusDownThisEvent && activeNavTouchPositions.isNotEmpty()) {
                activeNavTouchPositions.clear()
                activeNavTouchDownPositions.clear()
                pinchOccurredInGesture = false
                callbacks.onPanZoomEnd()
            }

            when (route) {
                PointerRoute.STYLUS_INK_FALLTHROUGH -> {
                    // DO NOT consume — let InProgressStrokes receive raw high-frequency stylus points!
                    if (isNewDown) {
                        callbacks.onStylusDown()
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
                        }
                    } else if (change.pressed && callbacks.isHighlighterTool()) {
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
                    }
                    if (isUp) {
                        activeStylusPointers.remove(change.id)
                        lastStylusUpTimeMs = nowMs
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.STYLUS_ERASER -> {
                    change.consume()
                    if (isNewDown) {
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

                PointerRoute.IGNORED_PALM_OR_GRACE -> {
                    // Consume so it NEVER leaks into InProgressStrokes!
                    change.consume()
                    if (isUp) {
                        pointerRoutes.remove(change.id)
                    }
                }

                PointerRoute.TOUCH_NAVIGATION -> {
                    // Always consume touch so it NEVER produces ink!
                    change.consume()
                    if (isNewDown) {
                        if (activeNavTouchPositions.isEmpty()) {
                            navGestureStartTimeMs = nowMs
                            navMaxPointerCount = 1
                            navMovedBeyondSlop = false
                            pinchOccurredInGesture = false
                            callbacks.onPanZoomStart()
                        }
                        activeNavTouchPositions[change.id] = change.position
                        activeNavTouchDownPositions[change.id] = change.position
                        if (activeNavTouchPositions.size > navMaxPointerCount) {
                            navMaxPointerCount = activeNavTouchPositions.size
                        }
                        if (activeNavTouchPositions.size >= 2) {
                            pinchOccurredInGesture = true
                        }
                    } else if (change.pressed) {
                        activeNavTouchPositions[change.id] = change.position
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

                        // 120 ms pan-suppression guard when dropping from 2+ fingers to 1 finger
                        // prevents single-finger lift-off spikes / camera drift!
                        if (countBeforeRemove >= 2 && activeNavTouchPositions.size == 1) {
                            pinchOccurredInGesture = true
                            panSuppressedUntilMs = nowMs + PINCH_LIFT_GUARD_MS
                        }

                        if (activeNavTouchPositions.isEmpty()) {
                            pinchOccurredInGesture = false
                            callbacks.onPanZoomEnd()
                            val duration = nowMs - navGestureStartTimeMs
                            if (!navMovedBeyondSlop && duration < TAP_MAX_DURATION_MS) {
                                when (navMaxPointerCount) {
                                    1 -> {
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
                                    2 -> callbacks.onTwoFingerTapUndo()
                                    3 -> callbacks.onThreeFingerTapRedo()
                                }
                            }
                        }
                    }
                }
            }
        }

        // Compute focal-point pan & pinch delta ONLY when active pointer count stayed constant
        // (pointer count transitions NEVER cause centroid-jump pan spikes!).
        val currentNavCount = activeNavTouchPositions.size
        val pointerCountStable = currentNavCount == prevNavCount
        val singleFingerAfterPinchBlocked =
            currentNavCount == 1 && (pinchOccurredInGesture || nowMs < panSuppressedUntilMs)

        if (anyNavActiveBefore &&
            currentNavCount > 0 &&
            pointerCountStable &&
            !singleFingerAfterPinchBlocked &&
            !stylusDownThisEvent
        ) {
            val newCentroid = computeCentroid(activeNavTouchPositions.values)
            val newSpread = computeSpread(activeNavTouchPositions.values, newCentroid)
            val zoomFactor = if (currentNavCount >= 2 && prevNavSpread > 20f && newSpread > 20f) {
                (newSpread / prevNavSpread).coerceIn(0.8f, 1.25f)
            } else {
                1f
            }
            if (newCentroid != prevNavCentroid || zoomFactor != 1f) {
                callbacks.onPanZoom(prevNavCentroid, newCentroid, zoomFactor)
            }
        }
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
        const val PALM_TOUCH_MAJOR_MM = 12.0f
        const val TAP_MAX_DURATION_MS = 250L
        const val DOUBLE_TAP_WINDOW_MS = 320L
        const val PINCH_LIFT_GUARD_MS = 120L
    }
}
