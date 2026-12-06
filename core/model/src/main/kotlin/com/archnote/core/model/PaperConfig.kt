package com.archnote.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Physical paper sizes with exact millimeter dimensions.
 * World coordinate system: 1.0 world unit = 0.1 mm ([WorldUnits.UNITS_PER_MM] = 10f).
 */
@Serializable
enum class PaperSize(
    val displayName: String,
    val shortLabel: String,
    val portraitWidthMm: Float,
    val portraitHeightMm: Float,
) {
    A4("A4 (210 × 297 mm)", "A4", 210f, 297f),
    A5("A5 (148 × 210 mm)", "A5", 148f, 210f),
    A3("A3 (297 × 420 mm)", "A3", 297f, 420f),
    B5("B5 (176 × 250 mm)", "B5", 176f, 250f),
    US_LETTER("US Letter (215.9 × 279.4 mm)", "Letter", 215.9f, 279.4f),
    ;

    fun dimensionsMm(orientation: PaperOrientation): Pair<Float, Float> = when (orientation) {
        PaperOrientation.PORTRAIT -> portraitWidthMm to portraitHeightMm
        PaperOrientation.LANDSCAPE -> portraitHeightMm to portraitWidthMm
    }

    fun dimensionsWorldUnits(orientation: PaperOrientation): Pair<Float, Float> {
        val (wMm, hMm) = dimensionsMm(orientation)
        return (wMm * WorldUnits.UNITS_PER_MM) to (hMm * WorldUnits.UNITS_PER_MM)
    }

    companion object {
        /**
         * Detects the closest standard [PaperSize] and [PaperOrientation] for a page's world dimensions.
         */
        fun detectFromWorldUnits(widthUnits: Float, heightUnits: Float): Pair<PaperSize, PaperOrientation> {
            val orientation = if (widthUnits > heightUnits + 0.5f) {
                PaperOrientation.LANDSCAPE
            } else {
                PaperOrientation.PORTRAIT
            }
            val shortMm = min(widthUnits, heightUnits) / WorldUnits.UNITS_PER_MM
            val longMm = max(widthUnits, heightUnits) / WorldUnits.UNITS_PER_MM
            val best = entries.minByOrNull { size ->
                abs(size.portraitWidthMm - shortMm) + abs(size.portraitHeightMm - longMm)
            } ?: A4
            return best to orientation
        }
    }
}

@Serializable
enum class PaperOrientation(val displayName: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape"),
}

/**
 * Spacing families & presets for ruled and grid templates (Phase 6B).
 */
enum class TemplateSpacingFamily {
    NONE,
    RULED,
    GRID,
}

data class SpacingPreset(
    val label: String,
    val spacingMm: Float,
)

object PaperSpacingConfig {
    const val DEFAULT_RULED_MM: Float = 7.0f
    const val DEFAULT_GRID_MM: Float = 5.0f
    const val MIN_RULED_MM: Float = 4.0f
    const val MAX_RULED_MM: Float = 16.0f
    const val RULED_FINE_STEP_MM: Float = 0.5f
    const val MIN_GRID_MM: Float = 2.0f
    const val MAX_GRID_MM: Float = 15.0f

    val RULED_PRESETS: List<SpacingPreset> = listOf(
        SpacingPreset("Narrow (5 mm)", 5.0f),
        SpacingPreset("Standard (7 mm)", 7.0f),
        SpacingPreset("Wide (9 mm)", 9.0f),
        SpacingPreset("Extra Wide (11 mm)", 11.0f),
    )

    val GRID_PRESETS: List<SpacingPreset> = listOf(
        SpacingPreset("Fine (2.5 mm)", 2.5f),
        SpacingPreset("Standard (5 mm)", 5.0f),
        SpacingPreset("Medium (7 mm)", 7.0f),
        SpacingPreset("Large (10 mm)", 10.0f),
    )

    fun familyFor(template: TemplateType): TemplateSpacingFamily = when (template) {
        TemplateType.BLANK -> TemplateSpacingFamily.NONE
        TemplateType.LINED_8MM,
        TemplateType.CORNELL,
        TemplateType.VOCAB_2COL,
        -> TemplateSpacingFamily.RULED
        TemplateType.GRID_5MM,
        TemplateType.DOT_5MM,
        TemplateType.ISOMETRIC_30,
        TemplateType.MILLIMETER,
        -> TemplateSpacingFamily.GRID
    }

    fun presetsFor(template: TemplateType): List<SpacingPreset> = when (familyFor(template)) {
        TemplateSpacingFamily.NONE -> emptyList()
        TemplateSpacingFamily.RULED -> RULED_PRESETS
        TemplateSpacingFamily.GRID -> GRID_PRESETS
    }

    fun defaultSpacingMm(template: TemplateType): Float = when (familyFor(template)) {
        TemplateSpacingFamily.NONE -> 0f
        TemplateSpacingFamily.RULED -> DEFAULT_RULED_MM
        TemplateSpacingFamily.GRID -> DEFAULT_GRID_MM
    }

    fun clampSpacingMm(template: TemplateType, spacingMm: Float): Float = when (familyFor(template)) {
        TemplateSpacingFamily.NONE -> 0f
        TemplateSpacingFamily.RULED -> {
            val snapped = (spacingMm / RULED_FINE_STEP_MM).roundToInt() * RULED_FINE_STEP_MM
            snapped.coerceIn(MIN_RULED_MM, MAX_RULED_MM)
        }
        TemplateSpacingFamily.GRID -> spacingMm.coerceIn(MIN_GRID_MM, MAX_GRID_MM)
    }

    fun effectiveSpacingMm(
        template: TemplateType,
        pageSpacingMm: Float?,
        notebookLineSpacingMm: Float = DEFAULT_RULED_MM,
        notebookGridSpacingMm: Float = DEFAULT_GRID_MM,
    ): Float {
        return when (familyFor(template)) {
            TemplateSpacingFamily.NONE -> 0f
            TemplateSpacingFamily.RULED -> clampSpacingMm(
                template,
                pageSpacingMm?.takeIf { it > 0f } ?: notebookLineSpacingMm,
            )
            TemplateSpacingFamily.GRID -> clampSpacingMm(
                template,
                pageSpacingMm?.takeIf { it > 0f } ?: notebookGridSpacingMm,
            )
        }
    }

    fun mmToWorldUnits(mm: Float): Float = mm * WorldUnits.UNITS_PER_MM

    fun formatMm(mm: Float): String =
        if (abs(mm - mm.roundToInt()) < 0.05f) "${mm.roundToInt()} mm" else "${"%.1f".format(java.util.Locale.US, mm)} mm"
}

/**
 * Scope selector when changing paper size/orientation/template/spacing in the Editor.
 */
enum class PaperApplyScope(val label: String) {
    CURRENT_PAGE("Current Page"),
    ALL_NON_PDF_PAGES("All Non-PDF Pages"),
}

/**
 * Procedural vector notebook cover catalog (Phase 6B).
 * 8 Classic Academic + 8 Artistic & Geometric = 16 procedural covers + `none` (First Page Preview).
 */
@Serializable
enum class CoverCategory(val displayName: String) {
    NONE("No Cover"),
    CLASSIC("Classic Academic"),
    ARTISTIC("Artistic & Geometric"),
}

data class NotebookCoverSpec(
    val id: String,
    val displayName: String,
    val category: CoverCategory,
    val primaryColorArgb: Int,
    val secondaryColorArgb: Int,
    val accentColorArgb: Int,
    val isLightSurface: Boolean = false,
)

object NotebookCoverCatalog {
    const val NONE_ID = "none"

    // 8 Classic Academic Covers
    const val CLASSIC_MATTE_CHARCOAL = "classic_matte_charcoal"
    const val CLASSIC_BLUEPRINT_NAVY = "classic_blueprint_navy"
    const val CLASSIC_WARM_IVORY_LINEN = "classic_warm_ivory_linen"
    const val CLASSIC_FOREST_PINE = "classic_forest_pine"
    const val CLASSIC_TERRACOTTA_CLAY = "classic_terracotta_clay"
    const val CLASSIC_SLATE_STEEL = "classic_slate_steel"
    const val CLASSIC_ROYAL_COBALT = "classic_royal_cobalt"
    const val CLASSIC_DEEP_BURGUNDY = "classic_deep_burgundy"

    // 8 Artistic & Geometric Covers
    const val ARTISTIC_BAMBOO = "artistic_bamboo"
    const val ARTISTIC_BLUE_MOUNTAINS = "artistic_blue_mountains"
    const val ARTISTIC_DESERT_DUNES = "artistic_desert_dunes"
    const val ARTISTIC_CITY_BLOCKS = "artistic_city_blocks"
    const val ARTISTIC_HORIZON_LAKE = "artistic_horizon_lake"
    const val ARTISTIC_MEMPHIS = "artistic_memphis"
    const val ARTISTIC_HORIZON_ARCH = "artistic_horizon_arch"
    const val ARTISTIC_BLUEPRINT_GRID = "artistic_blueprint_grid"

    const val DEFAULT_NOTEBOOK_COVER_ID = CLASSIC_BLUEPRINT_NAVY
    const val DEFAULT_PDF_COVER_ID = NONE_ID

    val NONE_SPEC = NotebookCoverSpec(
        id = NONE_ID,
        displayName = "No Cover (Page 1)",
        category = CoverCategory.NONE,
        primaryColorArgb = 0xFFF7F5F0.toInt(),
        secondaryColorArgb = 0xFFE6E2D8.toInt(),
        accentColorArgb = 0xFF33598C.toInt(),
        isLightSurface = true,
    )

    val CLASSIC_COVERS: List<NotebookCoverSpec> = listOf(
        NotebookCoverSpec(
            id = CLASSIC_MATTE_CHARCOAL,
            displayName = "Matte Charcoal",
            category = CoverCategory.CLASSIC,
            primaryColorArgb = 0xFF2B2D31.toInt(),
            secondaryColorArgb = 0xFF1F2023.toInt(),
            accentColorArgb = 0xFFC5C8CE.toInt(),
        ),
        NotebookCoverSpec(
            id = CLASSIC_BLUEPRINT_NAVY,
            displayName = "Blueprint Navy",
            category = CoverCategory.CLASSIC,
            primaryColorArgb = 0xFF1E3A5F.toInt(),
            secondaryColorArgb = 0xFF142843.toInt(),
            accentColorArgb = 0xFF93B7DF.toInt(),
        ),
        NotebookCoverSpec(
            id = CLASSIC_WARM_IVORY_LINEN,
            displayName = "Warm Ivory Linen",
            category = CoverCategory.CLASSIC,
            primaryColorArgb = 0xFFF2ECE1.toInt(),
            secondaryColorArgb = 0xFFD9CEBC.toInt(),
            accentColorArgb = 0xFF6E5C49.toInt(),
            isLightSurface = true,
        ),
        NotebookCoverSpec(
            id = CLASSIC_FOREST_PINE,
            displayName = "Forest Pine",
            category = CoverCategory.CLASSIC,
            primaryColorArgb = 0xFF234739.toInt(),
            secondaryColorArgb = 0xFF173127.toInt(),
            accentColorArgb = 0xFF9EC5B2.toInt(),
        ),
        NotebookCoverSpec(
            id = CLASSIC_TERRACOTTA_CLAY,
            displayName = "Terracotta Clay",
            category = CoverCategory.CLASSIC,
            primaryColorArgb = 0xFFA8523B.toInt(),
            secondaryColorArgb = 0xFF7D3B29.toInt(),
            accentColorArgb = 0xFFF1CFC4.toInt(),
        ),
        NotebookCoverSpec(
            id = CLASSIC_SLATE_STEEL,
            displayName = "Slate Steel",
            category = CoverCategory.CLASSIC,
            primaryColorArgb = 0xFF4C5B6B.toInt(),
            secondaryColorArgb = 0xFF36424E.toInt(),
            accentColorArgb = 0xFFCBD5E1.toInt(),
        ),
        NotebookCoverSpec(
            id = CLASSIC_ROYAL_COBALT,
            displayName = "Royal Cobalt",
            category = CoverCategory.CLASSIC,
            primaryColorArgb = 0xFF2549A8.toInt(),
            secondaryColorArgb = 0xFF19337A.toInt(),
            accentColorArgb = 0xFFB8CEFF.toInt(),
        ),
        NotebookCoverSpec(
            id = CLASSIC_DEEP_BURGUNDY,
            displayName = "Deep Burgundy",
            category = CoverCategory.CLASSIC,
            primaryColorArgb = 0xFF6B2433.toInt(),
            secondaryColorArgb = 0xFF4C1722.toInt(),
            accentColorArgb = 0xFFE8B8C2.toInt(),
        ),
    )

    val ARTISTIC_COVERS: List<NotebookCoverSpec> = listOf(
        NotebookCoverSpec(
            id = ARTISTIC_BAMBOO,
            displayName = "Bamboo",
            category = CoverCategory.ARTISTIC,
            primaryColorArgb = 0xFFDDE8DA.toInt(),
            secondaryColorArgb = 0xFF6D9773.toInt(),
            accentColorArgb = 0xFF3F684A.toInt(),
            isLightSurface = true,
        ),
        NotebookCoverSpec(
            id = ARTISTIC_BLUE_MOUNTAINS,
            displayName = "Blue Mountains",
            category = CoverCategory.ARTISTIC,
            primaryColorArgb = 0xFFD8E6F5.toInt(),
            secondaryColorArgb = 0xFF4A78A8.toInt(),
            accentColorArgb = 0xFF1D3E63.toInt(),
            isLightSurface = true,
        ),
        NotebookCoverSpec(
            id = ARTISTIC_DESERT_DUNES,
            displayName = "Desert Dunes",
            category = CoverCategory.ARTISTIC,
            primaryColorArgb = 0xFFF7E2C4.toInt(),
            secondaryColorArgb = 0xFFD98B48.toInt(),
            accentColorArgb = 0xFF9E5324.toInt(),
            isLightSurface = true,
        ),
        NotebookCoverSpec(
            id = ARTISTIC_CITY_BLOCKS,
            displayName = "City Blocks",
            category = CoverCategory.ARTISTIC,
            primaryColorArgb = 0xFFECE9E2.toInt(),
            secondaryColorArgb = 0xFF2E3A4A.toInt(),
            accentColorArgb = 0xFFD96B43.toInt(),
            isLightSurface = true,
        ),
        NotebookCoverSpec(
            id = ARTISTIC_HORIZON_LAKE,
            displayName = "Horizon Lake",
            category = CoverCategory.ARTISTIC,
            primaryColorArgb = 0xFF204B5A.toInt(),
            secondaryColorArgb = 0xFF3E838C.toInt(),
            accentColorArgb = 0xFFF2C99B.toInt(),
        ),
        NotebookCoverSpec(
            id = ARTISTIC_MEMPHIS,
            displayName = "Memphis",
            category = CoverCategory.ARTISTIC,
            primaryColorArgb = 0xFFFBF4EA.toInt(),
            secondaryColorArgb = 0xFFE67E73.toInt(),
            accentColorArgb = 0xFF4D88B8.toInt(),
            isLightSurface = true,
        ),
        NotebookCoverSpec(
            id = ARTISTIC_HORIZON_ARCH,
            displayName = "Horizon Arch",
            category = CoverCategory.ARTISTIC,
            primaryColorArgb = 0xFFECEEF2.toInt(),
            secondaryColorArgb = 0xFFD0D5DF.toInt(),
            accentColorArgb = 0xFF5A6577.toInt(),
            isLightSurface = true,
        ),
        NotebookCoverSpec(
            id = ARTISTIC_BLUEPRINT_GRID,
            displayName = "Blueprint Grid",
            category = CoverCategory.ARTISTIC,
            primaryColorArgb = 0xFF173D73.toInt(),
            secondaryColorArgb = 0xFF28589C.toInt(),
            accentColorArgb = 0xFFD9EBFF.toInt(),
        ),
    )

    /** All 16 procedural covers (excluding [NONE_SPEC]). */
    val PROCEDURAL_COVERS: List<NotebookCoverSpec> = CLASSIC_COVERS + ARTISTIC_COVERS

    /** All selectable cover entries including [NONE_SPEC]. */
    val ALL_OPTIONS: List<NotebookCoverSpec> = listOf(NONE_SPEC) + PROCEDURAL_COVERS

    private val byId: Map<String, NotebookCoverSpec> = ALL_OPTIONS.associateBy { it.id }

    fun resolve(coverStyleId: String?): NotebookCoverSpec =
        byId[coverStyleId] ?: NONE_SPEC

    fun isNoCover(coverStyleId: String?): Boolean =
        coverStyleId.isNullOrBlank() || coverStyleId == NONE_ID || coverStyleId !in byId
}

/**
 * Page Manager bulk insertion & pure list-operation helpers (JVM-testable).
 */
enum class PageInsertPosition(val label: String) {
    AFTER_CURRENT("After Current"),
    AT_END("At End"),
    AT_START("At Start"),
}

object PageManagerMath {
    /**
     * Resolves the 0-based insertion index for bulk page creation.
     */
    fun resolveInsertIndex(
        existingCount: Int,
        currentPageIndex: Int,
        position: PageInsertPosition,
    ): Int = when (position) {
        PageInsertPosition.AT_START -> 0
        PageInsertPosition.AFTER_CURRENT -> (currentPageIndex + 1).coerceIn(0, existingCount)
        PageInsertPosition.AT_END -> existingCount.coerceAtLeast(0)
    }

    /**
     * Inserts [newPages] into [existing] at [insertIndex] and returns normalized pages
     * with contiguous `0..N-1` positions (zero gaps, zero duplicates).
     */
    fun insertBulkAndNormalize(
        existing: List<Page>,
        newPages: List<Page>,
        insertIndex: Int,
    ): List<Page> {
        val sorted = existing.sortedBy { it.position }
        val clamped = insertIndex.coerceIn(0, sorted.size)
        val merged = ArrayList<Page>(sorted.size + newPages.size)
        merged.addAll(sorted.subList(0, clamped))
        merged.addAll(newPages)
        merged.addAll(sorted.subList(clamped, sorted.size))
        return merged.mapIndexed { idx, p -> p.copy(position = idx) }
    }

    /**
     * Reorders [existing] according to [orderedIds] (appending any omitted IDs in original order)
     * and normalizes `position` to `0..N-1` with zero gaps or duplicates.
     */
    fun reorderAndNormalize(
        existing: List<Page>,
        orderedIds: List<String>,
    ): List<Page> {
        val byId = existing.associateBy { it.id }
        val seen = LinkedHashSet<String>(existing.size)
        val result = ArrayList<Page>(existing.size)
        for (id in orderedIds) {
            val page = byId[id]
            if (page != null && seen.add(id)) {
                result.add(page)
            }
        }
        for (page in existing.sortedBy { it.position }) {
            if (seen.add(page.id)) {
                result.add(page)
            }
        }
        return result.mapIndexed { idx, p -> p.copy(position = idx) }
    }

    /**
     * Moves item at [fromIndex] to [toIndex] and normalizes positions to `0..N-1`.
     */
    fun movePage(existing: List<Page>, fromIndex: Int, toIndex: Int): List<Page> {
        val sorted = existing.sortedBy { it.position }.toMutableList()
        if (fromIndex !in sorted.indices || toIndex !in sorted.indices || fromIndex == toIndex) {
            return sorted.mapIndexed { idx, p -> p.copy(position = idx) }
        }
        val moved = sorted.removeAt(fromIndex)
        sorted.add(toIndex, moved)
        return sorted.mapIndexed { idx, p -> p.copy(position = idx) }
    }

    /**
     * Deletes [idsToDelete] while strictly guarding that at least 1 page always remains.
     * If all pages are requested for deletion, the first page (lowest position) is retained.
     */
    fun deleteWithGuardAndNormalize(
        existing: List<Page>,
        idsToDelete: Set<String>,
    ): List<Page> {
        val sorted = existing.sortedBy { it.position }
        if (sorted.isEmpty()) return emptyList()
        val remaining = sorted.filterNot { it.id in idsToDelete }
        val safe = if (remaining.isEmpty()) listOf(sorted.first()) else remaining
        return safe.mapIndexed { idx, p -> p.copy(position = idx) }
    }
}

/**
 * Pure JVM-testable print media spec & page range mapper (Phase 6B).
 */
enum class PrintMediaId(val androidMediaId: String) {
    ISO_A4("ISO_A4"),
    ISO_A5("ISO_A5"),
    ISO_A3("ISO_A3"),
    ISO_B5("ISO_B5"),
    NA_LETTER("NA_LETTER"),
}

data class PrintMediaSpec(
    val mediaId: PrintMediaId,
    val orientation: PaperOrientation,
    val widthMils: Int,
    val heightMils: Int,
)

enum class PrintPageSelectionMode(val label: String) {
    ALL_PAGES("All Pages"),
    CURRENT_PAGE("Current Page"),
    SELECTED_PAGES("Selected Pages"),
}

object PrintMediaMapper {
    private const val MM_TO_MILS = 1000.0 / 25.4

    fun mapMediaSpec(
        paperSize: PaperSize,
        orientation: PaperOrientation,
    ): PrintMediaSpec {
        val mediaId = when (paperSize) {
            PaperSize.A4 -> PrintMediaId.ISO_A4
            PaperSize.A5 -> PrintMediaId.ISO_A5
            PaperSize.A3 -> PrintMediaId.ISO_A3
            PaperSize.B5 -> PrintMediaId.ISO_B5
            PaperSize.US_LETTER -> PrintMediaId.NA_LETTER
        }
        val (wMm, hMm) = paperSize.dimensionsMm(orientation)
        return PrintMediaSpec(
            mediaId = mediaId,
            orientation = orientation,
            widthMils = (wMm * MM_TO_MILS).roundToInt(),
            heightMils = (hMm * MM_TO_MILS).roundToInt(),
        )
    }

    fun mapFromPageDimensions(widthUnits: Float, heightUnits: Float): PrintMediaSpec {
        val (size, orientation) = PaperSize.detectFromWorldUnits(widthUnits, heightUnits)
        return mapMediaSpec(size, orientation)
    }

    /**
     * Filters [allPages] by [selectionMode], [currentPageId], or [selectedPageIds].
     * Always preserves notebook page order.
     */
    fun filterPagesForPrint(
        allPages: List<Page>,
        selectionMode: PrintPageSelectionMode,
        currentPageId: String? = null,
        selectedPageIds: Set<String> = emptySet(),
    ): List<Page> {
        val sorted = allPages.sortedBy { it.position }
        return when (selectionMode) {
            PrintPageSelectionMode.ALL_PAGES -> sorted
            PrintPageSelectionMode.CURRENT_PAGE -> {
                val match = sorted.firstOrNull { it.id == currentPageId }
                if (match != null) listOf(match) else sorted.take(1)
            }
            PrintPageSelectionMode.SELECTED_PAGES -> {
                sorted.filter { it.id in selectedPageIds }
            }
        }
    }

    /**
     * Expands Android `PageRange`-style 0-based inclusive `(start, end)` ranges against [totalPages].
     */
    fun expandPageRanges(
        ranges: List<IntRange>,
        totalPages: Int,
    ): List<Int> {
        if (totalPages <= 0) return emptyList()
        if (ranges.isEmpty()) return (0 until totalPages).toList()
        val indices = LinkedHashSet<Int>()
        for (r in ranges) {
            val start = r.first.coerceAtLeast(0)
            val end = r.last.coerceAtMost(totalPages - 1)
            for (i in start..end) {
                indices.add(i)
            }
        }
        return indices.sorted()
    }
}
