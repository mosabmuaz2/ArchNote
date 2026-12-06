package com.archnote.core.data

import android.content.Context
import com.archnote.core.common.IoDispatcher
import com.archnote.core.database.dao.NotebookDao
import com.archnote.core.database.dao.SearchDao
import com.archnote.core.database.dao.SubjectDao
import com.archnote.core.database.entity.RecognizedLineEntity
import com.archnote.core.domain.SearchRepository
import com.archnote.core.model.GlobalSearchResults
import com.archnote.core.model.InDocumentSearchHit
import com.archnote.core.model.Notebook
import com.archnote.core.model.Page
import com.archnote.core.model.PaperType
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.SearchMatchSource
import com.archnote.core.model.SearchNormalizer
import com.archnote.core.model.SearchPageHit
import com.archnote.core.model.Subject
import com.archnote.core.model.TemplateType
import com.archnote.core.model.WorkspaceMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 100% offline full-text search indexing & query engine (Phase 6A).
 *
 * Indexes four local sources per page into Room FTS4 (`recognized_lines` / `recognized_lines_fts`):
 * 1. Handwritten ink tokens (lazy background ML Kit Digital Ink recognition)
 * 2. Typed Text Boxes & Sticky Notes (indexed immediately on save)
 * 3. Custom Outline / Bookmark titles & notebook/folder names
 * 4. Imported PDF page text via bundled `pdfbox-android` `PDFTextStripper`
 */
@Singleton
class SearchIndexEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val searchDao: SearchDao,
    private val notebookDao: NotebookDao,
    private val subjectDao: SubjectDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : SearchRepository {

    override suspend fun indexPageTextSources(
        pageId: String,
        textBoxContents: List<String>,
        stickyNoteContents: List<String>,
        outlineTitles: List<String>,
        contentVersion: Long,
    ) = withContext(ioDispatcher) {
        val entities = ArrayList<RecognizedLineEntity>()
        for (raw in textBoxContents) {
            buildLineEntity(pageId, SearchMatchSource.TEXT, raw, null, contentVersion)?.let(entities::add)
        }
        for (raw in stickyNoteContents) {
            buildLineEntity(pageId, SearchMatchSource.STICKY_NOTE, raw, null, contentVersion)?.let(entities::add)
        }
        for (raw in outlineTitles) {
            buildLineEntity(pageId, SearchMatchSource.OUTLINE, raw, null, contentVersion)?.let(entities::add)
        }
        searchDao.replaceForPageAndSources(
            pageId = pageId,
            sources = listOf(
                SearchMatchSource.TEXT.name,
                SearchMatchSource.STICKY_NOTE.name,
                SearchMatchSource.OUTLINE.name,
            ),
            lines = entities,
        )
    }

    override suspend fun indexPageHandwriting(
        pageId: String,
        recognizedLines: List<String>,
        languageTag: String?,
        contentVersion: Long,
    ) = withContext(ioDispatcher) {
        val entities = recognizedLines.mapNotNull { raw ->
            buildLineEntity(pageId, SearchMatchSource.HANDWRITING, raw, languageTag, contentVersion)
        }
        searchDao.replaceForPageAndSource(
            pageId = pageId,
            source = SearchMatchSource.HANDWRITING.name,
            lines = entities,
        )
    }

    override suspend fun indexPdfPages(
        pdfAbsolutePath: String,
        pages: List<Page>,
    ) = withContext(ioDispatcher) {
        if (pdfAbsolutePath.isBlank() || pages.isEmpty()) return@withContext
        val pdfFile = File(pdfAbsolutePath)
        if (!pdfFile.exists() || !pdfFile.isFile) return@withContext

        val pagesNeedingIndex = pages.filter { p ->
            p.pdfPageIndex != null && searchDao.countByPageAndSource(p.id, SearchMatchSource.PDF.name) == 0
        }
        if (pagesNeedingIndex.isEmpty()) return@withContext

        ensurePdfBoxInitialized(context)
        runCatching {
            PDDocument.load(pdfFile).use { doc ->
                val totalPdfPages = doc.numberOfPages
                val stripper = PDFTextStripper()
                for (page in pagesNeedingIndex) {
                    val pdfIdx = page.pdfPageIndex ?: continue
                    val oneBased = pdfIdx + 1
                    if (oneBased !in 1..totalPdfPages) continue
                    stripper.startPage = oneBased
                    stripper.endPage = oneBased
                    val extracted = runCatching { stripper.getText(doc) }.getOrNull().orEmpty()
                    if (extracted.isBlank()) continue
                    val chunks = splitIntoSearchChunks(extracted)
                    val entities = chunks.mapNotNull { chunk ->
                        buildLineEntity(page.id, SearchMatchSource.PDF, chunk, null, page.contentVersion)
                    }
                    if (entities.isNotEmpty()) {
                        searchDao.replaceForPageAndSource(
                            pageId = page.id,
                            source = SearchMatchSource.PDF.name,
                            lines = entities,
                        )
                    }
                }
            }
        }
        Unit
    }

    override suspend fun searchGlobal(query: String): GlobalSearchResults = withContext(ioDispatcher) {
        val trimmed = query.trim()
        val ftsQuery = SearchNormalizer.toFtsPrefixQuery(trimmed)
        if (ftsQuery.isEmpty()) {
            return@withContext GlobalSearchResults(query = trimmed)
        }

        val allSubjects = subjectDao.getAll().map { e ->
            Subject(
                id = e.id,
                name = e.name,
                shortName = e.shortName,
                colorArgb = e.colorArgb,
                iconKey = e.iconKey,
                defaultMode = runCatching { WorkspaceMode.valueOf(e.defaultMode) }.getOrDefault(WorkspaceMode.STUDY),
                defaultTemplate = runCatching { TemplateType.valueOf(e.defaultTemplate) }.getOrDefault(TemplateType.GRID_5MM),
                isInbox = e.isInbox,
                sortOrder = e.sortOrder,
                parentId = e.parentId,
            )
        }
        val matchingFolders = allSubjects.filter { sub ->
            SearchNormalizer.matches(SearchNormalizer.normalizeForIndex("${sub.name} ${sub.shortName}"), trimmed)
        }

        val allActiveNotebooks = notebookDao.getAllActive().map { e ->
            Notebook(
                id = e.id,
                subjectId = e.subjectId,
                title = e.title,
                paperType = runCatching { PaperType.valueOf(e.paperType) }.getOrDefault(PaperType.WARM_IVORY),
                alwaysLight = e.alwaysLight,
                defaultTemplate = runCatching { TemplateType.valueOf(e.defaultTemplate) }.getOrDefault(TemplateType.GRID_5MM),
                workspaceMode = runCatching { WorkspaceMode.valueOf(e.workspaceMode) }.getOrDefault(WorkspaceMode.STUDY),
                scrollingDirection = runCatching { ScrollingDirection.valueOf(e.scrollingDirection) }.getOrDefault(ScrollingDirection.HORIZONTAL),
                sourcePdfId = e.sourcePdfId,
                isQuickNote = e.isQuickNote,
                isArchived = e.isArchived,
                isFavorite = e.isFavorite,
                deletedAt = e.deletedAt,
                createdAt = e.createdAt,
                updatedAt = e.updatedAt,
                lastOpenedAt = e.lastOpenedAt,
            )
        }
        val matchingNotebooks = allActiveNotebooks.filter { nb ->
            SearchNormalizer.matches(SearchNormalizer.normalizeForIndex(nb.title), trimmed)
        }

        val ftsRows = runCatching { searchDao.searchGlobalFts(ftsQuery, limit = 160) }.getOrDefault(emptyList())
        val dedupByPage = LinkedHashMap<String, SearchPageHit>()
        for (row in ftsRows) {
            if (dedupByPage.containsKey(row.pageId)) continue
            val source = SearchMatchSource.fromStored(row.source)
            dedupByPage[row.pageId] = SearchPageHit(
                notebookId = row.notebookId,
                notebookTitle = row.notebookTitle,
                subjectId = row.subjectId,
                pageId = row.pageId,
                pageIndex = row.pagePosition,
                source = source,
                snippet = SearchNormalizer.extractSnippet(row.text, trimmed),
                matchedText = row.text,
            )
        }

        GlobalSearchResults(
            query = trimmed,
            matchingFolders = matchingFolders,
            matchingNotebooks = matchingNotebooks,
            matchingPages = dedupByPage.values.toList(),
        )
    }

    override suspend fun searchInNotebook(
        notebookId: String,
        query: String,
    ): List<InDocumentSearchHit> = withContext(ioDispatcher) {
        val trimmed = query.trim()
        val ftsQuery = SearchNormalizer.toFtsPrefixQuery(trimmed)
        if (ftsQuery.isEmpty() || notebookId.isBlank()) return@withContext emptyList()

        val rows = runCatching { searchDao.searchInNotebookFts(notebookId, ftsQuery, limit = 200) }
            .getOrDefault(emptyList())
        val dedupByPage = LinkedHashMap<String, InDocumentSearchHit>()
        for (row in rows) {
            if (dedupByPage.containsKey(row.pageId)) continue
            dedupByPage[row.pageId] = InDocumentSearchHit(
                pageId = row.pageId,
                pageIndex = row.pagePosition,
                source = SearchMatchSource.fromStored(row.source),
                snippet = SearchNormalizer.extractSnippet(row.text, trimmed),
            )
        }
        dedupByPage.values.sortedBy { it.pageIndex }
    }

    companion object {
        @Volatile
        private var pdfBoxInitialized: Boolean = false

        private fun ensurePdfBoxInitialized(context: Context) {
            if (!pdfBoxInitialized) {
                synchronized(this) {
                    if (!pdfBoxInitialized) {
                        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
                        pdfBoxInitialized = true
                    }
                }
            }
        }

        internal fun buildLineEntity(
            pageId: String,
            source: SearchMatchSource,
            rawText: String,
            languageTag: String?,
            contentVersion: Long,
        ): RecognizedLineEntity? {
            val cleaned = rawText.replace(Regex("\\s+"), " ").trim()
            if (cleaned.isEmpty()) return null
            val normalized = SearchNormalizer.normalizeForIndex(cleaned)
            if (normalized.isEmpty()) return null
            return RecognizedLineEntity(
                pageId = pageId,
                source = source.name,
                languageTag = languageTag,
                text = cleaned,
                normalizedText = normalized,
                bboxLeft = 0f,
                bboxTop = 0f,
                bboxRight = 0f,
                bboxBottom = 0f,
                contentVersion = contentVersion,
            )
        }

        internal fun splitIntoSearchChunks(rawText: String, maxChunkChars: Int = 512): List<String> {
            val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return emptyList()
            val chunks = ArrayList<String>()
            val current = StringBuilder()
            for (line in lines) {
                if (current.isNotEmpty() && current.length + 1 + line.length > maxChunkChars) {
                    chunks.add(current.toString())
                    current.clear()
                }
                if (current.isNotEmpty()) current.append(' ')
                current.append(line)
            }
            if (current.isNotEmpty()) chunks.add(current.toString())
            return chunks
        }
    }
}

/**
 * Pure JVM, zero-Android in-memory offline search index sharing the exact [SearchNormalizer]
 * indexing and query semantics used by [SearchIndexEngine] + Room FTS4.
 */
class InMemoryOfflineSearchIndex {
    data class Entry(
        val notebookId: String,
        val notebookTitle: String,
        val subjectId: String,
        val pageId: String,
        val pageIndex: Int,
        val source: SearchMatchSource,
        val rawText: String,
        val normalizedText: String,
    )

    private val entries = ArrayList<Entry>()

    fun replacePageSource(
        notebookId: String,
        notebookTitle: String,
        subjectId: String,
        pageId: String,
        pageIndex: Int,
        source: SearchMatchSource,
        texts: List<String>,
    ) {
        entries.removeAll { it.pageId == pageId && it.source == source }
        for (raw in texts) {
            val cleaned = raw.replace(Regex("\\s+"), " ").trim()
            if (cleaned.isEmpty()) continue
            val norm = SearchNormalizer.normalizeForIndex(cleaned)
            if (norm.isEmpty()) continue
            entries.add(
                Entry(
                    notebookId = notebookId,
                    notebookTitle = notebookTitle,
                    subjectId = subjectId,
                    pageId = pageId,
                    pageIndex = pageIndex,
                    source = source,
                    rawText = cleaned,
                    normalizedText = norm,
                ),
            )
        }
    }

    fun searchGlobal(
        query: String,
        folders: List<Subject>,
        activeNotebooks: List<Notebook>,
    ): GlobalSearchResults {
        val trimmed = query.trim()
        if (SearchNormalizer.tokenize(trimmed).isEmpty()) return GlobalSearchResults(query = trimmed)
        val activeIds = activeNotebooks.filter { it.deletedAt == null && !it.isArchived }.map { it.id }.toSet()
        val matchingFolders = folders.filter {
            SearchNormalizer.matches(SearchNormalizer.normalizeForIndex("${it.name} ${it.shortName}"), trimmed)
        }
        val matchingNotebooks = activeNotebooks.filter {
            it.deletedAt == null && !it.isArchived &&
                SearchNormalizer.matches(SearchNormalizer.normalizeForIndex(it.title), trimmed)
        }
        val dedup = LinkedHashMap<String, SearchPageHit>()
        for (e in entries) {
            if (e.notebookId !in activeIds) continue
            if (dedup.containsKey(e.pageId)) continue
            if (SearchNormalizer.matches(e.normalizedText, trimmed)) {
                dedup[e.pageId] = SearchPageHit(
                    notebookId = e.notebookId,
                    notebookTitle = e.notebookTitle,
                    subjectId = e.subjectId,
                    pageId = e.pageId,
                    pageIndex = e.pageIndex,
                    source = e.source,
                    snippet = SearchNormalizer.extractSnippet(e.rawText, trimmed),
                    matchedText = e.rawText,
                )
            }
        }
        return GlobalSearchResults(
            query = trimmed,
            matchingFolders = matchingFolders,
            matchingNotebooks = matchingNotebooks,
            matchingPages = dedup.values.toList(),
        )
    }

    fun searchInNotebook(notebookId: String, query: String): List<InDocumentSearchHit> {
        val trimmed = query.trim()
        if (SearchNormalizer.tokenize(trimmed).isEmpty()) return emptyList()
        val dedup = LinkedHashMap<String, InDocumentSearchHit>()
        for (e in entries.filter { it.notebookId == notebookId }.sortedBy { it.pageIndex }) {
            if (dedup.containsKey(e.pageId)) continue
            if (SearchNormalizer.matches(e.normalizedText, trimmed)) {
                dedup[e.pageId] = InDocumentSearchHit(
                    pageId = e.pageId,
                    pageIndex = e.pageIndex,
                    source = e.source,
                    snippet = SearchNormalizer.extractSnippet(e.rawText, trimmed),
                )
            }
        }
        return dedup.values.sortedBy { it.pageIndex }
    }
}
