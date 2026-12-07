package com.archnote.core.ink

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import kotlin.math.abs
import kotlin.math.max

/**
 * Lightweight page dimensions specification for continuous vertical layout computation.
 */
@Immutable
data class VerticalPageSpec(
    val pageId: String,
    val pageIndex: Int,
    val widthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
    val heightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    val pdfAbsolutePath: String? = null,
    val pdfPageIndex: Int? = null,
    val pdfSlideWidthUnits: Float = widthUnits,
    val pdfSlideHeightUnits: Float = heightUnits,
    val rotationDegrees: Int = 0,
)

/**
 * Computed world-space placement of a single page inside a continuous vertical stack.
 * Every page retains its own local `(0, 0) .. (widthUnits, heightUnits)` coordinate origin;
 * `(leftUnits, topUnits)` is its offset in the combined vertical stack world.
 */
@Immutable
data class VerticalPageFrame(
    val pageId: String,
    val pageIndex: Int,
    val leftUnits: Float,
    val topUnits: Float,
    val widthUnits: Float,
    val heightUnits: Float,
    val pdfAbsolutePath: String? = null,
    val pdfPageIndex: Int? = null,
    val pdfSlideWidthUnits: Float = widthUnits,
    val pdfSlideHeightUnits: Float = heightUnits,
    val rotationDegrees: Int = 0,
) {
    val rightUnits: Float get() = leftUnits + widthUnits
    val bottomUnits: Float get() = topUnits + heightUnits
}

/**
 * Result of hit-testing a screen coordinate against a [VerticalStackLayout].
 */
@Immutable
data class VerticalPageHit(
    val pageId: String,
    val pageIndex: Int,
    val localWorldPoint: Point2D,
    val pageTransform: PageViewportTransform,
)

/**
 * Resolved target page and transform for a finished wet stroke in continuous vertical scroll mode.
 */
@Immutable
data class VerticalStrokeTarget(
    val pageId: String,
    val pageIndex: Int,
    val targetTransform: PageViewportTransform,
)

/**
 * Pure, immutable, JVM-testable continuous vertical page stack layout engine (Phase 5C).
 *
 * Guarantees:
 * - Exact cumulative Y-offsets with crisp inter-page gap (`pageGapUnits`).
 * - Narrower pages centered horizontally relative to `maxWidthUnits`.
 * - Every page derives its own 1:1 [PageViewportTransform] so ink, shapes, stamps, text,
 *   images, and ClassWiz cards stay locked to that page with zero cross-page drift at 25%–500% zoom.
 * - O(log N) / fast visible page range culling (`±overscanPages`) so only visible + adjacent pages
 *   stay resident in memory and PDF tile cache.
 */
@Immutable
data class VerticalStackLayout(
    val frames: List<VerticalPageFrame>,
    val maxWidthUnits: Float,
    val totalHeightUnits: Float,
    val pageGapUnits: Float,
) {
    val pageCount: Int get() = frames.size

    fun frameAt(pageIndex: Int): VerticalPageFrame? = frames.getOrNull(pageIndex)

    fun indexOfPageId(pageId: String): Int = frames.indexOfFirst { it.pageId == pageId }

    fun frameForPageId(pageId: String): VerticalPageFrame? = frames.firstOrNull { it.pageId == pageId }

    fun pageViewportTransformForPageId(
        pageId: String,
        panX: Float,
        panY: Float,
        pxPerUnit: Float,
        zoom: Float,
    ): PageViewportTransform? {
        val idx = indexOfPageId(pageId)
        return if (idx >= 0) pageViewportTransform(idx, panX, panY, pxPerUnit, zoom) else null
    }

    /**
     * Derives the exact 1:1 local [PageViewportTransform] for [pageIndex] given the stack's
     * current `(panX, panY, pxPerUnit, zoom)`.
     */
    fun pageViewportTransform(
        pageIndex: Int,
        panX: Float,
        panY: Float,
        pxPerUnit: Float,
        zoom: Float,
    ): PageViewportTransform? {
        val frame = frames.getOrNull(pageIndex) ?: return null
        val scale = (zoom * pxPerUnit).coerceAtLeast(PageViewportTransform.MIN_SCALE)
        return PageViewportTransform(
            pageLeftPx = panX + frame.leftUnits * scale,
            pageTopPx = panY + frame.topUnits * scale,
            pxPerUnit = pxPerUnit,
            zoom = zoom,
            pageWidthUnits = frame.widthUnits,
            pageHeightUnits = frame.heightUnits,
        )
    }

    /**
     * Computes the inclusive visible page index range plus [overscanPages] adjacent pages
     * (`±1` by default) for lazy rendering & PDF tile caching.
     */
    fun visiblePageRange(
        viewportHeightPx: Float,
        scale: Float,
        panY: Float,
        overscanPages: Int = DEFAULT_OVERSCAN_PAGES,
    ): IntRange {
        if (frames.isEmpty()) return IntRange.EMPTY
        val safeScale = scale.coerceAtLeast(PageViewportTransform.MIN_SCALE)
        val visTopWorld = (0f - panY) / safeScale
        val visBottomWorld = (viewportHeightPx.coerceAtLeast(1f) - panY) / safeScale

        // Binary search for first frame whose bottomUnits >= visTopWorld
        var lo = 0
        var hi = frames.lastIndex
        var firstVisible = frames.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (frames[mid].bottomUnits >= visTopWorld) {
                firstVisible = mid
                hi = mid - 1
            } else {
                lo = mid + 1
            }
        }

        // Binary search for last frame whose topUnits <= visBottomWorld
        lo = firstVisible
        hi = frames.lastIndex
        var lastVisible = firstVisible
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (frames[mid].topUnits <= visBottomWorld) {
                lastVisible = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }

        val overscan = overscanPages.coerceAtLeast(0)
        val start = (firstVisible - overscan).coerceIn(0, frames.lastIndex)
        val end = (lastVisible + overscan).coerceIn(start, frames.lastIndex)
        return start..end
    }

    /**
     * Returns the page index currently occupying the vertical center of the viewport
     * (used for the live `2 of 8` HUD indicator).
     */
    fun dominantPageIndex(
        viewportHeightPx: Float,
        scale: Float,
        panY: Float,
    ): Int {
        if (frames.isEmpty()) return 0
        val safeScale = scale.coerceAtLeast(PageViewportTransform.MIN_SCALE)
        val centerWorldY = (viewportHeightPx * 0.5f - panY) / safeScale
        return findNearestPageIndexByStackY(centerWorldY)
    }

    /**
     * Hit-tests a screen coordinate `(screenX, screenY)` to the exact target page and its
     * local `0.1 mm` coordinates. If the pointer lands in the narrow gap between two pages,
     * resolves to the closest page vertically so stylus strokes near a page edge never fail.
     */
    fun hitTestScreenPoint(
        screenX: Float,
        screenY: Float,
        panX: Float,
        panY: Float,
        pxPerUnit: Float,
        zoom: Float,
    ): VerticalPageHit? {
        if (frames.isEmpty()) return null
        val scale = (zoom * pxPerUnit).coerceAtLeast(PageViewportTransform.MIN_SCALE)
        val stackY = (screenY - panY) / scale
        val pageIdx = findNearestPageIndexByStackY(stackY)
        val frame = frames[pageIdx]
        val transform = PageViewportTransform(
            pageLeftPx = panX + frame.leftUnits * scale,
            pageTopPx = panY + frame.topUnits * scale,
            pxPerUnit = pxPerUnit,
            zoom = zoom,
            pageWidthUnits = frame.widthUnits,
            pageHeightUnits = frame.heightUnits,
        )
        val localWorld = transform.screenToWorld(screenX, screenY)
        return VerticalPageHit(
            pageId = frame.pageId,
            pageIndex = frame.pageIndex,
            localWorldPoint = localWorld,
            pageTransform = transform,
        )
    }

    /**
     * Resolves the exact target page for a finished wet stroke whose coordinates were recorded
     * under [wetTransform]. Projects [wetSamplePoint] back to screen space using [wetTransform],
     * hit-tests against the cumulative vertical page rectangles, and NEVER returns null when
     * [frames] is non-empty (falls back cleanly to [fallbackPageId] or the dominant visible page).
     */
    fun resolveFinishedStrokeTarget(
        wetSamplePoint: Point2D?,
        wetTransform: PageViewportTransform,
        fallbackPageId: String,
        panX: Float,
        panY: Float,
        pxPerUnit: Float,
        zoom: Float,
    ): VerticalStrokeTarget? {
        if (frames.isEmpty()) return null
        if (wetSamplePoint != null) {
            val screenPt = wetTransform.worldToScreen(wetSamplePoint.x, wetSamplePoint.y)
            val hit = hitTestScreenPoint(
                screenX = screenPt.x,
                screenY = screenPt.y,
                panX = panX,
                panY = panY,
                pxPerUnit = pxPerUnit,
                zoom = zoom,
            )
            if (hit != null) {
                return VerticalStrokeTarget(
                    pageId = hit.pageId,
                    pageIndex = hit.pageIndex,
                    targetTransform = hit.pageTransform,
                )
            }
        }
        val fallbackIdx = indexOfPageId(fallbackPageId).takeIf { it >= 0 } ?: 0
        val fallbackFrame = frames[fallbackIdx]
        val fallbackTx = pageViewportTransform(fallbackIdx, panX, panY, pxPerUnit, zoom) ?: wetTransform
        return VerticalStrokeTarget(
            pageId = fallbackFrame.pageId,
            pageIndex = fallbackFrame.pageIndex,
            targetTransform = fallbackTx,
        )
    }

    /**
     * Computes the viewport center in page-local `0.1 mm` coordinates of the currently visible
     * page at `(viewportWidthPx * 0.5f, viewportHeightPx * 0.5f)`, clamped strictly inside that
     * page's `[marginUnits .. width - marginUnits, marginUnits .. height - marginUnits]` bounds
     * so newly inserted elements (Sticky Notes, Text Boxes, Stamps, Images, Formula Cards) never
     * spawn off-page or hidden on Page 0.
     */
    fun viewportCenterInPageLocal(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        panX: Float,
        panY: Float,
        pxPerUnit: Float,
        zoom: Float,
        marginUnits: Float = 40f,
    ): VerticalPageHit? {
        if (frames.isEmpty() || viewportWidthPx <= 0f || viewportHeightPx <= 0f) return null
        val hit = hitTestScreenPoint(
            screenX = viewportWidthPx * 0.5f,
            screenY = viewportHeightPx * 0.5f,
            panX = panX,
            panY = panY,
            pxPerUnit = pxPerUnit,
            zoom = zoom,
        ) ?: return null
        val frame = frames[hit.pageIndex.coerceIn(0, frames.lastIndex)]
        val safeMarginX = marginUnits.coerceIn(0f, frame.widthUnits * 0.45f)
        val safeMarginY = marginUnits.coerceIn(0f, frame.heightUnits * 0.45f)
        val clampedX = hit.localWorldPoint.x.coerceIn(safeMarginX, (frame.widthUnits - safeMarginX).coerceAtLeast(safeMarginX))
        val clampedY = hit.localWorldPoint.y.coerceIn(safeMarginY, (frame.heightUnits - safeMarginY).coerceAtLeast(safeMarginY))
        return hit.copy(localWorldPoint = Point2D(clampedX, clampedY))
    }

    /**
     * Computes `panY` that places the top of [pageIndex] cleanly at [topMarginPx].
     */
    fun computeScrollPanYForPage(
        pageIndex: Int,
        scale: Float,
        topMarginPx: Float = PageViewportTransform.DEFAULT_TOP_MARGIN_PX,
    ): Float {
        val frame = frames.getOrNull(pageIndex) ?: return topMarginPx
        val safeScale = scale.coerceAtLeast(PageViewportTransform.MIN_SCALE)
        return topMarginPx - frame.topUnits * safeScale
    }

    /**
     * Clamps `(panX, panY)` cleanly for the entire vertical stack:
     * - Centers horizontally when `maxWidthUnits * scale <= viewportWidth`.
     * - Clamps vertically from top of page 0 to bottom of last page.
     */
    fun clampStackPan(
        panX: Float,
        panY: Float,
        scale: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        horizontalEdgePaddingPx: Float = PageViewportTransform.DEFAULT_ZOOMED_EDGE_PADDING_PX,
        topMarginPx: Float = PageViewportTransform.DEFAULT_TOP_MARGIN_PX,
        bottomMarginPx: Float = PageViewportTransform.DEFAULT_BOTTOM_MARGIN_PX,
    ): Offset = PageViewportTransform.clampPan(
        panX = panX,
        panY = panY,
        scale = scale,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        pageWidthUnits = maxWidthUnits,
        pageHeightUnits = totalHeightUnits,
        horizontalEdgePaddingPx = horizontalEdgePaddingPx,
        topMarginPx = topMarginPx,
        bottomMarginPx = bottomMarginPx,
    )

    /**
     * Returns true when `panY` is at or past the bottom of the last page (used for vertical
     * pull-past-bottom "+ Release for new page" affordance).
     */
    fun isAtBottomBoundary(
        panY: Float,
        scale: Float,
        viewportHeight: Float,
        bottomMarginPx: Float = PageViewportTransform.DEFAULT_BOTTOM_MARGIN_PX,
        tolerancePx: Float = 8f,
    ): Boolean {
        if (frames.isEmpty() || viewportHeight <= 0f) return false
        val safeScale = scale.coerceAtLeast(PageViewportTransform.MIN_SCALE)
        val stackHeightPx = totalHeightUnits * safeScale
        val effBottom = bottomMarginPx.coerceAtMost(viewportHeight * 0.18f)
        val minY = viewportHeight - stackHeightPx - effBottom
        return panY <= minY + tolerancePx
    }

    private fun findNearestPageIndexByStackY(stackY: Float): Int {
        if (frames.size == 1) return 0
        if (stackY <= frames.first().bottomUnits) return 0
        if (stackY >= frames.last().topUnits) return frames.lastIndex

        var lo = 0
        var hi = frames.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val f = frames[mid]
            when {
                stackY < f.topUnits -> hi = mid - 1
                stackY > f.bottomUnits -> lo = mid + 1
                else -> return mid
            }
        }
        // In the gap between hi and lo: pick whichever edge is closer
        val upperIdx = hi.coerceIn(0, frames.lastIndex)
        val lowerIdx = lo.coerceIn(0, frames.lastIndex)
        val distUpper = abs(stackY - frames[upperIdx].bottomUnits)
        val distLower = abs(frames[lowerIdx].topUnits - stackY)
        return if (distUpper <= distLower) upperIdx else lowerIdx
    }

    companion object {
        const val DEFAULT_PAGE_GAP_UNITS: Float = 80f // 8 mm crisp visual separation
        const val DEFAULT_OVERSCAN_PAGES: Int = 2

        fun build(
            pages: List<VerticalPageSpec>,
            pageGapUnits: Float = DEFAULT_PAGE_GAP_UNITS,
        ): VerticalStackLayout {
            if (pages.isEmpty()) {
                return VerticalStackLayout(
                    frames = emptyList(),
                    maxWidthUnits = WorldUnits.A4_WIDTH_UNITS,
                    totalHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
                    pageGapUnits = pageGapUnits,
                )
            }
            val safeGap = pageGapUnits.coerceAtLeast(0f)
            var maxW = 0f
            for (p in pages) {
                maxW = max(maxW, p.widthUnits.coerceAtLeast(1f))
            }
            val frames = ArrayList<VerticalPageFrame>(pages.size)
            var cursorY = 0f
            for (i in pages.indices) {
                val p = pages[i]
                val w = p.widthUnits.coerceAtLeast(1f)
                val h = p.heightUnits.coerceAtLeast(1f)
                val left = (maxW - w) * 0.5f
                frames.add(
                    VerticalPageFrame(
                        pageId = p.pageId,
                        pageIndex = p.pageIndex,
                        leftUnits = left,
                        topUnits = cursorY,
                        widthUnits = w,
                        heightUnits = h,
                        pdfAbsolutePath = p.pdfAbsolutePath,
                        pdfPageIndex = p.pdfPageIndex,
                        pdfSlideWidthUnits = p.pdfSlideWidthUnits.coerceAtLeast(1f),
                        pdfSlideHeightUnits = p.pdfSlideHeightUnits.coerceAtLeast(1f),
                        rotationDegrees = p.rotationDegrees,
                    ),
                )
                cursorY += h
                if (i < pages.lastIndex) {
                    cursorY += safeGap
                }
            }
            return VerticalStackLayout(
                frames = frames,
                maxWidthUnits = maxW,
                totalHeightUnits = cursorY,
                pageGapUnits = safeGap,
            )
        }
    }
}
