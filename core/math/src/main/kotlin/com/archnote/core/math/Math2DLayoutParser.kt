package com.archnote.core.math

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin 2D spatial layout pre-processor that decomposes handwritten math strokes into
 * structured 1D expression strings BEFORE ML Kit 1D text recognition:
 *
 * 1. **2D Integral Sign (`∫`) & Bounds:** Tall slender S-curved integral stroke with optional
 *    lower bound `a` (bottom-right) and upper bound `b` (top-right), distinguishing definite
 *    integrals (`int(f(x), x, a, b)`) from indefinite integrals (`∫ f(x) dx`).
 * 2. **True Stacked Horizontal Fractions:** Wide, nearly horizontal division bar
 *    (`width >= 2.2 * height`, tilt `< 15°`) with strokes strictly above (numerator) AND strictly
 *    below (denominator) overlapping its X-span, without confusing `=` or `-`. Supports nested
 *    fractions recursively.
 * 3. **Spanning Square & Nth Roots (`√`, `∛`):** Radical V-hook + horizontal top roof bar,
 *    collecting radicand strokes under the roof and optional root index `n` tucked in the
 *    upper-left nook of the hook (`sqrt(...)` or `((...)^(1/(n)))`).
 * 4. **Superscripts / Exponents:** Smaller strokes elevated into the upper-right zone of a base
 *    token, emitted cleanly as `^(exponent)`.
 */
object Math2DLayoutParser {

    private const val MAX_RECURSION_DEPTH = 6

    private data class StrokeBox(
        val index: Int,
        val stroke: TimedInkStroke,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = (right - left).coerceAtLeast(0f)
        val height: Float get() = (bottom - top).coerceAtLeast(0f)
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f

        val tiltDeg: Float by lazy {
            val pts = stroke.points
            if (pts.size < 2) return@lazy 0f
            val dx = abs(pts.last().x - pts.first().x)
            val dy = abs(pts.last().y - pts.first().y)
            if (dx < 1e-4f && dy < 1e-4f) 0f else Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        }
    }

    private data class FractionMatch(
        val bar: StrokeBox,
        val numerator: List<StrokeBox>,
        val denominator: List<StrokeBox>,
        val allStrokes: Set<Int>,
        val left: Float,
        val right: Float,
    )

    private data class RadicalMatch(
        val radical: StrokeBox,
        val roofStartX: Float,
        val valleyY: Float,
        val radicand: List<StrokeBox>,
        val indexStrokes: List<StrokeBox>,
        val allStrokes: Set<Int>,
        val left: Float,
        val right: Float,
    )

    private data class IntegralMatch(
        val integral: StrokeBox,
        val lowerBound: List<StrokeBox>,
        val upperBound: List<StrokeBox>,
        val body: List<StrokeBox>,
        val allStrokes: Set<Int>,
        val left: Float,
        val right: Float,
    )

    private data class HorizontalGroup(
        val strokes: List<StrokeBox>,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = (right - left).coerceAtLeast(0f)
        val height: Float get() = (bottom - top).coerceAtLeast(0f)
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    /**
     * Quick structural check: returns true if [strokes] contains any 2D spatial construct
     * (integral sign, stacked fraction, spanning radical, or elevated superscript).
     */
    fun has2DStructure(strokes: List<TimedInkStroke>): Boolean {
        val boxes = toStrokeBoxes(strokes)
        if (boxes.size < 2) return false
        if (findIntegral(boxes) != null) return true
        if (findOutermostFraction(boxes) != null) return true
        if (findOutermostRadical(boxes) != null) return true
        return hasSuperscriptPair(boxes)
    }

    /**
     * Recursively parses [strokes] into expression candidate strings using [recognizeCluster]
     * for 1D leaf stroke groups.
     *
     * When no 2D structure is detected, delegates directly to [recognizeCluster] without overhead.
     */
    suspend fun parseToExpressionCandidates(
        strokes: List<TimedInkStroke>,
        recognizeCluster: suspend (List<TimedInkStroke>) -> List<String>,
    ): List<String> {
        val boxes = toStrokeBoxes(strokes)
        if (boxes.isEmpty()) return emptyList()
        if (!has2DStructure(strokes)) {
            return recognizeCluster(strokes)
        }
        val parsed = parseBoxes(boxes, recognizeCluster, depth = 0)?.trim().orEmpty()
        return if (parsed.isNotEmpty()) listOf(parsed) else recognizeCluster(strokes)
    }

    private suspend fun parseBoxes(
        boxes: List<StrokeBox>,
        recognizeCluster: suspend (List<TimedInkStroke>) -> List<String>,
        depth: Int,
    ): String? {
        if (boxes.isEmpty()) return null
        if (depth >= MAX_RECURSION_DEPTH) {
            return recognizeBest(boxes, recognizeCluster)
        }

        // 1. Check for 2D Integral (∫ with optional bounds + integrand + dx/dt)
        val integral = findIntegral(boxes)
        if (integral != null) {
            val leftBoxes = boxes.filter { it.index !in integral.allStrokes && it.centerX < integral.left }
            val leftPart = if (leftBoxes.isNotEmpty()) parseBoxes(leftBoxes, recognizeCluster, depth + 1) else null

            val bodyRaw = parseBoxes(integral.body, recognizeCluster, depth + 1)?.trim() ?: return null
            val (integrand, diffVar) = splitDifferential(bodyRaw)
            if (integrand.isBlank()) return null

            val lowerRaw = if (integral.lowerBound.isNotEmpty()) {
                parseBoxes(integral.lowerBound, recognizeCluster, depth + 1)?.trim()
            } else {
                null
            }
            val upperRaw = if (integral.upperBound.isNotEmpty()) {
                parseBoxes(integral.upperBound, recognizeCluster, depth + 1)?.trim()
            } else {
                null
            }

            val integralExpr = if (!lowerRaw.isNullOrBlank() && !upperRaw.isNullOrBlank()) {
                "int($integrand, $diffVar, $lowerRaw, $upperRaw)"
            } else {
                "∫ $integrand d$diffVar"
            }
            return combineHorizontalParts(listOfNotNull(leftPart, integralExpr))
        }

        // 2. Check for Stacked Horizontal Fraction
        val fraction = findOutermostFraction(boxes)
        if (fraction != null) {
            val leftBoxes = boxes.filter { it.index !in fraction.allStrokes && it.centerX < fraction.left }
            val rightBoxes = boxes.filter { it.index !in fraction.allStrokes && it.centerX >= fraction.left }

            val leftPart = if (leftBoxes.isNotEmpty()) parseBoxes(leftBoxes, recognizeCluster, depth + 1) else null
            val numPart = parseBoxes(fraction.numerator, recognizeCluster, depth + 1)?.trim()
            val denPart = parseBoxes(fraction.denominator, recognizeCluster, depth + 1)?.trim()
            val rightPart = if (rightBoxes.isNotEmpty()) parseBoxes(rightBoxes, recognizeCluster, depth + 1) else null

            if (numPart.isNullOrBlank() || denPart.isNullOrBlank()) {
                return recognizeBest(boxes, recognizeCluster)
            }

            val fracExpr = if (isDifferentialFraction(numPart, denPart)) {
                "$numPart/$denPart"
            } else {
                "(($numPart)/($denPart))"
            }
            return combineHorizontalParts(listOfNotNull(leftPart, fracExpr, rightPart))
        }

        // 3. Check for Spanning Square / Nth Root
        val radical = findOutermostRadical(boxes)
        if (radical != null) {
            val leftBoxes = boxes.filter { it.index !in radical.allStrokes && it.centerX < radical.left }
            val rightBoxes = boxes.filter { it.index !in radical.allStrokes && it.centerX >= radical.left }

            val leftPart = if (leftBoxes.isNotEmpty()) parseBoxes(leftBoxes, recognizeCluster, depth + 1) else null
            val radicandPart = parseBoxes(radical.radicand, recognizeCluster, depth + 1)?.trim()
            val indexPart = if (radical.indexStrokes.isNotEmpty()) {
                parseBoxes(radical.indexStrokes, recognizeCluster, depth + 1)?.trim()
            } else {
                null
            }
            val rightPart = if (rightBoxes.isNotEmpty()) parseBoxes(rightBoxes, recognizeCluster, depth + 1) else null

            if (radicandPart.isNullOrBlank()) {
                return recognizeBest(boxes, recognizeCluster)
            }

            val rootExpr = if (indexPart.isNullOrBlank() || indexPart == "2") {
                "sqrt($radicandPart)"
            } else {
                "(($radicandPart)^(1/($indexPart)))"
            }
            return combineHorizontalParts(listOfNotNull(leftPart, rootExpr, rightPart))
        }

        // 4. Check for Superscripts / Exponents in a flat horizontal sequence
        val supResult = parseSuperscriptSequence(boxes, recognizeCluster, depth)
        if (supResult != null) {
            return supResult
        }

        // 5. Pure 1D leaf cluster
        return recognizeBest(boxes, recognizeCluster)
    }

    // -------------------------------------------------------------------------
    // 1. Stacked Horizontal Fractions
    // -------------------------------------------------------------------------

    private fun findOutermostFraction(boxes: List<StrokeBox>): FractionMatch? {
        if (boxes.size < 3) return null
        val candidates = ArrayList<FractionMatch>()

        for (bar in boxes) {
            if (!isHorizontalFractionBarCandidate(bar)) continue

            val xPad = max(bar.width * 0.08f, 6f)
            val yClearance = max(bar.height * 0.5f, 4f)
            val maxVerticalReach = max(bar.width * 1.6f, 220f)

            val above = ArrayList<StrokeBox>()
            val below = ArrayList<StrokeBox>()

            for (s in boxes) {
                if (s.index == bar.index) continue
                val overlapsX = (s.centerX >= bar.left - xPad && s.centerX <= bar.right + xPad) ||
                    horizontalOverlapRatio(s, bar) >= 0.45f
                if (!overlapsX) continue

                if (s.bottom <= bar.top + yClearance && s.centerY < bar.top && (bar.top - s.bottom) <= maxVerticalReach) {
                    above.add(s)
                } else if (s.top >= bar.bottom - yClearance && s.centerY > bar.bottom && (s.top - bar.bottom) <= maxVerticalReach) {
                    below.add(s)
                }
            }

            if (above.isEmpty() || below.isEmpty()) continue

            // Guard against 3-bar '≡' or stacked parallel dashes: ensure numerator & denominator
            // are not both single identical parallel horizontal bars matching this bar's width.
            if (above.size == 1 && below.size == 1 &&
                isHorizontalFractionBarCandidate(above[0]) &&
                isHorizontalFractionBarCandidate(below[0]) &&
                abs(above[0].width - bar.width) < bar.width * 0.25f &&
                abs(below[0].width - bar.width) < bar.width * 0.25f
            ) {
                continue
            }

            val all = HashSet<Int>(above.size + below.size + 1)
            all.add(bar.index)
            var minL = bar.left
            var maxR = bar.right
            for (s in above) {
                all.add(s.index)
                minL = min(minL, s.left)
                maxR = max(maxR, s.right)
            }
            for (s in below) {
                all.add(s.index)
                minL = min(minL, s.left)
                maxR = max(maxR, s.right)
            }
            candidates.add(
                FractionMatch(
                    bar = bar,
                    numerator = above,
                    denominator = below,
                    allStrokes = all,
                    left = minL,
                    right = maxR,
                ),
            )
        }

        // Choose the widest (outermost) fraction bar so nested fractions decompose top-down
        return candidates.maxWithOrNull(
            compareBy<FractionMatch> { it.bar.width }.thenBy { it.allStrokes.size },
        )
    }

    private fun isHorizontalFractionBarCandidate(box: StrokeBox): Boolean {
        if (box.width < 22f) return false
        val effectiveH = box.height.coerceAtLeast(1f)
        if (box.width < 2.2f * effectiveH) return false
        if (box.tiltDeg >= 15f) return false
        return true
    }

    // -------------------------------------------------------------------------
    // 2. Spanning Square & Nth Roots (√, ∛)
    // -------------------------------------------------------------------------

    private fun findOutermostRadical(boxes: List<StrokeBox>): RadicalMatch? {
        if (boxes.size < 2) return null
        val candidates = ArrayList<RadicalMatch>()

        for (rad in boxes) {
            val geom = inspectRadicalGeometry(rad) ?: continue
            val (roofStartX, valleyY) = geom

            val radicand = ArrayList<StrokeBox>()
            val indexStrokes = ArrayList<StrokeBox>()

            for (s in boxes) {
                if (s.index == rad.index) continue

                // Check radicand: inside/under the roof span
                val underRoofX = s.centerX >= roofStartX - rad.width * 0.06f &&
                    s.centerX <= rad.right + rad.width * 0.10f
                val underRoofY = s.centerY >= rad.top + rad.height * 0.10f &&
                    s.centerY <= rad.bottom + rad.height * 0.25f &&
                    s.top >= rad.top - rad.height * 0.08f
                if (underRoofX && underRoofY) {
                    radicand.add(s)
                    continue
                }

                // Check root index n: small strokes tucked in the upper-left nook of the hook
                val inNookX = s.centerX >= rad.left - rad.width * 0.25f &&
                    s.centerX <= roofStartX + rad.width * 0.04f &&
                    s.right <= roofStartX + rad.width * 0.08f
                val inNookY = s.centerY >= rad.top - rad.height * 0.35f &&
                    s.centerY <= valleyY - rad.height * 0.15f
                val isSmall = s.height <= rad.height * 0.62f
                if (inNookX && inNookY && isSmall) {
                    indexStrokes.add(s)
                }
            }

            if (radicand.isEmpty()) continue

            val all = HashSet<Int>(radicand.size + indexStrokes.size + 1)
            all.add(rad.index)
            var minL = rad.left
            var maxR = rad.right
            for (s in radicand) {
                all.add(s.index)
                minL = min(minL, s.left)
                maxR = max(maxR, s.right)
            }
            for (s in indexStrokes) {
                all.add(s.index)
                minL = min(minL, s.left)
                maxR = max(maxR, s.right)
            }

            candidates.add(
                RadicalMatch(
                    radical = rad,
                    roofStartX = roofStartX,
                    valleyY = valleyY,
                    radicand = radicand,
                    indexStrokes = indexStrokes,
                    allStrokes = all,
                    left = minL,
                    right = maxR,
                ),
            )
        }

        return candidates.maxWithOrNull(
            compareBy<RadicalMatch> { it.radical.width }.thenBy { it.allStrokes.size },
        )
    }

    /**
     * Checks if [box] has the classic V-hook + horizontal roof geometry of a spanning radical `√`.
     * Returns `(roofStartX, valleyY)` if matched, or null otherwise.
     */
    private fun inspectRadicalGeometry(box: StrokeBox): Pair<Float, Float>? {
        val pts = box.stroke.points
        if (pts.size < 4) return null
        if (box.width < 28f || box.height < 22f) return null
        if (box.width < box.height * 0.65f) return null

        // Find the bottom-most point (V-valley; larger Y is lower in world coordinates)
        var valleyIdx = 0
        var maxY = Float.NEGATIVE_INFINITY
        for (i in pts.indices) {
            if (pts[i].y > maxY) {
                maxY = pts[i].y
                valleyIdx = i
            }
        }
        val valley = pts[valleyIdx]
        if (valleyIdx == 0 || valleyIdx >= pts.lastIndex - 1) return null
        // Valley must be in the left half and near the bottom
        if (valley.x > box.left + box.width * 0.48f) return null
        if (valley.y < box.top + box.height * 0.65f) return null

        // Must have a left hook descending into the valley
        var hasHookBeforeValley = false
        for (i in 0 until valleyIdx) {
            if (pts[i].y <= valley.y - box.height * 0.14f && pts[i].x <= valley.x + box.width * 0.12f) {
                hasHookBeforeValley = true
                break
            }
        }
        if (!hasHookBeforeValley) return null

        // Find where the ascending stroke reaches the roof near box.top
        var roofStartIdx = -1
        for (i in valleyIdx + 1 until pts.size) {
            if (pts[i].y <= box.top + box.height * 0.30f) {
                roofStartIdx = i
                break
            }
        }
        if (roofStartIdx < 0 || roofStartIdx >= pts.lastIndex) return null
        val roofStart = pts[roofStartIdx]
        if (roofStart.x > box.left + box.width * 0.62f) return null

        // Verify the roof extends rightward and stays near the top
        val endPt = pts.last()
        val roofSpan = endPt.x - roofStart.x
        if (roofSpan < box.width * 0.35f) return null
        for (i in roofStartIdx until pts.size) {
            if (pts[i].y > box.top + box.height * 0.42f) return null
        }

        return roofStart.x to valley.y
    }

    // -------------------------------------------------------------------------
    // 3. 2D Integral Sign (∫) & Bounds
    // -------------------------------------------------------------------------

    private fun findIntegral(boxes: List<StrokeBox>): IntegralMatch? {
        if (boxes.size < 2) return null

        for (cand in boxes.sortedBy { it.left }) {
            if (!isIntegralSign(cand, boxes)) continue

            val toRight = boxes.filter { it.index != cand.index && it.centerX >= cand.left }
            if (toRight.isEmpty()) continue

            // Any bound must sit before the first midline integrand stroke so superscripts inside the integrand
            // (e.g. the '2' in ∫ 3x^2 dx) are never swallowed as an upper bound of ∫.
            val firstBodyLeft = toRight
                .filter { it.centerY > cand.top + cand.height * 0.32f && it.centerY < cand.bottom - cand.height * 0.32f }
                .minOfOrNull { it.left }
                ?: Float.POSITIVE_INFINITY

            val boundMaxX = min(
                cand.right + max(cand.width * 1.25f, cand.height * 0.32f),
                firstBodyLeft,
            )
            val upperCandidates = ArrayList<StrokeBox>()
            val lowerCandidates = ArrayList<StrokeBox>()

            for (s in toRight) {
                if (s.height > cand.height * 0.56f) continue
                if (s.left >= firstBodyLeft || s.centerX > boundMaxX) continue
                if (s.centerY <= cand.top + cand.height * 0.34f && s.bottom <= cand.centerY) {
                    upperCandidates.add(s)
                } else if (s.centerY >= cand.bottom - cand.height * 0.34f && s.top >= cand.centerY) {
                    lowerCandidates.add(s)
                }
            }

            // Chain horizontally adjacent strokes that belong to multi-char bounds (e.g. "-1", "10")
            val upperExpanded = expandBoundCluster(upperCandidates, toRight, maxBandY = cand.centerY, maxLeftX = firstBodyLeft, isUpper = true)
            val lowerExpanded = expandBoundCluster(lowerCandidates, toRight, maxBandY = cand.centerY, maxLeftX = firstBodyLeft, isUpper = false)

            // Only treat as definite bounds when BOTH lower and upper bounds are present
            val hasBothBounds = upperExpanded.isNotEmpty() && lowerExpanded.isNotEmpty()
            val upper = if (hasBothBounds) upperExpanded else emptyList()
            val lower = if (hasBothBounds) lowerExpanded else emptyList()

            val boundIds = (upper.map { it.index } + lower.map { it.index }).toSet()
            val body = toRight.filter { it.index !in boundIds }
            if (body.isEmpty()) continue

            val all = HashSet<Int>(body.size + boundIds.size + 1)
            all.add(cand.index)
            all.addAll(boundIds)
            var maxR = cand.right
            for (s in body) {
                all.add(s.index)
                maxR = max(maxR, s.right)
            }
            for (s in upper) maxR = max(maxR, s.right)
            for (s in lower) maxR = max(maxR, s.right)

            return IntegralMatch(
                integral = cand,
                lowerBound = lower,
                upperBound = upper,
                body = body,
                allStrokes = all,
                left = cand.left,
                right = maxR,
            )
        }
        return null
    }

    private fun isIntegralSign(box: StrokeBox, allBoxes: List<StrokeBox>): Boolean {
        val pts = box.stroke.points
        if (pts.size < 4) return false
        if (box.height < 45f) return false
        val effectiveW = box.width.coerceAtLeast(1f)
        // Tall & slender
        if (box.height < effectiveW * 1.75f) return false
        // Must have noticeable horizontal excursion (not a straight vertical bar '|')
        if (box.width < box.height * 0.10f) return false

        // Integral sign should be taller than the median height of other strokes
        val otherHeights = allBoxes.filter { it.index != box.index && it.height >= 10f }.map { it.height }.sorted()
        if (otherHeights.isNotEmpty()) {
            val medianH = otherHeights[otherHeights.size / 2]
            if (box.height < medianH * 1.25f) return false
        }

        // Check S-curve orientation: top portion hooks right, bottom portion hooks left
        val topPts = pts.filter { it.y <= box.top + box.height * 0.22f }
        val bottomPts = pts.filter { it.y >= box.bottom - box.height * 0.22f }
        if (topPts.isEmpty() || bottomPts.isEmpty()) return false

        val topMeanX = topPts.map { it.x }.average().toFloat()
        val bottomMeanX = bottomPts.map { it.x }.average().toFloat()

        // Top-right to bottom-left displacement (distinguishes '∫' from '(', ')', '1')
        if (topMeanX <= bottomMeanX + box.width * 0.20f) return false

        // Ensure it's not a straight diagonal slash '/': check curvature / deviation from chord
        val first = pts.first()
        val last = pts.last()
        val chordLen = hypot((last.x - first.x).toDouble(), (last.y - first.y).toDouble()).toFloat()
        if (chordLen < box.height * 0.65f) return false

        var maxPerpDist = 0f
        for (p in pts) {
            val dist = pointToLineDistance(p.x, p.y, first.x, first.y, last.x, last.y)
            if (dist > maxPerpDist) maxPerpDist = dist
        }
        // An S-curve or hooked integral has clear curvature away from the straight endpoint chord
        return maxPerpDist >= box.width * 0.14f
    }

    private fun expandBoundCluster(
        seeds: List<StrokeBox>,
        pool: List<StrokeBox>,
        maxBandY: Float,
        maxLeftX: Float,
        isUpper: Boolean,
    ): List<StrokeBox> {
        if (seeds.isEmpty()) return emptyList()
        val selected = seeds.toMutableList()
        val ids = seeds.map { it.index }.toHashSet()
        var changed = true
        while (changed) {
            changed = false
            val clusterRight = selected.maxOf { it.right }
            val clusterH = selected.maxOf { it.height }.coerceAtLeast(16f)
            for (s in pool) {
                if (s.index in ids) continue
                if (s.left >= maxLeftX) continue
                val inBand = if (isUpper) s.bottom <= maxBandY else s.top >= maxBandY
                if (!inBand) continue
                if (s.left >= clusterRight - 4f && s.left <= clusterRight + clusterH * 0.85f &&
                    s.height <= clusterH * 1.4f
                ) {
                    selected.add(s)
                    ids.add(s.index)
                    changed = true
                }
            }
        }
        return selected
    }

    // -------------------------------------------------------------------------
    // 4. Superscripts / Exponents
    // -------------------------------------------------------------------------

    private fun hasSuperscriptPair(boxes: List<StrokeBox>): Boolean {
        val groups = groupIntoHorizontalTokens(boxes)
        if (groups.size < 2) return false
        for (i in 0 until groups.lastIndex) {
            if (isSuperscriptOf(base = groups[i], candidate = groups[i + 1])) {
                return true
            }
        }
        return false
    }

    private suspend fun parseSuperscriptSequence(
        boxes: List<StrokeBox>,
        recognizeCluster: suspend (List<TimedInkStroke>) -> List<String>,
        depth: Int,
    ): String? {
        val groups = groupIntoHorizontalTokens(boxes)
        if (groups.size < 2) return null

        // Find if any adjacent pair has a superscript relationship
        var anySup = false
        for (i in 0 until groups.lastIndex) {
            if (isSuperscriptOf(groups[i], groups[i + 1])) {
                anySup = true
                break
            }
        }
        if (!anySup) return null

        val out = StringBuilder()
        val pendingBase = ArrayList<StrokeBox>()

        var i = 0
        while (i < groups.size) {
            val current = groups[i]
            if (i + 1 < groups.size && isSuperscriptOf(current, groups[i + 1])) {
                // Flush any preceding base strokes together with current base token
                pendingBase.addAll(current.strokes)
                val baseText = recognizeBest(pendingBase, recognizeCluster)?.trim().orEmpty()
                pendingBase.clear()

                // Collect all consecutive tokens that stay in this superscript's elevated band
                val supStrokes = ArrayList<StrokeBox>()
                supStrokes.addAll(groups[i + 1].strokes)
                var j = i + 2
                while (j < groups.size && isContinuationOfSuperscript(current, groups[j - 1], groups[j])) {
                    supStrokes.addAll(groups[j].strokes)
                    j++
                }

                val supText = parseBoxes(supStrokes, recognizeCluster, depth + 1)?.trim().orEmpty()
                if (baseText.isNotEmpty()) {
                    out.append(baseText)
                }
                if (supText.isNotEmpty()) {
                    if (supText == "'" || supText == "′") {
                        out.append("'")
                    } else {
                        out.append("^(").append(supText).append(")")
                    }
                }
                i = j
            } else {
                pendingBase.addAll(current.strokes)
                i++
            }
        }

        if (pendingBase.isNotEmpty()) {
            val tailText = recognizeBest(pendingBase, recognizeCluster)?.trim().orEmpty()
            if (tailText.isNotEmpty()) {
                out.append(tailText)
            }
        }

        return out.toString().takeIf { it.isNotBlank() }
    }

    private fun isSuperscriptOf(base: HorizontalGroup, candidate: HorizontalGroup): Boolean {
        if (base.height < 18f) return false
        // Reject tiny flat dashes/operators as bases (e.g. '-' or '+' cannot have a superscript)
        if (base.width > base.height * 2.2f) return false

        // Candidate must be to the right of base and reasonably close
        if (candidate.centerX <= base.centerX) return false
        val xGap = candidate.left - base.right
        if (xGap > max(base.height * 1.15f, 48f)) return false

        // Candidate must be elevated into the upper-right zone of base
        val elevatedCenter = candidate.centerY < base.top + base.height * 0.40f
        val elevatedBottom = candidate.bottom <= base.centerY + base.height * 0.14f
        val smallerOrHigher = candidate.height <= base.height * 0.78f ||
            candidate.bottom <= base.top + base.height * 0.35f

        return elevatedCenter && elevatedBottom && smallerOrHigher
    }

    private fun isContinuationOfSuperscript(
        base: HorizontalGroup,
        prevSup: HorizontalGroup,
        next: HorizontalGroup,
    ): Boolean {
        val xGap = next.left - prevSup.right
        if (xGap > max(base.height * 0.75f, 36f)) return false
        val stillElevated = next.bottom <= base.centerY + base.height * 0.16f &&
            next.centerY < base.top + base.height * 0.45f
        return stillElevated
    }

    /**
     * Groups strokes that belong to the same handwritten character (e.g., two strokes of `x`,
     * `+`, `4`, `5`, `t`) into left-to-right [HorizontalGroup]s.
     */
    private fun groupIntoHorizontalTokens(boxes: List<StrokeBox>): List<HorizontalGroup> {
        val sorted = boxes.sortedBy { it.left }
        val groups = ArrayList<MutableList<StrokeBox>>()

        for (box in sorted) {
            val last = groups.lastOrNull()
            if (last != null && shouldMergeIntoSameToken(last, box)) {
                last.add(box)
            } else {
                groups.add(mutableListOf(box))
            }
        }

        return groups.map { list ->
            HorizontalGroup(
                strokes = list,
                left = list.minOf { it.left },
                top = list.minOf { it.top },
                right = list.maxOf { it.right },
                bottom = list.maxOf { it.bottom },
            )
        }
    }

    private fun shouldMergeIntoSameToken(existing: List<StrokeBox>, next: StrokeBox): Boolean {
        val left = existing.minOf { it.left }
        val top = existing.minOf { it.top }
        val right = existing.maxOf { it.right }
        val bottom = existing.maxOf { it.bottom }

        // Check horizontal overlap (e.g., the two strokes of 'x', '+', '4', '5', 't', 'i')
        val overlapX = min(right, next.right) - max(left, next.left)
        val minW = min(right - left, next.width).coerceAtLeast(1f)
        val overlapY = min(bottom, next.bottom) - max(top, next.top)
        val minH = min(bottom - top, next.height).coerceAtLeast(1f)

        // Merge if they strongly overlap in X and overlap in Y (or are a dot over 'i')
        if (overlapX > minW * 0.25f && overlapY > -minH * 0.2f) {
            // Do NOT merge if next is clearly a small elevated superscript tucked just over the right edge
            val existingH = (bottom - top).coerceAtLeast(1f)
            val existingCenterY = (top + bottom) * 0.5f
            val isElevatedSmall = next.centerX > (left + right) * 0.5f &&
                next.bottom <= existingCenterY + existingH * 0.08f &&
                next.height <= existingH * 0.72f
            if (!isElevatedSmall) return true
        }
        return false
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private suspend fun recognizeBest(
        boxes: List<StrokeBox>,
        recognizeCluster: suspend (List<TimedInkStroke>) -> List<String>,
    ): String? {
        if (boxes.isEmpty()) return null
        val ordered = boxes.sortedBy { it.index }.map { it.stroke }
        val candidates = recognizeCluster(ordered)
        return candidates.firstOrNull { it.isNotBlank() }?.trim()
    }

    private fun combineHorizontalParts(parts: List<String>): String {
        val cleaned = parts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return ""
        return cleaned.joinToString(" ")
    }

    private fun isDifferentialFraction(num: String, den: String): Boolean {
        val n = num.trim()
        val d = den.trim().replace(" ", "")
        return n.equals("d", ignoreCase = true) && d.length == 2 && d[0].equals('d', ignoreCase = true) && d[1].isLetter()
    }

    internal fun splitDifferential(body: String): Pair<String, String> {
        val trimmed = body.trim().trimEnd('=', '≈', '→', ' ')
        val match = TRAILING_DIFF_REGEX.find(trimmed)
        if (match != null) {
            val integrand = trimmed.substring(0, match.range.first).trim()
            val variable = match.groupValues[1].lowercase()
            if (integrand.isNotEmpty()) {
                return integrand to variable
            }
        }
        return trimmed to "x"
    }

    private fun horizontalOverlapRatio(a: StrokeBox, b: StrokeBox): Float {
        val overlap = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
        val denom = a.width.coerceAtLeast(1f)
        return overlap / denom
    }

    private fun pointToLineDistance(
        px: Float,
        py: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (len < 1e-4f) return hypot((px - x1).toDouble(), (py - y1).toDouble()).toFloat()
        return abs(dy * px - dx * py + x2 * y1 - y2 * x1) / len
    }

    private fun toStrokeBoxes(strokes: List<TimedInkStroke>): List<StrokeBox> {
        val out = ArrayList<StrokeBox>(strokes.size)
        for ((idx, stroke) in strokes.withIndex()) {
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var count = 0
            for (pt in stroke.points) {
                if (!pt.x.isFinite() || !pt.y.isFinite()) continue
                if (pt.x < minX) minX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.x > maxX) maxX = pt.x
                if (pt.y > maxY) maxY = pt.y
                count++
            }
            if (count > 0 && minX.isFinite() && minY.isFinite()) {
                out.add(StrokeBox(idx, stroke, minX, minY, maxX, maxY))
            }
        }
        return out
    }

    private val TRAILING_DIFF_REGEX = Regex("(?<![a-zA-Z])d\\s*([a-zA-Z])\\s*$")
}
