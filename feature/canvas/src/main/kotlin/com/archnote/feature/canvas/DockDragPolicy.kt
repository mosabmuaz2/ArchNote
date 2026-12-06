package com.archnote.feature.canvas

import com.archnote.core.model.DockAnchor

/**
 * Pure, JVM-testable edge-snap math for direct drag-to-reposition of the Floating Pen Dock (Phase 5C).
 *
 * Resolves `LEFT`, `RIGHT`, or `BOTTOM` cleanly from the pointer/dock release coordinates
 * relative to the viewport bounds.
 */
object DockDragPolicy {
    const val SIDE_EDGE_ZONE_FRACTION: Float = 0.28f
    const val BOTTOM_ZONE_FRACTION: Float = 0.74f

    /** Minimum vertical breathing room below status bar and above navigation/gesture bar for side-docked vertical dock. */
    const val VERTICAL_DOCK_TOP_CLEARANCE_DP: Float = 48f
    const val VERTICAL_DOCK_BOTTOM_CLEARANCE_DP: Float = 48f
    const val VERTICAL_DOCK_HORIZONTAL_MARGIN_DP: Float = 12f

    data class VerticalDockSafeBounds(
        val top: Float,
        val bottom: Float,
        val maxHeight: Float,
    )

    /**
     * Computes the vertically centered safe bounds for a LEFT/RIGHT docked [FloatingPenDock],
     * guaranteeing `top >= statusBarHeightDp + 48dp` and `bottom <= screenHeightDp - navBarHeightDp - 48dp`
     * regardless of how many tools are pinned (excess height scrolls inside the dock container).
     */
    fun computeVerticalDockSafeBounds(
        screenHeightDp: Float,
        statusBarHeightDp: Float,
        navBarHeightDp: Float,
        desiredDockHeightDp: Float,
    ): VerticalDockSafeBounds {
        val safeTop = statusBarHeightDp.coerceAtLeast(0f) + VERTICAL_DOCK_TOP_CLEARANCE_DP
        val safeBottom = (screenHeightDp - navBarHeightDp.coerceAtLeast(0f) - VERTICAL_DOCK_BOTTOM_CLEARANCE_DP)
            .coerceAtLeast(safeTop)
        val maxHeight = (safeBottom - safeTop).coerceAtLeast(0f)
        val actualHeight = desiredDockHeightDp.coerceAtLeast(0f).coerceAtMost(maxHeight)
        val centeredTop = safeTop + (maxHeight - actualHeight) * 0.5f
        return VerticalDockSafeBounds(
            top = centeredTop,
            bottom = centeredTop + actualHeight,
            maxHeight = maxHeight,
        )
    }

    /**
     * Determines which screen edge (`LEFT`, `RIGHT`, or `BOTTOM`) the Floating Dock should snap to
     * when released at `(releaseX, releaseY)` inside a viewport of `(viewportWidth, viewportHeight)`.
     */
    fun resolveSnapAnchor(
        releaseX: Float,
        releaseY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): DockAnchor {
        val vpW = viewportWidth.coerceAtLeast(1f)
        val vpH = viewportHeight.coerceAtLeast(1f)
        val nx = (releaseX / vpW).coerceIn(0f, 1f)
        val ny = (releaseY / vpH).coerceIn(0f, 1f)

        val distLeft = nx
        val distRight = 1f - nx
        val distBottom = 1f - ny

        // Bottom zone wins when clearly in the lower band and not tightly hugged against a side edge
        if (ny >= BOTTOM_ZONE_FRACTION && nx in 0.16f..0.84f) {
            return DockAnchor.BOTTOM
        }
        if (nx <= SIDE_EDGE_ZONE_FRACTION && distLeft <= distBottom) {
            return DockAnchor.LEFT
        }
        if (nx >= (1f - SIDE_EDGE_ZONE_FRACTION) && distRight <= distBottom) {
            return DockAnchor.RIGHT
        }

        // General fallback: nearest of Left, Right, Bottom
        return when {
            distLeft <= distRight && distLeft < distBottom -> DockAnchor.LEFT
            distRight < distLeft && distRight < distBottom -> DockAnchor.RIGHT
            else -> DockAnchor.BOTTOM
        }
    }
}
