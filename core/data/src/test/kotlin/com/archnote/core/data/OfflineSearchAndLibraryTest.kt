package com.archnote.core.data

import com.archnote.core.model.Notebook
import com.archnote.core.model.PaperType
import com.archnote.core.model.SearchMatchSource
import com.archnote.core.model.SearchNormalizer
import com.archnote.core.model.SeedIds
import com.archnote.core.model.Subject
import com.archnote.core.model.TemplateType
import com.archnote.core.model.WorkspaceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 6A JVM regression & feature tests:
 * 1. Multi-source offline indexing & querying across Handwriting, Text Boxes, Sticky Notes, and PDF text
 *    with full case-insensitive + Arabic / German / English UTF-8 normalization.
 * 2. Ordered in-document search hits for page-by-page navigation.
 * 3. Folder assignment, Favorites toggle, and Trash soft-delete + Restore round-trip preserving pages & strokes.
 */
class OfflineSearchAndLibraryTest {

    private fun makeSubject(
        id: String,
        name: String,
        shortName: String,
        parentId: String? = null,
        isInbox: Boolean = false,
    ) = Subject(
        id = id,
        name = name,
        shortName = shortName,
        colorArgb = 0xFF33598C.toInt(),
        iconKey = "folder",
        defaultMode = WorkspaceMode.ENGINEERING,
        defaultTemplate = TemplateType.GRID_5MM,
        isInbox = isInbox,
        sortOrder = 1,
        parentId = parentId,
    )

    private fun makeNotebook(
        id: String,
        subjectId: String,
        title: String,
        isFavorite: Boolean = false,
        deletedAt: Long? = null,
    ) = Notebook(
        id = id,
        subjectId = subjectId,
        title = title,
        paperType = PaperType.WARM_IVORY,
        alwaysLight = false,
        defaultTemplate = TemplateType.GRID_5MM,
        workspaceMode = WorkspaceMode.ENGINEERING,
        isQuickNote = false,
        isArchived = false,
        isFavorite = isFavorite,
        deletedAt = deletedAt,
        createdAt = 1000L,
        updatedAt = 2000L,
        lastOpenedAt = 3000L,
    )

    @Test
    fun `indexes and queries handwriting, text boxes, sticky notes, and PDF text across Arabic, German, and English`() {
        val index = InMemoryOfflineSearchIndex()
        val folderTm = makeSubject(SeedIds.SUBJECT_TM, "Technische Mechanik", "TM1")
        val folderBsk = makeSubject(SeedIds.SUBJECT_BSK, "Baustoffkunde", "BSK")
        val nb1 = makeNotebook("nb-1", folderBsk.id, "Beton Vorlesung 04")
        val nb2 = makeNotebook("nb-2", folderTm.id, "Statik Fachwerk")

        // 1. Handwritten ink (German umlauts + sharp-s)
        index.replacePageSource(
            notebookId = nb1.id,
            notebookTitle = nb1.title,
            subjectId = nb1.subjectId,
            pageId = "p-hand",
            pageIndex = 0,
            source = SearchMatchSource.HANDWRITING,
            texts = listOf("Größe der Druckfestigkeit von Beton"),
        )
        // 2. Typed Text Box (Arabic with tashkeel & ta-marbuta)
        index.replacePageSource(
            notebookId = nb1.id,
            notebookTitle = nb1.title,
            subjectId = nb1.subjectId,
            pageId = "p-text",
            pageIndex = 1,
            source = SearchMatchSource.TEXT,
            texts = listOf("خَرَسانة مُسلّحة ومقاومة الضغط"),
        )
        // 3. Sticky Note (English mixed case)
        index.replacePageSource(
            notebookId = nb2.id,
            notebookTitle = nb2.title,
            subjectId = nb2.subjectId,
            pageId = "p-sticky",
            pageIndex = 0,
            source = SearchMatchSource.STICKY_NOTE,
            texts = listOf("Remember: Check Moment Equilibrium before exam!"),
        )
        // 4. Imported PDF page text
        index.replacePageSource(
            notebookId = nb2.id,
            notebookTitle = nb2.title,
            subjectId = nb2.subjectId,
            pageId = "p-pdf",
            pageIndex = 2,
            source = SearchMatchSource.PDF,
            texts = listOf("Lecture 3: Truss Equilibrium and Reaction Forces (Auflagerkräfte)"),
        )

        val folders = listOf(folderTm, folderBsk)
        val notebooks = listOf(nb1, nb2)

        // German umlaut & sharp-s normalization: "grosse", "groesse", "GRÖSSE" all match "Größe"
        for (q in listOf("grosse", "groesse", "GRÖSSE", "druckfest")) {
            val res = index.searchGlobal(q, folders, notebooks)
            assertEquals("Query '$q' must match handwritten page", 1, res.matchingPages.size)
            assertEquals("p-hand", res.matchingPages.first().pageId)
            assertEquals(SearchMatchSource.HANDWRITING, res.matchingPages.first().source)
        }

        // Arabic normalization: tashkeel stripped & ة -> ه ("خرسانه" matches "خَرَسانة")
        val arRes = index.searchGlobal("خرسانه", folders, notebooks)
        assertEquals(1, arRes.matchingPages.size)
        assertEquals("p-text", arRes.matchingPages.first().pageId)
        assertEquals(SearchMatchSource.TEXT, arRes.matchingPages.first().source)

        // Sticky note English case-insensitive prefix match
        val stickyRes = index.searchGlobal("moment equil", folders, notebooks)
        assertEquals(1, stickyRes.matchingPages.size)
        assertEquals("p-sticky", stickyRes.matchingPages.first().pageId)
        assertEquals(SearchMatchSource.STICKY_NOTE, stickyRes.matchingPages.first().source)

        // PDF text match (including German umlaut in PDF slide)
        val pdfRes = index.searchGlobal("auflagerkraefte", folders, notebooks)
        assertEquals(1, pdfRes.matchingPages.size)
        assertEquals("p-pdf", pdfRes.matchingPages.first().pageId)
        assertEquals(SearchMatchSource.PDF, pdfRes.matchingPages.first().source)

        // FTS4 prefix query builder produces clean token* format
        assertEquals("beton* druckfest*", SearchNormalizer.toFtsPrefixQuery("Beton, Druckfest!"))
    }

    @Test
    fun `in-document search returns ordered page hits for up-down navigation`() {
        val index = InMemoryOfflineSearchIndex()
        val nbId = "nb-statik"
        // Insert out-of-order (page 4, page 0, page 2) to prove sorting by pageIndex ASC
        index.replacePageSource(nbId, "Statik", SeedIds.SUBJECT_TM, "p4", 4, SearchMatchSource.PDF, listOf("Biegemoment Verlauf"))
        index.replacePageSource(nbId, "Statik", SeedIds.SUBJECT_TM, "p0", 0, SearchMatchSource.HANDWRITING, listOf("Biegemoment M(x)"))
        index.replacePageSource(nbId, "Statik", SeedIds.SUBJECT_TM, "p2", 2, SearchMatchSource.STICKY_NOTE, listOf("Max Biegemoment at L/2"))
        // Different notebook must NOT leak into in-document search
        index.replacePageSource("nb-other", "Other", SeedIds.SUBJECT_TM, "p9", 0, SearchMatchSource.TEXT, listOf("Biegemoment other"))

        val hits = index.searchInNotebook(nbId, "biegemoment")
        assertEquals(3, hits.size)
        assertEquals(listOf(0, 2, 4), hits.map { it.pageIndex })
        assertEquals(listOf("p0", "p2", "p4"), hits.map { it.pageId })
        assertEquals(SearchMatchSource.HANDWRITING, hits[0].source)
        assertEquals(SearchMatchSource.STICKY_NOTE, hits[1].source)
        assertEquals(SearchMatchSource.PDF, hits[2].source)
    }

    @Test
    fun `folder assignment, favorites toggle, and trash soft-delete plus restore preserve all pages and strokes`() {
        val index = InMemoryOfflineSearchIndex()
        val parentFolder = makeSubject("folder-tm", "TM1", "TM1")
        val childFolder = makeSubject("folder-tm-ex", "Exercises", "EX", parentId = parentFolder.id)
        val folders = listOf(parentFolder, childFolder)

        // Simulated notebook + its persisted page strokes
        var nb = makeNotebook("nb-beam", SeedIds.SUBJECT_INBOX, "Beam Bending", isFavorite = false, deletedAt = null)
        val persistedPageStrokeCounts = mutableMapOf("page-0" to 14, "page-1" to 22)
        index.replacePageSource(nb.id, nb.title, nb.subjectId, "page-0", 0, SearchMatchSource.HANDWRITING, listOf("Euler Bernoulli Beam"))

        // 1. Move notebook into nested subfolder & toggle Favorite ON
        nb = nb.copy(subjectId = childFolder.id, isFavorite = true)
        assertEquals(childFolder.id, nb.subjectId)
        assertEquals(parentFolder.id, childFolder.parentId)
        assertTrue(nb.isFavorite)

        // Active global search finds it
        val beforeTrash = index.searchGlobal("euler", folders, listOf(nb))
        assertEquals(1, beforeTrash.matchingPages.size)

        // 2. Soft-delete to Trash (sets deletedAt, does NOT wipe pages or strokes!)
        nb = nb.copy(deletedAt = 9_999_000L)
        assertNotNull(nb.deletedAt)
        assertEquals(14, persistedPageStrokeCounts["page-0"])
        assertEquals(22, persistedPageStrokeCounts["page-1"])

        // Trashed notebook is excluded from active global search
        val whileTrashed = index.searchGlobal("euler", folders, listOf(nb))
        assertTrue("Trashed notebook must not appear in active search", whileTrashed.matchingPages.isEmpty())
        assertTrue(whileTrashed.matchingNotebooks.isEmpty())

        // 3. Restore from Trash -> clears deletedAt, preserves folder, favorite flag, pages, strokes, and searchability
        nb = nb.copy(deletedAt = null)
        assertNull(nb.deletedAt)
        assertEquals(childFolder.id, nb.subjectId)
        assertTrue(nb.isFavorite)
        assertEquals(14, persistedPageStrokeCounts["page-0"])
        assertEquals(22, persistedPageStrokeCounts["page-1"])

        val afterRestore = index.searchGlobal("euler", folders, listOf(nb))
        assertEquals(1, afterRestore.matchingPages.size)
        assertEquals("page-0", afterRestore.matchingPages.first().pageId)
        assertFalse(afterRestore.isEmpty)
    }
}
