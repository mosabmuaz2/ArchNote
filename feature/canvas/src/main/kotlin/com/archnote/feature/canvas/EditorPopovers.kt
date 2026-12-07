package com.archnote.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.archnote.core.model.StampKind
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.util.Locale
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteInkPalette
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.ui.motion.tactilePress
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.designsystem.PaperTemplatePreviewGrid
import com.archnote.core.ink.AppTextureBitmapStore
import com.archnote.core.ink.BrushPreviewStroke
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.model.BrushKind
import com.archnote.core.model.DinFinelinerWidths
import com.archnote.core.model.EraserSize
import com.archnote.core.model.GraphiteHardness
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LaserPointerMode
import com.archnote.core.model.LineStyle
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.MathAnswerInsertMode
import com.archnote.core.model.MathModelStatus
import com.archnote.core.model.PaperApplyScope
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PdfMarginPattern
import com.archnote.core.model.PenSlot
import com.archnote.core.model.PressureSensitivity
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.ShapeToolKind
import com.archnote.core.model.TemplateSpacingFamily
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
    strokeStabilization: Int = 35,
    onStabilizationChange: (Int) -> Unit = {},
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
                lineStyle = slot.effectiveLineStyle(),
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
                ArchNoteThicknessSlider(
                    value = slot.sizeUnits.coerceIn(range.start, range.endInclusive),
                    valueRange = range,
                    step = 0.5f,
                    accentColor = colors.primary,
                    onValueChange = { v -> onUpdate(null, null, v, null, null) },
                )
                val presetMm = when (slot.brushKind) {
                    BrushKind.FOUNTAIN -> listOf(0.35f, 0.50f, 0.70f, 1.00f, 1.40f)
                    BrushKind.BALLPOINT -> listOf(0.30f, 0.50f, 0.70f, 1.00f)
                    BrushKind.GRAPHITE -> listOf(0.30f, 0.50f, 0.80f, 1.20f)
                    else -> listOf(0.35f, 0.50f, 0.70f, 1.00f)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presetMm.forEach { mm ->
                        val units = mm * 10f
                        val selected = kotlin.math.abs(slot.sizeUnits - units) < 0.05f
                        CompactChip(
                            label = String.format(Locale.ROOT, "%.2f", mm),
                            selected = selected,
                            onClick = { onUpdate(null, null, units, null, null) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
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

            // Stabilization (Streamline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Stabilization", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                Text("${strokeStabilization}%", style = ArchNoteTypography.labelMedium, color = colors.onSurface)
            }
            ArchNoteThicknessSlider(
                value = strokeStabilization.coerceIn(0, 100).toFloat(),
                valueRange = 0f..100f,
                step = 5f,
                accentColor = colors.primary,
                onValueChange = { v -> onStabilizationChange(v.roundToInt()) },
            )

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
            ArchNoteThicknessSlider(
                value = sizeUnits.coerceIn(40f, 100f),
                valueRange = 40f..100f,
                step = 5f,
                accentColor = colors.primary,
                onValueChange = { v -> onUpdate(null, v) },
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
    currentPaperSize: PaperSize = PaperSize.A4,
    currentOrientation: PaperOrientation = PaperOrientation.PORTRAIT,
    currentSpacingMm: Float = PaperSpacingConfig.defaultSpacingMm(currentTemplate),
    onApplyPaperConfig: (
        paperSize: PaperSize,
        orientation: PaperOrientation,
        template: TemplateType,
        paperType: PaperType,
        spacingMm: Float?,
        scope: PaperApplyScope,
    ) -> Unit = { _, _, tpl, paper, _, _ ->
        onSelectPaper(paper)
        onSelectTemplate(tpl)
    },
    scrollingDirection: ScrollingDirection = ScrollingDirection.HORIZONTAL,
    onSelectScrollingDirection: (ScrollingDirection) -> Unit = {},
    isPdfPage: Boolean = false,
    pdfMarginMode: PdfMarginExpansionMode = PdfMarginExpansionMode.ORIGINAL,
    onSelectPdfMargin: (PdfMarginExpansionMode, PdfMarginPattern) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    var applyScope by remember { mutableStateOf(PaperApplyScope.CURRENT_PAGE) }

    ArchNoteGlassSurface(
        modifier = modifier
            .widthIn(min = 340.dp, max = 420.dp)
            .heightIn(max = 580.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            if (!isPdfPage) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PaperApplyScope.entries.forEach { scope ->
                        val selected = scope == applyScope
                        val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(if (selected) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                                .border(
                                    1.dp,
                                    if (selected) colors.primary else colors.outlineHairline,
                                    shape,
                                )
                                .clickable { applyScope = scope }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = scope.label,
                                style = ArchNoteTypography.labelSmall,
                                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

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
                            .clickable {
                                onApplyPaperConfig(
                                    currentPaperSize,
                                    currentOrientation,
                                    currentTemplate,
                                    paper,
                                    currentSpacingMm.takeIf { it > 0f },
                                    applyScope,
                                )
                            }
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

            if (!isPdfPage) {
                Text("Paper Size & Orientation", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PaperSize.entries.forEach { sz ->
                        CompactChip(
                            label = sz.shortLabel,
                            selected = sz == currentPaperSize,
                            onClick = {
                                onApplyPaperConfig(
                                    sz,
                                    currentOrientation,
                                    currentTemplate,
                                    currentPaper,
                                    currentSpacingMm.takeIf { it > 0f },
                                    applyScope,
                                )
                            },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaperOrientation.entries.forEach { orient ->
                        val selected = orient == currentOrientation
                        val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(shape)
                                .background(if (selected) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                                .border(1.dp, if (selected) colors.primary else colors.outlineHairline, shape)
                                .clickable {
                                    onApplyPaperConfig(
                                        currentPaperSize,
                                        orient,
                                        currentTemplate,
                                        currentPaper,
                                        currentSpacingMm.takeIf { it > 0f },
                                        applyScope,
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = orient.displayName,
                                style = ArchNoteTypography.labelMedium,
                                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                            )
                        }
                    }
                }
            }

            Text("Scrolling Direction", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScrollingDirection.entries.forEach { dir ->
                    val selected = dir == scrollingDirection
                    val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(shape)
                            .background(if (selected) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                            .border(
                                width = 1.dp,
                                color = if (selected) colors.primary else colors.outlineHairline,
                                shape = shape,
                            )
                            .clickable { onSelectScrollingDirection(dir) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        Icon(
                            imageVector = if (dir == ScrollingDirection.VERTICAL) {
                                ArchNoteIcons.ScrollVertical
                            } else {
                                ArchNoteIcons.ScrollHorizontal
                            },
                            contentDescription = null,
                            tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = dir.displayName,
                            style = ArchNoteTypography.labelMedium,
                            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (isPdfPage) {
                val currentPattern = PdfMarginPattern.fromTemplate(currentTemplate)
                Text("PDF Margin Expansion", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PdfMarginExpansionMode.entries.forEach { mode ->
                        CompactChip(
                            label = mode.shortLabel,
                            selected = mode == pdfMarginMode,
                            onClick = { onSelectPdfMargin(mode, currentPattern) },
                        )
                    }
                }
                if (pdfMarginMode != PdfMarginExpansionMode.ORIGINAL) {
                    Text("Margin Pattern", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PdfMarginPattern.entries.forEach { pattern ->
                            CompactChip(
                                label = pattern.displayName,
                                selected = pattern == currentPattern,
                                onClick = { onSelectPdfMargin(pdfMarginMode, pattern) },
                            )
                        }
                    }
                }
            }

            val currentFamily = PaperSpacingConfig.familyFor(currentTemplate)
            val previewLineSpacingMm = if (currentFamily == TemplateSpacingFamily.RULED && currentSpacingMm > 0f) {
                currentSpacingMm
            } else {
                PaperSpacingConfig.DEFAULT_RULED_MM
            }
            val previewGridSpacingMm = if (currentFamily == TemplateSpacingFamily.GRID && currentSpacingMm > 0f) {
                currentSpacingMm
            } else {
                PaperSpacingConfig.DEFAULT_GRID_MM
            }

            Text("Basic Templates", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            val basicTemplates = listOf(
                TemplateType.BLANK,
                TemplateType.GRID_5MM,
                TemplateType.DOT_5MM,
                TemplateType.LINED_8MM,
            )
            PaperTemplatePreviewGrid(
                templates = basicTemplates,
                selectedTemplate = currentTemplate,
                paperType = currentPaper,
                paperSize = currentPaperSize,
                orientation = currentOrientation,
                lineSpacingMm = previewLineSpacingMm,
                gridSpacingMm = previewGridSpacingMm,
                columns = 4,
                previewBoxHeight = 76.dp,
                onSelectTemplate = { tpl ->
                    val nextSpacing = if (PaperSpacingConfig.familyFor(tpl) == currentFamily) {
                        currentSpacingMm.takeIf { it > 0f }
                    } else {
                        PaperSpacingConfig.defaultSpacingMm(tpl).takeIf { it > 0f }
                    }
                    onApplyPaperConfig(
                        currentPaperSize,
                        currentOrientation,
                        tpl,
                        currentPaper,
                        nextSpacing,
                        applyScope,
                    )
                },
            )

            Text("Academic & Engineering", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            val academicAndEngineeringTemplates = listOf(
                TemplateType.CORNELL,
                TemplateType.VOCAB_2COL,
                TemplateType.MILLIMETER,
                TemplateType.ISOMETRIC_30,
            )
            PaperTemplatePreviewGrid(
                templates = academicAndEngineeringTemplates,
                selectedTemplate = currentTemplate,
                paperType = currentPaper,
                paperSize = currentPaperSize,
                orientation = currentOrientation,
                lineSpacingMm = previewLineSpacingMm,
                gridSpacingMm = previewGridSpacingMm,
                columns = 4,
                previewBoxHeight = 76.dp,
                onSelectTemplate = { tpl ->
                    val nextSpacing = if (PaperSpacingConfig.familyFor(tpl) == currentFamily) {
                        currentSpacingMm.takeIf { it > 0f }
                    } else {
                        PaperSpacingConfig.defaultSpacingMm(tpl).takeIf { it > 0f }
                    }
                    onApplyPaperConfig(
                        currentPaperSize,
                        currentOrientation,
                        tpl,
                        currentPaper,
                        nextSpacing,
                        applyScope,
                    )
                },
            )

            val spacingFamily = PaperSpacingConfig.familyFor(currentTemplate)
            if (spacingFamily != TemplateSpacingFamily.NONE) {
                val effectiveSpacing = if (currentSpacingMm > 0f) {
                    currentSpacingMm
                } else {
                    PaperSpacingConfig.defaultSpacingMm(currentTemplate)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (spacingFamily == TemplateSpacingFamily.RULED) {
                            "Line Spacing · ${PaperSpacingConfig.formatMm(effectiveSpacing)}"
                        } else {
                            "Grid Scale · ${PaperSpacingConfig.formatMm(effectiveSpacing)}"
                        },
                        style = ArchNoteTypography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    if (spacingFamily == TemplateSpacingFamily.RULED) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            CompactChip(
                                label = "−0.5",
                                selected = false,
                                onClick = {
                                    val next = PaperSpacingConfig.clampSpacingMm(
                                        currentTemplate,
                                        effectiveSpacing - PaperSpacingConfig.RULED_FINE_STEP_MM,
                                    )
                                    onApplyPaperConfig(
                                        currentPaperSize,
                                        currentOrientation,
                                        currentTemplate,
                                        currentPaper,
                                        next,
                                        applyScope,
                                    )
                                },
                            )
                            CompactChip(
                                label = "+0.5",
                                selected = false,
                                onClick = {
                                    val next = PaperSpacingConfig.clampSpacingMm(
                                        currentTemplate,
                                        effectiveSpacing + PaperSpacingConfig.RULED_FINE_STEP_MM,
                                    )
                                    onApplyPaperConfig(
                                        currentPaperSize,
                                        currentOrientation,
                                        currentTemplate,
                                        currentPaper,
                                        next,
                                        applyScope,
                                    )
                                },
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PaperSpacingConfig.presetsFor(currentTemplate).forEach { preset ->
                        CompactChip(
                            label = preset.label,
                            selected = kotlin.math.abs(effectiveSpacing - preset.spacingMm) < 0.05f,
                            onClick = {
                                onApplyPaperConfig(
                                    currentPaperSize,
                                    currentOrientation,
                                    currentTemplate,
                                    currentPaper,
                                    preset.spacingMm,
                                    applyScope,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Universal Selection Context Bar (DESIGN_SYSTEM §4.8):
 * Copy, Cut, Duplicate, Copy as PNG (+ Copy Text if single text box), quick recolor, Delete, Done.
 */
@Composable
fun SelectionContextBar(
    hasColorableObjects: Boolean = true,
    singleTextBoxText: String? = null,
    showCalculateAction: Boolean = false,
    onCalculate: () -> Unit = {},
    onCopy: () -> Unit = {},
    onCut: () -> Unit = {},
    onDuplicate: () -> Unit = {},
    onCopyPng: () -> Unit = {},
    onCopyText: () -> Unit = {},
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
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showCalculateAction) {
                PillActionChip(label = "= Calc", selected = true, onClick = onCalculate)
            }
            PillActionChip(label = "Copy", selected = false, onClick = onCopy)
            PillActionChip(label = "Cut", selected = false, onClick = onCut)
            PillActionChip(label = "Dup", selected = false, onClick = onDuplicate)
            PillActionChip(label = "PNG", selected = false, onClick = onCopyPng)
            if (singleTextBoxText != null) {
                PillActionChip(label = "Text", selected = false, onClick = onCopyText)
            }
            if (hasColorableObjects) {
                Box(
                    modifier = Modifier
                        .size(width = 1.dp, height = 20.dp)
                        .background(colors.outlineHairline),
                )
                quickColors.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(1.dp, colors.outlineHairline, CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onRecolor(argb) },
                            ),
                    )
                }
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

/**
 * Pure-JVM testable math for [ArchNoteThicknessSlider].
 */
object ThicknessSliderMath {
    fun snapToStep(
        raw: Float,
        range: ClosedFloatingPointRange<Float>,
        step: Float,
    ): Float {
        val clamped = raw.coerceIn(range.start, range.endInclusive)
        if (step <= 0f) return clamped
        val steps = ((clamped - range.start) / step).roundToInt()
        return (range.start + steps * step).coerceIn(range.start, range.endInclusive)
    }

    fun valueForX(
        xPx: Float,
        widthPx: Float,
        horizontalInsetPx: Float,
        range: ClosedFloatingPointRange<Float>,
        step: Float,
    ): Float {
        val usable = (widthPx - 2f * horizontalInsetPx).coerceAtLeast(1f)
        val fraction = ((xPx - horizontalInsetPx) / usable).coerceIn(0f, 1f)
        val raw = range.start + (range.endInclusive - range.start) * fraction
        return snapToStep(raw, range, step)
    }

    fun stepValue(
        current: Float,
        deltaSteps: Int,
        range: ClosedFloatingPointRange<Float>,
        step: Float,
    ): Float = snapToStep(current + deltaSteps * step, range, step)
}

/**
 * High-sensitivity horizontal thickness slider built specifically for both 240Hz Stylus & Touch:
 * - 48 dp full-height hit target with 0-pixel drag slop (responds on DOWN + very first pixel)
 * - Consumes horizontal drag immediately so parent `verticalScroll` never steals it
 * - Generous 26 dp thumb + flanking `−` / `+` fine-step buttons
 */
@Composable
fun ArchNoteThicknessSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)
    var isDragging by remember { mutableStateOf(false) }

    val canDecrement = value > valueRange.start + step * 0.25f
    val canIncrement = value < valueRange.endInclusive - step * 0.25f

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SliderStepButton(
            symbol = "−",
            enabled = canDecrement,
            onClick = {
                val next = ThicknessSliderMath.stepValue(latestValue, -1, valueRange, step)
                if (next != latestValue) latestOnChange(next)
            },
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .pointerInput(valueRange, step) {
                    val insetPx = 14.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        isDragging = true
                        var lastEmitted = ThicknessSliderMath.valueForX(
                            xPx = down.position.x,
                            widthPx = size.width.toFloat(),
                            horizontalInsetPx = insetPx,
                            range = valueRange,
                            step = step,
                        )
                        latestOnChange(lastEmitted)

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            val next = ThicknessSliderMath.valueForX(
                                xPx = change.position.x,
                                widthPx = size.width.toFloat(),
                                horizontalInsetPx = insetPx,
                                range = valueRange,
                                step = step,
                            )
                            if (next != lastEmitted) {
                                lastEmitted = next
                                latestOnChange(next)
                            }
                        }
                        isDragging = false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val insetPx = 14.dp.toPx()
                val usableW = (size.width - 2f * insetPx).coerceAtLeast(1f)
                val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-4f)
                val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
                val centerY = size.height * 0.5f
                val thumbX = insetPx + usableW * fraction
                val trackH = 8.dp.toPx()
                val trackTop = centerY - trackH * 0.5f
                val corner = CornerRadius(trackH * 0.5f, trackH * 0.5f)

                drawRoundRect(
                    color = colors.outlineHairline.copy(alpha = 0.55f),
                    topLeft = Offset(insetPx, trackTop),
                    size = Size(usableW, trackH),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(insetPx, trackTop),
                    size = Size((thumbX - insetPx).coerceAtLeast(trackH), trackH),
                    cornerRadius = corner,
                )

                val thumbRadius = if (isDragging) 14.dp.toPx() else 13.dp.toPx()
                if (isDragging) {
                    drawCircle(
                        color = accentColor.copy(alpha = 0.22f),
                        radius = thumbRadius + 6.dp.toPx(),
                        center = Offset(thumbX, centerY),
                    )
                }
                drawCircle(
                    color = Color.Black.copy(alpha = 0.16f),
                    radius = thumbRadius,
                    center = Offset(thumbX, centerY + 1.5.dp.toPx()),
                )
                drawCircle(
                    color = colors.surface,
                    radius = thumbRadius,
                    center = Offset(thumbX, centerY),
                )
                drawCircle(
                    color = accentColor,
                    radius = thumbRadius - 3.dp.toPx(),
                    center = Offset(thumbX, centerY),
                )
            }
        }

        SliderStepButton(
            symbol = "+",
            enabled = canIncrement,
            onClick = {
                val next = ThicknessSliderMath.stepValue(latestValue, +1, valueRange, step)
                if (next != latestValue) latestOnChange(next)
            },
        )
    }
}

@Composable
private fun SliderStepButton(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (enabled) colors.surface.copy(alpha = 0.72f) else Color.Transparent)
            .border(1.dp, colors.outlineHairline, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            style = ArchNoteTypography.titleMedium,
            color = if (enabled) colors.onSurface else colors.onSurfaceDisabled,
        )
    }
}

/**
 * Compact floating action pill rendered near a selected engineering stamp (or parametric tool).
 * Works seamlessly with BOTH Stylus and Touch:
 * - `↻ 90°` quick rotate
 * - `⇄ Flip` (Moment CW ↻ ↔ CCW ↺, or mirror supports/load direction)
 * - `Ticks` toggle (X-Y Axes) / `Label` edit (Maßlinie)
 * - `Duplicate` and `Delete`
 */
@Composable
fun StampFloatingActionPill(
    stampInfo: SelectedStampUiInfo,
    onRotate90: () -> Unit,
    onFlip: () -> Unit,
    onToggleTicks: () -> Unit,
    onEditLabel: () -> Unit,
    onCopy: () -> Unit = {},
    onCopyPng: () -> Unit = {},
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover,
        elevation = 10.dp,
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PillActionChip(
                label = "↻ 90°",
                selected = false,
                onClick = onRotate90,
            )
            val flipLabel = when (stampInfo.kind) {
                StampKind.MOMENT -> if (stampInfo.clockwise) "↻ CW" else "↺ CCW"
                else -> "⇄ Flip"
            }
            PillActionChip(
                label = flipLabel,
                selected = stampInfo.kind == StampKind.MOMENT,
                onClick = onFlip,
            )
            if (stampInfo.kind == StampKind.AXES) {
                PillActionChip(
                    label = if (stampInfo.showTicks) "Ticks On" else "Ticks",
                    selected = stampInfo.showTicks,
                    onClick = onToggleTicks,
                )
            }
            if (stampInfo.kind == StampKind.MASSLINIE) {
                PillActionChip(
                    label = if (stampInfo.labelText.isNotBlank()) "✎ ${stampInfo.labelText}" else "✎ Label",
                    selected = stampInfo.labelText.isNotBlank(),
                    onClick = onEditLabel,
                )
            }
            PillActionChip(
                label = "Copy",
                selected = false,
                onClick = onCopy,
            )
            PillActionChip(
                label = "Dup",
                selected = false,
                onClick = onDuplicate,
            )
            PillActionChip(
                label = "PNG",
                selected = false,
                onClick = onCopyPng,
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDelete,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Delete,
                    contentDescription = "Delete stamp",
                    tint = colors.destructive,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDone,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Check,
                    contentDescription = "Done",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun PillActionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .height(32.dp)
            .tactilePress(scale = 0.93f)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(if (selected) colors.primaryContainer else colors.surface.copy(alpha = 0.6f))
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineHairline,
                shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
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
fun DimensionLabelDialog(
    initialLabel: String,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialLabel) { mutableStateOf(initialLabel) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dimension Label", style = ArchNoteTypography.titleMedium) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("e.g. l = 4.5 m (blank = auto)") },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onConfirm(null) }) {
                    Text("Auto")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

@Composable
fun MathControlsPopover(
    autoSolverEnabled: Boolean,
    angleMode: MathAngleMode,
    answerInsertMode: MathAnswerInsertMode,
    modelStatus: MathModelStatus,
    onToggleAutoSolver: (Boolean) -> Unit,
    onSelectAngleMode: (MathAngleMode) -> Unit,
    onSelectAnswerInsertMode: (MathAnswerInsertMode) -> Unit,
    onDownloadModel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val statusText = when (modelStatus) {
        MathModelStatus.Ready -> "Ready Offline"
        MathModelStatus.Downloading -> "Downloading…"
        MathModelStatus.NotDownloaded -> "Not Downloaded"
        is MathModelStatus.Error -> modelStatus.message
    }
    ArchNoteGlassSurface(
        modifier = modifier.widthIn(min = 280.dp, max = 336.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Offline Math Solver", style = ArchNoteTypography.labelLarge, color = colors.onSurface)
                Text(
                    text = statusText,
                    style = ArchNoteTypography.labelSmall,
                    color = if (modelStatus == MathModelStatus.Ready) colors.primary else colors.onSurfaceVariant,
                )
            }

            if (modelStatus != MathModelStatus.Ready) {
                val isDownloading = modelStatus == MathModelStatus.Downloading
                CompactChip(
                    label = when {
                        isDownloading -> "Downloading en-US (~20 MB)…"
                        modelStatus is MathModelStatus.Error -> "Retry Model Download (~20 MB)"
                        else -> "Download Offline Model (~20 MB)"
                    },
                    selected = !isDownloading,
                    onClick = { if (!isDownloading) onDownloadModel() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto '=' Solver", style = ArchNoteTypography.bodyMedium, color = colors.onSurface)
                    Text(
                        text = "Write an expression ending with '='",
                        style = ArchNoteTypography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = autoSolverEnabled,
                    onCheckedChange = onToggleAutoSolver,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Handwritten Answers", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactChip(
                        label = "Auto Insert",
                        selected = answerInsertMode == MathAnswerInsertMode.INSERT_AUTOMATICALLY,
                        onClick = { onSelectAnswerInsertMode(MathAnswerInsertMode.INSERT_AUTOMATICALLY) },
                        modifier = Modifier.weight(1f),
                    )
                    CompactChip(
                        label = "Suggest Preview",
                        selected = answerInsertMode == MathAnswerInsertMode.SUGGEST_PREVIEW,
                        onClick = { onSelectAnswerInsertMode(MathAnswerInsertMode.SUGGEST_PREVIEW) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Trigonometry Angle Mode", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MathAngleMode.entries.forEach { mode ->
                        CompactChip(
                            label = if (mode == MathAngleMode.DEG) "DEG (Default)" else "RAD",
                            selected = angleMode == mode,
                            onClick = { onSelectAngleMode(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Unified `Tools` Hub Popover (Z-1 Single-Popover & Stylus-Everywhere Compliant).
 * Groups Insert / Media tools and Engineering & Math tools in a compact 2-column glassmorphic grid
 * so the Floating Pen Dock remains permanently slim and fixed-width.
 */
@Composable
fun ToolsHubPopover(
    isEngineeringMode: Boolean,
    isTextToolActive: Boolean,
    isLaserToolActive: Boolean = false,
    isShapesToolActive: Boolean = false,
    isLaserPinned: Boolean = false,
    isShapesPinned: Boolean = false,
    isRulerVisible: Boolean,
    hasClipboardContent: Boolean,
    showLineStyle: Boolean,
    activeLineStyle: LineStyle,
    mathAngleMode: MathAngleMode,
    onTextClick: () -> Unit,
    onLaserClick: () -> Unit = {},
    onTogglePinLaser: () -> Unit = {},
    onShapesClick: () -> Unit = {},
    onTogglePinShapes: () -> Unit = {},
    onImageClick: () -> Unit,
    onStickyNoteClick: () -> Unit = {},
    onPasteClick: () -> Unit,
    onRulerClick: () -> Unit,
    onStampsClick: () -> Unit,
    onTriangleHelperClick: () -> Unit,
    onMathClick: () -> Unit,
    onClassWizClick: () -> Unit = {},
    isClassWizOpen: Boolean = false,
    onLineStyleClick: () -> Unit,
    onSelectAngleMode: (MathAngleMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.widthIn(min = 248.dp, max = 312.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier
                .padding(ArchNoteSpacing.space4)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
        ) {
            Text(
                text = "Insert & Media",
                style = ArchNoteTypography.labelMedium,
                color = colors.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ToolsHubTile(
                    icon = ArchNoteIcons.TextBox,
                    label = "Text",
                    selected = isTextToolActive,
                    onClick = onTextClick,
                    modifier = Modifier.weight(1f),
                )
                ToolsHubTile(
                    icon = ArchNoteIcons.Image,
                    label = "Image",
                    selected = false,
                    onClick = onImageClick,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PinnableToolsHubTile(
                    icon = ArchNoteIcons.ShapesTool,
                    label = "Shapes",
                    selected = isShapesToolActive,
                    isPinned = isShapesPinned,
                    onClick = onShapesClick,
                    onTogglePin = onTogglePinShapes,
                    modifier = Modifier.weight(1f),
                )
                PinnableToolsHubTile(
                    icon = ArchNoteIcons.LaserPointer,
                    label = "Laser",
                    selected = isLaserToolActive,
                    isPinned = isLaserPinned,
                    onClick = onLaserClick,
                    onTogglePin = onTogglePinLaser,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ToolsHubTile(
                    icon = ArchNoteIcons.StickyNote,
                    label = "Sticky Note",
                    selected = false,
                    onClick = onStickyNoteClick,
                    modifier = Modifier.weight(1f),
                )
                if (hasClipboardContent) {
                    ToolsHubTile(
                        icon = ArchNoteIcons.Paste,
                        label = "Paste",
                        selected = false,
                        onClick = onPasteClick,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }

            if (isEngineeringMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.outlineHairline),
                )

                Text(
                    text = "Engineering & Math",
                    style = ArchNoteTypography.labelMedium,
                    color = colors.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ToolsHubTile(
                        icon = ArchNoteIcons.Ruler,
                        label = "Ruler",
                        selected = isRulerVisible,
                        onClick = onRulerClick,
                        modifier = Modifier.weight(1f),
                    )
                    ToolsHubTile(
                        icon = ArchNoteIcons.Stamps,
                        label = "Stamps",
                        selected = false,
                        onClick = onStampsClick,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ToolsHubTile(
                        icon = ArchNoteIcons.TriangleHelper,
                        label = "Triangle",
                        selected = false,
                        onClick = onTriangleHelperClick,
                        modifier = Modifier.weight(1f),
                    )
                    ToolsHubTile(
                        icon = ArchNoteIcons.MathEquals,
                        label = "Math",
                        selected = false,
                        onClick = onMathClick,
                        modifier = Modifier.weight(1f),
                    )
                }

                ToolsHubTile(
                    icon = ArchNoteIcons.Calculator,
                    label = "ClassWiz Calc",
                    selected = isClassWizOpen,
                    onClick = onClassWizClick,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (showLineStyle) {
                    val lineIcon = when (activeLineStyle) {
                        LineStyle.SOLID -> ArchNoteIcons.LineSolid
                        LineStyle.DASHED -> ArchNoteIcons.LineDashed
                        LineStyle.DOTTED -> ArchNoteIcons.LineDotted
                        LineStyle.DASH_DOT -> ArchNoteIcons.LineDashDot
                    }
                    ToolsHubTile(
                        icon = lineIcon,
                        label = "Line Style",
                        selected = false,
                        onClick = onLineStyleClick,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MathAngleMode.entries.forEach { mode ->
                        CompactChip(
                            label = if (mode == MathAngleMode.DEG) "DEG" else "RAD",
                            selected = mathAngleMode == mode,
                            onClick = { onSelectAngleMode(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolsHubTile(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineHairline,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = ArchNoteTypography.labelMedium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun PinnableToolsHubTile(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    isPinned: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineHairline,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = ArchNoteTypography.labelMedium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onTogglePin),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isPinned) ArchNoteIcons.PinFilled else ArchNoteIcons.PinOutline,
                contentDescription = if (isPinned) "Unpin $label from dock" else "Pin $label to dock",
                tint = if (isPinned) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/**
 * Clean 2-option Laser Pointer popover matching GoodNotes (`Dot` Mode vs `Line` Mode).
 */
@Composable
fun LaserConfigPopover(
    selectedMode: LaserPointerMode,
    onSelectMode: (LaserPointerMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.widthIn(min = 210.dp, max = 270.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space4),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Laser Pointer", style = ArchNoteTypography.labelMedium, color = colors.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LaserPointerMode.entries.forEach { mode ->
                    val selected = mode == selectedMode
                    val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (selected) Color(0x28FF2D2D) else colors.desk.copy(alpha = 0.55f))
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) Color(0xFFFF2D2D) else colors.outlineHairline,
                                shape = shape,
                            )
                            .clickable { onSelectMode(mode) }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (mode == LaserPointerMode.DOT) 12.dp else 16.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF2D2D)),
                        )
                        Text(
                            text = mode.label,
                            style = ArchNoteTypography.labelMedium,
                            color = if (selected) Color(0xFFFF2D2D) else colors.onSurface,
                        )
                        Text(
                            text = if (mode == LaserPointerMode.DOT) "Instant" else "Fades 1.5s",
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact Precision Shapes sub-bar (`Freeform`, `Line`, `Corner`, `Rect`, `Triangle`, `Circle`, `Diamond`,
 * plus Fill 18% toggle and Snap-to-Other-Shapes toggle).
 */
@Composable
fun ShapesToolSubBar(
    selectedKind: ShapeToolKind,
    fillEnabled: Boolean,
    snapToShapesEnabled: Boolean,
    onSelectKind: (ShapeToolKind) -> Unit,
    onToggleFill: () -> Unit,
    onToggleSnapToShapes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover,
        elevation = 10.dp,
    ) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ShapeToolKind.entries.forEach { kind ->
                CompactChip(
                    label = kind.label,
                    selected = kind == selectedKind,
                    onClick = { onSelectKind(kind) },
                )
            }
            CompactChip(
                label = if (fillEnabled) "Fill ON" else "Fill OFF",
                selected = fillEnabled,
                onClick = onToggleFill,
            )
            CompactChip(
                label = if (snapToShapesEnabled) "Snap ON" else "Snap OFF",
                selected = snapToShapesEnabled,
                onClick = onToggleSnapToShapes,
            )
        }
    }
}
