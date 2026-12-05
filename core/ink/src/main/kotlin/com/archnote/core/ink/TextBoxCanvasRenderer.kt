package com.archnote.core.ink

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.core.graphics.withSave
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.TextBoxFontStyle
import com.archnote.core.sketch.BidiTextHelper
import com.archnote.core.sketch.ParagraphDirection
import kotlin.math.ceil
import kotlin.math.roundToInt

@Immutable
data class RenderTextBoxItem(
    val id: String,
    val zIndex: Long,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val text: String,
    val fontKey: String,
    val fontSizeUnits: Float,
    val displayColorArgb: Int,
    val alignment: TextBoxAlignment,
    val directionMode: TextBoxDirectionMode,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

/**
 * Shared thread-safe native Canvas renderer for [RenderTextBoxItem] used by both interactive
 * `DrawingSurface` and offscreen high-DPI transparent PNG clipboard export (`SelectionPngRenderer`).
 *
 * Splits text per `\n` paragraph so mixed Arabic (RTL) and German/English (LTR) paragraphs in
 * the same text box resolve base direction independently per Unicode Bidi P2-P3.
 */
object TextBoxCanvasRenderer {
    const val INNER_PADDING_UNITS = 8f

    private val layoutCache = LruCache<String, List<StaticLayout>>(96)

    private fun typefaceFor(fontKey: String): Typeface {
        val style = TextBoxFontStyle.decode(fontKey)
        val tfStyle = when {
            style.bold && style.italic -> Typeface.BOLD_ITALIC
            style.bold -> Typeface.BOLD
            style.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(Typeface.SANS_SERIF, tfStyle)
    }

    private fun buildParagraphLayouts(
        text: String,
        contentWidthUnits: Float,
        fontKey: String,
        fontSizeUnits: Float,
        colorArgb: Int,
        alignment: TextBoxAlignment,
        directionMode: TextBoxDirectionMode,
    ): List<StaticLayout> {
        val wInt = contentWidthUnits.roundToInt().coerceAtLeast(16)
        val cacheKey = buildString {
            append(wInt).append('|')
            append(fontKey).append('|')
            append((fontSizeUnits * 10f).roundToInt()).append('|')
            append(colorArgb).append('|')
            append(alignment.ordinal).append('|')
            append(directionMode.ordinal).append('|')
            append(text)
        }
        layoutCache.get(cacheKey)?.let { return it }

        val paint = TextPaint().apply {
            isAntiAlias = true
            isSubpixelText = true
            color = colorArgb
            textSize = fontSizeUnits.coerceAtLeast(12f)
            typeface = typefaceFor(fontKey)
        }

        val paragraphs = if (text.isEmpty()) listOf("") else text.split('\n')
        val layouts = paragraphs.map { para ->
            val dir = when (directionMode) {
                TextBoxDirectionMode.RTL -> ParagraphDirection.RTL
                TextBoxDirectionMode.LTR -> ParagraphDirection.LTR
                TextBoxDirectionMode.AUTO -> BidiTextHelper.detectParagraphDirection(para)
            }
            val heuristic = if (dir == ParagraphDirection.RTL) {
                TextDirectionHeuristics.RTL
            } else {
                TextDirectionHeuristics.LTR
            }
            val align = when (alignment) {
                TextBoxAlignment.AUTO -> Layout.Alignment.ALIGN_NORMAL
                TextBoxAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
                TextBoxAlignment.LEFT -> if (dir == ParagraphDirection.RTL) {
                    Layout.Alignment.ALIGN_OPPOSITE
                } else {
                    Layout.Alignment.ALIGN_NORMAL
                }
                TextBoxAlignment.RIGHT -> if (dir == ParagraphDirection.RTL) {
                    Layout.Alignment.ALIGN_NORMAL
                } else {
                    Layout.Alignment.ALIGN_OPPOSITE
                }
            }
            StaticLayout.Builder.obtain(para, 0, para.length, paint, wInt)
                .setTextDirection(heuristic)
                .setAlignment(align)
                .setIncludePad(false)
                .build()
        }
        layoutCache.put(cacheKey, layouts)
        return layouts
    }

    fun measureHeightUnits(
        text: String,
        boxWidthUnits: Float,
        fontKey: String,
        fontSizeUnits: Float,
        alignment: TextBoxAlignment,
        directionMode: TextBoxDirectionMode,
    ): Float {
        val contentW = (boxWidthUnits - 2f * INNER_PADDING_UNITS).coerceAtLeast(40f)
        val layouts = buildParagraphLayouts(
            text = text,
            contentWidthUnits = contentW,
            fontKey = fontKey,
            fontSizeUnits = fontSizeUnits,
            colorArgb = 0xFF000000.toInt(),
            alignment = alignment,
            directionMode = directionMode,
        )
        var totalH = 0f
        for (l in layouts) {
            totalH += l.height.toFloat()
        }
        return ceil((totalH + 2f * INNER_PADDING_UNITS).toDouble()).toFloat()
            .coerceAtLeast(fontSizeUnits * 1.8f + 2f * INNER_PADDING_UNITS)
    }

    fun drawTextBoxNative(
        nativeCanvas: Canvas,
        item: RenderTextBoxItem,
        mat: Matrix,
    ) {
        if (item.text.isEmpty()) return
        val contentW = (item.width - 2f * INNER_PADDING_UNITS).coerceAtLeast(40f)
        val layouts = buildParagraphLayouts(
            text = item.text,
            contentWidthUnits = contentW,
            fontKey = item.fontKey,
            fontSizeUnits = item.fontSizeUnits,
            colorArgb = item.displayColorArgb,
            alignment = item.alignment,
            directionMode = item.directionMode,
        )

        val cx = item.x + item.width * 0.5f
        val cy = item.y + item.height * 0.5f
        val leftLocal = -item.width * 0.5f + INNER_PADDING_UNITS
        val topLocal = -item.height * 0.5f + INNER_PADDING_UNITS

        nativeCanvas.withSave {
            concat(mat)
            translate(cx, cy)
            if (item.rotationDeg != 0f) rotate(item.rotationDeg)
            translate(leftLocal, topLocal)
            var yCursor = 0f
            for (layout in layouts) {
                withSave {
                    translate(0f, yCursor)
                    layout.draw(this)
                }
                yCursor += layout.height.toFloat()
            }
        }
    }
}
