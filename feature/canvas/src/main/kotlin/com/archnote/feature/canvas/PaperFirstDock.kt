package com.archnote.feature.canvas

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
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
import com.archnote.core.model.PaperType
import com.archnote.core.model.PenSlot
import com.archnote.core.model.WorkspaceMode

/**
 * Floating Paper-First Pen Dock (DESIGN_SYSTEM §4.4, §8.1, §8.2, Laws L-5, L-6, L-9).
 * Icons only, 48 dp touch targets, 40 dp selected circle, hairline separators, pin toggle.
 */
@Composable
fun FloatingPenDock(
    state: EditorChromeUiState,
    isPinned: Boolean,
    isVertical: Boolean,
    displayInkMapper: DisplayInkMapper,
    onToggleMode: () -> Unit,
    onPenSlotClick: (Int) -> Unit,
    onHighlighterClick: () -> Unit,
    onEraserClick: () -> Unit,
    onLassoClick: () -> Unit,
    onLineStyleClick: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeSlot = state.activePenSlot
    val showLineStyle = state.workspaceMode == WorkspaceMode.ENGINEERING &&
        activeSlot != null && activeSlot.supportsLineStyle()

    ArchNoteGlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
    ) {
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
            )

            DockSeparator(isVertical = isVertical)

            // 3 Favorite Pen Slots (always 3 slots [0, 1, 2], never dropped or deduplicated)
            val normalizedSlots = remember(state.workspaceMode, state.penSlots) {
                PenSlotStateReducer.normalize(state.workspaceMode, state.penSlots)
            }
            normalizedSlots.forEachIndexed { idx, slot ->
                val tool = PenSlotStateReducer.activeToolForSlot(idx)
                val selected = state.activeTool == tool
                val displayColor = Color(
                    displayInkMapper.mapColor(slot.colorArgb, state.effectivePaper, InkLayer.INK),
                )
                PenSlotDockButton(
                    slot = slot,
                    displayColor = displayColor,
                    selected = selected,
                    onClick = { onPenSlotClick(idx) },
                )
            }

            DockSeparator(isVertical = isVertical)

            // Smart Highlighter
            HighlighterDockButton(
                color = Color(state.highlighterColorArgb).copy(alpha = 0.9f),
                selected = state.activeTool == ActiveTool.HIGHLIGHTER,
                onClick = onHighlighterClick,
            )

            // Geometry Stroke Eraser
            DockIconButton(
                icon = ArchNoteIcons.Eraser,
                contentDesc = "Stroke eraser, ${state.eraserSize.label}" +
                    if (state.activeTool == ActiveTool.ERASER) ", selected" else "",
                selected = state.activeTool == ActiveTool.ERASER,
                onClick = onEraserClick,
            )

            // Basic Lasso (Move / Delete / Recolor)
            DockIconButton(
                icon = ArchNoteIcons.Lasso,
                contentDesc = "Lasso selection" +
                    if (state.activeTool == ActiveTool.LASSO) ", selected" else "",
                selected = state.activeTool == ActiveTool.LASSO,
                onClick = onLassoClick,
            )

            // Engineering cluster: Line Style when Ballpoint or Fineliner is active
            if (showLineStyle) {
                DockSeparator(isVertical = isVertical)
                DockIconButton(
                    icon = lineStyleIcon(activeSlot.effectiveLineStyle()),
                    contentDesc = "Line style ${activeSlot.effectiveLineStyle().name}",
                    selected = false,
                    onClick = onLineStyleClick,
                )
            }

            DockSeparator(isVertical = isVertical)

            // Pin Toggle (Law R-4)
            PinDockButton(
                isPinned = isPinned,
                onClick = onTogglePin,
            )
        }

        if (isVertical) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                content()
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun DockSeparator(isVertical: Boolean) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = if (isVertical) {
            Modifier
                .padding(vertical = 4.dp)
                .width(24.dp)
                .height(1.dp)
                .background(colors.outlineHairline)
        } else {
            Modifier
                .padding(horizontal = 4.dp)
                .width(1.dp)
                .height(24.dp)
                .background(colors.outlineHairline)
        },
    )
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    contentDesc: String,
    selected: Boolean,
    onClick: () -> Unit,
    tintOverride: Color? = null,
) {
    val colors = LocalArchNoteColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(ArchNoteSpacing.minTouchTarget)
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
                .size(40.dp)
                .clip(CircleShape)
                .background(if (selected) colors.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tintOverride ?: if (selected) colors.onPrimaryContainer else colors.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Pen Slot glyph: nib silhouette + true ink color dot (display-mapped on dark paper) + size dot
 * (DESIGN_SYSTEM §9.1: diameter proportional to width, 3–9 dp).
 */
@Composable
private fun PenSlotDockButton(
    slot: PenSlot,
    displayColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val widthMm = slot.sizeUnits / 10f
    val dotDp = (3.5f + ((widthMm - 0.13f) / 1.87f).coerceIn(0f, 1f) * 5.0f).dp
    val icon = when (slot.brushKind) {
        BrushKind.FOUNTAIN -> ArchNoteIcons.FountainPen
        BrushKind.BALLPOINT -> ArchNoteIcons.BallpointPen
        BrushKind.FINELINER -> ArchNoteIcons.FinelinerPen
        BrushKind.GRAPHITE -> ArchNoteIcons.GraphitePencil
        BrushKind.HIGHLIGHTER -> ArchNoteIcons.Highlighter
    }

    Box(
        modifier = Modifier
            .size(ArchNoteSpacing.minTouchTarget)
            .semantics {
                contentDescription = "${slot.brushKind.name} ${"%.2f".format(widthMm)} millimeter" +
                    if (selected) ", selected" else ""
            }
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
                .size(40.dp)
                .clip(CircleShape)
                .background(if (selected) colors.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
                modifier = Modifier.size(20.dp),
            )
            // Proportional ink color + width dot at bottom-end of nib circle
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 5.dp, bottom = 5.dp)
                    .size(dotDp),
            ) {
                drawCircle(color = displayColor)
                drawCircle(
                    color = colors.outlineHairline,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
                )
            }
        }
    }
}

@Composable
private fun HighlighterDockButton(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(ArchNoteSpacing.minTouchTarget)
            .semantics {
                contentDescription = "Smart Highlighter" + if (selected) ", selected" else ""
            }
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
                .size(40.dp)
                .clip(CircleShape)
                .background(if (selected) colors.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ArchNoteIcons.Highlighter,
                contentDescription = null,
                tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
                modifier = Modifier.size(20.dp),
            )
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .width(14.dp)
                    .height(3.dp),
            ) {
                drawRoundRect(color = color, cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f))
            }
        }
    }
}

@Composable
private fun PinDockButton(
    isPinned: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(ArchNoteSpacing.minTouchTarget)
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

            DockSeparator(isVertical = false)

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

            DockSeparator(isVertical = false)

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

            DockSeparator(isVertical = false)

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
private fun TopBarIconButton(
    icon: ImageVector,
    contentDesc: String,
    enabled: Boolean,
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
            tint = if (enabled) colors.onSurface else colors.onSurfaceDisabled,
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
