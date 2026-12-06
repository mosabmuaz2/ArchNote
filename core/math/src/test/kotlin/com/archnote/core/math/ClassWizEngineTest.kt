package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.MathFormulaCardCodec
import com.archnote.core.model.MathFormulaCardPayload
import com.archnote.core.model.NaturalMathNode
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ClassWizEngineTest {

    private val controller = ClassWizController(OfflineMathEvaluator())

    private fun pressKeys(initial: ClassWizState, vararg keys: ClassWizKey): ClassWizState {
        var s = initial
        for (k in keys) {
            s = controller.onKey(s, k)
        }
        return s
    }

    @Test
    fun shiftSingleTapAutoUnshiftsAndDoubleTapLatches() {
        var s = ClassWizState()
        assertThat(s.shiftState).isEqualTo(ShiftState.OFF)

        // Single tap -> ONCE
        s = controller.onKey(s, ClassWizKey.SHIFT)
        assertThat(s.shiftState).isEqualTo(ShiftState.ONCE)

        // Pressing shifted VAR_X inserts π and auto-unshifts
        s = controller.onKey(s, ClassWizKey.VAR_X)
        assertThat(s.shiftState).isEqualTo(ShiftState.OFF)
        assertThat(s.calcDoc.root).containsExactly(NaturalMathNode.Token("π"))

        // Double tap -> LATCHED, stays latched after shifted function
        s = pressKeys(s, ClassWizKey.AC, ClassWizKey.SHIFT, ClassWizKey.SHIFT)
        assertThat(s.shiftState).isEqualTo(ShiftState.LATCHED)
        s = controller.onKey(s, ClassWizKey.VAR_X)
        assertThat(s.shiftState).isEqualTo(ShiftState.LATCHED)
        assertThat(s.calcDoc.root).containsExactly(NaturalMathNode.Token("π"))

        // Third tap turns SHIFT OFF
        s = controller.onKey(s, ClassWizKey.SHIFT)
        assertThat(s.shiftState).isEqualTo(ShiftState.OFF)
    }

    @Test
    fun nestedFractionAndSlotNavigationWithDelAndAc() {
        // Build 1 / (1 + 1/2) = 2/3
        val s = pressKeys(
            ClassWizState(),
            ClassWizKey.D1,
            ClassWizKey.FRAC,     // lifts 1 into numerator, cursor in denominator
            ClassWizKey.D1,
            ClassWizKey.ADD,
            ClassWizKey.D1,
            ClassWizKey.FRAC,     // nested 1/2 inside denominator
            ClassWizKey.D2,
            ClassWizKey.RIGHT,    // exit nested fraction
            ClassWizKey.RIGHT,    // exit outer fraction
            ClassWizKey.EQUALS,
        )
        val res = s.calcResult!!
        assertThat(res.errorMessage).isNull()
        assertThat(res.numericValue).isWithin(1e-6).of(2.0 / 3.0)
        assertThat(res.exactText).isEqualTo("2/3")

        // DEL enters/edits and AC clears
        val afterDel = pressKeys(s, ClassWizKey.DEL, ClassWizKey.DEL)
        assertThat(afterDel.calcDoc.isEmpty).isFalse()
        val afterAc = controller.onKey(afterDel, ClassWizKey.AC)
        assertThat(afterAc.calcDoc.isEmpty).isTrue()
        assertThat(afterAc.calcResult).isNull()
    }

    @Test
    fun sqrtOfThreeSquaredPlusFourSquaredEqualsFive() {
        val s = pressKeys(
            ClassWizState(),
            ClassWizKey.SQRT,
            ClassWizKey.D3,
            ClassWizKey.SQUARE,
            ClassWizKey.ADD,
            ClassWizKey.D4,
            ClassWizKey.SQUARE,
            ClassWizKey.EQUALS,
        )
        assertThat(s.calcResult?.errorMessage).isNull()
        assertThat(s.calcResult?.decimalText).isEqualTo("5")
        assertThat(s.calcResult?.numericValue).isWithin(1e-9).of(5.0)
    }

    @Test
    fun symbolicDerivativeBlankEvalSlotAndNumericDerivativeFilledEvalSlot() {
        // Symbolic: d/dx(x³ + 2x²) -> 3x² + 4x
        val symState = pressKeys(
            ClassWizState(),
            ClassWizKey.DERIVATIVE,
            ClassWizKey.VAR_X,
            ClassWizKey.POWER,
            ClassWizKey.D3,
            ClassWizKey.RIGHT,
            ClassWizKey.ADD,
            ClassWizKey.D2,
            ClassWizKey.VAR_X,
            ClassWizKey.SQUARE,
            ClassWizKey.EQUALS,
        )
        assertThat(symState.calcResult?.errorMessage).isNull()
        assertThat(symState.calcResult?.isSymbolic).isTrue()
        assertThat(symState.calcResult?.displayText(showExact = true)).isEqualTo("3x² + 4x")

        // Numeric: d/dx(x³)|_{x=2} -> 12
        val numState = pressKeys(
            ClassWizState(),
            ClassWizKey.DERIVATIVE,
            ClassWizKey.VAR_X,
            ClassWizKey.POWER,
            ClassWizKey.D3,
            ClassWizKey.RIGHT, // exit exponent
            ClassWizKey.RIGHT, // jump from DERIV_EXPR -> DERIV_EVAL_AT
            ClassWizKey.D2,
            ClassWizKey.EQUALS,
        )
        assertThat(numState.calcResult?.errorMessage).isNull()
        assertThat(numState.calcResult?.decimalText).isEqualTo("12")
    }

    @Test
    fun indefiniteIntegralSymbolicAndDefiniteIntegralNumeric() {
        // Indefinite: ∫ 3x² dx -> x³ + C
        val indef = pressKeys(
            ClassWizState(),
            ClassWizKey.INTEGRAL,
            ClassWizKey.D3,
            ClassWizKey.VAR_X,
            ClassWizKey.SQUARE,
            ClassWizKey.EQUALS,
        )
        assertThat(indef.calcResult?.errorMessage).isNull()
        assertThat(indef.calcResult?.isSymbolic).isTrue()
        assertThat(indef.calcResult?.displayText(showExact = true)).isEqualTo("x³ + C")

        // Definite: ∫_0^3 x² dx -> 9
        // After pressing INTEGRAL, cursor is in INTEG_BODY; ◀ twice moves to INTEG_LOWER!
        val def = pressKeys(
            ClassWizState(),
            ClassWizKey.INTEGRAL,
            ClassWizKey.LEFT,  // INTEG_UPPER
            ClassWizKey.LEFT,  // INTEG_LOWER
            ClassWizKey.D0,
            ClassWizKey.RIGHT, // INTEG_UPPER
            ClassWizKey.D3,
            ClassWizKey.RIGHT, // INTEG_BODY
            ClassWizKey.VAR_X,
            ClassWizKey.SQUARE,
            ClassWizKey.EQUALS,
        )
        assertThat(def.calcResult?.errorMessage).isNull()
        assertThat(def.calcResult?.numericValue).isWithin(1e-4).of(9.0)
        assertThat(def.calcResult?.decimalText).isEqualTo("9")
    }

    @Test
    fun sToDExactFractionConversionAndToggle() {
        assertThat(ExactFractionConverter.toExactFraction(0.75)?.format()).isEqualTo("3/4")
        assertThat(ExactFractionConverter.toExactFraction(1.0 / 3.0)?.format()).isEqualTo("1/3")
        assertThat(ExactFractionConverter.toExactFraction(-1.25)?.format()).isEqualTo("-5/4")
        assertThat(ExactFractionConverter.toExactFraction(5.0)).isNull()

        // 3 ÷ 4 = -> exact 3/4, S⇔D toggles to 0.75
        var s = pressKeys(
            ClassWizState(showExact = true),
            ClassWizKey.D3,
            ClassWizKey.DIV,
            ClassWizKey.D4,
            ClassWizKey.EQUALS,
        )
        assertThat(s.calcResult?.displayText(s.showExact)).isEqualTo("3/4")

        s = controller.onKey(s, ClassWizKey.S_TO_D)
        assertThat(s.showExact).isFalse()
        assertThat(s.calcResult?.displayText(s.showExact)).isEqualTo("0.75")
    }

    @Test
    fun eqnLinear2x2And3x3AndSingularGuardsAndEqualsAutoAdvance() {
        // 2x + y = 5, x - y = 1 -> x = 2, y = 1 via keypad '=' auto-advance
        var s = controller.setMode(ClassWizState(), ClassWizMode.EQN)
        s = pressKeys(
            s,
            ClassWizKey.D2, ClassWizKey.EQUALS,            // a1 = 2 -> focus b1
            ClassWizKey.D1, ClassWizKey.EQUALS,            // b1 = 1 -> focus c1
            ClassWizKey.D5, ClassWizKey.EQUALS,            // c1 = 5 -> focus a2
            ClassWizKey.D1, ClassWizKey.EQUALS,            // a2 = 1 -> focus b2
            ClassWizKey.NEG, ClassWizKey.D1, ClassWizKey.EQUALS, // b2 = -1 -> focus c2
            ClassWizKey.D1, ClassWizKey.EQUALS,            // c2 = 1 -> auto-solve!
        )
        val sol2 = s.eqnSolution as? EqnSolution.UniqueValues
        assertThat(sol2).isNotNull()
        assertThat(sol2!!.entries).containsExactly("x" to "2", "y" to "1").inOrder()

        // 3x3 system: x + y + z = 6, 2x - y + z = 3, x + 2y - z = 2 -> x=1, y=2, z=3
        val sol3 = EqnSolver.solveLinear3x3(
            matrix = arrayOf(
                doubleArrayOf(1.0, 1.0, 1.0),
                doubleArrayOf(2.0, -1.0, 1.0),
                doubleArrayOf(1.0, 2.0, -1.0),
            ),
            rhs = doubleArrayOf(6.0, 3.0, 2.0),
        ) as? EqnSolution.UniqueValues
        assertThat(sol3).isNotNull()
        assertThat(sol3!!.entries).containsExactly("x" to "1", "y" to "2", "z" to "3").inOrder()

        // Singular inconsistent (no solution)
        val noSol = EqnSolver.solveLinear2x2(1.0, 1.0, 2.0, 2.0, 2.0, 5.0)
        assertThat(noSol).isInstanceOf(EqnSolution.NoSolution::class.java)

        // Singular dependent (infinite solutions)
        val infSol = EqnSolver.solveLinear2x2(1.0, 1.0, 2.0, 2.0, 2.0, 4.0)
        assertThat(infSol).isInstanceOf(EqnSolution.InfiniteSolutions::class.java)
    }

    @Test
    fun eqnQuadraticAndCubicRealAndComplexRoots() {
        // x² - 5x + 6 = 0 -> x₁ = 3, x₂ = 2
        val qReal = EqnSolver.solveQuadratic(1.0, -5.0, 6.0) as EqnSolution.UniqueValues
        assertThat(qReal.entries).containsExactly("x₁" to "3", "x₂" to "2").inOrder()

        // x² + 2x + 5 = 0 -> -1 ± 2i
        val qComplex = EqnSolver.solveQuadratic(1.0, 2.0, 5.0) as EqnSolution.UniqueValues
        assertThat(qComplex.entries[0].second).contains("i")
        assertThat(qComplex.entries[1].second).contains("i")

        // (x - 1)(x - 2)(x - 3) = x³ - 6x² + 11x - 6 = 0 -> 3, 2, 1
        val cReal = EqnSolver.solveCubic(1.0, -6.0, 11.0, -6.0) as EqnSolution.UniqueValues
        assertThat(cReal.entries).containsExactly("x₁" to "3", "x₂" to "2", "x₃" to "1").inOrder()

        // x³ - 1 = 0 -> 1 and -0.5 ± 0.866i
        val cComplex = EqnSolver.solveCubic(1.0, 0.0, 0.0, -1.0) as EqnSolution.UniqueValues
        assertThat(cComplex.entries[0].second).isEqualTo("1")
        assertThat(cComplex.entries[1].second).contains("i")
        assertThat(cComplex.entries[2].second).contains("i")
    }

    @Test
    fun tableGeneratesFxAcrossStartEndStep() {
        var s = controller.setMode(ClassWizState(), ClassWizMode.TABLE)
        // Enter f(x) = x² + 1
        s = pressKeys(s, ClassWizKey.VAR_X, ClassWizKey.SQUARE, ClassWizKey.ADD, ClassWizKey.D1)
        // Set Start = 0, End = 3, Step = 1 via keypad
        s = controller.focusTableSlot(s, TableFocus.START)
        s = pressKeys(s, ClassWizKey.AC, ClassWizKey.D0, ClassWizKey.EQUALS) // -> END
        s = pressKeys(s, ClassWizKey.AC, ClassWizKey.D3, ClassWizKey.EQUALS) // -> STEP
        s = pressKeys(s, ClassWizKey.AC, ClassWizKey.D1, ClassWizKey.EQUALS) // -> Generate!

        assertThat(s.tableError).isNull()
        assertThat(s.tableRows.map { it.xText to it.fxText }).containsExactly(
            "0" to "1",
            "1" to "2",
            "2" to "5",
            "3" to "10",
        ).inOrder()
    }

    @Test
    fun mathFormulaCardPayloadRoundTripsJsonCleanly() {
        val calc = pressKeys(
            ClassWizState(),
            ClassWizKey.D3,
            ClassWizKey.FRAC,
            ClassWizKey.D4,
            ClassWizKey.EQUALS,
        )
        val payload = controller.buildInsert2DPayload(calc)
        assertThat(payload).isInstanceOf(MathFormulaCardPayload.Calculation::class.java)
        val encoded = MathFormulaCardCodec.encode(payload!!)
        val decoded = MathFormulaCardCodec.decode(encoded)
        assertThat(decoded).isEqualTo(payload)
    }
}
