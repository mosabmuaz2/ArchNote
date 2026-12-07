package com.archnote.core.ink

import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter as AndroidColorMatrixColorFilter
import android.graphics.DashPathEffect as AndroidDashPathEffect
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF as AndroidRectF
import android.graphics.Typeface
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import com.archnote.core.model.LineStyle
import com.archnote.core.sketch.DashedStrokeGeometry
import com.archnote.core.sketch.ImageCrop
import com.archnote.core.sketch.ImageGeometry
import com.archnote.core.sketch.RecognizedShape
import com.archnote.core.sketch.RulerState
import com.archnote.core.sketch.ShapeGeometry
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteTypography
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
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
import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.ImmutableStrokeInputBatch
import androidx.ink.strokes.InProgressStroke
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.ink.PaperTemplateRenderer.drawPageAndTemplate
import com.archnote.core.ink.PaperTemplateRenderer.drawPdfMarginPattern
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LaserPointerMode
import com.archnote.core.model.PaperType
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.ShapeToolKind
import com.archnote.core.model.TemplateType
import com.archnote.core.sketch.AlignmentGuideLine
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.ShapeState
import com.archnote.core.sketch.ShapeToolEngine
import com.archnote.core.sketch.SketchGeometry
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow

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
    val zIndex: Long = 0L,
    val lineStyle: LineStyle = LineStyle.SOLID,
    val displayColorArgb: Int = 0,
    val strokeWidthUnits: Float = 0f,
    val dashPolyline: ImmutableList<Point2D>? = null,
)

@Immutable
data class RenderImageItem(
    val id: String,
    val zIndex: Long,
    val mediaSha256: String,
    val filePath: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val crop: ImageCrop,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

@Immutable
data class RenderStampLabel(
    val stampId: String,
    val text: String,
    val worldX: Float,
    val worldY: Float,
    val rotationDeg: Float,
    val fontSizeUnits: Float,
    val colorArgb: Int,
    val isInteractiveLabel: Boolean = false,
)

enum class HandleVisualKind {
    ENDPOINT,
    PARAMETRIC,
    CORNER,
}

@Immutable
data class RenderHandleItem(
    val positionWorld: Point2D,
    val kind: HandleVisualKind,
)

@Immutable
data class RenderMathAnswerAnimation(
    val id: String,
    val orderedStrokeIds: ImmutableList<String>,
    val bounds: Rect2D? = null,
)

@Immutable
data class RenderMathAnswerPreview(
    val id: String,
    val displayStrokes: ImmutableList<Stroke>,
    val strokeBounds: ImmutableList<Rect2D>,
    val unionBoundsWorld: Rect2D,
)

@Immutable
data class RenderShapeFillItem(
    val id: String,
    val zIndex: Long,
    val polygon: ImmutableList<Point2D>,
    val fillDisplayArgb: Int,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

@Immutable
data class VerticalPageRenderData(
    val pageId: String,
    val pageIndex: Int,
    val strokes: ImmutableList<RenderStrokeItem> = kotlinx.collections.immutable.persistentListOf(),
    val shapeFills: ImmutableList<RenderShapeFillItem> = kotlinx.collections.immutable.persistentListOf(),
    val images: ImmutableList<RenderImageItem> = kotlinx.collections.immutable.persistentListOf(),
    val textBoxes: ImmutableList<RenderTextBoxItem> = kotlinx.collections.immutable.persistentListOf(),
    val stickyNotes: ImmutableList<RenderStickyNoteItem> = kotlinx.collections.immutable.persistentListOf(),
    val mathFormulaCards: ImmutableList<RenderMathFormulaCardItem> = kotlinx.collections.immutable.persistentListOf(),
    val stampLabels: ImmutableList<RenderStampLabel> = kotlinx.collections.immutable.persistentListOf(),
    val effectivePaper: PaperType = PaperType.WARM_IVORY,
    val template: TemplateType = TemplateType.GRID_5MM,
    val spacingMm: Float? = null,
    val pageWidthUnits: Float = com.archnote.core.model.WorldUnits.A4_WIDTH_UNITS,
    val pageHeightUnits: Float = com.archnote.core.model.WorldUnits.A4_HEIGHT_UNITS,
    val pdfAbsolutePath: String? = null,
    val pdfPageIndex: Int? = null,
    val pdfSlideWidthUnits: Float = com.archnote.core.model.WorldUnits.A4_WIDTH_UNITS,
    val pdfSlideHeightUnits: Float = com.archnote.core.model.WorldUnits.A4_HEIGHT_UNITS,
)

private data class PendingWetStroke(
    val stroke: Stroke,
    val layer: InkLayer,
    val submittedAtRevision: Long,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val lineStyle: LineStyle = LineStyle.SOLID,
    val displayColorArgb: Int = 0,
    val strokeWidthUnits: Float = 0f,
    val dashPolyline: List<Point2D>? = null,
) {
    companion object {
        fun fromStroke(
            stroke: Stroke,
            layer: InkLayer,
            submittedAtRevision: Long,
            lineStyle: LineStyle = LineStyle.SOLID,
            displayColorArgb: Int = 0,
            strokeWidthUnits: Float = 0f,
            dashPolyline: List<Point2D>? = null,
        ): PendingWetStroke {
            val box = stroke.shape.computeBoundingBox()
            return PendingWetStroke(
                stroke = stroke,
                layer = layer,
                submittedAtRevision = submittedAtRevision,
                minX = box?.xMin ?: 0f,
                minY = box?.yMin ?: 0f,
                maxX = box?.xMax ?: 0f,
                maxY = box?.yMax ?: 0f,
                lineStyle = lineStyle,
                displayColorArgb = displayColorArgb,
                strokeWidthUnits = strokeWidthUnits,
                dashPolyline = dashPolyline,
            )
        }
    }
}

private fun isPendingStrokeInCommitted(
    pending: PendingWetStroke,
    committed: List<RenderStrokeItem>,
): Boolean {
    val pCount = pending.stroke.inputs.size
    for (i in committed.indices) {
        val item = committed[i]
        if (item.displayStroke === pending.stroke) return true
        if (item.displayStroke.inputs.size == pCount &&
            kotlin.math.abs(item.minX - pending.minX) < 0.05f &&
            kotlin.math.abs(item.minY - pending.minY) < 0.05f &&
            kotlin.math.abs(item.maxX - pending.maxX) < 0.05f &&
            kotlin.math.abs(item.maxY - pending.maxY) < 0.05f
        ) {
            return true
        }
    }
    return false
}

private data class FinishedWetStroke(
    val pageId: String,
    val stroke: Stroke,
    val layer: InkLayer,
    val lineStyle: LineStyle,
    val displayColorArgb: Int,
    val strokeWidthUnits: Float,
    val dashPolyline: List<Point2D>?,
)

/**
 * Unified single-canvas wet stroke controller.
 *
 * Maps raw stylus `(sx, sy)` through the EXACT mathematical inverse (`screenToWorld`) of the
 * locked page's `PageViewportTransform`, feeds directly into an in-memory [InProgressStroke],
 * and invalidates the EXACT SAME `Canvas` draw scope via [drawTick] (zero recompositions,
 * zero dual-layer SurfaceView transform mismatch, zero jump/shrink on pen lift).
 */
private class SingleCanvasWetStrokeController {
    val inProgressStroke = InProgressStroke()
    private val scratchBatch = MutableStrokeInputBatch()

    var drawTick by mutableLongStateOf(0L)
        private set

    var hasActiveStroke: Boolean = false
        private set
    var activePageId: String? = null
        private set
    var activeTransform: PageViewportTransform? = null
        private set
    var activeLayer: InkLayer = InkLayer.INK
        private set
    var activeLineStyle: LineStyle = LineStyle.SOLID
        private set
    var activeColorArgb: Int = 0
        private set
    var activeWidthUnits: Float = 0f
        private set
    val dashPoints: ArrayList<Point2D> = ArrayList(128)
    var pointCount: Int = 0
        private set

    private var startUptimeMs: Long = 0L
    private var lastElapsedMs: Long = -1L
    private var lastWorldX: Float = Float.NaN
    private var lastWorldY: Float = Float.NaN
    private var strokeHasTilt: Boolean = false
    private var strokeHasOrientation: Boolean = false

    fun begin(
        pageId: String,
        transform: PageViewportTransform,
        brush: Brush,
        layer: InkLayer,
        lineStyle: LineStyle,
        colorArgb: Int,
        widthUnits: Float,
        screenPos: Offset,
        uptimeMs: Long,
        rawPressure: Float,
        rawTilt: Float,
        rawOrientation: Float,
    ) {
        inProgressStroke.clear()
        inProgressStroke.start(brush)
        activePageId = pageId
        activeTransform = transform
        activeLayer = layer
        activeLineStyle = lineStyle
        activeColorArgb = colorArgb
        activeWidthUnits = widthUnits
        dashPoints.clear()
        pointCount = 0
        startUptimeMs = uptimeMs
        lastElapsedMs = -1L
        lastWorldX = Float.NaN
        lastWorldY = Float.NaN

        val maxTilt = (Math.PI * 0.5).toFloat()
        val maxOrient = (Math.PI * 2.0).toFloat()
        strokeHasTilt = rawTilt.isFinite() && rawTilt in 0f..maxTilt
        strokeHasOrientation = rawOrientation.isFinite() && rawOrientation in -maxOrient..maxOrient

        val world = transform.screenToWorld(screenPos.x, screenPos.y)
        if (!world.x.isFinite() || !world.y.isFinite()) {
            inProgressStroke.clear()
            hasActiveStroke = false
            return
        }

        scratchBatch.clear()
        addSampleToBatch(
            worldX = world.x,
            worldY = world.y,
            rawElapsedMs = 0L,
            rawPressure = rawPressure,
            rawTilt = rawTilt,
            rawOrientation = rawOrientation,
        )
        runCatching {
            inProgressStroke.enqueueInputs(scratchBatch, ImmutableStrokeInputBatch.EMPTY)
            inProgressStroke.updateShape(0L)
        }
        hasActiveStroke = true
        drawTick++
    }

    fun move(
        change: androidx.compose.ui.input.pointer.PointerInputChange,
        motionEvent: MotionEvent?,
    ) {
        val tx = activeTransform ?: return
        if (!hasActiveStroke) return

        var tilt = Float.NaN
        var orient = Float.NaN
        if (motionEvent != null && motionEvent.pointerCount > 0) {
            val idx = motionEvent.findPointerIndex(change.id.value.toInt())
                .takeIf { it in 0 until motionEvent.pointerCount } ?: 0
            tilt = motionEvent.getAxisValue(MotionEvent.AXIS_TILT, idx)
            orient = motionEvent.getOrientation(idx)
        }

        scratchBatch.clear()
        var addedAny = false
        for (h in change.historical) {
            val hw = tx.screenToWorld(h.position.x, h.position.y)
            val rawElapsed = (h.uptimeMillis - startUptimeMs).coerceAtLeast(0L)
            if (addSampleToBatch(hw.x, hw.y, rawElapsed, change.pressure, tilt, orient)) {
                addedAny = true
            }
        }
        val w = tx.screenToWorld(change.position.x, change.position.y)
        val rawElapsed = (change.uptimeMillis - startUptimeMs).coerceAtLeast(0L)
        if (addSampleToBatch(w.x, w.y, rawElapsed, change.pressure, tilt, orient)) {
            addedAny = true
        }

        if (addedAny) {
            runCatching {
                inProgressStroke.enqueueInputs(scratchBatch, ImmutableStrokeInputBatch.EMPTY)
                inProgressStroke.updateShape(lastElapsedMs.coerceAtLeast(0L))
            }
            drawTick++
        }
    }

    fun finish(
        screenPos: Offset,
        uptimeMs: Long,
        rawPressure: Float,
        rawTilt: Float,
        rawOrientation: Float,
        isCancel: Boolean,
    ): FinishedWetStroke? {
        val tx = activeTransform
        val pId = activePageId
        if (!hasActiveStroke || tx == null || pId == null) {
            clear()
            return null
        }
        // NEVER discard a stroke on ACTION_CANCEL if >= 2 points were already drawn!
        if (isCancel && pointCount < 2) {
            clear()
            return null
        }

        if (!isCancel) {
            val w = tx.screenToWorld(screenPos.x, screenPos.y)
            val rawElapsed = (uptimeMs - startUptimeMs).coerceAtLeast(0L)
            scratchBatch.clear()
            if (addSampleToBatch(w.x, w.y, rawElapsed, rawPressure, rawTilt, rawOrientation)) {
                runCatching {
                    inProgressStroke.enqueueInputs(scratchBatch, ImmutableStrokeInputBatch.EMPTY)
                }
            }
        }

        val finalized = runCatching {
            inProgressStroke.finishInput()
            inProgressStroke.updateShape(lastElapsedMs.coerceAtLeast(0L))
            inProgressStroke.toImmutable()
        }.getOrNull()

        if (finalized == null) {
            clear()
            return null
        }

        return FinishedWetStroke(
            pageId = pId,
            stroke = finalized,
            layer = activeLayer,
            lineStyle = activeLineStyle,
            displayColorArgb = activeColorArgb,
            strokeWidthUnits = activeWidthUnits,
            dashPolyline = if (activeLineStyle == LineStyle.DASHED || activeLineStyle == LineStyle.DASH_DOT) {
                dashPoints.toList()
            } else {
                null
            },
        )
    }

    fun clear() {
        inProgressStroke.clear()
        hasActiveStroke = false
        activePageId = null
        activeTransform = null
        dashPoints.clear()
        pointCount = 0
        lastElapsedMs = -1L
        lastWorldX = Float.NaN
        lastWorldY = Float.NaN
        drawTick++
    }

    private fun addSampleToBatch(
        worldX: Float,
        worldY: Float,
        rawElapsedMs: Long,
        rawPressure: Float,
        rawTilt: Float,
        rawOrientation: Float,
    ): Boolean {
        if (!worldX.isFinite() || !worldY.isFinite()) return false
        val elapsed = if (lastElapsedMs < 0L) {
            rawElapsedMs.coerceAtLeast(0L)
        } else {
            val samePos = kotlin.math.abs(worldX - lastWorldX) < 1e-3f &&
                kotlin.math.abs(worldY - lastWorldY) < 1e-3f
            if (samePos && rawElapsedMs <= lastElapsedMs) return false
            if (rawElapsedMs < lastElapsedMs) lastElapsedMs else rawElapsedMs
        }
        if (lastElapsedMs >= 0L &&
            elapsed == lastElapsedMs &&
            kotlin.math.abs(worldX - lastWorldX) < 1e-3f &&
            kotlin.math.abs(worldY - lastWorldY) < 1e-3f
        ) {
            return false
        }

        val pressure = if (rawPressure.isFinite() && rawPressure >= 0f) {
            rawPressure.coerceIn(0f, 1f)
        } else {
            0.5f
        }
        val maxTilt = (Math.PI * 0.5).toFloat()
        val maxOrient = (Math.PI * 2.0).toFloat()
        val tilt = if (strokeHasTilt) {
            if (rawTilt.isFinite()) rawTilt.coerceIn(0f, maxTilt) else 0f
        } else {
            StrokeInput.NO_TILT
        }
        val orient = if (strokeHasOrientation) {
            if (rawOrientation.isFinite()) {
                val mod = rawOrientation % maxOrient
                if (mod < 0f) mod + maxOrient else mod
            } else {
                0f
            }
        } else {
            StrokeInput.NO_ORIENTATION
        }

        scratchBatch.add(
            type = InputToolType.STYLUS,
            x = worldX,
            y = worldY,
            elapsedTimeMillis = elapsed,
            strokeUnitLengthCm = 0.01f,
            pressure = pressure,
            tiltRadians = tilt,
            orientationRadians = orient,
        )
        lastElapsedMs = elapsed
        lastWorldX = worldX
        lastWorldY = worldY
        pointCount++
        if (activeLineStyle == LineStyle.DASHED || activeLineStyle == LineStyle.DASH_DOT) {
            dashPoints.add(Point2D(worldX, worldY))
        }
        return true
    }
}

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
    shapeFills: ImmutableList<RenderShapeFillItem> = kotlinx.collections.immutable.persistentListOf(),
    images: ImmutableList<RenderImageItem> = kotlinx.collections.immutable.persistentListOf(),
    textBoxes: ImmutableList<RenderTextBoxItem> = kotlinx.collections.immutable.persistentListOf(),
    stickyNotes: ImmutableList<RenderStickyNoteItem> = kotlinx.collections.immutable.persistentListOf(),
    mathFormulaCards: ImmutableList<RenderMathFormulaCardItem> = kotlinx.collections.immutable.persistentListOf(),
    alignmentGuidesWorld: ImmutableList<AlignmentGuideLine> = kotlinx.collections.immutable.persistentListOf(),
    editingTextBoxId: String? = null,
    editingStickyNoteId: String? = null,
    imageBitmapCache: ImageBitmapCache? = null,
    selectedStrokeIds: ImmutableSet<String>,
    selectionBoundsWorld: Rect2D?,
    lassoDragOffsetWorld: Point2D,
    activeLassoPolygonWorld: ImmutableList<Point2D>,
    shapeHandlesWorld: ImmutableList<Point2D>,
    handleItemsWorld: ImmutableList<RenderHandleItem> = kotlinx.collections.immutable.persistentListOf(),
    stampLabels: ImmutableList<RenderStampLabel> = kotlinx.collections.immutable.persistentListOf(),
    isSingleStampSelected: Boolean = false,
    isSingleImageSelected: Boolean = false,
    isSingleTextBoxSelected: Boolean = false,
    isSingleStickyNoteSelected: Boolean = false,
    rotationHandleWorld: Point2D? = null,
    transformBadgeText: String? = null,
    mathAnswerAnimation: RenderMathAnswerAnimation? = null,
    mathAnswerPreview: RenderMathAnswerPreview? = null,
    onAcceptMathPreview: () -> Unit = {},
    rulerState: State<RulerState>,
    activeStrokeColor: Color = Color(0xFF0E1014),
    activeLineStyle: LineStyle = LineStyle.SOLID,
    activeStrokeWidthUnits: Float = 3.5f,
    paperType: PaperType,
    templateType: TemplateType,
    templateSpacingMm: Float? = null,
    pageWidthUnits: Float,
    pageHeightUnits: Float,
    pageRotationDegrees: Int = 0,
    pdfAbsolutePath: String? = null,
    pdfPageIndex: Int? = null,
    pdfSlideWidthUnits: Float = pageWidthUnits,
    pdfSlideHeightUnits: Float = pageHeightUnits,
    pdfPageRenderer: PdfPageRenderer? = null,
    cameraState: CameraState,
    textureStore: AppTextureBitmapStore,
    currentWetBrush: Brush,
    isStylusInkingTool: Boolean,
    isHighlighterTool: Boolean,
    isEraserTool: Boolean,
    isLassoTool: Boolean,
    isTextTool: Boolean = false,
    isLaserTool: Boolean = false,
    laserPointerMode: LaserPointerMode = LaserPointerMode.DOT,
    isShapesTool: Boolean = false,
    shapeToolKind: ShapeToolKind = ShapeToolKind.FREEFORM,
    shapeFillEnabled: Boolean = false,
    snapToShapesEnabled: Boolean = true,
    holdToSnapEnabled: Boolean = true,
    existingShapesForSnap: List<ShapeState> = emptyList(),
    scrollingDirection: ScrollingDirection = ScrollingDirection.HORIZONTAL,
    verticalStackLayout: VerticalStackLayout? = null,
    verticalPageSnapshots: Map<String, VerticalPageRenderData> = emptyMap(),
    onVerticalViewportChanged: (IntRange, Int) -> Unit = { _, _ -> },
    onActivateVerticalPage: (Int) -> Unit = {},
    eraserRadiusUnits: Float,
    onStrokesFinished: (List<Stroke>) -> List<Stroke>?,
    onStrokesFinishedForPage: ((List<Stroke>, String) -> List<Stroke>?)? = null,
    onShapeSnapped: (RecognizedShape) -> Stroke?,
    onTextToolTap: (Point2D) -> Unit = {},
    onRulerManipulateStart: () -> Unit,
    onRulerUpdate: (RulerState) -> Unit,
    onRulerStrokeFinished: (List<ProjectedStrokeSample>) -> Stroke?,
    onInkOrEraseDown: () -> Unit = {},
    onStylusDown: () -> Unit,
    onStylusWritingStart: () -> Unit = {},
    isPointInChromeOverlay: (Offset) -> Boolean = { false },
    getExclusionRectsInCanvas: () -> List<Rect> = { emptyList() },
    onExternalMoveHandleDown: (Point2D) -> Unit = {},
    onExternalMoveHandleMove: (Point2D) -> Unit = {},
    onExternalMoveHandleUp: () -> Unit = {},
    onSelectStickyNoteForHeaderDrag: (String) -> Unit = {},
    onDoubleTapSelectedBody: () -> Unit = {},
    onExternalRotateHandleDown: (Point2D) -> Unit = {},
    onExternalRotateHandleMove: (Point2D) -> Unit = {},
    onExternalRotateHandleUp: () -> Unit = {},
    onParametricHandleDown: (Point2D, Float) -> Boolean = { _, _ -> false },
    onParametricHandleMove: (Point2D) -> Unit = {},
    onParametricHandleUp: () -> Unit = {},
    onDimensionLabelTapped: (String) -> Unit = {},
    onEraseStart: (Point2D) -> Unit,
    onEraseMove: (Point2D) -> Unit,
    onEraseEnd: () -> Unit,
    onLassoDown: (Point2D, Float) -> Unit,
    onLassoMove: (Point2D) -> Unit,
    onLassoUp: () -> Unit,
    onSingleFingerTap: () -> Unit,
    onSingleFingerTapAt: (Point2D) -> Boolean = { false },
    onTwoFingerTapUndo: () -> Unit,
    onThreeFingerTapRedo: () -> Unit,
    isMultiFingerTapUndoRedoEnabled: Boolean = true,
    allowPullToAddPage: Boolean = true,
    isReadOnlyMode: Boolean = false,
    twoFingerPanInEditMode: Boolean = false,
    isWritingLockActive: Boolean = false,
    allowTwoFingerPanInWritingLock: Boolean = false,
    reducedMotion: Boolean = false,
    holdToShapeDelayMs: Int = 400,
    palmCooldownMs: Int = 650,
    stylusHoverPreviewEnabled: Boolean = true,
    invertPdfInDarkMode: Boolean = true,
    pageIndex: Int = 0,
    pageCount: Int = 1,
    onSwipePreviousPage: () -> Unit = {},
    onSwipeNextPage: () -> Unit = {},
    onSwipeAddNewPage: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val archColors = LocalArchNoteColors.current
    val paperPalette = PaperPalettes.forPaper(paperType)
    val context = LocalContext.current
    val density = LocalDensity.current
    val cacheGen by textureStore.generation.collectAsStateWithLifecycle()
    val imageCacheGenState = imageBitmapCache?.generation?.collectAsStateWithLifecycle()
    val imageCacheGen = imageCacheGenState?.value ?: 0
    val pdfCacheGenState = pdfPageRenderer?.version?.collectAsStateWithLifecycle()
    val pdfCacheGen = pdfCacheGenState?.value ?: 0L
    val pdfBitmapPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
    }
    val pdfDarkInvertPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG).apply {
            colorFilter = AndroidColorMatrixColorFilter(
                AndroidColorMatrix(
                    floatArrayOf(
                        -0.88f, 0f, 0f, 0f, 240f,
                        0f, -0.88f, 0f, 0f, 242f,
                        0f, 0f, -0.88f, 0f, 245f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }
    }
    val pdfDestRect = remember { AndroidRectF() }

    LaunchedEffect(pdfAbsolutePath, pdfPageIndex, pdfPageRenderer) {
        if (!pdfAbsolutePath.isNullOrBlank() && pdfPageIndex != null && pdfPageRenderer != null) {
            pdfPageRenderer.requestBasePage(pdfAbsolutePath, pdfPageIndex)
        }
    }

    LaunchedEffect(images, verticalPageSnapshots, imageBitmapCache) {
        if (imageBitmapCache != null) {
            val pinnedKeys = HashSet<String>(images.size + verticalPageSnapshots.size * 2)
            for (img in images) {
                pinnedKeys.add(img.mediaSha256)
            }
            for (snap in verticalPageSnapshots.values) {
                for (img in snap.images) {
                    pinnedKeys.add(img.mediaSha256)
                }
            }
            imageBitmapCache.setPinnedKeys(pinnedKeys)
        }
    }

    LaunchedEffect(images, verticalPageSnapshots, imageCacheGen, imageBitmapCache) {
        if (imageBitmapCache != null) {
            for (img in images) {
                if (imageBitmapCache.getCached(img.mediaSha256) == null) {
                    imageBitmapCache.loadIfNeeded(img.mediaSha256, img.filePath, Dispatchers.IO)
                }
            }
            for (snap in verticalPageSnapshots.values) {
                for (img in snap.images) {
                    if (imageBitmapCache.getCached(img.mediaSha256) == null) {
                        imageBitmapCache.loadIfNeeded(img.mediaSha256, img.filePath, Dispatchers.IO)
                    }
                }
            }
        }
    }

    val renderer = remember(textureStore, cacheGen) {
        CanvasStrokeRenderer.create(textureStore)
    }

    // Synchronous optimistic commit buffer keyed by pageId (survives page switches in vertical mode;
    // entries are ONLY removed once committed strokes for that pageId contain the finished stroke).
    var optimisticStrokesByPage by remember { mutableStateOf<Map<String, List<PendingWetStroke>>>(emptyMap()) }
    val wetController = remember { SingleCanvasWetStrokeController() }
    val latestRevision by rememberUpdatedState(strokesRevision)

    fun addOptimisticStrokes(targetPageId: String, items: List<PendingWetStroke>) {
        if (items.isEmpty()) return
        val existing = optimisticStrokesByPage[targetPageId].orEmpty()
        optimisticStrokesByPage = optimisticStrokesByPage + (targetPageId to (existing + items))
    }

    SideEffect {
        if (optimisticStrokesByPage.isNotEmpty()) {
            var changed = false
            val next = LinkedHashMap<String, List<PendingWetStroke>>(optimisticStrokesByPage.size)
            for ((pId, pendingList) in optimisticStrokesByPage) {
                val committedList = if (pId == pageId) strokes else verticalPageSnapshots[pId]?.strokes
                val remaining = if (committedList != null) {
                    pendingList.filterNot { isPendingStrokeInCommitted(it, committedList) }
                } else {
                    pendingList
                }
                if (remaining.size != pendingList.size) changed = true
                if (remaining.isNotEmpty()) {
                    next[pId] = remaining
                } else if (pendingList.isNotEmpty()) {
                    changed = true
                }
            }
            if (changed) {
                optimisticStrokesByPage = next
            }
        }
    }

    // Hoisted draw-loop objects (ZERO allocations inside onDraw per compose-expert skill)
    val worldToScreenMatrix = remember { AndroidMatrix() }
    val selectedMoveMatrix = remember { AndroidMatrix() }
    val highlightLightPaint = remember { Paint().apply { blendMode = BlendMode.Multiply } }
    val highlightDarkPaint = remember { Paint().apply { blendMode = BlendMode.Screen } }
    val mathPreviewLayerPaint = remember { Paint().apply { alpha = 0.45f } }
    val mathGlowPaint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            style = AndroidPaint.Style.FILL
        }
    }
    val mathGlowRect = remember { android.graphics.RectF() }
    val mathDrawOnProgress = remember { Animatable(1f) }
    val mathGlowPulse = remember { Animatable(0f) }
    val activeMathAnimId = mathAnswerPreview?.id ?: mathAnswerAnimation?.id
    LaunchedEffect(activeMathAnimId, reducedMotion) {
        if (activeMathAnimId != null) {
            if (reducedMotion) {
                mathDrawOnProgress.snapTo(1f)
                mathGlowPulse.snapTo(0f)
            } else {
                mathDrawOnProgress.snapTo(0f)
                mathGlowPulse.snapTo(0f)
                launch {
                    mathDrawOnProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    mathGlowPulse.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    )
                    mathGlowPulse.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                    )
                }
            }
        } else {
            mathDrawOnProgress.snapTo(1f)
            mathGlowPulse.snapTo(0f)
        }
    }
    val lassoPath = remember { Path() }
    val selectionQuadPath = remember { Path() }
    val lassoDashEffect = remember(density) {
        PathEffect.dashPathEffect(floatArrayOf(6f * density.density, 4f * density.density), 0f)
    }
    val dashPath = remember { AndroidPath() }
    val dashPaint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            style = AndroidPaint.Style.STROKE
            strokeCap = AndroidPaint.Cap.ROUND
            strokeJoin = AndroidPaint.Join.ROUND
        }
    }
    val dashEffectCache = remember { HashMap<Long, AndroidDashPathEffect>() }
    val imageClipPath = remember { AndroidPath() }
    val imageDestRect = remember { AndroidRectF() }
    val imagePaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
    }
    val stampLabelPaint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            textAlign = AndroidPaint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
    }
    val stampLabelBgPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.FILL
        }
    }
    val stampLabelBgRect = remember { AndroidRectF() }
    val shapeFillPath = remember { AndroidPath() }
    val shapeFillPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.FILL
        }
    }
    val laserPointerState = remember { LaserPointerState() }
    val verticalPullAddProgress = remember { mutableStateOf(0f) }
    var verticalPullOverscrollPx = remember { mutableStateOf(0f) }

    // High-frequency eraser & stylus hover cursor states read ONLY in draw scope (never trigger recomposition)
    val eraserCursorScreen = remember { mutableStateOf<Offset?>(null) }
    val stylusHoverCursorScreen = remember { mutableStateOf<Offset?>(null) }
    val latestStylusHoverPreviewEnabled by rememberUpdatedState(stylusHoverPreviewEnabled)

    val xdpi = remember(context) { context.resources.displayMetrics.xdpi.takeIf { it > 0f } ?: 264f }
    // Hold-to-snap dwell radius: 1.2 mm movement threshold, user-configurable hold delay (350..800 ms)
    val routerState = remember(xdpi, density.density) {
        val radiusPx = (1.2f * xdpi / 25.4f).coerceIn(3f * density.density, 8f * density.density)
        InputRouterState(
            xdpi = xdpi,
            stylusGraceWindowMs = palmCooldownMs.toLong().coerceIn(300L, 2_000L),
            holdRadiusPx = radiusPx,
            holdMs = holdToShapeDelayMs.toLong().coerceIn(350L, 800L),
            density = density.density,
        )
    }
    LaunchedEffect(holdToShapeDelayMs) {
        routerState.updateHoldToShapeDelayMs(holdToShapeDelayMs.toLong())
    }
    LaunchedEffect(palmCooldownMs) {
        routerState.updatePalmCooldownMs(palmCooldownMs.toLong())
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
    val latestIsTextTool by rememberUpdatedState(isTextTool)
    val latestIsLaserTool by rememberUpdatedState(isLaserTool)
    val latestLaserMode by rememberUpdatedState(laserPointerMode)
    val latestIsShapesTool by rememberUpdatedState(isShapesTool)
    val latestShapeToolKind by rememberUpdatedState(shapeToolKind)
    val latestShapeFillEnabled by rememberUpdatedState(shapeFillEnabled)
    val latestSnapToShapesEnabled by rememberUpdatedState(snapToShapesEnabled)
    val latestHoldToSnapEnabled by rememberUpdatedState(holdToSnapEnabled)
    val latestExistingShapesForSnap by rememberUpdatedState(existingShapesForSnap)
    val latestScrollingDirection by rememberUpdatedState(scrollingDirection)
    val latestVerticalLayout by rememberUpdatedState(verticalStackLayout)
    val latestOnVerticalViewportChanged by rememberUpdatedState(onVerticalViewportChanged)
    val latestOnActivateVerticalPage by rememberUpdatedState(onActivateVerticalPage)
    val latestOnTextToolTap by rememberUpdatedState(onTextToolTap)
    val latestWetBrush by rememberUpdatedState(currentWetBrush)
    val latestOnFinished by rememberUpdatedState(onStrokesFinished)
    val latestOnFinishedForPage by rememberUpdatedState(onStrokesFinishedForPage)
    val latestOnInkOrEraseDown by rememberUpdatedState(onInkOrEraseDown)
    val latestOnStylusDown by rememberUpdatedState(onStylusDown)
    val latestOnStylusWritingStart by rememberUpdatedState(onStylusWritingStart)
    val latestOnEraseStart by rememberUpdatedState(onEraseStart)
    val latestOnEraseMove by rememberUpdatedState(onEraseMove)
    val latestOnEraseEnd by rememberUpdatedState(onEraseEnd)
    val latestOnLassoDown by rememberUpdatedState(onLassoDown)
    val latestOnLassoMove by rememberUpdatedState(onLassoMove)
    val latestOnLassoUp by rememberUpdatedState(onLassoUp)
    val latestOnSingleTap by rememberUpdatedState(onSingleFingerTap)
    val latestOnSingleTapAt by rememberUpdatedState(onSingleFingerTapAt)
    val latestOnUndo by rememberUpdatedState(onTwoFingerTapUndo)
    val latestOnRedo by rememberUpdatedState(onThreeFingerTapRedo)
    val latestMultiFingerUndoRedoEnabled by rememberUpdatedState(isMultiFingerTapUndoRedoEnabled)
    val latestAllowPullToAddPage by rememberUpdatedState(allowPullToAddPage)
    val latestIsReadOnlyMode by rememberUpdatedState(isReadOnlyMode)
    val latestTwoFingerPanInEditMode by rememberUpdatedState(twoFingerPanInEditMode)
    val latestIsWritingLockActive by rememberUpdatedState(isWritingLockActive)
    val latestAllowTwoFingerPanInWritingLock by rememberUpdatedState(allowTwoFingerPanInWritingLock)
    val latestPageId by rememberUpdatedState(pageId)
    val latestPageIndex by rememberUpdatedState(pageIndex)
    val latestPageCount by rememberUpdatedState(pageCount)
    val latestOnSwipePrev by rememberUpdatedState(onSwipePreviousPage)
    val latestOnSwipeNext by rememberUpdatedState(onSwipeNextPage)
    val latestOnSwipeAdd by rememberUpdatedState(onSwipeAddNewPage)
    val pageSwipeVisualState = remember { mutableStateOf(PageSwipeVisualState()) }
    val swipeSlideAnim = remember { Animatable(0f) }
    var swipeSlideJob by remember { mutableStateOf<Job?>(null) }
    val latestPageW by rememberUpdatedState(pageWidthUnits)
    val latestPageH by rememberUpdatedState(pageHeightUnits)
    val latestActiveLineStyle by rememberUpdatedState(activeLineStyle)
    val latestActiveStrokeColor by rememberUpdatedState(activeStrokeColor)
    val latestActiveStrokeWidth by rememberUpdatedState(activeStrokeWidthUnits)
    val latestIsPointInChromeOverlay by rememberUpdatedState(isPointInChromeOverlay)
    val latestGetExclusionRects by rememberUpdatedState(getExclusionRectsInCanvas)
    val latestSelectionBounds by rememberUpdatedState(selectionBoundsWorld)
    val latestSelectedIds by rememberUpdatedState(selectedStrokeIds)
    val latestIsSingleStampSelected by rememberUpdatedState(isSingleStampSelected)
    val latestIsSingleImageSelected by rememberUpdatedState(isSingleImageSelected)
    val latestIsSingleTextBoxSelected by rememberUpdatedState(isSingleTextBoxSelected)
    val latestIsSingleStickyNoteSelected by rememberUpdatedState(isSingleStickyNoteSelected)
    val latestStickyNotes by rememberUpdatedState(stickyNotes)
    val latestEditingStickyNoteId by rememberUpdatedState(editingStickyNoteId)
    val latestShapeHandles by rememberUpdatedState(shapeHandlesWorld)
    val latestHandleItems by rememberUpdatedState(handleItemsWorld)
    val latestStampLabels by rememberUpdatedState(stampLabels)
    val latestOnExternalMoveDown by rememberUpdatedState(onExternalMoveHandleDown)
    val latestOnExternalMoveMove by rememberUpdatedState(onExternalMoveHandleMove)
    val latestOnExternalMoveUp by rememberUpdatedState(onExternalMoveHandleUp)
    val latestOnSelectStickyNoteForHeaderDrag by rememberUpdatedState(onSelectStickyNoteForHeaderDrag)
    val latestOnDoubleTapSelectedBody by rememberUpdatedState(onDoubleTapSelectedBody)
    val latestOnExternalRotateDown by rememberUpdatedState(onExternalRotateHandleDown)
    val latestOnExternalRotateMove by rememberUpdatedState(onExternalRotateHandleMove)
    val latestOnExternalRotateUp by rememberUpdatedState(onExternalRotateHandleUp)
    val latestOnParametricDown by rememberUpdatedState(onParametricHandleDown)
    val latestOnParametricMove by rememberUpdatedState(onParametricHandleMove)
    val latestOnParametricUp by rememberUpdatedState(onParametricHandleUp)
    val latestOnDimensionLabelTapped by rememberUpdatedState(onDimensionLabelTapped)
    val latestMathPreview by rememberUpdatedState(mathAnswerPreview)
    val latestOnAcceptMathPreview by rememberUpdatedState(onAcceptMathPreview)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(archColors.desk),
    ) {
        val viewportWidthPx = constraints.maxWidth.toFloat()
        val viewportHeightPx = constraints.maxHeight.toFloat()
        val latestViewportSize by rememberUpdatedState(IntSize(constraints.maxWidth, constraints.maxHeight))
        val isVerticalMode = scrollingDirection == ScrollingDirection.VERTICAL && verticalStackLayout != null && verticalStackLayout.pageCount > 0

        // Active page's exact 1:1 PageViewportTransform (single source of truth in both Horizontal & Vertical modes)
        fun activePageTransform(): PageViewportTransform {
            val vLayout = latestVerticalLayout
            if (latestScrollingDirection == ScrollingDirection.VERTICAL && vLayout != null && vLayout.pageCount > 0) {
                vLayout.pageViewportTransformForPageId(
                    pageId = latestPageId,
                    panX = cameraState.panX,
                    panY = cameraState.panY,
                    pxPerUnit = cameraState.pxPerUnit,
                    zoom = cameraState.zoom,
                )?.let { return it }
                val idx = latestPageIndex.coerceIn(0, vLayout.pageCount - 1)
                vLayout.pageViewportTransform(idx, cameraState.panX, cameraState.panY, cameraState.pxPerUnit, cameraState.zoom)
                    ?.let { return it }
            }
            return cameraState.currentTransform(latestPageW, latestPageH)
        }

        // Report visible page range & dominant page index in Vertical mode for lazy loading & live HUD
        LaunchedEffect(isVerticalMode, verticalStackLayout, viewportHeightPx) {
            if (!isVerticalMode || verticalStackLayout == null || viewportHeightPx <= 0f) return@LaunchedEffect
            snapshotFlow {
                val scale = cameraState.worldToScreenScale
                val panY = cameraState.panY
                val range = verticalStackLayout.visiblePageRange(viewportHeightPx, scale, panY)
                val dominant = verticalStackLayout.dominantPageIndex(viewportHeightPx, scale, panY)
                range to dominant
            }
                .distinctUntilChanged()
                .collect { (range, dominant) ->
                    latestOnVerticalViewportChanged(range, dominant)
                }
        }

        LaunchedEffect(
            pdfAbsolutePath,
            pdfPageIndex,
            pdfPageRenderer,
            cameraState.settledVersion,
            cameraState.isGesturing,
            cameraState.isAnimating,
            pdfSlideWidthUnits,
            pdfSlideHeightUnits,
            viewportWidthPx,
            viewportHeightPx,
            isVerticalMode,
            pageIndex,
        ) {
            // Defer high-res zoom-tile rendering until scroll/fling velocity settles (~120 ms idle)
            // so vertical PDF scrolling stays locked at buttery 60/120 Hz frame rates.
            if (cameraState.isGesturing || cameraState.isAnimating) return@LaunchedEffect
            if (!pdfAbsolutePath.isNullOrBlank() &&
                pdfPageIndex != null &&
                pdfPageRenderer != null &&
                viewportWidthPx > 0f &&
                viewportHeightPx > 0f
            ) {
                delay(PDF_HIGH_DPI_TILE_SETTLE_DELAY_MS)
                val tx = activePageTransform()
                val scale = tx.scale
                val visLeft = (0f - tx.pageLeftPx) / scale
                val visTop = (0f - tx.pageTopPx) / scale
                val visRight = (viewportWidthPx - tx.pageLeftPx) / scale
                val visBottom = (viewportHeightPx - tx.pageTopPx) / scale
                pdfPageRenderer.requestHighDpiTile(
                    pdfPath = pdfAbsolutePath,
                    pageIndex = pdfPageIndex,
                    slideWidthUnits = pdfSlideWidthUnits,
                    slideHeightUnits = pdfSlideHeightUnits,
                    visWorldLeft = visLeft,
                    visWorldTop = visTop,
                    visWorldRight = visRight,
                    visWorldBottom = visBottom,
                    zoom = cameraState.zoom,
                    scalePxPerUnit = scale,
                )
            }
        }

        // Synchronously initialize centered page viewport bounds BEFORE first draw (zero flicker!)
        if (viewportWidthPx > 0f && viewportHeightPx > 0f) {
            if (isVerticalMode && verticalStackLayout != null) {
                cameraState.ensureInitializedForPage(
                    pageId = "vertical_${verticalStackLayout.frames.firstOrNull()?.pageId ?: pageId}",
                    viewportWidth = viewportWidthPx,
                    viewportHeight = viewportHeightPx,
                    pageWidthUnits = verticalStackLayout.maxWidthUnits,
                    pageHeightUnits = verticalStackLayout.totalHeightUnits,
                )
            } else {
                cameraState.ensureInitializedForPage(
                    pageId = pageId,
                    viewportWidth = viewportWidthPx,
                    viewportHeight = viewportHeightPx,
                    pageWidthUnits = pageWidthUnits,
                    pageHeightUnits = pageHeightUnits,
                )
            }
        }

        // Unified Single-Canvas Ink Pipeline: live wet ink AND committed dry ink render inside
        // the EXACT SAME Canvas using the EXACT SAME PageViewportTransform (zero jump/shrink!).
        // Layers 1..5: Paper, Template, Clipped Behind-Ink Highlighters, Clipped Dry + Wet Ink, Overlays
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val liveOffset = pageSwipeVisualState.value.offsetXPx
                    translationX = if (liveOffset != 0f) liveOffset else swipeSlideAnim.value
                },
        ) {
            // Read wet stroke tick in draw phase ONLY (zero recompositions during active drawing)
            @Suppress("UNUSED_VARIABLE")
            val wetDrawTick = wetController.drawTick
            val scale = cameraState.worldToScreenScale
            val panX = cameraState.panX
            val panY = cameraState.panY
            val activeTx = activePageTransform()
            val activePageLeftPx = activeTx.pageLeftPx
            val activePageTopPx = activeTx.pageTopPx

            // Helper to draw non-active visible pages in Continuous Vertical mode using each page's 1:1 transform
            if (isVerticalMode && verticalStackLayout != null) {
                @Suppress("UNUSED_VARIABLE")
                val pdfRevTickV = pdfPageRenderer?.revision ?: 0L
                @Suppress("UNUSED_VARIABLE")
                val imgRevTickV = imageBitmapCache?.revision ?: 0L
                val visRange = verticalStackLayout.visiblePageRange(size.height, scale, panY)
                val nativeCanvasV = drawContext.canvas.nativeCanvas
                for (vIdx in visRange) {
                    val vFrame = verticalStackLayout.frameAt(vIdx) ?: continue
                    if (vFrame.pageId == pageId) continue
                    val vTx = verticalStackLayout.pageViewportTransform(
                        vIdx,
                        panX,
                        panY,
                        cameraState.pxPerUnit,
                        cameraState.zoom,
                    ) ?: continue
                    val snap = verticalPageSnapshots[vFrame.pageId]
                    val vLeft = vTx.pageLeftPx
                    val vTop = vTx.pageTopPx
                    val vW = vTx.pageWidthUnits
                    val vH = vTx.pageHeightUnits
                    val vPaper = snap?.effectivePaper ?: paperType
                    val vPalette = PaperPalettes.forPaper(vPaper)
                    val vTemplate = snap?.template ?: templateType
                    val vPdfPath = snap?.pdfAbsolutePath ?: vFrame.pdfAbsolutePath
                    val vPdfIdx = snap?.pdfPageIndex ?: vFrame.pdfPageIndex
                    val isOnScreen = (vTop + vH * scale) >= -64f && vTop <= size.height + 64f
                    if (!isOnScreen) {
                        // Warm-cache nearby PDF pages (visibleFirst - 2 .. visibleLast + 2) off main thread with zero wasted draw calls
                        if (!vPdfPath.isNullOrBlank() && vPdfIdx != null && pdfPageRenderer != null &&
                            pdfPageRenderer.getCachedBaseBitmap(vPdfPath, vPdfIdx) == null
                        ) {
                            pdfPageRenderer.requestBasePage(vPdfPath, vPdfIdx)
                        }
                        continue
                    }

                    if (!vPdfPath.isNullOrBlank() && vPdfIdx != null && pdfPageRenderer != null) {
                        @Suppress("UNUSED_VARIABLE")
                        val pdfTickV = pdfCacheGen
                        val pxDensity = density.density
                        val fullWPx = vW * scale
                        val fullHPx = vH * scale
                        val vNormRot = ((vFrame.rotationDegrees % 360) + 360) % 360
                        val vQuarterTurn = vNormRot == 90 || vNormRot == 270
                        drawRoundRect(
                            color = vPalette.pageShadowColor,
                            topLeft = Offset(vLeft - 1f * pxDensity, vTop + 2f * pxDensity),
                            size = Size(fullWPx + 2f * pxDensity, fullHPx + 2f * pxDensity),
                            cornerRadius = CornerRadius(2f * pxDensity, 2f * pxDensity),
                        )
                        val rawSlideW = snap?.pdfSlideWidthUnits ?: vFrame.pdfSlideWidthUnits
                        val rawSlideH = snap?.pdfSlideHeightUnits ?: vFrame.pdfSlideHeightUnits
                        val drawSlideWUnits = if (vQuarterTurn) rawSlideH else rawSlideW
                        val drawSlideHUnits = if (vQuarterTurn) rawSlideW else rawSlideH
                        val slideWPx = rawSlideW * scale
                        val slideHPx = rawSlideH * scale
                        val drawSlideWPx = drawSlideWUnits * scale
                        val drawSlideHPx = drawSlideHUnits * scale
                        val vSlideBg = if (vPaper == PaperType.SMART_DARK) vPalette.background else Color.White
                        val vPdfPaint = if (vPaper == PaperType.SMART_DARK) pdfDarkInvertPaint else pdfBitmapPaint
                        drawRect(color = vSlideBg, topLeft = Offset(vLeft, vTop), size = Size(drawSlideWPx, drawSlideHPx))
                        val bmp = pdfPageRenderer.getCachedBaseBitmap(vPdfPath, vPdfIdx)
                        if (bmp != null) {
                            if (vNormRot != 0) {
                                nativeCanvasV.save()
                                val cx = vLeft + drawSlideWPx * 0.5f
                                val cy = vTop + drawSlideHPx * 0.5f
                                nativeCanvasV.translate(cx, cy)
                                nativeCanvasV.rotate(vNormRot.toFloat())
                                pdfDestRect.set(-slideWPx * 0.5f, -slideHPx * 0.5f, slideWPx * 0.5f, slideHPx * 0.5f)
                                nativeCanvasV.drawBitmap(bmp, null, pdfDestRect, vPdfPaint)
                                nativeCanvasV.restore()
                            } else {
                                pdfDestRect.set(vLeft, vTop, vLeft + drawSlideWPx, vTop + drawSlideHPx)
                                nativeCanvasV.drawBitmap(bmp, null, pdfDestRect, vPdfPaint)
                            }
                        } else {
                            pdfPageRenderer.requestBasePage(vPdfPath, vPdfIdx)
                        }
                        if (vNormRot == 0 && cameraState.zoom > PdfPageRenderer.HIGH_DPI_ZOOM_THRESHOLD) {
                            val tile = pdfPageRenderer.getActiveHighDpiTile(vPdfPath, vPdfIdx)
                            if (tile != null) {
                                pdfDestRect.set(
                                    vLeft + tile.worldLeft * scale,
                                    vTop + tile.worldTop * scale,
                                    vLeft + tile.worldRight * scale,
                                    vTop + tile.worldBottom * scale,
                                )
                                nativeCanvasV.drawBitmap(tile.bitmap, null, pdfDestRect, vPdfPaint)
                            }
                        }
                        drawPdfMarginPattern(
                            slideWidthUnits = drawSlideWUnits,
                            slideHeightUnits = drawSlideHUnits,
                            totalWidthUnits = vW,
                            totalHeightUnits = vH,
                            scale = scale,
                            panX = vLeft,
                            panY = vTop,
                            palette = vPalette,
                            template = vTemplate,
                            spacingMm = snap?.spacingMm ?: templateSpacingMm,
                        )
                    } else {
                        drawPageAndTemplate(
                            pageWidthUnits = vW,
                            pageHeightUnits = vH,
                            scale = scale,
                            panX = vLeft,
                            panY = vTop,
                            palette = vPalette,
                            template = vTemplate,
                            spacingMm = snap?.spacingMm ?: templateSpacingMm,
                        )
                    }

                    val vOptimistic = optimisticStrokesByPage[vFrame.pageId].orEmpty()
                    val vWetActive = wetController.hasActiveStroke &&
                        wetController.activePageId == vFrame.pageId &&
                        snapPreviewState.value == null
                    if (snap != null || vOptimistic.isNotEmpty() || vWetActive) {
                        val cL = vLeft.coerceIn(0f, size.width)
                        val cT = vTop.coerceIn(0f, size.height)
                        val cR = (vLeft + vW * scale).coerceIn(cL, size.width)
                        val cB = (vTop + vH * scale).coerceIn(cT, size.height)
                        if (cR > cL && cB > cT) {
                            vTx.populateWorldToScreenMatrix(worldToScreenMatrix)
                            val vHlPaint = if (vPaper == PaperType.SMART_DARK) highlightDarkPaint else highlightLightPaint
                            val vCommittedStrokes = snap?.strokes.orEmpty()
                            if (snap != null && snap.shapeFills.isNotEmpty()) {
                                nativeCanvasV.withSave {
                                    clipRect(cL, cT, cR, cB)
                                    concat(worldToScreenMatrix)
                                    snap.shapeFills.fastForEach { sf ->
                                        drawShapeFillNative(this, sf, shapeFillPath, shapeFillPaint)
                                    }
                                }
                            }
                            val vHasHl = vCommittedStrokes.any { it.layer == InkLayer.HIGHLIGHT } ||
                                vOptimistic.any { it.layer == InkLayer.HIGHLIGHT } ||
                                (vWetActive && wetController.activeLayer == InkLayer.HIGHLIGHT)
                            if (vHasHl) {
                                drawContext.canvas.withSaveLayer(Rect(cL, cT, cR, cB), vHlPaint) {
                                    nativeCanvasV.withSave {
                                        clipRect(cL, cT, cR, cB)
                                        concat(worldToScreenMatrix)
                                        vCommittedStrokes.fastForEach { item ->
                                            if (item.layer == InkLayer.HIGHLIGHT) {
                                                renderer.draw(this, item.displayStroke, worldToScreenMatrix)
                                            }
                                        }
                                        vOptimistic.fastForEach { pending ->
                                            if (pending.layer == InkLayer.HIGHLIGHT && !isPendingStrokeInCommitted(pending, vCommittedStrokes)) {
                                                renderer.draw(this, pending.stroke, worldToScreenMatrix)
                                            }
                                        }
                                        if (vWetActive && wetController.activeLayer == InkLayer.HIGHLIGHT) {
                                            renderer.draw(this, wetController.inProgressStroke, worldToScreenMatrix)
                                        }
                                    }
                                }
                            }
                            nativeCanvasV.withSave {
                                clipRect(cL, cT, cR, cB)
                                if (snap != null && snap.images.isNotEmpty() && imageBitmapCache != null) {
                                    snap.images.fastForEach { img ->
                                        val bmp = imageBitmapCache.getCached(img.mediaSha256)
                                        if (bmp != null) {
                                            drawPlacedImageNative(this, bmp, img, worldToScreenMatrix, imageClipPath, imageDestRect, imagePaint)
                                        } else {
                                            imageBitmapCache.requestReload(img.mediaSha256, img.filePath)
                                        }
                                    }
                                }
                                withSave {
                                    concat(worldToScreenMatrix)
                                    vCommittedStrokes.fastForEach { item ->
                                        if (item.layer == InkLayer.INK) {
                                            if ((item.lineStyle == LineStyle.DASHED || item.lineStyle == LineStyle.DASH_DOT) &&
                                                item.dashPolyline != null && item.dashPolyline.size >= 2
                                            ) {
                                                drawDashedPolylineNative(
                                                    this, item.dashPolyline, item.lineStyle, item.strokeWidthUnits,
                                                    item.displayColorArgb, dashPath, dashPaint, dashEffectCache,
                                                )
                                            } else {
                                                renderer.draw(this, item.displayStroke, worldToScreenMatrix)
                                            }
                                        }
                                    }
                                    vOptimistic.fastForEach { pending ->
                                        if (pending.layer == InkLayer.INK && !isPendingStrokeInCommitted(pending, vCommittedStrokes)) {
                                            if ((pending.lineStyle == LineStyle.DASHED || pending.lineStyle == LineStyle.DASH_DOT) &&
                                                pending.dashPolyline != null && pending.dashPolyline.size >= 2
                                            ) {
                                                drawDashedPolylineNative(
                                                    this, pending.dashPolyline, pending.lineStyle, pending.strokeWidthUnits,
                                                    pending.displayColorArgb, dashPath, dashPaint, dashEffectCache,
                                                )
                                            } else {
                                                renderer.draw(this, pending.stroke, worldToScreenMatrix)
                                            }
                                        }
                                    }
                                    if (vWetActive && wetController.activeLayer == InkLayer.INK) {
                                        if ((wetController.activeLineStyle == LineStyle.DASHED || wetController.activeLineStyle == LineStyle.DASH_DOT) &&
                                            wetController.dashPoints.size >= 2
                                        ) {
                                            drawDashedPolylineNative(
                                                this, wetController.dashPoints, wetController.activeLineStyle,
                                                wetController.activeWidthUnits, wetController.activeColorArgb,
                                                dashPath, dashPaint, dashEffectCache,
                                            )
                                        } else {
                                            renderer.draw(this, wetController.inProgressStroke, worldToScreenMatrix)
                                        }
                                    }
                                }
                                if (snap != null) {
                                    snap.stampLabels.fastForEach { label ->
                                        val scr = vTx.projectStampLabelScreen(
                                            worldX = label.worldX,
                                            worldY = label.worldY,
                                        )
                                        val textPx = (label.fontSizeUnits * scale).coerceIn(8f * density.density, 96f * density.density)
                                        stampLabelPaint.textSize = textPx
                                        stampLabelPaint.color = label.colorArgb
                                        withSave {
                                            translate(scr.x, scr.y)
                                            if (label.rotationDeg != 0f) rotate(label.rotationDeg)
                                            drawText(label.text, 0f, textPx * 0.15f, stampLabelPaint)
                                        }
                                    }
                                    snap.textBoxes.fastForEach { tb ->
                                        TextBoxCanvasRenderer.drawTextBoxNative(this, tb, worldToScreenMatrix)
                                    }
                                    snap.stickyNotes.fastForEach { note ->
                                        StickyNoteCanvasRenderer.drawStickyNoteNative(this, note, vPaper, worldToScreenMatrix)
                                    }
                                    snap.mathFormulaCards.fastForEach { card ->
                                        MathFormulaCardRenderer.drawCardNative(this, card, worldToScreenMatrix)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Layers 1 & 2: Active Page Paper + Crisp zoom-independent template (or Zoom-Adaptive PDF Slide + Expanded Margin)
            val isPdfPage = !pdfAbsolutePath.isNullOrBlank() && pdfPageIndex != null && pdfPageRenderer != null
            if (isPdfPage && pdfAbsolutePath != null && pdfPageIndex != null && pdfPageRenderer != null) {
                @Suppress("UNUSED_VARIABLE")
                val pdfTick = pdfCacheGen
                @Suppress("UNUSED_VARIABLE")
                val pdfRevTick = pdfPageRenderer.revision

                val fullWidthPx = pageWidthUnits * scale
                val fullHeightPx = pageHeightUnits * scale
                val pxDensity = density.density
                val cornerPx = 2f * pxDensity

                // Page edge shadow
                drawRoundRect(
                    color = paperPalette.pageShadowColor,
                    topLeft = Offset(activePageLeftPx - 1f * pxDensity, activePageTopPx + 2f * pxDensity),
                    size = Size(fullWidthPx + 2f * pxDensity, fullHeightPx + 2f * pxDensity),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
                val normRot = ((pageRotationDegrees % 360) + 360) % 360
                val isQuarterTurn = normRot == 90 || normRot == 270
                val drawSlideWUnits = if (isQuarterTurn) pdfSlideHeightUnits else pdfSlideWidthUnits
                val drawSlideHUnits = if (isQuarterTurn) pdfSlideWidthUnits else pdfSlideHeightUnits
                val slideWPx = pdfSlideWidthUnits * scale
                val slideHPx = pdfSlideHeightUnits * scale
                val drawSlideWPx = drawSlideWUnits * scale
                val drawSlideHPx = drawSlideHUnits * scale
                val activeSlideBg = if (paperType == PaperType.SMART_DARK && invertPdfInDarkMode) paperPalette.background else Color.White
                val activePdfPaint = if (paperType == PaperType.SMART_DARK && invertPdfInDarkMode) pdfDarkInvertPaint else pdfBitmapPaint
                drawRect(
                    color = activeSlideBg,
                    topLeft = Offset(activePageLeftPx, activePageTopPx),
                    size = Size(drawSlideWPx, drawSlideHPx),
                )

                val nativePdfCanvas = drawContext.canvas.nativeCanvas
                val baseBmp = pdfPageRenderer.getCachedBaseBitmap(pdfAbsolutePath, pdfPageIndex)
                if (baseBmp != null) {
                    if (normRot != 0) {
                        nativePdfCanvas.save()
                        val cx = activePageLeftPx + drawSlideWPx * 0.5f
                        val cy = activePageTopPx + drawSlideHPx * 0.5f
                        nativePdfCanvas.translate(cx, cy)
                        nativePdfCanvas.rotate(normRot.toFloat())
                        pdfDestRect.set(-slideWPx * 0.5f, -slideHPx * 0.5f, slideWPx * 0.5f, slideHPx * 0.5f)
                        nativePdfCanvas.drawBitmap(baseBmp, null, pdfDestRect, activePdfPaint)
                        nativePdfCanvas.restore()
                    } else {
                        pdfDestRect.set(activePageLeftPx, activePageTopPx, activePageLeftPx + drawSlideWPx, activePageTopPx + drawSlideHPx)
                        nativePdfCanvas.drawBitmap(baseBmp, null, pdfDestRect, activePdfPaint)
                    }
                } else {
                    pdfPageRenderer.requestBasePage(pdfAbsolutePath, pdfPageIndex)
                }

                // Zero-blur high-DPI viewport tile overlay when zoomed past 1.35x (unrotated fast path)
                if (normRot == 0 && cameraState.zoom > PdfPageRenderer.HIGH_DPI_ZOOM_THRESHOLD) {
                    val tile = pdfPageRenderer.getActiveHighDpiTile(pdfAbsolutePath, pdfPageIndex)
                    if (tile != null) {
                        pdfDestRect.set(
                            activePageLeftPx + tile.worldLeft * scale,
                            activePageTopPx + tile.worldTop * scale,
                            activePageLeftPx + tile.worldRight * scale,
                            activePageTopPx + tile.worldBottom * scale,
                        )
                        nativePdfCanvas.drawBitmap(tile.bitmap, null, pdfDestRect, activePdfPaint)
                    }
                }

                // Expanded writing margin (Right +50% or Bottom +50%) with Plain / 5mm Grid / Ruled pattern
                drawPdfMarginPattern(
                    slideWidthUnits = drawSlideWUnits,
                    slideHeightUnits = drawSlideHUnits,
                    totalWidthUnits = pageWidthUnits,
                    totalHeightUnits = pageHeightUnits,
                    scale = scale,
                    panX = activePageLeftPx,
                    panY = activePageTopPx,
                    palette = paperPalette,
                    template = templateType,
                    spacingMm = templateSpacingMm,
                )
            } else {
                drawPageAndTemplate(
                    pageWidthUnits = pageWidthUnits,
                    pageHeightUnits = pageHeightUnits,
                    scale = scale,
                    panX = activePageLeftPx,
                    panY = activePageTopPx,
                    palette = paperPalette,
                    template = templateType,
                    spacingMm = templateSpacingMm,
                )
            }

            // Exact screen-space page bounds for strict paper clipping (ink never bleeds onto desk)
            val pageLeftPx = activePageLeftPx
            val pageTopPx = activePageTopPx
            val pageRightPx = activePageLeftPx + pageWidthUnits * scale
            val pageBottomPx = activePageTopPx + pageHeightUnits * scale
            val clipLeft = pageLeftPx.coerceIn(0f, size.width)
            val clipTop = pageTopPx.coerceIn(0f, size.height)
            val clipRight = pageRightPx.coerceIn(clipLeft, size.width)
            val clipBottom = pageBottomPx.coerceIn(clipTop, size.height)

            // Viewport bounds in world space for fast culling
            val cullMinX = (0f - activePageLeftPx) / scale - 100f
            val cullMinY = (0f - activePageTopPx) / scale - 100f
            val cullMaxX = (size.width - activePageLeftPx) / scale + 100f
            val cullMaxY = (size.height - activePageTopPx) / scale + 100f

            activeTx.populateWorldToScreenMatrix(worldToScreenMatrix)
            val hasDragOffset = lassoDragOffsetWorld.x != 0f || lassoDragOffsetWorld.y != 0f
            if (hasDragOffset) {
                activeTx.populateSelectedMoveMatrix(
                    out = selectedMoveMatrix,
                    dxWorld = lassoDragOffsetWorld.x,
                    dyWorld = lassoDragOffsetWorld.y,
                )
            }

            val nativeCanvas = drawContext.canvas.nativeCanvas
            val highlightPaint = if (paperType == PaperType.SMART_DARK) highlightDarkPaint else highlightLightPaint

            if (clipRight > clipLeft && clipBottom > clipTop) {
                // Touch imageCacheGen + Compose revision in draw scope so Canvas invalidates immediately when async decode completes
                @Suppress("UNUSED_VARIABLE")
                val cacheTick = imageCacheGen
                @Suppress("UNUSED_VARIABLE")
                val imgRevTick = imageBitmapCache?.revision ?: 0L
                val minHighlightOrInkZ = strokes.minOfOrNull { it.zIndex } ?: Long.MAX_VALUE

                // Layer 2b: Background Images (zIndex <= minStrokeZ — behind highlighters & ink)
                if (images.isNotEmpty() && imageBitmapCache != null) {
                    nativeCanvas.withSave {
                        clipRect(clipLeft, clipTop, clipRight, clipBottom)
                        images.fastForEach { img ->
                            if (img.zIndex < minHighlightOrInkZ) {
                                val isSel = img.id in selectedStrokeIds
                                val dx = if (isSel) lassoDragOffsetWorld.x else 0f
                                val dy = if (isSel) lassoDragOffsetWorld.y else 0f
                                if (isSel || (img.maxX >= cullMinX && img.minX <= cullMaxX && img.maxY >= cullMinY && img.minY <= cullMaxY)) {
                                    val bmp = imageBitmapCache.getCached(img.mediaSha256)
                                    if (bmp != null) {
                                        drawPlacedImageNative(
                                            nativeCanvas = this,
                                            bitmap = bmp,
                                            img = img,
                                            mat = if (isSel && hasDragOffset) selectedMoveMatrix else worldToScreenMatrix,
                                            clipPath = imageClipPath,
                                            destRect = imageDestRect,
                                            paint = imagePaint,
                                        )
                                    } else {
                                        imageBitmapCache.requestReload(img.mediaSha256, img.filePath)
                                    }
                                }
                            }
                        }
                    }
                }

                // Layer 2c: Optional Semi-Transparent Shape Fills (18% alpha, Smart Dark Paper aware)
                if (shapeFills.isNotEmpty()) {
                    nativeCanvas.withSave {
                        clipRect(clipLeft, clipTop, clipRight, clipBottom)
                        shapeFills.fastForEach { sf ->
                            val isSel = sf.id in selectedStrokeIds
                            if (isSel || (sf.maxX >= cullMinX && sf.minX <= cullMaxX && sf.maxY >= cullMinY && sf.minY <= cullMaxY)) {
                                withSave {
                                    concat(if (isSel && hasDragOffset) selectedMoveMatrix else worldToScreenMatrix)
                                    drawShapeFillNative(this, sf, shapeFillPath, shapeFillPaint)
                                }
                            }
                        }
                    }
                }

                // Layer 3: Behind-ink Smart Highlighters composited in one saveLayer, clipped strictly to paper bounds
                val activeOptimistic = optimisticStrokesByPage[pageId].orEmpty()
                val activeWetOnPage = wetController.hasActiveStroke &&
                    wetController.activePageId == pageId &&
                    snapPreviewState.value == null
                val hasHighlights = strokes.any { it.layer == InkLayer.HIGHLIGHT } ||
                    activeOptimistic.any { it.layer == InkLayer.HIGHLIGHT } ||
                    (activeWetOnPage && wetController.activeLayer == InkLayer.HIGHLIGHT)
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
                                activeOptimistic.fastForEach { pending ->
                                    if (pending.layer == InkLayer.HIGHLIGHT && !isPendingStrokeInCommitted(pending, strokes)) {
                                        renderer.draw(
                                            canvas = this,
                                            stroke = pending.stroke,
                                            strokeToScreenTransform = worldToScreenMatrix,
                                        )
                                    }
                                }
                                if (activeWetOnPage && wetController.activeLayer == InkLayer.HIGHLIGHT) {
                                    renderer.draw(this, wetController.inProgressStroke, worldToScreenMatrix)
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
                                activeOptimistic.fastForEach { pending ->
                                    if (pending.layer == InkLayer.HIGHLIGHT && !isPendingStrokeInCommitted(pending, strokes)) {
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
                                if (activeWetOnPage && wetController.activeLayer == InkLayer.HIGHLIGHT) {
                                    withSave {
                                        concat(worldToScreenMatrix)
                                        renderer.draw(this, wetController.inProgressStroke, worldToScreenMatrix)
                                    }
                                }
                            }
                        }
                    }
                }

                // Layer 4: Standard Dry Ink + Foreground Images (interleaved by zIndex, clipped strictly to paper bounds)
                nativeCanvas.withSave {
                    clipRect(clipLeft, clipTop, clipRight, clipBottom)
                    val fgImages = if (images.isNotEmpty() && imageBitmapCache != null) {
                        images.filter { it.zIndex >= minHighlightOrInkZ }
                    } else {
                        emptyList()
                    }
                    var fgIdx = 0

                    fun flushForegroundImagesUpTo(targetZ: Long) {
                        while (fgIdx < fgImages.size && fgImages[fgIdx].zIndex <= targetZ) {
                            val img = fgImages[fgIdx++]
                            val isSel = img.id in selectedStrokeIds
                            if (isSel || (img.maxX >= cullMinX && img.minX <= cullMaxX && img.maxY >= cullMinY && img.minY <= cullMaxY)) {
                                val bmp = imageBitmapCache?.getCached(img.mediaSha256)
                                if (bmp != null) {
                                    drawPlacedImageNative(
                                        nativeCanvas = this,
                                        bitmap = bmp,
                                        img = img,
                                        mat = if (isSel && hasDragOffset) selectedMoveMatrix else worldToScreenMatrix,
                                        clipPath = imageClipPath,
                                        destRect = imageDestRect,
                                        paint = imagePaint,
                                    )
                                } else {
                                    imageBitmapCache?.requestReload(img.mediaSha256, img.filePath)
                                }
                            }
                        }
                    }

                    val mathAnimProgress = mathDrawOnProgress.value
                    val mathGlowAlpha = mathGlowPulse.value
                    val activeMathAnim = mathAnswerAnimation
                    if (!hasDragOffset && fgImages.isEmpty()) {
                        withSave {
                            concat(worldToScreenMatrix)
                            // Soft teal/gold highlight pulse behind newly solved offline Math Notes answer
                            val glowBounds = activeMathAnim?.bounds
                            if (glowBounds != null && mathGlowAlpha > 0.005f) {
                                val padX = 24f
                                val padY = 16f
                                mathGlowRect.set(
                                    glowBounds.left - padX,
                                    glowBounds.top - padY,
                                    glowBounds.right + padX,
                                    glowBounds.bottom + padY,
                                )
                                val peakAlpha = if (paperType == PaperType.SMART_DARK) 0.24f else 0.18f
                                val baseGlowColor = if (mathAnimProgress < 0.55f) {
                                    0x0014B8A6 // Soft engineering teal bloom
                                } else {
                                    0x00F59E0B // Warm gold settle shimmer
                                }
                                val a = ((mathGlowAlpha * peakAlpha).coerceIn(0f, 1f) * 255f).toInt()
                                mathGlowPaint.color = (a shl 24) or baseGlowColor
                                drawRoundRect(mathGlowRect, 22f, 22f, mathGlowPaint)
                            }
                            strokes.fastForEach { item ->
                                if (item.layer == InkLayer.INK &&
                                    item.maxX >= cullMinX && item.minX <= cullMaxX &&
                                    item.maxY >= cullMinY && item.minY <= cullMaxY
                                ) {
                                    val animIdx = if (activeMathAnim != null && mathAnimProgress < 0.999f) {
                                        activeMathAnim.orderedStrokeIds.indexOf(item.id)
                                    } else {
                                        -1
                                    }
                                    if (animIdx >= 0) {
                                        val count = activeMathAnim!!.orderedStrokeIds.size.coerceAtLeast(1)
                                        val local = ((mathAnimProgress * count) - animIdx).coerceIn(0f, 1f)
                                        if (local > 0.001f) {
                                            val fadeAlpha = (mathAnimProgress * 255f).toInt().coerceIn(28, 255)
                                            val pad = (item.strokeWidthUnits * 1.5f).coerceAtLeast(8f)
                                            val saveLayerId = saveLayerAlpha(
                                                item.minX - pad,
                                                item.minY - pad,
                                                item.maxX + pad,
                                                item.maxY + pad,
                                                fadeAlpha,
                                            )
                                            if (local < 0.999f) {
                                                val w = (item.maxX - item.minX).coerceAtLeast(1f)
                                                val h = (item.maxY - item.minY).coerceAtLeast(1f)
                                                if (h > w * 1.8f) {
                                                    clipRect(
                                                        item.minX - pad,
                                                        item.minY - pad,
                                                        item.maxX + pad,
                                                        item.minY + h * local + pad,
                                                    )
                                                } else {
                                                    clipRect(
                                                        item.minX - pad,
                                                        item.minY - pad,
                                                        item.minX + w * local + pad,
                                                        item.maxY + pad,
                                                    )
                                                }
                                            }
                                            renderer.draw(
                                                canvas = this,
                                                stroke = item.displayStroke,
                                                strokeToScreenTransform = worldToScreenMatrix,
                                            )
                                            restoreToCount(saveLayerId)
                                        }
                                    } else if ((item.lineStyle == LineStyle.DASHED || item.lineStyle == LineStyle.DASH_DOT) &&
                                        item.dashPolyline != null && item.dashPolyline.size >= 2
                                    ) {
                                        drawDashedPolylineNative(
                                            nativeCanvas = this,
                                            pts = item.dashPolyline,
                                            lineStyle = item.lineStyle,
                                            strokeWidthUnits = item.strokeWidthUnits,
                                            colorArgb = item.displayColorArgb,
                                            dashPath = dashPath,
                                            dashPaint = dashPaint,
                                            cache = dashEffectCache,
                                        )
                                    } else {
                                        renderer.draw(
                                            canvas = this,
                                            stroke = item.displayStroke,
                                            strokeToScreenTransform = worldToScreenMatrix,
                                        )
                                    }
                                }
                            }
                            activeOptimistic.fastForEach { pending ->
                                if (pending.layer == InkLayer.INK && !isPendingStrokeInCommitted(pending, strokes)) {
                                    if ((pending.lineStyle == LineStyle.DASHED || pending.lineStyle == LineStyle.DASH_DOT) &&
                                        pending.dashPolyline != null && pending.dashPolyline.size >= 2
                                    ) {
                                        drawDashedPolylineNative(
                                            nativeCanvas = this,
                                            pts = pending.dashPolyline,
                                            lineStyle = pending.lineStyle,
                                            strokeWidthUnits = pending.strokeWidthUnits,
                                            colorArgb = pending.displayColorArgb,
                                            dashPath = dashPath,
                                            dashPaint = dashPaint,
                                            cache = dashEffectCache,
                                        )
                                    } else {
                                        renderer.draw(
                                            canvas = this,
                                            stroke = pending.stroke,
                                            strokeToScreenTransform = worldToScreenMatrix,
                                        )
                                    }
                                }
                            }
                            if (activeWetOnPage && wetController.activeLayer == InkLayer.INK) {
                                if ((wetController.activeLineStyle == LineStyle.DASHED || wetController.activeLineStyle == LineStyle.DASH_DOT) &&
                                    wetController.dashPoints.size >= 2
                                ) {
                                    drawDashedPolylineNative(
                                        nativeCanvas = this,
                                        pts = wetController.dashPoints,
                                        lineStyle = wetController.activeLineStyle,
                                        strokeWidthUnits = wetController.activeWidthUnits,
                                        colorArgb = wetController.activeColorArgb,
                                        dashPath = dashPath,
                                        dashPaint = dashPaint,
                                        cache = dashEffectCache,
                                    )
                                } else {
                                    renderer.draw(this, wetController.inProgressStroke, worldToScreenMatrix)
                                }
                            }
                        }
                    } else {
                        strokes.fastForEach { item ->
                            if (item.layer == InkLayer.INK) {
                                flushForegroundImagesUpTo(item.zIndex)
                                val isSelected = item.id in selectedStrokeIds
                                val mat = if (isSelected && hasDragOffset) selectedMoveMatrix else worldToScreenMatrix
                                val visible = isSelected ||
                                    (item.maxX >= cullMinX && item.minX <= cullMaxX &&
                                        item.maxY >= cullMinY && item.minY <= cullMaxY)
                                if (visible) {
                                    withSave {
                                        concat(mat)
                                        if ((item.lineStyle == LineStyle.DASHED || item.lineStyle == LineStyle.DASH_DOT) &&
                                            item.dashPolyline != null && item.dashPolyline.size >= 2
                                        ) {
                                            drawDashedPolylineNative(
                                                nativeCanvas = this,
                                                pts = item.dashPolyline,
                                                lineStyle = item.lineStyle,
                                                strokeWidthUnits = item.strokeWidthUnits,
                                                colorArgb = item.displayColorArgb,
                                                dashPath = dashPath,
                                                dashPaint = dashPaint,
                                                cache = dashEffectCache,
                                            )
                                        } else {
                                            renderer.draw(
                                                canvas = this,
                                                stroke = item.displayStroke,
                                                strokeToScreenTransform = mat,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        flushForegroundImagesUpTo(Long.MAX_VALUE)
                        activeOptimistic.fastForEach { pending ->
                            if (pending.layer == InkLayer.INK && !isPendingStrokeInCommitted(pending, strokes)) {
                                withSave {
                                    concat(worldToScreenMatrix)
                                    if ((pending.lineStyle == LineStyle.DASHED || pending.lineStyle == LineStyle.DASH_DOT) &&
                                        pending.dashPolyline != null && pending.dashPolyline.size >= 2
                                    ) {
                                        drawDashedPolylineNative(
                                            nativeCanvas = this,
                                            pts = pending.dashPolyline,
                                            lineStyle = pending.lineStyle,
                                            strokeWidthUnits = pending.strokeWidthUnits,
                                            colorArgb = pending.displayColorArgb,
                                            dashPath = dashPath,
                                            dashPaint = dashPaint,
                                            cache = dashEffectCache,
                                        )
                                    } else {
                                        renderer.draw(
                                            canvas = this,
                                            stroke = pending.stroke,
                                            strokeToScreenTransform = worldToScreenMatrix,
                                        )
                                    }
                                }
                            }
                        }
                        if (activeWetOnPage && wetController.activeLayer == InkLayer.INK) {
                            withSave {
                                concat(worldToScreenMatrix)
                                if ((wetController.activeLineStyle == LineStyle.DASHED || wetController.activeLineStyle == LineStyle.DASH_DOT) &&
                                    wetController.dashPoints.size >= 2
                                ) {
                                    drawDashedPolylineNative(
                                        nativeCanvas = this,
                                        pts = wetController.dashPoints,
                                        lineStyle = wetController.activeLineStyle,
                                        strokeWidthUnits = wetController.activeWidthUnits,
                                        colorArgb = wetController.activeColorArgb,
                                        dashPath = dashPath,
                                        dashPaint = dashPaint,
                                        cache = dashEffectCache,
                                    )
                                } else {
                                    renderer.draw(this, wetController.inProgressStroke, worldToScreenMatrix)
                                }
                            }
                        }
                    }

                    // Layer 4a: Inline handwritten math preview (Suggest Preview mode: ~45% alpha + 280ms draw-on)
                    val preview = mathAnswerPreview
                    if (preview != null && preview.displayStrokes.isNotEmpty()) {
                        val pageLayerRect = Rect(clipLeft, clipTop, clipRight, clipBottom)
                        drawContext.canvas.withSaveLayer(pageLayerRect, mathPreviewLayerPaint) {
                            nativeCanvas.withSave {
                                clipRect(clipLeft, clipTop, clipRight, clipBottom)
                                concat(worldToScreenMatrix)
                                val count = preview.displayStrokes.size.coerceAtLeast(1)
                                for (idx in preview.displayStrokes.indices) {
                                    val local = if (mathAnimProgress < 0.999f) {
                                        ((mathAnimProgress * count) - idx).coerceIn(0f, 1f)
                                    } else {
                                        1f
                                    }
                                    if (local <= 0.001f) continue
                                    val stroke = preview.displayStrokes[idx]
                                    val b = preview.strokeBounds.getOrNull(idx)
                                    if (local < 0.999f && b != null) {
                                        withSave {
                                            val pad = 12f
                                            val w = b.width.coerceAtLeast(1f)
                                            val h = b.height.coerceAtLeast(1f)
                                            if (h > w * 1.8f) {
                                                clipRect(b.left - pad, b.top - pad, b.right + pad, b.top + h * local + pad)
                                            } else {
                                                clipRect(b.left - pad, b.top - pad, b.left + w * local + pad, b.bottom + pad)
                                            }
                                            renderer.draw(
                                                canvas = this,
                                                stroke = stroke,
                                                strokeToScreenTransform = worldToScreenMatrix,
                                            )
                                        }
                                    } else {
                                        renderer.draw(
                                            canvas = this,
                                            stroke = stroke,
                                            strokeToScreenTransform = worldToScreenMatrix,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Layer 4b: Engineering stamp parametric labels (Maßlinie measurement, X-Y axis labels/ticks)
                    // Drawn on untransformed screen-space nativeCanvas using single-projection worldToScreen!
                    if (stampLabels.isNotEmpty()) {
                        stampLabelBgPaint.color = archColors.primaryContainer.copy(alpha = 0.85f).toArgb()
                        stampLabels.fastForEach { label ->
                            val isSelectedStamp = label.stampId in selectedStrokeIds
                            val dragX = if (isSelectedStamp) lassoDragOffsetWorld.x else 0f
                            val dragY = if (isSelectedStamp) lassoDragOffsetWorld.y else 0f
                            val lx = label.worldX + dragX
                            val ly = label.worldY + dragY
                            if (lx in cullMinX..cullMaxX && ly in cullMinY..cullMaxY) {
                                val scr = activeTx.projectStampLabelScreen(
                                    worldX = label.worldX,
                                    worldY = label.worldY,
                                    dragOffsetWorldX = dragX,
                                    dragOffsetWorldY = dragY,
                                )
                                val textPx = (label.fontSizeUnits * scale).coerceIn(8f * density.density, 96f * density.density)
                                stampLabelPaint.textSize = textPx
                                stampLabelPaint.color = label.colorArgb
                                withSave {
                                    translate(scr.x, scr.y)
                                    if (label.rotationDeg != 0f) rotate(label.rotationDeg)
                                    if (isSelectedStamp && label.isInteractiveLabel) {
                                        val tw = stampLabelPaint.measureText(label.text)
                                        val padH = 6f * density.density
                                        val padV = 3f * density.density
                                        val radius = 6f * density.density
                                        stampLabelBgRect.set(
                                            -tw * 0.5f - padH,
                                            -textPx * 0.85f - padV,
                                            tw * 0.5f + padH,
                                            textPx * 0.30f + padV,
                                        )
                                        drawRoundRect(stampLabelBgRect, radius, radius, stampLabelBgPaint)
                                    }
                                    drawText(label.text, 0f, textPx * 0.15f, stampLabelPaint)
                                }
                            }
                        }
                    }

                    // Layer 4c: Idle Bilingual RTL/LTR Text Boxes (borderless when idle)
                    if (textBoxes.isNotEmpty()) {
                        textBoxes.fastForEach { tb ->
                            if (tb.id != editingTextBoxId) {
                                val isSel = tb.id in selectedStrokeIds
                                if (isSel || (tb.maxX >= cullMinX && tb.minX <= cullMaxX && tb.maxY >= cullMinY && tb.minY <= cullMaxY)) {
                                    TextBoxCanvasRenderer.drawTextBoxNative(
                                        nativeCanvas = this,
                                        item = tb,
                                        mat = if (isSel && hasDragOffset) selectedMoveMatrix else worldToScreenMatrix,
                                    )
                                }
                            }
                        }
                    }

                    // Layer 4c-2: Pastel Engineering Sticky Notes (smart dark-paper friendly)
                    if (stickyNotes.isNotEmpty()) {
                        stickyNotes.fastForEach { note ->
                            if (note.id == editingStickyNoteId) return@fastForEach
                            val isSel = note.id in selectedStrokeIds
                            if (isSel || (note.maxX >= cullMinX && note.minX <= cullMaxX && note.maxY >= cullMinY && note.minY <= cullMaxY)) {
                                StickyNoteCanvasRenderer.drawStickyNoteNative(
                                    nativeCanvas = this,
                                    item = note,
                                    paperType = paperType,
                                    mat = if (isSel && hasDragOffset) selectedMoveMatrix else worldToScreenMatrix,
                                )
                            }
                        }
                    }

                    // Layer 4d: ClassWiz 2D Textbook Math Formula Cards (world-locked via PageViewportTransform)
                    if (mathFormulaCards.isNotEmpty()) {
                        mathFormulaCards.fastForEach { card ->
                            val isSel = card.id in selectedStrokeIds
                            if (isSel || (card.maxX >= cullMinX && card.minX <= cullMaxX && card.maxY >= cullMinY && card.minY <= cullMaxY)) {
                                MathFormulaCardRenderer.drawCardNative(
                                    nativeCanvas = this,
                                    item = card,
                                    mat = if (isSel && hasDragOffset) selectedMoveMatrix else worldToScreenMatrix,
                                )
                            }
                        }
                    }
                }
            }

            // Layer 5: Lasso polygon, Selection bounding box, & Eraser cursor (draw-phase only)
            if (activeLassoPolygonWorld.size >= 2) {
                lassoPath.reset()
                val first = activeTx.worldToScreenOffset(activeLassoPolygonWorld[0].x, activeLassoPolygonWorld[0].y)
                lassoPath.moveTo(first.x, first.y)
                for (i in 1 until activeLassoPolygonWorld.size) {
                    val pt = activeTx.worldToScreenOffset(activeLassoPolygonWorld[i].x, activeLassoPolygonWorld[i].y)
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
                val tl = activeTx.worldToScreenOffset(moved.left, moved.top)
                val br = activeTx.worldToScreenOffset(moved.right, moved.bottom)
                val boxSize = Size((br.x - tl.x).coerceAtLeast(4f), (br.y - tl.y).coerceAtLeast(4f))
                if (isSingleImageSelected && handleItemsWorld.size == 4) {
                    val c0 = activeTx.worldToScreenOffset(
                        handleItemsWorld[0].positionWorld.x + lassoDragOffsetWorld.x,
                        handleItemsWorld[0].positionWorld.y + lassoDragOffsetWorld.y,
                    )
                    val c1 = activeTx.worldToScreenOffset(
                        handleItemsWorld[1].positionWorld.x + lassoDragOffsetWorld.x,
                        handleItemsWorld[1].positionWorld.y + lassoDragOffsetWorld.y,
                    )
                    val c2 = activeTx.worldToScreenOffset(
                        handleItemsWorld[2].positionWorld.x + lassoDragOffsetWorld.x,
                        handleItemsWorld[2].positionWorld.y + lassoDragOffsetWorld.y,
                    )
                    val c3 = activeTx.worldToScreenOffset(
                        handleItemsWorld[3].positionWorld.x + lassoDragOffsetWorld.x,
                        handleItemsWorld[3].positionWorld.y + lassoDragOffsetWorld.y,
                    )
                    selectionQuadPath.reset()
                    selectionQuadPath.moveTo(c0.x, c0.y)
                    selectionQuadPath.lineTo(c1.x, c1.y)
                    selectionQuadPath.lineTo(c2.x, c2.y)
                    selectionQuadPath.lineTo(c3.x, c3.y)
                    selectionQuadPath.close()
                    drawPath(path = selectionQuadPath, color = archColors.selectionTint)
                    drawPath(
                        path = selectionQuadPath,
                        color = archColors.selectionStroke,
                        style = ComposeStrokeStyle(width = 1.5f * density.density, pathEffect = lassoDashEffect),
                    )
                } else {
                    drawRect(color = archColors.selectionTint, topLeft = tl, size = boxSize)
                    drawRect(
                        color = archColors.selectionStroke,
                        topLeft = tl,
                        size = boxSize,
                        style = ComposeStrokeStyle(width = 1.5f * density.density, pathEffect = lassoDashEffect),
                    )
                }
                // Corner / parametric visual handles (DESIGN_SYSTEM §9.6)
                val handleRadius = 6f * density.density
                if (handleItemsWorld.isNotEmpty()) {
                    handleItemsWorld.forEach { h ->
                        val scr = activeTx.worldToScreenOffset(
                            h.positionWorld.x + lassoDragOffsetWorld.x,
                            h.positionWorld.y + lassoDragOffsetWorld.y,
                        )
                        val fillColor = when (h.kind) {
                            HandleVisualKind.ENDPOINT -> archColors.surface
                            HandleVisualKind.PARAMETRIC -> archColors.snapGuide
                            HandleVisualKind.CORNER -> archColors.surface
                        }
                        val strokeColor = when (h.kind) {
                            HandleVisualKind.ENDPOINT -> archColors.primary
                            HandleVisualKind.PARAMETRIC -> archColors.surface
                            HandleVisualKind.CORNER -> archColors.selectionStroke
                        }
                        val r = if (h.kind == HandleVisualKind.CORNER) handleRadius else handleRadius * 1.2f
                        drawCircle(color = fillColor, radius = r, center = scr)
                        drawCircle(
                            color = strokeColor,
                            radius = r,
                            center = scr,
                            style = ComposeStrokeStyle(width = 2f * density.density),
                        )
                    }
                } else {
                    val corners = if (shapeHandlesWorld.isNotEmpty()) {
                        shapeHandlesWorld.map {
                            activeTx.worldToScreenOffset(it.x + lassoDragOffsetWorld.x, it.y + lassoDragOffsetWorld.y)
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
                }

                // Smart Object Alignment magnetic guide lines (Phase 5D)
                if (alignmentGuidesWorld.isNotEmpty()) {
                    val guideColor = Color(0xFF00B4D8)
                    val guideStrokePx = 1.5f * density.density
                    val guideDash = PathEffect.dashPathEffect(floatArrayOf(8f * density.density, 5f * density.density), 0f)
                    alignmentGuidesWorld.fastForEach { guide ->
                        val startPt = if (guide.isVertical) {
                            Offset(activePageLeftPx + guide.position * scale, activePageTopPx + guide.start * scale)
                        } else {
                            Offset(activePageLeftPx + guide.start * scale, activePageTopPx + guide.position * scale)
                        }
                        val endPt = if (guide.isVertical) {
                            Offset(activePageLeftPx + guide.position * scale, activePageTopPx + guide.end * scale)
                        } else {
                            Offset(activePageLeftPx + guide.end * scale, activePageTopPx + guide.position * scale)
                        }
                        drawLine(
                            color = guideColor,
                            start = startPt,
                            end = endPt,
                            strokeWidth = guideStrokePx,
                            pathEffect = guideDash,
                        )
                    }
                }

                // External Side Move Handle + External Rotation Handle for selected stamps, images, or text boxes
                val showExternalControls = isSingleStampSelected || isSingleImageSelected || isSingleTextBoxSelected
                val showSideMoveGrip = showExternalControls || isSingleStickyNoteSelected
                if (showSideMoveGrip) {
                    val sideOffsetPx = 42f * density.density
                    val placeOnLeft = (br.x + sideOffsetPx + 24f * density.density) > size.width
                    val moveAnchorX = if (placeOnLeft) tl.x else br.x
                    val moveScr = Offset(
                        x = if (placeOnLeft) tl.x - sideOffsetPx else br.x + sideOffsetPx,
                        y = (tl.y + br.y) * 0.5f,
                    )
                    drawLine(
                        color = archColors.selectionStroke,
                        start = Offset(moveAnchorX, moveScr.y),
                        end = moveScr,
                        strokeWidth = 1.5f * density.density,
                    )
                    val gripR = 14f * density.density
                    drawCircle(color = Color.Black.copy(alpha = 0.14f), radius = gripR, center = Offset(moveScr.x, moveScr.y + 1.5f * density.density))
                    drawCircle(color = archColors.surface, radius = gripR, center = moveScr)
                    drawCircle(
                        color = archColors.primary,
                        radius = gripR,
                        center = moveScr,
                        style = ComposeStrokeStyle(width = 2f * density.density),
                    )
                    // 4-way move crosshair arrows inside the side move grip
                    val arm = 6.5f * density.density
                    val tip = 2.5f * density.density
                    drawLine(archColors.primary, Offset(moveScr.x - arm, moveScr.y), Offset(moveScr.x + arm, moveScr.y), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x, moveScr.y - arm), Offset(moveScr.x, moveScr.y + arm), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x - arm + tip, moveScr.y - tip), Offset(moveScr.x - arm, moveScr.y), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x - arm + tip, moveScr.y + tip), Offset(moveScr.x - arm, moveScr.y), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x + arm - tip, moveScr.y - tip), Offset(moveScr.x + arm, moveScr.y), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x + arm - tip, moveScr.y + tip), Offset(moveScr.x + arm, moveScr.y), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x - tip, moveScr.y - arm + tip), Offset(moveScr.x, moveScr.y - arm), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x + tip, moveScr.y - arm + tip), Offset(moveScr.x, moveScr.y - arm), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x - tip, moveScr.y + arm - tip), Offset(moveScr.x, moveScr.y + arm), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                    drawLine(archColors.primary, Offset(moveScr.x + tip, moveScr.y + arm - tip), Offset(moveScr.x, moveScr.y + arm), strokeWidth = 1.6f * density.density, cap = StrokeCap.Round)
                }

                // Stamp / image / selection rotation handle (offset cleanly above top-center, DESIGN_SYSTEM §9.6)
                if (rotationHandleWorld != null || showExternalControls) {
                    val (topAnchor, rotScreen) = computeRotationHandleScreen(
                        tl = tl,
                        br = br,
                        handleItemsWorld = handleItemsWorld,
                        isSingleImageSelected = isSingleImageSelected,
                        dragOffsetWorld = lassoDragOffsetWorld,
                        rotationHandleWorld = rotationHandleWorld,
                        showExternalControls = showExternalControls,
                        pageTransform = activeTx,
                        viewportWidth = size.width,
                        viewportHeight = size.height,
                        densityPx = density.density,
                    )
                    drawLine(
                        color = archColors.selectionStroke,
                        start = topAnchor,
                        end = rotScreen,
                        strokeWidth = 1.5f * density.density,
                    )
                    val rotR = if (showExternalControls) 13f * density.density else handleRadius * 1.1f
                    drawCircle(color = archColors.surface, radius = rotR, center = rotScreen)
                    drawCircle(
                        color = archColors.primary,
                        radius = rotR,
                        center = rotScreen,
                        style = ComposeStrokeStyle(width = 2f * density.density),
                    )
                    if (showExternalControls) {
                        val arcR = 5.5f * density.density
                        drawArc(
                            color = archColors.primary,
                            startAngle = -40f,
                            sweepAngle = 250f,
                            useCenter = false,
                            topLeft = Offset(rotScreen.x - arcR, rotScreen.y - arcR),
                            size = Size(arcR * 2f, arcR * 2f),
                            style = ComposeStrokeStyle(width = 1.6f * density.density, cap = StrokeCap.Round),
                        )
                    }
                    val badge = transformBadgeText
                    if (badge != null) {
                        val textW = badgePaint.measureText(badge)
                        val padH = 8f * density.density
                        val pillW = textW + 2f * padH
                        val pillH = 24f * density.density
                        val badgePos = placeBadgeRectAvoidingExclusions(
                            preferredLeft = rotScreen.x - pillW * 0.5f,
                            preferredTop = rotScreen.y - pillH - 16f * density.density,
                            badgeW = pillW,
                            badgeH = pillH,
                            altBelowTop = rotScreen.y + 18f * density.density,
                            viewportW = size.width,
                            viewportH = size.height,
                            exclusions = latestGetExclusionRects(),
                            marginPx = 8f * density.density,
                        )
                        drawRoundRect(
                            color = archColors.snapGuide.copy(alpha = 0.90f),
                            topLeft = badgePos,
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(pillH * 0.5f),
                        )
                        nativeCanvas.drawText(badge, badgePos.x + padH, badgePos.y + pillH * 0.5f + badgePaint.textSize * 0.35f, badgePaint)
                    }
                }
            }

            // Layer 5b: hold-to-snap / Shapes Tool ghost + fill preview + magnetic snap rings
            val snapPreview = snapPreviewState.value
            if (snapPreview != null) {
                val verts = ShapeGeometry.polyline(
                    snapPreview.shape.kind,
                    snapPreview.shape.points,
                    snapPreview.shape.arrowHeadUnits,
                )
                snapPath.reset()
                var addedVerts = 0
                for (i in verts.indices) {
                    val v = verts[i]
                    if (!v.x.isFinite() || !v.y.isFinite()) continue
                    val s = activeTx.worldToScreenOffset(v.x, v.y)
                    if (!s.x.isFinite() || !s.y.isFinite()) continue
                    if (addedVerts == 0) snapPath.moveTo(s.x, s.y) else snapPath.lineTo(s.x, s.y)
                    addedVerts++
                }
                if (addedVerts >= 2) {
                    if (latestShapeFillEnabled && ShapeGeometry.isClosed(snapPreview.shape.kind) && addedVerts >= 3) {
                        drawPath(
                            path = snapPath,
                            color = activeStrokeColor.copy(alpha = ShapeToolEngine.FILL_ALPHA_FRACTION),
                        )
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
                }
                // Magnetic snap highlight rings at snapped neighbor vertices/edges
                if (snapPreview.snapIndicators.isNotEmpty()) {
                    val ringRadius = 11f * density.density
                    snapPreview.snapIndicators.forEach { anchorPt ->
                        if (!anchorPt.x.isFinite() || !anchorPt.y.isFinite()) return@forEach
                        val scr = activeTx.worldToScreenOffset(anchorPt.x, anchorPt.y)
                        if (!scr.x.isFinite() || !scr.y.isFinite()) return@forEach
                        drawCircle(
                            color = archColors.primary.copy(alpha = 0.24f),
                            radius = ringRadius * 1.35f,
                            center = scr,
                        )
                        drawCircle(
                            color = archColors.primary,
                            radius = ringRadius,
                            center = scr,
                            style = ComposeStrokeStyle(width = 2f * density.density),
                        )
                    }
                }
                val badge = snapPreview.badge
                if (badge != null && snapPreview.shape.points.size >= 2) {
                    val p0 = snapPreview.shape.points[0]
                    val p1 = snapPreview.shape.points[1]
                    if (p0.x.isFinite() && p0.y.isFinite() && p1.x.isFinite() && p1.y.isFinite()) {
                        val a = activeTx.worldToScreenOffset(p0.x, p0.y)
                        val b = activeTx.worldToScreenOffset(p1.x, p1.y)
                        if (a.x.isFinite() && a.y.isFinite() && b.x.isFinite() && b.y.isFinite()) {
                            val textW = badgePaint.measureText(badge)
                            val padH = 8f * density.density
                            val pillW = textW + 2f * padH
                            val pillH = 24f * density.density
                            val midY = (a.y + b.y) * 0.5f
                            val badgePos = placeBadgeRectAvoidingExclusions(
                                preferredLeft = (a.x + b.x) * 0.5f - pillW * 0.5f,
                                preferredTop = midY - pillH - 14f * density.density,
                                badgeW = pillW,
                                badgeH = pillH,
                                altBelowTop = midY + 14f * density.density,
                                viewportW = size.width,
                                viewportH = size.height,
                                exclusions = latestGetExclusionRects(),
                                marginPx = 8f * density.density,
                            )
                            drawRoundRect(
                                color = archColors.snapGuide.copy(alpha = 0.9f),
                                topLeft = badgePos,
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(pillH / 2f),
                            )
                            nativeCanvas.drawText(badge, badgePos.x + padH, badgePos.y + pillH / 2f + badgePaint.textSize * 0.35f, badgePaint)
                        }
                    }
                }
            }

            val eraserCenter = eraserCursorScreen.value
            if (eraserCenter != null && eraserCenter.x.isFinite() && eraserCenter.y.isFinite()) {
                val screenRadius = (eraserRadiusUnits * scale).coerceAtLeast(8f * density.density)
                drawCircle(
                    color = archColors.onSurfaceVariant,
                    radius = screenRadius,
                    center = eraserCenter,
                    style = ComposeStrokeStyle(width = 1.25f * density.density),
                )
            }

            val hoverPos = stylusHoverCursorScreen.value
            if (latestStylusHoverPreviewEnabled &&
                hoverPos != null &&
                hoverPos.x.isFinite() &&
                hoverPos.y.isFinite() &&
                eraserCenter == null
            ) {
                val previewRadius = (activeStrokeWidthUnits * scale * 0.5f)
                    .coerceIn(3f * density.density, 18f * density.density)
                drawCircle(
                    color = activeStrokeColor.copy(alpha = 0.22f),
                    radius = previewRadius,
                    center = hoverPos,
                )
                drawCircle(
                    color = archColors.primary.copy(alpha = 0.80f),
                    radius = previewRadius.coerceAtLeast(4f * density.density),
                    center = hoverPos,
                    style = ComposeStrokeStyle(width = 1.2f * density.density),
                )
            }
        }

        // Layer 5c: Interactive On-Screen Magnetic Ruler (draw-phase state reads, zero recomposition)
        RulerOverlay(
            rulerState = rulerState,
            liveStrokeState = rulerLiveStrokeState,
            activeStrokeColor = activeStrokeColor,
            activeLineStyle = activeLineStyle,
            activeStrokeWidthUnits = activeStrokeWidthUnits,
            cameraState = cameraState,
        )

        // Layer 6: Ephemeral Dual-Mode Laser Pointer Overlay (Dot & 1.5s fading Line — never persisted)
        // (Dual-layer InProgressStrokes overlay has been eliminated; live wet ink now renders inside
        // the exact same Canvas above with the exact same PageViewportTransform.)
        LaserPointerOverlay(
            state = laserPointerState,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 7 (Top sibling): InputRouter with sibling fallthrough (Spike S-1)
        // Placed AFTER InProgressStrokes so Compose hit-tests it FIRST in Initial pass.
        val activeHandleDragMode = remember { mutableStateOf(ActiveExternalHandle.NONE) }
        val activeLabelTapStampId = remember { mutableStateOf<String?>(null) }
        val pendingHeaderStickyNoteId = remember { mutableStateOf<String?>(null) }
        val bodyDragDownScreen = remember { mutableStateOf<Offset?>(null) }
        val bodyDragMovedBeyondSlop = remember { mutableStateOf(false) }
        val lastBodyTapId = remember { mutableStateOf<String?>(null) }
        val lastBodyTapMs = remember { mutableStateOf(0L) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInputWithSiblingFallthrough(Unit) {
                    fun hitExternalHandle(screenPos: Offset): ActiveExternalHandle {
                        val activeTx = activePageTransform()
                        val worldPt = activeTx.screenToWorld(screenPos.x, screenPos.y)
                        val hitPx = 28f * density.density
                        val hitWorld = hitPx / activeTx.scale.coerceAtLeast(1e-4f)

                        // Tap directly on inline handwritten math preview (stylus or finger) to solidify into permanent ink
                        val preview = latestMathPreview
                        if (preview != null) {
                            val pb = preview.unionBoundsWorld
                            val pad = maxOf(hitWorld * 0.75f, 22f)
                            if (worldPt.x >= pb.left - pad && worldPt.x <= pb.right + pad &&
                                worldPt.y >= pb.top - pad && worldPt.y <= pb.bottom + pad
                            ) {
                                return ActiveExternalHandle.MATH_PREVIEW_TAP
                            }
                        }

                        val bounds = latestSelectionBounds
                        val vp = latestViewportSize

                        // 1. Corner/parametric handles take priority (4 corners on Sticky Note / Image, width on TextBox, parametric on Stamp/Shape)
                        if (bounds != null && latestSelectedIds.isNotEmpty()) {
                            val handles = if (latestHandleItems.isNotEmpty()) {
                                latestHandleItems.map { it.positionWorld }
                            } else {
                                latestShapeHandles
                            }
                            val hitParam = handles.any { h ->
                                kotlin.math.hypot((h.x - worldPt.x).toDouble(), (h.y - worldPt.y).toDouble()) <= hitWorld
                            }
                            if (hitParam) return ActiveExternalHandle.PARAMETRIC
                        }

                        // 2. External move grip & rotation handle
                        if (bounds != null && (latestIsSingleStampSelected || latestIsSingleImageSelected || latestIsSingleTextBoxSelected || latestIsSingleStickyNoteSelected)) {
                            val tl = activeTx.worldToScreenOffset(bounds.left, bounds.top)
                            val br = activeTx.worldToScreenOffset(bounds.right, bounds.bottom)
                            val sideOffsetPx = 42f * density.density
                            val placeOnLeft = (br.x + sideOffsetPx + 24f * density.density) > vp.width.toFloat()
                            val moveScr = Offset(
                                x = if (placeOnLeft) tl.x - sideOffsetPx else br.x + sideOffsetPx,
                                y = (tl.y + br.y) * 0.5f,
                            )
                            if (kotlin.math.hypot((screenPos.x - moveScr.x).toDouble(), (screenPos.y - moveScr.y).toDouble()) <= hitPx) {
                                return ActiveExternalHandle.MOVE
                            }
                            if (!latestIsSingleStickyNoteSelected) {
                                val (_, rotScr) = computeRotationHandleScreen(
                                    tl = tl,
                                    br = br,
                                    handleItemsWorld = latestHandleItems,
                                    isSingleImageSelected = latestIsSingleImageSelected,
                                    dragOffsetWorld = Point2D(0f, 0f),
                                    rotationHandleWorld = null,
                                    showExternalControls = true,
                                    pageTransform = activeTx,
                                    viewportWidth = vp.width.toFloat(),
                                    viewportHeight = vp.height.toFloat(),
                                    densityPx = density.density,
                                )
                                if (kotlin.math.hypot((screenPos.x - rotScr.x).toDouble(), (screenPos.y - rotScr.y).toDouble()) <= hitPx) {
                                    return ActiveExternalHandle.ROTATE
                                }
                            }
                        }

                        // 3. Direct drag anywhere on selected Sticky Note or Text Box body (styluses & fingers!)
                        if (bounds != null && (latestIsSingleStickyNoteSelected || latestIsSingleTextBoxSelected)) {
                            val bodyMargin = 12f
                            if (worldPt.x >= bounds.left - bodyMargin && worldPt.x <= bounds.right + bodyMargin &&
                                worldPt.y >= bounds.top - bodyMargin && worldPt.y <= bounds.bottom + bodyMargin
                            ) {
                                return ActiveExternalHandle.SELECTED_BODY_MOVE
                            }
                        }

                        // 4. Tappable dimension label on selected Maßlinie
                        if (bounds != null && latestSelectedIds.isNotEmpty()) {
                            val hitLabel = latestStampLabels.firstOrNull { lbl ->
                                lbl.isInteractiveLabel &&
                                    lbl.stampId in latestSelectedIds &&
                                    kotlin.math.hypot((lbl.worldX - worldPt.x).toDouble(), (lbl.worldY - worldPt.y).toDouble()) <= hitWorld * 1.4f
                            }
                            if (hitLabel != null) {
                                activeLabelTapStampId.value = hitLabel.stampId
                                return ActiveExternalHandle.LABEL_TAP
                            }
                        }

                        // 5. Direct grab on ANY Sticky Note's top drag-header strip (even when unselected!)
                        if (latestStickyNotes.isNotEmpty()) {
                            val headerHit = latestStickyNotes
                                .asReversed()
                                .firstOrNull { sn ->
                                    sn.id != latestEditingStickyNoteId &&
                                        com.archnote.core.sketch.StickyNoteGeometry.isInDragHeaderStrip(
                                            noteX = sn.x,
                                            noteY = sn.y,
                                            noteWidth = sn.width,
                                            worldPoint = worldPt,
                                        )
                                }
                            if (headerHit != null) {
                                pendingHeaderStickyNoteId.value = headerHit.id
                                return ActiveExternalHandle.STICKY_HEADER_MOVE
                            }
                        }
                        return ActiveExternalHandle.NONE
                    }

                    val callbacks = InputRouterState.Callbacks(
                        isStylusInkingTool = { latestIsInking },
                        isHighlighterTool = { latestIsHighlighter },
                        isLassoTool = { latestIsLasso },
                        isEraserTool = { latestIsEraser },
                        isTextTool = { latestIsTextTool },
                        isLaserTool = { latestIsLaserTool },
                        isShapesTool = { latestIsShapesTool },
                        getShapeToolKind = { latestShapeToolKind },
                        isSnapToShapesEnabled = { latestSnapToShapesEnabled },
                        isHoldToSnapEnabled = { latestHoldToSnapEnabled },
                        getExistingShapesForSnap = { latestExistingShapesForSnap },
                        onLaserDown = { pos ->
                            laserPointerState.onDown(pos, latestLaserMode, System.currentTimeMillis())
                        },
                        onLaserMove = { pos ->
                            laserPointerState.onMove(pos, latestLaserMode, System.currentTimeMillis())
                        },
                        onLaserUp = {
                            laserPointerState.onUp(latestLaserMode)
                        },
                        onStylusDownAt = { pos ->
                            // Guarantee zero horizontal translation offset between dry Canvas and wet InProgressStrokes
                            if (pageSwipeVisualState.value.offsetXPx != 0f) {
                                pageSwipeVisualState.value = PageSwipeVisualState()
                            }
                            if (swipeSlideAnim.value != 0f) {
                                swipeSlideJob?.cancel()
                                swipeSlideJob = settleScope.launch { swipeSlideAnim.snapTo(0f) }
                            }
                            val vLayout = latestVerticalLayout
                            if (latestScrollingDirection == ScrollingDirection.VERTICAL && vLayout != null) {
                                val hit = vLayout.hitTestScreenPoint(
                                    screenX = pos.x,
                                    screenY = pos.y,
                                    panX = cameraState.panX,
                                    panY = cameraState.panY,
                                    pxPerUnit = cameraState.pxPerUnit,
                                    zoom = cameraState.zoom,
                                )
                                if (hit != null && hit.pageId != latestPageId) {
                                    latestOnActivateVerticalPage(hit.pageIndex)
                                }
                            }
                        },
                        onStylusInkDownAt = { pos, uptimeMs, pressure, tiltRad, orientRad ->
                            // Hit-test exact rendered page rects on ACTION_DOWN and lock activePageId +
                            // activeScreenToPageMatrix for the entire stroke duration.
                            val vLayout = latestVerticalLayout
                            val hit = if (latestScrollingDirection == ScrollingDirection.VERTICAL && vLayout != null) {
                                vLayout.hitTestScreenPoint(
                                    screenX = pos.x,
                                    screenY = pos.y,
                                    panX = cameraState.panX,
                                    panY = cameraState.panY,
                                    pxPerUnit = cameraState.pxPerUnit,
                                    zoom = cameraState.zoom,
                                )
                            } else {
                                null
                            }
                            val lockedPageId = hit?.pageId ?: latestPageId
                            val lockedTx = hit?.pageTransform ?: activePageTransform()
                            val layer = if (latestIsHighlighter) InkLayer.HIGHLIGHT else InkLayer.INK
                            val lineStyle = if (layer == InkLayer.INK) latestActiveLineStyle else LineStyle.SOLID
                            wetController.begin(
                                pageId = lockedPageId,
                                transform = lockedTx,
                                brush = latestWetBrush,
                                layer = layer,
                                lineStyle = lineStyle,
                                colorArgb = latestActiveStrokeColor.toArgb(),
                                widthUnits = latestActiveStrokeWidth,
                                screenPos = pos,
                                uptimeMs = uptimeMs,
                                rawPressure = pressure,
                                rawTilt = tiltRad,
                                rawOrientation = orientRad,
                            )
                        },
                        onStylusInkMove = { change, motionEvent ->
                            wetController.move(change, motionEvent)
                        },
                        onStylusInkUp = { pos, uptimeMs, pressure, tiltRad, orientRad, isCancel ->
                            val finished = wetController.finish(
                                screenPos = pos,
                                uptimeMs = uptimeMs,
                                rawPressure = pressure,
                                rawTilt = tiltRad,
                                rawOrientation = orientRad,
                                isCancel = isCancel,
                            )
                            if (finished != null) {
                                val rev = latestRevision
                                val straightEndpoints = if (finished.layer == InkLayer.HIGHLIGHT) {
                                    routerState.consumeStraightenedHighlighterEndpoints()
                                } else {
                                    null
                                }
                                val finalStroke = if (straightEndpoints != null) {
                                    val (s, e) = SketchGeometry.straightenHighlighterEndpoints(
                                        straightEndpoints.first,
                                        straightEndpoints.second,
                                    )
                                    GeometryStrokeFactory.createStraightSegmentStroke(
                                        start = s,
                                        end = e,
                                        brush = finished.stroke.brush,
                                    )
                                } else {
                                    finished.stroke
                                }
                                val committedDisplayStrokes = dispatchFinishedWetStrokes(
                                    strokes = listOf(finalStroke),
                                    targetPageId = finished.pageId,
                                    onStrokesFinishedForPage = latestOnFinishedForPage,
                                    onStrokesFinished = latestOnFinished,
                                )
                                // SYNCHRONOUS optimistic commit BEFORE clearing activeWetStroke (ZERO vanishing / ZERO flicker!)
                                if (committedDisplayStrokes != null) {
                                    val needsDashPath = (finished.layer == InkLayer.INK) &&
                                        (finished.lineStyle == LineStyle.DASHED || finished.lineStyle == LineStyle.DASH_DOT)
                                    addOptimisticStrokes(
                                        targetPageId = finished.pageId,
                                        items = committedDisplayStrokes.map { stroke ->
                                            val pts = if (needsDashPath) GeometryStrokeFactory.strokeInputPoints(stroke) else null
                                            PendingWetStroke.fromStroke(
                                                stroke = stroke,
                                                layer = finished.layer,
                                                submittedAtRevision = rev,
                                                lineStyle = if (needsDashPath) finished.lineStyle else LineStyle.SOLID,
                                                displayColorArgb = finished.displayColorArgb,
                                                strokeWidthUnits = finished.strokeWidthUnits,
                                                dashPolyline = pts,
                                            )
                                        },
                                    )
                                }
                                wetController.clear()
                            }
                        },
                        isHorizontalSwipeEnabled = {
                            latestScrollingDirection == ScrollingDirection.HORIZONTAL
                        },
                        isReadOnlyMode = { latestIsReadOnlyMode },
                        isTwoFingerPanInEditMode = { latestTwoFingerPanInEditMode },
                        screenToWorld = { offset -> activePageTransform().screenToWorld(offset.x, offset.y) },
                        isPointInChromeOverlay = { pos -> latestIsPointInChromeOverlay(pos) },
                        hitTestSelectionHandle = { pos -> hitExternalHandle(pos) != ActiveExternalHandle.NONE },
                        onSelectionHandleDown = { pos ->
                            val mode = hitExternalHandle(pos)
                            activeHandleDragMode.value = mode
                            val tx = activePageTransform()
                            val worldPt = tx.screenToWorld(pos.x, pos.y)
                            val hitWorld = 28f * density.density / tx.scale.coerceAtLeast(1e-4f)
                            bodyDragDownScreen.value = pos
                            bodyDragMovedBeyondSlop.value = false
                            when (mode) {
                                ActiveExternalHandle.MOVE -> latestOnExternalMoveDown(worldPt)
                                ActiveExternalHandle.SELECTED_BODY_MOVE -> latestOnExternalMoveDown(worldPt)
                                ActiveExternalHandle.STICKY_HEADER_MOVE -> {
                                    pendingHeaderStickyNoteId.value?.let { latestOnSelectStickyNoteForHeaderDrag(it) }
                                    latestOnExternalMoveDown(worldPt)
                                }
                                ActiveExternalHandle.ROTATE -> latestOnExternalRotateDown(worldPt)
                                ActiveExternalHandle.PARAMETRIC -> {
                                    if (!latestOnParametricDown(worldPt, hitWorld)) {
                                        latestOnLassoDown(worldPt, hitWorld)
                                    }
                                }
                                ActiveExternalHandle.LABEL_TAP, ActiveExternalHandle.MATH_PREVIEW_TAP -> Unit
                                ActiveExternalHandle.NONE -> Unit
                            }
                        },
                        onSelectionHandleMove = { pos ->
                            val worldPt = activePageTransform().screenToWorld(pos.x, pos.y)
                            val mode = activeHandleDragMode.value
                            if (mode == ActiveExternalHandle.SELECTED_BODY_MOVE || mode == ActiveExternalHandle.STICKY_HEADER_MOVE) {
                                val down = bodyDragDownScreen.value
                                if (down != null) {
                                    val dist = kotlin.math.hypot((pos.x - down.x).toDouble(), (pos.y - down.y).toDouble()).toFloat()
                                    if (dist >= 6f * density.density) {
                                        bodyDragMovedBeyondSlop.value = true
                                    }
                                }
                            }
                            when (mode) {
                                ActiveExternalHandle.MOVE -> latestOnExternalMoveMove(worldPt)
                                ActiveExternalHandle.SELECTED_BODY_MOVE, ActiveExternalHandle.STICKY_HEADER_MOVE -> {
                                    if (bodyDragMovedBeyondSlop.value) {
                                        latestOnExternalMoveMove(worldPt)
                                    }
                                }
                                ActiveExternalHandle.ROTATE -> latestOnExternalRotateMove(worldPt)
                                ActiveExternalHandle.PARAMETRIC -> latestOnParametricMove(worldPt)
                                ActiveExternalHandle.LABEL_TAP, ActiveExternalHandle.MATH_PREVIEW_TAP, ActiveExternalHandle.NONE -> Unit
                            }
                        },
                        onSelectionHandleUp = {
                            when (activeHandleDragMode.value) {
                                ActiveExternalHandle.MOVE -> latestOnExternalMoveUp()
                                ActiveExternalHandle.SELECTED_BODY_MOVE, ActiveExternalHandle.STICKY_HEADER_MOVE -> {
                                    val wasDragged = bodyDragMovedBeyondSlop.value
                                    latestOnExternalMoveUp()
                                    if (!wasDragged) {
                                        val nowMs = System.currentTimeMillis()
                                        val selId = latestSelectedIds.firstOrNull()
                                        val isSameTarget = lastBodyTapId.value == null || selId == lastBodyTapId.value
                                        if (selId != null &&
                                            isSameTarget &&
                                            (nowMs - lastBodyTapMs.value) <= 380L
                                        ) {
                                            lastBodyTapId.value = null
                                            lastBodyTapMs.value = 0L
                                            latestOnDoubleTapSelectedBody()
                                        } else {
                                            lastBodyTapId.value = selId
                                            lastBodyTapMs.value = nowMs
                                        }
                                    }
                                }
                                ActiveExternalHandle.ROTATE -> latestOnExternalRotateUp()
                                ActiveExternalHandle.PARAMETRIC -> latestOnParametricUp()
                                ActiveExternalHandle.LABEL_TAP -> {
                                    activeLabelTapStampId.value?.let { latestOnDimensionLabelTapped(it) }
                                    activeLabelTapStampId.value = null
                                }
                                ActiveExternalHandle.MATH_PREVIEW_TAP -> {
                                    latestOnAcceptMathPreview()
                                }
                                ActiveExternalHandle.NONE -> Unit
                            }
                            pendingHeaderStickyNoteId.value = null
                            bodyDragDownScreen.value = null
                            bodyDragMovedBeyondSlop.value = false
                            activeHandleDragMode.value = ActiveExternalHandle.NONE
                        },
                        onInkOrEraseDown = { latestOnInkOrEraseDown() },
                        onStylusDown = { latestOnStylusDown() },
                        onStylusWritingStart = { latestOnStylusWritingStart() },
                        onStylusHoverPosition = { stylusHoverCursorScreen.value = it },
                        onTextToolTap = { pos -> latestOnTextToolTap(activePageTransform().screenToWorld(pos.x, pos.y)) },
                        onEraseStart = { pos ->
                            eraserCursorScreen.value = pos
                            latestOnEraseStart(activePageTransform().screenToWorld(pos.x, pos.y))
                        },
                        onEraseMove = { pos ->
                            eraserCursorScreen.value = pos
                            latestOnEraseMove(activePageTransform().screenToWorld(pos.x, pos.y))
                        },
                        onEraseEnd = {
                            eraserCursorScreen.value = null
                            latestOnEraseEnd()
                        },
                        onLassoDown = { pos ->
                            val tx = activePageTransform()
                            latestOnLassoDown(
                                tx.screenToWorld(pos.x, pos.y),
                                24f * density.density / tx.scale.coerceAtLeast(1e-4f),
                            )
                        },
                        onLassoMove = { pos ->
                            latestOnLassoMove(activePageTransform().screenToWorld(pos.x, pos.y))
                        },
                        onLassoUp = { latestOnLassoUp() },
                        onPanZoomStart = {
                            if (settleJob != null) {
                                settleJob?.cancel()
                                settleJob = null
                                cameraState.endAnimation()
                            }
                            cameraState.beginGesture()
                        },
                        onPanZoom = { prevCentroid, newCentroid, zoomFactor ->
                            val vp = latestViewportSize
                            val vLayout = latestVerticalLayout
                            val isVert = latestScrollingDirection == ScrollingDirection.VERTICAL && vLayout != null
                            val contentW = if (isVert) vLayout!!.maxWidthUnits else latestPageW
                            val contentH = if (isVert) vLayout!!.totalHeightUnits else latestPageH
                            cameraState.applyFocalPanZoom(
                                prevCentroid = prevCentroid,
                                newCentroid = newCentroid,
                                zoomFactor = zoomFactor,
                                viewportWidth = vp.width.toFloat(),
                                viewportHeight = vp.height.toFloat(),
                                pageWidthUnits = contentW,
                                pageHeightUnits = contentH,
                            )
                            if (isVert && vLayout != null && latestAllowPullToAddPage && !latestIsWritingLockActive) {
                                val atBottom = vLayout.isAtBottomBoundary(
                                    panY = cameraState.panY,
                                    scale = cameraState.worldToScreenScale,
                                    viewportHeight = vp.height.toFloat(),
                                )
                                val dy = newCentroid.y - prevCentroid.y
                                if (atBottom && dy < 0f && zoomFactor == 1f) {
                                    verticalPullOverscrollPx.value = (verticalPullOverscrollPx.value - dy).coerceAtLeast(0f)
                                    val thresh = (vp.height.toFloat() * 0.14f).coerceAtLeast(90f)
                                    verticalPullAddProgress.value = (verticalPullOverscrollPx.value / thresh).coerceIn(0f, 1.4f)
                                } else if (dy > 0f && verticalPullOverscrollPx.value > 0f) {
                                    verticalPullOverscrollPx.value = (verticalPullOverscrollPx.value - dy).coerceAtLeast(0f)
                                    val thresh = (vp.height.toFloat() * 0.14f).coerceAtLeast(90f)
                                    verticalPullAddProgress.value = (verticalPullOverscrollPx.value / thresh).coerceIn(0f, 1.4f)
                                } else if (!atBottom) {
                                    verticalPullOverscrollPx.value = 0f
                                    verticalPullAddProgress.value = 0f
                                }
                            } else {
                                verticalPullOverscrollPx.value = 0f
                                verticalPullAddProgress.value = 0f
                            }
                        },
                        onPanZoomEnd = {
                            cameraState.endGesture()
                        },
                        onPanZoomEndWithVelocity = { flingVelocity ->
                            val vp = latestViewportSize
                            val vpW = vp.width.toFloat()
                            val vpH = vp.height.toFloat()
                            val vLayout = latestVerticalLayout
                            val isVert = latestScrollingDirection == ScrollingDirection.VERTICAL && vLayout != null
                            if (isVert && latestAllowPullToAddPage && !latestIsWritingLockActive && verticalPullAddProgress.value >= 1.0f) {
                                verticalPullOverscrollPx.value = 0f
                                verticalPullAddProgress.value = 0f
                                if (Build.VERSION.SDK_INT >= 30) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                }
                                latestOnSwipeAdd()
                            } else {
                                verticalPullOverscrollPx.value = 0f
                                verticalPullAddProgress.value = 0f
                            }
                            val contentW = if (isVert) vLayout!!.maxWidthUnits else latestPageW
                            val contentH = if (isVert) vLayout!!.totalHeightUnits else latestPageH
                            val target = cameraState.computeSettleTarget(
                                viewportWidth = vpW,
                                viewportHeight = vpH,
                                pageWidthUnits = contentW,
                                pageHeightUnits = contentH,
                            )
                            val bounds = ScrollFlingPhysics.computePanBounds(
                                scale = cameraState.worldToScreenScale,
                                viewportWidth = vpW,
                                viewportHeight = vpH,
                                contentWidthUnits = contentW,
                                contentHeightUnits = contentH,
                            )
                            val clampedVel = ScrollFlingPhysics.clampVelocity(
                                velocity = flingVelocity,
                                allowHorizontal = bounds.maxPanX > bounds.minPanX + 1f,
                            )
                            val shouldLaunchFling = target == null && ScrollFlingPhysics.shouldFling(clampedVel)
                            if (target != null) {
                                settleJob?.cancel()
                                val start = Offset(cameraState.panX, cameraState.panY)
                                settleJob = settleScope.launch {
                                    try {
                                        cameraState.beginAnimation()
                                        val anim = Animatable(start, Offset.VectorConverter)
                                        anim.animateTo(
                                            targetValue = target,
                                            animationSpec = com.archnote.core.designsystem.ArchNoteMotion.zoomSettle(),
                                        ) {
                                            cameraState.setPanForAnimation(value.x, value.y)
                                        }
                                    } finally {
                                        cameraState.endAnimation()
                                    }
                                }
                            } else if (shouldLaunchFling) {
                                settleJob?.cancel()
                                val start = Offset(
                                    cameraState.panX.coerceIn(bounds.minPanX, bounds.maxPanX),
                                    cameraState.panY.coerceIn(bounds.minPanY, bounds.maxPanY),
                                )
                                settleJob = settleScope.launch {
                                    try {
                                        cameraState.beginAnimation()
                                        val anim = Animatable(start, Offset.VectorConverter)
                                        anim.updateBounds(
                                            lowerBound = Offset(bounds.minPanX, bounds.minPanY),
                                            upperBound = Offset(bounds.maxPanX, bounds.maxPanY),
                                        )
                                        anim.animateDecay(
                                            initialVelocity = clampedVel,
                                            animationSpec = exponentialDecay(
                                                frictionMultiplier = ScrollFlingPhysics.DEFAULT_FRICTION_MULTIPLIER,
                                            ),
                                        ) {
                                            cameraState.setPanForAnimation(value.x, value.y)
                                        }
                                    } finally {
                                        cameraState.endAnimation()
                                    }
                                }
                            }
                        },
                        onSingleFingerTap = { pos ->
                            val worldPt = activePageTransform().screenToWorld(pos.x, pos.y)
                            if (latestOnSingleTapAt(worldPt)) {
                                // Record tap time so a quick second tap (double-tap) opens text-edit mode cleanly
                                lastBodyTapId.value = null
                                lastBodyTapMs.value = System.currentTimeMillis()
                            } else {
                                lastBodyTapId.value = null
                                lastBodyTapMs.value = 0L
                                latestOnSingleTap()
                            }
                        },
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
                        isMultiFingerTapUndoRedoEnabled = { latestMultiFingerUndoRedoEnabled },
                        isWritingLockActive = { latestIsWritingLockActive },
                        isTwoFingerPanAllowedInWritingLock = { latestAllowTwoFingerPanInWritingLock },
                        onCancelPanZoomVelocity = {
                            if (settleJob != null) {
                                settleJob?.cancel()
                                settleJob = null
                                cameraState.endAnimation()
                            }
                            verticalPullOverscrollPx.value = 0f
                            verticalPullAddProgress.value = 0f
                        },
                        getPageSwipeContext = {
                            val vp = latestViewportSize
                            val vpW = vp.width.toFloat()
                            val fitZoom = cameraState.computeFitZoom(
                                viewportWidth = vpW,
                                pageWidthUnits = latestPageW,
                            )
                            val (atLeft, atRight) = cameraState.horizontalBoundaryFlags(
                                viewportWidth = vpW,
                                pageWidthUnits = latestPageW,
                            )
                            InputRouterState.PageSwipeContext(
                                viewportWidthPx = vpW,
                                zoom = cameraState.zoom,
                                fitZoom = fitZoom,
                                atLeftBoundary = atLeft,
                                atRightBoundary = atRight,
                                pageIndex = latestPageIndex,
                                pageCount = latestPageCount,
                                allowPullToAddPage = latestAllowPullToAddPage,
                            )
                        },
                        onPageSwipeVisualUpdate = { visual ->
                            val prevOffset = pageSwipeVisualState.value.offsetXPx
                            pageSwipeVisualState.value = visual
                            if (visual.offsetXPx == 0f && prevOffset != 0f) {
                                swipeSlideJob?.cancel()
                                swipeSlideJob = settleScope.launch {
                                    swipeSlideAnim.snapTo(prevOffset)
                                    swipeSlideAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = com.archnote.core.designsystem.ArchNoteMotion.zoomSettle(),
                                    )
                                }
                            } else if (visual.offsetXPx != 0f) {
                                swipeSlideJob?.cancel()
                            }
                        },
                        onPageSwipeAction = { action ->
                            val vpW = latestViewportSize.width.toFloat().coerceAtLeast(320f)
                            when (action) {
                                PageSwipeAction.PREVIOUS_PAGE -> {
                                    latestOnSwipePrev()
                                    swipeSlideJob?.cancel()
                                    swipeSlideJob = settleScope.launch {
                                        swipeSlideAnim.snapTo(-vpW * 0.22f)
                                        swipeSlideAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = com.archnote.core.designsystem.ArchNoteMotion.zoomSettle(),
                                        )
                                    }
                                }
                                PageSwipeAction.NEXT_PAGE -> {
                                    latestOnSwipeNext()
                                    swipeSlideJob?.cancel()
                                    swipeSlideJob = settleScope.launch {
                                        swipeSlideAnim.snapTo(vpW * 0.22f)
                                        swipeSlideAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = com.archnote.core.designsystem.ArchNoteMotion.zoomSettle(),
                                        )
                                    }
                                }
                                PageSwipeAction.ADD_NEW_PAGE -> {
                                    if (Build.VERSION.SDK_INT >= 30) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                    }
                                    latestOnSwipeAdd()
                                    swipeSlideJob?.cancel()
                                    swipeSlideJob = settleScope.launch {
                                        swipeSlideAnim.snapTo(vpW * 0.25f)
                                        swipeSlideAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = com.archnote.core.designsystem.ArchNoteMotion.zoomSettle(),
                                        )
                                    }
                                }
                                PageSwipeAction.NONE -> Unit
                            }
                        },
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
                            wetController.clear()
                        },
                        onCommitSnappedShape = { snapped ->
                            snapPreviewState.value = null
                            val rev = latestRevision
                            val targetPageId = wetController.activePageId ?: latestPageId
                            val display = runCatching { latestOnShapeSnapped(snapped) }.getOrNull()
                            if (display != null) {
                                addOptimisticStrokes(
                                    targetPageId = targetPageId,
                                    items = listOf(PendingWetStroke.fromStroke(display, InkLayer.INK, rev)),
                                )
                                true
                            } else {
                                false
                            }
                        },
                        onFallbackHoldStroke = { rawWorldPoints ->
                            if (rawWorldPoints.size >= 2) {
                                val rev = latestRevision
                                val targetPageId = wetController.activePageId ?: latestPageId
                                val fallbackStroke = runCatching {
                                    GeometryStrokeFactory.createPolylineStroke(rawWorldPoints, latestWetBrush)
                                }.getOrNull()
                                if (fallbackStroke != null) {
                                    val committed = dispatchFinishedWetStrokes(
                                        strokes = listOf(fallbackStroke),
                                        targetPageId = targetPageId,
                                        onStrokesFinishedForPage = latestOnFinishedForPage,
                                        onStrokesFinished = latestOnFinished,
                                    )
                                    if (committed != null) {
                                        addOptimisticStrokes(
                                            targetPageId = targetPageId,
                                            items = committed.map { s ->
                                                PendingWetStroke.fromStroke(s, InkLayer.INK, rev)
                                            },
                                        )
                                    }
                                }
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
                                val curStyle = latestActiveLineStyle
                                val curColorArgb = latestActiveStrokeColor.toArgb()
                                val curWidthUnits = latestActiveStrokeWidth
                                val needsDashPath = (curStyle == LineStyle.DASHED || curStyle == LineStyle.DASH_DOT)
                                val pts = if (needsDashPath) GeometryStrokeFactory.strokeInputPoints(displayStroke) else null
                                addOptimisticStrokes(
                                    targetPageId = latestPageId,
                                    items = listOf(
                                        PendingWetStroke.fromStroke(
                                            stroke = displayStroke,
                                            layer = InkLayer.INK,
                                            submittedAtRevision = rev,
                                            lineStyle = if (needsDashPath) curStyle else LineStyle.SOLID,
                                            displayColorArgb = curColorArgb,
                                            strokeWidthUnits = curWidthUnits,
                                            dashPolyline = pts,
                                        ),
                                    ),
                                )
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

        // Vertical pull-past-bottom "+ Release for new page" affordance
        val vPullProg = verticalPullAddProgress.value
        if (isVerticalMode && allowPullToAddPage && !isWritingLockActive && vPullProg > 0.14f) {
            val armed = vPullProg >= 1.0f
            val pillBg = if (armed) archColors.primary else archColors.surfacePopover
            val pillFg = if (armed) archColors.onPrimary else archColors.onSurface
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 112.dp)
                    .graphicsLayer { alpha = (vPullProg * 1.4f).coerceIn(0f, 1f) }
                    .clip(RoundedCornerShape(20.dp))
                    .background(pillBg)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    text = if (armed) "+ Release for new page" else "+ Pull up for new page",
                    style = ArchNoteTypography.labelMedium,
                    color = pillFg,
                )
            }
        }

        // Fast-Scroll Edge Scrubber in Vertical Mode (auto-fades after 1.5s idle, shows "Page X / N" pill while dragging)
        if (isVerticalMode && verticalStackLayout != null && pageCount > 1 && !isWritingLockActive && viewportHeightPx > 0f) {
            VerticalFastScrollScrubber(
                verticalStackLayout = verticalStackLayout,
                cameraState = cameraState,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                pageCount = pageCount,
                xdpi = xdpi,
                onScrubStart = {
                    if (settleJob != null) {
                        settleJob?.cancel()
                        settleJob = null
                    }
                    cameraState.beginAnimation()
                },
                onScrubEnd = {
                    cameraState.endAnimation()
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(top = 76.dp, bottom = 96.dp, end = 6.dp),
            )
        }

        // Sleek edge swipe / overscroll pill indicator ("+ Release for new page", "‹ Previous", "Next ›")
        val swipeVisual = pageSwipeVisualState.value
        val showEdgePill = swipeVisual.direction == PageSwipeDirection.TO_ADD_PAGE ||
            (swipeVisual.isOverscrollMode && swipeVisual.direction != PageSwipeDirection.NONE)
        if (showEdgePill && swipeVisual.progress > 0.12f) {
            val isLeftEdge = swipeVisual.direction == PageSwipeDirection.TO_PREVIOUS
            val pillLabel = when (swipeVisual.direction) {
                PageSwipeDirection.TO_ADD_PAGE ->
                    if (swipeVisual.isArmedToCommit) "+ Release for new page" else "+ Pull for new page"
                PageSwipeDirection.TO_PREVIOUS ->
                    if (swipeVisual.isArmedToCommit) "‹ Release for previous" else "‹ Previous page"
                PageSwipeDirection.TO_NEXT ->
                    if (swipeVisual.isArmedToCommit) "Release for next ›" else "Next page ›"
                PageSwipeDirection.NONE -> ""
            }
            val pillBg = if (swipeVisual.isArmedToCommit) archColors.primary else archColors.surfacePopover
            val pillFg = if (swipeVisual.isArmedToCommit) archColors.onPrimary else archColors.onSurface
            Box(
                modifier = Modifier
                    .align(if (isLeftEdge) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 20.dp)
                    .graphicsLayer {
                        alpha = (swipeVisual.progress * 1.4f).coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape(20.dp))
                    .background(pillBg)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(
                    text = pillLabel,
                    style = ArchNoteTypography.labelMedium,
                    color = pillFg,
                )
            }
        }
    }
}

/**
 * Single-dispatch router for finished wet strokes.
 *
 * When [onStrokesFinishedForPage] is provided, it is the sole handler — a `null` return value
 * signals that the stroke was intentionally discarded (e.g. Scribble-to-Erase) and MUST NOT
 * fall through to [onStrokesFinished].
 */
fun <T> dispatchFinishedWetStrokes(
    strokes: List<T>,
    targetPageId: String,
    onStrokesFinishedForPage: ((List<T>, String) -> List<T>?)?,
    onStrokesFinished: (List<T>) -> List<T>?,
): List<T>? = if (onStrokesFinishedForPage != null) {
    onStrokesFinishedForPage(strokes, targetPageId)
} else {
    onStrokesFinished(strokes)
}

@Composable
private fun VerticalFastScrollScrubber(
    verticalStackLayout: VerticalStackLayout,
    cameraState: CameraState,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    pageCount: Int,
    xdpi: Float,
    onScrubStart: () -> Unit,
    onScrubEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val archColors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val scrubberAlpha = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var livePageNumber by remember { mutableStateOf(1) }
    var lastPanY by remember { mutableFloatStateOf(cameraState.panY) }
    val latestOnStart by rememberUpdatedState(onScrubStart)
    val latestOnEnd by rememberUpdatedState(onScrubEnd)
    val latestLayout by rememberUpdatedState(verticalStackLayout)
    val latestVpW by rememberUpdatedState(viewportWidthPx)
    val latestVpH by rememberUpdatedState(viewportHeightPx)

    // Auto-reveal on scroll/drag and auto-fade out cleanly after 1.5 s idle
    LaunchedEffect(cameraState, isDragging) {
        if (isDragging) {
            scrubberAlpha.animateTo(1f, tween(durationMillis = 120))
            return@LaunchedEffect
        }
        snapshotFlow { cameraState.panY }
            .collect { currentPanY ->
                if (kotlin.math.abs(currentPanY - lastPanY) > 1.5f) {
                    lastPanY = currentPanY
                    val dom = latestLayout.dominantPageIndex(
                        viewportHeightPx = latestVpH,
                        scale = cameraState.worldToScreenScale,
                        panY = currentPanY,
                    )
                    livePageNumber = (dom + 1).coerceIn(1, pageCount)
                    scrubberAlpha.snapTo(1f)
                }
            }
    }

    LaunchedEffect(lastPanY, isDragging) {
        if (!isDragging && scrubberAlpha.value > 0f) {
            delay(SCRUBBER_IDLE_FADE_MS)
            scrubberAlpha.animateTo(0f, tween(durationMillis = 260))
        }
    }

    BoxWithConstraints(
        modifier = modifier.width(148.dp),
        contentAlignment = Alignment.TopEnd,
    ) {
        val trackHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val thumbHeightDp = 44.dp
        val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
        val usableTrackPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)

        // Compute normalized scroll fraction in [0..1] (read in draw/offset phases for zero jank)
        fun currentFraction(): Float {
            val bounds = ScrollFlingPhysics.computePanBounds(
                scale = cameraState.worldToScreenScale,
                viewportWidth = latestVpW,
                viewportHeight = latestVpH,
                contentWidthUnits = latestLayout.maxWidthUnits,
                contentHeightUnits = latestLayout.totalHeightUnits,
            )
            return bounds.scrollFraction(cameraState.panY)
        }

        fun scrubToLocalY(localY: Float) {
            val bounds = ScrollFlingPhysics.computePanBounds(
                scale = cameraState.worldToScreenScale,
                viewportWidth = latestVpW,
                viewportHeight = latestVpH,
                contentWidthUnits = latestLayout.maxWidthUnits,
                contentHeightUnits = latestLayout.totalHeightUnits,
            )
            if (bounds.maxScrollY <= 1f) return
            val frac = ((localY - thumbHeightPx * 0.5f) / usableTrackPx).coerceIn(0f, 1f)
            val nextPanY = bounds.scrollYToPanY(frac * bounds.maxScrollY)
            cameraState.setPanForAnimation(cameraState.panX, nextPanY)
            lastPanY = nextPanY
            val dom = latestLayout.dominantPageIndex(
                viewportHeightPx = latestVpH,
                scale = cameraState.worldToScreenScale,
                panY = nextPanY,
            )
            livePageNumber = (dom + 1).coerceIn(1, pageCount)
        }

        // Slim 28 dp right-edge hit zone only: leaves left 120 dp completely pass-through for canvas writing
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(28.dp)
                .fillMaxHeight()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val me = currentEvent.motionEvent
                        if (down.type == androidx.compose.ui.input.pointer.PointerType.Touch && me != null) {
                            val idx = me.findPointerIndex(down.id.value.toInt()).takeIf { it in 0 until me.pointerCount } ?: 0
                            val majorMm = WritingLockPolicy.touchMajorPxToMm(me.getTouchMajor(idx), xdpi)
                            val minorMm = WritingLockPolicy.touchMajorPxToMm(me.getTouchMinor(idx), xdpi)
                            val isPalm = WritingLockPolicy.isPalmContact(
                                touchMajorMm = majorMm,
                                touchMinorMm = minorMm,
                                isToolTypePalm = me.getToolType(idx) == 5,
                                isCanceled = false,
                            )
                            if (isPalm) return@awaitEachGesture
                        }
                        // Only capture when scrubber is visible OR pointer lands directly on the thumb area
                        val thumbTopPx = currentFraction() * usableTrackPx
                        val onThumb = down.position.y in (thumbTopPx - 24f)..(thumbTopPx + thumbHeightPx + 24f)
                        if (scrubberAlpha.value < 0.05f && !onThumb) {
                            return@awaitEachGesture
                        }
                        down.consume()
                        isDragging = true
                        latestOnStart()
                        scrubToLocalY(down.position.y)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                change.consume()
                                scrubToLocalY(change.position.y)
                            }
                        } finally {
                            isDragging = false
                            latestOnEnd()
                        }
                    }
                },
        ) {
            // Slim low-profile thumb pill
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val yPx = (currentFraction() * usableTrackPx).roundToInt()
                        IntOffset(0, yPx)
                    }
                    .graphicsLayer { alpha = if (isDragging) 1f else scrubberAlpha.value }
                    .width(if (isDragging) 8.dp else 5.dp)
                    .height(thumbHeightDp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        if (isDragging) {
                            archColors.primary
                        } else {
                            archColors.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                    ),
            )
        }

        // Crisp "Page 4 / 24" floating pill shown beside the thumb while scrubbing
        if (isDragging) {
            val pillHeightPx = with(density) { 30.dp.toPx() }
            val thumbCenterY = currentFraction() * usableTrackPx + thumbHeightPx * 0.5f
            val pillTopY = (thumbCenterY - pillHeightPx * 0.5f).coerceIn(0f, (trackHeightPx - pillHeightPx).coerceAtLeast(0f))
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val xShift = with(density) { (-34).dp.roundToPx() }
                        IntOffset(xShift, pillTopY.roundToInt())
                    }
                    .clip(RoundedCornerShape(15.dp))
                    .background(archColors.surfacePopover)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "Page $livePageNumber / $pageCount",
                    style = ArchNoteTypography.labelMedium,
                    color = archColors.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

private const val PDF_HIGH_DPI_TILE_SETTLE_DELAY_MS = 120L
private const val SCRUBBER_IDLE_FADE_MS = 1500L

private enum class ActiveExternalHandle {
    NONE,
    MOVE,
    SELECTED_BODY_MOVE,
    STICKY_HEADER_MOVE,
    ROTATE,
    PARAMETRIC,
    LABEL_TAP,
    MATH_PREVIEW_TAP,
}

fun drawPlacedImageNative(
    nativeCanvas: android.graphics.Canvas,
    bitmap: android.graphics.Bitmap,
    img: RenderImageItem,
    mat: AndroidMatrix,
    clipPath: AndroidPath,
    destRect: AndroidRectF,
    paint: AndroidPaint,
) {
    val cx = img.x + img.width * 0.5f
    val cy = img.y + img.height * 0.5f
    val hw = img.width * 0.5f
    val hh = img.height * 0.5f
    val srcRect = ImageGeometry.fullSourceRectInFrameLocal(img.width, img.height, img.crop)

    nativeCanvas.withSave {
        concat(mat)
        translate(cx, cy)
        if (img.rotationDeg != 0f) rotate(img.rotationDeg)

        val poly = img.crop.freehandPolygon
        if (poly != null && poly.size >= 3) {
            val fullW = srcRect.width
            val fullH = srcRect.height
            clipPath.reset()
            poly.forEachIndexed { idx, p ->
                val lx = srcRect.left + p.x * fullW
                val ly = srcRect.top + p.y * fullH
                if (idx == 0) clipPath.moveTo(lx, ly) else clipPath.lineTo(lx, ly)
            }
            clipPath.close()
            clipPath(clipPath)
        } else {
            clipRect(-hw, -hh, hw, hh)
        }

        val fitRect = ImageGeometry.fitDestRectPreservingAspect(srcRect, bitmap.width, bitmap.height)
        destRect.set(fitRect.left, fitRect.top, fitRect.right, fitRect.bottom)
        drawBitmap(bitmap, null, destRect, paint)
    }
}

private fun computeRotationHandleScreen(
    tl: Offset,
    br: Offset,
    handleItemsWorld: ImmutableList<RenderHandleItem>,
    isSingleImageSelected: Boolean,
    dragOffsetWorld: Point2D,
    rotationHandleWorld: Point2D?,
    showExternalControls: Boolean,
    pageTransform: PageViewportTransform,
    viewportWidth: Float,
    viewportHeight: Float,
    densityPx: Float,
): Pair<Offset, Offset> {
    val marginPx = 24f * densityPx
    val maxX = (viewportWidth - marginPx).coerceAtLeast(marginPx)
    val maxY = (viewportHeight - marginPx).coerceAtLeast(marginPx)
    if (isSingleImageSelected && handleItemsWorld.size == 4) {
        val c0 = pageTransform.worldToScreenOffset(
            handleItemsWorld[0].positionWorld.x + dragOffsetWorld.x,
            handleItemsWorld[0].positionWorld.y + dragOffsetWorld.y,
        )
        val c1 = pageTransform.worldToScreenOffset(
            handleItemsWorld[1].positionWorld.x + dragOffsetWorld.x,
            handleItemsWorld[1].positionWorld.y + dragOffsetWorld.y,
        )
        val c2 = pageTransform.worldToScreenOffset(
            handleItemsWorld[2].positionWorld.x + dragOffsetWorld.x,
            handleItemsWorld[2].positionWorld.y + dragOffsetWorld.y,
        )
        val c3 = pageTransform.worldToScreenOffset(
            handleItemsWorld[3].positionWorld.x + dragOffsetWorld.x,
            handleItemsWorld[3].positionWorld.y + dragOffsetWorld.y,
        )
        val topMid = Offset((c0.x + c1.x) * 0.5f, (c0.y + c1.y) * 0.5f)
        val botMid = Offset((c3.x + c2.x) * 0.5f, (c3.y + c2.y) * 0.5f)
        val vx = topMid.x - botMid.x
        val vy = topMid.y - botMid.y
        val len = kotlin.math.hypot(vx.toDouble(), vy.toDouble()).toFloat().coerceAtLeast(1e-3f)
        val offsetPx = 38f * densityPx
        val rx = (topMid.x + (vx / len) * offsetPx).coerceIn(marginPx, maxX)
        val ry = (topMid.y + (vy / len) * offsetPx).coerceIn(marginPx, maxY)
        return topMid to Offset(rx, ry)
    }
    val topCenter = Offset((tl.x + br.x) * 0.5f, tl.y)
    val rotScreen = if (showExternalControls || rotationHandleWorld == null) {
        Offset(topCenter.x.coerceIn(marginPx, maxX), (tl.y - 38f * densityPx).coerceIn(marginPx, maxY))
    } else {
        pageTransform.worldToScreenOffset(
            rotationHandleWorld.x + dragOffsetWorld.x,
            rotationHandleWorld.y + dragOffsetWorld.y,
        )
    }
    return topCenter to rotScreen
}

private fun placeBadgeRectAvoidingExclusions(
    preferredLeft: Float,
    preferredTop: Float,
    badgeW: Float,
    badgeH: Float,
    altBelowTop: Float,
    viewportW: Float,
    viewportH: Float,
    exclusions: List<Rect>,
    marginPx: Float,
): Offset {
    val maxX = (viewportW - badgeW - marginPx).coerceAtLeast(marginPx)
    val maxY = (viewportH - badgeH - marginPx).coerceAtLeast(marginPx)
    fun overlapsAny(l: Float, t: Float): Rect? {
        val r = l + badgeW
        val b = t + badgeH
        for (i in exclusions.indices) {
            val ex = exclusions[i]
            if (l < ex.right + marginPx && r + marginPx > ex.left && t < ex.bottom + marginPx && b + marginPx > ex.top) {
                return ex
            }
        }
        return null
    }

    val cand1X = preferredLeft.coerceIn(marginPx, maxX)
    val cand1Y = preferredTop.coerceIn(marginPx, maxY)
    val hit1 = overlapsAny(cand1X, cand1Y) ?: return Offset(cand1X, cand1Y)

    val cand2Y = altBelowTop.coerceIn(marginPx, maxY)
    if (overlapsAny(cand1X, cand2Y) == null) return Offset(cand1X, cand2Y)

    val aboveExY = (hit1.top - badgeH - marginPx).coerceIn(marginPx, maxY)
    if (overlapsAny(cand1X, aboveExY) == null) return Offset(cand1X, aboveExY)

    val belowExY = (hit1.bottom + marginPx).coerceIn(marginPx, maxY)
    if (overlapsAny(cand1X, belowExY) == null) return Offset(cand1X, belowExY)

    val leftExX = (hit1.left - badgeW - marginPx).coerceIn(marginPx, maxX)
    if (overlapsAny(leftExX, cand1Y) == null) return Offset(leftExX, cand1Y)

    val rightExX = (hit1.right + marginPx).coerceIn(marginPx, maxX)
    if (overlapsAny(rightExX, cand1Y) == null) return Offset(rightExX, cand1Y)

    return Offset(cand1X, cand1Y)
}

fun drawDashedPolylineNative(
    nativeCanvas: android.graphics.Canvas,
    pts: List<Point2D>,
    lineStyle: LineStyle,
    strokeWidthUnits: Float,
    colorArgb: Int,
    dashPath: AndroidPath,
    dashPaint: AndroidPaint,
    cache: HashMap<Long, AndroidDashPathEffect>,
) {
    if (pts.size < 2 || !strokeWidthUnits.isFinite()) return
    dashPath.reset()
    var added = 0
    for (i in pts.indices) {
        val p = pts[i]
        if (!p.x.isFinite() || !p.y.isFinite()) continue
        if (added == 0) dashPath.moveTo(p.x, p.y) else dashPath.lineTo(p.x, p.y)
        added++
    }
    if (added < 2) return
    val w = strokeWidthUnits.coerceAtLeast(1.0f)
    val key = (lineStyle.ordinal.toLong() shl 32) or (w * 100f).toLong()
    val effect = cache.getOrPut(key) {
        val intervals = DashedStrokeGeometry.dashIntervals(lineStyle, w)
            ?: floatArrayOf(7.5f * w, 4.5f * w)
        AndroidDashPathEffect(intervals, 0f)
    }
    dashPaint.color = colorArgb
    dashPaint.strokeWidth = w
    dashPaint.pathEffect = effect
    nativeCanvas.drawPath(dashPath, dashPaint)
}

fun drawShapeFillNative(
    nativeCanvas: android.graphics.Canvas,
    item: RenderShapeFillItem,
    path: AndroidPath,
    paint: AndroidPaint,
) {
    val pts = item.polygon
    if (pts.size < 3) return
    path.reset()
    var added = 0
    for (i in pts.indices) {
        val p = pts[i]
        if (!p.x.isFinite() || !p.y.isFinite()) continue
        if (added == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        added++
    }
    if (added < 3) return
    path.close()
    paint.color = item.fillDisplayArgb
    nativeCanvas.drawPath(path, paint)
}
