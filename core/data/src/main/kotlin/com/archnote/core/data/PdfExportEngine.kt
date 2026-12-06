package com.archnote.core.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF as AndroidRectF
import androidx.ink.geometry.MutableVec
import androidx.ink.strokes.Stroke
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.domain.EngineeringStamp
import com.archnote.core.domain.InkStroke
import com.archnote.core.domain.PageContent
import com.archnote.core.domain.PlacedImage
import com.archnote.core.domain.TextBox
import com.archnote.core.domain.VectorShape
import com.archnote.core.ink.MathFormulaCardRenderer
import com.archnote.core.ink.RenderTextBoxItem
import com.archnote.core.ink.TextBoxCanvasRenderer
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.MathFormulaCardCodec
import com.archnote.core.model.MathFormulaCardPayload
import com.archnote.core.model.NaturalMathNode
import com.archnote.core.model.Page
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PdfPageLayoutMath
import com.archnote.core.model.PdfWorldRect
import com.archnote.core.model.StampKind
import com.archnote.core.model.TemplateType
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.TextBoxFontStyle
import com.archnote.core.sketch.BidiTextHelper
import com.archnote.core.sketch.DashedStrokeGeometry
import com.archnote.core.sketch.ParagraphDirection
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.ShapeGeometry
import com.archnote.core.sketch.StampLibrary
import com.archnote.core.sketch.TriangleLabelColorPolicy
import com.tom_roush.harmony.awt.AWTColor
import com.tom_roush.harmony.awt.geom.AffineTransform
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Input bundle for exporting a single ArchNote page via [PdfExportEngine].
 */
data class ExportPageInput(
    val page: Page,
    val resolvedPdfFile: File?,
    val effectivePaper: PaperType,
    val content: PageContent,
)

/**
 * Crisp Non-Flattening Vector PDF Export Engine (Phase 5B, ADR-08).
 *
 * - For PDF-backed pages: embeds the original vector PDF page intact via `LayerUtility.importPageAsForm`
 *   (NEVER rasterizing original slide text!), expanding `MediaBox`/`CropBox` cleanly when Margin Expansion
 *   is active and drawing the margin grid/ruled pattern as crisp vector lines.
 * - For all ArchNote elements: renders in **true light-paper colors** (never inverted Smart Dark colors):
 *   - Ink strokes & highlighters (filled vector outline paths from `PartitionedMesh` + Multiply blend)
 *   - Vector shapes (`Line`, `Arrow`, `Rect`, `Circle`, `Ellipse`, `Triangle`)
 *   - Parametric engineering stamps (`Festlager`, `Loslager`, `Streckenlast`, `Maßlinie`, `X-Y Axes`,
 *     `Moment`, `ForceTriangleDiagram` with contrasting light-paper edge labels)
 *   - `MathFormulaCardElement` (2D ClassWiz equations, equation systems, f(x) tables)
 *   - Placed/cropped images and RTL/LTR text boxes
 */
object PdfExportEngine {

    private val pdfBoxInitialized = AtomicBoolean(false)

    private const val WORLD_TO_PT: Float = PdfPageLayoutMath.WORLD_UNITS_TO_POINTS

    /** Safely initializes `PDFBoxResourceLoader` exactly once per process. */
    fun ensureInitialized(context: Context?) {
        if (context != null && pdfBoxInitialized.compareAndSet(false, true)) {
            runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
        }
    }

    private data class ExportFonts(
        val regular: PDFont?,
        val bold: PDFont?,
        val italic: PDFont?,
        val boldItalic: PDFont?,
        val isUnicodeTrueType: Boolean,
    )

    /**
     * Exports [pages] to [outputStream] as a crisp multi-page vector PDF.
     * Returns the number of exported pages.
     */
    fun exportPages(
        context: Context?,
        pages: List<ExportPageInput>,
        outputStream: OutputStream,
        onProgress: (PdfExportProgress) -> Unit = {},
    ): Int {
        ensureInitialized(context)
        require(pages.isNotEmpty()) { "Cannot export a notebook with zero pages." }

        val openSourceDocs = LinkedHashMap<String, PDDocument>()
        val outDoc = PDDocument()
        try {
            val fonts = loadExportFonts(outDoc)
            val layerUtility = LayerUtility(outDoc)
            val total = pages.size

            pages.forEachIndexed { idx, item ->
                onProgress(
                    PdfExportProgress(
                        currentPage = idx + 1,
                        totalPages = total,
                        stage = "Exporting page ${idx + 1} of $total…",
                    ),
                )
                exportSinglePage(
                    outDoc = outDoc,
                    layerUtility = layerUtility,
                    openSourceDocs = openSourceDocs,
                    fonts = fonts,
                    item = item,
                )
            }

            onProgress(
                PdfExportProgress(
                    currentPage = total,
                    totalPages = total,
                    stage = "Writing PDF file…",
                ),
            )
            outDoc.save(outputStream)
            outputStream.flush()
            return total
        } finally {
            openSourceDocs.values.forEach { doc -> runCatching { doc.close() } }
            runCatching { outDoc.close() }
        }
    }

    private fun exportSinglePage(
        outDoc: PDDocument,
        layerUtility: LayerUtility,
        openSourceDocs: MutableMap<String, PDDocument>,
        fonts: ExportFonts,
        item: ExportPageInput,
    ) {
        val page = item.page
        val layout = page.pdfLayout()
        val totalWidthPt = layout.totalWidthUnits * WORLD_TO_PT
        val totalHeightPt = layout.totalHeightUnits * WORLD_TO_PT
        val slideWidthPt = layout.slideRect.width * WORLD_TO_PT
        val slideHeightPt = layout.slideRect.height * WORLD_TO_PT
        val marginBottomPt = layout.marginBottomUnits * WORLD_TO_PT

        // Always export with true light-paper palette (never dark-paper inversion!)
        val exportPaper = if (item.effectivePaper == PaperType.SMART_DARK) {
            PaperType.PURE_WHITE
        } else {
            item.effectivePaper
        }

        val mediaBox = PDRectangle(0f, 0f, totalWidthPt, totalHeightPt)
        val pdPage = PDPage(mediaBox)
        pdPage.cropBox = mediaBox
        outDoc.addPage(pdPage)

        val srcPdfFile = item.resolvedPdfFile
        val pdfPageIndex = page.pdfPageIndex
        val hasSourcePdf = page.isPdfBacked && srcPdfFile != null && srcPdfFile.exists() && pdfPageIndex != null

        PDPageContentStream(outDoc, pdPage).use { cs ->
            if (hasSourcePdf && pdfPageIndex != null && srcPdfFile != null) {
                // 1. Preserve original vector PDF page intact (NEVER rasterized!)
                val srcDoc = openSourceDocs.getOrPut(srcPdfFile.absolutePath) {
                    PDDocument.load(srcPdfFile)
                }
                if (pdfPageIndex in 0 until srcDoc.numberOfPages) {
                    // White backdrop behind slide area
                    cs.setNonStrokingColor(255, 255, 255)
                    cs.addRect(0f, marginBottomPt, slideWidthPt, slideHeightPt)
                    cs.fill()

                    val formXObject = layerUtility.importPageAsForm(srcDoc, pdfPageIndex)
                    val srcPageBox = srcDoc.getPage(pdfPageIndex).cropBox ?: srcDoc.getPage(pdfPageIndex).mediaBox
                    val srcW = srcPageBox.width.coerceAtLeast(1f)
                    val srcH = srcPageBox.height.coerceAtLeast(1f)
                    val scaleX = slideWidthPt / srcW
                    val scaleY = slideHeightPt / srcH

                    cs.saveGraphicsState()
                    // Clip strictly to slide region so source bleed never enters expanded margin
                    cs.addRect(0f, marginBottomPt, slideWidthPt, slideHeightPt)
                    cs.clip()
                    // Place original vector slide at top-left of expanded page (y = marginBottomPt in PDF coords)
                    val formTransform = AffineTransform()
                    formTransform.translate(0.0, marginBottomPt.toDouble())
                    formTransform.scale(scaleX.toDouble(), scaleY.toDouble())
                    cs.transform(Matrix(formTransform))
                    cs.drawForm(formXObject)
                    cs.restoreGraphicsState()
                }

                // 2. Draw expanded writing margin background + crisp vector grid/ruled lines + hairline divider
                val marginRect = layout.marginRect
                if (marginRect != null && !marginRect.isEmpty) {
                    drawMarginBackgroundAndPattern(
                        cs = cs,
                        marginRect = marginRect,
                        totalHeightPt = totalHeightPt,
                        exportPaper = exportPaper,
                        template = page.template,
                        mode = layout.mode,
                        spacingMm = page.spacingMm,
                    )
                }
            } else {
                // Non-PDF notebook page: draw true light paper background + crisp vector template
                drawFullPageBackgroundAndTemplate(
                    cs = cs,
                    pageWidthUnits = layout.totalWidthUnits,
                    pageHeightUnits = layout.totalHeightUnits,
                    totalHeightPt = totalHeightPt,
                    exportPaper = exportPaper,
                    template = page.template,
                    spacingMm = page.spacingMm,
                )
            }

            // 3. Complete Vector Overlay in TRUE light-paper colors
            val content = item.content
            val minStrokeZ = content.strokes.minOfOrNull { it.zIndex } ?: Long.MAX_VALUE

            // 3a. Background images (behind highlighters & ink)
            content.images.filter { it.zIndex < minStrokeZ }.sortedBy { it.zIndex }.forEach { img ->
                drawPlacedImage(outDoc, cs, img, totalHeightPt)
            }

            // 3b. Highlighters (Multiply blend, behind standard ink)
            val highlights = content.strokes.filter { it.layer == InkLayer.HIGHLIGHT }.sortedBy { it.zIndex }
            if (highlights.isNotEmpty()) {
                highlights.forEach { inkStroke ->
                    drawInkStroke(cs, inkStroke, totalHeightPt, isHighlight = true)
                }
            }

            // 3c. Standard dry ink strokes
            content.strokes.filter { it.layer == InkLayer.INK }.sortedBy { it.zIndex }.forEach { inkStroke ->
                drawInkStroke(cs, inkStroke, totalHeightPt, isHighlight = false)
            }

            // 3d. Vector shapes
            content.shapes.sortedBy { it.zIndex }.forEach { shape ->
                drawVectorShape(cs, shape, totalHeightPt)
            }

            // 3e. Engineering stamps & ClassWiz 2D Math Formula Cards
            content.stamps.sortedBy { it.zIndex }.forEach { stamp ->
                if (stamp.kind == StampKind.MATH_FORMULA_CARD) {
                    drawMathFormulaCard(cs, fonts, stamp, totalHeightPt)
                } else {
                    drawEngineeringStamp(cs, fonts, stamp, totalHeightPt)
                }
            }

            // 3f. Foreground images
            content.images.filter { it.zIndex >= minStrokeZ }.sortedBy { it.zIndex }.forEach { img ->
                drawPlacedImage(outDoc, cs, img, totalHeightPt)
            }

            // 3g. RTL / LTR Text Boxes
            content.textBoxes.sortedBy { it.zIndex }.forEach { textBox ->
                drawTextBox(outDoc, cs, fonts, textBox, totalHeightPt)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Paper & Margin Vector Patterns
    // -------------------------------------------------------------------------

    private fun drawMarginBackgroundAndPattern(
        cs: PDPageContentStream,
        marginRect: PdfWorldRect,
        totalHeightPt: Float,
        exportPaper: PaperType,
        template: TemplateType,
        mode: PdfMarginExpansionMode,
        spacingMm: Float? = null,
    ) {
        val palette = PaperPalettes.forPaper(exportPaper)
        val xPt = marginRect.left * WORLD_TO_PT
        val yBottomPt = totalHeightPt - marginRect.bottom * WORLD_TO_PT
        val wPt = marginRect.width * WORLD_TO_PT
        val hPt = marginRect.height * WORLD_TO_PT

        cs.saveGraphicsState()
        setFillArgb(cs, colorToArgb(palette.background))
        cs.addRect(xPt, yBottomPt, wPt, hPt)
        cs.fill()

        cs.addRect(xPt, yBottomPt, wPt, hPt)
        cs.clip()

        val minorArgb = colorToArgb(palette.minorLine)
        val majorArgb = colorToArgb(palette.majorLine)

        val resolvedStepUnits = PaperSpacingConfig.mmToWorldUnits(
            PaperSpacingConfig.effectiveSpacingMm(template, spacingMm),
        )
        when (template) {
            TemplateType.GRID_5MM -> {
                val step = resolvedStepUnits.coerceAtLeast(10f)
                val startX = ceil(marginRect.left / step).toInt()
                val endX = (marginRect.right / step).toInt()
                for (i in startX..endX) {
                    val wx = i * step
                    if (wx <= marginRect.left || wx >= marginRect.right) continue
                    val isMajor = ((wx - marginRect.left) / step).roundToInt() % 5 == 0
                    drawPdfLine(
                        cs = cs,
                        x1 = wx * WORLD_TO_PT,
                        y1 = yBottomPt,
                        x2 = wx * WORLD_TO_PT,
                        y2 = yBottomPt + hPt,
                        argb = if (isMajor) majorArgb else minorArgb,
                        widthPt = if (isMajor) 0.55f else 0.35f,
                    )
                }
                val startY = ceil(marginRect.top / step).toInt()
                val endY = (marginRect.bottom / step).toInt()
                for (j in startY..endY) {
                    val wy = j * step
                    if (wy <= marginRect.top || wy >= marginRect.bottom) continue
                    val isMajor = ((wy - marginRect.top) / step).roundToInt() % 5 == 0
                    val py = totalHeightPt - wy * WORLD_TO_PT
                    drawPdfLine(
                        cs = cs,
                        x1 = xPt,
                        y1 = py,
                        x2 = xPt + wPt,
                        y2 = py,
                        argb = if (isMajor) majorArgb else minorArgb,
                        widthPt = if (isMajor) 0.55f else 0.35f,
                    )
                }
            }
            TemplateType.LINED_8MM -> {
                val step = resolvedStepUnits.coerceAtLeast(20f)
                var wy = marginRect.top + step
                while (wy < marginRect.bottom) {
                    val py = totalHeightPt - wy * WORLD_TO_PT
                    drawPdfLine(
                        cs = cs,
                        x1 = xPt,
                        y1 = py,
                        x2 = xPt + wPt,
                        y2 = py,
                        argb = minorArgb,
                        widthPt = 0.4f,
                    )
                    wy += step
                }
            }
            else -> Unit
        }
        cs.restoreGraphicsState()

        // Subtle crisp divider between PDF slide and expanded writing margin
        if (mode == PdfMarginExpansionMode.EXPAND_RIGHT_50) {
            drawPdfLine(cs, xPt, yBottomPt, xPt, yBottomPt + hPt, 0xFFCBD5E1.toInt(), 0.75f)
        } else if (mode == PdfMarginExpansionMode.EXPAND_BOTTOM_50) {
            val topEdgePt = totalHeightPt - marginRect.top * WORLD_TO_PT
            drawPdfLine(cs, xPt, topEdgePt, xPt + wPt, topEdgePt, 0xFFCBD5E1.toInt(), 0.75f)
        }
    }

    private fun drawFullPageBackgroundAndTemplate(
        cs: PDPageContentStream,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
        totalHeightPt: Float,
        exportPaper: PaperType,
        template: TemplateType,
        spacingMm: Float? = null,
    ) {
        val palette = PaperPalettes.forPaper(exportPaper)
        val wPt = pageWidthUnits * WORLD_TO_PT
        val hPt = pageHeightUnits * WORLD_TO_PT

        setFillArgb(cs, colorToArgb(palette.background))
        cs.addRect(0f, 0f, wPt, hPt)
        cs.fill()

        if (template == TemplateType.BLANK) return

        val minorArgb = colorToArgb(palette.minorLine)
        val majorArgb = colorToArgb(palette.majorLine)

        val resolvedStepUnits = PaperSpacingConfig.mmToWorldUnits(
            PaperSpacingConfig.effectiveSpacingMm(template, spacingMm),
        )
        when (template) {
            TemplateType.GRID_5MM -> {
                val step = resolvedStepUnits.coerceAtLeast(10f)
                var i = 1
                while (i * step < pageWidthUnits) {
                    val isMajor = i % 5 == 0
                    val x = i * step * WORLD_TO_PT
                    drawPdfLine(cs, x, 0f, x, hPt, if (isMajor) majorArgb else minorArgb, if (isMajor) 0.55f else 0.35f)
                    i++
                }
                var j = 1
                while (j * step < pageHeightUnits) {
                    val isMajor = j % 5 == 0
                    val y = totalHeightPt - j * step * WORLD_TO_PT
                    drawPdfLine(cs, 0f, y, wPt, y, if (isMajor) majorArgb else minorArgb, if (isMajor) 0.55f else 0.35f)
                    j++
                }
            }
            TemplateType.MILLIMETER -> {
                val medStep = resolvedStepUnits.coerceAtLeast(25f)
                val step = medStep / 5f
                var i = 1
                while (i * step < pageWidthUnits) {
                    val is10 = i % 10 == 0
                    val is5 = !is10 && i % 5 == 0
                    val x = i * step * WORLD_TO_PT
                    val width = when {
                        is10 -> 0.55f
                        is5 -> 0.38f
                        else -> 0.22f
                    }
                    drawPdfLine(cs, x, 0f, x, hPt, if (is10) majorArgb else minorArgb, width)
                    i++
                }
                var j = 1
                while (j * step < pageHeightUnits) {
                    val is10 = j % 10 == 0
                    val is5 = !is10 && j % 5 == 0
                    val y = totalHeightPt - j * step * WORLD_TO_PT
                    val width = when {
                        is10 -> 0.55f
                        is5 -> 0.38f
                        else -> 0.22f
                    }
                    drawPdfLine(cs, 0f, y, wPt, y, if (is10) majorArgb else minorArgb, width)
                    j++
                }
            }
            TemplateType.DOT_5MM -> {
                val step = resolvedStepUnits.coerceAtLeast(10f)
                setFillArgb(cs, majorArgb)
                val r = 0.55f
                var wy = step
                while (wy < pageHeightUnits) {
                    val py = totalHeightPt - wy * WORLD_TO_PT
                    var wx = step
                    while (wx < pageWidthUnits) {
                        val px = wx * WORLD_TO_PT
                        cs.addRect(px - r, py - r, r * 2f, r * 2f)
                        wx += step
                    }
                    wy += step
                }
                cs.fill()
            }
            TemplateType.LINED_8MM -> {
                val step = resolvedStepUnits.coerceAtLeast(20f)
                val topMargin = 200f
                val leftMargin = 250f
                var wy = topMargin
                while (wy < pageHeightUnits) {
                    val py = totalHeightPt - wy * WORLD_TO_PT
                    drawPdfLine(cs, 0f, py, wPt, py, minorArgb, 0.4f)
                    wy += step
                }
                val mx = leftMargin * WORLD_TO_PT
                drawPdfLine(cs, mx, 0f, mx, hPt, majorArgb, 0.65f)
            }
            TemplateType.CORNELL -> {
                val headerY = totalHeightPt - 250f * WORLD_TO_PT
                val summaryY = totalHeightPt - (pageHeightUnits * 0.82f) * WORLD_TO_PT
                val cueX = (pageWidthUnits * 0.30f) * WORLD_TO_PT
                val noteStep = resolvedStepUnits.coerceAtLeast(20f)
                var wy = 250f + noteStep
                while (wy < pageHeightUnits * 0.82f) {
                    val py = totalHeightPt - wy * WORLD_TO_PT
                    drawPdfLine(cs, cueX, py, wPt, py, minorArgb, 0.35f)
                    wy += noteStep
                }
                drawPdfLine(cs, 0f, headerY, wPt, headerY, majorArgb, 0.75f)
                drawPdfLine(cs, 0f, summaryY, wPt, summaryY, majorArgb, 0.75f)
                drawPdfLine(cs, cueX, summaryY, cueX, headerY, majorArgb, 0.75f)
            }
            TemplateType.VOCAB_2COL -> {
                val headerY = totalHeightPt - 180f * WORLD_TO_PT
                val centerX = wPt * 0.5f
                val lineStep = resolvedStepUnits.coerceAtLeast(20f)
                var wy = 180f + lineStep
                while (wy < pageHeightUnits) {
                    val py = totalHeightPt - wy * WORLD_TO_PT
                    drawPdfLine(cs, 0f, py, wPt, py, minorArgb, 0.35f)
                    wy += lineStep
                }
                drawPdfLine(cs, 0f, headerY, wPt, headerY, majorArgb, 0.75f)
                drawPdfLine(cs, centerX, 0f, centerX, hPt, majorArgb, 0.75f)
            }
            TemplateType.ISOMETRIC_30 -> {
                val perpStep = resolvedStepUnits.coerceAtLeast(10f)
                val dxVert = perpStep / (sqrt(3f) * 0.5f)
                var i = 1
                while (i * dxVert < pageWidthUnits) {
                    val isMajor = i % 5 == 0
                    val x = i * dxVert * WORLD_TO_PT
                    drawPdfLine(cs, x, 0f, x, hPt, if (isMajor) majorArgb else minorArgb, if (isMajor) 0.5f else 0.3f)
                    i++
                }
            }
            TemplateType.BLANK -> Unit
        }
    }

    // -------------------------------------------------------------------------
    // Vector Ink Strokes (PartitionedMesh Outlines -> PDF Filled Paths)
    // -------------------------------------------------------------------------

    private fun drawInkStroke(
        cs: PDPageContentStream,
        inkStroke: InkStroke,
        totalHeightPt: Float,
        isHighlight: Boolean,
    ) {
        if (inkStroke.lineStyle != LineStyle.SOLID && !isHighlight) {
            val pts = extractInputPolyline(inkStroke.stroke)
            if (pts.size >= 2) {
                drawDashedPolyline(
                    cs = cs,
                    points = pts,
                    totalHeightPt = totalHeightPt,
                    argb = inkStroke.trueColorArgb,
                    strokeWidthUnits = inkStroke.sizeUnits,
                    lineStyle = inkStroke.lineStyle,
                )
                return
            }
        }
        drawStrokeMeshOutlines(
            cs = cs,
            stroke = inkStroke.stroke,
            totalHeightPt = totalHeightPt,
            trueColorArgb = inkStroke.trueColorArgb,
            isHighlight = isHighlight,
        )
    }

    private fun drawStrokeMeshOutlines(
        cs: PDPageContentStream,
        stroke: Stroke,
        totalHeightPt: Float,
        trueColorArgb: Int,
        isHighlight: Boolean,
    ) {
        val mesh = stroke.shape
        val groupCount = mesh.getRenderGroupCount()
        var drewAnyOutline = false

        cs.saveGraphicsState()
        val alpha = ((trueColorArgb ushr 24) and 0xFF) / 255f
        if (isHighlight || alpha < 0.99f) {
            val gs = PDExtendedGraphicsState().apply {
                nonStrokingAlphaConstant = if (isHighlight) alpha.coerceIn(0.18f, 0.55f) else alpha
                if (isHighlight) {
                    blendMode = BlendMode.MULTIPLY
                }
            }
            cs.setGraphicsStateParameters(gs)
        }
        setFillArgb(cs, trueColorArgb)

        val scratch = MutableVec()
        for (g in 0 until groupCount) {
            val outlineCount = mesh.getOutlineCount(g)
            for (o in 0 until outlineCount) {
                val vertexCount = mesh.getOutlineVertexCount(g, o)
                if (vertexCount < 3) continue
                mesh.populateOutlinePosition(g, o, 0, scratch)
                cs.moveTo(scratch.x * WORLD_TO_PT, totalHeightPt - scratch.y * WORLD_TO_PT)
                for (v in 1 until vertexCount) {
                    mesh.populateOutlinePosition(g, o, v, scratch)
                    cs.lineTo(scratch.x * WORLD_TO_PT, totalHeightPt - scratch.y * WORLD_TO_PT)
                }
                cs.closePath()
                drewAnyOutline = true
            }
        }

        if (drewAnyOutline) {
            cs.fill()
        } else {
            // Fallback: stroke input polyline cleanly if mesh has no polygon outlines
            val pts = extractInputPolyline(stroke)
            if (pts.size >= 2) {
                setStrokeArgb(cs, trueColorArgb)
                cs.setLineWidth((stroke.brush.size * WORLD_TO_PT).coerceAtLeast(0.4f))
                cs.setLineCapStyle(1) // Round cap
                cs.setLineJoinStyle(1) // Round join
                cs.moveTo(pts[0].x * WORLD_TO_PT, totalHeightPt - pts[0].y * WORLD_TO_PT)
                for (i in 1 until pts.size) {
                    cs.lineTo(pts[i].x * WORLD_TO_PT, totalHeightPt - pts[i].y * WORLD_TO_PT)
                }
                cs.stroke()
            }
        }
        cs.restoreGraphicsState()
    }

    private fun extractInputPolyline(stroke: Stroke): List<Point2D> {
        val inputs = stroke.inputs
        val n = inputs.size
        if (n == 0) return emptyList()
        val scratch = androidx.ink.strokes.StrokeInput()
        val pts = ArrayList<Point2D>(n)
        for (i in 0 until n) {
            inputs.populate(i, scratch)
            pts.add(Point2D(scratch.x, scratch.y))
        }
        return pts
    }

    private fun drawDashedPolyline(
        cs: PDPageContentStream,
        points: List<Point2D>,
        totalHeightPt: Float,
        argb: Int,
        strokeWidthUnits: Float,
        lineStyle: LineStyle,
    ) {
        if (points.size < 2) return
        cs.saveGraphicsState()
        setStrokeArgb(cs, argb)
        val widthPt = (strokeWidthUnits * WORLD_TO_PT).coerceAtLeast(0.45f)
        cs.setLineWidth(widthPt)
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)
        val intervalsUnits = DashedStrokeGeometry.dashIntervals(lineStyle, strokeWidthUnits)
        if (intervalsUnits != null && intervalsUnits.isNotEmpty()) {
            val intervalsPt = FloatArray(intervalsUnits.size) { idx ->
                (intervalsUnits[idx] * WORLD_TO_PT).coerceAtLeast(0.5f)
            }
            cs.setLineDashPattern(intervalsPt, 0f)
        }
        cs.moveTo(points[0].x * WORLD_TO_PT, totalHeightPt - points[0].y * WORLD_TO_PT)
        for (i in 1 until points.size) {
            cs.lineTo(points[i].x * WORLD_TO_PT, totalHeightPt - points[i].y * WORLD_TO_PT)
        }
        cs.stroke()
        cs.restoreGraphicsState()
    }

    // -------------------------------------------------------------------------
    // Vector Shapes
    // -------------------------------------------------------------------------

    private fun drawVectorShape(
        cs: PDPageContentStream,
        shape: VectorShape,
        totalHeightPt: Float,
    ) {
        // Optional interior fill
        shape.fillArgb?.let { fillArgb ->
            val pts = ShapeGeometry.polyline(
                kind = shape.kind,
                p = shape.controlPoints,
                arrowHeadUnits = shape.arrowHeadUnits,
            )
            if (pts.size >= 3) {
                cs.saveGraphicsState()
                val alpha = ((fillArgb ushr 24) and 0xFF) / 255f
                if (alpha < 0.99f) {
                    cs.setGraphicsStateParameters(
                        PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = alpha },
                    )
                }
                setFillArgb(cs, fillArgb)
                cs.moveTo(pts[0].x * WORLD_TO_PT, totalHeightPt - pts[0].y * WORLD_TO_PT)
                for (i in 1 until pts.size) {
                    cs.lineTo(pts[i].x * WORLD_TO_PT, totalHeightPt - pts[i].y * WORLD_TO_PT)
                }
                cs.closePath()
                cs.fill()
                cs.restoreGraphicsState()
            }
        }

        if (shape.lineStyle != LineStyle.SOLID) {
            val pts = ShapeGeometry.polyline(
                kind = shape.kind,
                p = shape.controlPoints,
                arrowHeadUnits = shape.arrowHeadUnits,
            )
            drawDashedPolyline(
                cs = cs,
                points = pts,
                totalHeightPt = totalHeightPt,
                argb = shape.trueColorArgb,
                strokeWidthUnits = shape.sizeUnits,
                lineStyle = shape.lineStyle,
            )
        } else {
            drawStrokeMeshOutlines(
                cs = cs,
                stroke = shape.render,
                totalHeightPt = totalHeightPt,
                trueColorArgb = shape.trueColorArgb,
                isHighlight = false,
            )
        }
    }

    // -------------------------------------------------------------------------
    // Parametric Engineering Stamps (Supports, Loads, Masslinie, ForceTriangle)
    // -------------------------------------------------------------------------

    private fun drawEngineeringStamp(
        cs: PDPageContentStream,
        fonts: ExportFonts,
        stamp: EngineeringStamp,
        totalHeightPt: Float,
    ) {
        // 1. All synthesized vector strokes in true light-paper color
        stamp.render.forEach { stroke ->
            drawStrokeMeshOutlines(
                cs = cs,
                stroke = stroke,
                totalHeightPt = totalHeightPt,
                trueColorArgb = stamp.trueColorArgb,
                isHighlight = false,
            )
        }

        // 2. Parametric labels (Maßlinie, ForceTriangleDiagram contrasting edge labels, etc.)
        val contrastArgb = TriangleLabelColorPolicy.displayLabelColorFor(
            diagramTrueColorArgb = stamp.trueColorArgb,
            paper = PaperType.PURE_WHITE,
        )
        val labels = StampLibrary.worldLabels(
            kind = stamp.kind,
            anchor = stamp.anchor,
            rotationDeg = stamp.rotationDeg,
            scale = stamp.scale,
            mirrored = stamp.mirrored,
            params = stamp.params,
        )
        labels.forEach { lbl ->
            if (lbl.text.isBlank()) return@forEach
            val colorArgb = if (lbl.useHighContrastColor) contrastArgb else stamp.trueColorArgb
            val fontSizePt = (lbl.fontSizeUnits * WORLD_TO_PT).coerceAtLeast(5f)
            val cxPt = lbl.position.x * WORLD_TO_PT
            val cyPt = totalHeightPt - lbl.position.y * WORLD_TO_PT

            drawCenteredVectorText(
                cs = cs,
                font = fonts.bold,
                text = lbl.text,
                cxPt = cxPt,
                cyPt = cyPt,
                fontSizePt = fontSizePt,
                rotationDeg = -lbl.rotationDeg,
                argb = colorArgb,
                isUnicode = fonts.isUnicodeTrueType,
            )
        }
    }

    // -------------------------------------------------------------------------
    // ClassWiz 2D Math Formula Cards (Vector Equations, Systems, f(x) Tables)
    // -------------------------------------------------------------------------

    private fun drawMathFormulaCard(
        cs: PDPageContentStream,
        fonts: ExportFonts,
        stamp: EngineeringStamp,
        totalHeightPt: Float,
    ) {
        val json = stamp.params.mathFormulaJson ?: return
        val payload = MathFormulaCardCodec.decode(json) ?: return
        val (wUnits, hUnits) = MathFormulaCardRenderer.measureWorldSize(payload)
        val exprArgb = stamp.trueColorArgb
        val ansArgb = MathFormulaCardRenderer.answerAccentColorFor(PaperType.PURE_WHITE)
        val borderArgb = 0x400F172A
        val fillArgb = 0x100F172A

        val anchorXPt = stamp.anchor.x * WORLD_TO_PT
        val anchorYPt = totalHeightPt - stamp.anchor.y * WORLD_TO_PT
        val scale = stamp.scale
        val halfW = wUnits * 0.5f * WORLD_TO_PT
        val halfH = hUnits * 0.5f * WORLD_TO_PT
        val padX = MathFormulaCardRenderer.CARD_PAD_X_UNITS * WORLD_TO_PT
        val padY = MathFormulaCardRenderer.CARD_PAD_Y_UNITS * WORLD_TO_PT
        val baseFontPt = MathFormulaCardRenderer.DEFAULT_BASE_FONT_UNITS * WORLD_TO_PT

        cs.saveGraphicsState()
        val tf = AffineTransform()
        tf.translate(anchorXPt.toDouble(), anchorYPt.toDouble())
        if (stamp.rotationDeg != 0f) {
            tf.rotate(Math.toRadians(-stamp.rotationDeg.toDouble()))
        }
        tf.scale(scale.toDouble(), scale.toDouble())
        cs.transform(Matrix(tf))

        // Card subtle backdrop & border
        cs.saveGraphicsState()
        cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.06f })
        setFillArgb(cs, fillArgb)
        cs.addRect(-halfW, -halfH, halfW * 2f, halfH * 2f)
        cs.fill()
        cs.restoreGraphicsState()

        setStrokeArgb(cs, borderArgb)
        cs.setLineWidth(0.75f)
        cs.addRect(-halfW, -halfH, halfW * 2f, halfH * 2f)
        cs.stroke()

        when (payload) {
            is MathFormulaCardPayload.Calculation -> {
                val exprText = flattenNaturalMathNodes(payload.expression)
                val fullEq = "$exprText  =  "
                val xStart = -halfW + padX
                val yBase = -baseFontPt * 0.32f
                drawVectorText(cs, fonts.regular, fullEq, xStart, yBase, baseFontPt, exprArgb, fonts.isUnicodeTrueType)
                val eqW = safeStringWidthPt(fonts.regular, fullEq, baseFontPt, fonts.isUnicodeTrueType)
                drawVectorText(cs, fonts.bold, payload.resultText, xStart + eqW, yBase, baseFontPt, ansArgb, fonts.isUnicodeTrueType)
            }
            is MathFormulaCardPayload.EquationSystem -> {
                val titlePt = baseFontPt * 0.68f
                val eqPt = baseFontPt * 0.84f
                val solPt = baseFontPt * 0.92f
                val leftX = -halfW + padX
                var y = halfH - padY - titlePt
                drawVectorText(cs, fonts.bold, payload.title, leftX, y, titlePt, exprArgb, fonts.isUnicodeTrueType)
                y -= baseFontPt * 0.95f
                payload.equationLines.forEach { eq ->
                    drawVectorText(cs, fonts.regular, eq, leftX, y, eqPt, exprArgb, fonts.isUnicodeTrueType)
                    y -= baseFontPt * 1.18f
                }
                drawPdfLine(cs, leftX, y + baseFontPt * 0.6f, halfW - padX, y + baseFontPt * 0.6f, borderArgb, 0.6f)
                y -= 4f
                payload.solutionLines.forEach { sol ->
                    drawVectorText(cs, fonts.bold, sol, leftX, y, solPt, ansArgb, fonts.isUnicodeTrueType)
                    y -= baseFontPt * 1.24f
                }
            }
            is MathFormulaCardPayload.FunctionTable -> {
                val hdrPt = baseFontPt * 0.78f
                val cellPt = baseFontPt * 0.74f
                val leftX = -halfW + padX
                val midX = 0f
                val rightX = halfW - padX
                var y = halfH - padY - hdrPt
                val headerText = "f(x) = ${flattenNaturalMathNodes(payload.functionExpr)}"
                drawVectorText(cs, fonts.bold, headerText, leftX, y, hdrPt, exprArgb, fonts.isUnicodeTrueType)
                y -= hdrPt * 1.35f
                drawPdfLine(cs, leftX, y + cellPt * 0.9f, rightX, y + cellPt * 0.9f, borderArgb, 0.6f)
                drawVectorText(cs, fonts.bold, "x", leftX + 4f, y, cellPt, exprArgb, fonts.isUnicodeTrueType)
                drawVectorText(cs, fonts.bold, "f(x)", midX + 4f, y, cellPt, ansArgb, fonts.isUnicodeTrueType)
                y -= baseFontPt * 1.05f
                payload.rows.forEach { row ->
                    drawPdfLine(cs, leftX, y + cellPt * 0.85f, rightX, y + cellPt * 0.85f, borderArgb, 0.35f)
                    drawVectorText(cs, fonts.regular, row.xText, leftX + 4f, y, cellPt, exprArgb, fonts.isUnicodeTrueType)
                    drawVectorText(cs, fonts.bold, row.fxText, midX + 4f, y, cellPt, ansArgb, fonts.isUnicodeTrueType)
                    y -= baseFontPt * 1.05f
                }
            }
        }
        cs.restoreGraphicsState()
    }

    private fun flattenNaturalMathNodes(nodes: List<NaturalMathNode>): String = buildString {
        nodes.forEach { node ->
            when (node) {
                is NaturalMathNode.Token -> append(node.text)
                is NaturalMathNode.Fraction -> {
                    append("(").append(flattenNaturalMathNodes(node.numerator))
                        .append(")/(").append(flattenNaturalMathNodes(node.denominator)).append(")")
                }
                is NaturalMathNode.Sqrt -> {
                    append("√(").append(flattenNaturalMathNodes(node.radicand)).append(")")
                }
                is NaturalMathNode.NthRoot -> {
                    append(flattenNaturalMathNodes(node.index)).append("√(")
                        .append(flattenNaturalMathNodes(node.radicand)).append(")")
                }
                is NaturalMathNode.Power -> {
                    val baseStr = flattenNaturalMathNodes(node.base)
                    if (baseStr.isNotEmpty()) append(baseStr)
                    append("^(").append(flattenNaturalMathNodes(node.exponent)).append(")")
                }
                is NaturalMathNode.Abs -> {
                    append("|").append(flattenNaturalMathNodes(node.inner)).append("|")
                }
                is NaturalMathNode.Derivative -> {
                    append("d/dx(").append(flattenNaturalMathNodes(node.expression)).append(")")
                    val evalStr = flattenNaturalMathNodes(node.evalAt)
                    if (evalStr.isNotEmpty()) append("|x=").append(evalStr)
                }
                is NaturalMathNode.Integral -> {
                    append("∫")
                    val low = flattenNaturalMathNodes(node.lower)
                    val up = flattenNaturalMathNodes(node.upper)
                    if (low.isNotEmpty() || up.isNotEmpty()) {
                        append("[").append(low).append("..").append(up).append("]")
                    }
                    append("(").append(flattenNaturalMathNodes(node.integrand)).append(")dx")
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Placed / Cropped Images
    // -------------------------------------------------------------------------

    private fun drawPlacedImage(
        outDoc: PDDocument,
        cs: PDPageContentStream,
        img: PlacedImage,
        totalHeightPt: Float,
    ) {
        val file = File(img.filePath)
        if (!file.exists() || !file.isFile) return
        val rawBmp = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return
        val croppedBmp = try {
            applyCropToBitmap(rawBmp, img)
        } catch (_: Throwable) {
            rawBmp
        }
        try {
            val pdImage = LosslessFactory.createFromImage(outDoc, croppedBmp)
            val wPt = img.width * WORLD_TO_PT
            val hPt = img.height * WORLD_TO_PT
            val cxPt = (img.x + img.width * 0.5f) * WORLD_TO_PT
            val cyPt = totalHeightPt - (img.y + img.height * 0.5f) * WORLD_TO_PT

            cs.saveGraphicsState()
            val tf = AffineTransform()
            tf.translate(cxPt.toDouble(), cyPt.toDouble())
            if (img.rotationDeg != 0f) {
                tf.rotate(Math.toRadians(-img.rotationDeg.toDouble()))
            }
            cs.transform(Matrix(tf))
            cs.drawImage(pdImage, -wPt * 0.5f, -hPt * 0.5f, wPt, hPt)
            cs.restoreGraphicsState()
        } finally {
            if (croppedBmp !== rawBmp) runCatching { croppedBmp.recycle() }
            runCatching { rawBmp.recycle() }
        }
    }

    private fun applyCropToBitmap(src: Bitmap, img: PlacedImage): Bitmap {
        val crop = img.crop
        val poly = crop.freehandPolygon
        val hasRectCrop = crop.left > 0.001f || crop.top > 0.001f || crop.right < 0.999f || crop.bottom < 0.999f
        val hasFreehand = poly != null && poly.size >= 3
        if (!hasRectCrop && !hasFreehand) return src

        val leftPx = (crop.left * src.width).roundToInt().coerceIn(0, src.width - 1)
        val topPx = (crop.top * src.height).roundToInt().coerceIn(0, src.height - 1)
        val rightPx = (crop.right * src.width).roundToInt().coerceIn(leftPx + 1, src.width)
        val bottomPx = (crop.bottom * src.height).roundToInt().coerceIn(topPx + 1, src.height)
        val outW = (rightPx - leftPx).coerceAtLeast(1)
        val outH = (bottomPx - topPx).coerceAtLeast(1)

        if (!hasFreehand || poly == null) {
            return Bitmap.createBitmap(src, leftPx, topPx, outW, outH)
        }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        val path = AndroidPath().apply {
            poly.forEachIndexed { idx, pt ->
                val x = pt.x * src.width - leftPx
                val y = pt.y * src.height - topPx
                if (idx == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        canvas.clipPath(path)
        canvas.drawBitmap(src, -leftPx.toFloat(), -topPx.toFloat(), AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG))
        return out
    }

    // -------------------------------------------------------------------------
    // RTL / LTR Text Boxes
    // -------------------------------------------------------------------------

    private fun drawTextBox(
        outDoc: PDDocument,
        cs: PDPageContentStream,
        fonts: ExportFonts,
        textBox: TextBox,
        totalHeightPt: Float,
    ) {
        if (textBox.text.isEmpty()) return

        // Detect whether text contains RTL/Arabic scripts requiring HarfBuzz/StaticLayout shaping
        val hasRtl = textBox.directionMode == TextBoxDirectionMode.RTL ||
            textBox.text.split('\n').any { BidiTextHelper.detectParagraphDirection(it) == ParagraphDirection.RTL }

        if (hasRtl) {
            val rendered = runCatching { drawRtlTextBoxAsHighDpiOverlay(outDoc, cs, textBox, totalHeightPt) }.isSuccess
            if (rendered) return
        }

        // Pure vector text rendering for LTR paragraphs
        val style = TextBoxFontStyle.decode(textBox.fontKey)
        val font = when {
            style.bold && style.italic -> fonts.boldItalic
            style.bold -> fonts.bold
            style.italic -> fonts.italic
            else -> fonts.regular
        }
        val fontSizePt = (textBox.fontSizeUnits * WORLD_TO_PT).coerceAtLeast(6f)
        val padPt = TextBoxCanvasRenderer.INNER_PADDING_UNITS * WORLD_TO_PT
        val wPt = textBox.width * WORLD_TO_PT
        val hPt = textBox.height * WORLD_TO_PT
        val contentWPt = (wPt - padPt * 2f).coerceAtLeast(16f)
        val cxPt = (textBox.x + textBox.width * 0.5f) * WORLD_TO_PT
        val cyPt = totalHeightPt - (textBox.y + textBox.height * 0.5f) * WORLD_TO_PT

        cs.saveGraphicsState()
        val tf = AffineTransform()
        tf.translate(cxPt.toDouble(), cyPt.toDouble())
        if (textBox.rotationDeg != 0f) {
            tf.rotate(Math.toRadians(-textBox.rotationDeg.toDouble()))
        }
        cs.transform(Matrix(tf))

        val wrappedLines = wrapLines(font, textBox.text, contentWPt, fontSizePt, fonts.isUnicodeTrueType)
        val lineStepPt = fontSizePt * 1.22f
        var yPt = hPt * 0.5f - padPt - fontSizePt * 0.85f
        for (line in wrappedLines) {
            val lineW = safeStringWidthPt(font, line, fontSizePt, fonts.isUnicodeTrueType)
            val xPt = when (textBox.alignment) {
                TextBoxAlignment.CENTER -> -lineW * 0.5f
                TextBoxAlignment.RIGHT -> (wPt * 0.5f - padPt - lineW)
                else -> -wPt * 0.5f + padPt
            }
            drawVectorText(cs, font, line, xPt, yPt, fontSizePt, textBox.trueColorArgb, fonts.isUnicodeTrueType)
            yPt -= lineStepPt
        }
        cs.restoreGraphicsState()
    }

    private fun drawRtlTextBoxAsHighDpiOverlay(
        outDoc: PDDocument,
        cs: PDPageContentStream,
        textBox: TextBox,
        totalHeightPt: Float,
    ) {
        val supersample = 1.5f // 1.5 px per 0.1 mm unit = ~381 DPI!
        val bmpW = (textBox.width * supersample).roundToInt().coerceIn(32, 2048)
        val bmpH = (textBox.height * supersample).roundToInt().coerceIn(32, 2048)
        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = AndroidCanvas(bmp)
            val mat = AndroidMatrix().apply {
                setTranslate(-textBox.x, -textBox.y)
                postScale(bmpW.toFloat() / textBox.width.coerceAtLeast(1f), bmpH.toFloat() / textBox.height.coerceAtLeast(1f))
            }
            val renderItem = RenderTextBoxItem(
                id = textBox.id,
                zIndex = textBox.zIndex,
                x = textBox.x,
                y = textBox.y,
                width = textBox.width,
                height = textBox.height,
                rotationDeg = 0f,
                text = textBox.text,
                fontKey = textBox.fontKey,
                fontSizeUnits = textBox.fontSizeUnits,
                displayColorArgb = textBox.trueColorArgb,
                alignment = textBox.alignment,
                directionMode = textBox.directionMode,
                minX = textBox.x,
                minY = textBox.y,
                maxX = textBox.x + textBox.width,
                maxY = textBox.y + textBox.height,
            )
            TextBoxCanvasRenderer.drawTextBoxNative(canvas, renderItem, mat)
            val pdImg = LosslessFactory.createFromImage(outDoc, bmp)

            val wPt = textBox.width * WORLD_TO_PT
            val hPt = textBox.height * WORLD_TO_PT
            val cxPt = (textBox.x + textBox.width * 0.5f) * WORLD_TO_PT
            val cyPt = totalHeightPt - (textBox.y + textBox.height * 0.5f) * WORLD_TO_PT

            cs.saveGraphicsState()
            val tf = AffineTransform()
            tf.translate(cxPt.toDouble(), cyPt.toDouble())
            if (textBox.rotationDeg != 0f) {
                tf.rotate(Math.toRadians(-textBox.rotationDeg.toDouble()))
            }
            cs.transform(Matrix(tf))
            cs.drawImage(pdImg, -wPt * 0.5f, -hPt * 0.5f, wPt, hPt)
            cs.restoreGraphicsState()
        } finally {
            runCatching { bmp.recycle() }
        }
    }

    // -------------------------------------------------------------------------
    // Font Loading & Safe Vector Text Helpers
    // -------------------------------------------------------------------------

    private fun loadExportFonts(outDoc: PDDocument): ExportFonts {
        val candidateTriples = listOf(
            listOf(
                File("/system/fonts/Roboto-Regular.ttf"),
                File("/system/fonts/Roboto-Bold.ttf"),
                File("/system/fonts/Roboto-Italic.ttf"),
                File("/system/fonts/Roboto-BoldItalic.ttf"),
            ),
            listOf(
                File("C:/Windows/Fonts/arial.ttf"),
                File("C:/Windows/Fonts/arialbd.ttf"),
                File("C:/Windows/Fonts/ariali.ttf"),
                File("C:/Windows/Fonts/arialbi.ttf"),
            ),
            listOf(
                File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
                File("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"),
                File("/usr/share/fonts/truetype/dejavu/DejaVuSans-Oblique.ttf"),
                File("/usr/share/fonts/truetype/dejavu/DejaVuSans-BoldOblique.ttf"),
            ),
        )

        for (files in candidateTriples) {
            val regFile = files[0]
            if (regFile.exists() && regFile.canRead()) {
                val reg = runCatching { PDType0Font.load(outDoc, regFile) }.getOrNull()
                if (reg != null) {
                    val bold = files[1].takeIf { it.exists() }?.let { runCatching { PDType0Font.load(outDoc, it) }.getOrNull() } ?: reg
                    val italic = files[2].takeIf { it.exists() }?.let { runCatching { PDType0Font.load(outDoc, it) }.getOrNull() } ?: reg
                    val boldItalic = files[3].takeIf { it.exists() }?.let { runCatching { PDType0Font.load(outDoc, it) }.getOrNull() } ?: bold
                    return ExportFonts(reg, bold, italic, boldItalic, isUnicodeTrueType = true)
                }
            }
        }
        return if (PDFBoxResourceLoader.isReady()) {
            ExportFonts(
                regular = PDType1Font.HELVETICA,
                bold = PDType1Font.HELVETICA_BOLD,
                italic = PDType1Font.HELVETICA_OBLIQUE,
                boldItalic = PDType1Font.HELVETICA_BOLD_OBLIQUE,
                isUnicodeTrueType = false,
            )
        } else {
            ExportFonts(null, null, null, null, isUnicodeTrueType = false)
        }
    }

    private fun drawCenteredVectorText(
        cs: PDPageContentStream,
        font: PDFont?,
        text: String,
        cxPt: Float,
        cyPt: Float,
        fontSizePt: Float,
        rotationDeg: Float,
        argb: Int,
        isUnicode: Boolean,
    ) {
        if (font == null) return
        val safeText = sanitizeForFont(text, isUnicode)
        if (safeText.isEmpty()) return
        val w = safeStringWidthPt(font, safeText, fontSizePt, isUnicode)
        cs.saveGraphicsState()
        val tf = AffineTransform()
        tf.translate(cxPt.toDouble(), cyPt.toDouble())
        if (rotationDeg != 0f) {
            tf.rotate(Math.toRadians(rotationDeg.toDouble()))
        }
        cs.transform(Matrix(tf))
        drawVectorText(cs, font, safeText, -w * 0.5f, -fontSizePt * 0.32f, fontSizePt, argb, isUnicode)
        cs.restoreGraphicsState()
    }

    private fun drawVectorText(
        cs: PDPageContentStream,
        font: PDFont?,
        text: String,
        xPt: Float,
        yPt: Float,
        fontSizePt: Float,
        argb: Int,
        isUnicode: Boolean,
    ) {
        if (font == null) return
        val safeText = sanitizeForFont(text, isUnicode)
        if (safeText.isEmpty()) return
        runCatching {
            cs.beginText()
            cs.setFont(font, fontSizePt)
            setFillArgb(cs, argb)
            cs.newLineAtOffset(xPt, yPt)
            cs.showText(safeText)
            cs.endText()
        }
    }

    private fun safeStringWidthPt(font: PDFont?, text: String, fontSizePt: Float, isUnicode: Boolean): Float {
        val safe = sanitizeForFont(text, isUnicode)
        if (safe.isEmpty()) return 0f
        if (font == null) return safe.length * fontSizePt * 0.55f
        return runCatching { font.getStringWidth(safe) / 1000f * fontSizePt }
            .getOrElse { safe.length * fontSizePt * 0.55f }
    }

    private fun sanitizeForFont(text: String, isUnicode: Boolean): String {
        val cleaned = text.replace("\r", "").replace("\t", "    ")
        if (isUnicode) return cleaned
        // Map common engineering/math Unicode characters cleanly for Type1 WinAnsi fallback
        return buildString(cleaned.length) {
            for (ch in cleaned) {
                when (ch) {
                    '×' -> append('x')
                    '·' -> append('.')
                    '−' -> append('-')
                    '√' -> append("sqrt")
                    'α' -> append("alpha")
                    'β' -> append("beta")
                    'γ' -> append("gamma")
                    'π' -> append("pi")
                    '°' -> append(" deg")
                    '²' -> append("^2")
                    '³' -> append("^3")
                    '∫' -> append("Int")
                    else -> if (ch.code in 32..255) append(ch) else append('?')
                }
            }
        }
    }

    private fun wrapLines(
        font: PDFont?,
        text: String,
        maxWidthPt: Float,
        fontSizePt: Float,
        isUnicode: Boolean,
    ): List<String> {
        val result = ArrayList<String>()
        for (para in text.split('\n')) {
            if (para.isEmpty()) {
                result.add("")
                continue
            }
            val words = para.split(' ')
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (safeStringWidthPt(font, candidate, fontSizePt, isUnicode) <= maxWidthPt || current.isEmpty()) {
                    current = candidate
                } else {
                    result.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) result.add(current)
        }
        return result
    }

    // -------------------------------------------------------------------------
    // Low-Level Color & Line Primitives
    // -------------------------------------------------------------------------

    private fun drawPdfLine(
        cs: PDPageContentStream,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        argb: Int,
        widthPt: Float,
    ) {
        setStrokeArgb(cs, argb)
        cs.setLineWidth(widthPt)
        cs.moveTo(x1, y1)
        cs.lineTo(x2, y2)
        cs.stroke()
    }

    private fun setFillArgb(cs: PDPageContentStream, argb: Int) {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        cs.setNonStrokingColor(r, g, b)
    }

    private fun setStrokeArgb(cs: PDPageContentStream, argb: Int) {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        cs.setStrokingColor(r, g, b)
    }

    private fun colorToArgb(color: androidx.compose.ui.graphics.Color): Int {
        val a = (color.alpha * 255f).roundToInt().coerceIn(0, 255)
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
