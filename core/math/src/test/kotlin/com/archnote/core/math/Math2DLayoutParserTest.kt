package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class Math2DLayoutParserTest {

    private val evaluator = OfflineMathEvaluator()

    @Test
    fun stackedFractionParsesAndEvaluatesToFive() = runTest {
        // Numerator "12 + 8" above y = 200..260, fraction bar at y = 285, denominator "4" below y = 310..370
        val numStroke = boxStroke(left = 120f, top = 200f, right = 260f, bottom = 260f, tagTime = 100L)
        val fracBar = lineStroke(x1 = 100f, y1 = 285f, x2 = 280f, y2 = 286f, tagTime = 200L)
        val denStroke = boxStroke(left = 175f, top = 310f, right = 215f, bottom = 370f, tagTime = 300L)

        val strokes = listOf(numStroke, fracBar, denStroke)
        assertThat(Math2DLayoutParser.has2DStructure(strokes)).isTrue()

        val candidates = Math2DLayoutParser.parseToExpressionCandidates(strokes) { cluster ->
            val firstTs = cluster.first().points.first().timestampMs
            when (firstTs) {
                100L -> listOf("12 + 8")
                300L -> listOf("4")
                else -> emptyList()
            }
        }
        assertThat(candidates).isNotEmpty()
        assertThat(candidates.first()).isEqualTo("((12 + 8)/(4))")

        val eval = evaluator.evaluate(candidates.first(), angleMode = MathAngleMode.DEG)
        assertThat(eval?.formattedResult).isEqualTo("5")
    }

    @Test
    fun doesNotMisclassifyEqualsSignOrMinusAsFraction() = runTest {
        // Two close parallel horizontal bars '=' with nothing above/below
        val eqTop = lineStroke(x1 = 300f, y1 = 240f, x2 = 355f, y2 = 241f, tagTime = 100L)
        val eqBot = lineStroke(x1 = 300f, y1 = 262f, x2 = 355f, y2 = 263f, tagTime = 200L)
        assertThat(Math2DLayoutParser.has2DStructure(listOf(eqTop, eqBot))).isFalse()

        // Minus expression: "8 - 3" horizontally side-by-side (nothing stacked above & below '-')
        val eight = boxStroke(left = 100f, top = 200f, right = 140f, bottom = 270f, tagTime = 100L)
        val minus = lineStroke(x1 = 160f, y1 = 235f, x2 = 200f, y2 = 235f, tagTime = 200L)
        val three = boxStroke(left = 220f, top = 200f, right = 260f, bottom = 270f, tagTime = 300L)
        assertThat(Math2DLayoutParser.has2DStructure(listOf(eight, minus, three))).isFalse()
    }

    @Test
    fun spanningSquareRootWithSuperscriptsEvaluatesToFive() = runTest {
        // Radical √ spanning x = 100..360, y = 180..280 (V-hook at x=100..150, roof from x=150..360 at y=182)
        val radical = radicalStroke(left = 100f, top = 180f, roofStartX = 150f, right = 360f, bottom = 280f, tagTime = 10L)
        // Radicand: 3^2 + 4^2 inside x = 165..345, y = 205..275
        val base3 = boxStroke(left = 165f, top = 215f, right = 195f, bottom = 275f, tagTime = 100L)
        val sup2a = boxStroke(left = 202f, top = 202f, right = 220f, bottom = 232f, tagTime = 200L)
        val plus = boxStroke(left = 235f, top = 225f, right = 265f, bottom = 265f, tagTime = 300L)
        val base4 = boxStroke(left = 280f, top = 215f, right = 310f, bottom = 275f, tagTime = 400L)
        val sup2b = boxStroke(left = 318f, top = 202f, right = 336f, bottom = 232f, tagTime = 500L)

        val strokes = listOf(radical, base3, sup2a, plus, base4, sup2b)
        assertThat(Math2DLayoutParser.has2DStructure(strokes)).isTrue()

        val candidates = Math2DLayoutParser.parseToExpressionCandidates(strokes) { cluster ->
            val tsSet = cluster.map { it.points.first().timestampMs }
            val text = tsSet.joinToString("") { ts ->
                when (ts) {
                    100L -> "3"
                    200L -> "2"
                    300L -> "+"
                    400L -> "4"
                    500L -> "2"
                    else -> ""
                }
            }
            listOf(text)
        }
        assertThat(candidates).isNotEmpty()
        assertThat(candidates.first()).isEqualTo("sqrt(3^(2)+4^(2))")

        val eval = evaluator.evaluate(candidates.first(), angleMode = MathAngleMode.DEG)
        assertThat(eval?.formattedResult).isEqualTo("5")
    }

    @Test
    fun spanningCubeRootWithIndexEvaluatesToThree() = runTest {
        val radical = radicalStroke(left = 100f, top = 180f, roofStartX = 155f, right = 290f, bottom = 280f, tagTime = 10L)
        // Small index '3' tucked in upper-left nook of V-hook
        val index3 = boxStroke(left = 112f, top = 185f, right = 135f, bottom = 220f, tagTime = 50L)
        // Radicand '27' under roof
        val radicand27 = boxStroke(left = 175f, top = 210f, right = 265f, bottom = 275f, tagTime = 100L)

        val strokes = listOf(radical, index3, radicand27)
        val candidates = Math2DLayoutParser.parseToExpressionCandidates(strokes) { cluster ->
            when (cluster.first().points.first().timestampMs) {
                50L -> listOf("3")
                100L -> listOf("27")
                else -> emptyList()
            }
        }
        assertThat(candidates).isNotEmpty()
        assertThat(candidates.first()).isEqualTo("((27)^(1/(3)))")

        val eval = evaluator.evaluate(candidates.first(), angleMode = MathAngleMode.DEG)
        assertThat(eval?.formattedResult).isEqualTo("3")
    }

    @Test
    fun definiteIntegralSignWithBoundsParsesAndEvaluatesToNine() = runTest {
        // Tall slender S-curved integral sign on left: x = 100..136, y = 140..300 (height=160, width=36)
        val integral = integralStroke(left = 100f, top = 140f, right = 136f, bottom = 300f, tagTime = 10L)
        // Upper bound '3' at top-right of ∫
        val upper3 = boxStroke(left = 142f, top = 135f, right = 162f, bottom = 168f, tagTime = 20L)
        // Lower bound '0' at bottom-right of ∫
        val lower0 = boxStroke(left = 140f, top = 272f, right = 160f, bottom = 304f, tagTime = 30L)
        // Integrand: x^2 dx
        val varX = boxStroke(left = 180f, top = 195f, right = 210f, bottom = 250f, tagTime = 40L)
        val sup2 = boxStroke(left = 216f, top = 180f, right = 234f, bottom = 208f, tagTime = 50L)
        val dxStroke = boxStroke(left = 250f, top = 195f, right = 310f, bottom = 250f, tagTime = 60L)

        val strokes = listOf(integral, upper3, lower0, varX, sup2, dxStroke)
        val candidates = Math2DLayoutParser.parseToExpressionCandidates(strokes) { cluster ->
            val text = cluster.map { it.points.first().timestampMs }.joinToString("") { ts ->
                when (ts) {
                    20L -> "3"
                    30L -> "0"
                    40L -> "x"
                    50L -> "2"
                    60L -> " dx"
                    else -> ""
                }
            }
            listOf(text)
        }
        assertThat(candidates).isNotEmpty()
        assertThat(candidates.first()).isEqualTo("int(x^(2), x, 0, 3)")

        val eval = evaluator.evaluate(candidates.first(), angleMode = MathAngleMode.RAD)
        assertThat(eval?.formattedResult).isEqualTo("9")
    }

    @Test
    fun indefiniteIntegralSignWithoutBoundsParsesAndSolvesSymbolically() = runTest {
        val integral = integralStroke(left = 100f, top = 140f, right = 136f, bottom = 300f, tagTime = 10L)
        val threeX = boxStroke(left = 165f, top = 195f, right = 220f, bottom = 250f, tagTime = 40L)
        val sup2 = boxStroke(left = 226f, top = 180f, right = 244f, bottom = 208f, tagTime = 50L)
        val dxStroke = boxStroke(left = 260f, top = 195f, right = 320f, bottom = 250f, tagTime = 60L)

        val strokes = listOf(integral, threeX, sup2, dxStroke)
        val candidates = Math2DLayoutParser.parseToExpressionCandidates(strokes) { cluster ->
            val text = cluster.map { it.points.first().timestampMs }.joinToString("") { ts ->
                when (ts) {
                    40L -> "3x"
                    50L -> "2"
                    60L -> " dx"
                    else -> ""
                }
            }
            listOf(text)
        }
        assertThat(candidates).isNotEmpty()
        assertThat(candidates.first()).isEqualTo("∫ 3x^(2) dx")

        val eval = evaluator.evaluate(candidates.first(), angleMode = MathAngleMode.RAD)
        assertThat(eval?.formattedResult).isEqualTo("x^3 + C")
        assertThat(eval?.isSymbolic).isTrue()
    }

    // --- Test Stroke Builders ---

    private fun lineStroke(x1: Float, y1: Float, x2: Float, y2: Float, tagTime: Long): TimedInkStroke {
        val midX = (x1 + x2) * 0.5f
        val midY = (y1 + y2) * 0.5f
        return TimedInkStroke(
            listOf(
                TimedInkPoint(x1, y1, tagTime),
                TimedInkPoint(midX, midY, tagTime + 10L),
                TimedInkPoint(x2, y2, tagTime + 20L),
            ),
        )
    }

    private fun boxStroke(left: Float, top: Float, right: Float, bottom: Float, tagTime: Long): TimedInkStroke =
        TimedInkStroke(
            listOf(
                TimedInkPoint(left, top, tagTime),
                TimedInkPoint(right, top, tagTime + 5L),
                TimedInkPoint(right, bottom, tagTime + 10L),
                TimedInkPoint(left, bottom, tagTime + 15L),
            ),
        )

    private fun radicalStroke(
        left: Float,
        top: Float,
        roofStartX: Float,
        right: Float,
        bottom: Float,
        tagTime: Long,
    ): TimedInkStroke {
        val valleyX = left + (roofStartX - left) * 0.55f
        return TimedInkStroke(
            listOf(
                TimedInkPoint(left, top + (bottom - top) * 0.62f, tagTime),
                TimedInkPoint(valleyX, bottom, tagTime + 10L),
                TimedInkPoint(roofStartX, top, tagTime + 20L),
                TimedInkPoint((roofStartX + right) * 0.5f, top + 2f, tagTime + 30L),
                TimedInkPoint(right, top + 1f, tagTime + 40L),
            ),
        )
    }

    private fun integralStroke(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        tagTime: Long,
    ): TimedInkStroke {
        val midX = (left + right) * 0.5f
        val h = bottom - top
        return TimedInkStroke(
            listOf(
                TimedInkPoint(right, top + h * 0.06f, tagTime),
                TimedInkPoint(midX + (right - midX) * 0.6f, top, tagTime + 5L),
                TimedInkPoint(midX, top + h * 0.25f, tagTime + 10L),
                TimedInkPoint(midX, top + h * 0.50f, tagTime + 15L),
                TimedInkPoint(midX, top + h * 0.75f, tagTime + 20L),
                TimedInkPoint(left + (midX - left) * 0.4f, bottom, tagTime + 25L),
                TimedInkPoint(left, bottom - h * 0.06f, tagTime + 30L),
            ),
        )
    }
}
