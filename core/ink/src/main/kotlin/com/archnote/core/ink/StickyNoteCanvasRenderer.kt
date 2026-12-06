package com.archnote.core.ink

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.compose.runtime.Immutable
import androidx.core.graphics.withSave
import com.archnote.core.model.PaperType
import com.archnote.core.model.StickyNoteColor
import com.archnote.core.sketch.BidiTextHelper
import com.archnote.core.sketch.ParagraphDirection
import kotlin.math.roundToInt

@Immutable
data class RenderStickyNoteItem(
    val id: String,
    val zIndex: Long,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val text: String,
    val color: StickyNoteColor,
    val fontSizeUnits: Float,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

/**
 * Native Canvas renderer for pastel engineering [RenderStickyNoteItem]s with automatic
 * Smart Dark paper adaptation, subtle folded-corner detail, and RTL/LTR text support.
 */
object StickyNoteCanvasRenderer {
    private const val INNER_PADDING = 22f
    private const val CORNER_RADIUS = 16f
    private const val FOLD_SIZE = 34f

    fun drawStickyNoteNative(
        nativeCanvas: Canvas,
        item: RenderStickyNoteItem,
        paperType: PaperType,
        mat: Matrix,
    ) {
        val isDark = paperType == PaperType.SMART_DARK
        val bgColor = if (isDark) item.color.darkBgArgb else item.color.lightBgArgb
        val borderColor = if (isDark) item.color.darkBorderArgb else item.color.lightBorderArgb
        val textColor = if (isDark) item.color.darkTextArgb else item.color.lightTextArgb

        val cx = item.x + item.width * 0.5f
        val cy = item.y + item.height * 0.5f
        val halfW = item.width * 0.5f
        val halfH = item.height * 0.5f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isDark) 0x55000000 else 0x26000000
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = bgColor
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = borderColor
        }
        val foldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = borderColor
            alpha = if (isDark) 130 else 95
        }
        val headerBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = borderColor
            alpha = if (isDark) 90 else 60
        }

        val rect = RectF(-halfW, -halfH, halfW, halfH)
        val shadowRect = RectF(-halfW + 6f, -halfH + 10f, halfW + 6f, halfH + 10f)
        val headerRect = RectF(-halfW, -halfH, halfW, -halfH + 28f)

        nativeCanvas.withSave {
            concat(mat)
            translate(cx, cy)
            if (item.rotationDeg != 0f) rotate(item.rotationDeg)

            // Soft drop shadow
            drawRoundRect(shadowRect, CORNER_RADIUS, CORNER_RADIUS, shadowPaint)
            // Pastel card body
            drawRoundRect(rect, CORNER_RADIUS, CORNER_RADIUS, fillPaint)
            // Subtle top tape strip
            save()
            clipRect(-halfW, -halfH, halfW, -halfH + 28f)
            drawRoundRect(rect, CORNER_RADIUS, CORNER_RADIUS, headerBarPaint)
            restore()
            // Border
            drawRoundRect(rect, CORNER_RADIUS, CORNER_RADIUS, borderPaint)

            // Bottom-right folded corner triangle
            val foldPath = Path().apply {
                moveTo(halfW - FOLD_SIZE, halfH)
                lineTo(halfW, halfH - FOLD_SIZE)
                lineTo(halfW - FOLD_SIZE, halfH - FOLD_SIZE)
                close()
            }
            drawPath(foldPath, foldPaint)

            // Text content (supports Arabic RTL & German/English LTR)
            val contentText = item.text.ifBlank { "Tap to edit note…" }
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                isSubpixelText = true
                color = if (item.text.isBlank()) {
                    (textColor and 0x00FFFFFF) or (0x80 shl 24)
                } else {
                    textColor
                }
                textSize = item.fontSizeUnits.coerceIn(24f, 96f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val contentW = (item.width - 2f * INNER_PADDING).roundToInt().coerceAtLeast(40)
            val clipBottom = halfH - INNER_PADDING
            save()
            clipRect(-halfW + INNER_PADDING, -halfH + 34f, halfW - INNER_PADDING, clipBottom)
            translate(-halfW + INNER_PADDING, -halfH + 38f)
            var yCursor = 0f
            val paragraphs = contentText.split('\n')
            for (para in paragraphs) {
                val dir = BidiTextHelper.detectParagraphDirection(para)
                val heuristic = if (dir == ParagraphDirection.RTL) {
                    TextDirectionHeuristics.RTL
                } else {
                    TextDirectionHeuristics.LTR
                }
                val layout = StaticLayout.Builder.obtain(para, 0, para.length, textPaint, contentW)
                    .setTextDirection(heuristic)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .build()
                withSave {
                    translate(0f, yCursor)
                    layout.draw(this)
                }
                yCursor += layout.height.toFloat()
            }
            restore()
        }
    }
}
