package com.archnote.core.ink

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import com.archnote.core.designsystem.PaperPalette
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.TemplateType
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Crisp, zoom-independent vector paper & engineering/study template renderer
 * (DESIGN_SYSTEM §3.1, Law P-4 LOD: hide minor lines when on-screen spacing < 6 dp).
 * Zero allocations inside onDraw.
 */
object PaperTemplateRenderer {

    fun DrawScope.drawPageAndTemplate(
        pageWidthUnits: Float,
        pageHeightUnits: Float,
        scale: Float,
        panX: Float,
        panY: Float,
        palette: PaperPalette,
        template: TemplateType,
        spacingMm: Float? = null,
    ) {
        val left = panX
        val top = panY
        val widthPx = pageWidthUnits * scale
        val heightPx = pageHeightUnits * scale
        val cornerPx = 2f * density

        // Soft page edge shadow (DESIGN_SYSTEM §3.1: y 1dp, subtle spread)
        drawRoundRect(
            color = palette.pageShadowColor,
            topLeft = Offset(left - 1f * density, top + 2f * density),
            size = Size(widthPx + 2f * density, heightPx + 2f * density),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
        )

        // Page background fill
        drawRoundRect(
            color = palette.background,
            topLeft = Offset(left, top),
            size = Size(widthPx, heightPx),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
        )

        if (template == TemplateType.BLANK) return

        val minorStrokePx = (0.75f * density).coerceAtLeast(1f)
        val majorStrokePx = (1.15f * density).coerceAtLeast(1.5f)
        val minSpacingPx = 6f * density // Law P-4: hide minor lines when screen spacing < 6 dp

        clipRect(
            left = left.coerceAtLeast(0f),
            top = top.coerceAtLeast(0f),
            right = (left + widthPx).coerceAtMost(size.width),
            bottom = (top + heightPx).coerceAtMost(size.height),
        ) {
            val visWorldLeft = ((0f - panX) / scale).coerceIn(0f, pageWidthUnits)
            val visWorldTop = ((0f - panY) / scale).coerceIn(0f, pageHeightUnits)
            val visWorldRight = ((size.width - panX) / scale).coerceIn(0f, pageWidthUnits)
            val visWorldBottom = ((size.height - panY) / scale).coerceIn(0f, pageHeightUnits)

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

                    // Vertical lines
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
                            start = Offset(sx, top.coerceAtLeast(0f)),
                            end = Offset(sx, (top + heightPx).coerceAtMost(size.height)),
                            strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                        )
                    }

                    // Horizontal lines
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
                            start = Offset(left.coerceAtLeast(0f), sy),
                            end = Offset((left + widthPx).coerceAtMost(size.width), sy),
                            strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                        )
                    }
                }

                TemplateType.MILLIMETER -> {
                    // Scaled 3-tier technical millimeter grid: sub = gridStep/5, medium = gridStep, major = gridStep*2
                    val medStep = resolvedStepUnits.coerceAtLeast(25f)
                    val step1mm = medStep / 5f
                    val draw1mm = step1mm * scale >= minSpacingPx
                    val draw5mm = medStep * scale >= minSpacingPx
                    val subStrokePx = (0.55f * density).coerceAtLeast(0.75f)
                    val medStrokePx = (0.85f * density).coerceAtLeast(1.05f)
                    val subColor = palette.minorLine.copy(alpha = palette.minorLine.alpha * 0.65f)
                    val topClip = top.coerceAtLeast(0f)
                    val bottomClip = (top + heightPx).coerceAtMost(size.height)
                    val leftClip = left.coerceAtLeast(0f)
                    val rightClip = (left + widthPx).coerceAtMost(size.width)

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
                            start = Offset(sx, topClip),
                            end = Offset(sx, bottomClip),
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
                            start = Offset(leftClip, sy),
                            end = Offset(rightClip, sy),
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
                    val dotRadius = (0.9f * density).coerceAtLeast(1.2f)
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
                                radius = dotRadius,
                                center = Offset(sx, sy),
                            )
                        }
                    }
                }

                TemplateType.LINED_8MM -> {
                    val step = resolvedStepUnits.coerceAtLeast(20f)
                    val topMargin = 200f // 20 mm
                    val leftMargin = 250f // 25 mm

                    if (step * scale >= minSpacingPx) {
                        val startY = floor(((visWorldTop - topMargin).coerceAtLeast(0f)) / step).toInt()
                        val endY = ceil((visWorldBottom - topMargin) / step).toInt()
                        for (j in startY..endY) {
                            val wy = topMargin + j * step
                            if (wy < topMargin || wy >= pageHeightUnits) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = palette.minorLine,
                                start = Offset(left.coerceAtLeast(0f), sy),
                                end = Offset((left + widthPx).coerceAtMost(size.width), sy),
                                strokeWidth = minorStrokePx,
                            )
                        }
                    }
                    // Left margin line
                    val marginSx = leftMargin * scale + panX
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(marginSx, top.coerceAtLeast(0f)),
                        end = Offset(marginSx, (top + heightPx).coerceAtMost(size.height)),
                        strokeWidth = majorStrokePx,
                    )
                }

                TemplateType.CORNELL -> {
                    // Cornell Notes: top Title/Date header (25 mm), left Cue column (~30% width),
                    // right 8 mm ruled Notes area, bottom Summary band (~18% height).
                    val headerBottomWorld = 250f // 25 mm
                    val summaryTopWorld = pageHeightUnits * 0.82f // bottom ~18%
                    val cueDividerWorld = pageWidthUnits * 0.30f // left ~30%
                    val dateDividerWorld = (pageWidthUnits - 450f).coerceAtLeast(cueDividerWorld + 200f)
                    val noteStep = resolvedStepUnits.coerceAtLeast(20f)
                    val pageLeftClip = left.coerceAtLeast(0f)
                    val pageRightClip = (left + widthPx).coerceAtMost(size.width)
                    val headerSy = headerBottomWorld * scale + panY
                    val summarySy = summaryTopWorld * scale + panY
                    val cueSx = cueDividerWorld * scale + panX
                    val dividerStrokePx = (1.35f * density).coerceAtLeast(1.75f)

                    // Ruled lines inside right Notes area (headerBottom .. summaryTop)
                    if (noteStep * scale >= minSpacingPx) {
                        val notesStartX = cueSx.coerceAtLeast(pageLeftClip)
                        val startNote = floor(((visWorldTop - headerBottomWorld).coerceAtLeast(0f)) / noteStep).toInt()
                        val endNote = ceil((visWorldBottom.coerceAtMost(summaryTopWorld) - headerBottomWorld) / noteStep).toInt()
                        for (j in startNote..endNote) {
                            val wy = headerBottomWorld + j * noteStep
                            if (wy <= headerBottomWorld || wy >= summaryTopWorld) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = palette.minorLine,
                                start = Offset(notesStartX, sy),
                                end = Offset(pageRightClip, sy),
                                strokeWidth = minorStrokePx,
                            )
                        }
                        // Ruled lines inside bottom Summary band (full width)
                        val startSum = floor(((visWorldTop - summaryTopWorld).coerceAtLeast(0f)) / noteStep).toInt()
                        val endSum = ceil((visWorldBottom - summaryTopWorld) / noteStep).toInt()
                        for (j in startSum..endSum) {
                            val wy = summaryTopWorld + j * noteStep
                            if (wy <= summaryTopWorld || wy >= pageHeightUnits) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = palette.minorLine,
                                start = Offset(pageLeftClip, sy),
                                end = Offset(pageRightClip, sy),
                                strokeWidth = minorStrokePx,
                            )
                        }
                    }

                    // Subtle Title / Date vertical split in top header band
                    val dateSx = dateDividerWorld * scale + panX
                    drawLine(
                        color = palette.minorLine,
                        start = Offset(dateSx, top.coerceAtLeast(0f)),
                        end = Offset(dateSx, headerSy.coerceAtMost(size.height)),
                        strokeWidth = minorStrokePx,
                    )

                    // Major structural Cornell dividers
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(pageLeftClip, headerSy),
                        end = Offset(pageRightClip, headerSy),
                        strokeWidth = dividerStrokePx,
                    )
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(pageLeftClip, summarySy),
                        end = Offset(pageRightClip, summarySy),
                        strokeWidth = dividerStrokePx,
                    )
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(cueSx, headerSy.coerceAtLeast(0f)),
                        end = Offset(cueSx, summarySy.coerceAtMost(size.height)),
                        strokeWidth = dividerStrokePx,
                    )
                }

                TemplateType.VOCAB_2COL -> {
                    // Two-Column Study / Languages: top header strip (18 mm), centered vertical divider,
                    // crisp 9 mm ruled lines across both columns.
                    val headerBottomWorld = 180f // 18 mm
                    val lineStep = resolvedStepUnits.coerceAtLeast(20f)
                    val centerDividerWorld = pageWidthUnits * 0.5f
                    val pageLeftClip = left.coerceAtLeast(0f)
                    val pageRightClip = (left + widthPx).coerceAtMost(size.width)
                    val headerSy = headerBottomWorld * scale + panY
                    val centerSx = centerDividerWorld * scale + panX
                    val dividerStrokePx = (1.35f * density).coerceAtLeast(1.75f)

                    if (lineStep * scale >= minSpacingPx) {
                        val startY = floor(((visWorldTop - headerBottomWorld).coerceAtLeast(0f)) / lineStep).toInt()
                        val endY = ceil((visWorldBottom - headerBottomWorld) / lineStep).toInt()
                        for (j in startY..endY) {
                            val wy = headerBottomWorld + j * lineStep
                            if (wy <= headerBottomWorld || wy >= pageHeightUnits) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = palette.minorLine,
                                start = Offset(pageLeftClip, sy),
                                end = Offset(pageRightClip, sy),
                                strokeWidth = minorStrokePx,
                            )
                        }
                    }

                    // Top header divider
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(pageLeftClip, headerSy),
                        end = Offset(pageRightClip, headerSy),
                        strokeWidth = dividerStrokePx,
                    )
                    // Centered vertical column divider
                    drawLine(
                        color = palette.majorLine,
                        start = Offset(centerSx, top.coerceAtLeast(0f)),
                        end = Offset(centerSx, (top + heightPx).coerceAtMost(size.height)),
                        strokeWidth = dividerStrokePx,
                    )
                }

                TemplateType.ISOMETRIC_30 -> {
                    // Lines at 90°, 30°, and 150° with configurable perpendicular spacing, major every 5 lines
                    val perpStep = resolvedStepUnits.coerceAtLeast(10f)
                    val drawMinor = perpStep * scale >= minSpacingPx
                    val dxVert = perpStep / (sqrt(3f) * 0.5f) // vertical spacing along x = step / cos(30°)
                    val tan30 = 1f / sqrt(3f) // ~0.57735

                    // 1. Vertical lines (90°)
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
                            start = Offset(sx, top.coerceAtLeast(0f)),
                            end = Offset(sx, (top + heightPx).coerceAtMost(size.height)),
                            strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                        )
                    }

                    // 2. 30° diagonals: y - x * tan30 = k * dyStep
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

                    // 3. 150° diagonals: y + x * tan30 = k * dyStep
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

    /**
     * Draws the expanded writing margin background, crisp zoom-independent pattern (`Plain`,
     * `5mm Grid`, `Ruled`), and subtle hairline divider for PDF-backed pages (Phase 5B).
     */
    fun DrawScope.drawPdfMarginPattern(
        slideWidthUnits: Float,
        slideHeightUnits: Float,
        totalWidthUnits: Float,
        totalHeightUnits: Float,
        scale: Float,
        panX: Float,
        panY: Float,
        palette: PaperPalette,
        template: TemplateType,
        spacingMm: Float? = null,
    ) {
        val hasRight = totalWidthUnits > slideWidthUnits + 0.5f
        val hasBottom = totalHeightUnits > slideHeightUnits + 0.5f
        if (!hasRight && !hasBottom) return

        val mWorldLeft = if (hasRight) slideWidthUnits else 0f
        val mWorldTop = if (hasBottom) slideHeightUnits else 0f
        val mWorldRight = totalWidthUnits
        val mWorldBottom = totalHeightUnits

        val mLeftPx = panX + mWorldLeft * scale
        val mTopPx = panY + mWorldTop * scale
        val mRightPx = panX + mWorldRight * scale
        val mBottomPx = panY + mWorldBottom * scale

        val clipL = mLeftPx.coerceIn(0f, size.width)
        val clipT = mTopPx.coerceIn(0f, size.height)
        val clipR = mRightPx.coerceIn(clipL, size.width)
        val clipB = mBottomPx.coerceIn(clipT, size.height)

        if (clipR > clipL && clipB > clipT) {
            // Margin paper fill
            drawRect(
                color = palette.background,
                topLeft = Offset(clipL, clipT),
                size = Size(clipR - clipL, clipB - clipT),
            )

            val minorStrokePx = (0.75f * density).coerceAtLeast(1f)
            val majorStrokePx = (1.15f * density).coerceAtLeast(1.5f)
            val minSpacingPx = 6f * density

            val visWorldLeft = ((clipL - panX) / scale).coerceIn(mWorldLeft, mWorldRight)
            val visWorldTop = ((clipT - panY) / scale).coerceIn(mWorldTop, mWorldBottom)
            val visWorldRight = ((clipR - panX) / scale).coerceIn(mWorldLeft, mWorldRight)
            val visWorldBottom = ((clipB - panY) / scale).coerceIn(mWorldTop, mWorldBottom)

            val resolvedStepUnits = PaperSpacingConfig.mmToWorldUnits(
                PaperSpacingConfig.effectiveSpacingMm(template, spacingMm),
            )
            clipRect(clipL, clipT, clipR, clipB) {
                when (template) {
                    TemplateType.GRID_5MM -> {
                        val step = resolvedStepUnits.coerceAtLeast(10f)
                        val drawMinor = step * scale >= minSpacingPx
                        val startX = floor((visWorldLeft - mWorldLeft) / step).toInt().coerceAtLeast(1)
                        val endX = ceil((visWorldRight - mWorldLeft) / step).toInt()
                        for (i in startX..endX) {
                            val wx = mWorldLeft + i * step
                            if (wx <= mWorldLeft || wx >= mWorldRight) continue
                            val isMajor = (i % 5 == 0)
                            if (!isMajor && !drawMinor) continue
                            val sx = wx * scale + panX
                            drawLine(
                                color = if (isMajor) palette.majorLine else palette.minorLine,
                                start = Offset(sx, clipT),
                                end = Offset(sx, clipB),
                                strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                            )
                        }
                        val startY = floor((visWorldTop - mWorldTop) / step).toInt().coerceAtLeast(1)
                        val endY = ceil((visWorldBottom - mWorldTop) / step).toInt()
                        for (j in startY..endY) {
                            val wy = mWorldTop + j * step
                            if (wy <= mWorldTop || wy >= mWorldBottom) continue
                            val isMajor = (j % 5 == 0)
                            if (!isMajor && !drawMinor) continue
                            val sy = wy * scale + panY
                            drawLine(
                                color = if (isMajor) palette.majorLine else palette.minorLine,
                                start = Offset(clipL, sy),
                                end = Offset(clipR, sy),
                                strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                            )
                        }
                    }
                    TemplateType.LINED_8MM -> {
                        val step = resolvedStepUnits.coerceAtLeast(20f)
                        if (step * scale >= minSpacingPx) {
                            val startY = floor((visWorldTop - mWorldTop) / step).toInt().coerceAtLeast(1)
                            val endY = ceil((visWorldBottom - mWorldTop) / step).toInt()
                            for (j in startY..endY) {
                                val wy = mWorldTop + j * step
                                if (wy <= mWorldTop || wy >= mWorldBottom) continue
                                val sy = wy * scale + panY
                                drawLine(
                                    color = palette.minorLine,
                                    start = Offset(clipL, sy),
                                    end = Offset(clipR, sy),
                                    strokeWidth = minorStrokePx,
                                )
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }

        // Subtle dashed divider separating original PDF slide from writing margin
        val dividerStrokePx = (1.1f * density).coerceAtLeast(1.25f)
        val dividerDash = PathEffect.dashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
        if (hasRight) {
            val sx = panX + slideWidthUnits * scale
            if (sx in 0f..size.width) {
                drawLine(
                    color = palette.majorLine,
                    start = Offset(sx, panY.coerceAtLeast(0f)),
                    end = Offset(sx, (panY + totalHeightUnits * scale).coerceAtMost(size.height)),
                    strokeWidth = dividerStrokePx,
                    pathEffect = dividerDash,
                )
            }
        } else if (hasBottom) {
            val sy = panY + slideHeightUnits * scale
            if (sy in 0f..size.height) {
                drawLine(
                    color = palette.majorLine,
                    start = Offset(panX.coerceAtLeast(0f), sy),
                    end = Offset((panX + totalWidthUnits * scale).coerceAtMost(size.width), sy),
                    strokeWidth = dividerStrokePx,
                    pathEffect = dividerDash,
                )
            }
        }
    }
}
