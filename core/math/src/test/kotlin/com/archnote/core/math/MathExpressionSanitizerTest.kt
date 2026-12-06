package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MathExpressionSanitizerTest {

    @Test
    fun normalizesOperatorsAndBrackets() {
        assertThat(MathExpressionSanitizer.sanitize("12 × 5 − 3 ÷ 2")).isEqualTo("12*5-3/2")
        assertThat(MathExpressionSanitizer.sanitize("4 · 3 • 2")).isEqualTo("4*3*2")
        assertThat(MathExpressionSanitizer.sanitize("20 : 4 – 1")).isEqualTo("20/4-1")
        assertThat(MathExpressionSanitizer.sanitize("[2 + {3 × 4}]")).isEqualTo("(2+(3*4))")
    }

    @Test
    fun stripsTrailingEqualsAndArrow() {
        assertThat(MathExpressionSanitizer.sanitize("1 + 5 =")).isEqualTo("1+5")
        assertThat(MathExpressionSanitizer.sanitize("120×c0s(30)=")).isEqualTo("120*cos(30)")
        assertThat(MathExpressionSanitizer.sanitize("√(9+16) = ?")).isEqualTo("sqrt(9+16)")
    }

    @Test
    fun convertsGermanDecimalCommas() {
        assertThat(MathExpressionSanitizer.sanitize("12,5 * 2")).isEqualTo("12.5*2")
        assertThat(MathExpressionSanitizer.sanitize("3,5 + 0,25")).isEqualTo("3.5+0.25")
    }

    @Test
    fun convertsHandwrittenMultiplyXWithoutCorruptingFunctions() {
        assertThat(MathExpressionSanitizer.sanitize("12 x 5")).isEqualTo("12*5")
        assertThat(MathExpressionSanitizer.sanitize("2X3X4")).isEqualTo("2*3*4")
        assertThat(MathExpressionSanitizer.sanitize("(2+3)x4")).isEqualTo("(2+3)*4")
        assertThat(MathExpressionSanitizer.sanitize("2x(3+4)")).isEqualTo("2*(3+4)")
    }

    @Test
    fun convertsRootsAndUnicodeSuperscripts() {
        assertThat(MathExpressionSanitizer.sanitize("√(9+16)=")).isEqualTo("sqrt(9+16)")
        assertThat(MathExpressionSanitizer.sanitize("√16")).isEqualTo("sqrt(16)")
        assertThat(MathExpressionSanitizer.sanitize("5²")).isEqualTo("5^2")
        assertThat(MathExpressionSanitizer.sanitize("2³ + 1")).isEqualTo("2^3+1")
        assertThat(MathExpressionSanitizer.sanitize("10⁻²")).isEqualTo("10^(-2)")
    }

    @Test
    fun insertsImplicitMultiplication() {
        assertThat(MathExpressionSanitizer.sanitize("2(3+4)")).isEqualTo("2*(3+4)")
        assertThat(MathExpressionSanitizer.sanitize("100cos(30)")).isEqualTo("100*cos(30)")
        assertThat(MathExpressionSanitizer.sanitize("2π")).isEqualTo("2*pi")
        assertThat(MathExpressionSanitizer.sanitize("2√9")).isEqualTo("2*sqrt(9)")
        assertThat(MathExpressionSanitizer.sanitize("(1+2)(3+4)")).isEqualTo("(1+2)*(3+4)")
    }

    @Test
    fun fixesCommonHandwritingOcrMisreads() {
        assertThat(MathExpressionSanitizer.sanitize("120×c0s(30°)=")).isEqualTo("120*cos(30)")
        assertThat(MathExpressionSanitizer.sanitize("5in(30°)=")).isEqualTo("sin(30)")
        assertThat(MathExpressionSanitizer.sanitize("t4n(45)=")).isEqualTo("tan(45)")
        assertThat(MathExpressionSanitizer.sanitize("arcsin(0,5)")).isEqualTo("asin(0.5)")
        assertThat(MathExpressionSanitizer.sanitize("log(100)")).isEqualTo("log10(100)")
        assertThat(MathExpressionSanitizer.sanitize("1n(1)")).isEqualTo("ln(1)")
    }

    @Test
    fun detectsNonTrivialExpressions() {
        assertThat(MathExpressionSanitizer.isNonTrivialMathExpression("1+5")).isTrue()
        assertThat(MathExpressionSanitizer.isNonTrivialMathExpression("cos(60)")).isTrue()
        assertThat(MathExpressionSanitizer.isNonTrivialMathExpression("2*pi")).isTrue()
        assertThat(MathExpressionSanitizer.isNonTrivialMathExpression("10-3")).isTrue()
        assertThat(MathExpressionSanitizer.isNonTrivialMathExpression("5")).isFalse()
        assertThat(MathExpressionSanitizer.isNonTrivialMathExpression("-5")).isFalse()
    }

    @Test
    fun formatsResultsCleanlyWithoutFloatingPointNoise() {
        assertThat(MathExpressionSanitizer.formatResult(6.0)).isEqualTo("6")
        assertThat(MathExpressionSanitizer.formatResult(0.5000000000000001)).isEqualTo("0.5")
        assertThat(MathExpressionSanitizer.formatResult(1.0000000000000002)).isEqualTo("1")
        assertThat(MathExpressionSanitizer.formatResult(103.923048454)).isEqualTo("103.923")
        assertThat(MathExpressionSanitizer.formatResult(-0.0)).isEqualTo("0")
        assertThat(MathExpressionSanitizer.formatResult(Double.NaN)).isNull()
        assertThat(MathExpressionSanitizer.formatResult(Double.POSITIVE_INFINITY)).isNull()
    }

    @Test
    fun formatsPreviewWithDegreeMarkerInDegMode() {
        assertThat(MathExpressionSanitizer.formatPreview("120*cos(30)", MathAngleMode.DEG))
            .isEqualTo("120·cos(30°)")
        assertThat(MathExpressionSanitizer.formatPreview("sin(pi/2)", MathAngleMode.RAD))
            .isEqualTo("sin(π/2)")
    }
}
