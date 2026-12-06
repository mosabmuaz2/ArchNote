package com.archnote.core.math

import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class VariableBinding(
    val name: String,
    val value: Double,
    val formattedValue: String,
)

data class ParsedAssignment(
    val variableName: String,
    val rhsExpression: String,
)

data class SubstitutionResult(
    val substitutedExpression: String,
    val usedVariables: List<VariableBinding>,
)

/**
 * Lightweight thread-safe per-page variable memory (`F = 100`, `a = 4.5`, `q = 12`).
 * Supports single-letter ASCII variable names excluding reserved constants (`e`, `pi`) and
 * substitutes them into subsequent equations on the same page without touching multi-letter
 * function names like `cos`, `sin`, `tan`, `sqrt`, `abs`, `log10`, `ln`, or `pi`.
 */
@Singleton
class PageVariableRegistry @Inject constructor() {

    private val lock = Any()
    private val pageVariables = HashMap<String, LinkedHashMap<String, Double>>()

    fun isValidVariableName(name: String): Boolean {
        if (name.length != 1) return false
        val ch = name[0]
        if (ch !in 'A'..'Z' && ch !in 'a'..'z') return false
        return name !in RESERVED_NAMES
    }

    fun register(pageId: String, name: String, value: Double): Boolean {
        if (pageId.isBlank() || !isValidVariableName(name) || !value.isFinite()) return false
        synchronized(lock) {
            val map = pageVariables.getOrPut(pageId) { LinkedHashMap() }
            map[name] = value
        }
        return true
    }

    fun registerAll(pageId: String, values: Map<String, Double>) {
        if (pageId.isBlank() || values.isEmpty()) return
        synchronized(lock) {
            val map = pageVariables.getOrPut(pageId) { LinkedHashMap() }
            for ((k, v) in values) {
                if (isValidVariableName(k) && v.isFinite()) {
                    map[k] = v
                }
            }
        }
    }

    fun get(pageId: String, name: String): Double? = synchronized(lock) {
        pageVariables[pageId]?.get(name)
    }

    fun getAll(pageId: String): Map<String, Double> = synchronized(lock) {
        pageVariables[pageId]?.toMap() ?: emptyMap()
    }

    fun clearPage(pageId: String) {
        synchronized(lock) {
            pageVariables.remove(pageId)
        }
    }

    fun parseAssignment(rawText: String): ParsedAssignment? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null
        val eqIdx = trimmed.indexOf('=')
        if (eqIdx <= 0) return null
        val lhs = trimmed.substring(0, eqIdx).trim()
        if (!isValidVariableName(lhs)) return null
        var rhs = trimmed.substring(eqIdx + 1).trim()
        rhs = rhs.trimEnd('=', '≈', '→', '?', ' ')
        rhs = stripOptionalUnitSuffix(rhs)
        if (rhs.isBlank()) return null
        return ParsedAssignment(variableName = lhs, rhsExpression = rhs)
    }

    fun substitute(pageId: String, sanitizedExpression: String): SubstitutionResult {
        val bindings = getAll(pageId)
        if (bindings.isEmpty() || sanitizedExpression.isBlank()) {
            return SubstitutionResult(sanitizedExpression, emptyList())
        }

        val expanded = insertImplicitMultiplicationForVariables(sanitizedExpression, bindings.keys)
        val usedByName = LinkedHashMap<String, VariableBinding>()
        val out = StringBuilder(expanded.length + 16)

        var i = 0
        while (i < expanded.length) {
            val ch = expanded[i]
            if (ch.isAsciiLetter()) {
                var j = i + 1
                while (j < expanded.length && expanded[j].isAsciiLetterOrDigit()) {
                    j++
                }
                val token = expanded.substring(i, j)
                if (token.length == 1 && token !in RESERVED_NAMES) {
                    val resolved = resolveBinding(bindings, token)
                    if (resolved != null) {
                        val (boundName, boundVal) = resolved
                        val formatted = MathExpressionSanitizer.formatResult(boundVal)
                            ?: boundVal.toString()
                        val literal = formatLiteralForMxParser(boundVal)
                        out.append(if (boundVal < 0.0) "($literal)" else literal)
                        if (boundName !in usedByName) {
                            usedByName[boundName] = VariableBinding(
                                name = boundName,
                                value = boundVal,
                                formattedValue = formatted,
                            )
                        }
                        i = j
                        continue
                    }
                }
                out.append(token)
                i = j
            } else {
                out.append(ch)
                i++
            }
        }

        return SubstitutionResult(
            substitutedExpression = out.toString(),
            usedVariables = usedByName.values.toList(),
        )
    }

    fun extractVariablesFromText(text: String): Map<String, Double> {
        if (text.isBlank()) return emptyMap()
        val found = LinkedHashMap<String, Double>()
        val segments = text.split('\n', ',', ';')
        for (segment in segments) {
            val parsed = parseAssignment(segment) ?: continue
            val sanitizedRhs = MathExpressionSanitizer.sanitize(parsed.rhsExpression)
            val numeric = sanitizedRhs.toDoubleOrNull() ?: continue
            if (numeric.isFinite()) {
                found[parsed.variableName] = numeric
            }
        }
        return found
    }

    private fun resolveBinding(
        bindings: Map<String, Double>,
        token: String,
    ): Pair<String, Double>? {
        bindings[token]?.let { return token to it }
        val lower = token.lowercase(Locale.ROOT)
        val upper = token.uppercase(Locale.ROOT)
        val lowerVal = bindings[lower]
        val upperVal = bindings[upper]
        return when {
            lowerVal != null && upperVal == null -> lower to lowerVal
            upperVal != null && lowerVal == null -> upper to upperVal
            else -> null
        }
    }

    private fun insertImplicitMultiplicationForVariables(
        expr: String,
        variableNames: Set<String>,
    ): String {
        val activeChars = HashSet<Char>()
        for (name in variableNames) {
            if (name.length == 1) {
                activeChars.add(name[0].lowercaseChar())
                activeChars.add(name[0].uppercaseChar())
            }
        }
        if (activeChars.isEmpty()) return expr

        val preSplit = VAR_BEFORE_FUNC_REGEX.replace(expr) { match ->
            val v = match.groupValues[1]
            if (v.length == 1 && v[0] in activeChars && v !in RESERVED_NAMES) {
                "$v*"
            } else {
                v
            }
        }

        val out = StringBuilder(preSplit.length + 8)
        var i = 0
        while (i < preSplit.length) {
            val ch = preSplit[i]
            if (ch.isAsciiLetter()) {
                var j = i + 1
                while (j < preSplit.length && preSplit[j].isAsciiLetterOrDigit()) {
                    j++
                }
                val token = preSplit.substring(i, j)
                val isSingleKnownVar = token.length == 1 &&
                    token !in RESERVED_NAMES &&
                    token[0] in activeChars

                if (isSingleKnownVar) {
                    if (out.isNotEmpty()) {
                        val prev = out[out.length - 1]
                        if (prev.isDigit() || prev == ')') {
                            out.append('*')
                        }
                    }
                    out.append(token)
                    if (j < preSplit.length) {
                        val next = preSplit[j]
                        if (next.isDigit() || next == '(' || next.isAsciiLetter()) {
                            out.append('*')
                        }
                    }
                } else {
                    out.append(token)
                }
                i = j
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    private fun stripOptionalUnitSuffix(rhs: String): String {
        val match = TRAILING_UNIT_REGEX.matchEntire(rhs) ?: return rhs
        return match.groupValues[1].trim()
    }

    private fun formatLiteralForMxParser(value: Double): String {
        val rounded = MathExpressionSanitizer.formatResult(value)
        if (rounded != null && rounded.toDoubleOrNull() != null && kotlin.math.abs(rounded.toDouble() - value) < 1e-9) {
            return rounded
        }
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
            .let { if (it == "-0") "0" else it }
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'A'..'Z' || this in 'a'..'z'
    private fun Char.isAsciiLetterOrDigit(): Boolean = isAsciiLetter() || this in '0'..'9'

    companion object {
        val RESERVED_NAMES: Set<String> = setOf("e", "E", "pi", "PI", "Pi", "pI")
        private val TRAILING_UNIT_REGEX = Regex("^(.+?)\\s*(?:kN|N|mm|cm|m|rad|°)\\s*$", RegexOption.IGNORE_CASE)
        private val VAR_BEFORE_FUNC_REGEX = Regex(
            "(?<![A-Za-z])([A-Za-z])(?=(?:asin|acos|atan|sin|cos|tan|sqrt|log10|ln|abs|pi)\\b)",
        )
    }
}
