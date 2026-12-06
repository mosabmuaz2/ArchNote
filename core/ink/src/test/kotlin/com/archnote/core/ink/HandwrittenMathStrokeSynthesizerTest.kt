package com.archnote.core.ink

import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class HandwrittenMathStrokeSynthesizerTest {

    @Test
    fun allSupportedCharactersGenerateValidNonEmptyPointBatchesAlignedToBaselineAndCapHeight() {
        val equalsBounds = Rect2D(left = 560f, top = 328f, right = 610f, bottom = 356f)
        val style = HandwritingLineStyle(
            startX = 635f,
            baselineY = 380f,
            capHeightUnits = 80f,
            slantDeg = 5f,
            placementSeed = 42L,
        )

        val requiredChars = listOf(
            '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
            '.', ',', '-', '+', '×', '÷', '°', '%', 'e', 'E', 'π', '∞', 'N', 'k', 'm', '/',
        )

        for (ch in requiredChars) {
            val batches = HandwrittenMathStrokeSynthesizer.synthesizePointBatches(
                text = ch.toString(),
                style = style,
            )
            assertThat(batches).isNotEmpty()
            for (batch in batches) {
                assertThat(batch.character).isEqualTo(ch)
                assertThat(batch.points.size).isAtLeast(4)
                var prevTime = -1L
                for (pt in batch.points) {
                    assertThat(pt.x.isFinite()).isTrue()
                    assertThat(pt.y.isFinite()).isTrue()
                    assertThat(pt.pressure).isAtLeast(0.10f)
                    assertThat(pt.pressure).isAtMost(0.95f)
                    assertThat(pt.elapsedTimeMs).isGreaterThan(prevTime)
                    prevTime = pt.elapsedTimeMs
                }
                // Placed cleanly to the right of '='
                assertThat(batch.bounds.left).isGreaterThan(equalsBounds.right)
                // Vertically aligned within reasonable envelope of cap-top..baseline (allowing comma descender)
                assertThat(batch.bounds.top).isAtLeast(style.baselineY - style.capHeightUnits * 1.25f)
                assertThat(batch.bounds.bottom).isAtMost(style.baselineY + style.capHeightUnits * 0.35f)
            }
        }
    }

    @Test
    fun repeatedDigitsHaveNaturalNonIdenticalOrganicVariation() {
        val style = HandwritingLineStyle(
            startX = 600f,
            baselineY = 400f,
            capHeightUnits = 84f,
            slantDeg = 4f,
            placementSeed = 12345L,
        )

        val batches22 = HandwrittenMathStrokeSynthesizer.synthesizePointBatches("22", style)
        assertThat(batches22).hasSize(2)
        val first2 = batches22[0]
        val second2 = batches22[1]

        // Shift both to local X = 0 and verify points are subtly different (not robotic clones)
        val minCount = minOf(first2.points.size, second2.points.size)
        var maxLocalDelta = 0f
        for (i in 0 until minCount) {
            val ax = first2.points[i].x - first2.bounds.left
            val bx = second2.points[i].x - second2.bounds.left
            val ay = first2.points[i].y
            val by = second2.points[i].y
            val delta = maxOf(abs(ax - bx), abs(ay - by))
            if (delta > maxLocalDelta) maxLocalDelta = delta
        }
        assertThat(maxLocalDelta).isGreaterThan(0.5f)
        // Yet still closely matched in overall size and baseline
        assertThat(abs(first2.bounds.height - second2.bounds.height)).isLessThan(style.capHeightUnits * 0.14f)
        assertThat(abs(first2.bounds.bottom - second2.bounds.bottom)).isLessThan(style.capHeightUnits * 0.10f)
        // Second digit sits strictly to the right of first digit
        assertThat(second2.bounds.left).isGreaterThan(first2.bounds.left + style.capHeightUnits * 0.45f)
    }

    @Test
    fun analyzeEquationGeometryExtractsCapHeightBaselineAndClampedSlant() {
        val equalsBounds = Rect2D(left = 560f, top = 335f, right = 610f, bottom = 365f)

        // Two slanted vertical stems leaning forward by ~11.3° (dx = -20 over dy = +100)
        val stem1 = listOf(Point2D(320f, 300f), Point2D(310f, 350f), Point2D(300f, 400f))
        val stem2 = listOf(Point2D(460f, 305f), Point2D(450f, 352f), Point2D(440f, 398f))
        val bounds = listOf(
            Rect2D(300f, 300f, 320f, 400f),
            Rect2D(440f, 305f, 460f, 398f),
        )

        val style = HandwrittenMathStrokeSynthesizer.analyzeEquationGeometry(
            strokePoints = listOf(stem1, stem2),
            strokeBounds = bounds,
            equalsBounds = equalsBounds,
        )
        assertThat(style.capHeightUnits).isWithin(12f).of(96f)
        assertThat(style.baselineY).isWithin(10f).of(399f)
        assertThat(style.slantDeg).isWithin(2.5f).of(11.3f)
        assertThat(style.startX).isGreaterThan(equalsBounds.right)

        // Extreme slant gets clamped cleanly to -10°..+16°
        val extremeForward = listOf(Point2D(360f, 300f), Point2D(320f, 400f)) // ~21.8°
        val clampedForward = HandwrittenMathStrokeSynthesizer.analyzeEquationGeometry(
            strokePoints = listOf(extremeForward),
            strokeBounds = listOf(Rect2D(320f, 300f, 360f, 400f)),
            equalsBounds = equalsBounds,
        )
        assertThat(clampedForward.slantDeg).isAtMost(HandwrittenMathStrokeSynthesizer.MAX_SLANT_DEG)

        val extremeBackward = listOf(Point2D(300f, 300f), Point2D(340f, 400f)) // ~-21.8°
        val clampedBackward = HandwrittenMathStrokeSynthesizer.analyzeEquationGeometry(
            strokePoints = listOf(extremeBackward),
            strokeBounds = listOf(Rect2D(300f, 300f, 340f, 400f)),
            equalsBounds = equalsBounds,
        )
        assertThat(clampedBackward.slantDeg).isAtLeast(HandwrittenMathStrokeSynthesizer.MIN_SLANT_DEG)
    }

    @Test
    fun synthesizedAnswerStrokesAreIntersectedAndErasedByStrokeEraserEngine() {
        val style = HandwritingLineStyle(
            startX = 620f,
            baselineY = 400f,
            capHeightUnits = 80f,
            slantDeg = 4f,
            placementSeed = 77L,
        )

        val batches = HandwrittenMathStrokeSynthesizer.synthesizePointBatches(
            text = "42.5",
            style = style,
        )
        assertThat(batches).isNotEmpty()
        val candidates = batches.mapIndexed { idx, batch ->
            "ans_$idx" to batch.points.map { Point2D(it.x, it.y) }
        }
        val union = HandwrittenMathStrokeSynthesizer.unionBounds(batches)!!

        val eraser = StrokeEraserEngine()
        // 1. Far away sweep misses all synthesized strokes
        eraser.start(Point2D(50f, 50f))
        val farHits = eraser.hitTestPolylinesWorld(Point2D(100f, 50f), radiusUnits = 25f, candidates = candidates)
        eraser.end()
        assertThat(farHits).isEmpty()

        // 2. Swept query bounds cover the synthesized answer region
        eraser.start(Point2D(union.left - 10f, union.centerY))
        val sweepBounds = eraser.sweptQueryBounds(Point2D(union.right + 10f, union.centerY), radiusUnits = 25f)
        assertThat(sweepBounds.left).isLessThan(union.left)
        assertThat(sweepBounds.right).isGreaterThan(union.right)

        // 3. Sweep directly across the synthesized answer midline hits and erases strokes
        val directHits = eraser.hitTestPolylinesWorld(
            pointWorld = Point2D(union.right + 10f, union.centerY),
            radiusUnits = 25f,
            candidates = candidates,
        )
        eraser.end()
        assertThat(directHits).isNotEmpty()
        assertThat(directHits.size).isAtLeast(3)
    }

    @Test
    fun symbolicCalculusOutputsGenerateValidErasableStrokesWithElevatedSuperscripts() {
        val style = HandwritingLineStyle(
            startX = 620f,
            baselineY = 400f,
            capHeightUnits = 80f,
            slantDeg = 4f,
            placementSeed = 99L,
        )

        // 1. Symbolic derivative "3x^2 + 4x"
        val derivBatches = HandwrittenMathStrokeSynthesizer.synthesizePointBatches("3x^2 + 4x", style)
        assertThat(derivBatches).isNotEmpty()
        // Literal '^' must NOT be emitted
        assertThat(derivBatches.none { it.character == '^' }).isTrue()
        val digit3 = derivBatches.first { it.character == '3' }
        val sup2 = derivBatches.first { it.character == '2' }
        // Superscript '2' must be visually elevated and smaller than baseline '3'
        assertThat(sup2.bounds.centerY).isLessThan(digit3.bounds.centerY - style.capHeightUnits * 0.25f)
        assertThat(sup2.bounds.height).isLessThan(digit3.bounds.height * 0.75f)

        // 2. Indefinite integral "x^3 + C"
        val intBatches = HandwrittenMathStrokeSynthesizer.synthesizePointBatches("x^3 + C", style)
        assertThat(intBatches).isNotEmpty()
        assertThat(intBatches.none { it.character == '^' }).isTrue()
        assertThat(intBatches.any { it.character == 'C' }).isTrue()
        val xBatch = intBatches.first { it.character == 'x' }
        val sup3 = intBatches.first { it.character == '3' }
        assertThat(sup3.bounds.bottom).isLessThan(xBatch.bounds.bottom - style.capHeightUnits * 0.30f)

        // 3. All required symbolic letters & parens render cleanly
        val trigBatches = HandwrittenMathStrokeSynthesizer.synthesizePointBatches("sin(x) + cos(t) + ln(a) + d", style)
        val renderedChars = trigBatches.map { it.character }.toSet()
        for (expected in listOf('s', 'i', 'n', '(', 'x', ')', 'c', 'o', 't', 'l', 'a', 'd')) {
            assertThat(renderedChars).contains(expected)
        }
    }
}
