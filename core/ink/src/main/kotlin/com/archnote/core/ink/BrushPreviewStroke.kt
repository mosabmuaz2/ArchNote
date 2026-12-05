package com.archnote.core.ink

import android.graphics.Matrix as AndroidMatrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withSave
import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.model.PaperType
import com.archnote.core.model.WorldUnits
import kotlin.math.PI
import kotlin.math.sin

/**
 * 48 dp tall live preview stroke rendered with the REAL `Brush` via `CanvasStrokeRenderer`
 * (DESIGN_SYSTEM §4.6).
 */
@Composable
fun BrushPreviewStroke(
    brush: Brush,
    paperType: PaperType,
    textureStore: AppTextureBitmapStore,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val paperPalette = PaperPalettes.forPaper(paperType)
    val cacheGen by textureStore.generation.collectAsStateWithLifecycle()
    val renderer = remember(textureStore, cacheGen) {
        CanvasStrokeRenderer.create(textureStore)
    }

    val isWideHighlighter = brush.size > 25f
    val worldWidth = if (isWideHighlighter) 760f else 360f
    val worldHeight = if (isWideHighlighter) 140f else 64f

    val previewStroke = remember(brush, worldWidth, worldHeight) {
        // Ensure ultra-fine technical nibs (0.13-0.35 mm) remain clearly legible in the 48 dp header
        // while preserving proportional thickness differences across all widths.
        val effectiveBrush = if (!isWideHighlighter && brush.size < 2.2f) {
            brush.copy(size = 2.2f, epsilon = brush.epsilon.coerceAtMost(2.2f))
        } else {
            brush
        }
        val batch = MutableStrokeInputBatch()
        val steps = 44
        val startX = worldWidth * 0.08f
        val spanX = worldWidth * 0.84f
        val midY = worldHeight * 0.5f
        val ampY = worldHeight * 0.20f
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = startX + t * spanX
            val y = midY + sin(t * 2.0 * PI).toFloat() * ampY
            val pressure = 0.45f + 0.50f * sin(t * PI).toFloat()
            batch.add(
                type = InputToolType.STYLUS,
                x = x,
                y = y,
                elapsedTimeMillis = i * 8L,
                strokeUnitLengthCm = WorldUnits.STROKE_UNIT_LENGTH_CM,
                pressure = pressure,
                tiltRadians = 0.25f,
            )
        }
        Stroke(brush = effectiveBrush, inputs = batch.toImmutable())
    }

    val matrix = remember { AndroidMatrix() }
    val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(paperPalette.background)
            .border(1.dp, colors.outlineHairline, shape),
    ) {
        val sx = size.width / worldWidth
        val sy = size.height / worldHeight
        val s = minOf(sx, sy)
        val tx = (size.width - worldWidth * s) * 0.5f
        val ty = (size.height - worldHeight * s) * 0.5f
        matrix.reset()
        matrix.postScale(s, s)
        matrix.postTranslate(tx, ty)

        drawContext.canvas.nativeCanvas.withSave {
            concat(matrix)
            renderer.draw(
                canvas = this,
                stroke = previewStroke,
                strokeToScreenTransform = matrix,
            )
        }
    }
}
