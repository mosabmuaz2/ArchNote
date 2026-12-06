package com.archnote.feature.canvas

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.model.ActiveTool
import com.archnote.core.model.BrushKind
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.PenSlot
import com.archnote.core.model.WorkspaceMode

/**
 * Realistic Illustrated Floating Pen Case Dock (Honor Notes style, DESIGN_SYSTEM §4.4 v1.1).
 *
 * - Realistic vertical pen illustrations (Fountain, Ballpoint, DIN Fineliner, Graphite, Highlighter,
 *   Block Eraser, Lasso) protruding cleanly from a sleek glassmorphic pill case.
 * - Selected tool rises ~12 dp smoothly via `graphicsLayer` spring animation and tints its nib/accent
 *   band with the live ink color.
 * - Built-in cluster of 5 quick color swatches for instant 1-tap color switching without opening a
 *   popover; tapping the active pen a second time opens detailed brush/size/style/color settings.
 */
@Composable
fun FloatingPenDock(
    state: EditorChromeUiState,
    isPinned: Boolean,
    isStampPickerOpen: Boolean,
    isMathPopoverOpen: Boolean = false,
    isTriangleHelperOpen: Boolean = false,
    isImagePickerOpen: Boolean = false,
    anchor: DockAnchor,
    isCompact: Boolean,
    displayInkMapper: DisplayInkMapper,
    onToggleMode: () -> Unit,
    onPenSlotClick: (Int) -> Unit,
    onHighlighterClick: () -> Unit,
    onEraserClick: () -> Unit,
    onLassoClick: () -> Unit,
    onRulerClick: () -> Unit,
    onLineStyleClick: () -> Unit,
    onStampsClick: () -> Unit,
    onMathClick: () -> Unit = {},
    onTriangleHelperClick: () -> Unit = {},
    onImageClick: () -> Unit = {},
    onTextClick: () -> Unit = {},
    onQuickColorClick: (Int) -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isVertical = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT
    val colors = LocalArchNoteColors.current
    val activeSlot = state.activePenSlot
    val isEngineering = state.workspaceMode == WorkspaceMode.ENGINEERING
    val showLineStyle = isEngineering && activeSlot != null && activeSlot.supportsLineStyle()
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
        modifier = modifier.pointerInput(Unit) {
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

            // 3 Favorite Pen Slots (always 3 slots [0, 1, 2], realistic illustrated pens)
            val normalizedSlots = remember(state.workspaceMode, state.penSlots) {
                PenSlotStateReducer.normalize(state.workspaceMode, state.penSlots)
            }
            normalizedSlots.forEachIndexed { idx, slot ->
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
                )
            }

            // Smart Highlighter (angled chisel felt tip)
            IllustratedHighlighterButton(
                color = Color(state.highlighterColorArgb),
                selected = state.activeTool == ActiveTool.HIGHLIGHTER,
                anchor = anchor,
                onClick = onHighlighterClick,
            )

            // Block Eraser
            IllustratedEraserButton(
                selected = state.activeTool == ActiveTool.ERASER,
                eraserLabel = state.eraserSize.label,
                anchor = anchor,
                onClick = onEraserClick,
            )

            // Lasso Selection Tool
            IllustratedLassoButton(
                selected = state.activeTool == ActiveTool.LASSO,
                anchor = anchor,
                onClick = onLassoClick,
            )

            // Text Box & Image insertion tools (available in BOTH Study & Engineering modes per Phase 3A/3B)
            if (!isEngineering) {
                DockSeparator(
                    isVertical = isVertical,
                    modifier = dockItemPad,
                )
                DockIconButton(
                    icon = ArchNoteIcons.TextBox,
                    contentDesc = "Insert bilingual text box",
                    selected = state.activeTool == ActiveTool.TEXT,
                    onClick = onTextClick,
                    modifier = dockItemPad,
                )
                DockIconButton(
                    icon = ArchNoteIcons.Image,
                    contentDesc = "Insert image",
                    selected = isImagePickerOpen,
                    onClick = onImageClick,
                    modifier = dockItemPad,
                )
            }

            // Engineering cluster: Ruler, Line Style (when supported), Stamps, Text Box & Image — Engineering Mode
            if (isEngineering) {
                DockSeparator(
                    isVertical = isVertical,
                    modifier = dockItemPad,
                )
                DockIconButton(
                    icon = ArchNoteIcons.Ruler,
                    contentDesc = if (state.isRulerVisible) "Hide drafting ruler" else "Show drafting ruler",
                    selected = state.isRulerVisible,
                    onClick = onRulerClick,
                    modifier = dockItemPad,
                )
                if (showLineStyle) {
                    DockIconButton(
                        icon = lineStyleIcon(activeSlot.effectiveLineStyle()),
                        contentDesc = "Line style ${activeSlot.effectiveLineStyle().name}",
                        selected = false,
                        onClick = onLineStyleClick,
                        modifier = dockItemPad,
                    )
                }
                DockIconButton(
                    icon = ArchNoteIcons.Stamps,
                    contentDesc = "Engineering stamps",
                    selected = isStampPickerOpen,
                    onClick = onStampsClick,
                    modifier = dockItemPad,
                )
                DockIconButton(
                    icon = ArchNoteIcons.MathEquals,
                    contentDesc = "Offline math solver",
                    selected = isMathPopoverOpen,
                    onClick = onMathClick,
                    modifier = dockItemPad,
                )
                DockIconButton(
                    icon = ArchNoteIcons.TriangleHelper,
                    contentDesc = "Force and triangle helper",
                    selected = isTriangleHelperOpen,
                    onClick = onTriangleHelperClick,
                    modifier = dockItemPad,
                )
                DockIconButton(
                    icon = ArchNoteIcons.TextBox,
                    contentDesc = "Insert bilingual text box",
                    selected = state.activeTool == ActiveTool.TEXT,
                    onClick = onTextClick,
                    modifier = dockItemPad,
                )
                DockIconButton(
                    icon = ArchNoteIcons.Image,
                    contentDesc = "Insert image",
                    selected = isImagePickerOpen,
                    onClick = onImageClick,
                    modifier = dockItemPad,
                )
            }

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

        if (isVertical) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                content()
            }
        } else {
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
    val itemsContent: @Composable () -> Unit = {
        swatches.forEach { argb ->
            val selected = argb == activeColorArgb
            val scale by animateFloatAsState(
                targetValue = if (selected) 1.14f else 1.0f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
                label = "quickSwatchScale",
            )
            val fillColor = if (isHighlighter) Color(argb).copy(alpha = 0.92f) else Color(argb)
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .semantics { contentDescription = "Quick ink color" }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = { onSelectColor(argb) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(CircleShape)
                        .then(
                            if (selected) {
                                Modifier
                                    .border(2.dp, colors.primary, CircleShape)
                                    .padding(2.5.dp)
                            } else {
                                Modifier.padding(1.5.dp)
                            },
                        )
                        .clip(CircleShape)
                        .background(fillColor)
                        .border(1.dp, Color(0x40FFFFFF), CircleShape),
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
) {
    val colors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val popPx = with(density) { 12.dp.toPx() }
    val popProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 480f),
        label = "penSlotPop",
    )
    val widthMm = slot.sizeUnits / 10f
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT

    Box(
        modifier = Modifier
            .size(
                width = if (isSide) 62.dp else 44.dp,
                height = if (isSide) 44.dp else 66.dp,
            )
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
                when (anchor) {
                    DockAnchor.BOTTOM -> translationY = -popProgress * popPx
                    DockAnchor.LEFT -> translationX = popProgress * popPx
                    DockAnchor.RIGHT -> translationX = -popProgress * popPx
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
) {
    val colors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val popPx = with(density) { 12.dp.toPx() }
    val popProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 480f),
        label = "highlighterPop",
    )
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT

    Box(
        modifier = Modifier
            .size(
                width = if (isSide) 62.dp else 44.dp,
                height = if (isSide) 44.dp else 66.dp,
            )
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
                when (anchor) {
                    DockAnchor.BOTTOM -> translationY = -popProgress * popPx
                    DockAnchor.LEFT -> translationX = popProgress * popPx
                    DockAnchor.RIGHT -> translationX = -popProgress * popPx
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
) {
    val density = LocalDensity.current
    val popPx = with(density) { 12.dp.toPx() }
    val popProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 480f),
        label = "eraserPop",
    )
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT

    Box(
        modifier = Modifier
            .size(
                width = if (isSide) 62.dp else 44.dp,
                height = if (isSide) 44.dp else 66.dp,
            )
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
                when (anchor) {
                    DockAnchor.BOTTOM -> translationY = -popProgress * popPx
                    DockAnchor.LEFT -> translationX = popProgress * popPx
                    DockAnchor.RIGHT -> translationX = -popProgress * popPx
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
) {
    val colors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val popPx = with(density) { 10.dp.toPx() }
    val popProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 480f),
        label = "lassoPop",
    )
    val isSide = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT

    Box(
        modifier = Modifier
            .size(
                width = if (isSide) 62.dp else 44.dp,
                height = if (isSide) 44.dp else 66.dp,
            )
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
                when (anchor) {
                    DockAnchor.BOTTOM -> translationY = -popProgress * popPx
                    DockAnchor.LEFT -> translationX = popProgress * popPx
                    DockAnchor.RIGHT -> translationX = -popProgress * popPx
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
) {
    val colors = LocalArchNoteColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 54.dp)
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
                .background(if (selected) colors.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tintOverride ?: if (selected) colors.onPrimaryContainer else colors.onSurface,
                modifier = Modifier.size(21.dp),
            )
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
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onAddPage: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.height(ArchNoteSpacing.topBarHeight),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TopBarIconButton(
                icon = ArchNoteIcons.Back,
                contentDesc = "Back to Library",
                enabled = true,
                onClick = onBack,
            )

            if (!isCompact) {
                Text(
                    text = state.notebookTitle.ifBlank { "ArchNote" },
                    style = ArchNoteTypography.labelLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            TopBarDivider()

            // Page indicator & quick navigation
            if (state.pageCount > 1 && state.pageIndex > 0) {
                TopBarTextButton(text = "‹", contentDesc = "Previous page", onClick = onPrevPage)
            }
            Text(
                text = "${state.pageIndex + 1} / ${state.pageCount}",
                style = ArchNoteTypography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            if (state.pageIndex < state.pageCount - 1) {
                TopBarTextButton(text = "›", contentDesc = "Next page", onClick = onNextPage)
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
            TopBarIconButton(
                icon = ArchNoteIcons.Paste,
                contentDesc = "Paste from clipboard",
                enabled = true,
                tintOverride = if (state.hasInternalClipboard) colors.primary else null,
                onClick = onPaste,
            )

            TopBarDivider()

            TopBarIconButton(
                icon = ArchNoteIcons.PaperSettings,
                contentDesc = "Paper and template",
                enabled = true,
                onClick = onPaperClick,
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
    Box(
        modifier = Modifier
            .size(44.dp)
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
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tintOverride ?: if (enabled) colors.onSurface else colors.onSurfaceDisabled,
            modifier = Modifier.size(20.dp),
        )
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
