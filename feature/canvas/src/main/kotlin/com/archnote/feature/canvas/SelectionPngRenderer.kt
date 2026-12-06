package com.archnote.feature.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.withSave
import com.archnote.core.common.UuidV7
import com.archnote.core.domain.EngineeringStamp
import com.archnote.core.domain.InkStroke
import com.archnote.core.domain.PlacedImage
import com.archnote.core.domain.TextBox
import com.archnote.core.domain.VectorShape
import com.archnote.core.ink.AppTextureBitmapStore
import com.archnote.core.ink.GeometryStrokeFactory
import com.archnote.core.ink.ImageBitmapCache
import com.archnote.core.ink.RenderImageItem
import com.archnote.core.ink.MathFormulaCardRenderer
import com.archnote.core.ink.RenderMathFormulaCardItem
import com.archnote.core.ink.RenderTextBoxItem
import com.archnote.core.ink.TextBoxCanvasRenderer
import com.archnote.core.model.MathFormulaCardCodec
import com.archnote.core.model.PaperType
import com.archnote.core.model.StampKind
import com.archnote.core.ink.drawDashedPolylineNative
import com.archnote.core.ink.drawPlacedImageNative
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.ShapeGeometry
import com.archnote.core.sketch.StampLibrary
import com.archnote.core.sketch.TriangleLabelColorPolicy
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Renders mixed selected canvas objects (`InkStroke`, `VectorShape`, `EngineeringStamp`,
 * `PlacedImage`, `TextBox`) onto an `ARGB_8888` transparent PNG at 300 DPI equivalent
 * (11.811 px/mm = 1.1811 px/world unit, clamped at <= 4096 px long edge) using TRUE ink colors,
 * and exposes a `FileProvider` URI for system clipboard sharing.
 */
object SelectionPngRenderer {
    private const val PX_PER_WORLD_UNIT_300DPI = 11.811024f / 10f // 1.1811 px per 0.1mm unit
    private const val MAX_EDGE_PX = 4096
    private const val PADDING_WORLD_UNITS = 20f // 2 mm transparent padding
    private const val MAX_CACHED_CLIP_PNGS = 10

    fun renderToCachePngUri(
        context: Context,
        boundsWorld: Rect2D,
        strokes: List<InkStroke>,
        shapes: List<VectorShape>,
        stamps: List<EngineeringStamp>,
        images: List<PlacedImage>,
        textBoxes: List<TextBox>,
        textureStore: AppTextureBitmapStore,
        imageBitmapCache: ImageBitmapCache,
        nowMillis: Long,
    ): String? {
        if (strokes.isEmpty() && shapes.isEmpty() && stamps.isEmpty() && images.isEmpty() && textBoxes.isEmpty()) {
            return null
        }

        val paddedLeft = boundsWorld.left - PADDING_WORLD_UNITS
        val paddedTop = boundsWorld.top - PADDING_WORLD_UNITS
        val worldW = (boundsWorld.width + 2f * PADDING_WORLD_UNITS).coerceAtLeast(10f)
        val worldH = (boundsWorld.height + 2f * PADDING_WORLD_UNITS).coerceAtLeast(10f)

        val desiredW = worldW * PX_PER_WORLD_UNIT_300DPI
        val desiredH = worldH * PX_PER_WORLD_UNIT_300DPI
        val longEdge = max(desiredW, desiredH)
        val downscale = if (longEdge > MAX_EDGE_PX) MAX_EDGE_PX.toFloat() / longEdge else 1f
        val scale = (PX_PER_WORLD_UNIT_300DPI * downscale).coerceAtLeast(0.1f)

        val bmpW = ceil((worldW * scale).toDouble()).toInt().coerceIn(8, MAX_EDGE_PX)
        val bmpH = ceil((worldH * scale).toDouble()).toInt().coerceIn(8, MAX_EDGE_PX)

        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Pixel (0,0) and all empty areas stay 100% transparent (alpha = 0).

        val worldToPng = Matrix().apply {
            postTranslate(-paddedLeft, -paddedTop)
            postScale(scale, scale)
        }
        val renderer = androidx.ink.rendering.android.canvas.CanvasStrokeRenderer.create(textureStore)

        val imageClipPath = Path()
        val imageDestRect = RectF()
        val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dashPath = Path()
        val dashPaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dashCache = HashMap<Long, DashPathEffect>()
        val labelPaint = Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        val highlightStrokes = strokes.filter { it.layer == InkLayer.HIGHLIGHT }.sortedBy { it.zIndex }
        val inkStrokes = strokes.filter { it.layer == InkLayer.INK }
        val minInkOrHighlightZ = min(
            highlightStrokes.minOfOrNull { it.zIndex } ?: Long.MAX_VALUE,
            min(
                inkStrokes.minOfOrNull { it.zIndex } ?: Long.MAX_VALUE,
                min(
                    shapes.minOfOrNull { it.zIndex } ?: Long.MAX_VALUE,
                    stamps.minOfOrNull { it.zIndex } ?: Long.MAX_VALUE,
                ),
            ),
        )
        val sortedImages = images.sortedBy { it.zIndex }

        fun loadImageBitmap(img: PlacedImage): Bitmap? =
            imageBitmapCache.getCached(img.mediaSha256)
                ?: runCatching { BitmapFactory.decodeFile(img.filePath) }.getOrNull()

        // 1. Background images
        for (img in sortedImages) {
            if (img.zIndex < minInkOrHighlightZ) {
                loadImageBitmap(img)?.let { bmp ->
                    drawPlacedImageNative(
                        nativeCanvas = canvas,
                        bitmap = bmp,
                        img = img.toRenderImageItem(),
                        mat = worldToPng,
                        clipPath = imageClipPath,
                        destRect = imageDestRect,
                        paint = imagePaint,
                    )
                }
            }
        }

        // 2. Highlighters in TRUE color behind ink (alpha already baked into brush color)
        if (highlightStrokes.isNotEmpty()) {
            canvas.withSave {
                concat(worldToPng)
                for (hs in highlightStrokes) {
                    renderer.draw(canvas = this, stroke = hs.stroke, strokeToScreenTransform = worldToPng)
                }
            }
        }

        val fgList = buildList {
            inkStrokes.forEach { add(FgEntry.StrokeItem(it.zIndex, it)) }
            shapes.forEach { add(FgEntry.ShapeItem(it.zIndex, it)) }
            stamps.forEach { add(FgEntry.StampItem(it.zIndex, it)) }
            sortedImages.filter { it.zIndex >= minInkOrHighlightZ }.forEach { add(FgEntry.ImageItem(it.zIndex, it)) }
            textBoxes.forEach { add(FgEntry.TextItem(it.zIndex, it)) }
        }.sortedBy { it.z }

        for (entry in fgList) {
            when (entry) {
                is FgEntry.ImageItem -> {
                    loadImageBitmap(entry.item)?.let { bmp ->
                        drawPlacedImageNative(
                            nativeCanvas = canvas,
                            bitmap = bmp,
                            img = entry.item.toRenderImageItem(),
                            mat = worldToPng,
                            clipPath = imageClipPath,
                            destRect = imageDestRect,
                            paint = imagePaint,
                        )
                    }
                }
                is FgEntry.StrokeItem -> {
                    val s = entry.item
                    canvas.withSave {
                        concat(worldToPng)
                        if (s.lineStyle == LineStyle.DASHED || s.lineStyle == LineStyle.DASH_DOT) {
                            val pts = GeometryStrokeFactory.strokeInputPoints(s.stroke)
                            drawDashedPolylineNative(
                                nativeCanvas = this,
                                pts = pts,
                                lineStyle = s.lineStyle,
                                strokeWidthUnits = s.sizeUnits,
                                colorArgb = s.trueColorArgb,
                                dashPath = dashPath,
                                dashPaint = dashPaint,
                                cache = dashCache,
                            )
                        } else {
                            renderer.draw(canvas = this, stroke = s.stroke, strokeToScreenTransform = worldToPng)
                        }
                    }
                }
                is FgEntry.ShapeItem -> {
                    val sh = entry.item
                    canvas.withSave {
                        concat(worldToPng)
                        if (sh.lineStyle == LineStyle.DASHED || sh.lineStyle == LineStyle.DASH_DOT) {
                            val pts = ShapeGeometry.polyline(sh.kind, sh.controlPoints, sh.arrowHeadUnits)
                            drawDashedPolylineNative(
                                nativeCanvas = this,
                                pts = pts,
                                lineStyle = sh.lineStyle,
                                strokeWidthUnits = sh.sizeUnits,
                                colorArgb = sh.trueColorArgb,
                                dashPath = dashPath,
                                dashPaint = dashPaint,
                                cache = dashCache,
                            )
                        } else {
                            renderer.draw(canvas = this, stroke = sh.render, strokeToScreenTransform = worldToPng)
                        }
                    }
                }
                is FgEntry.StampItem -> {
                    val st = entry.item
                    if (st.kind == StampKind.MATH_FORMULA_CARD) {
                        val payload = MathFormulaCardCodec.decode(st.params.mathFormulaJson)
                        if (payload != null) {
                            MathFormulaCardRenderer.drawCardNative(
                                nativeCanvas = canvas,
                                item = RenderMathFormulaCardItem(
                                    id = st.id,
                                    zIndex = st.zIndex,
                                    anchorX = st.anchor.x,
                                    anchorY = st.anchor.y,
                                    widthUnits = st.params.diagramWidthUnits ?: 360f,
                                    heightUnits = st.params.diagramHeightUnits ?: 140f,
                                    scale = st.scale,
                                    rotationDeg = st.rotationDeg,
                                    payload = payload,
                                    expressionColorArgb = st.trueColorArgb,
                                    answerAccentColorArgb = MathFormulaCardRenderer.answerAccentColorFor(PaperType.PURE_WHITE),
                                    cardBorderColorArgb = MathFormulaCardRenderer.cardBorderColorFor(PaperType.PURE_WHITE),
                                    cardFillColorArgb = MathFormulaCardRenderer.cardFillColorFor(PaperType.PURE_WHITE),
                                    minX = st.bounds.xMin,
                                    minY = st.bounds.yMin,
                                    maxX = st.bounds.xMax,
                                    maxY = st.bounds.yMax,
                                ),
                                mat = worldToPng,
                            )
                        }
                    } else {
                        canvas.withSave {
                            concat(worldToPng)
                            for (sub in st.render) {
                                renderer.draw(canvas = this, stroke = sub, strokeToScreenTransform = worldToPng)
                            }
                        }
                    }
                    val labels = StampLibrary.worldLabels(
                        kind = st.kind,
                        anchor = st.anchor,
                        rotationDeg = st.rotationDeg,
                        scale = st.scale,
                        mirrored = st.mirrored,
                        params = st.params,
                    )
                    val contrastLabelArgb = TriangleLabelColorPolicy.trueLabelColorFor(st.trueColorArgb)
                    for (lbl in labels) {
                        canvas.withSave {
                            concat(worldToPng)
                            translate(lbl.position.x, lbl.position.y)
                            if (lbl.rotationDeg != 0f) rotate(lbl.rotationDeg)
                            labelPaint.color = if (lbl.useHighContrastColor) contrastLabelArgb else st.trueColorArgb
                            labelPaint.textSize = lbl.fontSizeUnits
                            drawText(lbl.text, 0f, lbl.fontSizeUnits * 0.15f, labelPaint)
                        }
                    }
                }
                is FgEntry.TextItem -> {
                    val tb = entry.item
                    TextBoxCanvasRenderer.drawTextBoxNative(
                        nativeCanvas = canvas,
                        item = RenderTextBoxItem(
                            id = tb.id,
                            zIndex = tb.zIndex,
                            x = tb.x,
                            y = tb.y,
                            width = tb.width,
                            height = tb.height,
                            rotationDeg = tb.rotationDeg,
                            text = tb.text,
                            fontKey = tb.fontKey,
                            fontSizeUnits = tb.fontSizeUnits,
                            displayColorArgb = tb.trueColorArgb,
                            alignment = tb.alignment,
                            directionMode = tb.directionMode,
                            minX = tb.bounds.xMin,
                            minY = tb.bounds.yMin,
                            maxX = tb.bounds.xMax,
                            maxY = tb.bounds.yMax,
                        ),
                        mat = worldToPng,
                    )
                }
            }
        }

        val clipDir = File(context.cacheDir, "clip").apply { mkdirs() }
        pruneOldClipFiles(clipDir)
        val outFile = File(clipDir, "selection_${UuidV7.next(nowMillis)}.png")
        FileOutputStream(outFile).use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                bitmap.recycle()
                return null
            }
        }
        bitmap.recycle()

        val authority = "${context.packageName}.fileprovider"
        return runCatching { FileProvider.getUriForFile(context, authority, outFile).toString() }.getOrNull()
    }

    private fun pruneOldClipFiles(clipDir: File) {
        val files = clipDir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        if (files.size > MAX_CACHED_CLIP_PNGS) {
            files.drop(MAX_CACHED_CLIP_PNGS).forEach { runCatching { it.delete() } }
        }
    }

    private fun PlacedImage.toRenderImageItem(): RenderImageItem = RenderImageItem(
        id = id,
        zIndex = zIndex,
        mediaSha256 = mediaSha256,
        filePath = filePath,
        x = x,
        y = y,
        width = width,
        height = height,
        rotationDeg = rotationDeg,
        crop = crop,
        minX = bounds.xMin,
        minY = bounds.yMin,
        maxX = bounds.xMax,
        maxY = bounds.yMax,
    )

    private sealed interface FgEntry {
        val z: Long
        data class StrokeItem(override val z: Long, val item: InkStroke) : FgEntry
        data class ShapeItem(override val z: Long, val item: VectorShape) : FgEntry
        data class StampItem(override val z: Long, val item: EngineeringStamp) : FgEntry
        data class ImageItem(override val z: Long, val item: PlacedImage) : FgEntry
        data class TextItem(override val z: Long, val item: TextBox) : FgEntry
    }
}
