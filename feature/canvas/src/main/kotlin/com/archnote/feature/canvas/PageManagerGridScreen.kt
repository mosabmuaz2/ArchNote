package com.archnote.feature.canvas

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.zIndex
import androidx.core.graphics.withSave
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.ink.AppTextureBitmapStore
import com.archnote.core.ink.ImageBitmapCache
import com.archnote.core.ink.MathFormulaCardRenderer
import com.archnote.core.ink.PaperTemplateRenderer.drawPageAndTemplate
import com.archnote.core.ink.PaperTemplateRenderer.drawPdfMarginPattern
import com.archnote.core.ink.PdfPageRenderer
import com.archnote.core.ink.StickyNoteCanvasRenderer
import com.archnote.core.ink.TextBoxCanvasRenderer
import com.archnote.core.ink.VerticalPageRenderData
import com.archnote.core.ink.drawDashedPolylineNative
import com.archnote.core.ink.drawPlacedImageNative
import com.archnote.core.ink.drawShapeFillNative
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.Notebook
import com.archnote.core.model.Page
import com.archnote.core.model.PageInsertPosition
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.PaperType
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
 * Full-screen Thumbnail Page Manager Grid (Phase 6B / Hotfix v1.0.3).
 *
 * - True full-screen opaque isolation at highest `zIndex` (zero Editor chrome bleed-through).
 * - Renders ACTUAL live miniature page content (paper backdrop, template pattern, PDF slide,
 *   committed `androidx.ink` strokes, vector shapes, stamps, images, math formula cards,
 *   text boxes, and sticky notes).
 * - Uniform-height aspect-preserving preview frames so Portrait & Landscape pages align in crisp,
 *   even rows with zero jagged gaps.
 * - Crisp Material vector icons (`ChevronLeft` / `ChevronRight`) — zero raw emoji arrows.
 */
@Composable
fun PageManagerGridScreen(
    notebook: Notebook?,
    pages: ImmutableList<Page>,
    activePageIndex: Int,
    effectiveNotebookPaper: PaperType,
    pageSnapshots: Map<String, VerticalPageRenderData>,
    textureStore: AppTextureBitmapStore,
    imageBitmapCache: ImageBitmapCache,
    pdfPageRenderer: PdfPageRenderer,
    resolvePdfPath: (String?) -> String?,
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

    val strokeRenderer = remember(textureStore) { CanvasStrokeRenderer.create(textureStore) }
    val imageCacheGen by imageBitmapCache.generation.collectAsStateWithLifecycle()

    val activePageIds = remember(pages) { pages.map { it.id }.toSet() }
    val validSelectedIds = remember(selectedIds, activePageIds) {
        selectedIds.filterTo(LinkedHashSet()) { it in activePageIds }
    }
    val orderedSelectedIds = remember(pages, validSelectedIds) {
        pages.filter { it.id in validSelectedIds }.map { it.id }
    }
    val activePage = pages.getOrNull(activePageIndex)

    Surface(
        modifier = modifier
            .fillMaxSize()
            .zIndex(100f)
            // Block any stray pointer events from falling through to the underlying canvas
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            },
        color = colors.desk,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top Bar (the ONLY bar visible while managing pages)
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
                    modifier = Modifier.weight(1f),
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
                            text = notebook?.title?.ifBlank { "Pages" } ?: "Pages",
                            style = ArchNoteTypography.titleMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (selectMode) {
                                "${validSelectedIds.size} of ${pages.size} selected"
                            } else {
                                "${pages.size} page${if (pages.size == 1) "" else "s"} · Tap to jump, or reorder"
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

            // Uniform-Row Thumbnail Grid
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp),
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
                    val snap = pageSnapshots[page.id]
                    val paper = snap?.effectivePaper ?: page.paperOverride ?: effectiveNotebookPaper
                    val resolvedPdfPath = snap?.pdfAbsolutePath ?: resolvePdfPath(page.pdfAssetPath)

                    PageThumbnailCard(
                        page = page,
                        snapshot = snap,
                        pageNumber = index + 1,
                        totalPages = pages.size,
                        paperType = paper,
                        resolvedPdfPath = resolvedPdfPath,
                        strokeRenderer = strokeRenderer,
                        imageBitmapCache = imageBitmapCache,
                        imageCacheGen = imageCacheGen,
                        pdfPageRenderer = pdfPageRenderer,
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
        val (activeSize, activeOrient) = remember(activePage, notebook) {
            if (activePage != null) {
                PaperSize.detectFromWorldUnits(activePage.logicalWidthUnits, activePage.logicalHeightUnits)
            } else {
                (notebook?.defaultPaperSize ?: PaperSize.A4) to (notebook?.defaultPaperOrientation ?: PaperOrientation.PORTRAIT)
            }
        }
        BulkAddPagesDialog(
            defaultTemplate = activePage?.template ?: notebook?.defaultTemplate ?: TemplateType.GRID_5MM,
            defaultPaperSize = activeSize,
            defaultOrientation = activeOrient,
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
    snapshot: VerticalPageRenderData?,
    pageNumber: Int,
    totalPages: Int,
    paperType: PaperType,
    resolvedPdfPath: String?,
    strokeRenderer: CanvasStrokeRenderer,
    imageBitmapCache: ImageBitmapCache,
    imageCacheGen: Int,
    pdfPageRenderer: PdfPageRenderer,
    isActive: Boolean,
    selectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onMoveLeft: (() -> Unit)?,
    onMoveRight: (() -> Unit)?,
) {
    val colors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val palette = remember(paperType) { PaperPalettes.forPaper(paperType) }
    val slotBorderColor = when {
        selectMode && isSelected -> colors.primary
        isActive -> colors.primary
        else -> colors.outlineHairline
    }
    val slotBorderWidth = if ((selectMode && isSelected) || isActive) 2.5.dp else 1.dp

    // Reusable zero-allocation native draw scratch objects per card
    val drawScratch = remember { ThumbnailDrawScratch() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Uniform-height rounded container slot so Portrait and Landscape cards align in even rows
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(216.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (isActive || (selectMode && isSelected)) {
                        colors.primaryContainer.copy(alpha = 0.22f)
                    } else {
                        colors.surfaceRecessed.copy(alpha = 0.65f)
                    },
                )
                .border(slotBorderWidth, slotBorderColor, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(10.dp),
        ) {
            // Aspect-preserving centered miniature page sheet
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val pageW = page.logicalWidthUnits.coerceAtLeast(1f)
                val pageH = page.logicalHeightUnits.coerceAtLeast(1f)
                val sheetAspect = (pageW / pageH).coerceIn(0.45f, 2.2f)
                val slotW = maxWidth
                val slotH = maxHeight
                val slotAspect = if (slotH.value > 0f) slotW.value / slotH.value else 1f
                val (sheetW, sheetH) = if (slotAspect > sheetAspect) {
                    (slotH * sheetAspect) to slotH
                } else {
                    slotW to (slotW / sheetAspect)
                }

                Box(
                    modifier = Modifier
                        .size(width = sheetW, height = sheetH)
                        .shadow(3.dp, RoundedCornerShape(6.dp))
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.background)
                        .border(0.75.dp, colors.outlineHairline.copy(alpha = 0.7f), RoundedCornerShape(6.dp)),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Observe async PDF & image cache ticks inside draw scope only
                        @Suppress("UNUSED_VARIABLE")
                        val pdfTick = pdfPageRenderer.revision
                        @Suppress("UNUSED_VARIABLE")
                        val imgTick = imageCacheGen

                        val scaleX = size.width / pageW
                        val scaleY = size.height / pageH
                        val scale = minOf(scaleX, scaleY).coerceAtLeast(1e-4f)
                        val offsetX = (size.width - pageW * scale) * 0.5f
                        val offsetY = (size.height - pageH * scale) * 0.5f
                        val nativeCanvas = drawContext.canvas.nativeCanvas

                        // 1. Paper backdrop + template pattern OR PDF slide bitmap + margin pattern
                        val pdfIdx = snapshot?.pdfPageIndex ?: page.pdfPageIndex
                        if (!resolvedPdfPath.isNullOrBlank() && pdfIdx != null) {
                            val normRot = ((page.rotationDegrees % 360) + 360) % 360
                            val quarterTurn = normRot == 90 || normRot == 270
                            val rawSlideW = snapshot?.pdfSlideWidthUnits ?: page.widthUnits
                            val rawSlideH = snapshot?.pdfSlideHeightUnits ?: page.heightUnits
                            val drawSlideWUnits = if (quarterTurn) rawSlideH else rawSlideW
                            val drawSlideHUnits = if (quarterTurn) rawSlideW else rawSlideH
                            val slideWPx = rawSlideW * scale
                            val slideHPx = rawSlideH * scale
                            val drawSlideWPx = drawSlideWUnits * scale
                            val drawSlideHPx = drawSlideHUnits * scale
                            val slideBg = if (paperType == PaperType.SMART_DARK) palette.background else Color.White
                            val pdfPaint = if (paperType == PaperType.SMART_DARK) {
                                drawScratch.pdfDarkInvertPaint
                            } else {
                                drawScratch.pdfBitmapPaint
                            }

                            drawRect(
                                color = slideBg,
                                topLeft = Offset(offsetX, offsetY),
                                size = Size(drawSlideWPx, drawSlideHPx),
                            )
                            val bmp = pdfPageRenderer.getCachedBaseBitmap(resolvedPdfPath, pdfIdx)
                            if (bmp != null) {
                                if (normRot != 0) {
                                    nativeCanvas.save()
                                    val cx = offsetX + drawSlideWPx * 0.5f
                                    val cy = offsetY + drawSlideHPx * 0.5f
                                    nativeCanvas.translate(cx, cy)
                                    nativeCanvas.rotate(normRot.toFloat())
                                    drawScratch.destRect.set(
                                        -slideWPx * 0.5f,
                                        -slideHPx * 0.5f,
                                        slideWPx * 0.5f,
                                        slideHPx * 0.5f,
                                    )
                                    nativeCanvas.drawBitmap(bmp, null, drawScratch.destRect, pdfPaint)
                                    nativeCanvas.restore()
                                } else {
                                    drawScratch.destRect.set(
                                        offsetX,
                                        offsetY,
                                        offsetX + drawSlideWPx,
                                        offsetY + drawSlideHPx,
                                    )
                                    nativeCanvas.drawBitmap(bmp, null, drawScratch.destRect, pdfPaint)
                                }
                            } else {
                                pdfPageRenderer.requestBasePage(resolvedPdfPath, pdfIdx)
                            }
                            drawPdfMarginPattern(
                                slideWidthUnits = drawSlideWUnits,
                                slideHeightUnits = drawSlideHUnits,
                                totalWidthUnits = pageW,
                                totalHeightUnits = pageH,
                                scale = scale,
                                panX = offsetX,
                                panY = offsetY,
                                palette = palette,
                                template = page.template,
                                spacingMm = snapshot?.spacingMm ?: page.spacingMm,
                            )
                        } else {
                            drawPageAndTemplate(
                                pageWidthUnits = pageW,
                                pageHeightUnits = pageH,
                                scale = scale,
                                panX = offsetX,
                                panY = offsetY,
                                palette = palette,
                                template = page.template,
                                spacingMm = snapshot?.spacingMm ?: page.spacingMm,
                            )
                        }

                        // 2. Actual committed page content (strokes, shapes, stamps, images, math cards, text, sticky notes)
                        if (snapshot != null) {
                            val mat = drawScratch.worldToThumbMatrix
                            mat.reset()
                            mat.postScale(scale, scale)
                            mat.postTranslate(offsetX, offsetY)

                            val clipRectCompose = Rect(0f, 0f, size.width, size.height)

                            // 2a. Shape fills
                            if (snapshot.shapeFills.isNotEmpty()) {
                                nativeCanvas.withSave {
                                    clipRect(0f, 0f, size.width, size.height)
                                    concat(mat)
                                    snapshot.shapeFills.fastForEach { sf ->
                                        drawShapeFillNative(this, sf, drawScratch.shapeFillPath, drawScratch.shapeFillPaint)
                                    }
                                }
                            }

                            // 2b. Highlight strokes
                            val hasHighlights = snapshot.strokes.any { it.layer == InkLayer.HIGHLIGHT }
                            if (hasHighlights) {
                                val hlPaint = if (paperType == PaperType.SMART_DARK) {
                                    drawScratch.highlightDarkPaint
                                } else {
                                    drawScratch.highlightLightPaint
                                }
                                drawContext.canvas.withSaveLayer(clipRectCompose, hlPaint) {
                                    nativeCanvas.withSave {
                                        clipRect(0f, 0f, size.width, size.height)
                                        concat(mat)
                                        snapshot.strokes.fastForEach { item ->
                                            if (item.layer == InkLayer.HIGHLIGHT) {
                                                strokeRenderer.draw(this, item.displayStroke, mat)
                                            }
                                        }
                                    }
                                }
                            }

                            // 2c. Images, Ink strokes (incl. shapes & stamp vectors), labels, text boxes, sticky notes, math cards
                            nativeCanvas.withSave {
                                clipRect(0f, 0f, size.width, size.height)
                                if (snapshot.images.isNotEmpty()) {
                                    snapshot.images.fastForEach { img ->
                                        imageBitmapCache.getCached(img.mediaSha256)?.let { bmp ->
                                            drawPlacedImageNative(
                                                nativeCanvas = this,
                                                bitmap = bmp,
                                                img = img,
                                                mat = mat,
                                                clipPath = drawScratch.imageClipPath,
                                                destRect = drawScratch.destRect,
                                                paint = drawScratch.imagePaint,
                                            )
                                        }
                                    }
                                }
                                withSave {
                                    concat(mat)
                                    snapshot.strokes.fastForEach { item ->
                                        if (item.layer == InkLayer.INK) {
                                            val dashPts = item.dashPolyline
                                            if ((item.lineStyle == LineStyle.DASHED || item.lineStyle == LineStyle.DASH_DOT) &&
                                                dashPts != null && dashPts.size >= 2
                                            ) {
                                                drawDashedPolylineNative(
                                                    nativeCanvas = this,
                                                    pts = dashPts,
                                                    lineStyle = item.lineStyle,
                                                    strokeWidthUnits = item.strokeWidthUnits,
                                                    colorArgb = item.displayColorArgb,
                                                    dashPath = drawScratch.dashPath,
                                                    dashPaint = drawScratch.dashPaint,
                                                    cache = drawScratch.dashCache,
                                                )
                                            } else {
                                                strokeRenderer.draw(this, item.displayStroke, mat)
                                            }
                                        }
                                    }
                                }
                                snapshot.stampLabels.fastForEach { label ->
                                    val sx = offsetX + label.worldX * scale
                                    val sy = offsetY + label.worldY * scale
                                    val textPx = (label.fontSizeUnits * scale).coerceIn(3f * density.density, 28f * density.density)
                                    drawScratch.stampLabelPaint.textSize = textPx
                                    drawScratch.stampLabelPaint.color = label.colorArgb
                                    withSave {
                                        translate(sx, sy)
                                        if (label.rotationDeg != 0f) rotate(label.rotationDeg)
                                        drawText(label.text, 0f, textPx * 0.15f, drawScratch.stampLabelPaint)
                                    }
                                }
                                snapshot.textBoxes.fastForEach { tb ->
                                    TextBoxCanvasRenderer.drawTextBoxNative(this, tb, mat)
                                }
                                snapshot.stickyNotes.fastForEach { note ->
                                    StickyNoteCanvasRenderer.drawStickyNoteNative(this, note, paperType, mat)
                                }
                                snapshot.mathFormulaCards.fastForEach { card ->
                                    MathFormulaCardRenderer.drawCardNative(this, card, mat)
                                }
                            }
                        }
                    }
                }
            }

            if (page.isPdfBacked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.60f))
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
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(
                        if (page.isBookmarked) colors.primary.copy(alpha = 0.90f)
                        else Color.Black.copy(alpha = 0.22f),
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
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) colors.primary else Color.White.copy(alpha = 0.88f))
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
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isActive) colors.primary else Color.Black.copy(alpha = 0.64f))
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
            val (detectedSize, _) = remember(page.logicalWidthUnits, page.logicalHeightUnits) {
                PaperSize.detectFromWorldUnits(page.logicalWidthUnits, page.logicalHeightUnits)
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
                modifier = Modifier.weight(1f),
            )

            if (!selectMode && totalPages > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ReorderMiniButton(
                        icon = ArchNoteIcons.ChevronLeft,
                        contentDescription = "Move page earlier",
                        enabled = onMoveLeft != null,
                        onClick = { onMoveLeft?.invoke() },
                    )
                    ReorderMiniButton(
                        icon = ArchNoteIcons.ChevronRight,
                        contentDescription = "Move page later",
                        enabled = onMoveRight != null,
                        onClick = { onMoveRight?.invoke() },
                    )
                }
            }
        }
    }
}

private class ThumbnailDrawScratch {
    val worldToThumbMatrix = Matrix()
    val destRect = RectF()
    val imageClipPath = AndroidPath()
    val shapeFillPath = AndroidPath()
    val dashPath = AndroidPath()
    val dashCache = HashMap<Long, DashPathEffect>()
    val imagePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
    val pdfBitmapPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
    val pdfDarkInvertPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    -0.88f, 0f, 0f, 0f, 236f,
                    0f, -0.88f, 0f, 0f, 236f,
                    0f, 0f, -0.88f, 0f, 238f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    val shapeFillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.FILL
    }
    val dashPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }
    val stampLabelPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        textAlign = AndroidPaint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val highlightLightPaint = ComposePaint().apply {
        blendMode = BlendMode.Multiply
    }
    val highlightDarkPaint = ComposePaint().apply {
        blendMode = BlendMode.Screen
    }
}

@Composable
private fun ReorderMiniButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) colors.surface else Color.Transparent)
            .border(1.dp, if (enabled) colors.outlineHairline else Color.Transparent, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.onSurface else colors.onSurfaceDisabled,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun BatchActionButton(
    icon: ImageVector,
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
