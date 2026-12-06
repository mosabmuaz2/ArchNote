package com.archnote.core.model

import kotlinx.serialization.Serializable

/**
 * Margin expansion modes for imported PDF pages (Phase 5B).
 *
 * Slide content always stays anchored at world origin `(0, 0) .. (slideWidthUnits, slideHeightUnits)`.
 * Expanded writing margins extend right or below in `0.1 mm` world units.
 */
@Serializable
enum class PdfMarginExpansionMode(
    val displayName: String,
    val shortLabel: String,
    val subtitle: String,
) {
    ORIGINAL(
        displayName = "Original Page",
        shortLabel = "Original",
        subtitle = "Exact PDF slide dimensions",
    ),
    EXPAND_RIGHT_50(
        displayName = "Expand Right (+50%)",
        shortLabel = "Right +50%",
        subtitle = "Blank writing margin beside each slide",
    ),
    EXPAND_BOTTOM_50(
        displayName = "Expand Bottom (+50%)",
        shortLabel = "Bottom +50%",
        subtitle = "Blank writing zone below each slide",
    ),
}

/**
 * Background pattern rendered inside the expanded PDF writing margin.
 */
@Serializable
enum class PdfMarginPattern(
    val displayName: String,
    val templateType: TemplateType,
) {
    PLAIN("Plain", TemplateType.BLANK),
    GRID_5MM("5mm Grid", TemplateType.GRID_5MM),
    RULED("Ruled", TemplateType.LINED_8MM);

    companion object {
        fun fromTemplate(templateType: TemplateType): PdfMarginPattern = when (templateType) {
            TemplateType.GRID_5MM -> GRID_5MM
            TemplateType.LINED_8MM -> RULED
            else -> PLAIN
        }
    }
}

/**
 * Axis-aligned world rectangle in `0.1 mm` units.
 */
data class PdfWorldRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val isEmpty: Boolean get() = width <= 0f || height <= 0f
}

/**
 * Resolved world-space geometry for a PDF-backed page in `0.1 mm` world units (ADR-02).
 */
data class PdfPageLayout(
    val mode: PdfMarginExpansionMode,
    val slideRect: PdfWorldRect,
    val marginRect: PdfWorldRect?,
    val marginRightUnits: Float,
    val marginBottomUnits: Float,
    val totalWidthUnits: Float,
    val totalHeightUnits: Float,
)

/**
 * Pure JVM geometry math for PDF page dimensions and margin expansion in `0.1 mm` world units.
 *
 * 1 PDF point = 1/72 inch = 25.4/72 mm = 254/72 world units (~3.527778 units).
 */
object PdfPageLayoutMath {
    const val POINTS_TO_WORLD_UNITS: Float = 254f / 72f
    const val WORLD_UNITS_TO_POINTS: Float = 72f / 254f
    const val EXPANSION_RATIO: Float = 0.5f

    fun pointsToWorldUnits(points: Float): Float = points * POINTS_TO_WORLD_UNITS

    fun worldUnitsToPoints(units: Float): Float = units * WORLD_UNITS_TO_POINTS

    /**
     * Computes exact aligned [slideRect] and optional [marginRect] for [slideWidthUnits] x [slideHeightUnits]
     * under [mode] in `0.1 mm` world units.
     */
    fun computeLayout(
        slideWidthUnits: Float,
        slideHeightUnits: Float,
        mode: PdfMarginExpansionMode,
    ): PdfPageLayout {
        val safeW = slideWidthUnits.coerceAtLeast(1f)
        val safeH = slideHeightUnits.coerceAtLeast(1f)
        val marginRight = if (mode == PdfMarginExpansionMode.EXPAND_RIGHT_50) safeW * EXPANSION_RATIO else 0f
        val marginBottom = if (mode == PdfMarginExpansionMode.EXPAND_BOTTOM_50) safeH * EXPANSION_RATIO else 0f
        return fromBaseAndMargins(
            slideWidthUnits = safeW,
            slideHeightUnits = safeH,
            marginRightUnits = marginRight,
            marginBottomUnits = marginBottom,
        )
    }

    /**
     * Reconstructs [PdfPageLayout] from persisted base slide dimensions and margin units.
     */
    fun fromBaseAndMargins(
        slideWidthUnits: Float,
        slideHeightUnits: Float,
        marginRightUnits: Float,
        marginBottomUnits: Float,
    ): PdfPageLayout {
        val safeW = slideWidthUnits.coerceAtLeast(1f)
        val safeH = slideHeightUnits.coerceAtLeast(1f)
        val safeRight = marginRightUnits.coerceAtLeast(0f)
        val safeBottom = marginBottomUnits.coerceAtLeast(0f)
        val totalW = safeW + safeRight
        val totalH = safeH + safeBottom
        val slideRect = PdfWorldRect(0f, 0f, safeW, safeH)
        val mode = detectMode(safeRight, safeBottom)
        val marginRect = when {
            safeRight > 0.5f -> PdfWorldRect(safeW, 0f, totalW, totalH)
            safeBottom > 0.5f -> PdfWorldRect(0f, safeH, totalW, totalH)
            else -> null
        }
        return PdfPageLayout(
            mode = mode,
            slideRect = slideRect,
            marginRect = marginRect,
            marginRightUnits = safeRight,
            marginBottomUnits = safeBottom,
            totalWidthUnits = totalW,
            totalHeightUnits = totalH,
        )
    }

    fun detectMode(marginRightUnits: Float, marginBottomUnits: Float): PdfMarginExpansionMode = when {
        marginRightUnits > 0.5f -> PdfMarginExpansionMode.EXPAND_RIGHT_50
        marginBottomUnits > 0.5f -> PdfMarginExpansionMode.EXPAND_BOTTOM_50
        else -> PdfMarginExpansionMode.ORIGINAL
    }

    /**
     * Checks whether a persisted PDF page's stored world dimensions severely mismatch the actual
     * PDF slide dimensions (`72 pt -> 0.1 mm`) for its margin mode. Returns the normalized
     * [PdfPageLayout] when correction is needed, or `null` when already accurate.
     */
    fun normalizeIfMismatched(
        actualSlideWidthUnits: Float,
        actualSlideHeightUnits: Float,
        storedWidthUnits: Float,
        storedHeightUnits: Float,
        storedMarginRightUnits: Float,
        storedMarginBottomUnits: Float,
        toleranceRatio: Float = 0.03f,
    ): PdfPageLayout? {
        if (actualSlideWidthUnits <= 1f || actualSlideHeightUnits <= 1f) return null
        val mode = detectMode(storedMarginRightUnits, storedMarginBottomUnits)
        val expected = computeLayout(
            slideWidthUnits = actualSlideWidthUnits,
            slideHeightUnits = actualSlideHeightUnits,
            mode = mode,
        )
        val widthErr = kotlin.math.abs(storedWidthUnits - expected.slideRect.width) / expected.slideRect.width
        val heightErr = kotlin.math.abs(storedHeightUnits - expected.slideRect.height) / expected.slideRect.height
        val storedAspect = storedWidthUnits.coerceAtLeast(1f) / storedHeightUnits.coerceAtLeast(1f)
        val expectedAspect = expected.slideRect.width / expected.slideRect.height
        val aspectErr = kotlin.math.abs(storedAspect - expectedAspect) / expectedAspect
        val marginRightErr = kotlin.math.abs(storedMarginRightUnits.coerceAtLeast(0f) - expected.marginRightUnits)
        val marginBottomErr = kotlin.math.abs(storedMarginBottomUnits.coerceAtLeast(0f) - expected.marginBottomUnits)
        return if (widthErr > toleranceRatio ||
            heightErr > toleranceRatio ||
            aspectErr > toleranceRatio ||
            marginRightErr > 5f ||
            marginBottomErr > 5f
        ) {
            expected
        } else {
            null
        }
    }
}

/**
 * Preview metadata extracted from a user-picked SAF PDF URI prior to import.
 */
data class PdfImportPreview(
    val uriString: String,
    val suggestedTitle: String,
    val originalFileName: String,
    val pageCount: Int,
)

/**
 * User configuration from the Import PDF sheet.
 */
data class PdfImportRequest(
    val sourceUriString: String,
    val notebookTitle: String,
    val subjectId: String,
    val marginMode: PdfMarginExpansionMode,
    val marginPattern: PdfMarginPattern,
)

/**
 * Result of a completed PDF import.
 */
data class PdfImportResult(
    val notebookId: String,
    val title: String,
    val pageCount: Int,
)

/**
 * Progress emitted during non-flattening vector PDF export.
 */
data class PdfExportProgress(
    val currentPage: Int,
    val totalPages: Int,
    val stage: String,
)
