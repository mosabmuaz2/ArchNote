package com.archnote.feature.canvas

import android.graphics.Path as AndroidPath
import android.graphics.Region as AndroidRegion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withSave
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.domain.PlacedImage
import com.archnote.core.ink.ImageBitmapCache
import com.archnote.core.sketch.ImageCrop
import com.archnote.core.sketch.ImageGeometry
import com.archnote.core.sketch.Point2D
import kotlinx.coroutines.Dispatchers
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Single Z-1 Image Insertion Popover (Gallery, Camera, Paste Image).
 * Responds identically to BOTH Stylus and Finger taps.
 */
@Composable
fun ImageInsertPopover(
    onGalleryClick: () -> Unit,
    onCameraClick: () -> Unit,
    onPasteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.widthIn(min = 260.dp, max = 320.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
        elevation = 12.dp,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space2),
        ) {
            Text(
                text = "Insert Image",
                style = ArchNoteTypography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            ImageSourceRow(
                icon = ArchNoteIcons.Image,
                label = "Gallery",
                subtitle = "Photos & diagrams",
                onClick = onGalleryClick,
            )
            ImageSourceRow(
                icon = ArchNoteIcons.Camera,
                label = "Camera",
                subtitle = "Capture whiteboard or slide",
                onClick = onCameraClick,
            )
            ImageSourceRow(
                icon = ArchNoteIcons.Paste,
                label = "Paste Image",
                subtitle = "From system clipboard",
                onClick = onPasteClick,
            )
        }
    }
}

@Composable
private fun ImageSourceRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(colors.surface.copy(alpha = 0.60f))
            .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusSm))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Column {
            Text(text = label, style = ArchNoteTypography.labelLarge, color = colors.onSurface)
            Text(text = subtitle, style = ArchNoteTypography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

/**
 * Compact Floating Action Pill for a selected [PlacedImage]:
 * Crop, Duplicate, Layer (Send Back / Bring Front), Delete, and Done.
 */
@Composable
fun ImageFloatingActionPill(
    imageInfo: SelectedImageUiInfo,
    onCrop: () -> Unit,
    onCopy: () -> Unit = {},
    onDuplicate: () -> Unit,
    onCopyPng: () -> Unit = {},
    onToggleLayer: () -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover,
        elevation = 10.dp,
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ImagePillChip(
                label = if (imageInfo.hasCrop) "✎ Crop" else "Crop",
                selected = imageInfo.hasCrop,
                onClick = onCrop,
            )
            ImagePillChip(
                label = "Copy",
                selected = false,
                onClick = onCopy,
            )
            ImagePillChip(
                label = "Dup",
                selected = false,
                onClick = onDuplicate,
            )
            ImagePillChip(
                label = "PNG",
                selected = false,
                onClick = onCopyPng,
            )
            ImagePillChip(
                label = if (imageInfo.isAtBack) "Front" else "Back",
                selected = false,
                onClick = onToggleLayer,
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDelete,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Delete,
                    contentDescription = "Delete image",
                    tint = colors.destructive,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDone,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Check,
                    contentDescription = "Done",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ImagePillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(if (selected) colors.primaryContainer else colors.surface.copy(alpha = 0.6f))
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineHairline,
                shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ArchNoteTypography.labelSmall,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private enum class CropMode {
    RECT,
    FREEHAND,
}

private enum class RectDragTarget {
    NONE,
    MOVE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_RIGHT,
    BOTTOM_LEFT,
    LEFT_EDGE,
    TOP_EDGE,
    RIGHT_EDGE,
    BOTTOM_EDGE,
}

/**
 * Full-screen distraction-free Rect & Freehand Crop Mode for [image].
 * Displays the uncropped original image so existing crops can be expanded, refined, or reset,
 * and responds seamlessly to BOTH Stylus and Touch.
 */
@Composable
fun ImageCropOverlay(
    image: PlacedImage,
    imageBitmapCache: ImageBitmapCache,
    onApplyCrop: (ImageCrop) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val cacheGen by imageBitmapCache.generation.collectAsStateWithLifecycle()

    LaunchedEffect(image.mediaSha256, image.filePath) {
        if (imageBitmapCache.getCached(image.mediaSha256) == null) {
            imageBitmapCache.loadIfNeeded(image.mediaSha256, image.filePath, Dispatchers.IO)
        }
    }

    var mode by remember(image.id) {
        mutableStateOf(if (!image.crop.freehandPolygon.isNullOrEmpty()) CropMode.FREEHAND else CropMode.RECT)
    }
    var cropLeft by remember(image.id) { mutableFloatStateOf(image.crop.left.coerceIn(0f, 0.92f)) }
    var cropTop by remember(image.id) { mutableFloatStateOf(image.crop.top.coerceIn(0f, 0.92f)) }
    var cropRight by remember(image.id) { mutableFloatStateOf(image.crop.right.coerceIn(0.08f, 1f)) }
    var cropBottom by remember(image.id) { mutableFloatStateOf(image.crop.bottom.coerceIn(0.08f, 1f)) }

    val freehandPoints = remember(image.id) {
        mutableStateListOf<Point2D>().apply {
            image.crop.freehandPolygon?.let { addAll(it) }
        }
    }
    var isDrawingFreehand by remember { mutableStateOf(false) }

    val bitmap = remember(image.mediaSha256, cacheGen) {
        imageBitmapCache.getCached(image.mediaSha256)
    }

    val androidClipPath = remember { AndroidPath() }
    val androidSrcRect = remember { android.graphics.RectF() }
    val bitmapPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    }
    val freehandComposePath = remember { Path() }
    val dashEffect = remember(density) {
        PathEffect.dashPathEffect(floatArrayOf(6f * density.density, 4f * density.density), 0f)
    }

    // Consume all pointer events at container level so underlying canvas never receives stray taps/ink
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xDC111216))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Final)
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top Mode Bar: Rect Crop | Freehand Crop | Reset
            ArchNoteGlassSurface(
                shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
                surfaceColor = colors.surfacePopover,
                elevation = 10.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImagePillChip(
                        label = "Rect Crop",
                        selected = mode == CropMode.RECT,
                        onClick = { mode = CropMode.RECT },
                    )
                    ImagePillChip(
                        label = "Freehand Crop",
                        selected = mode == CropMode.FREEHAND,
                        onClick = { mode = CropMode.FREEHAND },
                    )
                    Spacer(Modifier.width(4.dp))
                    ImagePillChip(
                        label = "Reset",
                        selected = false,
                        onClick = {
                            cropLeft = 0f
                            cropTop = 0f
                            cropRight = 1f
                            cropBottom = 1f
                            freehandPoints.clear()
                        },
                    )
                }
            }

            // Center interactive crop canvas
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                val availW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val availH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val bmpW = bitmap?.width?.toFloat() ?: image.width
                val bmpH = bitmap?.height?.toFloat() ?: image.height
                val fitScale = min(availW / bmpW.coerceAtLeast(1f), availH / bmpH.coerceAtLeast(1f)) * 0.90f
                val dispW = (bmpW * fitScale).coerceAtLeast(80f)
                val dispH = (bmpH * fitScale).coerceAtLeast(80f)
                val imgLeft = (availW - dispW) * 0.5f
                val imgTop = (availH - dispH) * 0.5f
                val imgRect = Rect(imgLeft, imgTop, imgLeft + dispW, imgTop + dispH)

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(mode, imgRect) {
                            val handleHitPx = 30.dp.toPx()
                            val minFrac = 0.08f

                            fun toNorm(pos: Offset): Point2D = Point2D(
                                ((pos.x - imgRect.left) / imgRect.width).coerceIn(0f, 1f),
                                ((pos.y - imgRect.top) / imgRect.height).coerceIn(0f, 1f),
                            )

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()

                                if (mode == CropMode.FREEHAND) {
                                    isDrawingFreehand = true
                                    freehandPoints.clear()
                                    freehandPoints.add(toNorm(down.position))
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Main)
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                        if (ch == null || !ch.pressed) {
                                            ch?.consume()
                                            break
                                        }
                                        ch.consume()
                                        val norm = toNorm(ch.position)
                                        val last = freehandPoints.lastOrNull()
                                        if (last == null || hypot((norm.x - last.x).toDouble(), (norm.y - last.y).toDouble()) > 0.008) {
                                            freehandPoints.add(norm)
                                        }
                                    }
                                    isDrawingFreehand = false
                                    val simplified = ImageGeometry.simplifyAndNormalizeFreehandPolygon(freehandPoints.toList())
                                    if (simplified != null) {
                                        freehandPoints.clear()
                                        freehandPoints.addAll(simplified)
                                    }
                                } else {
                                    val lPx = imgRect.left + cropLeft * imgRect.width
                                    val tPx = imgRect.top + cropTop * imgRect.height
                                    val rPx = imgRect.left + cropRight * imgRect.width
                                    val bPx = imgRect.top + cropBottom * imgRect.height

                                    fun near(ax: Float, ay: Float): Boolean =
                                        hypot((down.position.x - ax).toDouble(), (down.position.y - ay).toDouble()) <= handleHitPx

                                    val target = when {
                                        near(lPx, tPx) -> RectDragTarget.TOP_LEFT
                                        near(rPx, tPx) -> RectDragTarget.TOP_RIGHT
                                        near(rPx, bPx) -> RectDragTarget.BOTTOM_RIGHT
                                        near(lPx, bPx) -> RectDragTarget.BOTTOM_LEFT
                                        abs(down.position.x - lPx) <= handleHitPx && down.position.y in tPx..bPx -> RectDragTarget.LEFT_EDGE
                                        abs(down.position.x - rPx) <= handleHitPx && down.position.y in tPx..bPx -> RectDragTarget.RIGHT_EDGE
                                        abs(down.position.y - tPx) <= handleHitPx && down.position.x in lPx..rPx -> RectDragTarget.TOP_EDGE
                                        abs(down.position.y - bPx) <= handleHitPx && down.position.x in lPx..rPx -> RectDragTarget.BOTTOM_EDGE
                                        down.position.x in lPx..rPx && down.position.y in tPx..bPx -> RectDragTarget.MOVE
                                        else -> RectDragTarget.NONE
                                    }

                                    var prevPos = down.position
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Main)
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                        if (ch == null || !ch.pressed) {
                                            ch?.consume()
                                            break
                                        }
                                        ch.consume()
                                        val dxNorm = (ch.position.x - prevPos.x) / imgRect.width
                                        val dyNorm = (ch.position.y - prevPos.y) / imgRect.height
                                        prevPos = ch.position

                                        when (target) {
                                            RectDragTarget.TOP_LEFT -> {
                                                cropLeft = (cropLeft + dxNorm).coerceIn(0f, cropRight - minFrac)
                                                cropTop = (cropTop + dyNorm).coerceIn(0f, cropBottom - minFrac)
                                            }
                                            RectDragTarget.TOP_RIGHT -> {
                                                cropRight = (cropRight + dxNorm).coerceIn(cropLeft + minFrac, 1f)
                                                cropTop = (cropTop + dyNorm).coerceIn(0f, cropBottom - minFrac)
                                            }
                                            RectDragTarget.BOTTOM_RIGHT -> {
                                                cropRight = (cropRight + dxNorm).coerceIn(cropLeft + minFrac, 1f)
                                                cropBottom = (cropBottom + dyNorm).coerceIn(cropTop + minFrac, 1f)
                                            }
                                            RectDragTarget.BOTTOM_LEFT -> {
                                                cropLeft = (cropLeft + dxNorm).coerceIn(0f, cropRight - minFrac)
                                                cropBottom = (cropBottom + dyNorm).coerceIn(cropTop + minFrac, 1f)
                                            }
                                            RectDragTarget.LEFT_EDGE -> {
                                                cropLeft = (cropLeft + dxNorm).coerceIn(0f, cropRight - minFrac)
                                            }
                                            RectDragTarget.RIGHT_EDGE -> {
                                                cropRight = (cropRight + dxNorm).coerceIn(cropLeft + minFrac, 1f)
                                            }
                                            RectDragTarget.TOP_EDGE -> {
                                                cropTop = (cropTop + dyNorm).coerceIn(0f, cropBottom - minFrac)
                                            }
                                            RectDragTarget.BOTTOM_EDGE -> {
                                                cropBottom = (cropBottom + dyNorm).coerceIn(cropTop + minFrac, 1f)
                                            }
                                            RectDragTarget.MOVE -> {
                                                val w = cropRight - cropLeft
                                                val h = cropBottom - cropTop
                                                val nl = (cropLeft + dxNorm).coerceIn(0f, 1f - w)
                                                val nt = (cropTop + dyNorm).coerceIn(0f, 1f - h)
                                                cropLeft = nl
                                                cropTop = nt
                                                cropRight = nl + w
                                                cropBottom = nt + h
                                            }
                                            RectDragTarget.NONE -> Unit
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    val bmp = bitmap ?: return@Canvas
                    androidSrcRect.set(imgRect.left, imgRect.top, imgRect.right, imgRect.bottom)
                    drawContext.canvas.nativeCanvas.withSave {
                        // Draw dimmed full original image
                        bitmapPaint.alpha = 110
                        drawBitmap(bmp, null, androidSrcRect, bitmapPaint)

                        // Draw full-brightness clipped region inside Rect or Freehand loop
                        bitmapPaint.alpha = 255
                        if (mode == CropMode.FREEHAND && freehandPoints.size >= 3) {
                            androidClipPath.reset()
                            freehandPoints.forEachIndexed { idx, pt ->
                                val px = imgRect.left + pt.x * imgRect.width
                                val py = imgRect.top + pt.y * imgRect.height
                                if (idx == 0) androidClipPath.moveTo(px, py) else androidClipPath.lineTo(px, py)
                            }
                            if (!isDrawingFreehand) androidClipPath.close()
                            @Suppress("DEPRECATION")
                            clipPath(androidClipPath, AndroidRegion.Op.INTERSECT)
                            drawBitmap(bmp, null, androidSrcRect, bitmapPaint)
                        } else if (mode == CropMode.RECT) {
                            clipRect(
                                imgRect.left + cropLeft * imgRect.width,
                                imgRect.top + cropTop * imgRect.height,
                                imgRect.left + cropRight * imgRect.width,
                                imgRect.top + cropBottom * imgRect.height,
                            )
                            drawBitmap(bmp, null, androidSrcRect, bitmapPaint)
                        }
                    }

                    if (mode == CropMode.RECT) {
                        val l = imgRect.left + cropLeft * imgRect.width
                        val t = imgRect.top + cropTop * imgRect.height
                        val r = imgRect.left + cropRight * imgRect.width
                        val b = imgRect.top + cropBottom * imgRect.height
                        val boxW = max(1f, r - l)
                        val boxH = max(1f, b - t)

                        // Rule of thirds guides
                        for (i in 1..2) {
                            val gx = l + boxW * (i / 3f)
                            val gy = t + boxH * (i / 3f)
                            drawLine(Color.White.copy(alpha = 0.35f), Offset(gx, t), Offset(gx, b), strokeWidth = 1f * density.density)
                            drawLine(Color.White.copy(alpha = 0.35f), Offset(l, gy), Offset(r, gy), strokeWidth = 1f * density.density)
                        }

                        drawRect(
                            color = Color.White,
                            topLeft = Offset(l, t),
                            size = Size(boxW, boxH),
                            style = Stroke(width = 2f * density.density),
                        )
                        val handleR = 10f * density.density
                        listOf(
                            Offset(l, t),
                            Offset(r, t),
                            Offset(r, b),
                            Offset(l, b),
                        ).forEach { corner ->
                            drawCircle(color = colors.primary, radius = handleR, center = corner)
                            drawCircle(color = Color.White, radius = handleR, center = corner, style = Stroke(width = 2f * density.density))
                        }
                    } else {
                        if (freehandPoints.size >= 2) {
                            freehandComposePath.reset()
                            freehandPoints.forEachIndexed { idx, pt ->
                                val px = imgRect.left + pt.x * imgRect.width
                                val py = imgRect.top + pt.y * imgRect.height
                                if (idx == 0) freehandComposePath.moveTo(px, py) else freehandComposePath.lineTo(px, py)
                            }
                            if (!isDrawingFreehand && freehandPoints.size >= 3) {
                                freehandComposePath.close()
                            }
                            drawPath(
                                path = freehandComposePath,
                                color = colors.primary,
                                style = Stroke(
                                    width = 2.5f * density.density,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                    pathEffect = if (isDrawingFreehand) null else dashEffect,
                                ),
                            )
                        }
                    }
                }

                if (mode == CropMode.FREEHAND && freehandPoints.size < 3) {
                    ArchNoteGlassSurface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp),
                        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
                        surfaceColor = colors.surfacePopover,
                    ) {
                        Text(
                            text = "Draw a closed loop around the diagram with stylus or finger",
                            style = ArchNoteTypography.labelMedium,
                            color = colors.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            // Bottom Action Bar: Cancel | Apply Crop
            ArchNoteGlassSurface(
                shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
                surfaceColor = colors.surfacePopover,
                elevation = 10.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ImagePillChip(
                        label = "Cancel",
                        selected = false,
                        onClick = onCancel,
                    )
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                            .background(colors.primary)
                            .clickable {
                                val resolved = if (mode == CropMode.FREEHAND) {
                                    val poly = ImageGeometry.simplifyAndNormalizeFreehandPolygon(freehandPoints.toList())
                                    if (poly != null) {
                                        val b = ImageGeometry.polygonBounds(poly)
                                        ImageCrop(
                                            left = b.left,
                                            top = b.top,
                                            right = b.right,
                                            bottom = b.bottom,
                                            freehandPolygon = poly,
                                        )
                                    } else {
                                        ImageCrop()
                                    }
                                } else {
                                    ImageGeometry.normalizeCropRect(cropLeft, cropTop, cropRight, cropBottom)
                                }
                                onApplyCrop(resolved)
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Apply Crop",
                            style = ArchNoteTypography.labelLarge,
                            color = colors.onPrimary,
                        )
                    }
                }
            }
        }
    }
}
