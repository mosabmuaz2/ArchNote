package com.archnote.core.math

import com.archnote.core.model.MathFormulaCardPayload
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.math.PI

/**
 * JVM unit tests covering all 18 strictly separated engineering unit categories,
 * swap symmetry, automatic scientific notation, and ClassWiz `CONV` controller flows.
 */
class EngineeringUnitConverterTest {

    @Test
    fun all18CategoriesArePresentAndStrictlySeparated() {
        assertThat(UnitCategory.entries).hasSize(18)
        for (cat in UnitCategory.entries) {
            val units = EngineeringUnitConverter.unitsFor(cat)
            assertThat(units.size).isAtLeast(3)
            for (u in units) {
                assertThat(u.category).isEqualTo(cat)
            }
            val (defFrom, defTo) = EngineeringUnitConverter.defaultPairFor(cat)
            assertThat(defFrom.category).isEqualTo(cat)
            assertThat(defTo.category).isEqualTo(cat)
        }

        // Cross-domain conversion must fail loudly
        assertThrows(IllegalArgumentException::class.java) {
            EngineeringUnitConverter.convert(10.0, EngineeringUnitConverter.KN, EngineeringUnitConverter.MPA)
        }
    }

    @Test
    fun keyCivilAndGeneralEngineeringConversionsAreAccurate() {
        // 1. Length
        assertThat(EngineeringUnitConverter.convert(1000.0, EngineeringUnitConverter.MM, EngineeringUnitConverter.M))
            .isWithin(1e-9).of(1.0)
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.FT, EngineeringUnitConverter.IN))
            .isWithin(1e-9).of(12.0)

        // 2. Area
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.HA, EngineeringUnitConverter.M2))
            .isWithin(1e-9).of(10_000.0)
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.ARE, EngineeringUnitConverter.M2))
            .isWithin(1e-9).of(100.0)

        // 3. Volume
        assertThat(EngineeringUnitConverter.convert(1000.0, EngineeringUnitConverter.DM3, EngineeringUnitConverter.M3))
            .isWithin(1e-9).of(1.0)
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.HL, EngineeringUnitConverter.DM3))
            .isWithin(1e-9).of(100.0)

        // 4. Mass
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.TONNE, EngineeringUnitConverter.KG))
            .isWithin(1e-9).of(1000.0)

        // 5. Force: 1 kN = 1000 N
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.KN, EngineeringUnitConverter.NEWTON))
            .isWithin(1e-9).of(1000.0)

        // 6. Dist. Load: 1 kN/m = 1 N/mm = 1000 N/m
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.KN_PER_M, EngineeringUnitConverter.N_PER_MM))
            .isWithin(1e-9).of(1.0)
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.KN_PER_CM, EngineeringUnitConverter.KN_PER_M))
            .isWithin(1e-9).of(100.0)

        // 7. Moment: 1 kN·m = 1000 N·m = 1e6 N·mm
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.KN_M, EngineeringUnitConverter.N_M))
            .isWithin(1e-9).of(1000.0)
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.KN_M, EngineeringUnitConverter.N_MM))
            .isWithin(1e-6).of(1_000_000.0)

        // 8. Stress / Pressure: 1 MPa = 1000 kPa = 10 bar
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.MPA, EngineeringUnitConverter.KPA))
            .isWithin(1e-9).of(1000.0)
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.MPA, EngineeringUnitConverter.BAR))
            .isWithin(1e-9).of(10.0)
        assertThat(EngineeringUnitConverter.convert(250.0, EngineeringUnitConverter.KPA, EngineeringUnitConverter.MPA))
            .isWithin(1e-9).of(0.25)

        // 9. Inertia (I): 10000 mm⁴ = 1 cm⁴
        assertThat(EngineeringUnitConverter.convert(10_000.0, EngineeringUnitConverter.MM4, EngineeringUnitConverter.CM4))
            .isWithin(1e-9).of(1.0)

        // 10. Density / Unit Wt: 1000 kg/m³ = 9.81 kN/m³
        assertThat(EngineeringUnitConverter.convert(1000.0, EngineeringUnitConverter.KG_PER_M3, EngineeringUnitConverter.KN_PER_M3))
            .isWithin(1e-9).of(9.81)

        // 11. Power: 1 kW = 1000 W
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.KW, EngineeringUnitConverter.WATT))
            .isWithin(1e-9).of(1000.0)

        // 12. Energy: 1 kWh = 3.6 MJ
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.KWH, EngineeringUnitConverter.MJ))
            .isWithin(1e-9).of(3.6)

        // 13. Flow (Q): 1 m³/s = 1000 L/s = 3600 m³/h
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.M3_PER_S, EngineeringUnitConverter.L_PER_S))
            .isWithin(1e-9).of(1000.0)
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.M3_PER_S, EngineeringUnitConverter.M3_PER_H))
            .isWithin(1e-9).of(3600.0)

        // 14. Speed: 10 m/s = 36 km/h
        assertThat(EngineeringUnitConverter.convert(10.0, EngineeringUnitConverter.M_PER_S, EngineeringUnitConverter.KM_PER_H))
            .isWithin(1e-9).of(36.0)

        // 15. Angle: 90° = 100 gon = π/2 rad
        assertThat(EngineeringUnitConverter.convert(90.0, EngineeringUnitConverter.DEG, EngineeringUnitConverter.GON))
            .isWithin(1e-9).of(100.0)
        assertThat(EngineeringUnitConverter.convert(90.0, EngineeringUnitConverter.DEG, EngineeringUnitConverter.RAD))
            .isWithin(1e-9).of(PI / 2.0)

        // 16. Resistance (Ω): 1 kΩ = 1000 Ω
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.KOHM, EngineeringUnitConverter.OHM))
            .isWithin(1e-9).of(1000.0)

        // 17. Freq / Angular (ω): 1 rad/s ≈ 9.5493 rpm
        assertThat(EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.RAD_PER_S, EngineeringUnitConverter.RPM))
            .isWithin(1e-4).of(9.5493)

        // 18. Temp: 0°C = 273.15 K = 32°F, 100°C = 212°F
        assertThat(EngineeringUnitConverter.convert(0.0, EngineeringUnitConverter.CELSIUS, EngineeringUnitConverter.KELVIN))
            .isWithin(1e-9).of(273.15)
        assertThat(EngineeringUnitConverter.convert(0.0, EngineeringUnitConverter.CELSIUS, EngineeringUnitConverter.FAHRENHEIT))
            .isWithin(1e-9).of(32.0)
        assertThat(EngineeringUnitConverter.convert(100.0, EngineeringUnitConverter.CELSIUS, EngineeringUnitConverter.FAHRENHEIT))
            .isWithin(1e-9).of(212.0)
    }

    @Test
    fun swapSymmetryHoldsAcrossAll18Categories() {
        val sample = 42.5
        for (cat in UnitCategory.entries) {
            val units = EngineeringUnitConverter.unitsFor(cat)
            val a = units.first()
            val b = units.last()
            val forward = EngineeringUnitConverter.convert(sample, a, b)
            val roundTrip = EngineeringUnitConverter.convert(forward, b, a)
            assertThat(roundTrip).isWithin(1e-7).of(sample)
        }
    }

    @Test
    fun extremeRatiosFormatAutomaticallyInCleanScientificNotation() {
        val tiny = EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.MM4, EngineeringUnitConverter.M4)
        assertThat(EngineeringUnitConverter.formatValue(tiny)).isEqualTo("1×10⁻¹²")

        val huge = EngineeringUnitConverter.convert(1.0, EngineeringUnitConverter.M4, EngineeringUnitConverter.MM4)
        assertThat(EngineeringUnitConverter.formatValue(huge)).isEqualTo("1×10¹²")
    }

    @Test
    fun classWizConvModeDrivesZeroImeKeypadSwapSendToCalcAndInsertPayloads() {
        val controller = ClassWizController()
        var state = controller.setMode(ClassWizState(), ClassWizMode.CONV)
        state = controller.setConvCategory(state, UnitCategory.STRESS)
        state = controller.onKey(state, ClassWizKey.AC)
        state = controller.onKey(state, ClassWizKey.D2)
        state = controller.onKey(state, ClassWizKey.D5)
        state = controller.onKey(state, ClassWizKey.D0)

        assertThat(state.convOutputFormatted).isEqualTo("0.25")

        val payload = controller.buildInsert2DPayload(state) as MathFormulaCardPayload.Calculation
        assertThat(payload.resultText).isEqualTo("0.25 MPa")
        assertThat(controller.buildQuickResultText(state)).isEqualTo("0.25 MPa")

        // Swap units: 250 MPa -> 250000 kPa
        val swapped = controller.swapConvUnits(state)
        assertThat(swapped.convFromUnit).isEqualTo(EngineeringUnitConverter.MPA)
        assertThat(swapped.convToUnit).isEqualTo(EngineeringUnitConverter.KPA)
        assertThat(swapped.convOutputFormatted).isEqualTo("250000")

        // Send converted result (0.25) straight into CALC expression
        val calcState = controller.sendConvResultToCalc(state)
        assertThat(calcState.mode).isEqualTo(ClassWizMode.CALC)
        assertThat(NaturalMathEditor.toEvaluatorString(calcState.calcDoc.root)).isEqualTo("0.25")
    }
}
