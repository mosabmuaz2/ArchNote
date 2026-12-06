package com.archnote.core.ink

import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure-Kotlin point sample produced by [HandwrittenMathStrokeSynthesizer] before conversion to
 * `androidx.ink.strokes.Stroke`. Also enables fast, deterministic pure-JVM verification.
 */
data class SynthesizedInkPoint(
    val x: Float,
    val y: Float,
    val pressure: Float,
    val elapsedTimeMs: Long,
)

/**
 * A single synthesized handwritten stroke with its world-space points and bounding box.
 */
data class SynthesizedStrokeBatch(
    val character: Char,
    val charIndex: Int,
    val points: List<SynthesizedInkPoint>,
    val bounds: Rect2D,
)

/**
 * Handwriting metrics extracted from the user's equation strokes to the left of `=`.
 */
data class HandwritingLineStyle(
    val startX: Float,
    val baselineY: Float,
    val capHeightUnits: Float,
    val slantDeg: Float,
    val placementSeed: Long = 0L,
)

/**
 * Pure offline procedural handwritten ink synthesizer for Apple Math Notes-style answers.
 *
 * Generates smooth, organic, multi-stroke `androidx.ink.strokes.Stroke` objects matching the
 * user's own cap height, baseline, handwriting slant (`-10°..+16°`), brush family, color, and
 * stroke width — with subtle deterministic per-character variation so repeated digits (`11`, `22`)
 * look genuinely handwritten.
 */
object HandwrittenMathStrokeSynthesizer {

    const val MIN_CAP_HEIGHT_UNITS = 38f
    const val MAX_CAP_HEIGHT_UNITS = 155f
    const val MIN_SLANT_DEG = -10f
    const val MAX_SLANT_DEG = 16f

    private data class NormPt(val x: Float, val y: Float)

    private data class GlyphSpec(
        val advance: Float,
        val strokes: List<List<NormPt>>,
    )

    private data class RenderToken(
        val ch: Char,
        val originalIndex: Int,
        val isSuperscript: Boolean,
    )

    private const val SUPERSCRIPT_SCALE = 0.58f
    private const val SUPERSCRIPT_BASELINE_LIFT = 0.48f

    private val UNICODE_SUPERSCRIPT_MAP = mapOf(
        '⁰' to '0', '¹' to '1', '²' to '2', '³' to '3', '⁴' to '4',
        '⁵' to '5', '⁶' to '6', '⁷' to '7', '⁸' to '8', '⁹' to '9',
        '⁻' to '-', '⁺' to '+',
    )

    /**
     * Analyzes the user's `androidx.ink` equation strokes to extract cap height, baseline Y,
     * average slant angle, and inline answer start X directly to the right of [equalsBounds].
     */
    fun analyzeEquationStrokes(
        equationStrokes: List<Stroke>,
        equalsBounds: Rect2D,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    ): HandwritingLineStyle {
        val ptsList = ArrayList<List<Point2D>>(equationStrokes.size)
        val boundsList = ArrayList<Rect2D>(equationStrokes.size)
        for (s in equationStrokes) {
            val pts = GeometryStrokeFactory.strokeInputPoints(s)
            if (pts.isEmpty()) continue
            val box = s.shape.computeBoundingBox()
            val rect = if (box != null) {
                Rect2D(box.xMin, box.yMin, box.xMax, box.yMax)
            } else {
                boundsOfPoints(pts)
            }
            ptsList.add(pts)
            boundsList.add(rect)
        }
        return analyzeEquationGeometry(
            strokePoints = ptsList,
            strokeBounds = boundsList,
            equalsBounds = equalsBounds,
            pageWidthUnits = pageWidthUnits,
            pageHeightUnits = pageHeightUnits,
        )
    }

    /**
     * Pure-geometry handwriting style extractor (no JNI required — directly testable on JVM).
     */
    fun analyzeEquationGeometry(
        strokePoints: List<List<Point2D>>,
        strokeBounds: List<Rect2D>,
        equalsBounds: Rect2D,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    ): HandwritingLineStyle {
        // 1. Cap height: 75th-percentile height of substantive strokes, clamped cleanly
        val tallHeights = strokeBounds
            .map { it.height }
            .filter { it >= 18f }
            .sorted()
        val rawCapHeight = if (tallHeights.isNotEmpty()) {
            tallHeights[((tallHeights.size - 1) * 0.75f).toInt().coerceIn(tallHeights.indices)]
        } else {
            max(equalsBounds.height * 2.1f, 68f)
        }
        val capHeight = rawCapHeight.coerceIn(MIN_CAP_HEIGHT_UNITS, MAX_CAP_HEIGHT_UNITS)

        // 2. Baseline Y: 70th-percentile bottom of main strokes, anchored cleanly around '=' centerY
        val mainBottoms = strokeBounds
            .filter { it.height >= capHeight * 0.42f }
            .map { it.bottom }
            .sorted()
        val rawBaselineY = if (mainBottoms.isNotEmpty()) {
            mainBottoms[((mainBottoms.size - 1) * 0.70f).toInt().coerceIn(mainBottoms.indices)]
        } else {
            equalsBounds.centerY + capHeight * 0.46f
        }
        val minBaseline = equalsBounds.centerY + capHeight * 0.24f
        val maxBaseline = equalsBounds.centerY + capHeight * 0.72f
        val baselineY = rawBaselineY
            .coerceIn(minBaseline, maxBaseline)
            .coerceIn(capHeight + 16f, (pageHeightUnits - 20f).coerceAtLeast(capHeight + 16f))

        // 3. Average handwriting slant angle from near-vertical downstroke segments (-10°..+16°)
        val slantDeg = estimateSlantDegrees(strokePoints).coerceIn(MIN_SLANT_DEG, MAX_SLANT_DEG)

        // 4. Start X cleanly to the right of '='
        val gapAfterEquals = max(capHeight * 0.30f, 18f)
        val startX = (equalsBounds.right + gapAfterEquals)
            .coerceIn(24f, (pageWidthUnits - 60f).coerceAtLeast(24f))

        val seed = (equalsBounds.left.toBits().toLong() * 31L) xor
            (equalsBounds.top.toBits().toLong() * 131L) xor
            (strokePoints.size.toLong() * 997L)

        return HandwritingLineStyle(
            startX = startX,
            baselineY = baselineY,
            capHeightUnits = capHeight,
            slantDeg = slantDeg,
            placementSeed = seed,
        )
    }

    /**
     * Synthesizes pure-Kotlin handwritten stroke point batches for [text] matching [style].
     * Automatically wraps/clamps within [pageWidthUnits] if the expression sits near the right margin.
     */
    fun synthesizePointBatches(
        text: String,
        style: HandwritingLineStyle,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    ): List<SynthesizedStrokeBatch> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return emptyList()

        val capH = style.capHeightUnits.coerceIn(MIN_CAP_HEIGHT_UNITS, MAX_CAP_HEIGHT_UNITS)
        val baseSlantDeg = style.slantDeg.coerceIn(MIN_SLANT_DEG, MAX_SLANT_DEG)

        val tokens = parseRenderTokens(cleaned)
        if (tokens.isEmpty()) return emptyList()

        // Measure total width so we can wrap cleanly below '=' only if truly out of horizontal space
        val estimatedTotalWidth = measureTokensWidth(tokens, capH)
        val fitsOnSameLine = (style.startX + estimatedTotalWidth) <= (pageWidthUnits - 20f)
        var cursorX = if (fitsOnSameLine) {
            style.startX
        } else {
            (pageWidthUnits - estimatedTotalWidth - 28f).coerceAtLeast(32f)
        }
        val lineBaselineY = if (fitsOnSameLine) {
            style.baselineY
        } else {
            (style.baselineY + capH * 1.35f).coerceAtMost((pageHeightUnits - 24f).coerceAtLeast(capH + 20f))
        }

        val result = ArrayList<SynthesizedStrokeBatch>(tokens.size * 2)
        val baseLetterSpacing = capH * 0.11f

        for (token in tokens) {
            val ch = token.ch
            val charIndex = token.originalIndex
            if (ch == ' ') {
                cursorX += if (token.isSuperscript) capH * 0.18f else capH * 0.34f
                continue
            }
            val glyph = glyphFor(ch) ?: continue

            val scale = if (token.isSuperscript) SUPERSCRIPT_SCALE else 1f
            val tokenCapH = capH * scale
            val tokenBaselineY = if (token.isSuperscript) {
                lineBaselineY - capH * SUPERSCRIPT_BASELINE_LIFT
            } else {
                lineBaselineY
            }
            val letterSpacing = if (token.isSuperscript) tokenCapH * 0.08f else baseLetterSpacing

            // Deterministic per-character organic micro-variation so repeated digits ("11", "22") look hand-drawn
            val rng = DeterministicRng(
                seed = style.placementSeed xor
                    ((charIndex + 1).toLong() * 0x9E3779B97F4A7C15UL.toLong()) xor
                    (ch.code.toLong() * 0x517CC1B727220A95UL.toLong()),
            )
            val heightScale = 1f + rng.signedFloat() * 0.036f           // ±3.6% height jitter
            val widthScale = 1f + rng.signedFloat() * 0.030f            // ±3.0% width jitter
            val baselineJitter = rng.signedFloat() * tokenCapH * 0.024f // ±2.4% baseline jitter
            val slantJitterDeg = rng.signedFloat() * 1.8f               // ±1.8° slant jitter
            val kerningJitter = rng.signedFloat() * tokenCapH * 0.025f  // ±2.5% kerning jitter

            val charCapH = tokenCapH * heightScale
            val charW = tokenCapH * widthScale
            val charBaselineY = tokenBaselineY + baselineJitter
            val charTopY = charBaselineY - charCapH
            val slantTan = tan(Math.toRadians((baseSlantDeg + slantJitterDeg).toDouble())).toFloat()

            for ((strokeIdx, rawNormPts) in glyph.strokes.withIndex()) {
                if (rawNormPts.size < 2) continue
                // Transform control points into world space with slant around baseline + tiny organic wobble
                val worldCtrl = ArrayList<Point2D>(rawNormPts.size)
                for ((ptIdx, np) in rawNormPts.withIndex()) {
                    val wobbleX = rng.signedFloat() * tokenCapH * 0.014f
                    val wobbleY = rng.signedFloat() * tokenCapH * 0.014f
                    val rawY = charTopY + np.y * charCapH + wobbleY
                    val rawX = cursorX + np.x * charW + wobbleX
                    // Forward italic slant: points above baseline lean right for positive slantDeg
                    val shearedX = rawX + (charBaselineY - rawY) * slantTan
                    worldCtrl.add(Point2D(shearedX, rawY))
                    // Consume subtle state per point index for organic independence
                    if (ptIdx == strokeIdx) rng.nextFloat()
                }

                val smoothPts = interpolateCatmullRom(worldCtrl, stepWorldUnits = (tokenCapH * 0.065f).coerceIn(2.0f, 5.5f))
                if (smoothPts.size < 2) continue

                val timedPts = applyOrganicPressureAndTiming(smoothPts, rng)
                val bounds = boundsOfSynthesizedPoints(timedPts)
                result.add(
                    SynthesizedStrokeBatch(
                        character = ch,
                        charIndex = charIndex,
                        points = timedPts,
                        bounds = bounds,
                    ),
                )
            }

            cursorX += glyph.advance * charW + letterSpacing + kerningJitter
        }

        return result
    }

    /**
     * Synthesizes genuine `androidx.ink.strokes.Stroke` objects directly usable on the Ink layer
     * (persisted in Room, 1-step Undoable, erasable by `StrokeEraserEngine` & `ScribbleDetector`,
     * movable/recolorable by Lasso, and Smart Dark Paper compatible).
     */
    fun synthesizeStrokes(
        text: String,
        style: HandwritingLineStyle,
        brush: Brush,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    ): List<Stroke> {
        val batches = synthesizePointBatches(
            text = text,
            style = style,
            pageWidthUnits = pageWidthUnits,
            pageHeightUnits = pageHeightUnits,
        )
        return batches.map { batch -> buildInkStroke(batch, brush) }
    }

    fun buildInkStroke(batch: SynthesizedStrokeBatch, brush: Brush): Stroke {
        val inputBatch = MutableStrokeInputBatch()
        var lastTimeMs = -1L
        for (pt in batch.points) {
            val t = maxOf(pt.elapsedTimeMs, lastTimeMs + 1L)
            lastTimeMs = t
            inputBatch.add(
                type = InputToolType.STYLUS,
                x = pt.x,
                y = pt.y,
                elapsedTimeMillis = t,
                strokeUnitLengthCm = WorldUnits.STROKE_UNIT_LENGTH_CM,
                pressure = pt.pressure.coerceIn(0.12f, 0.95f),
            )
        }
        return Stroke(brush = brush, inputs = inputBatch.toImmutable())
    }

    /**
     * Returns the union bounding box of synthesized batches, or null if empty.
     */
    fun unionBounds(batches: List<SynthesizedStrokeBatch>): Rect2D? =
        Rect2D.unionOf(batches.map { it.bounds })

    private fun parseRenderTokens(text: String): List<RenderToken> {
        val tokens = ArrayList<RenderToken>(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '^' && i + 1 < text.length) {
                var j = i + 1
                if (text[j] == '(') {
                    var depth = 1
                    var k = j + 1
                    while (k < text.length && depth > 0) {
                        if (text[k] == '(') depth++
                        else if (text[k] == ')') depth--
                        k++
                    }
                    if (depth == 0) {
                        for (idx in (j + 1) until (k - 1)) {
                            tokens.add(RenderToken(text[idx], idx, isSuperscript = true))
                        }
                        i = k
                        continue
                    }
                }
                if (text[j] == '-' || text[j] == '+') {
                    tokens.add(RenderToken(text[j], j, isSuperscript = true))
                    j++
                }
                if (j < text.length && text[j].isDigit()) {
                    while (j < text.length && (text[j].isDigit() || text[j] == '.')) {
                        tokens.add(RenderToken(text[j], j, isSuperscript = true))
                        j++
                    }
                    i = j
                    continue
                }
                if (j < text.length && text[j].isLetter()) {
                    tokens.add(RenderToken(text[j], j, isSuperscript = true))
                    i = j + 1
                    continue
                }
                // Fallthrough: bare trailing '^' skipped
                i++
                continue
            }
            val mappedSup = UNICODE_SUPERSCRIPT_MAP[ch]
            if (mappedSup != null) {
                tokens.add(RenderToken(mappedSup, i, isSuperscript = true))
            } else {
                tokens.add(RenderToken(ch, i, isSuperscript = false))
            }
            i++
        }
        return tokens
    }

    private fun measureTokensWidth(tokens: List<RenderToken>, capH: Float): Float {
        var total = 0f
        for (token in tokens) {
            if (token.ch == ' ') {
                total += if (token.isSuperscript) capH * 0.18f else capH * 0.34f
            } else {
                val g = glyphFor(token.ch) ?: continue
                val scale = if (token.isSuperscript) SUPERSCRIPT_SCALE else 1f
                val tCapH = capH * scale
                val spacing = if (token.isSuperscript) tCapH * 0.08f else capH * 0.11f
                total += g.advance * tCapH + spacing
            }
        }
        return total.coerceAtLeast(capH * 0.5f)
    }

    private fun estimateSlantDegrees(strokePoints: List<List<Point2D>>): Float {
        val angles = ArrayList<Float>()
        for (pts in strokePoints) {
            if (pts.size < 2) continue
            // Sample stride to smooth out local micro-jitter
            val stride = (pts.size / 12).coerceAtLeast(1)
            var i = 0
            while (i + stride < pts.size) {
                val a = pts[i]
                val b = pts[i + stride]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (len >= 10f && abs(dy) > abs(dx) * 1.15f) {
                    // Normalize to downward direction (top -> bottom): forward italic lean has dx < 0 going down
                    val topToBottomDx = if (dy >= 0f) dx else -dx
                    val topToBottomDy = abs(dy)
                    val deg = Math.toDegrees(atan2((-topToBottomDx).toDouble(), topToBottomDy.toDouble())).toFloat()
                    if (deg in -24f..28f) {
                        angles.add(deg)
                    }
                }
                i += stride
            }
        }
        if (angles.isEmpty()) return 3.5f // Subtle natural forward lean when no vertical stems exist
        angles.sort()
        return angles[angles.size / 2]
    }

    /**
     * Centripetal Catmull-Rom spline interpolation for smooth, natural curves.
     */
    private fun interpolateCatmullRom(controlPoints: List<Point2D>, stepWorldUnits: Float): List<Point2D> {
        if (controlPoints.size <= 1) return controlPoints
        if (controlPoints.size == 2) {
            val a = controlPoints[0]
            val b = controlPoints[1]
            val dist = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            val steps = ceil(dist / stepWorldUnits).toInt().coerceIn(4, 24)
            return List(steps + 1) { k ->
                val t = k.toFloat() / steps.toFloat()
                Point2D(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            }
        }

        val n = controlPoints.size
        // Ghost endpoints for natural tangent continuity
        val pFirstGhost = Point2D(
            x = 2f * controlPoints[0].x - controlPoints[1].x,
            y = 2f * controlPoints[0].y - controlPoints[1].y,
        )
        val pLastGhost = Point2D(
            x = 2f * controlPoints[n - 1].x - controlPoints[n - 2].x,
            y = 2f * controlPoints[n - 1].y - controlPoints[n - 2].y,
        )
        val ext = ArrayList<Point2D>(n + 2).apply {
            add(pFirstGhost)
            addAll(controlPoints)
            add(pLastGhost)
        }

        val out = ArrayList<Point2D>(n * 6)
        out.add(controlPoints.first())

        for (i in 1 until ext.size - 2) {
            val p0 = ext[i - 1]
            val p1 = ext[i]
            val p2 = ext[i + 1]
            val p3 = ext[i + 2]
            val chord = hypot((p2.x - p1.x).toDouble(), (p2.y - p1.y).toDouble()).toFloat()
            val steps = ceil(chord / stepWorldUnits).toInt().coerceIn(3, 14)

            for (s in 1..steps) {
                val t = s.toFloat() / steps.toFloat()
                val t2 = t * t
                val t3 = t2 * t
                val x = 0.5f * (
                    (2f * p1.x) +
                        (-p0.x + p2.x) * t +
                        (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 +
                        (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3
                    )
                val y = 0.5f * (
                    (2f * p1.y) +
                        (-p0.y + p2.y) * t +
                        (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
                        (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3
                    )
                val prev = out.last()
                if (hypot((x - prev.x).toDouble(), (y - prev.y).toDouble()) >= 0.35 || (i == ext.size - 3 && s == steps)) {
                    out.add(Point2D(x, y))
                }
            }
        }
        return out
    }

    private fun applyOrganicPressureAndTiming(
        points: List<Point2D>,
        rng: DeterministicRng,
    ): List<SynthesizedInkPoint> {
        val n = points.size
        val cumDist = FloatArray(n)
        for (i in 1 until n) {
            val seg = hypot(
                (points[i].x - points[i - 1].x).toDouble(),
                (points[i].y - points[i - 1].y).toDouble(),
            ).toFloat()
            cumDist[i] = cumDist[i - 1] + seg
        }
        val totalDist = cumDist[n - 1].coerceAtLeast(1f)
        val basePressure = 0.58f + rng.signedFloat() * 0.05f
        val out = ArrayList<SynthesizedInkPoint>(n)
        var elapsedMs = 0L

        for (i in 0 until n) {
            val u = cumDist[i] / totalDist
            // Smooth pen-down ramp-in and pen-lift taper
            val envelope = when {
                u < 0.14f -> {
                    val k = u / 0.14f
                    0.46f + 0.54f * smoothStep(k)
                }
                u > 0.82f -> {
                    val k = (1f - u) / 0.18f
                    0.38f + 0.62f * smoothStep(k)
                }
                else -> 1f
            }
            // Subtle calligraphic modulation: downstrokes slightly firmer, upstrokes slightly lighter
            val dy = if (i > 0) points[i].y - points[i - 1].y else 0f
            val dx = if (i > 0) points[i].x - points[i - 1].x else 0f
            val segLen = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(0.01f)
            val downBias = (dy / segLen) * 0.085f
            val subtleWave = sin(u * PI * 2.0).toFloat() * 0.025f
            val pressure = ((basePressure + downBias + subtleWave) * envelope).coerceIn(0.18f, 0.86f)

            if (i > 0) {
                // Slightly slower at endpoints, faster through middle sweep
                val speedFactor = 0.65f + 0.55f * sin(u * PI).toFloat()
                val dt = (segLen / (3.8f * speedFactor)).toLong().coerceIn(2L, 14L)
                elapsedMs += dt
            }
            out.add(
                SynthesizedInkPoint(
                    x = points[i].x,
                    y = points[i].y,
                    pressure = pressure,
                    elapsedTimeMs = elapsedMs,
                ),
            )
        }
        return out
    }

    private fun smoothStep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun boundsOfPoints(points: List<Point2D>): Rect2D {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in points) {
            minX = min(minX, p.x)
            minY = min(minY, p.y)
            maxX = max(maxX, p.x)
            maxY = max(maxY, p.y)
        }
        return Rect2D(minX, minY, maxX, maxY)
    }

    private fun boundsOfSynthesizedPoints(points: List<SynthesizedInkPoint>): Rect2D {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in points) {
            minX = min(minX, p.x)
            minY = min(minY, p.y)
            maxX = max(maxX, p.x)
            maxY = max(maxY, p.y)
        }
        return Rect2D(minX, minY, maxX, maxY)
    }

    private class DeterministicRng(seed: Long) {
        private var state: Long = if (seed == 0L) 0x4D595DF4D0F33173L else seed

        fun nextFloat(): Float {
            // SplitMix64 step
            state += 0x9E3779B97F4A7C15UL.toLong()
            var z = state
            z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
            z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
            z = z xor (z ushr 31)
            return ((z ushr 40).toInt() and 0xFFFFFF) / 16777216f
        }

        fun signedFloat(): Float = nextFloat() * 2f - 1f
    }

    // --- Natural Handwritten Glyph Trajectories (y = 0.0 cap-top, y = 1.0 baseline) ---

    private fun p(x: Float, y: Float) = NormPt(x, y)

    private val GLYPHS: Map<Char, GlyphSpec> = mapOf(
        '0' to GlyphSpec(
            advance = 0.64f,
            strokes = listOf(
                listOf(
                    p(0.41f, 0.04f), p(0.20f, 0.14f), p(0.08f, 0.44f), p(0.11f, 0.78f),
                    p(0.28f, 0.99f), p(0.49f, 0.94f), p(0.60f, 0.66f), p(0.58f, 0.28f),
                    p(0.44f, 0.06f), p(0.35f, 0.05f),
                ),
            ),
        ),
        '1' to GlyphSpec(
            advance = 0.42f,
            strokes = listOf(
                listOf(
                    p(0.12f, 0.24f), p(0.24f, 0.12f), p(0.32f, 0.04f),
                    p(0.31f, 0.46f), p(0.30f, 0.99f),
                ),
            ),
        ),
        '2' to GlyphSpec(
            advance = 0.64f,
            strokes = listOf(
                listOf(
                    p(0.11f, 0.24f), p(0.24f, 0.06f), p(0.46f, 0.05f), p(0.57f, 0.22f),
                    p(0.51f, 0.44f), p(0.30f, 0.72f), p(0.09f, 0.97f),
                    p(0.34f, 0.97f), p(0.61f, 0.95f),
                ),
            ),
        ),
        '3' to GlyphSpec(
            advance = 0.62f,
            strokes = listOf(
                listOf(
                    p(0.13f, 0.17f), p(0.32f, 0.04f), p(0.53f, 0.13f), p(0.49f, 0.36f),
                    p(0.28f, 0.48f), p(0.50f, 0.56f), p(0.58f, 0.78f), p(0.43f, 0.98f),
                    p(0.20f, 0.97f), p(0.09f, 0.85f),
                ),
            ),
        ),
        '4' to GlyphSpec(
            advance = 0.66f,
            strokes = listOf(
                listOf(p(0.42f, 0.05f), p(0.24f, 0.36f), p(0.08f, 0.64f), p(0.36f, 0.64f), p(0.63f, 0.63f)),
                listOf(p(0.47f, 0.26f), p(0.46f, 0.64f), p(0.45f, 0.99f)),
            ),
        ),
        '5' to GlyphSpec(
            advance = 0.62f,
            strokes = listOf(
                listOf(
                    p(0.19f, 0.08f), p(0.15f, 0.45f), p(0.35f, 0.41f), p(0.54f, 0.52f),
                    p(0.57f, 0.76f), p(0.41f, 0.98f), p(0.19f, 0.97f), p(0.09f, 0.85f),
                ),
                listOf(p(0.18f, 0.07f), p(0.38f, 0.06f), p(0.57f, 0.05f)),
            ),
        ),
        '6' to GlyphSpec(
            advance = 0.64f,
            strokes = listOf(
                listOf(
                    p(0.50f, 0.06f), p(0.28f, 0.14f), p(0.13f, 0.40f), p(0.09f, 0.74f),
                    p(0.24f, 0.98f), p(0.48f, 0.95f), p(0.58f, 0.74f), p(0.46f, 0.53f),
                    p(0.24f, 0.53f), p(0.12f, 0.68f),
                ),
            ),
        ),
        '7' to GlyphSpec(
            advance = 0.62f,
            strokes = listOf(
                listOf(
                    p(0.09f, 0.08f), p(0.34f, 0.06f), p(0.59f, 0.06f),
                    p(0.44f, 0.38f), p(0.31f, 0.70f), p(0.22f, 0.99f),
                ),
            ),
        ),
        '8' to GlyphSpec(
            advance = 0.64f,
            strokes = listOf(
                listOf(
                    p(0.37f, 0.04f), p(0.16f, 0.13f), p(0.15f, 0.31f), p(0.34f, 0.48f),
                    p(0.55f, 0.65f), p(0.56f, 0.86f), p(0.36f, 0.99f), p(0.14f, 0.90f),
                    p(0.13f, 0.68f), p(0.35f, 0.48f), p(0.53f, 0.30f), p(0.51f, 0.11f),
                    p(0.34f, 0.04f),
                ),
            ),
        ),
        '9' to GlyphSpec(
            advance = 0.64f,
            strokes = listOf(
                listOf(
                    p(0.54f, 0.24f), p(0.38f, 0.05f), p(0.16f, 0.13f), p(0.12f, 0.36f),
                    p(0.28f, 0.51f), p(0.51f, 0.41f), p(0.55f, 0.22f), p(0.50f, 0.58f),
                    p(0.43f, 0.82f), p(0.35f, 0.99f),
                ),
            ),
        ),
        '.' to GlyphSpec(
            advance = 0.26f,
            strokes = listOf(
                listOf(p(0.10f, 0.91f), p(0.17f, 0.92f), p(0.16f, 0.99f), p(0.09f, 0.97f), p(0.13f, 0.93f)),
            ),
        ),
        ',' to GlyphSpec(
            advance = 0.28f,
            strokes = listOf(
                listOf(p(0.16f, 0.88f), p(0.19f, 0.96f), p(0.14f, 1.09f), p(0.07f, 1.18f)),
            ),
        ),
        '-' to GlyphSpec(
            advance = 0.54f,
            strokes = listOf(
                listOf(p(0.08f, 0.54f), p(0.28f, 0.53f), p(0.48f, 0.53f)),
            ),
        ),
        '−' to GlyphSpec(
            advance = 0.54f,
            strokes = listOf(
                listOf(p(0.08f, 0.54f), p(0.28f, 0.53f), p(0.48f, 0.53f)),
            ),
        ),
        '+' to GlyphSpec(
            advance = 0.62f,
            strokes = listOf(
                listOf(p(0.08f, 0.54f), p(0.31f, 0.53f), p(0.54f, 0.53f)),
                listOf(p(0.31f, 0.28f), p(0.31f, 0.54f), p(0.30f, 0.80f)),
            ),
        ),
        '×' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(p(0.10f, 0.30f), p(0.30f, 0.54f), p(0.50f, 0.78f)),
                listOf(p(0.50f, 0.30f), p(0.30f, 0.54f), p(0.10f, 0.78f)),
            ),
        ),
        '*' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(p(0.10f, 0.30f), p(0.30f, 0.54f), p(0.50f, 0.78f)),
                listOf(p(0.50f, 0.30f), p(0.30f, 0.54f), p(0.10f, 0.78f)),
            ),
        ),
        '÷' to GlyphSpec(
            advance = 0.62f,
            strokes = listOf(
                listOf(p(0.08f, 0.54f), p(0.31f, 0.53f), p(0.54f, 0.53f)),
                listOf(p(0.28f, 0.30f), p(0.34f, 0.31f), p(0.32f, 0.37f), p(0.27f, 0.35f)),
                listOf(p(0.28f, 0.71f), p(0.34f, 0.72f), p(0.32f, 0.78f), p(0.27f, 0.76f)),
            ),
        ),
        '°' to GlyphSpec(
            advance = 0.38f,
            strokes = listOf(
                listOf(
                    p(0.20f, 0.06f), p(0.09f, 0.13f), p(0.10f, 0.26f),
                    p(0.21f, 0.31f), p(0.31f, 0.23f), p(0.29f, 0.10f), p(0.19f, 0.06f),
                ),
            ),
        ),
        '%' to GlyphSpec(
            advance = 0.76f,
            strokes = listOf(
                listOf(p(0.60f, 0.08f), p(0.38f, 0.52f), p(0.16f, 0.96f)),
                listOf(
                    p(0.22f, 0.10f), p(0.11f, 0.17f), p(0.12f, 0.30f),
                    p(0.24f, 0.34f), p(0.33f, 0.25f), p(0.30f, 0.13f), p(0.21f, 0.10f),
                ),
                listOf(
                    p(0.56f, 0.66f), p(0.45f, 0.73f), p(0.46f, 0.86f),
                    p(0.58f, 0.90f), p(0.67f, 0.81f), p(0.64f, 0.69f), p(0.55f, 0.66f),
                ),
            ),
        ),
        'e' to GlyphSpec(
            advance = 0.56f,
            strokes = listOf(
                listOf(
                    p(0.14f, 0.66f), p(0.40f, 0.64f), p(0.50f, 0.50f), p(0.38f, 0.37f),
                    p(0.18f, 0.44f), p(0.10f, 0.68f), p(0.18f, 0.93f), p(0.38f, 0.98f),
                    p(0.52f, 0.90f),
                ),
            ),
        ),
        'E' to GlyphSpec(
            advance = 0.62f,
            strokes = listOf(
                listOf(p(0.15f, 0.06f), p(0.14f, 0.52f), p(0.14f, 0.98f), p(0.36f, 0.98f), p(0.56f, 0.96f)),
                listOf(p(0.15f, 0.07f), p(0.36f, 0.06f), p(0.56f, 0.06f)),
                listOf(p(0.15f, 0.50f), p(0.34f, 0.50f), p(0.48f, 0.49f)),
            ),
        ),
        'π' to GlyphSpec(
            advance = 0.72f,
            strokes = listOf(
                listOf(p(0.06f, 0.38f), p(0.28f, 0.34f), p(0.52f, 0.35f), p(0.68f, 0.34f)),
                listOf(p(0.24f, 0.36f), p(0.21f, 0.68f), p(0.16f, 0.98f)),
                listOf(p(0.48f, 0.36f), p(0.48f, 0.72f), p(0.52f, 0.96f), p(0.64f, 0.94f)),
            ),
        ),
        '∞' to GlyphSpec(
            advance = 0.88f,
            strokes = listOf(
                listOf(
                    p(0.44f, 0.54f), p(0.28f, 0.36f), p(0.11f, 0.42f), p(0.10f, 0.64f),
                    p(0.26f, 0.74f), p(0.44f, 0.54f), p(0.62f, 0.36f), p(0.79f, 0.42f),
                    p(0.80f, 0.64f), p(0.64f, 0.74f), p(0.44f, 0.54f),
                ),
            ),
        ),
        'N' to GlyphSpec(
            advance = 0.70f,
            strokes = listOf(
                listOf(
                    p(0.12f, 0.98f), p(0.13f, 0.50f), p(0.15f, 0.06f),
                    p(0.38f, 0.54f), p(0.58f, 0.97f), p(0.60f, 0.50f), p(0.61f, 0.06f),
                ),
            ),
        ),
        'k' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(p(0.14f, 0.04f), p(0.13f, 0.52f), p(0.13f, 0.99f)),
                listOf(p(0.50f, 0.38f), p(0.30f, 0.56f), p(0.16f, 0.66f), p(0.34f, 0.80f), p(0.52f, 0.98f)),
            ),
        ),
        'm' to GlyphSpec(
            advance = 0.82f,
            strokes = listOf(
                listOf(
                    p(0.10f, 0.40f), p(0.10f, 0.72f), p(0.10f, 0.98f),
                    p(0.14f, 0.58f), p(0.28f, 0.40f), p(0.41f, 0.54f), p(0.42f, 0.98f),
                    p(0.46f, 0.58f), p(0.60f, 0.40f), p(0.73f, 0.54f), p(0.74f, 0.98f),
                ),
            ),
        ),
        '/' to GlyphSpec(
            advance = 0.52f,
            strokes = listOf(
                listOf(p(0.46f, 0.04f), p(0.28f, 0.52f), p(0.10f, 1.02f)),
            ),
        ),
        '=' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(p(0.10f, 0.42f), p(0.31f, 0.41f), p(0.52f, 0.41f)),
                listOf(p(0.10f, 0.64f), p(0.31f, 0.64f), p(0.52f, 0.63f)),
            ),
        ),
        '(' to GlyphSpec(
            advance = 0.38f,
            strokes = listOf(
                listOf(p(0.30f, 0.04f), p(0.16f, 0.28f), p(0.13f, 0.54f), p(0.18f, 0.82f), p(0.30f, 1.02f)),
            ),
        ),
        ')' to GlyphSpec(
            advance = 0.38f,
            strokes = listOf(
                listOf(p(0.10f, 0.04f), p(0.24f, 0.28f), p(0.27f, 0.54f), p(0.22f, 0.82f), p(0.10f, 1.02f)),
            ),
        ),
        'i' to GlyphSpec(
            advance = 0.30f,
            strokes = listOf(
                listOf(p(0.15f, 0.40f), p(0.15f, 0.70f), p(0.15f, 0.99f)),
                listOf(p(0.13f, 0.16f), p(0.18f, 0.17f), p(0.16f, 0.22f), p(0.12f, 0.20f)),
            ),
        ),
        'x' to GlyphSpec(
            advance = 0.58f,
            strokes = listOf(
                listOf(p(0.08f, 0.40f), p(0.28f, 0.68f), p(0.50f, 0.98f)),
                listOf(p(0.49f, 0.40f), p(0.29f, 0.68f), p(0.08f, 0.98f)),
            ),
        ),
        't' to GlyphSpec(
            advance = 0.46f,
            strokes = listOf(
                listOf(p(0.24f, 0.12f), p(0.23f, 0.54f), p(0.24f, 0.90f), p(0.32f, 0.98f), p(0.42f, 0.94f)),
                listOf(p(0.08f, 0.38f), p(0.24f, 0.37f), p(0.40f, 0.36f)),
            ),
        ),
        'C' to GlyphSpec(
            advance = 0.68f,
            strokes = listOf(
                listOf(
                    p(0.58f, 0.18f), p(0.42f, 0.05f), p(0.20f, 0.14f), p(0.09f, 0.44f),
                    p(0.11f, 0.78f), p(0.26f, 0.98f), p(0.46f, 0.96f), p(0.60f, 0.84f),
                ),
            ),
        ),
        's' to GlyphSpec(
            advance = 0.54f,
            strokes = listOf(
                listOf(
                    p(0.46f, 0.46f), p(0.32f, 0.38f), p(0.14f, 0.44f), p(0.13f, 0.58f),
                    p(0.30f, 0.67f), p(0.47f, 0.76f), p(0.45f, 0.92f), p(0.28f, 0.99f),
                    p(0.10f, 0.92f),
                ),
            ),
        ),
        'n' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(
                    p(0.12f, 0.40f), p(0.11f, 0.70f), p(0.11f, 0.98f),
                    p(0.15f, 0.58f), p(0.30f, 0.40f), p(0.47f, 0.48f), p(0.50f, 0.74f), p(0.50f, 0.98f),
                ),
            ),
        ),
        'c' to GlyphSpec(
            advance = 0.54f,
            strokes = listOf(
                listOf(
                    p(0.48f, 0.48f), p(0.34f, 0.38f), p(0.16f, 0.46f), p(0.10f, 0.68f),
                    p(0.16f, 0.92f), p(0.34f, 0.98f), p(0.49f, 0.90f),
                ),
            ),
        ),
        'o' to GlyphSpec(
            advance = 0.58f,
            strokes = listOf(
                listOf(
                    p(0.32f, 0.38f), p(0.14f, 0.48f), p(0.09f, 0.70f), p(0.16f, 0.92f),
                    p(0.33f, 0.98f), p(0.48f, 0.88f), p(0.51f, 0.64f), p(0.44f, 0.44f),
                    p(0.30f, 0.39f),
                ),
            ),
        ),
        'a' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(
                    p(0.46f, 0.48f), p(0.30f, 0.38f), p(0.13f, 0.48f), p(0.10f, 0.74f),
                    p(0.18f, 0.95f), p(0.36f, 0.96f), p(0.48f, 0.76f), p(0.49f, 0.44f),
                    p(0.49f, 0.74f), p(0.52f, 0.98f),
                ),
            ),
        ),
        'l' to GlyphSpec(
            advance = 0.32f,
            strokes = listOf(
                listOf(p(0.16f, 0.05f), p(0.15f, 0.52f), p(0.16f, 0.92f), p(0.24f, 0.98f)),
            ),
        ),
        'd' to GlyphSpec(
            advance = 0.62f,
            strokes = listOf(
                listOf(
                    p(0.48f, 0.50f), p(0.32f, 0.39f), p(0.14f, 0.49f), p(0.10f, 0.74f),
                    p(0.18f, 0.95f), p(0.36f, 0.96f), p(0.48f, 0.76f),
                    p(0.50f, 0.06f), p(0.49f, 0.52f), p(0.50f, 0.98f),
                ),
            ),
        ),
        'u' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(
                    p(0.12f, 0.40f), p(0.12f, 0.76f), p(0.20f, 0.96f), p(0.38f, 0.95f),
                    p(0.48f, 0.76f), p(0.49f, 0.40f), p(0.49f, 0.74f), p(0.51f, 0.98f),
                ),
            ),
        ),
        'y' to GlyphSpec(
            advance = 0.58f,
            strokes = listOf(
                listOf(p(0.10f, 0.40f), p(0.22f, 0.70f), p(0.32f, 0.92f)),
                listOf(p(0.50f, 0.40f), p(0.36f, 0.76f), p(0.22f, 1.08f), p(0.12f, 1.20f)),
            ),
        ),
        'q' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(
                    p(0.48f, 0.48f), p(0.32f, 0.38f), p(0.14f, 0.48f), p(0.11f, 0.74f),
                    p(0.20f, 0.94f), p(0.38f, 0.94f), p(0.48f, 0.74f), p(0.49f, 0.42f),
                    p(0.49f, 0.84f), p(0.49f, 1.22f),
                ),
            ),
        ),
        'r' to GlyphSpec(
            advance = 0.46f,
            strokes = listOf(
                listOf(
                    p(0.14f, 0.40f), p(0.14f, 0.70f), p(0.14f, 0.98f),
                    p(0.16f, 0.60f), p(0.28f, 0.42f), p(0.42f, 0.42f),
                ),
            ),
        ),
        '|' to GlyphSpec(
            advance = 0.28f,
            strokes = listOf(
                listOf(p(0.14f, 0.04f), p(0.14f, 0.52f), p(0.14f, 1.02f)),
            ),
        ),
        '·' to GlyphSpec(
            advance = 0.30f,
            strokes = listOf(
                listOf(p(0.13f, 0.52f), p(0.17f, 0.52f), p(0.17f, 0.56f), p(0.13f, 0.56f), p(0.13f, 0.52f)),
            ),
        ),
        'M' to GlyphSpec(
            advance = 0.84f,
            strokes = listOf(
                listOf(
                    p(0.10f, 0.98f), p(0.12f, 0.08f), p(0.42f, 0.62f),
                    p(0.72f, 0.08f), p(0.74f, 0.98f),
                ),
            ),
        ),
        'P' to GlyphSpec(
            advance = 0.64f,
            strokes = listOf(
                listOf(
                    p(0.14f, 0.98f), p(0.14f, 0.08f), p(0.44f, 0.08f),
                    p(0.56f, 0.22f), p(0.54f, 0.44f), p(0.40f, 0.54f), p(0.14f, 0.54f),
                ),
            ),
        ),
        'G' to GlyphSpec(
            advance = 0.72f,
            strokes = listOf(
                listOf(
                    p(0.58f, 0.22f), p(0.42f, 0.06f), p(0.18f, 0.16f), p(0.10f, 0.52f),
                    p(0.18f, 0.88f), p(0.44f, 0.98f), p(0.62f, 0.84f), p(0.62f, 0.56f), p(0.40f, 0.56f),
                ),
            ),
        ),
        'W' to GlyphSpec(
            advance = 0.88f,
            strokes = listOf(
                listOf(
                    p(0.08f, 0.08f), p(0.24f, 0.98f), p(0.44f, 0.42f),
                    p(0.64f, 0.98f), p(0.80f, 0.08f),
                ),
            ),
        ),
        'J' to GlyphSpec(
            advance = 0.54f,
            strokes = listOf(
                listOf(
                    p(0.42f, 0.08f), p(0.42f, 0.76f), p(0.32f, 0.96f),
                    p(0.14f, 0.94f), p(0.08f, 0.78f),
                ),
            ),
        ),
        'K' to GlyphSpec(
            advance = 0.66f,
            strokes = listOf(
                listOf(p(0.14f, 0.06f), p(0.14f, 0.98f)),
                listOf(p(0.56f, 0.08f), p(0.16f, 0.54f), p(0.58f, 0.98f)),
            ),
        ),
        'L' to GlyphSpec(
            advance = 0.56f,
            strokes = listOf(
                listOf(p(0.14f, 0.08f), p(0.14f, 0.96f), p(0.50f, 0.96f)),
            ),
        ),
        'F' to GlyphSpec(
            advance = 0.58f,
            strokes = listOf(
                listOf(p(0.14f, 0.98f), p(0.14f, 0.08f), p(0.52f, 0.08f)),
                listOf(p(0.14f, 0.50f), p(0.44f, 0.50f)),
            ),
        ),
        'H' to GlyphSpec(
            advance = 0.68f,
            strokes = listOf(
                listOf(p(0.14f, 0.06f), p(0.14f, 0.98f)),
                listOf(p(0.56f, 0.06f), p(0.56f, 0.98f)),
                listOf(p(0.14f, 0.50f), p(0.56f, 0.50f)),
            ),
        ),
        'S' to GlyphSpec(
            advance = 0.62f,
            strokes = listOf(
                listOf(
                    p(0.52f, 0.18f), p(0.36f, 0.06f), p(0.16f, 0.16f), p(0.14f, 0.36f),
                    p(0.32f, 0.50f), p(0.52f, 0.64f), p(0.50f, 0.88f), p(0.30f, 0.98f), p(0.10f, 0.86f),
                ),
            ),
        ),
        'Ω' to GlyphSpec(
            advance = 0.74f,
            strokes = listOf(
                listOf(
                    p(0.08f, 0.96f), p(0.28f, 0.96f), p(0.16f, 0.68f), p(0.14f, 0.36f),
                    p(0.28f, 0.12f), p(0.46f, 0.12f), p(0.60f, 0.36f), p(0.58f, 0.68f),
                    p(0.46f, 0.96f), p(0.66f, 0.96f),
                ),
            ),
        ),
        'p' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(
                    p(0.14f, 0.40f), p(0.14f, 1.22f),
                ),
                listOf(
                    p(0.14f, 0.52f), p(0.30f, 0.38f), p(0.48f, 0.48f), p(0.50f, 0.74f),
                    p(0.38f, 0.95f), p(0.20f, 0.95f), p(0.14f, 0.80f),
                ),
            ),
        ),
        'h' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(
                    p(0.14f, 0.06f), p(0.14f, 0.98f),
                    p(0.16f, 0.58f), p(0.32f, 0.40f), p(0.48f, 0.50f), p(0.50f, 0.98f),
                ),
            ),
        ),
        'g' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(
                    p(0.48f, 0.48f), p(0.32f, 0.38f), p(0.14f, 0.48f), p(0.12f, 0.74f),
                    p(0.22f, 0.94f), p(0.40f, 0.94f), p(0.48f, 0.74f), p(0.49f, 0.42f),
                    p(0.49f, 1.04f), p(0.38f, 1.22f), p(0.18f, 1.20f),
                ),
            ),
        ),
        'b' to GlyphSpec(
            advance = 0.60f,
            strokes = listOf(
                listOf(
                    p(0.14f, 0.06f), p(0.14f, 0.98f),
                    p(0.16f, 0.56f), p(0.32f, 0.40f), p(0.48f, 0.50f), p(0.50f, 0.76f),
                    p(0.38f, 0.96f), p(0.18f, 0.95f),
                ),
            ),
        ),
        'f' to GlyphSpec(
            advance = 0.44f,
            strokes = listOf(
                listOf(p(0.38f, 0.10f), p(0.24f, 0.06f), p(0.18f, 0.22f), p(0.18f, 0.98f)),
                listOf(p(0.06f, 0.44f), p(0.36f, 0.44f)),
            ),
        ),
        'z' to GlyphSpec(
            advance = 0.54f,
            strokes = listOf(
                listOf(p(0.10f, 0.42f), p(0.46f, 0.42f), p(0.10f, 0.96f), p(0.48f, 0.96f)),
            ),
        ),
        'w' to GlyphSpec(
            advance = 0.78f,
            strokes = listOf(
                listOf(
                    p(0.08f, 0.42f), p(0.22f, 0.96f), p(0.38f, 0.56f),
                    p(0.54f, 0.96f), p(0.68f, 0.42f),
                ),
            ),
        ),
    )

    private fun glyphFor(ch: Char): GlyphSpec? = GLYPHS[ch]

    /** Returns the set of all non-whitespace characters natively supported by the synthesizer. */
    fun supportedCharacters(): Set<Char> = GLYPHS.keys
}
