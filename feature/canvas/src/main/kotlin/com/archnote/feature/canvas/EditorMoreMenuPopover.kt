package com.archnote.feature.canvas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.domain.StickyNoteElement
import com.archnote.core.model.ClearableLayerCategory
import com.archnote.core.model.PaperType
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.StickyNoteColor
import com.archnote.core.model.StickyNoteDefaults
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.roundToInt

/**
 * Complete GoodNotes-grade `More (⋯)` document & page settings popover (Phase 5D).
 * Scrollable, cleanly grouped, Zero-Overlap compliant, and stylus-friendly everywhere.
 */
@Composable
fun EditorMoreMenuPopover(
    pageIndex: Int,
    pageCount: Int,
    isReadOnlyMode: Boolean,
    isBookmarked: Boolean,
    rotationDegrees: Int,
    hasCopiedPage: Boolean,
    alignObjectsEnabled: Boolean,
    scrollingDirection: ScrollingDirection,
    bookmarkCount: Int,
    outlineCount: Int,
    onToggleReadOnly: (Boolean) -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenBookmarksAndOutline: () -> Unit,
    onCopyPage: () -> Unit,
    onPasteCopiedPage: () -> Unit,
    onDuplicatePage: () -> Unit,
    onRotatePage: (Int) -> Unit,
    onAddPageToOutline: () -> Unit,
    onChangeTemplate: () -> Unit,
    onManagePages: () -> Unit = {},
    onExportPdf: () -> Unit = {},
    onPrintAllPages: () -> Unit = {},
    onPrintCurrentPage: () -> Unit = {},
    onGoToPage: () -> Unit,
    onDeleteSpecificItems: () -> Unit,
    onClearPage: () -> Unit,
    onMoveToTrash: () -> Unit,
    onToggleAlignObjects: (Boolean) -> Unit,
    onSelectScrollingDirection: (ScrollingDirection) -> Unit,
    onOpenToolbarCustomization: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    var rotateExpanded by remember { mutableStateOf(false) }

    ArchNoteGlassSurface(
        modifier = modifier
            .widthIn(min = 310.dp, max = 356.dp)
            .heightIn(max = 560.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
        elevation = 14.dp,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space2),
        ) {
            // Top Mode Toggle: Read-Only Mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                    .background(
                        if (isReadOnlyMode) colors.primaryContainer.copy(alpha = 0.72f)
                        else colors.surfaceRecessed,
                    )
                    .border(
                        width = 1.dp,
                        color = if (isReadOnlyMode) colors.primary else colors.outlineHairline,
                        shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
                    )
                    .clickable { onToggleReadOnly(!isReadOnlyMode) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = ArchNoteIcons.ReadOnlyEye,
                    contentDescription = null,
                    tint = if (isReadOnlyMode) colors.primary else colors.onSurface,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Read-Only Mode",
                        style = ArchNoteTypography.labelLarge,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "Scroll & zoom with zero accidental marks",
                        style = ArchNoteTypography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = isReadOnlyMode,
                    onCheckedChange = onToggleReadOnly,
                )
            }

            MenuSectionDivider()

            // Section — Page X Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MenuSectionHeader("Page ${pageIndex + 1}")
                if (bookmarkCount > 0 || outlineCount > 0) {
                    Text(
                        text = "Bookmarks & Outline (${bookmarkCount + outlineCount})",
                        style = ArchNoteTypography.labelSmall,
                        color = colors.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenBookmarksAndOutline)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            MoreMenuActionRow(
                icon = if (isBookmarked) ArchNoteIcons.BookmarkFilled else ArchNoteIcons.BookmarkOutline,
                label = if (isBookmarked) "Bookmarked" else "Bookmark Page",
                iconTint = if (isBookmarked) colors.primary else colors.onSurface,
                trailingText = if (isBookmarked) "On" else null,
                onClick = onToggleBookmark,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.Copy,
                label = "Copy Page",
                onClick = onCopyPage,
            )

            if (hasCopiedPage) {
                MoreMenuActionRow(
                    icon = ArchNoteIcons.Paste,
                    label = "Paste Copied Page",
                    iconTint = colors.primary,
                    onClick = onPasteCopiedPage,
                )
            }

            MoreMenuActionRow(
                icon = ArchNoteIcons.Duplicate,
                label = "Duplicate Page",
                onClick = onDuplicatePage,
            )

            // Expandable Rotate Page Submenu
            MoreMenuActionRow(
                icon = ArchNoteIcons.RotateCw,
                label = "Rotate Page",
                trailingText = if (rotationDegrees != 0) "${rotationDegrees}°" else null,
                trailingIcon = if (rotateExpanded) ArchNoteIcons.ChevronDown else ArchNoteIcons.ChevronRight,
                onClick = { rotateExpanded = !rotateExpanded },
            )
            AnimatedVisibility(visible = rotateExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RotateSubButton(
                        icon = ArchNoteIcons.RotateCw,
                        label = "CW 90°",
                        onClick = { onRotatePage(90) },
                        modifier = Modifier.weight(1f),
                    )
                    RotateSubButton(
                        icon = ArchNoteIcons.RotateCcw,
                        label = "CCW 90°",
                        onClick = { onRotatePage(-90) },
                        modifier = Modifier.weight(1f),
                    )
                    RotateSubButton(
                        icon = ArchNoteIcons.RotateCw,
                        label = "180°",
                        onClick = { onRotatePage(180) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            MoreMenuActionRow(
                icon = ArchNoteIcons.OutlineList,
                label = "Add Page to Outline",
                onClick = onAddPageToOutline,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.PaperSettings,
                label = "Change Template",
                onClick = onChangeTemplate,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.PageGrid,
                label = "Manage Pages",
                trailingText = "$pageCount",
                onClick = onManagePages,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.Download,
                label = "Export PDF",
                onClick = onExportPdf,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.Print,
                label = "Print Notebook",
                onClick = onPrintAllPages,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.Print,
                label = "Print Current Page",
                trailingText = "P.${pageIndex + 1}",
                onClick = onPrintCurrentPage,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.BookmarkOutline,
                label = "Go to Page",
                trailingText = "${pageIndex + 1} of $pageCount",
                onClick = onGoToPage,
            )

            MenuSectionDivider()

            // Section — Clear or Trash Page
            MenuSectionHeader("Clear or Trash Page")

            MoreMenuActionRow(
                icon = ArchNoteIcons.Sliders,
                label = "Delete Specific Items",
                onClick = onDeleteSpecificItems,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.Eraser,
                label = "Clear Page",
                onClick = onClearPage,
            )

            MoreMenuActionRow(
                icon = ArchNoteIcons.Delete,
                label = "Move to Trash",
                enabled = pageCount > 1,
                iconTint = if (pageCount > 1) colors.destructive else colors.onSurfaceDisabled,
                labelColor = if (pageCount > 1) colors.destructive else colors.onSurfaceDisabled,
                trailingText = if (pageCount <= 1) "Last page" else null,
                onClick = onMoveToTrash,
            )

            MenuSectionDivider()

            // Section — Object Alignment
            MenuSectionHeader("Object Alignment")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
                    .clickable { onToggleAlignObjects(!alignObjectsEnabled) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = ArchNoteIcons.AlignObjects,
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Align Objects",
                    style = ArchNoteTypography.bodyMedium,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = alignObjectsEnabled,
                    onCheckedChange = onToggleAlignObjects,
                )
            }

            MenuSectionDivider()

            // Section — Settings
            MenuSectionHeader("Settings")

            // Scrolling Direction quick picker
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Scrolling Direction",
                    style = ArchNoteTypography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScrollingDirection.entries.forEach { dir ->
                        val selected = scrollingDirection == dir
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
                                .background(if (selected) colors.primaryContainer else colors.desk.copy(alpha = 0.5f))
                                .border(
                                    1.dp,
                                    if (selected) colors.primary else colors.outlineHairline,
                                    RoundedCornerShape(ArchNoteRadius.radiusXs),
                                )
                                .clickable { onSelectScrollingDirection(dir) }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = if (dir == ScrollingDirection.VERTICAL) {
                                    ArchNoteIcons.ScrollVertical
                                } else {
                                    ArchNoteIcons.ScrollHorizontal
                                },
                                contentDescription = null,
                                tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = dir.displayName,
                                style = ArchNoteTypography.labelMedium,
                                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                            )
                        }
                    }
                }
            }

            MoreMenuActionRow(
                icon = ArchNoteIcons.Sliders,
                label = "Toolbar Customization",
                trailingIcon = ArchNoteIcons.ChevronRight,
                onClick = onOpenToolbarCustomization,
            )
        }
    }
}

@Composable
private fun MenuSectionHeader(title: String) {
    val colors = LocalArchNoteColors.current
    Text(
        text = title,
        style = ArchNoteTypography.labelMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun MenuSectionDivider() {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .height(1.dp)
            .background(colors.outlineHairline),
    )
}

@Composable
private fun MoreMenuActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    iconTint: Color? = null,
    labelColor: Color? = null,
    trailingText: String? = null,
    trailingIcon: ImageVector? = null,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint ?: if (enabled) colors.onSurface else colors.onSurfaceDisabled,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = ArchNoteTypography.bodyMedium,
            color = labelColor ?: if (enabled) colors.onSurface else colors.onSurfaceDisabled,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = ArchNoteTypography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun RotateSubButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
            .background(colors.desk.copy(alpha = 0.6f))
            .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusXs))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onSurface,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = ArchNoteTypography.labelSmall,
            color = colors.onSurface,
            maxLines = 1,
        )
    }
}

/**
 * Tiny floating pencil unlock pill shown when Read-Only Mode is active.
 */
@Composable
fun ReadOnlyUnlockPill(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier
            .semantics { contentDescription = "Exit Read-Only Mode" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onUnlock,
            ),
        shape = CircleShape,
        surfaceColor = colors.surfacePopover,
        elevation = 10.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = ArchNoteIcons.BallpointPen,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Edit",
                style = ArchNoteTypography.labelMedium,
                color = colors.onSurface,
            )
        }
    }
}

/**
 * Selective Clear Dialog (`More (⋯) -> Delete Specific Items`).
 * Preserves PDF background & template while clearing only selected annotation categories in 1 undoable step.
 */
@Composable
fun SelectiveClearDialog(
    counts: Map<ClearableLayerCategory, Int>,
    onConfirm: (Set<ClearableLayerCategory>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    var selected by remember {
        mutableStateOf(
            ClearableLayerCategory.entries
                .filter { (counts[it] ?: 0) > 0 }
                .toSet(),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete Specific Items") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Choose which layers to clear on this page. The PDF background and paper template stay untouched.",
                    style = ArchNoteTypography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                ClearableLayerCategory.entries.forEach { cat ->
                    val count = counts[cat] ?: 0
                    val checked = cat in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                selected = if (checked) selected - cat else selected + cat
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selected = if (isChecked) selected + cat else selected - cat
                            },
                        )
                        Text(
                            text = cat.displayName,
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "$count",
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = { onConfirm(selected) },
            ) {
                Text("Delete Selected")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

/**
 * Crisp numeric page-jump dialog with quick scrubber slider (`1..pageCount`).
 */
@Composable
fun GoToPageDialog(
    currentPageIndex: Int,
    pageCount: Int,
    onJumpToPage: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val maxPage = pageCount.coerceAtLeast(1)
    var pageText by remember { mutableStateOf("${currentPageIndex + 1}") }
    var sliderVal by remember { mutableFloatStateOf((currentPageIndex + 1).toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to Page") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        pageText = digits
                        digits.toIntOrNull()?.let { n ->
                            sliderVal = n.coerceIn(1, maxPage).toFloat()
                        }
                    },
                    label = { Text("Page number (1 – $maxPage)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (maxPage > 1) {
                    Slider(
                        value = sliderVal,
                        onValueChange = { v ->
                            sliderVal = v
                            pageText = v.roundToInt().coerceIn(1, maxPage).toString()
                        },
                        valueRange = 1f..maxPage.toFloat(),
                        steps = (maxPage - 2).coerceAtLeast(0),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val target = (pageText.toIntOrNull() ?: sliderVal.roundToInt()).coerceIn(1, maxPage)
                    onJumpToPage(target - 1)
                },
            ) {
                Text("Go")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

/**
 * Prompts for a short title and adds the current page to the notebook's custom Outline.
 */
@Composable
fun AddToOutlineDialog(
    pageIndex: Int,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf("Page ${pageIndex + 1}") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Page to Outline") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Section title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(title) }) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

/**
 * Quick Bookmarks & Outline drawer/popover for instant jumps across the notebook.
 */
@Composable
fun BookmarksOutlinePopover(
    bookmarkedPages: ImmutableList<BookmarkedPageUiInfo>,
    outlineEntries: ImmutableList<OutlineEntryUiInfo>,
    currentPageIndex: Int,
    onJumpToPage: (Int) -> Unit,
    onDeleteOutlineEntry: (String) -> Unit,
    onAddCurrentToOutline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    var selectedTab by remember { mutableIntStateOf(if (outlineEntries.isNotEmpty()) 1 else 0) }

    ArchNoteGlassSurface(
        modifier = modifier
            .widthIn(min = 300.dp, max = 356.dp)
            .heightIn(max = 460.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
        elevation = 14.dp,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    0 to "Bookmarks (${bookmarkedPages.size})",
                    1 to "Outline (${outlineEntries.size})",
                ).forEach { (tabIdx, label) ->
                    val sel = selectedTab == tabIdx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
                            .background(if (sel) colors.primaryContainer else colors.desk.copy(alpha = 0.5f))
                            .border(
                                1.dp,
                                if (sel) colors.primary else colors.outlineHairline,
                                RoundedCornerShape(ArchNoteRadius.radiusXs),
                            )
                            .clickable { selectedTab = tabIdx },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = ArchNoteTypography.labelMedium,
                            color = if (sel) colors.onPrimaryContainer else colors.onSurface,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (selectedTab == 0) {
                    if (bookmarkedPages.isEmpty()) {
                        Text(
                            text = "No bookmarked pages yet. Use More (⋯) -> Bookmark Page to pin important slides.",
                            style = ArchNoteTypography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    } else {
                        bookmarkedPages.forEach { bm ->
                            val isCurrent = bm.pageIndex == currentPageIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
                                    .background(if (isCurrent) colors.primaryContainer else colors.desk.copy(alpha = 0.45f))
                                    .clickable { onJumpToPage(bm.pageIndex) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = ArchNoteIcons.BookmarkFilled,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = bm.label,
                                    style = ArchNoteTypography.bodyMedium,
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                } else {
                    if (outlineEntries.isEmpty()) {
                        Text(
                            text = "No outline entries yet. Add key lecture topics to build a custom Table of Contents.",
                            style = ArchNoteTypography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        outlineEntries.forEach { entry ->
                            val isCurrent = entry.pageIndex == currentPageIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
                                    .background(if (isCurrent) colors.primaryContainer else colors.desk.copy(alpha = 0.45f))
                                    .clickable { onJumpToPage(entry.pageIndex) }
                                    .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        style = ArchNoteTypography.bodyMedium,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Page ${entry.pageIndex + 1}",
                                        style = ArchNoteTypography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .clickable { onDeleteOutlineEntry(entry.id) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = ArchNoteIcons.Close,
                                        contentDescription = "Remove outline entry",
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                    TextButton(
                        onClick = onAddCurrentToOutline,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text("+ Add Current Page")
                    }
                }
            }
        }
    }
}

/**
 * Pastel engineering Sticky Note editor dialog (Yellow, Mint, Sky Blue, Coral).
 */
@Composable
fun StickyNoteEditorDialog(
    note: StickyNoteElement,
    paperType: PaperType,
    onUpdateText: (String) -> Unit,
    onUpdateColor: (StickyNoteColor) -> Unit,
    onUpdateSize: (Float, Float) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
) {
    val isDark = paperType == PaperType.SMART_DARK
    val colors = LocalArchNoteColors.current
    val previewBg = Color(if (isDark) note.color.darkBgArgb else note.color.lightBgArgb)
    val previewBorder = Color(if (isDark) note.color.darkBorderArgb else note.color.lightBorderArgb)

    AlertDialog(
        onDismissRequest = onDone,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(previewBg)
                        .border(1.5.dp, previewBorder, CircleShape),
                )
                Text("Sticky Note")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Pastel Color Swatches
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StickyNoteColor.entries.forEach { c ->
                        val selected = note.color == c
                        val swatchBg = Color(if (isDark) c.darkBgArgb else c.lightBgArgb)
                        val swatchBorder = Color(if (isDark) c.darkBorderArgb else c.lightBorderArgb)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(swatchBg)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) colors.primary else swatchBorder,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clickable { onUpdateColor(c) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = c.displayName,
                                style = ArchNoteTypography.labelSmall,
                                color = Color(if (isDark) c.darkTextArgb else c.lightTextArgb),
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Size presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        Triple("Small", 380f, 320f),
                        Triple("Medium", StickyNoteDefaults.DEFAULT_WIDTH_UNITS, StickyNoteDefaults.DEFAULT_HEIGHT_UNITS),
                        Triple("Large", 720f, 560f),
                    ).forEach { (label, w, h) ->
                        val isMatch = kotlin.math.abs(note.width - w) < 30f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isMatch) colors.primaryContainer else colors.desk.copy(alpha = 0.5f))
                                .border(
                                    1.dp,
                                    if (isMatch) colors.primary else colors.outlineHairline,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable { onUpdateSize(w, h) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = ArchNoteTypography.labelSmall,
                                color = if (isMatch) colors.onPrimaryContainer else colors.onSurface,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = note.text,
                    onValueChange = onUpdateText,
                    label = { Text("Note text (type or handwrite with stylus)") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDone) {
                Text("Done")
            }
        },
        dismissButton = {
            TextButton(onClick = onDelete) {
                Text("Delete", color = Color(0xFFD32F2F))
            }
        },
    )
}
