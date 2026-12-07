package com.archnote.core.domain

import android.content.Context
import com.archnote.core.model.AppSettings
import com.archnote.core.model.AppThemeMode
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.EraserSize
import com.archnote.core.model.GlobalSearchResults
import com.archnote.core.model.Handedness
import com.archnote.core.model.InDocumentSearchHit
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.MathAnswerInsertMode
import com.archnote.core.model.MathModelStatus
import com.archnote.core.model.MotionAppearanceMode
import com.archnote.core.model.Notebook
import com.archnote.core.model.NotebookCoverCatalog
import com.archnote.core.model.OutlineEntry
import com.archnote.core.model.Page
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
import com.archnote.core.model.PdfImportResult
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PdfMarginPattern
import com.archnote.core.model.PenSlot
import com.archnote.core.model.PersistedOpenTab
import com.archnote.core.model.PressureSensitivity
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.Subject
import com.archnote.core.model.TemplateType
import com.archnote.core.model.ToolbarCustomization
import com.archnote.core.model.TriangleLabelOutputMode
import com.archnote.core.model.WorkspaceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface NotebookRepository {
    fun observeSubjects(): Flow<List<Subject>>
    fun observeNotebooks(subjectId: String?): Flow<List<Notebook>>
    fun observeTrashedNotebooks(): Flow<List<Notebook>>
    fun observeNotebook(notebookId: String): Flow<Notebook?>
    fun observePages(notebookId: String): Flow<List<Page>>
    suspend fun getNotebook(notebookId: String): Notebook?
    suspend fun getPages(notebookId: String): List<Page>
    suspend fun createSubject(name: String, colorArgb: Int, parentId: String? = null): Subject
    suspend fun renameSubject(subjectId: String, newName: String, colorArgb: Int? = null)
    suspend fun deleteSubject(subjectId: String)
    suspend fun createNotebook(
        subjectId: String,
        title: String,
        paperType: PaperType = PaperType.WARM_IVORY,
        template: TemplateType = TemplateType.GRID_5MM,
        mode: WorkspaceMode = WorkspaceMode.STUDY,
        isQuickNote: Boolean = false,
        coverStyleId: String = NotebookCoverCatalog.DEFAULT_NOTEBOOK_COVER_ID,
        paperSize: PaperSize = PaperSize.A4,
        paperOrientation: PaperOrientation = PaperOrientation.PORTRAIT,
        lineSpacingMm: Float = PaperSpacingConfig.DEFAULT_RULED_MM,
        gridSpacingMm: Float = PaperSpacingConfig.DEFAULT_GRID_MM,
    ): Notebook
    suspend fun updateNotebookCover(notebookId: String, coverStyleId: String)
    suspend fun updateNotebookPaperDefaults(
        notebookId: String,
        paperSize: PaperSize,
        orientation: PaperOrientation,
        lineSpacingMm: Float,
        gridSpacingMm: Float,
    )
    suspend fun renameNotebook(notebookId: String, newTitle: String)
    suspend fun moveNotebookToSubject(notebookId: String, subjectId: String)
    suspend fun toggleNotebookFavorite(notebookId: String, isFavorite: Boolean)
    suspend fun moveNotebookToTrash(notebookId: String)
    suspend fun restoreNotebookFromTrash(notebookId: String)
    suspend fun permanentlyDeleteNotebook(notebookId: String)
    suspend fun emptyTrash()
    suspend fun deleteNotebook(notebookId: String)
    suspend fun updateNotebookPaper(notebookId: String, paperType: PaperType)
    suspend fun updateNotebookMode(notebookId: String, mode: WorkspaceMode)
    suspend fun updateNotebookScrollingDirection(notebookId: String, direction: ScrollingDirection)
    suspend fun touchLastOpened(notebookId: String)
    suspend fun addPage(notebookId: String, template: TemplateType): Page
    suspend fun insertPage(page: Page)
    suspend fun deletePage(pageId: String)
    suspend fun updatePageTemplate(pageId: String, template: TemplateType)
    suspend fun updatePagePaperOverride(pageId: String, paperType: PaperType?)
    suspend fun updatePageMargins(
        pageId: String,
        marginRightUnits: Float,
        marginBottomUnits: Float,
        template: TemplateType,
    )
    suspend fun updatePagePdfDimensions(
        pageId: String,
        widthUnits: Float,
        heightUnits: Float,
        marginRightUnits: Float,
        marginBottomUnits: Float,
    )
    suspend fun updatePageBookmarked(pageId: String, isBookmarked: Boolean)
    suspend fun updatePageRotation(pageId: String, rotationDegrees: Int)
    suspend fun updatePagePaperConfig(
        pageId: String,
        widthUnits: Float,
        heightUnits: Float,
        template: TemplateType,
        paperOverride: PaperType?,
        spacingMm: Float?,
    )
    suspend fun applyPaperConfigToAllNonPdfPages(
        notebookId: String,
        paperSize: PaperSize,
        orientation: PaperOrientation,
        template: TemplateType,
        paperType: PaperType,
        spacingMm: Float?,
    )
    suspend fun addPagesBulk(
        notebookId: String,
        count: Int,
        template: TemplateType,
        paperSize: PaperSize,
        orientation: PaperOrientation,
        spacingMm: Float?,
        insertAtPosition: Int,
    ): List<Page>
    suspend fun reorderPages(notebookId: String, orderedPageIds: List<String>)
    suspend fun deletePages(notebookId: String, pageIds: Set<String>): Int
    suspend fun rotatePages(pageIds: List<String>, deltaDegrees: Int)
    suspend fun insertPageAtPosition(page: Page)
    fun observeOutlineEntries(notebookId: String): Flow<List<OutlineEntry>>
    suspend fun getOutlineEntries(notebookId: String): List<OutlineEntry>
    suspend fun addOutlineEntry(notebookId: String, pageId: String, title: String): OutlineEntry
    suspend fun deleteOutlineEntry(entryId: String)
    suspend fun ensureSeeded(): String
}

interface SearchRepository {
    suspend fun indexPageTextSources(
        pageId: String,
        textBoxContents: List<String>,
        stickyNoteContents: List<String>,
        outlineTitles: List<String>,
        contentVersion: Long,
    )

    suspend fun indexPageHandwriting(
        pageId: String,
        recognizedLines: List<String>,
        languageTag: String?,
        contentVersion: Long,
    )

    suspend fun indexPdfPages(
        pdfAbsolutePath: String,
        pages: List<Page>,
    )

    suspend fun searchGlobal(query: String): GlobalSearchResults
    suspend fun searchInNotebook(notebookId: String, query: String): List<InDocumentSearchHit>
}

interface PageRepository {
    suspend fun loadPageContent(pageId: String): PageContent
    fun enqueueDiff(diff: PageDiff)
    suspend fun flush()
}

interface PenSlotRepository {
    fun observeSlots(mode: WorkspaceMode): Flow<List<PenSlot>>
    suspend fun getSlots(mode: WorkspaceMode): List<PenSlot>
    suspend fun updateSlot(slot: PenSlot)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setHandedness(handedness: Handedness)
    suspend fun setDockAnchor(anchor: DockAnchor)
    suspend fun setPaperFollowsSystemNight(enabled: Boolean)
    suspend fun setHideSystemBarsWhileWriting(enabled: Boolean)
    suspend fun setEraserSize(size: EraserSize)
    suspend fun setPressureSensitivity(sensitivity: PressureSensitivity)
    suspend fun setStrokeStabilization(percent: Int)
    suspend fun setScribbleToErase(enabled: Boolean)
    suspend fun setHoldToShapeEnabled(enabled: Boolean)
    suspend fun setHoldToShapeDelayMs(delayMs: Int)
    suspend fun setStylusHoverPreviewEnabled(enabled: Boolean)
    suspend fun setPalmCooldownMs(cooldownMs: Int)
    suspend fun setMultiFingerTapUndoRedoEnabled(enabled: Boolean)
    suspend fun setTwoFingerPanInEditMode(enabled: Boolean)
    suspend fun setAllowTwoFingerPanInWritingLock(enabled: Boolean)
    suspend fun setAutoHideTopBarOnStylus(enabled: Boolean)
    suspend fun setAutoMathSolverEnabled(enabled: Boolean)
    suspend fun setMathAngleMode(mode: MathAngleMode)
    suspend fun setMathAnswerInsertMode(mode: MathAnswerInsertMode)
    suspend fun setMathPreferExactOutput(preferExact: Boolean)
    suspend fun setMathDecimalPlaces(places: Int)
    suspend fun setCalculatorHapticFeedbackEnabled(enabled: Boolean)
    suspend fun setTriangleLabelOutputMode(mode: TriangleLabelOutputMode)
    suspend fun setAppThemeMode(mode: AppThemeMode)
    suspend fun setMotionAppearanceMode(mode: MotionAppearanceMode)
    suspend fun setInvertPdfInDarkMode(enabled: Boolean)
    suspend fun setDefaultPaperSize(size: PaperSize)
    suspend fun setDefaultPaperOrientation(orientation: PaperOrientation)
    suspend fun setDefaultTemplate(template: TemplateType)
    suspend fun setDefaultLineSpacingMm(spacingMm: Float)
    suspend fun setDefaultGridSpacingMm(spacingMm: Float)
    suspend fun setDefaultScrollDirection(direction: ScrollingDirection)
    suspend fun setDefaultPdfMarginExpansion(mode: PdfMarginExpansionMode)
    suspend fun setLastBackupAtEpochMs(epochMs: Long)
    suspend fun setPinnedLaserToDock(pinned: Boolean)
    suspend fun setPinnedShapesToDock(pinned: Boolean)
    suspend fun setAlignObjectsEnabled(enabled: Boolean)
    suspend fun setToolbarCustomization(customization: ToolbarCustomization)
}

/**
 * Safe cache maintenance for PDF render tiles and temporary thumbnails (never deletes user notes).
 */
interface CacheMaintenanceRepository {
    suspend fun computeCacheSizeBytes(): Long
    suspend fun clearRenderedCaches(): Long
}

interface OpenTabRepository {
    suspend fun loadOpenTabs(): List<PersistedOpenTab>
    suspend fun saveOpenTabs(tabs: List<PersistedOpenTab>, activeNotebookId: String?)
    suspend fun getActiveTabNotebookId(): String?
}

interface MathModelManager {
    val modelStatus: StateFlow<MathModelStatus>
    suspend fun refreshModelStatus()
    suspend fun downloadModel()
}

data class ImportedImageMedia(
    val sha256: String,
    val filePath: String,
    val widthPx: Int,
    val heightPx: Int,
)

data class CameraCaptureTarget(
    val contentUri: String,
    val tempFilePath: String,
)

interface MediaRepository {
    suspend fun importFromUri(uriString: String): ImportedImageMedia?
    suspend fun createTempCameraOutput(): CameraCaptureTarget
    suspend fun deleteTempFile(tempFilePath: String)
}

data class InternalClipboardEntry(
    val sourcePageId: String,
    val payloadJson: String,
    val itemCount: Int,
    val copiedAtMs: Long,
)

interface AppClipboardStore {
    val entry: StateFlow<InternalClipboardEntry?>
    fun set(entry: InternalClipboardEntry)
    fun clear()
    fun current(): InternalClipboardEntry?
}

data class PageClipboardSnapshot(
    val sourcePage: Page,
    val content: PageContent,
    val copiedAtMs: Long,
)

interface PageClipboardStore {
    val snapshot: StateFlow<PageClipboardSnapshot?>
    fun set(snapshot: PageClipboardSnapshot)
    fun clear()
    fun current(): PageClipboardSnapshot?
}

interface PdfRepository {
    suspend fun inspectPdfUri(uriString: String): Result<PdfImportPreview>
    suspend fun importPdf(
        request: PdfImportRequest,
        onProgress: (String) -> Unit = {},
    ): Result<PdfImportResult>
    suspend fun exportNotebookToPdf(
        notebookId: String,
        destinationUriString: String,
        onProgress: (PdfExportProgress) -> Unit = {},
    ): Result<Int>
    suspend fun exportSelectedPagesToPdf(
        notebookId: String,
        pageIds: List<String>,
        destinationUriString: String,
        onProgress: (PdfExportProgress) -> Unit = {},
    ): Result<Int>
    suspend fun printNotebook(
        activityContext: Context,
        notebookId: String,
        pageIds: List<String>? = null,
    ): Result<Unit>
    fun resolvePdfAbsolutePath(pdfAssetPath: String?): String?
    suspend fun readPageDimensionsWorldUnits(pdfAbsolutePath: String): List<Pair<Float, Float>>
}
