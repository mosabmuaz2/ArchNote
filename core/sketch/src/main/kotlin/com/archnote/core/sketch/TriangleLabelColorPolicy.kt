package com.archnote.core.sketch

import com.archnote.core.model.PaperType
import kotlin.math.abs

/**
 * Deterministic high-contrast color selector for Force & Right-Triangle diagram numeric labels.
 *
 * Guarantees that edge labels (`F = 50 N`, `Fx = 35.36 N`, `α = 45°`, etc.) ALWAYS render in a
 * distinct, high-contrast color different from the diagram stroke color on both light paper and
 * Smart Dark Paper, while storing original true ink colors for export.
 */
object TriangleLabelColorPolicy {
    const val ENGINEERING_ROYAL_BLUE: Int = 0xFF1D4ED8.toInt()
    const val DEEP_CRIMSON: Int = 0xFFB91C1C.toInt()
    const val DEEP_INK_NAVY: Int = 0xFF0F172A.toInt()
    const val DEEP_EMERALD: Int = 0xFF0F766E.toInt()
    const val AMBER_DARK: Int = 0xFFB45309.toInt()

    private const val LIGHT_PAPER_BG_ARGB: Int = 0xFFFAF8F5.toInt()

    /**
     * Selects the true (light-paper) contrasting label color for a diagram drawn in [diagramTrueColorArgb].
     *
     * - Black / Dark Charcoal / Neutral Gray -> Engineering Royal Blue (`#1D4ED8`)
     * - Green / Teal (OKLCH hue 115°..205°) -> Deep Ink Navy (`#0F172A`)
     * - Blue / Indigo / Violet (OKLCH hue 205°..315°) -> Deep Crimson (`#B91C1C`)
     * - Red / Orange / Yellow / Magenta -> Engineering Royal Blue (`#1D4ED8`)
     */
    fun trueLabelColorFor(diagramTrueColorArgb: Int): Int {
        val r = ((diagramTrueColorArgb ushr 16) and 0xFF) / 255.0
        val g = ((diagramTrueColorArgb ushr 8) and 0xFF) / 255.0
        val b = (diagramTrueColorArgb and 0xFF) / 255.0
        val (_, chroma, hueRad) = DisplayInkMath.srgbToOklch(r, g, b)

        val candidate = if (chroma < 0.055) {
            ENGINEERING_ROYAL_BLUE
        } else {
            val hueDeg = ((Math.toDegrees(hueRad) % 360.0) + 360.0) % 360.0
            when {
                hueDeg in 115.0..205.0 -> DEEP_INK_NAVY
                hueDeg in 205.0..315.0 -> DEEP_CRIMSON
                else -> ENGINEERING_ROYAL_BLUE
            }
        }

        return ensureDistinct(candidate, diagramTrueColorArgb, PaperType.PURE_WHITE)
    }

    /**
     * Selects the display color for diagram edge labels on [paper], applying Smart Dark Paper
     * luminance adaptation while ensuring the displayed label color stays clearly distinct from
     * the displayed diagram stroke color and readable against the paper background.
     */
    fun displayLabelColorFor(diagramTrueColorArgb: Int, paper: PaperType): Int {
        val trueLabel = trueLabelColorFor(diagramTrueColorArgb)
        val diagramDisplay = DisplayInkMath.mapArgb(diagramTrueColorArgb, paper)
        val labelDisplay = DisplayInkMath.mapArgb(trueLabel, paper)
        return ensureDistinct(labelDisplay, diagramDisplay, paper)
    }

    private fun ensureDistinct(
        candidateDisplay: Int,
        diagramDisplay: Int,
        paper: PaperType,
    ): Int {
        if (isWellSeparated(candidateDisplay, diagramDisplay)) {
            return candidateDisplay
        }
        val fallbacks = listOf(
            ENGINEERING_ROYAL_BLUE,
            DEEP_CRIMSON,
            DEEP_INK_NAVY,
            DEEP_EMERALD,
            AMBER_DARK,
        ).map { DisplayInkMath.mapArgb(it, paper) }

        val bg = if (paper == PaperType.SMART_DARK) {
            DisplayInkMath.SMART_DARK_BACKGROUND_ARGB
        } else {
            LIGHT_PAPER_BG_ARGB
        }

        return fallbacks
            .filter { it != diagramDisplay && DisplayInkMath.contrastRatio(it, bg) >= 4.5 }
            .maxByOrNull { colorDistanceScore(it, diagramDisplay) }
            ?: fallbacks.first { it != diagramDisplay }
    }

    private fun isWellSeparated(argb1: Int, argb2: Int): Boolean {
        if (argb1 == argb2) return false
        return colorDistanceScore(argb1, argb2) >= 0.16
    }

    /**
     * Perceptual distance score in OKLCH (combines lightness difference and chromatic vector distance).
     */
    internal fun colorDistanceScore(argb1: Int, argb2: Int): Double {
        val (l1, c1, h1) = DisplayInkMath.srgbToOklch(
            ((argb1 ushr 16) and 0xFF) / 255.0,
            ((argb1 ushr 8) and 0xFF) / 255.0,
            (argb1 and 0xFF) / 255.0,
        )
        val (l2, c2, h2) = DisplayInkMath.srgbToOklch(
            ((argb2 ushr 16) and 0xFF) / 255.0,
            ((argb2 ushr 8) and 0xFF) / 255.0,
            (argb2 and 0xFF) / 255.0,
        )
        val dl = l1 - l2
        val da = c1 * kotlin.math.cos(h1) - c2 * kotlin.math.cos(h2)
        val db = c1 * kotlin.math.sin(h1) - c2 * kotlin.math.sin(h2)
        return kotlin.math.sqrt(dl * dl + da * da + db * db) + abs(dl) * 0.25
    }
}
