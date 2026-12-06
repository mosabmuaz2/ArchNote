package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import org.mariuszgromada.math.mxparser.Expression
import org.mariuszgromada.math.mxparser.License
import org.mariuszgromada.math.mxparser.mXparser
import javax.inject.Inject
import javax.inject.Singleton

data class MathEvalResult(
    val rawExpression: String,
    val sanitizedExpression: String,
    val displayPreview: String,
    val value: Double,
    val formattedResult: String,
    val angleMode: MathAngleMode,
    val boundVariable: VariableBinding? = null,
    val usedVariables: List<VariableBinding> = emptyList(),
    val isSymbolic: Boolean = false,
)

/**
 * Pure-JVM local math evaluator powered by mXparser 6.1.0.
 * Strictly defaults to DEGREES ([MathAngleMode.DEG]) for Technische Mechanik trigonometry.
 */
@Singleton
class OfflineMathEvaluator @Inject constructor() {

    private val evalLock = Any()

    init {
        License.iConfirmNonCommercialUse("ArchNote Personal")
    }

    fun evaluate(
        rawExpression: String,
        angleMode: MathAngleMode = MathAngleMode.DEG,
        requireOperator: Boolean = false,
    ): MathEvalResult? {
        return try {
            SymbolicCalculusEngine.trySolve(rawExpression)?.let { sym ->
                return MathEvalResult(
                    rawExpression = rawExpression,
                    sanitizedExpression = rawExpression.trim(),
                    displayPreview = sym.displayPreview,
                    value = sym.numericValue ?: Double.NaN,
                    formattedResult = sym.formattedResult,
                    angleMode = angleMode,
                    isSymbolic = sym.numericValue == null,
                )
            }

            val sanitized = MathExpressionSanitizer.sanitize(rawExpression)
            if (sanitized.isBlank()) return null
            if (requireOperator && !MathExpressionSanitizer.isNonTrivialMathExpression(sanitized)) {
                return null
            }

            val value = calculateRaw(sanitized, angleMode)
            val formatted = MathExpressionSanitizer.formatResult(value) ?: return null
            MathEvalResult(
                rawExpression = rawExpression,
                sanitizedExpression = sanitized,
                displayPreview = MathExpressionSanitizer.formatPreview(sanitized, angleMode),
                value = value,
                formattedResult = formatted,
                angleMode = angleMode,
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun evaluateCandidates(
        candidates: List<String>,
        angleMode: MathAngleMode = MathAngleMode.DEG,
        requireOperator: Boolean = true,
    ): MathEvalResult? {
        for (candidate in candidates) {
            val evaluated = evaluate(
                rawExpression = candidate,
                angleMode = angleMode,
                requireOperator = requireOperator,
            )
            if (evaluated != null) return evaluated
        }
        return null
    }

    /**
     * Evaluates [rawExpression] in the context of [pageId]'s [PageVariableRegistry]:
     * - If it is a single-letter variable assignment (`F = 100`, `a = 4.5`), evaluates the RHS,
     *   optionally registers `name -> value` in [registry], and returns the result with [boundVariable].
     * - Otherwise substitutes bound page variables before evaluating with mXparser.
     */
    fun evaluateForPage(
        pageId: String,
        rawExpression: String,
        registry: PageVariableRegistry,
        angleMode: MathAngleMode = MathAngleMode.DEG,
        requireOperator: Boolean = false,
        autoRegisterAssignment: Boolean = true,
    ): MathEvalResult? {
        return try {
            SymbolicCalculusEngine.trySolve(rawExpression)?.let { sym ->
                return MathEvalResult(
                    rawExpression = rawExpression,
                    sanitizedExpression = rawExpression.trim(),
                    displayPreview = sym.displayPreview,
                    value = sym.numericValue ?: Double.NaN,
                    formattedResult = sym.formattedResult,
                    angleMode = angleMode,
                    isSymbolic = sym.numericValue == null,
                )
            }

            val assignment = registry.parseAssignment(rawExpression)
            if (assignment != null) {
                val rhsSanitized = MathExpressionSanitizer.sanitize(assignment.rhsExpression)
                if (rhsSanitized.isBlank()) return null
                val sub = registry.substitute(pageId, rhsSanitized)
                val rhsValue = calculateRaw(sub.substitutedExpression, angleMode)
                val formatted = MathExpressionSanitizer.formatResult(rhsValue) ?: return null
                if (autoRegisterAssignment) {
                    registry.register(pageId, assignment.variableName, rhsValue)
                }
                val binding = VariableBinding(
                    name = assignment.variableName,
                    value = rhsValue,
                    formattedValue = formatted,
                )
                return MathEvalResult(
                    rawExpression = rawExpression,
                    sanitizedExpression = rhsSanitized,
                    displayPreview = "${assignment.variableName} = ${MathExpressionSanitizer.formatPreview(rhsSanitized, angleMode)}",
                    value = rhsValue,
                    formattedResult = formatted,
                    angleMode = angleMode,
                    boundVariable = binding,
                    usedVariables = sub.usedVariables,
                )
            }

            val sanitized = MathExpressionSanitizer.sanitize(rawExpression)
            if (sanitized.isBlank()) return null
            val sub = registry.substitute(pageId, sanitized)
            val hasOpOrUsedVar = MathExpressionSanitizer.isNonTrivialMathExpression(sub.substitutedExpression) ||
                sub.usedVariables.isNotEmpty()
            if (requireOperator && !hasOpOrUsedVar) {
                return null
            }

            val value = calculateRaw(sub.substitutedExpression, angleMode)
            val formatted = MathExpressionSanitizer.formatResult(value) ?: return null
            MathEvalResult(
                rawExpression = rawExpression,
                sanitizedExpression = sanitized,
                displayPreview = MathExpressionSanitizer.formatPreview(sanitized, angleMode),
                value = value,
                formattedResult = formatted,
                angleMode = angleMode,
                boundVariable = null,
                usedVariables = sub.usedVariables,
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun evaluateCandidatesForPage(
        pageId: String,
        candidates: List<String>,
        registry: PageVariableRegistry,
        angleMode: MathAngleMode = MathAngleMode.DEG,
        requireOperator: Boolean = true,
        autoRegisterAssignment: Boolean = true,
    ): MathEvalResult? {
        for (candidate in candidates) {
            val evaluated = evaluateForPage(
                pageId = pageId,
                rawExpression = candidate,
                registry = registry,
                angleMode = angleMode,
                requireOperator = requireOperator,
                autoRegisterAssignment = autoRegisterAssignment,
            )
            if (evaluated != null) return evaluated
        }
        return null
    }

    private fun calculateRaw(sanitizedExpression: String, angleMode: MathAngleMode): Double =
        try {
            synchronized(evalLock) {
                License.iConfirmNonCommercialUse("ArchNote Personal")
                when (angleMode) {
                    MathAngleMode.DEG -> mXparser.setDegreesMode()
                    MathAngleMode.RAD -> mXparser.setRadiansMode()
                }
                mXparser.setCanonicalRounding(true)
                val expression = Expression(sanitizedExpression)
                if (!expression.checkSyntax()) return@synchronized Double.NaN
                expression.calculate()
            }
        } catch (_: Throwable) {
            Double.NaN
        }

    companion object {
        init {
            License.iConfirmNonCommercialUse("ArchNote Personal")
        }
    }
}
