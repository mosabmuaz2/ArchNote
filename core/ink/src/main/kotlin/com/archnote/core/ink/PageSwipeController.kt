package com.archnote.core.ink

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import com.archnote.core.designsystem.ArchNoteMotion
import kotlin.math.abs

enum class PageSwipeAction {
    NONE,
    PREVIOUS_PAGE,
    NEXT_PAGE,
    ADD_NEW_PAGE,
}

enum class PageSwipeDirection {
    NONE,
    TO_PREVIOUS,
    TO_NEXT,
    TO_ADD_PAGE,
}

@Immutable
data class PageSwipeVisualState(
    val offsetXPx: Float = 0f,
    val direction: PageSwipeDirection = PageSwipeDirection.NONE,
    val progress: Float = 0f,
    val isArmedToCommit: Boolean = false,
    val isOverscrollMode: Boolean = false,
)

/**
 * Pure, JVM-testable GoodNotes-grade horizontal finger-swipe page navigation & pull-to-add-page controller.
 *
 * Strict invariants:
 * - Touch-only: responds STRICTLY to single-finger [PointerType.Touch], never [PointerType.Stylus] / [PointerType.Eraser].
 * - Palm-safe: ignores swipes while stylus is hovering, active, or within [stylusCooldownMs], rejects
 *   oversized palm contacts (`touchMajorMm > 18 mm`) and `FLAG_CANCELED` pointers, and cancels immediately
 *   when a second finger touches down so 2-finger pinch-zoom/pan and 2/3-finger Undo/Redo never conflict.
 * - Zoom-aware:
 *   - At fit-width / unzoomed (`zoom <= fitZoom * 1.05f`): single-finger horizontal swipe glides the page
 *     and turns at >= 22% screen width or crisp horizontal fling velocity.
 *   - When zoomed in (`zoom > fitZoom * 1.05f`): normal panning never flips prematurely; only deliberate
 *     overscroll past the left/right page boundary accumulates rubber-band resistance and flips on release.
 * - Pull past last page: swiping/overscrolling left on the last page reveals a sleek "+ Release for new page"
 *   indicator and returns [PageSwipeAction.ADD_NEW_PAGE] on release past threshold.
 */
class PageSwipeController(
    density: Float,
    private val touchSlopPx: Float = 18f,
    private val stylusCooldownMs: Long = ArchNoteMotion.STYLUS_GRACE_WINDOW_MS,
    private val maxPalmTouchMajorMm: Float = MAX_PALM_TOUCH_MAJOR_MM,
) {
    private val safeDensity = density.coerceAtLeast(0.5f)
    private val flingVelocityPxPerSec = FLING_VELOCITY_DP_PER_SEC * safeDensity

    private val activeStylusPointers = HashSet<PointerId>()
    private var lastStylusUpTimeMs: Long = Long.MIN_VALUE
    var isStylusHovering: Boolean = false
        private set

    private enum class GestureAxis {
        UNDECIDED,
        HORIZONTAL_SWIPE,
        VERTICAL_OR_PAN,
        INVALIDATED,
    }

    private var activeTouchId: PointerId? = null
    private var downPos: Offset = Offset.Zero
    private var lastPos: Offset = Offset.Zero
    private var downTimeMs: Long = 0L
    private var lastMoveTimeMs: Long = 0L
    private var velocityXPxPerSec: Float = 0f
    private var axis: GestureAxis = GestureAxis.UNDECIDED
    private var zoomedOverscrollPx: Float = 0f

    var visualState: PageSwipeVisualState = PageSwipeVisualState()
        private set

    /** True when the controller has locked into a fit-zoom horizontal page swipe and camera pan should pause. */
    val isCapturingHorizontalSwipe: Boolean
        get() = axis == GestureAxis.HORIZONTAL_SWIPE

    fun onStylusHoverEnter(nowMs: Long) {
        isStylusHovering = true
        cancelGesture()
    }

    fun onStylusHoverMove(nowMs: Long) {
        isStylusHovering = true
        cancelGesture()
    }

    fun onStylusHoverExit(nowMs: Long) {
        isStylusHovering = false
    }

    fun onStylusDown(pointerId: PointerId, nowMs: Long) {
        activeStylusPointers.add(pointerId)
        cancelGesture()
    }

    fun onStylusUp(pointerId: PointerId, nowMs: Long) {
        activeStylusPointers.remove(pointerId)
        lastStylusUpTimeMs = nowMs
        cancelGesture()
    }

    fun isStylusLocked(nowMs: Long): Boolean {
        if (isStylusHovering || activeStylusPointers.isNotEmpty()) return true
        if (lastStylusUpTimeMs == Long.MIN_VALUE) return false
        return (nowMs - lastStylusUpTimeMs) in 0L..stylusCooldownMs
    }

    fun cancelGesture() {
        activeTouchId = null
        axis = GestureAxis.INVALIDATED
        zoomedOverscrollPx = 0f
        velocityXPxPerSec = 0f
        visualState = PageSwipeVisualState()
    }

    fun onPointerDown(
        pointerId: PointerId,
        pointerType: PointerType,
        position: Offset,
        nowMs: Long,
        activeTouchCount: Int,
        touchMajorMm: Float = 0f,
        isCanceled: Boolean = false,
    ) {
        // Multi-finger gesture -> immediately yield to pinch/pan/undo/redo
        if (activeTouchCount > 1 || activeTouchId != null) {
            cancelGesture()
            return
        }
        if (pointerType != PointerType.Touch ||
            isStylusLocked(nowMs) ||
            isCanceled ||
            touchMajorMm > maxPalmTouchMajorMm
        ) {
            cancelGesture()
            return
        }
        activeTouchId = pointerId
        downPos = position
        lastPos = position
        downTimeMs = nowMs
        lastMoveTimeMs = nowMs
        velocityXPxPerSec = 0f
        axis = GestureAxis.UNDECIDED
        zoomedOverscrollPx = 0f
        visualState = PageSwipeVisualState()
    }

    fun onPointerMove(
        pointerId: PointerId,
        position: Offset,
        nowMs: Long,
        viewportWidthPx: Float,
        zoom: Float,
        fitZoom: Float,
        atLeftBoundary: Boolean,
        atRightBoundary: Boolean,
        pageIndex: Int,
        pageCount: Int,
        touchMajorMm: Float = 0f,
        isCanceled: Boolean = false,
        allowPullToAddPage: Boolean = true,
    ): PageSwipeVisualState {
        if (pointerId != activeTouchId || axis == GestureAxis.INVALIDATED) {
            return visualState
        }
        if (isStylusLocked(nowMs) || isCanceled || touchMajorMm > maxPalmTouchMajorMm) {
            cancelGesture()
            return visualState
        }

        val safeViewportW = viewportWidthPx.coerceAtLeast(1f)
        val stepDx = position.x - lastPos.x
        val stepDy = position.y - lastPos.y
        val dtMs = (nowMs - lastMoveTimeMs).coerceAtLeast(1L)
        if (stepDx != 0f) {
            val instVel = (stepDx / dtMs.toFloat()) * 1000f
            velocityXPxPerSec = if (velocityXPxPerSec == 0f) instVel else velocityXPxPerSec * 0.45f + instVel * 0.55f
        }
        lastPos = position
        lastMoveTimeMs = nowMs

        val totalDx = position.x - downPos.x
        val totalDy = position.y - downPos.y
        val isZoomedIn = isZoomedIn(zoom, fitZoom)

        if (!isZoomedIn) {
            // Fit-width / unzoomed mode: lock horizontal vs vertical once past touch slop
            if (axis == GestureAxis.UNDECIDED) {
                val absDx = abs(totalDx)
                val absDy = abs(totalDy)
                if (absDx >= touchSlopPx || absDy >= touchSlopPx) {
                    axis = if (absDx >= absDy * HORIZONTAL_DOMINANCE_RATIO) {
                        GestureAxis.HORIZONTAL_SWIPE
                    } else {
                        GestureAxis.VERTICAL_OR_PAN
                    }
                }
            }
            if (axis != GestureAxis.HORIZONTAL_SWIPE) {
                return visualState
            }

            val commitThresholdPx = safeViewportW * FIT_ZOOM_COMMIT_FRACTION
            val direction = resolveDirection(totalDx, pageIndex, pageCount, allowPullToAddPage)
            val visualOffset = when {
                totalDx > 0f && pageIndex <= 0 -> totalDx * FIRST_PAGE_RESISTANCE
                totalDx < 0f && pageIndex >= pageCount - 1 && !allowPullToAddPage -> totalDx * FIRST_PAGE_RESISTANCE
                direction == PageSwipeDirection.TO_ADD_PAGE -> totalDx * ADD_PAGE_RESISTANCE
                else -> totalDx
            }
            val progress = (abs(totalDx) / commitThresholdPx).coerceIn(0f, 1.5f)
            val canCommit = direction != PageSwipeDirection.NONE
            val isArmed = canCommit && abs(totalDx) >= commitThresholdPx

            visualState = PageSwipeVisualState(
                offsetXPx = visualOffset,
                direction = direction,
                progress = progress,
                isArmedToCommit = isArmed,
                isOverscrollMode = false,
            )
            return visualState
        } else {
            // Zoomed-in mode: normal panning across page; only deliberate overscroll at horizontal boundary
            if (axis == GestureAxis.HORIZONTAL_SWIPE) {
                axis = GestureAxis.VERTICAL_OR_PAN
            }
            val isHorizontalStep = abs(stepDx) > abs(stepDy) * ZOOMED_OVERSCROLL_DOMINANCE_RATIO

            when {
                // Pushing further right while already at left edge -> previous page overscroll
                atLeftBoundary && stepDx > 0f && isHorizontalStep && pageIndex > 0 -> {
                    zoomedOverscrollPx = (zoomedOverscrollPx + stepDx).coerceAtLeast(0f)
                }
                // Pushing further left while already at right edge -> next / add page overscroll
                atRightBoundary && stepDx < 0f && isHorizontalStep -> {
                    zoomedOverscrollPx = (zoomedOverscrollPx + stepDx).coerceAtMost(0f)
                }
                // Pulling back from an active overscroll
                zoomedOverscrollPx > 0f && stepDx < 0f -> {
                    zoomedOverscrollPx = (zoomedOverscrollPx + stepDx).coerceAtLeast(0f)
                }
                zoomedOverscrollPx < 0f && stepDx > 0f -> {
                    zoomedOverscrollPx = (zoomedOverscrollPx + stepDx).coerceAtMost(0f)
                }
                // Not at boundary -> decay any residual overscroll to 0
                !atLeftBoundary && zoomedOverscrollPx > 0f -> {
                    zoomedOverscrollPx = 0f
                }
                !atRightBoundary && zoomedOverscrollPx < 0f -> {
                    zoomedOverscrollPx = 0f
                }
            }

            if (abs(zoomedOverscrollPx) < touchSlopPx * 0.5f) {
                visualState = PageSwipeVisualState()
                return visualState
            }

            val overscrollThresholdPx = safeViewportW * ZOOMED_OVERSCROLL_COMMIT_FRACTION
            val direction = resolveDirection(zoomedOverscrollPx, pageIndex, pageCount, allowPullToAddPage)
            val progress = (abs(zoomedOverscrollPx) / overscrollThresholdPx).coerceIn(0f, 1.5f)
            val isArmed = direction != PageSwipeDirection.NONE && abs(zoomedOverscrollPx) >= overscrollThresholdPx
            visualState = PageSwipeVisualState(
                offsetXPx = zoomedOverscrollPx * ZOOMED_OVERSCROLL_RESISTANCE,
                direction = direction,
                progress = progress,
                isArmedToCommit = isArmed,
                isOverscrollMode = true,
            )
            return visualState
        }
    }

    fun onPointerUp(
        pointerId: PointerId,
        position: Offset,
        nowMs: Long,
        viewportWidthPx: Float,
        zoom: Float,
        fitZoom: Float,
        pageIndex: Int,
        pageCount: Int,
        touchMajorMm: Float = 0f,
        isCanceled: Boolean = false,
        allowPullToAddPage: Boolean = true,
    ): PageSwipeAction {
        if (pointerId != activeTouchId || axis == GestureAxis.INVALIDATED) {
            cancelGesture()
            return PageSwipeAction.NONE
        }
        if (isStylusLocked(nowMs) || isCanceled || touchMajorMm > maxPalmTouchMajorMm) {
            cancelGesture()
            return PageSwipeAction.NONE
        }

        val safeViewportW = viewportWidthPx.coerceAtLeast(1f)
        val totalDx = position.x - downPos.x
        val isZoomedIn = isZoomedIn(zoom, fitZoom)

        val action = if (!isZoomedIn && axis == GestureAxis.HORIZONTAL_SWIPE) {
            val commitThresholdPx = safeViewportW * FIT_ZOOM_COMMIT_FRACTION
            val flingMinDistPx = safeViewportW * FLING_MIN_DISTANCE_FRACTION
            val isFlingLeft = velocityXPxPerSec <= -flingVelocityPxPerSec && -totalDx >= flingMinDistPx
            val isFlingRight = velocityXPxPerSec >= flingVelocityPxPerSec && totalDx >= flingMinDistPx

            when {
                totalDx <= -commitThresholdPx || isFlingLeft -> {
                    when {
                        pageIndex < pageCount - 1 -> PageSwipeAction.NEXT_PAGE
                        allowPullToAddPage -> PageSwipeAction.ADD_NEW_PAGE
                        else -> PageSwipeAction.NONE
                    }
                }
                totalDx >= commitThresholdPx || isFlingRight -> {
                    if (pageIndex > 0) PageSwipeAction.PREVIOUS_PAGE else PageSwipeAction.NONE
                }
                else -> PageSwipeAction.NONE
            }
        } else if (isZoomedIn) {
            val overscrollThresholdPx = safeViewportW * ZOOMED_OVERSCROLL_COMMIT_FRACTION
            when {
                zoomedOverscrollPx <= -overscrollThresholdPx -> {
                    when {
                        pageIndex < pageCount - 1 -> PageSwipeAction.NEXT_PAGE
                        allowPullToAddPage -> PageSwipeAction.ADD_NEW_PAGE
                        else -> PageSwipeAction.NONE
                    }
                }
                zoomedOverscrollPx >= overscrollThresholdPx -> {
                    if (pageIndex > 0) PageSwipeAction.PREVIOUS_PAGE else PageSwipeAction.NONE
                }
                else -> PageSwipeAction.NONE
            }
        } else {
            PageSwipeAction.NONE
        }

        // Reset internal state cleanly
        activeTouchId = null
        axis = GestureAxis.UNDECIDED
        zoomedOverscrollPx = 0f
        velocityXPxPerSec = 0f
        visualState = PageSwipeVisualState()
        return action
    }

    private fun resolveDirection(
        dx: Float,
        pageIndex: Int,
        pageCount: Int,
        allowPullToAddPage: Boolean = true,
    ): PageSwipeDirection = when {
        dx < 0f && pageIndex < pageCount - 1 -> PageSwipeDirection.TO_NEXT
        dx < 0f && pageIndex >= pageCount - 1 && allowPullToAddPage -> PageSwipeDirection.TO_ADD_PAGE
        dx > 0f && pageIndex > 0 -> PageSwipeDirection.TO_PREVIOUS
        else -> PageSwipeDirection.NONE
    }

    companion object {
        const val FIT_ZOOM_TOLERANCE = 1.05f
        const val FIT_ZOOM_COMMIT_FRACTION = 0.22f
        const val FLING_MIN_DISTANCE_FRACTION = 0.10f
        const val FLING_VELOCITY_DP_PER_SEC = 580f
        const val ZOOMED_OVERSCROLL_COMMIT_FRACTION = 0.18f
        const val HORIZONTAL_DOMINANCE_RATIO = 1.25f
        const val ZOOMED_OVERSCROLL_DOMINANCE_RATIO = 1.35f
        const val FIRST_PAGE_RESISTANCE = 0.22f
        const val ADD_PAGE_RESISTANCE = 0.45f
        const val ZOOMED_OVERSCROLL_RESISTANCE = 0.35f
        const val MAX_PALM_TOUCH_MAJOR_MM = 15f

        fun isZoomedIn(zoom: Float, fitZoom: Float): Boolean {
            val base = fitZoom.coerceAtLeast(0.1f)
            return zoom > base * FIT_ZOOM_TOLERANCE
        }
    }
}
