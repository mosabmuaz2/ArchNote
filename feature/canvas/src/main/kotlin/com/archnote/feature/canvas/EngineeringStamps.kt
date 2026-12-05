package com.archnote.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.model.StampCategory
import com.archnote.core.model.StampKind
import com.archnote.core.sketch.StampLibrary
import kotlin.math.max

/**
 * Single-popover Engineering & Architecture Stamp Tray (DESIGN_SYSTEM §9.9, Zero-Overlap Law Z-1/Z-2).
 * Dismisses immediately when the stylus touches the canvas.
 */
@Composable
fun EngineeringStampPopover(
    activeInkColor: Color,
    onSelectStamp: (StampKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val supports = remember { StampKind.entries.filter { it.category == StampCategory.SUPPORTS } }
    val drafting = remember { StampKind.entries.filter { it.category == StampCategory.LOADS_DRAFTING } }

    ArchNoteGlassSurface(
        modifier = modifier.widthIn(min = 320.dp, max = 400.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
        elevation = 12.dp,
    ) {
        Column(
            modifier = Modifier
                .padding(ArchNoteSpacing.space4)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            StampCategorySection(
                title = "Supports",
                stamps = supports,
                inkColor = activeInkColor,
                onSelectStamp = onSelectStamp,
            )
            StampCategorySection(
                title = "Loads & Drafting",
                stamps = drafting,
                inkColor = activeInkColor,
                onSelectStamp = onSelectStamp,
            )
        }
    }
}

@Composable
private fun StampCategorySection(
    title: String,
    stamps: List<StampKind>,
    inkColor: Color,
    onSelectStamp: (StampKind) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Column(verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space2)) {
        Text(
            text = title,
            style = ArchNoteTypography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            stamps.forEach { kind ->
                StampTile(
                    kind = kind,
                    inkColor = inkColor,
                    onClick = { onSelectStamp(kind) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StampTile(
    kind: StampKind,
    inkColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val polylines = remember(kind) { StampLibrary.localPolylines(kind) }
    val bounds = remember(kind) { StampLibrary.localBounds(kind) }
    val previewPath = remember { Path() }

    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 64.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
            .background(colors.surface.copy(alpha = 0.55f))
            .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusXs))
            .semantics { contentDescription = "${kind.germanName} (${kind.englishName})" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val bw = bounds.width.coerceAtLeast(1f)
            val bh = bounds.height.coerceAtLeast(1f)
            val scale = (minOf(size.width, size.height) * 0.80f) / max(bw, bh)
            val cx = (bounds.left + bounds.right) * 0.5f
            val cy = (bounds.top + bounds.bottom) * 0.5f
            val midX = size.width * 0.5f
            val midY = size.height * 0.5f
            val baseStrokePx = 1.5f * density.density

            polylines.forEach { poly ->
                if (poly.points.size >= 2) {
                    previewPath.reset()
                    poly.points.forEachIndexed { i, pt ->
                        val sx = midX + (pt.x - cx) * scale
                        val sy = midY + (pt.y - cy) * scale
                        if (i == 0) previewPath.moveTo(sx, sy) else previewPath.lineTo(sx, sy)
                    }
                    drawPath(
                        path = previewPath,
                        color = inkColor,
                        style = Stroke(
                            width = (baseStrokePx * poly.widthMultiplier).coerceAtLeast(0.8f * density.density),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = kind.germanName,
            style = ArchNoteTypography.labelSmall,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
