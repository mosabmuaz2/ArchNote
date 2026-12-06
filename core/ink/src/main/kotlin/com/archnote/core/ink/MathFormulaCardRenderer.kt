package com.archnote.core.ink

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Immutable
import androidx.core.graphics.withSave
import com.archnote.core.model.MathFormulaCardPayload
import com.archnote.core.model.NaturalMathNode
import com.archnote.core.model.PaperType
import kotlin.math.max

@Immutable
data class RenderMathFormulaCardItem(
    val id: String,
    val zIndex: Long,
    val anchorX: Float,
    val anchorY: Float,
    val widthUnits: Float,
    val heightUnits: Float,
    val scale: Float,
    val rotationDeg: Float,
    val payload: MathFormulaCardPayload,
    val expressionColorArgb: Int,
    val answerAccentColorArgb: Int,
    val cardBorderColorArgb: Int,
    val cardFillColorArgb: Int,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

/**
 * Crisp, 1:1 world-locked 2D textbook vector renderer for [MathFormulaCardPayload]
 * (fractions, spanning square/nth roots, superscripts, absolute bars, derivatives, integrals,
 * EQN solutions, and f(x) tables).
 *
 * Drawn inside `DrawingSurface` and `SelectionPngRenderer` via `PageViewportTransform`'s
 * `worldToScreenMatrix` / `selectedMoveMatrix` so it scales with zero drift from 50% to 500% zoom.
 */
object MathFormulaCardRenderer {

    const val DEFAULT_BASE_FONT_UNITS = 54f
    const val CARD_PAD_X_UNITS = 36f
    const val CARD_PAD_Y_UNITS = 28f
    const val CARD_CORNER_RADIUS_UNITS = 20f

    /** Contrasting accent color for the answer after `=` (Smart Dark Paper aware). */
    fun answerAccentColorFor(paperType: PaperType): Int = when (paperType) {
        PaperType.SMART_DARK -> 0xFF60A5FA.toInt() // Luminous engineering sky blue
        else -> 0xFF1D4ED8.toInt()                 // Crisp engineering royal blue
    }

    fun cardBorderColorFor(paperType: PaperType): Int = when (paperType) {
        PaperType.SMART_DARK -> 0x38FFFFFF
        else -> 0x260F172A
    }

    fun cardFillColorFor(paperType: PaperType): Int = when (paperType) {
        PaperType.SMART_DARK -> 0x18FFFFFF
        else -> 0x0A0F172A
    }

    private data class BoxMetrics(
        val width: Float,
        val ascent: Float,
        val descent: Float,
    ) {
        val height: Float get() = ascent + descent
    }

    /**
     * Measures unscaled world dimensions (`widthUnits to heightUnits`) for [payload] so
     * `EngineeringStamp.bounds` and `StampLibrary.worldBounds` match the rendered card 1:1.
     */
    fun measureWorldSize(
        payload: MathFormulaCardPayload,
        baseFontSizeUnits: Float = DEFAULT_BASE_FONT_UNITS,
    ): Pair<Float, Float> {
        val textPaint = createTextPaint(baseFontSizeUnits, 0xFF000000.toInt(), bold = false)
        val boldPaint = createTextPaint(baseFontSizeUnits, 0xFF000000.toInt(), bold = true)
        return when (payload) {
            is MathFormulaCardPayload.Calculation -> {
                val exprBox = measureNodeList(payload.expression, baseFontSizeUnits, textPaint)
                val eqW = textPaint.measureText("  =  ")
                val resW = boldPaint.measureText(payload.resultText)
                val resAsc = baseFontSizeUnits * 0.85f
                val resDesc = baseFontSizeUnits * 0.25f
                val totalW = exprBox.width + eqW + resW + CARD_PAD_X_UNITS * 2f
                val totalH = (max(exprBox.ascent, resAsc) + max(exprBox.descent, resDesc)) + CARD_PAD_Y_UNITS * 2f
                totalW.coerceAtLeast(220f) to totalH.coerceAtLeast(110f)
            }
            is MathFormulaCardPayload.EquationSystem -> {
                val titlePaint = createTextPaint(baseFontSizeUnits * 0.68f, 0xFF000000.toInt(), bold = true)
                val linePaint = createTextPaint(baseFontSizeUnits * 0.84f, 0xFF000000.toInt(), bold = false)
                val solPaint = createTextPaint(baseFontSizeUnits * 0.92f, 0xFF000000.toInt(), bold = true)
                var maxW = titlePaint.measureText(payload.title)
                for (eq in payload.equationLines) maxW = max(maxW, linePaint.measureText(eq))
                for (sol in payload.solutionLines) maxW = max(maxW, solPaint.measureText(sol))
                val lineStep = baseFontSizeUnits * 1.18f
                val h = CARD_PAD_Y_UNITS * 2f +
                    baseFontSizeUnits * 0.95f +
                    payload.equationLines.size * lineStep +
                    16f +
                    payload.solutionLines.size * (baseFontSizeUnits * 1.24f)
                (maxW + CARD_PAD_X_UNITS * 2f).coerceAtLeast(260f) to h.coerceAtLeast(140f)
            }
            is MathFormulaCardPayload.FunctionTable -> {
                val hdrPaint = createTextPaint(baseFontSizeUnits * 0.78f, 0xFF000000.toInt(), bold = false)
                val cellPaint = createTextPaint(baseFontSizeUnits * 0.76f, 0xFF000000.toInt(), bold = false)
                val fxPrefixW = hdrPaint.measureText("f(x) = ")
                val exprBox = measureNodeList(payload.functionExpr, baseFontSizeUnits * 0.78f, hdrPaint)
                var col1W = cellPaint.measureText("x").coerceAtLeast(110f)
                var col2W = cellPaint.measureText("f(x)").coerceAtLeast(140f)
                for (row in payload.rows) {
                    col1W = max(col1W, cellPaint.measureText(row.xText) + 32f)
                    col2W = max(col2W, cellPaint.measureText(row.fxText) + 32f)
                }
                val tableW = col1W + col2W + 24f
                val totalW = max(fxPrefixW + exprBox.width, tableW) + CARD_PAD_X_UNITS * 2f
                val rowH = baseFontSizeUnits * 1.05f
                val totalH = CARD_PAD_Y_UNITS * 2f + exprBox.height + 24f + (payload.rows.size + 1) * rowH
                totalW.coerceAtLeast(300f) to totalH.coerceAtLeast(180f)
            }
        }
    }

    /**
     * Draws [item] on native [Canvas] in world coordinates through [mat] (`worldToScreenMatrix` or
     * `selectedMoveMatrix`).
     */
    fun drawCardNative(
        nativeCanvas: Canvas,
        item: RenderMathFormulaCardItem,
        mat: Matrix,
    ) {
        nativeCanvas.withSave {
            concat(mat)
            translate(item.anchorX, item.anchorY)
            if (item.rotationDeg != 0f) rotate(item.rotationDeg)
            scale(item.scale, item.scale)

            val halfW = item.widthUnits * 0.5f
            val halfH = item.heightUnits * 0.5f
            val rect = RectF(-halfW, -halfH, halfW, halfH)

            // Subtle crisp card backdrop + hairline border
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = item.cardFillColorArgb
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.6f
                color = item.cardBorderColorArgb
            }
            drawRoundRect(rect, CARD_CORNER_RADIUS_UNITS, CARD_CORNER_RADIUS_UNITS, fillPaint)
            drawRoundRect(rect, CARD_CORNER_RADIUS_UNITS, CARD_CORNER_RADIUS_UNITS, borderPaint)

            val baseFont = DEFAULT_BASE_FONT_UNITS
            val exprPaint = createTextPaint(baseFont, item.expressionColorArgb, bold = false)
            val ansPaint = createTextPaint(baseFont, item.answerAccentColorArgb, bold = true)
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = item.expressionColorArgb
                strokeWidth = (baseFont * 0.055f).coerceAtLeast(2.2f)
            }

            when (val payload = item.payload) {
                is MathFormulaCardPayload.Calculation -> {
                    val exprBox = measureNodeList(payload.expression, baseFont, exprPaint)
                    val eqText = "  =  "
                    val eqW = exprPaint.measureText(eqText)
                    val resAsc = baseFont * 0.85f
                    val resDesc = baseFont * 0.25f
                    val maxAsc = max(exprBox.ascent, resAsc)
                    val maxDesc = max(exprBox.descent, resDesc)
                    val baselineY = (maxAsc - maxDesc) * 0.5f
                    var x = -halfW + CARD_PAD_X_UNITS

                    x += drawNodeList(
                        canvas = this,
                        nodes = payload.expression,
                        startX = x,
                        baselineY = baselineY,
                        fontSize = baseFont,
                        textPaint = exprPaint,
                        strokePaint = strokePaint,
                    )
                    drawText(eqText, x, baselineY, exprPaint)
                    x += eqW
                    drawText(payload.resultText, x, baselineY, ansPaint)
                }

                is MathFormulaCardPayload.EquationSystem -> {
                    val titlePaint = createTextPaint(baseFont * 0.68f, item.expressionColorArgb, bold = true).apply {
                        alpha = 180
                    }
                    val eqPaint = createTextPaint(baseFont * 0.84f, item.expressionColorArgb, bold = false)
                    val solPaint = createTextPaint(baseFont * 0.92f, item.answerAccentColorArgb, bold = true)
                    val leftX = -halfW + CARD_PAD_X_UNITS
                    var y = -halfH + CARD_PAD_Y_UNITS + baseFont * 0.70f

                    drawText(payload.title, leftX, y, titlePaint)
                    y += baseFont * 0.95f
                    for (eq in payload.equationLines) {
                        drawText(eq, leftX, y, eqPaint)
                        y += baseFont * 1.18f
                    }
                    // Thin accent separator
                    val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.cardBorderColorArgb
                        strokeWidth = 2.4f
                    }
                    drawLine(leftX, y - baseFont * 0.72f, halfW - CARD_PAD_X_UNITS, y - baseFont * 0.72f, sepPaint)
                    y += 14f
                    for (sol in payload.solutionLines) {
                        drawText(sol, leftX, y, solPaint)
                        y += baseFont * 1.24f
                    }
                }

                is MathFormulaCardPayload.FunctionTable -> {
                    val hdrSize = baseFont * 0.78f
                    val hdrPaint = createTextPaint(hdrSize, item.expressionColorArgb, bold = false)
                    val hdrStroke = Paint(strokePaint).apply { strokeWidth = (hdrSize * 0.055f).coerceAtLeast(2f) }
                    val colHdrPaint = createTextPaint(baseFont * 0.72f, item.expressionColorArgb, bold = true)
                    val xCellPaint = createTextPaint(baseFont * 0.76f, item.expressionColorArgb, bold = false)
                    val fxCellPaint = createTextPaint(baseFont * 0.76f, item.answerAccentColorArgb, bold = true)
                    val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.cardBorderColorArgb
                        strokeWidth = 2.0f
                    }

                    val leftX = -halfW + CARD_PAD_X_UNITS
                    val rightX = halfW - CARD_PAD_X_UNITS
                    val exprBox = measureNodeList(payload.functionExpr, hdrSize, hdrPaint)
                    val hdrBaselineY = -halfH + CARD_PAD_Y_UNITS + exprBox.ascent

                    val prefix = "f(x) = "
                    drawText(prefix, leftX, hdrBaselineY, hdrPaint)
                    drawNodeList(
                        canvas = this,
                        nodes = payload.functionExpr,
                        startX = leftX + hdrPaint.measureText(prefix),
                        baselineY = hdrBaselineY,
                        fontSize = hdrSize,
                        textPaint = hdrPaint,
                        strokePaint = hdrStroke,
                    )

                    val tableTop = -halfH + CARD_PAD_Y_UNITS + exprBox.height + 20f
                    val rowH = baseFont * 1.05f
                    val midX = leftX + (rightX - leftX) * 0.44f

                    // Header row
                    drawLine(leftX, tableTop, rightX, tableTop, gridPaint)
                    drawText("x", leftX + 12f, tableTop + rowH * 0.72f, colHdrPaint)
                    drawText("f(x)", midX + 16f, tableTop + rowH * 0.72f, colHdrPaint)
                    drawLine(leftX, tableTop + rowH, rightX, tableTop + rowH, gridPaint)

                    // Data rows
                    var curY = tableTop + rowH
                    for (row in payload.rows) {
                        drawText(row.xText, leftX + 12f, curY + rowH * 0.72f, xCellPaint)
                        drawText(row.fxText, midX + 16f, curY + rowH * 0.72f, fxCellPaint)
                        curY += rowH
                        drawLine(leftX, curY, rightX, curY, gridPaint)
                    }
                    // Vertical divider
                    drawLine(midX, tableTop, midX, curY, gridPaint)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Recursive 2D AST Measurement & Drawing
    // -------------------------------------------------------------------------

    private fun createTextPaint(size: Float, colorArgb: Int, bold: Boolean): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isSubpixelText = true
            textSize = size.coerceAtLeast(12f)
            color = colorArgb
            typeface = Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun measureNodeList(
        nodes: List<NaturalMathNode>,
        fontSize: Float,
        basePaint: Paint,
    ): BoxMetrics {
        if (nodes.isEmpty()) {
            return BoxMetrics(fontSize * 0.55f, fontSize * 0.78f, fontSize * 0.22f)
        }
        var totalW = 0f
        var maxAsc = fontSize * 0.78f
        var maxDesc = fontSize * 0.22f
        for (node in nodes) {
            val m = measureNode(node, fontSize, basePaint)
            totalW += m.width
            maxAsc = max(maxAsc, m.ascent)
            maxDesc = max(maxDesc, m.descent)
        }
        return BoxMetrics(totalW, maxAsc, maxDesc)
    }

    private fun measureNode(
        node: NaturalMathNode,
        fontSize: Float,
        basePaint: Paint,
    ): BoxMetrics {
        val p = Paint(basePaint).apply { textSize = fontSize }
        val axisOffset = fontSize * 0.30f
        return when (node) {
            is NaturalMathNode.Token -> {
                val w = p.measureText(node.text)
                BoxMetrics(w, fontSize * 0.80f, fontSize * 0.24f)
            }
            is NaturalMathNode.Fraction -> {
                val subSize = fontSize * 0.78f
                val num = measureNodeList(node.numerator, subSize, basePaint)
                val den = measureNodeList(node.denominator, subSize, basePaint)
                val barPad = fontSize * 0.14f
                val gap = fontSize * 0.12f
                val w = max(num.width, den.width) + barPad * 2f
                val asc = axisOffset + gap + num.height
                val desc = (gap + den.height - axisOffset).coerceAtLeast(fontSize * 0.25f)
                BoxMetrics(w + fontSize * 0.10f, asc, desc)
            }
            is NaturalMathNode.Sqrt -> {
                val rad = measureNodeList(node.radicand, fontSize, basePaint)
                val hookW = fontSize * 0.56f
                val overbarPad = fontSize * 0.16f
                BoxMetrics(hookW + rad.width + fontSize * 0.12f, rad.ascent + overbarPad, rad.descent)
            }
            is NaturalMathNode.NthRoot -> {
                val idxSize = fontSize * 0.56f
                val idxBox = measureNodeList(node.index, idxSize, basePaint)
                val rad = measureNodeList(node.radicand, fontSize, basePaint)
                val hookW = max(fontSize * 0.58f, idxBox.width + fontSize * 0.22f)
                val overbarPad = fontSize * 0.16f
                BoxMetrics(hookW + rad.width + fontSize * 0.12f, max(rad.ascent + overbarPad, idxBox.height + fontSize * 0.22f), rad.descent)
            }
            is NaturalMathNode.Power -> {
                val baseBox = measureNodeList(node.base, fontSize, basePaint)
                val expSize = fontSize * 0.62f
                val expBox = measureNodeList(node.exponent, expSize, basePaint)
                val lift = fontSize * 0.44f
                BoxMetrics(
                    width = baseBox.width + expBox.width + fontSize * 0.06f,
                    ascent = max(baseBox.ascent, lift + expBox.ascent),
                    descent = baseBox.descent,
                )
            }
            is NaturalMathNode.Abs -> {
                val inner = measureNodeList(node.inner, fontSize, basePaint)
                val barSpace = fontSize * 0.22f
                BoxMetrics(inner.width + barSpace * 2f, inner.ascent + fontSize * 0.06f, inner.descent + fontSize * 0.06f)
            }
            is NaturalMathNode.Derivative -> {
                val subSize = fontSize * 0.74f
                val sp = Paint(basePaint).apply { textSize = subSize }
                val opW = max(sp.measureText("d"), sp.measureText("dx")) + fontSize * 0.18f
                val opAsc = axisOffset + fontSize * 0.12f + subSize
                val opDesc = (fontSize * 0.12f + subSize - axisOffset).coerceAtLeast(fontSize * 0.24f)
                val exprBox = measureNodeList(node.expression, fontSize, basePaint)
                val parensW = p.measureText("(") + p.measureText(")")
                var totalW = opW + fontSize * 0.10f + parensW + exprBox.width
                var maxAsc = max(opAsc, exprBox.ascent)
                var maxDesc = max(opDesc, exprBox.descent)
                if (node.evalAt.isNotEmpty()) {
                    val evalBox = measureNodeList(node.evalAt, subSize, basePaint)
                    totalW += fontSize * 0.26f + sp.measureText("x=") + evalBox.width
                    maxDesc = max(maxDesc, fontSize * 0.48f)
                }
                BoxMetrics(totalW, maxAsc, maxDesc)
            }
            is NaturalMathNode.Integral -> {
                val limitSize = fontSize * 0.56f
                val lowerBox = if (node.lower.isNotEmpty()) measureNodeList(node.lower, limitSize, basePaint) else null
                val upperBox = if (node.upper.isNotEmpty()) measureNodeList(node.upper, limitSize, basePaint) else null
                val bodyBox = measureNodeList(node.integrand, fontSize, basePaint)
                val dxW = p.measureText(" dx")
                val symW = fontSize * 0.62f
                val limitsW = max(lowerBox?.width ?: 0f, upperBox?.width ?: 0f)
                val asc = max(fontSize * 1.15f, max(bodyBox.ascent, fontSize * 0.70f + (upperBox?.height ?: 0f)))
                val desc = max(fontSize * 0.65f, max(bodyBox.descent, fontSize * 0.35f + (lowerBox?.height ?: 0f)))
                BoxMetrics(symW + limitsW + fontSize * 0.14f + bodyBox.width + dxW, asc, desc)
            }
        }
    }

    private fun drawNodeList(
        canvas: Canvas,
        nodes: List<NaturalMathNode>,
        startX: Float,
        baselineY: Float,
        fontSize: Float,
        textPaint: Paint,
        strokePaint: Paint,
    ): Float {
        if (nodes.isEmpty()) {
            return fontSize * 0.55f
        }
        var x = startX
        for (node in nodes) {
            x += drawNode(canvas, node, x, baselineY, fontSize, textPaint, strokePaint)
        }
        return x - startX
    }

    private fun drawNode(
        canvas: Canvas,
        node: NaturalMathNode,
        x: Float,
        baselineY: Float,
        fontSize: Float,
        textPaint: Paint,
        strokePaint: Paint,
    ): Float {
        val p = Paint(textPaint).apply { textSize = fontSize }
        val axisY = baselineY - fontSize * 0.30f
        return when (node) {
            is NaturalMathNode.Token -> {
                canvas.drawText(node.text, x, baselineY, p)
                p.measureText(node.text)
            }
            is NaturalMathNode.Fraction -> {
                val subSize = fontSize * 0.78f
                val num = measureNodeList(node.numerator, subSize, textPaint)
                val den = measureNodeList(node.denominator, subSize, textPaint)
                val barPad = fontSize * 0.14f
                val gap = fontSize * 0.12f
                val barW = max(num.width, den.width) + barPad * 2f
                val barLeft = x + fontSize * 0.05f
                val numX = barLeft + (barW - num.width) * 0.5f
                val numBaseY = axisY - gap - num.descent
                val denX = barLeft + (barW - den.width) * 0.5f
                val denBaseY = axisY + gap + den.ascent

                drawNodeList(canvas, node.numerator, numX, numBaseY, subSize, textPaint, strokePaint)
                canvas.drawLine(barLeft, axisY, barLeft + barW, axisY, strokePaint)
                drawNodeList(canvas, node.denominator, denX, denBaseY, subSize, textPaint, strokePaint)
                barW + fontSize * 0.10f
            }
            is NaturalMathNode.Sqrt -> {
                val rad = measureNodeList(node.radicand, fontSize, textPaint)
                val hookW = fontSize * 0.56f
                val topY = baselineY - rad.ascent - fontSize * 0.10f
                val botY = baselineY + rad.descent * 0.55f
                val path = Path().apply {
                    moveTo(x + hookW * 0.06f, baselineY - fontSize * 0.25f)
                    lineTo(x + hookW * 0.30f, baselineY - fontSize * 0.25f)
                    lineTo(x + hookW * 0.54f, botY)
                    lineTo(x + hookW * 0.94f, topY)
                    lineTo(x + hookW + rad.width + fontSize * 0.06f, topY)
                }
                canvas.drawPath(path, strokePaint)
                drawNodeList(canvas, node.radicand, x + hookW, baselineY, fontSize, textPaint, strokePaint)
                hookW + rad.width + fontSize * 0.12f
            }
            is NaturalMathNode.NthRoot -> {
                val idxSize = fontSize * 0.56f
                val idxBox = measureNodeList(node.index, idxSize, textPaint)
                val rad = measureNodeList(node.radicand, fontSize, textPaint)
                val hookW = max(fontSize * 0.58f, idxBox.width + fontSize * 0.22f)
                val topY = baselineY - rad.ascent - fontSize * 0.10f
                val botY = baselineY + rad.descent * 0.55f
                drawNodeList(
                    canvas,
                    node.index,
                    x + (hookW * 0.50f - idxBox.width * 0.5f).coerceAtLeast(0f),
                    baselineY - fontSize * 0.42f,
                    idxSize,
                    textPaint,
                    strokePaint,
                )
                val path = Path().apply {
                    moveTo(x + hookW * 0.12f, baselineY - fontSize * 0.22f)
                    lineTo(x + hookW * 0.34f, baselineY - fontSize * 0.22f)
                    lineTo(x + hookW * 0.56f, botY)
                    lineTo(x + hookW * 0.94f, topY)
                    lineTo(x + hookW + rad.width + fontSize * 0.06f, topY)
                }
                canvas.drawPath(path, strokePaint)
                drawNodeList(canvas, node.radicand, x + hookW, baselineY, fontSize, textPaint, strokePaint)
                hookW + rad.width + fontSize * 0.12f
            }
            is NaturalMathNode.Power -> {
                val baseW = drawNodeList(canvas, node.base, x, baselineY, fontSize, textPaint, strokePaint)
                val expSize = fontSize * 0.62f
                val expW = drawNodeList(
                    canvas,
                    node.exponent,
                    x + baseW + fontSize * 0.03f,
                    baselineY - fontSize * 0.44f,
                    expSize,
                    textPaint,
                    strokePaint,
                )
                baseW + expW + fontSize * 0.06f
            }
            is NaturalMathNode.Abs -> {
                val inner = measureNodeList(node.inner, fontSize, textPaint)
                val barSpace = fontSize * 0.22f
                val topY = baselineY - inner.ascent - fontSize * 0.04f
                val botY = baselineY + inner.descent + fontSize * 0.04f
                canvas.drawLine(x + barSpace * 0.5f, topY, x + barSpace * 0.5f, botY, strokePaint)
                drawNodeList(canvas, node.inner, x + barSpace, baselineY, fontSize, textPaint, strokePaint)
                val rightBarX = x + barSpace + inner.width + barSpace * 0.5f
                canvas.drawLine(rightBarX, topY, rightBarX, botY, strokePaint)
                inner.width + barSpace * 2f
            }
            is NaturalMathNode.Derivative -> {
                val subSize = fontSize * 0.74f
                val sp = Paint(textPaint).apply { textSize = subSize }
                val dW = sp.measureText("d")
                val dxW = sp.measureText("dx")
                val opW = max(dW, dxW) + fontSize * 0.18f
                val gap = fontSize * 0.10f
                canvas.drawText("d", x + (opW - dW) * 0.5f, axisY - gap, sp)
                canvas.drawLine(x + fontSize * 0.04f, axisY, x + opW - fontSize * 0.04f, axisY, strokePaint)
                canvas.drawText("dx", x + (opW - dxW) * 0.5f, axisY + gap + subSize * 0.78f, sp)

                var cx = x + opW + fontSize * 0.10f
                canvas.drawText("(", cx, baselineY, p)
                cx += p.measureText("(")
                cx += drawNodeList(canvas, node.expression, cx, baselineY, fontSize, textPaint, strokePaint)
                canvas.drawText(")", cx, baselineY, p)
                cx += p.measureText(")")

                if (node.evalAt.isNotEmpty()) {
                    val barX = cx + fontSize * 0.12f
                    canvas.drawLine(barX, baselineY - fontSize * 0.90f, barX, baselineY + fontSize * 0.45f, strokePaint)
                    cx = barX + fontSize * 0.12f
                    val evalY = baselineY + fontSize * 0.36f
                    canvas.drawText("x=", cx, evalY, sp)
                    cx += sp.measureText("x=")
                    cx += drawNodeList(canvas, node.evalAt, cx, evalY, subSize, textPaint, strokePaint)
                }
                cx - x
            }
            is NaturalMathNode.Integral -> {
                val limitSize = fontSize * 0.56f
                val lowerBox = if (node.lower.isNotEmpty()) measureNodeList(node.lower, limitSize, textPaint) else null
                val upperBox = if (node.upper.isNotEmpty()) measureNodeList(node.upper, limitSize, textPaint) else null
                val symW = fontSize * 0.62f
                val intPaint = Paint(textPaint).apply { textSize = fontSize * 1.55f }
                canvas.drawText("∫", x, baselineY + fontSize * 0.22f, intPaint)

                val limitsX = x + symW * 0.85f
                if (node.upper.isNotEmpty()) {
                    drawNodeList(canvas, node.upper, limitsX, baselineY - fontSize * 0.72f, limitSize, textPaint, strokePaint)
                }
                if (node.lower.isNotEmpty()) {
                    drawNodeList(canvas, node.lower, limitsX, baselineY + fontSize * 0.52f, limitSize, textPaint, strokePaint)
                }
                val limitsW = max(lowerBox?.width ?: 0f, upperBox?.width ?: 0f)
                var cx = x + symW + limitsW + fontSize * 0.14f
                cx += drawNodeList(canvas, node.integrand, cx, baselineY, fontSize, textPaint, strokePaint)
                canvas.drawText(" dx", cx, baselineY, p)
                cx += p.measureText(" dx")
                cx - x
            }
        }
    }
}
