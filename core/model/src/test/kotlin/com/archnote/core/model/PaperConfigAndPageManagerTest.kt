package com.archnote.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PaperConfigAndPageManagerTest {

    // -------------------------------------------------------------------------
    // 1. Exact 0.1 mm physical dimensions & line/grid spacing conversion
    // -------------------------------------------------------------------------

    @Test
    fun paperSizes_exactPhysicalDimensionsInWorldUnits_portraitAndLandscape() {
        val expectedPortrait = mapOf(
            PaperSize.A4 to (2100f to 2970f),
            PaperSize.A5 to (1480f to 2100f),
            PaperSize.A3 to (2970f to 4200f),
            PaperSize.B5 to (1760f to 2500f),
            PaperSize.US_LETTER to (2159f to 2794f),
        )

        for ((size, dims) in expectedPortrait) {
            val (pw, ph) = size.dimensionsWorldUnits(PaperOrientation.PORTRAIT)
            assertThat(pw).isWithin(0.01f).of(dims.first)
            assertThat(ph).isWithin(0.01f).of(dims.second)

            val (lw, lh) = size.dimensionsWorldUnits(PaperOrientation.LANDSCAPE)
            assertThat(lw).isWithin(0.01f).of(dims.second)
            assertThat(lh).isWithin(0.01f).of(dims.first)

            // Round-trip detection from world units
            assertThat(PaperSize.detectFromWorldUnits(pw, ph))
                .isEqualTo(size to PaperOrientation.PORTRAIT)
            assertThat(PaperSize.detectFromWorldUnits(lw, lh))
                .isEqualTo(size to PaperOrientation.LANDSCAPE)
        }
    }

    @Test
    fun lineAndGridSpacing_convertsMillimetersToWorldUnitsAccurately() {
        assertThat(PaperSpacingConfig.mmToWorldUnits(5.0f)).isWithin(0.001f).of(50f)
        assertThat(PaperSpacingConfig.mmToWorldUnits(7.0f)).isWithin(0.001f).of(70f)
        assertThat(PaperSpacingConfig.mmToWorldUnits(9.0f)).isWithin(0.001f).of(90f)
        assertThat(PaperSpacingConfig.mmToWorldUnits(2.5f)).isWithin(0.001f).of(25f)
        assertThat(PaperSpacingConfig.mmToWorldUnits(10.0f)).isWithin(0.001f).of(100f)

        // Ruled presets & ±0.5 mm fine step clamping
        assertThat(PaperSpacingConfig.RULED_PRESETS.map { it.spacingMm })
            .containsExactly(5.0f, 7.0f, 9.0f, 11.0f).inOrder()
        assertThat(PaperSpacingConfig.GRID_PRESETS.map { it.spacingMm })
            .containsExactly(2.5f, 5.0f, 7.0f, 10.0f).inOrder()

        assertThat(PaperSpacingConfig.clampSpacingMm(TemplateType.LINED_8MM, 7.4f))
            .isWithin(0.001f).of(7.5f)
        assertThat(PaperSpacingConfig.effectiveSpacingMm(TemplateType.CORNELL, pageSpacingMm = 9.0f))
            .isWithin(0.001f).of(9.0f)
        assertThat(PaperSpacingConfig.effectiveSpacingMm(TemplateType.GRID_5MM, pageSpacingMm = 2.5f))
            .isWithin(0.001f).of(2.5f)
        assertThat(PaperSpacingConfig.effectiveSpacingMm(TemplateType.BLANK, pageSpacingMm = 7.0f))
            .isWithin(0.001f).of(0f)
    }

    // -------------------------------------------------------------------------
    // 2. All 16 procedural covers resolve deterministically & round-trip
    // -------------------------------------------------------------------------

    @Test
    fun coverCatalog_all16ProceduralCoversResolveDeterministicallyAndRoundTrip() {
        assertThat(NotebookCoverCatalog.CLASSIC_COVERS).hasSize(8)
        assertThat(NotebookCoverCatalog.ARTISTIC_COVERS).hasSize(8)
        assertThat(NotebookCoverCatalog.PROCEDURAL_COVERS).hasSize(16)
        assertThat(NotebookCoverCatalog.PROCEDURAL_COVERS.map { it.id }.toSet()).hasSize(16)

        for (cover in NotebookCoverCatalog.PROCEDURAL_COVERS) {
            val resolved = NotebookCoverCatalog.resolve(cover.id)
            assertThat(resolved).isEqualTo(cover)
            assertThat(NotebookCoverCatalog.isNoCover(cover.id)).isFalse()

            val persistedNotebook = Notebook(
                id = "nb_${cover.id}",
                subjectId = SeedIds.SUBJECT_TM,
                title = cover.displayName,
                paperType = PaperType.WARM_IVORY,
                alwaysLight = false,
                defaultTemplate = TemplateType.GRID_5MM,
                workspaceMode = WorkspaceMode.ENGINEERING,
                coverStyleId = cover.id,
                isQuickNote = false,
                isArchived = false,
                createdAt = 1L,
                updatedAt = 1L,
                lastOpenedAt = 1L,
            )
            assertThat(NotebookCoverCatalog.resolve(persistedNotebook.coverStyleId)).isEqualTo(cover)
        }

        // None / unknown cover fallback
        assertThat(NotebookCoverCatalog.resolve(NotebookCoverCatalog.NONE_ID))
            .isEqualTo(NotebookCoverCatalog.NONE_SPEC)
        assertThat(NotebookCoverCatalog.isNoCover(NotebookCoverCatalog.NONE_ID)).isTrue()
        assertThat(NotebookCoverCatalog.resolve("unknown_legacy_id"))
            .isEqualTo(NotebookCoverCatalog.NONE_SPEC)
    }

    // -------------------------------------------------------------------------
    // 3. Bulk page insertion, reordering normalization, and multi-delete guard
    // -------------------------------------------------------------------------

    private fun samplePage(id: String, pos: Int): Page = Page(
        id = id,
        notebookId = "nb_1",
        position = pos,
        template = TemplateType.GRID_5MM,
        paperOverride = null,
    )

    @Test
    fun pageManager_bulkInsert_reordersAndNormalizesWithZeroGapsOrDuplicates() {
        val initial = listOf(samplePage("p0", 0), samplePage("p1", 1), samplePage("p2", 2))

        // Insert +5 pages after current (index 0 -> insert at 1)
        val insertIdx = PageManagerMath.resolveInsertIndex(
            existingCount = initial.size,
            currentPageIndex = 0,
            position = PageInsertPosition.AFTER_CURRENT,
        )
        assertThat(insertIdx).isEqualTo(1)

        val added = (1..5).map { k -> samplePage("new_$k", 0) }
        val afterInsert = PageManagerMath.insertBulkAndNormalize(initial, added, insertIdx)

        assertThat(afterInsert).hasSize(8)
        assertThat(afterInsert.map { it.position }).containsExactly(0, 1, 2, 3, 4, 5, 6, 7).inOrder()
        assertThat(afterInsert.map { it.id }).containsExactly(
            "p0", "new_1", "new_2", "new_3", "new_4", "new_5", "p1", "p2",
        ).inOrder()

        // Move last page to front and verify contiguous positions
        val reordered = PageManagerMath.movePage(afterInsert, fromIndex = 7, toIndex = 0)
        assertThat(reordered.first().id).isEqualTo("p2")
        assertThat(reordered.map { it.position }).containsExactly(0, 1, 2, 3, 4, 5, 6, 7).inOrder()
        assertThat(reordered.map { it.id }.toSet()).hasSize(8)
    }

    @Test
    fun pageManager_multiDeleteGuard_alwaysRetainsAtLeastOnePage() {
        val pages = (0..3).map { samplePage("p$it", it) }

        // Delete subset -> remaining normalized 0..1
        val afterPartial = PageManagerMath.deleteWithGuardAndNormalize(pages, setOf("p1", "p3"))
        assertThat(afterPartial.map { it.id }).containsExactly("p0", "p2").inOrder()
        assertThat(afterPartial.map { it.position }).containsExactly(0, 1).inOrder()

        // Attempt to delete ALL pages -> guard retains first page at position 0
        val afterDeleteAll = PageManagerMath.deleteWithGuardAndNormalize(
            pages,
            setOf("p0", "p1", "p2", "p3"),
        )
        assertThat(afterDeleteAll).hasSize(1)
        assertThat(afterDeleteAll.first().id).isEqualTo("p0")
        assertThat(afterDeleteAll.first().position).isEqualTo(0)
    }

    // -------------------------------------------------------------------------
    // 4. Print media-size mapper & page range filter
    // -------------------------------------------------------------------------

    @Test
    fun printMediaMapper_mapsEveryPaperSizeAndOrientationAndFiltersPages() {
        val expectedMedia = mapOf(
            PaperSize.A4 to PrintMediaId.ISO_A4,
            PaperSize.A5 to PrintMediaId.ISO_A5,
            PaperSize.A3 to PrintMediaId.ISO_A3,
            PaperSize.B5 to PrintMediaId.ISO_B5,
            PaperSize.US_LETTER to PrintMediaId.NA_LETTER,
        )

        for ((size, mediaId) in expectedMedia) {
            val portrait = PrintMediaMapper.mapMediaSpec(size, PaperOrientation.PORTRAIT)
            assertThat(portrait.mediaId).isEqualTo(mediaId)
            assertThat(portrait.orientation).isEqualTo(PaperOrientation.PORTRAIT)
            assertThat(portrait.heightMils).isGreaterThan(portrait.widthMils)

            val landscape = PrintMediaMapper.mapMediaSpec(size, PaperOrientation.LANDSCAPE)
            assertThat(landscape.mediaId).isEqualTo(mediaId)
            assertThat(landscape.orientation).isEqualTo(PaperOrientation.LANDSCAPE)
            assertThat(landscape.widthMils).isGreaterThan(landscape.heightMils)
            assertThat(landscape.widthMils).isEqualTo(portrait.heightMils)
            assertThat(landscape.heightMils).isEqualTo(portrait.widthMils)
        }

        // Page filter modes: All, Current, Selected
        val pages = (0..4).map { samplePage("p$it", it) }
        assertThat(
            PrintMediaMapper.filterPagesForPrint(pages, PrintPageSelectionMode.ALL_PAGES).map { it.id },
        ).containsExactly("p0", "p1", "p2", "p3", "p4").inOrder()

        assertThat(
            PrintMediaMapper.filterPagesForPrint(
                pages,
                PrintPageSelectionMode.CURRENT_PAGE,
                currentPageId = "p2",
            ).map { it.id },
        ).containsExactly("p2")

        assertThat(
            PrintMediaMapper.filterPagesForPrint(
                pages,
                PrintPageSelectionMode.SELECTED_PAGES,
                selectedPageIds = setOf("p4", "p1"),
            ).map { it.id },
        ).containsExactly("p1", "p4").inOrder()

        // Range expansion with clamping & deduplication
        assertThat(PrintMediaMapper.expandPageRanges(listOf(0..1, 1..2, 4..9), totalPages = 5))
            .containsExactly(0, 1, 2, 4).inOrder()
    }
}
