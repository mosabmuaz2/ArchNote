package com.archnote.core.data

import android.content.ComponentCallbacks2
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.ink.geometry.ImmutableBox
import com.archnote.core.common.Clock
import com.archnote.core.common.DefaultDispatcher
import com.archnote.core.common.IoDispatcher
import com.archnote.core.common.UuidV7
import com.archnote.core.database.DatabaseSeedFactory
import com.archnote.core.database.dao.MediaDao
import com.archnote.core.database.dao.NotebookDao
import com.archnote.core.database.dao.OpenTabDao
import com.archnote.core.database.dao.OutlineDao
import com.archnote.core.database.dao.PageContentDao
import com.archnote.core.database.dao.PageDao
import com.archnote.core.database.dao.PenSlotDao
import com.archnote.core.database.dao.SubjectDao
import com.archnote.core.database.entity.NotebookEntity
import com.archnote.core.database.entity.OpenTabEntity
import com.archnote.core.database.entity.OutlineEntryEntity
import com.archnote.core.database.entity.PageEntity
import com.archnote.core.database.entity.PenSlotEntity
import com.archnote.core.database.entity.SubjectEntity
import com.archnote.core.domain.CacheMaintenanceRepository
import com.archnote.core.domain.InkStroke
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.OpenTabRepository
import com.archnote.core.domain.PageContent
import com.archnote.core.domain.PageDiff
import com.archnote.core.domain.PageRepository
import com.archnote.core.domain.PenSlotRepository
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.PdfPageRenderer
import com.archnote.core.ink.StrokeCodec
import com.archnote.core.model.AppSettings
import com.archnote.core.model.AppThemeMode
import com.archnote.core.model.MotionAppearanceMode
import com.archnote.core.model.BrushKind
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.EraserSize
import com.archnote.core.model.GraphiteHardness
import com.archnote.core.model.Handedness
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.MathAnswerInsertMode
import com.archnote.core.model.TriangleLabelOutputMode
import com.archnote.core.model.Notebook
import com.archnote.core.model.NotebookCoverCatalog
import com.archnote.core.model.OutlineEntry
import com.archnote.core.model.Page
import com.archnote.core.model.PageManagerMath
import com.archnote.core.model.PageRotationMath
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.PaperType
import com.archnote.core.model.PenSlot
import com.archnote.core.model.PersistedOpenTab
import com.archnote.core.model.PressureSensitivity
import com.archnote.core.model.SeedIds
import com.archnote.core.model.Subject
import com.archnote.core.model.TemplateType
import com.archnote.core.model.ToolbarCustomization
import com.archnote.core.model.WorkspaceMode
import com.archnote.core.model.WorldUnits
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private val Context.archNoteDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class NotebookRepositoryImpl @Inject constructor(
    private val subjectDao: SubjectDao,
    private val notebookDao: NotebookDao,
    private val pageDao: PageDao,
    private val penSlotDao: PenSlotDao,
    private val outlineDao: OutlineDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val clock: Clock,
) : NotebookRepository {

    private val seedMutex = Mutex()
    private var seeded = false

    override fun observeSubjects(): Flow<List<Subject>> =
        subjectDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeNotebooks(subjectId: String?): Flow<List<Notebook>> {
        val source = if (subjectId == null) {
            notebookDao.observeAllActive()
        } else {
            notebookDao.observeBySubject(subjectId)
        }
        return source.map { list -> list.map { it.toDomain() } }
    }

    override fun observeTrashedNotebooks(): Flow<List<Notebook>> =
        notebookDao.observeTrashed().map { list -> list.map { it.toDomain() } }

    override suspend fun createSubject(
        name: String,
        colorArgb: Int,
        parentId: String?,
    ): Subject = withContext(ioDispatcher) {
        ensureSeeded()
        val now = clock.nowMillis()
        val trimmed = name.trim().ifEmpty { "Folder" }
        val shortName = trimmed.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.take(2).uppercase() }
            .take(3)
            .ifEmpty { "FD" }
        val existing = subjectDao.getAll()
        val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: 0) + 1
        val entity = SubjectEntity(
            id = UuidV7.next(now),
            name = trimmed,
            shortName = shortName,
            colorArgb = colorArgb,
            iconKey = "folder",
            defaultMode = WorkspaceMode.STUDY.name,
            defaultTemplate = TemplateType.GRID_5MM.name,
            languageHints = "de-DE,en-US,ar",
            isInbox = false,
            sortOrder = nextOrder,
            parentId = parentId,
            createdAt = now,
            updatedAt = now,
        )
        subjectDao.upsert(entity)
        entity.toDomain()
    }

    override suspend fun renameSubject(
        subjectId: String,
        newName: String,
        colorArgb: Int?,
    ) = withContext(ioDispatcher) {
        val trimmed = newName.trim().ifEmpty { "Folder" }
        val shortName = trimmed.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.take(2).uppercase() }
            .take(3)
            .ifEmpty { "FD" }
        val now = clock.nowMillis()
        if (colorArgb != null) {
            subjectDao.renameAndRecolor(subjectId, trimmed, shortName, colorArgb, now)
        } else {
            subjectDao.rename(subjectId, trimmed, shortName, now)
        }
    }

    override suspend fun deleteSubject(subjectId: String) = withContext(ioDispatcher) {
        if (subjectId == SeedIds.SUBJECT_INBOX) return@withContext
        val now = clock.nowMillis()
        notebookDao.reassignSubject(subjectId, SeedIds.SUBJECT_INBOX, now)
        subjectDao.clearParentReference(subjectId)
        subjectDao.deleteById(subjectId)
    }

    override fun observeNotebook(notebookId: String): Flow<Notebook?> =
        notebookDao.observeById(notebookId).map { it?.toDomain() }

    override fun observePages(notebookId: String): Flow<List<Page>> =
        pageDao.observeByNotebook(notebookId).map { list -> list.map { it.toDomain() } }

    override suspend fun getNotebook(notebookId: String): Notebook? = withContext(ioDispatcher) {
        notebookDao.getById(notebookId)?.toDomain()
    }

    override suspend fun getPages(notebookId: String): List<Page> = withContext(ioDispatcher) {
        pageDao.getByNotebook(notebookId).map { it.toDomain() }
    }

    override suspend fun createNotebook(
        subjectId: String,
        title: String,
        paperType: PaperType,
        template: TemplateType,
        mode: WorkspaceMode,
        isQuickNote: Boolean,
        coverStyleId: String,
        paperSize: PaperSize,
        paperOrientation: PaperOrientation,
        lineSpacingMm: Float,
        gridSpacingMm: Float,
    ): Notebook = withContext(ioDispatcher) {
        ensureSeeded()
        val now = clock.nowMillis()
        val nbId = UuidV7.next(now)
        val (pageW, pageH) = paperSize.dimensionsWorldUnits(paperOrientation)
        val initialSpacing = PaperSpacingConfig.effectiveSpacingMm(
            template = template,
            pageSpacingMm = null,
            notebookLineSpacingMm = lineSpacingMm,
            notebookGridSpacingMm = gridSpacingMm,
        ).takeIf { it > 0f }
        val entity = NotebookEntity(
            id = nbId,
            subjectId = subjectId,
            title = title.ifBlank { "Untitled Note" },
            paperType = paperType.name,
            alwaysLight = false,
            defaultTemplate = template.name,
            workspaceMode = mode.name,
            coverStyleId = coverStyleId,
            defaultPaperSize = paperSize.name,
            defaultPaperOrientation = paperOrientation.name,
            defaultLineSpacingMm = lineSpacingMm,
            defaultGridSpacingMm = gridSpacingMm,
            sourcePdfId = null,
            isQuickNote = isQuickNote,
            isArchived = false,
            createdAt = now,
            updatedAt = now,
            lastOpenedAt = now,
        )
        notebookDao.upsert(entity)
        val firstPage = PageEntity(
            id = UuidV7.next(now + 1),
            notebookId = nbId,
            position = 0,
            template = template.name,
            paperOverride = null,
            widthUnits = pageW,
            heightUnits = pageH,
            spacingMm = initialSpacing,
            pdfId = null,
            pdfPageIndex = null,
            marginRightUnits = 0f,
            marginBottomUnits = 0f,
            nextZIndex = 1L,
            contentVersion = 0L,
            indexedVersion = 0L,
            createdAt = now,
            updatedAt = now,
        )
        pageDao.upsert(firstPage)
        entity.toDomain()
    }

    override suspend fun updateNotebookCover(notebookId: String, coverStyleId: String) = withContext(ioDispatcher) {
        notebookDao.updateCoverStyle(notebookId, coverStyleId, clock.nowMillis())
    }

    override suspend fun updateNotebookPaperDefaults(
        notebookId: String,
        paperSize: PaperSize,
        orientation: PaperOrientation,
        lineSpacingMm: Float,
        gridSpacingMm: Float,
    ) = withContext(ioDispatcher) {
        notebookDao.updatePaperDefaults(
            notebookId = notebookId,
            paperSize = paperSize.name,
            orientation = orientation.name,
            lineSpacingMm = lineSpacingMm,
            gridSpacingMm = gridSpacingMm,
            now = clock.nowMillis(),
        )
    }

    override suspend fun renameNotebook(notebookId: String, newTitle: String) = withContext(ioDispatcher) {
        notebookDao.rename(notebookId, newTitle.trim().ifEmpty { "Untitled Note" }, clock.nowMillis())
    }

    override suspend fun moveNotebookToSubject(notebookId: String, subjectId: String) = withContext(ioDispatcher) {
        notebookDao.updateSubjectId(notebookId, subjectId, clock.nowMillis())
    }

    override suspend fun toggleNotebookFavorite(notebookId: String, isFavorite: Boolean) = withContext(ioDispatcher) {
        notebookDao.updateFavorite(notebookId, isFavorite, clock.nowMillis())
    }

    override suspend fun moveNotebookToTrash(notebookId: String) = withContext(ioDispatcher) {
        notebookDao.softDelete(notebookId, clock.nowMillis())
    }

    override suspend fun restoreNotebookFromTrash(notebookId: String) = withContext(ioDispatcher) {
        notebookDao.restoreFromTrash(notebookId, clock.nowMillis())
    }

    override suspend fun permanentlyDeleteNotebook(notebookId: String) = withContext(ioDispatcher) {
        notebookDao.deleteById(notebookId)
    }

    override suspend fun emptyTrash() = withContext(ioDispatcher) {
        notebookDao.emptyTrash()
    }

    override suspend fun deleteNotebook(notebookId: String) = moveNotebookToTrash(notebookId)

    override suspend fun updateNotebookPaper(notebookId: String, paperType: PaperType) = withContext(ioDispatcher) {
        notebookDao.updatePaperType(notebookId, paperType.name, clock.nowMillis())
    }

    override suspend fun updateNotebookMode(notebookId: String, mode: WorkspaceMode) = withContext(ioDispatcher) {
        notebookDao.updateWorkspaceMode(notebookId, mode.name, clock.nowMillis())
    }

    override suspend fun updateNotebookScrollingDirection(
        notebookId: String,
        direction: com.archnote.core.model.ScrollingDirection,
    ) = withContext(ioDispatcher) {
        notebookDao.updateScrollingDirection(notebookId, direction.name, clock.nowMillis())
    }

    override suspend fun touchLastOpened(notebookId: String) = withContext(ioDispatcher) {
        notebookDao.touchLastOpened(notebookId, clock.nowMillis())
    }

    override suspend fun addPage(notebookId: String, template: TemplateType): Page = withContext(ioDispatcher) {
        val now = clock.nowMillis()
        val notebook = notebookDao.getById(notebookId)?.toDomain()
        val existing = pageDao.getByNotebook(notebookId)
        val nextPos = (existing.maxOfOrNull { it.position } ?: -1) + 1
        val paperSize = notebook?.defaultPaperSize ?: PaperSize.A4
        val orientation = notebook?.defaultPaperOrientation ?: PaperOrientation.PORTRAIT
        val (pageW, pageH) = paperSize.dimensionsWorldUnits(orientation)
        val spacing = PaperSpacingConfig.effectiveSpacingMm(
            template = template,
            pageSpacingMm = null,
            notebookLineSpacingMm = notebook?.defaultLineSpacingMm ?: PaperSpacingConfig.DEFAULT_RULED_MM,
            notebookGridSpacingMm = notebook?.defaultGridSpacingMm ?: PaperSpacingConfig.DEFAULT_GRID_MM,
        ).takeIf { it > 0f }
        val page = PageEntity(
            id = UuidV7.next(now),
            notebookId = notebookId,
            position = nextPos,
            template = template.name,
            paperOverride = null,
            widthUnits = pageW,
            heightUnits = pageH,
            spacingMm = spacing,
            pdfId = null,
            pdfPageIndex = null,
            marginRightUnits = 0f,
            marginBottomUnits = 0f,
            nextZIndex = 1L,
            contentVersion = 0L,
            indexedVersion = 0L,
            createdAt = now,
            updatedAt = now,
        )
        pageDao.upsert(page)
        page.toDomain()
    }

    override suspend fun insertPage(page: Page) = withContext(ioDispatcher) {
        pageDao.upsert(
            PageEntity(
                id = page.id,
                notebookId = page.notebookId,
                position = page.position,
                template = page.template.name,
                paperOverride = page.paperOverride?.name,
                widthUnits = page.widthUnits,
                heightUnits = page.heightUnits,
                spacingMm = page.spacingMm,
                pdfId = page.pdfId,
                pdfAssetPath = page.pdfAssetPath,
                pdfPageIndex = page.pdfPageIndex,
                marginRightUnits = page.marginRightUnits,
                marginBottomUnits = page.marginBottomUnits,
                isBookmarked = page.isBookmarked,
                rotationDegrees = PageRotationMath.normalize(page.rotationDegrees),
                nextZIndex = page.nextZIndex,
                contentVersion = page.contentVersion,
                indexedVersion = 0L,
                createdAt = page.createdAt,
                updatedAt = page.updatedAt,
            ),
        )
    }

    override suspend fun deletePage(pageId: String) = withContext(ioDispatcher) {
        val target = pageDao.getById(pageId) ?: return@withContext
        val allPages = pageDao.getByNotebook(target.notebookId)
        if (allPages.size <= 1) return@withContext // Keep at least 1 page per notebook
        pageDao.deleteById(pageId)
        allPages.filter { it.id != pageId }.forEachIndexed { idx, p ->
            if (p.position != idx) pageDao.updatePosition(p.id, idx)
        }
    }

    override suspend fun updatePageTemplate(pageId: String, template: TemplateType) = withContext(ioDispatcher) {
        pageDao.updateTemplate(pageId, template.name, clock.nowMillis())
    }

    override suspend fun updatePagePaperOverride(pageId: String, paperType: PaperType?) = withContext(ioDispatcher) {
        pageDao.updatePaperOverride(pageId, paperType?.name, clock.nowMillis())
    }

    override suspend fun updatePageMargins(
        pageId: String,
        marginRightUnits: Float,
        marginBottomUnits: Float,
        template: TemplateType,
    ) = withContext(ioDispatcher) {
        pageDao.updateMarginsAndTemplate(
            pageId = pageId,
            marginRightUnits = marginRightUnits.coerceAtLeast(0f),
            marginBottomUnits = marginBottomUnits.coerceAtLeast(0f),
            template = template.name,
            now = clock.nowMillis(),
        )
    }

    override suspend fun updatePagePdfDimensions(
        pageId: String,
        widthUnits: Float,
        heightUnits: Float,
        marginRightUnits: Float,
        marginBottomUnits: Float,
    ) = withContext(ioDispatcher) {
        pageDao.updatePdfDimensions(
            pageId = pageId,
            widthUnits = widthUnits.coerceAtLeast(1f),
            heightUnits = heightUnits.coerceAtLeast(1f),
            marginRightUnits = marginRightUnits.coerceAtLeast(0f),
            marginBottomUnits = marginBottomUnits.coerceAtLeast(0f),
            now = clock.nowMillis(),
        )
    }

    override suspend fun updatePageBookmarked(pageId: String, isBookmarked: Boolean) = withContext(ioDispatcher) {
        pageDao.updateBookmarked(pageId, isBookmarked, clock.nowMillis())
    }

    override suspend fun updatePageRotation(pageId: String, rotationDegrees: Int) = withContext(ioDispatcher) {
        pageDao.updateRotationDegrees(pageId, PageRotationMath.normalize(rotationDegrees), clock.nowMillis())
    }

    override suspend fun updatePagePaperConfig(
        pageId: String,
        widthUnits: Float,
        heightUnits: Float,
        template: TemplateType,
        paperOverride: PaperType?,
        spacingMm: Float?,
    ) = withContext(ioDispatcher) {
        pageDao.updatePaperConfig(
            pageId = pageId,
            widthUnits = widthUnits.coerceAtLeast(100f),
            heightUnits = heightUnits.coerceAtLeast(100f),
            template = template.name,
            paperOverride = paperOverride?.name,
            spacingMm = spacingMm?.takeIf { it > 0f },
            now = clock.nowMillis(),
        )
    }

    override suspend fun applyPaperConfigToAllNonPdfPages(
        notebookId: String,
        paperSize: PaperSize,
        orientation: PaperOrientation,
        template: TemplateType,
        paperType: PaperType,
        spacingMm: Float?,
    ) = withContext(ioDispatcher) {
        val now = clock.nowMillis()
        val (w, h) = paperSize.dimensionsWorldUnits(orientation)
        val notebook = notebookDao.getById(notebookId)?.toDomain()
        val nextLineSpacing = if (PaperSpacingConfig.familyFor(template) == com.archnote.core.model.TemplateSpacingFamily.RULED && spacingMm != null && spacingMm > 0f) {
            spacingMm
        } else {
            notebook?.defaultLineSpacingMm ?: PaperSpacingConfig.DEFAULT_RULED_MM
        }
        val nextGridSpacing = if (PaperSpacingConfig.familyFor(template) == com.archnote.core.model.TemplateSpacingFamily.GRID && spacingMm != null && spacingMm > 0f) {
            spacingMm
        } else {
            notebook?.defaultGridSpacingMm ?: PaperSpacingConfig.DEFAULT_GRID_MM
        }
        notebookDao.updatePaperType(notebookId, paperType.name, now)
        notebookDao.updateDefaultTemplate(notebookId, template.name, now)
        notebookDao.updatePaperDefaults(
            notebookId = notebookId,
            paperSize = paperSize.name,
            orientation = orientation.name,
            lineSpacingMm = nextLineSpacing,
            gridSpacingMm = nextGridSpacing,
            now = now,
        )
        pageDao.updatePaperConfigForAllNonPdfPages(
            notebookId = notebookId,
            widthUnits = w,
            heightUnits = h,
            template = template.name,
            paperOverride = null,
            spacingMm = spacingMm?.takeIf { it > 0f },
            now = now,
        )
    }

    override suspend fun addPagesBulk(
        notebookId: String,
        count: Int,
        template: TemplateType,
        paperSize: PaperSize,
        orientation: PaperOrientation,
        spacingMm: Float?,
        insertAtPosition: Int,
    ): List<Page> = withContext(ioDispatcher) {
        val safeCount = count.coerceIn(1, 200)
        val now = clock.nowMillis()
        val existing = pageDao.getByNotebook(notebookId).sortedBy { it.position }
        val insertPos = insertAtPosition.coerceIn(0, existing.size)
        val (w, h) = paperSize.dimensionsWorldUnits(orientation)

        // Shift trailing pages down from highest index first to respect UNIQUE(notebook_id, position)
        for (i in existing.lastIndex downTo insertPos) {
            pageDao.updatePosition(existing[i].id, i + safeCount)
        }

        val newEntities = (0 until safeCount).map { offset ->
            PageEntity(
                id = UuidV7.next(now + offset.toLong()),
                notebookId = notebookId,
                position = insertPos + offset,
                template = template.name,
                paperOverride = null,
                widthUnits = w,
                heightUnits = h,
                spacingMm = spacingMm?.takeIf { it > 0f },
                pdfId = null,
                pdfAssetPath = null,
                pdfPageIndex = null,
                marginRightUnits = 0f,
                marginBottomUnits = 0f,
                rotationDegrees = 0,
                nextZIndex = 1L,
                contentVersion = 0L,
                indexedVersion = 0L,
                createdAt = now,
                updatedAt = now,
            )
        }
        pageDao.upsertAll(newEntities)
        newEntities.map { it.toDomain() }
    }

    override suspend fun reorderPages(notebookId: String, orderedPageIds: List<String>) = withContext(ioDispatcher) {
        val existing = pageDao.getByNotebook(notebookId).map { it.toDomain() }
        if (existing.size <= 1) return@withContext
        val normalized = PageManagerMath.reorderAndNormalize(existing, orderedPageIds)
        pageDao.reorderPositions(normalized.map { it.id })
    }

    override suspend fun deletePages(notebookId: String, pageIds: Set<String>): Int = withContext(ioDispatcher) {
        if (pageIds.isEmpty()) return@withContext 0
        val existing = pageDao.getByNotebook(notebookId).map { it.toDomain() }
        if (existing.size <= 1) return@withContext 0
        val remaining = PageManagerMath.deleteWithGuardAndNormalize(existing, pageIds)
        val remainingIds = remaining.mapTo(HashSet()) { it.id }
        val idsToActuallyDelete = existing.map { it.id }.filterNot { it in remainingIds }
        if (idsToActuallyDelete.isEmpty()) return@withContext 0
        idsToActuallyDelete.chunked(500).forEach { chunk ->
            pageDao.deleteByIds(chunk)
        }
        pageDao.reorderPositions(remaining.map { it.id })
        idsToActuallyDelete.size
    }

    override suspend fun rotatePages(pageIds: List<String>, deltaDegrees: Int) = withContext(ioDispatcher) {
        val now = clock.nowMillis()
        for (id in pageIds) {
            val page = pageDao.getById(id) ?: continue
            val next = PageRotationMath.normalize(page.rotationDegrees + deltaDegrees)
            pageDao.updateRotationDegrees(id, next, now)
        }
    }

    override suspend fun insertPageAtPosition(page: Page) = withContext(ioDispatcher) {
        val existing = pageDao.getByNotebook(page.notebookId).sortedBy { it.position }
        val insertPos = page.position.coerceIn(0, existing.size)
        // Shift trailing pages down from highest position first to respect UNIQUE(notebook_id, position)
        for (i in existing.lastIndex downTo insertPos) {
            pageDao.updatePosition(existing[i].id, i + 1)
        }
        pageDao.upsert(
            PageEntity(
                id = page.id,
                notebookId = page.notebookId,
                position = insertPos,
                template = page.template.name,
                paperOverride = page.paperOverride?.name,
                widthUnits = page.widthUnits,
                heightUnits = page.heightUnits,
                spacingMm = page.spacingMm,
                pdfId = page.pdfId,
                pdfAssetPath = page.pdfAssetPath,
                pdfPageIndex = page.pdfPageIndex,
                marginRightUnits = page.marginRightUnits,
                marginBottomUnits = page.marginBottomUnits,
                isBookmarked = page.isBookmarked,
                rotationDegrees = PageRotationMath.normalize(page.rotationDegrees),
                nextZIndex = page.nextZIndex,
                contentVersion = page.contentVersion,
                indexedVersion = 0L,
                createdAt = page.createdAt,
                updatedAt = page.updatedAt,
            ),
        )
    }

    override fun observeOutlineEntries(notebookId: String): Flow<List<OutlineEntry>> =
        outlineDao.observeByNotebook(notebookId).map { list -> list.map { it.toDomain() } }

    override suspend fun getOutlineEntries(notebookId: String): List<OutlineEntry> = withContext(ioDispatcher) {
        outlineDao.getByNotebook(notebookId).map { it.toDomain() }
    }

    override suspend fun addOutlineEntry(notebookId: String, pageId: String, title: String): OutlineEntry =
        withContext(ioDispatcher) {
            val now = clock.nowMillis()
            val entry = OutlineEntryEntity(
                id = UuidV7.next(now),
                notebookId = notebookId,
                pageId = pageId,
                title = title.trim().ifEmpty { "Untitled Section" },
                createdAt = now,
            )
            outlineDao.upsert(entry)
            entry.toDomain()
        }

    override suspend fun deleteOutlineEntry(entryId: String) = withContext(ioDispatcher) {
        outlineDao.deleteById(entryId)
    }

    override suspend fun ensureSeeded(): String = seedMutex.withLock {
        withContext(ioDispatcher) {
            if (!seeded) {
                val now = clock.nowMillis()
                if (subjectDao.count() == 0) {
                    subjectDao.insertAll(DatabaseSeedFactory.defaultSubjects(now))
                }
                if (penSlotDao.count() == 0) {
                    penSlotDao.upsertAll(DatabaseSeedFactory.defaultPenSlots())
                }
                if (notebookDao.count() == 0) {
                    notebookDao.upsert(DatabaseSeedFactory.starterNotebook(now))
                    pageDao.upsert(DatabaseSeedFactory.starterPage(now))
                }
                seeded = true
            }
            SeedIds.STARTER_NOTEBOOK
        }
    }
}

@Singleton
class PageRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pageContentDao: PageContentDao,
    private val mediaDao: MediaDao,
    private val brushRegistry: BrushRegistry,
    private val writeQueue: PageWriteQueue,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : PageRepository {

    override suspend fun loadPageContent(pageId: String): PageContent {
        val loaded = withContext(ioDispatcher) {
            val strokes = pageContentDao.loadStrokes(pageId)
            val shapes = pageContentDao.loadShapes(pageId)
            val stamps = pageContentDao.loadStamps(pageId)
            val images = pageContentDao.loadImages(pageId)
            val textBoxes = pageContentDao.loadTextBoxes(pageId)
            val stickyNotes = pageContentDao.loadStickyNotes(pageId)
            val hashes = images.map { it.mediaSha256 }.distinct()
            val mediaMap = if (hashes.isEmpty()) {
                emptyMap()
            } else {
                mediaDao.getByHashes(hashes).associateBy { it.sha256 }
            }
            LoadedPageRows(strokes, shapes, stamps, images, textBoxes, stickyNotes, mediaMap)
        }
        return withContext(defaultDispatcher) {
            val decoded = loaded.strokes.mapNotNull { entity ->
                val stroke = StrokeCodec.decodeStroke(
                    bytes = entity.inputs,
                    brushRegistry = brushRegistry,
                    familyId = entity.brushFamilyId,
                    colorArgb = entity.colorArgb,
                    sizeUnits = entity.sizeUnits,
                    epsilon = entity.epsilon,
                ) ?: return@mapNotNull null

                val rawBox = stroke.shape.computeBoundingBox()
                val box = if (rawBox != null) {
                    ImmutableBox.fromTwoPoints(
                        androidx.ink.geometry.ImmutableVec(rawBox.xMin, rawBox.yMin),
                        androidx.ink.geometry.ImmutableVec(rawBox.xMax, rawBox.yMax),
                    )
                } else {
                    ImmutableBox.fromTwoPoints(
                        androidx.ink.geometry.ImmutableVec(entity.bboxLeft, entity.bboxTop),
                        androidx.ink.geometry.ImmutableVec(entity.bboxRight, entity.bboxBottom),
                    )
                }
                InkStroke(
                    id = entity.id,
                    zIndex = entity.zIndex,
                    bounds = box,
                    stroke = stroke,
                    brushKind = enumOrDefault(entity.brushKind, BrushKind.BALLPOINT),
                    brushFamilyId = entity.brushFamilyId,
                    trueColorArgb = entity.colorArgb,
                    sizeUnits = entity.sizeUnits,
                    epsilon = entity.epsilon,
                    lineStyle = enumOrDefault(entity.lineStyle, LineStyle.SOLID),
                    layer = enumOrDefault(entity.layer, InkLayer.INK),
                    createdAt = entity.createdAt,
                )
            }
            val images = loaded.images.mapNotNull { img ->
                val rel = loaded.mediaByHash[img.mediaSha256]?.relativePath
                    ?: "media/images/${img.mediaSha256}.webp"
                val file = File(context.filesDir, rel)
                ImageMapping.toDomain(img, file.absolutePath)
            }
            PageContent(
                strokes = decoded.toPersistentList(),
                shapes = loaded.shapes.mapNotNull { ShapeMapping.toDomain(it, brushRegistry) }.toPersistentList(),
                stamps = loaded.stamps.mapNotNull { StampMapping.toDomain(it, brushRegistry) }.toPersistentList(),
                images = images.toPersistentList(),
                textBoxes = loaded.textBoxes.map { TextBoxMapping.toDomain(it) }.toPersistentList(),
                stickyNotes = loaded.stickyNotes.map { StickyNoteMapping.toDomain(it) }.toPersistentList(),
            )
        }
    }

    private data class LoadedPageRows(
        val strokes: List<com.archnote.core.database.entity.StrokeEntity>,
        val shapes: List<com.archnote.core.database.entity.ShapeEntity>,
        val stamps: List<com.archnote.core.database.entity.StampEntity>,
        val images: List<com.archnote.core.database.entity.ImageEntity>,
        val textBoxes: List<com.archnote.core.database.entity.TextBoxEntity>,
        val stickyNotes: List<com.archnote.core.database.entity.StickyNoteEntity>,
        val mediaByHash: Map<String, com.archnote.core.database.entity.MediaEntity>,
    )

    override fun enqueueDiff(diff: PageDiff) {
        writeQueue.enqueue(diff)
    }

    override suspend fun flush() {
        writeQueue.flush()
    }
}

@Singleton
class PenSlotRepositoryImpl @Inject constructor(
    private val penSlotDao: PenSlotDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PenSlotRepository {

    override fun observeSlots(mode: WorkspaceMode): Flow<List<PenSlot>> =
        penSlotDao.observeByMode(mode.name).map { list ->
            normalizeSlots(mode, list.map { it.toDomain() })
        }

    override suspend fun getSlots(mode: WorkspaceMode): List<PenSlot> = withContext(ioDispatcher) {
        normalizeSlots(mode, penSlotDao.getByMode(mode.name).map { it.toDomain() })
    }

    override suspend fun updateSlot(slot: PenSlot) = withContext(ioDispatcher) {
        penSlotDao.upsert(
            PenSlotEntity(
                id = slot.id,
                mode = slot.mode.name,
                slotIndex = slot.slotIndex,
                brushKind = slot.brushKind.name,
                colorArgb = slot.colorArgb,
                sizeUnits = slot.sizeUnits,
                lineStyle = slot.lineStyle.name,
                graphiteHardness = slot.graphiteHardness?.name,
            ),
        )
    }

    private fun normalizeSlots(mode: WorkspaceMode, persisted: List<PenSlot>): List<PenSlot> {
        val defaults = defaultSlotsFor(mode)
        val byIndex = persisted.associateBy { it.slotIndex }
        return List(3) { idx ->
            byIndex[idx] ?: defaults[idx]
        }
    }

    private fun defaultSlotsFor(mode: WorkspaceMode): List<PenSlot> =
        DatabaseSeedFactory.defaultPenSlots()
            .filter { it.mode == mode.name }
            .sortedBy { it.slotIndex }
            .map { it.toDomain() }
}

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    private object Keys {
        val HANDEDNESS = stringPreferencesKey("handedness")
        val DOCK_ANCHOR = stringPreferencesKey("dock_anchor")
        val PAPER_FOLLOWS_NIGHT = booleanPreferencesKey("paper_follows_system_night")
        val HIDE_SYSTEM_BARS = booleanPreferencesKey("hide_system_bars_while_writing")
        val ERASER_SIZE = stringPreferencesKey("eraser_size")
        val SCRIBBLE_TO_ERASE = booleanPreferencesKey("scribble_to_erase")
        val MULTI_FINGER_TAP_UNDO_REDO = booleanPreferencesKey("multi_finger_tap_undo_redo_enabled")
        val TWO_FINGER_PAN_IN_EDIT_MODE = booleanPreferencesKey("two_finger_pan_in_edit_mode")
        val ALLOW_TWO_FINGER_PAN_IN_WRITING_LOCK = booleanPreferencesKey("allow_two_finger_pan_in_writing_lock")
        val PRESSURE_SENSITIVITY = stringPreferencesKey("pressure_sensitivity")
        val STROKE_STABILIZATION = intPreferencesKey("stroke_stabilization")
        val AUTO_MATH_SOLVER_ENABLED = booleanPreferencesKey("auto_math_solver_enabled")
        val MATH_ANGLE_MODE = stringPreferencesKey("math_angle_mode")
        val MATH_ANSWER_INSERT_MODE = stringPreferencesKey("math_answer_insert_mode")
        val TRIANGLE_LABEL_OUTPUT_MODE = stringPreferencesKey("triangle_label_output_mode")
        val LAST_BACKUP_AT_EPOCH_MS = longPreferencesKey("last_backup_at_epoch_ms")
        val ACTIVE_TAB_NOTEBOOK_ID = stringPreferencesKey("active_tab_notebook_id")
        val PINNED_LASER_TO_DOCK = booleanPreferencesKey("pinned_laser_to_dock")
        val PINNED_SHAPES_TO_DOCK = booleanPreferencesKey("pinned_shapes_to_dock")
        val ALIGN_OBJECTS_ENABLED = booleanPreferencesKey("align_objects_enabled")
        val HOLD_TO_SHAPE_ENABLED = booleanPreferencesKey("hold_to_shape_enabled")
        val HOLD_TO_SHAPE_DELAY_MS = intPreferencesKey("hold_to_shape_delay_ms")
        val STYLUS_HOVER_PREVIEW_ENABLED = booleanPreferencesKey("stylus_hover_preview_enabled")
        val PALM_COOLDOWN_MS = intPreferencesKey("palm_cooldown_ms")
        val AUTO_HIDE_TOP_BAR_ON_STYLUS = booleanPreferencesKey("auto_hide_top_bar_on_stylus")
        val MATH_PREFER_EXACT_OUTPUT = booleanPreferencesKey("math_prefer_exact_output")
        val MATH_DECIMAL_PLACES = intPreferencesKey("math_decimal_places")
        val CALCULATOR_HAPTIC_FEEDBACK = booleanPreferencesKey("calculator_haptic_feedback")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val MOTION_APPEARANCE_MODE = stringPreferencesKey("motion_appearance_mode")
        val INVERT_PDF_IN_DARK_MODE = booleanPreferencesKey("invert_pdf_in_dark_mode")
        val DEFAULT_PAPER_SIZE = stringPreferencesKey("default_paper_size")
        val DEFAULT_PAPER_ORIENTATION = stringPreferencesKey("default_paper_orientation")
        val DEFAULT_TEMPLATE = stringPreferencesKey("default_template")
        val DEFAULT_LINE_SPACING_MM = floatPreferencesKey("default_line_spacing_mm")
        val DEFAULT_GRID_SPACING_MM = floatPreferencesKey("default_grid_spacing_mm")
        val DEFAULT_SCROLL_DIRECTION = stringPreferencesKey("default_scroll_direction")
        val DEFAULT_PDF_MARGIN_EXPANSION = stringPreferencesKey("default_pdf_margin_expansion")
        val TOOLBAR_CUSTOMIZATION_JSON = stringPreferencesKey("toolbar_customization_json")
    }

    override val settings: Flow<AppSettings> = context.archNoteDataStore.data.map { prefs ->
        AppSettings(
            handedness = enumOrDefault(prefs[Keys.HANDEDNESS], Handedness.RIGHT),
            dockAnchor = enumOrDefault(prefs[Keys.DOCK_ANCHOR], DockAnchor.BOTTOM),
            paperFollowsSystemNight = prefs[Keys.PAPER_FOLLOWS_NIGHT] ?: true,
            hideSystemBarsWhileWriting = prefs[Keys.HIDE_SYSTEM_BARS] ?: false,
            eraserSize = enumOrDefault(prefs[Keys.ERASER_SIZE], EraserSize.STANDARD),
            pressureSensitivity = enumOrDefault(prefs[Keys.PRESSURE_SENSITIVITY], PressureSensitivity.NATURAL),
            strokeStabilization = (prefs[Keys.STROKE_STABILIZATION] ?: 35).coerceIn(0, 100),
            scribbleToEraseEnabled = prefs[Keys.SCRIBBLE_TO_ERASE] ?: true,
            holdToShapeEnabled = prefs[Keys.HOLD_TO_SHAPE_ENABLED] ?: true,
            holdToShapeDelayMs = (prefs[Keys.HOLD_TO_SHAPE_DELAY_MS] ?: 400).coerceIn(350, 800),
            stylusHoverPreviewEnabled = prefs[Keys.STYLUS_HOVER_PREVIEW_ENABLED] ?: true,
            palmCooldownMs = (prefs[Keys.PALM_COOLDOWN_MS] ?: 650).let { if (it in setOf(500, 650, 800, 1200)) it else 650 },
            multiFingerTapUndoRedoEnabled = prefs[Keys.MULTI_FINGER_TAP_UNDO_REDO] ?: true,
            twoFingerPanInEditMode = prefs[Keys.TWO_FINGER_PAN_IN_EDIT_MODE] ?: false,
            allowTwoFingerPanInWritingLock = prefs[Keys.ALLOW_TWO_FINGER_PAN_IN_WRITING_LOCK] ?: false,
            autoHideTopBarOnStylus = prefs[Keys.AUTO_HIDE_TOP_BAR_ON_STYLUS] ?: true,
            autoMathSolverEnabled = prefs[Keys.AUTO_MATH_SOLVER_ENABLED] ?: true,
            mathAngleMode = enumOrDefault(prefs[Keys.MATH_ANGLE_MODE], MathAngleMode.DEG),
            mathAnswerInsertMode = enumOrDefault(
                prefs[Keys.MATH_ANSWER_INSERT_MODE],
                MathAnswerInsertMode.INSERT_AUTOMATICALLY,
            ),
            mathPreferExactOutput = prefs[Keys.MATH_PREFER_EXACT_OUTPUT] ?: true,
            mathDecimalPlaces = (prefs[Keys.MATH_DECIMAL_PLACES] ?: 4).coerceIn(1, 8),
            calculatorHapticFeedbackEnabled = prefs[Keys.CALCULATOR_HAPTIC_FEEDBACK] ?: true,
            triangleLabelOutputMode = enumOrDefault(
                prefs[Keys.TRIANGLE_LABEL_OUTPUT_MODE],
                TriangleLabelOutputMode.ON_TRIANGLE,
            ),
            appThemeMode = enumOrDefault(prefs[Keys.APP_THEME_MODE], AppThemeMode.SYSTEM),
            motionAppearanceMode = enumOrDefault(prefs[Keys.MOTION_APPEARANCE_MODE], MotionAppearanceMode.FULL),
            invertPdfInDarkMode = prefs[Keys.INVERT_PDF_IN_DARK_MODE] ?: true,
            defaultPaperSize = enumOrDefault(prefs[Keys.DEFAULT_PAPER_SIZE], PaperSize.A4),
            defaultPaperOrientation = enumOrDefault(prefs[Keys.DEFAULT_PAPER_ORIENTATION], PaperOrientation.PORTRAIT),
            defaultTemplate = enumOrDefault(prefs[Keys.DEFAULT_TEMPLATE], TemplateType.GRID_5MM),
            defaultLineSpacingMm = (prefs[Keys.DEFAULT_LINE_SPACING_MM] ?: PaperSpacingConfig.DEFAULT_RULED_MM)
                .coerceIn(PaperSpacingConfig.MIN_RULED_MM, PaperSpacingConfig.MAX_RULED_MM),
            defaultGridSpacingMm = (prefs[Keys.DEFAULT_GRID_SPACING_MM] ?: PaperSpacingConfig.DEFAULT_GRID_MM)
                .coerceIn(PaperSpacingConfig.MIN_GRID_MM, PaperSpacingConfig.MAX_GRID_MM),
            defaultScrollDirection = enumOrDefault(prefs[Keys.DEFAULT_SCROLL_DIRECTION], ScrollingDirection.HORIZONTAL),
            defaultPdfMarginExpansion = enumOrDefault(
                prefs[Keys.DEFAULT_PDF_MARGIN_EXPANSION],
                PdfMarginExpansionMode.ORIGINAL,
            ),
            lastBackupAtEpochMs = prefs[Keys.LAST_BACKUP_AT_EPOCH_MS] ?: 0L,
            pinnedLaserToDock = prefs[Keys.PINNED_LASER_TO_DOCK] ?: false,
            pinnedShapesToDock = prefs[Keys.PINNED_SHAPES_TO_DOCK] ?: false,
            alignObjectsEnabled = prefs[Keys.ALIGN_OBJECTS_ENABLED] ?: true,
            toolbarCustomization = ToolbarCustomization.fromJson(prefs[Keys.TOOLBAR_CUSTOMIZATION_JSON]),
        )
    }

    override suspend fun setHandedness(handedness: Handedness) {
        context.archNoteDataStore.edit { it[Keys.HANDEDNESS] = handedness.name }
    }

    override suspend fun setDockAnchor(anchor: DockAnchor) {
        context.archNoteDataStore.edit { it[Keys.DOCK_ANCHOR] = anchor.name }
    }

    override suspend fun setPaperFollowsSystemNight(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.PAPER_FOLLOWS_NIGHT] = enabled }
    }

    override suspend fun setHideSystemBarsWhileWriting(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.HIDE_SYSTEM_BARS] = enabled }
    }

    override suspend fun setEraserSize(size: EraserSize) {
        context.archNoteDataStore.edit { it[Keys.ERASER_SIZE] = size.name }
    }

    override suspend fun setPressureSensitivity(sensitivity: PressureSensitivity) {
        context.archNoteDataStore.edit { it[Keys.PRESSURE_SENSITIVITY] = sensitivity.name }
    }

    override suspend fun setStrokeStabilization(percent: Int) {
        context.archNoteDataStore.edit { it[Keys.STROKE_STABILIZATION] = percent.coerceIn(0, 100) }
    }

    override suspend fun setScribbleToErase(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.SCRIBBLE_TO_ERASE] = enabled }
    }

    override suspend fun setHoldToShapeEnabled(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.HOLD_TO_SHAPE_ENABLED] = enabled }
    }

    override suspend fun setHoldToShapeDelayMs(delayMs: Int) {
        context.archNoteDataStore.edit { it[Keys.HOLD_TO_SHAPE_DELAY_MS] = delayMs.coerceIn(350, 800) }
    }

    override suspend fun setStylusHoverPreviewEnabled(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.STYLUS_HOVER_PREVIEW_ENABLED] = enabled }
    }

    override suspend fun setPalmCooldownMs(cooldownMs: Int) {
        val safe = if (cooldownMs in setOf(500, 650, 800, 1200)) cooldownMs else 650
        context.archNoteDataStore.edit { it[Keys.PALM_COOLDOWN_MS] = safe }
    }

    override suspend fun setMultiFingerTapUndoRedoEnabled(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.MULTI_FINGER_TAP_UNDO_REDO] = enabled }
    }

    override suspend fun setTwoFingerPanInEditMode(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.TWO_FINGER_PAN_IN_EDIT_MODE] = enabled }
    }

    override suspend fun setAllowTwoFingerPanInWritingLock(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.ALLOW_TWO_FINGER_PAN_IN_WRITING_LOCK] = enabled }
    }

    override suspend fun setAutoHideTopBarOnStylus(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.AUTO_HIDE_TOP_BAR_ON_STYLUS] = enabled }
    }

    override suspend fun setAutoMathSolverEnabled(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.AUTO_MATH_SOLVER_ENABLED] = enabled }
    }

    override suspend fun setMathAngleMode(mode: MathAngleMode) {
        context.archNoteDataStore.edit { it[Keys.MATH_ANGLE_MODE] = mode.name }
    }

    override suspend fun setMathAnswerInsertMode(mode: MathAnswerInsertMode) {
        context.archNoteDataStore.edit { it[Keys.MATH_ANSWER_INSERT_MODE] = mode.name }
    }

    override suspend fun setMathPreferExactOutput(preferExact: Boolean) {
        context.archNoteDataStore.edit { it[Keys.MATH_PREFER_EXACT_OUTPUT] = preferExact }
    }

    override suspend fun setMathDecimalPlaces(places: Int) {
        context.archNoteDataStore.edit { it[Keys.MATH_DECIMAL_PLACES] = places.coerceIn(1, 8) }
    }

    override suspend fun setCalculatorHapticFeedbackEnabled(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.CALCULATOR_HAPTIC_FEEDBACK] = enabled }
    }

    override suspend fun setTriangleLabelOutputMode(mode: TriangleLabelOutputMode) {
        context.archNoteDataStore.edit { it[Keys.TRIANGLE_LABEL_OUTPUT_MODE] = mode.name }
    }

    override suspend fun setAppThemeMode(mode: AppThemeMode) {
        context.archNoteDataStore.edit { it[Keys.APP_THEME_MODE] = mode.name }
    }

    override suspend fun setInvertPdfInDarkMode(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.INVERT_PDF_IN_DARK_MODE] = enabled }
    }

    override suspend fun setDefaultPaperSize(size: PaperSize) {
        context.archNoteDataStore.edit { it[Keys.DEFAULT_PAPER_SIZE] = size.name }
    }

    override suspend fun setDefaultPaperOrientation(orientation: PaperOrientation) {
        context.archNoteDataStore.edit { it[Keys.DEFAULT_PAPER_ORIENTATION] = orientation.name }
    }

    override suspend fun setDefaultTemplate(template: TemplateType) {
        context.archNoteDataStore.edit { it[Keys.DEFAULT_TEMPLATE] = template.name }
    }

    override suspend fun setDefaultLineSpacingMm(spacingMm: Float) {
        context.archNoteDataStore.edit {
            it[Keys.DEFAULT_LINE_SPACING_MM] = spacingMm.coerceIn(
                PaperSpacingConfig.MIN_RULED_MM,
                PaperSpacingConfig.MAX_RULED_MM,
            )
        }
    }

    override suspend fun setDefaultGridSpacingMm(spacingMm: Float) {
        context.archNoteDataStore.edit {
            it[Keys.DEFAULT_GRID_SPACING_MM] = spacingMm.coerceIn(
                PaperSpacingConfig.MIN_GRID_MM,
                PaperSpacingConfig.MAX_GRID_MM,
            )
        }
    }

    override suspend fun setDefaultScrollDirection(direction: ScrollingDirection) {
        context.archNoteDataStore.edit { it[Keys.DEFAULT_SCROLL_DIRECTION] = direction.name }
    }

    override suspend fun setDefaultPdfMarginExpansion(mode: PdfMarginExpansionMode) {
        context.archNoteDataStore.edit { it[Keys.DEFAULT_PDF_MARGIN_EXPANSION] = mode.name }
    }

    override suspend fun setLastBackupAtEpochMs(epochMs: Long) {
        context.archNoteDataStore.edit { it[Keys.LAST_BACKUP_AT_EPOCH_MS] = epochMs }
    }

    override suspend fun setPinnedLaserToDock(pinned: Boolean) {
        context.archNoteDataStore.edit { it[Keys.PINNED_LASER_TO_DOCK] = pinned }
    }

    override suspend fun setPinnedShapesToDock(pinned: Boolean) {
        context.archNoteDataStore.edit { it[Keys.PINNED_SHAPES_TO_DOCK] = pinned }
    }

    override suspend fun setAlignObjectsEnabled(enabled: Boolean) {
        context.archNoteDataStore.edit { it[Keys.ALIGN_OBJECTS_ENABLED] = enabled }
    }

    override suspend fun setToolbarCustomization(customization: ToolbarCustomization) {
        context.archNoteDataStore.edit {
            it[Keys.TOOLBAR_CUSTOMIZATION_JSON] = ToolbarCustomization.toJson(customization)
        }
    }

    override suspend fun setMotionAppearanceMode(mode: MotionAppearanceMode) {
        context.archNoteDataStore.edit { it[Keys.MOTION_APPEARANCE_MODE] = mode.name }
    }
}

@Singleton
class CacheMaintenanceRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pdfPageRenderer: PdfPageRenderer,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : CacheMaintenanceRepository {

    override suspend fun computeCacheSizeBytes(): Long = withContext(ioDispatcher) {
        directorySizeBytes(context.cacheDir)
    }

    override suspend fun clearRenderedCaches(): Long = withContext(ioDispatcher) {
        // Safely clears ONLY ephemeral cacheDir (PDF tiles, rendered thumbnails, temp files).
        // Never touches Room database, user media, or imported PDFs in filesDir.
        pdfPageRenderer.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        context.cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
        directorySizeBytes(context.cacheDir)
    }

    private fun directorySizeBytes(dir: java.io.File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) directorySizeBytes(child) else child.length()
        }
        return total
    }
}

@Singleton
class OpenTabRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val openTabDao: OpenTabDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : OpenTabRepository {

    private val activeTabKey = stringPreferencesKey("active_tab_notebook_id")

    override suspend fun loadOpenTabs(): List<PersistedOpenTab> = withContext(ioDispatcher) {
        openTabDao.getAll().map { entity ->
            PersistedOpenTab(
                notebookId = entity.notebookId,
                position = entity.position,
                lastPageId = entity.lastPageId,
                lastScrollY = entity.lastScrollY,
                lastZoom = entity.lastZoom,
            )
        }
    }

    override suspend fun saveOpenTabs(tabs: List<PersistedOpenTab>, activeNotebookId: String?) {
        withContext(ioDispatcher) {
            val entities = tabs.mapIndexed { idx, tab ->
                OpenTabEntity(
                    notebookId = tab.notebookId,
                    position = idx,
                    lastPageId = tab.lastPageId,
                    lastScrollY = tab.lastScrollY,
                    lastZoom = tab.lastZoom,
                )
            }
            openTabDao.replaceAll(entities)
            context.archNoteDataStore.edit { prefs ->
                if (activeNotebookId != null) {
                    prefs[activeTabKey] = activeNotebookId
                } else {
                    prefs.remove(activeTabKey)
                }
            }
        }
    }

    override suspend fun getActiveTabNotebookId(): String? = withContext(ioDispatcher) {
        context.archNoteDataStore.data.first()[activeTabKey]
    }
}

private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
    if (raw == null) return fallback
    return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
}

private fun SubjectEntity.toDomain() = Subject(
    id = id,
    name = name,
    shortName = shortName,
    colorArgb = colorArgb,
    iconKey = iconKey,
    defaultMode = enumOrDefault(defaultMode, WorkspaceMode.STUDY),
    defaultTemplate = enumOrDefault(defaultTemplate, TemplateType.GRID_5MM),
    isInbox = isInbox,
    sortOrder = sortOrder,
    parentId = parentId,
)

private fun NotebookEntity.toDomain() = Notebook(
    id = id,
    subjectId = subjectId,
    title = title,
    paperType = enumOrDefault(paperType, PaperType.WARM_IVORY),
    alwaysLight = alwaysLight,
    defaultTemplate = enumOrDefault(defaultTemplate, TemplateType.GRID_5MM),
    workspaceMode = enumOrDefault(workspaceMode, WorkspaceMode.STUDY),
    scrollingDirection = enumOrDefault(scrollingDirection, com.archnote.core.model.ScrollingDirection.HORIZONTAL),
    coverStyleId = coverStyleId,
    defaultPaperSize = enumOrDefault(defaultPaperSize, PaperSize.A4),
    defaultPaperOrientation = enumOrDefault(defaultPaperOrientation, PaperOrientation.PORTRAIT),
    defaultLineSpacingMm = defaultLineSpacingMm.takeIf { it > 0f } ?: PaperSpacingConfig.DEFAULT_RULED_MM,
    defaultGridSpacingMm = defaultGridSpacingMm.takeIf { it > 0f } ?: PaperSpacingConfig.DEFAULT_GRID_MM,
    sourcePdfId = sourcePdfId,
    isQuickNote = isQuickNote,
    isArchived = isArchived,
    isFavorite = isFavorite,
    deletedAt = deletedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastOpenedAt = lastOpenedAt,
)

private fun PageEntity.toDomain() = Page(
    id = id,
    notebookId = notebookId,
    position = position,
    template = enumOrDefault(template, TemplateType.GRID_5MM),
    paperOverride = paperOverride?.let { enumOrDefault(it, PaperType.WARM_IVORY) },
    widthUnits = widthUnits,
    heightUnits = heightUnits,
    spacingMm = spacingMm,
    pdfId = pdfId,
    pdfAssetPath = pdfAssetPath,
    pdfPageIndex = pdfPageIndex,
    marginRightUnits = marginRightUnits,
    marginBottomUnits = marginBottomUnits,
    isBookmarked = isBookmarked,
    rotationDegrees = PageRotationMath.normalize(rotationDegrees),
    nextZIndex = nextZIndex,
    contentVersion = contentVersion,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun OutlineEntryEntity.toDomain() = OutlineEntry(
    id = id,
    notebookId = notebookId,
    pageId = pageId,
    title = title,
    createdAt = createdAt,
)

private const val LEGACY_INK_BLACK_ARGB: Int = 0xFF1C1C1E.toInt()
private const val RICH_INK_BLACK_ARGB: Int = 0xFF0E1014.toInt()

private fun PenSlotEntity.toDomain() = PenSlot(
    id = id,
    mode = enumOrDefault(mode, WorkspaceMode.STUDY),
    slotIndex = slotIndex,
    brushKind = enumOrDefault(brushKind, BrushKind.BALLPOINT),
    colorArgb = if (colorArgb == LEGACY_INK_BLACK_ARGB) RICH_INK_BLACK_ARGB else colorArgb,
    sizeUnits = sizeUnits,
    lineStyle = enumOrDefault(lineStyle, LineStyle.SOLID),
    graphiteHardness = graphiteHardness?.let { enumOrDefault(it, GraphiteHardness.HB) },
)
