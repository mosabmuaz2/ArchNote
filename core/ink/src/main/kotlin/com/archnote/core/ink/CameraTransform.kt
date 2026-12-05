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
     * Populates [out] with the affine transform mapping page world coordinates -> screen pixels:
     * `sx = wx * scale + pageLeftPx`, `sy = wy * scale + pageTopPx`.
     */
    fun populateWorldToScreenMatrix(out: AndroidMatrix) {
        populateWorldToScreen(out, scale, pageLeftPx, pageTopPx)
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
     * Exact algebraic inverse of [populateWorldToScreenMatrix] for `InProgressStrokes`:
     * `wx = (sx - pageLeftPx) / scale`, `wy = (sy - pageTopPx) / scale`.
     */
    fun toPointerEventToWorldComposeMatrix(): ComposeMatrix =
        buildPointerEventToWorldComposeMatrix(scale, pageLeftPx, pageTopPx)

    companion object {
        const val MIN_SCALE: Float = 1e-4f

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

    // Snapshot version of the settled camera transform so InProgressStrokes updates only on settle
    var settledVersion by mutableLongStateOf(0L)
        private set

    private var lastInitializedPageKey: String? = null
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
     * Synchronously initializes centered page viewport bounds before the first draw of a page,
     * preventing dark/uncentered first-frame flicker on initial open or new page creation.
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
        if (lastInitializedPageKey == key) return
        // If transitioning from placeholder "__initial__" to the first real pageId with the same
        // viewport already fitted, adopt the key without jarring reset unless page actually changed.
        if (lastInitializedPageKey == "__initial__" && pageId.isNotEmpty()) {
            lastInitializedPageKey = key
            return
        }
        lastInitializedPageKey = key
        savedZoomBeforeFitWidth = null
        savedPanBeforeFitWidth = null
        fitPageToWidth(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            pageWidthUnits = pageWidthUnits,
            pageHeightUnits = pageHeightUnits,
        )
    }

    fun beginGesture() {
        isGesturing = true
    }

    fun applyPanZoom(
        centroid: Offset,
        panDelta: Offset,
        zoomFactor: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
    ) {
        val prevZoom = zoom
        val nextZoom = (prevZoom * zoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val effectiveFactor = nextZoom / prevZoom

        val nextPanX = centroid.x - (centroid.x - panX) * effectiveFactor + panDelta.x
        val nextPanY = centroid.y - (centroid.y - panY) * effectiveFactor + panDelta.y

        zoom = nextZoom
        val scale = nextZoom * pxPerUnit
        val pageScreenW = pageWidthUnits * scale
        val pageScreenH = pageHeightUnits * scale

        val marginX = (viewportWidth * 0.45f).coerceAtLeast(120f)
        val marginY = (viewportHeight * 0.45f).coerceAtLeast(120f)

        panX = if (pageScreenW <= viewportWidth) {
            nextPanX.coerceIn(-marginX, viewportWidth - pageScreenW + marginX)
        } else {
            nextPanX.coerceIn(viewportWidth - pageScreenW - marginX, marginX)
        }

        panY = if (pageScreenH <= viewportHeight) {
            nextPanY.coerceIn(-marginY, viewportHeight - pageScreenH + marginY)
        } else {
            nextPanY.coerceIn(viewportHeight - pageScreenH - marginY, marginY)
        }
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

    companion object {
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 6.0f
    }
}
