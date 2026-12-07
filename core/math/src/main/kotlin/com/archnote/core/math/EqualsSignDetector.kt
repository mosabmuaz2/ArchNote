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
 * Pure-JVM geometric detector for trailing handwritten `=` signs and strict line-isolated
 * expression clustering in world units (1 unit = 0.1 mm).
 */
object EqualsSignDetector {

    // Scale-invariant '=' bar thresholds (1 unit = 0.1 mm)
    private const val MIN_BAR_CHORD_UNITS = 12f       // 1.2 mm (supports zoomed-in small handwriting)
    private const val MAX_BAR_CHORD_UNITS = 240f      // 24.0 mm
    private const val MAX_BAR_TORTUOSITY = 1.42f
    private const val MAX_BAR_ANGLE_DEG = 22f
    private const val MAX_PAIR_ANGLE_DIFF_DEG = 20f
    private const val MIN_WIDTH_RATIO = 0.55f         // width ratio in [0.55 .. 1.82]
    private const val MIN_GAP_TO_BAR_WIDTH = 0.15f    // vertical gap >= 0.15 * barWidth
    private const val MAX_GAP_TO_BAR_WIDTH = 1.15f    // vertical gap <= 1.15 * barWidth
    private const val MIN_X_OVERLAP_RATIO = 0.38f
    private const val MAX_EQUALS_PAIR_TIME_MS = 6_000L

    // Line-isolation & structural/diagram rejection constants (1 unit = 0.1 mm)
    private const val MIN_LINE_HEIGHT_UNITS = 25f     // 2.5 mm
    private const val MAX_LINE_HEIGHT_UNITS = 250f    // 25.0 mm
    private const val CORRIDOR_HALF_MULTIPLIER = 0.95f
    private const val MIN_CORRIDOR_VERTICAL_OVERLAP = 0.30f
    private const val MAX_HORIZONTAL_GAP_MULTIPLIER = 3.0f
    private const val MAX_STROKE_HEIGHT_MULTIPLIER = 3.2f
    private const val MAX_STROKE_WIDTH_MULTIPLIER = 8.0f

    private fun barAngleDeg(stroke: MathStrokeGeometry): Float {
        val pts = stroke.points
        if (pts.size < 2) return 90f
        val dx = pts.last().x - pts.first().x
        val dy = pts.last().y - pts.first().y
        var angleDeg = abs(atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
        if (angleDeg > 90f) angleDeg = 180f - angleDeg
        return angleDeg
    }

    private fun barSignedSlopeDeg(stroke: MathStrokeGeometry): Float {
        val pts = stroke.points
        if (pts.size < 2) return 90f
        var dx = pts.last().x - pts.first().x
        var dy = pts.last().y - pts.first().y
        if (dx < 0f) {
            dx = -dx
            dy = -dy
        }
        return (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
    }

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

        val angleDeg = barAngleDeg(stroke)
        if (angleDeg > MAX_BAR_ANGLE_DEG) return false

        val w = stroke.bounds.width.coerceAtLeast(1f)
        val h = stroke.bounds.height
        return h <= max(w * 0.48f, 4f)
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
        // Similar width: ratio in [0.55 .. 1.82]
        if (minW / maxW < MIN_WIDTH_RATIO) return false

        // Nearly parallel horizontal bars
        if (abs(barSignedSlopeDeg(first) - barSignedSlopeDeg(second)) > MAX_PAIR_ANGLE_DIFF_DEG) return false

        // Scale-invariant vertical gap relative to the two bars themselves
        val meanW = (w1 + w2) * 0.5f
        val gapY = abs(b1.centerY - b2.centerY)
        if (gapY < meanW * MIN_GAP_TO_BAR_WIDTH || gapY > meanW * MAX_GAP_TO_BAR_WIDTH) return false

        val overlapX = (min(b1.right, b2.right) - max(b1.left, b2.left)).coerceAtLeast(0f)
        val overlapRatio = overlapX / minW
        return overlapRatio >= MIN_X_OVERLAP_RATIO
    }

    /**
     * Checks if the latest 2 strokes form a trailing `=` sign and gathers ONLY the strokes
     * belonging to that single isolated equation to the left of `=`, strictly excluding any
     * [excludeStrokeIds] (such as prior solved equations and their synthesized answer strokes).
     */
    fun detectTrailingEquals(
        strokesInOrder: List<MathStrokeGeometry>,
        excludeStrokeIds: Set<String> = emptySet(),
    ): DetectedEqualsExpression? {
        if (strokesInOrder.size < 3) return null
        val s1 = strokesInOrder[strokesInOrder.size - 2]
        val s2 = strokesInOrder[strokesInOrder.size - 1]
        if (s1.id in excludeStrokeIds || s2.id in excludeStrokeIds) return null
        if (!isEqualsSignPair(s1, s2)) return null
        return gatherExpressionForEquals(
            strokesInOrder = strokesInOrder,
            equalsStrokeIds = listOf(s1.id, s2.id),
            excludeStrokeIds = excludeStrokeIds,
        )
    }

    /**
     * Gathers strictly ONE isolated single-line equation to the left of [equalsStrokeIds],
     * excluding [equalsStrokeIds], [excludeStrokeIds] (e.g. prior solved equations & answer strokes),
     * and non-math structural/diagram strokes (tall separators, wide borders, axes, beams).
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
        val eqHeight = equalsBounds.height.coerceAtLeast(4f)
        val eqWidth = equalsBounds.width.coerceAtLeast(MIN_BAR_CHORD_UNITS)

        val leftAllowance = max(eqWidth * 0.22f, 4f)
        val candidatesLeft = strokesInOrder.filter {
            it.id !in eqIdSet &&
                it.id !in excludeStrokeIds &&
                it.bounds.centerX < equalsBounds.left + leftAllowance
        }
        if (candidatesLeft.isEmpty()) return null

        // Step 1: Estimate lineHeight from strokes immediately to the left of '='
        val lineHeight = estimateLocalLineHeight(
            candidatesLeft = candidatesLeft,
            equalsBounds = equalsBounds,
            eqHeight = eqHeight,
            eqWidth = eqWidth,
        )

        // Step 2: Filter out non-math structural/diagram strokes (separators, borders, axes, beams)
        val mathCandidates = candidatesLeft.filter { cand ->
            !isNonMathDiagramOrSeparatorStroke(
                stroke = cand,
                allCandidates = candidatesLeft,
                lineHeight = lineHeight,
            )
        }
        if (mathCandidates.isEmpty()) return null

        // Step 3: Strict single-line horizontal corridor vertically centered on equalsCenterY.
        // Exclude any stroke whose vertical bounds overlap the '=' corridor by < 30% so
        // unrelated scribbles sitting above/below (e.g. above √25=) never contaminate recognition.
        val corridorHalf = CORRIDOR_HALF_MULTIPLIER * lineHeight
        val corridorTop = eqCenterY - corridorHalf
        val corridorBottom = eqCenterY + corridorHalf
        val corridorCandidates = mathCandidates.filter { s ->
            verticalOverlapRatio(s.bounds, corridorTop, corridorBottom) >= MIN_CORRIDOR_VERTICAL_OVERLAP
        }
        if (corridorCandidates.isEmpty()) return null

        // Step 4: Scan right-to-left from '=' and STOP on any empty horizontal gap > 3.0 * lineHeight
        val sortedRightToLeft = corridorCandidates.sortedByDescending { it.bounds.right }
        val maxHorizontalGap = MAX_HORIZONTAL_GAP_MULTIPLIER * lineHeight
        val selectedIds = LinkedHashSet<String>()
        var frontierLeft = equalsBounds.left

        for (candidate in sortedRightToLeft) {
            val gap = frontierLeft - candidate.bounds.right
            if (gap > maxHorizontalGap) {
                break
            }
            selectedIds.add(candidate.id)
            frontierLeft = min(frontierLeft, candidate.bounds.left)
        }
        if (selectedIds.isEmpty()) return null

        // Step 5: Allow genuine multi-line fractions ONLY when a horizontal fraction bar
        // overlaps this corridor and directly links numerator above + denominator below in its X-span
        val selectedById = mathCandidates.associateBy { it.id }
        val fractionBars = selectedIds.mapNotNull { selectedById[it] }.filter { stroke ->
            isPotentialFractionBar(stroke, lineHeight)
        }
        for (bar in fractionBars) {
            val linked = findSandwichedFractionParts(
                bar = bar,
                pool = mathCandidates,
                lineHeight = lineHeight,
                maxRightX = equalsBounds.left + leftAllowance,
            )
            if (linked != null) {
                for (s in linked.first) selectedIds.add(s.id)
                for (s in linked.second) selectedIds.add(s.id)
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
            estimatedLineHeightUnits = lineHeight,
        )
    }

    private fun verticalOverlapRatio(bounds: Rect2D, corridorTop: Float, corridorBottom: Float): Float {
        val h = bounds.height
        if (h <= 1f) {
            return if (bounds.centerY in corridorTop..corridorBottom) 1f else 0f
        }
        val overlap = (min(bounds.bottom, corridorBottom) - max(bounds.top, corridorTop)).coerceAtLeast(0f)
        return overlap / h
    }

    private fun estimateLocalLineHeight(
        candidatesLeft: List<MathStrokeGeometry>,
        equalsBounds: Rect2D,
        eqHeight: Float,
        eqWidth: Float,
    ): Float {
        val fallback = (eqHeight * 3.5f).coerceIn(MIN_LINE_HEIGHT_UNITS, MAX_LINE_HEIGHT_UNITS)
        val probeHalfY = max(eqHeight * 2.5f, eqWidth * 1.4f).coerceIn(25f, 140f)
        val probeTop = equalsBounds.centerY - probeHalfY
        val probeBottom = equalsBounds.centerY + probeHalfY
        val probeReachX = max(eqWidth * 6.0f, eqHeight * 12.0f).coerceIn(60f, 450f)
        val maxPlausibleHeight = max(eqHeight * 8.0f, eqWidth * 5.0f).coerceIn(90f, 320f)
        val maxPlausibleWidth = max(eqWidth * 10.0f, eqHeight * 16.0f).coerceIn(140f, 700f)

        val nearby = candidatesLeft.filter { s ->
            val gapX = equalsBounds.left - s.bounds.right
            gapX >= -eqWidth * 0.5f &&
                gapX <= probeReachX &&
                verticalOverlapRatio(s.bounds, probeTop, probeBottom) >= MIN_CORRIDOR_VERTICAL_OVERLAP &&
                s.bounds.height <= maxPlausibleHeight &&
                s.bounds.width <= maxPlausibleWidth
        }

        val minDigitHeight = max(eqHeight * 0.45f, 6f)
        val significantHeights = nearby
            .map { it.bounds.height }
            .filter { it >= minDigitHeight }
            .sorted()

        if (significantHeights.isEmpty()) return fallback
        val median = significantHeights[significantHeights.size / 2]
        return median.coerceIn(MIN_LINE_HEIGHT_UNITS, MAX_LINE_HEIGHT_UNITS)
    }

    private fun isPotentialFractionBar(stroke: MathStrokeGeometry, lineHeight: Float): Boolean {
        val pts = stroke.points
        if (pts.size < 2) return false
        val w = stroke.bounds.width
        val h = stroke.bounds.height.coerceAtLeast(1f)
        if (w < lineHeight * 0.7f) return false
        if (w < h * 2.2f) return false
        if (h > lineHeight * 0.6f) return false
        if (barAngleDeg(stroke) > 15f) return false
        val chord = hypot((pts.last().x - pts.first().x).toDouble(), (pts.last().y - pts.first().y).toDouble()).toFloat()
        if (chord < lineHeight * 0.65f) return false
        var pathLen = 0f
        for (i in 1 until pts.size) {
            pathLen += hypot((pts[i].x - pts[i - 1].x).toDouble(), (pts[i].y - pts[i - 1].y).toDouble()).toFloat()
        }
        return pathLen <= chord * 1.25f
    }

    private fun findSandwichedFractionParts(
        bar: MathStrokeGeometry,
        pool: List<MathStrokeGeometry>,
        lineHeight: Float,
        maxRightX: Float,
    ): Pair<List<MathStrokeGeometry>, List<MathStrokeGeometry>>? {
        val xPad = max(bar.bounds.width * 0.12f, lineHeight * 0.25f)
        val maxVertReach = lineHeight * 2.1f
        val yTol = lineHeight * 0.25f
        val above = ArrayList<MathStrokeGeometry>()
        val below = ArrayList<MathStrokeGeometry>()

        for (s in pool) {
            if (s.id == bar.id) continue
            if (s.bounds.centerX > maxRightX) continue
            val inX = s.bounds.centerX >= bar.bounds.left - xPad && s.bounds.centerX <= bar.bounds.right + xPad
            if (!inX) continue
            if (s.bounds.height > lineHeight * 2.2f || s.bounds.width > bar.bounds.width * 1.35f) continue

            if (s.bounds.bottom <= bar.bounds.top + yTol &&
                s.bounds.centerY < bar.bounds.centerY &&
                (bar.bounds.top - s.bounds.bottom) <= maxVertReach
            ) {
                above.add(s)
            } else if (s.bounds.top >= bar.bounds.bottom - yTol &&
                s.bounds.centerY > bar.bounds.centerY &&
                (s.bounds.top - bar.bounds.bottom) <= maxVertReach
            ) {
                below.add(s)
            }
        }
        return if (above.isNotEmpty() && below.isNotEmpty()) above to below else null
    }

    /**
     * Rejects non-math structural/diagram strokes before clustering:
     * - Tall vertical separators / axes / borders (`height > 3.2 * lineHeight`).
     * - Wide horizontal dividers / beams / borders (`width > 8.0 * lineHeight`, or long straight
     *   horizontal separator lines `width > 4.2 * lineHeight` without a numerator+denominator
     *   sandwiched above & below).
     * - Long straight diagonal/axis lines (`chord > 4.5 * lineHeight` and straight).
     */
    internal fun isNonMathDiagramOrSeparatorStroke(
        stroke: MathStrokeGeometry,
        allCandidates: List<MathStrokeGeometry>,
        lineHeight: Float,
    ): Boolean {
        val b = stroke.bounds
        if (b.height > MAX_STROKE_HEIGHT_MULTIPLIER * lineHeight) return true

        val isSandwichedFraction = isPotentialFractionBar(stroke, lineHeight) &&
            findSandwichedFractionParts(
                bar = stroke,
                pool = allCandidates,
                lineHeight = lineHeight,
                maxRightX = Float.POSITIVE_INFINITY,
            ) != null

        if (b.width > MAX_STROKE_WIDTH_MULTIPLIER * lineHeight && !isSandwichedFraction) {
            return true
        }

        // Reject long straight separator / divider / beam / axis lines that are NOT fraction bars
        val pts = stroke.points
        if (pts.size >= 2 && !isSandwichedFraction) {
            val chord = hypot((pts.last().x - pts.first().x).toDouble(), (pts.last().y - pts.first().y).toDouble()).toFloat()
            var pathLen = 0f
            for (i in 1 until pts.size) {
                pathLen += hypot((pts[i].x - pts[i - 1].x).toDouble(), (pts[i].y - pts[i - 1].y).toDouble()).toFloat()
            }
            val isStraight = chord > 1f && pathLen <= chord * 1.14f
            if (isStraight) {
                // Wide flat divider line (much wider than any minus sign)
                if (b.width > lineHeight * 4.2f && b.height < lineHeight * 0.45f) return true
                // Long straight diagonal/axis/arrow shaft
                if (chord > lineHeight * 4.5f) return true
            }
        }
        return false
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
            val eqHeight = eqBounds.height.coerceAtLeast(4f)
            val eqWidth = eqBounds.width.coerceAtLeast(MIN_BAR_CHORD_UNITS)
            val rawOthers = strokesInOrder.filter { cand ->
                cand.id !in claimedIds && cand.id != s1.id && cand.id != s2.id
            }
            val lineHeight = estimateLocalLineHeight(
                candidatesLeft = rawOthers.filter { it.bounds.centerX < eqBounds.left + eqWidth * 0.25f },
                equalsBounds = eqBounds,
                eqHeight = eqHeight,
                eqWidth = eqWidth,
            )
            val halfBand = CORRIDOR_HALF_MULTIPLIER * lineHeight
            val maxGap = MAX_HORIZONTAL_GAP_MULTIPLIER * lineHeight

            val bandCandidates = rawOthers.filter { cand ->
                abs(cand.bounds.centerY - eqCenterY) <= halfBand &&
                    !isNonMathDiagramOrSeparatorStroke(cand, rawOthers, lineHeight)
            }

            // Collect LHS strokes moving left from '='
            val lhsIds = LinkedHashSet<String>()
            var frontierLeft = eqBounds.left
            for (cand in bandCandidates.filter { it.bounds.centerX < eqBounds.left + 10f }.sortedByDescending { it.bounds.right }) {
                if (frontierLeft - cand.bounds.right > maxGap) break
                lhsIds.add(cand.id)
                frontierLeft = min(frontierLeft, cand.bounds.left)
            }

            // Collect RHS strokes moving right from '='
            val rhsIds = LinkedHashSet<String>()
            var frontierRight = eqBounds.right
            for (cand in bandCandidates.filter { it.bounds.centerX > eqBounds.right - 10f }.sortedBy { it.bounds.left }) {
                if (cand.bounds.left - frontierRight > maxGap) break
                rhsIds.add(cand.id)
                frontierRight = max(frontierRight, cand.bounds.right)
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
