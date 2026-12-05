package com.archnote.feature.canvas

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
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
import com.archnote.core.domain.EngineeringStamp
import com.archnote.core.domain.InkStroke
import com.archnote.core.domain.MediaRepository
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.PageContent
import com.archnote.core.domain.PageDiff
import com.archnote.core.domain.PageHistory
import com.archnote.core.domain.PageRepository
import com.archnote.core.domain.PlacedImage
import com.archnote.core.domain.VectorShape
import com.archnote.core.domain.PenSlotRepository
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.ink.AppTextureBitmapStore
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.CameraState
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.ink.GeometryStrokeFactory
import com.archnote.core.ink.HandleVisualKind
import com.archnote.core.ink.ImageBitmapCache
import com.archnote.core.ink.ProjectedStrokeSample
import com.archnote.core.ink.RenderHandleItem
import com.archnote.core.ink.RenderImageItem
import com.archnote.core.ink.RenderStampLabel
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
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import com.archnote.core.model.TemplateType
import com.archnote.core.model.WorkspaceMode
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.ImageCrop
import com.archnote.core.sketch.ImageFrame
import com.archnote.core.sketch.ImageGeometry
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.RecognizedShape
import com.archnote.core.sketch.RulerMath
import com.archnote.core.sketch.RulerState
import com.archnote.core.sketch.ScribbleDetector
import com.archnote.core.sketch.ShapeEditor
import com.archnote.core.sketch.ShapeGeometry
import com.archnote.core.sketch.ShapeState
import com.archnote.core.sketch.SketchGeometry
import com.archnote.core.sketch.StampHandleKind
import com.archnote.core.sketch.StampLibrary
import com.archnote.core.sketch.StampTransformState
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

/**
 * Partitioned high-frequency canvas render state (PROJECT_SPEC §3.3, Law P-1).
 * Changing tools, popovers, or undo/redo flags NEVER emits to this flow.
 */
@Immutable
data class PageRenderState(
    val pageId: String = "",
    val strokesRevision: Long = 0L,
    val strokes: ImmutableList<RenderStrokeItem> = persistentListOf(),
    val images: ImmutableList<RenderImageItem> = persistentListOf(),
    val stampLabels: ImmutableList<RenderStampLabel> = persistentListOf(),
    val effectivePaper: PaperType = PaperType.WARM_IVORY,
    val template: TemplateType = TemplateType.GRID_5MM,
    val pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
    val pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    val selectedStrokeIds: ImmutableSet<String> = persistentSetOf(),
    val selectionBoundsWorld: Rect2D? = null,
    val lassoDragOffsetWorld: Point2D = Point2D(0f, 0f),
    val activeLassoPolygonWorld: ImmutableList<Point2D> = persistentListOf(),
    val shapeHandlesWorld: ImmutableList<Point2D> = persistentListOf(),
    val handleItemsWorld: ImmutableList<RenderHandleItem> = persistentListOf(),
    val isSingleStampSelected: Boolean = false,
    val isSingleImageSelected: Boolean = false,
    val rotationHandleWorld: Point2D? = null,
    val transformBadgeText: String? = null,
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
    val croppingImage: PlacedImage? = null,
    val transientMessage: String? = null,
    val isEditingDimensionLabel: Boolean = false,
    val isRulerVisible: Boolean = false,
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
    private val mediaRepository: MediaRepository,
    val imageBitmapCache: ImageBitmapCache,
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
    private val scribbleDetector = ScribbleDetector()

    // Compose Snapshot State for the on-screen drafting ruler (read in draw scope only -> zero recomposition)
    private val _rulerState = mutableStateOf(RulerState())
    val rulerState: State<RulerState> = _rulerState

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
        val maxStrokeZ = maxOf(
            content.strokes.maxOfOrNull { it.zIndex } ?: 0L,
            content.shapes.maxOfOrNull { it.zIndex } ?: 0L,
            content.stamps.maxOfOrNull { it.zIndex } ?: 0L,
            content.images.maxOfOrNull { it.zIndex } ?: 0L,
        )
        if (maxStrokeZ >= nextZIndex) nextZIndex = maxStrokeZ + 1L
        history.seed(content)
        if (_rulerState.value.visible) {
            _rulerState.value = _rulerState.value.copy(visible = false)
        }

        val effectivePaper = computeEffectivePaper()
        _chromeState.update {
            it.copy(
                pageIndex = clamped,
                pageCount = pages.size,
                template = page.template,
                effectivePaper = effectivePaper,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                isRulerVisible = false,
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
        val (items, renderImages, labels) = withContext(defaultDispatcher) {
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
            val stampLabelsList = content.stamps.flatMap { stamp ->
                val displayColorArgb = displayInkMapper.mapColor(stamp.trueColorArgb, paper, InkLayer.INK)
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
                        colorArgb = displayColorArgb,
                        isInteractiveLabel = lbl.isInteractiveLabel,
                    )
                }
            }.toImmutableList()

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
            Triple(ordered, imageItems, stampLabelsList)
        }

        val currentSel = _pageRenderState.value.selectedStrokeIds
        val selStampInfo = selectedStampInfoFor(content, currentSel)
        val selImageInfo = selectedImageInfoFor(content, currentSel)
        _pageRenderState.update { current ->
            current.copy(
                pageId = page?.id.orEmpty(),
                strokesRevision = current.strokesRevision + 1L,
                strokes = items,
                images = renderImages,
                stampLabels = labels,
                shapeHandlesWorld = handlesFor(content, current.selectedStrokeIds),
                handleItemsWorld = handleItemsFor(content, current.selectedStrokeIds),
                isSingleStampSelected = selStampInfo != null,
                isSingleImageSelected = selImageInfo != null,
                rotationHandleWorld = rotationHandleFor(content, current.selectedStrokeIds),
                effectivePaper = paper,
                template = page?.template ?: current.template,
                pageWidthUnits = page?.widthUnits ?: WorldUnits.A4_WIDTH_UNITS,
                pageHeightUnits = page?.heightUnits ?: WorldUnits.A4_HEIGHT_UNITS,
                selectionBoundsWorld = if (updateSelectionBounds) updatedSelectionBounds else current.selectionBoundsWorld,
                lassoDragOffsetWorld = if (resetLassoDragOffset) Point2D(0f, 0f) else current.lassoDragOffsetWorld,
            )
        }
        _chromeState.update {
            it.copy(
                selectedStampInfo = selStampInfo,
                selectedImageInfo = selImageInfo,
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
        val hideRuler = nextMode == WorkspaceMode.STUDY && _rulerState.value.visible
        if (hideRuler) {
            _rulerState.value = _rulerState.value.copy(visible = false)
        }
        _chromeState.update {
            it.copy(
                workspaceMode = nextMode,
                activeTool = restoredTool,
                isRulerVisible = if (nextMode == WorkspaceMode.STUDY) false else it.isRulerVisible,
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
        if (_rulerState.value.visible) {
            _rulerState.value = _rulerState.value.copy(visible = false)
        }

        val effectivePaper = computeEffectivePaper()
        _pageRenderState.update { current ->
            current.copy(
                pageId = newPage.id,
                strokesRevision = current.strokesRevision + 1L,
                strokes = persistentListOf(),
                images = persistentListOf(),
                stampLabels = persistentListOf(),
                effectivePaper = effectivePaper,
                template = newPage.template,
                pageWidthUnits = newPage.widthUnits,
                pageHeightUnits = newPage.heightUnits,
                selectedStrokeIds = persistentSetOf(),
                selectionBoundsWorld = null,
                lassoDragOffsetWorld = Point2D(0f, 0f),
                activeLassoPolygonWorld = persistentListOf(),
                shapeHandlesWorld = persistentListOf(),
                handleItemsWorld = persistentListOf(),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
                rotationHandleWorld = null,
                transformBadgeText = null,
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
                selectedStampInfo = null,
                selectedImageInfo = null,
                croppingImage = null,
                isEditingDimensionLabel = false,
                isRulerVisible = false,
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
    fun onStrokesFinished(finishedStrokes: List<Stroke>): Boolean {
        if (finishedStrokes.isEmpty()) return false
        val page = activePage ?: return false
        val state = _chromeState.value
        val now = clock.nowMillis()

        // Scribble-to-Erase: discard the scribble itself and erase everything it crosses (1 undo step)
        if (state.settings.scribbleToEraseEnabled &&
            state.activeTool != ActiveTool.HIGHLIGHTER &&
            finishedStrokes.size == 1 &&
            tryScribbleErase(page.id, finishedStrokes.first())
        ) {
            return true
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
                val slot = state.activePenSlot ?: return false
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

        val nextContent = previous.copy(
            strokes = previous.strokes.addAll(newInkStrokes),
        )
        commitMutation(page.id, previous, nextContent)
        return false
    }

    /**
     * Scribble detection + atomic erase of every stroke / vector shape the scribble path crosses.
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
        val candidates = base.strokes.filter { it.id in candidateIds }.map { it.id to it.stroke } +
            base.shapes.filter { it.id in candidateIds }.map { it.id to it.render } +
            base.stamps.filter { it.id in candidateIds }.flatMap { s -> s.render.map { s.id to it } }
        if (candidates.isEmpty()) return false

        val engine = StrokeEraserEngine()
        val hits = HashSet<String>()
        var last: Point2D? = null
        for (p in points) {
            val prev = last
            if (prev != null && kotlin.math.hypot((p.x - prev.x).toDouble(), (p.y - prev.y).toDouble()) < 10.0) continue
            if (prev == null) engine.start(p)
            hits.addAll(engine.hitTestWorld(p, 15f, candidates))
            last = p
        }
        engine.end()
        if (hits.isEmpty()) return false

        val after = base.copy(
            strokes = base.strokes.filterNot { it.id in hits }.toPersistentList(),
            shapes = base.shapes.filterNot { it.id in hits }.toPersistentList(),
            stamps = base.stamps.filterNot { it.id in hits }.toPersistentList(),
        )
        clearSelection()
        commitMutation(pageId, base, after)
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

    /**
     * Tapping directly on an image on the canvas selects it immediately (works in both Study & Engineering modes).
     * Returns true when an image was selected; false otherwise.
     */
    fun onSingleFingerTapOnCanvasWorld(
        worldPoint: Point2D,
        hasActiveSurface: Boolean,
    ): Boolean {
        if (hasActiveSurface) return false
        if (_chromeState.value.hasSelection) return false
        return selectImageAt(worldPoint)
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
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(image.bounds.xMin, image.bounds.yMin, image.bounds.xMax, image.bounds.yMax),
                shapeHandlesWorld = imageCornerHandles(image),
                handleItemsWorld = imageHandleItems(image),
                isSingleStampSelected = false,
                isSingleImageSelected = true,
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
        val (newFrame, resolvedCrop) = ImageGeometry.applyCropAdjustingFrame(
            frame = current.toImageFrame(),
            oldCrop = current.crop,
            newCrop = newCrop,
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

        val pageW = page.widthUnits
        val pageH = page.heightUnits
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
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(stamp.bounds.xMin, stamp.bounds.yMin, stamp.bounds.xMax, stamp.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(stamp),
                handleItemsWorld = stampHandleItems(stamp),
                isSingleStampSelected = true,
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
                isEditingDimensionLabel = false,
            )
        }
        commitMutation(page.id, previous, after)
    }

    /**
     * Hold-to-snap commit: the freehand wet stroke is discarded and an editable [VectorShape] is
     * stored instead (single history step). Returns the display stroke for the wet->dry handoff.
     */
    fun onShapeSnapped(recognized: RecognizedShape): Stroke? {
        val page = activePage ?: return null
        val state = _chromeState.value
        val slot = state.activePenSlot ?: return null
        val now = clock.nowMillis()
        val z = nextZIndex++
        val lineStyle = slot.effectiveLineStyle()
        val brush = brushRegistry.createBrush(slot.brushKind, lineStyle, slot.colorArgb, slot.sizeUnits).second
        val render = GeometryStrokeFactory.createPolylineStroke(
            ShapeGeometry.polyline(recognized.kind, recognized.points, recognized.arrowHeadUnits),
            brush,
        )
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
            fillArgb = null,
            arrowHeadUnits = recognized.arrowHeadUnits,
            render = render,
            updatedAt = now,
        )
        val previous = history.current
        commitMutation(page.id, previous, previous.copy(shapes = previous.shapes.add(shape)))
        return displayInkMapper.mapStroke(
            strokeId = shape.id,
            stroke = render,
            trueColorArgb = shape.trueColorArgb,
            paper = state.effectivePaper,
            layer = InkLayer.INK,
        )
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
            val after = before.copy(
                strokes = before.strokes.filterNot { it.id in erasedIdsInDrag }.toPersistentList(),
                shapes = before.shapes.filterNot { it.id in erasedIdsInDrag }.toPersistentList(),
                stamps = before.stamps.filterNot { it.id in erasedIdsInDrag }.toPersistentList(),
            )
            erasedIdsInDrag.clear()
            commitMutation(page.id, before, after)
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
            content.images.map { it.zIndex }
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

    private fun imageRotationHandle(image: PlacedImage): Point2D {
        val b = ImageGeometry.worldBounds(image.toImageFrame())
        return Point2D((b.left + b.right) * 0.5f, b.top - 80f)
    }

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
        return persistentListOf()
    }

    private fun rotationHandleFor(content: PageContent, ids: Set<String>): Point2D? {
        if (ids.size != 1) return null
        val id = ids.first()
        content.stamps.firstOrNull { it.id == id }?.let { return stampRotationHandle(it) }
        content.images.firstOrNull { it.id == id }?.let { return imageRotationHandle(it) }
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
        _pageRenderState.update {
            it.copy(lassoDragOffsetWorld = Point2D(worldPoint.x - start.x, worldPoint.y - start.y))
        }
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
            stampRotateStartAngleDeg = Math.toDegrees(
                kotlin.math.atan2(
                    (worldPoint.y - selectedStamp.anchor.y).toDouble(),
                    (worldPoint.x - selectedStamp.anchor.x).toDouble(),
                ),
            ).toFloat()
            isDraggingSelection = false
            return
        }
        val selectedImage = singleSelectedImage() ?: return
        val center = ImageGeometry.center(selectedImage.toImageFrame())
        imageTransformMode = ImageTransformMode.ROTATE
        imageDragBase = selectedImage
        liveImage = selectedImage
        imageRotateStartAngleDeg = Math.toDegrees(
            kotlin.math.atan2(
                (worldPoint.y - center.y).toDouble(),
                (worldPoint.x - center.x).toDouble(),
            ),
        ).toFloat()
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
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(clone.bounds.xMin, clone.bounds.yMin, clone.bounds.xMax, clone.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(clone),
                handleItemsWorld = stampHandleItems(clone),
                isSingleStampSelected = true,
                rotationHandleWorld = stampRotationHandle(clone),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = stampUiInfo(clone),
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
                    isEditingDimensionLabel = false,
                )
            }
        }
    }

    fun onLassoMove(worldPoint: Point2D) {
        if (imageTransformMode != ImageTransformMode.NONE) {
            val base = imageDragBase ?: return
            val now = clock.nowMillis()
            val (updated, badge) = when (imageTransformMode) {
                ImageTransformMode.ROTATE -> {
                    val center = ImageGeometry.center(base.toImageFrame())
                    val curAng = Math.toDegrees(
                        kotlin.math.atan2(
                            (worldPoint.y - center.y).toDouble(),
                            (worldPoint.x - center.x).toDouble(),
                        ),
                    ).toFloat()
                    val delta = RulerMath.normalizeDeltaDeg(curAng - imageRotateStartAngleDeg)
                    val snap = RulerMath.snapAngle(base.rotationDeg + delta, windowDeg = 3.5f)
                    val rebuilt = rebuildImage(base, base.toImageFrame().copy(rotationDeg = snap.angleDeg), now = now)
                    val displayDeg = ((-snap.angleDeg) % 360f + 360f) % 360f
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
                    val (movedStrokes, movedShapes, movedStamps, movedImages) = withContext(defaultDispatcher) {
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
                        Quadruple(strokes, shapes, stamps, images)
                    }
                    val after = before.copy(
                        strokes = movedStrokes,
                        shapes = movedShapes,
                        stamps = movedStamps,
                        images = movedImages,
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
            // Tap: select the vector shape, engineering stamp, or image under the stylus (reveals handles)
            val tap = polygon.firstOrNull()
            if (tap == null || (!selectShapeAt(tap) && !selectStampAt(tap) && !selectImageAt(tap))) clearSelection()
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
                hits.toImmutableSet() to Rect2D.unionOf(hitRects)
            }
            val selStampInfo = selectedStampInfoFor(content, selectedIds)
            val selImageInfo = selectedImageInfoFor(content, selectedIds)
            _pageRenderState.update {
                it.copy(
                    selectedStrokeIds = selectedIds,
                    selectionBoundsWorld = unionRect,
                    shapeHandlesWorld = handlesFor(content, selectedIds),
                    handleItemsWorld = handleItemsFor(content, selectedIds),
                    isSingleStampSelected = selStampInfo != null,
                    isSingleImageSelected = selImageInfo != null,
                    rotationHandleWorld = rotationHandleFor(content, selectedIds),
                )
            }
            _chromeState.update {
                it.copy(
                    hasSelection = selectedIds.isNotEmpty(),
                    selectedStampInfo = selStampInfo,
                    selectedImageInfo = selImageInfo,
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
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(shape.bounds.xMin, shape.bounds.yMin, shape.bounds.xMax, shape.bounds.yMax),
                shapeHandlesWorld = handlesFor(content, ids),
                handleItemsWorld = handleItemsFor(content, ids),
                isSingleStampSelected = false,
                rotationHandleWorld = null,
                lassoDragOffsetWorld = Point2D(0f, 0f),
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = null,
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
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = ids,
                selectionBoundsWorld = Rect2D(stamp.bounds.xMin, stamp.bounds.yMin, stamp.bounds.xMax, stamp.bounds.yMax),
                shapeHandlesWorld = stampScaleHandles(stamp),
                handleItemsWorld = stampHandleItems(stamp),
                isSingleStampSelected = true,
                rotationHandleWorld = stampRotationHandle(stamp),
                lassoDragOffsetWorld = Point2D(0f, 0f),
                transformBadgeText = null,
            )
        }
        _chromeState.update {
            it.copy(
                hasSelection = true,
                selectedStampInfo = selInfo,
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
                    colorArgb = displayColorArgb,
                    isInteractiveLabel = lbl.isInteractiveLabel,
                )
            }
            val mergedLabels = (cur.stampLabels.filterNot { it.stampId == updated.id } + updatedLabels).toImmutableList()
            cur.copy(
                strokes = list,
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
                rotationHandleWorld = imageRotationHandle(updated),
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
        )
        commitMutation(page.id, before, after)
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
        _pageRenderState.update {
            it.copy(
                selectedStrokeIds = persistentSetOf(),
                selectionBoundsWorld = null,
                shapeHandlesWorld = persistentListOf(),
                handleItemsWorld = persistentListOf(),
                isSingleStampSelected = false,
                isSingleImageSelected = false,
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
                croppingImage = null,
                isEditingDimensionLabel = false,
            )
        }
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
    ): VectorShape {
        val brush = brushRegistry.createBrush(shape.brushKind, shape.lineStyle, colorArgb, shape.sizeUnits).second
        val render = GeometryStrokeFactory.createPolylineStroke(
            ShapeGeometry.polyline(kind, points, shape.arrowHeadUnits),
            brush,
        )
        return shape.copy(
            kind = kind,
            controlPoints = points,
            rotationDeg = ShapeGeometry.rotationDeg(kind, points),
            trueColorArgb = colorArgb,
            render = render,
            bounds = strokeBox(render, shape.bounds),
            updatedAt = now,
        )
    }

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
        return stamp.copy(
            anchor = anchor,
            rotationDeg = rotationDeg,
            scale = scale,
            mirrored = mirrored,
            params = params,
            trueColorArgb = colorArgb,
            render = strokes,
            bounds = GeometryStrokeFactory.unionBounds(strokes, stamp.bounds),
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

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
    private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
