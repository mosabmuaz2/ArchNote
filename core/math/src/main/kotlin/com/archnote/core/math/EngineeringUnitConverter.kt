package com.archnote.core.math

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round

/**
 * Strictly separated engineering unit domains. Units never mix across categories.
 */
enum class UnitCategory(val label: String) {
    LENGTH("Length"),
    AREA("Area"),
    VOLUME("Volume"),
    MASS("Mass"),
    FORCE("Force"),
    DIST_LOAD("Dist. Load"),
    MOMENT("Moment"),
    STRESS("Stress"),
    INERTIA("Inertia (I)"),
    DENSITY("Density / γ"),
    POWER("Power"),
    ENERGY("Energy"),
    FLOW("Flow (Q)"),
    SPEED("Speed"),
    ANGLE("Angle"),
    RESISTANCE("Resist. (Ω)"),
    FREQUENCY("Freq / ω"),
    TEMPERATURE("Temp"),
}

/**
 * A physical engineering unit belonging to exactly one [UnitCategory].
 *
 * @property id Stable identifier.
 * @property symbol Short symbol used in compact readouts, 2D cards, and handwritten ink stamps.
 * @property displayLabel Label shown in unit selector chips (includes clarifying alias where helpful).
 * @property category Strictly separated domain.
 * @property toBase Converts a value in this unit to the category's canonical base unit.
 * @property fromBase Converts a value in the category's canonical base unit back to this unit.
 */
data class EngineeringUnit(
    val id: String,
    val symbol: String,
    val displayLabel: String = symbol,
    val category: UnitCategory,
    private val toBase: (Double) -> Double,
    private val fromBase: (Double) -> Double,
) {
    fun toCanonicalBase(value: Double): Double = toBase(value)
    fun fromCanonicalBase(baseValue: Double): Double = fromBase(baseValue)
}

/**
 * Pure-Kotlin civil & general engineering unit converter covering 18 strictly separated domains.
 */
object EngineeringUnitConverter {

    private fun linear(
        id: String,
        symbol: String,
        category: UnitCategory,
        factorToBase: Double,
        displayLabel: String = symbol,
    ): EngineeringUnit = EngineeringUnit(
        id = id,
        symbol = symbol,
        displayLabel = displayLabel,
        category = category,
        toBase = { it * factorToBase },
        fromBase = { it / factorToBase },
    )

    // 1. Length (base: m)
    val MM = linear("mm", "mm", UnitCategory.LENGTH, 1e-3)
    val CM = linear("cm", "cm", UnitCategory.LENGTH, 1e-2)
    val DM = linear("dm", "dm", UnitCategory.LENGTH, 1e-1)
    val M = linear("m", "m", UnitCategory.LENGTH, 1.0)
    val KM = linear("km", "km", UnitCategory.LENGTH, 1e3)
    val IN = linear("in", "in", UnitCategory.LENGTH, 0.0254)
    val FT = linear("ft", "ft", UnitCategory.LENGTH, 0.3048)

    // 2. Area (base: m²)
    val MM2 = linear("mm2", "mm²", UnitCategory.AREA, 1e-6)
    val CM2 = linear("cm2", "cm²", UnitCategory.AREA, 1e-4)
    val DM2 = linear("dm2", "dm²", UnitCategory.AREA, 1e-2)
    val M2 = linear("m2", "m²", UnitCategory.AREA, 1.0)
    val ARE = linear("a", "a", UnitCategory.AREA, 1e2)
    val HA = linear("ha", "ha", UnitCategory.AREA, 1e4)
    val KM2 = linear("km2", "km²", UnitCategory.AREA, 1e6)

    // 3. Volume (base: m³)
    val MM3 = linear("mm3", "mm³", UnitCategory.VOLUME, 1e-9)
    val CM3 = linear("cm3", "cm³", UnitCategory.VOLUME, 1e-6, displayLabel = "cm³ (mL)")
    val DM3 = linear("dm3", "dm³", UnitCategory.VOLUME, 1e-3, displayLabel = "dm³ (L)")
    val M3 = linear("m3", "m³", UnitCategory.VOLUME, 1.0)
    val HL = linear("hl", "hl", UnitCategory.VOLUME, 1e-1)

    // 4. Mass (base: kg)
    val MG = linear("mg", "mg", UnitCategory.MASS, 1e-6)
    val G = linear("g", "g", UnitCategory.MASS, 1e-3)
    val KG = linear("kg", "kg", UnitCategory.MASS, 1.0)
    val TONNE = linear("t", "t", UnitCategory.MASS, 1e3)
    val LB = linear("lb", "lb", UnitCategory.MASS, 0.45359237)

    // 5. Force (base: N)
    val NEWTON = linear("N", "N", UnitCategory.FORCE, 1.0)
    val KN = linear("kN", "kN", UnitCategory.FORCE, 1e3)
    val MN = linear("MN", "MN", UnitCategory.FORCE, 1e6)
    val KP = linear("kp", "kp", UnitCategory.FORCE, 9.80665)
    val LBF = linear("lbf", "lbf", UnitCategory.FORCE, 4.4482216152605)

    // 6. Dist. Load (base: N/m)
    val N_PER_M = linear("N/m", "N/m", UnitCategory.DIST_LOAD, 1.0)
    val N_PER_MM = linear("N/mm", "N/mm", UnitCategory.DIST_LOAD, 1e3)
    val KN_PER_M = linear("kN/m", "kN/m", UnitCategory.DIST_LOAD, 1e3)
    val KN_PER_CM = linear("kN/cm", "kN/cm", UnitCategory.DIST_LOAD, 1e5)
    val MN_PER_M = linear("MN/m", "MN/m", UnitCategory.DIST_LOAD, 1e6)

    // 7. Moment (base: N·m)
    val N_MM = linear("N·mm", "N·mm", UnitCategory.MOMENT, 1e-3)
    val N_CM = linear("N·cm", "N·cm", UnitCategory.MOMENT, 1e-2)
    val N_M = linear("N·m", "N·m", UnitCategory.MOMENT, 1.0)
    val KN_M = linear("kN·m", "kN·m", UnitCategory.MOMENT, 1e3)
    val MN_M = linear("MN·m", "MN·m", UnitCategory.MOMENT, 1e6)

    // 8. Stress / Pressure (base: Pa = N/m²)
    val PA = linear("Pa", "Pa", UnitCategory.STRESS, 1.0, displayLabel = "Pa (N/m²)")
    val KPA = linear("kPa", "kPa", UnitCategory.STRESS, 1e3, displayLabel = "kPa (kN/m²)")
    val MPA = linear("MPa", "MPa", UnitCategory.STRESS, 1e6, displayLabel = "MPa (N/mm²)")
    val GPA = linear("GPa", "GPa", UnitCategory.STRESS, 1e9, displayLabel = "GPa (kN/mm²)")
    val N_PER_CM2 = linear("N/cm2", "N/cm²", UnitCategory.STRESS, 1e4)
    val KN_PER_CM2 = linear("kN/cm2", "kN/cm²", UnitCategory.STRESS, 1e7)
    val BAR = linear("bar", "bar", UnitCategory.STRESS, 1e5)
    val MBAR = linear("mbar", "mbar", UnitCategory.STRESS, 1e2)

    // 9. Inertia (I) (base: m⁴)
    val MM4 = linear("mm4", "mm⁴", UnitCategory.INERTIA, 1e-12)
    val CM4 = linear("cm4", "cm⁴", UnitCategory.INERTIA, 1e-8)
    val DM4 = linear("dm4", "dm⁴", UnitCategory.INERTIA, 1e-4)
    val M4 = linear("m4", "m⁴", UnitCategory.INERTIA, 1.0)

    // 10. Density / Unit Wt (base: kg/m³, using civil g = 9.81 m/s²)
    val KG_PER_M3 = linear("kg/m3", "kg/m³", UnitCategory.DENSITY, 1.0)
    val G_PER_CM3 = linear("g/cm3", "g/cm³", UnitCategory.DENSITY, 1e3)
    val T_PER_M3 = linear("t/m3", "t/m³", UnitCategory.DENSITY, 1e3)
    val KN_PER_M3 = linear(
        id = "kN/m3",
        symbol = "kN/m³",
        category = UnitCategory.DENSITY,
        factorToBase = 1000.0 / 9.81,
        displayLabel = "kN/m³ (g=9.81)",
    )

    // 11. Power (base: W)
    val MW_MILLI = linear("mW", "mW", UnitCategory.POWER, 1e-3)
    val WATT = linear("W", "W", UnitCategory.POWER, 1.0)
    val KW = linear("kW", "kW", UnitCategory.POWER, 1e3)
    val MW_MEGA = linear("MW", "MW", UnitCategory.POWER, 1e6)
    val GW = linear("GW", "GW", UnitCategory.POWER, 1e9)
    val PS = linear("PS", "PS", UnitCategory.POWER, 735.49875)
    val HP = linear("hp", "hp", UnitCategory.POWER, 745.6998715822702)

    // 12. Energy (base: J)
    val JOULE = linear("J", "J", UnitCategory.ENERGY, 1.0)
    val KJ = linear("kJ", "kJ", UnitCategory.ENERGY, 1e3)
    val MJ = linear("MJ", "MJ", UnitCategory.ENERGY, 1e6)
    val WH = linear("Wh", "Wh", UnitCategory.ENERGY, 3_600.0)
    val KWH = linear("kWh", "kWh", UnitCategory.ENERGY, 3_600_000.0)
    val MWH = linear("MWh", "MWh", UnitCategory.ENERGY, 3_600_000_000.0)
    val KCAL = linear("kcal", "kcal", UnitCategory.ENERGY, 4_184.0)

    // 13. Flow (Q) (base: m³/s)
    val L_PER_S = linear("L/s", "L/s", UnitCategory.FLOW, 1e-3)
    val L_PER_MIN = linear("L/min", "L/min", UnitCategory.FLOW, 1e-3 / 60.0)
    val M3_PER_S = linear("m3/s", "m³/s", UnitCategory.FLOW, 1.0)
    val M3_PER_H = linear("m3/h", "m³/h", UnitCategory.FLOW, 1.0 / 3_600.0)
    val M3_PER_D = linear("m3/d", "m³/d", UnitCategory.FLOW, 1.0 / 86_400.0)

    // 14. Speed (base: m/s)
    val MM_PER_S = linear("mm/s", "mm/s", UnitCategory.SPEED, 1e-3)
    val CM_PER_S = linear("cm/s", "cm/s", UnitCategory.SPEED, 1e-2)
    val M_PER_S = linear("m/s", "m/s", UnitCategory.SPEED, 1.0)
    val KM_PER_H = linear("km/h", "km/h", UnitCategory.SPEED, 1.0 / 3.6)

    // 15. Angle (base: rad)
    val DEG = linear("deg", "°", UnitCategory.ANGLE, PI / 180.0, displayLabel = "° (deg)")
    val RAD = linear("rad", "rad", UnitCategory.ANGLE, 1.0)
    val GON = linear("gon", "gon", UnitCategory.ANGLE, PI / 200.0)

    // 16. Resistance (Ω) (base: Ω)
    val MILLI_OHM = linear("mOhm", "mΩ", UnitCategory.RESISTANCE, 1e-3)
    val OHM = linear("Ohm", "Ω", UnitCategory.RESISTANCE, 1.0)
    val KOHM = linear("kOhm", "kΩ", UnitCategory.RESISTANCE, 1e3)
    val MOHM = linear("MOhm", "MΩ", UnitCategory.RESISTANCE, 1e6)
    val GOHM = linear("GOhm", "GΩ", UnitCategory.RESISTANCE, 1e9)

    // 17. Freq / Angular (ω) (base: Hz)
    val HZ = linear("Hz", "Hz", UnitCategory.FREQUENCY, 1.0)
    val KHZ = linear("kHz", "kHz", UnitCategory.FREQUENCY, 1e3)
    val MHZ = linear("MHz", "MHz", UnitCategory.FREQUENCY, 1e6)
    val RAD_PER_S = linear("rad/s", "rad/s", UnitCategory.FREQUENCY, 1.0 / (2.0 * PI), displayLabel = "rad/s (ω)")
    val RPM = linear("rpm", "rpm", UnitCategory.FREQUENCY, 1.0 / 60.0)

    // 18. Temperature (base: K)
    val CELSIUS = EngineeringUnit(
        id = "C",
        symbol = "°C",
        displayLabel = "°C",
        category = UnitCategory.TEMPERATURE,
        toBase = { it + 273.15 },
        fromBase = { it - 273.15 },
    )
    val KELVIN = EngineeringUnit(
        id = "K",
        symbol = "K",
        displayLabel = "K",
        category = UnitCategory.TEMPERATURE,
        toBase = { it },
        fromBase = { it },
    )
    val FAHRENHEIT = EngineeringUnit(
        id = "F",
        symbol = "°F",
        displayLabel = "°F",
        category = UnitCategory.TEMPERATURE,
        toBase = { (it - 32.0) * 5.0 / 9.0 + 273.15 },
        fromBase = { (it - 273.15) * 9.0 / 5.0 + 32.0 },
    )

    private val UNITS_BY_CATEGORY: Map<UnitCategory, List<EngineeringUnit>> = mapOf(
        UnitCategory.LENGTH to listOf(MM, CM, DM, M, KM, IN, FT),
        UnitCategory.AREA to listOf(MM2, CM2, DM2, M2, ARE, HA, KM2),
        UnitCategory.VOLUME to listOf(MM3, CM3, DM3, M3, HL),
        UnitCategory.MASS to listOf(MG, G, KG, TONNE, LB),
        UnitCategory.FORCE to listOf(NEWTON, KN, MN, KP, LBF),
        UnitCategory.DIST_LOAD to listOf(N_PER_M, N_PER_MM, KN_PER_M, KN_PER_CM, MN_PER_M),
        UnitCategory.MOMENT to listOf(N_MM, N_CM, N_M, KN_M, MN_M),
        UnitCategory.STRESS to listOf(PA, KPA, MPA, GPA, N_PER_CM2, KN_PER_CM2, BAR, MBAR),
        UnitCategory.INERTIA to listOf(MM4, CM4, DM4, M4),
        UnitCategory.DENSITY to listOf(KG_PER_M3, G_PER_CM3, T_PER_M3, KN_PER_M3),
        UnitCategory.POWER to listOf(MW_MILLI, WATT, KW, MW_MEGA, GW, PS, HP),
        UnitCategory.ENERGY to listOf(JOULE, KJ, MJ, WH, KWH, MWH, KCAL),
        UnitCategory.FLOW to listOf(L_PER_S, L_PER_MIN, M3_PER_S, M3_PER_H, M3_PER_D),
        UnitCategory.SPEED to listOf(MM_PER_S, CM_PER_S, M_PER_S, KM_PER_H),
        UnitCategory.ANGLE to listOf(DEG, RAD, GON),
        UnitCategory.RESISTANCE to listOf(MILLI_OHM, OHM, KOHM, MOHM, GOHM),
        UnitCategory.FREQUENCY to listOf(HZ, KHZ, MHZ, RAD_PER_S, RPM),
        UnitCategory.TEMPERATURE to listOf(CELSIUS, KELVIN, FAHRENHEIT),
    )

    fun unitsFor(category: UnitCategory): List<EngineeringUnit> =
        UNITS_BY_CATEGORY[category] ?: emptyList()

    fun defaultPairFor(category: UnitCategory): Pair<EngineeringUnit, EngineeringUnit> = when (category) {
        UnitCategory.LENGTH -> MM to M
        UnitCategory.AREA -> CM2 to M2
        UnitCategory.VOLUME -> DM3 to M3
        UnitCategory.MASS -> KG to TONNE
        UnitCategory.FORCE -> KN to NEWTON
        UnitCategory.DIST_LOAD -> KN_PER_M to N_PER_MM
        UnitCategory.MOMENT -> KN_M to N_M
        UnitCategory.STRESS -> KPA to MPA
        UnitCategory.INERTIA -> MM4 to CM4
        UnitCategory.DENSITY -> KG_PER_M3 to KN_PER_M3
        UnitCategory.POWER -> KW to WATT
        UnitCategory.ENERGY -> KWH to MJ
        UnitCategory.FLOW -> L_PER_S to M3_PER_H
        UnitCategory.SPEED -> M_PER_S to KM_PER_H
        UnitCategory.ANGLE -> DEG to RAD
        UnitCategory.RESISTANCE -> KOHM to OHM
        UnitCategory.FREQUENCY -> RAD_PER_S to RPM
        UnitCategory.TEMPERATURE -> CELSIUS to KELVIN
    }

    /**
     * Converts [value] from [from] to [to].
     * Enforces strict domain separation: throws [IllegalArgumentException] if categories differ.
     */
    fun convert(value: Double, from: EngineeringUnit, to: EngineeringUnit): Double {
        require(from.category == to.category) {
            "Cannot convert across domains: ${from.category.label} (${from.symbol}) -> ${to.category.label} (${to.symbol})"
        }
        if (from.id == to.id) return value
        val base = from.toCanonicalBase(value)
        return to.fromCanonicalBase(base)
    }

    /**
     * Parses zero-IME converter input strings including standard decimals, negative signs (`-`/`−`),
     * and Casio ClassWiz `×10^` / `E` scientific notation (e.g. `2.5×10^-4`, `1e6`).
     */
    fun parseInput(raw: String): Double? {
        val cleaned = raw.trim()
            .replace('−', '-')
            .replace("×10^", "E")
            .replace("x10^", "E")
            .replace(" ", "")
        if (cleaned.isEmpty() || cleaned == "-" || cleaned == "." || cleaned == "-.") return null
        if (cleaned.endsWith("E") || cleaned.endsWith("E-") || cleaned.endsWith("E+")) return null
        return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /**
     * Formats converted values cleanly for display & note insertion, automatically switching to
     * crisp scientific notation (`×10ⁿ`) for extreme ratios such as `mm⁴ ↔ m⁴`.
     */
    fun formatValue(value: Double): String {
        if (!value.isFinite()) return "Error"
        if (abs(value) < 1e-15) return "0"

        val mag = abs(value)
        if (mag >= 1e9 || mag < 1e-4) {
            val exp = floor(log10(mag)).toInt()
            val mantissa = value / 10.0.pow(exp.toDouble())
            val mantStr = formatSignificant(mantissa, 6)
            val supExp = NaturalMathEditor.toSuperscript(exp.toString())
            return "${mantStr}×10$supExp"
        }

        val nearestInt = round(value)
        if (abs(value - nearestInt) <= 1e-10 * (1.0 + mag) && abs(nearestInt) < 1e9) {
            return nearestInt.toLong().toString()
        }
        return formatSignificant(value, 8)
    }

    /**
     * Formats [value] as calculator-ready tokens (using `×10^` for extreme exponents) so `→ CALC`
     * can inject the exact converted number directly into the active `CALC` expression.
     */
    fun formatForCalcTokens(value: Double): List<String> {
        if (!value.isFinite()) return emptyList()
        if (abs(value) < 1e-15) return listOf("0")
        val mag = abs(value)
        val raw = if (mag >= 1e9 || mag < 1e-4) {
            val exp = floor(log10(mag)).toInt()
            val mantissa = value / 10.0.pow(exp.toDouble())
            val mantStr = formatSignificant(mantissa, 6)
            "${mantStr}E$exp"
        } else {
            val nearestInt = round(value)
            if (abs(value - nearestInt) <= 1e-10 * (1.0 + mag) && abs(nearestInt) < 1e9) {
                nearestInt.toLong().toString()
            } else {
                formatSignificant(value, 8)
            }
        }
        val tokens = ArrayList<String>(raw.length + 2)
        var i = 0
        while (i < raw.length) {
            when (val ch = raw[i]) {
                'E', 'e' -> tokens.add("×10^")
                '-' -> tokens.add("−")
                '+' -> Unit
                else -> tokens.add(ch.toString())
            }
            i++
        }
        return tokens
    }

    private fun formatSignificant(value: Double, sigDigits: Int): String {
        val bd = BigDecimal.valueOf(value)
            .round(MathContext(sigDigits, RoundingMode.HALF_UP))
            .stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0") "0" else plain
    }

    /** Formats a user-entered input string cleanly for the left side of a 2D conversion card. */
    fun formatInputPreview(raw: String): String {
        val parsed = parseInput(raw) ?: return raw.trim()
        return formatValue(parsed)
    }

    /** Helper for tests & UI: formats `250 kPa = 0.25 MPa`. */
    fun formatConversionEquation(
        inputValue: Double,
        from: EngineeringUnit,
        to: EngineeringUnit,
    ): String {
        val converted = convert(inputValue, from, to)
        return "${formatValue(inputValue)} ${from.symbol} = ${formatValue(converted)} ${to.symbol}"
    }
}
