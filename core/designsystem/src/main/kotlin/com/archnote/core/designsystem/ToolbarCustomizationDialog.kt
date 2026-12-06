package com.archnote.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.archnote.core.model.ToolbarCustomization
import com.archnote.core.model.ToolbarToolId

/**
 * Shared full Toolbar Customization modal accessible from both `More (⋯) -> Toolbar Customization`
 * and `Settings`.
 *
 * Lists all 12 tools with Show/Hide toggle and drag-reorder handles (`≡`), enforces `>= 1`
 * visible tool, keeps hidden overflow tools safely inside the `Tools` Hub, and includes a
 * `Reset to Default Toolbar` button.
 */
@Composable
fun ArchNoteToolbarCustomizationDialog(
    customization: ToolbarCustomization,
    onUpdateCustomization: (ToolbarCustomization) -> Unit,
    onResetToDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val normalized = remember(customization) { customization.normalize() }
    val rowHeightPx = with(LocalDensity.current) { 54.dp.toPx() }
    var draggingTool by remember { mutableStateOf<ToolbarToolId?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        ArchNoteGlassSurface(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .widthIn(min = 340.dp, max = 460.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
            surfaceColor = colors.surfacePopover,
            elevation = 18.dp,
        ) {
            Column(
                modifier = Modifier.padding(ArchNoteSpacing.space4),
                verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Toolbar Customization",
                            style = ArchNoteTypography.titleMedium,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Toggle tools on the floating dock or drag ≡ to reorder. Hidden tools stay in Tools.",
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ArchNoteIcons.Close,
                            contentDescription = "Close",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    normalized.items.forEachIndexed { index, item ->
                        val canToggleOff = normalized.canHide(item.id)
                        val isDragging = draggingTool == item.id
                        var dragAccumY by remember(item.id) { mutableFloatStateOf(0f) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                                .background(
                                    if (isDragging) colors.primaryContainer.copy(alpha = 0.85f)
                                    else colors.desk.copy(alpha = 0.55f),
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isDragging) colors.primary else colors.outlineHairline,
                                    shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
                                )
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Drag-reorder handle (≡)
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .semantics { contentDescription = "Drag to reorder ${item.id.displayName}" }
                                    .pointerInput(item.id, normalized) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingTool = item.id
                                                dragAccumY = 0f
                                            },
                                            onDragEnd = {
                                                draggingTool = null
                                                dragAccumY = 0f
                                            },
                                            onDragCancel = {
                                                draggingTool = null
                                                dragAccumY = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragAccumY += dragAmount.y
                                                val currentIndex = normalized.items.indexOfFirst { it.id == item.id }
                                                if (currentIndex >= 0) {
                                                    if (dragAccumY >= rowHeightPx * 0.7f && currentIndex < normalized.items.lastIndex) {
                                                        dragAccumY = 0f
                                                        onUpdateCustomization(normalized.moveItem(currentIndex, currentIndex + 1))
                                                    } else if (dragAccumY <= -rowHeightPx * 0.7f && currentIndex > 0) {
                                                        dragAccumY = 0f
                                                        onUpdateCustomization(normalized.moveItem(currentIndex, currentIndex - 1))
                                                    }
                                                }
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = ArchNoteIcons.ReorderBars,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            Icon(
                                imageVector = toolbarToolIcon(item.id),
                                contentDescription = null,
                                tint = if (item.visible) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )

                            Text(
                                text = item.id.displayName,
                                style = ArchNoteTypography.bodyMedium,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )

                            // Quick stylus-friendly step up/down buttons
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = index > 0) {
                                        onUpdateCustomization(normalized.moveItem(index, index - 1))
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = ArchNoteIcons.ArrowUp,
                                    contentDescription = "Move up",
                                    tint = if (index > 0) colors.onSurfaceVariant else colors.onSurfaceDisabled,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = index < normalized.items.lastIndex) {
                                        onUpdateCustomization(normalized.moveItem(index, index + 1))
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = ArchNoteIcons.ArrowDown,
                                    contentDescription = "Move down",
                                    tint = if (index < normalized.items.lastIndex) colors.onSurfaceVariant else colors.onSurfaceDisabled,
                                    modifier = Modifier.size(14.dp),
                                )
                            }

                            Switch(
                                checked = item.visible,
                                enabled = !item.visible || canToggleOff,
                                onCheckedChange = { checked ->
                                    onUpdateCustomization(normalized.setVisible(item.id, checked))
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onResetToDefault) {
                        Text("Reset to Default Toolbar")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

fun toolbarToolIcon(id: ToolbarToolId): ImageVector = when (id) {
    ToolbarToolId.WRITING_TOOLS -> ArchNoteIcons.FountainPen
    ToolbarToolId.ERASER -> ArchNoteIcons.Eraser
    ToolbarToolId.LASSO -> ArchNoteIcons.Lasso
    ToolbarToolId.SHAPES -> ArchNoteIcons.ShapesTool
    ToolbarToolId.TEXT -> ArchNoteIcons.TextBox
    ToolbarToolId.IMAGES -> ArchNoteIcons.Image
    ToolbarToolId.STICKY_NOTES -> ArchNoteIcons.StickyNote
    ToolbarToolId.LASER_POINTER -> ArchNoteIcons.LaserPointer
    ToolbarToolId.CLASSWIZ_CALC -> ArchNoteIcons.Calculator
    ToolbarToolId.MAGNETIC_RULER -> ArchNoteIcons.Ruler
    ToolbarToolId.ENGINEERING_STAMPS -> ArchNoteIcons.Stamps
    ToolbarToolId.TRIANGLE_HELPER -> ArchNoteIcons.TriangleHelper
}
