package com.archnote.feature.canvas

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.ui.motion.ArchMotion
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig
import com.archnote.core.designsystem.ui.motion.tactilePress
import com.archnote.core.math.ClassWizKey
import com.archnote.core.math.ShiftState
import com.archnote.core.model.MathAngleMode

private enum class KeyVisualRole {
    CONTROL,
    SHIFT_ACTIVE,
    SCIENTIFIC,
    SCIENTIFIC_SHIFTED,
    NUMPAD_DIGIT,
    NUMPAD_OP,
    DANGER_SOFT,
    EQUALS_PRIMARY,
}

/**
 * Built-in zero-IME Casio fx-991DEX ClassWiz-inspired 3-zone custom math keypad.
 *
 * - Dynamic single `SHIFT` toggle: tapping `SHIFT` highlights it and swaps live scientific key
 *   labels in place (single tap = auto-unshift; double tap = latched).
 * - All keys are generous stylus & finger targets (`>= 40.dp` height) with tactile press ripples.
 */
@Composable
fun ClassWizKeypad(
    shiftState: ShiftState,
    angleMode: MathAngleMode,
    showExact: Boolean,
    showHistory: Boolean,
    onKey: (ClassWizKey) -> Unit,
    compactNumpadOnly: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val shifted = shiftState != ShiftState.OFF
    val sciRole = if (shifted) KeyVisualRole.SCIENTIFIC_SHIFTED else KeyVisualRole.SCIENTIFIC

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (compactNumpadOnly) {
            // Spacious uncluttered numpad for CONV mode (0–9, ., (−), ×10ˣ, DEL, AC)
            ConvNumpadRow(
                keys = listOf(
                    Triple("7", ClassWizKey.D7, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("8", ClassWizKey.D8, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("9", ClassWizKey.D9, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("DEL", ClassWizKey.DEL, KeyVisualRole.DANGER_SOFT) to 1f,
                ),
                onKey = onKey,
            )
            ConvNumpadRow(
                keys = listOf(
                    Triple("4", ClassWizKey.D4, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("5", ClassWizKey.D5, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("6", ClassWizKey.D6, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("AC", ClassWizKey.AC, KeyVisualRole.DANGER_SOFT) to 1f,
                ),
                onKey = onKey,
            )
            ConvNumpadRow(
                keys = listOf(
                    Triple("1", ClassWizKey.D1, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("2", ClassWizKey.D2, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("3", ClassWizKey.D3, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("(−)", ClassWizKey.NEG, KeyVisualRole.NUMPAD_OP) to 1f,
                ),
                onKey = onKey,
            )
            ConvNumpadRow(
                keys = listOf(
                    Triple("0", ClassWizKey.D0, KeyVisualRole.NUMPAD_DIGIT) to 2f,
                    Triple(".", ClassWizKey.DOT, KeyVisualRole.NUMPAD_DIGIT) to 1f,
                    Triple("×10ˣ", ClassWizKey.EXP10X, KeyVisualRole.NUMPAD_OP) to 1f,
                ),
                onKey = onKey,
            )
            return
        }

        // Zone 1: Control Row (clean vector arrows, single S⇔D kept in Action Strip only)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KeypadButton(
                label = "SHIFT",
                trailingIcon = if (shiftState == ShiftState.LATCHED) ArchNoteIcons.Lock else null,
                role = if (shifted) KeyVisualRole.SHIFT_ACTIVE else KeyVisualRole.CONTROL,
                height = 40.dp,
                fontSize = 11.sp,
                onClick = { onKey(ClassWizKey.SHIFT) },
                modifier = Modifier.weight(1.25f),
            )
            KeypadButton(
                label = angleMode.label,
                role = KeyVisualRole.CONTROL,
                height = 40.dp,
                fontSize = 11.sp,
                onClick = { onKey(ClassWizKey.DEG_RAD) },
                modifier = Modifier.weight(1.05f),
            )
            KeypadButton(
                label = "",
                icon = ArchNoteIcons.ChevronLeft,
                iconContentDescription = "Cursor left",
                role = KeyVisualRole.CONTROL,
                height = 40.dp,
                fontSize = 13.sp,
                onClick = { onKey(ClassWizKey.LEFT) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = "",
                icon = ArchNoteIcons.ChevronRight,
                iconContentDescription = "Cursor right",
                role = KeyVisualRole.CONTROL,
                height = 40.dp,
                fontSize = 13.sp,
                onClick = { onKey(ClassWizKey.RIGHT) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = "HIST",
                role = if (showHistory) KeyVisualRole.SHIFT_ACTIVE else KeyVisualRole.CONTROL,
                height = 40.dp,
                fontSize = 11.sp,
                onClick = { onKey(ClassWizKey.HIST) },
                modifier = Modifier.weight(1.05f),
            )
        }

        // Zone 2: 2-Row Compact Scientific & 2D Template Grid (live SHIFT label swap)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KeypadButton(
                label = "□/□",
                role = KeyVisualRole.SCIENTIFIC,
                height = 40.dp,
                fontSize = 12.sp,
                onClick = { onKey(ClassWizKey.FRAC) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = if (shifted) "ⁿ√□" else "√□",
                role = sciRole,
                height = 40.dp,
                fontSize = 12.sp,
                onClick = { onKey(ClassWizKey.SQRT) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = if (shifted) "x⁻¹" else "x²",
                role = sciRole,
                height = 40.dp,
                fontSize = 12.sp,
                onClick = { onKey(ClassWizKey.SQUARE) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = if (shifted) "|□|" else "x^□",
                role = sciRole,
                height = 40.dp,
                fontSize = 12.sp,
                onClick = { onKey(ClassWizKey.POWER) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = "∫",
                role = KeyVisualRole.SCIENTIFIC,
                height = 40.dp,
                fontSize = 15.sp,
                onClick = { onKey(ClassWizKey.INTEGRAL) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = "d/dx",
                role = KeyVisualRole.SCIENTIFIC,
                height = 40.dp,
                fontSize = 11.sp,
                onClick = { onKey(ClassWizKey.DERIVATIVE) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = if (shifted) "e" else "Ans",
                role = sciRole,
                height = 40.dp,
                fontSize = 11.sp,
                onClick = { onKey(ClassWizKey.ANS) },
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KeypadButton(
                label = if (shifted) "sin⁻¹" else "sin",
                role = sciRole,
                height = 40.dp,
                fontSize = if (shifted) 10.sp else 12.sp,
                onClick = { onKey(ClassWizKey.SIN) },
                modifier = Modifier.weight(1.1f),
            )
            KeypadButton(
                label = if (shifted) "cos⁻¹" else "cos",
                role = sciRole,
                height = 40.dp,
                fontSize = if (shifted) 10.sp else 12.sp,
                onClick = { onKey(ClassWizKey.COS) },
                modifier = Modifier.weight(1.1f),
            )
            KeypadButton(
                label = if (shifted) "tan⁻¹" else "tan",
                role = sciRole,
                height = 40.dp,
                fontSize = if (shifted) 10.sp else 12.sp,
                onClick = { onKey(ClassWizKey.TAN) },
                modifier = Modifier.weight(1.1f),
            )
            KeypadButton(
                label = if (shifted) "e^□" else "ln",
                role = sciRole,
                height = 40.dp,
                fontSize = 11.5.sp,
                onClick = { onKey(ClassWizKey.LN) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = if (shifted) "10^□" else "log",
                role = sciRole,
                height = 40.dp,
                fontSize = 11.sp,
                onClick = { onKey(ClassWizKey.LOG) },
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = if (shifted) "π" else "x",
                role = sciRole,
                height = 40.dp,
                fontSize = 13.sp,
                onClick = { onKey(ClassWizKey.VAR_X) },
                modifier = Modifier.weight(0.9f),
            )
            KeypadButton(
                label = "(",
                role = KeyVisualRole.SCIENTIFIC,
                height = 40.dp,
                fontSize = 13.sp,
                onClick = { onKey(ClassWizKey.LPAREN) },
                modifier = Modifier.weight(0.85f),
            )
            KeypadButton(
                label = if (shifted) "!" else ")",
                role = sciRole,
                height = 40.dp,
                fontSize = 13.sp,
                onClick = { onKey(ClassWizKey.RPAREN) },
                modifier = Modifier.weight(0.85f),
            )
        }

        // Zone 3: Classic Casio ClassWiz 4×5 Numpad (Large Fast Keys)
        NumpadRow(
            keys = listOf(
                Triple("7", ClassWizKey.D7, KeyVisualRole.NUMPAD_DIGIT),
                Triple("8", ClassWizKey.D8, KeyVisualRole.NUMPAD_DIGIT),
                Triple("9", ClassWizKey.D9, KeyVisualRole.NUMPAD_DIGIT),
                Triple("DEL", ClassWizKey.DEL, KeyVisualRole.DANGER_SOFT),
                Triple("AC", ClassWizKey.AC, KeyVisualRole.DANGER_SOFT),
            ),
            onKey = onKey,
        )
        NumpadRow(
            keys = listOf(
                Triple("4", ClassWizKey.D4, KeyVisualRole.NUMPAD_DIGIT),
                Triple("5", ClassWizKey.D5, KeyVisualRole.NUMPAD_DIGIT),
                Triple("6", ClassWizKey.D6, KeyVisualRole.NUMPAD_DIGIT),
                Triple("×", ClassWizKey.MUL, KeyVisualRole.NUMPAD_OP),
                Triple("÷", ClassWizKey.DIV, KeyVisualRole.NUMPAD_OP),
            ),
            onKey = onKey,
        )
        NumpadRow(
            keys = listOf(
                Triple("1", ClassWizKey.D1, KeyVisualRole.NUMPAD_DIGIT),
                Triple("2", ClassWizKey.D2, KeyVisualRole.NUMPAD_DIGIT),
                Triple("3", ClassWizKey.D3, KeyVisualRole.NUMPAD_DIGIT),
                Triple("+", ClassWizKey.ADD, KeyVisualRole.NUMPAD_OP),
                Triple("−", ClassWizKey.SUB, KeyVisualRole.NUMPAD_OP),
            ),
            onKey = onKey,
        )
        NumpadRow(
            keys = listOf(
                Triple("0", ClassWizKey.D0, KeyVisualRole.NUMPAD_DIGIT),
                Triple(".", ClassWizKey.DOT, KeyVisualRole.NUMPAD_DIGIT),
                Triple("×10ˣ", ClassWizKey.EXP10X, KeyVisualRole.NUMPAD_OP),
                Triple("(−)", ClassWizKey.NEG, KeyVisualRole.NUMPAD_OP),
                Triple("=", ClassWizKey.EQUALS, KeyVisualRole.EQUALS_PRIMARY),
            ),
            onKey = onKey,
        )
    }
}

@Composable
private fun ConvNumpadRow(
    keys: List<Pair<Triple<String, ClassWizKey, KeyVisualRole>, Float>>,
    onKey: (ClassWizKey) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        keys.forEach { (spec, weight) ->
            val (label, key, role) = spec
            KeypadButton(
                label = label,
                role = role,
                height = 46.dp,
                fontSize = when {
                    label.length >= 4 -> 13.sp
                    label == "DEL" || label == "AC" -> 13.sp
                    else -> 17.sp
                },
                onClick = { onKey(key) },
                modifier = Modifier.weight(weight),
            )
        }
    }
}

@Composable
private fun NumpadRow(
    keys: List<Triple<String, ClassWizKey, KeyVisualRole>>,
    onKey: (ClassWizKey) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        keys.forEach { (label, key, role) ->
            KeypadButton(
                label = label,
                role = role,
                height = 46.dp,
                fontSize = when {
                    label.length >= 4 -> 12.sp
                    label == "DEL" || label == "AC" -> 12.5.sp
                    label == "=" -> 19.sp
                    else -> 16.5.sp
                },
                onClick = { onKey(key) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun KeypadButton(
    label: String,
    role: KeyVisualRole,
    height: Dp,
    fontSize: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconContentDescription: String? = null,
    trailingIcon: ImageVector? = null,
) {
    val colors = LocalArchNoteColors.current
    val isNumpad = role == KeyVisualRole.NUMPAD_DIGIT ||
        role == KeyVisualRole.NUMPAD_OP ||
        role == KeyVisualRole.DANGER_SOFT ||
        role == KeyVisualRole.EQUALS_PRIMARY
    val shape = RoundedCornerShape(if (isNumpad) 11.dp else 10.dp)

    val shiftAccent = if (colors.isDarkChrome) Color(0xFFF59E0B) else Color(0xFFD97706)
    val shiftFg = if (colors.isDarkChrome) Color(0xFFFCD34D) else Color(0xFFB45309)
    val dangerBg = if (colors.isDarkChrome) Color(0xFFEF4444).copy(alpha = 0.16f) else Color(0xFFDC2626).copy(alpha = 0.10f)
    val dangerBorder = if (colors.isDarkChrome) Color(0xFFF87171).copy(alpha = 0.35f) else Color(0xFFDC2626).copy(alpha = 0.32f)
    val dangerFg = if (colors.isDarkChrome) Color(0xFFFCA5A5) else Color(0xFFB91C1C)

    val targetBg = when (role) {
        KeyVisualRole.CONTROL -> colors.surfaceRecessed
        KeyVisualRole.SHIFT_ACTIVE -> shiftAccent.copy(alpha = if (colors.isDarkChrome) 0.24f else 0.18f)
        KeyVisualRole.SCIENTIFIC -> colors.surfaceRecessed.copy(alpha = 0.86f)
        KeyVisualRole.SCIENTIFIC_SHIFTED -> shiftAccent.copy(alpha = if (colors.isDarkChrome) 0.15f else 0.12f)
        KeyVisualRole.NUMPAD_DIGIT -> colors.surfaceElevated
        KeyVisualRole.NUMPAD_OP -> colors.primaryContainer.copy(alpha = if (colors.isDarkChrome) 0.62f else 0.72f)
        KeyVisualRole.DANGER_SOFT -> dangerBg
        KeyVisualRole.EQUALS_PRIMARY -> colors.primary
    }

    val targetBorder = when (role) {
        KeyVisualRole.SHIFT_ACTIVE -> shiftAccent.copy(alpha = 0.85f)
        KeyVisualRole.SCIENTIFIC_SHIFTED -> shiftAccent.copy(alpha = 0.45f)
        KeyVisualRole.DANGER_SOFT -> dangerBorder
        KeyVisualRole.NUMPAD_OP -> colors.primary.copy(alpha = 0.25f)
        KeyVisualRole.EQUALS_PRIMARY -> colors.primary
        else -> colors.outlineHairline
    }

    val targetFg = when (role) {
        KeyVisualRole.SHIFT_ACTIVE -> shiftFg
        KeyVisualRole.SCIENTIFIC_SHIFTED -> shiftFg
        KeyVisualRole.DANGER_SOFT -> dangerFg
        KeyVisualRole.EQUALS_PRIMARY -> colors.onPrimary
        KeyVisualRole.NUMPAD_OP -> colors.onPrimaryContainer
        else -> colors.onSurface
    }

    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressGlowAlpha by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "keyPressGlow",
    )
    val glowColor = if (role == KeyVisualRole.EQUALS_PRIMARY) {
        Color.White.copy(alpha = 0.24f)
    } else if (colors.isDarkChrome) {
        Color.White.copy(alpha = 0.14f)
    } else {
        colors.primary.copy(alpha = 0.12f)
    }

    val bg by animateColorAsState(targetBg, animationSpec = tween(140), label = "keyBg")
    val border by animateColorAsState(targetBorder, animationSpec = tween(140), label = "keyBorder")
    val fg by animateColorAsState(targetFg, animationSpec = tween(140), label = "keyFg")

    Box(
        modifier = modifier
            .height(height)
            .tactilePress(scale = 0.93f, haptic = false)
            .clip(shape)
            .background(bg)
            .border(width = 1.dp, color = border, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (pressGlowAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = pressGlowAlpha }
                    .background(glowColor),
            )
        }
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = iconContentDescription,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
        } else if (trailingIcon != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = label,
                    fontSize = fontSize,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                )
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp),
                )
            }
        } else {
            Text(
                text = label,
                fontSize = fontSize,
                fontWeight = when (role) {
                    KeyVisualRole.NUMPAD_DIGIT, KeyVisualRole.EQUALS_PRIMARY -> FontWeight.Bold
                    KeyVisualRole.SHIFT_ACTIVE, KeyVisualRole.DANGER_SOFT -> FontWeight.SemiBold
                    else -> FontWeight.Medium
                },
                color = fg,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
