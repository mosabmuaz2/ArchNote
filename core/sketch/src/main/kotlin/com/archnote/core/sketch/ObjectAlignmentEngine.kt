package com.archnote.core.sketch

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Axis-aligned world-space bounding box used by [ObjectAlignmentEngine].
 */
data class AlignmentRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun translate(dx: Float, dy: Float): AlignmentRect =
        AlignmentRect(left + dx, top + dy, right + dx, bottom + dy)
}

/**
 * Magnetic alignment guide line in world coordinates.
 * If [isVertical] is true, the line is drawn at `x = position` from `y = start` to `y = end`.
 * Otherwise, the line is drawn at `y = position` from `x = start` to `x = end`.
 */
data class AlignmentGuideLine(
    val isVertical: Boolean,
    val position: Float,
    val start: Float,
    val end: Float,
)

data class AlignmentSnapResult(
    val snappedDx: Float,
    val snappedDy: Float,
    val guides: List<AlignmentGuideLine>,
)

/**
 * Smart Object Alignment engine (Phase 5D).
 * Snaps dragged bounding boxes cleanly to page center and neighboring object edges/centers
 * when enabled, and emits crisp magnetic guide lines for canvas overlay rendering.
 */
object ObjectAlignmentEngine {
    const val DEFAULT_SNAP_THRESHOLD_UNITS: Float = 18f

    fun computeSnap(
        draggedRect: AlignmentRect,
        neighborRects: List<AlignmentRect>,
        pageWidth: Float,
        pageHeight: Float,
        enabled: Boolean,
        thresholdUnits: Float = DEFAULT_SNAP_THRESHOLD_UNITS,
    ): AlignmentSnapResult {
        if (!enabled || thresholdUnits <= 0f) {
            return AlignmentSnapResult(0f, 0f, emptyList())
        }

        val pageCenterX = pageWidth * 0.5f
        val pageCenterY = pageHeight * 0.5f

        var bestDx = 0f
        var bestAbsDx = thresholdUnits + 1f
        var matchedXTarget = Float.NaN

        // Candidate X edges on dragged object: left, centerX, right
        val dragXs = floatArrayOf(draggedRect.left, draggedRect.centerX, draggedRect.right)

        // 1. Page horizontal center (matches dragged centerX or edges)
        for (dxSrc in dragXs) {
            val delta = pageCenterX - dxSrc
            val absDelta = abs(delta)
            if (absDelta <= thresholdUnits && absDelta < bestAbsDx) {
                bestAbsDx = absDelta
                bestDx = delta
                matchedXTarget = pageCenterX
            }
        }

        // 2. Neighbor X edges & centers
        for (n in neighborRects) {
            val targets = floatArrayOf(n.left, n.centerX, n.right)
            for (t in targets) {
                for (dxSrc in dragXs) {
                    val delta = t - dxSrc
                    val absDelta = abs(delta)
                    if (absDelta <= thresholdUnits && absDelta < bestAbsDx) {
                        bestAbsDx = absDelta
                        bestDx = delta
                        matchedXTarget = t
                    }
                }
            }
        }

        var bestDy = 0f
        var bestAbsDy = thresholdUnits + 1f
        var matchedYTarget = Float.NaN

        // Candidate Y edges on dragged object: top, centerY, bottom
        val dragYs = floatArrayOf(draggedRect.top, draggedRect.centerY, draggedRect.bottom)

        // 1. Page vertical center
        for (dySrc in dragYs) {
            val delta = pageCenterY - dySrc
            val absDelta = abs(delta)
            if (absDelta <= thresholdUnits && absDelta < bestAbsDy) {
                bestAbsDy = absDelta
                bestDy = delta
                matchedYTarget = pageCenterY
            }
        }

        // 2. Neighbor Y edges & centers
        for (n in neighborRects) {
            val targets = floatArrayOf(n.top, n.centerY, n.bottom)
            for (t in targets) {
                for (dySrc in dragYs) {
                    val delta = t - dySrc
                    val absDelta = abs(delta)
                    if (absDelta <= thresholdUnits && absDelta < bestAbsDy) {
                        bestAbsDy = absDelta
                        bestDy = delta
                        matchedYTarget = t
                    }
                }
            }
        }

        val finalDx = if (!matchedXTarget.isNaN()) bestDx else 0f
        val finalDy = if (!matchedYTarget.isNaN()) bestDy else 0f
        val snappedRect = draggedRect.translate(finalDx, finalDy)

        val guides = ArrayList<AlignmentGuideLine>(2)
        if (!matchedXTarget.isNaN()) {
            var spanStart = snappedRect.top
            var spanEnd = snappedRect.bottom
            if (abs(matchedXTarget - pageCenterX) < 0.5f) {
                spanStart = 0f
                spanEnd = pageHeight
            } else {
                for (n in neighborRects) {
                    if (abs(n.left - matchedXTarget) < 0.5f ||
                        abs(n.centerX - matchedXTarget) < 0.5f ||
                        abs(n.right - matchedXTarget) < 0.5f
                    ) {
                        spanStart = min(spanStart, n.top)
                        spanEnd = max(spanEnd, n.bottom)
                    }
                }
            }
            guides.add(
                AlignmentGuideLine(
                    isVertical = true,
                    position = matchedXTarget,
                    start = spanStart,
                    end = spanEnd,
                ),
            )
        }

        if (!matchedYTarget.isNaN()) {
            var spanStart = snappedRect.left
            var spanEnd = snappedRect.right
            if (abs(matchedYTarget - pageCenterY) < 0.5f) {
                spanStart = 0f
                spanEnd = pageWidth
            } else {
                for (n in neighborRects) {
                    if (abs(n.top - matchedYTarget) < 0.5f ||
                        abs(n.centerY - matchedYTarget) < 0.5f ||
                        abs(n.bottom - matchedYTarget) < 0.5f
                    ) {
                        spanStart = min(spanStart, n.left)
                        spanEnd = max(spanEnd, n.right)
                    }
                }
            }
            guides.add(
                AlignmentGuideLine(
                    isVertical = false,
                    position = matchedYTarget,
                    start = spanStart,
                    end = spanEnd,
                ),
            )
        }

        return AlignmentSnapResult(
            snappedDx = finalDx,
            snappedDy = finalDy,
            guides = guides,
        )
    }
}
