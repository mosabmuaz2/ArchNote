package com.archnote.core.ink

import androidx.compose.ui.graphics.Color
import androidx.ink.brush.Brush
import androidx.ink.brush.compose.copyWithComposeColor
import androidx.ink.strokes.Stroke
import com.archnote.core.model.InkLayer
import com.archnote.core.model.PaperType
import com.archnote.core.sketch.DisplayInkMath
import java.util.concurrent.ConcurrentHashMap

/**
 * Display-only ink luminance remapper for Smart Dark Paper (DESIGN_SYSTEM §3.2, Law D-1).
 *
 * Uses `brush.copyWithComposeColor(mapped)` + `stroke.copy(brush = mappedBrush)` so `androidx.ink`
 * reuses the existing stroke mesh without re-tessellation. Caches by `(strokeId, paper)` so
 * mapping never allocates inside `onDraw`.
 */
class DisplayInkMapper {
    private data class CacheKey(
        val strokeId: String,
        val paper: PaperType,
        val trueColorArgb: Int,
        val layer: InkLayer,
    )

    private data class CacheEntry(
        val source: Stroke,
        val mapped: Stroke,
    )

    private val cache = ConcurrentHashMap<CacheKey, CacheEntry>()

    fun mapColor(trueColorArgb: Int, paper: PaperType, layer: InkLayer = InkLayer.INK): Int {
        if (paper != PaperType.SMART_DARK) return trueColorArgb
        if (layer == InkLayer.HIGHLIGHT) {
            // DESIGN_SYSTEM §3.2: Highlighters on Smart Dark composite with BlendMode.Screen at alpha * 0.8
            val a = (((trueColorArgb ushr 24) and 0xFF) * 0.8f).toInt().coerceIn(0, 255)
            return (a shl 24) or (trueColorArgb and 0x00FFFFFF)
        }
        return DisplayInkMath.mapArgb(trueColorArgb, paper)
    }

    fun mapBrush(brush: Brush, trueColorArgb: Int, paper: PaperType, layer: InkLayer = InkLayer.INK): Brush {
        val mapped = mapColor(trueColorArgb, paper, layer)
        if (mapped == trueColorArgb) return brush
        return brush.copyWithComposeColor(Color(mapped))
    }

    fun mapStroke(
        strokeId: String,
        stroke: Stroke,
        trueColorArgb: Int,
        paper: PaperType,
        layer: InkLayer,
    ): Stroke {
        if (paper != PaperType.SMART_DARK) return stroke
        val key = CacheKey(strokeId, paper, trueColorArgb, layer)
        val existing = cache[key]
        if (existing != null && existing.source === stroke) {
            return existing.mapped
        }
        val mappedColor = mapColor(trueColorArgb, paper, layer)
        val mappedStroke = if (mappedColor == trueColorArgb) {
            stroke
        } else {
            val mappedBrush = stroke.brush.copyWithComposeColor(Color(mappedColor))
            stroke.copy(brush = mappedBrush)
        }
        cache[key] = CacheEntry(source = stroke, mapped = mappedStroke)
        return mappedStroke
    }

    fun clear() {
        cache.clear()
    }
}
