package com.archnote.feature.canvas

import androidx.compose.runtime.Immutable
import com.archnote.core.model.DockAnchor
import kotlin.math.max
import kotlin.math.min

enum class BarOrientation {
    HORIZONTAL,
    VERTICAL,
}

enum class TextBarEdge {
    RIGHT_EDGE,
    BOTTOM_EDGE,
}

@Immutable
data class ScreenRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun intersects(other: ScreenRect, margin: Float = 0f): Boolean {
        if (width <= 0f || height <= 0f || other.width <= 0f || other.height <= 0f) return false
        return left < other.right + margin &&
            right + margin > other.left &&
            top < other.bottom + margin &&
            bottom + margin > other.top
    }

    fun overlapArea(other: ScreenRect): Float {
        val ix = (min(right, other.right) - max(left, other.left)).coerceAtLeast(0f)
        val iy = (min(bottom, other.bottom) - max(top, other.top)).coerceAtLeast(0f)
        return ix * iy
    }
}

@Immutable
data class SafeInsetsPx(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
    val imeBottom: Float = 0f,
) {
    val effectiveBottom: Float get() = maxOf(bottom, imeBottom)
}

@Immutable
data class TextBarPlacement(
    val edge: TextBarEdge,
    val orientation: BarOrientation,
    val frame: ScreenRect,
)

/**
 * Pure-Kotlin Zero-Overlap Spatial Law enforcing perpendicular placement of the Text Formatting
 * Bar relative to the Floating Pen Dock, plus collision-free placement of selection action pills
 * against the active dock, top bar, IME, and system safe-drawing insets.
 */
object ChromeLayoutPolicy {

    fun textBarEdgeAndOrientation(dockAnchor: DockAnchor): Pair<TextBarEdge, BarOrientation> = when (dockAnchor) {
        DockAnchor.BOTTOM -> TextBarEdge.RIGHT_EDGE to BarOrientation.VERTICAL
        DockAnchor.LEFT -> TextBarEdge.BOTTOM_EDGE to BarOrientation.HORIZONTAL
        DockAnchor.RIGHT -> TextBarEdge.BOTTOM_EDGE to BarOrientation.HORIZONTAL
    }

    fun placeTextFormattingBar(
        dockAnchor: DockAnchor,
        dockRect: ScreenRect?,
        topBarRect: ScreenRect?,
        viewportWidth: Float,
        viewportHeight: Float,
        safeInsets: SafeInsetsPx,
        desiredHorizontalWidth: Float,
        desiredHorizontalHeight: Float,
        desiredVerticalWidth: Float,
        desiredVerticalHeight: Float,
        edgeMarginPx: Float,
        clearancePx: Float,
    ): TextBarPlacement {
        val (edge, orientation) = textBarEdgeAndOrientation(dockAnchor)
        val safeVpW = viewportWidth.coerceAtLeast(120f)
        val safeVpH = viewportHeight.coerceAtLeast(120f)

        return when (dockAnchor) {
            DockAnchor.BOTTOM -> {
                val maxBarW = (safeVpW - safeInsets.left - safeInsets.right - edgeMarginPx * 2f).coerceAtLeast(48f)
                val barW = desiredVerticalWidth.coerceAtMost(maxBarW)
                val right = (safeVpW - safeInsets.right - edgeMarginPx).coerceAtLeast(safeInsets.left + barW)
                val left = (right - barW).coerceAtLeast(0f)

                val minTop = maxOf(
                    safeInsets.top + edgeMarginPx,
                    (topBarRect?.bottom ?: 0f) + clearancePx,
                )
                val maxBottomBase = safeVpH - safeInsets.effectiveBottom - edgeMarginPx
                val maxBottom = if (dockRect != null) {
                    minOf(maxBottomBase, dockRect.top - clearancePx)
                } else {
                    maxBottomBase
                }
                val availH = (maxBottom - minTop).coerceAtLeast(48f)
                val barH = desiredVerticalHeight.coerceAtMost(availH)
                val top = (minTop + (availH - barH) * 0.5f).coerceIn(minTop, maxOf(minTop, maxBottom - barH))
                val bottom = top + barH

                TextBarPlacement(
                    edge = edge,
                    orientation = orientation,
                    frame = ScreenRect(left = left, top = top, right = left + barW, bottom = bottom),
                )
            }

            DockAnchor.LEFT -> {
                val minLeft = maxOf(
                    safeInsets.left + edgeMarginPx,
                    (dockRect?.right ?: 0f) + clearancePx,
                )
                val maxRight = (safeVpW - safeInsets.right - edgeMarginPx).coerceAtLeast(minLeft + 48f)
                val availW = (maxRight - minLeft).coerceAtLeast(48f)
                val barW = desiredHorizontalWidth.coerceAtMost(availW)
                val left = minLeft + (availW - barW) * 0.5f
                val right = left + barW

                val minTop = maxOf(
                    safeInsets.top + edgeMarginPx,
                    (topBarRect?.bottom ?: 0f) + clearancePx,
                )
                val barH = desiredHorizontalHeight.coerceAtMost((safeVpH - safeInsets.effectiveBottom - minTop).coerceAtLeast(40f))
                val bottom = (safeVpH - safeInsets.effectiveBottom - edgeMarginPx).coerceAtLeast(minTop + barH)
                val top = bottom - barH

                TextBarPlacement(
                    edge = edge,
                    orientation = orientation,
                    frame = ScreenRect(left = left, top = top, right = right, bottom = bottom),
                )
            }

            DockAnchor.RIGHT -> {
                val minLeft = safeInsets.left + edgeMarginPx
                val maxRightBase = safeVpW - safeInsets.right - edgeMarginPx
                val maxRight = if (dockRect != null) {
                    minOf(maxRightBase, dockRect.left - clearancePx)
                } else {
                    maxRightBase
                }.coerceAtLeast(minLeft + 48f)
                val availW = (maxRight - minLeft).coerceAtLeast(48f)
                val barW = desiredHorizontalWidth.coerceAtMost(availW)
                val left = minLeft + (availW - barW) * 0.5f
                val right = left + barW

                val minTop = maxOf(
                    safeInsets.top + edgeMarginPx,
                    (topBarRect?.bottom ?: 0f) + clearancePx,
                )
                val barH = desiredHorizontalHeight.coerceAtMost((safeVpH - safeInsets.effectiveBottom - minTop).coerceAtLeast(40f))
                val bottom = (safeVpH - safeInsets.effectiveBottom - edgeMarginPx).coerceAtLeast(minTop + barH)
                val top = bottom - barH

                TextBarPlacement(
                    edge = edge,
                    orientation = orientation,
                    frame = ScreenRect(left = left, top = top, right = right, bottom = bottom),
                )
            }
        }
    }

    fun placeSelectionActionPill(
        selectionRect: ScreenRect,
        pillWidth: Float,
        pillHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        safeInsets: SafeInsetsPx,
        exclusionRects: List<ScreenRect>,
        gapPx: Float,
        topHandleClearancePx: Float,
        edgeMarginPx: Float,
        clearancePx: Float,
        topChromeBottomPx: Float = 0f,
        topClearancePx: Float = 0f,
    ): ScreenRect {
        val pw = pillWidth.coerceAtLeast(1f)
        val ph = pillHeight.coerceAtLeast(1f)
        val playLeft = safeInsets.left + edgeMarginPx
        val playTop = maxOf(
            safeInsets.top + edgeMarginPx,
            if (topChromeBottomPx > 0f) topChromeBottomPx + topClearancePx else 0f,
        )
        val playRight = (viewportWidth - safeInsets.right - edgeMarginPx).coerceAtLeast(playLeft + pw)
        val playBottom = (viewportHeight - safeInsets.effectiveBottom - edgeMarginPx).coerceAtLeast(playTop + ph)
        val maxX = (playRight - pw).coerceAtLeast(playLeft)
        val maxY = (playBottom - ph).coerceAtLeast(playTop)

        fun clamped(x: Float, y: Float): ScreenRect {
            val cx = x.coerceIn(playLeft, maxX)
            val cy = y.coerceIn(playTop, maxY)
            return ScreenRect(cx, cy, cx + pw, cy + ph)
        }

        val centeredX = selectionRect.centerX - pw * 0.5f
        val centeredY = selectionRect.centerY - ph * 0.5f
        val baseCandidates = listOf(
            clamped(centeredX, selectionRect.bottom + gapPx),
            clamped(centeredX, selectionRect.top - ph - topHandleClearancePx),
            clamped(selectionRect.right + gapPx, centeredY),
            clamped(selectionRect.left - pw - gapPx, centeredY),
            clamped(centeredX, playTop),
            clamped(centeredX, maxY),
        )

        val candidates = ArrayList<ScreenRect>(baseCandidates.size * 5)
        candidates.addAll(baseCandidates)

        for (base in baseCandidates) {
            for (ex in exclusionRects) {
                if (base.intersects(ex, clearancePx)) {
                    candidates.add(clamped(base.left, ex.top - ph - clearancePx))
                    candidates.add(clamped(base.left, ex.bottom + clearancePx))
                    candidates.add(clamped(ex.left - pw - clearancePx, base.top))
                    candidates.add(clamped(ex.right + clearancePx, base.top))
                }
            }
        }

        for (cand in candidates) {
            if (exclusionRects.none { cand.intersects(it, clearancePx) }) {
                return cand
            }
        }

        return candidates.minByOrNull { cand ->
            var penalty = 0f
            for (ex in exclusionRects) {
                penalty += cand.overlapArea(ex)
            }
            penalty
        } ?: baseCandidates.first()
    }

    /**
     * Computes dynamic safe maximum height for floating panels (e.g., ClassWizCalculatorPanel)
     * strictly below [topChromeBottomPx] + [topClearancePx] and above bottom navigation/safe insets.
     */
    fun computeFloatingPanelMaxHeight(
        viewportHeight: Float,
        topChromeBottomPx: Float,
        safeInsets: SafeInsetsPx,
        topClearancePx: Float,
        bottomMarginPx: Float,
    ): Float {
        val minTop = maxOf(
            safeInsets.top + topClearancePx,
            if (topChromeBottomPx > 0f) topChromeBottomPx + topClearancePx else 0f,
        )
        val maxBottom = viewportHeight - safeInsets.effectiveBottom - bottomMarginPx
        return (maxBottom - minTop).coerceAtLeast(180f)
    }

    /**
     * Clamps a draggable floating panel (such as [ClassWizCalculatorPanel]) so its top edge ALWAYS
     * stays strictly at or below `max(safeInsets.top + edgeMarginPx, topChromeBottomPx + topClearancePx)`,
     * its bottom stays above `viewportHeight - safeInsets.effectiveBottom - bottomMarginPx`,
     * and horizontal coordinates remain cleanly inside safe viewport edges.
     */
    fun clampFloatingPanelPosition(
        desiredX: Float,
        desiredY: Float,
        panelWidth: Float,
        panelHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        topChromeBottomPx: Float,
        safeInsets: SafeInsetsPx,
        topClearancePx: Float,
        edgeMarginPx: Float,
        bottomMarginPx: Float = edgeMarginPx,
    ): ScreenRect {
        val minLeft = safeInsets.left + edgeMarginPx
        val maxRight = (viewportWidth - safeInsets.right - edgeMarginPx).coerceAtLeast(minLeft + panelWidth)
        val minTop = maxOf(
            safeInsets.top + edgeMarginPx,
            if (topChromeBottomPx > 0f) topChromeBottomPx + topClearancePx else 0f,
        )
        val maxBottom = (viewportHeight - safeInsets.effectiveBottom - bottomMarginPx).coerceAtLeast(minTop + panelHeight)
        val maxX = (maxRight - panelWidth).coerceAtLeast(minLeft)
        val maxY = (maxBottom - panelHeight).coerceAtLeast(minTop)
        val clampedX = desiredX.coerceIn(minLeft, maxX)
        val clampedY = desiredY.coerceIn(minTop, maxY)
        return ScreenRect(
            left = clampedX,
            top = clampedY,
            right = clampedX + panelWidth,
            bottom = clampedY + panelHeight,
        )
    }

    /**
     * Collision-free placement for the Floating Math Answer Pill right beside the `=` sign (or
     * Lasso selection bounding box), avoiding the active Pen Dock, Top Bar, popovers, and system
     * safe-drawing insets.
     */
    fun placeMathResultPill(
        anchorRect: ScreenRect,
        pillWidth: Float,
        pillHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        safeInsets: SafeInsetsPx,
        exclusionRects: List<ScreenRect>,
        gapPx: Float,
        edgeMarginPx: Float,
        clearancePx: Float,
    ): ScreenRect {
        val pw = pillWidth.coerceAtLeast(1f)
        val ph = pillHeight.coerceAtLeast(1f)
        val playLeft = safeInsets.left + edgeMarginPx
        val playTop = safeInsets.top + edgeMarginPx
        val playRight = (viewportWidth - safeInsets.right - edgeMarginPx).coerceAtLeast(playLeft + pw)
        val playBottom = (viewportHeight - safeInsets.effectiveBottom - edgeMarginPx).coerceAtLeast(playTop + ph)
        val maxX = (playRight - pw).coerceAtLeast(playLeft)
        val maxY = (playBottom - ph).coerceAtLeast(playTop)

        fun clamped(x: Float, y: Float): ScreenRect {
            val cx = x.coerceIn(playLeft, maxX)
            val cy = y.coerceIn(playTop, maxY)
            return ScreenRect(cx, cy, cx + pw, cy + ph)
        }

        val centeredY = anchorRect.centerY - ph * 0.5f
        val centeredX = anchorRect.centerX - pw * 0.5f
        val baseCandidates = listOf(
            clamped(anchorRect.right + gapPx, centeredY),
            clamped(centeredX, anchorRect.bottom + gapPx),
            clamped(centeredX, anchorRect.top - ph - gapPx),
            clamped(anchorRect.left - pw - gapPx, centeredY),
            clamped(centeredX, playTop),
            clamped(centeredX, maxY),
        )

        val candidates = ArrayList<ScreenRect>(baseCandidates.size * 5)
        candidates.addAll(baseCandidates)

        for (base in baseCandidates) {
            for (ex in exclusionRects) {
                if (base.intersects(ex, clearancePx)) {
                    candidates.add(clamped(base.left, ex.top - ph - clearancePx))
                    candidates.add(clamped(base.left, ex.bottom + clearancePx))
                    candidates.add(clamped(ex.left - pw - clearancePx, base.top))
                    candidates.add(clamped(ex.right + clearancePx, base.top))
                }
            }
        }

        for (cand in candidates) {
            if (exclusionRects.none { cand.intersects(it, clearancePx) }) {
                return cand
            }
        }

        return candidates.minByOrNull { cand ->
            var penalty = 0f
            for (ex in exclusionRects) {
                penalty += cand.overlapArea(ex)
            }
            penalty
        } ?: baseCandidates.first()
    }
}

/**
 * Pure, JVM-testable overflow-proof width budget for [EditorTopBar].
 *
 * Guarantees that arbitrarily long PDF filenames (120+ characters) NEVER push essential right-hand
 * toolbar icons (`Page Grid`, `+`, `Undo/Redo`, `Paper`, `Export`, `Search`, `Bookmark`, `Lock`,
 * `More ⋯`, `Settings`) off-screen or crush them.
 */
@Immutable
data class TopBarLayoutBudget(
    val showTitle: Boolean,
    val titleMinWidthDp: Float,
    val titleMaxWidthDp: Float,
    val showPasteButton: Boolean,
    val showExportButton: Boolean,
    val showPageGridButton: Boolean,
    val showBookmarkButton: Boolean,
    val reservedActionsWidthDp: Float,
) {
    companion object {
        const val MIN_TITLE_WIDTH_DP: Float = 60f
        const val MAX_TITLE_WIDTH_DP: Float = 180f
        const val ICON_SLOT_DP: Float = 44f     // 42 dp target + 2 dp gap
        const val DIVIDER_SLOT_DP: Float = 11f  // 1 dp rule + 8 dp padding + 2 dp gap
        const val PAGE_BADGE_DP: Float = 68f
        const val BAR_PADDING_DP: Float = 16f

        fun compute(
            availableWidthDp: Float,
            isCompact: Boolean = false,
        ): TopBarLayoutBudget {
            val safeWidth = availableWidthDp.coerceAtLeast(320f)
            // Core always-visible controls: Back + PageBadge + Add + Undo + Redo + Paper + Search + Lock + More + Settings
            val coreWidth = BAR_PADDING_DP + PAGE_BADGE_DP + (3f * DIVIDER_SLOT_DP) + (9f * ICON_SLOT_DP)
            val allIconsWidth = coreWidth + (4f * ICON_SLOT_DP)

            if (!isCompact && safeWidth >= allIconsWidth + MIN_TITLE_WIDTH_DP) {
                val maxTitle = (safeWidth - allIconsWidth).coerceIn(MIN_TITLE_WIDTH_DP, MAX_TITLE_WIDTH_DP)
                return TopBarLayoutBudget(
                    showTitle = true,
                    titleMinWidthDp = MIN_TITLE_WIDTH_DP,
                    titleMaxWidthDp = maxTitle,
                    showPasteButton = true,
                    showExportButton = true,
                    showPageGridButton = true,
                    showBookmarkButton = true,
                    reservedActionsWidthDp = allIconsWidth,
                )
            }
            if (safeWidth >= allIconsWidth) {
                return TopBarLayoutBudget(
                    showTitle = false,
                    titleMinWidthDp = 0f,
                    titleMaxWidthDp = 0f,
                    showPasteButton = true,
                    showExportButton = true,
                    showPageGridButton = true,
                    showBookmarkButton = true,
                    reservedActionsWidthDp = allIconsWidth,
                )
            }
            // Narrow split-screen fallback: shed secondary icons cleanly into More ⋯ while keeping zero clipping.
            var used = coreWidth
            var showBookmark = false
            var showPageGrid = false
            var showExport = false
            var showPaste = false
            if (used + ICON_SLOT_DP <= safeWidth) {
                showBookmark = true
                used += ICON_SLOT_DP
            }
            if (used + ICON_SLOT_DP <= safeWidth) {
                showPageGrid = true
                used += ICON_SLOT_DP
            }
            if (used + ICON_SLOT_DP <= safeWidth) {
                showExport = true
                used += ICON_SLOT_DP
            }
            if (used + ICON_SLOT_DP <= safeWidth) {
                showPaste = true
                used += ICON_SLOT_DP
            }
            return TopBarLayoutBudget(
                showTitle = false,
                titleMinWidthDp = 0f,
                titleMaxWidthDp = 0f,
                showPasteButton = showPaste,
                showExportButton = showExport,
                showPageGridButton = showPageGrid,
                showBookmarkButton = showBookmark,
                reservedActionsWidthDp = used,
            )
        }
    }
}
