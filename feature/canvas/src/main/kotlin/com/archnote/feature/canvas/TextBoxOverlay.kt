package com.archnote.feature.canvas

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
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
 * Active bilingual RTL/LTR text box inline editor bound directly to the ViewModel's authoritative
 * [TextBoxEditorState] so formatting never resets on focus changes, with guaranteed stylus + finger
 * tap focus and soft keyboard summoning (including Honor MagicOS OEM IME fallback).
 */
@Composable
fun ActiveTextBoxEditorOverlay(
    session: TextBoxEditorState,
    paperType: PaperType,
    displayInkMapper: DisplayInkMapper,
    cameraState: CameraState,
    focusRequester: FocusRequester,
    keyboardRequestNonce: Int,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    onFieldValueChange: (TextFieldValue) -> Unit,
    onMeasuredHeightUnits: (Float) -> Unit,
    pageTransformProvider: (() -> com.archnote.core.ink.PageViewportTransform)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val view = LocalView.current
    val scale = cameraState.worldToScreenScale.coerceAtLeast(1e-4f)
    val keyboardController = LocalSoftwareKeyboardController.current

    fun showSoftKeyboard() {
        focusRequester.requestFocus()
        keyboardController?.show()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    LaunchedEffect(session.id, keyboardRequestNonce) {
        focusRequester.requestFocus()
        withFrameNanos { }
        showSoftKeyboard()
    }

    val widthDp = with(density) { (session.width * scale).toDp() }
    val minHeightDp = with(density) { (session.height * scale).toDp() }
    val innerPadDp = maxOf(10.dp, with(density) { (TextBoxCanvasRenderer.INNER_PADDING_UNITS * scale).toDp() })
    val innerPadPx = with(density) { innerPadDp.toPx() }
    val fontSizeSp = with(density) { (session.fontSizeUnits * scale).toSp() }

    val parsedStyle = session.parsedStyle
    val displayColor = Color(displayInkMapper.mapColor(session.trueColorArgb, paperType, InkLayer.INK))

    val composeDir = when (session.directionMode) {
        TextBoxDirectionMode.AUTO -> TextDirection.Content
        TextBoxDirectionMode.RTL -> TextDirection.Rtl
        TextBoxDirectionMode.LTR -> TextDirection.Ltr
    }
    val composeAlign = when (session.alignment) {
        TextBoxAlignment.AUTO -> TextAlign.Start
        TextBoxAlignment.LEFT -> TextAlign.Left
        TextBoxAlignment.CENTER -> TextAlign.Center
        TextBoxAlignment.RIGHT -> TextAlign.Right
    }

    Box(
        modifier = modifier
            .absoluteOffset {
                val tlPx = pageTransformProvider?.invoke()?.worldToScreenOffset(session.x, session.y)
                    ?: cameraState.worldToScreen(session.x, session.y)
                IntOffset(tlPx.x.roundToInt(), tlPx.y.roundToInt())
            }
            .width(widthDp)
            .defaultMinSize(minHeight = minHeightDp)
            .graphicsLayer {
                rotationZ = session.rotationDeg
                transformOrigin = TransformOrigin.Center
            }
            .registerChromeBounds(chromeBoundsRegistry, "active_text_editor")
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(colors.primaryContainer.copy(alpha = 0.08f))
            .border(1.5.dp, colors.primary, RoundedCornerShape(ArchNoteRadius.radiusSm))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { showSoftKeyboard() },
            )
            .padding(innerPadDp),
    ) {
        BasicTextField(
            value = session.fieldValue,
            onValueChange = onFieldValueChange,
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
                .fillMaxWidth()
                .defaultMinSize(minHeight = (minHeightDp - innerPadDp * 2f).coerceAtLeast(36.dp))
                .focusRequester(focusRequester)
                .pointerInput(session.id) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Final)
                            if (ev.changes.all { !it.pressed }) {
                                showSoftKeyboard()
                                break
                            }
                        }
                    }
                },
            decorationBox = { innerTextField ->
                val placeholderAlign = when (session.alignment) {
                    TextBoxAlignment.AUTO -> if (session.directionMode == TextBoxDirectionMode.RTL) Alignment.TopEnd else Alignment.TopStart
                    TextBoxAlignment.LEFT -> Alignment.TopStart
                    TextBoxAlignment.CENTER -> Alignment.TopCenter
                    TextBoxAlignment.RIGHT -> Alignment.TopEnd
                }
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = placeholderAlign,
                ) {
                    if (session.text.isEmpty()) {
                        Text(
                            text = "Type here…",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                color = colors.onSurfaceVariant.copy(alpha = 0.55f),
                                fontSize = fontSizeSp,
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = if (parsedStyle.bold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (parsedStyle.italic) FontStyle.Italic else FontStyle.Normal,
                                textDirection = composeDir,
                                textAlign = composeAlign,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

/**
 * Adaptive Stylus & Finger-responsive floating formatting bar positioned perpendicular to the
 * Floating Pen Dock (Vertical on Right Edge when Dock = Bottom; Horizontal on Bottom Edge when
 * Dock = Left or Right), with a dedicated Keyboard button for Honor MagicOS soft keyboard toggle.
 */
@Composable
fun TextFormattingBar(
    box: TextBox,
    paperType: PaperType,
    displayInkMapper: DisplayInkMapper,
    orientation: BarOrientation = BarOrientation.HORIZONTAL,
    isImeVisible: Boolean = false,
    onToggleKeyboard: () -> Unit = {},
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
    val isVertical = orientation == BarOrientation.VERTICAL

    ArchNoteGlassSurface(
        modifier = if (isVertical) modifier.width(54.dp) else modifier.height(50.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover,
        elevation = 12.dp,
    ) {
        if (isVertical) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 10.dp, horizontal = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TextFormattingControls(
                    box = box,
                    paperType = paperType,
                    displayInkMapper = displayInkMapper,
                    isVertical = true,
                    isImeVisible = isImeVisible,
                    onToggleKeyboard = onToggleKeyboard,
                    onStepFontSize = onStepFontSize,
                    onCycleFontPreset = onCycleFontPreset,
                    onToggleBold = onToggleBold,
                    onToggleItalic = onToggleItalic,
                    onToggleBullets = onToggleBullets,
                    onSelectAlignment = onSelectAlignment,
                    onSelectColor = onSelectColor,
                    onDone = onDone,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TextFormattingControls(
                    box = box,
                    paperType = paperType,
                    displayInkMapper = displayInkMapper,
                    isVertical = false,
                    isImeVisible = isImeVisible,
                    onToggleKeyboard = onToggleKeyboard,
                    onStepFontSize = onStepFontSize,
                    onCycleFontPreset = onCycleFontPreset,
                    onToggleBold = onToggleBold,
                    onToggleItalic = onToggleItalic,
                    onToggleBullets = onToggleBullets,
                    onSelectAlignment = onSelectAlignment,
                    onSelectColor = onSelectColor,
                    onDone = onDone,
                )
            }
        }
    }
}

@Composable
private fun TextFormattingControls(
    box: TextBox,
    paperType: PaperType,
    displayInkMapper: DisplayInkMapper,
    isVertical: Boolean,
    isImeVisible: Boolean,
    onToggleKeyboard: () -> Unit,
    onStepFontSize: (Int) -> Unit,
    onCycleFontPreset: () -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleBullets: () -> Unit,
    onSelectAlignment: (TextBoxAlignment) -> Unit,
    onSelectColor: (Int) -> Unit,
    onDone: () -> Unit,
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

    FormatIconButton(
        icon = ArchNoteIcons.Keyboard,
        contentDesc = "Toggle keyboard",
        selected = isImeVisible,
        onClick = onToggleKeyboard,
    )

    BarDivider(vertical = !isVertical)

    FormatChip(
        label = "A−",
        selected = false,
        compact = isVertical,
        onClick = { onStepFontSize(-2) },
    )
    FormatChip(
        label = "${currentPt}pt",
        selected = true,
        compact = isVertical,
        onClick = onCycleFontPreset,
    )
    FormatChip(
        label = "A+",
        selected = false,
        compact = isVertical,
        onClick = { onStepFontSize(+2) },
    )

    BarDivider(vertical = !isVertical)

    FormatChip(
        label = "B",
        selected = parsedStyle.bold,
        compact = isVertical,
        onClick = onToggleBold,
    )
    FormatChip(
        label = "I",
        selected = parsedStyle.italic,
        compact = isVertical,
        onClick = onToggleItalic,
    )
    FormatIconButton(
        icon = ArchNoteIcons.BulletList,
        contentDesc = "Toggle bullet list",
        selected = isBulleted,
        onClick = onToggleBullets,
    )

    BarDivider(vertical = !isVertical)

    FormatChip(
        label = "Auto",
        selected = box.alignment == TextBoxAlignment.AUTO,
        compact = isVertical,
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

    BarDivider(vertical = !isVertical)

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

    BarDivider(vertical = !isVertical)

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
private fun BarDivider(vertical: Boolean) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = if (vertical) {
            Modifier.size(width = 1.dp, height = 22.dp)
        } else {
            Modifier.size(width = 24.dp, height = 1.dp)
        }.background(colors.outlineHairline),
    )
}

@Composable
private fun FormatChip(
    label: String,
    selected: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .height(34.dp)
            .then(if (compact) Modifier.widthIn(min = 38.dp) else Modifier)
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
            .padding(horizontal = if (compact) 4.dp else 10.dp),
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
