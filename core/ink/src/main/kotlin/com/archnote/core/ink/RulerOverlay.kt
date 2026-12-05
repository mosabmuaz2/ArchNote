package com.archnote.core.ink

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStrokeStyle
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.model.LineStyle
import com.archnote.core.sketch.DashedStrokeGeometry
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.RulerEdge
import com.archnote.core.sketch.RulerMath
import com.archnote.core.sketch.RulerState

@Immutable
data class RulerLiveStroke(
    val edge: RulerEdge,
    val startWorld: Point2D,
    val endWorld: Point2D,
    val lengthLabel: String,
)

/**
 * Interactive translucent glassmorphic drafting ruler (DESIGN_SYSTEM §9.7, §7.4).
 * Reads [rulerState], [liveStrokeState], and [cameraState] strictly inside `Canvas` draw scope
 * for zero recompositions during 120 Hz drag, rotate, and edge drawing.
 */
@Composable
fun RulerOverlay(
    rulerState: State<RulerState>,
    liveStrokeState: State<RulerLiveStroke?>,
    activeStrokeColor: Color,
    activeLineStyle: LineStyle = LineStyle.SOLID,
    activeStrokeWidthUnits: Float = 3.5f,
    cameraState: CameraState,
    modifier: Modifier = Modifier,
) {
    val archColors = LocalArchNoteColors.current
    val density = LocalDensity.current

    val tickLabelPaint = remember(density, archColors.onSurfaceVariant) {
        AndroidPaint().apply {
            isAntiAlias = true
            textAlign = AndroidPaint.Align.CENTER
            textSize = 10.5f * density.density
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
    }
    val pillPaint = remember(density) {
        AndroidPaint().apply {
            isAntiAlias = true
            textAlign = AndroidPaint.Align.LEFT
            textSize = 12f * density.density
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val ruler = rulerState.value
        if (!ruler.visible) return@Canvas

        val scale = cameraState.worldToScreenScale
        val centerScreen = cameraState.worldToScreen(ruler.centerX, ruler.centerY)
        val lengthPx = ruler.lengthUnits * scale
        val widthPx = ruler.widthUnits * scale
        val halfLenPx = lengthPx * 0.5f
        val halfWidthPx = widthPx * 0.5f
        val pxPerMm = 10f * scale
        val cornerPx = 8f * density.density

        val live = liveStrokeState.value

        withTransform({
            translate(left = centerScreen.x, top = centerScreen.y)
            rotate(degrees = ruler.angleDeg, pivot = Offset.Zero)
        }) {
            val topLeft = Offset(-halfLenPx, -halfWidthPx)
            val rectSize = Size(lengthPx, widthPx)

            // Soft drop shadow + translucent glassmorphic body
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.08f),
                topLeft = Offset(-halfLenPx, -halfWidthPx + 3f * density.density),
                size = rectSize,
                cornerRadius = CornerRadius(cornerPx),
            )
            drawRoundRect(
                color = archColors.surfaceGlass,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = CornerRadius(cornerPx),
            )
            drawRoundRect(
                color = archColors.outlineHairline,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = CornerRadius(cornerPx),
                style = ComposeStrokeStyle(width = 1.25f * density.density),
            )

            // Crisp 1 mm / 5 mm / 10 mm markings matching 0.1 mm world scale
            val totalMm = (ruler.lengthUnits / 10f).toInt()
            val showMinorMm = pxPerMm >= 3.2f
            val showFiveMm = pxPerMm >= 1.5f
            val tickColor = archColors.onSurface.copy(alpha = 0.72f)
            val minorTickColor = archColors.onSurfaceVariant.copy(alpha = 0.55f)
            tickLabelPaint.color = android.graphics.Color.argb(
                (archColors.onSurfaceVariant.alpha * 255).toInt(),
                (archColors.onSurfaceVariant.red * 255).toInt(),
                (archColors.onSurfaceVariant.green * 255).toInt(),
                (archColors.onSurfaceVariant.blue * 255).toInt(),
            )

            val minorLen = (2.5f * pxPerMm).coerceIn(4f * density.density, halfWidthPx * 0.30f)
            val midLen = (4.0f * pxPerMm).coerceIn(6f * density.density, halfWidthPx * 0.42f)
            val majorLen = (6.0f * pxPerMm).coerceIn(8f * density.density, halfWidthPx * 0.54f)
            val strokePx = (1.0f * density.density).coerceAtMost(pxPerMm * 0.35f)

            for (mm in 0..totalMm) {
                val isCm = mm % 10 == 0
                val isHalfCm = mm % 5 == 0
                if (!isCm && !(isHalfCm && showFiveMm) && !showMinorMm) continue

                val x = -halfLenPx + mm * pxPerMm
                val tickLen = when {
                    isCm -> majorLen
                    isHalfCm -> midLen
                    else -> minorLen
                }
                val color = if (isCm) tickColor else minorTickColor
                // Top edge ticks
                drawLine(
                    color = color,
                    start = Offset(x, -halfWidthPx),
                    end = Offset(x, -halfWidthPx + tickLen),
                    strokeWidth = if (isCm) strokePx * 1.25f else strokePx,
                )
                // Bottom edge ticks
                drawLine(
                    color = color,
                    start = Offset(x, halfWidthPx),
                    end = Offset(x, halfWidthPx - tickLen),
                    strokeWidth = if (isCm) strokePx * 1.25f else strokePx,
                )

                if (isCm && mm in 10 until totalMm) {
                    val cmLabel = (mm / 10).toString()
                    drawContext.canvas.nativeCanvas.drawText(
                        cmLabel,
                        x,
                        -halfWidthPx + majorLen + tickLabelPaint.textSize + 2f * density.density,
                        tickLabelPaint,
                    )
                }
            }

            // Active captured edge highlight (DESIGN_SYSTEM §9.7: 2 dp primary line)
            if (live != null) {
                val edgeY = if (live.edge == RulerEdge.TOP) -halfWidthPx else halfWidthPx
                drawLine(
                    color = archColors.primary,
                    start = Offset(-halfLenPx + cornerPx, edgeY),
                    end = Offset(halfLenPx - cornerPx, edgeY),
                    strokeWidth = 2f * density.density,
                    cap = StrokeCap.Round,
                )
            }
        }

        // Upright center degree angle pill (e.g., "30.0°")
        val angleText = RulerMath.formatAngleLabel(ruler.angleDeg)
        val angleBg = if (ruler.isSnapped) archColors.snapGuide.copy(alpha = 0.90f) else archColors.surfacePopover
        val angleTextArgb = if (ruler.isSnapped) {
            android.graphics.Color.WHITE
        } else {
            android.graphics.Color.argb(
                (archColors.onSurface.alpha * 255).toInt(),
                (archColors.onSurface.red * 255).toInt(),
                (archColors.onSurface.green * 255).toInt(),
                (archColors.onSurface.blue * 255).toInt(),
            )
        }
        drawPill(
            text = angleText,
            centerX = centerScreen.x,
            centerY = centerScreen.y,
            bgColor = angleBg,
            borderColor = if (ruler.isSnapped) Color.Transparent else archColors.outlineHairline,
            textArgb = angleTextArgb,
            pillPaint = pillPaint,
            density = density.density,
        )

        // Projected edge stroke preview + live length readout pill
        if (live != null) {
            val startScr = cameraState.worldToScreen(live.startWorld.x, live.startWorld.y)
            val endScr = cameraState.worldToScreen(live.endWorld.x, live.endWorld.y)
            val strokePx = (activeStrokeWidthUnits * scale).coerceAtLeast(2.0f * density.density)
            val pathEffect = when (activeLineStyle) {
                LineStyle.DASHED, LineStyle.DASH_DOT -> {
                    val intervals = DashedStrokeGeometry.dashIntervals(activeLineStyle, strokePx)
                    intervals?.let { PathEffect.dashPathEffect(it, 0f) }
                }
                LineStyle.DOTTED -> PathEffect.dashPathEffect(
                    floatArrayOf(0.1f * strokePx, 3.2f * strokePx),
                    0f,
                )
                LineStyle.SOLID -> null
            }
            drawLine(
                color = activeStrokeColor,
                start = startScr,
                end = endScr,
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
                pathEffect = pathEffect,
            )
            val midX = (startScr.x + endScr.x) * 0.5f
            val midY = ((startScr.y + endScr.y) * 0.5f - 28f * density.density).coerceAtLeast(24f * density.density)
            drawPill(
                text = live.lengthLabel,
                centerX = midX.coerceIn(48f * density.density, (size.width - 48f * density.density).coerceAtLeast(48f * density.density)),
                centerY = midY,
                bgColor = archColors.snapGuide.copy(alpha = 0.90f),
                borderColor = Color.Transparent,
                textArgb = android.graphics.Color.WHITE,
                pillPaint = pillPaint,
                density = density.density,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPill(
    text: String,
    centerX: Float,
    centerY: Float,
    bgColor: Color,
    borderColor: Color,
    textArgb: Int,
    pillPaint: AndroidPaint,
    density: Float,
) {
    pillPaint.color = textArgb
    val textW = pillPaint.measureText(text)
    val padH = 9f * density
    val pillW = textW + 2f * padH
    val pillH = 24f * density
    val left = centerX - pillW * 0.5f
    val top = centerY - pillH * 0.5f
    drawRoundRect(
        color = bgColor,
        topLeft = Offset(left, top),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(pillH * 0.5f),
    )
    if (borderColor != Color.Transparent) {
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(left, top),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH * 0.5f),
            style = ComposeStrokeStyle(width = 1f * density),
        )
    }
    drawContext.canvas.nativeCanvas.drawText(
        text,
        left + padH,
        top + pillH * 0.5f + pillPaint.textSize * 0.35f,
        pillPaint,
    )
}
