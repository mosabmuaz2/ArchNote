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

    val previewStroke = remember(brush) {
        val batch = MutableStrokeInputBatch()
        val steps = 40
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = 80f + t * 840f
            val y = 120f + sin(t * 2.0 * PI).toFloat() * 48f
            val pressure = 0.35f + 0.55f * sin(t * PI).toFloat()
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
        Stroke(brush = brush, inputs = batch.toImmutable())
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
        val sx = size.width / 1000f
        val sy = size.height / 240f
        val s = minOf(sx, sy)
        val tx = (size.width - 1000f * s) * 0.5f
        val ty = (size.height - 240f * s) * 0.5f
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
