package com.archnote.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Serializable 2D natural textbook math AST (Casio ClassWiz Natural-V.P.A.M. style).
 * Shared across `core:math` (AST editor + evaluator), `core:ink` (world-locked Canvas renderer),
 * and `feature:canvas` (interactive Compose 2D display).
 */
@Serializable
sealed interface NaturalMathNode {

    @Serializable
    @SerialName("tok")
    data class Token(val text: String) : NaturalMathNode

    @Serializable
    @SerialName("frac")
    data class Fraction(
        val numerator: List<NaturalMathNode> = emptyList(),
        val denominator: List<NaturalMathNode> = emptyList(),
    ) : NaturalMathNode

    @Serializable
    @SerialName("sqrt")
    data class Sqrt(
        val radicand: List<NaturalMathNode> = emptyList(),
    ) : NaturalMathNode

    @Serializable
    @SerialName("nroot")
    data class NthRoot(
        val index: List<NaturalMathNode> = emptyList(),
        val radicand: List<NaturalMathNode> = emptyList(),
    ) : NaturalMathNode

    @Serializable
    @SerialName("pow")
    data class Power(
        val base: List<NaturalMathNode> = emptyList(),
        val exponent: List<NaturalMathNode> = emptyList(),
    ) : NaturalMathNode

    @Serializable
    @SerialName("abs")
    data class Abs(
        val inner: List<NaturalMathNode> = emptyList(),
    ) : NaturalMathNode

    /**
     * Derivative template `d/dx(expression)` with optional `| x = evalAt` slot.
     * Blank [evalAt] → symbolic derivative; filled [evalAt] → point-evaluated numeric derivative.
     */
    @Serializable
    @SerialName("deriv")
    data class Derivative(
        val expression: List<NaturalMathNode> = emptyList(),
        val evalAt: List<NaturalMathNode> = emptyList(),
    ) : NaturalMathNode

    /**
     * Integral template `∫_{lower}^{upper} (integrand) dx`.
     * Blank [lower] & [upper] → symbolic indefinite integral (`+ C`); filled bounds → definite integral.
     */
    @Serializable
    @SerialName("integ")
    data class Integral(
        val lower: List<NaturalMathNode> = emptyList(),
        val upper: List<NaturalMathNode> = emptyList(),
        val integrand: List<NaturalMathNode> = emptyList(),
    ) : NaturalMathNode
}

@Serializable
data class FunctionTableRow(
    val xText: String,
    val fxText: String,
)

/**
 * Payload persisted inside `StampParams.mathFormulaJson` for [StampKind.MATH_FORMULA_CARD].
 */
@Serializable
sealed interface MathFormulaCardPayload {

    @Serializable
    @SerialName("calc")
    data class Calculation(
        val expression: List<NaturalMathNode>,
        val resultText: String,
    ) : MathFormulaCardPayload

    @Serializable
    @SerialName("eqn")
    data class EquationSystem(
        val title: String,
        val equationLines: List<String>,
        val solutionLines: List<String>,
    ) : MathFormulaCardPayload

    @Serializable
    @SerialName("table")
    data class FunctionTable(
        val functionExpr: List<NaturalMathNode>,
        val rows: List<FunctionTableRow>,
    ) : MathFormulaCardPayload
}

object MathFormulaCardCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(payload: MathFormulaCardPayload): String =
        json.encodeToString(MathFormulaCardPayload.serializer(), payload)

    fun decode(raw: String?): MathFormulaCardPayload? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString(MathFormulaCardPayload.serializer(), raw) }.getOrNull()
    }
}
