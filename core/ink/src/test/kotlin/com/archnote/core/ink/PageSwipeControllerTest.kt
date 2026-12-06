package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageSwipeControllerTest {

    private val viewportW = 1000f

    @Test
    fun fitZoom_leftSwipeAdvancesPage_rightSwipeRetreatsPage() {
        val ctrl = PageSwipeController(density = 2f)

        // Swipe left on page 1 of 3 (>= 22% of 1000px = 220px)
        ctrl.onPointerDown(PointerId(1), PointerType.Touch, Offset(600f, 400f), nowMs = 1000L, activeTouchCount = 1)
        val visual = ctrl.onPointerMove(
            pointerId = PointerId(1),
            position = Offset(340f, 405f),
            nowMs = 1120L,
            viewportWidthPx = viewportW,
            zoom = 1.0f,
            fitZoom = 1.0f,
            atLeftBoundary = true,
            atRightBoundary = true,
            pageIndex = 1,
            pageCount = 3,
        )
        assertThat(visual.direction).isEqualTo(PageSwipeDirection.TO_NEXT)
        assertThat(visual.isArmedToCommit).isTrue()
        assertThat(ctrl.isCapturingHorizontalSwipe).isTrue()

        val nextAction = ctrl.onPointerUp(
            pointerId = PointerId(1),
            position = Offset(340f, 405f),
            nowMs = 1140L,
            viewportWidthPx = viewportW,
            zoom = 1.0f,
            fitZoom = 1.0f,
            pageIndex = 1,
            pageCount = 3,
        )
        assertThat(nextAction).isEqualTo(PageSwipeAction.NEXT_PAGE)

        // Swipe right on page 1 of 3
        ctrl.onPointerDown(PointerId(2), PointerType.Touch, Offset(300f, 400f), nowMs = 2000L, activeTouchCount = 1)
        ctrl.onPointerMove(
            pointerId = PointerId(2),
            position = Offset(580f, 408f),
            nowMs = 2120L,
            viewportWidthPx = viewportW,
            zoom = 1.02f,
            fitZoom = 1.0f,
            atLeftBoundary = true,
            atRightBoundary = true,
            pageIndex = 1,
            pageCount = 3,
        )
        val prevAction = ctrl.onPointerUp(
            pointerId = PointerId(2),
            position = Offset(580f, 408f),
            nowMs = 2140L,
            viewportWidthPx = viewportW,
            zoom = 1.02f,
            fitZoom = 1.0f,
            pageIndex = 1,
            pageCount = 3,
        )
        assertThat(prevAction).isEqualTo(PageSwipeAction.PREVIOUS_PAGE)
    }

    @Test
    fun ignoresStylus_stylusHover_palmContacts_andSecondFinger() {
        val ctrl = PageSwipeController(density = 2f)

        // 1. Stylus pointer must NEVER flip pages
        ctrl.onPointerDown(PointerId(10), PointerType.Stylus, Offset(700f, 400f), nowMs = 1000L, activeTouchCount = 1)
        ctrl.onPointerMove(PointerId(10), Offset(200f, 400f), 1100L, viewportW, 1f, 1f, true, true, 0, 3)
        assertThat(ctrl.onPointerUp(PointerId(10), Offset(200f, 400f), 1120L, viewportW, 1f, 1f, 0, 3))
            .isEqualTo(PageSwipeAction.NONE)

        // 2. Active stylus hover blocks finger swipe
        ctrl.onStylusHoverEnter(nowMs = 2000L)
        ctrl.onPointerDown(PointerId(11), PointerType.Touch, Offset(700f, 400f), nowMs = 2010L, activeTouchCount = 1)
        ctrl.onPointerMove(PointerId(11), Offset(200f, 400f), 2100L, viewportW, 1f, 1f, true, true, 0, 3)
        assertThat(ctrl.onPointerUp(PointerId(11), Offset(200f, 400f), 2120L, viewportW, 1f, 1f, 0, 3))
            .isEqualTo(PageSwipeAction.NONE)
        ctrl.onStylusHoverExit(nowMs = 2200L)

        // 3. Oversized palm touch (> 18 mm) is rejected
        ctrl.onPointerDown(
            PointerId(12),
            PointerType.Touch,
            Offset(700f, 400f),
            nowMs = 3000L,
            activeTouchCount = 1,
            touchMajorMm = 24f,
        )
        ctrl.onPointerMove(PointerId(12), Offset(200f, 400f), 3100L, viewportW, 1f, 1f, true, true, 0, 3, touchMajorMm = 24f)
        assertThat(ctrl.onPointerUp(PointerId(12), Offset(200f, 400f), 3120L, viewportW, 1f, 1f, 0, 3, touchMajorMm = 24f))
            .isEqualTo(PageSwipeAction.NONE)

        // 4. Second finger landing cancels swipe immediately (no conflict with pinch / 2-finger Undo)
        ctrl.onPointerDown(PointerId(13), PointerType.Touch, Offset(700f, 400f), nowMs = 4000L, activeTouchCount = 1)
        ctrl.onPointerMove(PointerId(13), Offset(500f, 400f), 4060L, viewportW, 1f, 1f, true, true, 0, 3)
        assertThat(ctrl.isCapturingHorizontalSwipe).isTrue()
        ctrl.onPointerDown(PointerId(14), PointerType.Touch, Offset(400f, 450f), nowMs = 4070L, activeTouchCount = 2)
        assertThat(ctrl.isCapturingHorizontalSwipe).isFalse()
        assertThat(ctrl.onPointerUp(PointerId(13), Offset(200f, 400f), 4120L, viewportW, 1f, 1f, 0, 3))
            .isEqualTo(PageSwipeAction.NONE)
    }

    @Test
    fun zoomedIn_blocksMidPageFlip_allowsIntentionalBoundaryOverscroll() {
        val ctrl = PageSwipeController(density = 2f)

        // Zoomed in at 2.0x in the middle of the page (not at boundary) -> MUST NOT flip
        ctrl.onPointerDown(PointerId(20), PointerType.Touch, Offset(700f, 400f), nowMs = 1000L, activeTouchCount = 1)
        val midVisual = ctrl.onPointerMove(
            pointerId = PointerId(20),
            position = Offset(200f, 400f),
            nowMs = 1150L,
            viewportWidthPx = viewportW,
            zoom = 2.0f,
            fitZoom = 1.0f,
            atLeftBoundary = false,
            atRightBoundary = false,
            pageIndex = 1,
            pageCount = 3,
        )
        assertThat(midVisual.direction).isEqualTo(PageSwipeDirection.NONE)
        assertThat(ctrl.onPointerUp(PointerId(20), Offset(200f, 400f), 1180L, viewportW, 2.0f, 1.0f, 1, 3))
            .isEqualTo(PageSwipeAction.NONE)

        // Zoomed in at 2.0x and deliberately overscrolling past right boundary -> flips to NEXT_PAGE
        ctrl.onPointerDown(PointerId(21), PointerType.Touch, Offset(700f, 400f), nowMs = 2000L, activeTouchCount = 1)
        val edgeVisual = ctrl.onPointerMove(
            pointerId = PointerId(21),
            position = Offset(480f, 402f), // 220px overscroll >= 18% of 1000px
            nowMs = 2160L,
            viewportWidthPx = viewportW,
            zoom = 2.0f,
            fitZoom = 1.0f,
            atLeftBoundary = false,
            atRightBoundary = true,
            pageIndex = 1,
            pageCount = 3,
        )
        assertThat(edgeVisual.isOverscrollMode).isTrue()
        assertThat(edgeVisual.direction).isEqualTo(PageSwipeDirection.TO_NEXT)
        assertThat(edgeVisual.isArmedToCommit).isTrue()
        assertThat(ctrl.onPointerUp(PointerId(21), Offset(480f, 402f), 2180L, viewportW, 2.0f, 1.0f, 1, 3))
            .isEqualTo(PageSwipeAction.NEXT_PAGE)
    }

    @Test
    fun pullingLeftPastLastPage_triggersAddNewPage() {
        val ctrl = PageSwipeController(density = 2f)

        ctrl.onPointerDown(PointerId(30), PointerType.Touch, Offset(750f, 400f), nowMs = 1000L, activeTouchCount = 1)
        val visual = ctrl.onPointerMove(
            pointerId = PointerId(30),
            position = Offset(480f, 405f), // 270px left pull >= 22% threshold
            nowMs = 1150L,
            viewportWidthPx = viewportW,
            zoom = 1.0f,
            fitZoom = 1.0f,
            atLeftBoundary = true,
            atRightBoundary = true,
            pageIndex = 2,
            pageCount = 3, // last page
        )
        assertThat(visual.direction).isEqualTo(PageSwipeDirection.TO_ADD_PAGE)
        assertThat(visual.isArmedToCommit).isTrue()

        val action = ctrl.onPointerUp(
            pointerId = PointerId(30),
            position = Offset(480f, 405f),
            nowMs = 1180L,
            viewportWidthPx = viewportW,
            zoom = 1.0f,
            fitZoom = 1.0f,
            pageIndex = 2,
            pageCount = 3,
        )
        assertThat(action).isEqualTo(PageSwipeAction.ADD_NEW_PAGE)
    }
}
