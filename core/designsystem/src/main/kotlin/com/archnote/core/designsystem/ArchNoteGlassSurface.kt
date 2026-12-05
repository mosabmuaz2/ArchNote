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
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val ambient = Color(0x14000000) // Black @ 8%
    val spot = Color(0x1F000000)    // Black @ 12%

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
            .background(colors.surfaceGlass)
            .border(width = 1.dp, color = colors.outlineHairline, shape = shape)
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
