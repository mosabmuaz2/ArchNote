package com.archnote.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.archnote.core.model.CoverCategory
import com.archnote.core.model.NotebookCoverCatalog
import com.archnote.core.model.NotebookCoverSpec
import com.archnote.core.model.PaperType
import com.archnote.core.model.TemplateType

/**
 * Crisp, zero-bloat procedural vector notebook cover renderer (Phase 6B).
 *
 * Renders:
 * - **8 Classic Academic Covers**: GoodNotes-style realistic left binding spine, subtle linen/matte
 *   sheen, recessed crease shadow, and clean title strip.
 * - **8 Artistic & Geometric Covers**: Distinct procedural vector artwork (`Bamboo`, `Blue Mountains`,
 *   `Desert Dunes`, `City Blocks`, `Horizon Lake`, `Memphis`, `Horizon Arch`, `Blueprint Grid`) for
 *   instant visual subject differentiation.
 * - **`None (First Page Preview)`**: Mini live preview of the notebook's Page 1 paper & template
 *   (default for imported PDFs).
 */
@Composable
fun NotebookCoverPreview(
    coverStyleId: String?,
    title: String,
    paperType: PaperType = PaperType.WARM_IVORY,
    template: TemplateType = TemplateType.GRID_5MM,
    isPdfNotebook: Boolean = false,
    showTitleStrip: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val spec = NotebookCoverCatalog.resolve(coverStyleId)
    val shape = RoundedCornerShape(
        topStart = 4.dp,
        bottomStart = 4.dp,
        topEnd = 12.dp,
        bottomEnd = 12.dp,
    )

    Box(
        modifier = modifier
            .clip(shape)
            .border(1.dp, Color.Black.copy(alpha = 0.10f), shape),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (spec.category) {
                CoverCategory.NONE -> drawFirstPagePreview(
                    paperType = paperType,
                    template = template,
                    isPdfNotebook = isPdfNotebook,
                )
                CoverCategory.CLASSIC -> drawClassicAcademicCover(spec)
                CoverCategory.ARTISTIC -> drawArtisticCover(spec)
            }
        }

        if (showTitleStrip && spec.category != CoverCategory.NONE && title.isNotBlank()) {
            val stripBg = if (spec.isLightSurface) {
                Color.White.copy(alpha = 0.86f)
            } else {
                Color.Black.copy(alpha = 0.34f)
            }
            val stripFg = if (spec.isLightSurface) {
                Color(0xFF1A1D24)
            } else {
                Color(0xFFF7F8FA)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 10.dp, bottom = 12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(stripBg)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = title,
                    style = ArchNoteTypography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                    ),
                    color = stripFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun DrawScope.drawClassicAcademicCover(spec: NotebookCoverSpec) {
    val w = size.width
    val h = size.height
    val base = Color(spec.primaryColorArgb)
    val spineColor = Color(spec.secondaryColorArgb)
    val accent = Color(spec.accentColorArgb)

    // Subtle vertical gradient for tactile matte cover feel
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(base, base.copy(alpha = 0.92f)),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        ),
        size = size,
    )

    // Subtle woven linen lines for Warm Ivory Linen
    if (spec.id == NotebookCoverCatalog.CLASSIC_WARM_IVORY_LINEN) {
        val threadColor = accent.copy(alpha = 0.08f)
        var y = 0f
        while (y < h) {
            drawLine(threadColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            y += 6f
        }
        var x = 0f
        while (x < w) {
            drawLine(threadColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            x += 8f
        }
    }

    // Left cloth binding spine (14% width)
    val spineW = (w * 0.145f).coerceAtLeast(10f)
    drawRect(
        color = spineColor,
        topLeft = Offset.Zero,
        size = Size(spineW, h),
    )

    // Realistic binding crease highlight & shadow
    drawLine(
        color = Color.Black.copy(alpha = 0.28f),
        start = Offset(spineW, 0f),
        end = Offset(spineW, h),
        strokeWidth = 2f,
    )
    drawLine(
        color = Color.White.copy(alpha = if (spec.isLightSurface) 0.45f else 0.16f),
        start = Offset(spineW + 2f, 0f),
        end = Offset(spineW + 2f, h),
        strokeWidth = 1.2f,
    )

    // Subtle inset academic label plate in upper-middle third
    val plateLeft = spineW + (w - spineW) * 0.12f
    val plateWidth = (w - spineW) * 0.76f
    val plateTop = h * 0.24f
    val plateHeight = h * 0.22f
    drawRoundRect(
        color = if (spec.isLightSurface) Color.White.copy(alpha = 0.72f) else accent.copy(alpha = 0.14f),
        topLeft = Offset(plateLeft, plateTop),
        size = Size(plateWidth, plateHeight),
        cornerRadius = CornerRadius(6f, 6f),
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.42f),
        topLeft = Offset(plateLeft, plateTop),
        size = Size(plateWidth, plateHeight),
        cornerRadius = CornerRadius(6f, 6f),
        style = Stroke(width = 1.2f),
    )
    // Two refined horizontal rules inside the plate
    val lineY1 = plateTop + plateHeight * 0.42f
    val lineY2 = plateTop + plateHeight * 0.68f
    drawLine(
        color = accent.copy(alpha = 0.48f),
        start = Offset(plateLeft + plateWidth * 0.14f, lineY1),
        end = Offset(plateLeft + plateWidth * 0.86f, lineY1),
        strokeWidth = 1.4f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = accent.copy(alpha = 0.32f),
        start = Offset(plateLeft + plateWidth * 0.24f, lineY2),
        end = Offset(plateLeft + plateWidth * 0.76f, lineY2),
        strokeWidth = 1.1f,
        cap = StrokeCap.Round,
    )

    // Subtle right elastic band detail
    val bandX = w * 0.88f
    drawRect(
        color = spineColor.copy(alpha = 0.55f),
        topLeft = Offset(bandX, 0f),
        size = Size((w * 0.032f).coerceAtLeast(3f), h),
    )
}

private fun DrawScope.drawArtisticCover(spec: NotebookCoverSpec) {
    val w = size.width
    val h = size.height
    val primary = Color(spec.primaryColorArgb)
    val secondary = Color(spec.secondaryColorArgb)
    val accent = Color(spec.accentColorArgb)

    drawRect(color = primary, size = size)

    when (spec.id) {
        NotebookCoverCatalog.ARTISTIC_BAMBOO -> {
            // Soft sage vertical bamboo stalks with nodes and delicate leaves
            val stalks = listOf(0.18f to 0.048f, 0.42f to 0.038f, 0.66f to 0.052f, 0.84f to 0.034f)
            stalks.forEachIndexed { idx, (xFrac, wFrac) ->
                val sx = w * xFrac
                val sw = (w * wFrac).coerceAtLeast(3f)
                val stalkColor = if (idx % 2 == 0) secondary else accent.copy(alpha = 0.72f)
                drawRect(color = stalkColor, topLeft = Offset(sx, 0f), size = Size(sw, h))
                // Bamboo nodes
                val nodeStep = h * 0.21f
                var ny = h * (0.14f + idx * 0.05f)
                while (ny < h) {
                    drawLine(
                        color = primary,
                        start = Offset(sx - 1.5f, ny),
                        end = Offset(sx + sw + 1.5f, ny),
                        strokeWidth = 2.2f,
                        cap = StrokeCap.Round,
                    )
                    // Minimal leaf stroke
                    val dir = if ((idx + (ny / nodeStep).toInt()) % 2 == 0) 1f else -1f
                    val leafPath = Path().apply {
                        moveTo(sx + sw * 0.5f, ny)
                        quadraticTo(
                            sx + dir * w * 0.11f,
                            ny - h * 0.04f,
                            sx + dir * w * 0.16f,
                            ny - h * 0.015f,
                        )
                        quadraticTo(
                            sx + dir * w * 0.09f,
                            ny + h * 0.015f,
                            sx + sw * 0.5f,
                            ny,
                        )
                        close()
                    }
                    drawPath(leafPath, color = accent.copy(alpha = 0.68f))
                    ny += nodeStep
                }
            }
        }

        NotebookCoverCatalog.ARTISTIC_BLUE_MOUNTAINS -> {
            // Soft sky gradient + 4 layered alpine ridge waves
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFEAF2FB), primary),
                ),
                size = size,
            )
            // Subtle moon/sun disc
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = w * 0.11f,
                center = Offset(w * 0.74f, h * 0.20f),
            )
            val layers = listOf(
                Triple(0.46f, Color(0xFF9ABCE0), listOf(0.0f to 0.56f, 0.26f to 0.42f, 0.55f to 0.52f, 0.82f to 0.39f, 1.0f to 0.49f)),
                Triple(0.58f, Color(0xFF6B98C6), listOf(0.0f to 0.64f, 0.32f to 0.52f, 0.64f to 0.62f, 0.88f to 0.50f, 1.0f to 0.58f)),
                Triple(0.70f, secondary, listOf(0.0f to 0.74f, 0.22f to 0.64f, 0.52f to 0.76f, 0.78f to 0.63f, 1.0f to 0.72f)),
                Triple(0.82f, accent, listOf(0.0f to 0.84f, 0.36f to 0.76f, 0.68f to 0.86f, 1.0f to 0.78f)),
            )
            layers.forEach { (_, color, pts) ->
                val path = Path().apply {
                    moveTo(0f, h)
                    pts.forEach { (xf, yf) -> lineTo(w * xf, h * yf) }
                    lineTo(w, h)
                    close()
                }
                drawPath(path, color = color)
            }
        }

        NotebookCoverCatalog.ARTISTIC_DESERT_DUNES -> {
            // Warm desert sky + sun + sweeping amber S-curve dunes
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFDF0D5), primary),
                ),
                size = size,
            )
            drawCircle(
                color = Color(0xFFF3A75F),
                radius = w * 0.13f,
                center = Offset(w * 0.28f, h * 0.22f),
            )
            val dune1 = Path().apply {
                moveTo(0f, h * 0.52f)
                cubicTo(w * 0.32f, h * 0.38f, w * 0.66f, h * 0.62f, w, h * 0.48f)
                lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(dune1, color = Color(0xFFE7B176))

            val dune2 = Path().apply {
                moveTo(0f, h * 0.66f)
                cubicTo(w * 0.28f, h * 0.56f, w * 0.62f, h * 0.78f, w, h * 0.62f)
                lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(dune2, color = secondary)

            val dune3 = Path().apply {
                moveTo(0f, h * 0.80f)
                cubicTo(w * 0.35f, h * 0.72f, w * 0.72f, h * 0.90f, w, h * 0.78f)
                lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(dune3, color = accent)
        }

        NotebookCoverCatalog.ARTISTIC_CITY_BLOCKS -> {
            // Bold minimalist Bauhaus architectural rectangles
            drawRect(color = secondary, topLeft = Offset(w * 0.10f, h * 0.12f), size = Size(w * 0.42f, h * 0.36f))
            drawRect(color = accent, topLeft = Offset(w * 0.56f, h * 0.12f), size = Size(w * 0.34f, h * 0.22f))
            drawRect(color = Color(0xFF4F7A8A), topLeft = Offset(w * 0.56f, h * 0.38f), size = Size(w * 0.34f, h * 0.30f))
            drawRect(color = Color(0xFFE0B45A), topLeft = Offset(w * 0.10f, h * 0.52f), size = Size(w * 0.42f, h * 0.16f))
            drawRect(color = secondary.copy(alpha = 0.85f), topLeft = Offset(w * 0.10f, h * 0.72f), size = Size(w * 0.80f, h * 0.16f))
        }

        NotebookCoverCatalog.ARTISTIC_HORIZON_LAKE -> {
            // Twilight sky + warm horizon glow + dark peaks + teal reflective water
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1A3647), Color(0xFF39697A), accent.copy(alpha = 0.85f)),
                    startY = 0f,
                    endY = h * 0.58f,
                ),
                size = Size(w, h * 0.58f),
            )
            // Peaks along horizon
            val peaks = Path().apply {
                moveTo(0f, h * 0.56f)
                lineTo(w * 0.18f, h * 0.40f)
                lineTo(w * 0.38f, h * 0.52f)
                lineTo(w * 0.64f, h * 0.36f)
                lineTo(w * 0.85f, h * 0.49f)
                lineTo(w, h * 0.43f)
                lineTo(w, h * 0.56f)
                close()
            }
            drawPath(peaks, color = Color(0xFF17313D))

            // Teal lake surface
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(secondary, primary),
                    startY = h * 0.56f,
                    endY = h,
                ),
                topLeft = Offset(0f, h * 0.56f),
                size = Size(w, h * 0.44f),
            )
            // Soft water shimmer lines
            for (k in 0..5) {
                val ry = h * (0.62f + k * 0.055f)
                val halfLen = w * (0.28f - k * 0.03f).coerceAtLeast(0.08f)
                drawLine(
                    color = accent.copy(alpha = 0.45f - k * 0.05f),
                    start = Offset(w * 0.5f - halfLen, ry),
                    end = Offset(w * 0.5f + halfLen, ry),
                    strokeWidth = 2f,
                    cap = StrokeCap.Round,
                )
            }
        }

        NotebookCoverCatalog.ARTISTIC_MEMPHIS -> {
            // Playful pastel geometric shapes & squiggles
            drawCircle(color = Color(0xFFF3C969), radius = w * 0.14f, center = Offset(w * 0.24f, h * 0.24f))
            drawCircle(
                color = accent,
                radius = w * 0.11f,
                center = Offset(w * 0.78f, h * 0.30f),
                style = Stroke(width = 3.2f),
            )
            // Pastel triangle
            val tri = Path().apply {
                moveTo(w * 0.64f, h * 0.56f)
                lineTo(w * 0.86f, h * 0.74f)
                lineTo(w * 0.54f, h * 0.78f)
                close()
            }
            drawPath(tri, color = Color(0xFF8CC7B5))
            // Coral zig-zag squiggle
            val zig = Path().apply {
                moveTo(w * 0.14f, h * 0.58f)
                lineTo(w * 0.24f, h * 0.50f)
                lineTo(w * 0.34f, h * 0.58f)
                lineTo(w * 0.44f, h * 0.50f)
                lineTo(w * 0.54f, h * 0.58f)
            }
            drawPath(zig, color = secondary, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
            // Small dots accent cluster
            val dotColor = Color(0xFF2B2D42).copy(alpha = 0.55f)
            for (r in 0..2) {
                for (c in 0..2) {
                    drawCircle(
                        color = dotColor,
                        radius = 2.2f,
                        center = Offset(w * (0.20f + c * 0.07f), h * (0.74f + r * 0.055f)),
                    )
                }
            }
        }

        NotebookCoverCatalog.ARTISTIC_HORIZON_ARCH -> {
            // Clean minimalist silver-white architectural arch
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFF6F7FA), primary),
                ),
                size = size,
            )
            val archW = w * 0.66f
            val archLeft = (w - archW) * 0.5f
            val archTop = h * 0.16f
            val archH = h * 0.68f
            val archPath = Path().apply {
                moveTo(archLeft, archTop + archH)
                lineTo(archLeft, archTop + archW * 0.5f)
                cubicTo(
                    archLeft,
                    archTop,
                    archLeft + archW,
                    archTop,
                    archLeft + archW,
                    archTop + archW * 0.5f,
                )
                lineTo(archLeft + archW, archTop + archH)
                close()
            }
            drawPath(archPath, color = Color.White.copy(alpha = 0.90f))
            drawPath(archPath, color = secondary, style = Stroke(width = 2.0f))

            // Subtle nested horizon line & inner semicircle
            val horizonY = archTop + archH * 0.72f
            drawLine(
                color = accent.copy(alpha = 0.45f),
                start = Offset(archLeft + archW * 0.12f, horizonY),
                end = Offset(archLeft + archW * 0.88f, horizonY),
                strokeWidth = 1.6f,
            )
            drawCircle(
                color = secondary.copy(alpha = 0.65f),
                radius = archW * 0.18f,
                center = Offset(w * 0.5f, horizonY - archW * 0.18f),
            )
        }

        NotebookCoverCatalog.ARTISTIC_BLUEPRINT_GRID -> {
            // Deep technical drafting blueprint cover with crisp engineering grid & corner marks
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(primary, secondary),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
                size = size,
            )
            val step = (w / 10f).coerceAtLeast(8f)
            val minorGrid = accent.copy(alpha = 0.16f)
            val majorGrid = accent.copy(alpha = 0.34f)
            var x = step
            var xi = 1
            while (x < w) {
                drawLine(if (xi % 5 == 0) majorGrid else minorGrid, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
                xi++
            }
            var y = step
            var yi = 1
            while (y < h) {
                drawLine(if (yi % 5 == 0) majorGrid else minorGrid, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
                yi++
            }
            // Technical drafting frame & compass circle
            val pad = w * 0.08f
            drawRect(
                color = accent.copy(alpha = 0.65f),
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2f, h - pad * 2f),
                style = Stroke(width = 1.5f),
            )
            drawCircle(
                color = accent.copy(alpha = 0.55f),
                radius = w * 0.22f,
                center = Offset(w * 0.52f, h * 0.44f),
                style = Stroke(width = 1.4f),
            )
            drawLine(
                color = accent.copy(alpha = 0.45f),
                start = Offset(w * 0.24f, h * 0.44f),
                end = Offset(w * 0.80f, h * 0.44f),
                strokeWidth = 1.1f,
            )
            drawLine(
                color = accent.copy(alpha = 0.45f),
                start = Offset(w * 0.52f, h * 0.22f),
                end = Offset(w * 0.52f, h * 0.66f),
                strokeWidth = 1.1f,
            )
        }
    }

    // Subtle left spine crease overlay so artistic covers still read unmistakably as notebooks
    drawRect(
        color = Color.Black.copy(alpha = 0.14f),
        topLeft = Offset.Zero,
        size = Size((w * 0.06f).coerceAtLeast(4f), h),
    )
}

private fun DrawScope.drawFirstPagePreview(
    paperType: PaperType,
    template: TemplateType,
    isPdfNotebook: Boolean,
) {
    val pal = PaperPalettes.forPaper(paperType)
    drawRect(color = pal.background, size = size)

    val w = size.width
    val h = size.height
    if (isPdfNotebook) {
        // Clean miniature PDF document page preview
        val lineColor = pal.majorLine.copy(alpha = 0.55f)
        drawRect(
            color = pal.majorLine.copy(alpha = 0.22f),
            topLeft = Offset(w * 0.14f, h * 0.14f),
            size = Size(w * 0.72f, h * 0.12f),
        )
        for (i in 0..4) {
            val y = h * (0.36f + i * 0.09f)
            val endX = if (i == 4) w * 0.58f else w * 0.84f
            drawLine(lineColor, Offset(w * 0.14f, y), Offset(endX, y), strokeWidth = 2f, cap = StrokeCap.Round)
        }
        return
    }

    when (template) {
        TemplateType.BLANK -> Unit
        TemplateType.GRID_5MM, TemplateType.MILLIMETER, TemplateType.ISOMETRIC_30 -> {
            val step = (w / 9f).coerceAtLeast(8f)
            var x = step
            while (x < w) {
                drawLine(pal.minorLine, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = step
            while (y < h) {
                drawLine(pal.minorLine, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }
        }
        TemplateType.DOT_5MM -> {
            val step = (w / 8f).coerceAtLeast(9f)
            var y = step
            while (y < h) {
                var x = step
                while (x < w) {
                    drawCircle(pal.majorLine, radius = 1.3f, center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        TemplateType.LINED_8MM -> {
            val step = (h / 11f).coerceAtLeast(9f)
            var y = step * 1.4f
            while (y < h) {
                drawLine(pal.minorLine, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }
            drawLine(pal.majorLine, Offset(w * 0.16f, 0f), Offset(w * 0.16f, h), strokeWidth = 1.2f)
        }
        TemplateType.CORNELL -> {
            val headerY = h * 0.14f
            val summaryY = h * 0.82f
            val cueX = w * 0.30f
            val step = (h / 12f).coerceAtLeast(8f)
            var y = headerY + step
            while (y < summaryY) {
                drawLine(pal.minorLine, Offset(cueX, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }
            drawLine(pal.majorLine, Offset(0f, headerY), Offset(w, headerY), strokeWidth = 1.3f)
            drawLine(pal.majorLine, Offset(0f, summaryY), Offset(w, summaryY), strokeWidth = 1.3f)
            drawLine(pal.majorLine, Offset(cueX, headerY), Offset(cueX, summaryY), strokeWidth = 1.3f)
        }
        TemplateType.VOCAB_2COL -> {
            val headerY = h * 0.12f
            val step = (h / 11f).coerceAtLeast(8f)
            var y = headerY + step
            while (y < h) {
                drawLine(pal.minorLine, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }
            drawLine(pal.majorLine, Offset(0f, headerY), Offset(w, headerY), strokeWidth = 1.3f)
            drawLine(pal.majorLine, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), strokeWidth = 1.3f)
        }
    }
}
