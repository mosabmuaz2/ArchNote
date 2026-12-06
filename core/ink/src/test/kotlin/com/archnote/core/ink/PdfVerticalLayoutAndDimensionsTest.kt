package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PdfPageLayoutMath
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Focused JVM unit tests for Part A:
 * 1. Exact 72 pt -> 0.1 mm world bounds (`ORIGINAL`, `EXPAND_RIGHT_50`, `EXPAND_BOTTOM_50`) & auto-normalization.
 * 2. Vertical `visiblePageRange` culling including Page 0 (1/7) and last page (6/7, 7/7) with exact gaps & prefetch.
 * 3. Serialized `PdfRenderer` queue (`Mutex` + `limitedParallelism(1)`) with revision redraw increments.
 * 4. No automatic "Pull past last page to add a new blank page" on PDF-backed notebooks.
 */
class PdfVerticalLayoutAndDimensionsTest {

    @Test
    fun pointsToWorldUnits_exactOriginalExpandRightAndExpandBottomBounds() {
        // Standard 16:9 lecture slide: 960 x 540 pt
        val slideW = PdfPageLayoutMath.pointsToWorldUnits(960f)
        val slideH = PdfPageLayoutMath.pointsToWorldUnits(540f)
        assertThat(slideW).isWithin(0.01f).of(960f * 3.5277778f)
        assertThat(slideH).isWithin(0.01f).of(540f * 3.5277778f)

        val original = PdfPageLayoutMath.computeLayout(slideW, slideH, PdfMarginExpansionMode.ORIGINAL)
        assertThat(original.totalWidthUnits).isWithin(0.01f).of(slideW)
        assertThat(original.totalHeightUnits).isWithin(0.01f).of(slideH)
        assertThat(original.slideRect.width).isWithin(0.01f).of(original.totalWidthUnits)
        assertThat(original.slideRect.height).isWithin(0.01f).of(original.totalHeightUnits)
        assertThat(original.marginRect).isNull()

        val expandRight = PdfPageLayoutMath.computeLayout(slideW, slideH, PdfMarginExpansionMode.EXPAND_RIGHT_50)
        assertThat(expandRight.totalWidthUnits).isWithin(0.01f).of(slideW * 1.5f)
        assertThat(expandRight.totalHeightUnits).isWithin(0.01f).of(slideH)
        assertThat(expandRight.marginRect!!.left).isWithin(0.01f).of(slideW)
        assertThat(expandRight.marginRect!!.right).isWithin(0.01f).of(slideW * 1.5f)

        val expandBottom = PdfPageLayoutMath.computeLayout(slideW, slideH, PdfMarginExpansionMode.EXPAND_BOTTOM_50)
        assertThat(expandBottom.totalWidthUnits).isWithin(0.01f).of(slideW)
        assertThat(expandBottom.totalHeightUnits).isWithin(0.01f).of(slideH * 1.5f)
        assertThat(expandBottom.marginRect!!.top).isWithin(0.01f).of(slideH)
        assertThat(expandBottom.marginRect!!.bottom).isWithin(0.01f).of(slideH * 1.5f)
    }

    @Test
    fun normalizeIfMismatched_correctsLegacyA4VoidOnWidescreenSlide() {
        val actualSlideW = PdfPageLayoutMath.pointsToWorldUnits(960f) // ~3386.67
        val actualSlideH = PdfPageLayoutMath.pointsToWorldUnits(540f) // ~1905.0

        // Mismatched stored A4 portrait bounds (2100 x 2970) in ORIGINAL mode
        val normalized = PdfPageLayoutMath.normalizeIfMismatched(
            actualSlideWidthUnits = actualSlideW,
            actualSlideHeightUnits = actualSlideH,
            storedWidthUnits = 2100f,
            storedHeightUnits = 2970f,
            storedMarginRightUnits = 0f,
            storedMarginBottomUnits = 0f,
        )
        assertThat(normalized).isNotNull()
        assertThat(normalized!!.totalWidthUnits).isWithin(0.05f).of(actualSlideW)
        assertThat(normalized.totalHeightUnits).isWithin(0.05f).of(actualSlideH)

        // Already accurate page returns null (no-op)
        val alreadyGood = PdfPageLayoutMath.normalizeIfMismatched(
            actualSlideWidthUnits = actualSlideW,
            actualSlideHeightUnits = actualSlideH,
            storedWidthUnits = actualSlideW,
            storedHeightUnits = actualSlideH,
            storedMarginRightUnits = 0f,
            storedMarginBottomUnits = 0f,
        )
        assertThat(alreadyGood).isNull()
    }

    @Test
    fun verticalVisiblePageRange_coversPage0AndLastPagesWithCumulativeGapsAndPrefetch() {
        val slideW = PdfPageLayoutMath.pointsToWorldUnits(960f)
        val slideH = PdfPageLayoutMath.pointsToWorldUnits(540f)
        val gap = VerticalStackLayout.DEFAULT_PAGE_GAP_UNITS
        val pages = (0 until 7).map { idx ->
            VerticalPageSpec(
                pageId = "pdf-page-$idx",
                pageIndex = idx,
                widthUnits = slideW,
                heightUnits = slideH,
                pdfAbsolutePath = "/tmp/slides.pdf",
                pdfPageIndex = idx,
                pdfSlideWidthUnits = slideW,
                pdfSlideHeightUnits = slideH,
            )
        }
        val layout = VerticalStackLayout.build(pages, pageGapUnits = gap)
        assertThat(layout.pageCount).isEqualTo(7)
        assertThat(layout.frameAt(0)!!.topUnits).isEqualTo(0f)
        assertThat(layout.frameAt(6)!!.topUnits).isWithin(0.1f).of(6 * (slideH + gap))

        val scale = 0.5f
        val viewportH = 1200f

        // At top (Page 0 / 1 of 7): must include Page 0 and prefetch Page 1
        val topPanY = layout.computeScrollPanYForPage(0, scale)
        val topRange = layout.visiblePageRange(viewportH, scale, topPanY, overscanPages = 1)
        assertThat(topRange.first).isEqualTo(0)
        assertThat(topRange.contains(0)).isTrue()
        assertThat(topRange.contains(1)).isTrue()

        // Scrolled to bottom (Pages 6/7 & 7/7): must include indices 5 and 6
        val bottomPanY = layout.computeScrollPanYForPage(6, scale)
        val bottomRange = layout.visiblePageRange(viewportH, scale, bottomPanY, overscanPages = 1)
        assertThat(bottomRange.contains(5)).isTrue()
        assertThat(bottomRange.contains(6)).isTrue()
        assertThat(bottomRange.last).isEqualTo(6)

        // Lookup by pageId stays exact even when dominant HUD index differs
        val frame0 = layout.frameForPageId("pdf-page-0")
        assertThat(frame0?.pdfPageIndex).isEqualTo(0)
        val frame6 = layout.frameForPageId("pdf-page-6")
        assertThat(frame6?.pdfPageIndex).isEqualTo(6)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun serializedPdfRenderQueue_neverOverlapsConcurrentOpensAndBumpsRevision() = runBlocking {
        val activeRenders = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val queue = SerializedPdfRenderQueue<String>(
            dispatcher = Dispatchers.IO.limitedParallelism(1),
        ) { pdfPath, pageIdx ->
            val current = activeRenders.incrementAndGet()
            maxConcurrent.accumulateAndGet(current, Math::max)
            delay(10L)
            activeRenders.decrementAndGet()
            "bitmap:$pdfPath#$pageIdx"
        }

        val jobs = (0 until 7).mapNotNull { idx ->
            queue.request("/tmp/lecture.pdf", idx)
        }
        jobs.joinAll()

        assertThat(maxConcurrent.get()).isEqualTo(1)
        assertThat(queue.revision.value).isEqualTo(7L)
        for (idx in 0 until 7) {
            assertThat(queue.getCached("/tmp/lecture.pdf", idx)).isEqualTo("bitmap:/tmp/lecture.pdf#$idx")
        }
    }

    @Test
    fun pdfNotebook_disablesPullPastLastPageAutoCreation() {
        val controller = PageSwipeController(density = 2f, touchSlopPx = 18f)
        val touchId = PointerId(1L)

        // Fit-zoom horizontal pull left on last page (6 of 7) with allowPullToAddPage = false
        controller.onPointerDown(touchId, PointerType.Touch, Offset(900f, 500f), nowMs = 1000L, activeTouchCount = 1)
        val visual = controller.onPointerMove(
            pointerId = touchId,
            position = Offset(400f, 500f),
            nowMs = 1120L,
            viewportWidthPx = 1000f,
            zoom = 1f,
            fitZoom = 1f,
            atLeftBoundary = true,
            atRightBoundary = true,
            pageIndex = 6,
            pageCount = 7,
            allowPullToAddPage = false,
        )
        assertThat(visual.direction).isEqualTo(PageSwipeDirection.NONE)
        assertThat(visual.isArmedToCommit).isFalse()

        val action = controller.onPointerUp(
            pointerId = touchId,
            position = Offset(400f, 500f),
            nowMs = 1150L,
            viewportWidthPx = 1000f,
            zoom = 1f,
            fitZoom = 1f,
            pageIndex = 6,
            pageCount = 7,
            allowPullToAddPage = false,
        )
        assertThat(action).isEqualTo(PageSwipeAction.NONE)
    }
}
