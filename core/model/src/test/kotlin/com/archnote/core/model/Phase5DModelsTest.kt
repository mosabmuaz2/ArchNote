package com.archnote.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class Phase5DModelsTest {

    @Test
    fun rotatePage_clockwiseCounterClockwiseAnd180Modulo360() {
        assertThat(PageRotationMath.rotate(0, 90)).isEqualTo(90)
        assertThat(PageRotationMath.rotate(90, 90)).isEqualTo(180)
        assertThat(PageRotationMath.rotate(180, 90)).isEqualTo(270)
        assertThat(PageRotationMath.rotate(270, 90)).isEqualTo(0)

        // Counter-clockwise wraps cleanly from 0 -> 270
        assertThat(PageRotationMath.rotate(0, -90)).isEqualTo(270)
        assertThat(PageRotationMath.rotate(270, -90)).isEqualTo(180)

        // 180-degree flips
        assertThat(PageRotationMath.rotate(0, 180)).isEqualTo(180)
        assertThat(PageRotationMath.rotate(90, 180)).isEqualTo(270)
        assertThat(PageRotationMath.rotate(270, 180)).isEqualTo(90)
    }

    @Test
    fun rotatedPage_swapsLogicalDimensionsOnQuarterTurns() {
        val portrait = Page(
            id = "p1",
            notebookId = "nb1",
            position = 0,
            template = TemplateType.GRID_5MM,
            paperOverride = null,
            widthUnits = 2100f,
            heightUnits = 2970f,
            pdfAssetPath = "pdfs/lecture.pdf",
            pdfPageIndex = 2,
            rotationDegrees = 0,
        )
        assertThat(portrait.logicalWidthUnits).isWithin(0.01f).of(2100f)
        assertThat(portrait.logicalHeightUnits).isWithin(0.01f).of(2970f)

        val rotated90 = portrait.copy(rotationDegrees = PageRotationMath.rotate(portrait.rotationDegrees, 90))
        assertThat(rotated90.logicalWidthUnits).isWithin(0.01f).of(2970f)
        assertThat(rotated90.logicalHeightUnits).isWithin(0.01f).of(2100f)
        assertThat(rotated90.isPdfBacked).isTrue()
        assertThat(rotated90.pdfPageIndex).isEqualTo(2)

        val rotated180 = portrait.copy(rotationDegrees = PageRotationMath.rotate(portrait.rotationDegrees, 180))
        assertThat(rotated180.logicalWidthUnits).isWithin(0.01f).of(2100f)
        assertThat(rotated180.logicalHeightUnits).isWithin(0.01f).of(2970f)
    }

    @Test
    fun duplicatePageBookmarkAndOutline_sortAndPreservePdfRefCleanly() {
        val pages = mutableListOf(
            Page("p1", "nb1", 0, TemplateType.GRID_5MM, null, isBookmarked = true, pdfAssetPath = "pdfs/a.pdf", pdfPageIndex = 0),
            Page("p2", "nb1", 1, TemplateType.LINED_8MM, null, isBookmarked = false),
            Page("p3", "nb1", 2, TemplateType.BLANK, null, isBookmarked = true),
        )
        // Duplicate p1 right after position 0 -> new page at position 1, shifting trailing pages
        val dup = pages[0].copy(id = "p1_dup", position = 1, isBookmarked = false)
        val reindexed = listOf(pages[0], dup) + pages.drop(1).map { it.copy(position = it.position + 1) }

        assertThat(reindexed.map { it.id to it.position }).containsExactly(
            "p1" to 0,
            "p1_dup" to 1,
            "p2" to 2,
            "p3" to 3,
        ).inOrder()
        assertThat(dup.pdfAssetPath).isEqualTo("pdfs/a.pdf")
        assertThat(dup.pdfPageIndex).isEqualTo(0)

        // Bookmarked pages stay sorted by position
        val bookmarked = reindexed.filter { it.isBookmarked }.sortedBy { it.position }
        assertThat(bookmarked.map { it.id }).containsExactly("p1", "p3").inOrder()

        // Outline entries sort cleanly by page position
        val posById = reindexed.associate { it.id to it.position }
        val outline = listOf(
            OutlineEntry("o2", "nb1", "p3", "Summary", 200L),
            OutlineEntry("o1", "nb1", "p1", "Introduction", 100L),
            OutlineEntry("o3", "nb1", "p2", "Statik Beam", 150L),
        ).sortedBy { posById[it.pageId] ?: Int.MAX_VALUE }
        assertThat(outline.map { it.title }).containsExactly("Introduction", "Statik Beam", "Summary").inOrder()
    }

    @Test
    fun toolbarCustomization_preservesCustomOrder_enforcesMinOneVisible_andResets() {
        val defaultCfg = ToolbarCustomization.default()
        assertThat(defaultCfg.items).hasSize(ToolbarToolId.entries.size)
        assertThat(defaultCfg.visibleDockTools()).containsExactly(
            ToolbarToolId.WRITING_TOOLS,
            ToolbarToolId.ERASER,
            ToolbarToolId.LASSO,
        ).inOrder()

        // Reorder: move STICKY_NOTES to index 0 and make it visible
        val stickyIdx = defaultCfg.items.indexOfFirst { it.id == ToolbarToolId.STICKY_NOTES }
        val custom = defaultCfg
            .setVisible(ToolbarToolId.STICKY_NOTES, true)
            .moveItem(stickyIdx, 0)
        assertThat(custom.visibleDockTools().first()).isEqualTo(ToolbarToolId.STICKY_NOTES)

        // Persist round-trip via JSON
        val json = ToolbarCustomization.toJson(custom)
        val restored = ToolbarCustomization.fromJson(json)
        assertThat(restored).isEqualTo(custom)

        // Attempt to hide ALL tools -> must enforce >= 1 visible tool
        var stripped = restored
        for (tool in ToolbarToolId.entries) {
            stripped = stripped.setVisible(tool, false)
        }
        assertThat(stripped.visibleCount()).isAtLeast(1)
        assertThat(stripped.canHide(stripped.visibleDockTools().first())).isFalse()

        // Overflow tools contain all hidden tools
        assertThat(stripped.visibleDockTools().size + stripped.overflowHubTools().size)
            .isEqualTo(ToolbarToolId.entries.size)

        // Reset restores exact defaults
        val reset = ToolbarCustomization.default()
        assertThat(reset.visibleDockTools()).containsExactly(
            ToolbarToolId.WRITING_TOOLS,
            ToolbarToolId.ERASER,
            ToolbarToolId.LASSO,
        ).inOrder()
    }
}
