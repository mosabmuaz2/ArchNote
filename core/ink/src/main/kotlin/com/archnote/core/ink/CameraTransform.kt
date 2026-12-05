package com.archnote.core.ink

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix as ComposeMatrix
import android.graphics.Matrix as AndroidMatrix
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D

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

    // Snapshot of the settled camera transform so InProgressStrokes updates only on settle
    var settledVersion by mutableStateOf(0L)
        private set

    private var savedZoomBeforeFitWidth: Float? = null
    private var savedPanBeforeFitWidth: Offset? = null

    val worldToScreenScale: Float
        get() = zoom * pxPerUnit

    fun worldToScreen(wx: Float, wy: Float): Offset {
        val s = worldToScreenScale
        return Offset(wx * s + panX, wy * s + panY)
    }

    fun screenToWorld(sx: Float, sy: Float): Point2D {
        val s = worldToScreenScale
        return Point2D((sx - panX) / s, (sy - panY) / s)
    }

    fun populateWorldToScreen(out: AndroidMatrix) {
        val s = worldToScreenScale
        out.reset()
        out.postScale(s, s)
        out.postTranslate(panX, panY)
    }

    fun buildPointerEventToWorldComposeMatrix(): ComposeMatrix {
        val s = worldToScreenScale.coerceAtLeast(1e-4f)
        val invS = 1f / s
        val m = ComposeMatrix()
        m.values[ComposeMatrix.ScaleX] = invS
        m.values[ComposeMatrix.ScaleY] = invS
        m.values[ComposeMatrix.TranslateX] = -panX * invS
        m.values[ComposeMatrix.TranslateY] = -panY * invS
        return m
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
            // Allow gentle horizontal leeway while keeping page easy to center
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
        horizontalPaddingPx: Float = 48f,
        topPaddingPx: Float = 96f,
    ) {
        if (viewportWidth <= 0f || pageWidthUnits <= 0f) return
        val availableWidth = (viewportWidth - horizontalPaddingPx * 2f).coerceAtLeast(100f)
        val fitZoom = (availableWidth / (pageWidthUnits * pxPerUnit)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        zoom = fitZoom
        val scaledW = pageWidthUnits * fitZoom * pxPerUnit
        panX = (viewportWidth - scaledW) * 0.5f
        panY = topPaddingPx.coerceAtMost(viewportHeight * 0.15f)
        settledVersion++
    }

    fun toggleFitWidth(
        viewportWidth: Float,
        viewportHeight: Float,
        pageWidthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
    ) {
        val prevZoom = savedZoomBeforeFitWidth
        val prevPan = savedPanBeforeFitWidth
        val availableWidth = (viewportWidth - 96f).coerceAtLeast(100f)
        val fitZoom = (availableWidth / (pageWidthUnits * pxPerUnit)).coerceIn(MIN_ZOOM, MAX_ZOOM)

        if (kotlin.math.abs(zoom - fitZoom) < 0.05f && prevZoom != null && prevPan != null) {
            zoom = prevZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
            panX = prevPan.x
            panY = prevPan.y
            savedZoomBeforeFitWidth = null
            savedPanBeforeFitWidth = null
            settledVersion++
        } else {
            savedZoomBeforeFitWidth = zoom
            savedPanBeforeFitWidth = Offset(panX, panY)
            fitPageToWidth(viewportWidth, viewportHeight, pageWidthUnits)
        }
    }

    companion object {
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 6.0f
    }
}
