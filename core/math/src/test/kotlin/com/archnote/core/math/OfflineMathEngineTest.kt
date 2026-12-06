package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test

class OfflineMathEngineTest {

    private val evaluator = OfflineMathEvaluator()
    private val registry = PageVariableRegistry()

    @Test
    fun evaluatesSimpleAdditionWithTrailingEquals() {
        val r1 = evaluator.evaluate("1 + 2 =", MathAngleMode.DEG, requireOperator = true)
        assertThat(r1).isNotNull()
        assertThat(r1!!.formattedResult).isEqualTo("3")

        val r2 = evaluator.evaluate("1 + 3 =", MathAngleMode.DEG, requireOperator = true)
        assertThat(r2).isNotNull()
        assertThat(r2!!.formattedResult).isEqualTo("4")
    }

    @Test
    fun evaluatesForPageNeverThrowsOnMalformedInputs() {
        val inputs = listOf(
            "",
            "   ",
            "=",
            "1++--***===",
            "sin(",
            "1/0=",
            "NaN + Infinity =",
            "(((((",
            "1 + 2 =",
            "1 + 3 =",
        )
        for (raw in inputs) {
            val res = evaluator.evaluateForPage(
                pageId = "page-test",
                rawExpression = raw,
                registry = registry,
                angleMode = MathAngleMode.DEG,
                requireOperator = true,
            )
            if (raw == "1 + 2 =") {
                assertThat(res?.formattedResult).isEqualTo("3")
            } else if (raw == "1 + 3 =") {
                assertThat(res?.formattedResult).isEqualTo("4")
            }
        }
    }

    @Test
    fun engineCandidateEvaluationAndInkBuilderNeverThrow() = runBlocking {
        val engine = OfflineMathEngine(
            evaluator = evaluator,
            variableRegistry = PageVariableRegistry(),
            ioDispatcher = Dispatchers.Unconfined,
        )

        val out1 = engine.evaluateRecognizedCandidatesForPage(
            pageId = "p1",
            candidates = listOf("1 + 2 ="),
            angleMode = MathAngleMode.DEG,
            requireOperator = true,
        )
        assertThat(out1).isInstanceOf(MathRecognitionOutcome.Success::class.java)
        assertThat((out1 as MathRecognitionOutcome.Success).result.formattedResult).isEqualTo("3")

        val out2 = engine.evaluateRecognizedCandidatesForPage(
            pageId = "p1",
            candidates = listOf("1 + 3 ="),
            angleMode = MathAngleMode.DEG,
            requireOperator = true,
        )
        assertThat(out2).isInstanceOf(MathRecognitionOutcome.Success::class.java)
        assertThat((out2 as MathRecognitionOutcome.Success).result.formattedResult).isEqualTo("4")

        // Empty strokes return NoValidExpression cleanly without throwing
        val emptyOutcome = engine.recognizeAndEvaluateForPage(
            pageId = "p1",
            strokes = emptyList(),
            angleMode = MathAngleMode.DEG,
            requireOperator = true,
        )
        assertThat(emptyOutcome).isEqualTo(MathRecognitionOutcome.NoValidExpression)

        // buildInkAndContext handles valid strokes with preContext set (never throws IllegalStateException)
        val validStrokes = listOf(
            TimedInkStroke(
                listOf(
                    TimedInkPoint(10f, 20f, 100L),
                    TimedInkPoint(30f, 20f, 90L), // out-of-order timestamp sanitized
                    TimedInkPoint(50f, 40f, 140L),
                ),
            ),
        )
        val built = engine.buildInkAndContext(validStrokes)
        assertThat(built).isNotNull()
        assertThat(built!!.second.preContext).isEqualTo("")

        // Non-finite points return null cleanly without throwing
        val nanStrokes = listOf(
            TimedInkStroke(listOf(TimedInkPoint(Float.NaN, Float.POSITIVE_INFINITY, 10L))),
        )
        assertThat(engine.buildInkAndContext(nanStrokes)).isNull()
    }

    @Test
    fun mechanicsFormatterRoundsToMaxTwoDecimalsAndStripsTrailingZero() {
        assertThat(MechanicsSolver.formatDiagramValue(35.355339)).isEqualTo("35.36")
        assertThat(MechanicsSolver.formatDiagramValue(50.0)).isEqualTo("50")
        assertThat(MechanicsSolver.formatDiagramValue(45.0001)).isEqualTo("45")
        assertThat(MechanicsSolver.formatDiagramValue(12.50)).isEqualTo("12.5")
        assertThat(MechanicsSolver.formatDiagramValue(-0.0001)).isEqualTo("0")

        val solved = (MechanicsSolver.solveForceFromMagnitudeAndAngle(
            magnitudeF = 50.0,
            angleInput = 45.0,
            angleMode = MathAngleMode.DEG,
            unit = ForceUnit.N,
        ) as ForceSolveOutcome.Solved).result
        val summary = solved.formatSummaryText()
        assertThat(summary).contains("F = 50 N")
        assertThat(summary).contains("Fx = 35.36 N")
        assertThat(summary).contains("Fy = 35.36 N")
        assertThat(summary).contains("α = 45°")
        assertThat(summary).doesNotContain("35.3553")
    }
}
