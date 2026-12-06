package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

enum class ForceUnit(val label: String, val suffix: String) {
    NONE("None", ""),
    N("N", " N"),
    KN("kN", " kN"),
}

data class ForceDecompositionResult(
    val magnitudeF: Double,
    val angleDeg: Double,
    val angleRad: Double,
    val fx: Double,
    val fy: Double,
    val unit: ForceUnit,
    val angleMode: MathAngleMode,
) {
    fun displayAngle(): Double = if (angleMode == MathAngleMode.DEG) angleDeg else angleRad

    fun angleSymbol(): String = if (angleMode == MathAngleMode.DEG) "°" else " rad"

    fun formatSummaryText(): String {
        val fStr = MechanicsSolver.formatDiagramValue(magnitudeF)
        val fxStr = MechanicsSolver.formatDiagramValue(fx)
        val fyStr = MechanicsSolver.formatDiagramValue(fy)
        val aStr = MechanicsSolver.formatDiagramValue(displayAngle())
        val u = unit.suffix
        val angU = angleSymbol()
        return "F = $fStr$u, α = $aStr$angU\nFx = $fxStr$u\nFy = $fyStr$u"
    }
}

sealed interface ForceSolveOutcome {
    data class Solved(val result: ForceDecompositionResult) : ForceSolveOutcome
    data class Invalid(val message: String) : ForceSolveOutcome
}

data class RightTriangleResult(
    val a: Double,
    val b: Double,
    val c: Double,
    val alphaDeg: Double,
    val betaDeg: Double,
    val area: Double,
    val angleMode: MathAngleMode,
) {
    fun alphaDisplay(): Double =
        if (angleMode == MathAngleMode.DEG) alphaDeg else Math.toRadians(alphaDeg)

    fun betaDisplay(): Double =
        if (angleMode == MathAngleMode.DEG) betaDeg else Math.toRadians(betaDeg)

    fun angleSymbol(): String = if (angleMode == MathAngleMode.DEG) "°" else " rad"

    fun formatSummaryText(): String {
        val aStr = MechanicsSolver.formatDiagramValue(a)
        val bStr = MechanicsSolver.formatDiagramValue(b)
        val cStr = MechanicsSolver.formatDiagramValue(c)
        val alStr = MechanicsSolver.formatDiagramValue(alphaDisplay())
        val beStr = MechanicsSolver.formatDiagramValue(betaDisplay())
        val areaStr = MechanicsSolver.formatDiagramValue(area)
        val angU = angleSymbol()
        return "a = $aStr, b = $bStr, c = $cStr\nα = $alStr$angU, β = $beStr$angU\nA = $areaStr"
    }
}

sealed interface RightTriangleOutcome {
    data object Incomplete : RightTriangleOutcome
    data class Solved(val result: RightTriangleResult) : RightTriangleOutcome
    data class Invalid(val message: String) : RightTriangleOutcome
}

/**
 * Pure-JVM mechanics force decomposition (Fx, Fy <-> F, α) and right-triangle solver.
 */
object MechanicsSolver {

    private const val EPS = 1e-12

    fun solveForceFromMagnitudeAndAngle(
        magnitudeF: Double,
        angleInput: Double,
        angleMode: MathAngleMode = MathAngleMode.DEG,
        unit: ForceUnit = ForceUnit.N,
    ): ForceSolveOutcome {
        if (!magnitudeF.isFinite() || magnitudeF < 0.0) {
            return ForceSolveOutcome.Invalid("Force F must be ≥ 0")
        }
        if (!angleInput.isFinite()) {
            return ForceSolveOutcome.Invalid("Enter a valid angle α")
        }
        val angleRad = if (angleMode == MathAngleMode.DEG) Math.toRadians(angleInput) else angleInput
        val angleDeg = if (angleMode == MathAngleMode.DEG) angleInput else Math.toDegrees(angleInput)
        val fx = cleanZero(magnitudeF * cos(angleRad))
        val fy = cleanZero(magnitudeF * sin(angleRad))
        return ForceSolveOutcome.Solved(
            ForceDecompositionResult(
                magnitudeF = cleanZero(magnitudeF),
                angleDeg = cleanZero(angleDeg),
                angleRad = cleanZero(angleRad),
                fx = fx,
                fy = fy,
                unit = unit,
                angleMode = angleMode,
            ),
        )
    }

    fun solveForceFromComponents(
        fx: Double,
        fy: Double,
        angleMode: MathAngleMode = MathAngleMode.DEG,
        unit: ForceUnit = ForceUnit.N,
    ): ForceSolveOutcome {
        if (!fx.isFinite() || !fy.isFinite()) {
            return ForceSolveOutcome.Invalid("Enter valid Fx and Fy values")
        }
        val f = cleanZero(hypot(fx, fy))
        val normRad = if (f < EPS) {
            0.0
        } else {
            val raw = atan2(fy, fx)
            if (raw < 0.0) raw + 2.0 * PI else raw
        }
        val deg = cleanZero(Math.toDegrees(normRad))
        return ForceSolveOutcome.Solved(
            ForceDecompositionResult(
                magnitudeF = f,
                angleDeg = deg,
                angleRad = cleanZero(normRad),
                fx = cleanZero(fx),
                fy = cleanZero(fy),
                unit = unit,
                angleMode = angleMode,
            ),
        )
    }

    fun solveRightTriangle(
        a: Double? = null,
        b: Double? = null,
        c: Double? = null,
        alphaInput: Double? = null,
        betaInput: Double? = null,
        angleMode: MathAngleMode = MathAngleMode.DEG,
    ): RightTriangleOutcome {
        val sides = listOfNotNull(a, b, c)
        for (s in sides) {
            if (!s.isFinite() || s <= 0.0) {
                return RightTriangleOutcome.Invalid("Sides must be > 0")
            }
        }

        val alphaDegIn = alphaInput?.let { if (angleMode == MathAngleMode.DEG) it else Math.toDegrees(it) }
        val betaDegIn = betaInput?.let { if (angleMode == MathAngleMode.DEG) it else Math.toDegrees(it) }
        for (ang in listOfNotNull(alphaDegIn, betaDegIn)) {
            if (!ang.isFinite() || ang <= 0.0 || ang >= 90.0) {
                return RightTriangleOutcome.Invalid(
                    if (angleMode == MathAngleMode.DEG) "Angles must be between 0° and 90°"
                    else "Angles must be between 0 and π/2 rad",
                )
            }
        }

        val providedCount = listOfNotNull(a, b, c, alphaDegIn, betaDegIn).size
        if (providedCount < 2) return RightTriangleOutcome.Incomplete
        if (providedCount > 2) return RightTriangleOutcome.Invalid("Enter exactly 2 known values")

        if (a == null && b == null && c == null) {
            return RightTriangleOutcome.Invalid("Enter at least one side length")
        }

        val solvedA: Double
        val solvedB: Double
        val solvedC: Double
        val solvedAlphaDeg: Double
        val solvedBetaDeg: Double

        when {
            a != null && b != null -> {
                solvedA = a
                solvedB = b
                solvedC = hypot(a, b)
                solvedAlphaDeg = Math.toDegrees(atan2(a, b))
                solvedBetaDeg = 90.0 - solvedAlphaDeg
            }
            a != null && c != null -> {
                if (a >= c) return RightTriangleOutcome.Invalid("Side a must be < hypotenuse c")
                solvedA = a
                solvedC = c
                solvedB = sqrt((c * c - a * a).coerceAtLeast(0.0))
                solvedAlphaDeg = Math.toDegrees(asin((a / c).coerceIn(-1.0, 1.0)))
                solvedBetaDeg = 90.0 - solvedAlphaDeg
            }
            b != null && c != null -> {
                if (b >= c) return RightTriangleOutcome.Invalid("Side b must be < hypotenuse c")
                solvedB = b
                solvedC = c
                solvedA = sqrt((c * c - b * b).coerceAtLeast(0.0))
                solvedBetaDeg = Math.toDegrees(asin((b / c).coerceIn(-1.0, 1.0)))
                solvedAlphaDeg = 90.0 - solvedBetaDeg
            }
            a != null && alphaDegIn != null -> {
                val rad = Math.toRadians(alphaDegIn)
                solvedA = a
                solvedAlphaDeg = alphaDegIn
                solvedBetaDeg = 90.0 - alphaDegIn
                solvedB = a / kotlin.math.tan(rad)
                solvedC = a / sin(rad)
            }
            a != null && betaDegIn != null -> {
                val alphaDeg = 90.0 - betaDegIn
                val rad = Math.toRadians(alphaDeg)
                solvedA = a
                solvedAlphaDeg = alphaDeg
                solvedBetaDeg = betaDegIn
                solvedB = a / kotlin.math.tan(rad)
                solvedC = a / sin(rad)
            }
            b != null && alphaDegIn != null -> {
                val rad = Math.toRadians(alphaDegIn)
                solvedB = b
                solvedAlphaDeg = alphaDegIn
                solvedBetaDeg = 90.0 - alphaDegIn
                solvedA = b * kotlin.math.tan(rad)
                solvedC = b / cos(rad)
            }
            b != null && betaDegIn != null -> {
                val alphaDeg = 90.0 - betaDegIn
                val rad = Math.toRadians(alphaDeg)
                solvedB = b
                solvedAlphaDeg = alphaDeg
                solvedBetaDeg = betaDegIn
                solvedA = b * kotlin.math.tan(rad)
                solvedC = b / cos(rad)
            }
            c != null && alphaDegIn != null -> {
                val rad = Math.toRadians(alphaDegIn)
                solvedC = c
                solvedAlphaDeg = alphaDegIn
                solvedBetaDeg = 90.0 - alphaDegIn
                solvedA = c * sin(rad)
                solvedB = c * cos(rad)
            }
            c != null && betaDegIn != null -> {
                val rad = Math.toRadians(betaDegIn)
                solvedC = c
                solvedBetaDeg = betaDegIn
                solvedAlphaDeg = 90.0 - betaDegIn
                solvedB = c * sin(rad)
                solvedA = c * cos(rad)
            }
            else -> return RightTriangleOutcome.Invalid("Unsupported input pair")
        }

        if (!solvedA.isFinite() || !solvedB.isFinite() || !solvedC.isFinite() ||
            solvedA <= 0.0 || solvedB <= 0.0 || solvedC <= 0.0
        ) {
            return RightTriangleOutcome.Invalid("Triangle parameters out of range")
        }

        return RightTriangleOutcome.Solved(
            RightTriangleResult(
                a = cleanZero(solvedA),
                b = cleanZero(solvedB),
                c = cleanZero(solvedC),
                alphaDeg = cleanZero(solvedAlphaDeg),
                betaDeg = cleanZero(solvedBetaDeg),
                area = cleanZero(0.5 * solvedA * solvedB),
                angleMode = angleMode,
            ),
        )
    }

    /**
     * Engineering-note number formatter: rounds to at most 2 decimal places and strips trailing `.0`
     * (e.g. `35.3553` -> `"35.36"`, `50.0` -> `"50"`, `-0.0` -> `"0"`).
     */
    fun formatDiagramValue(value: Double): String {
        if (!value.isFinite()) return "0"
        val cleaned = if (abs(value) < 0.005) 0.0 else value
        val bd = BigDecimal.valueOf(cleaned)
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val str = bd.toPlainString()
        return if (str == "-0") "0" else str
    }

    private fun cleanZero(v: Double): Double = if (abs(v) < EPS) 0.0 else v
}
