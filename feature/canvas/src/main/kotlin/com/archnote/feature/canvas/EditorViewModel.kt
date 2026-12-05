package com.archnote.feature.canvas

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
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
import com.archnote.core.domain.InkStroke
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.PageContent
import com.archnote.core.domain.PageDiff
import com.archnote.core.domain.PageHistory
import com.archnote.core.domain.PageRepository
import com.archnote.core.domain.PenSlotRepository
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.ink.AppTextureBitmapStore
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.CameraState
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.ink.GeometryStrokeFactory
import com.archnote.core.ink.RenderStrokeItem
import com.archnote.core.ink.SpatialIndex
import com.archnote.core.ink.StrokeEraserEngine
import com.archnote.core.model.ActiveTool
import com.archnote.core.model.AppSettings
import com.archnote.core.model.BrushKind
import com.archnote.core.model.DinFinelinerWidths
import com.archnote.core.model.EraserSize
import com.archnote.core.model.GraphiteHardness
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.Notebook
import com.archnote.core.model.Page
import com.archnote.core.model.PaperType
import com.archnote.core.model.PenSlot
import com.archnote.core.model.TemplateType
import com.archnote.core.model.WorkspaceMode
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.SketchGeometry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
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

/**
 * Partitioned high-frequency canvas render state (PROJECT_SPEC §3.3, Law P-1).
 * Changing tools, popovers, or undo/redo flags NEVER emits to this flow.
 */
@Immutable
data class PageRenderState(
    val pageId: String = "",
    val strokesRevision: Long = 0L,
    val strokes: ImmutableList<RenderStrokeItem> = persistentListOf(),
    val effectivePaper: PaperType = PaperType.WARM_IVORY,
    val template: TemplateType = TemplateType.GRID_5MM,
    val pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
    val pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    val selectedStrokeIds: ImmutableSet<String> = persistentSetOf(),
    val selectionBoundsWorld: Rect2D? = null,
    val lassoDragOffsetWorld: Point2D = Point2D(0f, 0f),
    val activeLassoPolygonWorld: ImmutableList<Point2D> = persistentListOf(),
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
}

@HiltViewModel
class EditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val notebookRepository: NotebookRepository,
    private val pageRepository: PageRepository,
    private val penSlotRepository: PenSlotRepository,
    private val settingsRepository: SettingsRepository,
    val textureStore: AppTextureBitmapStore,
    val brushRegistry: BrushRegistry,
    val displayInkMapper: DisplayInkMapper,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val clock: Clock,
) : ViewModel() {

    private val notebookIdArg: String = savedStateHandle["notebookId"] ?: ""

    private val _pageRenderState = MutableStateFlow(PageRenderState())
    val pageRenderState: StateFlow<PageRenderState> = _pageRenderState.asStateFlow()

    private val _chromeState = MutableStateFlow(EditorChromeUiState())
    val chromeState: StateFlow<EditorChromeUiState> = _chromeState.asStateFlow()

    private val _currentWetBrush = MutableStateFlow(
        brushRegistry.createBrush(
            kind = BrushKind.FOUNTAIN,
            lineStyle = LineStyle.SOLID,
            colorArgb = ArchNoteInkPalette.INK_BLACK,
            sizeUnits = 6f,
        ).second,
    )
    val currentWetBrush: StateFlow<Brush> = _currentWetBrush.asStateFlow()

    private var activeNotebook: Notebook? = null
    private var pages: List<Page> = emptyList()
    private var activePage: Page? = null
    private var nextZIndex: Long = 1L
    private var isSystemDarkTheme: Boolean = false

    private val history = PageHistory(maxHistorySize = 100)
    private val spatialIndex = SpatialIndex()
    private val eraserEngine = StrokeEraserEngine()

    // Track last selected tool per mode (DESIGN_SYSTEM §8)
    private val lastToolByMode = mutableMapOf(
        WorkspaceMode.STUDY to ActiveTool.PEN_SLOT_0,
        WorkspaceMode.ENGINEERING to ActiveTool.PEN_SLOT_0,
    )
    private var penSlotsJob: Job? = null
    private var pendingPageInsertJob: Job? = null
    private val slotWriteMutex = Mutex()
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
        loadNotebook()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settings.collectLatest { appSettings ->
                _chromeState.update {
                    it.copy(
                        settings = appSettings,
                        eraserSize = appSettings.eraserSize,
                    )
                }
                refreshEffectivePaper()
            }
        }
    }

    private fun loadNotebook() {
        viewModelScope.launch {
            val targetId = notebookIdArg.ifBlank { notebookRepository.ensureSeeded() }
            notebookRepository.touchLastOpened(targetId)
            val nb = notebookRepository.getNotebook(targetId) ?: return@launch
            activeNotebook = nb

            _chromeState.update {
                it.copy(
                    notebookTitle = nb.title,
                    workspaceMode = nb.workspaceMode,
                    notebookPaper = nb.paperType,
                )
            }
            observePenSlots(nb.workspaceMode)

            val loadedPages = notebookRepository.getPages(targetId)
            pages = loadedPages.ifEmpty {
                listOf(notebookRepository.addPage(targetId, nb.defaultTemplate))
            }
            openPageAt(0)
        }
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

    private fun computeEffectivePaper(): PaperType {
        val pageOverride = activePage?.paperOverride
        if (pageOverride != null) return pageOverride
        val nb = activeNotebook ?: return PaperType.WARM_IVORY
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
        val maxStrokeZ = content.strokes.maxOfOrNull { it.zIndex } ?: 0L
        if (maxStrokeZ >= nextZIndex) nextZIndex = maxStrokeZ + 1L
        history.seed(content)

        val effectivePaper = computeEffectivePaper()
        _chromeState.update {
            it.copy(
                pageIndex = clamped,
                pageCount = pages.size,
                template = page.template,
                effectivePaper = effectivePaper,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
            )
        }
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
        val items = withContext(defaultDispatcher) {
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
                RenderStrokeItem(
                    id = item.id,
                    displayStroke = displayStroke,
                    layer = item.layer,
                    minX = item.bounds.xMin,
                    minY = item.bounds.yMin,
                    maxX = item.bounds.xMax,
                    maxY = item.bounds.yMax,
                )
            }
            spatialIndex.rebuild(boxes)
            renderItems.toImmutableList()
        }

        _pageRenderState.update { current ->
            current.copy(
                pageId = page?.id.orEmpty(),
                strokesRevision = current.strokesRevision + 1L,
                strokes = items,
                effectivePaper = paper,
                template = page?.template ?: current.template,
                pageWidthUnits = page?.widthUnits ?: WorldUnits.A4_WIDTH_UNITS,
                pageHeightUnits = page?.heightUnits ?: WorldUnits.A4_HEIGHT_UNITS,
                selectionBoundsWorld = if (updateSelectionBounds) updatedSelectionBounds else current.selectionBoundsWorld,
                lassoDragOffsetWorld = if (resetLassoDragOffset) Point2D(0f, 0f) else current.lassoDragOffsetWorld,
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
        val mode = _chromeState.value.workspaceMode
        lastToolByMode[mode] = tool
        if (tool != ActiveTool.LASSO) clearSelection()
        _chromeState.update { it.copy(activeTool = tool) }
        rebuildWetBrush()
    }

    fun toggleWorkspaceMode() {
        val currentMode = _chromeState.value.workspaceMode
        val nextMode = if (currentMode == WorkspaceMode.STUDY) {
            WorkspaceMode.ENGINEERING
        } else {
            WorkspaceMode.STUDY
        }
        val restoredTool = lastToolByMode[nextMode] ?: ActiveTool.PEN_SLOT_0
        _chromeState.update {
            it.copy(
                workspaceMode = nextMode,
                activeTool = restoredTool,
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
        _chromeState.update { it.copy(template = template) }
        _pageRenderState.update { it.copy(template = template) }
        viewModelScope.launch {
            notebookRepository.updatePageTemplate(page.id, template)
        }
    }

    fun addNewPage() {
        val nb = activeNotebook ?: return
        val now = clock.nowMillis()
        val currentPage = activePage
        val currentTemplate = currentPage?.template ?: nb.defaultTemplate
        val inheritedPaperOverride = currentPage?.paperOverride
        val nextPos = (pages.maxOfOrNull { it.position } ?: -1) + 1
        val newPage = Page(
            id = UuidV7.next(now),
            notebookId = nb.id,
            position = nextPos,
            template = currentTemplate,
            paperOverride = inheritedPaperOverride,
            widthUnits = currentPage?.widthUnits ?: WorldUnits.A4_WIDTH_UNITS,
            heightUnits = currentPage?.heightUnits ?: WorldUnits.A4_HEIGHT_UNITS,
            nextZIndex = 1L,
            contentVersion = 0L,
            createdAt = now,
            updatedAt = now,
        )

        // Synchronously initialize the new page viewport/render state BEFORE switching
        // so the crisp centered paper sheet renders on the very first frame (zero dark flash!).
        pages = pages + newPage
        activePage = newPage
        nextZIndex = 1L
        isDraggingSelection = false
        lassoDragStartWorld = null
        lassoPolygonPoints.clear()
        history.seed(PageContent())
        spatialIndex.rebuild(emptyList())

        val effectivePaper = computeEffectivePaper()
        _pageRenderState.update { current ->
            current.copy(
                pageId = newPage.id,
                strokesRevision = current.strokesRevision + 1L,
                strokes = persistentListOf(),
                effectivePaper = effectivePaper,
                template = newPage.template,
                pageWidthUnits = newPage.widthUnits,
                pageHeightUnits = newPage.heightUnits,
                selectedStrokeIds = persistentSetOf(),
                selectionBoundsWorld = null,
                lassoDragOffsetWorld = Point2D(0f, 0f),
                activeLassoPolygonWorld = persistentListOf(),
            )
        }
        _chromeState.update {
            it.copy(
                pageIndex = pages.lastIndex,
                pageCount = pages.size,
                template = newPage.template,
                effectivePaper = effectivePaper,
                canUndo = false,
                canRedo = false,
                hasSelection = false,
            )
        }
        rebuildWetBrush()

        val priorInsert = pendingPageInsertJob
        pendingPageInsertJob = viewModelScope.launch {
            priorInsert?.join()
            notebookRepository.insertPage(newPage)
            pageRepository.flush()
        }
    }

    fun goToPage(index: Int) {
        if (index !in pages.indices || index == _chromeState.value.pageIndex) return
        viewModelScope.launch {
            pendingPageInsertJob?.join()
            pageRepository.flush()
            openPageAt(index)
        }
    }

    fun deleteCurrentPage() {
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
     * Restores TRUE ink color on the persisted stroke (Law D-1) and commits to Room via PageWriteQueue.
     */
    fun onStrokesFinished(finishedStrokes: List<Stroke>) {
        if (finishedStrokes.isEmpty()) return
        val page = activePage ?: return
        val state = _chromeState.value
        val now = clock.nowMillis()

        val (kind, lineStyle, trueColorArgb, sizeUnits, layer) = when (state.activeTool) {
            ActiveTool.HIGHLIGHTER -> Tuple5(
                BrushKind.HIGHLIGHTER,
                LineStyle.SOLID,
                state.highlighterColorArgb,
                state.highlighterSizeUnits,
                InkLayer.HIGHLIGHT,
            )
            else -> {
                val slot = state.activePenSlot ?: return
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

        val previous = history.current
        val newInkStrokes = finishedStrokes.map { rawStroke ->
            // Ensure stored stroke ALWAYS holds TRUE ink color (never Smart Dark remapped color!)
            val trueStroke = if (state.effectivePaper == PaperType.SMART_DARK) {
                val trueBrush = rawStroke.brush.copyWithComposeColor(Color(trueColorArgb))
                rawStroke.copy(brush = trueBrush)
            } else {
                rawStroke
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
            InkStroke(
                id = UuidV7.next(now + z),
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

        val nextContent = PageContent(
            strokes = previous.strokes.addAll(newInkStrokes),
        )
        commitMutation(page.id, previous, nextContent)
    }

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
                .map { it.id to it.stroke }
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
            val after = PageContent(
                strokes = before.strokes.filterNot { it.id in erasedIdsInDrag }.toPersistentList(),
            )
            erasedIdsInDrag.clear()
            commitMutation(page.id, before, after)
        } else {
            erasedIdsInDrag.clear()
        }
    }

    // --- Basic Lasso Selection (Move & Delete & Recolor) ---

    fun onLassoDown(worldPoint: Point2D) {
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
                    lassoDragOffsetWorld = Point2D(0f, 0f),
                    activeLassoPolygonWorld = persistentListOf(worldPoint),
                )
            }
            _chromeState.update { it.copy(hasSelection = false) }
        }
    }

    fun onLassoMove(worldPoint: Point2D) {
        if (isDraggingSelection) {
            val start = lassoDragStartWorld ?: return
            _pageRenderState.update {
                it.copy(lassoDragOffsetWorld = Point2D(worldPoint.x - start.x, worldPoint.y - start.y))
            }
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
        if (isDraggingSelection) {
            isDraggingSelection = false
            lassoDragStartWorld = null
            val delta = _pageRenderState.value.lassoDragOffsetWorld
            val selectedIds = _pageRenderState.value.selectedStrokeIds
            if (selectedIds.isNotEmpty() && (delta.x != 0f || delta.y != 0f)) {
                viewModelScope.launch {
                    val before = history.current
                    val movedStrokes = withContext(defaultDispatcher) {
                        before.strokes.map { item ->
                            if (item.id in selectedIds) {
                                val moved = GeometryStrokeFactory.translateStroke(item.stroke, delta.x, delta.y)
                                val rawMovedBox = moved.shape.computeBoundingBox()
                                val newBox = if (rawMovedBox != null) {
                                    ImmutableBox.fromTwoPoints(
                                        ImmutableVec(rawMovedBox.xMin, rawMovedBox.yMin),
                                        ImmutableVec(rawMovedBox.xMax, rawMovedBox.yMax),
                                    )
                                } else {
                                    ImmutableBox.fromTwoPoints(
                                        ImmutableVec(item.bounds.xMin + delta.x, item.bounds.yMin + delta.y),
                                        ImmutableVec(item.bounds.xMax + delta.x, item.bounds.yMax + delta.y),
                                    )
                                }
                                item.copy(stroke = moved, bounds = newBox)
                            } else {
                                item
                            }
                        }.toPersistentList()
                    }
                    val after = PageContent(strokes = movedStrokes)
                    val newBounds = Rect2D.unionOf(
                        after.strokes.filter { it.id in selectedIds }.map {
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
                _pageRenderState.update { it.copy(lassoDragOffsetWorld = Point2D(0f, 0f)) }
            }
            return
        }

        // Complete freehand lasso polygon selection
        val polygon = lassoPolygonPoints.toList()
        lassoPolygonPoints.clear()
        _pageRenderState.update { it.copy(activeLassoPolygonWorld = persistentListOf()) }
        if (polygon.size < 3) {
            clearSelection()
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
                hits.toImmutableSet() to Rect2D.unionOf(hitRects)
            }
            _pageRenderState.update {
                it.copy(
                    selectedStrokeIds = selectedIds,
                    selectionBoundsWorld = unionRect,
                )
            }
            _chromeState.update { it.copy(hasSelection = selectedIds.isNotEmpty()) }
        }
    }

    fun deleteSelection() {
        val page = activePage ?: return
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) return
        val before = history.current
        val after = PageContent(
            strokes = before.strokes.filterNot { it.id in selectedIds }.toPersistentList(),
        )
        clearSelection()
        commitMutation(page.id, before, after)
    }

    fun recolorSelection(newColorArgb: Int) {
        val page = activePage ?: return
        val selectedIds = _pageRenderState.value.selectedStrokeIds
        if (selectedIds.isEmpty()) return
        val before = history.current
        val after = PageContent(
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
        )
        commitMutation(page.id, before, after)
    }

    fun clearSelection() {
        isDraggingSelection = false
        lassoDragStartWorld = null
        lassoPolygonPoints.clear()
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = persistentSetOf(),
                selectionBoundsWorld = null,
                lassoDragOffsetWorld = Point2D(0f, 0f),
                activeLassoPolygonWorld = persistentListOf(),
            )
        }
        _chromeState.update { it.copy(hasSelection = false) }
    }

    // --- Linear Undo / Redo ---

    fun undo() {
        val page = activePage ?: return
        val before = history.current
        val after = history.undo() ?: return
        clearSelection()
        persistAndPublish(page.id, before, after)
    }

    fun redo() {
        val page = activePage ?: return
        val before = history.current
        val after = history.redo() ?: return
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

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
