package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-JVM normalizer converting noisy ML Kit handwriting output into clean mXparser syntax,
 * plus floating-point noise-free result formatting.
 */
object MathExpressionSanitizer {

    private val SUPERSCRIPT_MAP = mapOf(
        '⁰' to '0',
        '¹' to '1',
        '²' to '2',
        '³' to '3',
        '⁴' to '4',
        '⁵' to '5',
        '⁶' to '6',
        '⁷' to '7',
        '⁸' to '8',
        '⁹' to '9',
        '⁻' to '-',
    )

    private val SUPERSCRIPT_REGEX = Regex("[⁰¹²³⁴⁵⁶⁷⁸⁹⁻]+")
    private val DECIMAL_COMMA_REGEX = Regex("(\\d),(\\d)")
    private val MULTIPLY_X_REGEX = Regex(
        "(\\d|\\)|pi)\\s*[xX]\\s*(?=[-\\d(√]|sqrt|sin|cos|tan|asin|acos|atan|ln|log10|abs|pi)",
    )
    private val SQRT_TOKEN_REGEX = Regex("√\\s*(\\d+(?:\\.\\d+)?(?:\\^\\d+(?:\\.\\d+)?)?|pi)")
    private val BARE_FUNC_ARG_REGEX = Regex(
        "\\b(asin|acos|atan|sin|cos|tan|sqrt|log10|ln|abs)\\s*(-?\\d+(?:\\.\\d+)?|pi)\\b(?!\\s*\\()",
    )
    private val IMPLICIT_DIGIT_PAREN_REGEX = Regex("(?<!log1)(\\d)\\s*\\(")
    private val IMPLICIT_PAREN_DIGIT_REGEX = Regex("\\)\\s*(\\d)")
    private val IMPLICIT_PAREN_PAREN_REGEX = Regex("\\)\\s*\\(")
    private val IMPLICIT_PREFIX_FUNC_REGEX = Regex(
        "(\\d|\\))\\s*(asin|acos|atan|sin|cos|tan|sqrt|log10|ln|abs|pi|e(?![A-Za-z]))",
    )
    private val IMPLICIT_PI_RIGHT_REGEX = Regex("\\bpi\\s*(\\d|\\()")
    private val PREVIEW_TRIG_DEG_REGEX = Regex("\\b(sin|cos|tan)\\((-?\\d+(?:\\.\\d+)?)\\)")

    private val OCR_COS_REGEX = Regex("(?<![A-Za-z])c[0oO][s5](?![A-Za-z])", RegexOption.IGNORE_CASE)
    private val OCR_SIN_REGEX = Regex("(?<![A-Za-z])(?:5in|s1n|51n|sin)(?![A-Za-z])", RegexOption.IGNORE_CASE)
    private val OCR_TAN_REGEX = Regex("(?<![A-Za-z])(?:t4n|7an|tan)(?![A-Za-z])", RegexOption.IGNORE_CASE)
    private val OCR_SQRT_REGEX = Regex("(?<![A-Za-z])(?:5qrt|sqrf|sqrt)(?![A-Za-z])", RegexOption.IGNORE_CASE)
    private val OCR_LOG_REGEX = Regex("(?<![A-Za-z])(?:l0g|1og|log)(?=\\s*\\()", RegexOption.IGNORE_CASE)
    private val OCR_LN_REGEX = Regex("(?<![A-Za-z])1n(?=\\s*\\()", RegexOption.IGNORE_CASE)

    private val INVERSE_SIN_REGEX = Regex("arcsin|sin\\s*\\^\\s*\\(?-1\\)?", RegexOption.IGNORE_CASE)
    private val INVERSE_COS_REGEX = Regex("arccos|cos\\s*\\^\\s*\\(?-1\\)?", RegexOption.IGNORE_CASE)
    private val INVERSE_TAN_REGEX = Regex("arctan|tan\\s*\\^\\s*\\(?-1\\)?", RegexOption.IGNORE_CASE)
    private val FUNCTION_OR_CONST_REGEX = Regex("\\b(?:asin|acos|atan|sin|cos|tan|sqrt|log10|ln|abs|pi|int|der)\\b")
    private val DEFINITE_INTEGRAL_REGEX = Regex(
        "^∫_\\s*(?:\\{([^}]+)\\}|\\(([^)]+)\\)|([^\\s^]+))\\s*\\^\\s*(?:\\{([^}]+)\\}|\\(([^)]+)\\)|([^\\s]+))\\s+(.+)$",
    )
    private val INT_CALL_REGEX = Regex("^int\\s*\\((.+)\\)$", RegexOption.IGNORE_CASE)
    private val DER_CALL_REGEX = Regex("^der\\s*\\((.+)\\)$", RegexOption.IGNORE_CASE)
    private val ABS_BAR_REGEX = Regex("\\|([^|]+)\\|")

    fun sanitize(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""

        // Strip trailing '=' / '≈' / '→' / '->' and anything after a trailing '='
        val eqIdx = s.lastIndexOf('=')
        if (eqIdx >= 0) {
            val left = s.substring(0, eqIdx).trim()
            val right = s.substring(eqIdx + 1).trim()
            if (left.isNotEmpty() && (right.isEmpty() || right == "?")) {
                s = left
            } else if (left.isEmpty() && right.isNotEmpty()) {
                s = right
            }
        }
        s = s.trimEnd('=', '≈', '→', ' ')
        if (s.endsWith("->")) s = s.dropLast(2).trim()
        if (s.isEmpty()) return ""

        // Definite integral shorthand: ∫_a^b f(x) dx -> int(f(x), x, a, b)
        DEFINITE_INTEGRAL_REGEX.matchEntire(s)?.let { m ->
            val lowerRaw = m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
            val upperRaw = m.groupValues[4].ifEmpty { m.groupValues[5].ifEmpty { m.groupValues[6] } }
            val bodyRaw = m.groupValues[7]
            val (integrandRaw, diffVar) = Math2DLayoutParser.splitDifferential(bodyRaw)
            if (integrandRaw.isNotBlank()) {
                val sanIntegrand = sanitizeWithBoundVariable(integrandRaw, diffVar)
                val sanLower = sanitize(lowerRaw)
                val sanUpper = sanitize(upperRaw)
                if (sanIntegrand.isNotBlank() && sanLower.isNotBlank() && sanUpper.isNotBlank()) {
                    return "int($sanIntegrand,$diffVar,$sanLower,$sanUpper)"
                }
            }
        }

        // Preserve top-level argument commas in mXparser calculus calls: int(f, x, a, b) & der(f, x, x0)
        INT_CALL_REGEX.matchEntire(s)?.let { m ->
            val args = SymbolicCalculusEngine.splitTopLevelArgs(m.groupValues[1])
            if (args.size == 4) {
                val v = args[1].trim()
                if (v.length == 1 && v[0].isLetter()) {
                    val sanBody = sanitizeWithBoundVariable(args[0], v)
                    val sanA = sanitize(args[2])
                    val sanB = sanitize(args[3])
                    if (sanBody.isNotBlank() && sanA.isNotBlank() && sanB.isNotBlank()) {
                        return "int($sanBody,$v,$sanA,$sanB)"
                    }
                }
            }
        }
        DER_CALL_REGEX.matchEntire(s)?.let { m ->
            val args = SymbolicCalculusEngine.splitTopLevelArgs(m.groupValues[1])
            if (args.size == 3) {
                val v = args[1].trim()
                if (v.length == 1 && v[0].isLetter()) {
                    val sanBody = sanitizeWithBoundVariable(args[0], v)
                    val sanX0 = sanitize(args[2])
                    if (sanBody.isNotBlank() && sanX0.isNotBlank()) {
                        return "der($sanBody,$v,$sanX0)"
                    }
                }
            }
        }

        // Convert absolute value bars |expr| -> abs(expr)
        var absPrev: String
        do {
            absPrev = s
            s = ABS_BAR_REGEX.replace(s, "abs($1)")
        } while (s != absPrev)

        // Strip degree markers before normalizing functions
        s = s.replace("°", "")

        // Normalize Unicode superscripts (e.g. 5² -> 5^2, 10⁻² -> 10^(-2))
        s = SUPERSCRIPT_REGEX.replace(s) { match ->
            val mapped = buildString {
                for (ch in match.value) {
                    append(SUPERSCRIPT_MAP[ch] ?: ch)
                }
            }
            if (mapped.startsWith("-") && mapped.length > 1) {
                "^($mapped)"
            } else {
                "^$mapped"
            }
        }

        // Normalize operator symbols & grouping delimiters
        s = s
            .replace('×', '*')
            .replace('·', '*')
            .replace('•', '*')
            .replace('∙', '*')
            .replace('∗', '*')
            .replace('÷', '/')
            .replace(':', '/')
            .replace('−', '-')
            .replace('–', '-')
            .replace('—', '-')
            .replace('‒', '-')
            .replace('[', '(')
            .replace(']', ')')
            .replace('{', '(')
            .replace('}', ')')
            .replace("π", "pi")

        // Inverse trig & common OCR misreads
        s = INVERSE_SIN_REGEX.replace(s, "asin")
        s = INVERSE_COS_REGEX.replace(s, "acos")
        s = INVERSE_TAN_REGEX.replace(s, "atan")
        s = OCR_COS_REGEX.replace(s, "cos")
        s = OCR_SIN_REGEX.replace(s, "sin")
        s = OCR_TAN_REGEX.replace(s, "tan")
        s = OCR_SQRT_REGEX.replace(s, "sqrt")
        s = OCR_LN_REGEX.replace(s, "ln")
        s = OCR_LOG_REGEX.replace(s, "log")

        // Normalize single-argument log(...) to log10(...) for mXparser
        s = convertSingleArgLogToLog10(s)

        // German decimal comma -> dot (e.g. 3,5 -> 3.5)
        s = DECIMAL_COMMA_REGEX.replace(s, "$1.$2")

        // Handwritten 'x' / 'X' between numeric/paren tokens -> '*'
        var prev: String
        do {
            prev = s
            s = MULTIPLY_X_REGEX.replace(s, "$1*")
        } while (s != prev)

        // Square root glyph normalization: √(x) and √number
        s = s.replace(Regex("√\\s*\\("), "sqrt(")
        s = SQRT_TOKEN_REGEX.replace(s) { "sqrt(${it.groupValues[1]})" }

        // Wrap bare trig/sqrt arguments like "cos 30" or "cos30" -> "cos(30)"
        s = BARE_FUNC_ARG_REGEX.replace(s) { "${it.groupValues[1]}(${it.groupValues[2]})" }

        // Implicit multiplication (e.g. 2(3+4) -> 2*(3+4), 100cos(30) -> 100*cos(30), 2pi -> 2*pi)
        s = IMPLICIT_DIGIT_PAREN_REGEX.replace(s, "$1*(")
        s = IMPLICIT_PAREN_DIGIT_REGEX.replace(s, ")*$1")
        s = IMPLICIT_PAREN_PAREN_REGEX.replace(s, ")*(")
        s = IMPLICIT_PREFIX_FUNC_REGEX.replace(s, "$1*$2")
        s = IMPLICIT_PI_RIGHT_REGEX.replace(s, "pi*$1")

        // Remove spaces around operators/parens for deterministic mXparser input
        s = s.replace(Regex("\\s+"), "")

        // Balance missing closing parentheses at the end if any
        val openCount = s.count { it == '(' }
        val closeCount = s.count { it == ')' }
        if (openCount > closeCount) {
            s += ")".repeat(openCount - closeCount)
        }

        return s
    }

    private fun sanitizeWithBoundVariable(expr: String, variable: String): String {
        val base = sanitize(expr)
        if (base.isEmpty() || variable.length != 1) return base
        val v = variable[0]
        val out = StringBuilder(base.length + 4)
        for (i in base.indices) {
            val ch = base[i]
            val isStandaloneVar = ch == v &&
                (i == 0 || !base[i - 1].isLetter()) &&
                (i == base.lastIndex || !base[i + 1].isLetter())
            if (isStandaloneVar) {
                if (out.isNotEmpty()) {
                    val prev = out[out.length - 1]
                    if (prev.isDigit() || prev == ')') {
                        out.append('*')
                    }
                }
                out.append(ch)
                if (i + 1 < base.length) {
                    val next = base[i + 1]
                    if (next.isDigit() || next == '(') {
                        out.append('*')
                    }
                }
            } else {
                out.append(ch)
            }
        }
        return out.toString()
    }

    /**
     * Returns true when [sanitized] contains at least one operator, function, or constant (`pi`),
     * so Auto `=` ignores lone handwritten numbers like `5=`.
     */
    fun isNonTrivialMathExpression(sanitized: String): Boolean {
        if (sanitized.isBlank()) return false
        if (FUNCTION_OR_CONST_REGEX.containsMatchIn(sanitized)) return true
        for (i in sanitized.indices) {
            val ch = sanitized[i]
            when (ch) {
                '+', '*', '/', '^', '!' -> return true
                '-' -> {
                    if (i > 0) {
                        val prev = sanitized[i - 1]
                        if (prev.isDigit() || prev == ')' || prev.isLetter()) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    fun formatPreview(sanitized: String, angleMode: MathAngleMode): String {
        var preview = sanitized
            .replace("sqrt(", "√(")
            .replace("pi", "π")
            .replace("*", "·")
        if (angleMode == MathAngleMode.DEG) {
            preview = PREVIEW_TRIG_DEG_REGEX.replace(preview) { "${it.groupValues[1]}(${it.groupValues[2]}°)" }
        }
        return preview
    }

    /**
     * Formats [value] cleanly up to 4 decimal places, stripping trailing `.0` and floating-point noise
     * (e.g. `6.0` -> `"6"`, `0.5000000000000001` -> `"0.5"`, `103.9230484` -> `"103.923"`).
     */
    @Volatile
    var defaultDecimalPlaces: Int = 4

    fun formatResult(value: Double, decimalPlaces: Int = defaultDecimalPlaces): String? {
        if (!value.isFinite()) return null
        if (abs(value) < 1e-12) return "0"
        val scale = decimalPlaces.coerceIn(1, 8)

        val absVal = abs(value)
        if (absVal < 1e-4 || absVal >= 1e9) {
            val rawSci = String.format(Locale.ROOT, "%.${scale}e", value)
            val parts = rawSci.split('e', 'E')
            if (parts.size == 2) {
                val mantissa = parts[0].trimEnd('0').trimEnd('.')
                val exp = parts[1].toIntOrNull()
                if (exp != null) {
                    return "${mantissa}e$exp"
                }
            }
            return rawSci
        }

        val bd = BigDecimal.valueOf(value)
            .setScale(scale, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0") "0" else plain
    }

    private fun convertSingleArgLogToLog10(input: String): String {
        val out = StringBuilder(input.length + 8)
        var i = 0
        while (i < input.length) {
            if (input.startsWith("log(", i) &&
                (i == 0 || !input[i - 1].isLetterOrDigit())
            ) {
                var depth = 0
                var hasCommaAtTop = false
                var j = i + 3
                while (j < input.length) {
                    when (input[j]) {
                        '(' -> depth++
                        ')' -> {
                            depth--
                            if (depth == 0) break
                        }
                        ',' -> if (depth == 1) hasCommaAtTop = true
                    }
                    j++
                }
                if (!hasCommaAtTop) {
                    out.append("log10(")
                    i += 4
                    continue
                }
            }
            out.append(input[i])
            i++
        }
        return out.toString()
    }
}
