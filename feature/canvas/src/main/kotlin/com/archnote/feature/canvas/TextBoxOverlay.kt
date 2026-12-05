package com.archnote.feature.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteInkPalette
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.domain.TextBox
import com.archnote.core.ink.CameraState
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.ink.TextBoxCanvasRenderer
import com.archnote.core.model.InkLayer
import com.archnote.core.model.PaperType
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDefaults
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.TextBoxFontStyle
import com.archnote.core.sketch.BidiTextHelper
import kotlin.math.roundToInt

/**
 * Active bilingual RTL/LTR text box inline editor using `TextDirection.Content` so Arabic flows
 * Right-to-Left while German/English flows Left-to-Right naturally within the same box.
 */
@Composable
fun ActiveTextBoxEditorOverlay(
    box: TextBox,
    paperType: PaperType,
    displayInkMapper: DisplayInkMapper,
    cameraState: CameraState,
    onTextChange: (String) -> Unit,
    onMeasuredHeightUnits: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val scale = cameraState.worldToScreenScale.coerceAtLeast(1e-4f)
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember(box.id) { FocusRequester() }

    var fieldValue by remember(box.id) {
        mutableStateOf(TextFieldValue(box.text, TextRange(box.text.length)))
    }
    LaunchedEffect(box.id, box.text) {
        if (box.text != fieldValue.text) {
            fieldValue = TextFieldValue(box.text, TextRange(box.text.length))
        }
    }
    LaunchedEffect(box.id) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    val widthDp = with(density) { (box.width * scale).toDp() }
    val minHeightDp = with(density) { (box.height * scale).toDp() }
    val innerPadPx = TextBoxCanvasRenderer.INNER_PADDING_UNITS * scale
    val innerPadDp = with(density) { innerPadPx.toDp() }
    val fontSizeSp = with(density) { (box.fontSizeUnits * scale).toSp() }

    val parsedStyle = TextBoxFontStyle.decode(box.fontKey)
    val displayColor = Color(displayInkMapper.mapColor(box.trueColorArgb, paperType, InkLayer.INK))

    val composeDir = when (box.directionMode) {
        TextBoxDirectionMode.AUTO -> TextDirection.Content
        TextBoxDirectionMode.RTL -> TextDirection.Rtl
        TextBoxDirectionMode.LTR -> TextDirection.Ltr
    }
    val composeAlign = when (box.alignment) {
        TextBoxAlignment.AUTO -> TextAlign.Start
        TextBoxAlignment.LEFT -> TextAlign.Left
        TextBoxAlignment.CENTER -> TextAlign.Center
        TextBoxAlignment.RIGHT -> TextAlign.Right
    }

    val tlPx = cameraState.worldToScreen(box.x, box.y)

    Box(
        modifier = modifier
            .offset { IntOffset(tlPx.x.roundToInt(), tlPx.y.roundToInt()) }
            .width(widthDp)
            .defaultMinSize(minHeight = minHeightDp)
            .graphicsLayer {
                rotationZ = box.rotationDeg
                transformOrigin = TransformOrigin.Center
            }
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(colors.primaryContainer.copy(alpha = 0.08f))
            .border(1.5.dp, colors.primary, RoundedCornerShape(ArchNoteRadius.radiusSm))
            .padding(innerPadDp),
    ) {
        BasicTextField(
            value = fieldValue,
            onValueChange = { next ->
                val textChanged = next.text != fieldValue.text
                fieldValue = next
                if (textChanged) {
                    onTextChange(next.text)
                }
            },
            textStyle = TextStyle(
                color = displayColor,
                fontSize = fontSizeSp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = if (parsedStyle.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (parsedStyle.italic) FontStyle.Italic else FontStyle.Normal,
                textDirection = composeDir,
                textAlign = composeAlign,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            onTextLayout = { layoutResult ->
                val measuredWorld = (layoutResult.size.height.toFloat() + 2f * innerPadPx) / scale
                onMeasuredHeightUnits(measuredWorld)
            },
            modifier = Modifier
                .width(widthDp - innerPadDp * 2f)
                .focusRequester(focusRequester),
            decorationBox = { innerTextField ->
                if (fieldValue.text.isEmpty()) {
                    Text(
                        text = "Type… اكتب هنا",
                        style = TextStyle(
                            color = colors.onSurfaceVariant.copy(alpha = 0.55f),
                            fontSize = fontSizeSp,
                            fontFamily = FontFamily.SansSerif,
                            textDirection = composeDir,
                            textAlign = composeAlign,
                        ),
                    )
                }
                innerTextField()
            },
        )
    }
}

/**
 * Compact Stylus & Finger-responsive floating formatting bar positioned cleanly above `WindowInsets.ime`.
 */
@Composable
fun TextFormattingBar(
    box: TextBox,
    paperType: PaperType,
    displayInkMapper: DisplayInkMapper,
    onStepFontSize: (Int) -> Unit,
    onCycleFontPreset: () -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleBullets: () -> Unit,
    onSelectAlignment: (TextBoxAlignment) -> Unit,
    onSelectColor: (Int) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val parsedStyle = TextBoxFontStyle.decode(box.fontKey)
    val isBulleted = BidiTextHelper.isBulletList(box.text)
    val currentPt = TextBoxDefaults.unitsToPt(box.fontSizeUnits).roundToInt()

    val quickColors = listOf(
        ArchNoteInkPalette.INK_BLACK,
        ArchNoteInkPalette.ROYAL_INK_BLUE,
        ArchNoteInkPalette.CRIMSON,
        ArchNoteInkPalette.FOREST_GREEN,
        ArchNoteInkPalette.BURNT_ORANGE,
        ArchNoteInkPalette.GRAPHITE_GRAY,
    )

    ArchNoteGlassSurface(
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover,
        elevation = 12.dp,
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FormatChip(
                label = "A−",
                selected = false,
                onClick = { onStepFontSize(-2) },
            )
            FormatChip(
                label = "${currentPt}pt",
                selected = true,
                onClick = onCycleFontPreset,
            )
            FormatChip(
                label = "A+",
                selected = false,
                onClick = { onStepFontSize(+2) },
            )

            BarDivider()

            FormatChip(
                label = "B",
                selected = parsedStyle.bold,
                onClick = onToggleBold,
            )
            FormatChip(
                label = "I",
                selected = parsedStyle.italic,
                onClick = onToggleItalic,
            )
            FormatIconButton(
                icon = ArchNoteIcons.BulletList,
                contentDesc = "Toggle bullet list",
                selected = isBulleted,
                onClick = onToggleBullets,
            )

            BarDivider()

            FormatChip(
                label = "Auto",
                selected = box.alignment == TextBoxAlignment.AUTO,
                onClick = { onSelectAlignment(TextBoxAlignment.AUTO) },
            )
            FormatIconButton(
                icon = ArchNoteIcons.AlignLeft,
                contentDesc = "Align left",
                selected = box.alignment == TextBoxAlignment.LEFT,
                onClick = { onSelectAlignment(TextBoxAlignment.LEFT) },
            )
            FormatIconButton(
                icon = ArchNoteIcons.AlignCenter,
                contentDesc = "Align center",
                selected = box.alignment == TextBoxAlignment.CENTER,
                onClick = { onSelectAlignment(TextBoxAlignment.CENTER) },
            )
            FormatIconButton(
                icon = ArchNoteIcons.AlignRight,
                contentDesc = "Align right",
                selected = box.alignment == TextBoxAlignment.RIGHT,
                onClick = { onSelectAlignment(TextBoxAlignment.RIGHT) },
            )

            BarDivider()

            quickColors.forEach { trueArgb ->
                val dispColor = Color(displayInkMapper.mapColor(trueArgb, paperType, InkLayer.INK))
                val isSelected = box.trueColorArgb == trueArgb
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .then(
                            if (isSelected) {
                                Modifier
                                    .border(2.dp, colors.primary, CircleShape)
                                    .padding(3.dp)
                            } else {
                                Modifier.padding(2.dp)
                            },
                        )
                        .clip(CircleShape)
                        .background(dispColor)
                        .border(1.dp, colors.outlineHairline, CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectColor(trueArgb) },
                        ),
                )
            }

            BarDivider()

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colors.primaryContainer)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDone,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Check,
                    contentDescription = "Finish typing",
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * Floating Action Pill anchored near a single selected idle [TextBox].
 */
@Composable
fun TextBoxFloatingActionPill(
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onCopyText: () -> Unit,
    onCut: () -> Unit,
    onDuplicate: () -> Unit,
    onCopyPng: () -> Unit,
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
            FormatChip(label = "✎ Edit", selected = true, onClick = onEdit)
            FormatChip(label = "Copy", selected = false, onClick = onCopy)
            FormatChip(label = "Text", selected = false, onClick = onCopyText)
            FormatChip(label = "Cut", selected = false, onClick = onCut)
            FormatChip(label = "Dup", selected = false, onClick = onDuplicate)
            FormatChip(label = "PNG", selected = false, onClick = onCopyPng)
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
                    contentDescription = "Delete text box",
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
private fun BarDivider() {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .size(width = 1.dp, height = 22.dp)
            .background(colors.outlineHairline),
    )
}

@Composable
private fun FormatChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(if (selected) colors.primaryContainer else colors.surface.copy(alpha = 0.6f))
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineHairline,
                shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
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
private fun FormatIconButton(
    icon: ImageVector,
    contentDesc: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) colors.primary else Color.Transparent,
                shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (selected) colors.onPrimaryContainer else colors.onSurface,
            modifier = Modifier.size(18.dp),
        )
    }
}
