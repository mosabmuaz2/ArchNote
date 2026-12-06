package com.archnote.core.math

import com.archnote.core.model.FunctionTableRow
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.MathFormulaCardPayload
import com.archnote.core.model.NaturalMathNode
import org.mariuszgromada.math.mxparser.Argument
import org.mariuszgromada.math.mxparser.Expression
import org.mariuszgromada.math.mxparser.License
import org.mariuszgromada.math.mxparser.mXparser
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sqrt

// -----------------------------------------------------------------------------
// S⇔D Exact Fraction Converter
// -----------------------------------------------------------------------------

data class ExactFraction(
    val numerator: Long,
    val denominator: Long,
) {
    fun format(): String = if (denominator == 1L) numerator.toString() else "$numerator/$denominator"
}

object ExactFractionConverter {

    /**
     * Converts a finite floating-point value to an exact reduced rational fraction `p/q`
     * using continued-fraction convergents (e.g., `0.75 -> 3/4`, `0.3333333333 -> 1/3`).
     * Returns `null` if the value is already an integer or cannot be approximated within tolerance.
     */
    fun toExactFraction(
        value: Double,
        maxDenominator: Int = 10_000,
        tolerance: Double = 1e-7,
    ): ExactFraction? {
        if (!value.isFinite()) return null
        val roundedInt = round(value)
        if (abs(value - roundedInt) < 1e-10) return null

        val sign = if (value < 0.0) -1L else 1L
        val x = abs(value)

        var h1 = 1L
        var h2 = 0L
        var k1 = 0L
        var k2 = 1L
        var b = x

        for (iter in 0 until 24) {
            val a = floor(b).toLong()
            val h = a * h1 + h2
            val k = a * k1 + k2
            if (k > maxDenominator || k <= 0L) break
            h2 = h1
            h1 = h
            k2 = k1
            k1 = k
            val approx = h1.toDouble() / k1.toDouble()
            if (abs(x - approx) <= tolerance * (1.0 + x)) {
                return if (k1 == 1L) null else ExactFraction(sign * h1, k1)
            }
            val rem = b - a
            if (rem < 1e-12) break
            b = 1.0 / rem
        }

        if (k1 in 2L..maxDenominator.toLong()) {
            val approx = h1.toDouble() / k1.toDouble()
            if (abs(x - approx) <= tolerance * (1.0 + x)) {
                return ExactFraction(sign * h1, k1)
            }
        }
        return null
    }
}

// -----------------------------------------------------------------------------
// EQN Solver (2×2 & 3×3 Linear Systems + Quadratic & Cubic Polynomials)
// -----------------------------------------------------------------------------

enum class EqnSubMode(val label: String, val cellCount: Int) {
    LINEAR_2X2("2×2 Linear", 6),
    LINEAR_3X3("3×3 Linear", 12),
    QUADRATIC("ax²+bx+c=0", 3),
    CUBIC("ax³+bx²+cx+d=0", 4),
}

sealed interface EqnSolution {
    data class UniqueValues(val entries: List<Pair<String, String>>) : EqnSolution
    data class InfiniteSolutions(val message: String = "Infinite solutions (dependent system)") : EqnSolution
    data class NoSolution(val message: String = "No solution (inconsistent system)") : EqnSolution
    data class Error(val message: String) : EqnSolution
}

object EqnSolver {
    private const val EPS = 1e-10

    fun solveLinear2x2(
        a1: Double, b1: Double, c1: Double,
        a2: Double, b2: Double, c2: Double,
    ): EqnSolution = solveLinearSystem(
        matrix = arrayOf(doubleArrayOf(a1, b1), doubleArrayOf(a2, b2)),
        rhs = doubleArrayOf(c1, c2),
        varNames = listOf("x", "y"),
    )

    fun solveLinear3x3(
        matrix: Array<DoubleArray>,
        rhs: DoubleArray,
    ): EqnSolution = solveLinearSystem(
        matrix = matrix,
        rhs = rhs,
        varNames = listOf("x", "y", "z"),
    )

    /**
     * Solves `A * x = b` via Gaussian elimination with partial pivoting.
     * Classifies unique, infinite, and inconsistent (no-solution) cases cleanly.
     */
    fun solveLinearSystem(
        matrix: Array<DoubleArray>,
        rhs: DoubleArray,
        varNames: List<String>,
    ): EqnSolution {
        val n = rhs.size
        if (matrix.size != n || matrix.any { it.size != n }) {
            return EqnSolution.Error("Invalid matrix dimensions")
        }

        // Build augmented matrix [A | b]
        val aug = Array(n) { r ->
            DoubleArray(n + 1) { c -> if (c < n) matrix[r][c] else rhs[r] }
        }

        var pivotRow = 0
        val pivotCols = IntArray(n) { -1 }

        for (col in 0 until n) {
            if (pivotRow >= n) break
            var maxRow = pivotRow
            var maxVal = abs(aug[pivotRow][col])
            for (r in pivotRow + 1 until n) {
                val v = abs(aug[r][col])
                if (v > maxVal) {
                    maxVal = v
                    maxRow = r
                }
            }
            if (maxVal < EPS) continue

            if (maxRow != pivotRow) {
                val tmp = aug[pivotRow]
                aug[pivotRow] = aug[maxRow]
                aug[maxRow] = tmp
            }

            val pivot = aug[pivotRow][col]
            for (c in col..n) {
                aug[pivotRow][c] /= pivot
            }
            for (r in 0 until n) {
                if (r == pivotRow) continue
                val factor = aug[r][col]
                if (abs(factor) > EPS) {
                    for (c in col..n) {
                        aug[r][c] -= factor * aug[pivotRow][c]
                    }
                }
            }
            pivotCols[pivotRow] = col
            pivotRow++
        }

        val rank = pivotRow
        for (r in rank until n) {
            if (abs(aug[r][n]) > 1e-8) {
                return EqnSolution.NoSolution()
            }
        }
        if (rank < n) {
            return EqnSolution.InfiniteSolutions()
        }

        val entries = (0 until n).map { i ->
            val v = if (abs(aug[i][n]) < EPS) 0.0 else aug[i][n]
            varNames.getOrElse(i) { "x${i + 1}" } to formatSmartNumber(v)
        }
        return EqnSolution.UniqueValues(entries)
    }

    fun solveQuadratic(a: Double, b: Double, c: Double): EqnSolution {
        if (abs(a) < EPS) {
            if (abs(b) < EPS) {
                return if (abs(c) < EPS) EqnSolution.InfiniteSolutions("0 = 0 (all x)")
                else EqnSolution.NoSolution("No solution")
            }
            val x = -c / b
            return EqnSolution.UniqueValues(listOf("x" to formatSmartNumber(x)))
        }
        val disc = b * b - 4.0 * a * c
        return when {
            disc > EPS -> {
                val s = sqrt(disc)
                val x1 = (-b + s) / (2.0 * a)
                val x2 = (-b - s) / (2.0 * a)
                EqnSolution.UniqueValues(
                    listOf(
                        "x₁" to formatSmartNumber(x1),
                        "x₂" to formatSmartNumber(x2),
                    ),
                )
            }
            abs(disc) <= EPS -> {
                val x = -b / (2.0 * a)
                EqnSolution.UniqueValues(listOf("x₁ = x₂" to formatSmartNumber(x)))
            }
            else -> {
                val re = -b / (2.0 * a)
                val im = sqrt(-disc) / (2.0 * abs(a))
                EqnSolution.UniqueValues(
                    listOf(
                        "x₁" to formatComplex(re, im),
                        "x₂" to formatComplex(re, -im),
                    ),
                )
            }
        }
    }

    fun solveCubic(a: Double, b: Double, c: Double, d: Double): EqnSolution {
        if (abs(a) < EPS) return solveQuadratic(b, c, d)

        val b1 = b / a
        val c1 = c / a
        val d1 = d / a

        val shift = b1 / 3.0
        val p = c1 - b1 * b1 / 3.0
        val q = (2.0 * b1 * b1 * b1) / 27.0 - (b1 * c1) / 3.0 + d1

        val halfQ = q / 2.0
        val thirdP = p / 3.0
        val disc = halfQ * halfQ + thirdP * thirdP * thirdP

        return when {
            disc > 1e-11 -> {
                val s = sqrt(disc)
                val u = cbrt(-halfQ + s)
                val v = cbrt(-halfQ - s)
                val t1 = u + v
                val x1 = t1 - shift
                val re = -0.5 * (u + v) - shift
                val im = (sqrt(3.0) / 2.0) * abs(u - v)
                EqnSolution.UniqueValues(
                    listOf(
                        "x₁" to formatSmartNumber(x1),
                        "x₂" to formatComplex(re, im),
                        "x₃" to formatComplex(re, -im),
                    ),
                )
            }
            disc < -1e-11 -> {
                val r = 2.0 * sqrt(-thirdP)
                val cosArg = (-halfQ / sqrt(-(thirdP * thirdP * thirdP))).coerceIn(-1.0, 1.0)
                val theta = acos(cosArg)
                val roots = listOf(
                    r * cos(theta / 3.0) - shift,
                    r * cos((theta + 2.0 * PI) / 3.0) - shift,
                    r * cos((theta + 4.0 * PI) / 3.0) - shift,
                ).sortedDescending()
                EqnSolution.UniqueValues(
                    listOf(
                        "x₁" to formatSmartNumber(roots[0]),
                        "x₂" to formatSmartNumber(roots[1]),
                        "x₃" to formatSmartNumber(roots[2]),
                    ),
                )
            }
            else -> {
                if (abs(p) < EPS && abs(q) < EPS) {
                    val x = -shift
                    EqnSolution.UniqueValues(listOf("x₁ = x₂ = x₃" to formatSmartNumber(x)))
                } else {
                    val u = cbrt(-halfQ)
                    val x1 = 2.0 * u - shift
                    val x2 = -u - shift
                    val sorted = listOf(x1, x2).sortedDescending()
                    EqnSolution.UniqueValues(
                        listOf(
                            "x₁" to formatSmartNumber(sorted[0]),
                            "x₂ = x₃" to formatSmartNumber(sorted[1]),
                        ),
                    )
                }
            }
        }
    }

    internal fun formatSmartNumber(v: Double): String {
        val clean = if (abs(v) < 1e-10) 0.0 else v
        return MathExpressionSanitizer.formatResult(clean) ?: clean.toString()
    }

    internal fun formatComplex(re: Double, im: Double): String {
        val cleanRe = if (abs(re) < 1e-9) 0.0 else re
        val cleanIm = if (abs(im) < 1e-9) 0.0 else im
        if (cleanIm == 0.0) return formatSmartNumber(cleanRe)
        val absImStr = formatSmartNumber(abs(cleanIm)).let { if (it == "1") "" else it }
        val sign = if (cleanIm >= 0.0) "+" else "−"
        return if (cleanRe == 0.0) {
            if (cleanIm < 0.0) "−${absImStr}i" else "${absImStr}i"
        } else {
            "${formatSmartNumber(cleanRe)} $sign ${absImStr}i"
        }
    }
}

// -----------------------------------------------------------------------------
// TABLE Generator
// -----------------------------------------------------------------------------

object TableGenerator {
    private val evalLock = Any()
    const val MAX_ROWS = 200

    init {
        License.iConfirmNonCommercialUse("ArchNote Personal")
    }

    fun generate(
        functionNodes: List<NaturalMathNode>,
        start: Double,
        end: Double,
        step: Double,
        angleMode: MathAngleMode = MathAngleMode.DEG,
    ): Result<List<FunctionTableRow>> {
        if (functionNodes.isEmpty()) return Result.failure(IllegalArgumentException("Enter f(x) first"))
        if (!start.isFinite() || !end.isFinite() || !step.isFinite() || abs(step) < 1e-12) {
            return Result.failure(IllegalArgumentException("Step must be non-zero"))
        }
        val effectiveStep = if (end >= start) abs(step) else -abs(step)
        val exprStr = NaturalMathEditor.toEvaluatorString(functionNodes)
        if (exprStr.isBlank()) return Result.failure(IllegalArgumentException("Enter f(x) first"))

        return synchronized(evalLock) {
            License.iConfirmNonCommercialUse("ArchNote Personal")
            when (angleMode) {
                MathAngleMode.DEG -> mXparser.setDegreesMode()
                MathAngleMode.RAD -> mXparser.setRadiansMode()
            }
            mXparser.setCanonicalRounding(true)

            val xArg = Argument("x", start)
            val expression = Expression(exprStr, xArg)
            if (!expression.checkSyntax()) {
                return@synchronized Result.failure(IllegalArgumentException("Syntax error in f(x)"))
            }

            val rows = ArrayList<FunctionTableRow>()
            var idx = 0
            while (idx < MAX_ROWS) {
                val xVal = start + idx * effectiveStep
                val done = if (effectiveStep > 0.0) xVal > end + 1e-9 else xVal < end - 1e-9
                if (done) break
                val cleanX = if (abs(xVal) < 1e-11) 0.0 else xVal
                xArg.argumentValue = cleanX
                val yVal = expression.calculate()
                val xStr = MathExpressionSanitizer.formatResult(cleanX) ?: cleanX.toString()
                val fxStr = if (yVal.isFinite()) {
                    MathExpressionSanitizer.formatResult(if (abs(yVal) < 1e-11) 0.0 else yVal) ?: "Error"
                } else {
                    "Error"
                }
                rows.add(FunctionTableRow(xText = xStr, fxText = fxStr))
                idx++
            }
            Result.success(rows)
        }
    }
}

// -----------------------------------------------------------------------------
// ClassWiz Unified State & Key Controller (CALC, EQN, TABLE — 100% Zero-IME)
// -----------------------------------------------------------------------------

enum class ClassWizMode(val label: String) {
    CALC("CALC"),
    EQN("EQN"),
    TABLE("TABLE"),
    CONV("CONV"),
}

enum class ShiftState {
    OFF,
    ONCE,
    LATCHED,
}

enum class TableFocus {
    FX,
    START,
    END,
    STEP,
}

data class ClassWizCalcResult(
    val decimalText: String,
    val exactText: String?,
    val numericValue: Double?,
    val isSymbolic: Boolean,
    val errorMessage: String? = null,
) {
    fun displayText(showExact: Boolean): String {
        if (errorMessage != null) return errorMessage
        return if (showExact && exactText != null) exactText else decimalText
    }
}

data class ClassWizHistoryItem(
    val id: Long,
    val expressionNodes: List<NaturalMathNode>,
    val expressionPreview: String,
    val resultText: String,
    val result: ClassWizCalcResult,
)

enum class ClassWizKey {
    // Control row
    SHIFT,
    DEG_RAD,
    LEFT,
    RIGHT,
    S_TO_D,
    HIST,

    // Row 1 scientific & 2D templates (primary / shifted)
    FRAC,
    SQRT,       // shifted -> NTH_ROOT
    SQUARE,     // shifted -> RECIPROCAL
    POWER,      // shifted -> ABS
    INTEGRAL,
    DERIVATIVE,
    ANS,        // shifted -> CONST_E

    // Row 2 scientific (primary / shifted)
    SIN,        // shifted -> ASIN
    COS,        // shifted -> ACOS
    TAN,        // shifted -> ATAN
    LN,         // shifted -> EXP_E
    LOG,        // shifted -> EXP_10
    VAR_X,      // shifted -> CONST_PI
    LPAREN,
    RPAREN,     // shifted -> FACTORIAL

    // Numpad 4x5
    D7, D8, D9, DEL, AC,
    D4, D5, D6, MUL, DIV,
    D1, D2, D3, ADD, SUB,
    D0, DOT, EXP10X, NEG, EQUALS,
}

data class ClassWizState(
    val mode: ClassWizMode = ClassWizMode.CALC,
    val shiftState: ShiftState = ShiftState.OFF,
    val angleMode: MathAngleMode = MathAngleMode.DEG,
    val calcDoc: NaturalMathDocument = NaturalMathDocument(),
    val calcResult: ClassWizCalcResult? = null,
    val showExact: Boolean = true,
    val lastAns: Double? = null,
    val history: List<ClassWizHistoryItem> = emptyList(),
    val showHistory: Boolean = false,
    // EQN state
    val eqnSubMode: EqnSubMode = EqnSubMode.LINEAR_2X2,
    val eqnCells: List<String> = List(EqnSubMode.LINEAR_2X2.cellCount) { "" },
    val eqnFocusedCell: Int = 0,
    val eqnSolution: EqnSolution? = null,
    // TABLE state
    val tableDoc: NaturalMathDocument = NaturalMathDocument(),
    val tableStart: String = "0",
    val tableEnd: String = "5",
    val tableStep: String = "1",
    val tableFocus: TableFocus = TableFocus.FX,
    val tableRows: List<FunctionTableRow> = emptyList(),
    val tableError: String? = null,
    // CONV state (Civil & General Engineering Unit Converter)
    val convCategory: UnitCategory = UnitCategory.STRESS,
    val convFromUnit: EngineeringUnit = EngineeringUnitConverter.KPA,
    val convToUnit: EngineeringUnit = EngineeringUnitConverter.MPA,
    val convInput: String = "250",
) {
    val isShifted: Boolean get() = shiftState != ShiftState.OFF
    val convInputValue: Double? get() = EngineeringUnitConverter.parseInput(convInput)
    val convOutputValue: Double?
        get() = convInputValue?.let { v ->
            runCatching { EngineeringUnitConverter.convert(v, convFromUnit, convToUnit) }.getOrNull()
        }
    val convOutputFormatted: String
        get() = convOutputValue?.let { EngineeringUnitConverter.formatValue(it) } ?: "—"
}

/**
 * Pure-Kotlin state reducer for the Casio fx-991DEX ClassWiz engineering calculator.
 * Drives `CALC`, `EQN`, and `TABLE` from the single built-in custom keypad (zero Android IME).
 */
class ClassWizController(
    private val evaluator: OfflineMathEvaluator = OfflineMathEvaluator(),
) {
    private var nextHistoryId = 1L

    fun setMode(state: ClassWizState, mode: ClassWizMode): ClassWizState =
        state.copy(mode = mode, showHistory = false)

    fun setAngleMode(state: ClassWizState, angleMode: MathAngleMode): ClassWizState =
        state.copy(angleMode = angleMode)

    fun setEqnSubMode(state: ClassWizState, subMode: EqnSubMode): ClassWizState =
        state.copy(
            eqnSubMode = subMode,
            eqnCells = List(subMode.cellCount) { "" },
            eqnFocusedCell = 0,
            eqnSolution = null,
        )

    fun focusEqnCell(state: ClassWizState, index: Int): ClassWizState =
        state.copy(eqnFocusedCell = index.coerceIn(0, (state.eqnCells.size - 1).coerceAtLeast(0)))

    fun focusTableSlot(state: ClassWizState, focus: TableFocus): ClassWizState =
        state.copy(tableFocus = focus)

    fun focusCalcSlot(state: ClassWizState, path: SlotPath, cursorIndex: Int? = null): ClassWizState =
        state.copy(calcDoc = NaturalMathEditor.focusSlot(state.calcDoc, path, cursorIndex))

    fun focusTableFxSlot(state: ClassWizState, path: SlotPath, cursorIndex: Int? = null): ClassWizState =
        state.copy(
            tableFocus = TableFocus.FX,
            tableDoc = NaturalMathEditor.focusSlot(state.tableDoc, path, cursorIndex),
        )

    fun loadHistoryItem(state: ClassWizState, item: ClassWizHistoryItem): ClassWizState =
        state.copy(
            mode = ClassWizMode.CALC,
            calcDoc = NaturalMathDocument(
                root = item.expressionNodes,
                path = SlotPath.ROOT,
                cursorIndex = item.expressionNodes.size,
            ),
            calcResult = item.result,
            showHistory = false,
        )

    fun setConvCategory(state: ClassWizState, category: UnitCategory): ClassWizState {
        val (from, to) = EngineeringUnitConverter.defaultPairFor(category)
        return state.copy(
            convCategory = category,
            convFromUnit = from,
            convToUnit = to,
        )
    }

    fun setConvFromUnit(state: ClassWizState, unit: EngineeringUnit): ClassWizState {
        if (unit.category != state.convCategory) return state
        return state.copy(convFromUnit = unit)
    }

    fun setConvToUnit(state: ClassWizState, unit: EngineeringUnit): ClassWizState {
        if (unit.category != state.convCategory) return state
        return state.copy(convToUnit = unit)
    }

    fun swapConvUnits(state: ClassWizState): ClassWizState =
        state.copy(
            convFromUnit = state.convToUnit,
            convToUnit = state.convFromUnit,
        )

    /**
     * Sends the converted numeric value straight into the active `CALC` expression
     * and switches to `CALC` so the user can keep calculating immediately.
     */
    fun sendConvResultToCalc(state: ClassWizState): ClassWizState {
        val value = state.convOutputValue ?: return state
        val tokens = EngineeringUnitConverter.formatForCalcTokens(value)
        if (tokens.isEmpty()) return state
        var doc = if (state.calcResult != null) NaturalMathEditor.clear() else state.calcDoc
        for (tok in tokens) {
            doc = NaturalMathEditor.insertToken(doc, tok)
        }
        return state.copy(
            mode = ClassWizMode.CALC,
            calcDoc = doc,
            calcResult = null,
            showHistory = false,
        )
    }

    fun onKey(state: ClassWizState, key: ClassWizKey): ClassWizState {
        // Control keys handled globally
        when (key) {
            ClassWizKey.SHIFT -> {
                val next = when (state.shiftState) {
                    ShiftState.OFF -> ShiftState.ONCE
                    ShiftState.ONCE -> ShiftState.LATCHED
                    ShiftState.LATCHED -> ShiftState.OFF
                }
                return state.copy(shiftState = next)
            }
            ClassWizKey.DEG_RAD -> {
                val nextAngle = if (state.angleMode == MathAngleMode.DEG) MathAngleMode.RAD else MathAngleMode.DEG
                return state.copy(angleMode = nextAngle)
            }
            ClassWizKey.S_TO_D -> {
                return state.copy(showExact = !state.showExact)
            }
            ClassWizKey.HIST -> {
                return state.copy(showHistory = !state.showHistory)
            }
            else -> Unit
        }

        val shifted = state.isShifted
        val nextShift = if (state.shiftState == ShiftState.ONCE && isShiftableKey(key)) {
            ShiftState.OFF
        } else {
            state.shiftState
        }

        val updated = when (state.mode) {
            ClassWizMode.CALC -> handleCalcKey(state, key, shifted)
            ClassWizMode.EQN -> handleEqnKey(state, key)
            ClassWizMode.TABLE -> handleTableKey(state, key, shifted)
            ClassWizMode.CONV -> handleConvKey(state, key)
        }
        return updated.copy(shiftState = nextShift)
    }

    private fun isShiftableKey(key: ClassWizKey): Boolean = key in setOf(
        ClassWizKey.SQRT, ClassWizKey.SQUARE, ClassWizKey.POWER,
        ClassWizKey.SIN, ClassWizKey.COS, ClassWizKey.TAN,
        ClassWizKey.LN, ClassWizKey.LOG, ClassWizKey.VAR_X,
        ClassWizKey.ANS, ClassWizKey.RPAREN,
    )

    // -------------------------------------------------------------------------
    // CALC Mode
    // -------------------------------------------------------------------------

    private fun handleCalcKey(state: ClassWizState, key: ClassWizKey, shifted: Boolean): ClassWizState {
        if (key == ClassWizKey.EQUALS) {
            return evaluateCalc(state)
        }
        if (key == ClassWizKey.AC) {
            return state.copy(calcDoc = NaturalMathEditor.clear(), calcResult = null, showHistory = false)
        }
        val nextDoc = applyKeyToDocument(state.calcDoc, key, shifted)
        return state.copy(calcDoc = nextDoc, showHistory = false)
    }

    fun evaluateCalc(state: ClassWizState): ClassWizState {
        if (state.calcDoc.isEmpty) return state
        val result = evaluateNodes(state.calcDoc.root, state.angleMode, state.lastAns)
        val nextAns = if (result.errorMessage == null && result.numericValue != null && result.numericValue.isFinite()) {
            result.numericValue
        } else {
            state.lastAns
        }
        val nextHistory = if (result.errorMessage == null) {
            val item = ClassWizHistoryItem(
                id = nextHistoryId++,
                expressionNodes = state.calcDoc.root,
                expressionPreview = NaturalMathEditor.toPrettyString(state.calcDoc.root),
                resultText = result.displayText(state.showExact),
                result = result,
            )
            (listOf(item) + state.history).take(15)
        } else {
            state.history
        }
        return state.copy(
            calcResult = result,
            lastAns = nextAns,
            history = nextHistory,
            showHistory = false,
        )
    }

    fun evaluateNodes(
        nodes: List<NaturalMathNode>,
        angleMode: MathAngleMode,
        lastAns: Double? = null,
    ): ClassWizCalcResult {
        val exprStr = NaturalMathEditor.toEvaluatorString(nodes, lastAns).trim()
        if (exprStr.isEmpty()) {
            return ClassWizCalcResult("", null, null, false, "Empty expression")
        }

        // 1. Try symbolic calculus first (handles d/dx, der, indefinite ∫)
        SymbolicCalculusEngine.trySolve(exprStr)?.let { sym ->
            val prettySym = formatPrettySuperscripts(sym.formattedResult)
            val numVal = sym.numericValue
            val exact = if (numVal != null) {
                ExactFractionConverter.toExactFraction(numVal)?.format()
            } else {
                prettySym
            }
            return ClassWizCalcResult(
                decimalText = if (numVal != null) MathExpressionSanitizer.formatResult(numVal) ?: prettySym else prettySym,
                exactText = exact,
                numericValue = numVal,
                isSymbolic = numVal == null,
            )
        }

        // 2. Numeric evaluation via OfflineMathEvaluator (mXparser)
        val eval = evaluator.evaluate(
            rawExpression = exprStr,
            angleMode = angleMode,
            requireOperator = false,
        )
        if (eval == null || (!eval.isSymbolic && !eval.value.isFinite())) {
            return ClassWizCalcResult("", null, null, false, "Syntax / Math Error")
        }

        val cleanValue = if (abs(eval.value) < 1e-12) 0.0 else eval.value
        val decText = MathExpressionSanitizer.formatResult(cleanValue) ?: eval.formattedResult
        val exactFrac = ExactFractionConverter.toExactFraction(cleanValue)?.format()
        return ClassWizCalcResult(
            decimalText = decText,
            exactText = exactFrac,
            numericValue = cleanValue,
            isSymbolic = eval.isSymbolic,
        )
    }

    // -------------------------------------------------------------------------
    // EQN Mode (Zero-IME Keypad-Driven Coefficient Grid)
    // -------------------------------------------------------------------------

    private fun handleEqnKey(state: ClassWizState, key: ClassWizKey): ClassWizState {
        val idx = state.eqnFocusedCell.coerceIn(0, (state.eqnCells.size - 1).coerceAtLeast(0))
        val cur = state.eqnCells.getOrElse(idx) { "" }

        fun setCell(value: String): ClassWizState {
            val nextCells = state.eqnCells.toMutableList().apply { this[idx] = value }
            return state.copy(eqnCells = nextCells)
        }

        return when (key) {
            ClassWizKey.LEFT -> state.copy(
                eqnFocusedCell = if (idx > 0) idx - 1 else state.eqnCells.lastIndex,
            )
            ClassWizKey.RIGHT -> {
                if (idx < state.eqnCells.lastIndex) {
                    state.copy(eqnFocusedCell = idx + 1)
                } else {
                    solveEqn(state)
                }
            }
            ClassWizKey.EQUALS -> {
                if (idx < state.eqnCells.lastIndex) {
                    val filled = if (cur.isBlank()) setCell("0") else state
                    filled.copy(eqnFocusedCell = idx + 1)
                } else {
                    val filled = if (cur.isBlank()) setCell("0") else state
                    solveEqn(filled)
                }
            }
            ClassWizKey.AC -> setEqnSubMode(state, state.eqnSubMode)
            ClassWizKey.DEL -> setCell(if (cur.isNotEmpty()) cur.dropLast(1) else "")
            ClassWizKey.D0 -> setCell(cur + "0")
            ClassWizKey.D1 -> setCell(cur + "1")
            ClassWizKey.D2 -> setCell(cur + "2")
            ClassWizKey.D3 -> setCell(cur + "3")
            ClassWizKey.D4 -> setCell(cur + "4")
            ClassWizKey.D5 -> setCell(cur + "5")
            ClassWizKey.D6 -> setCell(cur + "6")
            ClassWizKey.D7 -> setCell(cur + "7")
            ClassWizKey.D8 -> setCell(cur + "8")
            ClassWizKey.D9 -> setCell(cur + "9")
            ClassWizKey.DOT -> if ('.' !in cur) setCell(cur + ".") else state
            ClassWizKey.FRAC, ClassWizKey.DIV -> if ('/' !in cur && cur.isNotEmpty()) setCell("$cur/") else state
            ClassWizKey.SUB, ClassWizKey.NEG -> {
                val toggled = if (cur.startsWith("-")) cur.drop(1) else "-$cur"
                setCell(toggled)
            }
            else -> state
        }
    }

    fun solveEqn(state: ClassWizState): ClassWizState {
        val parsed = state.eqnCells.map { raw -> parseNumericSlot(raw, state.angleMode) }
        if (parsed.any { it == null }) {
            return state.copy(eqnSolution = EqnSolution.Error("Invalid coefficient"))
        }
        val v = parsed.map { it!! }
        val sol = when (state.eqnSubMode) {
            EqnSubMode.LINEAR_2X2 -> EqnSolver.solveLinear2x2(v[0], v[1], v[2], v[3], v[4], v[5])
            EqnSubMode.LINEAR_3X3 -> EqnSolver.solveLinear3x3(
                matrix = arrayOf(
                    doubleArrayOf(v[0], v[1], v[2]),
                    doubleArrayOf(v[4], v[5], v[6]),
                    doubleArrayOf(v[8], v[9], v[10]),
                ),
                rhs = doubleArrayOf(v[3], v[7], v[11]),
            )
            EqnSubMode.QUADRATIC -> EqnSolver.solveQuadratic(v[0], v[1], v[2])
            EqnSubMode.CUBIC -> EqnSolver.solveCubic(v[0], v[1], v[2], v[3])
        }
        return state.copy(eqnSolution = sol)
    }

    // -------------------------------------------------------------------------
    // TABLE Mode (f(x) + Start/End/Step — Zero-IME)
    // -------------------------------------------------------------------------

    private fun handleTableKey(state: ClassWizState, key: ClassWizKey, shifted: Boolean): ClassWizState {
        if (state.tableFocus == TableFocus.FX) {
            if (key == ClassWizKey.EQUALS) {
                return generateTable(state)
            }
            if (key == ClassWizKey.AC) {
                return state.copy(tableDoc = NaturalMathEditor.clear(), tableRows = emptyList(), tableError = null)
            }
            return state.copy(tableDoc = applyKeyToDocument(state.tableDoc, key, shifted))
        }

        val cur = when (state.tableFocus) {
            TableFocus.START -> state.tableStart
            TableFocus.END -> state.tableEnd
            TableFocus.STEP -> state.tableStep
            TableFocus.FX -> ""
        }

        fun setSlot(value: String): ClassWizState = when (state.tableFocus) {
            TableFocus.START -> state.copy(tableStart = value)
            TableFocus.END -> state.copy(tableEnd = value)
            TableFocus.STEP -> state.copy(tableStep = value)
            TableFocus.FX -> state
        }

        return when (key) {
            ClassWizKey.LEFT -> {
                val prev = when (state.tableFocus) {
                    TableFocus.START -> TableFocus.FX
                    TableFocus.END -> TableFocus.START
                    TableFocus.STEP -> TableFocus.END
                    TableFocus.FX -> TableFocus.FX
                }
                state.copy(tableFocus = prev)
            }
            ClassWizKey.RIGHT -> {
                val next = when (state.tableFocus) {
                    TableFocus.START -> TableFocus.END
                    TableFocus.END -> TableFocus.STEP
                    TableFocus.STEP -> TableFocus.STEP
                    TableFocus.FX -> TableFocus.START
                }
                state.copy(tableFocus = next)
            }
            ClassWizKey.EQUALS -> when (state.tableFocus) {
                TableFocus.START -> state.copy(tableFocus = TableFocus.END)
                TableFocus.END -> state.copy(tableFocus = TableFocus.STEP)
                TableFocus.STEP -> generateTable(state)
                TableFocus.FX -> generateTable(state)
            }
            ClassWizKey.AC -> setSlot("")
            ClassWizKey.DEL -> setSlot(if (cur.isNotEmpty()) cur.dropLast(1) else "")
            ClassWizKey.D0 -> setSlot(cur + "0")
            ClassWizKey.D1 -> setSlot(cur + "1")
            ClassWizKey.D2 -> setSlot(cur + "2")
            ClassWizKey.D3 -> setSlot(cur + "3")
            ClassWizKey.D4 -> setSlot(cur + "4")
            ClassWizKey.D5 -> setSlot(cur + "5")
            ClassWizKey.D6 -> setSlot(cur + "6")
            ClassWizKey.D7 -> setSlot(cur + "7")
            ClassWizKey.D8 -> setSlot(cur + "8")
            ClassWizKey.D9 -> setSlot(cur + "9")
            ClassWizKey.DOT -> if ('.' !in cur) setSlot(cur + ".") else state
            ClassWizKey.SUB, ClassWizKey.NEG -> {
                val toggled = if (cur.startsWith("-")) cur.drop(1) else "-$cur"
                setSlot(toggled)
            }
            else -> state
        }
    }

    fun generateTable(state: ClassWizState): ClassWizState {
        val start = parseNumericSlot(state.tableStart, state.angleMode)
            ?: return state.copy(tableError = "Invalid Start")
        val end = parseNumericSlot(state.tableEnd, state.angleMode)
            ?: return state.copy(tableError = "Invalid End")
        val step = parseNumericSlot(state.tableStep, state.angleMode)
            ?: return state.copy(tableError = "Invalid Step")

        val res = TableGenerator.generate(
            functionNodes = state.tableDoc.root,
            start = start,
            end = end,
            step = step,
            angleMode = state.angleMode,
        )
        return res.fold(
            onSuccess = { rows -> state.copy(tableRows = rows, tableError = null) },
            onFailure = { err -> state.copy(tableRows = emptyList(), tableError = err.message ?: "Table Error") },
        )
    }

    // -------------------------------------------------------------------------
    // CONV Mode (Zero-IME Numpad-Driven Civil & Engineering Unit Converter)
    // -------------------------------------------------------------------------

    private fun handleConvKey(state: ClassWizState, key: ClassWizKey): ClassWizState {
        val cur = state.convInput
        fun setInput(value: String) = state.copy(convInput = value)

        return when (key) {
            ClassWizKey.AC -> setInput("")
            ClassWizKey.DEL -> {
                val next = when {
                    cur.endsWith("×10^") -> cur.dropLast(4)
                    cur.isNotEmpty() -> cur.dropLast(1)
                    else -> ""
                }
                setInput(next)
            }
            ClassWizKey.D0 -> setInput(cur + "0")
            ClassWizKey.D1 -> setInput(cur + "1")
            ClassWizKey.D2 -> setInput(cur + "2")
            ClassWizKey.D3 -> setInput(cur + "3")
            ClassWizKey.D4 -> setInput(cur + "4")
            ClassWizKey.D5 -> setInput(cur + "5")
            ClassWizKey.D6 -> setInput(cur + "6")
            ClassWizKey.D7 -> setInput(cur + "7")
            ClassWizKey.D8 -> setInput(cur + "8")
            ClassWizKey.D9 -> setInput(cur + "9")
            ClassWizKey.DOT -> {
                if ("×10^" in cur || '.' in cur) state
                else setInput(if (cur.isEmpty() || cur == "-") "${cur}0." else "$cur.")
            }
            ClassWizKey.EXP10X -> {
                if ("×10^" in cur) state
                else setInput(if (cur.isEmpty() || cur == "-") "${cur}1×10^" else "${cur}×10^")
            }
            ClassWizKey.NEG, ClassWizKey.SUB -> {
                val expIdx = cur.indexOf("×10^")
                if (expIdx >= 0) {
                    val prefix = cur.substring(0, expIdx + 4)
                    val expPart = cur.substring(expIdx + 4)
                    val toggledExp = if (expPart.startsWith("-")) expPart.drop(1) else "-$expPart"
                    setInput(prefix + toggledExp)
                } else {
                    val toggled = if (cur.startsWith("-")) cur.drop(1) else "-$cur"
                    setInput(toggled)
                }
            }
            else -> state
        }
    }

    // -------------------------------------------------------------------------
    // Smart Payload Builders for "+ Insert 2D" & "+ Result"
    // -------------------------------------------------------------------------

    fun buildInsert2DPayload(state: ClassWizState): MathFormulaCardPayload? {
        return when (state.mode) {
            ClassWizMode.CALC -> {
                val res = state.calcResult ?: return null
                if (res.errorMessage != null || state.calcDoc.isEmpty) return null
                MathFormulaCardPayload.Calculation(
                    expression = state.calcDoc.root,
                    resultText = res.displayText(state.showExact),
                )
            }
            ClassWizMode.EQN -> {
                val sol = state.eqnSolution ?: return null
                val solLines = when (sol) {
                    is EqnSolution.UniqueValues -> sol.entries.map { (k, v) -> "$k = $v" }
                    is EqnSolution.InfiniteSolutions -> listOf(sol.message)
                    is EqnSolution.NoSolution -> listOf(sol.message)
                    is EqnSolution.Error -> return null
                }
                val eqLines = formatEqnSummaryLines(state.eqnSubMode, state.eqnCells)
                MathFormulaCardPayload.EquationSystem(
                    title = state.eqnSubMode.label,
                    equationLines = eqLines,
                    solutionLines = solLines,
                )
            }
            ClassWizMode.TABLE -> {
                if (state.tableDoc.isEmpty || state.tableRows.isEmpty()) return null
                MathFormulaCardPayload.FunctionTable(
                    functionExpr = state.tableDoc.root,
                    rows = state.tableRows.take(12),
                )
            }
            ClassWizMode.CONV -> {
                val inputVal = state.convInputValue ?: return null
                val outputVal = state.convOutputValue ?: return null
                val lhs = "${EngineeringUnitConverter.formatValue(inputVal)} ${state.convFromUnit.symbol}"
                val rhs = "${EngineeringUnitConverter.formatValue(outputVal)} ${state.convToUnit.symbol}"
                MathFormulaCardPayload.Calculation(
                    expression = listOf(NaturalMathNode.Token(lhs)),
                    resultText = rhs,
                )
            }
        }
    }

    fun buildQuickResultText(state: ClassWizState): String? {
        return when (state.mode) {
            ClassWizMode.CALC -> {
                val res = state.calcResult ?: return null
                if (res.errorMessage != null) null else res.displayText(state.showExact)
            }
            ClassWizMode.EQN -> {
                val sol = state.eqnSolution as? EqnSolution.UniqueValues ?: return null
                sol.entries.joinToString(", ") { (k, v) -> "$k = $v" }
            }
            ClassWizMode.TABLE -> {
                if (state.tableRows.isEmpty()) null
                else state.tableRows.take(5).joinToString("; ") { "(${it.xText}, ${it.fxText})" }
            }
            ClassWizMode.CONV -> {
                val outputVal = state.convOutputValue ?: return null
                "${EngineeringUnitConverter.formatValue(outputVal)} ${state.convToUnit.symbol}"
            }
        }
    }

    // -------------------------------------------------------------------------
    // Shared Document Key Application
    // -------------------------------------------------------------------------

    private fun applyKeyToDocument(
        doc: NaturalMathDocument,
        key: ClassWizKey,
        shifted: Boolean,
    ): NaturalMathDocument = when (key) {
        ClassWizKey.LEFT -> NaturalMathEditor.moveLeft(doc)
        ClassWizKey.RIGHT -> NaturalMathEditor.moveRight(doc)
        ClassWizKey.DEL -> NaturalMathEditor.backspace(doc)
        ClassWizKey.FRAC -> NaturalMathEditor.insertFraction(doc)
        ClassWizKey.SQRT -> if (shifted) NaturalMathEditor.insertNthRoot(doc) else NaturalMathEditor.insertSqrt(doc)
        ClassWizKey.SQUARE -> if (shifted) {
            NaturalMathEditor.insertFixedExponent(doc, listOf("−", "1"))
        } else {
            NaturalMathEditor.insertFixedExponent(doc, listOf("2"))
        }
        ClassWizKey.POWER -> if (shifted) NaturalMathEditor.insertAbs(doc) else NaturalMathEditor.insertPower(doc)
        ClassWizKey.INTEGRAL -> NaturalMathEditor.insertIntegral(doc)
        ClassWizKey.DERIVATIVE -> NaturalMathEditor.insertDerivative(doc)
        ClassWizKey.ANS -> NaturalMathEditor.insertToken(doc, if (shifted) "e" else "Ans")
        ClassWizKey.SIN -> NaturalMathEditor.insertToken(doc, if (shifted) "sin⁻¹(" else "sin(")
        ClassWizKey.COS -> NaturalMathEditor.insertToken(doc, if (shifted) "cos⁻¹(" else "cos(")
        ClassWizKey.TAN -> NaturalMathEditor.insertToken(doc, if (shifted) "tan⁻¹(" else "tan(")
        ClassWizKey.LN -> if (shifted) NaturalMathEditor.insertBaseWithOpenExponent(doc, "e") else NaturalMathEditor.insertToken(doc, "ln(")
        ClassWizKey.LOG -> if (shifted) NaturalMathEditor.insertBaseWithOpenExponent(doc, "10") else NaturalMathEditor.insertToken(doc, "log(")
        ClassWizKey.VAR_X -> NaturalMathEditor.insertToken(doc, if (shifted) "π" else "x")
        ClassWizKey.LPAREN -> NaturalMathEditor.insertToken(doc, "(")
        ClassWizKey.RPAREN -> NaturalMathEditor.insertToken(doc, if (shifted) "!" else ")")
        ClassWizKey.D0 -> NaturalMathEditor.insertToken(doc, "0")
        ClassWizKey.D1 -> NaturalMathEditor.insertToken(doc, "1")
        ClassWizKey.D2 -> NaturalMathEditor.insertToken(doc, "2")
        ClassWizKey.D3 -> NaturalMathEditor.insertToken(doc, "3")
        ClassWizKey.D4 -> NaturalMathEditor.insertToken(doc, "4")
        ClassWizKey.D5 -> NaturalMathEditor.insertToken(doc, "5")
        ClassWizKey.D6 -> NaturalMathEditor.insertToken(doc, "6")
        ClassWizKey.D7 -> NaturalMathEditor.insertToken(doc, "7")
        ClassWizKey.D8 -> NaturalMathEditor.insertToken(doc, "8")
        ClassWizKey.D9 -> NaturalMathEditor.insertToken(doc, "9")
        ClassWizKey.DOT -> NaturalMathEditor.insertToken(doc, ".")
        ClassWizKey.ADD -> NaturalMathEditor.insertToken(doc, "+")
        ClassWizKey.SUB -> NaturalMathEditor.insertToken(doc, "−")
        ClassWizKey.MUL -> NaturalMathEditor.insertToken(doc, "×")
        ClassWizKey.DIV -> NaturalMathEditor.insertToken(doc, "÷")
        ClassWizKey.EXP10X -> NaturalMathEditor.insertToken(doc, "×10^")
        ClassWizKey.NEG -> NaturalMathEditor.insertToken(doc, "−")
        else -> doc
    }

    private fun parseNumericSlot(raw: String, angleMode: MathAngleMode): Double? {
        val trimmed = raw.trim().replace('−', '-')
        if (trimmed.isEmpty()) return 0.0
        trimmed.toDoubleOrNull()?.let { return it }
        val eval = evaluator.evaluate(trimmed, angleMode, requireOperator = false)
        return eval?.value?.takeIf { it.isFinite() }
    }

    private fun formatEqnSummaryLines(subMode: EqnSubMode, cells: List<String>): List<String> {
        fun c(i: Int) = cells.getOrElse(i) { "0" }.ifBlank { "0" }
        return when (subMode) {
            EqnSubMode.LINEAR_2X2 -> listOf(
                "${c(0)}x + ${c(1)}y = ${c(2)}",
                "${c(3)}x + ${c(4)}y = ${c(5)}",
            )
            EqnSubMode.LINEAR_3X3 -> listOf(
                "${c(0)}x + ${c(1)}y + ${c(2)}z = ${c(3)}",
                "${c(4)}x + ${c(5)}y + ${c(6)}z = ${c(7)}",
                "${c(8)}x + ${c(9)}y + ${c(10)}z = ${c(11)}",
            )
            EqnSubMode.QUADRATIC -> listOf("${c(0)}x² + ${c(1)}x + ${c(2)} = 0")
            EqnSubMode.CUBIC -> listOf("${c(0)}x³ + ${c(1)}x² + ${c(2)}x + ${c(3)} = 0")
        }
    }

    companion object {
        fun formatPrettySuperscripts(raw: String): String {
            val regex = Regex("\\^(\\(?-?\\d+\\)?)")
            return regex.replace(raw) { m ->
                val inner = m.groupValues[1].removePrefix("(").removeSuffix(")")
                NaturalMathEditor.toSuperscript(inner)
            }
        }
    }
}
