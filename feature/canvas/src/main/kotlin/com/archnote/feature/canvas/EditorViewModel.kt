package com.archnote.feature.canvas

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.ink.brush.Brush
import androidx.ink.brush.compose.copyWithComposeColor
import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import androidx.ink.strokes.Stroke
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.archnote.core.common.Clock
import com.archnote.core.common.DefaultDispatcher
import com.archnote.core.common.UuidV7
import com.archnote.core.designsystem.ArchNoteInkPalette
import com.archnote.core.domain.AppClipboardStore
import com.archnote.core.domain.EngineeringStamp
import com.archnote.core.domain.InkStroke
import com.archnote.core.domain.InternalClipboardEntry
import com.archnote.core.domain.MediaRepository
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.OpenTabRepository
import com.archnote.core.domain.PageClipboardSnapshot
import com.archnote.core.domain.PageClipboardStore
import com.archnote.core.domain.PageContent
import com.archnote.core.domain.PageDiff
import com.archnote.core.domain.PageHistory
import com.archnote.core.domain.PageRepository
import com.archnote.core.domain.PdfRepository
import com.archnote.core.domain.PlacedImage
import com.archnote.core.domain.SelectiveClearEngine
import com.archnote.core.domain.StickyNoteElement
import com.archnote.core.domain.TextBox
import com.archnote.core.domain.VectorShape
import com.archnote.core.domain.PenSlotRepository
import com.archnote.core.domain.SearchRepository
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.model.InDocumentSearchHit
import com.archnote.core.ink.AppTextureBitmapStore
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.CameraState
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.ink.GeometryStrokeFactory
import com.archnote.core.ink.HandleVisualKind
import com.archnote.core.ink.ImageBitmapCache
import com.archnote.core.ink.PdfPageRenderer
import com.archnote.core.ink.ProjectedStrokeSample
import com.archnote.core.ink.RenderHandleItem
import com.archnote.core.ink.RenderImageItem
import com.archnote.core.ink.RenderStampLabel
import com.archnote.core.ink.RenderStickyNoteItem
import com.archnote.core.ink.RenderStrokeItem
import com.archnote.core.ink.RenderTextBoxItem
import com.archnote.core.ink.StrokeCodec
import com.archnote.core.ink.HandwritingLineStyle
import com.archnote.core.ink.HandwrittenMathStrokeSynthesizer
import com.archnote.core.ink.MathFormulaCardRenderer
import com.archnote.core.ink.RenderMathAnswerAnimation
import com.archnote.core.ink.RenderMathAnswerPreview
import com.archnote.core.ink.RenderMathFormulaCardItem
import com.archnote.core.ink.RenderShapeFillItem
import com.archnote.core.ink.SpatialIndex
import com.archnote.core.ink.StrokeEraserEngine
import com.archnote.core.ink.TextBoxCanvasRenderer
import com.archnote.core.ink.VerticalPageRenderData
import com.archnote.core.ink.VerticalPageSpec
import com.archnote.core.ink.VerticalStackLayout
import com.archnote.core.math.ClassWizController
import com.archnote.core.math.ClassWizHistoryItem
import com.archnote.core.math.ClassWizKey
import com.archnote.core.math.ClassWizMode
import com.archnote.core.math.ClassWizState
import com.archnote.core.math.EngineeringUnit
import com.archnote.core.math.EqnSubMode
import com.archnote.core.math.EqualsSignDetector
import com.archnote.core.math.UnitCategory
import com.archnote.core.math.SlotPath
import com.archnote.core.math.TableFocus
import com.archnote.core.math.ForceDecompositionResult
import com.archnote.core.math.MathEquationLink
import com.archnote.core.math.MathEquationLinkManager
import com.archnote.core.math.MathEvalResult
import com.archnote.core.math.MathRecognitionOutcome
import com.archnote.core.math.MathStrokeGeometry
import com.archnote.core.math.OfflineMathEngine
import com.archnote.core.math.OfflineMathEvaluator
import android.util.Log
import com.archnote.core.math.MechanicsSolver
import com.archnote.core.math.RightTriangleResult
import com.archnote.core.math.TimedInkPoint
import com.archnote.core.math.TimedInkStroke
import com.archnote.core.model.ActiveTool
import com.archnote.core.model.AppSettings
import com.archnote.core.model.BrushKind
import com.archnote.core.model.ClearableLayerCategory
import com.archnote.core.model.ClipImage
import com.archnote.core.model.ClipPoint
import com.archnote.core.model.ClipShape
import com.archnote.core.model.ClipStamp
import com.archnote.core.model.ClipStroke
import com.archnote.core.model.ClipTextBox
import com.archnote.core.model.ClipboardPayload
import com.archnote.core.model.DinFinelinerWidths
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.EraserSize
import com.archnote.core.model.GraphiteHardness
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LaserPointerMode
import com.archnote.core.model.OutlineEntry
import com.archnote.core.model.PageRotationMath
import com.archnote.core.model.StickyNoteColor
import com.archnote.core.model.StickyNoteDefaults
import com.archnote.core.model.ToolbarCustomization
import com.archnote.core.sketch.AlignmentGuideLine
import com.archnote.core.sketch.AlignmentRect
import com.archnote.core.sketch.ObjectAlignmentEngine
import com.archnote.core.model.LineStyle
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.ShapeToolKind
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.MathAnswerInsertMode
import com.archnote.core.model.MathFormulaCardCodec
import com.archnote.core.model.MathFormulaCardPayload
import com.archnote.core.model.MathModelStatus
import com.archnote.core.model.Notebook
import com.archnote.core.model.Page
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PdfMarginPattern
import com.archnote.core.model.PdfPageLayoutMath
import com.archnote.core.model.PenSlot
import com.archnote.core.designsystem.CreateNotebookRequest
import com.archnote.core.model.PageInsertPosition
import com.archnote.core.model.PageManagerMath
import com.archnote.core.model.PaperApplyScope
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.Subject
import com.archnote.core.model.ShapeKind
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import com.archnote.core.model.TemplateType
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDefaults
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.TextBoxFontStyle
import com.archnote.core.model.TriangleLabelOutputMode
import com.archnote.core.model.WorkspaceMode
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.BidiTextHelper
import com.archnote.core.sketch.ClipboardEngine
import com.archnote.core.sketch.ForceTriangleDiagramGeometry
import com.archnote.core.sketch.ImageCrop
import com.archnote.core.sketch.ImageFrame
import com.archnote.core.sketch.ImageGeometry
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.RecognizedShape
import com.archnote.core.sketch.RulerMath
import com.archnote.core.sketch.RulerState
import com.archnote.core.sketch.ScribbleDetector
import com.archnote.core.sketch.ScribbleTarget
import com.archnote.core.sketch.ShapeEditor
import com.archnote.core.sketch.ShapeGeometry
import com.archnote.core.sketch.ShapeState
import com.archnote.core.sketch.ShapeToolEngine
import com.archnote.core.sketch.SketchGeometry
import com.archnote.core.sketch.StampHandleKind
import com.archnote.core.sketch.StampLibrary
import com.archnote.core.sketch.StampTransformState
import com.archnote.core.sketch.TextBoxFrame
import com.archnote.core.sketch.TextBoxGeometry
import com.archnote.core.sketch.TriangleLabelColorPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Base64
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Immutable
data class SelectedStampUiInfo(
    val stampId: String,
    val kind: StampKind,
    val clockwise: Boolean,
    val showTicks: Boolean,
    val labelText: String,
)

@Immutable
data class SelectedImageUiInfo(
    val imageId: String,
    val isAtBack: Boolean,
    val isAtFront: Boolean,
    val hasCrop: Boolean,
)

@Immutable
data class SelectedTextBoxUiInfo(
    val textBoxId: String,
    val text: String,
    val rotationDeg: Float,
)

@Immutable
data class SelectedStickyNoteUiInfo(
    val noteId: String,
    val text: String,
    val color: StickyNoteColor,
)

@Immutable
data class SelectionSummaryUiInfo(
    val totalCount: Int,
    val hasColorableObjects: Boolean,
    val singleTextBoxText: String?,
    val hasInkStrokes: Boolean = false,
)

enum class MathSuggestionSource {
    AUTO_EQUALS,
    LASSO_CALC,
}

@Immutable
data class MathSuggestionUiState(
    val id: String,
    val source: MathSuggestionSource,
    val rawExpression: String,
    val expressionPreview: String,
    val formattedResult: String,
    val angleMode: MathAngleMode,
    val anchorWorldRect: Rect2D,
    val estimatedLineHeightUnits: Float,
    val variableChipText: String? = null,
)

@Immutable
data class BookmarkedPageUiInfo(
    val pageId: String,
    val pageIndex: Int,
    val label: String,
)

@Immutable
data class OutlineEntryUiInfo(
    val id: String,
    val pageId: String,
    val pageIndex: Int,
    val title: String,
)

/**
 * Partitioned high-frequency canvas render state (PROJECT_SPEC §3.3, Law P-1).
 * Changing tools, popovers, or undo/redo flags NEVER emits to this flow.
 */
@Immutable
data class PageRenderState(
    val pageId: String = "",
    val strokesRevision: Long = 0L,
    val strokes: ImmutableList<RenderStrokeItem> = persistentListOf(),
    val shapeFills: ImmutableList<RenderShapeFillItem> = persistentListOf(),
    val existingShapesForSnap: List<ShapeState> = emptyList(),
    val images: ImmutableList<RenderImageItem> = persistentListOf(),
    val textBoxes: ImmutableList<RenderTextBoxItem> = persistentListOf(),
    val stickyNotes: ImmutableList<RenderStickyNoteItem> = persistentListOf(),
    val mathFormulaCards: ImmutableList<RenderMathFormulaCardItem> = persistentListOf(),
    val editingTextBoxId: String? = null,
    val editingStickyNoteId: String? = null,
    val stampLabels: ImmutableList<RenderStampLabel> = persistentListOf(),
    val effectivePaper: PaperType = PaperType.WARM_IVORY,
    val template: TemplateType = TemplateType.GRID_5MM,
    val templateSpacingMm: Float? = null,
    val pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
    val pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    val pageRotationDegrees: Int = 0,
    val pdfAbsolutePath: String? = null,
    val pdfPageIndex: Int? = null,
    val pdfSlideWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
    val pdfSlideHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    val selectedStrokeIds: ImmutableSet<String> = persistentSetOf(),
    val selectionBoundsWorld: Rect2D? = null,
    val lassoDragOffsetWorld: Point2D = Point2D(0f, 0f),
    val alignmentGuidesWorld: ImmutableList<AlignmentGuideLine> = persistentListOf(),
    val activeLassoPolygonWorld: ImmutableList<Point2D> = persistentListOf(),
    val shapeHandlesWorld: ImmutableList<Point2D> = persistentListOf(),
    val handleItemsWorld: ImmutableList<RenderHandleItem> = persistentListOf(),
    val isSingleStampSelected: Boolean = false,
    val isSingleImageSelected: Boolean = false,
    val isSingleTextBoxSelected: Boolean = false,
    val isSingleStickyNoteSelected: Boolean = false,
    val rotationHandleWorld: Point2D? = null,
    val transformBadgeText: String? = null,
    val mathAnswerAnimation: RenderMathAnswerAnimation? = null,
    val mathAnswerPreview: RenderMathAnswerPreview? = null,
    val scrollingDirection: ScrollingDirection = ScrollingDirection.HORIZONTAL,
    val verticalStackLayout: VerticalStackLayout? = null,
    val verticalPageSnapshots: Map<String, VerticalPageRenderData> = emptyMap(),
)

/**
 * Chrome & tool state (separate cadence from dry ink canvas).
 */
@Immutable
data class EditorChromeUiState(
    val notebookTitle: String = "",
    val pageIndex: Int = 0,
    val pageCount: Int = 1,
    val workspaceMode: WorkspaceMode = WorkspaceMode.STUDY,
    val activeTool: ActiveTool = ActiveTool.PEN_SLOT_0,
    val penSlots: ImmutableList<PenSlot> = PenSlotStateReducer.defaultSlotsFor(WorkspaceMode.STUDY),
    val highlighterColorArgb: Int = ArchNoteInkPalette.HIGHLIGHT_LEMON,
    val highlighterSizeUnits: Float = 60f,
    val eraserSize: EraserSize = EraserSize.STANDARD,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val notebookPaper: PaperType = PaperType.WARM_IVORY,
    val effectivePaper: PaperType = PaperType.WARM_IVORY,
    val template: TemplateType = TemplateType.GRID_5MM,
    val recentColors: ImmutableList<Int> = persistentListOf(),
    val settings: AppSettings = AppSettings(),
    val hasSelection: Boolean = false,
    val selectedStampInfo: SelectedStampUiInfo? = null,
    val selectedImageInfo: SelectedImageUiInfo? = null,
    val selectedTextBoxInfo: SelectedTextBoxUiInfo? = null,
    val selectedStickyNoteInfo: SelectedStickyNoteUiInfo? = null,
    val selectionSummary: SelectionSummaryUiInfo? = null,
    val editingTextBox: TextBox? = null,
    val editingTextSession: TextBoxEditorState? = null,
    val hasInternalClipboard: Boolean = false,
    val croppingImage: PlacedImage? = null,
    val transientMessage: String? = null,
    val isEditingDimensionLabel: Boolean = false,
    val isRulerVisible: Boolean = false,
    val mathModelStatus: MathModelStatus = MathModelStatus.NotDownloaded,
    val mathSuggestion: MathSuggestionUiState? = null,
    val isMathBannerDismissedForSession: Boolean = false,
    val isPdfPage: Boolean = false,
    val isPdfNotebook: Boolean = false,
    val pdfMarginMode: PdfMarginExpansionMode = PdfMarginExpansionMode.ORIGINAL,
    val pdfImportPreview: PdfImportPreview? = null,
    val isImportingPdf: Boolean = false,
    val pdfImportStatusText: String? = null,
    val pdfExportProgress: PdfExportProgress? = null,
    val completedPdfExportUri: String? = null,
    val scrollingDirection: ScrollingDirection = ScrollingDirection.HORIZONTAL,
    val laserPointerMode: LaserPointerMode = LaserPointerMode.DOT,
    val shapeToolKind: ShapeToolKind = ShapeToolKind.FREEFORM,
    val shapeFillEnabled: Boolean = false,
    val snapToShapesEnabled: Boolean = true,
    val isReadOnlyMode: Boolean = false,
    val isWritingLockActive: Boolean = false,
    val isCurrentPageBookmarked: Boolean = false,
    val currentPageRotationDegrees: Int = 0,
    val hasCopiedPageInClipboard: Boolean = false,
    val bookmarkedPages: ImmutableList<BookmarkedPageUiInfo> = persistentListOf(),
    val outlineEntries: ImmutableList<OutlineEntryUiInfo> = persistentListOf(),
    val editingStickyNote: StickyNoteElement? = null,
    val selectiveClearCounts: Map<ClearableLayerCategory, Int> = emptyMap(),
    val isDocumentSearchVisible: Boolean = false,
    val documentSearchQuery: String = "",
    val documentSearchHits: ImmutableList<InDocumentSearchHit> = persistentListOf(),
    val documentSearchCurrentIndex: Int = 0,
    val activeNotebook: Notebook? = null,
    val pages: ImmutableList<Page> = persistentListOf(),
    val currentPaperSize: PaperSize = PaperSize.A4,
    val currentPaperOrientation: PaperOrientation = PaperOrientation.PORTRAIT,
    val currentSpacingMm: Float = PaperSpacingConfig.DEFAULT_GRID_MM,
) {
    val activePenSlot: PenSlot?
        get() = when (activeTool) {
            ActiveTool.PEN_SLOT_0 -> penSlots.getOrNull(0)
            ActiveTool.PEN_SLOT_1 -> penSlots.getOrNull(1)
            ActiveTool.PEN_SLOT_2 -> penSlots.getOrNull(2)
            else -> null
        }

    val isStylusInkingTool: Boolean
        get() = activeTool == ActiveTool.PEN_SLOT_0 ||
            activeTool == ActiveTool.PEN_SLOT_1 ||
            activeTool == ActiveTool.PEN_SLOT_2 ||
            activeTool == ActiveTool.HIGHLIGHTER

    val isHighlighterTool: Boolean get() = activeTool == ActiveTool.HIGHLIGHTER
    val isEraserTool: Boolean get() = activeTool == ActiveTool.ERASER
    val isLassoTool: Boolean get() = activeTool == ActiveTool.LASSO
    val isTextTool: Boolean get() = activeTool == ActiveTool.TEXT
    val isLaserTool: Boolean get() = activeTool == ActiveTool.LASER
    val isShapesTool: Boolean get() = activeTool == ActiveTool.SHAPES
}

@HiltViewModel
class EditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val appContext: Context,
    private val notebookRepository: NotebookRepository,
    private val openTabRepository: OpenTabRepository,
    private val pageRepository: PageRepository,
    private val pdfRepository: PdfRepository,
    private val searchRepository: SearchRepository,
    private val penSlotRepository: PenSlotRepository,
    private val settingsRepository: SettingsRepository,
    private val mediaRepository: MediaRepository,
    private val appClipboardStore: AppClipboardStore,
    private val pageClipboardStore: PageClipboardStore,
    val imageBitmapCache: ImageBitmapCache,
    val pdfPageRenderer: PdfPageRenderer,
    val textureStore: AppTextureBitmapStore,
    val brushRegistry: BrushRegistry,
    val displayInkMapper: DisplayInkMapper,
    private val offlineMathEngine: OfflineMathEngine,
    private val offlineMathEvaluator: OfflineMathEvaluator,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val clock: Clock,
) : ViewModel() {

    private val notebookIdArg: String = savedStateHandle["notebookId"] ?: ""
    private var pendingInitialPageIndex: Int = savedStateHandle["initialPageIndex"] ?: -1
    private var documentSearchJob: Job? = null
    private var handwritingIndexJob: Job? = null

    private val _pageRenderState = MutableStateFlow(PageRenderState())
    val pageRenderState: StateFlow<PageRenderState> = _pageRenderState.asStateFlow()

    private val _chromeState = MutableStateFlow(EditorChromeUiState())
    val chromeState: StateFlow<EditorChromeUiState> = _chromeState.asStateFlow()

    private val tabManager = NotebookTabManager()
    private val _tabsState = MutableStateFlow(NotebookTabsState())
    val tabsState: StateFlow<NotebookTabsState> = _tabsState.asStateFlow()

    private val _allNotebooks = MutableStateFlow<ImmutableList<Notebook>>(persistentListOf())
    val allNotebooks: StateFlow<ImmutableList<Notebook>> = _allNotebooks.asStateFlow()

    private val _allSubjects = MutableStateFlow<ImmutableList<Subject>>(persistentListOf())
    val allSubjects: StateFlow<ImmutableList<Subject>> = _allSubjects.asStateFlow()

    private val _subjectColorsById = MutableStateFlow<Map<String, Int>>(emptyMap())
    val subjectColorsById: StateFlow<Map<String, Int>> = _subjectColorsById.asStateFlow()

    // Tracks a newly pull-added blank page so 1-step Undo removes it cleanly if untouched
    private var undoableAddedPageId: String? = null

    private val _currentWetBrush = MutableStateFlow(
        brushRegistry.createBrush(
            kind = BrushKind.FOUNTAIN,
            lineStyle = LineStyle.SOLID,
            colorArgb = ArchNoteInkPalette.INK_BLACK,
            sizeUnits = 6f,
        ).second,
    )
    val currentWetBrush: StateFlow<Brush> = _currentWetBrush.asStateFlow()

    private val _pageThumbnailSnapshots = MutableStateFlow<Map<String, VerticalPageRenderData>>(emptyMap())
    val pageThumbnailSnapshots: StateFlow<Map<String, VerticalPageRenderData>> = _pageThumbnailSnapshots.asStateFlow()
    private var thumbnailPreloadJob: Job? = null

    fun resolvePdfPath(assetPath: String?): String? = pdfRepository.resolvePdfAbsolutePath(assetPath)

    /**
     * Loads live miniature content snapshots for every page in the active notebook so
     * [PageManagerGridScreen] renders actual strokes, shapes, stamps, images, math cards,
     * text boxes, sticky notes, and PDF slides (never blank grids).
     */
    fun preloadPageThumbnails() {
        val currentPages = pages.toList()
        if (currentPages.isEmpty()) return
        val notebookPaper = computeEffectivePaper()
        val curActivePage = activePage
        val curContent = history.current
        thumbnailPreloadJob?.cancel()
        thumbnailPreloadJob = viewModelScope.launch {
            val result = LinkedHashMap<String, VerticalPageRenderData>(_pageThumbnailSnapshots.value)
            val validIds = currentPages.mapTo(HashSet()) { it.id }
            result.keys.retainAll(validIds)

            // 1. Seed active page immediately from live in-memory history.current
            if (curActivePage != null) {
                val paper = curActivePage.paperOverride ?: notebookPaper
                val activeSnap = buildVerticalPageSnapshot(curActivePage, curContent, paper)
                result[curActivePage.id] = activeSnap
                _pageThumbnailSnapshots.value = result.toMap()
                curActivePage.pdfAssetPath?.let { p ->
                    val abs = pdfRepository.resolvePdfAbsolutePath(p)
                    val idx = curActivePage.pdfPageIndex
                    if (!abs.isNullOrBlank() && idx != null) pdfPageRenderer.requestBasePage(abs, idx)
                }
                for (img in activeSnap.images) {
                    imageBitmapCache.loadIfNeeded(img.mediaSha256, img.filePath, kotlinx.coroutines.Dispatchers.IO)
                }
            }

            // 2. Load remaining pages off the main thread
            for (p in currentPages) {
                if (p.id == curActivePage?.id) continue
                p.pdfAssetPath?.let { path ->
                    val abs = pdfRepository.resolvePdfAbsolutePath(path)
                    val idx = p.pdfPageIndex
                    if (!abs.isNullOrBlank() && idx != null) {
                        pdfPageRenderer.requestBasePage(abs, idx)
                    }
                }
                val loaded = pageRepository.loadPageContent(p.id)
                val paper = p.paperOverride ?: notebookPaper
                val snap = buildVerticalPageSnapshot(p, loaded, paper)
                for (img in snap.images) {
                    imageBitmapCache.loadIfNeeded(img.mediaSha256, img.filePath, kotlinx.coroutines.Dispatchers.IO)
                }
                result[p.id] = snap
                _pageThumbnailSnapshots.value = result.toMap()
            }
        }
    }

    private var activeNotebook: Notebook? = null
    private var pages: List<Page> = emptyList()
    private var activePage: Page? = null
    private var nextZIndex: Long = 1L
    private var isSystemDarkTheme: Boolean = false

    private val history = PageHistory(maxHistorySize = 100)
    private val spatialIndex = SpatialIndex()
    private val eraserEngine = StrokeEraserEngine()
    private val scribbleDetector = ScribbleDetector()

    // Compose Snapshot State for the on-screen drafting ruler (read in draw scope only -> zero recomposition)
    private val _rulerState = mutableStateOf(RulerState())
    val rulerState: State<RulerState> = _rulerState

    private val _scribbleEraseHapticTick = MutableStateFlow(0L)
    val scribbleEraseHapticTick: StateFlow<Long> = _scribbleEraseHapticTick.asStateFlow()

    // Track last selected tool per mode (DESIGN_SYSTEM §8)
    private val lastToolByMode = mutableMapOf(
        WorkspaceMode.STUDY to ActiveTool.PEN_SLOT_0,
        WorkspaceMode.ENGINEERING to ActiveTool.PEN_SLOT_0,
    )
    private var penSlotsJob: Job? = null
    private var pendingPageInsertJob: Job? = null
    private var autoMathJob: Job? = null
    private val mathPipelineScope = CoroutineScope(SupervisorJob() + defaultDispatcher)
    private val mathEquationLinks = MathEquationLinkManager()
    private var pendingMathPreview: PendingMathPreviewData? = null
    private val slotWriteMutex = Mutex()
    private val verticalPageWriteMutex = Mutex()
    private var pendingSlotWrites: Int = 0

    // Persisted CameraState surviving Settings navigation (and per-page poses inside CameraState)
    private var persistentCameraState: CameraState? = null

    fun obtainCameraState(pxPerUnit: Float): CameraState {
        val existing = persistentCameraState
        if (existing != null && kotlin.math.abs(existing.pxPerUnit - pxPerUnit) < 1e-4f) {
            return existing
        }
        return CameraState(pxPerUnit = pxPerUnit).also { persistentCameraState = it }
    }

    // Active erase drag session so erasing multiple strokes in 1 drag = 1 Undo step
    private var eraseBeforeDrag: PageContent? = null
    private var erasedIdsInDrag = HashSet<String>()

    // Active lasso drag session
    private val lassoPolygonPoints = ArrayList<Point2D>()
    private var isDraggingSelection = false
    private var lassoDragStartWorld: Point2D? = null

    init {
        observeSettings()
        observeInternalClipboard()
        observeMathModelStatus()
        observeLibraryForTabs()
        loadNotebook()
    }

    private fun observeLibraryForTabs() {
        viewModelScope.launch {
            notebookRepository.observeNotebooks(null).collectLatest { list ->
                _allNotebooks.value = list.toImmutableList()
            }
        }
        viewModelScope.launch {
            notebookRepository.observeSubjects().collectLatest { subjects ->
                _allSubjects.value = subjects.toImmutableList()
                _subjectColorsById.value = subjects.associate { it.id to it.colorArgb }
            }
        }
    }

    private fun observeMathModelStatus() {
        viewModelScope.launch {
            offlineMathEngine.modelStatus.collectLatest { status ->
                _chromeState.update { it.copy(mathModelStatus = status) }
            }
        }
        viewModelScope.launch {
            offlineMathEngine.refreshModelStatus()
        }
    }

    private var outlineJob: Job? = null
    private var rawOutlineEntries: List<OutlineEntry> = emptyList()

    private fun observeInternalClipboard() {
        viewModelScope.launch {
            appClipboardStore.entry.collectLatest { clip ->
                _chromeState.update {
                    it.copy(hasInternalClipboard = clip != null && clip.itemCount > 0)
                }
            }
        }
        viewModelScope.launch {
            pageClipboardStore.snapshot.collectLatest { snap ->
                _chromeState.update {
                    it.copy(hasCopiedPageInClipboard = snap != null)
                }
            }
        }
    }

    private fun observeOutlineForNotebook(notebookId: String) {
        outlineJob?.cancel()
        outlineJob = viewModelScope.launch {
            notebookRepository.observeOutlineEntries(notebookId).collectLatest { entries ->
                rawOutlineEntries = entries
                publishBookmarksAndOutline()
            }
        }
    }

    private fun publishBookmarksAndOutline() {
        val pageIndexById = pages.mapIndexed { idx, p -> p.id to idx }.toMap()
        val bookmarks = pages.mapIndexedNotNull { idx, p ->
            if (p.isBookmarked) {
                BookmarkedPageUiInfo(
                    pageId = p.id,
                    pageIndex = idx,
                    label = "Page ${idx + 1}",
                )
            } else {
                null
            }
        }.toImmutableList()
        val outline = rawOutlineEntries.mapNotNull { entry ->
            val idx = pageIndexById[entry.pageId] ?: return@mapNotNull null
            OutlineEntryUiInfo(
                id = entry.id,
                pageId = entry.pageId,
                pageIndex = idx,
                title = entry.title,
            )
        }.sortedWith(compareBy<OutlineEntryUiInfo> { it.pageIndex }.thenBy { it.id })
            .toImmutableList()
        _chromeState.update {
            it.copy(
                isCurrentPageBookmarked = activePage?.isBookmarked == true,
                currentPageRotationDegrees = activePage?.rotationDegrees ?: 0,
                bookmarkedPages = bookmarks,
                outlineEntries = outline,
            )
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settings.collectLatest { appSettings ->
                com.archnote.core.math.MathExpressionSanitizer.defaultDecimalPlaces = appSettings.mathDecimalPlaces
                _chromeState.update {
                    it.copy(
                        settings = appSettings,
                        eraserSize = appSettings.eraserSize,
                    )
                }
                _classWizState.update { cw ->
                    cw.copy(
                        angleMode = appSettings.mathAngleMode,
                        showExact = appSettings.mathPreferExactOutput,
                    )
                }
                refreshEffectivePaper()
            }
        }
    }

    private fun loadNotebook() {
        viewModelScope.launch {
            val targetId = notebookIdArg.ifBlank { notebookRepository.ensureSeeded() }
            // Restore persisted open tabs first, then open/activate the requested notebook
            val persistedTabs = openTabRepository.loadOpenTabs()
            val subjectColors = _subjectColorsById.value
            val hydratedTabs = persistedTabs.mapNotNull { persisted ->
                val nb = notebookRepository.getNotebook(persisted.notebookId) ?: return@mapNotNull null
                val nbPages = notebookRepository.getPages(nb.id)
                val savedIdx = persisted.lastPageId?.let { pid ->
                    nbPages.indexOfFirst { it.id == pid }.takeIf { it >= 0 }
                } ?: 0
                OpenNotebookTab(
                    notebookId = nb.id,
                    title = nb.title,
                    subjectColorArgb = subjectColors[nb.subjectId] ?: 0xFF33598C.toInt(),
                    activePageIndex = savedIdx,
                    activePageId = persisted.lastPageId,
                    cameraZoom = persisted.lastZoom.coerceIn(CameraState.MIN_ZOOM, CameraState.MAX_ZOOM),
                    cameraPanX = 0f,
                    cameraPanY = persisted.lastScrollY,
                    hasSavedCameraPose = persisted.lastZoom != 1.0f || persisted.lastScrollY != 0f,
                )
            }
            val savedActiveId = openTabRepository.getActiveTabNotebookId()
            tabManager.restore(hydratedTabs, savedActiveId)
            switchToNotebookInternal(targetId, saveCurrentFirst = false)
        }
    }

    private fun saveCurrentTabViewportToManager() {
        val currentNb = activeNotebook ?: return
        val currentPage = activePage
        val cam = persistentCameraState
        tabManager.saveViewportState(
            notebookId = currentNb.id,
            pageIndex = _chromeState.value.pageIndex,
            pageId = currentPage?.id,
            cameraZoom = cam?.zoom ?: 1.0f,
            cameraPanX = cam?.panX ?: 0f,
            cameraPanY = cam?.panY ?: 0f,
        )
        _tabsState.value = tabManager.state
    }

    private fun persistTabsAsync() {
        val snapshotTabs = tabManager.toPersistedTabs()
        val snapshotActive = tabManager.state.activeNotebookId
        viewModelScope.launch {
            openTabRepository.saveOpenTabs(snapshotTabs, snapshotActive)
        }
    }

    private suspend fun switchToNotebookInternal(targetId: String, saveCurrentFirst: Boolean) {
        if (saveCurrentFirst) {
            commitEditingTextBox()
            saveCurrentTabViewportToManager()
            pendingPageInsertJob?.join()
            pageRepository.flush()
        }
        notebookRepository.touchLastOpened(targetId)
        val nb = notebookRepository.getNotebook(targetId) ?: return
        activeNotebook = nb
        undoableAddedPageId = null

        val colorArgb = _subjectColorsById.value[nb.subjectId] ?: 0xFF33598C.toInt()
        val existingTab = tabManager.getTab(nb.id)
        val updatedTabs = tabManager.openOrSelectTab(
            notebookId = nb.id,
            title = nb.title,
            subjectColorArgb = colorArgb,
            initialPageIndex = existingTab?.activePageIndex ?: 0,
            initialPageId = existingTab?.activePageId,
        )
        _tabsState.value = updatedTabs

        val loadedPages = notebookRepository.getPages(targetId)
        val initialPages = loadedPages.ifEmpty {
            listOf(notebookRepository.addPage(targetId, nb.defaultTemplate))
        }
        pages = normalizePdfPagesIfNeeded(initialPages)
        val isPdfNb = nb.sourcePdfId != null || pages.any { it.isPdfBacked }
        _chromeState.update {
            it.copy(
                notebookTitle = nb.title,
                workspaceMode = nb.workspaceMode,
                notebookPaper = nb.paperType,
                scrollingDirection = nb.scrollingDirection,
                isPdfNotebook = isPdfNb,
                isWritingLockActive = false,
            )
        }
        observePenSlots(nb.workspaceMode)
        observeOutlineForNotebook(nb.id)

        rebuildVerticalStackLayout(nb.scrollingDirection)
        val requestedInitial = if (targetId == notebookIdArg && pendingInitialPageIndex >= 0) {
            val idx = pendingInitialPageIndex.coerceIn(0, pages.lastIndex)
            pendingInitialPageIndex = -1
            idx
        } else {
            null
        }
        val targetPageIndex = requestedInitial ?: existingTab?.let { tab ->
            tab.activePageId?.let { pid -> pages.indexOfFirst { it.id == pid }.takeIf { it >= 0 } }
                ?: tab.activePageIndex.coerceIn(0, pages.lastIndex)
        } ?: 0
        openPageAt(targetPageIndex)
        if (requestedInitial != null && nb.scrollingDirection == ScrollingDirection.VERTICAL) {
            val vLayout = _pageRenderState.value.verticalStackLayout
            val cam = persistentCameraState
            if (vLayout != null && cam != null) {
                val targetY = vLayout.computeScrollPanYForPage(targetPageIndex, cam.worldToScreenScale)
                cam.setPanForAnimation(cam.panX, targetY)
                cam.markSettled()
            }
        }

        // Lazy offline PDF text indexing on first open for already-imported PDFs (zero main-thread impact)
        if (isPdfNb) {
            val pdfPagesSnapshot = pages.filter { it.isPdfBacked }
            val firstPdfPath = pdfPagesSnapshot.firstOrNull()?.let { pdfRepository.resolvePdfAbsolutePath(it.pdfAssetPath) }
            if (!firstPdfPath.isNullOrBlank() && pdfPagesSnapshot.isNotEmpty()) {
                viewModelScope.launch {
                    searchRepository.indexPdfPages(firstPdfPath, pdfPagesSnapshot)
                }
            }
        }

        // Restore saved camera pose for this tab if available
        val openedPage = activePage
        if (existingTab != null && existingTab.hasSavedCameraPose && openedPage != null) {
            persistentCameraState?.restorePose(
                pageId = openedPage.id,
                targetZoom = existingTab.cameraZoom,
                targetPanX = existingTab.cameraPanX,
                targetPanY = existingTab.cameraPanY,
            )
        }
        saveCurrentTabViewportToManager()
        persistTabsAsync()
    }

    fun selectTab(notebookId: String) {
        if (notebookId == activeNotebook?.id) return
        viewModelScope.launch {
            switchToNotebookInternal(notebookId, saveCurrentFirst = true)
        }
    }

    fun openNotebookInTab(notebookId: String) {
        viewModelScope.launch {
            switchToNotebookInternal(notebookId, saveCurrentFirst = true)
        }
    }

    fun createNewNotebookInTab() {
        viewModelScope.launch {
            val currentNb = activeNotebook
            val subjectId = currentNb?.subjectId ?: com.archnote.core.model.SeedIds.SUBJECT_INBOX
            val mode = currentNb?.workspaceMode ?: WorkspaceMode.STUDY
            val template = currentNb?.defaultTemplate ?: TemplateType.GRID_5MM
            val paper = currentNb?.paperType ?: PaperType.WARM_IVORY
            val count = _allNotebooks.value.size + 1
            val created = notebookRepository.createNotebook(
                subjectId = subjectId,
                title = "Note $count",
                paperType = paper,
                template = template,
                mode = mode,
            )
            switchToNotebookInternal(created.id, saveCurrentFirst = true)
        }
    }

    fun createNotebookInNewTab(request: CreateNotebookRequest) {
        viewModelScope.launch {
            val subject = _allSubjects.value.firstOrNull { it.id == request.subjectId }
            val created = notebookRepository.createNotebook(
                subjectId = request.subjectId,
                title = request.title,
                paperType = request.paperType,
                template = request.template,
                mode = subject?.defaultMode ?: activeNotebook?.workspaceMode ?: WorkspaceMode.STUDY,
                coverStyleId = request.coverStyleId,
                paperSize = request.paperSize,
                paperOrientation = request.orientation,
                lineSpacingMm = request.lineSpacingMm,
                gridSpacingMm = request.gridSpacingMm,
            )
            val defaultDir = _chromeState.value.settings.defaultScrollDirection
            if (defaultDir != created.scrollingDirection) {
                notebookRepository.updateNotebookScrollingDirection(created.id, defaultDir)
            }
            switchToNotebookInternal(created.id, saveCurrentFirst = true)
        }
    }

    /**
     * Closes the given tab. Returns `true` if that was the last open tab and the editor
     * should navigate back to the Library.
     */
    fun closeTab(notebookId: String): Boolean {
        if (notebookId == activeNotebook?.id) {
            commitEditingTextBox()
            saveCurrentTabViewportToManager()
        }
        val result = tabManager.closeTab(notebookId)
        _tabsState.value = result.state
        persistTabsAsync()

        if (result.shouldReturnToLibrary) {
            viewModelScope.launch {
                pendingPageInsertJob?.join()
                pageRepository.flush()
            }
            return true
        }
        val nextId = result.nextActiveNotebookId
        if (nextId != null && nextId != activeNotebook?.id) {
            viewModelScope.launch {
                switchToNotebookInternal(nextId, saveCurrentFirst = false)
            }
        }
        return false
    }

    private fun observePenSlots(mode: WorkspaceMode) {
        penSlotsJob?.cancel()
        penSlotsJob = viewModelScope.launch {
            penSlotRepository.observeSlots(mode).collectLatest { slots ->
                // Never overwrite in-flight optimistic slot edits with an earlier DB snapshot
                if (pendingSlotWrites > 0) return@collectLatest
                val normalized = PenSlotStateReducer.normalize(mode, slots)
                _chromeState.update { it.copy(penSlots = normalized) }
                rebuildWetBrush()
            }
        }
    }

    fun updateSystemDarkTheme(isDark: Boolean) {
        if (isSystemDarkTheme != isDark) {
            isSystemDarkTheme = isDark
            refreshEffectivePaper()
        }
    }

    private suspend fun normalizePdfPagesIfNeeded(loadedPages: List<Page>): List<Page> {
        val pdfPages = loadedPages.filter { it.isPdfBacked }
        if (pdfPages.isEmpty()) return loadedPages
        val dimsByPath = HashMap<String, List<Pair<Float, Float>>>()
        var anyChanged = false
        val normalized = loadedPages.map { page ->
            val pdfIdx = page.pdfPageIndex ?: return@map page
            val absPath = pdfRepository.resolvePdfAbsolutePath(page.pdfAssetPath) ?: return@map page
            val dimsList = dimsByPath.getOrPut(absPath) {
                pdfRepository.readPageDimensionsWorldUnits(absPath)
            }
            val actualDims = dimsList.getOrNull(pdfIdx) ?: return@map page
            val corrected = PdfPageLayoutMath.normalizeIfMismatched(
                actualSlideWidthUnits = actualDims.first,
                actualSlideHeightUnits = actualDims.second,
                storedWidthUnits = page.widthUnits,
                storedHeightUnits = page.heightUnits,
                storedMarginRightUnits = page.marginRightUnits,
                storedMarginBottomUnits = page.marginBottomUnits,
            ) ?: return@map page
            anyChanged = true
            notebookRepository.updatePagePdfDimensions(
                pageId = page.id,
                widthUnits = corrected.slideRect.width,
                heightUnits = corrected.slideRect.height,
                marginRightUnits = corrected.marginRightUnits,
                marginBottomUnits = corrected.marginBottomUnits,
            )
            page.copy(
                widthUnits = corrected.slideRect.width,
                heightUnits = corrected.slideRect.height,
                marginRightUnits = corrected.marginRightUnits,
                marginBottomUnits = corrected.marginBottomUnits,
            )
        }
        return if (anyChanged) normalized else loadedPages
    }

    private fun computeEffectivePaper(): PaperType {
        val pageOverride = activePage?.paperOverride
        if (pageOverride != null) return pageOverride
        val nb = activeNotebook ?: return PaperType.WARM_IVORY
        // Imported PDF notebooks default to clean light paper unless Smart Dark Paper is explicitly chosen
        if ((nb.sourcePdfId != null || activePage?.isPdfBacked == true) && nb.paperType != PaperType.SMART_DARK) {
            return nb.paperType
        }
        val followNight = _chromeState.value.settings.paperFollowsSystemNight
        return if (followNight && isSystemDarkTheme && !nb.alwaysLight) {
            PaperType.SMART_DARK
        } else {
            nb.paperType
        }
    }

    private fun refreshEffectivePaper() {
        val nextPaper = computeEffectivePaper()
        val prevPaper = _pageRenderState.value.effectivePaper
        _chromeState.update { it.copy(effectivePaper = nextPaper) }
        if (nextPaper != prevPaper) {
            viewModelScope.launch {
                publishRenderState(history.current, nextPaper)
            }
        }
        rebuildWetBrush()
    }

    private suspend fun openPageAt(index: Int) {
        val clamped = index.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        val page = pages.getOrNull(clamped) ?: return
        activePage = page
        nextZIndex = page.nextZIndex.coerceAtLeast(1L)
        clearSelection()

        val content = pageRepository.loadPageContent(page.id)
        val maxStrokeZ = maxOf(
            content.strokes.maxOfOrNull { it.zIndex } ?: 0L,
            content.shapes.maxOfOrNull { it.zIndex } ?: 0L,
            content.stamps.maxOfOrNull { it.zIndex } ?: 0L,
            content.images.maxOfOrNull { it.zIndex } ?: 0L,
            content.textBoxes.maxOfOrNull { it.zIndex } ?: 0L,
            content.stickyNotes.maxOfOrNull { it.zIndex } ?: 0L,
        )
        if (maxStrokeZ >= nextZIndex) nextZIndex = maxStrokeZ + 1L
        textEditBefore = null
        editingTextBoxIsNew = false
        autoMathJob?.cancel()
        clearMathPreview()
        _chromeState.update { it.copy(editingTextBox = null, editingTextSession = null, mathSuggestion = null) }
        _pageRenderState.update { it.copy(editingTextBoxId = null, mathAnswerAnimation = null) }
        history.seed(content)
        syncPageVariablesFromTextBoxes(page.id, content.textBoxes)
        if (_rulerState.value.visible) {
            _rulerState.value = _rulerState.value.copy(visible = false)
        }

        val effectivePaper = computeEffectivePaper()
        val (detectedSize, detectedOrient) = PaperSize.detectFromWorldUnits(page.widthUnits, page.heightUnits)
        val effectiveSpacing = page.effectiveSpacingMm(activeNotebook)
        _chromeState.update {
            it.copy(
                pageIndex = clamped,
                pageCount = pages.size,
                activeNotebook = activeNotebook,
                pages = pages.toImmutableList(),
                template = page.template,
                effectivePaper = effectivePaper,
                currentPaperSize = detectedSize,
                currentPaperOrientation = detectedOrient,
                currentSpacingMm = effectiveSpacing,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                isRulerVisible = false,
                isPdfPage = page.isPdfBacked,
                pdfMarginMode = page.marginExpansionMode,
                isCurrentPageBookmarked = page.isBookmarked,
                currentPageRotationDegrees = page.rotationDegrees,
                editingStickyNote = null,
            )
        }
        publishBookmarksAndOutline()
        publishRenderState(content, effectivePaper)
        rebuildWetBrush()
    }

    private suspend fun publishRenderState(
        content: PageContent,
        paper: PaperType = _pageRenderState.value.effectivePaper,
        updatedSelectionBounds: Rect2D? = null,
        updateSelectionBounds: Boolean = false,
        resetLassoDragOffset: Boolean = false,
    ) {
        val page = activePage
        val published = withContext(defaultDispatcher) {
            val boxes = ArrayList<Pair<String, ImmutableBox>>(content.strokes.size)
            val renderItems = content.strokes.map { item ->
                boxes.add(item.id to item.bounds)
                val displayStroke = displayInkMapper.mapStroke(
                    strokeId = item.id,
                    stroke = item.stroke,
                    trueColorArgb = item.trueColorArgb,
                    paper = paper,
                    layer = item.layer,
                )
                val needsDash = (item.layer == InkLayer.INK) &&
                    (item.lineStyle == LineStyle.DASHED || item.lineStyle == LineStyle.DASH_DOT)
                val dashPts = if (needsDash) {
                    GeometryStrokeFactory.strokeInputPoints(displayStroke).toImmutableList()
                } else {
                    null
                }
                RenderStrokeItem(
                    id = item.id,
                    displayStroke = displayStroke,
                    layer = item.layer,
                    minX = item.bounds.xMin,
                    minY = item.bounds.yMin,
                    maxX = item.bounds.xMax,
                    maxY = item.bounds.yMax,
                    zIndex = item.zIndex,
                    lineStyle = if (needsDash) item.lineStyle else LineStyle.SOLID,
                    displayColorArgb = if (needsDash) displayStroke.brush.colorIntArgb else 0,
                    strokeWidthUnits = if (needsDash) item.sizeUnits else 0f,
                    dashPolyline = dashPts,
                )
            }
            val shapeItems = content.shapes.map { shape ->
                boxes.add(shape.id to shape.bounds)
                val displayStroke = displayInkMapper.mapStroke(
                    strokeId = shape.id,
                    stroke = shape.render,
                    trueColorArgb = shape.trueColorArgb,
                    paper = paper,
                    layer = InkLayer.INK,
                )
                val needsDash = (shape.lineStyle == LineStyle.DASHED || shape.lineStyle == LineStyle.DASH_DOT)
                val dashPts = if (needsDash) {
                    ShapeGeometry.polyline(shape.kind, shape.controlPoints, shape.arrowHeadUnits).toImmutableList()
                } else {
                    null
                }
                RenderStrokeItem(
                    id = shape.id,
                    displayStroke = displayStroke,
                    layer = InkLayer.INK,
                    minX = shape.bounds.xMin,
                    minY = shape.bounds.yMin,
                    maxX = shape.bounds.xMax,
                    maxY = shape.bounds.yMax,
                    zIndex = shape.zIndex,
                    lineStyle = if (needsDash) shape.lineStyle else LineStyle.SOLID,
                    displayColorArgb = if (needsDash) displayStroke.brush.colorIntArgb else 0,
                    strokeWidthUnits = if (needsDash) shape.sizeUnits else 0f,
                    dashPolyline = dashPts,
                )
            }
            val stampItems = content.stamps.flatMap { stamp ->
                boxes.add(stamp.id to stamp.bounds)
                stamp.render.mapIndexed { idx, subStroke ->
                    RenderStrokeItem(
                        id = stamp.id,
                        displayStroke = displayInkMapper.mapStroke(
                            strokeId = "${stamp.id}:$idx",
                            stroke = subStroke,
                            trueColorArgb = stamp.trueColorArgb,
                            paper = paper,
                            layer = InkLayer.INK,
                        ),
                        layer = InkLayer.INK,
                        minX = stamp.bounds.xMin,
                        minY = stamp.bounds.yMin,
                        maxX = stamp.bounds.xMax,
                        maxY = stamp.bounds.yMax,
                        zIndex = stamp.zIndex,
                    )
                }
            }
            val imageItems = content.images
                .sortedBy { it.zIndex }
                .map { img ->
                    boxes.add(img.id to img.bounds)
                    img.toRenderItem()
                }
                .toImmutableList()
            val textBoxItems = content.textBoxes
                .sortedBy { it.zIndex }
                .map { tb ->
                    boxes.add(tb.id to tb.bounds)
                    tb.toRenderItem(paper)
                }
                .toImmutableList()
            val stampLabelsList = content.stamps.flatMap { stamp ->
                val displayColorArgb = displayInkMapper.mapColor(stamp.trueColorArgb, paper, InkLayer.INK)
                val contrastColorArgb = TriangleLabelColorPolicy.displayLabelColorFor(stamp.trueColorArgb, paper)
                StampLibrary.worldLabels(
                    kind = stamp.kind,
                    anchor = stamp.anchor,
                    rotationDeg = stamp.rotationDeg,
                    scale = stamp.scale,
                    mirrored = stamp.mirrored,
                    params = stamp.params,
                ).map { lbl ->
                    RenderStampLabel(
                        stampId = stamp.id,
                        text = lbl.text,
                        worldX = lbl.position.x,
                        worldY = lbl.position.y,
                        rotationDeg = lbl.rotationDeg,
                        fontSizeUnits = lbl.fontSizeUnits,
                        colorArgb = if (lbl.useHighContrastColor) contrastColorArgb else displayColorArgb,
                        isInteractiveLabel = lbl.isInteractiveLabel,
                    )
                }
            }.toImmutableList()

            val mathCardItems = content.stamps
                .filter { it.kind == StampKind.MATH_FORMULA_CARD }
                .sortedBy { it.zIndex }
                .mapNotNull { stamp -> stamp.toMathFormulaCardRenderItem(paper) }
                .toImmutableList()

            val shapeFillsList = content.shapes.mapNotNull { shape ->
                val rawFill = shape.fillArgb ?: return@mapNotNull null
                if (!ShapeGeometry.isClosed(shape.kind)) return@mapNotNull null
                val poly = ShapeGeometry.polyline(shape.kind, shape.controlPoints, shape.arrowHeadUnits)
                if (poly.size < 3) return@mapNotNull null
                val mappedStrokeColor = displayInkMapper.mapColor(shape.trueColorArgb, paper, InkLayer.INK)
                val alphaByte = (rawFill ushr 24) and 0xFF
                val fillDisplay = (alphaByte shl 24) or (mappedStrokeColor and 0x00FFFFFF)
                RenderShapeFillItem(
                    id = shape.id,
                    zIndex = shape.zIndex,
                    polygon = poly.toImmutableList(),
                    fillDisplayArgb = fillDisplay,
                    minX = shape.bounds.xMin,
                    minY = shape.bounds.yMin,
                    maxX = shape.bounds.xMax,
                    maxY = shape.bounds.yMax,
                )
            }.toImmutableList()
            val snapShapesList = content.shapes.map { ShapeState(it.kind, it.controlPoints) }

            spatialIndex.rebuild(boxes)
            val ordered = if (shapeItems.isEmpty() && stampItems.isEmpty()) {
                renderItems.toImmutableList()
            } else {
                val zById = HashMap<String, Long>()
                content.strokes.forEach { zById[it.id] = it.zIndex }
                content.shapes.forEach { zById[it.id] = it.zIndex }
                content.stamps.forEach { zById[it.id] = it.zIndex }
                (renderItems + shapeItems + stampItems).sortedBy { zById[it.id] ?: 0L }.toImmutableList()
            }
            val stickyNoteItems = content.stickyNotes
                .sortedBy { it.zIndex }
                .map { note ->
                    RenderStickyNoteItem(
                        id = note.id,
                        zIndex = note.zIndex,
                        x = note.x,
                        y = note.y,
                        width = note.width,
                        height = note.height,
                        rotationDeg = note.rotationDeg,
                        text = note.text,
                        color = note.color,
                        fontSizeUnits = note.fontSizeUnits,
                        minX = note.bounds.xMin,
                        minY = note.bounds.yMin,
                        maxX = note.bounds.xMax,
                        maxY = note.bounds.yMax,
                    )
                }.toImmutableList()

            PublishedLists(
                strokes = ordered,
                shapeFills = shapeFillsList,
                snapShapes = snapShapesList,
                images = imageItems,
                textBoxes = textBoxItems,
                stickyNotes = stickyNoteItems,
                mathFormulaCards = mathCardItems,
                stampLabels = stampLabelsList,
            )
        }

        val currentSel = _pageRenderState.value.selectedStrokeIds
        val selStampInfo = selectedStampInfoFor(content, currentSel)
        val selImageInfo = selectedImageInfoFor(content, currentSel)
        val selTextBoxInfo = selectedTextBoxInfoFor(content, currentSel)
        val selStickyInfo = selectedStickyNoteInfoFor(content, currentSel)
        val selSummary = selectionSummaryFor(content, currentSel)
        if (page != null) {
            val liveSnap = VerticalPageRenderData(
                pageId = page.id,
                pageIndex = page.position,
                strokes = published.strokes,
                shapeFills = published.shapeFills,
                images = published.images,
                textBoxes = published.textBoxes,
                stickyNotes = published.stickyNotes,
                mathFormulaCards = published.mathFormulaCards,
                stampLabels = published.stampLabels,
                effectivePaper = paper,
                template = page.template,
                spacingMm = page.effectiveSpacingMm(activeNotebook),
                pageWidthUnits = page.logicalWidthUnits,
                pageHeightUnits = page.logicalHeightUnits,
                pdfAbsolutePath = pdfRepository.resolvePdfAbsolutePath(page.pdfAssetPath),
                pdfPageIndex = page.pdfPageIndex,
                pdfSlideWidthUnits = page.widthUnits,
                pdfSlideHeightUnits = page.heightUnits,
            )
            _pageThumbnailSnapshots.update { it + (page.id to liveSnap) }
        }
        _pageRenderState.update { current ->
            val updatedSnapshots = if (current.scrollingDirection == ScrollingDirection.VERTICAL && page != null) {
                val snap = _pageThumbnailSnapshots.value[page.id] ?: VerticalPageRenderData(
                    pageId = page.id,
                    pageIndex = page.position,
                    strokes = published.strokes,
                    shapeFills = published.shapeFills,
                    images = published.images,
                    textBoxes = published.textBoxes,
                    stickyNotes = published.stickyNotes,
                    mathFormulaCards = published.mathFormulaCards,
                    stampLabels = published.stampLabels,
                    effectivePaper = paper,
                    template = page.template,
                    spacingMm = page.effectiveSpacingMm(activeNotebook),
                    pageWidthUnits = page.logicalWidthUnits,
                    pageHeightUnits = page.logicalHeightUnits,
                    pdfAbsolutePath = pdfRepository.resolvePdfAbsolutePath(page.pdfAssetPath),
                    pdfPageIndex = page.pdfPageIndex,
                    pdfSlideWidthUnits = page.widthUnits,
                    pdfSlideHeightUnits = page.heightUnits,
                )
                current.verticalPageSnapshots + (page.id to snap)
            } else {
                current.verticalPageSnapshots
            }
            current.copy(
                pageId = page?.id.orEmpty(),
                strokesRevision = current.strokesRevision + 1L,
                strokes = published.strokes,
                shapeFills = published.shapeFills,
                existingShapesForSnap = published.snapShapes,
                images = published.images,
                textBoxes = published.textBoxes,
                stickyNotes = published.stickyNotes,
                mathFormulaCards = published.mathFormulaCards,
                stampLabels = published.stampLabels,
                shapeHandlesWorld = handlesFor(content, current.selectedStrokeIds),
                handleItemsWorld = handleItemsFor(content, current.selectedStrokeIds),
                isSingleStampSelected = selStampInfo != null,
                isSingleImageSelected = selImageInfo != null,
                isSingleTextBoxSelected = selTextBoxInfo != null,
                isSingleStickyNoteSelected = selStickyInfo != null,
                rotationHandleWorld = rotationHandleFor(content, current.selectedStrokeIds),
                effectivePaper = paper,
                template = page?.template ?: current.template,
                templateSpacingMm = page?.effectiveSpacingMm(activeNotebook),
                pageWidthUnits = page?.logicalWidthUnits ?: WorldUnits.A4_WIDTH_UNITS,
                pageHeightUnits = page?.logicalHeightUnits ?: WorldUnits.A4_HEIGHT_UNITS,
                pageRotationDegrees = page?.rotationDegrees ?: 0,
                pdfAbsolutePath = pdfRepository.resolvePdfAbsolutePath(page?.pdfAssetPath),
                pdfPageIndex = page?.pdfPageIndex,
                pdfSlideWidthUnits = page?.widthUnits ?: WorldUnits.A4_WIDTH_UNITS,
                pdfSlideHeightUnits = page?.heightUnits ?: WorldUnits.A4_HEIGHT_UNITS,
                verticalPageSnapshots = updatedSnapshots,
                selectionBoundsWorld = if (updateSelectionBounds) updatedSelectionBounds else current.selectionBoundsWorld,
                lassoDragOffsetWorld = if (resetLassoDragOffset) Point2D(0f, 0f) else current.lassoDragOffsetWorld,
                alignmentGuidesWorld = if (resetLassoDragOffset) persistentListOf() else current.alignmentGuidesWorld,
            )
        }
        val clearCounts = SelectiveClearEngine.categoryCounts(content)
        _chromeState.update {
            it.copy(
                selectedStampInfo = selStampInfo,
                selectedImageInfo = selImageInfo,
                selectedTextBoxInfo = selTextBoxInfo,
                selectedStickyNoteInfo = selStickyInfo,
                selectionSummary = selSummary,
                selectiveClearCounts = clearCounts,
            )
        }
    }

    private fun rebuildWetBrush() {
        val state = _chromeState.value
        val paper = state.effectivePaper
        val (trueColor, layer, brush) = when (state.activeTool) {
            ActiveTool.HIGHLIGHTER -> {
                val (_, b) = brushRegistry.createBrush(
                    kind = BrushKind.HIGHLIGHTER,
                    lineStyle = LineStyle.SOLID,
                    colorArgb = state.highlighterColorArgb,
                    sizeUnits = state.highlighterSizeUnits,
                )
                Triple(state.highlighterColorArgb, InkLayer.HIGHLIGHT, b)
            }
            ActiveTool.PEN_SLOT_0, ActiveTool.PEN_SLOT_1, ActiveTool.PEN_SLOT_2 -> {
                val slot = state.activePenSlot ?: return
                val (_, b) = brushRegistry.createBrushFromSlot(slot, state.settings.pressureSensitivity)
                Triple(slot.colorArgb, InkLayer.INK, b)
            }
            else -> return
        }

        // Wet ink displays luminance-mapped color on Smart Dark Paper; stored stroke always saves TRUE color (Law D-1)
        _currentWetBrush.value = displayInkMapper.mapBrush(brush, trueColor, paper, layer)
    }

    fun selectTool(tool: ActiveTool) {
        commitEditingTextBox()
        val mode = _chromeState.value.workspaceMode
        lastToolByMode[mode] = tool
        if (tool != ActiveTool.LASSO) clearSelection()
        _chromeState.update { it.copy(activeTool = tool) }
        rebuildWetBrush()
    }

    fun setDockAnchor(anchor: DockAnchor) {
        viewModelScope.launch {
            settingsRepository.setDockAnchor(anchor)
        }
    }

    fun setScrollingDirection(direction: ScrollingDirection) {
        val nb = activeNotebook ?: return
        if (nb.scrollingDirection == direction) return
        activeNotebook = nb.copy(scrollingDirection = direction)
        _chromeState.update { it.copy(scrollingDirection = direction) }
        rebuildVerticalStackLayout(direction)
        viewModelScope.launch {
            notebookRepository.updateNotebookScrollingDirection(nb.id, direction)
        }
    }

    fun setLaserPointerMode(mode: LaserPointerMode) {
        _chromeState.update { it.copy(laserPointerMode = mode) }
    }

    fun setPinnedLaserToDock(pinned: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPinnedLaserToDock(pinned)
        }
    }

    fun setPinnedShapesToDock(pinned: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPinnedShapesToDock(pinned)
        }
    }

    fun setShapeToolKind(kind: ShapeToolKind) {
        _chromeState.update { it.copy(shapeToolKind = kind) }
    }

    fun toggleShapeFill() {
        _chromeState.update { it.copy(shapeFillEnabled = !it.shapeFillEnabled) }
    }

    fun toggleSnapToShapes() {
        _chromeState.update { it.copy(snapToShapesEnabled = !it.snapToShapesEnabled) }
    }

    private var verticalPrefetchJob: Job? = null
    private var verticalActivateJob: Job? = null

    private fun rebuildVerticalStackLayout(direction: ScrollingDirection = _chromeState.value.scrollingDirection) {
        val layout = if (direction == ScrollingDirection.VERTICAL) {
            VerticalStackLayout.build(
                pages.mapIndexed { idx, p ->
                    VerticalPageSpec(
                        pageId = p.id,
                        pageIndex = idx,
                        widthUnits = p.logicalWidthUnits,
                        heightUnits = p.logicalHeightUnits,
                        pdfAbsolutePath = pdfRepository.resolvePdfAbsolutePath(p.pdfAssetPath),
                        pdfPageIndex = p.pdfPageIndex,
                        pdfSlideWidthUnits = p.widthUnits,
                        pdfSlideHeightUnits = p.heightUnits,
                        rotationDegrees = p.rotationDegrees,
                    )
                },
            )
        } else {
            null
        }
        _pageRenderState.update { cur ->
            cur.copy(
                scrollingDirection = direction,
                verticalStackLayout = layout,
                verticalPageSnapshots = if (direction == ScrollingDirection.VERTICAL) cur.verticalPageSnapshots else emptyMap(),
            )
        }
    }

    fun onVerticalVisiblePagesChanged(visibleRange: IntRange, dominantIndex: Int) {
        if (_chromeState.value.scrollingDirection != ScrollingDirection.VERTICAL) return
        if (dominantIndex in pages.indices) {
            if (dominantIndex != _chromeState.value.pageIndex) {
                _chromeState.update { it.copy(pageIndex = dominantIndex) }
            }
            val dominantPage = pages[dominantIndex]
            val chrome = _chromeState.value
            if (dominantPage.id != activePage?.id &&
                chrome.editingTextBox == null &&
                chrome.editingStickyNote == null
            ) {
                activateVerticalPageForInput(dominantIndex)
            }
        }
        val targetPages = visibleRange.mapNotNull { pages.getOrNull(it) }
        val keepIds = targetPages.map { it.id }.toSet()

        for (p in targetPages) {
            val absPath = pdfRepository.resolvePdfAbsolutePath(p.pdfAssetPath)
            val pdfIdx = p.pdfPageIndex
            if (!absPath.isNullOrBlank() && pdfIdx != null) {
                pdfPageRenderer.requestBasePage(absPath, pdfIdx)
            }
        }

        verticalPrefetchJob?.cancel()
        verticalPrefetchJob = viewModelScope.launch {
            val paper = computeEffectivePaper()
            val loadedSnaps = LinkedHashMap<String, VerticalPageRenderData>()
            val existingBefore = _pageRenderState.value.verticalPageSnapshots
            for (p in targetPages) {
                if (existingBefore.containsKey(p.id)) continue
                val loaded = pageRepository.loadPageContent(p.id)
                loadedSnaps[p.id] = buildVerticalPageSnapshot(p, loaded, p.paperOverride ?: paper)
            }
            _pageRenderState.update { current ->
                val merged = LinkedHashMap<String, VerticalPageRenderData>()
                for ((k, v) in current.verticalPageSnapshots) {
                    if (k in keepIds || k == activePage?.id) merged[k] = v
                }
                for ((k, v) in loadedSnaps) {
                    if (!merged.containsKey(k)) merged[k] = v
                }
                current.copy(verticalPageSnapshots = merged.toMap())
            }
        }
    }

    fun activateVerticalPageForInput(pageIndex: Int) {
        if (pageIndex !in pages.indices) return
        val target = pages[pageIndex]
        if (target.id == activePage?.id) return
        commitEditingTextBox()
        commitEditingStickyNote()
        verticalActivateJob?.cancel()
        verticalActivateJob = viewModelScope.launch {
            pendingPageInsertJob?.join()
            pageRepository.flush()
            if (pages.getOrNull(pageIndex)?.id == target.id && activePage?.id != target.id) {
                openPageAt(pageIndex)
            }
        }
    }

    private suspend fun buildVerticalPageSnapshot(
        page: Page,
        content: PageContent,
        paper: PaperType,
    ): VerticalPageRenderData = withContext(defaultDispatcher) {
        val renderStrokes = content.strokes.map { item ->
            val displayStroke = displayInkMapper.mapStroke(item.id, item.stroke, item.trueColorArgb, paper, item.layer)
            val needsDash = (item.layer == InkLayer.INK) &&
                (item.lineStyle == LineStyle.DASHED || item.lineStyle == LineStyle.DASH_DOT)
            val dashPts = if (needsDash) GeometryStrokeFactory.strokeInputPoints(displayStroke).toImmutableList() else null
            RenderStrokeItem(
                id = item.id,
                displayStroke = displayStroke,
                layer = item.layer,
                minX = item.bounds.xMin,
                minY = item.bounds.yMin,
                maxX = item.bounds.xMax,
                maxY = item.bounds.yMax,
                zIndex = item.zIndex,
                lineStyle = if (needsDash) item.lineStyle else LineStyle.SOLID,
                displayColorArgb = if (needsDash) displayStroke.brush.colorIntArgb else 0,
                strokeWidthUnits = if (needsDash) item.sizeUnits else 0f,
                dashPolyline = dashPts,
            )
        }
        val shapeStrokes = content.shapes.map { shape ->
            val displayStroke = displayInkMapper.mapStroke(shape.id, shape.render, shape.trueColorArgb, paper, InkLayer.INK)
            val needsDash = (shape.lineStyle == LineStyle.DASHED || shape.lineStyle == LineStyle.DASH_DOT)
            val dashPts = if (needsDash) {
                ShapeGeometry.polyline(shape.kind, shape.controlPoints, shape.arrowHeadUnits).toImmutableList()
            } else {
                null
            }
            RenderStrokeItem(
                id = shape.id,
                displayStroke = displayStroke,
                layer = InkLayer.INK,
                minX = shape.bounds.xMin,
                minY = shape.bounds.yMin,
                maxX = shape.bounds.xMax,
                maxY = shape.bounds.yMax,
                zIndex = shape.zIndex,
                lineStyle = if (needsDash) shape.lineStyle else LineStyle.SOLID,
                displayColorArgb = if (needsDash) displayStroke.brush.colorIntArgb else 0,
                strokeWidthUnits = if (needsDash) shape.sizeUnits else 0f,
                dashPolyline = dashPts,
            )
        }
        val shapeFills = content.shapes.mapNotNull { shape ->
            val rawFill = shape.fillArgb ?: return@mapNotNull null
            if (!ShapeGeometry.isClosed(shape.kind)) return@mapNotNull null
            val poly = ShapeGeometry.polyline(shape.kind, shape.controlPoints, shape.arrowHeadUnits)
            if (poly.size < 3) return@mapNotNull null
            val mappedColor = displayInkMapper.mapColor(shape.trueColorArgb, paper, InkLayer.INK)
            val alphaByte = (rawFill ushr 24) and 0xFF
            RenderShapeFillItem(
                id = shape.id,
                zIndex = shape.zIndex,
                polygon = poly.toImmutableList(),
                fillDisplayArgb = (alphaByte shl 24) or (mappedColor and 0x00FFFFFF),
                minX = shape.bounds.xMin,
                minY = shape.bounds.yMin,
                maxX = shape.bounds.xMax,
                maxY = shape.bounds.yMax,
            )
        }.toImmutableList()
        val stampStrokes = content.stamps.flatMap { stamp ->
            stamp.render.mapIndexed { idx, sub ->
                RenderStrokeItem(
                    id = stamp.id,
                    displayStroke = displayInkMapper.mapStroke("${stamp.id}:$idx", sub, stamp.trueColorArgb, paper, InkLayer.INK),
                    layer = InkLayer.INK,
                    minX = stamp.bounds.xMin,
                    minY = stamp.bounds.yMin,
                    maxX = stamp.bounds.xMax,
                    maxY = stamp.bounds.yMax,
                    zIndex = stamp.zIndex,
                )
            }
        }
        val allStrokes = (renderStrokes + shapeStrokes + stampStrokes).sortedBy { it.zIndex }.toImmutableList()
        val images = content.images.map { img ->
            RenderImageItem(
                id = img.id,
                zIndex = img.zIndex,
                mediaSha256 = img.mediaSha256,
                filePath = img.filePath,
                x = img.x,
                y = img.y,
                width = img.width,
                height = img.height,
                rotationDeg = img.rotationDeg,
                crop = img.crop,
                minX = img.bounds.xMin,
                minY = img.bounds.yMin,
                maxX = img.bounds.xMax,
                maxY = img.bounds.yMax,
            )
        }.toImmutableList()
        val textBoxes = content.textBoxes.map { tb ->
            RenderTextBoxItem(
                id = tb.id,
                zIndex = tb.zIndex,
                x = tb.x,
                y = tb.y,
                width = tb.width,
                height = tb.height,
                rotationDeg = tb.rotationDeg,
                text = tb.text,
                fontKey = tb.fontKey,
                fontSizeUnits = tb.fontSizeUnits,
                displayColorArgb = displayInkMapper.mapColor(tb.trueColorArgb, paper, InkLayer.INK),
                alignment = tb.alignment,
                directionMode = tb.directionMode,
                minX = tb.bounds.xMin,
                minY = tb.bounds.yMin,
                maxX = tb.bounds.xMax,
                maxY = tb.bounds.yMax,
            )
        }.toImmutableList()
        val mathCards = content.stamps
            .filter { it.kind == StampKind.MATH_FORMULA_CARD }
            .sortedBy { it.zIndex }
            .mapNotNull { it.toMathFormulaCardRenderItem(paper) }
            .toImmutableList()
        val stickyNoteItems = content.stickyNotes
            .sortedBy { it.zIndex }
            .map { note ->
                RenderStickyNoteItem(
                    id = note.id,
                    zIndex = note.zIndex,
                    x = note.x,
                    y = note.y,
                    width = note.width,
                    height = note.height,
                    rotationDeg = note.rotationDeg,
                    text = note.text,
                    color = note.color,
                    fontSizeUnits = note.fontSizeUnits,
                    minX = note.bounds.xMin,
                    minY = note.bounds.yMin,
                    maxX = note.bounds.xMax,
                    maxY = note.bounds.yMax,
                )
            }.toImmutableList()
        val stampLabelsList = content.stamps.flatMap { stamp ->
            val displayColorArgb = displayInkMapper.mapColor(stamp.trueColorArgb, paper, InkLayer.INK)
            val contrastColorArgb = TriangleLabelColorPolicy.displayLabelColorFor(stamp.trueColorArgb, paper)
            StampLibrary.worldLabels(
                kind = stamp.kind,
                anchor = stamp.anchor,
                rotationDeg = stamp.rotationDeg,
                scale = stamp.scale,
                mirrored = stamp.mirrored,
                params = stamp.params,
            ).map { lbl ->
                RenderStampLabel(
                    stampId = stamp.id,
                    text = lbl.text,
                    worldX = lbl.position.x,
                    worldY = lbl.position.y,
                    rotationDeg = lbl.rotationDeg,
                    fontSizeUnits = lbl.fontSizeUnits,
                    colorArgb = if (lbl.useHighContrastColor) contrastColorArgb else displayColorArgb,
                    isInteractiveLabel = lbl.isInteractiveLabel,
                )
            }
        }.toImmutableList()

        VerticalPageRenderData(
            pageId = page.id,
            pageIndex = page.position,
            strokes = allStrokes,
            shapeFills = shapeFills,
            images = images,
            textBoxes = textBoxes,
            stickyNotes = stickyNoteItems,
            mathFormulaCards = mathCards,
            stampLabels = stampLabelsList,
            effectivePaper = paper,
            template = page.template,
            spacingMm = page.effectiveSpacingMm(activeNotebook),
            pageWidthUnits = page.logicalWidthUnits,
            pageHeightUnits = page.logicalHeightUnits,
            pdfAbsolutePath = pdfRepository.resolvePdfAbsolutePath(page.pdfAssetPath),
            pdfPageIndex = page.pdfPageIndex,
            pdfSlideWidthUnits = page.widthUnits,
            pdfSlideHeightUnits = page.heightUnits,
        )
    }

    fun toggleWorkspaceMode() {
        val currentMode = _chromeState.value.workspaceMode
        val nextMode = if (currentMode == WorkspaceMode.STUDY) {
            WorkspaceMode.ENGINEERING
        } else {
            WorkspaceMode.STUDY
        }
        val restoredTool = lastToolByMode[nextMode] ?: ActiveTool.PEN_SLOT_0
        val hideRuler = nextMode == WorkspaceMode.STUDY && _rulerState.value.visible
        if (hideRuler) {
            _rulerState.value = _rulerState.value.copy(visible = false)
        }
        if (nextMode == WorkspaceMode.STUDY) {
            autoMathJob?.cancel()
            clearMathPreview()
        }
        _chromeState.update {
            it.copy(
                workspaceMode = nextMode,
                activeTool = restoredTool,
                isRulerVisible = if (nextMode == WorkspaceMode.STUDY) false else it.isRulerVisible,
                mathSuggestion = if (nextMode == WorkspaceMode.STUDY) null else it.mathSuggestion,
            )
        }
        observePenSlots(nextMode)
        activeNotebook?.let { nb ->
            activeNotebook = nb.copy(workspaceMode = nextMode)
            viewModelScope.launch { notebookRepository.updateNotebookMode(nb.id, nextMode) }
        }
    }

    fun updatePenSlot(
        slotIndex: Int,
        brushKind: BrushKind? = null,
        colorArgb: Int? = null,
        sizeUnits: Float? = null,
        lineStyle: LineStyle? = null,
        graphiteHardness: GraphiteHardness? = null,
    ) {
        val state = _chromeState.value
        val mode = state.workspaceMode
        val safeIndex = slotIndex.coerceIn(0, PenSlotStateReducer.SLOT_COUNT - 1)
        val (nextList, updated) = PenSlotStateReducer.updateSlotInPlace(
            mode = mode,
            currentSlots = state.penSlots,
            slotIndex = safeIndex,
            brushKind = brushKind,
            colorArgb = colorArgb,
            sizeUnits = sizeUnits,
            lineStyle = lineStyle,
            graphiteHardness = graphiteHardness,
        )

        val lockedTool = PenSlotStateReducer.activeToolForSlot(safeIndex)
        lastToolByMode[mode] = lockedTool
        val nextRecents = if (colorArgb != null) addRecentColor(state.recentColors, colorArgb) else state.recentColors

        _chromeState.update {
            it.copy(
                activeTool = lockedTool,
                penSlots = nextList,
                recentColors = nextRecents,
            )
        }
        rebuildWetBrush()

        pendingSlotWrites++
        viewModelScope.launch {
            try {
                slotWriteMutex.withLock {
                    penSlotRepository.updateSlot(updated)
                }
            } finally {
                pendingSlotWrites = (pendingSlotWrites - 1).coerceAtLeast(0)
            }
        }
    }

    fun setActiveLineStyle(style: LineStyle) {
        val slotIndex = PenSlotStateReducer.slotIndexForTool(_chromeState.value.activeTool) ?: return
        updatePenSlot(slotIndex = slotIndex, lineStyle = style)
    }

    /**
     * Quick 1-tap color change from the floating pen case dock without opening a popover.
     * Applies to the active pen slot (or highlighter if Highlighter is active).
     */
    fun selectQuickColor(colorArgb: Int) {
        val tool = _chromeState.value.activeTool
        when (tool) {
            ActiveTool.HIGHLIGHTER -> updateHighlighter(colorArgb = colorArgb)
            ActiveTool.PEN_SLOT_0, ActiveTool.PEN_SLOT_1, ActiveTool.PEN_SLOT_2 -> {
                val idx = PenSlotStateReducer.slotIndexForTool(tool) ?: return
                updatePenSlot(slotIndex = idx, colorArgb = colorArgb)
            }
            else -> {
                // If Eraser or Lasso was active, switch to last pen slot and apply color
                val mode = _chromeState.value.workspaceMode
                val targetTool = lastToolByMode[mode]
                    ?.takeIf { PenSlotStateReducer.slotIndexForTool(it) != null }
                    ?: ActiveTool.PEN_SLOT_0
                val idx = PenSlotStateReducer.slotIndexForTool(targetTool) ?: 0
                updatePenSlot(slotIndex = idx, colorArgb = colorArgb)
            }
        }
    }

    fun updateHighlighter(colorArgb: Int? = null, sizeUnits: Float? = null) {
        _chromeState.update {
            it.copy(
                highlighterColorArgb = colorArgb ?: it.highlighterColorArgb,
                highlighterSizeUnits = sizeUnits?.coerceIn(40f, 100f) ?: it.highlighterSizeUnits,
            )
        }
        rebuildWetBrush()
    }

    fun setEraserSize(size: EraserSize) {
        _chromeState.update { it.copy(eraserSize = size) }
        viewModelScope.launch { settingsRepository.setEraserSize(size) }
    }

    fun setStrokeStabilization(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        _chromeState.update { it.copy(settings = it.settings.copy(strokeStabilization = clamped)) }
        viewModelScope.launch { settingsRepository.setStrokeStabilization(clamped) }
    }

    fun setPaperType(paperType: PaperType) {
        val nb = activeNotebook ?: return
        val page = activePage
        activeNotebook = nb.copy(paperType = paperType)
        if (page != null) {
            activePage = page.copy(paperOverride = paperType)
            pages = pages.map { if (it.id == page.id) activePage!! else it }
        }
        _chromeState.update { it.copy(notebookPaper = paperType, effectivePaper = paperType) }
        viewModelScope.launch {
            notebookRepository.updateNotebookPaper(nb.id, paperType)
            if (page != null) notebookRepository.updatePagePaperOverride(page.id, paperType)
            publishRenderState(history.current, paperType)
        }
        rebuildWetBrush()
    }

    fun setTemplateType(template: TemplateType) {
        val page = activePage ?: return
        activePage = page.copy(template = template)
        pages = pages.map { if (it.id == page.id) activePage!! else it }
        _chromeState.update { it.copy(template = template, pages = pages.toImmutableList()) }
        _pageRenderState.update { it.copy(template = template) }
        viewModelScope.launch {
            notebookRepository.updatePageTemplate(page.id, template)
        }
    }

    fun applyPaperConfiguration(
        paperSize: PaperSize,
        orientation: PaperOrientation,
        template: TemplateType,
        paperType: PaperType,
        spacingMm: Float?,
        scope: PaperApplyScope,
    ) {
        val nb = activeNotebook ?: return
        val page = activePage ?: return
        val (targetW, targetH) = if (page.isPdfBacked) {
            page.widthUnits to page.heightUnits
        } else {
            paperSize.dimensionsWorldUnits(orientation)
        }
        val effectiveSpacing = PaperSpacingConfig.effectiveSpacingMm(
            template = template,
            pageSpacingMm = spacingMm,
            notebookLineSpacingMm = nb.defaultLineSpacingMm,
            notebookGridSpacingMm = nb.defaultGridSpacingMm,
        )
        val persistedSpacing = effectiveSpacing.takeIf { it > 0f }

        if (scope == PaperApplyScope.ALL_NON_PDF_PAGES && !page.isPdfBacked) {
            val nextLineSpacing = if (PaperSpacingConfig.familyFor(template) == com.archnote.core.model.TemplateSpacingFamily.RULED && persistedSpacing != null) {
                persistedSpacing
            } else {
                nb.defaultLineSpacingMm
            }
            val nextGridSpacing = if (PaperSpacingConfig.familyFor(template) == com.archnote.core.model.TemplateSpacingFamily.GRID && persistedSpacing != null) {
                persistedSpacing
            } else {
                nb.defaultGridSpacingMm
            }
            val updatedNb = nb.copy(
                paperType = paperType,
                defaultTemplate = template,
                defaultPaperSize = paperSize,
                defaultPaperOrientation = orientation,
                defaultLineSpacingMm = nextLineSpacing,
                defaultGridSpacingMm = nextGridSpacing,
            )
            activeNotebook = updatedNb
            pages = pages.map { p ->
                if (p.isPdfBacked) p else p.copy(
                    widthUnits = targetW,
                    heightUnits = targetH,
                    template = template,
                    paperOverride = null,
                    spacingMm = persistedSpacing,
                    rotationDegrees = 0,
                )
            }
            activePage = pages.firstOrNull { it.id == page.id } ?: activePage
            _chromeState.update {
                it.copy(
                    activeNotebook = updatedNb,
                    pages = pages.toImmutableList(),
                    notebookPaper = paperType,
                    effectivePaper = paperType,
                    template = template,
                    currentPaperSize = paperSize,
                    currentPaperOrientation = orientation,
                    currentSpacingMm = effectiveSpacing,
                    currentPageRotationDegrees = activePage?.rotationDegrees ?: 0,
                )
            }
            viewModelScope.launch {
                notebookRepository.applyPaperConfigToAllNonPdfPages(
                    notebookId = nb.id,
                    paperSize = paperSize,
                    orientation = orientation,
                    template = template,
                    paperType = paperType,
                    spacingMm = persistedSpacing,
                )
                rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
                publishRenderState(history.current, paperType)
                preloadPageThumbnails()
            }
        } else {
            val updatedPage = page.copy(
                widthUnits = targetW,
                heightUnits = targetH,
                template = template,
                paperOverride = paperType,
                spacingMm = persistedSpacing,
                rotationDegrees = 0,
            )
            activePage = updatedPage
            pages = pages.map { if (it.id == updatedPage.id) updatedPage else it }
            _chromeState.update {
                it.copy(
                    pages = pages.toImmutableList(),
                    effectivePaper = paperType,
                    template = template,
                    currentPaperSize = paperSize,
                    currentPaperOrientation = orientation,
                    currentSpacingMm = effectiveSpacing,
                    currentPageRotationDegrees = 0,
                )
            }
            viewModelScope.launch {
                notebookRepository.updatePagePaperConfig(
                    pageId = updatedPage.id,
                    widthUnits = targetW,
                    heightUnits = targetH,
                    template = template,
                    paperOverride = paperType,
                    spacingMm = persistedSpacing,
                )
                rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
                publishRenderState(history.current, paperType)
            }
        }
        rebuildWetBrush()
    }

    fun bulkAddPages(request: BulkAddPagesRequest) {
        val nb = activeNotebook ?: return
        val currentIdx = _chromeState.value.pageIndex
        commitEditingTextBox()
        commitEditingStickyNote()
        viewModelScope.launch {
            pendingPageInsertJob?.join()
            pageRepository.flush()
            val insertPos = PageManagerMath.resolveInsertIndex(
                existingCount = pages.size,
                currentPageIndex = currentIdx,
                position = request.insertPosition,
            )
            notebookRepository.addPagesBulk(
                notebookId = nb.id,
                count = request.count,
                template = request.template,
                paperSize = request.paperSize,
                orientation = request.orientation,
                spacingMm = request.spacingMm,
                insertAtPosition = insertPos,
            )
            pages = notebookRepository.getPages(nb.id)
            rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
            openPageAt(insertPos.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
            preloadPageThumbnails()
            showTransientMessage("Added ${request.count} page${if (request.count == 1) "" else "s"}")
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val nb = activeNotebook ?: return
        if (fromIndex == toIndex || fromIndex !in pages.indices || toIndex !in pages.indices) return
        val activeId = activePage?.id
        val reordered = PageManagerMath.movePage(pages, fromIndex, toIndex)
        pages = reordered
        val newActiveIdx = reordered.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
        activePage = reordered.getOrNull(newActiveIdx)
        _chromeState.update {
            it.copy(
                pages = reordered.toImmutableList(),
                pageIndex = newActiveIdx,
                pageCount = reordered.size,
            )
        }
        viewModelScope.launch {
            notebookRepository.reorderPages(nb.id, reordered.map { it.id })
            rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
            publishBookmarksAndOutline()
        }
    }

    fun togglePageBookmarkById(pageId: String) {
        val target = pages.firstOrNull { it.id == pageId } ?: return
        val next = !target.isBookmarked
        val updated = target.copy(isBookmarked = next)
        pages = pages.map { if (it.id == pageId) updated else it }
        if (activePage?.id == pageId) {
            activePage = updated
        }
        _chromeState.update {
            it.copy(
                pages = pages.toImmutableList(),
                isCurrentPageBookmarked = activePage?.isBookmarked ?: it.isCurrentPageBookmarked,
            )
        }
        viewModelScope.launch {
            notebookRepository.updatePageBookmarked(pageId, next)
            publishBookmarksAndOutline()
        }
    }

    fun duplicatePagesByIds(pageIds: List<String>) {
        val nb = activeNotebook ?: return
        if (pageIds.isEmpty()) return
        commitEditingTextBox()
        commitEditingStickyNote()
        viewModelScope.launch {
            pendingPageInsertJob?.join()
            pageRepository.flush()
            val idSet = pageIds.toHashSet()
            val toClone = pages.filter { it.id in idSet }
            if (toClone.isEmpty()) return@launch
            var insertPos = (toClone.maxOf { it.position } + 1).coerceAtMost(pages.size)
            for (src in toClone) {
                val now = clock.nowMillis()
                val newPageId = UuidV7.next(now)
                val clonedPage = src.copy(
                    id = newPageId,
                    position = insertPos,
                    isBookmarked = false,
                    createdAt = now,
                    updatedAt = now,
                )
                notebookRepository.insertPageAtPosition(clonedPage)
                val srcContent = if (src.id == activePage?.id) history.current else pageRepository.loadPageContent(src.id)
                val clonedContent = clonePageContentWithFreshIds(srcContent, now)
                if (!clonedContent.isEmpty) {
                    val diff = PageDiff.between(
                        pageId = newPageId,
                        previous = PageContent(),
                        current = clonedContent,
                        nextZIndex = clonedPage.nextZIndex,
                    )
                    pageRepository.enqueueDiff(diff)
                    pageRepository.flush()
                }
                insertPos++
            }
            pages = notebookRepository.getPages(nb.id)
            rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
            _chromeState.update { it.copy(pages = pages.toImmutableList(), pageCount = pages.size) }
            publishBookmarksAndOutline()
            preloadPageThumbnails()
            showTransientMessage("Duplicated ${toClone.size} page${if (toClone.size == 1) "" else "s"}")
        }
    }

    fun rotatePagesByIds(pageIds: List<String>, deltaDegrees: Int) {
        if (pageIds.isEmpty()) return
        val idSet = pageIds.toHashSet()
        pages = pages.map { p ->
            if (p.id in idSet) p.copy(rotationDegrees = PageRotationMath.rotate(p.rotationDegrees, deltaDegrees)) else p
        }
        val cur = activePage?.let { ap -> pages.firstOrNull { it.id == ap.id } }
        if (cur != null) activePage = cur
        _chromeState.update {
            it.copy(
                pages = pages.toImmutableList(),
                currentPageRotationDegrees = cur?.rotationDegrees ?: it.currentPageRotationDegrees,
            )
        }
        viewModelScope.launch {
            notebookRepository.rotatePages(pageIds, deltaDegrees)
            rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
            publishRenderState(history.current, _pageRenderState.value.effectivePaper)
            preloadPageThumbnails()
        }
    }

    fun deletePagesByIds(pageIds: Set<String>) {
        val nb = activeNotebook ?: return
        if (pageIds.isEmpty() || pages.size <= 1) return
        commitEditingTextBox()
        commitEditingStickyNote()
        viewModelScope.launch {
            pendingPageInsertJob?.join()
            pageRepository.flush()
            val deleted = notebookRepository.deletePages(nb.id, pageIds)
            pages = notebookRepository.getPages(nb.id)
            rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
            val nextIdx = _chromeState.value.pageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
            openPageAt(nextIdx)
            preloadPageThumbnails()
            showTransientMessage("Deleted $deleted page${if (deleted == 1) "" else "s"}")
        }
    }

    fun printNotebook(activityContext: Context, pageIds: List<String>? = null) {
        val nb = activeNotebook ?: return
        commitEditingTextBox()
        commitEditingStickyNote()
        viewModelScope.launch {
            pageRepository.flush()
            pdfRepository.printNotebook(activityContext, nb.id, pageIds)
                .onFailure { err ->
                    showTransientMessage(err.message ?: "Unable to start printing.")
                }
        }
    }

    fun exportSelectedPagesToPdf(pageIds: List<String>, destinationUriString: String) {
        val nb = activeNotebook ?: return
        if (pageIds.isEmpty()) return
        viewModelScope.launch {
            _chromeState.update {
                it.copy(
                    pdfExportProgress = PdfExportProgress(0, pageIds.size, "Preparing PDF export…"),
                    completedPdfExportUri = null,
                )
            }
            val result = pdfRepository.exportSelectedPagesToPdf(
                notebookId = nb.id,
                pageIds = pageIds,
                destinationUriString = destinationUriString,
            ) { progress ->
                _chromeState.update { it.copy(pdfExportProgress = progress) }
            }
            result.onSuccess { exportedCount ->
                _chromeState.update {
                    it.copy(
                        pdfExportProgress = null,
                        completedPdfExportUri = destinationUriString,
                    )
                }
                showTransientMessage("Exported $exportedCount selected pages as vector PDF")
            }.onFailure { err ->
                _chromeState.update { it.copy(pdfExportProgress = null) }
                showTransientMessage(err.message ?: "PDF export failed.")
            }
        }
    }

    fun setPdfMarginExpansion(
        mode: PdfMarginExpansionMode,
        pattern: PdfMarginPattern = PdfMarginPattern.fromTemplate(_chromeState.value.template),
    ) {
        val page = activePage ?: return
        if (!page.isPdfBacked) return
        val layout = PdfPageLayoutMath.computeLayout(
            slideWidthUnits = page.widthUnits,
            slideHeightUnits = page.heightUnits,
            mode = mode,
        )
        val updated = page.copy(
            marginRightUnits = layout.marginRightUnits,
            marginBottomUnits = layout.marginBottomUnits,
            template = pattern.templateType,
        )
        activePage = updated
        pages = pages.map { if (it.id == updated.id) updated else it }
        _chromeState.update {
            it.copy(
                template = updated.template,
                pdfMarginMode = mode,
            )
        }
        _pageRenderState.update {
            it.copy(
                template = updated.template,
                pageWidthUnits = updated.logicalWidthUnits,
                pageHeightUnits = updated.logicalHeightUnits,
                pdfSlideWidthUnits = updated.widthUnits,
                pdfSlideHeightUnits = updated.heightUnits,
            )
        }
        viewModelScope.launch {
            notebookRepository.updatePageMargins(
                pageId = updated.id,
                marginRightUnits = updated.marginRightUnits,
                marginBottomUnits = updated.marginBottomUnits,
                template = updated.template,
            )
        }
    }

    fun inspectPdfForImport(uriString: String) {
        viewModelScope.launch {
            val res = pdfRepository.inspectPdfUri(uriString)
            res.onSuccess { preview ->
                _chromeState.update { it.copy(pdfImportPreview = preview) }
            }.onFailure { err ->
                showTransientMessage(err.message ?: "Could not read selected PDF.")
            }
        }
    }

    fun dismissPdfImportDialog() {
        _chromeState.update {
            it.copy(
                pdfImportPreview = null,
                isImportingPdf = false,
                pdfImportStatusText = null,
            )
        }
    }

    fun confirmPdfImport(request: PdfImportRequest) {
        viewModelScope.launch {
            _chromeState.update {
                it.copy(
                    isImportingPdf = true,
                    pdfImportStatusText = "Importing PDF…",
                )
            }
            val result = pdfRepository.importPdf(request) { status ->
                _chromeState.update { it.copy(pdfImportStatusText = status) }
            }
            result.onSuccess { imported ->
                _chromeState.update {
                    it.copy(
                        pdfImportPreview = null,
                        isImportingPdf = false,
                        pdfImportStatusText = null,
                    )
                }
                showTransientMessage("Imported ${imported.pageCount} PDF pages")
                openNotebookInTab(imported.notebookId)
            }.onFailure { err ->
                _chromeState.update {
                    it.copy(
                        isImportingPdf = false,
                        pdfImportStatusText = null,
                    )
                }
                showTransientMessage(err.message ?: "PDF import failed.")
            }
        }
    }

    fun exportActiveNotebookToPdf(destinationUriString: String) {
        val nb = activeNotebook ?: return
        viewModelScope.launch {
            _chromeState.update {
                it.copy(
                    pdfExportProgress = PdfExportProgress(0, pages.size.coerceAtLeast(1), "Preparing PDF export…"),
                    completedPdfExportUri = null,
                )
            }
            val result = pdfRepository.exportNotebookToPdf(
                notebookId = nb.id,
                destinationUriString = destinationUriString,
            ) { progress ->
                _chromeState.update { it.copy(pdfExportProgress = progress) }
            }
            result.onSuccess { exportedCount ->
                _chromeState.update {
                    it.copy(
                        pdfExportProgress = null,
                        completedPdfExportUri = destinationUriString,
                    )
                }
                showTransientMessage("Exported $exportedCount pages as vector PDF")
            }.onFailure { err ->
                _chromeState.update { it.copy(pdfExportProgress = null) }
                showTransientMessage(err.message ?: "PDF export failed.")
            }
        }
    }

    fun dismissPdfExportCompleted() {
        _chromeState.update { it.copy(completedPdfExportUri = null) }
    }

    fun addNewPage() {
        commitEditingTextBox()
        commitEditingStickyNote()
        val nb = activeNotebook ?: return
        val now = clock.nowMillis()
        val currentPage = activePage
        val currentTemplate = currentPage?.template ?: nb.defaultTemplate
        val inheritedPaperOverride = currentPage?.paperOverride
        val nextPos = (pages.maxOfOrNull { it.position } ?: -1) + 1
        // Always inherit the active page's visual orientation with rotationDegrees == 0
        val inheritedW = currentPage?.logicalWidthUnits ?: nb.defaultPaperSize.dimensionsWorldUnits(nb.defaultPaperOrientation).first
        val inheritedH = currentPage?.logicalHeightUnits ?: nb.defaultPaperSize.dimensionsWorldUnits(nb.defaultPaperOrientation).second
        val newPage = Page(
            id = UuidV7.next(now),
            notebookId = nb.id,
            position = nextPos,
            template = currentTemplate,
            paperOverride = inheritedPaperOverride,
            widthUnits = inheritedW,
            heightUnits = inheritedH,
            spacingMm = currentPage?.spacingMm,
            rotationDegrees = 0,
            nextZIndex = 1L,
            contentVersion = 0L,
            createdAt = now,
            updatedAt = now,
        )

        // Synchronously initialize the new page viewport/render state BEFORE switching
        // so the crisp centered paper sheet renders on the very first frame (zero dark flash!).
        pages = pages + newPage
        activePage = newPage
        undoableAddedPageId = newPage.id
        nextZIndex = 1L
        isDraggingSelection = false
        lassoDragStartWorld = null
        lassoPolygonPoints.clear()
        autoMathJob?.cancel()
        clearMathPreview()
        history.seed(PageContent())
        spatialIndex.rebuild(emptyList())
        if (_rulerState.value.visible) {
            _rulerState.value = _rulerState.value.copy(visible = false)
        }

        val effectivePaper = computeEffectivePaper()
        _pageRenderState.update { current ->
            current.copy(
                pageId = newPage.id,
                strokesRevision = current.strokesRevision + 1L,
                strokes = persistentListOf(),
                shapeFills = persistentListOf(),
                images = persistentListOf(),
                textBoxes = persistentListOf(),
                stickyNotes = persistentListOf(),
                mathFormulaCards = persistentListOf(),
                editingTextBoxId = null,
                editingStickyNoteId = null,
                stampLabels = persistentListOf(),
                effectivePaper = effectivePaper,
                template = newPage.template,
                templateSpacingMm = newPage.effectiveSpacingMm(nb),
                pageWidthUnits = newPage.logicalWidthUnits,
                pageHeightUnits = newPage.logicalHeightUnits,
                pageRotationDegrees = 0,
                pdfAbsolutePath = null,
                pdfPageIndex = null,
                pdfSlideWidthUnits = newPage.widthUnits,
                pdfSlideHeightUnits = newPage.heightUnits,
                selectedStrokeIds = persistentSetOf(),
                selectionBoundsWorld = null,
                lassoDragOffsetWorld = Point2D(0f, 0f),
                activeLassoPolygonWorld = persistentListOf(),
                shapeHandlesWorld = persistentListOf(),
                handleItemsWorld = persistentListOf(),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                isSingleStickyNoteSelected = false,
                rotationHandleWorld = null,
                transformBadgeText = null,
                mathAnswerAnimation = null,
                mathAnswerPreview = null,
            )
        }
        _chromeState.update {
            it.copy(
                pages = pages.toImmutableList(),
                pageIndex = pages.lastIndex,
                pageCount = pages.size,
                template = newPage.template,
                effectivePaper = effectivePaper,
                currentPageRotationDegrees = 0,
                canUndo = pages.size > 1,
                canRedo = false,
                hasSelection = false,
                selectedStampInfo = null,
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectedStickyNoteInfo = null,
                selectionSummary = null,
                editingTextBox = null,
                editingStickyNote = null,
                croppingImage = null,
                isEditingDimensionLabel = false,
                isRulerVisible = false,
                mathSuggestion = null,
            )
        }
        rebuildVerticalStackLayout()
        if (_chromeState.value.scrollingDirection == ScrollingDirection.VERTICAL) {
            val vLayout = _pageRenderState.value.verticalStackLayout
            val cam = persistentCameraState
            if (vLayout != null && cam != null) {
                val targetY = vLayout.computeScrollPanYForPage(pages.lastIndex, cam.worldToScreenScale)
                cam.setPanForAnimation(cam.panX, targetY)
                cam.markSettled()
            }
        }
        rebuildWetBrush()

        val priorInsert = pendingPageInsertJob
        pendingPageInsertJob = viewModelScope.launch {
            priorInsert?.join()
            notebookRepository.insertPage(newPage)
            pageRepository.flush()
            saveCurrentTabViewportToManager()
            persistTabsAsync()
        }
    }

    fun goToPage(index: Int) {
        if (index !in pages.indices) return
        if (index == _chromeState.value.pageIndex && _chromeState.value.scrollingDirection == ScrollingDirection.HORIZONTAL) return
        commitEditingTextBox()
        undoableAddedPageId = null
        if (_chromeState.value.scrollingDirection == ScrollingDirection.VERTICAL) {
            val vLayout = _pageRenderState.value.verticalStackLayout
            val cam = persistentCameraState
            if (vLayout != null && cam != null) {
                val targetY = vLayout.computeScrollPanYForPage(index, cam.worldToScreenScale)
                cam.setPanForAnimation(cam.panX, targetY)
                cam.markSettled()
            }
        }
        viewModelScope.launch {
            pendingPageInsertJob?.join()
            pageRepository.flush()
            openPageAt(index)
            saveCurrentTabViewportToManager()
            persistTabsAsync()
        }
    }

    fun deleteCurrentPage() {
        commitEditingTextBox()
        val page = activePage ?: return
        if (pages.size <= 1) return
        val idx = _chromeState.value.pageIndex
        viewModelScope.launch {
            pendingPageInsertJob?.join()
            notebookRepository.deletePage(page.id)
            pages = notebookRepository.getPages(page.notebookId)
            openPageAt((idx - 1).coerceAtLeast(0))
        }
    }

    /**
     * Called when wet ink finishes a stroke batch.
     * Applies optional zero-phase 1€ stroke stabilization, restores TRUE ink color on the persisted
     * stroke (Law D-1), commits to Room via PageWriteQueue, and returns display-mapped strokes for
     * the flicker-free pending buffer (or `null` when consumed by Scribble-to-Erase).
     */
    /**
     * Routes finished strokes to [targetPageId] (vertical scroll multi-page safe):
     * - When [targetPageId] matches `activePage`, delegates synchronously to [onStrokesFinished].
     * - When [targetPageId] targets another visible page in vertical scroll mode, immediately updates
     *   that page's observable snapshot in `_pageRenderState.verticalPageSnapshots`, persists to Room,
     *   and switches `activePage` to that page so strokes NEVER vanish or get misrouted to Page 0.
     */
    fun onStrokesFinishedForPage(finishedStrokes: List<Stroke>, targetPageId: String): List<Stroke>? {
        if (finishedStrokes.isEmpty()) return null
        val currentActive = activePage
        if (targetPageId.isBlank() || currentActive == null || targetPageId == currentActive.id) {
            return onStrokesFinished(finishedStrokes)
        }
        val targetIdx = pages.indexOfFirst { it.id == targetPageId }
        if (targetIdx < 0) {
            return onStrokesFinished(finishedStrokes)
        }
        val targetPage = pages[targetIdx]
        val state = _chromeState.value
        val now = clock.nowMillis()

        // Scribble-to-Erase on non-active vertical pages MUST evaluate BEFORE committing ink
        if (state.settings.scribbleToEraseEnabled &&
            state.activeTool != ActiveTool.HIGHLIGHTER &&
            finishedStrokes.size == 1 &&
            tryScribbleEraseOnVerticalPage(targetPage, targetIdx, finishedStrokes.first())
        ) {
            return null
        }

        val (kind, lineStyle, trueColorArgb, sizeUnits, layer) = when (state.activeTool) {
            ActiveTool.HIGHLIGHTER -> Tuple5(
                BrushKind.HIGHLIGHTER,
                LineStyle.SOLID,
                state.highlighterColorArgb,
                state.highlighterSizeUnits,
                InkLayer.HIGHLIGHT,
            )
            else -> {
                val slot = state.activePenSlot ?: return null
                Tuple5(
                    slot.brushKind,
                    slot.effectiveLineStyle(),
                    slot.colorArgb,
                    slot.sizeUnits,
                    InkLayer.INK,
                )
            }
        }
        val familyId = brushRegistry.resolveFamilyId(kind, lineStyle, state.settings.pressureSensitivity)
        val epsilon = brushRegistry.epsilonFor(kind, sizeUnits)
        val stabilization = if (layer == InkLayer.INK) state.settings.strokeStabilization else 0
        val targetPaper = targetPage.paperOverride ?: computeEffectivePaper()
        var targetZ = targetPage.nextZIndex.coerceAtLeast(1L)
        val displayStrokes = ArrayList<Stroke>(finishedStrokes.size)
        val newRenderItems = ArrayList<RenderStrokeItem>(finishedStrokes.size)
        val newInkStrokes = finishedStrokes.map { rawStroke ->
            val stabilizedStroke = if (stabilization > 0) {
                GeometryStrokeFactory.stabilizeStroke(rawStroke, stabilization)
            } else {
                rawStroke
            }
            val trueStroke = if (targetPaper == PaperType.SMART_DARK) {
                stabilizedStroke.copy(brush = stabilizedStroke.brush.copyWithComposeColor(Color(trueColorArgb)))
            } else {
                stabilizedStroke
            }
            val rawBox = trueStroke.shape.computeBoundingBox()
            val box = if (rawBox != null) {
                ImmutableBox.fromTwoPoints(
                    ImmutableVec(rawBox.xMin, rawBox.yMin),
                    ImmutableVec(rawBox.xMax, rawBox.yMax),
                )
            } else {
                ImmutableBox.fromCenterAndDimensions(ImmutableVec(0f, 0f), 1f, 1f)
            }
            val z = targetZ++
            val id = UuidV7.next(now + z)
            val disp = displayInkMapper.mapStroke(id, trueStroke, trueColorArgb, targetPaper, layer)
            displayStrokes.add(disp)
            val needsDash = (layer == InkLayer.INK) &&
                (lineStyle == LineStyle.DASHED || lineStyle == LineStyle.DASH_DOT)
            val dashPts = if (needsDash) GeometryStrokeFactory.strokeInputPoints(disp).toImmutableList() else null
            newRenderItems.add(
                RenderStrokeItem(
                    id = id,
                    displayStroke = disp,
                    layer = layer,
                    minX = box.xMin,
                    minY = box.yMin,
                    maxX = box.xMax,
                    maxY = box.yMax,
                    zIndex = z,
                    lineStyle = if (needsDash) lineStyle else LineStyle.SOLID,
                    displayColorArgb = if (needsDash) disp.brush.colorIntArgb else 0,
                    strokeWidthUnits = if (needsDash) sizeUnits else 0f,
                    dashPolyline = dashPts,
                ),
            )
            InkStroke(
                id = id,
                zIndex = z,
                bounds = box,
                stroke = trueStroke,
                brushKind = kind,
                brushFamilyId = familyId,
                trueColorArgb = trueColorArgb,
                sizeUnits = sizeUnits,
                epsilon = epsilon,
                lineStyle = lineStyle,
                layer = layer,
                createdAt = now,
            )
        }
        pages = pages.mapIndexed { idx, p ->
            if (idx == targetIdx) targetPage.copy(nextZIndex = targetZ) else p
        }
        // Immediately reflect on targetPage's observable vertical snapshot (zero flicker!)
        _pageRenderState.update { current ->
            val prevSnap = current.verticalPageSnapshots[targetPage.id] ?: VerticalPageRenderData(
                pageId = targetPage.id,
                pageIndex = targetPage.position,
                effectivePaper = targetPaper,
                template = targetPage.template,
                pageWidthUnits = targetPage.logicalWidthUnits,
                pageHeightUnits = targetPage.logicalHeightUnits,
                pdfAbsolutePath = pdfRepository.resolvePdfAbsolutePath(targetPage.pdfAssetPath),
                pdfPageIndex = targetPage.pdfPageIndex,
                pdfSlideWidthUnits = targetPage.widthUnits,
                pdfSlideHeightUnits = targetPage.heightUnits,
            )
            val updatedSnap = prevSnap.copy(
                strokes = (prevSnap.strokes + newRenderItems).sortedBy { it.zIndex }.toImmutableList(),
            )
            current.copy(
                strokesRevision = current.strokesRevision + 1L,
                verticalPageSnapshots = current.verticalPageSnapshots + (targetPage.id to updatedSnap),
            )
        }
        // Never cancel an in-flight Room save on rapid multi-stroke writing across vertical pages!
        // Serialize persistence via verticalPageWriteMutex so every stroke is saved cleanly.
        val persistJob = viewModelScope.launch {
            verticalPageWriteMutex.withLock {
                pendingPageInsertJob?.join()
                val before = pageRepository.loadPageContent(targetPage.id)
                val maxExistingZ = maxOf(
                    before.strokes.maxOfOrNull { it.zIndex } ?: 0L,
                    before.shapes.maxOfOrNull { it.zIndex } ?: 0L,
                    before.stamps.maxOfOrNull { it.zIndex } ?: 0L,
                    before.images.maxOfOrNull { it.zIndex } ?: 0L,
                    before.textBoxes.maxOfOrNull { it.zIndex } ?: 0L,
                    before.stickyNotes.maxOfOrNull { it.zIndex } ?: 0L,
                )
                val finalNextZ = maxOf(targetZ, maxExistingZ + newInkStrokes.size + 1L)
                val after = before.copy(strokes = before.strokes.addAll(newInkStrokes))
                val diff = PageDiff.between(
                    pageId = targetPage.id,
                    previous = before,
                    current = after,
                    nextZIndex = finalNextZ,
                )
                pageRepository.enqueueDiff(diff)
                pageRepository.flush()
            }
        }
        verticalActivateJob?.cancel()
        verticalActivateJob = viewModelScope.launch {
            persistJob.join()
            openPageAt(targetIdx)
        }
        return displayStrokes
    }

    fun onStrokesFinished(finishedStrokes: List<Stroke>): List<Stroke>? {
        if (finishedStrokes.isEmpty()) return null
        val page = activePage ?: return null
        val state = _chromeState.value
        val now = clock.nowMillis()

        // Scribble-to-Erase MUST evaluate raw unstabilized input so sharp reversals stay crisp
        if (state.settings.scribbleToEraseEnabled &&
            state.activeTool != ActiveTool.HIGHLIGHTER &&
            finishedStrokes.size == 1 &&
            tryScribbleErase(page.id, finishedStrokes.first())
        ) {
            return null
        }

        val (kind, lineStyle, trueColorArgb, sizeUnits, layer) = when (state.activeTool) {
            ActiveTool.HIGHLIGHTER -> Tuple5(
                BrushKind.HIGHLIGHTER,
                LineStyle.SOLID,
                state.highlighterColorArgb,
                state.highlighterSizeUnits,
                InkLayer.HIGHLIGHT,
            )
            else -> {
                val slot = state.activePenSlot ?: return null
                Tuple5(
                    slot.brushKind,
                    slot.effectiveLineStyle(),
                    slot.colorArgb,
                    slot.sizeUnits,
                    InkLayer.INK,
                )
            }
        }
        val familyId = brushRegistry.resolveFamilyId(kind, lineStyle, state.settings.pressureSensitivity)
        val epsilon = brushRegistry.epsilonFor(kind, sizeUnits)
        val stabilization = if (layer == InkLayer.INK) state.settings.strokeStabilization else 0

        val previous = history.current
        val displayStrokes = ArrayList<Stroke>(finishedStrokes.size)
        val newRenderItems = ArrayList<RenderStrokeItem>(finishedStrokes.size)
        val newInkStrokes = finishedStrokes.map { rawStroke ->
            val stabilizedStroke = if (stabilization > 0) {
                GeometryStrokeFactory.stabilizeStroke(rawStroke, stabilization)
            } else {
                rawStroke
            }
            // Ensure stored stroke ALWAYS holds TRUE ink color (never Smart Dark remapped color!)
            val trueStroke = if (state.effectivePaper == PaperType.SMART_DARK) {
                val trueBrush = stabilizedStroke.brush.copyWithComposeColor(Color(trueColorArgb))
                stabilizedStroke.copy(brush = trueBrush)
            } else {
                stabilizedStroke
            }
            val rawBox = trueStroke.shape.computeBoundingBox()
            val box = if (rawBox != null) {
                ImmutableBox.fromTwoPoints(
                    ImmutableVec(rawBox.xMin, rawBox.yMin),
                    ImmutableVec(rawBox.xMax, rawBox.yMax),
                )
            } else {
                ImmutableBox.fromCenterAndDimensions(ImmutableVec(0f, 0f), 1f, 1f)
            }
            val z = nextZIndex++
            val id = UuidV7.next(now + z)
            val disp = displayInkMapper.mapStroke(
                strokeId = id,
                stroke = trueStroke,
                trueColorArgb = trueColorArgb,
                paper = state.effectivePaper,
                layer = layer,
            )
            displayStrokes.add(disp)
            val needsDash = (layer == InkLayer.INK) &&
                (lineStyle == LineStyle.DASHED || lineStyle == LineStyle.DASH_DOT)
            val dashPts = if (needsDash) GeometryStrokeFactory.strokeInputPoints(disp).toImmutableList() else null
            newRenderItems.add(
                RenderStrokeItem(
                    id = id,
                    displayStroke = disp,
                    layer = layer,
                    minX = box.xMin,
                    minY = box.yMin,
                    maxX = box.xMax,
                    maxY = box.yMax,
                    zIndex = z,
                    lineStyle = if (needsDash) lineStyle else LineStyle.SOLID,
                    displayColorArgb = if (needsDash) disp.brush.colorIntArgb else 0,
                    strokeWidthUnits = if (needsDash) sizeUnits else 0f,
                    dashPolyline = dashPts,
                ),
            )
            InkStroke(
                id = id,
                zIndex = z,
                bounds = box,
                stroke = trueStroke,
                brushKind = kind,
                brushFamilyId = familyId,
                trueColorArgb = trueColorArgb,
                sizeUnits = sizeUnits,
                epsilon = epsilon,
                lineStyle = lineStyle,
                layer = layer,
                createdAt = now,
            )
        }

        // SYNCHRONOUS optimistic publish to _pageRenderState BEFORE async publishRenderState / Room
        // persistence so the finished stroke is visible on the exact same frame (zero vanishing!).
        _pageRenderState.update { current ->
            if (current.pageId != page.id) {
                current
            } else {
                val existingIds = current.strokes.mapTo(HashSet(current.strokes.size)) { it.id }
                val toAppend = newRenderItems.filterNot { it.id in existingIds }
                if (toAppend.isEmpty()) {
                    current
                } else {
                    val updatedStrokes = (current.strokes + toAppend).toImmutableList()
                    val existingSnap = current.verticalPageSnapshots[page.id]
                    val updatedSnaps = if (existingSnap != null) {
                        current.verticalPageSnapshots + (page.id to existingSnap.copy(strokes = updatedStrokes))
                    } else {
                        current.verticalPageSnapshots
                    }
                    current.copy(
                        strokesRevision = current.strokesRevision + 1L,
                        strokes = updatedStrokes,
                        verticalPageSnapshots = updatedSnaps,
                    )
                }
            }
        }

        val nextContent = previous.copy(
            strokes = previous.strokes.addAll(newInkStrokes),
        )
        commitMutation(page.id, previous, nextContent)
        if (state.workspaceMode == WorkspaceMode.ENGINEERING &&
            state.settings.autoMathSolverEnabled &&
            layer == InkLayer.INK &&
            state.mathModelStatus != MathModelStatus.Downloading
        ) {
            val newGeoms = newInkStrokes.map { it.toMathGeometry() }
            val allIds = nextContent.strokes.map { it.id }.toSet()
            val solvedIds = mathEquationLinks.solvedStrokeIdsForPage(page.id)
            val inkOnlyGeoms = nextContent.strokes
                .filter { it.layer == InkLayer.INK }
                .map { it.toMathGeometry() }
            val freshTrailingEquals = EqualsSignDetector.detectTrailingEquals(
                strokesInOrder = inkOnlyGeoms,
                excludeStrokeIds = solvedIds,
            )
            if (freshTrailingEquals != null) {
                scheduleAutoEqualsEvaluation(page.id, nextContent.strokes)
            } else {
                val editedLink = mathEquationLinks.findLinkEditedByNewStrokes(
                    pageId = page.id,
                    newStrokes = newGeoms,
                    allStrokeIds = allIds,
                )
                if (editedLink != null) {
                    scheduleLinkedEquationReEvaluation(page.id, editedLink)
                } else {
                    scheduleAutoEqualsEvaluation(page.id, nextContent.strokes)
                }
            }
        }
        return displayStrokes
    }

    /**
     * Scribble detection + selective atomic erase of ONLY the strokes / shapes / stamps genuinely
     * scrubbed by the scribble path (leaving adjacent or single-grazed words untouched).
     * Returns true when the scribble was consumed (nothing under it => stays normal ink).
     */
    private fun tryScribbleErase(pageId: String, scribble: Stroke): Boolean {
        val points = GeometryStrokeFactory.strokeInputPoints(scribble)
        val result = scribbleDetector.detect(points) ?: return false
        val base = history.current
        val pad = 30f
        val b = result.bounds
        val candidateIds = spatialIndex.query(b.left - pad, b.top - pad, b.right + pad, b.bottom + pad)
        if (candidateIds.isEmpty()) return false

        val targets = ArrayList<ScribbleTarget>(candidateIds.size)
        for (s in base.strokes) {
            if (s.id in candidateIds) {
                targets.add(
                    ScribbleTarget(
                        id = s.id,
                        polylines = listOf(GeometryStrokeFactory.strokeInputPoints(s.stroke)),
                        bounds = Rect2D(s.bounds.xMin, s.bounds.yMin, s.bounds.xMax, s.bounds.yMax),
                    ),
                )
            }
        }
        for (sh in base.shapes) {
            if (sh.id in candidateIds) {
                targets.add(
                    ScribbleTarget(
                        id = sh.id,
                        polylines = listOf(GeometryStrokeFactory.strokeInputPoints(sh.render)),
                        bounds = Rect2D(sh.bounds.xMin, sh.bounds.yMin, sh.bounds.xMax, sh.bounds.yMax),
                    ),
                )
            }
        }
        for (st in base.stamps) {
            if (st.id in candidateIds) {
                targets.add(
                    ScribbleTarget(
                        id = st.id,
                        polylines = st.render.map { GeometryStrokeFactory.strokeInputPoints(it) },
                        bounds = Rect2D(st.bounds.xMin, st.bounds.yMin, st.bounds.xMax, st.bounds.yMax),
                    ),
                )
            }
        }
        if (targets.isEmpty()) return false

        val hits = scribbleDetector.findScrubbedTargetIds(points, targets)
        if (hits.isEmpty()) return false

        val after = base.copy(
            strokes = base.strokes.filterNot { it.id in hits }.toPersistentList(),
            shapes = base.shapes.filterNot { it.id in hits }.toPersistentList(),
            stamps = base.stamps.filterNot { it.id in hits }.toPersistentList(),
        )
        clearSelection()
        clearMathPreview()
        commitMutation(pageId, base, after)
        handleRemovedStrokesForMathLinks(pageId, hits)
        _scribbleEraseHapticTick.update { it + 1L }
        return true
    }

    /**
     * Scribble-to-Erase on a non-active visible page in Continuous Vertical scroll mode:
     * evaluates raw scribble points against the target page's cached snapshot BEFORE any ink commit,
     * discards the scribble completely, and deletes ONLY the intersected target strokes.
     */
    private fun tryScribbleEraseOnVerticalPage(
        targetPage: Page,
        targetIdx: Int,
        scribble: Stroke,
    ): Boolean {
        val points = GeometryStrokeFactory.strokeInputPoints(scribble)
        val result = scribbleDetector.detect(points) ?: return false
        val prevSnap = _pageRenderState.value.verticalPageSnapshots[targetPage.id] ?: return false
        val pad = 30f
        val b = result.bounds
        val targets = prevSnap.strokes.mapNotNull { item ->
            val bounds = Rect2D(item.minX, item.minY, item.maxX, item.maxY)
            if (bounds.right < b.left - pad || bounds.left > b.right + pad ||
                bounds.bottom < b.top - pad || bounds.top > b.bottom + pad
            ) {
                null
            } else {
                ScribbleTarget(
                    id = item.id,
                    polylines = listOf(GeometryStrokeFactory.strokeInputPoints(item.displayStroke)),
                    bounds = bounds,
                )
            }
        }
        if (targets.isEmpty()) return false
        val hits = scribbleDetector.findScrubbedTargetIds(points, targets)
        if (hits.isEmpty()) return false

        _pageRenderState.update { current ->
            val snap = current.verticalPageSnapshots[targetPage.id] ?: return@update current
            val updatedSnap = snap.copy(
                strokes = snap.strokes.filterNot { it.id in hits }.toImmutableList(),
            )
            current.copy(
                strokesRevision = current.strokesRevision + 1L,
                verticalPageSnapshots = current.verticalPageSnapshots + (targetPage.id to updatedSnap),
            )
        }
        verticalActivateJob?.cancel()
        verticalActivateJob = viewModelScope.launch {
            pendingPageInsertJob?.join()
            val before = pageRepository.loadPageContent(targetPage.id)
            val after = before.copy(
                strokes = before.strokes.filterNot { it.id in hits }.toPersistentList(),
                shapes = before.shapes.filterNot { it.id in hits }.toPersistentList(),
                stamps = before.stamps.filterNot { it.id in hits }.toPersistentList(),
            )
            val diff = PageDiff.between(
                pageId = targetPage.id,
                previous = before,
                current = after,
                nextZIndex = targetPage.nextZIndex,
            )
            pageRepository.enqueueDiff(diff)
            pageRepository.flush()
            openPageAt(targetIdx)
        }
        _scribbleEraseHapticTick.update { it + 1L }
        return true
    }

    // --- Magnetic Drafting Ruler & Engineering Stamps (Phase 2B) ---

    fun toggleRuler(viewportCenterWorld: Point2D) {
        val current = _rulerState.value
        val nextVisible = !current.visible && _chromeState.value.workspaceMode == WorkspaceMode.ENGINEERING
        val pageW = activePage?.widthUnits ?: WorldUnits.A4_WIDTH_UNITS
        val pageH = activePage?.heightUnits ?: WorldUnits.A4_HEIGHT_UNITS
        _rulerState.value = if (nextVisible) {
            current.copy(
                visible = true,
                centerX = viewportCenterWorld.x.coerceIn(150f, (pageW - 150f).coerceAtLeast(150f)),
                centerY = viewportCenterWorld.y.coerceIn(150f, (pageH - 150f).coerceAtLeast(150f)),
                angleDeg = 0f,
                isSnapped = true,
            )
        } else {
            current.copy(visible = false)
        }
        _chromeState.update { it.copy(isRulerVisible = nextVisible) }
    }

    fun updateRuler(next: RulerState) {
        val pageW = activePage?.widthUnits ?: WorldUnits.A4_WIDTH_UNITS
        val pageH = activePage?.heightUnits ?: WorldUnits.A4_HEIGHT_UNITS
        _rulerState.value = next.copy(
            centerX = next.centerX.coerceIn(-300f, pageW + 300f),
            centerY = next.centerY.coerceIn(-300f, pageH + 300f),
        )
    }

    fun onRulerStrokeFinished(samples: List<ProjectedStrokeSample>): Stroke? {
        if (samples.isEmpty()) return null
        val page = activePage ?: return null
        val state = _chromeState.value
        val slot = state.activePenSlot ?: return null
        val now = clock.nowMillis()
        val lineStyle = slot.effectiveLineStyle()
        val familyId = brushRegistry.resolveFamilyId(slot.brushKind, lineStyle, state.settings.pressureSensitivity)
        val epsilon = brushRegistry.epsilonFor(slot.brushKind, slot.sizeUnits)
        val trueBrush = brushRegistry.createBrush(
            kind = slot.brushKind,
            lineStyle = lineStyle,
            colorArgb = slot.colorArgb,
            sizeUnits = slot.sizeUnits,
            pressureSensitivity = state.settings.pressureSensitivity,
        ).second
        val trueStroke = GeometryStrokeFactory.createProjectedStroke(samples, trueBrush)
        val z = nextZIndex++
        val inkStroke = InkStroke(
            id = UuidV7.next(now + z),
            zIndex = z,
            bounds = strokeBox(trueStroke, ImmutableBox.fromCenterAndDimensions(ImmutableVec(0f, 0f), 1f, 1f)),
            stroke = trueStroke,
            brushKind = slot.brushKind,
            brushFamilyId = familyId,
            trueColorArgb = slot.colorArgb,
            sizeUnits = slot.sizeUnits,
            epsilon = epsilon,
            lineStyle = lineStyle,
            layer = InkLayer.INK,
            createdAt = now,
        )
        val previous = history.current
        commitMutation(page.id, previous, previous.copy(strokes = previous.strokes.add(inkStroke)))
        return displayInkMapper.mapStroke(
            strokeId = inkStroke.id,
            stroke = trueStroke,
            trueColorArgb = inkStroke.trueColorArgb,
            paper = state.effectivePaper,
            layer = InkLayer.INK,
        )
    }

    // --- Image Insertion, Selection, Manipulation, Layering & Crop (Phase 3A) ---

    suspend fun createCameraCaptureTarget(): com.archnote.core.domain.CameraCaptureTarget =
        mediaRepository.createTempCameraOutput()

    fun showTransientMessage(message: String) {
        _chromeState.update { it.copy(transientMessage = message) }
    }

    fun clearTransientMessage() {
        _chromeState.update { it.copy(transientMessage = null) }
    }

    fun onCameraCaptureResult(
        success: Boolean,
        contentUri: String,
        tempFilePath: String,
        viewportCenterWorld: Point2D,
        visiblePageWidthWorld: Float,
    ) {
        if (!success) {
            viewModelScope.launch { mediaRepository.deleteTempFile(tempFilePath) }
            return
        }
        viewModelScope.launch {
            importImageFromUriInternal(contentUri, viewportCenterWorld, visiblePageWidthWorld)
            mediaRepository.deleteTempFile(tempFilePath)
        }
    }

    fun importImageFromUri(
        uriString: String,
        viewportCenterWorld: Point2D,
        visiblePageWidthWorld: Float,
    ) {
        viewModelScope.launch {
            importImageFromUriInternal(uriString, viewportCenterWorld, visiblePageWidthWorld)
        }
    }

    private suspend fun importImageFromUriInternal(
        uriString: String,
        viewportCenterWorld: Point2D,
        visiblePageWidthWorld: Float,
    ) {
        val page = activePage ?: return
        val imported = mediaRepository.importFromUri(uriString)
        if (imported == null) {
            showTransientMessage("Could not import image")
            return
        }
        val aspect = (imported.widthPx.toFloat() / imported.heightPx.toFloat().coerceAtLeast(1f)).coerceIn(0.1f, 10f)
        val targetW = (visiblePageWidthWorld * 0.60f).coerceIn(220f, page.widthUnits * 0.85f)
        var w = targetW
        var h = w / aspect
        if (h > page.heightUnits * 0.72f) {
            h = page.heightUnits * 0.72f
            w = h * aspect
        }
        val x = (viewportCenterWorld.x - w * 0.5f).coerceIn(40f, (page.widthUnits - w - 40f).coerceAtLeast(40f))
        val y = (viewportCenterWorld.y - h * 0.5f).coerceIn(40f, (page.heightUnits - h - 40f).coerceAtLeast(40f))
        val now = clock.nowMillis()
        val z = nextZIndex++
        val frame = ImageFrame(x, y, w, h, 0f)
        val b = ImageGeometry.worldBounds(frame)
        val placed = PlacedImage(
            id = UuidV7.next(now + z),
            zIndex = z,
            bounds = ImmutableBox.fromTwoPoints(ImmutableVec(b.left, b.top), ImmutableVec(b.right, b.bottom)),
            mediaSha256 = imported.sha256,
            filePath = imported.filePath,
            x = x,
            y = y,
            width = w,
            height = h,
            rotationDeg = 0f,
            crop = ImageCrop(),
            updatedAt = now,
        )
        val before = history.current
        val after = before.copy(images = before.images.add(placed))
        selectSingleImageState(placed, after)
        commitMutation(page.id, before, after)
    }

    // Active text box editing session
    private var textEditBefore: PageContent? = null
    private var editingTextBoxIsNew: Boolean = false

    @Volatile
    var lastSystemClipWriteMs: Long = 0L
        private set

    fun markSystemClipWrittenByApp() {
        lastSystemClipWriteMs = System.currentTimeMillis()
    }

    /**
     * Tapping on canvas with finger or Text tool:
     * - Commits any open text editor if tapped outside.
     * - Opens or creates a bilingual RTL/LTR text box when [ActiveTool.TEXT] is active.
     * - Selects (or opens) tapped images or text boxes cleanly in both Study & Engineering modes.
     */
    fun onSingleFingerTapOnCanvasWorld(
        worldPoint: Point2D,
        hasActiveSurface: Boolean,
    ): Boolean {
        if (hasActiveSurface) return false
        val editingSticky = _chromeState.value.editingStickyNote
        if (editingSticky != null) {
            val hitEditing = TextBoxGeometry.hitTestWorld(
                TextBoxFrame(editingSticky.x, editingSticky.y, editingSticky.width, editingSticky.height, editingSticky.rotationDeg),
                worldPoint,
                marginUnits = 24f,
            )
            if (!hitEditing) {
                commitEditingStickyNote()
            }
            return true
        }
        val editing = _chromeState.value.editingTextBox
        if (editing != null) {
            if (!TextBoxGeometry.hitTestWorld(editing.toTextBoxFrame(), worldPoint, marginUnits = 28f)) {
                commitEditingTextBox()
            }
            return true
        }
        if (_chromeState.value.activeTool == ActiveTool.TEXT) {
            onTextToolTapWorld(worldPoint)
            return true
        }
        if (_chromeState.value.hasSelection) {
            return false
        }
        return selectStickyNoteAt(worldPoint) || selectImageAt(worldPoint) || selectTextBoxAt(worldPoint)
    }

    fun onTextToolTapWorld(worldPoint: Point2D) {
        val page = activePage ?: return
        val wasEditing = _chromeState.value.editingTextBox
        if (wasEditing != null) {
            if (TextBoxGeometry.hitTestWorld(wasEditing.toTextBoxFrame(), worldPoint, marginUnits = 28f)) {
                return
            }
            commitEditingTextBox()
            val hitOther = findTextBoxAt(worldPoint)
            if (hitOther != null) {
                startEditingTextBox(hitOther.id)
            }
            return
        }

        val hitExisting = findTextBoxAt(worldPoint)
        if (hitExisting != null) {
            startEditingTextBox(hitExisting.id)
            return
        }

        clearSelection()
        val state = _chromeState.value
        val rawColor = state.activePenSlot?.colorArgb
            ?: state.penSlots.firstOrNull()?.colorArgb
            ?: ArchNoteInkPalette.INK_BLACK
        val trueColor = if (rawColor == ArchNoteInkPalette.HIGHLIGHT_LEMON) ArchNoteInkPalette.INK_BLACK else rawColor
        val boxW = TextBoxDefaults.DEFAULT_WIDTH_UNITS.coerceAtMost((page.logicalWidthUnits - 80f).coerceAtLeast(220f))
        val fontSize = TextBoxDefaults.DEFAULT_FONT_SIZE_UNITS
        val boxH = TextBoxDefaults.DEFAULT_HEIGHT_UNITS
        val bx = (worldPoint.x - 40f).coerceIn(40f, (page.logicalWidthUnits - boxW - 40f).coerceAtLeast(40f))
        val by = (worldPoint.y - fontSize * 0.7f).coerceIn(40f, (page.logicalHeightUnits - boxH - 40f).coerceAtLeast(40f))
        val now = clock.nowMillis()
        val z = nextZIndex++
        val newBox = rebuildTextBox(
            box = TextBox(
                id = UuidV7.next(now + z),
                zIndex = z,
                bounds = ImmutableBox.fromTwoPoints(ImmutableVec(bx, by), ImmutableVec(bx + boxW, by + boxH)),
                x = bx,
                y = by,
                width = boxW,
                height = boxH,
                rotationDeg = 0f,
                text = "",
                fontKey = TextBoxFontStyle.DEFAULT_FAMILY,
                fontSizeUnits = fontSize,
                trueColorArgb = trueColor,
                alignment = TextBoxAlignment.AUTO,
                directionMode = TextBoxDirectionMode.AUTO,
                updatedAt = now,
            ),
            frame = TextBoxFrame(bx, by, boxW, boxH, 0f),
            now = now,
        )
        textEditBefore = history.current
        editingTextBoxIsNew = true
        val newSession = TextBoxEditorReducer.fromTextBox(newBox, isNew = true)
        _pageRenderState.update { it.copy(editingTextBoxId = newBox.id) }
        _chromeState.update { it.copy(editingTextBox = newBox, editingTextSession = newSession) }
    }

    fun startEditingTextBox(textBoxId: String) {
        val existing = history.current.textBoxes.firstOrNull { it.id == textBoxId } ?: return
        if (_chromeState.value.editingTextBox?.id == textBoxId) return
        if (_chromeState.value.editingTextBox != null) {
            commitEditingTextBox()
        }
        clearSelection()
        textEditBefore = history.current
        editingTextBoxIsNew = false
        val session = TextBoxEditorReducer.fromTextBox(existing, isNew = false)
        _pageRenderState.update { it.copy(editingTextBoxId = existing.id) }
        _chromeState.update { it.copy(editingTextBox = existing, editingTextSession = session) }
    }

    fun onEditingTextFieldValueChange(nextValue: TextFieldValue) {
        val session = _chromeState.value.editingTextSession ?: return
        val currentBox = _chromeState.value.editingTextBox ?: return
        val textChanged = nextValue.text != session.text
        val now = if (textChanged) clock.nowMillis() else session.updatedAt
        val measuredH = if (textChanged) {
            TextBoxCanvasRenderer.measureHeightUnits(
                text = nextValue.text,
                boxWidthUnits = session.width,
                fontKey = session.fontKey,
                fontSizeUnits = session.fontSizeUnits,
                alignment = session.alignment,
                directionMode = session.directionMode,
            ).coerceAtLeast(TextBoxDefaults.DEFAULT_HEIGHT_UNITS)
        } else {
            null
        }
        val nextSession = TextBoxEditorReducer.onFieldValueChange(
            state = session,
            nextValue = nextValue,
            measuredHeightUnits = measuredH,
            nowMs = now,
        )
        val updatedBox = if (textChanged || measuredH != null) {
            rebuildTextBox(
                box = currentBox.copy(text = nextSession.text),
                frame = currentBox.toTextBoxFrame().copy(height = nextSession.height),
                now = now,
            )
        } else {
            currentBox
        }
        _chromeState.update {
            it.copy(
                editingTextBox = updatedBox,
                editingTextSession = nextSession,
            )
        }
    }

    fun updateEditingText(newText: String) {
        val session = _chromeState.value.editingTextSession ?: return
        val selEnd = newText.length
        onEditingTextFieldValueChange(
            session.fieldValue.copy(
                text = newText,
                selection = androidx.compose.ui.text.TextRange(selEnd),
            ),
        )
    }

    fun dragEditingTextBoxBy(dxWorld: Float, dyWorld: Float) {
        val current = _chromeState.value.editingTextBox ?: return
        val session = _chromeState.value.editingTextSession ?: return
        val page = activePage
        val clamped = if (page != null) {
            com.archnote.core.sketch.StickyNoteGeometry.clampFrameToPage(
                x = current.x + dxWorld,
                y = current.y + dyWorld,
                width = current.width,
                height = current.height,
                pageWidthUnits = page.logicalWidthUnits,
                pageHeightUnits = page.logicalHeightUnits,
            )
        } else {
            Point2D(current.x + dxWorld, current.y + dyWorld)
        }
        val updated = rebuildTextBox(
            box = current,
            frame = current.toTextBoxFrame().copy(x = clamped.x, y = clamped.y),
            now = clock.nowMillis(),
        )
        _chromeState.update {
            it.copy(
                editingTextBox = updated,
                editingTextSession = session.copy(x = clamped.x, y = clamped.y),
            )
        }
    }

    fun updateEditingTextHeight(heightUnits: Float) {
        val current = _chromeState.value.editingTextBox ?: return
        val session = _chromeState.value.editingTextSession ?: return
        val clamped = heightUnits.coerceIn(TextBoxDefaults.DEFAULT_HEIGHT_UNITS, 2800f)
        if (kotlin.math.abs(clamped - current.height) < 4f) return
        val updated = rebuildTextBox(
            box = current,
            frame = current.toTextBoxFrame().copy(height = clamped),
            now = current.updatedAt,
        )
        _chromeState.update {
            it.copy(
                editingTextBox = updated,
                editingTextSession = session.copy(height = clamped),
            )
        }
    }

    fun updateEditingTextStyle(
        fontSizeUnits: Float? = null,
        colorArgb: Int? = null,
        bold: Boolean? = null,
        italic: Boolean? = null,
        alignment: TextBoxAlignment? = null,
        directionMode: TextBoxDirectionMode? = null,
        toggleBullets: Boolean = false,
    ) {
        val current = _chromeState.value.editingTextBox ?: return
        val session = _chromeState.value.editingTextSession ?: TextBoxEditorReducer.fromTextBox(current, editingTextBoxIsNew)
        val preview = TextBoxEditorReducer.updateStyle(
            state = session,
            fontSizeUnits = fontSizeUnits,
            colorArgb = colorArgb,
            bold = bold,
            italic = italic,
            alignment = alignment,
            directionMode = directionMode,
            toggleBullets = toggleBullets,
            nowMs = clock.nowMillis(),
        )
        val nextH = TextBoxCanvasRenderer.measureHeightUnits(
            text = preview.text,
            boxWidthUnits = preview.width,
            fontKey = preview.fontKey,
            fontSizeUnits = preview.fontSizeUnits,
            alignment = preview.alignment,
            directionMode = preview.directionMode,
        ).coerceAtLeast(TextBoxDefaults.DEFAULT_HEIGHT_UNITS)
        val nextSession = preview.copy(height = nextH)
        val updated = rebuildTextBox(
            box = current.copy(
                text = nextSession.text,
                fontKey = nextSession.fontKey,
                fontSizeUnits = nextSession.fontSizeUnits,
                trueColorArgb = nextSession.trueColorArgb,
                alignment = nextSession.alignment,
                directionMode = nextSession.directionMode,
            ),
            frame = current.toTextBoxFrame().copy(height = nextH),
            now = nextSession.updatedAt,
        )
        _chromeState.update {
            it.copy(
                editingTextBox = updated,
                editingTextSession = nextSession,
            )
        }
    }

    fun commitEditingTextBox() {
        val draft = _chromeState.value.editingTextBox ?: return
        val session = _chromeState.value.editingTextSession
        val before = textEditBefore ?: history.current
        val isNew = editingTextBoxIsNew
        textEditBefore = null
        editingTextBoxIsNew = false
        autoMathJob?.cancel()
        clearMathPreview()
        _chromeState.update { it.copy(editingTextBox = null, editingTextSession = null, mathSuggestion = null) }
        _pageRenderState.update { it.copy(editingTextBoxId = null) }

        val page = activePage ?: return
        val measuredH = TextBoxCanvasRenderer.measureHeightUnits(
            text = draft.text,
            boxWidthUnits = draft.width,
            fontKey = draft.fontKey,
            fontSizeUnits = draft.fontSizeUnits,
            alignment = draft.alignment,
            directionMode = draft.directionMode,
        ).coerceAtLeast(TextBoxDefaults.DEFAULT_HEIGHT_UNITS)
        val finalized = rebuildTextBox(
            box = draft,
            frame = draft.toTextBoxFrame().copy(height = measuredH),
            now = clock.nowMillis(),
        )

        val isBlank = session?.let { TextBoxEditorReducer.shouldDiscardBlankOnExplicitCommit(it) }
            ?: finalized.text.isBlank()
        if (isBlank) {
            if (isNew) {
                return
            } else {
                val after = before.copy(
                    textBoxes = before.textBoxes.filterNot { it.id == finalized.id }.toPersistentList(),
                )
                commitMutation(page.id, before, after)
                return
            }
        }

        val existingIdx = before.textBoxes.indexOfFirst { it.id == finalized.id }
        val afterList = if (existingIdx >= 0) {
            before.textBoxes.set(existingIdx, finalized)
        } else {
            before.textBoxes.add(finalized)
        }
        val after = before.copy(textBoxes = afterList)
        if (after != before) {
            commitMutation(page.id, before, after)
        }
    }

    private fun findTextBoxAt(worldPoint: Point2D): TextBox? =
        history.current.textBoxes
            .sortedByDescending { it.zIndex }
            .firstOrNull { tb ->
                TextBoxGeometry.hitTestWorld(tb.toTextBoxFrame(), worldPoint, marginUnits = 16f)
            }

    private fun selectTextBoxAt(worldPoint: Point2D): Boolean {
        val hit = findTextBoxAt(worldPoint) ?: return false
        selectSingleTextBoxState(hit, history.current)
        return true
    }

    private fun selectSingleTextBoxState(box: TextBox, content: PageContent) {
        val ids = persistentSetOf(box.id)
        val info = textBoxUiInfo(box)
        val summary = selectionSummaryFor(content, ids)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(box.bounds.xMin, box.bounds.yMin, box.bounds.xMax, box.bounds.yMax),
                shapeHandlesWorld = textBoxWidthHandles(box),
                handleItemsWorld = textBoxHandleItems(box),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = true,
                rotationHandleWorld = textBoxRotationHandle(box),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = null,
                selectedImageInfo = null,
                selectedTextBoxInfo = info,
                selectionSummary = summary,
                isEditingDimensionLabel = false,
            )
        }
    }

    private fun selectImageAt(worldPoint: Point2D): Boolean {
        val content = history.current
        // Topmost image first (highest zIndex)
        val hit = content.images
            .sortedByDescending { it.zIndex }
            .firstOrNull { img ->
                ImageGeometry.hitTestWorld(
                    frame = img.toImageFrame(),
                    worldPoint = worldPoint,
                    marginUnits = 16f,
                )
            } ?: return false
        selectSingleImageState(hit, content)
        return true
    }

    private fun selectSingleImageState(image: PlacedImage, content: PageContent) {
        val ids = persistentSetOf(image.id)
        val info = imageUiInfo(image, content)
        val summary = selectionSummaryFor(content, ids)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(image.bounds.xMin, image.bounds.yMin, image.bounds.xMax, image.bounds.yMax),
                shapeHandlesWorld = imageCornerHandles(image),
                handleItemsWorld = imageHandleItems(image),
                isSingleStampSelected = false,
                isSingleImageSelected = true,
                isSingleTextBoxSelected = false,
                rotationHandleWorld = imageRotationHandle(image),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = null,
                selectedImageInfo = info,
                selectedTextBoxInfo = null,
                selectionSummary = summary,
                isEditingDimensionLabel = false,
            )
        }
    }

    fun duplicateSelectedImage() {
        val page = activePage ?: return
        val image = singleSelectedImage() ?: return
        val before = history.current
        val now = clock.nowMillis()
        val z = nextZIndex++
        val offset = 70f
        val nx = (image.x + offset).coerceIn(20f, (page.widthUnits - image.width - 20f).coerceAtLeast(20f))
        val ny = (image.y + offset).coerceIn(20f, (page.heightUnits - image.height - 20f).coerceAtLeast(20f))
        val clone = rebuildImage(
            image = image.copy(id = UuidV7.next(now + z), zIndex = z),
            frame = ImageFrame(nx, ny, image.width, image.height, image.rotationDeg),
            now = now,
        )
        val after = before.copy(images = before.images.add(clone))
        selectSingleImageState(clone, after)
        commitMutation(page.id, before, after)
    }

    fun sendSelectedImageToBack() {
        val page = activePage ?: return
        val image = singleSelectedImage() ?: return
        val before = history.current
        val minZ = minOf(
            before.strokes.minOfOrNull { it.zIndex } ?: 0L,
            before.shapes.minOfOrNull { it.zIndex } ?: 0L,
            before.stamps.minOfOrNull { it.zIndex } ?: 0L,
            before.images.minOfOrNull { it.zIndex } ?: 0L,
        )
        val targetZ = minOf(0L, minZ) - 1L
        val updated = image.copy(zIndex = targetZ, updatedAt = clock.nowMillis())
        val after = before.copy(images = before.images.map { if (it.id == updated.id) updated else it }.toPersistentList())
        _chromeState.update { it.copy(selectedImageInfo = imageUiInfo(updated, after)) }
        commitMutation(page.id, before, after)
    }

    fun bringSelectedImageToFront() {
        val page = activePage ?: return
        val image = singleSelectedImage() ?: return
        val before = history.current
        val targetZ = nextZIndex++
        val updated = image.copy(zIndex = targetZ, updatedAt = clock.nowMillis())
        val after = before.copy(images = before.images.map { if (it.id == updated.id) updated else it }.toPersistentList())
        _chromeState.update { it.copy(selectedImageInfo = imageUiInfo(updated, after)) }
        commitMutation(page.id, before, after)
    }

    fun startCropSelectedImage() {
        val image = singleSelectedImage() ?: return
        _chromeState.update { it.copy(croppingImage = image) }
    }

    fun cancelCropImage() {
        _chromeState.update { it.copy(croppingImage = null) }
    }

    fun applyImageCrop(newCrop: ImageCrop) {
        val page = activePage ?: return
        val cropping = _chromeState.value.croppingImage ?: return
        val before = history.current
        val current = before.images.firstOrNull { it.id == cropping.id } ?: return
        val cachedBmp = imageBitmapCache.getCached(current.mediaSha256)
        val (newFrame, resolvedCrop) = ImageGeometry.applyCropAdjustingFrame(
            frame = current.toImageFrame(),
            oldCrop = current.crop,
            newCrop = newCrop,
            naturalBitmapWidthPx = cachedBmp?.width,
            naturalBitmapHeightPx = cachedBmp?.height,
        )
        val updated = rebuildImage(
            image = current,
            frame = newFrame,
            crop = resolvedCrop,
            now = clock.nowMillis(),
        )
        val after = before.copy(images = before.images.map { if (it.id == updated.id) updated else it }.toPersistentList())
        _chromeState.update { it.copy(croppingImage = null) }
        selectSingleImageState(updated, after)
        commitMutation(page.id, before, after)
    }

    fun placeStamp(kind: StampKind, viewportCenterWorld: Point2D) {
        val page = activePage ?: return
        val state = _chromeState.value
        val slot = state.activePenSlot ?: state.penSlots.firstOrNull()
        val brushKind = slot?.brushKind ?: BrushKind.FINELINER
        val colorArgb = slot?.colorArgb ?: ArchNoteInkPalette.INK_BLACK
        val sizeUnits = slot?.sizeUnits ?: DinFinelinerWidths.DEFAULT_UNITS
        val params = StampLibrary.defaultParamsFor(
            kind = kind,
            brushKind = brushKind,
            sizeUnits = sizeUnits,
        )

        val pageW = page.logicalWidthUnits
        val pageH = page.logicalHeightUnits
        val anchor = Point2D(
            viewportCenterWorld.x.coerceIn(120f, (pageW - 120f).coerceAtLeast(120f)),
            viewportCenterWorld.y.coerceIn(120f, (pageH - 120f).coerceAtLeast(120f)),
        )
        val now = clock.nowMillis()
        val z = nextZIndex++
        val polylines = StampLibrary.worldPolylines(
            kind = kind,
            anchor = anchor,
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
        )
        val strokes = GeometryStrokeFactory.createStampStrokes(
            polylines = polylines,
            brushKind = params.brushKind,
            lineStyle = params.lineStyle,
            trueColorArgb = colorArgb,
            baseSizeUnits = params.sizeUnits,
            brushRegistry = brushRegistry,
        )
        val stamp = EngineeringStamp(
            id = UuidV7.next(now + z),
            zIndex = z,
            bounds = GeometryStrokeFactory.unionBounds(
                strokes,
                ImmutableBox.fromCenterAndDimensions(ImmutableVec(anchor.x, anchor.y), 120f, 120f),
            ),
            kind = kind,
            anchor = anchor,
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
            trueColorArgb = colorArgb,
            render = strokes,
            updatedAt = now,
        )
        val previous = history.current
        val after = previous.copy(stamps = previous.stamps.add(stamp))

        // Select the newly placed stamp immediately and switch to Lasso so user can position/scale/rotate it.
        val ids = persistentSetOf(stamp.id)
        lastToolByMode[state.workspaceMode] = ActiveTool.LASSO
        val selInfo = stampUiInfo(stamp)
        val summary = selectionSummaryFor(after, ids)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(stamp.bounds.xMin, stamp.bounds.yMin, stamp.bounds.xMax, stamp.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(stamp),
                handleItemsWorld = stampHandleItems(stamp),
                isSingleStampSelected = true,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                rotationHandleWorld = stampRotationHandle(stamp),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                activeTool = ActiveTool.LASSO,
                hasSelection = true,
                selectedStampInfo = selInfo,
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectionSummary = summary,
                isEditingDimensionLabel = false,
            )
        }
        commitMutation(page.id, previous, after)
    }

    /**
     * Hold-to-snap commit: the freehand wet stroke is discarded and an editable [VectorShape] is
     * stored instead (single history step). Returns the display stroke for the wet->dry handoff.
     */
    fun onShapeSnapped(recognized: RecognizedShape): Stroke? = runCatching {
        val page = activePage ?: return@runCatching null
        if (!ShapeGeometry.isValidPointCount(recognized.kind, recognized.points.size) ||
            recognized.points.any { !it.x.isFinite() || !it.y.isFinite() }
        ) {
            return@runCatching null
        }
        val safeArrowHead = recognized.arrowHeadUnits?.takeIf { it.isFinite() && it > 0f }
        val poly = ShapeGeometry.polyline(recognized.kind, recognized.points, safeArrowHead)
        if (poly.isEmpty()) return@runCatching null
        val state = _chromeState.value
        val slot = state.activePenSlot ?: state.penSlots.firstOrNull() ?: return@runCatching null
        val now = clock.nowMillis()
        val z = nextZIndex++
        val lineStyle = slot.effectiveLineStyle()
        val brush = brushRegistry.createBrush(slot.brushKind, lineStyle, slot.colorArgb, slot.sizeUnits).second
        val render = GeometryStrokeFactory.createPolylineStroke(poly, brush)
        val fillArgb = if (state.shapeFillEnabled && ShapeGeometry.isClosed(recognized.kind)) {
            ShapeToolEngine.computeFillArgb(slot.colorArgb)
        } else {
            null
        }
        val shape = VectorShape(
            id = UuidV7.next(now + z),
            zIndex = z,
            bounds = strokeBox(render, ImmutableBox.fromCenterAndDimensions(ImmutableVec(0f, 0f), 1f, 1f)),
            kind = recognized.kind,
            controlPoints = recognized.points,
            rotationDeg = ShapeGeometry.rotationDeg(recognized.kind, recognized.points),
            brushKind = slot.brushKind,
            trueColorArgb = slot.colorArgb,
            sizeUnits = slot.sizeUnits,
            lineStyle = lineStyle,
            fillArgb = fillArgb,
            arrowHeadUnits = safeArrowHead,
            render = render,
            updatedAt = now,
        )
        val previous = history.current
        commitMutation(page.id, previous, previous.copy(shapes = previous.shapes.add(shape)))
        displayInkMapper.mapStroke(
            strokeId = shape.id,
            stroke = render,
            trueColorArgb = shape.trueColorArgb,
            paper = state.effectivePaper,
            layer = InkLayer.INK,
        )
    }.getOrNull()

    // --- Geometry-based Stroke Eraser ---

    fun onEraseStart(worldPoint: Point2D) {
        eraserEngine.start(worldPoint)
        eraseBeforeDrag = history.current
        erasedIdsInDrag.clear()
        onEraseMove(worldPoint)
    }

    fun onEraseMove(worldPoint: Point2D) {
        val base = eraseBeforeDrag ?: return
        val radius = _chromeState.value.eraserSize.radiusUnits
        val sweep = eraserEngine.sweptQueryBounds(worldPoint, radius)
        val candidateIds = spatialIndex.query(
            minX = sweep.left,
            minY = sweep.top,
            maxX = sweep.right,
            maxY = sweep.bottom,
        )

        val remainingCandidates = if (candidateIds.isEmpty()) {
            emptyList()
        } else {
            base.strokes
                .filter { it.id in candidateIds && it.id !in erasedIdsInDrag }
                .map { it.id to it.stroke } +
                base.shapes
                    .filter { it.id in candidateIds && it.id !in erasedIdsInDrag }
                    .map { it.id to it.render } +
                base.stamps
                    .filter { it.id in candidateIds && it.id !in erasedIdsInDrag }
                    .flatMap { s -> s.render.map { s.id to it } }
        }

        // Always invoke hitTestWorld even when remainingCandidates is empty so previousPoint advances
        val newlyHit = eraserEngine.hitTestWorld(worldPoint, radius, remainingCandidates)
        if (newlyHit.isNotEmpty()) {
            erasedIdsInDrag.addAll(newlyHit)
            // Synchronous zero-lag in-memory removal on the exact pointer move frame;
            // Undo stack & debounced Room persistence commit atomically on onEraseEnd().
            _pageRenderState.update { current ->
                current.copy(
                    strokes = current.strokes
                        .filterNot { it.id in newlyHit }
                        .toImmutableList(),
                )
            }
        }
    }

    fun onEraseEnd() {
        eraserEngine.end()
        val before = eraseBeforeDrag
        eraseBeforeDrag = null
        val page = activePage ?: return
        if (before != null && erasedIdsInDrag.isNotEmpty()) {
            val removedIds = erasedIdsInDrag.toSet()
            autoMathJob?.cancel()
            clearMathPreview()
            _chromeState.update { it.copy(mathSuggestion = null) }
            val after = before.copy(
                strokes = before.strokes.filterNot { it.id in removedIds }.toPersistentList(),
                shapes = before.shapes.filterNot { it.id in removedIds }.toPersistentList(),
                stamps = before.stamps.filterNot { it.id in removedIds }.toPersistentList(),
            )
            erasedIdsInDrag.clear()
            commitMutation(page.id, before, after)
            handleRemovedStrokesForMathLinks(page.id, removedIds)
        } else {
            erasedIdsInDrag.clear()
        }
    }

    // --- Lasso Selection (strokes + shapes + engineering stamps: move, scale, rotate, recolor, delete) ---

    private enum class StampTransformMode {
        NONE,
        SCALE,
        ROTATE,
        PARAMETRIC_HANDLE,
    }

    private enum class ImageTransformMode {
        NONE,
        RESIZE_CORNER,
        ROTATE,
    }

    private enum class TextBoxTransformMode {
        NONE,
        RESIZE_WIDTH,
        ROTATE,
    }

    private enum class StickyNoteTransformMode {
        NONE,
        RESIZE_CORNER,
    }

    private var activeHandleIndex = -1
    private var handleDragBase: VectorShape? = null
    private var liveShape: VectorShape? = null
    private var stampTransformMode = StampTransformMode.NONE
    private var stampParamHandleIndex = -1
    private var stampDragBase: EngineeringStamp? = null
    private var liveStamp: EngineeringStamp? = null
    private var stampScaleBaseDist = 1f
    private var stampRotateStartAngleDeg = 0f
    private var imageTransformMode = ImageTransformMode.NONE
    private var imageCornerIndex = -1
    private var imageDragBase: PlacedImage? = null
    private var liveImage: PlacedImage? = null
    private var imageRotateStartAngleDeg = 0f
    private var textBoxTransformMode = TextBoxTransformMode.NONE
    private var textBoxHandleIndex = -1
    private var textBoxDragBase: TextBox? = null
    private var liveTextBox: TextBox? = null
    private var textBoxRotateStartAngleDeg = 0f
    private var stickyNoteTransformMode = StickyNoteTransformMode.NONE
    private var stickyNoteCornerIndex = -1
    private var stickyNoteDragBase: StickyNoteElement? = null
    private var liveStickyNote: StickyNoteElement? = null
    private var lassoHitRadiusWorld = 60f

    private fun singleSelectedShape(): VectorShape? {
        val ids = _pageRenderState.value.selectedStrokeIds
        if (ids.size != 1) return null
        val id = ids.first()
        return history.current.shapes.firstOrNull { it.id == id }
    }

    private fun singleSelectedStamp(): EngineeringStamp? {
        val ids = _pageRenderState.value.selectedStrokeIds
        if (ids.size != 1) return null
        val id = ids.first()
        return history.current.stamps.firstOrNull { it.id == id }
    }

    private fun singleSelectedImage(): PlacedImage? {
        val ids = _pageRenderState.value.selectedStrokeIds
        if (ids.size != 1) return null
        val id = ids.first()
        return history.current.images.firstOrNull { it.id == id }
    }

    private fun singleSelectedTextBox(): TextBox? {
        val ids = _pageRenderState.value.selectedStrokeIds
        if (ids.size != 1) return null
        val id = ids.first()
        return history.current.textBoxes.firstOrNull { it.id == id }
    }

    private fun singleSelectedStickyNote(): StickyNoteElement? {
        val ids = _pageRenderState.value.selectedStrokeIds
        if (ids.size != 1) return null
        val id = ids.first()
        return history.current.stickyNotes.firstOrNull { it.id == id }
    }

    private fun selectedStickyNoteInfoFor(content: PageContent, ids: Set<String>): SelectedStickyNoteUiInfo? {
        if (ids.size != 1) return null
        val id = ids.first()
        val sn = content.stickyNotes.firstOrNull { it.id == id } ?: return null
        return SelectedStickyNoteUiInfo(noteId = sn.id, text = sn.text, color = sn.color)
    }

    private fun stickyNoteCornerHandles(note: StickyNoteElement): ImmutableList<Point2D> =
        com.archnote.core.sketch.StickyNoteGeometry.cornerHandles(note.x, note.y, note.width, note.height).toImmutableList()

    private fun stickyNoteHandleItems(note: StickyNoteElement): ImmutableList<RenderHandleItem> =
        com.archnote.core.sketch.StickyNoteGeometry.cornerHandles(note.x, note.y, note.width, note.height)
            .map { RenderHandleItem(it, HandleVisualKind.CORNER) }
            .toImmutableList()

    private fun StickyNoteElement.toRenderItem(): RenderStickyNoteItem = RenderStickyNoteItem(
        id = id,
        zIndex = zIndex,
        x = x,
        y = y,
        width = width,
        height = height,
        rotationDeg = rotationDeg,
        text = text,
        color = color,
        fontSizeUnits = fontSizeUnits,
        minX = bounds.xMin,
        minY = bounds.yMin,
        maxX = bounds.xMax,
        maxY = bounds.yMax,
    )

    private fun TextBox.toTextBoxFrame(): TextBoxFrame =
        TextBoxFrame(x = x, y = y, width = width, height = height, rotationDeg = rotationDeg)

    private fun TextBox.toRenderItem(paper: PaperType): RenderTextBoxItem = RenderTextBoxItem(
        id = id,
        zIndex = zIndex,
        x = x,
        y = y,
        width = width,
        height = height,
        rotationDeg = rotationDeg,
        text = text,
        fontKey = fontKey,
        fontSizeUnits = fontSizeUnits,
        displayColorArgb = displayInkMapper.mapColor(trueColorArgb, paper, InkLayer.INK),
        alignment = alignment,
        directionMode = directionMode,
        minX = bounds.xMin,
        minY = bounds.yMin,
        maxX = bounds.xMax,
        maxY = bounds.yMax,
    )

    private fun textBoxUiInfo(box: TextBox): SelectedTextBoxUiInfo = SelectedTextBoxUiInfo(
        textBoxId = box.id,
        text = box.text,
        rotationDeg = box.rotationDeg,
    )

    private fun selectedTextBoxInfoFor(content: PageContent, ids: Set<String>): SelectedTextBoxUiInfo? {
        if (ids.size != 1) return null
        val id = ids.first()
        val tb = content.textBoxes.firstOrNull { it.id == id } ?: return null
        return textBoxUiInfo(tb)
    }

    private fun selectionSummaryFor(content: PageContent, ids: Set<String>): SelectionSummaryUiInfo? {
        if (ids.isEmpty()) return null
        val sCount = content.strokes.count { it.id in ids }
        val hasInk = content.strokes.any { it.id in ids && it.layer == InkLayer.INK }
        val shCount = content.shapes.count { it.id in ids }
        val stCount = content.stamps.count { it.id in ids }
        val imCount = content.images.count { it.id in ids }
        val tbMatched = content.textBoxes.filter { it.id in ids }
        val total = sCount + shCount + stCount + imCount + tbMatched.size
        if (total == 0) return null
        val singleText = if (total == 1 && tbMatched.size == 1) tbMatched.first().text else null
        return SelectionSummaryUiInfo(
            totalCount = total,
            hasColorableObjects = (sCount + shCount + stCount + tbMatched.size) > 0,
            singleTextBoxText = singleText,
            hasInkStrokes = hasInk,
        )
    }

    private fun textBoxWidthHandles(box: TextBox): ImmutableList<Point2D> =
        TextBoxGeometry.widthResizeHandles(box.toTextBoxFrame()).toImmutableList()

    private fun textBoxHandleItems(box: TextBox): ImmutableList<RenderHandleItem> =
        textBoxWidthHandles(box).map { RenderHandleItem(it, HandleVisualKind.ENDPOINT) }.toImmutableList()

    private fun textBoxRotationHandle(box: TextBox): Point2D {
        val b = TextBoxGeometry.worldBounds(box.toTextBoxFrame())
        return Point2D((b.left + b.right) * 0.5f, b.top - 80f)
    }

    private fun PlacedImage.toImageFrame(): ImageFrame =
        ImageFrame(x = x, y = y, width = width, height = height, rotationDeg = rotationDeg)

    private fun PlacedImage.toRenderItem(): RenderImageItem = RenderImageItem(
        id = id,
        zIndex = zIndex,
        mediaSha256 = mediaSha256,
        filePath = filePath,
        x = x,
        y = y,
        width = width,
        height = height,
        rotationDeg = rotationDeg,
        crop = crop,
        minX = bounds.xMin,
        minY = bounds.yMin,
        maxX = bounds.xMax,
        maxY = bounds.yMax,
    )

    private fun imageUiInfo(image: PlacedImage, content: PageContent): SelectedImageUiInfo {
        val allZ = content.strokes.map { it.zIndex } +
            content.shapes.map { it.zIndex } +
            content.stamps.map { it.zIndex } +
            content.images.map { it.zIndex } +
            content.textBoxes.map { it.zIndex }
        val minZ = allZ.minOrNull() ?: image.zIndex
        val maxZ = allZ.maxOrNull() ?: image.zIndex
        return SelectedImageUiInfo(
            imageId = image.id,
            isAtBack = image.zIndex <= minZ,
            isAtFront = image.zIndex >= maxZ,
            hasCrop = !image.crop.isFullImage,
        )
    }

    private fun selectedImageInfoFor(content: PageContent, ids: Set<String>): SelectedImageUiInfo? {
        if (ids.size != 1) return null
        val id = ids.first()
        val img = content.images.firstOrNull { it.id == id } ?: return null
        return imageUiInfo(img, content)
    }

    private fun imageCornerHandles(image: PlacedImage): ImmutableList<Point2D> =
        ImageGeometry.cornersWorld(image.toImageFrame()).toImmutableList()

    private fun imageHandleItems(image: PlacedImage): ImmutableList<RenderHandleItem> =
        imageCornerHandles(image).map { RenderHandleItem(it, HandleVisualKind.ENDPOINT) }.toImmutableList()

    private fun imageRotationHandle(image: PlacedImage): Point2D =
        ImageGeometry.rotationHandleWorld(image.toImageFrame(), 80f)

    private fun stampUiInfo(stamp: EngineeringStamp): SelectedStampUiInfo = SelectedStampUiInfo(
        stampId = stamp.id,
        kind = stamp.kind,
        clockwise = stamp.params.clockwise xor stamp.mirrored,
        showTicks = stamp.params.showTicks,
        labelText = stamp.params.label ?: "",
    )

    private fun selectedStampInfoFor(content: PageContent, ids: Set<String>): SelectedStampUiInfo? {
        if (ids.size != 1) return null
        val id = ids.first()
        val stamp = content.stamps.firstOrNull { it.id == id } ?: return null
        return stampUiInfo(stamp)
    }

    private fun StampTransformState.toDomainStamp(
        base: EngineeringStamp,
        now: Long,
    ): EngineeringStamp = rebuildStamp(
        stamp = base,
        anchor = anchor,
        rotationDeg = rotationDeg,
        scale = scale,
        mirrored = mirrored,
        params = params,
        now = now,
    )

    private fun EngineeringStamp.toTransformState(): StampTransformState = StampTransformState(
        kind = kind,
        anchor = anchor,
        rotationDeg = rotationDeg,
        scale = scale,
        mirrored = mirrored,
        params = params,
    )

    private fun stampHandleItems(stamp: EngineeringStamp): ImmutableList<RenderHandleItem> =
        StampLibrary.handles(stamp.toTransformState()).map { h ->
            val kind = when (h.kind) {
                StampHandleKind.ENDPOINT_START, StampHandleKind.ENDPOINT_END, StampHandleKind.AXIS_X, StampHandleKind.AXIS_Y ->
                    HandleVisualKind.ENDPOINT
                StampHandleKind.HEIGHT, StampHandleKind.ORIGIN, StampHandleKind.RADIUS ->
                    HandleVisualKind.PARAMETRIC
                StampHandleKind.SCALE_CORNER ->
                    HandleVisualKind.CORNER
            }
            RenderHandleItem(h.position, kind)
        }.toImmutableList()

    private fun stampScaleHandles(stamp: EngineeringStamp): ImmutableList<Point2D> =
        StampLibrary.handles(stamp.toTransformState()).map { it.position }.toImmutableList()

    private fun stampRotationHandle(stamp: EngineeringStamp): Point2D {
        val b = stamp.bounds
        return Point2D((b.xMin + b.xMax) * 0.5f, b.yMin - 80f)
    }

    private fun handleItemsFor(content: PageContent, ids: Set<String>): ImmutableList<RenderHandleItem> {
        if (ids.size != 1) return persistentListOf()
        val id = ids.first()
        content.shapes.firstOrNull { it.id == id }?.let { shape ->
            return ShapeEditor.handles(ShapeState(shape.kind, shape.controlPoints))
                .map { RenderHandleItem(it, HandleVisualKind.ENDPOINT) }
                .toImmutableList()
        }
        content.stamps.firstOrNull { it.id == id }?.let { stamp ->
            return stampHandleItems(stamp)
        }
        content.images.firstOrNull { it.id == id }?.let { image ->
            return imageHandleItems(image)
        }
        content.textBoxes.firstOrNull { it.id == id }?.let { tb ->
            return textBoxHandleItems(tb)
        }
        content.stickyNotes.firstOrNull { it.id == id }?.let { sn ->
            return stickyNoteHandleItems(sn)
        }
        return persistentListOf()
    }

    private fun handlesFor(content: PageContent, ids: Set<String>): ImmutableList<Point2D> {
        if (ids.size != 1) return persistentListOf()
        val id = ids.first()
        content.shapes.firstOrNull { it.id == id }?.let { shape ->
            return ShapeEditor.handles(ShapeState(shape.kind, shape.controlPoints)).toImmutableList()
        }
        content.stamps.firstOrNull { it.id == id }?.let { stamp ->
            return stampScaleHandles(stamp)
        }
        content.images.firstOrNull { it.id == id }?.let { image ->
            return imageCornerHandles(image)
        }
        content.textBoxes.firstOrNull { it.id == id }?.let { tb ->
            return textBoxWidthHandles(tb)
        }
        content.stickyNotes.firstOrNull { it.id == id }?.let { sn ->
            return stickyNoteCornerHandles(sn)
        }
        return persistentListOf()
    }

    private fun rotationHandleFor(content: PageContent, ids: Set<String>): Point2D? {
        if (ids.size != 1) return null
        val id = ids.first()
        content.stamps.firstOrNull { it.id == id }?.let { return stampRotationHandle(it) }
        content.images.firstOrNull { it.id == id }?.let { return imageRotationHandle(it) }
        content.textBoxes.firstOrNull { it.id == id }?.let { return textBoxRotationHandle(it) }
        return null
    }

    // --- External Selection Handles (Side Move Grip, Rotation Handle, Parametric Handles, accessible regardless of tool) ---

    fun onExternalMoveHandleDown(worldPoint: Point2D) {
        if (_pageRenderState.value.selectedStrokeIds.isEmpty()) return
        isDraggingSelection = true
        lassoDragStartWorld = worldPoint
        _pageRenderState.update { it.copy(lassoDragOffsetWorld = Point2D(0f, 0f)) }
    }

    fun onExternalMoveHandleMove(worldPoint: Point2D) {
        if (!isDraggingSelection) return
        val start = lassoDragStartWorld ?: return
        applyAlignedSelectionDrag(worldPoint.x - start.x, worldPoint.y - start.y)
    }

    fun onExternalMoveHandleUp() {
        if (isDraggingSelection) {
            onLassoUp()
        }
    }

    fun onExternalRotateHandleDown(worldPoint: Point2D) {
        val selectedStamp = singleSelectedStamp()
        if (selectedStamp != null) {
            stampTransformMode = StampTransformMode.ROTATE
            stampDragBase = selectedStamp
            liveStamp = selectedStamp
            stampRotateStartAngleDeg = ImageGeometry.computePointerAngleDeg(
                center = selectedStamp.anchor,
                pointer = worldPoint,
            ) ?: -90f
            isDraggingSelection = false
            return
        }
        val selectedImage = singleSelectedImage()
        if (selectedImage != null) {
            val center = ImageGeometry.center(selectedImage.toImageFrame())
            imageTransformMode = ImageTransformMode.ROTATE
            imageDragBase = selectedImage
            liveImage = selectedImage
            imageRotateStartAngleDeg = ImageGeometry.computePointerAngleDeg(
                center = center,
                pointer = worldPoint,
            ) ?: -90f
            isDraggingSelection = false
            return
        }
        val selectedTb = singleSelectedTextBox() ?: return
        val center = TextBoxGeometry.center(selectedTb.toTextBoxFrame())
        textBoxTransformMode = TextBoxTransformMode.ROTATE
        textBoxDragBase = selectedTb
        liveTextBox = selectedTb
        textBoxRotateStartAngleDeg = ImageGeometry.computePointerAngleDeg(
            center = center,
            pointer = worldPoint,
        ) ?: -90f
        isDraggingSelection = false
    }

    fun onExternalRotateHandleMove(worldPoint: Point2D) {
        onLassoMove(worldPoint)
    }

    fun onExternalRotateHandleUp() {
        onLassoUp()
    }

    fun onParametricHandleDown(worldPoint: Point2D, hitRadiusWorld: Float): Boolean {
        lassoHitRadiusWorld = hitRadiusWorld
        val selectedStamp = singleSelectedStamp()
        if (selectedStamp != null) {
            val handles = StampLibrary.handles(selectedStamp.toTransformState())
            var bestIdx = -1
            var bestDist = hitRadiusWorld
            handles.forEachIndexed { idx, h ->
                val d = kotlin.math.hypot((h.position.x - worldPoint.x).toDouble(), (h.position.y - worldPoint.y).toDouble()).toFloat()
                if (d <= bestDist) {
                    bestDist = d
                    bestIdx = idx
                }
            }
            if (bestIdx >= 0) {
                val handle = handles[bestIdx]
                if (handle.kind == StampHandleKind.SCALE_CORNER) {
                    stampTransformMode = StampTransformMode.SCALE
                    stampParamHandleIndex = -1
                    stampDragBase = selectedStamp
                    liveStamp = selectedStamp
                    stampScaleBaseDist = kotlin.math.hypot(
                        (worldPoint.x - selectedStamp.anchor.x).toDouble(),
                        (worldPoint.y - selectedStamp.anchor.y).toDouble(),
                    ).toFloat().coerceAtLeast(20f)
                } else {
                    stampTransformMode = StampTransformMode.PARAMETRIC_HANDLE
                    stampParamHandleIndex = bestIdx
                    stampDragBase = selectedStamp
                    liveStamp = selectedStamp
                }
                isDraggingSelection = false
                return true
            }
        }
        val shape = singleSelectedShape()
        if (shape != null) {
            val handles = ShapeEditor.handles(ShapeState(shape.kind, shape.controlPoints))
            var idx = -1
            var best = hitRadiusWorld
            handles.forEachIndexed { i, h ->
                val d = kotlin.math.hypot((h.x - worldPoint.x).toDouble(), (h.y - worldPoint.y).toDouble()).toFloat()
                if (d <= best) {
                    best = d
                    idx = i
                }
            }
            if (idx >= 0) {
                activeHandleIndex = idx
                handleDragBase = shape
                liveShape = shape
                isDraggingSelection = false
                return true
            }
        }
        val image = singleSelectedImage()
        if (image != null) {
            val corners = imageCornerHandles(image)
            var idx = -1
            var best = hitRadiusWorld
            corners.forEachIndexed { i, c ->
                val d = kotlin.math.hypot((c.x - worldPoint.x).toDouble(), (c.y - worldPoint.y).toDouble()).toFloat()
                if (d <= best) {
                    best = d
                    idx = i
                }
            }
            if (idx >= 0) {
                imageTransformMode = ImageTransformMode.RESIZE_CORNER
                imageCornerIndex = idx
                imageDragBase = image
                liveImage = image
                isDraggingSelection = false
                return true
            }
        }
        val tb = singleSelectedTextBox()
        if (tb != null) {
            val widthHandles = textBoxWidthHandles(tb)
            var idx = -1
            var best = hitRadiusWorld
            widthHandles.forEachIndexed { i, h ->
                val d = kotlin.math.hypot((h.x - worldPoint.x).toDouble(), (h.y - worldPoint.y).toDouble()).toFloat()
                if (d <= best) {
                    best = d
                    idx = i
                }
            }
            if (idx >= 0) {
                textBoxTransformMode = TextBoxTransformMode.RESIZE_WIDTH
                textBoxHandleIndex = idx
                textBoxDragBase = tb
                liveTextBox = tb
                isDraggingSelection = false
                return true
            }
        }
        val sn = singleSelectedStickyNote()
        if (sn != null) {
            val corners = stickyNoteCornerHandles(sn)
            var idx = -1
            var best = hitRadiusWorld
            corners.forEachIndexed { i, c ->
                val d = kotlin.math.hypot((c.x - worldPoint.x).toDouble(), (c.y - worldPoint.y).toDouble()).toFloat()
                if (d <= best) {
                    best = d
                    idx = i
                }
            }
            if (idx >= 0) {
                stickyNoteTransformMode = StickyNoteTransformMode.RESIZE_CORNER
                stickyNoteCornerIndex = idx
                stickyNoteDragBase = sn
                liveStickyNote = sn
                isDraggingSelection = false
                return true
            }
        }
        return false
    }

    fun onParametricHandleMove(worldPoint: Point2D) {
        onLassoMove(worldPoint)
    }

    fun onParametricHandleUp() {
        onLassoUp()
    }

    fun openDimensionLabelEditor(stampId: String? = null) {
        val target = if (stampId != null) {
            history.current.stamps.firstOrNull { it.id == stampId }
        } else {
            singleSelectedStamp()
        } ?: return
        if (target.kind != StampKind.MASSLINIE) return
        _chromeState.update {
            it.copy(
                selectedStampInfo = stampUiInfo(target),
                isEditingDimensionLabel = true,
            )
        }
    }

    fun dismissDimensionLabelEditor() {
        _chromeState.update { it.copy(isEditingDimensionLabel = false) }
    }

    fun setSelectedStampLabel(rawLabel: String?) {
        val page = activePage ?: return
        val stamp = singleSelectedStamp() ?: return
        val cleaned = rawLabel?.trim()?.takeIf { it.isNotEmpty() }
        val before = history.current
        val updated = rebuildStamp(
            stamp = stamp,
            params = stamp.params.copy(label = cleaned),
            now = clock.nowMillis(),
        )
        val after = before.copy(stamps = before.stamps.map { if (it.id == updated.id) updated else it }.toPersistentList())
        _chromeState.update {
            it.copy(
                selectedStampInfo = stampUiInfo(updated),
                isEditingDimensionLabel = false,
            )
        }
        commitMutation(page.id, before, after)
    }

    fun rotateSelectedStampBy(deltaDeg: Float) {
        val page = activePage ?: return
        val stamp = singleSelectedStamp() ?: return
        val before = history.current
        val nextRot = RulerMath.normalizeAngleDeg(stamp.rotationDeg + deltaDeg)
        val updated = rebuildStamp(stamp, rotationDeg = nextRot, now = clock.nowMillis())
        val after = before.copy(stamps = before.stamps.map { if (it.id == updated.id) updated else it }.toPersistentList())
        _pageRenderState.update {
            it.copy(
                selectionBoundsWorld = Rect2D(updated.bounds.xMin, updated.bounds.yMin, updated.bounds.xMax, updated.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(updated),
                handleItemsWorld = stampHandleItems(updated),
                rotationHandleWorld = stampRotationHandle(updated),
            )
        }
        commitMutation(page.id, before, after)
    }

    fun flipSelectedStamp() {
        val page = activePage ?: return
        val stamp = singleSelectedStamp() ?: return
        val before = history.current
        val flipped = StampLibrary.flip(stamp.toTransformState())
        val updated = flipped.toDomainStamp(stamp, clock.nowMillis())
        val after = before.copy(stamps = before.stamps.map { if (it.id == updated.id) updated else it }.toPersistentList())
        _pageRenderState.update {
            it.copy(
                selectionBoundsWorld = Rect2D(updated.bounds.xMin, updated.bounds.yMin, updated.bounds.xMax, updated.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(updated),
                handleItemsWorld = stampHandleItems(updated),
                rotationHandleWorld = stampRotationHandle(updated),
            )
        }
        _chromeState.update { it.copy(selectedStampInfo = stampUiInfo(updated)) }
        commitMutation(page.id, before, after)
    }

    fun toggleSelectedAxesTicks() {
        val page = activePage ?: return
        val stamp = singleSelectedStamp() ?: return
        if (stamp.kind != StampKind.AXES) return
        val before = history.current
        val updated = rebuildStamp(
            stamp = stamp,
            params = stamp.params.copy(showTicks = !stamp.params.showTicks),
            now = clock.nowMillis(),
        )
        val after = before.copy(stamps = before.stamps.map { if (it.id == updated.id) updated else it }.toPersistentList())
        _pageRenderState.update {
            it.copy(
                selectionBoundsWorld = Rect2D(updated.bounds.xMin, updated.bounds.yMin, updated.bounds.xMax, updated.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(updated),
                handleItemsWorld = stampHandleItems(updated),
                rotationHandleWorld = stampRotationHandle(updated),
            )
        }
        _chromeState.update { it.copy(selectedStampInfo = stampUiInfo(updated)) }
        commitMutation(page.id, before, after)
    }

    fun duplicateSelectedStamp() {
        val page = activePage ?: return
        val stamp = singleSelectedStamp() ?: return
        val before = history.current
        val now = clock.nowMillis()
        val z = nextZIndex++
        val offset = 70f
        val newAnchor = Point2D(
            (stamp.anchor.x + offset).coerceIn(80f, (page.widthUnits - 80f).coerceAtLeast(80f)),
            (stamp.anchor.y + offset).coerceIn(80f, (page.heightUnits - 80f).coerceAtLeast(80f)),
        )
        val clone = rebuildStamp(
            stamp = stamp.copy(id = UuidV7.next(now + z), zIndex = z),
            anchor = newAnchor,
            now = now,
        )
        val after = before.copy(stamps = before.stamps.add(clone))
        val ids = persistentSetOf(clone.id)
        val summary = selectionSummaryFor(after, ids)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(clone.bounds.xMin, clone.bounds.yMin, clone.bounds.xMax, clone.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(clone),
                handleItemsWorld = stampHandleItems(clone),
                isSingleStampSelected = true,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                rotationHandleWorld = stampRotationHandle(clone),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = stampUiInfo(clone),
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectionSummary = summary,
            )
        }
        commitMutation(page.id, before, after)
    }

    fun onLassoDown(worldPoint: Point2D, hitRadiusWorld: Float) {
        lassoHitRadiusWorld = hitRadiusWorld
        val selectedStamp = singleSelectedStamp()
        if (selectedStamp != null) {
            val rotHandle = stampRotationHandle(selectedStamp)
            val rotDist = kotlin.math.hypot((rotHandle.x - worldPoint.x).toDouble(), (rotHandle.y - worldPoint.y).toDouble()).toFloat()
            if (rotDist <= hitRadiusWorld) {
                onExternalRotateHandleDown(worldPoint)
                return
            }
            if (onParametricHandleDown(worldPoint, hitRadiusWorld)) {
                return
            }
        }

        val shape = singleSelectedShape()
        if (shape != null && onParametricHandleDown(worldPoint, hitRadiusWorld)) {
            return
        }

        val selectedImage = singleSelectedImage()
        if (selectedImage != null) {
            val rotHandle = imageRotationHandle(selectedImage)
            val rotDist = kotlin.math.hypot((rotHandle.x - worldPoint.x).toDouble(), (rotHandle.y - worldPoint.y).toDouble()).toFloat()
            if (rotDist <= hitRadiusWorld) {
                onExternalRotateHandleDown(worldPoint)
                return
            }
            if (onParametricHandleDown(worldPoint, hitRadiusWorld)) {
                return
            }
        }

        val selectedTextBox = singleSelectedTextBox()
        if (selectedTextBox != null) {
            val rotHandle = textBoxRotationHandle(selectedTextBox)
            val rotDist = kotlin.math.hypot((rotHandle.x - worldPoint.x).toDouble(), (rotHandle.y - worldPoint.y).toDouble()).toFloat()
            if (rotDist <= hitRadiusWorld) {
                onExternalRotateHandleDown(worldPoint)
                return
            }
            if (onParametricHandleDown(worldPoint, hitRadiusWorld)) {
                return
            }
        }

        val selectedSticky = singleSelectedStickyNote()
        if (selectedSticky != null && onParametricHandleDown(worldPoint, hitRadiusWorld)) {
            return
        }

        val bounds = _pageRenderState.value.selectionBoundsWorld
        val selected = _pageRenderState.value.selectedStrokeIds
        if (selected.isNotEmpty() && bounds != null &&
            worldPoint.x in (bounds.left - 30f)..(bounds.right + 30f) &&
            worldPoint.y in (bounds.top - 30f)..(bounds.bottom + 30f)
        ) {
            // Drag existing selection
            isDraggingSelection = true
            lassoDragStartWorld = worldPoint
            _pageRenderState.update { it.copy(lassoDragOffsetWorld = Point2D(0f, 0f)) }
        } else {
            // Start a fresh freehand lasso loop
            isDraggingSelection = false
            lassoDragStartWorld = null
            lassoPolygonPoints.clear()
            lassoPolygonPoints.add(worldPoint)
            _pageRenderState.update {
                it.copy(
                    selectedStrokeIds = persistentSetOf(),
                    selectionBoundsWorld = null,
                    shapeHandlesWorld = persistentListOf(),
                    handleItemsWorld = persistentListOf(),
                    isSingleStampSelected = false,
                    isSingleImageSelected = false,
                    isSingleTextBoxSelected = false,
                    rotationHandleWorld = null,
                    transformBadgeText = null,
                    lassoDragOffsetWorld = Point2D(0f, 0f),
                    activeLassoPolygonWorld = persistentListOf(worldPoint),
                )
            }
            _chromeState.update {
                it.copy(
                    hasSelection = false,
                    selectedStampInfo = null,
                    selectedImageInfo = null,
                    selectedTextBoxInfo = null,
                    selectionSummary = null,
                    isEditingDimensionLabel = false,
                )
            }
        }
    }

    fun onLassoMove(worldPoint: Point2D) {
        if (stickyNoteTransformMode != StickyNoteTransformMode.NONE) {
            val base = stickyNoteDragBase ?: return
            val page = activePage
            val resizedRect = com.archnote.core.sketch.StickyNoteGeometry.resizeByCorner(
                x = base.x,
                y = base.y,
                width = base.width,
                height = base.height,
                cornerIndex = stickyNoteCornerIndex,
                targetWorld = worldPoint,
                minWidthUnits = StickyNoteDefaults.MIN_WIDTH_UNITS,
                maxWidthUnits = StickyNoteDefaults.MAX_WIDTH_UNITS,
                minHeightUnits = StickyNoteDefaults.MIN_HEIGHT_UNITS,
                maxHeightUnits = StickyNoteDefaults.MAX_HEIGHT_UNITS,
                pageWidthUnits = page?.logicalWidthUnits ?: WorldUnits.A4_WIDTH_UNITS,
                pageHeightUnits = page?.logicalHeightUnits ?: WorldUnits.A4_HEIGHT_UNITS,
            )
            val updated = base.copy(
                x = resizedRect.left,
                y = resizedRect.top,
                width = resizedRect.width,
                height = resizedRect.height,
                bounds = ImmutableBox.fromTwoPoints(
                    ImmutableVec(resizedRect.left, resizedRect.top),
                    ImmutableVec(resizedRect.right, resizedRect.bottom),
                ),
                updatedAt = clock.nowMillis(),
            )
            liveStickyNote = updated
            publishLiveStickyNote(updated)
            return
        }
        if (textBoxTransformMode != TextBoxTransformMode.NONE) {
            val base = textBoxDragBase ?: return
            val now = clock.nowMillis()
            val (updated, badge) = when (textBoxTransformMode) {
                TextBoxTransformMode.ROTATE -> {
                    val center = TextBoxGeometry.center(base.toTextBoxFrame())
                    val curAng = Math.toDegrees(
                        kotlin.math.atan2(
                            (worldPoint.y - center.y).toDouble(),
                            (worldPoint.x - center.x).toDouble(),
                        ),
                    ).toFloat()
                    val delta = RulerMath.normalizeDeltaDeg(curAng - textBoxRotateStartAngleDeg)
                    val snap = RulerMath.snapAngle(base.rotationDeg + delta, windowDeg = 3.5f)
                    val rebuilt = rebuildTextBox(base, base.toTextBoxFrame().copy(rotationDeg = snap.angleDeg), now = now)
                    val displayDeg = ((-snap.angleDeg) % 360f + 360f) % 360f
                    rebuilt to String.format(java.util.Locale.ROOT, "%.0f°", displayDeg)
                }
                TextBoxTransformMode.RESIZE_WIDTH -> {
                    val resizedWFrame = TextBoxGeometry.resizeWidthByHandle(
                        frame = base.toTextBoxFrame(),
                        isRightHandle = (textBoxHandleIndex == 1),
                        targetWorld = worldPoint,
                    )
                    val reflowedH = TextBoxCanvasRenderer.measureHeightUnits(
                        text = base.text,
                        boxWidthUnits = resizedWFrame.width,
                        fontKey = base.fontKey,
                        fontSizeUnits = base.fontSizeUnits,
                        alignment = base.alignment,
                        directionMode = base.directionMode,
                    ).coerceAtLeast(TextBoxDefaults.DEFAULT_HEIGHT_UNITS)
                    val rebuilt = rebuildTextBox(base, resizedWFrame.copy(height = reflowedH), now = now)
                    val widthMm = rebuilt.width / WorldUnits.UNITS_PER_MM
                    rebuilt to String.format(java.util.Locale.ROOT, "%.0f mm", widthMm)
                }
                TextBoxTransformMode.NONE -> return
            }
            liveTextBox = updated
            publishLiveTextBox(updated, badge)
            return
        }
        if (imageTransformMode != ImageTransformMode.NONE) {
            val base = imageDragBase ?: return
            val now = clock.nowMillis()
            val (updated, badge) = when (imageTransformMode) {
                ImageTransformMode.ROTATE -> {
                    val baseFrame = base.toImageFrame()
                    val center = ImageGeometry.center(baseFrame)
                    val curAng = ImageGeometry.computePointerAngleDeg(center, worldPoint) ?: return
                    val (rotatedFrame, snap) = ImageGeometry.rotateFrame(
                        base = baseFrame,
                        startAngleDeg = imageRotateStartAngleDeg,
                        currentAngleDeg = curAng,
                        snapWindowDeg = ImageGeometry.ROTATION_SNAP_WINDOW_DEG,
                    )
                    val rebuilt = rebuildImage(base, rotatedFrame, now = now)
                    var displayDeg = ((snap.angleDeg % 360f) + 360f) % 360f
                    if (displayDeg >= 359.5f || displayDeg < 0.5f) displayDeg = 0f
                    val label = String.format(java.util.Locale.ROOT, "%.0f°", displayDeg)
                    rebuilt to label
                }
                ImageTransformMode.RESIZE_CORNER -> {
                    val resizedFrame = ImageGeometry.resizeByCorner(
                        frame = base.toImageFrame(),
                        cornerIndex = imageCornerIndex,
                        targetWorld = worldPoint,
                    )
                    val rebuilt = rebuildImage(base, resizedFrame, now = now)
                    rebuilt to null
                }
                ImageTransformMode.NONE -> return
            }
            liveImage = updated
            publishLiveImage(updated, badge)
            return
        }
        if (stampTransformMode != StampTransformMode.NONE) {
            val base = stampDragBase ?: return
            val now = clock.nowMillis()
            val (updated, badge) = when (stampTransformMode) {
                StampTransformMode.ROTATE -> {
                    val curAng = Math.toDegrees(
                        kotlin.math.atan2(
                            (worldPoint.y - base.anchor.y).toDouble(),
                            (worldPoint.x - base.anchor.x).toDouble(),
                        ),
                    ).toFloat()
                    val delta = RulerMath.normalizeDeltaDeg(curAng - stampRotateStartAngleDeg)
                    val snap = RulerMath.snapAngle(base.rotationDeg + delta, windowDeg = 3.5f)
                    val rebuilt = rebuildStamp(base, rotationDeg = snap.angleDeg, now = now)
                    val displayDeg = ((-snap.angleDeg) % 360f + 360f) % 360f
                    val label = String.format(java.util.Locale.ROOT, "%.0f°", displayDeg)
                    rebuilt to label
                }
                StampTransformMode.SCALE -> {
                    val curDist = kotlin.math.hypot(
                        (worldPoint.x - base.anchor.x).toDouble(),
                        (worldPoint.y - base.anchor.y).toDouble(),
                    ).toFloat()
                    val nextScale = (base.scale * (curDist / stampScaleBaseDist)).coerceIn(0.3f, 15.0f)
                    val rebuilt = rebuildStamp(base, scale = nextScale, now = now)
                    val label = String.format(java.util.Locale.ROOT, "%.1f×", nextScale)
                    rebuilt to label
                }
                StampTransformMode.PARAMETRIC_HANDLE -> {
                    val nextState = StampLibrary.dragHandle(
                        state = base.toTransformState(),
                        handleIndex = stampParamHandleIndex,
                        targetWorld = worldPoint,
                        snapAngle = true,
                    )
                    val rebuilt = nextState.toDomainStamp(base, now)
                    val badgeLabel = when (rebuilt.kind) {
                        StampKind.MASSLINIE, StampKind.STRECKENLAST -> {
                            val span = rebuilt.params.spanUnits ?: StampLibrary.DEFAULT_MASSLINIE_SPAN
                            val ang = RulerMath.formatAngleLabel(rebuilt.rotationDeg)
                            "$ang · ${RulerMath.formatLengthLabel(span)}"
                        }
                        StampKind.AXES -> {
                            val xl = (rebuilt.params.xLengthUnits ?: StampLibrary.DEFAULT_AXIS_LENGTH) / 10f
                            val yl = (rebuilt.params.yLengthUnits ?: StampLibrary.DEFAULT_AXIS_LENGTH) / 10f
                            String.format(java.util.Locale.ROOT, "X %.0f · Y %.0f mm", xl, yl)
                        }
                        StampKind.MOMENT -> {
                            val r = (rebuilt.params.radiusUnits ?: StampLibrary.DEFAULT_MOMENT_RADIUS) / 10f
                            String.format(java.util.Locale.ROOT, "r = %.1f mm", r)
                        }
                        else -> null
                    }
                    rebuilt to badgeLabel
                }
                StampTransformMode.NONE -> return
            }
            liveStamp = updated
            publishLiveStamp(updated, badge)
            return
        }
        if (activeHandleIndex >= 0) {
            val base = handleDragBase ?: return
            val edited = ShapeEditor.dragHandle(
                ShapeState(base.kind, base.controlPoints),
                activeHandleIndex,
                worldPoint,
                snap = true,
            )
            val updated = rebuildShape(base, edited.kind, edited.points, clock.nowMillis())
            liveShape = updated
            publishLiveShape(updated)
            return
        }
        if (isDraggingSelection) {
            val start = lassoDragStartWorld ?: return
            applyAlignedSelectionDrag(worldPoint.x - start.x, worldPoint.y - start.y)
        } else {
            val last = lassoPolygonPoints.lastOrNull()
            if (last == null ||
                kotlin.math.hypot((worldPoint.x - last.x).toDouble(), (worldPoint.y - last.y).toDouble()) >= 12.0
            ) {
                lassoPolygonPoints.add(worldPoint)
                _pageRenderState.update {
                    it.copy(activeLassoPolygonWorld = lassoPolygonPoints.toImmutableList())
                }
            }
        }
    }

    fun onLassoUp() {
        val page = activePage ?: return

        // StickyNote 4-corner resize commit: ONE undo step
        if (stickyNoteTransformMode != StickyNoteTransformMode.NONE) {
            val base = stickyNoteDragBase
            val live = liveStickyNote
            stickyNoteTransformMode = StickyNoteTransformMode.NONE
            stickyNoteCornerIndex = -1
            stickyNoteDragBase = null
            liveStickyNote = null
            if (base != null && live != null && live !== base) {
                val before = history.current
                val after = before.copy(
                    stickyNotes = before.stickyNotes.map { if (it.id == live.id) live else it }.toPersistentList(),
                )
                commitMutation(page.id, before, after)
            }
            return
        }

        // TextBox width resize / rotate commit: ONE undo step
        if (textBoxTransformMode != TextBoxTransformMode.NONE) {
            val base = textBoxDragBase
            val live = liveTextBox
            textBoxTransformMode = TextBoxTransformMode.NONE
            textBoxHandleIndex = -1
            textBoxDragBase = null
            liveTextBox = null
            _pageRenderState.update { it.copy(transformBadgeText = null) }
            if (base != null && live != null && live !== base) {
                val before = history.current
                val after = before.copy(
                    textBoxes = before.textBoxes.map { if (it.id == live.id) live else it }.toPersistentList(),
                )
                commitMutation(page.id, before, after)
            }
            return
        }

        // Image resize / rotate commit: ONE undo step
        if (imageTransformMode != ImageTransformMode.NONE) {
            val base = imageDragBase
            val live = liveImage
            imageTransformMode = ImageTransformMode.NONE
            imageCornerIndex = -1
            imageDragBase = null
            liveImage = null
            _pageRenderState.update { it.copy(transformBadgeText = null) }
            if (base != null && live != null && live !== base) {
                val before = history.current
                val after = before.copy(
                    images = before.images.map { if (it.id == live.id) live else it }.toPersistentList(),
                )
                commitMutation(page.id, before, after)
            }
            return
        }

        // Stamp scale / rotate / parametric handle commit: ONE undo step
        if (stampTransformMode != StampTransformMode.NONE) {
            val base = stampDragBase
            val live = liveStamp
            stampTransformMode = StampTransformMode.NONE
            stampParamHandleIndex = -1
            stampDragBase = null
            liveStamp = null
            _pageRenderState.update { it.copy(transformBadgeText = null) }
            if (base != null && live != null && live !== base) {
                val before = history.current
                val after = before.copy(
                    stamps = before.stamps.map { if (it.id == live.id) live else it }.toPersistentList(),
                )
                commitMutation(page.id, before, after)
            }
            return
        }

        // Shape handle drag commit: ONE undo step
        if (activeHandleIndex >= 0) {
            val base = handleDragBase
            val live = liveShape
            activeHandleIndex = -1
            handleDragBase = null
            liveShape = null
            if (base != null && live != null && live !== base) {
                val before = history.current
                val after = before.copy(
                    shapes = before.shapes.map { if (it.id == live.id) live else it }.toPersistentList(),
                )
                _pageRenderState.update {
                    it.copy(
                        selectionBoundsWorld = Rect2D(live.bounds.xMin, live.bounds.yMin, live.bounds.xMax, live.bounds.yMax),
                    )
                }
                commitMutation(page.id, before, after)
            }
            return
        }

        if (isDraggingSelection) {
            isDraggingSelection = false
            lassoDragStartWorld = null
            val delta = _pageRenderState.value.lassoDragOffsetWorld
            val selectedIds = _pageRenderState.value.selectedStrokeIds
            if (selectedIds.isNotEmpty() && (delta.x != 0f || delta.y != 0f)) {
                viewModelScope.launch {
                    val before = history.current
                    val movedCols = withContext(defaultDispatcher) {
                        val strokes = before.strokes.map { item ->
                            if (item.id in selectedIds) {
                                val moved = GeometryStrokeFactory.translateStroke(item.stroke, delta.x, delta.y)
                                val newBox = strokeBox(
                                    moved,
                                    ImmutableBox.fromTwoPoints(
                                        ImmutableVec(item.bounds.xMin + delta.x, item.bounds.yMin + delta.y),
                                        ImmutableVec(item.bounds.xMax + delta.x, item.bounds.yMax + delta.y),
                                    ),
                                )
                                item.copy(stroke = moved, bounds = newBox)
                            } else {
                                item
                            }
                        }.toPersistentList()
                        val shapes = before.shapes.map { shape ->
                            if (shape.id in selectedIds) translateShape(shape, delta.x, delta.y) else shape
                        }.toPersistentList()
                        val stamps = before.stamps.map { stamp ->
                            if (stamp.id in selectedIds) translateStamp(stamp, delta.x, delta.y) else stamp
                        }.toPersistentList()
                        val images = before.images.map { img ->
                            if (img.id in selectedIds) translateImage(img, delta.x, delta.y) else img
                        }.toPersistentList()
                        val textBoxes = before.textBoxes.map { tb ->
                            if (tb.id in selectedIds) translateTextBox(tb, delta.x, delta.y) else tb
                        }.toPersistentList()
                        val stickyNotes = before.stickyNotes.map { sn ->
                            if (sn.id in selectedIds) translateStickyNote(sn, delta.x, delta.y) else sn
                        }.toPersistentList()
                        MovedCollections(strokes, shapes, stamps, images, textBoxes, stickyNotes)
                    }
                    val after = before.copy(
                        strokes = movedCols.strokes,
                        shapes = movedCols.shapes,
                        stamps = movedCols.stamps,
                        images = movedCols.images,
                        textBoxes = movedCols.textBoxes,
                        stickyNotes = movedCols.stickyNotes,
                    )
                    val newBounds = Rect2D.unionOf(
                        after.strokes.filter { it.id in selectedIds }.map {
                            Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)
                        } + after.shapes.filter { it.id in selectedIds }.map {
                            Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)
                        } + after.stamps.filter { it.id in selectedIds }.map {
                            Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)
                        } + after.images.filter { it.id in selectedIds }.map {
                            Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)
                        } + after.textBoxes.filter { it.id in selectedIds }.map {
                            Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)
                        } + after.stickyNotes.filter { it.id in selectedIds }.map {
                            Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)
                        },
                    )
                    history.push(after)
                    _chromeState.update {
                        it.copy(
                            canUndo = history.canUndo,
                            canRedo = history.canRedo,
                        )
                    }
                    val diff = PageDiff.between(
                        pageId = page.id,
                        previous = before,
                        current = after,
                        nextZIndex = nextZIndex,
                    )
                    pageRepository.enqueueDiff(diff)
                    // Atomically swap translated strokes, updated bounds, and reset drag offset
                    // in ONE state emission so strokes never snap back for even 1 frame.
                    publishRenderState(
                        content = after,
                        updatedSelectionBounds = newBounds,
                        updateSelectionBounds = true,
                        resetLassoDragOffset = true,
                    )
                }
            } else {
                _pageRenderState.update {
                    it.copy(
                        lassoDragOffsetWorld = Point2D(0f, 0f),
                        alignmentGuidesWorld = persistentListOf(),
                    )
                }
            }
            return
        }

        // Complete freehand lasso polygon selection
        val polygon = lassoPolygonPoints.toList()
        lassoPolygonPoints.clear()
        _pageRenderState.update { it.copy(activeLassoPolygonWorld = persistentListOf()) }
        if (polygon.size < 3) {
            // Tap: select the vector shape, engineering stamp, image, text box, or sticky note under the stylus
            val tap = polygon.firstOrNull()
            if (tap == null || (
                    !selectStickyNoteAt(tap) &&
                        !selectShapeAt(tap) &&
                        !selectStampAt(tap) &&
                        !selectImageAt(tap) &&
                        !selectTextBoxAt(tap)
                )
            ) clearSelection()
            return
        }

        viewModelScope.launch {
            val content = history.current
            val (selectedIds, unionRect) = withContext(defaultDispatcher) {
                val hits = HashSet<String>()
                val hitRects = ArrayList<Rect2D>()
                for (item in content.strokes) {
                    val sampled = GeometryStrokeFactory.sampleStrokePoints(item.stroke)
                    if (SketchGeometry.isStrokeSelectedByLasso(sampled, polygon)) {
                        hits.add(item.id)
                        hitRects.add(Rect2D(item.bounds.xMin, item.bounds.yMin, item.bounds.xMax, item.bounds.yMax))
                    }
                }
                for (shape in content.shapes) {
                    val sampled = GeometryStrokeFactory.sampleStrokePoints(shape.render)
                    if (SketchGeometry.isStrokeSelectedByLasso(sampled, polygon)) {
                        hits.add(shape.id)
                        hitRects.add(Rect2D(shape.bounds.xMin, shape.bounds.yMin, shape.bounds.xMax, shape.bounds.yMax))
                    }
                }
                for (stamp in content.stamps) {
                    val sampled = stamp.render.flatMap { GeometryStrokeFactory.sampleStrokePoints(it, maxSamples = 16) }
                    if (SketchGeometry.isStrokeSelectedByLasso(sampled, polygon)) {
                        hits.add(stamp.id)
                        hitRects.add(Rect2D(stamp.bounds.xMin, stamp.bounds.yMin, stamp.bounds.xMax, stamp.bounds.yMax))
                    }
                }
                for (img in content.images) {
                    val corners = ImageGeometry.cornersWorld(img.toImageFrame())
                    if (SketchGeometry.isStrokeSelectedByLasso(corners, polygon)) {
                        hits.add(img.id)
                        hitRects.add(Rect2D(img.bounds.xMin, img.bounds.yMin, img.bounds.xMax, img.bounds.yMax))
                    }
                }
                for (tb in content.textBoxes) {
                    val corners = TextBoxGeometry.cornersWorld(tb.toTextBoxFrame())
                    if (SketchGeometry.isStrokeSelectedByLasso(corners, polygon)) {
                        hits.add(tb.id)
                        hitRects.add(Rect2D(tb.bounds.xMin, tb.bounds.yMin, tb.bounds.xMax, tb.bounds.yMax))
                    }
                }
                for (sn in content.stickyNotes) {
                    val corners = TextBoxGeometry.cornersWorld(
                        TextBoxFrame(sn.x, sn.y, sn.width, sn.height, sn.rotationDeg),
                    )
                    if (SketchGeometry.isStrokeSelectedByLasso(corners, polygon)) {
                        hits.add(sn.id)
                        hitRects.add(Rect2D(sn.bounds.xMin, sn.bounds.yMin, sn.bounds.xMax, sn.bounds.yMax))
                    }
                }
                hits.toImmutableSet() to Rect2D.unionOf(hitRects)
            }
            val selStampInfo = selectedStampInfoFor(content, selectedIds)
            val selImageInfo = selectedImageInfoFor(content, selectedIds)
            val selTextBoxInfo = selectedTextBoxInfoFor(content, selectedIds)
            val selSummary = selectionSummaryFor(content, selectedIds)
            _pageRenderState.update {
                it.copy(
                    selectedStrokeIds = selectedIds,
                    selectionBoundsWorld = unionRect,
                    shapeHandlesWorld = handlesFor(content, selectedIds),
                    handleItemsWorld = handleItemsFor(content, selectedIds),
                    isSingleStampSelected = selStampInfo != null,
                    isSingleImageSelected = selImageInfo != null,
                    isSingleTextBoxSelected = selTextBoxInfo != null,
                    rotationHandleWorld = rotationHandleFor(content, selectedIds),
                )
            }
            _chromeState.update {
                it.copy(
                    hasSelection = selectedIds.isNotEmpty(),
                    selectedStampInfo = selStampInfo,
                    selectedImageInfo = selImageInfo,
                    selectedTextBoxInfo = selTextBoxInfo,
                    selectionSummary = selSummary,
                    isEditingDimensionLabel = false,
                )
            }
        }
    }

    /** Selects the nearest shape outline within the hit radius; returns false if none. */
    private fun selectShapeAt(world: Point2D): Boolean {
        val content = history.current
        val reach = maxOf(lassoHitRadiusWorld, 30f)
        var best: VectorShape? = null
        var bestD = reach
        for (shape in content.shapes) {
            val d = ShapeGeometry.distanceToOutline(shape.kind, shape.controlPoints, world, shape.arrowHeadUnits)
            if (d <= bestD) {
                bestD = d
                best = shape
            }
        }
        val shape = best ?: return false
        val ids = persistentSetOf(shape.id)
        val summary = selectionSummaryFor(content, ids)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(shape.bounds.xMin, shape.bounds.yMin, shape.bounds.xMax, shape.bounds.yMax),
                shapeHandlesWorld = handlesFor(content, ids),
                handleItemsWorld = handleItemsFor(content, ids),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                rotationHandleWorld = null,
                lassoDragOffsetWorld = Point2D(0f, 0f),
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = null,
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectionSummary = summary,
                isEditingDimensionLabel = false,
            )
        }
        return true
    }

    /** Selects the nearest engineering stamp within hit radius; returns false if none. */
    private fun selectStampAt(world: Point2D): Boolean {
        val content = history.current
        val reach = maxOf(lassoHitRadiusWorld, 36f)
        var best: EngineeringStamp? = null
        var bestD = reach
        for (stamp in content.stamps) {
            val d = StampLibrary.distanceToStamp(
                kind = stamp.kind,
                anchor = stamp.anchor,
                rotationDeg = stamp.rotationDeg,
                scale = stamp.scale,
                mirrored = stamp.mirrored,
                worldPoint = world,
                params = stamp.params,
            )
            if (d <= bestD) {
                bestD = d
                best = stamp
            }
        }
        val stamp = best ?: return false
        val ids = persistentSetOf(stamp.id)
        val selInfo = stampUiInfo(stamp)
        val summary = selectionSummaryFor(content, ids)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(stamp.bounds.xMin, stamp.bounds.yMin, stamp.bounds.xMax, stamp.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(stamp),
                handleItemsWorld = stampHandleItems(stamp),
                isSingleStampSelected = true,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                rotationHandleWorld = stampRotationHandle(stamp),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = selInfo,
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectionSummary = summary,
                isEditingDimensionLabel = false,
            )
        }
        return true
    }

    /** Live (uncommitted) shape edit: swap the render item in place; Undo/Room only on lift. */
    private fun publishLiveShape(updated: VectorShape) {
        _pageRenderState.update { cur ->
            val display = displayInkMapper.mapStroke(
                strokeId = updated.id,
                stroke = updated.render,
                trueColorArgb = updated.trueColorArgb,
                paper = cur.effectivePaper,
                layer = InkLayer.INK,
            )
            val needsDash = (updated.lineStyle == LineStyle.DASHED || updated.lineStyle == LineStyle.DASH_DOT)
            val dashPts = if (needsDash) {
                ShapeGeometry.polyline(updated.kind, updated.controlPoints, updated.arrowHeadUnits).toImmutableList()
            } else {
                null
            }
            val item = RenderStrokeItem(
                id = updated.id,
                displayStroke = display,
                layer = InkLayer.INK,
                minX = updated.bounds.xMin,
                minY = updated.bounds.yMin,
                maxX = updated.bounds.xMax,
                maxY = updated.bounds.yMax,
                lineStyle = if (needsDash) updated.lineStyle else LineStyle.SOLID,
                displayColorArgb = if (needsDash) display.brush.colorIntArgb else 0,
                strokeWidthUnits = if (needsDash) updated.sizeUnits else 0f,
                dashPolyline = dashPts,
            )
            val idx = cur.strokes.indexOfFirst { it.id == updated.id }
            val list = if (idx >= 0) cur.strokes.toPersistentList().set(idx, item) else cur.strokes
            cur.copy(
                strokes = list,
                selectionBoundsWorld = Rect2D(updated.bounds.xMin, updated.bounds.yMin, updated.bounds.xMax, updated.bounds.yMax),
                shapeHandlesWorld = ShapeEditor.handles(ShapeState(updated.kind, updated.controlPoints)).toImmutableList(),
                handleItemsWorld = ShapeEditor.handles(ShapeState(updated.kind, updated.controlPoints))
                    .map { RenderHandleItem(it, HandleVisualKind.ENDPOINT) }
                    .toImmutableList(),
            )
        }
    }

    /** Live (uncommitted) stamp rotate/scale/parametric edit: swap sub-strokes & labels in place; Undo/Room only on lift. */
    private fun publishLiveStamp(updated: EngineeringStamp, badge: String?) {
        _pageRenderState.update { cur ->
            val firstIdx = cur.strokes.indexOfFirst { it.id == updated.id }
            val newItems = updated.render.mapIndexed { idx, subStroke ->
                RenderStrokeItem(
                    id = updated.id,
                    displayStroke = displayInkMapper.mapStroke(
                        strokeId = "${updated.id}:$idx",
                        stroke = subStroke,
                        trueColorArgb = updated.trueColorArgb,
                        paper = cur.effectivePaper,
                        layer = InkLayer.INK,
                    ),
                    layer = InkLayer.INK,
                    minX = updated.bounds.xMin,
                    minY = updated.bounds.yMin,
                    maxX = updated.bounds.xMax,
                    maxY = updated.bounds.yMax,
                )
            }
            val list = if (firstIdx >= 0) {
                val filtered = cur.strokes.filterNot { it.id == updated.id }
                val insertAt = firstIdx.coerceIn(0, filtered.size)
                (filtered.subList(0, insertAt) + newItems + filtered.subList(insertAt, filtered.size)).toImmutableList()
            } else {
                cur.strokes
            }
            val displayColorArgb = displayInkMapper.mapColor(updated.trueColorArgb, cur.effectivePaper, InkLayer.INK)
            val contrastColorArgb = TriangleLabelColorPolicy.displayLabelColorFor(updated.trueColorArgb, cur.effectivePaper)
            val updatedLabels = StampLibrary.worldLabels(
                kind = updated.kind,
                anchor = updated.anchor,
                rotationDeg = updated.rotationDeg,
                scale = updated.scale,
                mirrored = updated.mirrored,
                params = updated.params,
            ).map { lbl ->
                RenderStampLabel(
                    stampId = updated.id,
                    text = lbl.text,
                    worldX = lbl.position.x,
                    worldY = lbl.position.y,
                    rotationDeg = lbl.rotationDeg,
                    fontSizeUnits = lbl.fontSizeUnits,
                    colorArgb = if (lbl.useHighContrastColor) contrastColorArgb else displayColorArgb,
                    isInteractiveLabel = lbl.isInteractiveLabel,
                )
            }
            val mergedLabels = (cur.stampLabels.filterNot { it.stampId == updated.id } + updatedLabels).toImmutableList()
            val updatedCards = if (updated.kind == StampKind.MATH_FORMULA_CARD) {
                val cardItem = updated.toMathFormulaCardRenderItem(cur.effectivePaper)
                if (cardItem != null) {
                    val idx = cur.mathFormulaCards.indexOfFirst { it.id == updated.id }
                    if (idx >= 0) cur.mathFormulaCards.toPersistentList().set(idx, cardItem)
                    else (cur.mathFormulaCards + cardItem).toImmutableList()
                } else {
                    cur.mathFormulaCards
                }
            } else {
                cur.mathFormulaCards
            }
            cur.copy(
                strokes = list,
                mathFormulaCards = updatedCards,
                stampLabels = mergedLabels,
                selectionBoundsWorld = Rect2D(updated.bounds.xMin, updated.bounds.yMin, updated.bounds.xMax, updated.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(updated),
                handleItemsWorld = stampHandleItems(updated),
                isSingleStampSelected = true,
                rotationHandleWorld = stampRotationHandle(updated),
                transformBadgeText = badge,
            )
        }
    }

    /** Live (uncommitted) image resize/rotate edit: swap render item in place; Undo/Room only on lift. */
    private fun publishLiveImage(updated: PlacedImage, badge: String?) {
        _pageRenderState.update { cur ->
            val item = updated.toRenderItem()
            val idx = cur.images.indexOfFirst { it.id == updated.id }
            val list = if (idx >= 0) cur.images.toPersistentList().set(idx, item) else cur.images
            cur.copy(
                images = list,
                selectionBoundsWorld = Rect2D(updated.bounds.xMin, updated.bounds.yMin, updated.bounds.xMax, updated.bounds.yMax),
                shapeHandlesWorld = imageCornerHandles(updated),
                handleItemsWorld = imageHandleItems(updated),
                isSingleStampSelected = false,
                isSingleImageSelected = true,
                isSingleTextBoxSelected = false,
                rotationHandleWorld = imageRotationHandle(updated),
                transformBadgeText = badge,
            )
        }
    }

    /** Live (uncommitted) sticky note corner resize: swap render item in place; Undo/Room only on lift. */
    private fun publishLiveStickyNote(updated: StickyNoteElement) {
        _pageRenderState.update { cur ->
            val item = updated.toRenderItem()
            val idx = cur.stickyNotes.indexOfFirst { it.id == updated.id }
            val list = if (idx >= 0) cur.stickyNotes.toPersistentList().set(idx, item) else cur.stickyNotes
            cur.copy(
                stickyNotes = list,
                selectionBoundsWorld = Rect2D(updated.bounds.xMin, updated.bounds.yMin, updated.bounds.xMax, updated.bounds.yMax),
                shapeHandlesWorld = stickyNoteCornerHandles(updated),
                handleItemsWorld = stickyNoteHandleItems(updated),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                isSingleStickyNoteSelected = true,
                rotationHandleWorld = null,
            )
        }
    }

    /** Live (uncommitted) text box width resize / rotate edit: swap render item in place; Undo/Room only on lift. */
    private fun publishLiveTextBox(updated: TextBox, badge: String?) {
        _pageRenderState.update { cur ->
            val item = updated.toRenderItem(cur.effectivePaper)
            val idx = cur.textBoxes.indexOfFirst { it.id == updated.id }
            val list = if (idx >= 0) cur.textBoxes.toPersistentList().set(idx, item) else cur.textBoxes
            cur.copy(
                textBoxes = list,
                selectionBoundsWorld = Rect2D(updated.bounds.xMin, updated.bounds.yMin, updated.bounds.xMax, updated.bounds.yMax),
                shapeHandlesWorld = textBoxWidthHandles(updated),
                handleItemsWorld = textBoxHandleItems(updated),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = true,
                rotationHandleWorld = textBoxRotationHandle(updated),
                transformBadgeText = badge,
            )
        }
    }

    fun deleteSelection() {
        val page = activePage ?: return
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) return
        val before = history.current
        val after = before.copy(
            strokes = before.strokes.filterNot { it.id in selectedIds }.toPersistentList(),
            shapes = before.shapes.filterNot { it.id in selectedIds }.toPersistentList(),
            stamps = before.stamps.filterNot { it.id in selectedIds }.toPersistentList(),
            images = before.images.filterNot { it.id in selectedIds }.toPersistentList(),
            textBoxes = before.textBoxes.filterNot { it.id in selectedIds }.toPersistentList(),
            stickyNotes = before.stickyNotes.filterNot { it.id in selectedIds }.toPersistentList(),
        )
        clearSelection()
        commitMutation(page.id, before, after)
    }

    fun recolorSelection(newColorArgb: Int) {
        val page = activePage ?: return
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) return
        val before = history.current
        val now = clock.nowMillis()
        val after = before.copy(
            strokes = before.strokes.map { item ->
                if (item.id in selectedIds) {
                    val recoloredBrush = item.stroke.brush.copyWithComposeColor(Color(newColorArgb))
                    item.copy(
                        stroke = item.stroke.copy(brush = recoloredBrush),
                        trueColorArgb = newColorArgb,
                    )
                } else {
                    item
                }
            }.toPersistentList(),
            shapes = before.shapes.map { shape ->
                if (shape.id in selectedIds) {
                    rebuildShape(shape, shape.kind, shape.controlPoints, now, colorArgb = newColorArgb)
                } else {
                    shape
                }
            }.toPersistentList(),
            stamps = before.stamps.map { stamp ->
                if (stamp.id in selectedIds) {
                    rebuildStamp(stamp, colorArgb = newColorArgb, now = now)
                } else {
                    stamp
                }
            }.toPersistentList(),
            textBoxes = before.textBoxes.map { tb ->
                if (tb.id in selectedIds) {
                    tb.copy(trueColorArgb = newColorArgb, updatedAt = now)
                } else {
                    tb
                }
            }.toPersistentList(),
        )
        commitMutation(page.id, before, after)
    }

    fun clearSelectionIfActive(): Boolean {
        val hasSel = _chromeState.value.hasSelection || _pageRenderState.value.selectedStrokeIds.isNotEmpty()
        if (!hasSel) return false
        clearSelection()
        return true
    }

    fun clearSelection() {
        isDraggingSelection = false
        lassoDragStartWorld = null
        lassoPolygonPoints.clear()
        activeHandleIndex = -1
        handleDragBase = null
        liveShape = null
        stampTransformMode = StampTransformMode.NONE
        stampParamHandleIndex = -1
        stampDragBase = null
        liveStamp = null
        imageTransformMode = ImageTransformMode.NONE
        imageCornerIndex = -1
        imageDragBase = null
        liveImage = null
        textBoxTransformMode = TextBoxTransformMode.NONE
        textBoxHandleIndex = -1
        textBoxDragBase = null
        liveTextBox = null
        stickyNoteTransformMode = StickyNoteTransformMode.NONE
        stickyNoteCornerIndex = -1
        stickyNoteDragBase = null
        liveStickyNote = null
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = persistentSetOf(),
                selectionBoundsWorld = null,
                shapeHandlesWorld = persistentListOf(),
                handleItemsWorld = persistentListOf(),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                isSingleStickyNoteSelected = false,
                rotationHandleWorld = null,
                transformBadgeText = null,
                lassoDragOffsetWorld = Point2D(0f, 0f),
                activeLassoPolygonWorld = persistentListOf(),
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = false,
                selectedStampInfo = null,
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectedStickyNoteInfo = null,
                selectionSummary = null,
                croppingImage = null,
                isEditingDimensionLabel = false,
            )
        }
    }

    // --- Universal Internal & External Clipboard Engine (Phase 3B) ---

    fun copySelectionToInternalClipboard(showFeedback: Boolean = true) {
        val page = activePage ?: return
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) return
        val content = history.current
        viewModelScope.launch {
            val payload = withContext(defaultDispatcher) {
                buildClipboardPayloadFromSelection(content, selectedIds)
            } ?: return@launch
            val serialized = withContext(defaultDispatcher) {
                ClipboardEngine.serialize(payload)
            }
            appClipboardStore.set(
                InternalClipboardEntry(
                    sourcePageId = page.id,
                    payloadJson = serialized,
                    itemCount = payload.itemCount,
                    copiedAtMs = clock.nowMillis(),
                ),
            )
            if (showFeedback) {
                val noun = if (payload.itemCount == 1) "item" else "items"
                showTransientMessage("Copied ${payload.itemCount} $noun")
            }
        }
    }

    fun cutSelection() {
        val page = activePage ?: return
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) return
        val before = history.current
        viewModelScope.launch {
            val payload = withContext(defaultDispatcher) {
                buildClipboardPayloadFromSelection(before, selectedIds)
            } ?: return@launch
            val serialized = withContext(defaultDispatcher) {
                ClipboardEngine.serialize(payload)
            }
            appClipboardStore.set(
                InternalClipboardEntry(
                    sourcePageId = page.id,
                    payloadJson = serialized,
                    itemCount = payload.itemCount,
                    copiedAtMs = clock.nowMillis(),
                ),
            )
            val after = before.copy(
                strokes = before.strokes.filterNot { it.id in selectedIds }.toPersistentList(),
                shapes = before.shapes.filterNot { it.id in selectedIds }.toPersistentList(),
                stamps = before.stamps.filterNot { it.id in selectedIds }.toPersistentList(),
                images = before.images.filterNot { it.id in selectedIds }.toPersistentList(),
                textBoxes = before.textBoxes.filterNot { it.id in selectedIds }.toPersistentList(),
            )
            clearSelection()
            commitMutation(page.id, before, after)
            val noun = if (payload.itemCount == 1) "item" else "items"
            showTransientMessage("Cut ${payload.itemCount} $noun")
        }
    }

    fun duplicateSelection() {
        val page = activePage ?: return
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) return
        val before = history.current
        viewModelScope.launch {
            val payload = withContext(defaultDispatcher) {
                buildClipboardPayloadFromSelection(before, selectedIds)
            } ?: return@launch
            val delta = ClipboardEngine.computePasteTranslation(
                payload = payload,
                samePage = true,
                targetCenterWorld = Point2D(page.widthUnits * 0.5f, page.heightUnits * 0.5f),
                pageWidthUnits = page.logicalWidthUnits,
                pageHeightUnits = page.logicalHeightUnits,
                samePageOffsetUnits = 50f,
            )
            val now = clock.nowMillis()
            val (clonedContent, newIds, newBounds) = withContext(defaultDispatcher) {
                materializeClipboardPayload(
                    base = before,
                    payload = payload,
                    dx = delta.x,
                    dy = delta.y,
                    now = now,
                )
            }
            applyPastedContent(page.id, before, clonedContent, newIds, newBounds)
        }
    }

    fun pasteFromInternalClipboard(viewportCenterWorld: Point2D): Boolean {
        val page = activePage ?: return false
        val entry = appClipboardStore.current() ?: return false
        val before = history.current
        viewModelScope.launch {
            val payload = withContext(defaultDispatcher) {
                ClipboardEngine.deserialize(entry.payloadJson)
            }
            if (payload == null || payload.isEmpty) {
                showTransientMessage("Clipboard is empty")
                return@launch
            }
            val samePage = entry.sourcePageId == page.id
            val delta = ClipboardEngine.computePasteTranslation(
                payload = payload,
                samePage = samePage,
                targetCenterWorld = viewportCenterWorld,
                pageWidthUnits = page.logicalWidthUnits,
                pageHeightUnits = page.logicalHeightUnits,
                samePageOffsetUnits = 50f,
            )
            val now = clock.nowMillis()
            val (pastedContent, newIds, newBounds) = withContext(defaultDispatcher) {
                materializeClipboardPayload(
                    base = before,
                    payload = payload,
                    dx = delta.x,
                    dy = delta.y,
                    now = now,
                )
            }
            applyPastedContent(page.id, before, pastedContent, newIds, newBounds)
        }
        return true
    }

    fun insertPastedTextBox(
        rawText: String,
        viewportCenterWorld: Point2D,
    ) {
        val cleaned = rawText.trimEnd()
        if (cleaned.isBlank()) {
            showTransientMessage("Clipboard text is empty")
            return
        }
        val page = activePage ?: return
        commitEditingTextBox()
        val state = _chromeState.value
        val rawColor = state.activePenSlot?.colorArgb
            ?: state.penSlots.firstOrNull()?.colorArgb
            ?: ArchNoteInkPalette.INK_BLACK
        val trueColor = if (rawColor == ArchNoteInkPalette.HIGHLIGHT_LEMON) ArchNoteInkPalette.INK_BLACK else rawColor
        val width = TextBoxDefaults.DEFAULT_WIDTH_UNITS.coerceAtMost((page.widthUnits - 80f).coerceAtLeast(240f))
        val fontSize = TextBoxDefaults.DEFAULT_FONT_SIZE_UNITS
        val height = TextBoxCanvasRenderer.measureHeightUnits(
            text = cleaned,
            boxWidthUnits = width,
            fontKey = TextBoxFontStyle.DEFAULT_FAMILY,
            fontSizeUnits = fontSize,
            alignment = TextBoxAlignment.AUTO,
            directionMode = TextBoxDirectionMode.AUTO,
        ).coerceIn(TextBoxDefaults.DEFAULT_HEIGHT_UNITS, page.heightUnits * 0.75f)
        val x = (viewportCenterWorld.x - width * 0.5f).coerceIn(40f, (page.widthUnits - width - 40f).coerceAtLeast(40f))
        val y = (viewportCenterWorld.y - height * 0.5f).coerceIn(40f, (page.heightUnits - height - 40f).coerceAtLeast(40f))
        val now = clock.nowMillis()
        val z = nextZIndex++
        val placed = rebuildTextBox(
            box = TextBox(
                id = UuidV7.next(now + z),
                zIndex = z,
                bounds = ImmutableBox.fromTwoPoints(ImmutableVec(x, y), ImmutableVec(x + width, y + height)),
                x = x,
                y = y,
                width = width,
                height = height,
                rotationDeg = 0f,
                text = cleaned,
                fontKey = TextBoxFontStyle.DEFAULT_FAMILY,
                fontSizeUnits = fontSize,
                trueColorArgb = trueColor,
                alignment = TextBoxAlignment.AUTO,
                directionMode = TextBoxDirectionMode.AUTO,
                updatedAt = now,
            ),
            frame = TextBoxFrame(x, y, width, height, 0f),
            now = now,
        )
        val before = history.current
        val after = before.copy(textBoxes = before.textBoxes.add(placed))
        selectSingleTextBoxState(placed, after)
        commitMutation(page.id, before, after)
    }

    suspend fun exportSelectionAsPngUri(): String? {
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) return null
        val bounds = _pageRenderState.value.selectionBoundsWorld ?: return null
        val content = history.current
        val selStrokes = content.strokes.filter { it.id in selectedIds }
        val selShapes = content.shapes.filter { it.id in selectedIds }
        val selStamps = content.stamps.filter { it.id in selectedIds }
        val selImages = content.images.filter { it.id in selectedIds }
        val selTextBoxes = content.textBoxes.filter { it.id in selectedIds }
        return withContext(defaultDispatcher) {
            SelectionPngRenderer.renderToCachePngUri(
                context = appContext,
                boundsWorld = bounds,
                strokes = selStrokes,
                shapes = selShapes,
                stamps = selStamps,
                images = selImages,
                textBoxes = selTextBoxes,
                textureStore = textureStore,
                imageBitmapCache = imageBitmapCache,
                nowMillis = clock.nowMillis(),
            )
        }
    }

    private fun buildClipboardPayloadFromSelection(
        content: PageContent,
        selectedIds: Set<String>,
    ): ClipboardPayload? {
        val strokes = content.strokes.filter { it.id in selectedIds }
        val shapes = content.shapes.filter { it.id in selectedIds }
        val stamps = content.stamps.filter { it.id in selectedIds }
        val images = content.images.filter { it.id in selectedIds }
        val textBoxes = content.textBoxes.filter { it.id in selectedIds }
        val allRects = buildList {
            strokes.forEach { add(Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)) }
            shapes.forEach { add(Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)) }
            stamps.forEach { add(Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)) }
            images.forEach { add(Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)) }
            textBoxes.forEach { add(Rect2D(it.bounds.xMin, it.bounds.yMin, it.bounds.xMax, it.bounds.yMax)) }
        }
        val union = Rect2D.unionOf(allRects) ?: return null
        val b64 = Base64.getEncoder()
        return ClipboardPayload(
            version = 1,
            boundsLeft = union.left,
            boundsTop = union.top,
            boundsRight = union.right,
            boundsBottom = union.bottom,
            strokes = strokes.map { s ->
                ClipStroke(
                    brushKind = s.brushKind,
                    brushFamilyId = s.brushFamilyId,
                    trueColorArgb = s.trueColorArgb,
                    sizeUnits = s.sizeUnits,
                    epsilon = s.epsilon,
                    lineStyle = s.lineStyle,
                    layer = s.layer,
                    zOrder = s.zIndex,
                    inputsBase64 = b64.encodeToString(StrokeCodec.encodeInputs(s.stroke.inputs)),
                )
            },
            shapes = shapes.map { sh ->
                ClipShape(
                    kind = sh.kind,
                    controlPoints = sh.controlPoints.map { ClipPoint(it.x, it.y) },
                    rotationDeg = sh.rotationDeg,
                    brushKind = sh.brushKind,
                    trueColorArgb = sh.trueColorArgb,
                    sizeUnits = sh.sizeUnits,
                    lineStyle = sh.lineStyle,
                    fillArgb = sh.fillArgb,
                    arrowHeadUnits = sh.arrowHeadUnits,
                    zOrder = sh.zIndex,
                )
            },
            stamps = stamps.map { st ->
                ClipStamp(
                    kind = st.kind,
                    anchorX = st.anchor.x,
                    anchorY = st.anchor.y,
                    rotationDeg = st.rotationDeg,
                    scale = st.scale,
                    mirrored = st.mirrored,
                    params = st.params,
                    trueColorArgb = st.trueColorArgb,
                    zOrder = st.zIndex,
                )
            },
            images = images.map { img ->
                ClipImage(
                    mediaSha256 = img.mediaSha256,
                    filePath = img.filePath,
                    x = img.x,
                    y = img.y,
                    width = img.width,
                    height = img.height,
                    rotationDeg = img.rotationDeg,
                    cropLeft = img.crop.left,
                    cropTop = img.crop.top,
                    cropRight = img.crop.right,
                    cropBottom = img.crop.bottom,
                    cropPolygon = img.crop.freehandPolygon?.map { ClipPoint(it.x, it.y) },
                    zOrder = img.zIndex,
                )
            },
            textBoxes = textBoxes.map { tb ->
                ClipTextBox(
                    x = tb.x,
                    y = tb.y,
                    width = tb.width,
                    height = tb.height,
                    rotationDeg = tb.rotationDeg,
                    text = tb.text,
                    fontKey = tb.fontKey,
                    fontSizeUnits = tb.fontSizeUnits,
                    colorArgb = tb.trueColorArgb,
                    alignment = tb.alignment,
                    directionMode = tb.directionMode,
                    zOrder = tb.zIndex,
                )
            },
        )
    }

    private fun materializeClipboardPayload(
        base: PageContent,
        payload: ClipboardPayload,
        dx: Float,
        dy: Float,
        now: Long,
    ): MaterializedPaste {
        val shifted = ClipboardEngine.translatePayload(payload, dx, dy)
        val (zMap, nextZ) = ClipboardEngine.reallocateZIndices(shifted, nextZIndex)
        nextZIndex = nextZ
        val b64Dec = Base64.getDecoder()
        val createdIds = HashSet<String>(shifted.itemCount)
        val createdRects = ArrayList<Rect2D>(shifted.itemCount)
        var uuidSeq = 0L

        fun allocId(): String = UuidV7.next(now + (++uuidSeq))

        val addedStrokes = shifted.strokes.mapNotNull { cs ->
            val rawBytes = runCatching { b64Dec.decode(cs.inputsBase64) }.getOrNull() ?: return@mapNotNull null
            val rawStroke = StrokeCodec.decodeStroke(
                bytes = rawBytes,
                brushRegistry = brushRegistry,
                familyId = cs.brushFamilyId,
                colorArgb = cs.trueColorArgb,
                sizeUnits = cs.sizeUnits,
                epsilon = cs.epsilon,
            ) ?: return@mapNotNull null
            val translated = if (dx != 0f || dy != 0f) {
                GeometryStrokeFactory.translateStroke(rawStroke, dx, dy)
            } else {
                rawStroke
            }
            val box = strokeBox(translated, ImmutableBox.fromCenterAndDimensions(ImmutableVec(0f, 0f), 1f, 1f))
            val id = allocId()
            val z = zMap[cs.zOrder] ?: (nextZIndex++)
            createdIds.add(id)
            createdRects.add(Rect2D(box.xMin, box.yMin, box.xMax, box.yMax))
            InkStroke(
                id = id,
                zIndex = z,
                bounds = box,
                stroke = translated,
                brushKind = cs.brushKind,
                brushFamilyId = cs.brushFamilyId,
                trueColorArgb = cs.trueColorArgb,
                sizeUnits = cs.sizeUnits,
                epsilon = cs.epsilon,
                lineStyle = cs.lineStyle,
                layer = cs.layer,
                createdAt = now,
            )
        }

        val addedShapes = shifted.shapes.mapNotNull { csh ->
            runCatching {
                val pts = csh.controlPoints.map { Point2D(it.x, it.y) }
                if (!ShapeGeometry.isValidPointCount(csh.kind, pts.size) ||
                    pts.any { !it.x.isFinite() || !it.y.isFinite() }
                ) {
                    return@runCatching null
                }
                val safeArrowHead = csh.arrowHeadUnits?.takeIf { it.isFinite() && it > 0f }
                val brush = brushRegistry.createBrush(csh.brushKind, csh.lineStyle, csh.trueColorArgb, csh.sizeUnits).second
                val render = GeometryStrokeFactory.createPolylineStroke(
                    ShapeGeometry.polyline(csh.kind, pts, safeArrowHead),
                    brush,
                )
                val box = strokeBox(render, ImmutableBox.fromCenterAndDimensions(ImmutableVec(0f, 0f), 1f, 1f))
                val id = allocId()
                val z = zMap[csh.zOrder] ?: (nextZIndex++)
                createdIds.add(id)
                createdRects.add(Rect2D(box.xMin, box.yMin, box.xMax, box.yMax))
                VectorShape(
                    id = id,
                    zIndex = z,
                    bounds = box,
                    kind = csh.kind,
                    controlPoints = pts,
                    rotationDeg = csh.rotationDeg,
                    brushKind = csh.brushKind,
                    trueColorArgb = csh.trueColorArgb,
                    sizeUnits = csh.sizeUnits,
                    lineStyle = csh.lineStyle,
                    fillArgb = csh.fillArgb,
                    arrowHeadUnits = safeArrowHead,
                    render = render,
                    updatedAt = now,
                )
            }.getOrNull()
        }

        val addedStamps = shifted.stamps.map { cst ->
            val anchor = Point2D(cst.anchorX, cst.anchorY)
            val polylines = StampLibrary.worldPolylines(
                kind = cst.kind,
                anchor = anchor,
                rotationDeg = cst.rotationDeg,
                scale = cst.scale,
                mirrored = cst.mirrored,
                params = cst.params,
            )
            val render = GeometryStrokeFactory.createStampStrokes(
                polylines = polylines,
                brushKind = cst.params.brushKind,
                lineStyle = cst.params.lineStyle,
                trueColorArgb = cst.trueColorArgb,
                baseSizeUnits = cst.params.sizeUnits,
                brushRegistry = brushRegistry,
            )
            val box = GeometryStrokeFactory.unionBounds(
                render,
                ImmutableBox.fromCenterAndDimensions(ImmutableVec(anchor.x, anchor.y), 120f, 120f),
            )
            val id = allocId()
            val z = zMap[cst.zOrder] ?: (nextZIndex++)
            createdIds.add(id)
            createdRects.add(Rect2D(box.xMin, box.yMin, box.xMax, box.yMax))
            EngineeringStamp(
                id = id,
                zIndex = z,
                bounds = box,
                kind = cst.kind,
                anchor = anchor,
                rotationDeg = cst.rotationDeg,
                scale = cst.scale,
                mirrored = cst.mirrored,
                params = cst.params,
                trueColorArgb = cst.trueColorArgb,
                render = render,
                updatedAt = now,
            )
        }

        val addedImages = shifted.images.map { cimg ->
            val frame = ImageFrame(cimg.x, cimg.y, cimg.width, cimg.height, cimg.rotationDeg)
            val b = ImageGeometry.worldBounds(frame)
            val box = ImmutableBox.fromTwoPoints(ImmutableVec(b.left, b.top), ImmutableVec(b.right, b.bottom))
            val id = allocId()
            val z = zMap[cimg.zOrder] ?: (nextZIndex++)
            createdIds.add(id)
            createdRects.add(b)
            PlacedImage(
                id = id,
                zIndex = z,
                bounds = box,
                mediaSha256 = cimg.mediaSha256,
                filePath = cimg.filePath,
                x = cimg.x,
                y = cimg.y,
                width = cimg.width,
                height = cimg.height,
                rotationDeg = cimg.rotationDeg,
                crop = ImageCrop(
                    left = cimg.cropLeft,
                    top = cimg.cropTop,
                    right = cimg.cropRight,
                    bottom = cimg.cropBottom,
                    freehandPolygon = cimg.cropPolygon?.map { Point2D(it.x, it.y) },
                ),
                updatedAt = now,
            )
        }

        val addedTextBoxes = shifted.textBoxes.map { ctb ->
            val frame = TextBoxFrame(ctb.x, ctb.y, ctb.width, ctb.height, ctb.rotationDeg)
            val b = TextBoxGeometry.worldBounds(frame)
            val box = ImmutableBox.fromTwoPoints(ImmutableVec(b.left, b.top), ImmutableVec(b.right, b.bottom))
            val id = allocId()
            val z = zMap[ctb.zOrder] ?: (nextZIndex++)
            createdIds.add(id)
            createdRects.add(b)
            TextBox(
                id = id,
                zIndex = z,
                bounds = box,
                x = ctb.x,
                y = ctb.y,
                width = ctb.width,
                height = ctb.height,
                rotationDeg = ctb.rotationDeg,
                text = ctb.text,
                fontKey = ctb.fontKey,
                fontSizeUnits = ctb.fontSizeUnits,
                trueColorArgb = ctb.colorArgb,
                alignment = ctb.alignment,
                directionMode = ctb.directionMode,
                updatedAt = now,
            )
        }

        val merged = base.copy(
            strokes = base.strokes.addAll(addedStrokes),
            shapes = base.shapes.addAll(addedShapes),
            stamps = base.stamps.addAll(addedStamps),
            images = base.images.addAll(addedImages),
            textBoxes = base.textBoxes.addAll(addedTextBoxes),
        )
        return MaterializedPaste(
            content = merged,
            createdIds = createdIds.toImmutableSet(),
            unionBounds = Rect2D.unionOf(createdRects),
        )
    }

    private suspend fun applyPastedContent(
        pageId: String,
        before: PageContent,
        after: PageContent,
        newIds: ImmutableSet<String>,
        unionBounds: Rect2D?,
    ) {
        if (newIds.isEmpty()) return
        history.push(after)
        lastToolByMode[_chromeState.value.workspaceMode] = ActiveTool.LASSO
        val selStampInfo = selectedStampInfoFor(after, newIds)
        val selImageInfo = selectedImageInfoFor(after, newIds)
        val selTextBoxInfo = selectedTextBoxInfoFor(after, newIds)
        val selSummary = selectionSummaryFor(after, newIds)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = newIds,
                selectionBoundsWorld = unionBounds,
                shapeHandlesWorld = handlesFor(after, newIds),
                handleItemsWorld = handleItemsFor(after, newIds),
                isSingleStampSelected = selStampInfo != null,
                isSingleImageSelected = selImageInfo != null,
                isSingleTextBoxSelected = selTextBoxInfo != null,
                rotationHandleWorld = rotationHandleFor(after, newIds),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                activeTool = ActiveTool.LASSO,
                hasSelection = true,
                selectedStampInfo = selStampInfo,
                selectedImageInfo = selImageInfo,
                selectedTextBoxInfo = selTextBoxInfo,
                selectionSummary = selSummary,
                isEditingDimensionLabel = false,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
            )
        }
        val diff = PageDiff.between(
            pageId = pageId,
            previous = before,
            current = after,
            nextZIndex = nextZIndex,
        )
        pageRepository.enqueueDiff(diff)
        publishRenderState(
            content = after,
            updatedSelectionBounds = unionBounds,
            updateSelectionBounds = true,
            resetLassoDragOffset = true,
        )
    }

    // --- Vector shape helpers ---

    private fun strokeBox(stroke: Stroke, fallback: ImmutableBox): ImmutableBox {
        val raw = stroke.shape.computeBoundingBox() ?: return fallback
        return ImmutableBox.fromTwoPoints(ImmutableVec(raw.xMin, raw.yMin), ImmutableVec(raw.xMax, raw.yMax))
    }

    /** Re-synthesizes the TRUE-colour render stroke from parametric control points (ADR-09). */
    private fun rebuildShape(
        shape: VectorShape,
        kind: com.archnote.core.model.ShapeKind,
        points: List<Point2D>,
        now: Long,
        colorArgb: Int = shape.trueColorArgb,
    ): VectorShape = runCatching {
        if (!ShapeGeometry.isValidPointCount(kind, points.size) ||
            points.any { !it.x.isFinite() || !it.y.isFinite() }
        ) {
            return@runCatching shape
        }
        val safeArrowHead = shape.arrowHeadUnits?.takeIf { it.isFinite() && it > 0f }
        val brush = brushRegistry.createBrush(shape.brushKind, shape.lineStyle, colorArgb, shape.sizeUnits).second
        val render = GeometryStrokeFactory.createPolylineStroke(
            ShapeGeometry.polyline(kind, points, safeArrowHead),
            brush,
        )
        shape.copy(
            kind = kind,
            controlPoints = points,
            rotationDeg = ShapeGeometry.rotationDeg(kind, points),
            trueColorArgb = colorArgb,
            arrowHeadUnits = safeArrowHead,
            render = render,
            bounds = strokeBox(render, shape.bounds),
            updatedAt = now,
        )
    }.getOrDefault(shape)

    private fun translateShape(shape: VectorShape, dx: Float, dy: Float): VectorShape {
        val moved = GeometryStrokeFactory.translateStroke(shape.render, dx, dy)
        return shape.copy(
            controlPoints = shape.controlPoints.map { Point2D(it.x + dx, it.y + dy) },
            render = moved,
            bounds = strokeBox(
                moved,
                ImmutableBox.fromTwoPoints(
                    ImmutableVec(shape.bounds.xMin + dx, shape.bounds.yMin + dy),
                    ImmutableVec(shape.bounds.xMax + dx, shape.bounds.yMax + dy),
                ),
            ),
            updatedAt = clock.nowMillis(),
        )
    }

    private fun rebuildStamp(
        stamp: EngineeringStamp,
        anchor: Point2D = stamp.anchor,
        rotationDeg: Float = stamp.rotationDeg,
        scale: Float = stamp.scale,
        mirrored: Boolean = stamp.mirrored,
        params: StampParams = stamp.params,
        colorArgb: Int = stamp.trueColorArgb,
        now: Long = clock.nowMillis(),
    ): EngineeringStamp {
        val polylines = StampLibrary.worldPolylines(
            kind = stamp.kind,
            anchor = anchor,
            rotationDeg = rotationDeg,
            scale = scale,
            mirrored = mirrored,
            params = params,
        )
        val strokes = GeometryStrokeFactory.createStampStrokes(
            polylines = polylines,
            brushKind = params.brushKind,
            lineStyle = params.lineStyle,
            trueColorArgb = colorArgb,
            baseSizeUnits = params.sizeUnits,
            brushRegistry = brushRegistry,
        )
        val fallbackBounds = if (stamp.kind == StampKind.MATH_FORMULA_CARD) {
            val wb = StampLibrary.worldBounds(
                kind = stamp.kind,
                anchor = anchor,
                rotationDeg = rotationDeg,
                scale = scale,
                mirrored = mirrored,
                params = params,
            )
            ImmutableBox.fromTwoPoints(ImmutableVec(wb.left, wb.top), ImmutableVec(wb.right, wb.bottom))
        } else {
            stamp.bounds
        }
        return stamp.copy(
            anchor = anchor,
            rotationDeg = rotationDeg,
            scale = scale,
            mirrored = mirrored,
            params = params,
            trueColorArgb = colorArgb,
            render = strokes,
            bounds = GeometryStrokeFactory.unionBounds(strokes, fallbackBounds),
            updatedAt = now,
        )
    }

    private fun translateStamp(stamp: EngineeringStamp, dx: Float, dy: Float): EngineeringStamp {
        val movedStrokes = stamp.render.map { GeometryStrokeFactory.translateStroke(it, dx, dy) }
        return stamp.copy(
            anchor = Point2D(stamp.anchor.x + dx, stamp.anchor.y + dy),
            render = movedStrokes,
            bounds = GeometryStrokeFactory.unionBounds(
                movedStrokes,
                ImmutableBox.fromTwoPoints(
                    ImmutableVec(stamp.bounds.xMin + dx, stamp.bounds.yMin + dy),
                    ImmutableVec(stamp.bounds.xMax + dx, stamp.bounds.yMax + dy),
                ),
            ),
            updatedAt = clock.nowMillis(),
        )
    }

    // --- Linear Undo / Redo ---

    fun undo() {
        commitEditingTextBox()
        autoMathJob?.cancel()
        clearMathPreview()
        _chromeState.update { it.copy(mathSuggestion = null) }
        val page = activePage ?: return
        val before = history.current
        if (!history.canUndo && page.id == undoableAddedPageId && pages.size > 1 && before.strokes.isEmpty() && before.shapes.isEmpty() && before.stamps.isEmpty() && before.images.isEmpty() && before.textBoxes.isEmpty()) {
            undoableAddedPageId = null
            deleteCurrentPage()
            showTransientMessage("Removed new page")
            return
        }
        val after = history.undo() ?: return
        mathEquationLinks.pruneToPresentStrokes(page.id, after.strokes.map { it.id }.toSet())
        clearSelection()
        persistAndPublish(page.id, before, after)
    }

    fun redo() {
        commitEditingTextBox()
        autoMathJob?.cancel()
        clearMathPreview()
        _chromeState.update { it.copy(mathSuggestion = null) }
        val page = activePage ?: return
        val before = history.current
        val after = history.redo() ?: return
        mathEquationLinks.pruneToPresentStrokes(page.id, after.strokes.map { it.id }.toSet())
        clearSelection()
        persistAndPublish(page.id, before, after)
    }

    private fun commitMutation(pageId: String, before: PageContent, after: PageContent) {
        history.push(after)
        persistAndPublish(pageId, before, after)
    }

    private fun persistAndPublish(pageId: String, before: PageContent, after: PageContent) {
        _chromeState.update {
            it.copy(
                canUndo = history.canUndo,
                canRedo = history.canRedo,
            )
        }
        val diff = PageDiff.between(
            pageId = pageId,
            previous = before,
            current = after,
            nextZIndex = nextZIndex,
        )
        pageRepository.enqueueDiff(diff)
        viewModelScope.launch {
            publishRenderState(after)
        }
        scheduleOfflineSearchIndexing(pageId, after)
    }

    private fun scheduleOfflineSearchIndexing(pageId: String, content: PageContent) {
        val textContents = content.textBoxes.map { it.text }.filter { it.isNotBlank() }
        val stickyContents = content.stickyNotes.map { it.text }.filter { it.isNotBlank() }
        val outlineTitles = _chromeState.value.outlineEntries
            .filter { it.pageId == pageId }
            .map { it.title }
        val version = nextZIndex
        viewModelScope.launch {
            runCatching {
                searchRepository.indexPageTextSources(
                    pageId = pageId,
                    textBoxContents = textContents,
                    stickyNoteContents = stickyContents,
                    outlineTitles = outlineTitles,
                    contentVersion = version,
                )
            }
        }
        val inkStrokes = content.strokes.filter { it.layer == InkLayer.INK }
        handwritingIndexJob?.cancel()
        if (inkStrokes.isEmpty()) {
            viewModelScope.launch {
                runCatching {
                    searchRepository.indexPageHandwriting(pageId, emptyList(), null, version)
                }
            }
            return
        }
        handwritingIndexJob = viewModelScope.launch {
            delay(1800L)
            val timedStrokes = withContext(defaultDispatcher) {
                inkStrokes.mapNotNull { strokeItem ->
                    val pts = GeometryStrokeFactory.strokeTimedPoints(strokeItem.stroke)
                    if (pts.isEmpty()) {
                        null
                    } else {
                        TimedInkStroke(
                            pts.map { p ->
                                TimedInkPoint(
                                    x = p.x,
                                    y = p.y,
                                    timestampMs = strokeItem.createdAt + p.elapsedTimeMs,
                                )
                            },
                        )
                    }
                }
            }
            if (timedStrokes.isEmpty()) return@launch
            val recognized = offlineMathEngine.recognizeHandwritingForSearch(timedStrokes)
            if (recognized.isNotEmpty()) {
                runCatching {
                    searchRepository.indexPageHandwriting(
                        pageId = pageId,
                        recognizedLines = recognized,
                        languageTag = "en-US",
                        contentVersion = version,
                    )
                }
            }
        }
    }

    // --- In-Document Search (Phase 6A) ---

    fun toggleDocumentSearch() {
        val next = !_chromeState.value.isDocumentSearchVisible
        if (!next) {
            closeDocumentSearch()
        } else {
            _chromeState.update { it.copy(isDocumentSearchVisible = true) }
        }
    }

    fun closeDocumentSearch() {
        documentSearchJob?.cancel()
        _chromeState.update {
            it.copy(
                isDocumentSearchVisible = false,
                documentSearchQuery = "",
                documentSearchHits = persistentListOf(),
                documentSearchCurrentIndex = 0,
            )
        }
    }

    fun updateDocumentSearchQuery(query: String) {
        _chromeState.update { it.copy(documentSearchQuery = query) }
        documentSearchJob?.cancel()
        val nbId = activeNotebook?.id
        if (query.isBlank() || nbId.isNullOrBlank()) {
            _chromeState.update {
                it.copy(documentSearchHits = persistentListOf(), documentSearchCurrentIndex = 0)
            }
            return
        }
        documentSearchJob = viewModelScope.launch {
            delay(120L)
            val hits = searchRepository.searchInNotebook(nbId, query)
            _chromeState.update {
                it.copy(
                    documentSearchHits = hits.toImmutableList(),
                    documentSearchCurrentIndex = 0,
                )
            }
            if (hits.isNotEmpty()) {
                goToPage(hits.first().pageIndex)
            }
        }
    }

    fun nextDocumentSearchHit() {
        val state = _chromeState.value
        val hits = state.documentSearchHits
        if (hits.isEmpty()) return
        val nextIdx = (state.documentSearchCurrentIndex + 1) % hits.size
        _chromeState.update { it.copy(documentSearchCurrentIndex = nextIdx) }
        goToPage(hits[nextIdx].pageIndex)
    }

    fun previousDocumentSearchHit() {
        val state = _chromeState.value
        val hits = state.documentSearchHits
        if (hits.isEmpty()) return
        val prevIdx = (state.documentSearchCurrentIndex - 1 + hits.size) % hits.size
        _chromeState.update { it.copy(documentSearchCurrentIndex = prevIdx) }
        goToPage(hits[prevIdx].pageIndex)
    }

    // --- Offline Handwritten Math Solver (Phase 4A: Auto '=' + Lasso Calculate) ---

    fun onCanvasStylusDown() {
        autoMathJob?.cancel()
        clearMathPreview()
        if (_chromeState.value.mathSuggestion != null) {
            _chromeState.update { it.copy(mathSuggestion = null) }
        }
    }

    fun setMathAnswerInsertMode(mode: MathAnswerInsertMode) {
        viewModelScope.launch {
            settingsRepository.setMathAnswerInsertMode(mode)
        }
        if (mode == MathAnswerInsertMode.INSERT_AUTOMATICALLY && pendingMathPreview != null) {
            acceptMathPreview()
        }
    }

    fun acceptMathPreview() {
        val preview = pendingMathPreview ?: return
        val page = activePage ?: return
        if (preview.pageId != page.id) {
            clearMathPreview()
            return
        }
        clearMathPreview()
        commitSynthesizedAnswerStrokes(
            pageId = page.id,
            trueStrokes = preview.trueStrokes,
            brushKind = preview.brushKind,
            brushFamilyId = preview.brushFamilyId,
            trueColorArgb = preview.trueColorArgb,
            sizeUnits = preview.sizeUnits,
            epsilon = preview.epsilon,
            replaceAnswerStrokeIds = preview.replaceAnswerStrokeIds,
            equalsStrokeIds = preview.equalsStrokeIds,
            expressionStrokeIds = preview.expressionStrokeIds,
            equalsBounds = preview.equalsBounds,
            expressionBounds = preview.expressionBounds,
            existingGroupId = preview.existingGroupId,
            rawExpression = preview.rawExpression,
            formattedResult = preview.formattedResult,
            animateDrawOn = false,
        )
    }

    private fun clearMathPreview() {
        pendingMathPreview = null
        if (_pageRenderState.value.mathAnswerPreview != null) {
            _pageRenderState.update { it.copy(mathAnswerPreview = null) }
        }
    }

    fun downloadMathModel() {
        viewModelScope.launch {
            offlineMathEngine.downloadModel()
        }
    }

    fun dismissMathModelBanner() {
        _chromeState.update { it.copy(isMathBannerDismissedForSession = true) }
    }

    fun setAutoMathSolverEnabled(enabled: Boolean) {
        if (!enabled) {
            autoMathJob?.cancel()
            clearMathPreview()
            _chromeState.update { it.copy(mathSuggestion = null) }
        }
        viewModelScope.launch {
            settingsRepository.setAutoMathSolverEnabled(enabled)
        }
    }

    fun toggleMathAngleMode() {
        val next = if (_chromeState.value.settings.mathAngleMode == MathAngleMode.DEG) {
            MathAngleMode.RAD
        } else {
            MathAngleMode.DEG
        }
        setMathAngleMode(next)
    }

    fun setTriangleLabelOutputMode(mode: TriangleLabelOutputMode) {
        viewModelScope.launch {
            settingsRepository.setTriangleLabelOutputMode(mode)
        }
    }

    fun setMathAngleMode(mode: MathAngleMode) {
        viewModelScope.launch {
            settingsRepository.setMathAngleMode(mode)
        }
        val preview = pendingMathPreview ?: return
        val page = activePage ?: return
        if (preview.pageId != page.id) return
        val reEvaluated = offlineMathEvaluator.evaluateForPage(
            pageId = page.id,
            rawExpression = preview.rawExpression,
            registry = offlineMathEngine.variableRegistry,
            angleMode = mode,
            requireOperator = preview.source == MathSuggestionSource.AUTO_EQUALS,
            autoRegisterAssignment = false,
        ) ?: return
        if (reEvaluated.formattedResult == preview.formattedResult) return
        viewModelScope.launch {
            val brush = brushRegistry.createBrushByPersistedColumns(
                familyId = preview.brushFamilyId,
                colorArgb = preview.trueColorArgb,
                sizeUnits = preview.sizeUnits,
                epsilon = preview.epsilon,
            )
            val (trueStrokes, bounds) = withContext(defaultDispatcher) {
                val batches = HandwrittenMathStrokeSynthesizer.synthesizePointBatches(
                    text = reEvaluated.formattedResult,
                    style = preview.style,
                    pageWidthUnits = page.widthUnits,
                    pageHeightUnits = page.heightUnits,
                )
                batches.map { HandwrittenMathStrokeSynthesizer.buildInkStroke(it, brush) } to
                    batches.map { it.bounds }
            }
            val union = Rect2D.unionOf(bounds) ?: return@launch
            val paper = _chromeState.value.effectivePaper
            val previewId = UuidV7.next(clock.nowMillis())
            val displayStrokes = trueStrokes.mapIndexed { idx, s ->
                displayInkMapper.mapStroke(
                    strokeId = "${previewId}_$idx",
                    stroke = s,
                    trueColorArgb = preview.trueColorArgb,
                    paper = paper,
                    layer = InkLayer.INK,
                )
            }
            pendingMathPreview = preview.copy(
                id = previewId,
                formattedResult = reEvaluated.formattedResult,
                trueStrokes = trueStrokes,
                strokeBounds = bounds,
                unionBoundsWorld = union,
            )
            _pageRenderState.update {
                it.copy(
                    mathAnswerPreview = RenderMathAnswerPreview(
                        id = previewId,
                        displayStrokes = displayStrokes.toImmutableList(),
                        strokeBounds = bounds.toImmutableList(),
                        unionBoundsWorld = union,
                    ),
                )
            }
        }
    }

    fun dismissMathSuggestion() {
        autoMathJob?.cancel()
        clearMathPreview()
        _chromeState.update { it.copy(mathSuggestion = null) }
    }

    fun calculateSelectedStrokes() {
        val state = _chromeState.value
        if (state.workspaceMode != WorkspaceMode.ENGINEERING) return
        if (state.mathModelStatus == MathModelStatus.Downloading) {
            showTransientMessage("Offline math model is downloading…")
            return
        }
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) {
            showTransientMessage("Select handwritten math strokes first")
            return
        }
        val snapshot = history.current
        val selectedInk = snapshot.strokes.filter { it.id in selectedIds && it.layer == InkLayer.INK }
        if (selectedInk.isEmpty()) {
            showTransientMessage("Select handwritten math strokes first")
            return
        }

        val angleMode = state.settings.mathAngleMode
        val pageId = activePage?.id ?: return
        syncPageVariablesFromTextBoxes(pageId, snapshot.textBoxes)
        autoMathJob?.cancel()
        autoMathJob = mathPipelineScope.launch {
            try {
                val geometries = selectedInk.map { it.toMathGeometry() }
                val prep = EqualsSignDetector.prepareLassoSelection(geometries) ?: run {
                    withContext(Dispatchers.Main.immediate) {
                        showTransientMessage("No valid math expression recognized")
                    }
                    return@launch
                }
                val byId = selectedInk.associateBy { it.id }
                val primaryStrokes = prep.expressionStrokeIds.mapNotNull { byId[it] }
                val primaryTimed = buildTimedInkStrokes(primaryStrokes)
                val allTimed = if (prep.trailingEqualsIds.isNotEmpty()) {
                    buildTimedInkStrokes(selectedInk)
                } else {
                    emptyList()
                }
                val unselectedInk = snapshot.strokes.filter { it.layer == InkLayer.INK && it.id !in selectedIds }
                val aboveAssignments = collectAssignmentLinesAbove(
                    inkStrokes = unselectedInk,
                    aboveY = prep.selectionBounds.top,
                    excludeIds = selectedIds,
                )

                var outcome = offlineMathEngine.recognizeAndEvaluateForPage(
                    pageId = pageId,
                    strokes = primaryTimed,
                    angleMode = angleMode,
                    requireOperator = false,
                    assignmentLinesAbove = aboveAssignments,
                )
                if (outcome is MathRecognitionOutcome.NoValidExpression && allTimed.isNotEmpty()) {
                    outcome = offlineMathEngine.recognizeAndEvaluateForPage(
                        pageId = pageId,
                        strokes = allTimed,
                        angleMode = angleMode,
                        requireOperator = false,
                    )
                }

                withContext(Dispatchers.Main.immediate) {
                    if (activePage?.id != pageId) return@withContext
                    when (outcome) {
                        is MathRecognitionOutcome.Success -> {
                            clearSelection()
                            val eval = outcome.result
                            val page = activePage ?: return@withContext
                            val exprInk = prep.expressionStrokeIds.mapNotNull { byId[it] }.ifEmpty { selectedInk }
                            val eqInk = prep.trailingEqualsIds.mapNotNull { byId[it] }
                            val anchorBounds = Rect2D.unionOf(eqInk.map { it.toMathGeometry().bounds })
                                ?: prep.selectionBounds
                            val exprBounds = Rect2D.unionOf(exprInk.map { it.toMathGeometry().bounds })
                                ?: prep.selectionBounds
                            deliverSynthesizedMathAnswer(
                                page = page,
                                source = MathSuggestionSource.LASSO_CALC,
                                eval = eval,
                                expressionStrokes = exprInk,
                                equalsStrokeIds = prep.trailingEqualsIds,
                                equalsBounds = anchorBounds,
                                expressionBounds = exprBounds,
                                replaceAnswerStrokeIds = emptySet(),
                                existingGroupId = null,
                            )
                        }
                        MathRecognitionOutcome.ModelNotDownloaded -> {
                            showTransientMessage("Download offline math model in Math (=) or Settings")
                        }
                        MathRecognitionOutcome.NoValidExpression, is MathRecognitionOutcome.Error -> {
                            showTransientMessage("No valid math expression recognized")
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("ArchNoteMath", "Lasso math evaluation failed", t)
                runCatching {
                    withContext(Dispatchers.Main.immediate) {
                        showTransientMessage("Math evaluation failed")
                    }
                }
            }
        }
    }

    private fun handleRemovedStrokesForMathLinks(pageId: String, removedIds: Set<String>) {
        val affected = mathEquationLinks.onStrokesRemoved(pageId, removedIds)
        val state = _chromeState.value
        if (affected.isNotEmpty() &&
            state.workspaceMode == WorkspaceMode.ENGINEERING &&
            state.settings.autoMathSolverEnabled &&
            state.mathModelStatus != MathModelStatus.Downloading
        ) {
            scheduleLinkedEquationReEvaluation(pageId, affected.first())
        }
    }

    private fun scheduleLinkedEquationReEvaluation(
        pageId: String,
        link: MathEquationLink,
    ) {
        autoMathJob?.cancel()
        autoMathJob = mathPipelineScope.launch {
            try {
                delay(550L)
                val (snapshot, angleMode, page) = withContext(Dispatchers.Main.immediate) {
                    val currentState = _chromeState.value
                    val active = activePage
                    if (active == null ||
                        active.id != pageId ||
                        currentState.workspaceMode != WorkspaceMode.ENGINEERING ||
                        !currentState.settings.autoMathSolverEnabled
                    ) {
                        return@withContext null
                    }
                    Triple(history.current, currentState.settings.mathAngleMode, active)
                } ?: return@launch

                val inkOnly = snapshot.strokes.filter { it.layer == InkLayer.INK }
                syncPageVariablesFromTextBoxes(pageId, snapshot.textBoxes)

                val otherSolvedIds = withContext(Dispatchers.Main.immediate) {
                    mathEquationLinks.solvedStrokeIdsForPage(pageId, exceptGroupId = link.groupId)
                }
                val excludedForThisEquation = otherSolvedIds + link.answerStrokeIds
                val geometries = inkOnly.map { it.toMathGeometry() }
                val detected = EqualsSignDetector.gatherExpressionForEquals(
                    strokesInOrder = geometries,
                    equalsStrokeIds = link.equalsStrokeIds,
                    excludeStrokeIds = excludedForThisEquation,
                ) ?: return@launch
                val byId = inkOnly.associateBy { it.id }
                val exprStrokes = detected.expressionStrokeIds.mapNotNull { byId[it] }
                if (exprStrokes.isEmpty()) return@launch
                val excludeForAssignments = (detected.equalsStrokeIds + detected.expressionStrokeIds + link.answerStrokeIds).toSet()
                val aboveAssignments = collectAssignmentLinesAbove(
                    inkStrokes = inkOnly,
                    aboveY = detected.equalsBounds.top,
                    excludeIds = excludeForAssignments,
                )
                val timedStrokes = buildTimedInkStrokes(exprStrokes)
                val boundsById = inkOnly.associate { s ->
                    s.id to Rect2D(s.bounds.xMin, s.bounds.yMin, s.bounds.xMax, s.bounds.yMax)
                }
                val precedingLink = mathEquationLinks.findPrecedingSolvedLinkOnLine(
                    pageId = pageId,
                    expressionBounds = detected.expressionBounds,
                    lineHeight = detected.estimatedLineHeightUnits,
                    strokeBoundsById = boundsById,
                )

                val outcome = offlineMathEngine.recognizeAndEvaluateForPage(
                    pageId = pageId,
                    strokes = timedStrokes,
                    angleMode = angleMode,
                    requireOperator = true,
                    assignmentLinesAbove = aboveAssignments,
                    precedingAnswerValue = precedingLink?.lastFormattedResult,
                )
                withContext(Dispatchers.Main.immediate) {
                    if (activePage?.id != pageId || _chromeState.value.workspaceMode != WorkspaceMode.ENGINEERING) {
                        return@withContext
                    }
                    if (outcome is MathRecognitionOutcome.Success) {
                        val eval = outcome.result
                        if (eval.formattedResult == link.lastFormattedResult &&
                            link.answerStrokeIds.all { ansId -> history.current.strokes.any { it.id == ansId } }
                        ) {
                            mathEquationLinks.registerLink(
                                link.copy(
                                    expressionStrokeIds = detected.expressionStrokeIds.toSet(),
                                    expressionBounds = detected.expressionBounds,
                                    lastEvaluatedExpression = eval.rawExpression,
                                ),
                            )
                            return@withContext
                        }
                        deliverSynthesizedMathAnswer(
                            page = page,
                            source = MathSuggestionSource.AUTO_EQUALS,
                            eval = eval,
                            expressionStrokes = exprStrokes,
                            equalsStrokeIds = detected.equalsStrokeIds,
                            equalsBounds = detected.equalsBounds,
                            expressionBounds = detected.expressionBounds,
                            replaceAnswerStrokeIds = link.answerStrokeIds,
                            existingGroupId = link.groupId,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("ArchNoteMath", "Live equation update failed", t)
            }
        }
    }

    private fun scheduleAutoEqualsEvaluation(
        pageId: String,
        allStrokes: List<InkStroke>,
    ) {
        autoMathJob?.cancel()
        val inkOnly = allStrokes.filter { it.layer == InkLayer.INK }
        if (inkOnly.size < 3) return

        autoMathJob = mathPipelineScope.launch {
            try {
                delay(550L)
                val (snapshot, angleMode, page, solvedIds) = withContext(Dispatchers.Main.immediate) {
                    val currentState = _chromeState.value
                    val active = activePage
                    if (active == null ||
                        active.id != pageId ||
                        currentState.workspaceMode != WorkspaceMode.ENGINEERING ||
                        !currentState.settings.autoMathSolverEnabled
                    ) {
                        return@withContext null
                    }
                    Tuple4(
                        history.current,
                        currentState.settings.mathAngleMode,
                        active,
                        mathEquationLinks.solvedStrokeIdsForPage(pageId),
                    )
                } ?: return@launch

                syncPageVariablesFromTextBoxes(pageId, snapshot.textBoxes)
                val liveInkOnly = snapshot.strokes.filter { it.layer == InkLayer.INK }
                if (liveInkOnly.size < 3) return@launch

                val geometries = liveInkOnly.map { it.toMathGeometry() }
                val detected = EqualsSignDetector.detectTrailingEquals(
                    strokesInOrder = geometries,
                    excludeStrokeIds = solvedIds,
                ) ?: return@launch
                val byId = liveInkOnly.associateBy { it.id }
                val exprStrokes = detected.expressionStrokeIds.mapNotNull { byId[it] }
                if (exprStrokes.isEmpty()) return@launch
                val exclude = (detected.equalsStrokeIds + detected.expressionStrokeIds).toSet()
                val aboveAssignments = collectAssignmentLinesAbove(
                    inkStrokes = liveInkOnly,
                    aboveY = detected.equalsBounds.top,
                    excludeIds = exclude,
                )
                val timedStrokes = buildTimedInkStrokes(exprStrokes)
                val boundsById = liveInkOnly.associate { s ->
                    s.id to Rect2D(s.bounds.xMin, s.bounds.yMin, s.bounds.xMax, s.bounds.yMax)
                }
                val precedingLink = mathEquationLinks.findPrecedingSolvedLinkOnLine(
                    pageId = pageId,
                    expressionBounds = detected.expressionBounds,
                    lineHeight = detected.estimatedLineHeightUnits,
                    strokeBoundsById = boundsById,
                )

                val outcome = offlineMathEngine.recognizeAndEvaluateForPage(
                    pageId = pageId,
                    strokes = timedStrokes,
                    angleMode = angleMode,
                    requireOperator = true,
                    assignmentLinesAbove = aboveAssignments,
                    precedingAnswerValue = precedingLink?.lastFormattedResult,
                )
                withContext(Dispatchers.Main.immediate) {
                    if (activePage?.id != pageId || _chromeState.value.workspaceMode != WorkspaceMode.ENGINEERING) {
                        return@withContext
                    }
                    if (outcome is MathRecognitionOutcome.Success) {
                        deliverSynthesizedMathAnswer(
                            page = page,
                            source = MathSuggestionSource.AUTO_EQUALS,
                            eval = outcome.result,
                            expressionStrokes = exprStrokes,
                            equalsStrokeIds = detected.equalsStrokeIds,
                            equalsBounds = detected.equalsBounds,
                            expressionBounds = detected.expressionBounds,
                            replaceAnswerStrokeIds = emptySet(),
                            existingGroupId = null,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("ArchNoteMath", "Auto '=' evaluation failed", t)
            }
        }
    }

    private suspend fun deliverSynthesizedMathAnswer(
        page: Page,
        source: MathSuggestionSource,
        eval: MathEvalResult,
        expressionStrokes: List<InkStroke>,
        equalsStrokeIds: List<String>,
        equalsBounds: Rect2D,
        expressionBounds: Rect2D,
        replaceAnswerStrokeIds: Set<String>,
        existingGroupId: String?,
    ) {
        val state = _chromeState.value
        val refStroke = expressionStrokes.lastOrNull { it.layer == InkLayer.INK }
        val brushKind: BrushKind
        val brushFamilyId: String
        val trueColorArgb: Int
        val sizeUnits: Float
        val epsilon: Float

        if (refStroke != null) {
            brushKind = refStroke.brushKind
            brushFamilyId = if (refStroke.lineStyle == LineStyle.SOLID) {
                refStroke.brushFamilyId
            } else {
                brushRegistry.resolveFamilyId(brushKind, LineStyle.SOLID, state.settings.pressureSensitivity)
            }
            trueColorArgb = refStroke.trueColorArgb
            sizeUnits = refStroke.sizeUnits
            epsilon = refStroke.epsilon
        } else {
            val slot = state.activePenSlot ?: state.penSlots.firstOrNull()
            brushKind = slot?.brushKind ?: BrushKind.FOUNTAIN
            sizeUnits = slot?.sizeUnits ?: 3.5f
            trueColorArgb = slot?.colorArgb ?: ArchNoteInkPalette.INK_BLACK
            brushFamilyId = brushRegistry.resolveFamilyId(brushKind, LineStyle.SOLID, state.settings.pressureSensitivity)
            epsilon = brushRegistry.epsilonFor(brushKind, sizeUnits)
        }

        val brush = brushRegistry.createBrushByPersistedColumns(
            familyId = brushFamilyId,
            colorArgb = trueColorArgb,
            sizeUnits = sizeUnits,
            epsilon = epsilon,
        )

        val synthesized = withContext(defaultDispatcher) {
            val style = HandwrittenMathStrokeSynthesizer.analyzeEquationStrokes(
                equationStrokes = expressionStrokes.map { it.stroke },
                equalsBounds = equalsBounds,
                pageWidthUnits = page.widthUnits,
                pageHeightUnits = page.heightUnits,
            )
            val batches = HandwrittenMathStrokeSynthesizer.synthesizePointBatches(
                text = eval.formattedResult,
                style = style,
                pageWidthUnits = page.widthUnits,
                pageHeightUnits = page.heightUnits,
            )
            if (batches.isEmpty()) return@withContext null
            val strokes = batches.map { HandwrittenMathStrokeSynthesizer.buildInkStroke(it, brush) }
            val bounds = batches.map { it.bounds }
            Triple(style, strokes, bounds)
        } ?: return

        val (style, trueStrokes, strokeBounds) = synthesized
        val unionBounds = Rect2D.unionOf(strokeBounds) ?: return
        if (activePage?.id != page.id) return

        when (state.settings.mathAnswerInsertMode) {
            MathAnswerInsertMode.INSERT_AUTOMATICALLY -> {
                clearMathPreview()
                commitSynthesizedAnswerStrokes(
                    pageId = page.id,
                    trueStrokes = trueStrokes,
                    brushKind = brushKind,
                    brushFamilyId = brushFamilyId,
                    trueColorArgb = trueColorArgb,
                    sizeUnits = sizeUnits,
                    epsilon = epsilon,
                    replaceAnswerStrokeIds = replaceAnswerStrokeIds,
                    equalsStrokeIds = equalsStrokeIds,
                    expressionStrokeIds = expressionStrokes.map { it.id }.toSet(),
                    equalsBounds = equalsBounds,
                    expressionBounds = expressionBounds,
                    existingGroupId = existingGroupId,
                    rawExpression = eval.rawExpression,
                    formattedResult = eval.formattedResult,
                    animateDrawOn = true,
                )
            }
            MathAnswerInsertMode.SUGGEST_PREVIEW -> {
                val previewId = UuidV7.next(clock.nowMillis())
                val paper = _chromeState.value.effectivePaper
                val displayStrokes = trueStrokes.mapIndexed { idx, s ->
                    displayInkMapper.mapStroke(
                        strokeId = "${previewId}_$idx",
                        stroke = s,
                        trueColorArgb = trueColorArgb,
                        paper = paper,
                        layer = InkLayer.INK,
                    )
                }
                pendingMathPreview = PendingMathPreviewData(
                    id = previewId,
                    pageId = page.id,
                    source = source,
                    rawExpression = eval.rawExpression,
                    formattedResult = eval.formattedResult,
                    equalsStrokeIds = equalsStrokeIds,
                    expressionStrokeIds = expressionStrokes.map { it.id }.toSet(),
                    equalsBounds = equalsBounds,
                    expressionBounds = expressionBounds,
                    replaceAnswerStrokeIds = replaceAnswerStrokeIds,
                    existingGroupId = existingGroupId,
                    style = style,
                    brushKind = brushKind,
                    brushFamilyId = brushFamilyId,
                    trueColorArgb = trueColorArgb,
                    sizeUnits = sizeUnits,
                    epsilon = epsilon,
                    trueStrokes = trueStrokes,
                    strokeBounds = strokeBounds,
                    unionBoundsWorld = unionBounds,
                )
                _pageRenderState.update {
                    it.copy(
                        mathAnswerPreview = RenderMathAnswerPreview(
                            id = previewId,
                            displayStrokes = displayStrokes.toImmutableList(),
                            strokeBounds = strokeBounds.toImmutableList(),
                            unionBoundsWorld = unionBounds,
                        ),
                    )
                }
            }
        }
    }

    private fun commitSynthesizedAnswerStrokes(
        pageId: String,
        trueStrokes: List<Stroke>,
        brushKind: BrushKind,
        brushFamilyId: String,
        trueColorArgb: Int,
        sizeUnits: Float,
        epsilon: Float,
        replaceAnswerStrokeIds: Set<String>,
        equalsStrokeIds: List<String>,
        expressionStrokeIds: Set<String>,
        equalsBounds: Rect2D,
        expressionBounds: Rect2D,
        existingGroupId: String?,
        rawExpression: String,
        formattedResult: String,
        animateDrawOn: Boolean,
    ) {
        if (trueStrokes.isEmpty()) return
        val now = clock.nowMillis()
        val newInkStrokes = trueStrokes.map { s ->
            val rawBox = s.shape.computeBoundingBox()
            val box = if (rawBox != null) {
                ImmutableBox.fromTwoPoints(
                    ImmutableVec(rawBox.xMin, rawBox.yMin),
                    ImmutableVec(rawBox.xMax, rawBox.yMax),
                )
            } else {
                ImmutableBox.fromCenterAndDimensions(ImmutableVec(0f, 0f), 1f, 1f)
            }
            val z = nextZIndex++
            InkStroke(
                id = UuidV7.next(now + z),
                zIndex = z,
                bounds = box,
                stroke = s,
                brushKind = brushKind,
                brushFamilyId = brushFamilyId,
                trueColorArgb = trueColorArgb,
                sizeUnits = sizeUnits,
                epsilon = epsilon,
                lineStyle = LineStyle.SOLID,
                layer = InkLayer.INK,
                createdAt = now,
            )
        }
        val newIds = newInkStrokes.map { it.id }

        val before = history.current
        val baseStrokes = if (replaceAnswerStrokeIds.isNotEmpty()) {
            before.strokes.filterNot { it.id in replaceAnswerStrokeIds }.toPersistentList()
        } else {
            before.strokes
        }
        val after = before.copy(strokes = baseStrokes.addAll(newInkStrokes))

        val synthesizedAnswerBounds = newInkStrokes
            .map { s -> Rect2D(s.bounds.xMin, s.bounds.yMin, s.bounds.xMax, s.bounds.yMax) }
            .reduceOrNull { acc, rect ->
                Rect2D(
                    left = minOf(acc.left, rect.left),
                    top = minOf(acc.top, rect.top),
                    right = maxOf(acc.right, rect.right),
                    bottom = maxOf(acc.bottom, rect.bottom),
                )
            }

        if (equalsStrokeIds.isNotEmpty()) {
            mathEquationLinks.registerLink(
                MathEquationLink(
                    groupId = existingGroupId ?: UuidV7.next(now),
                    pageId = pageId,
                    equalsStrokeIds = equalsStrokeIds,
                    expressionStrokeIds = expressionStrokeIds,
                    answerStrokeIds = newIds.toSet(),
                    equalsBounds = equalsBounds,
                    expressionBounds = expressionBounds,
                    lastEvaluatedExpression = rawExpression,
                    lastFormattedResult = formattedResult,
                    answerBounds = synthesizedAnswerBounds,
                ),
            )
        }

        if (animateDrawOn) {
            _pageRenderState.update {
                it.copy(
                    mathAnswerAnimation = RenderMathAnswerAnimation(
                        id = UuidV7.next(now + 1L),
                        orderedStrokeIds = newIds.toImmutableList(),
                        bounds = synthesizedAnswerBounds,
                    ),
                )
            }
        }
        commitMutation(pageId, before, after)
    }

    private data class PendingMathPreviewData(
        val id: String,
        val pageId: String,
        val source: MathSuggestionSource,
        val rawExpression: String,
        val formattedResult: String,
        val equalsStrokeIds: List<String>,
        val expressionStrokeIds: Set<String>,
        val equalsBounds: Rect2D,
        val expressionBounds: Rect2D,
        val replaceAnswerStrokeIds: Set<String>,
        val existingGroupId: String?,
        val style: HandwritingLineStyle,
        val brushKind: BrushKind,
        val brushFamilyId: String,
        val trueColorArgb: Int,
        val sizeUnits: Float,
        val epsilon: Float,
        val trueStrokes: List<Stroke>,
        val strokeBounds: List<Rect2D>,
        val unionBoundsWorld: Rect2D,
    )

    // --- Mechanics Force Decomposition & Right-Triangle Helper (Phase 4B) ---

    fun insertForceHelperResult(
        result: ForceDecompositionResult,
        outputMode: TriangleLabelOutputMode,
        viewportCenterWorld: Point2D,
    ) {
        val page = activePage ?: return
        commitEditingTextBox()
        clearSelection()

        val state = _chromeState.value
        val slot = state.activePenSlot ?: state.penSlots.firstOrNull()
        val rawColor = slot?.colorArgb ?: ArchNoteInkPalette.INK_BLACK
        val trueColor = if (rawColor == ArchNoteInkPalette.HIGHLIGHT_LEMON) ArchNoteInkPalette.INK_BLACK else rawColor
        val brushKind = slot?.brushKind ?: BrushKind.FINELINER
        val sizeUnits = slot?.sizeUnits ?: DinFinelinerWidths.DEFAULT_UNITS

        val dims = ForceTriangleDiagramGeometry.computeForceDimensions(result.angleRad)
        val u = result.unit.suffix
        val angU = result.angleSymbol()
        val showEdgeLabels = outputMode != TriangleLabelOutputMode.SEPARATE_TEXT
        val params = StampParams(
            brushKind = brushKind,
            sizeUnits = sizeUnits,
            lineStyle = LineStyle.SOLID,
            diagramWidthUnits = dims.widthUnits,
            diagramHeightUnits = dims.heightUnits,
            diagramSignX = dims.signX,
            diagramSignY = dims.signY,
            showEdgeLabels = showEdgeLabels,
            labelHypotenuse = "F = ${MechanicsSolver.formatDiagramValue(result.magnitudeF)}$u",
            labelHorizontal = "Fx = ${MechanicsSolver.formatDiagramValue(result.fx)}$u",
            labelVertical = "Fy = ${MechanicsSolver.formatDiagramValue(result.fy)}$u",
            labelAlpha = "α = ${MechanicsSolver.formatDiagramValue(result.displayAngle())}$angU",
        )

        val includeSeparateText = outputMode == TriangleLabelOutputMode.SEPARATE_TEXT ||
            outputMode == TriangleLabelOutputMode.BOTH
        val summary = result.formatSummaryText()
        insertUnifiedDiagram(
            page = page,
            kind = StampKind.FORCE_DIAGRAM,
            params = params,
            trueColor = trueColor,
            viewportCenterWorld = viewportCenterWorld,
            separateSummaryText = if (includeSeparateText) summary else null,
        )
        offlineMathEngine.registerPageVariable(page.id, "F", result.magnitudeF)
    }

    fun insertTriangleHelperResult(
        result: RightTriangleResult,
        outputMode: TriangleLabelOutputMode,
        viewportCenterWorld: Point2D,
    ) {
        val page = activePage ?: return
        commitEditingTextBox()
        clearSelection()

        val state = _chromeState.value
        val slot = state.activePenSlot ?: state.penSlots.firstOrNull()
        val rawColor = slot?.colorArgb ?: ArchNoteInkPalette.INK_BLACK
        val trueColor = if (rawColor == ArchNoteInkPalette.HIGHLIGHT_LEMON) ArchNoteInkPalette.INK_BLACK else rawColor
        val brushKind = slot?.brushKind ?: BrushKind.FINELINER
        val sizeUnits = slot?.sizeUnits ?: DinFinelinerWidths.DEFAULT_UNITS

        val dims = ForceTriangleDiagramGeometry.computeRightTriangleDimensions(result.a, result.b)
        val angU = result.angleSymbol()
        val showEdgeLabels = outputMode != TriangleLabelOutputMode.SEPARATE_TEXT
        val params = StampParams(
            brushKind = brushKind,
            sizeUnits = sizeUnits,
            lineStyle = LineStyle.SOLID,
            diagramWidthUnits = dims.widthUnits,
            diagramHeightUnits = dims.heightUnits,
            diagramSignX = dims.signX,
            diagramSignY = dims.signY,
            showEdgeLabels = showEdgeLabels,
            labelHypotenuse = "c = ${MechanicsSolver.formatDiagramValue(result.c)}",
            labelHorizontal = "b = ${MechanicsSolver.formatDiagramValue(result.b)}",
            labelVertical = "a = ${MechanicsSolver.formatDiagramValue(result.a)}",
            labelAlpha = "α = ${MechanicsSolver.formatDiagramValue(result.alphaDisplay())}$angU",
            labelBeta = "β = ${MechanicsSolver.formatDiagramValue(result.betaDisplay())}$angU",
        )

        val includeSeparateText = outputMode == TriangleLabelOutputMode.SEPARATE_TEXT ||
            outputMode == TriangleLabelOutputMode.BOTH
        val summary = result.formatSummaryText()
        insertUnifiedDiagram(
            page = page,
            kind = StampKind.RIGHT_TRIANGLE_DIAGRAM,
            params = params,
            trueColor = trueColor,
            viewportCenterWorld = viewportCenterWorld,
            separateSummaryText = if (includeSeparateText) summary else null,
        )
        offlineMathEngine.registerPageVariable(page.id, "a", result.a)
        offlineMathEngine.registerPageVariable(page.id, "b", result.b)
        offlineMathEngine.registerPageVariable(page.id, "c", result.c)
    }

    private fun insertUnifiedDiagram(
        page: Page,
        kind: StampKind,
        params: StampParams,
        trueColor: Int,
        viewportCenterWorld: Point2D,
        separateSummaryText: String?,
    ) {
        val state = _chromeState.value
        val halfW = ((params.diagramWidthUnits ?: ForceTriangleDiagramGeometry.DEFAULT_WIDTH_UNITS) * 0.5f)
            .coerceAtLeast(140f)
        val halfH = ((params.diagramHeightUnits ?: ForceTriangleDiagramGeometry.DEFAULT_WIDTH_UNITS * 0.72f) * 0.5f)
            .coerceAtLeast(140f)
        val marginX = (halfW + 80f).coerceAtMost(page.widthUnits * 0.45f)
        val marginY = (halfH + 80f).coerceAtMost(page.heightUnits * 0.45f)

        val anchorOffsetX = if (separateSummaryText != null) -160f else 0f
        val anchor = Point2D(
            (viewportCenterWorld.x + anchorOffsetX).coerceIn(marginX, (page.widthUnits - marginX).coerceAtLeast(marginX)),
            viewportCenterWorld.y.coerceIn(marginY, (page.heightUnits - marginY).coerceAtLeast(marginY)),
        )

        val now = clock.nowMillis()
        val zStamp = nextZIndex++
        val polylines = StampLibrary.worldPolylines(
            kind = kind,
            anchor = anchor,
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
        )
        val strokes = GeometryStrokeFactory.createStampStrokes(
            polylines = polylines,
            brushKind = params.brushKind,
            lineStyle = params.lineStyle,
            trueColorArgb = trueColor,
            baseSizeUnits = params.sizeUnits,
            brushRegistry = brushRegistry,
        )
        val diagramStamp = EngineeringStamp(
            id = UuidV7.next(now + zStamp),
            zIndex = zStamp,
            bounds = GeometryStrokeFactory.unionBounds(
                strokes,
                ImmutableBox.fromCenterAndDimensions(ImmutableVec(anchor.x, anchor.y), halfW * 2f, halfH * 2f),
            ),
            kind = kind,
            anchor = anchor,
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
            trueColorArgb = trueColor,
            render = strokes,
            updatedAt = now,
        )

        val optionalTextBox = if (separateSummaryText != null) {
            val fontSize = TextBoxDefaults.DEFAULT_FONT_SIZE_UNITS
            val boxWidth = 520f.coerceAtMost((page.widthUnits - 80f).coerceAtLeast(240f))
            val boxHeight = TextBoxCanvasRenderer.measureHeightUnits(
                text = separateSummaryText,
                boxWidthUnits = boxWidth,
                fontKey = TextBoxFontStyle.DEFAULT_FAMILY,
                fontSizeUnits = fontSize,
                alignment = TextBoxAlignment.LEFT,
                directionMode = TextBoxDirectionMode.LTR,
            )
            val rightOfDiagram = diagramStamp.bounds.xMax + 90f
            val textX = if (rightOfDiagram + boxWidth <= page.widthUnits - 40f) {
                rightOfDiagram
            } else {
                (diagramStamp.bounds.xMin - boxWidth - 90f)
                    .coerceIn(40f, (page.widthUnits - boxWidth - 40f).coerceAtLeast(40f))
            }
            val textY = (anchor.y - boxHeight * 0.5f)
                .coerceIn(40f, (page.heightUnits - boxHeight - 40f).coerceAtLeast(40f))
            val zText = nextZIndex++
            rebuildTextBox(
                box = TextBox(
                    id = UuidV7.next(now + zText),
                    zIndex = zText,
                    bounds = ImmutableBox.fromTwoPoints(
                        ImmutableVec(textX, textY),
                        ImmutableVec(textX + boxWidth, textY + boxHeight),
                    ),
                    x = textX,
                    y = textY,
                    width = boxWidth,
                    height = boxHeight,
                    rotationDeg = 0f,
                    text = separateSummaryText,
                    fontKey = TextBoxFontStyle.DEFAULT_FAMILY,
                    fontSizeUnits = fontSize,
                    trueColorArgb = trueColor,
                    alignment = TextBoxAlignment.LEFT,
                    directionMode = TextBoxDirectionMode.LTR,
                    updatedAt = now,
                ),
                frame = TextBoxFrame(textX, textY, boxWidth, boxHeight, 0f),
                now = now,
            )
        } else {
            null
        }

        val before = history.current
        val after = before.copy(
            stamps = before.stamps.add(diagramStamp),
            textBoxes = if (optionalTextBox != null) before.textBoxes.add(optionalTextBox) else before.textBoxes,
        )

        // Immediately select the unified diagram so move/scale/rotate/flip handles appear right away.
        val ids = persistentSetOf(diagramStamp.id)
        lastToolByMode[state.workspaceMode] = ActiveTool.LASSO
        val selInfo = stampUiInfo(diagramStamp)
        val summary = selectionSummaryFor(after, ids)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(
                    diagramStamp.bounds.xMin,
                    diagramStamp.bounds.yMin,
                    diagramStamp.bounds.xMax,
                    diagramStamp.bounds.yMax,
                ),
                shapeHandlesWorld = stampScaleHandles(diagramStamp),
                handleItemsWorld = stampHandleItems(diagramStamp),
                isSingleStampSelected = true,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                rotationHandleWorld = stampRotationHandle(diagramStamp),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                activeTool = ActiveTool.LASSO,
                hasSelection = true,
                selectedStampInfo = selInfo,
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectionSummary = summary,
                isEditingDimensionLabel = false,
            )
        }
        commitMutation(page.id, before, after)
    }

    // -------------------------------------------------------------------------
    // Phase 4D: Casio fx-991DEX ClassWiz Engineering Calculator (Zero-IME)
    // -------------------------------------------------------------------------

    private val classWizController = ClassWizController(offlineMathEvaluator)
    private val _classWizState = MutableStateFlow(ClassWizState())
    val classWizState: StateFlow<ClassWizState> = _classWizState.asStateFlow()

    fun onClassWizSelectMode(mode: ClassWizMode) {
        _classWizState.update { classWizController.setMode(it, mode) }
    }

    fun onClassWizKey(key: ClassWizKey) {
        _classWizState.update { classWizController.onKey(it, key) }
    }

    fun onClassWizFocusCalcSlot(path: SlotPath, cursorIndex: Int?) {
        _classWizState.update { classWizController.focusCalcSlot(it, path, cursorIndex) }
    }

    fun onClassWizLoadHistory(item: ClassWizHistoryItem) {
        _classWizState.update { classWizController.loadHistoryItem(it, item) }
    }

    fun onClassWizSelectEqnSubMode(subMode: EqnSubMode) {
        _classWizState.update { classWizController.setEqnSubMode(it, subMode) }
    }

    fun onClassWizFocusEqnCell(index: Int) {
        _classWizState.update { classWizController.focusEqnCell(it, index) }
    }

    fun onClassWizFocusTableSlot(focus: TableFocus) {
        _classWizState.update { classWizController.focusTableSlot(it, focus) }
    }

    fun onClassWizFocusTableFxSlot(path: SlotPath, cursorIndex: Int?) {
        _classWizState.update { classWizController.focusTableFxSlot(it, path, cursorIndex) }
    }

    fun onClassWizSelectConvCategory(category: UnitCategory) {
        _classWizState.update { classWizController.setConvCategory(it, category) }
    }

    fun onClassWizSelectConvFromUnit(unit: EngineeringUnit) {
        _classWizState.update { classWizController.setConvFromUnit(it, unit) }
    }

    fun onClassWizSelectConvToUnit(unit: EngineeringUnit) {
        _classWizState.update { classWizController.setConvToUnit(it, unit) }
    }

    fun onClassWizSwapConvUnits() {
        _classWizState.update { classWizController.swapConvUnits(it) }
    }

    fun onClassWizSendConvToCalc() {
        _classWizState.update { classWizController.sendConvResultToCalc(it) }
    }

    fun buildClassWizInsert2DPayload(): MathFormulaCardPayload? =
        classWizController.buildInsert2DPayload(_classWizState.value)

    fun buildClassWizQuickResultText(): String? =
        classWizController.buildQuickResultText(_classWizState.value)

    /**
     * Inserts the complete 2D formatted expression + `=` + accent-colored answer (or EQN / TABLE)
     * as a unified, world-locked parametric vector element persisted in Room (1-step Undoable).
     */
    fun insertClassWizFormulaCard(viewportCenterWorld: Point2D) {
        val page = activePage ?: return
        val payload = buildClassWizInsert2DPayload() ?: return
        commitEditingTextBox()
        clearSelection()

        val state = _chromeState.value
        val slot = state.activePenSlot ?: state.penSlots.firstOrNull()
        val rawColor = slot?.colorArgb ?: ArchNoteInkPalette.INK_BLACK
        val trueColor = if (rawColor == ArchNoteInkPalette.HIGHLIGHT_LEMON) ArchNoteInkPalette.INK_BLACK else rawColor

        val (widthUnits, heightUnits) = MathFormulaCardRenderer.measureWorldSize(payload)
        val halfW = widthUnits * 0.5f
        val halfH = heightUnits * 0.5f
        val marginX = (halfW + 40f).coerceAtMost(page.logicalWidthUnits * 0.45f)
        val marginY = (halfH + 40f).coerceAtMost(page.logicalHeightUnits * 0.45f)
        val anchor = Point2D(
            viewportCenterWorld.x.coerceIn(marginX, (page.logicalWidthUnits - marginX).coerceAtLeast(marginX)),
            viewportCenterWorld.y.coerceIn(marginY, (page.logicalHeightUnits - marginY).coerceAtLeast(marginY)),
        )

        val params = StampParams(
            brushKind = BrushKind.FINELINER,
            sizeUnits = DinFinelinerWidths.DEFAULT_UNITS,
            lineStyle = LineStyle.SOLID,
            diagramWidthUnits = widthUnits,
            diagramHeightUnits = heightUnits,
            mathFormulaJson = MathFormulaCardCodec.encode(payload),
        )
        val wb = StampLibrary.worldBounds(
            kind = StampKind.MATH_FORMULA_CARD,
            anchor = anchor,
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
        )
        val now = clock.nowMillis()
        val zStamp = nextZIndex++
        val cardStamp = EngineeringStamp(
            id = UuidV7.next(now + zStamp),
            zIndex = zStamp,
            bounds = ImmutableBox.fromTwoPoints(ImmutableVec(wb.left, wb.top), ImmutableVec(wb.right, wb.bottom)),
            kind = StampKind.MATH_FORMULA_CARD,
            anchor = anchor,
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
            trueColorArgb = trueColor,
            render = emptyList(),
            updatedAt = now,
        )

        val before = history.current
        val after = before.copy(stamps = before.stamps.add(cardStamp))
        val ids = persistentSetOf(cardStamp.id)
        lastToolByMode[state.workspaceMode] = ActiveTool.LASSO
        val selInfo = stampUiInfo(cardStamp)
        val summary = selectionSummaryFor(after, ids)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(wb.left, wb.top, wb.right, wb.bottom),
                shapeHandlesWorld = stampScaleHandles(cardStamp),
                handleItemsWorld = stampHandleItems(cardStamp),
                isSingleStampSelected = true,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                rotationHandleWorld = stampRotationHandle(cardStamp),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                activeTool = ActiveTool.LASSO,
                hasSelection = true,
                selectedStampInfo = selInfo,
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectionSummary = summary,
                isEditingDimensionLabel = false,
            )
        }
        commitMutation(page.id, before, after)
    }

    /**
     * Stamps ONLY the final result onto the active page at viewport center as real erasable
     * handwritten `androidx.ink` strokes via [HandwrittenMathStrokeSynthesizer] (1-step Undoable).
     */
    fun insertClassWizInkResult(viewportCenterWorld: Point2D) {
        val page = activePage ?: return
        val resultText = buildClassWizQuickResultText()?.trim()?.takeIf { it.isNotEmpty() } ?: return
        commitEditingTextBox()
        clearSelection()

        val state = _chromeState.value
        val slot = state.activePenSlot ?: state.penSlots.firstOrNull()
        val rawColor = slot?.colorArgb ?: ArchNoteInkPalette.INK_BLACK
        val trueColor = if (rawColor == ArchNoteInkPalette.HIGHLIGHT_LEMON) ArchNoteInkPalette.INK_BLACK else rawColor
        val brushKind = slot?.brushKind ?: BrushKind.FOUNTAIN
        val sizeUnits = (slot?.sizeUnits ?: 5.0f).coerceIn(3.0f, 10.0f)
        val (familyId, trueBrush) = brushRegistry.createBrush(
            kind = brushKind,
            colorArgb = trueColor,
            sizeUnits = sizeUnits,
            lineStyle = LineStyle.SOLID,
            pressureSensitivity = state.settings.pressureSensitivity,
        )

        val capHeight = 76f
        val startX = (viewportCenterWorld.x - (resultText.length * capHeight * 0.30f))
            .coerceIn(48f, (page.widthUnits - 120f).coerceAtLeast(48f))
        val baselineY = viewportCenterWorld.y
            .coerceIn(capHeight + 32f, (page.heightUnits - 40f).coerceAtLeast(capHeight + 32f))

        val style = HandwritingLineStyle(
            startX = startX,
            baselineY = baselineY,
            capHeightUnits = capHeight,
            slantDeg = 4.5f,
            placementSeed = clock.nowMillis(),
        )
        val synthesized = HandwrittenMathStrokeSynthesizer.synthesizeStrokes(
            text = resultText,
            style = style,
            brush = trueBrush,
            pageWidthUnits = page.widthUnits,
            pageHeightUnits = page.heightUnits,
        )
        if (synthesized.isEmpty()) return

        val now = clock.nowMillis()
        val inkStrokes = synthesized.map { stroke ->
            val z = nextZIndex++
            val box = stroke.shape.computeBoundingBox()?.let { b ->
                ImmutableBox.fromTwoPoints(ImmutableVec(b.xMin, b.yMin), ImmutableVec(b.xMax, b.yMax))
            } ?: ImmutableBox.fromCenterAndDimensions(ImmutableVec(startX, baselineY), 40f, capHeight)
            InkStroke(
                id = UuidV7.next(now + z),
                zIndex = z,
                bounds = box,
                stroke = stroke,
                brushKind = brushKind,
                brushFamilyId = familyId,
                trueColorArgb = trueColor,
                sizeUnits = sizeUnits,
                epsilon = trueBrush.epsilon,
                lineStyle = LineStyle.SOLID,
                layer = InkLayer.INK,
                createdAt = now,
            )
        }

        val before = history.current
        var nextList = before.strokes
        for (s in inkStrokes) {
            nextList = nextList.add(s)
        }
        commitMutation(page.id, before, before.copy(strokes = nextList))
    }

    private fun EngineeringStamp.toMathFormulaCardRenderItem(paper: PaperType): RenderMathFormulaCardItem? {
        if (kind != StampKind.MATH_FORMULA_CARD) return null
        val payload = MathFormulaCardCodec.decode(params.mathFormulaJson) ?: return null
        return RenderMathFormulaCardItem(
            id = id,
            zIndex = zIndex,
            anchorX = anchor.x,
            anchorY = anchor.y,
            widthUnits = params.diagramWidthUnits ?: 360f,
            heightUnits = params.diagramHeightUnits ?: 140f,
            scale = scale,
            rotationDeg = rotationDeg,
            payload = payload,
            expressionColorArgb = displayInkMapper.mapColor(trueColorArgb, paper, InkLayer.INK),
            answerAccentColorArgb = MathFormulaCardRenderer.answerAccentColorFor(paper),
            cardBorderColorArgb = MathFormulaCardRenderer.cardBorderColorFor(paper),
            cardFillColorArgb = MathFormulaCardRenderer.cardFillColorFor(paper),
            minX = bounds.xMin,
            minY = bounds.yMin,
            maxX = bounds.xMax,
            maxY = bounds.yMax,
        )
    }

    private fun syncPageVariablesFromTextBoxes(pageId: String, textBoxes: List<TextBox>) {
        for (tb in textBoxes) {
            offlineMathEngine.registerVariablesFromText(pageId, tb.text)
        }
    }

    private fun collectAssignmentLinesAbove(
        inkStrokes: List<InkStroke>,
        aboveY: Float,
        excludeIds: Set<String>,
    ): List<Pair<String, List<TimedInkStroke>>> {
        if (inkStrokes.size < 4) return emptyList()
        val geometries = inkStrokes.map { it.toMathGeometry() }
        val lines = EqualsSignDetector.findInlineAssignmentLinesAbove(
            strokesInOrder = geometries,
            aboveY = aboveY,
            excludeStrokeIds = excludeIds,
        )
        if (lines.isEmpty()) return emptyList()
        val byId = inkStrokes.associateBy { it.id }
        return lines.mapNotNull { line ->
            val strokes = line.lineStrokeIds.mapNotNull { byId[it] }
            if (strokes.isEmpty()) null
            else line.lineStrokeIds.joinToString(":") to buildTimedInkStrokes(strokes)
        }
    }

    private fun formatVariableChip(eval: MathEvalResult): String? {
        val bound = eval.boundVariable
        if (bound != null) return "${bound.name}=${bound.formattedValue}"
        if (eval.usedVariables.isEmpty()) return null
        return eval.usedVariables.joinToString(", ") { "${it.name}=${it.formattedValue}" }
    }

    private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun InkStroke.toMathGeometry(): MathStrokeGeometry {
        val pts = GeometryStrokeFactory.strokeInputPoints(stroke)
        return MathStrokeGeometry(
            id = id,
            points = pts,
            bounds = Rect2D(bounds.xMin, bounds.yMin, bounds.xMax, bounds.yMax),
            createdAtMs = createdAt,
        )
    }

    private fun buildTimedInkStrokes(strokes: List<InkStroke>): List<TimedInkStroke> {
        var timeOffsetMs = 0L
        val result = ArrayList<TimedInkStroke>(strokes.size)
        for (inkStroke in strokes) {
            val rawPts = GeometryStrokeFactory.strokeTimedPoints(inkStroke.stroke)
            if (rawPts.isEmpty()) continue
            val pts = ArrayList<TimedInkPoint>(rawPts.size)
            var maxElapsed = 0L
            for (p in rawPts) {
                val t = p.elapsedTimeMs.coerceAtLeast(0L)
                if (t > maxElapsed) maxElapsed = t
                pts.add(TimedInkPoint(p.x, p.y, timeOffsetMs + t))
            }
            timeOffsetMs += maxElapsed + 60L
            result.add(TimedInkStroke(pts))
        }
        return result
    }

    private fun defaultSizeFor(kind: BrushKind): Float = when (kind) {
        BrushKind.FOUNTAIN -> 6.0f
        BrushKind.BALLPOINT -> 5.0f
        BrushKind.FINELINER -> DinFinelinerWidths.DEFAULT_UNITS
        BrushKind.GRAPHITE -> 5.0f
        BrushKind.HIGHLIGHTER -> 60.0f
    }

    private fun addRecentColor(existing: ImmutableList<Int>, colorArgb: Int): ImmutableList<Int> {
        val list = existing.filter { it != colorArgb }.toMutableList()
        list.add(0, colorArgb)
        return list.take(5).toImmutableList()
    }

    private fun rebuildImage(
        image: PlacedImage,
        frame: ImageFrame,
        crop: ImageCrop = image.crop,
        now: Long = clock.nowMillis(),
    ): PlacedImage {
        val b = ImageGeometry.worldBounds(frame)
        return image.copy(
            x = frame.x,
            y = frame.y,
            width = frame.width,
            height = frame.height,
            rotationDeg = frame.rotationDeg,
            crop = crop,
            bounds = ImmutableBox.fromTwoPoints(ImmutableVec(b.left, b.top), ImmutableVec(b.right, b.bottom)),
            updatedAt = now,
        )
    }

    private fun translateImage(image: PlacedImage, dx: Float, dy: Float): PlacedImage =
        rebuildImage(
            image = image,
            frame = ImageFrame(image.x + dx, image.y + dy, image.width, image.height, image.rotationDeg),
        )

    private fun rebuildTextBox(
        box: TextBox,
        frame: TextBoxFrame,
        now: Long = clock.nowMillis(),
    ): TextBox {
        val b = TextBoxGeometry.worldBounds(frame)
        return box.copy(
            x = frame.x,
            y = frame.y,
            width = frame.width,
            height = frame.height,
            rotationDeg = frame.rotationDeg,
            bounds = ImmutableBox.fromTwoPoints(ImmutableVec(b.left, b.top), ImmutableVec(b.right, b.bottom)),
            updatedAt = now,
        )
    }

    private fun translateTextBox(box: TextBox, dx: Float, dy: Float): TextBox {
        val page = activePage
        val clamped = if (page != null) {
            com.archnote.core.sketch.StickyNoteGeometry.clampFrameToPage(
                x = box.x + dx,
                y = box.y + dy,
                width = box.width,
                height = box.height,
                pageWidthUnits = page.logicalWidthUnits,
                pageHeightUnits = page.logicalHeightUnits,
            )
        } else {
            Point2D(box.x + dx, box.y + dy)
        }
        return rebuildTextBox(
            box = box,
            frame = TextBoxFrame(clamped.x, clamped.y, box.width, box.height, box.rotationDeg),
        )
    }

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
    private data class PublishedLists(
        val strokes: ImmutableList<RenderStrokeItem>,
        val shapeFills: ImmutableList<RenderShapeFillItem>,
        val snapShapes: List<ShapeState>,
        val images: ImmutableList<RenderImageItem>,
        val textBoxes: ImmutableList<RenderTextBoxItem>,
        val stickyNotes: ImmutableList<RenderStickyNoteItem>,
        val mathFormulaCards: ImmutableList<RenderMathFormulaCardItem>,
        val stampLabels: ImmutableList<RenderStampLabel>,
    )
    private data class MovedCollections(
        val strokes: kotlinx.collections.immutable.PersistentList<InkStroke>,
        val shapes: kotlinx.collections.immutable.PersistentList<VectorShape>,
        val stamps: kotlinx.collections.immutable.PersistentList<EngineeringStamp>,
        val images: kotlinx.collections.immutable.PersistentList<PlacedImage>,
        val textBoxes: kotlinx.collections.immutable.PersistentList<TextBox>,
        val stickyNotes: kotlinx.collections.immutable.PersistentList<StickyNoteElement>,
    )
    private data class MaterializedPaste(
        val content: PageContent,
        val createdIds: ImmutableSet<String>,
        val unionBounds: Rect2D?,
    )

    // -------------------------------------------------------------------------
    // Phase 5D: More Menu, Page Actions, Selective Clear, Align Objects,
    // Sticky Notes, and Toolbar Customization
    // -------------------------------------------------------------------------

    fun setReadOnlyMode(enabled: Boolean) {
        if (enabled) {
            commitEditingTextBox()
            commitEditingStickyNote()
            clearSelection()
        }
        _chromeState.update {
            it.copy(
                isReadOnlyMode = enabled,
                isWritingLockActive = if (enabled) false else it.isWritingLockActive,
            )
        }
    }

    fun toggleReadOnlyMode() {
        setReadOnlyMode(!_chromeState.value.isReadOnlyMode)
    }

    fun setWritingLockActive(active: Boolean) {
        if (active) {
            commitEditingTextBox()
            commitEditingStickyNote()
            clearSelection()
        }
        _chromeState.update {
            it.copy(
                isWritingLockActive = active,
                isReadOnlyMode = if (active) false else it.isReadOnlyMode,
            )
        }
    }

    fun toggleWritingLock() {
        setWritingLockActive(!_chromeState.value.isWritingLockActive)
    }

    fun toggleBookmarkCurrentPage() {
        val page = activePage ?: return
        val next = !page.isBookmarked
        val updated = page.copy(isBookmarked = next)
        activePage = updated
        pages = pages.map { if (it.id == page.id) updated else it }
        publishBookmarksAndOutline()
        viewModelScope.launch {
            notebookRepository.updatePageBookmarked(page.id, next)
        }
        _chromeState.update {
            it.copy(transientMessage = if (next) "Page bookmarked" else "Bookmark removed")
        }
    }

    fun copyCurrentPageToClipboard() {
        val page = activePage ?: return
        val content = history.current
        pageClipboardStore.set(
            PageClipboardSnapshot(
                sourcePage = page,
                content = content,
                copiedAtMs = clock.nowMillis(),
            ),
        )
        _chromeState.update {
            it.copy(
                hasCopiedPageInClipboard = true,
                transientMessage = "Page ${page.position + 1} copied",
            )
        }
    }

    fun pasteCopiedPageAfterCurrent() {
        val nb = activeNotebook ?: return
        val current = activePage ?: return
        val snap = pageClipboardStore.current() ?: return
        insertClonedPageAfter(nb.id, current, snap.sourcePage, snap.content, toast = "Page pasted")
    }

    fun duplicateCurrentPage() {
        val nb = activeNotebook ?: return
        val current = activePage ?: return
        val content = history.current
        insertClonedPageAfter(nb.id, current, current, content, toast = "Page duplicated")
    }

    private fun insertClonedPageAfter(
        targetNotebookId: String,
        afterPage: Page,
        templateSource: Page,
        sourceContent: PageContent,
        toast: String,
    ) {
        commitEditingTextBox()
        commitEditingStickyNote()
        viewModelScope.launch {
            pendingPageInsertJob?.join()
            pageRepository.flush()
            val now = clock.nowMillis()
            val newPageId = UuidV7.next(now)
            val insertPos = afterPage.position + 1
            val clonedPage = templateSource.copy(
                id = newPageId,
                notebookId = targetNotebookId,
                position = insertPos,
                isBookmarked = false,
                createdAt = now,
                updatedAt = now,
            )
            notebookRepository.insertPageAtPosition(clonedPage)
            val clonedContent = clonePageContentWithFreshIds(sourceContent, now)
            if (!clonedContent.isEmpty) {
                val diff = PageDiff.between(
                    pageId = newPageId,
                    previous = PageContent(),
                    current = clonedContent,
                    nextZIndex = clonedPage.nextZIndex,
                )
                pageRepository.enqueueDiff(diff)
                pageRepository.flush()
            }
            pages = notebookRepository.getPages(targetNotebookId)
            rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
            val newIdx = pages.indexOfFirst { it.id == newPageId }.coerceAtLeast(0)
            openPageAt(newIdx)
            _chromeState.update { it.copy(transientMessage = toast) }
        }
    }

    private fun clonePageContentWithFreshIds(source: PageContent, now: Long): PageContent {
        var seq = 1L
        fun freshId(): String = UuidV7.next(now + (seq++))
        return PageContent(
            strokes = source.strokes.map { it.copy(id = freshId(), createdAt = now) }.toPersistentList(),
            shapes = source.shapes.map { it.copy(id = freshId(), updatedAt = now) }.toPersistentList(),
            stamps = source.stamps.map { it.copy(id = freshId(), updatedAt = now) }.toPersistentList(),
            images = source.images.map { it.copy(id = freshId(), updatedAt = now) }.toPersistentList(),
            textBoxes = source.textBoxes.map { it.copy(id = freshId(), updatedAt = now) }.toPersistentList(),
            stickyNotes = source.stickyNotes.map { it.copy(id = freshId(), updatedAt = now) }.toPersistentList(),
        )
    }

    fun rotateCurrentPage(deltaDegrees: Int) {
        val page = activePage ?: return
        val nextRotation = PageRotationMath.rotate(page.rotationDegrees, deltaDegrees)
        val updated = page.copy(rotationDegrees = nextRotation)
        activePage = updated
        pages = pages.map { if (it.id == page.id) updated else it }
        viewModelScope.launch {
            notebookRepository.updatePageRotation(page.id, nextRotation)
            rebuildVerticalStackLayout(_chromeState.value.scrollingDirection)
            publishBookmarksAndOutline()
            publishRenderState(history.current)
            _chromeState.update {
                it.copy(
                    currentPageRotationDegrees = nextRotation,
                    transientMessage = "Page rotated (${nextRotation}°)",
                )
            }
        }
    }

    fun addCurrentPageToOutline(title: String) {
        val nb = activeNotebook ?: return
        val page = activePage ?: return
        val cleanTitle = title.trim().ifEmpty { "Page ${_chromeState.value.pageIndex + 1}" }
        viewModelScope.launch {
            notebookRepository.addOutlineEntry(nb.id, page.id, cleanTitle)
            _chromeState.update { it.copy(transientMessage = "Added \"$cleanTitle\" to Outline") }
        }
    }

    fun deleteOutlineEntry(entryId: String) {
        viewModelScope.launch {
            notebookRepository.deleteOutlineEntry(entryId)
        }
    }

    fun jumpToPageById(pageId: String) {
        val idx = pages.indexOfFirst { it.id == pageId }
        if (idx >= 0) {
            goToPage(idx)
        }
    }

    fun deleteSpecificItems(categories: Set<ClearableLayerCategory>) {
        if (categories.isEmpty()) return
        val page = activePage ?: return
        commitEditingTextBox()
        commitEditingStickyNote()
        clearSelection()
        val before = history.current
        val after = SelectiveClearEngine.clearCategories(before, categories)
        if (after == before) {
            _chromeState.update { it.copy(transientMessage = "No matching items on this page") }
            return
        }
        commitMutation(page.id, before, after)
        _chromeState.update { it.copy(transientMessage = "Selected items cleared (Undo available)") }
    }

    fun clearCurrentPage() {
        val page = activePage ?: return
        commitEditingTextBox()
        commitEditingStickyNote()
        clearSelection()
        val before = history.current
        if (before.isEmpty) {
            _chromeState.update { it.copy(transientMessage = "Page is already clear") }
            return
        }
        val after = SelectiveClearEngine.clearAll(before)
        commitMutation(page.id, before, after)
        _chromeState.update { it.copy(transientMessage = "Page cleared (Undo available)") }
    }

    fun setAlignObjectsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAlignObjectsEnabled(enabled)
        }
    }

    fun setToolbarCustomization(customization: ToolbarCustomization) {
        viewModelScope.launch {
            settingsRepository.setToolbarCustomization(customization.normalize())
        }
    }

    fun resetToolbarCustomization() {
        viewModelScope.launch {
            settingsRepository.setToolbarCustomization(ToolbarCustomization.default())
        }
    }

    fun addStickyNote(
        centerWorld: Point2D,
        color: StickyNoteColor = StickyNoteColor.YELLOW,
    ) {
        val page = activePage ?: return
        commitEditingTextBox()
        commitEditingStickyNote()
        clearSelection()
        val now = clock.nowMillis()
        val w = StickyNoteDefaults.DEFAULT_WIDTH_UNITS
        val h = StickyNoteDefaults.DEFAULT_HEIGHT_UNITS
        val x = (centerWorld.x - w * 0.5f).coerceIn(24f, (page.logicalWidthUnits - w - 24f).coerceAtLeast(24f))
        val y = (centerWorld.y - h * 0.5f).coerceIn(24f, (page.logicalHeightUnits - h - 24f).coerceAtLeast(24f))
        val note = StickyNoteElement(
            id = UuidV7.next(now),
            zIndex = nextZIndex++,
            bounds = ImmutableBox.fromTwoPoints(ImmutableVec(x, y), ImmutableVec(x + w, y + h)),
            x = x,
            y = y,
            width = w,
            height = h,
            rotationDeg = 0f,
            text = "",
            color = color,
            fontSizeUnits = StickyNoteDefaults.DEFAULT_FONT_SIZE_UNITS,
            updatedAt = now,
        )
        val before = history.current
        val after = before.copy(stickyNotes = before.stickyNotes.add(note))
        commitMutation(page.id, before, after)
        // Enter world-locked inline edit mode (with draggable top header strip) immediately
        _pageRenderState.update { it.copy(editingStickyNoteId = note.id) }
        _chromeState.update { it.copy(editingStickyNote = note) }
    }

    fun startEditingStickyNote(noteId: String) {
        val note = history.current.stickyNotes.firstOrNull { it.id == noteId } ?: return
        commitEditingTextBox()
        clearSelection()
        _pageRenderState.update { it.copy(editingStickyNoteId = note.id) }
        _chromeState.update { it.copy(editingStickyNote = note) }
    }

    fun startEditingSelectedBody() {
        singleSelectedStickyNote()?.let { sn ->
            startEditingStickyNote(sn.id)
            return
        }
        singleSelectedTextBox()?.let { tb ->
            startEditingTextBox(tb.id)
        }
    }

    fun selectStickyNoteById(noteId: String) {
        val note = history.current.stickyNotes.firstOrNull { it.id == noteId } ?: return
        commitEditingTextBox()
        commitEditingStickyNote()
        selectSingleStickyNoteState(note, history.current)
    }

    fun dragEditingStickyNoteBy(dxWorld: Float, dyWorld: Float) {
        val current = _chromeState.value.editingStickyNote ?: return
        val page = activePage
        val clamped = if (page != null) {
            com.archnote.core.sketch.StickyNoteGeometry.clampFrameToPage(
                x = current.x + dxWorld,
                y = current.y + dyWorld,
                width = current.width,
                height = current.height,
                pageWidthUnits = page.logicalWidthUnits,
                pageHeightUnits = page.logicalHeightUnits,
            )
        } else {
            Point2D(current.x + dxWorld, current.y + dyWorld)
        }
        val updated = current.copy(
            x = clamped.x,
            y = clamped.y,
            bounds = ImmutableBox.fromTwoPoints(
                ImmutableVec(clamped.x, clamped.y),
                ImmutableVec(clamped.x + current.width, clamped.y + current.height),
            ),
            updatedAt = clock.nowMillis(),
        )
        _chromeState.update { it.copy(editingStickyNote = updated) }
    }

    fun updateSelectedStickyNoteColor(color: StickyNoteColor) {
        val page = activePage ?: return
        val note = singleSelectedStickyNote() ?: return
        if (note.color == color) return
        val before = history.current
        val updated = note.copy(color = color, updatedAt = clock.nowMillis())
        val after = before.copy(
            stickyNotes = before.stickyNotes.map { if (it.id == note.id) updated else it }.toPersistentList(),
        )
        commitMutation(page.id, before, after)
    }

    fun duplicateSelectedStickyNote() {
        val page = activePage ?: return
        val note = singleSelectedStickyNote() ?: return
        val before = history.current
        val now = clock.nowMillis()
        val z = nextZIndex++
        val clamped = com.archnote.core.sketch.StickyNoteGeometry.clampFrameToPage(
            x = note.x + 60f,
            y = note.y + 60f,
            width = note.width,
            height = note.height,
            pageWidthUnits = page.logicalWidthUnits,
            pageHeightUnits = page.logicalHeightUnits,
        )
        val clone = note.copy(
            id = UuidV7.next(now + z),
            zIndex = z,
            x = clamped.x,
            y = clamped.y,
            bounds = ImmutableBox.fromTwoPoints(
                ImmutableVec(clamped.x, clamped.y),
                ImmutableVec(clamped.x + note.width, clamped.y + note.height),
            ),
            updatedAt = now,
        )
        val after = before.copy(stickyNotes = before.stickyNotes.add(clone))
        commitMutation(page.id, before, after)
        selectSingleStickyNoteState(clone, after)
    }

    fun updateEditingStickyNote(
        text: String? = null,
        color: StickyNoteColor? = null,
        widthUnits: Float? = null,
        heightUnits: Float? = null,
    ) {
        val current = _chromeState.value.editingStickyNote ?: return
        val newW = (widthUnits ?: current.width).coerceIn(
            StickyNoteDefaults.MIN_WIDTH_UNITS,
            StickyNoteDefaults.MAX_WIDTH_UNITS,
        )
        val newH = (heightUnits ?: current.height).coerceIn(
            StickyNoteDefaults.MIN_HEIGHT_UNITS,
            StickyNoteDefaults.MAX_HEIGHT_UNITS,
        )
        val updated = current.copy(
            text = text ?: current.text,
            color = color ?: current.color,
            width = newW,
            height = newH,
            bounds = ImmutableBox.fromTwoPoints(
                ImmutableVec(current.x, current.y),
                ImmutableVec(current.x + newW, current.y + newH),
            ),
            updatedAt = clock.nowMillis(),
        )
        _chromeState.update { it.copy(editingStickyNote = updated) }
    }

    fun commitEditingStickyNote() {
        val editing = _chromeState.value.editingStickyNote ?: return
        val page = activePage ?: return
        _chromeState.update { it.copy(editingStickyNote = null) }
        _pageRenderState.update { it.copy(editingStickyNoteId = null) }
        val before = history.current
        val existing = before.stickyNotes.firstOrNull { it.id == editing.id } ?: return
        if (existing == editing) return
        val after = before.copy(
            stickyNotes = before.stickyNotes.map { if (it.id == editing.id) editing else it }.toPersistentList(),
        )
        commitMutation(page.id, before, after)
    }

    fun deleteStickyNote(noteId: String) {
        val page = activePage ?: return
        if (_chromeState.value.editingStickyNote?.id == noteId) {
            _chromeState.update { it.copy(editingStickyNote = null) }
            _pageRenderState.update { it.copy(editingStickyNoteId = null) }
        }
        val before = history.current
        if (before.stickyNotes.none { it.id == noteId }) return
        val after = before.copy(
            stickyNotes = before.stickyNotes.filterNot { it.id == noteId }.toPersistentList(),
        )
        clearSelection()
        commitMutation(page.id, before, after)
    }

    private fun selectSingleStickyNoteState(note: StickyNoteElement, content: PageContent) {
        val ids = persistentSetOf(note.id)
        val rect = Rect2D(note.bounds.xMin, note.bounds.yMin, note.bounds.xMax, note.bounds.yMax)
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = rect,
                lassoDragOffsetWorld = Point2D(0f, 0f),
                alignmentGuidesWorld = persistentListOf(),
                shapeHandlesWorld = stickyNoteCornerHandles(note),
                handleItemsWorld = stickyNoteHandleItems(note),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
                isSingleTextBoxSelected = false,
                isSingleStickyNoteSelected = true,
                rotationHandleWorld = null,
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = null,
                selectedImageInfo = null,
                selectedTextBoxInfo = null,
                selectedStickyNoteInfo = SelectedStickyNoteUiInfo(note.id, note.text, note.color),
                selectionSummary = selectionSummaryFor(content, ids),
                isEditingDimensionLabel = false,
            )
        }
    }

    private fun selectStickyNoteAt(worldPoint: Point2D): Boolean {
        val content = history.current
        val hit = content.stickyNotes
            .sortedByDescending { it.zIndex }
            .firstOrNull { sn ->
                TextBoxGeometry.hitTestWorld(
                    TextBoxFrame(sn.x, sn.y, sn.width, sn.height, sn.rotationDeg),
                    worldPoint,
                    marginUnits = 16f,
                )
            } ?: return false
        selectSingleStickyNoteState(hit, content)
        return true
    }

    private fun translateStickyNote(note: StickyNoteElement, dx: Float, dy: Float): StickyNoteElement {
        val page = activePage
        val clamped = if (page != null) {
            com.archnote.core.sketch.StickyNoteGeometry.clampFrameToPage(
                x = note.x + dx,
                y = note.y + dy,
                width = note.width,
                height = note.height,
                pageWidthUnits = page.logicalWidthUnits,
                pageHeightUnits = page.logicalHeightUnits,
            )
        } else {
            Point2D(note.x + dx, note.y + dy)
        }
        val nx = clamped.x
        val ny = clamped.y
        return note.copy(
            x = nx,
            y = ny,
            bounds = ImmutableBox.fromTwoPoints(
                ImmutableVec(nx, ny),
                ImmutableVec(nx + note.width, ny + note.height),
            ),
            updatedAt = clock.nowMillis(),
        )
    }

    private fun applyAlignedSelectionDrag(rawDx: Float, rawDy: Float) {
        val render = _pageRenderState.value
        val selBounds = render.selectionBoundsWorld
        val selectedIds = render.selectedStrokeIds
        val alignEnabled = _chromeState.value.settings.alignObjectsEnabled
        if (!alignEnabled || selBounds == null || selectedIds.isEmpty()) {
            _pageRenderState.update {
                it.copy(
                    lassoDragOffsetWorld = Point2D(rawDx, rawDy),
                    alignmentGuidesWorld = persistentListOf(),
                )
            }
            return
        }
        val content = history.current
        val neighbors = ArrayList<AlignmentRect>()
        for (img in content.images) {
            if (img.id !in selectedIds) {
                neighbors.add(AlignmentRect(img.bounds.xMin, img.bounds.yMin, img.bounds.xMax, img.bounds.yMax))
            }
        }
        for (tb in content.textBoxes) {
            if (tb.id !in selectedIds) {
                neighbors.add(AlignmentRect(tb.bounds.xMin, tb.bounds.yMin, tb.bounds.xMax, tb.bounds.yMax))
            }
        }
        for (sn in content.stickyNotes) {
            if (sn.id !in selectedIds) {
                neighbors.add(AlignmentRect(sn.bounds.xMin, sn.bounds.yMin, sn.bounds.xMax, sn.bounds.yMax))
            }
        }
        for (shape in content.shapes) {
            if (shape.id !in selectedIds) {
                neighbors.add(AlignmentRect(shape.bounds.xMin, shape.bounds.yMin, shape.bounds.xMax, shape.bounds.yMax))
            }
        }
        for (stamp in content.stamps) {
            if (stamp.id !in selectedIds) {
                neighbors.add(AlignmentRect(stamp.bounds.xMin, stamp.bounds.yMin, stamp.bounds.xMax, stamp.bounds.yMax))
            }
        }
        val dragged = AlignmentRect(
            left = selBounds.left + rawDx,
            top = selBounds.top + rawDy,
            right = selBounds.right + rawDx,
            bottom = selBounds.bottom + rawDy,
        )
        val snap = ObjectAlignmentEngine.computeSnap(
            draggedRect = dragged,
            neighborRects = neighbors,
            pageWidth = render.pageWidthUnits,
            pageHeight = render.pageHeightUnits,
            enabled = true,
        )
        _pageRenderState.update {
            it.copy(
                lassoDragOffsetWorld = Point2D(rawDx + snap.snappedDx, rawDy + snap.snappedDy),
                alignmentGuidesWorld = snap.guides.toImmutableList(),
            )
        }
    }

    override fun onCleared() {
        autoMathJob?.cancel()
        mathPipelineScope.cancel()
        super.onCleared()
    }
}
