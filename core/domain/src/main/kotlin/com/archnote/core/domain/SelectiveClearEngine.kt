package com.archnote.core.domain

import com.archnote.core.model.ClearableLayerCategory
import com.archnote.core.model.InkLayer
import com.archnote.core.model.StampKind
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList

/**
 * Pure selective-clear engine for `More (⋯) -> Delete Specific Items` and `Clear Page`.
 * Deletes only the selected annotation categories in one immutable transition while preserving
 * the underlying PDF page reference & paper template.
 */
object SelectiveClearEngine {
    fun shouldKeepStroke(
        layer: InkLayer,
        categories: Set<ClearableLayerCategory>,
    ): Boolean = when (layer) {
        InkLayer.INK -> ClearableLayerCategory.INK_PEN !in categories
        InkLayer.HIGHLIGHT -> ClearableLayerCategory.HIGHLIGHTER !in categories
    }

    fun clearCategories(
        content: PageContent,
        categories: Set<ClearableLayerCategory>,
    ): PageContent {
        if (categories.isEmpty()) return content

        val clearInk = ClearableLayerCategory.INK_PEN in categories
        val clearHighlighter = ClearableLayerCategory.HIGHLIGHTER in categories
        val clearShapesAndStamps = ClearableLayerCategory.SHAPES_AND_STAMPS in categories
        val clearTextAndSticky = ClearableLayerCategory.TEXT_AND_STICKY_NOTES in categories
        val clearImages = ClearableLayerCategory.IMAGES in categories
        val clearMathCards = ClearableLayerCategory.MATH_CARDS in categories

        val remainingStrokes = when {
            clearInk && clearHighlighter -> persistentListOf()
            clearInk || clearHighlighter -> content.strokes
                .filter { shouldKeepStroke(it.layer, categories) }
                .toPersistentList()
            else -> content.strokes
        }

        val remainingShapes = if (clearShapesAndStamps) persistentListOf() else content.shapes

        val remainingStamps = when {
            clearShapesAndStamps && clearMathCards -> persistentListOf()
            clearShapesAndStamps -> content.stamps.filter { it.kind == StampKind.MATH_FORMULA_CARD }.toPersistentList()
            clearMathCards -> content.stamps.filter { it.kind != StampKind.MATH_FORMULA_CARD }.toPersistentList()
            else -> content.stamps
        }

        val remainingImages = if (clearImages) persistentListOf() else content.images
        val remainingTextBoxes = if (clearTextAndSticky) persistentListOf() else content.textBoxes
        val remainingStickyNotes = if (clearTextAndSticky) persistentListOf() else content.stickyNotes

        return PageContent(
            strokes = remainingStrokes,
            shapes = remainingShapes,
            stamps = remainingStamps,
            images = remainingImages,
            textBoxes = remainingTextBoxes,
            stickyNotes = remainingStickyNotes,
        )
    }

    fun clearAll(content: PageContent): PageContent =
        clearCategories(content, ClearableLayerCategory.entries.toSet())

    fun categoryCounts(content: PageContent): Map<ClearableLayerCategory, Int> = mapOf(
        ClearableLayerCategory.INK_PEN to content.strokes.count { it.layer == InkLayer.INK },
        ClearableLayerCategory.HIGHLIGHTER to content.strokes.count { it.layer == InkLayer.HIGHLIGHT },
        ClearableLayerCategory.SHAPES_AND_STAMPS to (
            content.shapes.size + content.stamps.count { it.kind != StampKind.MATH_FORMULA_CARD }
        ),
        ClearableLayerCategory.TEXT_AND_STICKY_NOTES to (content.textBoxes.size + content.stickyNotes.size),
        ClearableLayerCategory.IMAGES to content.images.size,
        ClearableLayerCategory.MATH_CARDS to content.stamps.count { it.kind == StampKind.MATH_FORMULA_CARD },
    )
}
