package com.archnote.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Frosted acrylic floating chrome surface (DESIGN_SYSTEM §4.4, §4.6, Law P-3).
 * Uses translucency + 1px outlineHairline + 1px inner top highlight + soft elevation shadow.
 * NEVER uses live RenderEffect/backdrop blur over the canvas.
 */
@Composable
fun ArchNoteGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
    elevation: Dp = 12.dp,
    surfaceColor: Color = LocalArchNoteColors.current.surfaceGlass,
    consumePointers: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val ambient = if (colors.isDarkChrome) Color(0x40000000) else Color(0x12000000)
    val spot = if (colors.isDarkChrome) Color(0x52000000) else Color(0x1C000000)

    val pointerGuard = if (consumePointers) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    // Register a non-sibling-sharing pointer input node on Final pass so events
                    // inside chrome surfaces never fall through to sibling canvas layers, while
                    // never consuming Main-pass events needed by child clickable/slider/scroll nodes.
                    awaitPointerEvent(PointerEventPass.Final)
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = ambient,
                spotColor = spot,
                clip = false,
            )
            .clip(shape)
            .background(surfaceColor)
            .border(width = 1.dp, color = colors.outlineHairline, shape = shape)
            .then(pointerGuard)
            .drawWithContent {
                drawContent()
                // 1 px inner top highlight (surfaceGlassEdge)
                drawLine(
                    color = colors.surfaceGlassEdge,
                    start = Offset(0f, 1f),
                    end = Offset(size.width, 1f),
                    strokeWidth = 1f,
                )
            },
        content = content,
    )
}
