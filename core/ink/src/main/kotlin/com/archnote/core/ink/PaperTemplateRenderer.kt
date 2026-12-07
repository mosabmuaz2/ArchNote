package com.archnote.core.ink

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import com.archnote.core.designsystem.PaperPalette
import com.archnote.core.designsystem.PaperTemplateVectorDrawer
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.TemplateType
import kotlin.math.ceil
import kotlin.math.floor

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

        with(PaperTemplateVectorDrawer) {
            drawTemplatePattern(
                pageWidthUnits = pageWidthUnits,
                pageHeightUnits = pageHeightUnits,
                scale = scale,
                panX = panX,
                panY = panY,
                palette = palette,
                template = template,
                spacingMm = spacingMm,
                minSpacingPx = minSpacingPx,
                minorStrokePx = minorStrokePx,
                majorStrokePx = majorStrokePx,
                dotRadiusPx = (0.9f * density).coerceAtLeast(1.2f),
                dividerStrokePx = (1.35f * density).coerceAtLeast(1.75f),
                clipLeft = left.coerceAtLeast(0f),
                clipTop = top.coerceAtLeast(0f),
                clipRight = (left + widthPx).coerceAtMost(size.width),
                clipBottom = (top + heightPx).coerceAtMost(size.height),
            )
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
