package com.archnote.core.sketch

/**
 * Pure-Kotlin geometry helpers for Sticky Note & Text Box 1:1 drag translation,
 * page-bounds clamping, top drag-header hit-testing, and 4-corner resizing.
 *
 * World coordinate system: 1.0 world unit = 0.1 mm.
 */
object StickyNoteGeometry {
    const val HEADER_HEIGHT_UNITS: Float = 44f
    const val PAGE_MARGIN_UNITS: Float = 12f

    /**
     * Converts a screen-pixel pointer delta `(dxPx, dyPx)` into exact `0.1 mm` world units
     * at the active viewport `worldToScreenScale = pxPerUnit * zoom`.
     */
    fun screenDeltaToWorldDelta(
        dxPx: Float,
        dyPx: Float,
        worldToScreenScale: Float,
    ): Point2D {
        val safeScale = worldToScreenScale.coerceAtLeast(1e-4f)
        return Point2D(dxPx / safeScale, dyPx / safeScale)
    }

    /**
     * Clamps a rectangular element's top-left `(x, y)` cleanly inside the page bounds
     * `[marginUnits, pageSize - elementSize - marginUnits]`.
     */
    fun clampFrameToPage(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
        marginUnits: Float = PAGE_MARGIN_UNITS,
    ): Point2D {
        val safeMarginX = marginUnits.coerceAtMost((pageWidthUnits - width).coerceAtLeast(0f) * 0.5f)
        val safeMarginY = marginUnits.coerceAtMost((pageHeightUnits - height).coerceAtLeast(0f) * 0.5f)
        val maxX = (pageWidthUnits - width - safeMarginX).coerceAtLeast(safeMarginX)
        val maxY = (pageHeightUnits - height - safeMarginY).coerceAtLeast(safeMarginY)
        return Point2D(
            x = x.coerceIn(safeMarginX, maxX),
            y = y.coerceIn(safeMarginY, maxY),
        )
    }

    /**
     * Translates a sticky note or text box by a screen delta `(dxPx, dyPx)` at [worldToScreenScale],
     * clamping the resulting frame inside page bounds.
     */
    fun translateByScreenDeltaClamped(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        dxPx: Float,
        dyPx: Float,
        worldToScreenScale: Float,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
        marginUnits: Float = PAGE_MARGIN_UNITS,
    ): Point2D {
        val worldDelta = screenDeltaToWorldDelta(dxPx, dyPx, worldToScreenScale)
        return clampFrameToPage(
            x = x + worldDelta.x,
            y = y + worldDelta.y,
            width = width,
            height = height,
            pageWidthUnits = pageWidthUnits,
            pageHeightUnits = pageHeightUnits,
            marginUnits = marginUnits,
        )
    }

    /**
     * Returns the 4 corner resize handle positions in world units:
     * `0 = Top-Left, 1 = Top-Right, 2 = Bottom-Right, 3 = Bottom-Left`.
     */
    fun cornerHandles(x: Float, y: Float, width: Float, height: Float): List<Point2D> = listOf(
        Point2D(x, y),
        Point2D(x + width, y),
        Point2D(x + width, y + height),
        Point2D(x, y + height),
    )

    /**
     * Resizes an axis-aligned Sticky Note by dragging one of its 4 corners while anchoring the
     * opposite corner and clamping both size `[min, max]` and final position inside page bounds.
     */
    fun resizeByCorner(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        cornerIndex: Int,
        targetWorld: Point2D,
        minWidthUnits: Float,
        maxWidthUnits: Float,
        minHeightUnits: Float,
        maxHeightUnits: Float,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
        marginUnits: Float = PAGE_MARGIN_UNITS,
    ): Rect2D {
        val right = x + width
        val bottom = y + height
        val clampedTargetX = targetWorld.x.coerceIn(marginUnits, (pageWidthUnits - marginUnits).coerceAtLeast(marginUnits))
        val clampedTargetY = targetWorld.y.coerceIn(marginUnits, (pageHeightUnits - marginUnits).coerceAtLeast(marginUnits))

        val effectiveMaxW = maxWidthUnits.coerceAtMost((pageWidthUnits - 2f * marginUnits).coerceAtLeast(minWidthUnits))
        val effectiveMaxH = maxHeightUnits.coerceAtMost((pageHeightUnits - 2f * marginUnits).coerceAtLeast(minHeightUnits))

        var newLeft = x
        var newTop = y
        var newRight = right
        var newBottom = bottom

        when (cornerIndex) {
            0 -> { // Top-Left (anchor Bottom-Right)
                val w = (right - clampedTargetX).coerceIn(minWidthUnits, effectiveMaxW)
                val h = (bottom - clampedTargetY).coerceIn(minHeightUnits, effectiveMaxH)
                newLeft = right - w
                newTop = bottom - h
            }
            1 -> { // Top-Right (anchor Bottom-Left)
                val w = (clampedTargetX - x).coerceIn(minWidthUnits, effectiveMaxW)
                val h = (bottom - clampedTargetY).coerceIn(minHeightUnits, effectiveMaxH)
                newRight = x + w
                newTop = bottom - h
            }
            2 -> { // Bottom-Right (anchor Top-Left)
                val w = (clampedTargetX - x).coerceIn(minWidthUnits, effectiveMaxW)
                val h = (clampedTargetY - y).coerceIn(minHeightUnits, effectiveMaxH)
                newRight = x + w
                newBottom = y + h
            }
            3 -> { // Bottom-Left (anchor Top-Right)
                val w = (right - clampedTargetX).coerceIn(minWidthUnits, effectiveMaxW)
                val h = (clampedTargetY - y).coerceIn(minHeightUnits, effectiveMaxH)
                newLeft = right - w
                newBottom = y + h
            }
        }

        val finalW = (newRight - newLeft).coerceIn(minWidthUnits, effectiveMaxW)
        val finalH = (newBottom - newTop).coerceIn(minHeightUnits, effectiveMaxH)
        val clampedPos = clampFrameToPage(
            x = newLeft,
            y = newTop,
            width = finalW,
            height = finalH,
            pageWidthUnits = pageWidthUnits,
            pageHeightUnits = pageHeightUnits,
            marginUnits = marginUnits,
        )
        return Rect2D(
            left = clampedPos.x,
            top = clampedPos.y,
            right = clampedPos.x + finalW,
            bottom = clampedPos.y + finalH,
        )
    }

    /**
     * Hit-tests whether [worldPoint] lies inside the top drag-header strip of a Sticky Note.
     */
    fun isInDragHeaderStrip(
        noteX: Float,
        noteY: Float,
        noteWidth: Float,
        worldPoint: Point2D,
        headerHeightUnits: Float = HEADER_HEIGHT_UNITS,
        marginUnits: Float = 14f,
    ): Boolean {
        return worldPoint.x in (noteX - marginUnits)..(noteX + noteWidth + marginUnits) &&
            worldPoint.y in (noteY - marginUnits)..(noteY + headerHeightUnits + marginUnits * 0.5f)
    }
}
