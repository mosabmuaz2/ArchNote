package com.archnote.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.ink.PaperTemplateRenderer.drawPageAndTemplate
import com.archnote.core.model.Notebook
import com.archnote.core.model.Page
import com.archnote.core.model.PageInsertPosition
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.TemplateType
import kotlinx.collections.immutable.ImmutableList

data class BulkAddPagesRequest(
    val count: Int,
    val template: TemplateType,
    val paperSize: PaperSize,
    val orientation: PaperOrientation,
    val spacingMm: Float?,
    val insertPosition: PageInsertPosition,
)

/**
 * Full-screen Thumbnail Page Manager Grid (Phase 6B).
 *
 * - Fast, scrollable multi-column thumbnail grid of every page in the active notebook.
 * - Page number badge, bookmark ribbon indicator, active-page outline, and crisp move controls.
 * - `+ Add Pages` bulk insert dialog (`1`, `2`, `5`, or custom `N`; template/size; *After Current*,
 *   *At End*, or *At Start*).
 * - `Select` multi-select batch mode: **Duplicate**, **Rotate 90°**, **Print Selected**,
 *   **Export Selected PDF**, and **Delete Selected** (always guarding >= 1 remaining page).
 */
@Composable
fun PageManagerGridScreen(
    notebook: Notebook?,
    pages: ImmutableList<Page>,
    activePageIndex: Int,
    onDismiss: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onBulkAddPages: (BulkAddPagesRequest) -> Unit,
    onMovePage: (fromIndex: Int, toIndex: Int) -> Unit,
    onToggleBookmark: (pageId: String) -> Unit,
    onDuplicatePages: (List<String>) -> Unit,
    onRotatePages: (List<String>, Int) -> Unit,
    onPrintPages: (List<String>) -> Unit,
    onExportSelectedPdf: (List<String>) -> Unit,
    onDeletePages: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showAddPagesDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val activePageIds = remember(pages) { pages.map { it.id }.toSet() }
    val validSelectedIds = remember(selectedIds, activePageIds) {
        selectedIds.filterTo(LinkedHashSet()) { it in activePageIds }
    }
    val orderedSelectedIds = remember(pages, validSelectedIds) {
        pages.filter { it.id in validSelectedIds }.map { it.id }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = colors.desk,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .border(width = 1.dp, color = colors.outlineHairline)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = ArchNoteIcons.Back,
                            contentDescription = "Back to editor",
                            tint = colors.onSurface,
                        )
                    }
                    Column {
                        Text(
                            text = notebook?.title ?: "Pages",
                            style = ArchNoteTypography.titleMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (selectMode) {
                                "${validSelectedIds.size} of ${pages.size} selected"
                            } else {
                                "${pages.size} pages · Tap to jump, or reorder"
                            },
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selectMode) {
                        OutlinedButton(
                            onClick = {
                                selectedIds = if (validSelectedIds.size == pages.size) {
                                    emptySet()
                                } else {
                                    pages.map { it.id }.toSet()
                                }
                            },
                        ) {
                            Text(if (validSelectedIds.size == pages.size) "Clear" else "Select All")
                        }
                        Button(
                            onClick = {
                                selectMode = false
                                selectedIds = emptySet()
                            },
                        ) {
                            Text("Done")
                        }
                    } else {
                        OutlinedButton(onClick = { showAddPagesDialog = true }) {
                            Icon(ArchNoteIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Pages")
                        }
                        OutlinedButton(
                            onClick = {
                                selectMode = true
                                selectedIds = emptySet()
                            },
                        ) {
                            Text("Select")
                        }
                    }
                }
            }

            // Multi-Select Batch Action Strip
            if (selectMode) {
                val hasSelection = orderedSelectedIds.isNotEmpty()
                val canDelete = hasSelection && pages.size > 1
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceElevated)
                        .border(width = 1.dp, color = colors.outlineHairline)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BatchActionButton(
                        icon = ArchNoteIcons.Duplicate,
                        label = "Duplicate",
                        enabled = hasSelection,
                        onClick = {
                            onDuplicatePages(orderedSelectedIds)
                            selectMode = false
                            selectedIds = emptySet()
                        },
                    )
                    BatchActionButton(
                        icon = ArchNoteIcons.RotateCw,
                        label = "Rotate 90°",
                        enabled = hasSelection,
                        onClick = { onRotatePages(orderedSelectedIds, 90) },
                    )
                    BatchActionButton(
                        icon = ArchNoteIcons.Print,
                        label = "Print Selected",
                        enabled = hasSelection,
                        onClick = { onPrintPages(orderedSelectedIds) },
                    )
                    BatchActionButton(
                        icon = ArchNoteIcons.Download,
                        label = "Export PDF",
                        enabled = hasSelection,
                        onClick = { onExportSelectedPdf(orderedSelectedIds) },
                    )
                    Spacer(Modifier.weight(1f))
                    BatchActionButton(
                        icon = ArchNoteIcons.Delete,
                        label = "Delete",
                        enabled = canDelete,
                        destructive = true,
                        onClick = { showDeleteConfirm = true },
                    )
                }
            }

            // Thumbnail Grid
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 168.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                    val isActive = index == activePageIndex
                    val isSelected = page.id in validSelectedIds
                    val paper = page.paperOverride ?: notebook?.paperType ?: com.archnote.core.model.PaperType.WARM_IVORY
                    val aspect = (page.logicalWidthUnits / page.logicalHeightUnits.coerceAtLeast(1f))
                        .coerceIn(0.58f, 1.55f)

                    PageThumbnailCard(
                        page = page,
                        pageNumber = index + 1,
                        totalPages = pages.size,
                        paperType = paper,
                        aspectRatio = aspect,
                        isActive = isActive,
                        selectMode = selectMode,
                        isSelected = isSelected,
                        onClick = {
                            if (selectMode) {
                                selectedIds = if (isSelected) selectedIds - page.id else selectedIds + page.id
                            } else {
                                onJumpToPage(index)
                                onDismiss()
                            }
                        },
                        onToggleBookmark = { onToggleBookmark(page.id) },
                        onMoveLeft = if (!selectMode && index > 0) {
                            { onMovePage(index, index - 1) }
                        } else {
                            null
                        },
                        onMoveRight = if (!selectMode && index < pages.lastIndex) {
                            { onMovePage(index, index + 1) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    if (showAddPagesDialog) {
        BulkAddPagesDialog(
            defaultTemplate = notebook?.defaultTemplate ?: TemplateType.GRID_5MM,
            defaultPaperSize = notebook?.defaultPaperSize ?: PaperSize.A4,
            defaultOrientation = notebook?.defaultPaperOrientation ?: PaperOrientation.PORTRAIT,
            defaultLineSpacingMm = notebook?.defaultLineSpacingMm ?: PaperSpacingConfig.DEFAULT_RULED_MM,
            defaultGridSpacingMm = notebook?.defaultGridSpacingMm ?: PaperSpacingConfig.DEFAULT_GRID_MM,
            onDismiss = { showAddPagesDialog = false },
            onConfirm = { request ->
                showAddPagesDialog = false
                onBulkAddPages(request)
            },
        )
    }

    if (showDeleteConfirm) {
        val wouldLeaveZero = validSelectedIds.size >= pages.size
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Selected Pages?", style = ArchNoteTypography.titleMedium) },
            text = {
                Text(
                    if (wouldLeaveZero) {
                        "Every notebook must keep at least 1 page. All selected pages except Page 1 will be deleted."
                    } else {
                        "Delete ${validSelectedIds.size} selected page(s)? This cannot be undone."
                    },
                    style = ArchNoteTypography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeletePages(validSelectedIds)
                        selectMode = false
                        selectedIds = emptySet()
                    },
                ) {
                    Text("Delete", color = colors.destructive)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun PageThumbnailCard(
    page: Page,
    pageNumber: Int,
    totalPages: Int,
    paperType: com.archnote.core.model.PaperType,
    aspectRatio: Float,
    isActive: Boolean,
    selectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onMoveLeft: (() -> Unit)?,
    onMoveRight: (() -> Unit)?,
) {
    val colors = LocalArchNoteColors.current
    val palette = remember(paperType) { PaperPalettes.forPaper(paperType) }
    val borderColor = when {
        selectMode && isSelected -> colors.primary
        isActive -> colors.primary
        else -> colors.outlineHairline
    }
    val borderWidth = if ((selectMode && isSelected) || isActive) 2.5.dp else 1.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .shadow(3.dp, RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .background(palette.background)
                .border(borderWidth, borderColor, RoundedCornerShape(8.dp))
                .clickable(onClick = onClick),
        ) {
            // Live vector paper & template thumbnail
            Canvas(modifier = Modifier.fillMaxSize()) {
                val scaleX = size.width / page.logicalWidthUnits.coerceAtLeast(1f)
                val scaleY = size.height / page.logicalHeightUnits.coerceAtLeast(1f)
                val scale = minOf(scaleX, scaleY)
                drawPageAndTemplate(
                    pageWidthUnits = page.logicalWidthUnits,
                    pageHeightUnits = page.logicalHeightUnits,
                    scale = scale,
                    panX = 0f,
                    panY = 0f,
                    palette = palette,
                    template = page.template,
                    spacingMm = page.spacingMm,
                )
            }

            if (page.isPdfBacked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "PDF",
                        style = ArchNoteTypography.labelSmall,
                        color = Color.White,
                    )
                }
            }

            // Bookmark ribbon icon (top-right)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(
                        if (page.isBookmarked) colors.primary.copy(alpha = 0.90f)
                        else Color.Black.copy(alpha = 0.14f),
                    )
                    .clickable(onClick = onToggleBookmark),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (page.isBookmarked) ArchNoteIcons.BookmarkFilled else ArchNoteIcons.BookmarkOutline,
                    contentDescription = if (page.isBookmarked) "Bookmarked" else "Bookmark page",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }

            // Multi-select check badge (top-left)
            if (selectMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) colors.primary else Color.White.copy(alpha = 0.85f))
                        .border(1.5.dp, if (isSelected) colors.primary else colors.onSurfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = ArchNoteIcons.Check,
                            contentDescription = "Selected",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            // Page number badge (bottom-right)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isActive) colors.primary else Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "$pageNumber",
                    style = ArchNoteTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }

        // Crisp Reorder Controls + Size/Rotation label
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (detectedSize, _) = remember(page.widthUnits, page.heightUnits) {
                PaperSize.detectFromWorldUnits(page.widthUnits, page.heightUnits)
            }
            Text(
                text = buildString {
                    append("Page $pageNumber")
                    if (page.rotationDegrees != 0) append(" · ${page.rotationDegrees}°")
                    else append(" · ${detectedSize.shortLabel}")
                },
                style = ArchNoteTypography.labelSmall,
                color = if (isActive) colors.primary else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (!selectMode && totalPages > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    ReorderMiniButton(
                        label = "◀",
                        enabled = onMoveLeft != null,
                        onClick = { onMoveLeft?.invoke() },
                    )
                    ReorderMiniButton(
                        label = "▶",
                        enabled = onMoveRight != null,
                        onClick = { onMoveRight?.invoke() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReorderMiniButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) colors.surface else Color.Transparent)
            .border(1.dp, if (enabled) colors.outlineHairline else Color.Transparent, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ArchNoteTypography.labelSmall,
            color = if (enabled) colors.onSurface else colors.onSurfaceDisabled,
        )
    }
}

@Composable
private fun BatchActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val fg = when {
        !enabled -> colors.onSurfaceDisabled
        destructive -> colors.destructive
        else -> colors.onSurface
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) colors.desk.copy(alpha = 0.65f) else Color.Transparent)
            .border(1.dp, if (enabled) colors.outlineHairline else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Text(text = label, style = ArchNoteTypography.labelMedium, color = fg)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BulkAddPagesDialog(
    defaultTemplate: TemplateType,
    defaultPaperSize: PaperSize,
    defaultOrientation: PaperOrientation,
    defaultLineSpacingMm: Float,
    defaultGridSpacingMm: Float,
    onDismiss: () -> Unit,
    onConfirm: (BulkAddPagesRequest) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    var selectedCount by remember { mutableIntStateOf(1) }
    var customCountText by remember { mutableStateOf("") }
    var template by remember { mutableStateOf(defaultTemplate) }
    var paperSize by remember { mutableStateOf(defaultPaperSize) }
    var orientation by remember { mutableStateOf(defaultOrientation) }
    var insertPosition by remember { mutableStateOf(PageInsertPosition.AFTER_CURRENT) }

    val effectiveCount = customCountText.toIntOrNull()?.coerceIn(1, 200) ?: selectedCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Pages", style = ArchNoteTypography.titleMedium) },
        text = {
            Column(
                modifier = Modifier.widthIn(min = 320.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Page Count", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(1, 2, 5).forEach { n ->
                        val active = customCountText.isBlank() && selectedCount == n
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                                .border(1.dp, if (active) colors.primary else colors.outlineHairline, RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedCount = n
                                    customCountText = ""
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text("+$n", style = ArchNoteTypography.labelMedium, color = if (active) colors.onPrimaryContainer else colors.onSurface)
                        }
                    }
                    OutlinedTextField(
                        value = customCountText,
                        onValueChange = { raw -> customCountText = raw.filter { it.isDigit() }.take(3) },
                        placeholder = { Text("Custom") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(104.dp),
                    )
                }

                Text("Insert Position", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageInsertPosition.entries.forEach { pos ->
                        val active = insertPosition == pos
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                                .border(1.dp, if (active) colors.primary else colors.outlineHairline, RoundedCornerShape(8.dp))
                                .clickable { insertPosition = pos }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(pos.label, style = ArchNoteTypography.labelMedium, color = if (active) colors.onPrimaryContainer else colors.onSurface)
                        }
                    }
                }

                Text("Paper Size & Orientation", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperSize.entries.forEach { sz ->
                        val active = paperSize == sz
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                                .border(1.dp, if (active) colors.primary else colors.outlineHairline, RoundedCornerShape(8.dp))
                                .clickable { paperSize = sz }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(sz.shortLabel, style = ArchNoteTypography.labelSmall, color = if (active) colors.onPrimaryContainer else colors.onSurface)
                        }
                    }
                    PaperOrientation.entries.forEach { orient ->
                        val active = orientation == orient
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                                .border(1.dp, if (active) colors.primary else colors.outlineHairline, RoundedCornerShape(8.dp))
                                .clickable { orientation = orient }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(orient.displayName, style = ArchNoteTypography.labelSmall, color = if (active) colors.onPrimaryContainer else colors.onSurface)
                        }
                    }
                }

                Text("Template", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TemplateType.entries.forEach { tpl ->
                        val active = template == tpl
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                                .border(1.dp, if (active) colors.primary else colors.outlineHairline, RoundedCornerShape(8.dp))
                                .clickable { template = tpl }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(tpl.displayName, style = ArchNoteTypography.labelSmall, color = if (active) colors.onPrimaryContainer else colors.onSurface)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val spacing = PaperSpacingConfig.effectiveSpacingMm(
                        template = template,
                        pageSpacingMm = null,
                        notebookLineSpacingMm = defaultLineSpacingMm,
                        notebookGridSpacingMm = defaultGridSpacingMm,
                    ).takeIf { it > 0f }
                    onConfirm(
                        BulkAddPagesRequest(
                            count = effectiveCount,
                            template = template,
                            paperSize = paperSize,
                            orientation = orientation,
                            spacingMm = spacing,
                            insertPosition = insertPosition,
                        ),
                    )
                },
            ) {
                Text("Add $effectiveCount Page${if (effectiveCount == 1) "" else "s"}")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
