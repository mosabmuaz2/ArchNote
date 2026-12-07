package com.archnote.core.ink

import android.graphics.Matrix as AndroidMatrix
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix as ComposeMatrix
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D

/**
 * Single source of truth for mapping between screen pixels (`sx, sy`) and page world coordinates
 * (`wx, wy` in `0.1 mm` units, where `(0, 0)` is the top-left of the paper sheet).
 *
 * Every coordinate consumer in ArchNote derives from this exact transform:
 * - Paper & template rendering (`PaperTemplateRenderer`)
 * - Wet ink (`InProgressStrokes.pointerEventToWorldTransform`)
 * - Dry ink (`Canvas.concat(worldToScreenMatrix)` + `CanvasStrokeRenderer.draw`)
 * - Stroke eraser hit-testing (`StrokeEraserEngine`)
 * - Lasso hit-testing, selection overlay, and live translation drag
 */
@Immutable
data class PageViewportTransform(
    val pageLeftPx: Float,
    val pageTopPx: Float,
    val pxPerUnit: Float,
    val zoom: Float,
    val pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
    val pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
) {
    /** Screen pixels per world unit (`0.1 mm`). */
    val scale: Float
        get() = (zoom * pxPerUnit).coerceAtLeast(MIN_SCALE)

    val pageWidthPx: Float
        get() = pageWidthUnits * scale

    val pageHeightPx: Float
        get() = pageHeightUnits * scale

    val pageRightPx: Float
        get() = pageLeftPx + pageWidthPx

    val pageBottomPx: Float
        get() = pageTopPx + pageHeightPx

    fun screenToWorld(sx: Float, sy: Float): Point2D {
        val s = scale
        return Point2D(
            x = (sx - pageLeftPx) / s,
            y = (sy - pageTopPx) / s,
        )
    }

    fun worldToScreen(wx: Float, wy: Float): Point2D {
        val s = scale
        return Point2D(
            x = wx * s + pageLeftPx,
            y = wy * s + pageTopPx,
        )
    }

    fun worldToScreenOffset(wx: Float, wy: Float): Offset {
        val s = scale
        return Offset(
            x = wx * s + pageLeftPx,
            y = wy * s + pageTopPx,
        )
    }

    /**
     * Reprojects a page-local world point from `this` transform into [target]'s page-local world
     * space via exact screen-space invariance (`target.worldToScreen(out) == this.worldToScreen(point)`).
     */
    fun reprojectPointTo(point: Point2D, target: PageViewportTransform): Point2D {
        val screenPt = worldToScreen(point.x, point.y)
        return target.screenToWorld(screenPt.x, screenPt.y)
    }

    /**
     * Projects a world-space text box origin and dimensions ONCE into exact screen pixels —
     * single source of truth matching dry ink with zero density or double-pan parallax.
     */
    fun projectTextBoxScreenRect(
        worldX: Float,
        worldY: Float,
        widthUnits: Float,
        heightUnits: Float,
    ): com.archnote.core.sketch.Rect2D {
        val tl = worldToScreen(worldX, worldY)
        val br = worldToScreen(worldX + widthUnits, worldY + heightUnits)
        return com.archnote.core.sketch.Rect2D(tl.x, tl.y, br.x, br.y)
    }

    /**
     * Projects a world-space engineering stamp label anchor (with optional live lasso drag offset)
     * ONCE into exact screen pixels for drawing on an untransformed screen-space canvas.
     */
    fun projectStampLabelScreen(
        worldX: Float,
        worldY: Float,
        dragOffsetWorldX: Float = 0f,
        dragOffsetWorldY: Float = 0f,
    ): Point2D = worldToScreen(worldX + dragOffsetWorldX, worldY + dragOffsetWorldY)

    /**
     * Populates [out] with the affine transform mapping page world coordinates -> screen pixels:
     * `sx = wx * scale + pageLeftPx`, `sy = wy * scale + pageTopPx`.
     */
    fun populateWorldToScreenMatrix(out: AndroidMatrix) {
        populateWorldToScreen(out, scale, pageLeftPx, pageTopPx)
    }

    /**
     * Exact mathematical inverse of [populateWorldToScreenMatrix] mapping screen pixels -> page world
     * coordinates (`0.1 mm` units): `wx = (sx - pageLeftPx) / scale`, `wy = (sy - pageTopPx) / scale`.
     * Computed in full `Float` precision with zero rounding truncation.
     */
    fun populateScreenToWorldMatrix(out: AndroidMatrix) {
        populateScreenToWorld(out, scale, pageLeftPx, pageTopPx)
    }

    /**
     * Populates [out] with the affine transform mapping world coordinates translated by
     * `(dxWorld, dyWorld)` -> screen pixels (used during live Lasso drag).
     */
    fun populateSelectedMoveMatrix(out: AndroidMatrix, dxWorld: Float, dyWorld: Float) {
        populateWorldToScreen(out, scale, pageLeftPx, pageTopPx)
        out.preTranslate(dxWorld, dyWorld)
    }

    /**
     * Single-source-of-truth Compose [ComposeMatrix] mapping page world coordinates -> screen pixels:
     * `sx = wx * scale + pageLeftPx`, `sy = wy * scale + pageTopPx`.
     */
    fun toWorldToScreenComposeMatrix(): ComposeMatrix =
        buildWorldToScreenComposeMatrix(scale, pageLeftPx, pageTopPx)

    /**
     * Exact mathematical inverse of [toWorldToScreenComposeMatrix] mapping screen pixels -> page
     * world coordinates (`wx = (sx - pageLeftPx) / scale`, `wy = (sy - pageTopPx) / scale`).
     */
    fun toScreenToWorldComposeMatrix(): ComposeMatrix =
        buildPointerEventToWorldComposeMatrix(scale, pageLeftPx, pageTopPx)

    /**
     * Populates an existing [ComposeMatrix] IN PLACE with the exact screen-to-world transform
     * (`wx = (sx - pageLeftPx) / scale`, `wy = (sy - pageTopPx) / scale`).
     *
     * Mutating a single remembered [ComposeMatrix] in place guarantees that Jetpack Ink's
     * `InProgressStrokes` (whose internal `pointerInput` coroutine retains the initial
     * `FloatArray` reference across camera zoom/pan updates) ALWAYS reads the live
     * [PageViewportTransform] on every `ACTION_DOWN` with sub-pixel parity (`< 0.25 px`).
     */
    fun populateScreenToWorldComposeMatrix(out: ComposeMatrix) {
        val invS = 1f / scale.coerceAtLeast(MIN_SCALE)
        out.reset()
        out.values[ComposeMatrix.ScaleX] = invS
        out.values[ComposeMatrix.ScaleY] = invS
        out.values[ComposeMatrix.TranslateX] = -pageLeftPx * invS
        out.values[ComposeMatrix.TranslateY] = -pageTopPx * invS
    }

    /**
     * Exact algebraic inverse of [populateWorldToScreenMatrix] for `InProgressStrokes`:
     * `wx = (sx - pageLeftPx) / scale`, `wy = (sy - pageTopPx) / scale`.
     */
    fun toPointerEventToWorldComposeMatrix(): ComposeMatrix =
        toScreenToWorldComposeMatrix()

    companion object {
        const val MIN_SCALE: Float = 1e-4f
        const val DEFAULT_ZOOMED_EDGE_PADDING_PX: Float = 32f
        const val DEFAULT_TOP_MARGIN_PX: Float = 112f
        const val DEFAULT_BOTTOM_MARGIN_PX: Float = 168f

        /**
         * GoodNotes / Honor Notes style viewport pan clamping:
         * - When scaled page width <= viewportWidth: auto-centers horizontally (no side voids).
         * - When zoomed in (page width > viewportWidth): clamps panX so the page cannot be pushed
         *   outside the viewport beyond a subtle [horizontalEdgePaddingPx] writing margin.
         * - Vertically: clamps panY within comfortable top/bottom chrome margins so the page cannot
         *   be dragged off-screen into empty dark voids.
         */
        fun clampPan(
            panX: Float,
            panY: Float,
            scale: Float,
            viewportWidth: Float,
            viewportHeight: Float,
            pageWidthUnits: Float,
            pageHeightUnits: Float,
            horizontalEdgePaddingPx: Float = DEFAULT_ZOOMED_EDGE_PADDING_PX,
            topMarginPx: Float = DEFAULT_TOP_MARGIN_PX,
            bottomMarginPx: Float = DEFAULT_BOTTOM_MARGIN_PX,
        ): Offset {
            if (viewportWidth <= 0f || viewportHeight <= 0f) return Offset(panX, panY)
            val safeScale = scale.coerceAtLeast(MIN_SCALE)
            val pageScreenW = pageWidthUnits * safeScale
            val pageScreenH = pageHeightUnits * safeScale

            val clampedX = if (pageScreenW <= viewportWidth) {
                (viewportWidth - pageScreenW) * 0.5f
            } else {
                val padX = horizontalEdgePaddingPx.coerceIn(0f, viewportWidth * 0.08f)
                panX.coerceIn(viewportWidth - pageScreenW - padX, padX)
            }

            val effTop = topMarginPx.coerceAtMost(viewportHeight * 0.14f)
            val effBottom = bottomMarginPx.coerceAtMost(viewportHeight * 0.18f)
            val clampedY = if (pageScreenH + effTop + effBottom <= viewportHeight) {
                val centeredY = ((viewportHeight - pageScreenH) * 0.5f).coerceAtLeast(effTop)
                panY.coerceIn(effTop, centeredY)
            } else {
                val minY = viewportHeight - pageScreenH - effBottom
                val maxY = effTop
                panY.coerceIn(minY, maxY)
            }

            return Offset(clampedX, clampedY)
        }

        fun populateWorldToScreen(
            out: AndroidMatrix,
            scale: Float,
            pageLeftPx: Float,
            pageTopPx: Float,
        ) {
            val safeScale = scale.coerceAtLeast(MIN_SCALE)
            out.reset()
            out.postScale(safeScale, safeScale)
            out.postTranslate(pageLeftPx, pageTopPx)
        }

        fun populateScreenToWorld(
            out: AndroidMatrix,
            scale: Float,
            pageLeftPx: Float,
            pageTopPx: Float,
        ) {
            val invS = 1f / scale.coerceAtLeast(MIN_SCALE)
            out.reset()
            out.postTranslate(-pageLeftPx, -pageTopPx)
            out.postScale(invS, invS)
        }

        fun buildWorldToScreenComposeMatrix(
            scale: Float,
            pageLeftPx: Float,
            pageTopPx: Float,
        ): ComposeMatrix {
            val safeScale = scale.coerceAtLeast(MIN_SCALE)
            val m = ComposeMatrix()
            m.values[ComposeMatrix.ScaleX] = safeScale
            m.values[ComposeMatrix.ScaleY] = safeScale
            m.values[ComposeMatrix.TranslateX] = pageLeftPx
            m.values[ComposeMatrix.TranslateY] = pageTopPx
            return m
        }

        fun buildPointerEventToWorldComposeMatrix(
            scale: Float,
            pageLeftPx: Float,
            pageTopPx: Float,
        ): ComposeMatrix {
            val invS = 1f / scale.coerceAtLeast(MIN_SCALE)
            val m = ComposeMatrix()
            m.values[ComposeMatrix.ScaleX] = invS
            m.values[ComposeMatrix.ScaleY] = invS
            m.values[ComposeMatrix.TranslateX] = -pageLeftPx * invS
            m.values[ComposeMatrix.TranslateY] = -pageTopPx * invS
            return m
        }

        /**
         * Computes a centered fit-to-width [PageViewportTransform] for a portrait or landscape page.
         */
        fun fitPageToWidth(
            viewportWidth: Float,
            viewportHeight: Float,
            pxPerUnit: Float,
            pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
            horizontalPaddingPx: Float = 48f,
            topPaddingPx: Float = 96f,
        ): PageViewportTransform {
            val safePxPerUnit = pxPerUnit.coerceAtLeast(MIN_SCALE)
            val availableWidth = (viewportWidth - horizontalPaddingPx * 2f).coerceAtLeast(100f)
            val fitZoom = (availableWidth / (pageWidthUnits * safePxPerUnit))
                .coerceIn(CameraState.MIN_ZOOM, CameraState.MAX_ZOOM)
            val scaledW = pageWidthUnits * fitZoom * safePxPerUnit
            val pageLeft = (viewportWidth - scaledW) * 0.5f
            val pageTop = topPaddingPx.coerceAtMost(viewportHeight * 0.15f)
            return PageViewportTransform(
                pageLeftPx = pageLeft,
                pageTopPx = pageTop,
                pxPerUnit = safePxPerUnit,
                zoom = fitZoom,
                pageWidthUnits = pageWidthUnits,
                pageHeightUnits = pageHeightUnits,
            )
        }
    }
}

/**
 * Viewport camera state for world (0.1 mm) <-> screen (px) transforms (PROJECT_SPEC §4.1).
 * Zoom 1.0f = 1:1 true physical size (`pxPerUnit = displayXdpi / 254f`).
 * Read inside draw/graphicsLayer phases only to guarantee zero recompositions during pan/zoom (Law P-2).
 */
@Stable
class CameraState(
    val pxPerUnit: Float,
    initialZoom: Float = 1.0f,
    initialPanX: Float = 0f,
    initialPanY: Float = 0f,
) {
    var zoom by mutableFloatStateOf(initialZoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
        private set
    var panX by mutableFloatStateOf(initialPanX)
        private set
    var panY by mutableFloatStateOf(initialPanY)
        private set

    var isGesturing by mutableStateOf(false)
        private set

    var isAnimating by mutableStateOf(false)
        private set

    var isZoomLocked by mutableStateOf(false)
        private set

    // Increments whenever zoom changes (or pinch attempted while locked) to trigger the transient zoom pill
    var zoomIndicatorTrigger by mutableLongStateOf(0L)
        private set

    // Snapshot version of the settled camera transform so InProgressStrokes updates only on settle
    var settledVersion by mutableLongStateOf(0L)
        private set

    fun toggleZoomLock() {
        isZoomLocked = !isZoomLocked
        zoomIndicatorTrigger++
    }

    private data class SavedPose(
        val zoom: Float,
        val panX: Float,
        val panY: Float,
    )

    private var lastInitializedPageKey: String? = null
    private val posesByPageId = HashMap<String, SavedPose>()
    private var savedZoomBeforeFitWidth: Float? = null
    private var savedPanBeforeFitWidth: Offset? = null

    val worldToScreenScale: Float
        get() = (zoom * pxPerUnit).coerceAtLeast(PageViewportTransform.MIN_SCALE)

    fun currentTransform(
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    ): PageViewportTransform = PageViewportTransform(
        pageLeftPx = panX,
        pageTopPx = panY,
        pxPerUnit = pxPerUnit,
        zoom = zoom,
        pageWidthUnits = pageWidthUnits,
        pageHeightUnits = pageHeightUnits,
    )

    fun worldToScreen(wx: Float, wy: Float): Offset {
        val s = worldToScreenScale
        return Offset(wx * s + panX, wy * s + panY)
    }

    fun screenToWorld(sx: Float, sy: Float): Point2D {
        val s = worldToScreenScale
        return Point2D((sx - panX) / s, (sy - panY) / s)
    }

    fun populateWorldToScreen(out: AndroidMatrix) {
        PageViewportTransform.populateWorldToScreen(out, worldToScreenScale, panX, panY)
    }

    fun populateSelectedMoveMatrix(out: AndroidMatrix, dxWorld: Float, dyWorld: Float) {
        PageViewportTransform.populateWorldToScreen(out, worldToScreenScale, panX, panY)
        out.preTranslate(dxWorld, dyWorld)
    }

    fun buildPointerEventToWorldComposeMatrix(): ComposeMatrix =
        PageViewportTransform.buildPointerEventToWorldComposeMatrix(worldToScreenScale, panX, panY)

    /**
     * Synchronously initializes or restores centered page viewport bounds before the first draw
     * of a page, preserving exact zoom/pan when returning from Settings or switching back to a
     * previously visited page.
     */
    fun ensureInitializedForPage(
        pageId: String,
        viewportWidth: Float,
        viewportHeight: Float,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    ) {
        if (viewportWidth <= 0f || viewportHeight <= 0f || pageWidthUnits <= 0f) return
        val key = if (pageId.isNotEmpty()) pageId else "__initial__"
        val prevKey = lastInitializedPageKey
        if (prevKey == key) {
            // Returning from Settings or same-page recomposition: preserve exact camera pose!
            return
        }
        // Adopting the first real pageId right after initial placeholder fit
        if (prevKey == "__initial__" && pageId.isNotEmpty()) {
            lastInitializedPageKey = key
            posesByPageId[key] = SavedPose(zoom, panX, panY)
            return
        }
        if (prevKey != null && prevKey != "__initial__") {
            posesByPageId[prevKey] = SavedPose(zoom, panX, panY)
        }
        lastInitializedPageKey = key
        savedZoomBeforeFitWidth = null
        savedPanBeforeFitWidth = null

        val saved = posesByPageId[key]
        if (saved != null) {
            zoom = saved.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
            val clamped = PageViewportTransform.clampPan(
                panX = saved.panX,
                panY = saved.panY,
                scale = worldToScreenScale,
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
                pageWidthUnits = pageWidthUnits,
                pageHeightUnits = pageHeightUnits,
            )
            panX = clamped.x
            panY = clamped.y
            settledVersion++
        } else {
            fitPageToWidth(
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
                pageWidthUnits = pageWidthUnits,
                pageHeightUnits = pageHeightUnits,
            )
            if (pageId.isNotEmpty()) {
                posesByPageId[key] = SavedPose(zoom, panX, panY)
            }
        }
    }

    fun beginGesture() {
        isGesturing = true
    }

    /**
     * Exact focal-point zoom + pan during a live gesture:
     * keeps the world point under [prevCentroid] pinned to [newCentroid] on screen with `< 0.01 px`
     * error and zero discontinuous mid-gesture snapping when crossing `pageScreenW <= viewportWidth`.
     *
     * Final comfortable clamping / auto-centering is smoothly spring-settled on gesture UP via
     * [computeSettleTarget] so zooming feels dead-still and never jumps mid-pinch.
     */
    fun applyFocalPanZoom(
        prevCentroid: Offset,
        newCentroid: Offset,
        zoomFactor: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
    ) {
        val prevZoom = zoom
        val attemptedZoom = kotlin.math.abs(zoomFactor - 1f) > 1e-4f
        val effectiveZoomFactor = if (isZoomLocked) 1f else zoomFactor
        val nextZoom = (prevZoom * effectiveZoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val effectiveFactor = nextZoom / prevZoom

        // Exact focal-point invariance:
        // world = (prevCentroid - pan) / prevScale
        // nextScreen = world * nextScale + nextPan == newCentroid
        // => nextPan = newCentroid - (prevCentroid - pan) * effectiveFactor
        val nextPanX = newCentroid.x - (prevCentroid.x - panX) * effectiveFactor
        val nextPanY = newCentroid.y - (prevCentroid.y - panY) * effectiveFactor

        zoom = nextZoom
        val scale = nextZoom * pxPerUnit
        val pageScreenW = pageWidthUnits * scale
        val pageScreenH = pageHeightUnits * scale

        // Generous live-gesture safety rails only (never fight the focal point mid-pinch across 25%..500%;
        // comfortable bounds settle smoothly via spring on gesture UP).
        val liveLeewayX = (viewportWidth * 1.25f).coerceAtLeast(160f)
        val liveLeewayY = (viewportHeight * 1.25f).coerceAtLeast(160f)
        panX = nextPanX.coerceIn(viewportWidth - pageScreenW - liveLeewayX, liveLeewayX)
        panY = nextPanY.coerceIn(viewportHeight - pageScreenH - liveLeewayY, liveLeewayY)

        if (attemptedZoom) {
            zoomIndicatorTrigger++
        }

        val key = lastInitializedPageKey
        if (key != null && key != "__initial__") {
            posesByPageId[key] = SavedPose(zoom, panX, panY)
        }
    }

    /**
     * Backward-compatible overload computing `prevCentroid = centroid - panDelta`.
     */
    fun applyPanZoom(
        centroid: Offset,
        panDelta: Offset,
        zoomFactor: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
    ) = applyFocalPanZoom(
        prevCentroid = centroid - panDelta,
        newCentroid = centroid,
        zoomFactor = zoomFactor,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        pageWidthUnits = pageWidthUnits,
        pageHeightUnits = pageHeightUnits,
    )

    /**
     * Returns the clamped/auto-centered pan target if the current pose lies outside comfortable
     * viewport bounds, or `null` if already inside bounds (so zoomed-in lifts freeze dead-still!).
     */
    fun computeSettleTarget(
        viewportWidth: Float,
        viewportHeight: Float,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
    ): Offset? {
        if (viewportWidth <= 0f || viewportHeight <= 0f) return null
        val target = PageViewportTransform.clampPan(
            panX = panX,
            panY = panY,
            scale = worldToScreenScale,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            pageWidthUnits = pageWidthUnits,
            pageHeightUnits = pageHeightUnits,
        )
        val dx = kotlin.math.abs(target.x - panX)
        val dy = kotlin.math.abs(target.y - panY)
        return if (dx > 0.5f || dy > 0.5f) target else null
    }

    fun setPanForAnimation(x: Float, y: Float) {
        panX = x
        panY = y
        val key = lastInitializedPageKey
        if (key != null && key != "__initial__") {
            posesByPageId[key] = SavedPose(zoom, panX, panY)
        }
    }

    fun beginAnimation() {
        isAnimating = true
    }

    fun endAnimation() {
        if (isAnimating) {
            isAnimating = false
        }
        settledVersion++
    }

    fun markSettled() {
        isAnimating = false
        settledVersion++
    }

    fun endGesture() {
        if (isGesturing) {
            isGesturing = false
            settledVersion++
        }
    }

    fun fitPageToWidth(
        viewportWidth: Float,
        viewportHeight: Float,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
        horizontalPaddingPx: Float = 48f,
        topPaddingPx: Float = 96f,
    ) {
        if (viewportWidth <= 0f || pageWidthUnits <= 0f) return
        val fitted = PageViewportTransform.fitPageToWidth(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            pxPerUnit = pxPerUnit,
            pageWidthUnits = pageWidthUnits,
            pageHeightUnits = pageHeightUnits,
            horizontalPaddingPx = horizontalPaddingPx,
            topPaddingPx = topPaddingPx,
        )
        zoom = fitted.zoom
        panX = fitted.pageLeftPx
        panY = fitted.pageTopPx
        settledVersion++
    }

    /**
     * Computes the fit-to-width zoom factor for the current viewport and page width.
     */
    fun computeFitZoom(
        viewportWidth: Float,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        horizontalPaddingPx: Float = 48f,
    ): Float {
        if (viewportWidth <= 0f || pageWidthUnits <= 0f) return 1.0f
        val safePxPerUnit = pxPerUnit.coerceAtLeast(PageViewportTransform.MIN_SCALE)
        val availableWidth = (viewportWidth - horizontalPaddingPx * 2f).coerceAtLeast(100f)
        return (availableWidth / (pageWidthUnits * safePxPerUnit)).coerceIn(MIN_ZOOM, MAX_ZOOM)
    }

    /**
     * Returns `(atLeftBoundary, atRightBoundary)` for zoomed-in overscroll page-turn detection.
     */
    fun horizontalBoundaryFlags(
        viewportWidth: Float,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        tolerancePx: Float = 6f,
    ): Pair<Boolean, Boolean> {
        if (viewportWidth <= 0f || pageWidthUnits <= 0f) return true to true
        val pageScreenW = pageWidthUnits * worldToScreenScale
        if (pageScreenW <= viewportWidth) return true to true
        val padX = PageViewportTransform.DEFAULT_ZOOMED_EDGE_PADDING_PX.coerceIn(0f, viewportWidth * 0.08f)
        val maxPanX = padX
        val minPanX = viewportWidth - pageScreenW - padX
        val atLeft = panX >= maxPanX - tolerancePx
        val atRight = panX <= minPanX + tolerancePx
        return atLeft to atRight
    }

    /**
     * Restores an explicit camera pose (e.g. when switching between open notebook tabs).
     */
    fun restorePose(
        pageId: String,
        targetZoom: Float,
        targetPanX: Float,
        targetPanY: Float,
    ) {
        val clampedZoom = targetZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        zoom = clampedZoom
        panX = targetPanX
        panY = targetPanY
        if (pageId.isNotEmpty()) {
            lastInitializedPageKey = pageId
            posesByPageId[pageId] = SavedPose(clampedZoom, targetPanX, targetPanY)
        }
        settledVersion++
    }

    fun toggleFitWidth(
        viewportWidth: Float,
        viewportHeight: Float,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        pageHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    ) {
        val prevZoom = savedZoomBeforeFitWidth
        val prevPan = savedPanBeforeFitWidth
        val fitted = PageViewportTransform.fitPageToWidth(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            pxPerUnit = pxPerUnit,
            pageWidthUnits = pageWidthUnits,
            pageHeightUnits = pageHeightUnits,
        )

        if (kotlin.math.abs(zoom - fitted.zoom) < 0.05f && prevZoom != null && prevPan != null) {
            zoom = prevZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
            panX = prevPan.x
            panY = prevPan.y
            savedZoomBeforeFitWidth = null
            savedPanBeforeFitWidth = null
            settledVersion++
        } else {
            savedZoomBeforeFitWidth = zoom
            savedPanBeforeFitWidth = Offset(panX, panY)
            zoom = fitted.zoom
            panX = fitted.pageLeftPx
            panY = fitted.pageTopPx
            settledVersion++
        }
    }

    /**
     * Steps zoom cleanly by [targetZoom] while keeping the viewport center focal-locked.
     */
    fun setZoomAnchoredAt(
        targetZoom: Float,
        anchorX: Float,
        anchorY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        contentWidthUnits: Float,
        contentHeightUnits: Float,
    ) {
        val prevZoom = zoom
        val nextZoom = targetZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val factor = nextZoom / prevZoom.coerceAtLeast(1e-4f)
        val rawPanX = anchorX - (anchorX - panX) * factor
        val rawPanY = anchorY - (anchorY - panY) * factor
        zoom = nextZoom
        val clamped = PageViewportTransform.clampPan(
            panX = rawPanX,
            panY = rawPanY,
            scale = worldToScreenScale,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            pageWidthUnits = contentWidthUnits,
            pageHeightUnits = contentHeightUnits,
        )
        panX = clamped.x
        panY = clamped.y
        zoomIndicatorTrigger++
        settledVersion++
    }

    /**
     * Resets zoom cleanly to fit-width (`100%` fit-width) while preserving vertical scroll position
     * proportionally when in vertical scroll mode.
     */
    fun resetToFitWidth(
        viewportWidth: Float,
        viewportHeight: Float,
        contentWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
        contentHeightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
        preserveVerticalScroll: Boolean = false,
    ) {
        val prevScale = worldToScreenScale
        val centerWorldY = if (preserveVerticalScroll) (viewportHeight * 0.5f - panY) / prevScale else 0f
        val fit = computeFitZoom(viewportWidth = viewportWidth, pageWidthUnits = contentWidthUnits)
        zoom = fit
        val nextScale = worldToScreenScale
        val rawPanX = (viewportWidth - contentWidthUnits * nextScale) * 0.5f
        val rawPanY = if (preserveVerticalScroll) {
            viewportHeight * 0.5f - centerWorldY * nextScale
        } else {
            PageViewportTransform.DEFAULT_TOP_MARGIN_PX.coerceAtMost(viewportHeight * 0.15f)
        }
        val clamped = PageViewportTransform.clampPan(
            panX = rawPanX,
            panY = rawPanY,
            scale = nextScale,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            pageWidthUnits = contentWidthUnits,
            pageHeightUnits = contentHeightUnits,
        )
        panX = clamped.x
        panY = clamped.y
        zoomIndicatorTrigger++
        settledVersion++
    }

    companion object {
        const val MIN_ZOOM = 0.25f
        const val MAX_ZOOM = 5.0f
    }
}
