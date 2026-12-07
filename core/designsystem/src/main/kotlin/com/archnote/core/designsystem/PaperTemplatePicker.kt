package com.archnote.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.PaperType
import com.archnote.core.model.TemplateSpacingFamily
import com.archnote.core.model.TemplateType
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Shared pure-Compose vector renderer for all ArchNote paper templates.
 * Used by both full-canvas `PaperTemplateRenderer` (with Law P-4 6 dp LOD) and
 * [PaperTemplatePreviewCard] live miniature previews (zero allocations inside draw scope).
 */
object PaperTemplateVectorDrawer {

    fun DrawScope.drawTemplatePattern(
        pageWidthUnits: Float,
        pageHeightUnits: Float,
        scale: Float,
        panX: Float,
        panY: Float,
        palette: PaperPalette,
        template: TemplateType,
        spacingMm: Float? = null,
        minSpacingPx: Float = 6f * density,
        minorStrokePx: Float = (0.75f * density).coerceAtLeast(1f),
        majorStrokePx: Float = (1.15f * density).coerceAtLeast(1.5f),
        dotRadiusPx: Float = (0.9f * density).coerceAtLeast(1.2f),
        dividerStrokePx: Float = (1.35f * density).coerceAtLeast(1.75f),
        clipLeft: Float = panX.coerceAtLeast(0f),
        clipTop: Float = panY.coerceAtLeast(0f),
        clipRight: Float = (panX + pageWidthUnits * scale).coerceAtMost(size.width),
        clipBottom: Float = (panY + pageHeightUnits * scale).coerceAtMost(size.height),
    ) {
        if (template == TemplateType.BLANK) return
        if (clipRight <= clipLeft || clipBottom <= clipTop || scale <= 0f) return

        clipRect(
            left = clipLeft,
            top = clipTop,
            right = clipRight,
            bottom = clipBottom,
        ) {
            val visWorldLeft = ((clipLeft - panX) / scale).coerceIn(0f, pageWidthUnits)
            val visWorldTop = ((clipTop - panY) / scale).coerceIn(0f, pageHeightUnits)
            val visWorldRight = ((clipRight - panX) / scale).coerceIn(0f, pageWidthUnits)
            val visWorldBottom = ((clipBottom - panY) / scale).coerceIn(0f, pageHeightUnits)

            val resolvedSpacingMm = PaperSpacingConfig.effectiveSpacingMm(
                template = template,
                pageSpacingMm = spacingMm,
            )
            val resolvedStepUnits = PaperSpacingConfig.mmToWorldUnits(resolvedSpacingMm)

            when (template) {
                TemplateType.GRID_5MM -> {
                    val minorStep = resolvedStepUnits.coerceAtLeast(10f)
                    val drawMinor = minorStep * scale >= minSpacingPx
                    val majorEvery = 5

                    val startIdxX = floor(visWorldLeft / minorStep).toInt().coerceAtLeast(0)
                    val endIdxX = ceil(visWorldRight / minorStep).toInt()
                    for (i in startIdxX..endIdxX) {
                        val wx = i * minorStep
                        if (wx <= 0f || wx >= pageWidthUnits) continue
                        val isMajor = (i % majorEvery == 0)
                        if (!isMajor && !drawMinor) continue
                        val sx = wx * scale + panX
                        drawLine(
                            color = if (isMajor) palette.majorLine else palette.minorLine,
                            start = Offset(sx, clipTop),
                            end = Offset(sx, clipBottom),
                            strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                        )
                    }

                    val startIdxY = floor(visWorldTop / minorStep).toInt().coerceAtLeast(0)
                    val endIdxY = ceil(visWorldBottom / minorStep).toInt()
                    for (j in startIdxY..endIdxY) {
                        val wy = j * minorStep
                        if (wy <= 0f || wy >= pageHeightUnits) continue
                        val isMajor = (j % majorEvery == 0)
                        if (!isMajor && !drawMinor) continue
                        val sy = wy * scale + panY
                        drawLine(
                            color = if (isMajor) palette.majorLine else palette.minorLine,
                            start = Offset(clipLeft, sy),
                            end = Offset(clipRight, sy),
                            strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                        )
                    }
                }

                TemplateType.MILLIMETER -> {
                    val medStep = resolvedStepUnits.coerceAtLeast(25f)
                    val step1mm = medStep / 5f
                    val draw1mm = step1mm * scale >= minSpacingPx
                    val draw5mm = medStep * scale >= minSpacingPx
                    val subStrokePx = (minorStrokePx * 0.72f).coerceAtLeast(0.65f)
                    val medStrokePx = (minorStrokePx * 1.12f).coerceAtLeast(0.95f)
                    val subColor = palette.minorLine.copy(alpha = (palette.minorLine.alpha * 0.65f).coerceIn(0f, 1f))

                    val startIdxX = floor(visWorldLeft / step1mm).toInt().coerceAtLeast(1)
                    val endIdxX = ceil(visWorldRight / step1mm).toInt()
                    for (i in startIdxX..endIdxX) {
                        val wx = i * step1mm
                        if (wx >= pageWidthUnits) continue
                        val is10mm = (i % 10 == 0)
                        val is5mm = !is10mm && (i % 5 == 0)
                        if (!is10mm && !is5mm && !draw1mm) continue
                        if (is5mm && !draw5mm) continue
                        val sx = wx * scale + panX
                        drawLine(
                            color = when {
                                is10mm -> palette.majorLine
                                is5mm -> palette.minorLine
                                else -> subColor
                            },
                            start = Offset(sx, clipTop),
                            end = Offset(sx, clipBottom),
                            strokeWidth = when {
                                is10mm -> majorStrokePx
                                is5mm -> medStrokePx
                                else -> subStrokePx
                            },
                        )
                    }

                    val startIdxY = floor(visWorldTop / step1mm).toInt().coerceAtLeast(1)
                    val endIdxY = ceil(visWorldBottom / step1mm).toInt()
                    for (j in startIdxY..endIdxY) {
                        val wy = j * step1mm
                        if (wy >= pageHeightUnits) continue
                        val is10mm = (j % 10 == 0)
                        val is5mm = !is10mm && (j % 5 == 0)
                        if (!is10mm && !is5mm && !draw1mm) continue
                        if (is5mm && !draw5mm) continue
                        val sy = wy * scale + panY
                        drawLine(
                            color = when {
                                is10mm -> palette.majorLine
                                is5mm -> palette.minorLine
                                else -> subColor
                            },
                            start = Offset(clipLeft, sy),
                            end = Offset(clipRight, sy),
                            strokeWidth = when {
                                is10mm -> majorStrokePx
                                is5mm -> medStrokePx
                                else -> subStrokePx
                            },
                        )
                    }
                }

                TemplateType.DOT_5MM -> {
                    val step = resolvedStepUnits.coerceAtLeast(10f)
                    val actualStep = if (step * scale >= minSpacingPx) step else step * 2f
                    val startX = ceil(visWorldLeft / actualStep).toInt().coerceAtLeast(1)
                    val endX = floor(visWorldRight / actualStep).toInt()
                    val startY = ceil(visWorldTop / actualStep).toInt().coerceAtLeast(1)
                    val endY = floor(visWorldBottom / actualStep).toInt()

                    for (iy in startY..endY) {
                        val wy = iy * actualStep
                        if (wy >= pageHeightUnits) continue
                        val sy = wy * scale + panY
                        for (ix in startX..endX) {
                            val wx = ix * actualStep
                            if (wx >= pageWidthUnits) continue
                            val sx = wx * scale + panX
                            drawCircle(
                                color = palette.majorLine,
                                radius = dotRadiusPx,
                                center = Offset(sx, sy),
                            )
                        }
                    }
                }

                TemplateType.LINED_8MM -> {
                    val step = resolvedStepUnits.coerceAtLeast(20f)
                    val topMargin = min(200f, pageHeightUnits * 0.14f)
                    val leftMargin = min(250f, pageWidthUnits * 0.16f)

                    if (step * scale >= minSpacingPx) {
                        val startY = floor(((visWorldTop - topMargin).coerceAtLeast(0f)) / step).toInt()
                        val endY = ceil((visWorldBottom - topMargin) / step).toInt()
                        for (j in startY..endY) {
                            val wy = topMargin + j * step
                            if (wy < topMargin || wy >= pageHeightUnits) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = palette.minorLine,
                                start = Offset(clipLeft, sy),
                                end = Offset(clipRight, sy),
                                strokeWidth = minorStrokePx,
                            )
                        }
                    }
                    val marginSx = leftMargin * scale + panX
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(marginSx, clipTop),
                        end = Offset(marginSx, clipBottom),
                        strokeWidth = majorStrokePx,
                    )
                }

                TemplateType.CORNELL -> {
                    val headerBottomWorld = min(250f, pageHeightUnits * 0.14f)
                    val summaryTopWorld = pageHeightUnits * 0.82f
                    val cueDividerWorld = pageWidthUnits * 0.30f
                    val dateDividerWorld = (pageWidthUnits - min(450f, pageWidthUnits * 0.24f))
                        .coerceAtLeast(cueDividerWorld + pageWidthUnits * 0.15f)
                    val noteStep = resolvedStepUnits.coerceAtLeast(20f)
                    val headerSy = headerBottomWorld * scale + panY
                    val summarySy = summaryTopWorld * scale + panY
                    val cueSx = cueDividerWorld * scale + panX

                    if (noteStep * scale >= minSpacingPx) {
                        val notesStartX = cueSx.coerceAtLeast(clipLeft)
                        val startNote = floor(((visWorldTop - headerBottomWorld).coerceAtLeast(0f)) / noteStep).toInt()
                        val endNote = ceil((visWorldBottom.coerceAtMost(summaryTopWorld) - headerBottomWorld) / noteStep).toInt()
                        for (j in startNote..endNote) {
                            val wy = headerBottomWorld + j * noteStep
                            if (wy <= headerBottomWorld || wy >= summaryTopWorld) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = palette.minorLine,
                                start = Offset(notesStartX, sy),
                                end = Offset(clipRight, sy),
                                strokeWidth = minorStrokePx,
                            )
                        }
                        val startSum = floor(((visWorldTop - summaryTopWorld).coerceAtLeast(0f)) / noteStep).toInt()
                        val endSum = ceil((visWorldBottom - summaryTopWorld) / noteStep).toInt()
                        for (j in startSum..endSum) {
                            val wy = summaryTopWorld + j * noteStep
                            if (wy <= summaryTopWorld || wy >= pageHeightUnits) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = palette.minorLine,
                                start = Offset(clipLeft, sy),
                                end = Offset(clipRight, sy),
                                strokeWidth = minorStrokePx,
                            )
                        }
                    }

                    val dateSx = dateDividerWorld * scale + panX
                    drawLine(
                        color = palette.minorLine,
                        start = Offset(dateSx, clipTop),
                        end = Offset(dateSx, headerSy.coerceAtMost(clipBottom)),
                        strokeWidth = minorStrokePx,
                    )
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(clipLeft, headerSy),
                        end = Offset(clipRight, headerSy),
                        strokeWidth = dividerStrokePx,
                    )
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(clipLeft, summarySy),
                        end = Offset(clipRight, summarySy),
                        strokeWidth = dividerStrokePx,
                    )
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(cueSx, headerSy.coerceAtLeast(clipTop)),
                        end = Offset(cueSx, summarySy.coerceAtMost(clipBottom)),
                        strokeWidth = dividerStrokePx,
                    )
                }

                TemplateType.VOCAB_2COL -> {
                    val headerBottomWorld = min(180f, pageHeightUnits * 0.12f)
                    val lineStep = resolvedStepUnits.coerceAtLeast(20f)
                    val centerDividerWorld = pageWidthUnits * 0.5f
                    val headerSy = headerBottomWorld * scale + panY
                    val centerSx = centerDividerWorld * scale + panX

                    if (lineStep * scale >= minSpacingPx) {
                        val startY = floor(((visWorldTop - headerBottomWorld).coerceAtLeast(0f)) / lineStep).toInt()
                        val endY = ceil((visWorldBottom - headerBottomWorld) / lineStep).toInt()
                        for (j in startY..endY) {
                            val wy = headerBottomWorld + j * lineStep
                            if (wy <= headerBottomWorld || wy >= pageHeightUnits) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = palette.minorLine,
                                start = Offset(clipLeft, sy),
                                end = Offset(clipRight, sy),
                                strokeWidth = minorStrokePx,
                            )
                        }
                    }

                    drawLine(
                        color = palette.majorLine,
                        start = Offset(clipLeft, headerSy),
                        end = Offset(clipRight, headerSy),
                        strokeWidth = dividerStrokePx,
                    )
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(centerSx, clipTop),
                        end = Offset(centerSx, clipBottom),
                        strokeWidth = dividerStrokePx,
                    )
                }

                TemplateType.ISOMETRIC_30 -> {
                    val perpStep = resolvedStepUnits.coerceAtLeast(10f)
                    val drawMinor = perpStep * scale >= minSpacingPx
                    val dxVert = perpStep / (sqrt(3f) * 0.5f)
                    val tan30 = 1f / sqrt(3f)

                    val startV = floor(visWorldLeft / dxVert).toInt().coerceAtLeast(0)
                    val endV = ceil(visWorldRight / dxVert).toInt()
                    for (i in startV..endV) {
                        val isMajor = (i % 5 == 0)
                        if (!isMajor && !drawMinor) continue
                        val wx = i * dxVert
                        if (wx <= 0f || wx >= pageWidthUnits) continue
                        val sx = wx * scale + panX
                        drawLine(
                            color = if (isMajor) palette.majorLine else palette.minorLine,
                            start = Offset(sx, clipTop),
                            end = Offset(sx, clipBottom),
                            strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                        )
                    }

                    val dyStep = perpStep / (sqrt(3f) * 0.5f)
                    val minC1 = visWorldTop - visWorldRight * tan30
                    val maxC1 = visWorldBottom - visWorldLeft * tan30
                    val start1 = floor(minC1 / dyStep).toInt()
                    val end1 = ceil(maxC1 / dyStep).toInt()
                    for (k in start1..end1) {
                        val isMajor = (k % 5 == 0)
                        if (!isMajor && !drawMinor) continue
                        val c = k * dyStep
                        val yAtLeft = c + visWorldLeft * tan30
                        val yAtRight = c + visWorldRight * tan30
                        drawLine(
                            color = if (isMajor) palette.majorLine else palette.minorLine,
                            start = Offset(visWorldLeft * scale + panX, yAtLeft * scale + panY),
                            end = Offset(visWorldRight * scale + panX, yAtRight * scale + panY),
                            strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                        )
                    }

                    val minC2 = visWorldTop + visWorldLeft * tan30
                    val maxC2 = visWorldBottom + visWorldRight * tan30
                    val start2 = floor(minC2 / dyStep).toInt()
                    val end2 = ceil(maxC2 / dyStep).toInt()
                    for (k in start2..end2) {
                        val isMajor = (k % 5 == 0)
                        if (!isMajor && !drawMinor) continue
                        val c = k * dyStep
                        val yAtLeft = c - visWorldLeft * tan30
                        val yAtRight = c - visWorldRight * tan30
                        drawLine(
                            color = if (isMajor) palette.majorLine else palette.minorLine,
                            start = Offset(visWorldLeft * scale + panX, yAtLeft * scale + panY),
                            end = Offset(visWorldRight * scale + panX, yAtRight * scale + panY),
                            strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                        )
                    }
                }

                TemplateType.BLANK -> Unit
            }
        }
    }
}

private fun PaperPalette.boostedForMiniature(paperType: PaperType): PaperPalette =
    if (paperType == PaperType.SMART_DARK) {
        copy(
            minorLine = Color(0x36FFFFFF),
            majorLine = Color(0x66FFFFFF),
        )
    } else {
        copy(
            minorLine = minorLine.copy(alpha = 0.28f),
            majorLine = majorLine.copy(alpha = 0.52f),
        )
    }

private fun TemplateType.shortPreviewLabel(): String = when (this) {
    TemplateType.BLANK -> "Blank"
    TemplateType.GRID_5MM -> "Grid"
    TemplateType.DOT_5MM -> "Dot Grid"
    TemplateType.LINED_8MM -> "Ruled"
    TemplateType.ISOMETRIC_30 -> "Isometric 30°"
    TemplateType.MILLIMETER -> "Millimeter"
    TemplateType.CORNELL -> "Cornell"
    TemplateType.VOCAB_2COL -> "Two-Column"
}

/**
 * Reusable live vector miniature preview card for any [TemplateType].
 *
 * Renders the actual template pattern using [PaperTemplateVectorDrawer] tinted with the chosen
 * [paperType], matching the selected [paperSize] + [orientation] aspect ratio, and reflecting
 * live [lineSpacingMm] / [gridSpacingMm] spacing presets immediately.
 */
@Composable
fun PaperTemplatePreviewCard(
    template: TemplateType,
    selected: Boolean,
    paperType: PaperType,
    paperSize: PaperSize = PaperSize.A4,
    orientation: PaperOrientation = PaperOrientation.PORTRAIT,
    lineSpacingMm: Float = PaperSpacingConfig.DEFAULT_RULED_MM,
    gridSpacingMm: Float = PaperSpacingConfig.DEFAULT_GRID_MM,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    previewBoxHeight: Dp = 84.dp,
) {
    val colors = LocalArchNoteColors.current
    val basePalette = PaperPalettes.forPaper(paperType)
    val previewPalette = basePalette.boostedForMiniature(paperType)
    val (rawWUnits, rawHUnits) = paperSize.dimensionsWorldUnits(orientation)
    val pageAspect = (rawWUnits / rawHUnits).coerceIn(0.62f, 1.55f)
    val spacingFamily = PaperSpacingConfig.familyFor(template)
    val liveSpacingMm = when (spacingFamily) {
        TemplateSpacingFamily.NONE -> null
        TemplateSpacingFamily.RULED -> PaperSpacingConfig.clampSpacingMm(template, lineSpacingMm)
        TemplateSpacingFamily.GRID -> PaperSpacingConfig.clampSpacingMm(template, gridSpacingMm)
    }

    // Representative zoomed-in miniature world dimensions so 2.5mm vs 5mm vs 10mm grids
    // and 5mm vs 7mm vs 9mm ruled spacing are immediately unmistakable on thumbnail cards.
    val previewWorldShortEdge = when (template) {
        TemplateType.MILLIMETER -> 520f       // 52 mm window -> shows 10mm/5mm/1mm 3-tier mesh crisply
        TemplateType.GRID_5MM,
        TemplateType.DOT_5MM,
        TemplateType.ISOMETRIC_30,
        -> 640f                               // 64 mm window -> 2.5mm/5mm/7mm/10mm densities stand out
        TemplateType.LINED_8MM -> 760f        // 76 mm window -> 5mm/7mm/9mm/11mm ruled spacing is clear
        TemplateType.CORNELL,
        TemplateType.VOCAB_2COL,
        -> 960f                               // 96 mm window -> full structural zones + live ruled lines
        TemplateType.BLANK -> 1000f
    }
    val (previewWorldW, previewWorldH) = if (pageAspect <= 1f) {
        previewWorldShortEdge to (previewWorldShortEdge / pageAspect)
    } else {
        (previewWorldShortEdge * pageAspect) to previewWorldShortEdge
    }

    val cardShape = RoundedCornerShape(10.dp)
    val sheetShape = RoundedCornerShape(6.dp)

    Column(
        modifier = modifier
            .clip(cardShape)
            .clickable(onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(previewBoxHeight)
                .clip(cardShape)
                .background(
                    if (selected) colors.primaryContainer.copy(alpha = 0.45f) else colors.desk.copy(alpha = 0.50f),
                )
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) colors.primary else colors.outlineHairline,
                    shape = cardShape,
                )
                .padding(6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .aspectRatio(pageAspect)
                    .clip(sheetShape)
                    .border(
                        width = 0.75.dp,
                        color = if (paperType == PaperType.SMART_DARK) {
                            Color.White.copy(alpha = 0.16f)
                        } else {
                            Color.Black.copy(alpha = 0.14f)
                        },
                        shape = sheetShape,
                    ),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cornerPx = 4f * density
                    drawRoundRect(
                        color = previewPalette.background,
                        topLeft = Offset.Zero,
                        size = Size(w, h),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                    )
                    if (template != TemplateType.BLANK && previewWorldW > 0f && previewWorldH > 0f) {
                        val scale = min(w / previewWorldW, h / previewWorldH)
                        val minLinePx = when (template) {
                            TemplateType.MILLIMETER -> 1.1f * density
                            else -> 1.8f * density
                        }
                        with(PaperTemplateVectorDrawer) {
                            drawTemplatePattern(
                                pageWidthUnits = previewWorldW,
                                pageHeightUnits = previewWorldH,
                                scale = scale,
                                panX = 0f,
                                panY = 0f,
                                palette = previewPalette,
                                template = template,
                                spacingMm = liveSpacingMm,
                                minSpacingPx = minLinePx,
                                minorStrokePx = (0.55f * density).coerceAtLeast(0.75f),
                                majorStrokePx = (0.95f * density).coerceAtLeast(1.15f),
                                dotRadiusPx = (0.95f * density).coerceAtLeast(1.1f),
                                dividerStrokePx = (1.1f * density).coerceAtLeast(1.3f),
                                clipLeft = 0f,
                                clipTop = 0f,
                                clipRight = w,
                                clipBottom = h,
                            )
                        }
                    }
                }
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ArchNoteIcons.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }

        Text(
            text = template.shortPreviewLabel(),
            style = ArchNoteTypography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) colors.primary else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Multi-column grid of live [PaperTemplatePreviewCard]s used in both `CreateNotebookSheet`
 * and the Editor's `Paper & Template` popover.
 */
@Composable
fun PaperTemplatePreviewGrid(
    templates: List<TemplateType> = TemplateType.entries,
    selectedTemplate: TemplateType,
    paperType: PaperType,
    paperSize: PaperSize = PaperSize.A4,
    orientation: PaperOrientation = PaperOrientation.PORTRAIT,
    lineSpacingMm: Float = PaperSpacingConfig.DEFAULT_RULED_MM,
    gridSpacingMm: Float = PaperSpacingConfig.DEFAULT_GRID_MM,
    columns: Int = 4,
    previewBoxHeight: Dp = 84.dp,
    onSelectTemplate: (TemplateType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeCols = columns.coerceAtLeast(1)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        templates.chunked(safeCols).forEach { rowTemplates ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowTemplates.forEach { tpl ->
                    PaperTemplatePreviewCard(
                        template = tpl,
                        selected = tpl == selectedTemplate,
                        paperType = paperType,
                        paperSize = paperSize,
                        orientation = orientation,
                        lineSpacingMm = lineSpacingMm,
                        gridSpacingMm = gridSpacingMm,
                        previewBoxHeight = previewBoxHeight,
                        onClick = { onSelectTemplate(tpl) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(safeCols - rowTemplates.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
