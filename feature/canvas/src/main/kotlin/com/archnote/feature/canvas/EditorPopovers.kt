package com.archnote.feature.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteInkPalette
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.ink.AppTextureBitmapStore
import com.archnote.core.ink.BrushPreviewStroke
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.model.BrushKind
import com.archnote.core.model.DinFinelinerWidths
import com.archnote.core.model.EraserSize
import com.archnote.core.model.GraphiteHardness
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.PaperType
import com.archnote.core.model.PenSlot
import com.archnote.core.model.PressureSensitivity
import com.archnote.core.model.TemplateType
import kotlin.math.roundToInt

/**
 * Popover content for configuring a favorite pen slot (DESIGN_SYSTEM §4.6, §9.1, §9.2, §9.4).
 * Includes a real-Brush 48 dp live preview via CanvasStrokeRenderer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PenConfigPopover(
    slot: PenSlot,
    paperType: PaperType,
    recentColors: List<Int>,
    brushRegistry: BrushRegistry,
    displayInkMapper: DisplayInkMapper,
    textureStore: AppTextureBitmapStore,
    pressureSensitivity: PressureSensitivity = PressureSensitivity.NATURAL,
    onUpdate: (
        brushKind: BrushKind?,
        colorArgb: Int?,
        sizeUnits: Float?,
        lineStyle: LineStyle?,
        hardness: GraphiteHardness?,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val previewBrush = remember(slot, paperType, pressureSensitivity) {
        val (_, raw) = brushRegistry.createBrushFromSlot(slot, pressureSensitivity)
        displayInkMapper.mapBrush(raw, slot.colorArgb, paperType, InkLayer.INK)
    }

    ArchNoteGlassSurface(
        modifier = modifier
            .widthIn(max = ArchNoteSpacing.popoverMaxWidth),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier
                .padding(ArchNoteSpacing.space4)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            // Live real-Brush preview stroke (DESIGN_SYSTEM §4.6)
            BrushPreviewStroke(
                brush = previewBrush,
                paperType = paperType,
                textureStore = textureStore,
            )

            // Pen Kind Selector
            Text("Brush", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val penKinds = listOf(
                    BrushKind.FOUNTAIN to "Fountain",
                    BrushKind.BALLPOINT to "Ballpoint",
                    BrushKind.FINELINER to "DIN Fine",
                    BrushKind.GRAPHITE to "Graphite",
                )
                penKinds.forEach { (kind, label) ->
                    CompactChip(
                        label = label,
                        selected = slot.brushKind == kind,
                        onClick = { onUpdate(kind, null, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Graphite Hardness (2H, HB, 2B)
            if (slot.brushKind == BrushKind.GRAPHITE) {
                Text("Hardness", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GraphiteHardness.entries.forEach { h ->
                        CompactChip(
                            label = h.label,
                            selected = (slot.graphiteHardness ?: GraphiteHardness.HB) == h,
                            onClick = { onUpdate(null, h.defaultColorArgb, null, null, h) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Width Control: DIN discrete chips for Fineliner, continuous slider for others
            val widthMm = slot.sizeUnits / 10f
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Line Width", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                Text("${"%.2f".format(widthMm)} mm", style = ArchNoteTypography.labelMedium, color = colors.onSurface)
            }

            if (slot.brushKind == BrushKind.FINELINER) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DinFinelinerWidths.ALL_MM.forEach { mm ->
                        val units = mm * 10f
                        val selected = kotlin.math.abs(slot.sizeUnits - units) < 0.05f
                        CompactChip(
                            label = "$mm",
                            selected = selected,
                            onClick = { onUpdate(null, null, units, null, null) },
                        )
                    }
                }
            } else {
                val range = when (slot.brushKind) {
                    BrushKind.FOUNTAIN -> 3.5f..20f
                    BrushKind.BALLPOINT -> 3f..10f
                    BrushKind.GRAPHITE -> 3f..12f
                    else -> 3f..15f
                }
                Slider(
                    value = slot.sizeUnits.coerceIn(range.start, range.endInclusive),
                    onValueChange = { v ->
                        val snapped = (v * 2f).roundToInt() / 2f
                        onUpdate(null, null, snapped, null, null)
                    },
                    valueRange = range,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.primary,
                        activeTrackColor = colors.primary,
                    ),
                )
            }

            // Line Styles (ISO 128-20) for Ballpoint & DIN Fineliner
            if (slot.supportsLineStyle()) {
                Text("Line Style", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LineStyle.entries.forEach { style ->
                        val selected = slot.lineStyle == style
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
                                .background(if (selected) colors.primaryContainer else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (selected) colors.primary else colors.outlineHairline,
                                    RoundedCornerShape(ArchNoteRadius.radiusXs),
                                )
                                .clickable { onUpdate(null, null, null, style, null) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = lineStyleIcon(style),
                                contentDescription = style.name,
                                tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            // 12-Swatch Color Palette (6 columns x 2 rows per DESIGN_SYSTEM §4.6 & §9.2)
            Text("Ink Color", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            SwatchGrid(
                swatches = ArchNoteInkPalette.standardSwatches.map { it.argb },
                selectedArgb = slot.colorArgb,
                paperType = paperType,
                onSelect = { argb -> onUpdate(null, argb, null, null, null) },
            )

            if (recentColors.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Recent", style = ArchNoteTypography.labelSmall, color = colors.onSurfaceVariant)
                    recentColors.forEach { argb ->
                        SwatchCircle(
                            argb = argb,
                            selected = slot.colorArgb == argb,
                            paperColor = PaperPalettes.forPaper(paperType).background,
                            onClick = { onUpdate(null, argb, null, null, null) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HighlighterConfigPopover(
    colorArgb: Int,
    sizeUnits: Float,
    paperType: PaperType,
    brushRegistry: BrushRegistry,
    displayInkMapper: DisplayInkMapper,
    textureStore: AppTextureBitmapStore,
    onUpdate: (colorArgb: Int?, sizeUnits: Float?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val previewBrush = remember(colorArgb, sizeUnits, paperType) {
        val (_, raw) = brushRegistry.createBrush(
            kind = BrushKind.HIGHLIGHTER,
            lineStyle = LineStyle.SOLID,
            colorArgb = colorArgb,
            sizeUnits = sizeUnits,
        )
        displayInkMapper.mapBrush(raw, colorArgb, paperType, InkLayer.HIGHLIGHT)
    }

    ArchNoteGlassSurface(
        modifier = modifier.widthIn(max = ArchNoteSpacing.popoverMaxWidth),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            BrushPreviewStroke(
                brush = previewBrush,
                paperType = paperType,
                textureStore = textureStore,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Smart Highlighter", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                Text("${(sizeUnits / 10f).roundToInt()} mm", style = ArchNoteTypography.labelMedium, color = colors.onSurface)
            }
            Slider(
                value = sizeUnits.coerceIn(40f, 100f),
                onValueChange = { onUpdate(null, (it / 5f).roundToInt() * 5f) },
                valueRange = 40f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                ),
            )
            SwatchGrid(
                swatches = ArchNoteInkPalette.highlighterSwatches.map { it.argb },
                selectedArgb = colorArgb,
                paperType = paperType,
                onSelect = { onUpdate(it, null) },
            )
            Text(
                text = "Hold 350 ms at stroke end to straighten",
                style = ArchNoteTypography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun EraserConfigPopover(
    selectedSize: EraserSize,
    onSelectSize: (EraserSize) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.widthIn(max = 320.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            Text("Stroke Eraser", style = ArchNoteTypography.labelLarge, color = colors.onSurface)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EraserSize.entries.forEach { size ->
                    CompactChip(
                        label = "${size.name.lowercase().replaceFirstChar { it.uppercase() }} (${size.label})",
                        selected = size == selectedSize,
                        onClick = { onSelectSize(size) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
fun LineStylePopover(
    selectedStyle: LineStyle,
    onSelect: (LineStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.widthIn(max = 300.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space2),
        ) {
            Text("ISO 128 Line Style", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            LineStyle.entries.forEach { style ->
                val selected = style == selectedStyle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
                        .background(if (selected) colors.primaryContainer else Color.Transparent)
                        .clickable { onSelect(style) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = when (style) {
                            LineStyle.SOLID -> "Solid"
                            LineStyle.DASHED -> "Dashed (12d / 3d)"
                            LineStyle.DOTTED -> "Dotted (0.5d / 3d)"
                            LineStyle.DASH_DOT -> "Dash-Dot (24d)"
                        },
                        style = ArchNoteTypography.bodyMedium,
                        color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                    )
                    Icon(
                        imageVector = lineStyleIcon(style),
                        contentDescription = null,
                        tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaperAndTemplatePopover(
    currentPaper: PaperType,
    currentTemplate: TemplateType,
    onSelectPaper: (PaperType) -> Unit,
    onSelectTemplate: (TemplateType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.widthIn(max = ArchNoteSpacing.popoverMaxWidth),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            Text("Paper Palette", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperType.entries.forEach { paper ->
                    val pal = PaperPalettes.forPaper(paper)
                    val selected = paper == currentPaper
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) colors.primary else colors.outlineHairline,
                                shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
                            )
                            .clickable { onSelectPaper(paper) }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(pal.background)
                                .border(1.dp, colors.outlineHairline, RoundedCornerShape(6.dp)),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = when (paper) {
                                PaperType.WARM_IVORY -> "Ivory"
                                PaperType.CLASSIC_CREAM -> "Cream"
                                PaperType.PURE_WHITE -> "White"
                                PaperType.SMART_DARK -> "Dark"
                            },
                            style = ArchNoteTypography.labelSmall,
                            color = if (selected) colors.primary else colors.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            Text("Page Background", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            val phase1Templates = listOf(
                TemplateType.BLANK,
                TemplateType.GRID_5MM,
                TemplateType.DOT_5MM,
                TemplateType.LINED_8MM,
                TemplateType.ISOMETRIC_30,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                phase1Templates.forEach { tpl ->
                    CompactChip(
                        label = tpl.displayName,
                        selected = tpl == currentTemplate,
                        onClick = { onSelectTemplate(tpl) },
                    )
                }
            }
        }
    }
}

/**
 * Selection Context Bar (DESIGN_SYSTEM §4.8): 44 dp glass pill, quick recolor & delete.
 */
@Composable
fun SelectionContextBar(
    onRecolor: (Int) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val quickColors = listOf(
        ArchNoteInkPalette.INK_BLACK,
        ArchNoteInkPalette.ROYAL_INK_BLUE,
        ArchNoteInkPalette.CRIMSON,
        ArchNoteInkPalette.FOREST_GREEN,
        ArchNoteInkPalette.BURNT_ORANGE,
    )
    ArchNoteGlassSurface(
        modifier = modifier.height(ArchNoteSpacing.selectionBarHeight),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            quickColors.forEach { argb ->
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(1.dp, colors.outlineHairline, CircleShape)
                        .clickable { onRecolor(argb) },
                )
            }
            Box(
                modifier = Modifier
                    .size(width = 1.dp, height = 20.dp)
                    .background(colors.outlineHairline),
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDelete,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Delete,
                    contentDescription = "Delete selection",
                    tint = colors.destructive,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDone,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Check,
                    contentDescription = "Clear selection",
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun CompactChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusXs))
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineHairline,
                shape = RoundedCornerShape(ArchNoteRadius.radiusXs),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ArchNoteTypography.labelSmall,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SwatchGrid(
    swatches: List<Int>,
    selectedArgb: Int,
    paperType: PaperType,
    onSelect: (Int) -> Unit,
) {
    val paperBg = PaperPalettes.forPaper(paperType).background
    val rows = swatches.chunked(6)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                row.forEach { argb ->
                    SwatchCircle(
                        argb = argb,
                        selected = argb == selectedArgb,
                        paperColor = paperBg,
                        onClick = { onSelect(argb) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SwatchCircle(
    argb: Int,
    selected: Boolean,
    paperColor: Color,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier
                        .border(2.dp, colors.primary, CircleShape)
                        .padding(3.dp)
                        .background(paperColor, CircleShape)
                        .padding(1.dp)
                } else {
                    Modifier.padding(2.dp)
                },
            )
            .clip(CircleShape)
            .background(Color(argb))
            .border(1.dp, colors.outlineHairline, CircleShape)
            .clickable(onClick = onClick),
    )
}
