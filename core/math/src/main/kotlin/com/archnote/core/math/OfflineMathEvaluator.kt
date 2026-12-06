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
        val sanitized = MathExpressionSanitizer.sanitize(rawExpression)
        if (sanitized.isBlank()) return null
        if (requireOperator && !MathExpressionSanitizer.isNonTrivialMathExpression(sanitized)) {
            return null
        }

        val value = synchronized(evalLock) {
            License.iConfirmNonCommercialUse("ArchNote Personal")
            when (angleMode) {
                MathAngleMode.DEG -> mXparser.setDegreesMode()
                MathAngleMode.RAD -> mXparser.setRadiansMode()
            }
            mXparser.setCanonicalRounding(true)

            val expression = Expression(sanitized)
            if (!expression.checkSyntax()) return@synchronized Double.NaN
            expression.calculate()
        }

        val formatted = MathExpressionSanitizer.formatResult(value) ?: return null
        return MathEvalResult(
            rawExpression = rawExpression,
            sanitizedExpression = sanitized,
            displayPreview = MathExpressionSanitizer.formatPreview(sanitized, angleMode),
            value = value,
            formattedResult = formatted,
            angleMode = angleMode,
        )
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

    companion object {
        init {
            License.iConfirmNonCommercialUse("ArchNote Personal")
        }
    }
}
