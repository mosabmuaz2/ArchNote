package com.archnote.core.math

import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class MathStrokeGeometry(
    val id: String,
    val points: List<Point2D>,
    val bounds: Rect2D,
    val createdAtMs: Long,
)

data class DetectedEqualsExpression(
    val equalsStrokeIds: List<String>,
    val expressionStrokeIds: List<String>,
    val equalsBounds: Rect2D,
    val expressionBounds: Rect2D,
    val estimatedLineHeightUnits: Float,
)

data class LassoMathSelection(
    val expressionStrokeIds: List<String>,
    val trailingEqualsIds: List<String>,
    val selectionBounds: Rect2D,
    val estimatedLineHeightUnits: Float,
)

data class DetectedInlineAssignmentLine(
    val equalsStrokeIds: List<String>,
    val lineStrokeIds: List<String>,
    val lineBounds: Rect2D,
)

/**
 * Pure-JVM geometric detector for trailing handwritten `=` signs and horizontal line grouping
 * in world units (1 unit = 0.1 mm).
 */
object EqualsSignDetector {

    private const val MIN_BAR_CHORD_UNITS = 20f       // 2.0 mm
    private const val MAX_BAR_CHORD_UNITS = 220f      // 22.0 mm
    private const val MAX_BAR_TORTUOSITY = 1.38f
    private const val MAX_BAR_ANGLE_DEG = 22f
    private const val MIN_EQUALS_GAP_Y_UNITS = 8f     // 0.8 mm
    private const val MAX_EQUALS_GAP_Y_UNITS = 120f   // 12.0 mm
    private const val MIN_X_OVERLAP_RATIO = 0.38f
    private const val MIN_WIDTH_SIMILARITY = 0.35f
    private const val MAX_EQUALS_PAIR_TIME_MS = 6_000L

    fun isHorizontalBarStroke(stroke: MathStrokeGeometry): Boolean {
        val pts = stroke.points
        if (pts.size < 2) return false
        val start = pts.first()
        val end = pts.last()
        val dx = end.x - start.x
        val dy = end.y - start.y
        val chord = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (chord < MIN_BAR_CHORD_UNITS || chord > MAX_BAR_CHORD_UNITS) return false

        var pathLen = 0f
        for (i in 1 until pts.size) {
            pathLen += hypot((pts[i].x - pts[i - 1].x).toDouble(), (pts[i].y - pts[i - 1].y).toDouble()).toFloat()
        }
        if (pathLen > chord * MAX_BAR_TORTUOSITY) return false

        var angleDeg = abs(atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
        if (angleDeg > 90f) angleDeg = 180f - angleDeg
        if (angleDeg > MAX_BAR_ANGLE_DEG) return false

        val w = stroke.bounds.width.coerceAtLeast(1f)
        val h = stroke.bounds.height
        return h <= max(w * 0.48f, 20f)
    }

    fun isEqualsSignPair(first: MathStrokeGeometry, second: MathStrokeGeometry): Boolean {
        if (!isHorizontalBarStroke(first) || !isHorizontalBarStroke(second)) return false
        if (first.createdAtMs > 0L && second.createdAtMs > 0L) {
            if (abs(second.createdAtMs - first.createdAtMs) > MAX_EQUALS_PAIR_TIME_MS) return false
        }

        val b1 = first.bounds
        val b2 = second.bounds
        val w1 = b1.width.coerceAtLeast(1f)
        val w2 = b2.width.coerceAtLeast(1f)
        val maxW = max(w1, w2)
        val minW = min(w1, w2)
        if (minW / maxW < MIN_WIDTH_SIMILARITY) return false

        val gapY = abs(b1.centerY - b2.centerY)
        if (gapY < MIN_EQUALS_GAP_Y_UNITS || gapY > MAX_EQUALS_GAP_Y_UNITS) return false
        if (gapY > maxW * 1.45f) return false

        val overlapX = (min(b1.right, b2.right) - max(b1.left, b2.left)).coerceAtLeast(0f)
        val overlapRatio = overlapX / minW
        return overlapRatio >= MIN_X_OVERLAP_RATIO
    }

    /**
     * Checks if the latest 2 strokes form a trailing `=` sign and gathers all strokes belonging to
     * the same horizontal writing band to the left of `=`.
     */
    fun detectTrailingEquals(strokesInOrder: List<MathStrokeGeometry>): DetectedEqualsExpression? {
        if (strokesInOrder.size < 3) return null
        val s1 = strokesInOrder[strokesInOrder.size - 2]
        val s2 = strokesInOrder[strokesInOrder.size - 1]
        if (!isEqualsSignPair(s1, s2)) return null
        return gatherExpressionForEquals(
            strokesInOrder = strokesInOrder,
            equalsStrokeIds = listOf(s1.id, s2.id),
        )
    }

    /**
     * Gathers all expression strokes in the same horizontal writing band to the left of the known
     * [equalsStrokeIds], excluding [equalsStrokeIds] and [excludeStrokeIds] (e.g. previous answer strokes).
     * Used both by [detectTrailingEquals] and live reactive equation updates when the user edits the LHS.
     */
    fun gatherExpressionForEquals(
        strokesInOrder: List<MathStrokeGeometry>,
        equalsStrokeIds: List<String>,
        excludeStrokeIds: Set<String> = emptySet(),
    ): DetectedEqualsExpression? {
        if (equalsStrokeIds.size < 2) return null
        val eqIdSet = equalsStrokeIds.toSet()
        val eqStrokes = strokesInOrder.filter { it.id in eqIdSet }
        if (eqStrokes.size < 2) return null

        val equalsBounds = Rect2D.unionOf(eqStrokes.map { it.bounds }) ?: return null
        val eqCenterY = equalsBounds.centerY
        val eqHeight = equalsBounds.height.coerceAtLeast(24f)

        val candidatesLeft = strokesInOrder.filter {
            it.id !in eqIdSet &&
                it.id !in excludeStrokeIds &&
                it.bounds.centerX < equalsBounds.left + 12f
        }
        if (candidatesLeft.isEmpty()) return null

        // Initial vertical band anchored on '='
        val initialHalfBand = max(eqHeight * 2.2f, 95f)
        val maxBandHalf = 175f

        val bandCandidates = candidatesLeft.filter { s ->
            val overlapTop = max(s.bounds.top, eqCenterY - initialHalfBand)
            val overlapBottom = min(s.bounds.bottom, eqCenterY + initialHalfBand)
            overlapBottom >= overlapTop || abs(s.bounds.centerY - eqCenterY) <= initialHalfBand
        }
        if (bandCandidates.isEmpty()) return null

        // Refine horizontal span right-to-left from '=' so prior columns / distant lines are excluded
        val sortedRightToLeft = bandCandidates.sortedByDescending { it.bounds.right }
        val maxHorizontalGap = max(eqHeight * 3.8f, 190f)
        val selectedIds = LinkedHashSet<String>()
        var frontierLeft = equalsBounds.left
        var bandTop = eqCenterY - eqHeight * 1.2f
        var bandBottom = eqCenterY + eqHeight * 1.2f

        for (candidate in sortedRightToLeft) {
            val gap = frontierLeft - candidate.bounds.right
            if (gap <= maxHorizontalGap) {
                selectedIds.add(candidate.id)
                frontierLeft = min(frontierLeft, candidate.bounds.left)
                bandTop = max(eqCenterY - maxBandHalf, min(bandTop, candidate.bounds.top))
                bandBottom = min(eqCenterY + maxBandHalf, max(bandBottom, candidate.bounds.bottom))
            }
        }
        if (selectedIds.isEmpty()) return null

        // Second pass: catch diacritics/crossbars/fraction parts inside the horizontal span [frontierLeft, equalsBounds.left]
        for (candidate in candidatesLeft) {
            if (candidate.id in selectedIds) continue
            val withinX = candidate.bounds.right >= frontierLeft - 24f && candidate.bounds.left <= equalsBounds.left + 10f
            if (!withinX) continue
            val distY = when {
                candidate.bounds.bottom < bandTop -> bandTop - candidate.bounds.bottom
                candidate.bounds.top > bandBottom -> candidate.bounds.top - bandBottom
                else -> 0f
            }
            if (distY <= 85f) {
                selectedIds.add(candidate.id)
            }
        }

        val orderedExprStrokes = strokesInOrder.filter { it.id in selectedIds }
        if (orderedExprStrokes.isEmpty()) return null

        val exprBounds = Rect2D.unionOf(orderedExprStrokes.map { it.bounds }) ?: return null
        return DetectedEqualsExpression(
            equalsStrokeIds = eqStrokes.map { it.id },
            expressionStrokeIds = orderedExprStrokes.map { it.id },
            equalsBounds = equalsBounds,
            expressionBounds = exprBounds,
            estimatedLineHeightUnits = estimateLineHeight(orderedExprStrokes, eqHeight),
        )
    }

    /**
     * Prepares a Lasso selection of strokes for offline recognition: strips any trailing `=` pair
     * if other expression strokes remain so ML Kit evaluates the expression cleanly.
     */
    fun prepareLassoSelection(selectedStrokesInOrder: List<MathStrokeGeometry>): LassoMathSelection? {
        if (selectedStrokesInOrder.isEmpty()) return null
        val union = Rect2D.unionOf(selectedStrokesInOrder.map { it.bounds }) ?: return null
        val byRight = selectedStrokesInOrder.sortedBy { it.bounds.centerX }

        val trailingPair: Pair<MathStrokeGeometry, MathStrokeGeometry>? = when {
            selectedStrokesInOrder.size >= 3 &&
                isEqualsSignPair(
                    selectedStrokesInOrder[selectedStrokesInOrder.size - 2],
                    selectedStrokesInOrder[selectedStrokesInOrder.size - 1],
                ) -> selectedStrokesInOrder[selectedStrokesInOrder.size - 2] to selectedStrokesInOrder[selectedStrokesInOrder.size - 1]
            byRight.size >= 3 &&
                isEqualsSignPair(byRight[byRight.size - 2], byRight[byRight.size - 1]) ->
                byRight[byRight.size - 2] to byRight[byRight.size - 1]
            else -> null
        }

        val trailingIds = if (trailingPair != null) {
            listOf(trailingPair.first.id, trailingPair.second.id)
        } else {
            emptyList()
        }
        val exprIds = if (trailingIds.isNotEmpty()) {
            val drop = trailingIds.toSet()
            selectedStrokesInOrder.filterNot { it.id in drop }.map { it.id }
        } else {
            selectedStrokesInOrder.map { it.id }
        }
        val effectiveExprStrokes = selectedStrokesInOrder.filter { it.id in exprIds }
        val lineHeight = estimateLineHeight(
            strokes = effectiveExprStrokes.ifEmpty { selectedStrokesInOrder },
            fallback = union.height.coerceIn(50f, 150f),
        )
        return LassoMathSelection(
            expressionStrokeIds = exprIds.ifEmpty { selectedStrokesInOrder.map { it.id } },
            trailingEqualsIds = trailingIds,
            selectionBounds = union,
            estimatedLineHeightUnits = lineHeight,
        )
    }

    /**
     * Finds earlier horizontal lines containing an inline `=` (e.g. `F = 100`, `a = 4.5`) above
     * [aboveY] so `OfflineMathEngine` can register their numeric bindings before evaluating a new
     * expression on the same page.
     */
    fun findInlineAssignmentLinesAbove(
        strokesInOrder: List<MathStrokeGeometry>,
        aboveY: Float,
        excludeStrokeIds: Set<String> = emptySet(),
    ): List<DetectedInlineAssignmentLine> {
        if (strokesInOrder.size < 4) return emptyList()
        val found = ArrayList<DetectedInlineAssignmentLine>()
        val claimedIds = HashSet<String>(excludeStrokeIds)

        var i = 0
        while (i < strokesInOrder.size - 1) {
            val s1 = strokesInOrder[i]
            val s2 = strokesInOrder[i + 1]
            if (s1.id in claimedIds || s2.id in claimedIds || !isEqualsSignPair(s1, s2)) {
                i++
                continue
            }
            val eqBounds = Rect2D.unionOf(listOf(s1.bounds, s2.bounds))
            if (eqBounds == null || eqBounds.centerY >= aboveY - 30f) {
                i++
                continue
            }
            val eqCenterY = eqBounds.centerY
            val eqHeight = eqBounds.height.coerceAtLeast(24f)
            val halfBand = max(eqHeight * 2.2f, 95f)
            val maxGap = max(eqHeight * 3.8f, 190f)

            val bandCandidates = strokesInOrder.filter { cand ->
                cand.id !in claimedIds &&
                    cand.id != s1.id &&
                    cand.id != s2.id &&
                    (cand.bounds.bottom >= eqCenterY - halfBand && cand.bounds.top <= eqCenterY + halfBand ||
                        abs(cand.bounds.centerY - eqCenterY) <= halfBand)
            }

            // Collect LHS strokes moving left from '='
            val lhsIds = LinkedHashSet<String>()
            var frontierLeft = eqBounds.left
            for (cand in bandCandidates.filter { it.bounds.centerX < eqBounds.left + 10f }.sortedByDescending { it.bounds.right }) {
                if (frontierLeft - cand.bounds.right <= maxGap) {
                    lhsIds.add(cand.id)
                    frontierLeft = min(frontierLeft, cand.bounds.left)
                }
            }

            // Collect RHS strokes moving right from '='
            val rhsIds = LinkedHashSet<String>()
            var frontierRight = eqBounds.right
            for (cand in bandCandidates.filter { it.bounds.centerX > eqBounds.right - 10f }.sortedBy { it.bounds.left }) {
                if (cand.bounds.left - frontierRight <= maxGap) {
                    rhsIds.add(cand.id)
                    frontierRight = max(frontierRight, cand.bounds.right)
                }
            }

            if (lhsIds.isNotEmpty() && rhsIds.isNotEmpty()) {
                val allIds = lhsIds + setOf(s1.id, s2.id) + rhsIds
                val orderedLine = strokesInOrder.filter { it.id in allIds }
                val lineBounds = Rect2D.unionOf(orderedLine.map { it.bounds })
                if (lineBounds != null) {
                    found.add(
                        DetectedInlineAssignmentLine(
                            equalsStrokeIds = listOf(s1.id, s2.id),
                            lineStrokeIds = orderedLine.map { it.id },
                            lineBounds = lineBounds,
                        ),
                    )
                    claimedIds.addAll(allIds)
                    i += 2
                    continue
                }
            }
            i++
        }

        return found.sortedBy { it.lineBounds.centerY }
    }

    private fun estimateLineHeight(strokes: List<MathStrokeGeometry>, fallback: Float): Float {
        if (strokes.isEmpty()) return fallback.coerceIn(50f, 160f)
        val heights = strokes.map { it.bounds.height }.filter { it >= 15f }.sorted()
        if (heights.isEmpty()) return fallback.coerceIn(50f, 160f)
        val p75 = heights[((heights.size - 1) * 0.75f).toInt().coerceIn(heights.indices)]
        return p75.coerceIn(50f, 160f)
    }
}
