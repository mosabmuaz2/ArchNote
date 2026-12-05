package com.archnote.core.sketch

enum class ParagraphDirection {
    LTR,
    RTL,
}

/**
 * Pure-JVM Unicode Bidirectional paragraph direction detector (UAX #9 P2-P3) and bullet-list helper.
 */
object BidiTextHelper {
    const val BULLET_PREFIX: String = "• "

    /**
     * Resolves paragraph base direction per Unicode Bidi P2-P3 by scanning for the first strong
     * directional code point (ignoring whitespace, punctuation, digits, and bullet markers).
     */
    fun detectParagraphDirection(paragraph: String): ParagraphDirection {
        var i = 0
        while (i < paragraph.length) {
            val cp = paragraph.codePointAt(i)
            when (Character.getDirectionality(cp)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return ParagraphDirection.RTL

                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return ParagraphDirection.LTR
            }
            i += Character.charCount(cp)
        }
        return ParagraphDirection.LTR
    }

    fun detectParagraphDirections(text: String): List<ParagraphDirection> =
        text.split('\n').map { detectParagraphDirection(it) }

    fun detectDocumentDirection(text: String): ParagraphDirection {
        for (line in text.split('\n')) {
            var i = 0
            while (i < line.length) {
                val cp = line.codePointAt(i)
                when (Character.getDirectionality(cp)) {
                    Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                    Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return ParagraphDirection.RTL

                    Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return ParagraphDirection.LTR
                }
                i += Character.charCount(cp)
            }
        }
        return ParagraphDirection.LTR
    }

    fun isBulletList(text: String): Boolean {
        val nonBlank = text.split('\n').filter { it.isNotBlank() }
        if (nonBlank.isEmpty()) return false
        return nonBlank.all { line ->
            line.startsWith(BULLET_PREFIX) || line.trimStart().startsWith(BULLET_PREFIX)
        }
    }

    fun toggleBulletList(text: String): String {
        if (text.isBlank()) return BULLET_PREFIX
        val lines = text.split('\n')
        return if (isBulletList(text)) {
            lines.joinToString("\n") { line ->
                when {
                    line.startsWith(BULLET_PREFIX) -> line.removePrefix(BULLET_PREFIX)
                    line.trimStart().startsWith(BULLET_PREFIX) -> {
                        val trimmed = line.trimStart()
                        val lead = line.substring(0, line.length - trimmed.length)
                        lead + trimmed.removePrefix(BULLET_PREFIX)
                    }
                    else -> line
                }
            }
        } else {
            lines.joinToString("\n") { line ->
                if (line.isBlank()) line
                else if (line.startsWith(BULLET_PREFIX)) line
                else BULLET_PREFIX + line
            }
        }
    }
}
