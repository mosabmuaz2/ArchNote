package com.archnote.core.designsystem

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ui.components.ArchGlassSurface

/**
 * Frosted Liquid Glass floating chrome surface (2026 Liquid Glass System).
 * Delegates directly to [ArchGlassSurface] so all Editor, Library, and Dialog chrome shares
 * the unified specular edge rim, inner gloss sheen, diffused depth shadow, and pointer guard.
 * NEVER uses live RenderEffect/backdrop blur over the active `InProgressStrokesView` canvas.
 */
@Composable
fun ArchNoteGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
    elevation: Dp = 12.dp,
    surfaceColor: Color = LocalArchNoteColors.current.surfaceGlass,
    consumePointers: Boolean = true,
    enableBackdropBlur: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    ArchGlassSurface(
        modifier = modifier,
        shape = shape,
        elevation = elevation,
        surfaceColor = surfaceColor,
        consumePointers = consumePointers,
        enableBackdropBlur = enableBackdropBlur,
        content = content,
    )
}
