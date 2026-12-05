package com.archnote.core.ink

import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalView
import com.archnote.core.sketch.RecognizedShape
import com.archnote.core.sketch.RulerState
import com.archnote.core.sketch.ShapeGeometry
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStrokeStyle
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastForEach
import androidx.core.graphics.withSave
import androidx.ink.authoring.ExperimentalCustomShapeWorkflowApi
import androidx.ink.authoring.InProgressShapesView
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.authoring.compose.InProgressStrokes
import androidx.ink.brush.Brush
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.ink.PaperTemplateRenderer.drawPageAndTemplate
import com.archnote.core.model.InkLayer
import com.archnote.core.model.PaperType
import com.archnote.core.model.TemplateType
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.SketchGeometry
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet

private const val HOLD_TICK_MS = 40L

@Immutable
data class RenderStrokeItem(
    val id: String,
    val displayStroke: Stroke,
    val layer: InkLayer,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

private data class PendingWetStroke(
    val stroke: Stroke,
    val layer: InkLayer,
    val submittedAtRevision: Long,
)

/**
 * Flicker-free Wet + Dry Ink Canvas with verified Spike S-1 Hardware Palm Rejection.
 *
 * Layer stack (PROJECT_SPEC §4.2):
 * 0. Desk background
 * 1. Paper surface + shadow
 * 2. Crisp zoom-independent template (Blank / 5mm Grid / Dotted / Ruled / Isometric 30°)
 * 3. Behind-ink Smart Highlighter dry layer (`BlendMode.Multiply` light / `BlendMode.Screen` Smart Dark), clipped to paper bounds
 * 4. Standard Dry Ink layer (spatial viewport culling + synchronous pending handoff buffer), clipped to paper bounds
 * 5. Selection & Eraser overlay (draw-phase state reads, zero recompositions)
 * 6. Wet ink (`InProgressStrokes` front-buffered low-latency layer)
 * 7. Top `InputRouter` with `pointerInputWithSiblingFallthrough` (hardware palm rejection!)
 */
@Composable
fun DrawingSurface(
    pageId: String,
    strokesRevision: Long,
    strokes: ImmutableList<RenderStrokeItem>,
    selectedStrokeIds: ImmutableSet<String>,
    selectionBoundsWorld: Rect2D?,
    lassoDragOffsetWorld: Point2D,
    activeLassoPolygonWorld: ImmutableList<Point2D>,
    shapeHandlesWorld: ImmutableList<Point2D>,
    rotationHandleWorld: Point2D? = null,
    transformBadgeText: String? = null,
    rulerState: State<RulerState>,
    activeStrokeColor: Color = Color(0xFF1C1C1E),
    paperType: PaperType,
    templateType: TemplateType,
    pageWidthUnits: Float,
    pageHeightUnits: Float,
    cameraState: CameraState,
    textureStore: AppTextureBitmapStore,
    currentWetBrush: Brush,
    isStylusInkingTool: Boolean,
    isHighlighterTool: Boolean,
    isEraserTool: Boolean,
    isLassoTool: Boolean,
    eraserRadiusUnits: Float,
    onStrokesFinished: (List<Stroke>) -> Boolean,
    onShapeSnapped: (RecognizedShape) -> Stroke?,
    onRulerManipulateStart: () -> Unit,
    onRulerUpdate: (RulerState) -> Unit,
    onRulerStrokeFinished: (List<ProjectedStrokeSample>) -> Stroke?,
    onStylusDown: () -> Unit,
    onEraseStart: (Point2D) -> Unit,
    onEraseMove: (Point2D) -> Unit,
    onEraseEnd: () -> Unit,
    onLassoDown: (Point2D, Float) -> Unit,
    onLassoMove: (Point2D) -> Unit,
    onLassoUp: () -> Unit,
    onSingleFingerTap: () -> Unit,
    onTwoFingerTapUndo: () -> Unit,
    onThreeFingerTapRedo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val archColors = LocalArchNoteColors.current
    val paperPalette = PaperPalettes.forPaper(paperType)
    val context = LocalContext.current
    val density = LocalDensity.current
    val cacheGen by textureStore.generation.collectAsStateWithLifecycle()

    val renderer = remember(textureStore, cacheGen) {
        CanvasStrokeRenderer.create(textureStore)
    }

    // Synchronous wet -> dry handoff buffer keyed by pageId preventing 1-frame flicker (Ink skill mandatory rule)
    var pendingStrokes by remember(pageId) { mutableStateOf<List<PendingWetStroke>>(emptyList()) }
    val latestRevision by rememberUpdatedState(strokesRevision)

    SideEffect {
        if (pendingStrokes.isNotEmpty()) {
            val remaining = pendingStrokes.filter { it.submittedAtRevision >= strokesRevision }
            if (remaining.size != pendingStrokes.size) {
                pendingStrokes = remaining
            }
        }
    }

    // Hoisted draw-loop objects (ZERO allocations inside onDraw per compose-expert skill)
    val worldToScreenMatrix = remember { AndroidMatrix() }
    val selectedMoveMatrix = remember { AndroidMatrix() }
    val highlightLightPaint = remember { Paint().apply { blendMode = BlendMode.Multiply } }
    val highlightDarkPaint = remember { Paint().apply { blendMode = BlendMode.Screen } }
    val lassoPath = remember { Path() }
    val lassoDashEffect = remember(density) {
        PathEffect.dashPathEffect(floatArrayOf(6f * density.density, 4f * density.density), 0f)
    }

    // High-frequency eraser cursor state read ONLY in draw scope (never triggers recomposition)
    val eraserCursorScreen = remember { mutableStateOf<Offset?>(null) }

    val xdpi = remember(context) { context.resources.displayMetrics.xdpi.takeIf { it > 0f } ?: 264f }
    // Hold-to-snap dwell radius: 6 dp (Phase 2A)
    val routerState = remember(xdpi, density.density) {
        InputRouterState(xdpi = xdpi, holdRadiusPx = 6f * density.density)
    }
    val view = LocalView.current

    // Live hold-to-snap ghost (read in draw scope only)
    val snapPreviewState = remember { mutableStateOf<SnapPreview?>(null) }
    val rulerLiveStrokeState = remember { mutableStateOf<RulerLiveStroke?>(null) }
    val snapPath = remember { Path() }
    val badgePaint = remember(density) {
        AndroidPaint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textSize = 12f * density.density
        }
    }
    val latestOnShapeSnapped by rememberUpdatedState(onShapeSnapped)
    val latestOnRulerManipulateStart by rememberUpdatedState(onRulerManipulateStart)
    val latestOnRulerUpdate by rememberUpdatedState(onRulerUpdate)
    val latestOnRulerStrokeFinished by rememberUpdatedState(onRulerStrokeFinished)
    val settleScope = rememberCoroutineScope()
    var settleJob by remember { mutableStateOf<Job?>(null) }

    // Stable remembered callbacks for long-lived pointerInput
    val latestIsInking by rememberUpdatedState(isStylusInkingTool)
    val latestIsHighlighter by rememberUpdatedState(isHighlighterTool)
    val latestIsEraser by rememberUpdatedState(isEraserTool)
    val latestIsLasso by rememberUpdatedState(isLassoTool)
    val latestWetBrush by rememberUpdatedState(currentWetBrush)
    val latestOnFinished by rememberUpdatedState(onStrokesFinished)
    val latestOnStylusDown by rememberUpdatedState(onStylusDown)
    val latestOnEraseStart by rememberUpdatedState(onEraseStart)
    val latestOnEraseMove by rememberUpdatedState(onEraseMove)
    val latestOnEraseEnd by rememberUpdatedState(onEraseEnd)
    val latestOnLassoDown by rememberUpdatedState(onLassoDown)
    val latestOnLassoMove by rememberUpdatedState(onLassoMove)
    val latestOnLassoUp by rememberUpdatedState(onLassoUp)
    val latestOnSingleTap by rememberUpdatedState(onSingleFingerTap)
    val latestOnUndo by rememberUpdatedState(onTwoFingerTapUndo)
    val latestOnRedo by rememberUpdatedState(onThreeFingerTapRedo)
    val latestPageW by rememberUpdatedState(pageWidthUnits)
    val latestPageH by rememberUpdatedState(pageHeightUnits)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(archColors.desk),
    ) {
        val viewportWidthPx = constraints.maxWidth.toFloat()
        val viewportHeightPx = constraints.maxHeight.toFloat()
        val latestViewportSize by rememberUpdatedState(IntSize(constraints.maxWidth, constraints.maxHeight))

        // Synchronously initialize centered page viewport bounds BEFORE first draw (zero flicker!)
        if (viewportWidthPx > 0f && viewportHeightPx > 0f) {
            cameraState.ensureInitializedForPage(
                pageId = pageId,
                viewportWidth = viewportWidthPx,
                viewportHeight = viewportHeightPx,
                pageWidthUnits = pageWidthUnits,
                pageHeightUnits = pageHeightUnits,
            )
        }

        // Single source of truth pointer-to-world matrix for InProgressStrokes wet ink
        val pointerToWorldMatrix = remember(cameraState.settledVersion, cameraState.pxPerUnit) {
            cameraState.buildPointerEventToWorldComposeMatrix()
        }

        // Layers 1..5: Paper, Template, Clipped Behind-Ink Highlighters, Clipped Dry Ink, Overlays
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scale = cameraState.worldToScreenScale
            val panX = cameraState.panX
            val panY = cameraState.panY

            // Layers 1 & 2: Paper + Crisp zoom-independent template with LOD
            drawPageAndTemplate(
                pageWidthUnits = pageWidthUnits,
                pageHeightUnits = pageHeightUnits,
                scale = scale,
                panX = panX,
                panY = panY,
                palette = paperPalette,
                template = templateType,
            )

            // Exact screen-space page bounds for strict paper clipping (ink never bleeds onto desk)
            val pageLeftPx = panX
            val pageTopPx = panY
            val pageRightPx = panX + pageWidthUnits * scale
            val pageBottomPx = panY + pageHeightUnits * scale
            val clipLeft = pageLeftPx.coerceIn(0f, size.width)
            val clipTop = pageTopPx.coerceIn(0f, size.height)
            val clipRight = pageRightPx.coerceIn(clipLeft, size.width)
            val clipBottom = pageBottomPx.coerceIn(clipTop, size.height)

            // Viewport bounds in world space for fast culling
            val cullMinX = (0f - panX) / scale - 100f
            val cullMinY = (0f - panY) / scale - 100f
            val cullMaxX = (size.width - panX) / scale + 100f
            val cullMaxY = (size.height - panY) / scale + 100f

            cameraState.populateWorldToScreen(worldToScreenMatrix)
            val hasDragOffset = lassoDragOffsetWorld.x != 0f || lassoDragOffsetWorld.y != 0f
            if (hasDragOffset) {
                cameraState.populateSelectedMoveMatrix(
                    out = selectedMoveMatrix,
                    dxWorld = lassoDragOffsetWorld.x,
                    dyWorld = lassoDragOffsetWorld.y,
                )
            }

            val nativeCanvas = drawContext.canvas.nativeCanvas
            val highlightPaint = if (paperType == PaperType.SMART_DARK) highlightDarkPaint else highlightLightPaint

            if (clipRight > clipLeft && clipBottom > clipTop) {
                // Layer 3: Behind-ink Smart Highlighters composited in one saveLayer, clipped strictly to paper bounds
                val hasHighlights = strokes.any { it.layer == InkLayer.HIGHLIGHT } ||
                    pendingStrokes.any { it.layer == InkLayer.HIGHLIGHT }
                if (hasHighlights) {
                    val pageLayerRect = Rect(clipLeft, clipTop, clipRight, clipBottom)
                    drawContext.canvas.withSaveLayer(pageLayerRect, highlightPaint) {
                        nativeCanvas.withSave {
                            clipRect(clipLeft, clipTop, clipRight, clipBottom)
                            if (!hasDragOffset) {
                                concat(worldToScreenMatrix)
                                strokes.fastForEach { item ->
                                    if (item.layer == InkLayer.HIGHLIGHT &&
                                        item.maxX >= cullMinX && item.minX <= cullMaxX &&
                                        item.maxY >= cullMinY && item.minY <= cullMaxY
                                    ) {
                                        renderer.draw(
                                            canvas = this,
                                            stroke = item.displayStroke,
                                            strokeToScreenTransform = worldToScreenMatrix,
                                        )
                                    }
                                }
                                pendingStrokes.fastForEach { pending ->
                                    if (pending.layer == InkLayer.HIGHLIGHT) {
                                        renderer.draw(
                                            canvas = this,
                                            stroke = pending.stroke,
                                            strokeToScreenTransform = worldToScreenMatrix,
                                        )
                                    }
                                }
                            } else {
                                strokes.fastForEach { item ->
                                    if (item.layer == InkLayer.HIGHLIGHT) {
                                        val isSelected = item.id in selectedStrokeIds
                                        val mat = if (isSelected) selectedMoveMatrix else worldToScreenMatrix
                                        val visible = isSelected ||
                                            (item.maxX >= cullMinX && item.minX <= cullMaxX &&
                                                item.maxY >= cullMinY && item.minY <= cullMaxY)
                                        if (visible) {
                                            withSave {
                                                concat(mat)
                                                renderer.draw(
                                                    canvas = this,
                                                    stroke = item.displayStroke,
                                                    strokeToScreenTransform = mat,
                                                )
                                            }
                                        }
                                    }
                                }
                                pendingStrokes.fastForEach { pending ->
                                    if (pending.layer == InkLayer.HIGHLIGHT) {
                                        withSave {
                                            concat(worldToScreenMatrix)
                                            renderer.draw(
                                                canvas = this,
                                                stroke = pending.stroke,
                                                strokeToScreenTransform = worldToScreenMatrix,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Layer 4: Standard Dry Ink (always ABOVE highlighters, clipped strictly to paper bounds)
                nativeCanvas.withSave {
                    clipRect(clipLeft, clipTop, clipRight, clipBottom)
                    if (!hasDragOffset) {
                        concat(worldToScreenMatrix)
                        strokes.fastForEach { item ->
                            if (item.layer == InkLayer.INK &&
                                item.maxX >= cullMinX && item.minX <= cullMaxX &&
                                item.maxY >= cullMinY && item.minY <= cullMaxY
                            ) {
                                renderer.draw(
                                    canvas = this,
                                    stroke = item.displayStroke,
                                    strokeToScreenTransform = worldToScreenMatrix,
                                )
                            }
                        }
                        pendingStrokes.fastForEach { pending ->
                            if (pending.layer == InkLayer.INK) {
                                renderer.draw(
                                    canvas = this,
                                    stroke = pending.stroke,
                                    strokeToScreenTransform = worldToScreenMatrix,
                                )
                            }
                        }
                    } else {
                        strokes.fastForEach { item ->
                            if (item.layer == InkLayer.INK) {
                                val isSelected = item.id in selectedStrokeIds
                                val mat = if (isSelected) selectedMoveMatrix else worldToScreenMatrix
                                val visible = isSelected ||
                                    (item.maxX >= cullMinX && item.minX <= cullMaxX &&
                                        item.maxY >= cullMinY && item.minY <= cullMaxY)
                                if (visible) {
                                    withSave {
                                        concat(mat)
                                        renderer.draw(
                                            canvas = this,
                                            stroke = item.displayStroke,
                                            strokeToScreenTransform = mat,
                                        )
                                    }
                                }
                            }
                        }
                        pendingStrokes.fastForEach { pending ->
                            if (pending.layer == InkLayer.INK) {
                                withSave {
                                    concat(worldToScreenMatrix)
                                    renderer.draw(
                                        canvas = this,
                                        stroke = pending.stroke,
                                        strokeToScreenTransform = worldToScreenMatrix,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Layer 5: Lasso polygon, Selection bounding box, & Eraser cursor (draw-phase only)
            if (activeLassoPolygonWorld.size >= 2) {
                lassoPath.reset()
                val first = cameraState.worldToScreen(activeLassoPolygonWorld[0].x, activeLassoPolygonWorld[0].y)
                lassoPath.moveTo(first.x, first.y)
                for (i in 1 until activeLassoPolygonWorld.size) {
                    val pt = cameraState.worldToScreen(activeLassoPolygonWorld[i].x, activeLassoPolygonWorld[i].y)
                    lassoPath.lineTo(pt.x, pt.y)
                }
                lassoPath.close()
                drawPath(path = lassoPath, color = archColors.selectionTint)
                drawPath(
                    path = lassoPath,
                    color = archColors.selectionStroke,
                    style = ComposeStrokeStyle(width = 1.5f * density.density, pathEffect = lassoDashEffect),
                )
            }

            if (selectionBoundsWorld != null) {
                val moved = selectionBoundsWorld.translated(lassoDragOffsetWorld.x, lassoDragOffsetWorld.y)
                val tl = cameraState.worldToScreen(moved.left, moved.top)
                val br = cameraState.worldToScreen(moved.right, moved.bottom)
                val boxSize = Size((br.x - tl.x).coerceAtLeast(4f), (br.y - tl.y).coerceAtLeast(4f))
                drawRect(color = archColors.selectionTint, topLeft = tl, size = boxSize)
                drawRect(
                    color = archColors.selectionStroke,
                    topLeft = tl,
                    size = boxSize,
                    style = ComposeStrokeStyle(width = 1.5f * density.density, pathEffect = lassoDashEffect),
                )
                // Corner visual handles (DESIGN_SYSTEM §9.6) — shapes show their own control handles instead
                val handleRadius = 5f * density.density
                val corners = if (shapeHandlesWorld.isNotEmpty()) {
                    shapeHandlesWorld.map {
                        cameraState.worldToScreen(it.x + lassoDragOffsetWorld.x, it.y + lassoDragOffsetWorld.y)
                    }
                } else {
                    listOf(
                        tl,
                        Offset(br.x, tl.y),
                        Offset(tl.x, br.y),
                        br,
                    )
                }
                corners.forEach { corner ->
                    drawCircle(color = archColors.surface, radius = handleRadius, center = corner)
                    drawCircle(
                        color = archColors.selectionStroke,
                        radius = handleRadius,
                        center = corner,
                        style = ComposeStrokeStyle(width = 1.5f * density.density),
                    )
                }

                // Stamp / selection rotation handle (24 dp above top-center, DESIGN_SYSTEM §9.6)
                if (rotationHandleWorld != null) {
                    val topCenter = Offset((tl.x + br.x) * 0.5f, tl.y)
                    val rotScreen = cameraState.worldToScreen(
                        rotationHandleWorld.x + lassoDragOffsetWorld.x,
                        rotationHandleWorld.y + lassoDragOffsetWorld.y,
                    )
                    drawLine(
                        color = archColors.selectionStroke,
                        start = topCenter,
                        end = rotScreen,
                        strokeWidth = 1.5f * density.density,
                    )
                    drawCircle(color = archColors.surface, radius = handleRadius * 1.1f, center = rotScreen)
                    drawCircle(
                        color = archColors.primary,
                        radius = handleRadius * 1.1f,
                        center = rotScreen,
                        style = ComposeStrokeStyle(width = 1.75f * density.density),
                    )
                    val badge = transformBadgeText
                    if (badge != null) {
                        val textW = badgePaint.measureText(badge)
                        val padH = 8f * density.density
                        val pillH = 24f * density.density
                        val left = (rotScreen.x - textW * 0.5f - padH).coerceIn(4f, (size.width - textW - 2 * padH - 4f).coerceAtLeast(4f))
                        val top = (rotScreen.y - pillH - 12f * density.density).coerceAtLeast(4f)
                        drawRoundRect(
                            color = archColors.snapGuide.copy(alpha = 0.90f),
                            topLeft = Offset(left, top),
                            size = Size(textW + 2 * padH, pillH),
                            cornerRadius = CornerRadius(pillH * 0.5f),
                        )
                        nativeCanvas.drawText(badge, left + padH, top + pillH * 0.5f + badgePaint.textSize * 0.35f, badgePaint)
                    }
                }
            }

            // Layer 5b: hold-to-snap ghost + live angle/length badge (stroke-anchored preview, Z-5 exception)
            val snapPreview = snapPreviewState.value
            if (snapPreview != null) {
                val verts = ShapeGeometry.polyline(
                    snapPreview.shape.kind,
                    snapPreview.shape.points,
                    snapPreview.shape.arrowHeadUnits,
                )
                snapPath.reset()
                for (i in verts.indices) {
                    val s = cameraState.worldToScreen(verts[i].x, verts[i].y)
                    if (i == 0) snapPath.moveTo(s.x, s.y) else snapPath.lineTo(s.x, s.y)
                }
                drawPath(
                    path = snapPath,
                    color = archColors.snapGuide,
                    style = ComposeStrokeStyle(
                        width = 2f * density.density,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
                val badge = snapPreview.badge
                if (badge != null) {
                    val a = cameraState.worldToScreen(snapPreview.shape.points[0].x, snapPreview.shape.points[0].y)
                    val b = cameraState.worldToScreen(snapPreview.shape.points[1].x, snapPreview.shape.points[1].y)
                    val textW = badgePaint.measureText(badge)
                    val padH = 8f * density.density
                    val pillH = 24f * density.density
                    val left = ((a.x + b.x) * 0.5f - textW * 0.5f - padH).coerceIn(4f, (size.width - textW - 2 * padH - 4f).coerceAtLeast(4f))
                    val top = ((a.y + b.y) * 0.5f - pillH - 14f * density.density).coerceAtLeast(4f)
                    drawRoundRect(
                        color = archColors.snapGuide.copy(alpha = 0.9f),
                        topLeft = Offset(left, top),
                        size = Size(textW + 2 * padH, pillH),
                        cornerRadius = CornerRadius(pillH / 2f),
                    )
                    nativeCanvas.drawText(badge, left + padH, top + pillH / 2f + badgePaint.textSize * 0.35f, badgePaint)
                }
            }

            val eraserCenter = eraserCursorScreen.value
            if (eraserCenter != null) {
                val screenRadius = (eraserRadiusUnits * scale).coerceAtLeast(8f * density.density)
                drawCircle(
                    color = archColors.onSurfaceVariant,
                    radius = screenRadius,
                    center = eraserCenter,
                    style = ComposeStrokeStyle(width = 1.25f * density.density),
                )
            }
        }

        // Layer 5c: Interactive On-Screen Magnetic Ruler (draw-phase state reads, zero recomposition)
        RulerOverlay(
            rulerState = rulerState,
            liveStrokeState = rulerLiveStrokeState,
            activeStrokeColor = activeStrokeColor,
            cameraState = cameraState,
        )

        // Layer 6: Front-buffered Wet Ink (`InProgressStrokes` 1.0.0 stable)
        // Kept mounted so front-buffered surface stays warm; only stylus pen/highlighter events
        // reach it unconsumed (verified by Spike S-1 + double-defense nextBrush gate).
        key(cacheGen) {
            InProgressStrokes(
                defaultBrush = if (isStylusInkingTool) currentWetBrush else null,
                nextBrush = {
                    if (latestIsInking && routerState.allowNextStylusBrush) {
                        latestWetBrush
                    } else {
                        null
                    }
                },
                pointerEventToWorldTransform = pointerToWorldMatrix,
                textureBitmapStore = textureStore,
                onStrokesFinished = { finished ->
                    val layer = if (latestIsHighlighter) InkLayer.HIGHLIGHT else InkLayer.INK
                    val rev = latestRevision
                    val snapped = if (latestIsHighlighter) null else routerState.consumeSnappedShape()
                    if (snapped != null) {
                        // Hold-to-snap: discard the freehand wet stroke; commit the editable VectorShape instead.
                        snapPreviewState.value = null
                        val display = latestOnShapeSnapped(snapped)
                        if (display != null) {
                            pendingStrokes = pendingStrokes + PendingWetStroke(display, InkLayer.INK, rev)
                        }
                        return@InProgressStrokes
                    }
                    val straightEndpoints = if (latestIsHighlighter) {
                        routerState.consumeStraightenedHighlighterEndpoints()
                    } else {
                        null
                    }
                    val finalStrokes = if (straightEndpoints != null && finished.size == 1) {
                        val (s, e) = SketchGeometry.straightenHighlighterEndpoints(
                            straightEndpoints.first,
                            straightEndpoints.second,
                        )
                        listOf(
                            GeometryStrokeFactory.createStraightSegmentStroke(
                                start = s,
                                end = e,
                                brush = finished.first().brush,
                            ),
                        )
                    } else {
                        finished
                    }
                    // Synchronous same-frame Snapshot State handoff (ZERO flicker!)
                    val discarded = latestOnFinished(finalStrokes)
                    if (!discarded) {
                        pendingStrokes = pendingStrokes + finalStrokes.map { PendingWetStroke(it, layer, rev) }
                    }
                },
            )
        }

        // Layer 7 (Top sibling): InputRouter with sibling fallthrough (Spike S-1)
        // Placed AFTER InProgressStrokes so Compose hit-tests it FIRST in Initial pass.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInputWithSiblingFallthrough(Unit) {
                    val callbacks = InputRouterState.Callbacks(
                        isStylusInkingTool = { latestIsInking },
                        isHighlighterTool = { latestIsHighlighter },
                        isLassoTool = { latestIsLasso },
                        isEraserTool = { latestIsEraser },
                        screenToWorld = { offset -> cameraState.screenToWorld(offset.x, offset.y) },
                        onStylusDown = { latestOnStylusDown() },
                        onEraseStart = { pos ->
                            eraserCursorScreen.value = pos
                            latestOnEraseStart(cameraState.screenToWorld(pos.x, pos.y))
                        },
                        onEraseMove = { pos ->
                            eraserCursorScreen.value = pos
                            latestOnEraseMove(cameraState.screenToWorld(pos.x, pos.y))
                        },
                        onEraseEnd = {
                            eraserCursorScreen.value = null
                            latestOnEraseEnd()
                        },
                        onLassoDown = { pos ->
                            latestOnLassoDown(
                                cameraState.screenToWorld(pos.x, pos.y),
                                24f * density.density / cameraState.worldToScreenScale.coerceAtLeast(1e-4f),
                            )
                        },
                        onLassoMove = { pos ->
                            latestOnLassoMove(cameraState.screenToWorld(pos.x, pos.y))
                        },
                        onLassoUp = { latestOnLassoUp() },
                        onPanZoomStart = {
                            settleJob?.cancel()
                            settleJob = null
                            cameraState.beginGesture()
                        },
                        onPanZoom = { prevCentroid, newCentroid, zoomFactor ->
                            val vp = latestViewportSize
                            cameraState.applyFocalPanZoom(
                                prevCentroid = prevCentroid,
                                newCentroid = newCentroid,
                                zoomFactor = zoomFactor,
                                viewportWidth = vp.width.toFloat(),
                                viewportHeight = vp.height.toFloat(),
                                pageWidthUnits = latestPageW,
                                pageHeightUnits = latestPageH,
                            )
                        },
                        onPanZoomEnd = {
                            cameraState.endGesture()
                            val vp = latestViewportSize
                            val target = cameraState.computeSettleTarget(
                                viewportWidth = vp.width.toFloat(),
                                viewportHeight = vp.height.toFloat(),
                                pageWidthUnits = latestPageW,
                                pageHeightUnits = latestPageH,
                            )
                            if (target != null) {
                                settleJob?.cancel()
                                val start = Offset(cameraState.panX, cameraState.panY)
                                settleJob = settleScope.launch {
                                    val anim = Animatable(start, Offset.VectorConverter)
                                    anim.animateTo(
                                        targetValue = target,
                                        animationSpec = com.archnote.core.designsystem.ArchNoteMotion.zoomSettle(),
                                    ) {
                                        cameraState.setPanForAnimation(value.x, value.y)
                                    }
                                    cameraState.markSettled()
                                }
                            }
                        },
                        onSingleFingerTap = { latestOnSingleTap() },
                        onDoubleFingerTap = {
                            val vp = latestViewportSize
                            cameraState.toggleFitWidth(
                                viewportWidth = vp.width.toFloat(),
                                viewportHeight = vp.height.toFloat(),
                                pageWidthUnits = latestPageW,
                                pageHeightUnits = latestPageH,
                            )
                        },
                        onTwoFingerTapUndo = { latestOnUndo() },
                        onThreeFingerTapRedo = { latestOnRedo() },
                        onSnapPreview = { snapPreviewState.value = it },
                        onSnapHaptic = {
                            view.performHapticFeedback(
                                if (Build.VERSION.SDK_INT >= 34) {
                                    HapticFeedbackConstants.SEGMENT_TICK
                                } else {
                                    HapticFeedbackConstants.CLOCK_TICK
                                },
                            )
                        },
                        onSnapCommitHaptic = {
                            if (Build.VERSION.SDK_INT >= 30) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            }
                        },
                        onCancelWetStroke = {
                            cancelActiveWetStrokes(view)
                        },
                        onCommitSnappedShape = { snapped ->
                            snapPreviewState.value = null
                            val rev = latestRevision
                            val display = latestOnShapeSnapped(snapped)
                            if (display != null) {
                                pendingStrokes = pendingStrokes + PendingWetStroke(display, InkLayer.INK, rev)
                            }
                        },
                        isRulerVisible = { rulerState.value.visible },
                        getRulerState = { rulerState.value },
                        rulerEdgeCaptureWorld = {
                            20f * density.density / cameraState.worldToScreenScale.coerceAtLeast(1e-4f)
                        },
                        rulerTouchMarginWorld = {
                            16f * density.density / cameraState.worldToScreenScale.coerceAtLeast(1e-4f)
                        },
                        onRulerManipulateStart = { latestOnRulerManipulateStart() },
                        onRulerUpdate = { next -> latestOnRulerUpdate(next) },
                        onRulerLiveStroke = { live -> rulerLiveStrokeState.value = live },
                        onRulerStrokeCommit = { samples ->
                            val rev = latestRevision
                            val displayStroke = latestOnRulerStrokeFinished(samples)
                            if (displayStroke != null) {
                                pendingStrokes = pendingStrokes + PendingWetStroke(displayStroke, InkLayer.INK, rev)
                            }
                        },
                    )

                    awaitPointerEventScope {
                        while (true) {
                            // Poll the dwell timer even when the stylus is perfectly still (no pointer events).
                            val event = if (routerState.needsTick) {
                                withTimeoutOrNull(HOLD_TICK_MS) { awaitPointerEvent(PointerEventPass.Initial) }
                            } else {
                                awaitPointerEvent(PointerEventPass.Initial)
                            }
                            if (event == null) {
                                routerState.tick(System.currentTimeMillis(), callbacks)
                                continue
                            }
                            routerState.processInitialPass(
                                event = event,
                                nowMs = System.currentTimeMillis(),
                                callbacks = callbacks,
                            )
                        }
                    }
                },
        )
    }
}

@OptIn(ExperimentalCustomShapeWorkflowApi::class)
private fun cancelActiveWetStrokes(view: View) {
    when (view) {
        is InProgressShapesView<*, *, *> -> view.cancelUnfinishedShapes()
        is InProgressStrokesView -> view.cancelUnfinishedStrokes()
        is ViewGroup -> {
            for (i in 0 until view.childCount) {
                cancelActiveWetStrokes(view.getChildAt(i))
            }
        }
    }
}
