package com.archnote.feature.canvas

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteInkPalette
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.ui.motion.ArchMotion
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig
import com.archnote.core.designsystem.ui.motion.tactilePress
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.model.ActiveTool
import com.archnote.core.model.BrushKind
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.PenSlot
import com.archnote.core.model.ToolbarToolId
import com.archnote.core.model.WorkspaceMode

/**
 * Fixed-width core tools rendered directly on [FloatingPenDock].
 * Secondary tools (Text, Image, Paste, Magnetic Ruler, Stamps, Triangle Helper, Math Solver, Line Style)
 * live inside the unified [TransientSurface.ToolsHub] popover so the dock width never grows.
 */
enum class CoreDockTool {
    PEN_SLOT_0,
    PEN_SLOT_1,
    PEN_SLOT_2,
    HIGHLIGHTER,
    ERASER,
    LASSO,
    TOOLS_HUB,
}

object DockLayoutSpec {
    private val CORE_TOOLS: List<CoreDockTool> = listOf(
        CoreDockTool.PEN_SLOT_0,
        CoreDockTool.PEN_SLOT_1,
        CoreDockTool.PEN_SLOT_2,
        CoreDockTool.HIGHLIGHTER,
        CoreDockTool.ERASER,
        CoreDockTool.LASSO,
        CoreDockTool.TOOLS_HUB,
    )

    /** Constant compact tool list across both Study and Engineering modes. */
    fun coreToolsFor(mode: WorkspaceMode): List<CoreDockTool> = CORE_TOOLS

    /** Subtle active dot badge on the Tools button when a persistent hub tool is active. */
    fun hasActivePersistentToolBadge(
        state: EditorChromeUiState,
        isClassWizOpen: Boolean = false,
    ): Boolean = state.isRulerVisible ||
        state.activeTool == ActiveTool.TEXT ||
        state.activeTool == ActiveTool.LASER ||
        state.activeTool == ActiveTool.SHAPES ||
        isClassWizOpen

    fun isToolsHubOrChildSurface(surface: TransientSurface?): Boolean = when (surface) {
        TransientSurface.ToolsHub,
        TransientSurface.StampPicker,
        TransientSurface.ImageInsert,
        TransientSurface.TriangleHelper,
        TransientSurface.MathControls,
        TransientSurface.LineStylePicker,
        TransientSurface.LaserConfig,
        -> true
        else -> false
    }
}

/**
 * Realistic Illustrated Floating Pen Case Dock (Honor Notes style, DESIGN_SYSTEM §4.4 v1.1).
 *
 * - Compact fixed-width "Pens-Only" dock: 3 favorite pen slots, Highlighter, Eraser, Lasso,
 *   and ONE single `Tools` hub button so the dock width stays sleek across all workspace modes.
 * - Selected tool rises ~12 dp smoothly via `graphicsLayer` spring animation and tints its nib/accent
 *   band with the live ink color.
 * - Built-in cluster of 5 quick color swatches for instant 1-tap color switching without opening a
 *   popover; tapping the active pen a second time opens detailed brush/size/style/color settings.
 */
@Composable
fun FloatingPenDock(
    state: EditorChromeUiState,
    isPinned: Boolean,
    isToolsHubOpen: Boolean,
    hasActiveToolsBadge: Boolean = DockLayoutSpec.hasActivePersistentToolBadge(state),
    anchor: DockAnchor,
    isCompact: Boolean,
    displayInkMapper: DisplayInkMapper,
    onToggleMode: () -> Unit,
    onPenSlotClick: (Int) -> Unit,
    onHighlighterClick: () -> Unit,
    onEraserClick: () -> Unit,
    onLassoClick: () -> Unit,
    onToolsClick: () -> Unit,
    onLaserClick: () -> Unit = {},
    onShapesClick: () -> Unit = {},
    onTextClick: () -> Unit = {},
    onImageClick: () -> Unit = {},
    onStickyNoteClick: () -> Unit = {},
    onClassWizClick: () -> Unit = {},
    onRulerClick: () -> Unit = {},
    onStampsClick: () -> Unit = {},
    onTriangleHelperClick: () -> Unit = {},
    isClassWizOpen: Boolean = false,
    onQuickColorClick: (Int) -> Unit,
    onTogglePin: () -> Unit,
    onDockDragStart: () -> Unit = {},
    onDockDragDelta: (androidx.compose.ui.geometry.Offset) -> Unit = {},
    onDockDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isVertical = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT
    val colors = LocalArchNoteColors.current
    val motionConfig = LocalArchMotionConfig.current
    val reducedMotion = motionConfig.isReducedMotion
    val density = LocalDensity.current
    val toolBoundsMap = remember(anchor) { mutableStateMapOf<ActiveTool, Rect>() }
    val activeToolBounds = toolBoundsMap[state.activeTool]
    val dockItemPad = if (isVertical) {
        Modifier.padding(
            start = if (anchor == DockAnchor.RIGHT) 12.dp else 0.dp,
            end = if (anchor == DockAnchor.LEFT) 12.dp else 0.dp,
        )
    } else {
        Modifier.padding(top = 12.dp)
    }

    // Quick color swatches: 5 iconic colors for pens, or 5 highlighter colors when Highlighter active
    val quickSwatches = remember(state.activeTool, state.activePenSlot?.colorArgb, state.highlighterColorArgb) {
        if (state.isHighlighterTool) {
            listOf(
                ArchNoteInkPalette.HIGHLIGHT_LEMON,
                ArchNoteInkPalette.HIGHLIGHT_MINT,
                ArchNoteInkPalette.HIGHLIGHT_SKY,
                ArchNoteInkPalette.HIGHLIGHT_ROSE,
                ArchNoteInkPalette.HIGHLIGHT_APRICOT,
            )
        } else {
            val base = listOf(
                ArchNoteInkPalette.INK_BLACK,
                ArchNoteInkPalette.ROYAL_INK_BLUE,
                ArchNoteInkPalette.CRIMSON,
                ArchNoteInkPalette.FOREST_GREEN,
                ArchNoteInkPalette.BURNT_ORANGE,
            )
            val activeColor = state.activePenSlot?.colorArgb
            if (activeColor != null && activeColor !in base) {
                base.take(4) + activeColor
            } else {
                base
            }
        }
    }
    val activeQuickColorArgb = if (state.isHighlighterTool) {
        state.highlighterColorArgb
    } else {
        state.activePenSlot?.colorArgb
    }

    val caseShape = RoundedCornerShape(ArchNoteRadius.radiusXl)
    val pillAlignment = when (anchor) {
        DockAnchor.BOTTOM -> Alignment.BottomCenter
        DockAnchor.LEFT -> Alignment.CenterStart
        DockAnchor.RIGHT -> Alignment.CenterEnd
    }

    // Two-layer Box (`clip = false` outer) so realistic pens protrude smoothly out of the pill case!
    Box(
        modifier = modifier
            .then(if (isVertical) Modifier.wrapContentHeight() else Modifier)
            .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    // Block non-sibling fallthrough across the full dock envelope (including gaps
                    // between protruding pen nibs) without consuming child button clicks.
                    awaitPointerEvent(PointerEventPass.Final)
                }
            }
        },
        contentAlignment = pillAlignment,
    ) {
        // Layer 1: Glassmorphic pen case body
        ArchNoteGlassSurface(
            modifier = if (isVertical) {
                Modifier.matchParentSize().padding(
                    start = if (anchor == DockAnchor.RIGHT) 12.dp else 0.dp,
                    end = if (anchor == DockAnchor.LEFT) 12.dp else 0.dp,
                )
            } else {
                Modifier.matchParentSize().padding(top = 12.dp)
            },
            shape = caseShape,
            surfaceColor = colors.surfacePopover,
            elevation = 14.dp,
        ) {}

        // Layer 2: Tools & quick swatches protruding cleanly above/inward from the pill case
        val content: @Composable () -> Unit = {
            // Tactile Drag Grip Handle (⋮⋮) — press & drag with finger or stylus to dock at Bottom/Left/Right
            DockDragHandle(
                isVertical = isVertical,
                onDragStart = onDockDragStart,
                onDragDelta = onDockDragDelta,
                onDragEnd = onDockDragEnd,
                modifier = dockItemPad,
            )

            // Mode Switch (Study & Languages <-> Engineering & Math)
            DockIconButton(
                icon = if (state.workspaceMode == WorkspaceMode.STUDY) {
                    ArchNoteIcons.StudyMode
                } else {
                    ArchNoteIcons.EngineeringMode
                },
                contentDesc = "Switch mode, currently ${state.workspaceMode.displayName}",
                selected = false,
                onClick = onToggleMode,
                modifier = if (isVertical) {
                    Modifier.padding(
                        start = if (anchor == DockAnchor.RIGHT) 12.dp else 0.dp,
                        end = if (anchor == DockAnchor.LEFT) 12.dp else 0.dp,
                    )
                } else {
                    Modifier.padding(top = 12.dp)
                },
            )

            DockSeparator(
                isVertical = isVertical,
                modifier = if (isVertical) {
                    Modifier.padding(
                        start = if (anchor == DockAnchor.RIGHT) 12.dp else 0.dp,
                        end = if (anchor == DockAnchor.LEFT) 12.dp else 0.dp,
                    )
                } else {
                    Modifier.padding(top = 12.dp)
                },
            )

            // Customizable Floating Dock Tools (honors Toolbar Customization order & visibility, >= 1 visible)
            val normalizedSlots = remember(state.workspaceMode, state.penSlots) {
                PenSlotStateReducer.normalize(state.workspaceMode, state.penSlots)
            }
            val visibleCustomTools = remember(
                state.settings.toolbarCustomization,
                state.settings.pinnedShapesToDock,
                state.settings.pinnedLaserToDock,
                state.activeTool,
            ) {
                val base = state.settings.toolbarCustomization.visibleDockTools().toMutableList()
                if ((state.settings.pinnedShapesToDock || state.activeTool == ActiveTool.SHAPES) &&
                    ToolbarToolId.SHAPES !in base
                ) {
                    base.add(ToolbarToolId.SHAPES)
                }
                if ((state.settings.pinnedLaserToDock || state.activeTool == ActiveTool.LASER) &&
                    ToolbarToolId.LASER_POINTER !in base
                ) {
                    base.add(ToolbarToolId.LASER_POINTER)
                }
                base
            }
            visibleCustomTools.forEach { toolId ->
                when (toolId) {
                    ToolbarToolId.WRITING_TOOLS -> {
                        for (idx in 0..2) {
                            val slot = normalizedSlots[idx]
                            val tool = PenSlotStateReducer.activeToolForSlot(idx)
                            val selected = state.activeTool == tool
                            val displayColor = Color(
                                displayInkMapper.mapColor(slot.colorArgb, state.effectivePaper, InkLayer.INK),
                            )
                            IllustratedPenSlotButton(
                                slot = slot,
                                displayColor = displayColor,
                                selected = selected,
                                anchor = anchor,
                                onClick = { onPenSlotClick(idx) },
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    toolBoundsMap[tool] = coords.boundsInParent()
                                },
                            )
                        }
                        IllustratedHighlighterButton(
                            color = Color(state.highlighterColorArgb),
                            selected = state.activeTool == ActiveTool.HIGHLIGHTER,
                            anchor = anchor,
                            onClick = onHighlighterClick,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                toolBoundsMap[ActiveTool.HIGHLIGHTER] = coords.boundsInParent()
                            },
                        )
                    }
                    ToolbarToolId.ERASER -> {
                        IllustratedEraserButton(
                            selected = state.activeTool == ActiveTool.ERASER,
                            eraserLabel = state.eraserSize.label,
                            anchor = anchor,
                            onClick = onEraserClick,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                toolBoundsMap[ActiveTool.ERASER] = coords.boundsInParent()
                            },
                        )
                    }
                    ToolbarToolId.LASSO -> {
                        IllustratedLassoButton(
                            selected = state.activeTool == ActiveTool.LASSO,
                            anchor = anchor,
                            onClick = onLassoClick,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                toolBoundsMap[ActiveTool.LASSO] = coords.boundsInParent()
                            },
                        )
                    }
                    ToolbarToolId.SHAPES -> {
                        DockIconButton(
                            icon = ArchNoteIcons.ShapesTool,
                            contentDesc = "Precision shapes tool",
                            selected = state.activeTool == ActiveTool.SHAPES,
                            onClick = onShapesClick,
                            modifier = dockItemPad,
                        )
                    }
                    ToolbarToolId.TEXT -> {
                        DockIconButton(
                            icon = ArchNoteIcons.TextBox,
                            contentDesc = "Text tool",
                            selected = state.activeTool == ActiveTool.TEXT,
                            onClick = onTextClick,
                            modifier = dockItemPad,
                        )
                    }
                    ToolbarToolId.IMAGES -> {
                        DockIconButton(
                            icon = ArchNoteIcons.Image,
                            contentDesc = "Insert image or capture photo",
                            selected = false,
                            onClick = onImageClick,
                            modifier = dockItemPad,
                        )
                    }
                    ToolbarToolId.STICKY_NOTES -> {
                        DockIconButton(
                            icon = ArchNoteIcons.StickyNote,
                            contentDesc = "Add sticky note",
                            selected = false,
                            onClick = onStickyNoteClick,
                            modifier = dockItemPad,
                        )
                    }
                    ToolbarToolId.LASER_POINTER -> {
                        DockIconButton(
                            icon = ArchNoteIcons.LaserPointer,
                            contentDesc = "Laser pointer",
                            selected = state.activeTool == ActiveTool.LASER,
                            tintOverride = if (state.activeTool == ActiveTool.LASER) Color(0xFFFF2D2D) else null,
                            onClick = onLaserClick,
                            modifier = dockItemPad,
                        )
                    }
                    ToolbarToolId.CLASSWIZ_CALC -> {
                        DockIconButton(
                            icon = ArchNoteIcons.Calculator,
                            contentDesc = "ClassWiz calculator",
                            selected = isClassWizOpen,
                            onClick = onClassWizClick,
                            modifier = dockItemPad,
                        )
                    }
                    ToolbarToolId.MAGNETIC_RULER -> {
                        DockIconButton(
                            icon = ArchNoteIcons.Ruler,
                            contentDesc = "Magnetic ruler",
                            selected = state.isRulerVisible,
                            onClick = onRulerClick,
                            modifier = dockItemPad,
                        )
                    }
                    ToolbarToolId.ENGINEERING_STAMPS -> {
                        DockIconButton(
                            icon = ArchNoteIcons.Stamps,
                            contentDesc = "Engineering stamps",
                            selected = false,
                            onClick = onStampsClick,
                            modifier = dockItemPad,
                        )
                    }
                    ToolbarToolId.TRIANGLE_HELPER -> {
                        DockIconButton(
                            icon = ArchNoteIcons.TriangleHelper,
                            contentDesc = "Triangle helper",
                            selected = false,
                            onClick = onTriangleHelperClick,
                            modifier = dockItemPad,
                        )
                    }
                }
            }

            DockSeparator(
                isVertical = isVertical,
                modifier = dockItemPad,
            )
            DockIconButton(
                icon = ArchNoteIcons.ToolsGrid,
                contentDesc = "Tools hub",
                selected = isToolsHubOpen,
                showActiveBadge = hasActiveToolsBadge,
                onClick = onToolsClick,
                modifier = dockItemPad,
            )

            // Built-in Quick Color Swatch Cluster (1-tap color switch without popover)
            if (!isCompact) {
                DockSeparator(
                    isVertical = isVertical,
                    modifier = if (isVertical) {
                        Modifier.padding(
                            start = if (anchor == DockAnchor.RIGHT) 12.dp else 0.dp,
                            end = if (anchor == DockAnchor.LEFT) 12.dp else 0.dp,
                        )
                    } else {
                        Modifier.padding(top = 12.dp)
                    },
                )
                QuickColorCluster(
                    swatches = quickSwatches,
                    activeColorArgb = activeQuickColorArgb,
                    isHighlighter = state.isHighlighterTool,
                    isVertical = isVertical,
                    onSelectColor = onQuickColorClick,
                    modifier = if (isVertical) {
                        Modifier.padding(
                            start = if (anchor == DockAnchor.RIGHT) 12.dp else 0.dp,
                            end = if (anchor == DockAnchor.LEFT) 12.dp else 0.dp,
                        )
                    } else {
                        Modifier.padding(top = 12.dp)
                    },
                )
            }

            DockSeparator(
                isVertical = isVertical,
                modifier = if (isVertical) {
                    Modifier.padding(
                        start = if (anchor == DockAnchor.RIGHT) 12.dp else 0.dp,
                        end = if (anchor == DockAnchor.LEFT) 12.dp else 0.dp,
                    )
                } else {
                    Modifier.padding(top = 12.dp)
                },
            )

            // Pin Toggle (Law R-4)
            PinDockButton(
                isPinned = isPinned,
                onClick = onTogglePin,
                modifier = if (isVertical) {
                    Modifier.padding(
                        start = if (anchor == DockAnchor.RIGHT) 12.dp else 0.dp,
                        end = if (anchor == DockAnchor.LEFT) 12.dp else 0.dp,
                    )
                } else {
                    Modifier.padding(top = 12.dp)
                },
            )
        }

        // Gliding Liquid Glass highlight pill that slides smoothly behind the active pen/tool
        val pillX by animateFloatAsState(
            targetValue = activeToolBounds?.left ?: 0f,
            animationSpec = ArchMotion.spatialSnappy(reducedMotion),
            label = "dockActivePillX",
        )
        val pillY by animateFloatAsState(
            targetValue = activeToolBounds?.top ?: 0f,
            animationSpec = ArchMotion.spatialSnappy(reducedMotion),
            label = "dockActivePillY",
        )
        val pillAlpha by animateFloatAsState(
            targetValue = if (activeToolBounds != null) 1f else 0f,
            animationSpec = ArchMotion.effectsSmooth(reducedMotion),
            label = "dockActivePillAlpha",
        )
        val activeGlowBrush = remember(colors.primary, colors.isDarkChrome) {
            Brush.verticalGradient(
                colors = if (colors.isDarkChrome) {
                    listOf(
                        colors.primary.copy(alpha = 0.28f),
                        colors.primary.copy(alpha = 0.12f),
                    )
                } else {
                    listOf(
                        colors.primary.copy(alpha = 0.20f),
                        colors.primary.copy(alpha = 0.08f),
                    )
                },
            )
        }
        val padOffsetX = with(density) { (if (isVertical) 4.dp else 10.dp).toPx() }
        val padOffsetY = with(density) { (if (isVertical) 8.dp else 0.dp).toPx() }

        if (isVertical) {
            val vertScroll = rememberScrollState()
            Box(modifier = Modifier.wrapContentHeight()) {
                if (activeToolBounds != null && pillAlpha > 0.01f) {
                    val wDp = with(density) { (activeToolBounds.width - 14.dp.toPx()).coerceAtLeast(36.dp.toPx()).toDp() }
                    val hDp = with(density) { (activeToolBounds.height - 4.dp.toPx()).coerceAtLeast(36.dp.toPx()).toDp() }
                    val insetX = with(density) { (if (anchor == DockAnchor.RIGHT) 12.dp else 2.dp).toPx() }
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = padOffsetX + pillX + insetX
                                translationY = padOffsetY + pillY - vertScroll.value.toFloat() + 2.dp.toPx()
                                alpha = pillAlpha
                            }
                            .size(width = wDp, height = hDp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(activeGlowBrush)
                            .border(1.dp, colors.primary.copy(alpha = 0.38f), RoundedCornerShape(14.dp)),
                    )
                }
                Column(
                    modifier = Modifier
                        .wrapContentHeight()
                        .verticalScroll(vertScroll)
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    content()
                }
            }
        } else {
            Box {
                if (activeToolBounds != null && pillAlpha > 0.01f) {
                    val wDp = with(density) { (activeToolBounds.width - 4.dp.toPx()).coerceAtLeast(36.dp.toPx()).toDp() }
                    val hDp = with(density) { (activeToolBounds.height - 16.dp.toPx()).coerceAtLeast(42.dp.toPx()).toDp() }
                    val insetTop = with(density) { 14.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = padOffsetX + pillX + 2.dp.toPx()
                                translationY = padOffsetY + pillY + insetTop
                                alpha = pillAlpha
                            }
                            .size(width = wDp, height = hDp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(activeGlowBrush)
                            .border(1.dp, colors.primary.copy(alpha = 0.38f), RoundedCornerShape(14.dp)),
                    )
                }
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 0.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun DockDragHandle(
    isVertical: Boolean,
    onDragStart: () -> Unit,
    onDragDelta: (androidx.compose.ui.geometry.Offset) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = modifier
            .size(
                width = if (isVertical) 44.dp else 30.dp,
                height = if (isVertical) 30.dp else 54.dp,
            )
            .semantics { contentDescription = "Drag to reposition dock" }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(
                    width = if (isVertical) 32.dp else 22.dp,
                    height = if (isVertical) 22.dp else 32.dp,
                )
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surfaceRecessed.copy(alpha = 0.72f))
                .border(1.dp, colors.outlineHairline, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ArchNoteIcons.DragGrip,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        rotationZ = if (isVertical) 90f else 0f
                    },
            )
        }
    }
}

@Composable
private fun QuickColorCluster(
    swatches: List<Int>,
    activeColorArgb: Int?,
    isHighlighter: Boolean,
    isVertical: Boolean,
    onSelectColor: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val itemsContent: @Composable () -> Unit = {
        swatches.forEach { argb ->
            val selected = argb == activeColorArgb
            val swatchDiameter by animateDpAsState(
                targetValue = if (selected) 25.dp else 19.dp,
                animationSpec = ArchMotion.spatialSnappy(reducedMotion),
                label = "quickSwatchDiameter",
            )
            val ringAlpha by animateFloatAsState(
                targetValue = if (selected) 1f else 0f,
                animationSpec = ArchMotion.effectsSmooth(reducedMotion),
                label = "quickSwatchRingAlpha",
            )
            val fillColor = if (isHighlighter) Color(argb).copy(alpha = 0.92f) else Color(argb)
            Box(
                modifier = Modifier
                    .size(31.dp)
                    .tactilePress(scale = 0.91f)
                    .semantics { contentDescription = "Quick ink color" }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = { onSelectColor(argb) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (ringAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .size(swatchDiameter + 4.dp)
                            .graphicsLayer { alpha = ringAlpha }
                            .clip(CircleShape)
                            .border(2.dp, colors.primary, CircleShape),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(swatchDiameter)
                        .clip(CircleShape)
                        .background(fillColor)
                        .border(1.dp, Color(0x55FFFFFF), CircleShape),
                )
            }
        }
    }

    if (isVertical) {
        Column(
            modifier = modifier.padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsContent()
        }
    } else {
        Row(
            modifier = modifier.height(54.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsContent()
        }
    }
}

@Composable
private fun IllustratedPenSlotButton(
    slot: PenSlot,
    displayColor: Color,
    selected: Boolean,
    anchor: DockAnchor,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val density = LocalDensity.current
    val liftDp by animateDpAsState(
        targetValue = if (selected) {
            if (reducedMotion) 8.dp else 16.dp
        } else {
            0.dp
        },
        animationSpec = ArchMotion.spatialSnappy(reducedMotion),
        label = "penSlotLiftDp",
    )
    val widthMm = slot.sizeUnits / 10f
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT

    Box(
        modifier = modifier
            .size(
                width = if (isSide) 62.dp else 44.dp,
                height = if (isSide) 44.dp else 66.dp,
            )
            .tactilePress(scale = 0.94f)
            .semantics {
                contentDescription = "${slot.brushKind.name} ${"%.2f".format(widthMm)} millimeter" +
                    if (selected) ", selected" else ""
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = when (anchor) {
            DockAnchor.BOTTOM -> Alignment.BottomCenter
            DockAnchor.LEFT -> Alignment.CenterStart
            DockAnchor.RIGHT -> Alignment.CenterEnd
        },
    ) {
        IllustratedPenTool(
            brushKind = slot.brushKind,
            inkColor = displayColor,
            anchor = anchor,
            isDarkChrome = colors.isDarkChrome,
            modifier = Modifier.graphicsLayer {
                val liftPx = with(density) { liftDp.toPx() }
                when (anchor) {
                    DockAnchor.BOTTOM -> translationY = -liftPx
                    DockAnchor.LEFT -> translationX = liftPx
                    DockAnchor.RIGHT -> translationX = -liftPx
                }
            },
        )
    }
}

@Composable
private fun IllustratedHighlighterButton(
    color: Color,
    selected: Boolean,
    anchor: DockAnchor,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val density = LocalDensity.current
    val liftDp by animateDpAsState(
        targetValue = if (selected) {
            if (reducedMotion) 8.dp else 16.dp
        } else {
            0.dp
        },
        animationSpec = ArchMotion.spatialSnappy(reducedMotion),
        label = "highlighterLiftDp",
    )
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT

    Box(
        modifier = modifier
            .size(
                width = if (isSide) 62.dp else 44.dp,
                height = if (isSide) 44.dp else 66.dp,
            )
            .tactilePress(scale = 0.94f)
            .semantics {
                contentDescription = "Smart Highlighter" + if (selected) ", selected" else ""
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = when (anchor) {
            DockAnchor.BOTTOM -> Alignment.BottomCenter
            DockAnchor.LEFT -> Alignment.CenterStart
            DockAnchor.RIGHT -> Alignment.CenterEnd
        },
    ) {
        IllustratedPenTool(
            brushKind = BrushKind.HIGHLIGHTER,
            inkColor = color,
            anchor = anchor,
            isDarkChrome = colors.isDarkChrome,
            modifier = Modifier.graphicsLayer {
                val liftPx = with(density) { liftDp.toPx() }
                when (anchor) {
                    DockAnchor.BOTTOM -> translationY = -liftPx
                    DockAnchor.LEFT -> translationX = liftPx
                    DockAnchor.RIGHT -> translationX = -liftPx
                }
            },
        )
    }
}

@Composable
private fun IllustratedEraserButton(
    selected: Boolean,
    eraserLabel: String,
    anchor: DockAnchor,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val density = LocalDensity.current
    val liftDp by animateDpAsState(
        targetValue = if (selected) {
            if (reducedMotion) 8.dp else 16.dp
        } else {
            0.dp
        },
        animationSpec = ArchMotion.spatialSnappy(reducedMotion),
        label = "eraserLiftDp",
    )
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT

    Box(
        modifier = modifier
            .size(
                width = if (isSide) 62.dp else 44.dp,
                height = if (isSide) 44.dp else 66.dp,
            )
            .tactilePress(scale = 0.94f)
            .semantics {
                contentDescription = "Stroke eraser, $eraserLabel" + if (selected) ", selected" else ""
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = when (anchor) {
            DockAnchor.BOTTOM -> Alignment.BottomCenter
            DockAnchor.LEFT -> Alignment.CenterStart
            DockAnchor.RIGHT -> Alignment.CenterEnd
        },
    ) {
        IllustratedEraserTool(
            anchor = anchor,
            selected = selected,
            modifier = Modifier.graphicsLayer {
                val liftPx = with(density) { liftDp.toPx() }
                when (anchor) {
                    DockAnchor.BOTTOM -> translationY = -liftPx
                    DockAnchor.LEFT -> translationX = liftPx
                    DockAnchor.RIGHT -> translationX = -liftPx
                }
            },
        )
    }
}

@Composable
private fun IllustratedLassoButton(
    selected: Boolean,
    anchor: DockAnchor,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val density = LocalDensity.current
    val liftDp by animateDpAsState(
        targetValue = if (selected) {
            if (reducedMotion) 6.dp else 14.dp
        } else {
            0.dp
        },
        animationSpec = ArchMotion.spatialSnappy(reducedMotion),
        label = "lassoLiftDp",
    )
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT

    Box(
        modifier = modifier
            .size(
                width = if (isSide) 62.dp else 44.dp,
                height = if (isSide) 44.dp else 66.dp,
            )
            .tactilePress(scale = 0.94f)
            .semantics {
                contentDescription = "Lasso selection" + if (selected) ", selected" else ""
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = when (anchor) {
            DockAnchor.BOTTOM -> Alignment.BottomCenter
            DockAnchor.LEFT -> Alignment.CenterStart
            DockAnchor.RIGHT -> Alignment.CenterEnd
        },
    ) {
        IllustratedLassoTool(
            selected = selected,
            accentColor = colors.primary,
            inactiveColor = colors.onSurface,
            modifier = Modifier.graphicsLayer {
                val liftPx = with(density) { liftDp.toPx() }
                when (anchor) {
                    DockAnchor.BOTTOM -> translationY = -liftPx
                    DockAnchor.LEFT -> translationX = liftPx
                    DockAnchor.RIGHT -> translationX = -liftPx
                }
            },
        )
    }
}

@Composable
private fun DockSeparator(
    isVertical: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = modifier.then(
            if (isVertical) {
                Modifier
                    .padding(vertical = 4.dp)
                    .width(24.dp)
                    .height(1.dp)
                    .background(colors.outlineHairline)
            } else {
                Modifier
                    .height(54.dp)
                    .padding(horizontal = 4.dp)
                    .width(1.dp)
                    .padding(vertical = 14.dp)
                    .background(colors.outlineHairline)
            },
        ),
    )
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    contentDesc: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tintOverride: Color? = null,
    showActiveBadge: Boolean = false,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val interactionSource = remember { MutableInteractionSource() }
    val pillBg by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else Color.Transparent,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "dockIconBg",
    )
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 54.dp)
            .tactilePress(scale = 0.93f)
            .semantics { contentDescription = contentDesc }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(pillBg)
                .then(
                    if (selected) {
                        Modifier.border(1.2.dp, colors.primary.copy(alpha = 0.55f), CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tintOverride ?: if (selected) colors.onPrimaryContainer else colors.onSurface,
                modifier = Modifier.size(21.dp),
            )
            if (showActiveBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 5.dp, end = 5.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
            }
        }
    }
}

@Composable
private fun PinDockButton(
    isPinned: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(width = 40.dp, height = 54.dp)
            .tactilePress(scale = 0.92f)
            .semantics {
                contentDescription = if (isPinned) "Unpin dock" else "Pin dock"
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isPinned) ArchNoteIcons.PinFilled else ArchNoteIcons.PinOutline,
            contentDescription = null,
            tint = if (isPinned) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Retreated Edge Handle (DESIGN_SYSTEM §4.5, Laws R-2, R-3, IR-1).
 * High-contrast translucent dark capsule with crisp hairline border and inner grabber pill so it
 * stays clearly visible and tappable on both light and dark paper without triggering system Home gestures.
 * Recalls dock on tap OR inward swipe >= 24 dp.
 */
@Composable
fun RetreatedEdgeHandle(
    anchor: DockAnchor,
    onRecall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 24.dp.toPx() }
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT
    var dragAccumulator by remember { mutableFloatStateOf(0f) }

    val capsuleBg = Color(0xC41E1F23)      // Translucent dark charcoal (77%) readable on all paper palettes
    val capsuleBorder = Color(0x4DFFFFFF)  // Crisp thin border (30% white)
    val grabberColor = Color(0xEBF4F3F0)   // Crisp inner pill (92% off-white)

    val baseModifier = modifier
        .then(if (isSide) Modifier.systemGestureExclusion() else Modifier)
        .size(
            width = if (isSide) 44.dp else 88.dp,
            height = if (isSide) 88.dp else 44.dp,
        )
        .semantics { contentDescription = "Recall writing tools" }
        .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onRecall,
        )
        .pointerInput(anchor) {
            detectDragGestures(
                onDragStart = { dragAccumulator = 0f },
                onDrag = { _, dragAmount ->
                    val inward = when (anchor) {
                        DockAnchor.BOTTOM -> -dragAmount.y
                        DockAnchor.LEFT -> dragAmount.x
                        DockAnchor.RIGHT -> -dragAmount.x
                    }
                    dragAccumulator += inward
                    if (dragAccumulator >= swipeThresholdPx) {
                        dragAccumulator = 0f
                        onRecall()
                    }
                },
            )
        }

    Box(
        modifier = baseModifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(
                    width = if (isSide) 20.dp else 64.dp,
                    height = if (isSide) 64.dp else 20.dp,
                )
                .clip(CircleShape)
                .background(capsuleBg)
                .border(width = 1.dp, color = capsuleBorder, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(
                        width = if (isSide) 3.5.dp else 32.dp,
                        height = if (isSide) 32.dp else 3.5.dp,
                    )
                    .clip(CircleShape)
                    .background(grabberColor),
            )
        }
    }
}

/**
 * Floating Editor Top Bar (DESIGN_SYSTEM §4.7).
 * Height 48 dp, translucent glass pill, retreats & recalls in sync with the dock.
 */
@Composable
fun EditorTopBar(
    state: EditorChromeUiState,
    isCompact: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPaste: () -> Unit = {},
    onPaperClick: () -> Unit,
    onPageIndicatorClick: () -> Unit = {},
    onOpenPageManager: () -> Unit = {},
    onPrevPage: () -> Unit = {},
    onNextPage: () -> Unit = {},
    onAddPage: () -> Unit,
    onExportPdf: () -> Unit = {},
    onOpenBookmarksOutline: () -> Unit = {},
    onToggleDocumentSearch: () -> Unit = {},
    onToggleWritingLock: () -> Unit = {},
    onMoreMenuClick: () -> Unit = {},
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    BoxWithConstraints(
        modifier = modifier.padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val budget = TopBarLayoutBudget.compute(
            availableWidthDp = maxWidth.value,
            isCompact = isCompact,
        )
        ArchNoteGlassSurface(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .height(ArchNoteSpacing.topBarHeight),
            shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
            surfaceColor = colors.surfacePopover,
            elevation = 10.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TopBarIconButton(
                    icon = ArchNoteIcons.Back,
                    contentDesc = "Back to Library",
                    enabled = true,
                    onClick = onBack,
                )

                if (budget.showTitle) {
                    Text(
                        text = state.notebookTitle.ifBlank { "ArchNote" },
                        style = ArchNoteTypography.labelLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(
                                min = budget.titleMinWidthDp.dp,
                                max = budget.titleMaxWidthDp.dp,
                            )
                            .padding(horizontal = 6.dp),
                    )
                }

                TopBarDivider()

                // Fixed non-shifting page indicator badge (tap to jump / page overview)
                Box(
                    modifier = Modifier
                        .widthIn(min = 58.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface.copy(alpha = 0.55f))
                        .border(1.dp, colors.outlineHairline, RoundedCornerShape(12.dp))
                        .semantics { contentDescription = "Page ${state.pageIndex + 1} of ${state.pageCount}" }
                        .clickable(
                            role = Role.Button,
                            onClick = onPageIndicatorClick,
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${state.pageIndex + 1} / ${state.pageCount}",
                        style = ArchNoteTypography.labelMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (budget.showPageGridButton) {
                    TopBarIconButton(
                        icon = ArchNoteIcons.PageGrid,
                        contentDesc = "Manage pages",
                        enabled = true,
                        onClick = onOpenPageManager,
                    )
                }
                TopBarIconButton(
                    icon = ArchNoteIcons.Add,
                    contentDesc = "Add page",
                    enabled = true,
                    onClick = onAddPage,
                )

                TopBarDivider()

                TopBarIconButton(
                    icon = ArchNoteIcons.Undo,
                    contentDesc = "Undo",
                    enabled = state.canUndo,
                    onClick = onUndo,
                )
                TopBarIconButton(
                    icon = ArchNoteIcons.Redo,
                    contentDesc = "Redo",
                    enabled = state.canRedo,
                    onClick = onRedo,
                )
                if (budget.showPasteButton) {
                    TopBarIconButton(
                        icon = ArchNoteIcons.Paste,
                        contentDesc = "Paste from clipboard",
                        enabled = true,
                        tintOverride = if (state.hasInternalClipboard) colors.primary else null,
                        onClick = onPaste,
                    )
                }

                TopBarDivider()

                TopBarIconButton(
                    icon = ArchNoteIcons.PaperSettings,
                    contentDesc = "Paper and template",
                    enabled = true,
                    onClick = onPaperClick,
                )
                if (budget.showExportButton) {
                    TopBarIconButton(
                        icon = ArchNoteIcons.Download,
                        contentDesc = "Export PDF",
                        enabled = true,
                        onClick = onExportPdf,
                    )
                }
                TopBarIconButton(
                    icon = ArchNoteIcons.Search,
                    contentDesc = "Search in document",
                    enabled = true,
                    tintOverride = if (state.isDocumentSearchVisible) colors.primary else null,
                    onClick = onToggleDocumentSearch,
                )
                if (budget.showBookmarkButton) {
                    TopBarIconButton(
                        icon = if (state.isCurrentPageBookmarked) ArchNoteIcons.BookmarkFilled else ArchNoteIcons.BookmarkOutline,
                        contentDesc = "Bookmarks and Outline",
                        enabled = true,
                        tintOverride = if (state.isCurrentPageBookmarked) colors.primary else null,
                        onClick = onOpenBookmarksOutline,
                    )
                }
                TopBarIconButton(
                    icon = ArchNoteIcons.Lock,
                    contentDesc = "Writing Lock (Paper & Stylus Only)",
                    enabled = true,
                    tintOverride = if (state.isWritingLockActive) colors.primary else null,
                    onClick = onToggleWritingLock,
                )
                TopBarIconButton(
                    icon = ArchNoteIcons.MoreHoriz,
                    contentDesc = "More document and page actions",
                    enabled = true,
                    tintOverride = if (state.isReadOnlyMode) colors.primary else null,
                    onClick = onMoreMenuClick,
                )
                TopBarIconButton(
                    icon = ArchNoteIcons.Settings,
                    contentDesc = "Settings",
                    enabled = true,
                    onClick = onOpenSettings,
                )
            }
        }
    }
}

@Composable
private fun TopBarDivider() {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(22.dp)
            .background(colors.outlineHairline),
    )
}

@Composable
private fun TopBarIconButton(
    icon: ImageVector,
    contentDesc: String,
    enabled: Boolean,
    tintOverride: Color? = null,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val isHighlighted = tintOverride != null
    val bgColor by animateColorAsState(
        targetValue = if (isHighlighted) colors.primaryContainer.copy(alpha = 0.72f) else Color.Transparent,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "topBarIconBg",
    )
    Box(
        modifier = Modifier
            .size(42.dp)
            .tactilePress(scale = 0.92f, enabled = enabled)
            .semantics { contentDescription = contentDesc }
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tintOverride ?: if (enabled) colors.onSurface else colors.onSurfaceDisabled,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TopBarTextButton(
    text: String,
    contentDesc: String,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .semantics { contentDescription = contentDesc }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = ArchNoteTypography.titleMedium,
            color = colors.onSurface,
        )
    }
}

fun lineStyleIcon(style: LineStyle): ImageVector = when (style) {
    LineStyle.SOLID -> ArchNoteIcons.LineSolid
    LineStyle.DASHED -> ArchNoteIcons.LineDashed
    LineStyle.DOTTED -> ArchNoteIcons.LineDotted
    LineStyle.DASH_DOT -> ArchNoteIcons.LineDashDot
}
