package com.archnote.core.model

import java.text.Normalizer
import java.util.Locale

enum class SearchMatchSource(val badgeLabel: String) {
    HANDWRITING("Handwriting"),
    PDF("PDF"),
    TEXT("Text"),
    STICKY_NOTE("Sticky Note"),
    OUTLINE("Outline"),
    ;

    companion object {
        fun fromStored(raw: String): SearchMatchSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TEXT
    }
}

enum class LibrarySortOrder(val label: String) {
    LAST_MODIFIED("Last Modified"),
    NAME_AZ("Name A–Z"),
    DATE_CREATED("Date Created"),
}

data class SearchPageHit(
    val notebookId: String,
    val notebookTitle: String,
    val subjectId: String,
    val pageId: String,
    val pageIndex: Int,
    val source: SearchMatchSource,
    val snippet: String,
    val matchedText: String,
)

data class GlobalSearchResults(
    val query: String,
    val matchingFolders: List<Subject> = emptyList(),
    val matchingNotebooks: List<Notebook> = emptyList(),
    val matchingPages: List<SearchPageHit> = emptyList(),
) {
    val isEmpty: Boolean
        get() = matchingFolders.isEmpty() && matchingNotebooks.isEmpty() && matchingPages.isEmpty()
}

data class InDocumentSearchHit(
    val pageId: String,
    val pageIndex: Int,
    val source: SearchMatchSource,
    val snippet: String,
)

/**
 * Pure JVM, 100% offline text normalizer for Arabic, German, and English search indexing & querying
 * (PROJECT_SPEC Phase 6):
 * - Unicode NFKC + root casefold
 * - German: `ß → ss`, `ä/ö/ü` indexed both folded (`a/o/u`) and expanded (`ae/oe/ue`)
 * - Arabic: strip tashkeel (U+064B–U+0652, U+0670) and tatweel (U+0640),
 *   `أ إ آ ٱ → ا`, `ى → ي`, `ة → ه`, `ؤ → و`, `ئ → ي`, Arabic-Indic digits `٠–٩ → 0–9`
 */
object SearchNormalizer {

    private val DIACRITIC_RANGE = Regex("[\u064B-\u0652\u0670\u0640]")
    private val COMBINING_MARKS = Regex("\\p{Mn}+")
    private val TOKEN_SPLIT = Regex("[^\\p{L}\\p{Nd}]+")

    fun normalizeBase(raw: String): String {
        if (raw.isBlank()) return ""
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val sb = StringBuilder(nfkc.length)
        for (ch in nfkc) {
            when (ch) {
                '\u0640', in '\u064B'..'\u0652', '\u0670' -> continue
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى', 'ئ' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                'ß' -> sb.append("ss")
                else -> sb.append(ch.lowercaseChar())
            }
        }
        val stripped = Normalizer.normalize(sb.toString(), Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .replace(DIACRITIC_RANGE, "")
        return stripped.lowercase(Locale.ROOT).trim()
    }

    /**
     * Produces index text containing both base-folded tokens and German umlaut expansions (`ae/oe/ue`)
     * so querying `groesse`, `grosse`, or `größe` all match `Größe`.
     */
    fun normalizeForIndex(raw: String): String {
        if (raw.isBlank()) return ""
        val base = normalizeBase(raw)
        val nfkcLower = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        if (nfkcLower.none { it == 'ä' || it == 'ö' || it == 'ü' }) {
            return base
        }
        val expanded = buildString(nfkcLower.length + 8) {
            for (ch in nfkcLower) {
                when (ch) {
                    'ä' -> append("ae")
                    'ö' -> append("oe")
                    'ü' -> append("ue")
                    'ß' -> append("ss")
                    else -> append(ch)
                }
            }
        }
        val expandedNorm = normalizeBase(expanded)
        return if (expandedNorm == base) base else "$base $expandedNorm"
    }

    fun tokenize(raw: String): List<String> {
        val norm = normalizeBase(raw)
        if (norm.isBlank()) return emptyList()
        return TOKEN_SPLIT.split(norm).filter { it.isNotEmpty() }
    }

    /**
     * Builds a safe SQLite FTS4 prefix query (`tok1* tok2*`) from user input.
     * Returns empty string if no searchable tokens exist.
     */
    fun toFtsPrefixQuery(rawQuery: String): String {
        val tokens = tokenize(rawQuery)
        if (tokens.isEmpty()) return ""
        return tokens.joinToString(" ") { "$it*" }
    }

    /**
     * Pure JVM prefix-AND matcher mirroring SQLite FTS4 `MATCH 'tok1* tok2*'` semantics.
     */
    fun matches(normalizedIndexText: String, rawQuery: String): Boolean {
        val queryTokens = tokenize(rawQuery)
        if (queryTokens.isEmpty()) return false
        val indexTokens = TOKEN_SPLIT.split(normalizedIndexText).filter { it.isNotEmpty() }
        if (indexTokens.isEmpty()) return false
        return queryTokens.all { q ->
            indexTokens.any { idx -> idx.startsWith(q) || idx.contains(q) }
        }
    }

    /**
     * Extracts a clean single-line snippet centered around the first matching query token.
     */
    fun extractSnippet(rawText: String, rawQuery: String, maxChars: Int = 96): String {
        val compact = rawText.replace(Regex("\\s+"), " ").trim()
        if (compact.length <= maxChars) return compact
        val qTokens = tokenize(rawQuery)
        if (qTokens.isEmpty()) return compact.take(maxChars - 1) + "…"
        val lowerCompact = normalizeBase(compact)
        val firstToken = qTokens.first()
        val matchIdx = lowerCompact.indexOf(firstToken).coerceAtLeast(0)
        val approxOrigin = (matchIdx.toFloat() / lowerCompact.length.coerceAtLeast(1) * compact.length).toInt()
        val start = (approxOrigin - maxChars / 3).coerceIn(0, (compact.length - maxChars).coerceAtLeast(0))
        val end = (start + maxChars).coerceAtMost(compact.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < compact.length) "…" else ""
        return prefix + compact.substring(start, end).trim() + suffix
    }
}
