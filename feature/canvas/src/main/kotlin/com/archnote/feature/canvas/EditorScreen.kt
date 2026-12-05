package com.archnote.feature.canvas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowWidthSizeClass
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteInkPalette
import com.archnote.core.designsystem.ArchNoteMotion
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.ink.CameraState
import com.archnote.core.ink.DrawingSurface
import com.archnote.core.ink.LocalTextureStore
import com.archnote.core.model.ActiveTool
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.InkLayer
import com.archnote.core.sketch.Point2D
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * ArchNote Editor Screen implementing strict Wet/Dry isolation (Law P-1),
 * Adaptive Tablet WindowSizeClass placement (§4.3), and all Paper-First Laws (Z-*, R-*, IR-*).
 */
@Composable
fun EditorScreen(
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: EditorViewModel = hiltViewModel(),
) {
    val isSystemDark = isSystemInDarkTheme()
    LaunchedEffect(isSystemDark) {
        viewModel.updateSystemDarkTheme(isSystemDark)
    }

    val context = LocalContext.current
    val xdpi = remember(context) { context.resources.displayMetrics.xdpi.takeIf { it > 0f } ?: 264f }
    val cameraState = remember(viewModel, xdpi) { viewModel.obtainCameraState(pxPerUnit = xdpi / 254f) }

    val chromeScope = rememberCoroutineScope()
    val chromeHolder = remember(chromeScope) { ChromeStateHolder(chromeScope) }
    val viewportSizeHolder = remember { ViewportSizeHolder() }
    val getViewportCenterWorld = remember(cameraState, viewportSizeHolder) {
        {
            val sz = viewportSizeHolder.size
            if (sz.width > 0 && sz.height > 0) {
                cameraState.screenToWorld(sz.width * 0.5f, sz.height * 0.5f)
            } else {
                Point2D(1050f, 1485f)
            }
        }
    }

    CompositionLocalProvider(LocalTextureStore provides viewModel.textureStore) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportSizeHolder.size = it },
        ) {
            // Sibling 1: Dry + Wet Ink Canvas (reads ONLY pageRenderState — never recomposes on chrome changes!)
            EditorCanvasLayer(
                viewModel = viewModel,
                cameraState = cameraState,
                chromeHolder = chromeHolder,
            )

            // Sibling 2: Paper-First Chrome Overlay (reads ONLY chromeState & ChromeStateHolder)
            EditorChromeOverlay(
                viewModel = viewModel,
                chromeHolder = chromeHolder,
                getViewportCenterWorld = getViewportCenterWorld,
                onNavigateBack = onNavigateBack,
                onOpenSettings = onOpenSettings,
            )

            // Sibling 3: Transient Zoom Percentage Pill (isolated via derivedStateOf, auto-fades after 1.5s)
            ZoomIndicatorPill(
                cameraState = cameraState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = ArchNoteSpacing.topBarHeight + ArchNoteSpacing.space3),
            )
        }
    }
}

@Composable
private fun ZoomIndicatorPill(
    cameraState: CameraState,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val zoomPercent by remember(cameraState) {
        derivedStateOf { (cameraState.zoom * 100f).roundToInt() }
    }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(cameraState.zoomIndicatorTrigger, cameraState.isGesturing) {
        if (cameraState.zoomIndicatorTrigger > 0L) {
            visible = true
            if (!cameraState.isGesturing) {
                delay(1500L)
                visible = false
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(ArchNoteMotion.popoverEnter()) + scaleIn(
            initialScale = 0.92f,
            animationSpec = ArchNoteMotion.popoverEnter(),
        ),
        exit = fadeOut(ArchNoteMotion.popoverExitNormal()),
        modifier = modifier,
    ) {
        ArchNoteGlassSurface(
            modifier = Modifier.height(36.dp),
            shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
            surfaceColor = colors.surfacePopover,
            elevation = 8.dp,
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "$zoomPercent%",
                    style = ArchNoteTypography.labelMedium,
                    color = colors.onSurface,
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { cameraState.toggleZoomLock() },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (cameraState.isZoomLocked) ArchNoteIcons.Lock else ArchNoteIcons.LockOpen,
                        contentDescription = if (cameraState.isZoomLocked) "Unlock zoom" else "Lock zoom",
                        tint = if (cameraState.isZoomLocked) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorCanvasLayer(
    viewModel: EditorViewModel,
    cameraState: CameraState,
    chromeHolder: ChromeStateHolder,
) {
    val pageState by viewModel.pageRenderState.collectAsStateWithLifecycle()
    val chromeState by viewModel.chromeState.collectAsStateWithLifecycle()
    val wetBrush by viewModel.currentWetBrush.collectAsStateWithLifecycle()
    val trueColorArgb = chromeState.activePenSlot?.colorArgb ?: ArchNoteInkPalette.INK_BLACK
    val activeStrokeColor = Color(
        viewModel.displayInkMapper.mapColor(trueColorArgb, pageState.effectivePaper, InkLayer.INK),
    )

    DrawingSurface(
        pageId = pageState.pageId,
        strokesRevision = pageState.strokesRevision,
        strokes = pageState.strokes,
        selectedStrokeIds = pageState.selectedStrokeIds,
        selectionBoundsWorld = pageState.selectionBoundsWorld,
        lassoDragOffsetWorld = pageState.lassoDragOffsetWorld,
        activeLassoPolygonWorld = pageState.activeLassoPolygonWorld,
        shapeHandlesWorld = pageState.shapeHandlesWorld,
        rotationHandleWorld = pageState.rotationHandleWorld,
        transformBadgeText = pageState.transformBadgeText,
        rulerState = viewModel.rulerState,
        activeStrokeColor = activeStrokeColor,
        paperType = pageState.effectivePaper,
        templateType = pageState.template,
        pageWidthUnits = pageState.pageWidthUnits,
        pageHeightUnits = pageState.pageHeightUnits,
        cameraState = cameraState,
        textureStore = viewModel.textureStore,
        currentWetBrush = wetBrush,
        isStylusInkingTool = chromeState.isStylusInkingTool,
        isHighlighterTool = chromeState.isHighlighterTool,
        isEraserTool = chromeState.isEraserTool,
        isLassoTool = chromeState.isLassoTool,
        eraserRadiusUnits = chromeState.eraserSize.radiusUnits,
        onStrokesFinished = viewModel::onStrokesFinished,
        onShapeSnapped = viewModel::onShapeSnapped,
        onRulerManipulateStart = {
            chromeHolder.onChromeInteraction()
            if (chromeHolder.activeSurface != TransientSurface.SelectionBar) {
                chromeHolder.dismissSurface()
            }
        },
        onRulerUpdate = viewModel::updateRuler,
        onRulerStrokeFinished = viewModel::onRulerStrokeFinished,
        onStylusDown = {
            chromeHolder.onStylusDownOnCanvas(
                mode = chromeState.workspaceMode,
                hasActiveSelection = chromeState.hasSelection,
            )
        },
        onEraseStart = viewModel::onEraseStart,
        onEraseMove = viewModel::onEraseMove,
        onEraseEnd = viewModel::onEraseEnd,
        onLassoDown = viewModel::onLassoDown,
        onLassoMove = viewModel::onLassoMove,
        onLassoUp = viewModel::onLassoUp,
        onSingleFingerTap = {
            chromeHolder.onSingleFingerTapOnCanvas(
                hasActiveSelection = chromeState.hasSelection,
                onClearSelection = viewModel::clearSelection,
            )
        },
        onTwoFingerTapUndo = viewModel::undo,
        onThreeFingerTapRedo = viewModel::redo,
    )
}

@Composable
private fun EditorChromeOverlay(
    viewModel: EditorViewModel,
    chromeHolder: ChromeStateHolder,
    getViewportCenterWorld: () -> Point2D,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.chromeState.collectAsStateWithLifecycle()
    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val density = LocalDensity.current

    LaunchedEffect(state.hasSelection) {
        chromeHolder.syncSelectionState(state.hasSelection)
    }

    val isCompact = windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.COMPACT
    // Always honor user's chosen dockAnchor reactively across portrait and landscape tablet widths
    val effectiveAnchor = state.settings.dockAnchor
    val isRetreated = chromeHolder.dockVisibility == DockVisibility.RETREATED
    val isPinned = chromeHolder.isPinned(state.workspaceMode)

    // Law R-2 & IR-3 motion: graphicsLayer-only translation + alpha (zero layout thrash!)
    val dockProgress by animateFloatAsState(
        targetValue = if (isRetreated) 0f else 1f,
        animationSpec = if (isRetreated) ArchNoteMotion.dockRetreat() else ArchNoteMotion.dockRecall(),
        label = "dockTranslation",
    )
    val dockAlpha by animateFloatAsState(
        targetValue = if (isRetreated) 0f else 1f,
        animationSpec = if (isRetreated) ArchNoteMotion.dockRetreat() else ArchNoteMotion.dockRecallAlpha(),
        label = "dockAlpha",
    )
    val handleAlpha by animateFloatAsState(
        targetValue = if (isRetreated) 1f else 0f,
        animationSpec = if (isRetreated) ArchNoteMotion.handleFadeIn() else ArchNoteMotion.handleFadeOut(),
        label = "edgeHandleAlpha",
    )

    val retreatDistancePx = with(density) { (ArchNoteSpacing.dockThickness + 48.dp).toPx() }
    val topBarRetreatPx = with(density) { (ArchNoteSpacing.topBarHeight + 24.dp).toPx() }

    Box(modifier = Modifier.fillMaxSize()) {
        // Floating Top Bar (retreats & recalls together with the dock per §4.7)
        EditorTopBar(
            state = state,
            isCompact = isCompact,
            onBack = {
                chromeHolder.onChromeInteraction()
                onNavigateBack()
            },
            onUndo = {
                chromeHolder.onChromeInteraction()
                viewModel.undo()
            },
            onRedo = {
                chromeHolder.onChromeInteraction()
                viewModel.redo()
            },
            onPaperClick = { chromeHolder.toggleSurface(TransientSurface.PaperAndTemplate) },
            onPrevPage = {
                chromeHolder.onChromeInteraction()
                viewModel.goToPage(state.pageIndex - 1)
            },
            onNextPage = {
                chromeHolder.onChromeInteraction()
                viewModel.goToPage(state.pageIndex + 1)
            },
            onAddPage = {
                chromeHolder.onChromeInteraction()
                viewModel.addNewPage()
            },
            onOpenSettings = {
                chromeHolder.onChromeInteraction()
                onOpenSettings()
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = ArchNoteSpacing.space2, start = ArchNoteSpacing.space4, end = ArchNoteSpacing.space4)
                .graphicsLayer {
                    translationY = -(1f - dockProgress) * topBarRetreatPx
                    alpha = dockAlpha.coerceIn(0f, 1f)
                },
        )

        // Single Transient Surface Host (Zero-Overlap Law Z-1 & Stylus Instant Dismiss Law Z-2)
        // Strictly constrained inside window safe bounds AND offset away from the Top Bar & active Dock edge.
        val surface = chromeHolder.activeSurface
        val dockClearance = ArchNoteSpacing.dockThickness + ArchNoteSpacing.space6 + ArchNoteSpacing.popoverGap
        val topBarClearance = ArchNoteSpacing.topBarHeight + ArchNoteSpacing.space2 + ArchNoteSpacing.popoverGap
        val edgeMargin = ArchNoteSpacing.space4

        val safeLeft = if (effectiveAnchor == DockAnchor.LEFT) dockClearance else edgeMargin
        val safeRight = if (effectiveAnchor == DockAnchor.RIGHT) dockClearance else edgeMargin
        val safeTop = topBarClearance
        val safeBottom = if (effectiveAnchor == DockAnchor.BOTTOM) dockClearance else edgeMargin

        val surfaceAlignment = when (surface) {
            TransientSurface.PaperAndTemplate -> AbsoluteAlignment.TopRight
            TransientSurface.SelectionBar -> Alignment.TopCenter
            else -> when (effectiveAnchor) {
                DockAnchor.BOTTOM -> Alignment.BottomCenter
                DockAnchor.LEFT -> AbsoluteAlignment.CenterLeft
                DockAnchor.RIGHT -> AbsoluteAlignment.CenterRight
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .absolutePadding(
                    left = safeLeft,
                    top = safeTop,
                    right = safeRight,
                    bottom = safeBottom,
                ),
        ) {
            val maxSafeWidthPx = constraints.maxWidth
            val maxSafeHeightPx = constraints.maxHeight

            AnimatedVisibility(
                visible = surface != null && !isRetreated,
                enter = fadeIn(ArchNoteMotion.popoverEnter()) + scaleIn(
                    initialScale = 0.92f,
                    transformOrigin = TransformOrigin.Center,
                    animationSpec = ArchNoteMotion.popoverEnter(),
                ),
                exit = if (chromeHolder.lastDismissedByStylus) {
                    fadeOut(ArchNoteMotion.popoverExitStylus())
                } else {
                    fadeOut(ArchNoteMotion.popoverExitNormal()) + scaleOut(
                        targetScale = 0.96f,
                        animationSpec = ArchNoteMotion.popoverExitNormal(),
                    )
                },
                modifier = Modifier
                    .align(surfaceAlignment)
                    .layout { measurable, childConstraints ->
                        val bounded = childConstraints.copy(
                            minWidth = 0,
                            maxWidth = maxSafeWidthPx.coerceAtLeast(0),
                            minHeight = 0,
                            maxHeight = maxSafeHeightPx.coerceAtLeast(0),
                        )
                        val placeable = measurable.measure(bounded)
                        val clampedW = placeable.width.coerceIn(0, maxSafeWidthPx.coerceAtLeast(0))
                        val clampedH = placeable.height.coerceIn(0, maxSafeHeightPx.coerceAtLeast(0))
                        layout(clampedW, clampedH) {
                            placeable.place(0, 0)
                        }
                    },
            ) {
                when (val currentSurface = surface) {
                    is TransientSurface.PenConfig -> {
                        val slot = state.penSlots.getOrNull(currentSurface.slotIndex)
                        if (slot != null) {
                            PenConfigPopover(
                                slot = slot,
                                paperType = state.effectivePaper,
                                recentColors = state.recentColors,
                                brushRegistry = viewModel.brushRegistry,
                                displayInkMapper = viewModel.displayInkMapper,
                                textureStore = viewModel.textureStore,
                                pressureSensitivity = state.settings.pressureSensitivity,
                                onUpdate = { kind, color, size, style, hardness ->
                                    chromeHolder.onChromeInteraction()
                                    viewModel.updatePenSlot(
                                        slotIndex = currentSurface.slotIndex,
                                        brushKind = kind,
                                        colorArgb = color,
                                        sizeUnits = size,
                                        lineStyle = style,
                                        graphiteHardness = hardness,
                                    )
                                },
                            )
                        }
                    }
                    TransientSurface.HighlighterConfig -> {
                        HighlighterConfigPopover(
                            colorArgb = state.highlighterColorArgb,
                            sizeUnits = state.highlighterSizeUnits,
                            paperType = state.effectivePaper,
                            brushRegistry = viewModel.brushRegistry,
                            displayInkMapper = viewModel.displayInkMapper,
                            textureStore = viewModel.textureStore,
                            onUpdate = { color, size ->
                                chromeHolder.onChromeInteraction()
                                viewModel.updateHighlighter(color, size)
                            },
                        )
                    }
                    TransientSurface.EraserConfig -> {
                        EraserConfigPopover(
                            selectedSize = state.eraserSize,
                            onSelectSize = { size ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setEraserSize(size)
                            },
                        )
                    }
                    TransientSurface.LineStylePicker -> {
                        val currentStyle = state.activePenSlot?.effectiveLineStyle() ?: com.archnote.core.model.LineStyle.SOLID
                        LineStylePopover(
                            selectedStyle = currentStyle,
                            onSelect = { style ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setActiveLineStyle(style)
                                chromeHolder.dismissSurface()
                            },
                        )
                    }
                    TransientSurface.PaperAndTemplate -> {
                        PaperAndTemplatePopover(
                            currentPaper = state.effectivePaper,
                            currentTemplate = state.template,
                            onSelectPaper = { paper ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setPaperType(paper)
                            },
                            onSelectTemplate = { tpl ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setTemplateType(tpl)
                            },
                        )
                    }
                    TransientSurface.StampPicker -> {
                        val rawColor = state.activePenSlot?.colorArgb
                            ?: state.penSlots.firstOrNull()?.colorArgb
                            ?: ArchNoteInkPalette.INK_BLACK
                        val displayColor = Color(
                            viewModel.displayInkMapper.mapColor(rawColor, state.effectivePaper, InkLayer.INK),
                        )
                        EngineeringStampPopover(
                            activeInkColor = displayColor,
                            onSelectStamp = { kind ->
                                chromeHolder.dismissSurface()
                                viewModel.placeStamp(kind, getViewportCenterWorld())
                            },
                        )
                    }
                    TransientSurface.SelectionBar -> {
                        SelectionContextBar(
                            onRecolor = { argb -> viewModel.recolorSelection(argb) },
                            onDelete = { viewModel.deleteSelection() },
                            onDone = { viewModel.clearSelection() },
                        )
                    }
                    TransientSurface.PageMenu, null -> Unit
                }
            }
        }

        // Floating Pen Dock — physical AbsoluteAlignment so Left/Right are NEVER flipped by RTL
        val dockAlignment = when (effectiveAnchor) {
            DockAnchor.BOTTOM -> Alignment.BottomCenter
            DockAnchor.LEFT -> AbsoluteAlignment.CenterLeft
            DockAnchor.RIGHT -> AbsoluteAlignment.CenterRight
        }
        val dockPaddingModifier = when (effectiveAnchor) {
            DockAnchor.BOTTOM -> Modifier
                .windowInsetsPadding(WindowInsets.mandatorySystemGestures.only(WindowInsetsSides.Bottom))
                .padding(bottom = ArchNoteSpacing.space4)
            DockAnchor.LEFT -> Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Left))
                .absolutePadding(left = ArchNoteSpacing.space4)
            DockAnchor.RIGHT -> Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Right))
                .absolutePadding(right = ArchNoteSpacing.space4)
        }

        FloatingPenDock(
            state = state,
            isPinned = isPinned,
            isStampPickerOpen = surface == TransientSurface.StampPicker,
            anchor = effectiveAnchor,
            isCompact = isCompact,
            displayInkMapper = viewModel.displayInkMapper,
            onToggleMode = {
                chromeHolder.onChromeInteraction()
                chromeHolder.dismissSurface()
                viewModel.toggleWorkspaceMode()
            },
            onPenSlotClick = { idx ->
                val targetTool = PenSlotStateReducer.activeToolForSlot(idx)
                if (state.activeTool == targetTool) {
                    chromeHolder.toggleSurface(TransientSurface.PenConfig(idx))
                } else {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.selectTool(targetTool)
                }
            },
            onHighlighterClick = {
                if (state.activeTool == ActiveTool.HIGHLIGHTER) {
                    chromeHolder.toggleSurface(TransientSurface.HighlighterConfig)
                } else {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.selectTool(ActiveTool.HIGHLIGHTER)
                }
            },
            onEraserClick = {
                if (state.activeTool == ActiveTool.ERASER) {
                    chromeHolder.toggleSurface(TransientSurface.EraserConfig)
                } else {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.selectTool(ActiveTool.ERASER)
                }
            },
            onLassoClick = {
                chromeHolder.onChromeInteraction()
                chromeHolder.dismissSurface()
                viewModel.selectTool(ActiveTool.LASSO)
            },
            onRulerClick = {
                chromeHolder.onChromeInteraction()
                chromeHolder.dismissSurface()
                viewModel.toggleRuler(getViewportCenterWorld())
            },
            onLineStyleClick = {
                chromeHolder.toggleSurface(TransientSurface.LineStylePicker)
            },
            onStampsClick = {
                chromeHolder.toggleSurface(TransientSurface.StampPicker)
            },
            onQuickColorClick = { argb ->
                chromeHolder.onChromeInteraction()
                viewModel.selectQuickColor(argb)
            },
            onTogglePin = {
                chromeHolder.togglePin(state.workspaceMode)
            },
            modifier = Modifier
                .align(dockAlignment)
                .then(dockPaddingModifier)
                .graphicsLayer {
                    when (effectiveAnchor) {
                        DockAnchor.BOTTOM -> translationY = (1f - dockProgress) * retreatDistancePx
                        DockAnchor.LEFT -> translationX = -(1f - dockProgress) * retreatDistancePx
                        DockAnchor.RIGHT -> translationX = (1f - dockProgress) * retreatDistancePx
                    }
                    alpha = dockAlpha.coerceIn(0f, 1f)
                },
        )

        // Retreated Edge Handle: sits >= 20 dp above navigationBars / gesture bar so it never
        // triggers system Home swipe and remains clearly visible on light & dark paper.
        if (isRetreated || handleAlpha > 0.01f) {
            val handlePadding = when (effectiveAnchor) {
                DockAnchor.BOTTOM -> Modifier
                    .windowInsetsPadding(
                        WindowInsets.navigationBars
                            .union(WindowInsets.mandatorySystemGestures)
                            .only(WindowInsetsSides.Bottom),
                    )
                    .padding(bottom = 22.dp)
                DockAnchor.LEFT -> Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Left))
                    .absolutePadding(left = ArchNoteSpacing.space2)
                DockAnchor.RIGHT -> Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Right))
                    .absolutePadding(right = ArchNoteSpacing.space2)
            }
            RetreatedEdgeHandle(
                anchor = effectiveAnchor,
                onRecall = { chromeHolder.recallDock() },
                modifier = Modifier
                    .align(dockAlignment)
                    .then(handlePadding)
                    .graphicsLayer { alpha = handleAlpha.coerceIn(0f, 1f) },
            )
        }
    }
}

private class ViewportSizeHolder {
    var size: IntSize = IntSize.Zero
}
