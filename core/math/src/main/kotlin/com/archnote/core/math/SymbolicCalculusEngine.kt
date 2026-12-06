package com.archnote.core.math

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Result of a symbolic calculus operation (differentiation or indefinite integration).
 */
data class SymbolicCalculusResult(
    val displayPreview: String,
    val formattedResult: String,
    val numericValue: Double? = null,
)

/**
 * Lightweight, 100% offline AST-based symbolic differentiation and integration engine
 * covering university Mathe 1 / Technische Mechanik 1 expressions:
 * - Constants, polynomials (`a*x^n`), sums/differences, constant multiples
 * - Product, quotient, and chain rules
 * - `sin(ax+b)`, `cos(ax+b)`, `tan(x)`, `e^(ax+b)`, `ln(x)`, `1/x`, `sqrt(x)`
 * - Symbolic derivatives: `d/dx (expr)`, `d/dt (expr)`, `((d)/(dx))(expr)`, `(expr)'`
 * - Point-evaluated derivatives: `der(expr, x, value)`
 * - Indefinite integrals: `∫ expr dx` → `<antiderivative> + C`
 */
object SymbolicCalculusEngine {

    sealed interface SymExpr {
        data class Num(val value: Double) : SymExpr
        data class Var(val name: String) : SymExpr
        data class Const(val name: String) : SymExpr // "e", "pi"
        data class Neg(val expr: SymExpr) : SymExpr
        data class Add(val left: SymExpr, val right: SymExpr) : SymExpr
        data class Sub(val left: SymExpr, val right: SymExpr) : SymExpr
        data class Mul(val left: SymExpr, val right: SymExpr) : SymExpr
        data class Div(val left: SymExpr, val right: SymExpr) : SymExpr
        data class Pow(val base: SymExpr, val exp: SymExpr) : SymExpr
        data class Func(val name: String, val arg: SymExpr) : SymExpr // sin, cos, tan, ln, sqrt, exp, abs
    }

    private val DIFF_PREFIX_REGEX = Regex(
        "^(?:\\(\\s*\\(?\\s*d\\s*\\)?\\s*/\\s*\\(?\\s*d\\s*([a-zA-Z])\\s*\\)?\\s*\\)|d\\s*/\\s*d\\s*([a-zA-Z]))\\s*(.+)$",
    )
    private val PRIME_DERIV_REGEX = Regex("^\\((.+)\\)\\s*['′]$")
    private val DER_CALL_REGEX = Regex("^der\\s*\\((.+)\\)$", RegexOption.IGNORE_CASE)
    private val INDEF_INTEGRAL_REGEX = Regex("^∫\\s*(.+)$")
    private val INT_2ARG_REGEX = Regex("^int\\s*\\((.+)\\)$", RegexOption.IGNORE_CASE)
    private val TRAILING_DIFF_REGEX = Regex("(?<![a-zA-Z])d\\s*([a-zA-Z])\\s*$")

    /**
     * Attempts to recognize and solve a symbolic calculus expression (symbolic derivative,
     * point-evaluated derivative, or indefinite integral).
     * Returns null if [rawExpression] is not a symbolic calculus expression (e.g., regular
     * arithmetic or definite integrals handled by mXparser).
     */
    fun trySolve(rawExpression: String): SymbolicCalculusResult? {
        var s = stripTrailingEquals(rawExpression)
        if (s.isEmpty()) return null

        // 1. Point-evaluated derivative: der(expr, x, x0)
        DER_CALL_REGEX.matchEntire(s)?.let { m ->
            val args = splitTopLevelArgs(m.groupValues[1])
            if (args.size == 3) {
                val exprStr = normalizeForAst(args[0])
                val varName = args[1].trim()
                val evalAtStr = MathExpressionSanitizer.sanitize(args[2])
                val x0 = evalAtStr.toDoubleOrNull()
                if (varName.length == 1 && varName[0].isLetter() && x0 != null && x0.isFinite()) {
                    val ast = parse(exprStr) ?: return null
                    val deriv = simplify(differentiate(ast, varName))
                    val numVal = evalNumeric(deriv, mapOf(varName to x0))
                    if (numVal != null && numVal.isFinite()) {
                        val formatted = MathExpressionSanitizer.formatResult(numVal) ?: return null
                        return SymbolicCalculusResult(
                            displayPreview = "d/d$varName(${format(simplify(ast))})|_{$varName=${MathExpressionSanitizer.formatResult(x0) ?: x0}}",
                            formattedResult = formatted,
                            numericValue = numVal,
                        )
                    }
                }
            }
            return null
        }

        // 2. Symbolic derivative: d/dx (expr), d/dt (expr), ((d)/(dx))(expr)
        DIFF_PREFIX_REGEX.matchEntire(s)?.let { m ->
            val varName = (m.groupValues[1].ifEmpty { m.groupValues[2] }).lowercase()
            val bodyRaw = m.groupValues[3].trim()
            val bodyNorm = normalizeForAst(bodyRaw)
            val ast = parse(bodyNorm) ?: return null
            val deriv = simplify(differentiate(ast, varName))
            val formatted = format(deriv)
            return SymbolicCalculusResult(
                displayPreview = "d/d$varName(${format(simplify(ast))})",
                formattedResult = formatted,
                numericValue = evalNumeric(deriv, emptyMap()),
            )
        }

        // 3. Prime derivative: (expr)'
        PRIME_DERIV_REGEX.matchEntire(s)?.let { m ->
            val bodyNorm = normalizeForAst(m.groupValues[1])
            val ast = parse(bodyNorm) ?: return null
            val varName = findPrimaryVariable(ast) ?: "x"
            val deriv = simplify(differentiate(ast, varName))
            val formatted = format(deriv)
            return SymbolicCalculusResult(
                displayPreview = "(${format(simplify(ast))})'",
                formattedResult = formatted,
                numericValue = evalNumeric(deriv, emptyMap()),
            )
        }

        // 4. Indefinite integral: ∫ expr dx (must NOT have definite bounds `_a^b`)
        if (s.startsWith("∫") && !s.startsWith("∫_")) {
            INDEF_INTEGRAL_REGEX.matchEntire(s)?.let { m ->
                val bodyRaw = m.groupValues[1].trim()
                val (integrandRaw, varName) = splitDifferential(bodyRaw)
                val ast = parse(normalizeForAst(integrandRaw)) ?: return null
                val anti = integrate(ast, varName) ?: return null
                val simplified = simplify(anti)
                val formattedBody = format(simplified)
                val resultText = if (formattedBody == "0") "C" else "$formattedBody + C"
                return SymbolicCalculusResult(
                    displayPreview = "∫ ${format(simplify(ast))} d$varName",
                    formattedResult = resultText,
                    numericValue = null,
                )
            }
        }

        // 5. 2-argument int(expr, x) -> indefinite integral
        INT_2ARG_REGEX.matchEntire(s)?.let { m ->
            val args = splitTopLevelArgs(m.groupValues[1])
            if (args.size == 2) {
                val varName = args[1].trim()
                if (varName.length == 1 && varName[0].isLetter()) {
                    val ast = parse(normalizeForAst(args[0])) ?: return null
                    val anti = integrate(ast, varName) ?: return null
                    val simplified = simplify(anti)
                    val formattedBody = format(simplified)
                    val resultText = if (formattedBody == "0") "C" else "$formattedBody + C"
                    return SymbolicCalculusResult(
                        displayPreview = "∫ ${format(simplify(ast))} d$varName",
                        formattedResult = resultText,
                        numericValue = null,
                    )
                }
            }
        }

        return null
    }

    // -------------------------------------------------------------------------
    // Differentiation
    // -------------------------------------------------------------------------

    fun differentiate(expr: SymExpr, v: String): SymExpr = when (expr) {
        is SymExpr.Num -> SymExpr.Num(0.0)
        is SymExpr.Const -> SymExpr.Num(0.0)
        is SymExpr.Var -> SymExpr.Num(if (expr.name == v) 1.0 else 0.0)
        is SymExpr.Neg -> SymExpr.Neg(differentiate(expr.expr, v))
        is SymExpr.Add -> SymExpr.Add(differentiate(expr.left, v), differentiate(expr.right, v))
        is SymExpr.Sub -> SymExpr.Sub(differentiate(expr.left, v), differentiate(expr.right, v))
        is SymExpr.Mul -> {
            val lConst = !dependsOn(expr.left, v)
            val rConst = !dependsOn(expr.right, v)
            when {
                lConst && rConst -> SymExpr.Num(0.0)
                lConst -> SymExpr.Mul(expr.left, differentiate(expr.right, v))
                rConst -> SymExpr.Mul(differentiate(expr.left, v), expr.right)
                else -> SymExpr.Add(
                    SymExpr.Mul(differentiate(expr.left, v), expr.right),
                    SymExpr.Mul(expr.left, differentiate(expr.right, v)),
                )
            }
        }
        is SymExpr.Div -> {
            val numConst = !dependsOn(expr.left, v)
            val denConst = !dependsOn(expr.right, v)
            when {
                numConst && denConst -> SymExpr.Num(0.0)
                denConst -> SymExpr.Div(differentiate(expr.left, v), expr.right)
                numConst -> SymExpr.Div(
                    SymExpr.Neg(SymExpr.Mul(expr.left, differentiate(expr.right, v))),
                    SymExpr.Pow(expr.right, SymExpr.Num(2.0)),
                )
                else -> SymExpr.Div(
                    SymExpr.Sub(
                        SymExpr.Mul(differentiate(expr.left, v), expr.right),
                        SymExpr.Mul(expr.left, differentiate(expr.right, v)),
                    ),
                    SymExpr.Pow(expr.right, SymExpr.Num(2.0)),
                )
            }
        }
        is SymExpr.Pow -> {
            val baseDep = dependsOn(expr.base, v)
            val expDep = dependsOn(expr.exp, v)
            when {
                !baseDep && !expDep -> SymExpr.Num(0.0)
                baseDep && !expDep -> {
                    // Power + chain rule: n * u^(n-1) * u'
                    val uPrime = differentiate(expr.base, v)
                    val newExp = SymExpr.Sub(expr.exp, SymExpr.Num(1.0))
                    SymExpr.Mul(
                        SymExpr.Mul(expr.exp, SymExpr.Pow(expr.base, newExp)),
                        uPrime,
                    )
                }
                !baseDep && expDep -> {
                    val vPrime = differentiate(expr.exp, v)
                    if (expr.base is SymExpr.Const && expr.base.name == "e") {
                        // d/dx(e^u) = e^u * u'
                        SymExpr.Mul(expr, vPrime)
                    } else {
                        // d/dx(a^u) = a^u * ln(a) * u'
                        SymExpr.Mul(SymExpr.Mul(expr, SymExpr.Func("ln", expr.base)), vPrime)
                    }
                }
                else -> {
                    // General u^v: u^v * (v' * ln(u) + v * u' / u)
                    val uPrime = differentiate(expr.base, v)
                    val vPrime = differentiate(expr.exp, v)
                    SymExpr.Mul(
                        expr,
                        SymExpr.Add(
                            SymExpr.Mul(vPrime, SymExpr.Func("ln", expr.base)),
                            SymExpr.Div(SymExpr.Mul(expr.exp, uPrime), expr.base),
                        ),
                    )
                }
            }
        }
        is SymExpr.Func -> {
            val u = expr.arg
            val uPrime = differentiate(u, v)
            when (expr.name) {
                "sin" -> SymExpr.Mul(SymExpr.Func("cos", u), uPrime)
                "cos" -> SymExpr.Mul(SymExpr.Neg(SymExpr.Func("sin", u)), uPrime)
                "tan" -> SymExpr.Div(uPrime, SymExpr.Pow(SymExpr.Func("cos", u), SymExpr.Num(2.0)))
                "ln" -> SymExpr.Div(uPrime, u)
                "exp" -> SymExpr.Mul(SymExpr.Pow(SymExpr.Const("e"), u), uPrime)
                "sqrt" -> SymExpr.Div(uPrime, SymExpr.Mul(SymExpr.Num(2.0), SymExpr.Func("sqrt", u)))
                else -> SymExpr.Num(0.0)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Indefinite Integration
    // -------------------------------------------------------------------------

    fun integrate(rawExpr: SymExpr, v: String): SymExpr? {
        val expr = simplify(rawExpr)
        if (!dependsOn(expr, v)) {
            return SymExpr.Mul(expr, SymExpr.Var(v))
        }

        return when (expr) {
            is SymExpr.Var -> {
                if (expr.name == v) {
                    SymExpr.Mul(SymExpr.Num(0.5), SymExpr.Pow(SymExpr.Var(v), SymExpr.Num(2.0)))
                } else {
                    SymExpr.Mul(expr, SymExpr.Var(v))
                }
            }
            is SymExpr.Neg -> integrate(expr.expr, v)?.let { SymExpr.Neg(it) }
            is SymExpr.Add -> {
                val l = integrate(expr.left, v) ?: return null
                val r = integrate(expr.right, v) ?: return null
                SymExpr.Add(l, r)
            }
            is SymExpr.Sub -> {
                val l = integrate(expr.left, v) ?: return null
                val r = integrate(expr.right, v) ?: return null
                SymExpr.Sub(l, r)
            }
            is SymExpr.Mul -> {
                when {
                    !dependsOn(expr.left, v) -> integrate(expr.right, v)?.let { SymExpr.Mul(expr.left, it) }
                    !dependsOn(expr.right, v) -> integrate(expr.left, v)?.let { SymExpr.Mul(expr.right, it) }
                    else -> null
                }
            }
            is SymExpr.Div -> {
                when {
                    !dependsOn(expr.right, v) -> integrate(expr.left, v)?.let { SymExpr.Div(it, expr.right) }
                    !dependsOn(expr.left, v) -> {
                        val c = expr.left
                        val den = expr.right
                        // c / (ax + b) -> (c/a) * ln(ax + b)
                        extractLinear(den, v)?.let { (a, _) ->
                            return SymExpr.Mul(SymExpr.Div(c, SymExpr.Num(a)), SymExpr.Func("ln", den))
                        }
                        // c / x^n -> c * ∫ x^(-n) dx
                        if (den is SymExpr.Pow && den.base is SymExpr.Var && den.base.name == v && !dependsOn(den.exp, v)) {
                            val negPow = SymExpr.Pow(den.base, SymExpr.Neg(den.exp))
                            return integrate(negPow, v)?.let { SymExpr.Mul(c, it) }
                        }
                        null
                    }
                    else -> null
                }
            }
            is SymExpr.Pow -> {
                // Case 1: e^(ax + b)
                if (expr.base is SymExpr.Const && expr.base.name == "e") {
                    val lin = extractLinear(expr.exp, v) ?: return null
                    val (a, _) = lin
                    return SymExpr.Div(expr, SymExpr.Num(a))
                }
                // Case 2: (ax + b)^n where n is constant
                if (!dependsOn(expr.exp, v)) {
                    val nVal = evalNumeric(expr.exp, emptyMap()) ?: return null
                    val lin = extractLinear(expr.base, v) ?: return null
                    val (a, _) = lin
                    if (abs(nVal + 1.0) < 1e-9) {
                        return SymExpr.Div(SymExpr.Func("ln", expr.base), SymExpr.Num(a))
                    }
                    val newExp = nVal + 1.0
                    return SymExpr.Div(
                        SymExpr.Pow(expr.base, SymExpr.Num(newExp)),
                        SymExpr.Num(a * newExp),
                    )
                }
                null
            }
            is SymExpr.Func -> {
                val lin = extractLinear(expr.arg, v) ?: return null
                val (a, _) = lin
                when (expr.name) {
                    "sin" -> SymExpr.Div(SymExpr.Neg(SymExpr.Func("cos", expr.arg)), SymExpr.Num(a))
                    "cos" -> SymExpr.Div(SymExpr.Func("sin", expr.arg), SymExpr.Num(a))
                    "tan" -> SymExpr.Div(SymExpr.Neg(SymExpr.Func("ln", SymExpr.Func("cos", expr.arg))), SymExpr.Num(a))
                    "exp" -> SymExpr.Div(SymExpr.Pow(SymExpr.Const("e"), expr.arg), SymExpr.Num(a))
                    "sqrt" -> {
                        // ∫ sqrt(ax + b) dx = (2 / (3a)) * (ax + b)^(3/2)
                        SymExpr.Mul(
                            SymExpr.Div(SymExpr.Num(2.0), SymExpr.Num(3.0 * a)),
                            SymExpr.Pow(expr.arg, SymExpr.Num(1.5)),
                        )
                    }
                    else -> null
                }
            }
            else -> null
        }
    }

    /**
     * If [expr] is linear in [v] (`a*v + b` with `a != 0`), returns `Pair(a, b)`, else null.
     */
    private fun extractLinear(expr: SymExpr, v: String): Pair<Double, Double>? {
        val s = simplify(expr)
        return when (s) {
            is SymExpr.Var -> if (s.name == v) 1.0 to 0.0 else null
            is SymExpr.Neg -> extractLinear(s.expr, v)?.let { (a, b) -> -a to -b }
            is SymExpr.Mul -> {
                val lNum = evalNumeric(s.left, emptyMap())
                val rNum = evalNumeric(s.right, emptyMap())
                when {
                    lNum != null -> extractLinear(s.right, v)?.let { (a, b) -> (lNum * a) to (lNum * b) }
                    rNum != null -> extractLinear(s.left, v)?.let { (a, b) -> (rNum * a) to (rNum * b) }
                    else -> null
                }
            }
            is SymExpr.Div -> {
                val rNum = evalNumeric(s.right, emptyMap())
                if (rNum != null && abs(rNum) > 1e-12) {
                    extractLinear(s.left, v)?.let { (a, b) -> (a / rNum) to (b / rNum) }
                } else {
                    null
                }
            }
            is SymExpr.Add -> {
                val lConst = evalNumeric(s.left, emptyMap())
                val rConst = evalNumeric(s.right, emptyMap())
                when {
                    lConst != null -> extractLinear(s.right, v)?.let { (a, b) -> a to (b + lConst) }
                    rConst != null -> extractLinear(s.left, v)?.let { (a, b) -> a to (b + rConst) }
                    else -> null
                }
            }
            is SymExpr.Sub -> {
                val lConst = evalNumeric(s.left, emptyMap())
                val rConst = evalNumeric(s.right, emptyMap())
                when {
                    rConst != null -> extractLinear(s.left, v)?.let { (a, b) -> a to (b - rConst) }
                    lConst != null -> extractLinear(s.right, v)?.let { (a, b) -> (-a) to (lConst - b) }
                    else -> null
                }
            }
            else -> null
        }
    }

    // -------------------------------------------------------------------------
    // Algebraic Simplifier
    // -------------------------------------------------------------------------

    fun simplify(expr: SymExpr): SymExpr {
        var current = expr
        repeat(12) {
            val next = simplifyOnce(current)
            if (next == current) return current
            current = next
        }
        return current
    }

    private fun simplifyOnce(expr: SymExpr): SymExpr = when (expr) {
        is SymExpr.Num -> if (abs(expr.value) < 1e-12) SymExpr.Num(0.0) else expr
        is SymExpr.Var, is SymExpr.Const -> expr
        is SymExpr.Neg -> {
            val inner = simplifyOnce(expr.expr)
            when {
                inner is SymExpr.Num -> SymExpr.Num(-inner.value)
                inner is SymExpr.Neg -> inner.expr
                inner is SymExpr.Mul && inner.left is SymExpr.Num ->
                    SymExpr.Mul(SymExpr.Num(-inner.left.value), inner.right)
                else -> SymExpr.Neg(inner)
            }
        }
        is SymExpr.Add -> {
            val l = simplifyOnce(expr.left)
            val r = simplifyOnce(expr.right)
            when {
                l is SymExpr.Num && r is SymExpr.Num -> SymExpr.Num(l.value + r.value)
                isZero(l) -> r
                isZero(r) -> l
                r is SymExpr.Neg -> SymExpr.Sub(l, r.expr)
                r is SymExpr.Num && r.value < 0.0 -> SymExpr.Sub(l, SymExpr.Num(-r.value))
                r is SymExpr.Mul && r.left is SymExpr.Num && r.left.value < 0.0 ->
                    SymExpr.Sub(l, SymExpr.Mul(SymExpr.Num(-r.left.value), r.right))
                else -> combineLikeTerms(l, r, isSub = false) ?: SymExpr.Add(l, r)
            }
        }
        is SymExpr.Sub -> {
            val l = simplifyOnce(expr.left)
            val r = simplifyOnce(expr.right)
            when {
                l is SymExpr.Num && r is SymExpr.Num -> SymExpr.Num(l.value - r.value)
                isZero(r) -> l
                isZero(l) -> SymExpr.Neg(r)
                r is SymExpr.Neg -> SymExpr.Add(l, r.expr)
                r is SymExpr.Num && r.value < 0.0 -> SymExpr.Add(l, SymExpr.Num(-r.value))
                l == r -> SymExpr.Num(0.0)
                else -> combineLikeTerms(l, r, isSub = true) ?: SymExpr.Sub(l, r)
            }
        }
        is SymExpr.Mul -> {
            val l = simplifyOnce(expr.left)
            val r = simplifyOnce(expr.right)
            when {
                l is SymExpr.Num && r is SymExpr.Num -> SymExpr.Num(l.value * r.value)
                isZero(l) || isZero(r) -> SymExpr.Num(0.0)
                isOne(l) -> r
                isOne(r) -> l
                isMinusOne(l) -> SymExpr.Neg(r)
                isMinusOne(r) -> SymExpr.Neg(l)
                // Canonicalize numeric constant to the left
                r is SymExpr.Num && l !is SymExpr.Num -> SymExpr.Mul(r, l)
                // Merge associative numeric constants: c1 * (c2 * u) -> (c1*c2) * u
                l is SymExpr.Num && r is SymExpr.Mul && r.left is SymExpr.Num ->
                    SymExpr.Mul(SymExpr.Num(l.value * r.left.value), r.right)
                // (c1 * u) * (c2 * v) -> (c1*c2) * (u * v)
                l is SymExpr.Mul && l.left is SymExpr.Num && r is SymExpr.Mul && r.left is SymExpr.Num ->
                    SymExpr.Mul(SymExpr.Num(l.left.value * r.left.value), SymExpr.Mul(l.right, r.right))
                // c1 * (u / c2) -> (c1/c2) * u
                l is SymExpr.Num && r is SymExpr.Div && r.right is SymExpr.Num && abs(r.right.value) > 1e-12 ->
                    SymExpr.Mul(SymExpr.Num(l.value / r.right.value), r.left)
                // (c1 * u) / c2 handled in Div; pull Neg outward
                l is SymExpr.Neg && r is SymExpr.Neg -> SymExpr.Mul(l.expr, r.expr)
                l is SymExpr.Neg -> SymExpr.Neg(SymExpr.Mul(l.expr, r))
                r is SymExpr.Neg -> SymExpr.Neg(SymExpr.Mul(l, r.expr))
                else -> SymExpr.Mul(l, r)
            }
        }
        is SymExpr.Div -> {
            val l = simplifyOnce(expr.left)
            val r = simplifyOnce(expr.right)
            when {
                isZero(l) -> SymExpr.Num(0.0)
                isOne(r) -> l
                isMinusOne(r) -> SymExpr.Neg(l)
                l is SymExpr.Num && r is SymExpr.Num && abs(r.value) > 1e-12 -> {
                    val q = l.value / r.value
                    if (isCleanDecimal(q)) SymExpr.Num(q) else SymExpr.Div(l, r)
                }
                // (c1 * u) / c2 -> (c1/c2) * u when c1/c2 is clean
                l is SymExpr.Mul && l.left is SymExpr.Num && r is SymExpr.Num && abs(r.value) > 1e-12 -> {
                    val q = l.left.value / r.value
                    if (isCleanDecimal(q)) {
                        SymExpr.Mul(SymExpr.Num(q), l.right)
                    } else {
                        SymExpr.Div(l, r)
                    }
                }
                l is SymExpr.Neg && r is SymExpr.Neg -> SymExpr.Div(l.expr, r.expr)
                l is SymExpr.Neg -> SymExpr.Neg(SymExpr.Div(l.expr, r))
                r is SymExpr.Neg -> SymExpr.Neg(SymExpr.Div(l, r.expr))
                else -> SymExpr.Div(l, r)
            }
        }
        is SymExpr.Pow -> {
            val b = simplifyOnce(expr.base)
            val e = simplifyOnce(expr.exp)
            when {
                isZero(e) -> SymExpr.Num(1.0)
                isOne(e) -> b
                isZero(b) -> SymExpr.Num(0.0)
                isOne(b) -> SymExpr.Num(1.0)
                b is SymExpr.Num && e is SymExpr.Num -> {
                    val p = b.value.pow(e.value)
                    if (p.isFinite() && isCleanDecimal(p)) SymExpr.Num(p) else SymExpr.Pow(b, e)
                }
                else -> SymExpr.Pow(b, e)
            }
        }
        is SymExpr.Func -> SymExpr.Func(expr.name, simplifyOnce(expr.arg))
    }

    private fun combineLikeTerms(l: SymExpr, r: SymExpr, isSub: Boolean): SymExpr? {
        val (c1, base1) = splitCoeffAndBase(l)
        val (c2, base2) = splitCoeffAndBase(r)
        if (base1 == base2) {
            val combined = if (isSub) c1 - c2 else c1 + c2
            return SymExpr.Mul(SymExpr.Num(combined), base1)
        }
        return null
    }

    private fun splitCoeffAndBase(expr: SymExpr): Pair<Double, SymExpr> = when {
        expr is SymExpr.Mul && expr.left is SymExpr.Num -> expr.left.value to expr.right
        expr is SymExpr.Neg -> {
            val (c, b) = splitCoeffAndBase(expr.expr)
            (-c) to b
        }
        else -> 1.0 to expr
    }

    // -------------------------------------------------------------------------
    // Pretty Formatter (Clean handwritten-friendly math output)
    // -------------------------------------------------------------------------

    fun format(expr: SymExpr): String = formatPrec(expr, parentPrec = 0)

    private fun formatPrec(expr: SymExpr, parentPrec: Int): String {
        val (str, prec) = when (expr) {
            is SymExpr.Num -> formatNumber(expr.value) to 4
            is SymExpr.Var -> expr.name to 4
            is SymExpr.Const -> expr.name to 4
            is SymExpr.Func -> "${expr.name}(${formatPrec(expr.arg, 0)})" to 4
            is SymExpr.Neg -> {
                val inner = formatPrec(expr.expr, 2)
                if (inner.startsWith("-")) inner.drop(1) to 2 else "-$inner" to 2
            }
            is SymExpr.Add -> {
                val l = formatPrec(expr.left, 1)
                val r = formatPrec(expr.right, 1)
                "$l + $r" to 1
            }
            is SymExpr.Sub -> {
                val l = formatPrec(expr.left, 1)
                val r = formatPrec(expr.right, 2)
                "$l - $r" to 1
            }
            is SymExpr.Mul -> {
                val l = formatPrec(expr.left, 2)
                val r = formatPrec(expr.right, 2)
                val omitStar = canOmitMultiplySign(expr.left, expr.right)
                val joined = if (omitStar) "$l$r" else "$l*$r"
                joined to 2
            }
            is SymExpr.Div -> {
                val l = formatPrec(expr.left, 2)
                val r = formatPrec(expr.right, 3)
                "$l/$r" to 2
            }
            is SymExpr.Pow -> {
                val baseStr = when (expr.base) {
                    is SymExpr.Var, is SymExpr.Const, is SymExpr.Num -> formatPrec(expr.base, 4)
                    else -> "(${formatPrec(expr.base, 0)})"
                }
                val expStr = when (expr.exp) {
                    is SymExpr.Num -> {
                        val f = formatNumber(expr.exp.value)
                        if (f.startsWith("-") || f.contains('.')) "($f)" else f
                    }
                    is SymExpr.Var, is SymExpr.Const -> formatPrec(expr.exp, 4)
                    else -> "(${formatPrec(expr.exp, 0)})"
                }
                "$baseStr^$expStr" to 3
            }
        }
        return if (prec < parentPrec) "($str)" else str
    }

    private fun canOmitMultiplySign(left: SymExpr, right: SymExpr): Boolean {
        val leftIsCoeff = left is SymExpr.Num || left is SymExpr.Var || left is SymExpr.Const
        val rightIsSymbolic = right is SymExpr.Var ||
            right is SymExpr.Const ||
            right is SymExpr.Func ||
            (right is SymExpr.Pow && (right.base is SymExpr.Var || right.base is SymExpr.Const))
        return leftIsCoeff && rightIsSymbolic
    }

    private fun formatNumber(value: Double): String {
        if (abs(value) < 1e-12) return "0"
        val roundedInt = round(value)
        if (abs(value - roundedInt) < 1e-9) {
            return roundedInt.toLong().toString()
        }
        return BigDecimal.valueOf(value)
            .setScale(4, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    }

    private fun isCleanDecimal(v: Double): Boolean {
        if (!v.isFinite()) return false
        val scaled = v * 100.0
        return abs(scaled - round(scaled)) < 1e-7
    }

    // -------------------------------------------------------------------------
    // Numeric Evaluator (for point-evaluated derivatives & constant subtrees)
    // -------------------------------------------------------------------------

    fun evalNumeric(expr: SymExpr, env: Map<String, Double>): Double? = when (expr) {
        is SymExpr.Num -> expr.value
        is SymExpr.Const -> when (expr.name) {
            "e" -> Math.E
            "pi" -> Math.PI
            else -> null
        }
        is SymExpr.Var -> env[expr.name]
        is SymExpr.Neg -> evalNumeric(expr.expr, env)?.let { -it }
        is SymExpr.Add -> {
            val l = evalNumeric(expr.left, env) ?: return null
            val r = evalNumeric(expr.right, env) ?: return null
            l + r
        }
        is SymExpr.Sub -> {
            val l = evalNumeric(expr.left, env) ?: return null
            val r = evalNumeric(expr.right, env) ?: return null
            l - r
        }
        is SymExpr.Mul -> {
            val l = evalNumeric(expr.left, env) ?: return null
            val r = evalNumeric(expr.right, env) ?: return null
            l * r
        }
        is SymExpr.Div -> {
            val l = evalNumeric(expr.left, env) ?: return null
            val r = evalNumeric(expr.right, env) ?: return null
            if (abs(r) < 1e-15) null else l / r
        }
        is SymExpr.Pow -> {
            val b = evalNumeric(expr.base, env) ?: return null
            val e = evalNumeric(expr.exp, env) ?: return null
            b.pow(e).takeIf { it.isFinite() }
        }
        is SymExpr.Func -> {
            val a = evalNumeric(expr.arg, env) ?: return null
            when (expr.name) {
                "sin" -> sin(a)
                "cos" -> cos(a)
                "tan" -> tan(a)
                "ln" -> if (a > 0.0) ln(a) else null
                "sqrt" -> if (a >= 0.0) sqrt(a) else null
                "exp" -> exp(a)
                "abs" -> abs(a)
                else -> null
            }?.takeIf { it.isFinite() }
        }
    }

    // -------------------------------------------------------------------------
    // Recursive Descent Parser (with implicit multiplication support)
    // -------------------------------------------------------------------------

    fun parse(input: String): SymExpr? {
        val tokens = tokenize(input) ?: return null
        if (tokens.isEmpty()) return null
        val parser = Parser(tokens)
        val expr = parser.parseAddSub() ?: return null
        return if (parser.isAtEnd()) expr else null
    }

    private sealed interface Token {
        data class Num(val value: Double) : Token
        data class Ident(val name: String) : Token
        data class Op(val ch: Char) : Token
        data object LParen : Token
        data object RParen : Token
    }

    private val KNOWN_FUNCS = setOf("sin", "cos", "tan", "ln", "sqrt", "exp", "abs")

    private fun tokenize(input: String): List<Token>? {
        val raw = ArrayList<Token>()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch.isWhitespace() -> i++
                ch.isDigit() || (ch == '.' && i + 1 < input.length && input[i + 1].isDigit()) -> {
                    var j = i
                    var seenDot = false
                    while (j < input.length && (input[j].isDigit() || (!seenDot && input[j] == '.'))) {
                        if (input[j] == '.') seenDot = true
                        j++
                    }
                    val num = input.substring(i, j).toDoubleOrNull() ?: return null
                    raw.add(Token.Num(num))
                    i = j
                }
                ch.isLetter() -> {
                    var j = i
                    while (j < input.length && input[j].isLetter()) j++
                    val word = input.substring(i, j)
                    if (word in KNOWN_FUNCS || word == "pi") {
                        raw.add(Token.Ident(word))
                    } else {
                        // Split adjacent letters (e.g. "ax" -> "a", "x")
                        for (c in word) {
                            raw.add(Token.Ident(c.toString()))
                        }
                    }
                    i = j
                }
                ch == '(' -> {
                    raw.add(Token.LParen)
                    i++
                }
                ch == ')' -> {
                    raw.add(Token.RParen)
                    i++
                }
                ch in setOf('+', '-', '*', '/', '^') -> {
                    raw.add(Token.Op(ch))
                    i++
                }
                else -> return null
            }
        }

        // Insert implicit '*' tokens where needed (e.g. 3x -> 3*x, 2sin(x) -> 2*sin(x), (x+1)(x-1) -> (x+1)*(x-1))
        val out = ArrayList<Token>(raw.size + 4)
        for (idx in raw.indices) {
            val curr = raw[idx]
            if (idx > 0) {
                val prev = raw[idx - 1]
                val prevCanMul = prev is Token.Num || prev is Token.RParen ||
                    (prev is Token.Ident && prev.name !in KNOWN_FUNCS)
                val currCanMul = curr is Token.LParen || curr is Token.Ident || curr is Token.Num
                if (prevCanMul && currCanMul) {
                    out.add(Token.Op('*'))
                }
            }
            out.add(curr)
        }
        return out
    }

    private class Parser(private val tokens: List<Token>) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= tokens.size
        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun consume(): Token = tokens[pos++]

        fun parseAddSub(): SymExpr? {
            var left = parseMulDiv() ?: return null
            while (true) {
                val t = peek()
                if (t is Token.Op && (t.ch == '+' || t.ch == '-')) {
                    consume()
                    val right = parseMulDiv() ?: return null
                    left = if (t.ch == '+') SymExpr.Add(left, right) else SymExpr.Sub(left, right)
                } else {
                    break
                }
            }
            return left
        }

        private fun parseMulDiv(): SymExpr? {
            var left = parseUnary() ?: return null
            while (true) {
                val t = peek()
                if (t is Token.Op && (t.ch == '*' || t.ch == '/')) {
                    consume()
                    val right = parseUnary() ?: return null
                    left = if (t.ch == '*') SymExpr.Mul(left, right) else SymExpr.Div(left, right)
                } else {
                    break
                }
            }
            return left
        }

        private fun parseUnary(): SymExpr? {
            val t = peek()
            if (t is Token.Op && t.ch == '-') {
                consume()
                val operand = parseUnary() ?: return null
                return SymExpr.Neg(operand)
            }
            if (t is Token.Op && t.ch == '+') {
                consume()
                return parseUnary()
            }
            return parsePower()
        }

        private fun parsePower(): SymExpr? {
            val base = parsePrimary() ?: return null
            val t = peek()
            if (t is Token.Op && t.ch == '^') {
                consume()
                val exp = parseUnary() ?: return null
                return SymExpr.Pow(base, exp)
            }
            return base
        }

        private fun parsePrimary(): SymExpr? {
            val t = peek() ?: return null
            return when (t) {
                is Token.Num -> {
                    consume()
                    SymExpr.Num(t.value)
                }
                is Token.Ident -> {
                    consume()
                    if (t.name in KNOWN_FUNCS) {
                        if (peek() == Token.LParen) {
                            consume()
                            val arg = parseAddSub() ?: return null
                            if (peek() != Token.RParen) return null
                            consume()
                            SymExpr.Func(t.name, arg)
                        } else {
                            // Bare argument like "sin x" or "cos x"
                            val arg = parsePrimary() ?: return null
                            SymExpr.Func(t.name, arg)
                        }
                    } else if (t.name == "e" || t.name == "pi") {
                        SymExpr.Const(t.name)
                    } else {
                        SymExpr.Var(t.name)
                    }
                }
                is Token.LParen -> {
                    consume()
                    val inner = parseAddSub() ?: return null
                    if (peek() != Token.RParen) return null
                    consume()
                    inner
                }
                else -> null
            }
        }
    }

    // -------------------------------------------------------------------------
    // Utilities
    // -------------------------------------------------------------------------

    private fun dependsOn(expr: SymExpr, v: String): Boolean = when (expr) {
        is SymExpr.Num, is SymExpr.Const -> false
        is SymExpr.Var -> expr.name == v
        is SymExpr.Neg -> dependsOn(expr.expr, v)
        is SymExpr.Add -> dependsOn(expr.left, v) || dependsOn(expr.right, v)
        is SymExpr.Sub -> dependsOn(expr.left, v) || dependsOn(expr.right, v)
        is SymExpr.Mul -> dependsOn(expr.left, v) || dependsOn(expr.right, v)
        is SymExpr.Div -> dependsOn(expr.left, v) || dependsOn(expr.right, v)
        is SymExpr.Pow -> dependsOn(expr.base, v) || dependsOn(expr.exp, v)
        is SymExpr.Func -> dependsOn(expr.arg, v)
    }

    private fun findPrimaryVariable(expr: SymExpr): String? = when (expr) {
        is SymExpr.Var -> expr.name
        is SymExpr.Neg -> findPrimaryVariable(expr.expr)
        is SymExpr.Add -> findPrimaryVariable(expr.left) ?: findPrimaryVariable(expr.right)
        is SymExpr.Sub -> findPrimaryVariable(expr.left) ?: findPrimaryVariable(expr.right)
        is SymExpr.Mul -> findPrimaryVariable(expr.left) ?: findPrimaryVariable(expr.right)
        is SymExpr.Div -> findPrimaryVariable(expr.left) ?: findPrimaryVariable(expr.right)
        is SymExpr.Pow -> findPrimaryVariable(expr.base) ?: findPrimaryVariable(expr.exp)
        is SymExpr.Func -> findPrimaryVariable(expr.arg)
        else -> null
    }

    private fun isZero(expr: SymExpr): Boolean = expr is SymExpr.Num && abs(expr.value) < 1e-12
    private fun isOne(expr: SymExpr): Boolean = expr is SymExpr.Num && abs(expr.value - 1.0) < 1e-12
    private fun isMinusOne(expr: SymExpr): Boolean = expr is SymExpr.Num && abs(expr.value + 1.0) < 1e-12

    private fun stripTrailingEquals(raw: String): String {
        var s = raw.trim()
        val eqIdx = s.lastIndexOf('=')
        if (eqIdx >= 0) {
            val left = s.substring(0, eqIdx).trim()
            val right = s.substring(eqIdx + 1).trim()
            if (left.isNotEmpty() && (right.isEmpty() || right == "?")) {
                s = left
            }
        }
        s = s.trimEnd('=', '≈', '→', ' ')
        if (s.endsWith("->")) s = s.dropLast(2).trim()
        return s
    }

    private fun normalizeForAst(raw: String): String {
        var s = raw.trim()
            .replace('×', '*')
            .replace('·', '*')
            .replace('•', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace('–', '-')
            .replace('—', '-')
            .replace('[', '(')
            .replace(']', ')')
            .replace('{', '(')
            .replace('}', ')')
            .replace("π", "pi")
            .replace("√(", "sqrt(")
        s = s.replace("²", "^2").replace("³", "^3").replace("⁴", "^4")
        return s
    }

    private fun splitDifferential(body: String): Pair<String, String> {
        val trimmed = body.trim()
        val match = TRAILING_DIFF_REGEX.find(trimmed)
        if (match != null) {
            val integrand = trimmed.substring(0, match.range.first).trim()
            val variable = match.groupValues[1].lowercase()
            if (integrand.isNotEmpty()) return integrand to variable
        }
        return trimmed to "x"
    }

    internal fun splitTopLevelArgs(argList: String): List<String> {
        val result = ArrayList<String>()
        var depth = 0
        var start = 0
        for (i in argList.indices) {
            when (argList[i]) {
                '(' -> depth++
                ')' -> depth--
                ',' -> if (depth == 0) {
                    result.add(argList.substring(start, i).trim())
                    start = i + 1
                }
            }
        }
        result.add(argList.substring(start).trim())
        return result
    }
}
