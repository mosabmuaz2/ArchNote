package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OfflineMathEvaluatorTest {

    private val evaluator = OfflineMathEvaluator()

    @Test
    fun evaluatesBasicArithmetic() {
        assertThat(evaluator.evaluate("1+5")?.formattedResult).isEqualTo("6")
        assertThat(evaluator.evaluate("(12+8)/4")?.formattedResult).isEqualTo("5")
        assertThat(evaluator.evaluate("2^10")?.formattedResult).isEqualTo("1024")
    }

    @Test
    fun evaluatesGermanDecimalCommas() {
        assertThat(evaluator.evaluate("12,5 * 2")?.formattedResult).isEqualTo("25")
        assertThat(evaluator.evaluate("3,5 + 1,25")?.formattedResult).isEqualTo("4.75")
    }

    @Test
    fun evaluatesImplicitMultiplicationRootsAndPowers() {
        assertThat(evaluator.evaluate("2(3+4)")?.formattedResult).isEqualTo("14")
        assertThat(evaluator.evaluate("100cos(30)")?.value).isWithin(1e-3).of(86.6025)
        assertThat(evaluator.evaluate("100cos(30)")?.formattedResult).isEqualTo("86.6025")
        assertThat(evaluator.evaluate("sqrt(3^2+4^2)")?.formattedResult).isEqualTo("5")
        assertThat(evaluator.evaluate("5²")?.formattedResult).isEqualTo("25")
        assertThat(evaluator.evaluate("2π")?.value).isWithin(1e-4).of(6.2832)
    }

    @Test
    fun defaultsToDegreesForTrigonometry() {
        val sin30 = evaluator.evaluate("sin(30)")
        val cos60 = evaluator.evaluate("cos(60)")
        val tan45 = evaluator.evaluate("tan(45)")
        val mechanicsForce = evaluator.evaluate("120*cos(30)")
        val invSin = evaluator.evaluate("asin(0.5)")

        assertThat(sin30?.angleMode).isEqualTo(MathAngleMode.DEG)
        assertThat(sin30?.value).isWithin(1e-9).of(0.5)
        assertThat(sin30?.formattedResult).isEqualTo("0.5")
        assertThat(cos60?.value).isWithin(1e-9).of(0.5)
        assertThat(cos60?.formattedResult).isEqualTo("0.5")
        assertThat(tan45?.value).isWithin(1e-9).of(1.0)
        assertThat(tan45?.formattedResult).isEqualTo("1")
        assertThat(mechanicsForce?.value).isWithin(1e-3).of(103.923)
        assertThat(mechanicsForce?.formattedResult).isEqualTo("103.923")
        assertThat(invSin?.formattedResult).isEqualTo("30")
    }

    @Test
    fun switchesBetweenRadiansAndDegreesCleanly() {
        val radSin = evaluator.evaluate("sin(pi/2)", angleMode = MathAngleMode.RAD)
        val radCos = evaluator.evaluate("cos(pi)", angleMode = MathAngleMode.RAD)
        val degSin = evaluator.evaluate("sin(30)", angleMode = MathAngleMode.DEG)

        assertThat(radSin?.formattedResult).isEqualTo("1")
        assertThat(radCos?.formattedResult).isEqualTo("-1")
        assertThat(degSin?.formattedResult).isEqualTo("0.5")
    }

    @Test
    fun evaluatesNoisyHandwritingCandidates() {
        val mechanics = evaluator.evaluate("120×c0s(30)=")
        val pythagoras = evaluator.evaluate("√(9+16)=")
        val trig = evaluator.evaluate("5in(30°)=")

        assertThat(mechanics?.formattedResult).isEqualTo("103.923")
        assertThat(pythagoras?.formattedResult).isEqualTo("5")
        assertThat(trig?.formattedResult).isEqualTo("0.5")
    }

    @Test
    fun candidateListSelectsFirstValidNonTrivialExpression() {
        val result = evaluator.evaluateCandidates(
            candidates = listOf("120 x?", "120", "120×cos(30)"),
            angleMode = MathAngleMode.DEG,
            requireOperator = true,
        )
        assertThat(result?.formattedResult).isEqualTo("103.923")
    }

    @Test
    fun rejectsDivisionByZeroAndUnparseableInput() {
        assertThat(evaluator.evaluate("1/0")).isNull()
        assertThat(evaluator.evaluate("hello world")).isNull()
        assertThat(evaluator.evaluate("5", requireOperator = true)).isNull()
    }
}
