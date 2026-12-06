package com.archnote.feature.canvas

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.math.MathSlotId
import com.archnote.core.math.NaturalMathDocument
import com.archnote.core.math.SlotPath
import com.archnote.core.model.NaturalMathNode

/**
 * Interactive Casio Natural-V.P.A.M.-inspired 2D textbook math display.
 * Every template slot is directly tappable (stylus & finger) with a live blinking cursor
 * and ZERO Android soft keyboard (IME) involvement.
 */
@Composable
fun NaturalMathDisplay(
    document: NaturalMathDocument,
    isFocused: Boolean,
    onFocusSlot: (SlotPath, Int?) -> Unit,
    modifier: Modifier = Modifier,
    baseFontSize: TextUnit = 19.sp,
    placeholder: String = "0",
) {
    val colors = LocalArchNoteColors.current
    val cursorTransition = rememberInfiniteTransition(label = "math_cursor")
    val cursorAlpha by cursorTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 540),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "math_cursor_alpha",
    )

    val scrollState = rememberScrollState()
    val noRipple = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = noRipple,
                indication = null,
                onClick = { onFocusSlot(SlotPath.ROOT, document.root.size) },
            )
            .horizontalScroll(scrollState)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (document.root.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isFocused) {
                    BlinkingCaret(
                        height = (baseFontSize.value * 1.18f).dp,
                        alpha = cursorAlpha,
                        color = colors.primary,
                    )
                }
                Text(
                    text = placeholder,
                    fontSize = baseFontSize,
                    fontFamily = FontFamily.Serif,
                    color = colors.onSurfaceVariant.copy(alpha = 0.42f),
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
        } else {
            MathSlotRow(
                nodes = document.root,
                slotPath = SlotPath.ROOT,
                activePath = if (isFocused) document.path else null,
                activeCursorIndex = document.cursorIndex,
                cursorAlpha = cursorAlpha,
                fontSize = baseFontSize,
                textColor = colors.onSurface,
                accentColor = colors.primary,
                slotBorderColor = colors.outlineHairline,
                onFocusSlot = onFocusSlot,
                isNestedSlot = false,
            )
        }
    }
}

@Composable
private fun MathSlotRow(
    nodes: List<NaturalMathNode>,
    slotPath: SlotPath,
    activePath: SlotPath?,
    activeCursorIndex: Int,
    cursorAlpha: Float,
    fontSize: TextUnit,
    textColor: Color,
    accentColor: Color,
    slotBorderColor: Color,
    onFocusSlot: (SlotPath, Int?) -> Unit,
    isNestedSlot: Boolean,
    placeholderHint: String? = null,
) {
    val isThisSlotActive = activePath == slotPath
    val shape = RoundedCornerShape(4.dp)
    val noRipple = remember { MutableInteractionSource() }

    val slotModifier = if (isNestedSlot) {
        Modifier
            .widthIn(min = 18.dp)
            .clip(shape)
            .background(
                when {
                    isThisSlotActive -> accentColor.copy(alpha = 0.14f)
                    nodes.isEmpty() -> slotBorderColor.copy(alpha = 0.14f)
                    else -> Color.Transparent
                },
            )
            .border(
                width = if (isThisSlotActive) 1.2.dp else if (nodes.isEmpty()) 0.9.dp else 0.dp,
                color = when {
                    isThisSlotActive -> accentColor
                    nodes.isEmpty() -> slotBorderColor.copy(alpha = 0.7f)
                    else -> Color.Transparent
                },
                shape = shape,
            )
            .clickable(
                interactionSource = noRipple,
                indication = null,
                onClick = { onFocusSlot(slotPath, nodes.size) },
            )
            .padding(horizontal = 3.dp, vertical = 1.dp)
    } else {
        Modifier
    }

    Row(
        modifier = slotModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (nodes.isEmpty()) {
            if (isThisSlotActive) {
                BlinkingCaret(
                    height = (fontSize.value * 1.12f).dp,
                    alpha = cursorAlpha,
                    color = accentColor,
                )
            } else {
                Text(
                    text = placeholderHint ?: "□",
                    fontSize = (fontSize.value * 0.82f).sp,
                    color = textColor.copy(alpha = 0.35f),
                )
            }
        } else {
            for (idx in nodes.indices) {
                if (isThisSlotActive && activeCursorIndex == idx) {
                    BlinkingCaret(
                        height = (fontSize.value * 1.15f).dp,
                        alpha = cursorAlpha,
                        color = accentColor,
                    )
                }
                val node = nodes[idx]
                MathNodeView(
                    node = node,
                    nodeIndex = idx,
                    parentPath = slotPath,
                    activePath = activePath,
                    activeCursorIndex = activeCursorIndex,
                    cursorAlpha = cursorAlpha,
                    fontSize = fontSize,
                    textColor = textColor,
                    accentColor = accentColor,
                    slotBorderColor = slotBorderColor,
                    onFocusSlot = onFocusSlot,
                )
            }
            if (isThisSlotActive && activeCursorIndex >= nodes.size) {
                BlinkingCaret(
                    height = (fontSize.value * 1.15f).dp,
                    alpha = cursorAlpha,
                    color = accentColor,
                )
            }
        }
    }
}

@Composable
private fun MathNodeView(
    node: NaturalMathNode,
    nodeIndex: Int,
    parentPath: SlotPath,
    activePath: SlotPath?,
    activeCursorIndex: Int,
    cursorAlpha: Float,
    fontSize: TextUnit,
    textColor: Color,
    accentColor: Color,
    slotBorderColor: Color,
    onFocusSlot: (SlotPath, Int?) -> Unit,
) {
    val subSize = (fontSize.value * 0.78f).coerceAtLeast(11f).sp
    val tinySize = (fontSize.value * 0.64f).coerceAtLeast(10f).sp

    when (node) {
        is NaturalMathNode.Token -> {
            val noRipple = remember { MutableInteractionSource() }
            Text(
                text = node.text,
                fontSize = fontSize,
                fontFamily = FontFamily.Serif,
                fontWeight = if (node.text in setOf("+", "−", "×", "÷")) FontWeight.Normal else FontWeight.Medium,
                color = textColor,
                modifier = Modifier
                    .clickable(
                        interactionSource = noRipple,
                        indication = null,
                        onClick = { onFocusSlot(parentPath, nodeIndex + 1) },
                    )
                    .padding(horizontal = if (node.text in setOf("+", "−", "×", "÷")) 2.dp else 0.dp),
            )
        }

        is NaturalMathNode.Fraction -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .padding(horizontal = 3.dp),
            ) {
                MathSlotRow(
                    nodes = node.numerator,
                    slotPath = parentPath.child(nodeIndex, MathSlotId.NUMERATOR),
                    activePath = activePath,
                    activeCursorIndex = activeCursorIndex,
                    cursorAlpha = cursorAlpha,
                    fontSize = subSize,
                    textColor = textColor,
                    accentColor = accentColor,
                    slotBorderColor = slotBorderColor,
                    onFocusSlot = onFocusSlot,
                    isNestedSlot = true,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .height(1.5.dp)
                        .background(textColor),
                )
                MathSlotRow(
                    nodes = node.denominator,
                    slotPath = parentPath.child(nodeIndex, MathSlotId.DENOMINATOR),
                    activePath = activePath,
                    activeCursorIndex = activeCursorIndex,
                    cursorAlpha = cursorAlpha,
                    fontSize = subSize,
                    textColor = textColor,
                    accentColor = accentColor,
                    slotBorderColor = slotBorderColor,
                    onFocusSlot = onFocusSlot,
                    isNestedSlot = true,
                )
            }
        }

        is NaturalMathNode.Sqrt -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 2.dp),
            ) {
                RadicalHook(color = textColor, modifier = Modifier.width(12.dp).fillMaxHeight())
                Box(
                    modifier = Modifier
                        .drawBehind {
                            drawLine(
                                color = textColor,
                                start = Offset(0f, 1.5f),
                                end = Offset(size.width, 1.5f),
                                strokeWidth = 1.6.dp.toPx(),
                            )
                        }
                        .padding(top = 3.dp, start = 2.dp, end = 2.dp),
                ) {
                    MathSlotRow(
                        nodes = node.radicand,
                        slotPath = parentPath.child(nodeIndex, MathSlotId.RADICAND),
                        activePath = activePath,
                        activeCursorIndex = activeCursorIndex,
                        cursorAlpha = cursorAlpha,
                        fontSize = fontSize,
                        textColor = textColor,
                        accentColor = accentColor,
                        slotBorderColor = slotBorderColor,
                        onFocusSlot = onFocusSlot,
                        isNestedSlot = true,
                    )
                }
            }
        }

        is NaturalMathNode.NthRoot -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Top)
                        .padding(end = 1.dp),
                ) {
                    MathSlotRow(
                        nodes = node.index,
                        slotPath = parentPath.child(nodeIndex, MathSlotId.ROOT_INDEX),
                        activePath = activePath,
                        activeCursorIndex = activeCursorIndex,
                        cursorAlpha = cursorAlpha,
                        fontSize = tinySize,
                        textColor = textColor,
                        accentColor = accentColor,
                        slotBorderColor = slotBorderColor,
                        onFocusSlot = onFocusSlot,
                        isNestedSlot = true,
                    )
                }
                RadicalHook(color = textColor, modifier = Modifier.width(11.dp).fillMaxHeight())
                Box(
                    modifier = Modifier
                        .drawBehind {
                            drawLine(
                                color = textColor,
                                start = Offset(0f, 1.5f),
                                end = Offset(size.width, 1.5f),
                                strokeWidth = 1.6.dp.toPx(),
                            )
                        }
                        .padding(top = 3.dp, start = 2.dp, end = 2.dp),
                ) {
                    MathSlotRow(
                        nodes = node.radicand,
                        slotPath = parentPath.child(nodeIndex, MathSlotId.RADICAND),
                        activePath = activePath,
                        activeCursorIndex = activeCursorIndex,
                        cursorAlpha = cursorAlpha,
                        fontSize = fontSize,
                        textColor = textColor,
                        accentColor = accentColor,
                        slotBorderColor = slotBorderColor,
                        onFocusSlot = onFocusSlot,
                        isNestedSlot = true,
                    )
                }
            }
        }

        is NaturalMathNode.Power -> {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 1.dp)) {
                Box(modifier = Modifier.padding(top = 6.dp)) {
                    MathSlotRow(
                        nodes = node.base,
                        slotPath = parentPath.child(nodeIndex, MathSlotId.BASE),
                        activePath = activePath,
                        activeCursorIndex = activeCursorIndex,
                        cursorAlpha = cursorAlpha,
                        fontSize = fontSize,
                        textColor = textColor,
                        accentColor = accentColor,
                        slotBorderColor = slotBorderColor,
                        onFocusSlot = onFocusSlot,
                        isNestedSlot = true,
                    )
                }
                Box(modifier = Modifier.padding(bottom = 8.dp)) {
                    MathSlotRow(
                        nodes = node.exponent,
                        slotPath = parentPath.child(nodeIndex, MathSlotId.EXPONENT),
                        activePath = activePath,
                        activeCursorIndex = activeCursorIndex,
                        cursorAlpha = cursorAlpha,
                        fontSize = tinySize,
                        textColor = textColor,
                        accentColor = accentColor,
                        slotBorderColor = slotBorderColor,
                        onFocusSlot = onFocusSlot,
                        isNestedSlot = true,
                    )
                }
            }
        }

        is NaturalMathNode.Abs -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(1.6.dp)
                        .fillMaxHeight()
                        .background(textColor),
                )
                Spacer(Modifier.width(2.dp))
                MathSlotRow(
                    nodes = node.inner,
                    slotPath = parentPath.child(nodeIndex, MathSlotId.ABS_INNER),
                    activePath = activePath,
                    activeCursorIndex = activeCursorIndex,
                    cursorAlpha = cursorAlpha,
                    fontSize = fontSize,
                    textColor = textColor,
                    accentColor = accentColor,
                    slotBorderColor = slotBorderColor,
                    onFocusSlot = onFocusSlot,
                    isNestedSlot = true,
                )
                Spacer(Modifier.width(2.dp))
                Box(
                    modifier = Modifier
                        .width(1.6.dp)
                        .fillMaxHeight()
                        .background(textColor),
                )
            }
        }

        is NaturalMathNode.Derivative -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(IntrinsicSize.Max),
                ) {
                    Text("d", fontSize = tinySize, fontFamily = FontFamily.Serif, color = textColor)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.2.dp)
                            .background(textColor),
                    )
                    Text("dx", fontSize = tinySize, fontFamily = FontFamily.Serif, color = textColor)
                }
                Text("(", fontSize = fontSize, fontFamily = FontFamily.Serif, color = textColor)
                MathSlotRow(
                    nodes = node.expression,
                    slotPath = parentPath.child(nodeIndex, MathSlotId.DERIV_EXPR),
                    activePath = activePath,
                    activeCursorIndex = activeCursorIndex,
                    cursorAlpha = cursorAlpha,
                    fontSize = fontSize,
                    textColor = textColor,
                    accentColor = accentColor,
                    slotBorderColor = slotBorderColor,
                    onFocusSlot = onFocusSlot,
                    isNestedSlot = true,
                )
                Text(")", fontSize = fontSize, fontFamily = FontFamily.Serif, color = textColor)
                Spacer(Modifier.width(3.dp))
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(1.2.dp)
                            .height(22.dp)
                            .background(textColor.copy(alpha = 0.7f)),
                    )
                    Text(
                        text = "x=",
                        fontSize = tinySize,
                        fontFamily = FontFamily.Serif,
                        color = textColor.copy(alpha = 0.78f),
                        modifier = Modifier.padding(start = 2.dp),
                    )
                    MathSlotRow(
                        nodes = node.evalAt,
                        slotPath = parentPath.child(nodeIndex, MathSlotId.DERIV_EVAL_AT),
                        activePath = activePath,
                        activeCursorIndex = activeCursorIndex,
                        cursorAlpha = cursorAlpha,
                        fontSize = tinySize,
                        textColor = textColor,
                        accentColor = accentColor,
                        slotBorderColor = slotBorderColor,
                        onFocusSlot = onFocusSlot,
                        isNestedSlot = true,
                        placeholderHint = "·",
                    )
                }
            }
        }

        is NaturalMathNode.Integral -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp),
            ) {
                Text(
                    text = "∫",
                    fontSize = (fontSize.value * 1.48f).sp,
                    fontFamily = FontFamily.Serif,
                    color = textColor,
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(end = 3.dp),
                ) {
                    MathSlotRow(
                        nodes = node.upper,
                        slotPath = parentPath.child(nodeIndex, MathSlotId.INTEG_UPPER),
                        activePath = activePath,
                        activeCursorIndex = activeCursorIndex,
                        cursorAlpha = cursorAlpha,
                        fontSize = tinySize,
                        textColor = textColor,
                        accentColor = accentColor,
                        slotBorderColor = slotBorderColor,
                        onFocusSlot = onFocusSlot,
                        isNestedSlot = true,
                        placeholderHint = "·",
                    )
                    MathSlotRow(
                        nodes = node.lower,
                        slotPath = parentPath.child(nodeIndex, MathSlotId.INTEG_LOWER),
                        activePath = activePath,
                        activeCursorIndex = activeCursorIndex,
                        cursorAlpha = cursorAlpha,
                        fontSize = tinySize,
                        textColor = textColor,
                        accentColor = accentColor,
                        slotBorderColor = slotBorderColor,
                        onFocusSlot = onFocusSlot,
                        isNestedSlot = true,
                        placeholderHint = "·",
                    )
                }
                Text("(", fontSize = fontSize, fontFamily = FontFamily.Serif, color = textColor)
                MathSlotRow(
                    nodes = node.integrand,
                    slotPath = parentPath.child(nodeIndex, MathSlotId.INTEG_BODY),
                    activePath = activePath,
                    activeCursorIndex = activeCursorIndex,
                    cursorAlpha = cursorAlpha,
                    fontSize = fontSize,
                    textColor = textColor,
                    accentColor = accentColor,
                    slotBorderColor = slotBorderColor,
                    onFocusSlot = onFocusSlot,
                    isNestedSlot = true,
                )
                Text(") dx", fontSize = fontSize, fontFamily = FontFamily.Serif, color = textColor)
            }
        }
    }
}

@Composable
private fun RadicalHook(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(0f, h * 0.56f)
            lineTo(w * 0.28f, h * 0.56f)
            lineTo(w * 0.52f, h * 0.94f)
            lineTo(w, 1.5f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
private fun BlinkingCaret(
    height: Dp,
    alpha: Float,
    color: Color,
) {
    Box(
        modifier = Modifier
            .padding(horizontal = 0.5.dp)
            .width(2.dp)
            .height(height.coerceIn(14.dp, 28.dp))
            .alpha(alpha)
            .background(color, RoundedCornerShape(1.dp)),
    )
}
