package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SymbolicCalculusEngineTest {

    private val evaluator = OfflineMathEvaluator()

    @Test
    fun definiteIntegralAndExtendedFunctionsEvaluateAccurately() {
        // Definite integral ∫_0^3 x^2 dx = 9
        val defInt = evaluator.evaluate("∫_0^3 x^2 dx =", angleMode = MathAngleMode.RAD)
        assertThat(defInt?.formattedResult).isEqualTo("9")
        assertThat(defInt?.isSymbolic).isFalse()

        // mXparser int(...) form
        val defIntFn = evaluator.evaluate("int(x^2, x, 0, 3)", angleMode = MathAngleMode.RAD)
        assertThat(defIntFn?.formattedResult).isEqualTo("9")

        // Factorial 5! = 120
        val fact = evaluator.evaluate("5! =")
        assertThat(fact?.formattedResult).isEqualTo("120")

        // Extended functions: ln, log (base 10), abs / |...|, e^x
        assertThat(evaluator.evaluate("ln(e)")?.formattedResult).isEqualTo("1")
        assertThat(evaluator.evaluate("log(100)")?.formattedResult).isEqualTo("2")
        assertThat(evaluator.evaluate("|-7|")?.formattedResult).isEqualTo("7")
        assertThat(evaluator.evaluate("abs(3 - 10)")?.formattedResult).isEqualTo("7")
        assertThat(evaluator.evaluate("e^0")?.formattedResult).isEqualTo("1")
    }

    @Test
    fun symbolicDerivativesForPolynomialsAndTrig() {
        val poly = evaluator.evaluate("d/dx (x^3 + 2x^2) =")
        assertThat(poly?.formattedResult).isEqualTo("3x^2 + 4x")
        assertThat(poly?.isSymbolic).isTrue()

        val trig = evaluator.evaluate("d/dx (sin(x)) =")
        assertThat(trig?.formattedResult).isEqualTo("cos(x)")
        assertThat(trig?.isSymbolic).isTrue()

        val cosDeriv = evaluator.evaluate("d/dx (cos(x)) =")
        assertThat(cosDeriv?.formattedResult).isEqualTo("-sin(x)")

        val timeDeriv = evaluator.evaluate("d/dt (t^2 + 5t) =")
        assertThat(timeDeriv?.formattedResult).isEqualTo("2t + 5")

        val primeDeriv = evaluator.evaluate("(x^3 + 2x^2)' =")
        assertThat(primeDeriv?.formattedResult).isEqualTo("3x^2 + 4x")

        // Chain rule & exponential & logarithm
        val chainSin = evaluator.evaluate("d/dx (sin(2x)) =")
        assertThat(chainSin?.formattedResult).isEqualTo("2cos(2x)")

        val expDeriv = evaluator.evaluate("d/dx (e^(3x)) =")
        assertThat(expDeriv?.formattedResult).isEqualTo("3e^(3x)")

        val lnDeriv = evaluator.evaluate("d/dx (ln(x)) =")
        assertThat(lnDeriv?.formattedResult).isEqualTo("1/x")
    }

    @Test
    fun pointEvaluatedDerivativeReturnsExactNumericResult() {
        val atThree = evaluator.evaluate("der(x^2, x, 3) =")
        assertThat(atThree?.formattedResult).isEqualTo("6")
        assertThat(atThree?.value).isWithin(1e-9).of(6.0)
        assertThat(atThree?.isSymbolic).isFalse()
    }

    @Test
    fun indefiniteIntegralsReturnSimplifiedAntiderivativePlusC() {
        val polyInt = evaluator.evaluate("∫ 3x^2 dx =")
        assertThat(polyInt?.formattedResult).isEqualTo("x^3 + C")
        assertThat(polyInt?.isSymbolic).isTrue()

        val cosInt = evaluator.evaluate("∫ cos(x) dx =")
        assertThat(cosInt?.formattedResult).isEqualTo("sin(x) + C")
        assertThat(cosInt?.isSymbolic).isTrue()

        val sinInt = evaluator.evaluate("∫ sin(x) dx =")
        assertThat(sinInt?.formattedResult).isEqualTo("-cos(x) + C")

        val expInt = evaluator.evaluate("∫ e^x dx =")
        assertThat(expInt?.formattedResult).isEqualTo("e^x + C")

        val invInt = evaluator.evaluate("∫ 1/x dx =")
        assertThat(invInt?.formattedResult).isEqualTo("ln(x) + C")
    }
}
