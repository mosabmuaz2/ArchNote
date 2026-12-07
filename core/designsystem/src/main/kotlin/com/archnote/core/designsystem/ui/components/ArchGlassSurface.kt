package com.archnote.core.designsystem.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteColors
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig

/**
 * Resolved 2026 Liquid Glass styling tokens for Light and Dark tablet chrome.
 * Pure immutable data class verified in JVM unit tests for WCAG legibility and specular rim fidelity.
 */
@Immutable
data class ArchGlassStyleTokens(
    val isDarkChrome: Boolean,
    val baseFill: Color,
    val topFrostTint: Color,
    val bottomFrostTint: Color,
    val rimStart: Color,
    val rimMid: Color,
    val rimEnd: Color,
    val topInnerSheen: Color,
    val topHairlineHighlight: Color,
    val ambientShadow: Color,
    val spotShadow: Color,
    val onGlassPrimary: Color,
    val onGlassSecondary: Color,
    val backdropBlurRadiusDp: Float,
)

object ArchGlassTokens {
    // Specular rim stops — Dark Mode: White @ 24% -> White @ 4% -> White @ 12%
    val DARK_RIM_START = Color(0x3DFFFFFF)
    val DARK_RIM_MID = Color(0x0AFFFFFF)
    val DARK_RIM_END = Color(0x1FFFFFFF)

    // Specular rim stops — Light Mode: White @ 80% -> Slate @ 10% -> White @ 45%
    val LIGHT_RIM_START = Color(0xCCFFFFFF)
    val LIGHT_RIM_MID = Color(0x1A475569)
    val LIGHT_RIM_END = Color(0x73FFFFFF)

    fun resolve(
        colors: ArchNoteColors,
        reducedMotion: Boolean = false,
        enableBackdropBlur: Boolean = false,
    ): ArchGlassStyleTokens = if (colors.isDarkChrome) {
        ArchGlassStyleTokens(
            isDarkChrome = true,
            baseFill = if (reducedMotion) Color(0xF71E2128) else Color(0xE61A1E26),
            topFrostTint = if (reducedMotion) Color.Transparent else Color(0x18FFFFFF),
            bottomFrostTint = if (reducedMotion) Color.Transparent else Color(0x14080A0F),
            rimStart = DARK_RIM_START,
            rimMid = DARK_RIM_MID,
            rimEnd = DARK_RIM_END,
            topInnerSheen = if (reducedMotion) Color.Transparent else Color(0x1CFFFFFF),
            topHairlineHighlight = Color(0x30FFFFFF),
            ambientShadow = Color(0x52000000),
            spotShadow = Color(0x6B000000),
            onGlassPrimary = colors.onSurface,
            onGlassSecondary = colors.onSurfaceVariant,
            backdropBlurRadiusDp = if (!reducedMotion && enableBackdropBlur) 18f else 0f,
        )
    } else {
        ArchGlassStyleTokens(
            isDarkChrome = false,
            baseFill = if (reducedMotion) Color(0xFAFFFFFF) else Color(0xE3FAFBFE),
            topFrostTint = if (reducedMotion) Color.Transparent else Color(0x47FFFFFF),
            bottomFrostTint = if (reducedMotion) Color.Transparent else Color(0x0D1E293B),
            rimStart = LIGHT_RIM_START,
            rimMid = LIGHT_RIM_MID,
            rimEnd = LIGHT_RIM_END,
            topInnerSheen = if (reducedMotion) Color.Transparent else Color(0x59FFFFFF),
            topHairlineHighlight = Color(0xDBFFFFFF),
            ambientShadow = Color(0x1A0F172A),
            spotShadow = Color(0x2B0F172A),
            onGlassPrimary = colors.onSurface,
            onGlassSecondary = colors.onSurfaceVariant,
            backdropBlurRadiusDp = if (!reducedMotion && enableBackdropBlur) 18f else 0f,
        )
    }
}

/**
 * 2026 Liquid Glass Surface tailored for Android 12–17 tablets (Light & Dark modes).
 *
 * Multi-layered recipe:
 * 1. **Translucent Frosted Backdrop**: GPU-accelerated multi-stop translucent glass scrim when
 *    overlaying live `SurfaceView` / `Canvas` (NEVER blurs `InProgressStrokesView` or causes
 *    per-stroke canvas invalidations). Optional [enableBackdropBlur] applies `Modifier.blur`
 *    strictly to an underlying chrome tint layer on static non-canvas surfaces (API 31+).
 * 2. **Specular Glass Edge Rim**: Diagonal top-left → bottom-right `1.dp` `Brush.linearGradient`
 *    rim (`White @ 24% → White @ 4% → White @ 12%` in Dark; `White @ 80% → Slate @ 10%` in Light)
 *    paired with a delicate top inner gloss sheen.
 * 3. **Ambient Depth Shadow**: Wide diffused theme-tuned shadow for floating depth separation.
 */
@Composable
fun ArchGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
    elevation: Dp = 12.dp,
    surfaceColor: Color? = null,
    consumePointers: Boolean = true,
    enableBackdropBlur: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val motionConfig = LocalArchMotionConfig.current
    val tokens = remember(colors, motionConfig.isReducedMotion, enableBackdropBlur) {
        ArchGlassTokens.resolve(
            colors = colors,
            reducedMotion = motionConfig.isReducedMotion,
            enableBackdropBlur = enableBackdropBlur,
        )
    }

    val resolvedFill = remember(surfaceColor, tokens.baseFill, motionConfig.isReducedMotion) {
        if (surfaceColor == null) {
            tokens.baseFill
        } else if (motionConfig.isReducedMotion) {
            surfaceColor
        } else {
            // Preserve caller's hue while maintaining crisp Liquid Glass translucency (86%-92%)
            surfaceColor.copy(alpha = surfaceColor.alpha.coerceAtMost(0.91f).coerceAtLeast(0.82f))
        }
    }

    val frostedScrimBrush = remember(tokens.topFrostTint, tokens.bottomFrostTint) {
        Brush.verticalGradient(
            colors = listOf(
                tokens.topFrostTint,
                Color.Transparent,
                tokens.bottomFrostTint,
            ),
        )
    }

    val specularRimBrush = remember(tokens.rimStart, tokens.rimMid, tokens.rimEnd) {
        Brush.linearGradient(
            colors = listOf(tokens.rimStart, tokens.rimMid, tokens.rimEnd),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    }

    val pointerGuard = if (consumePointers) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    // Block non-sibling pointer fallthrough to underlying canvas without consuming
                    // Main-pass events needed by child clickable/slider/scroll nodes.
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
                ambientColor = tokens.ambientShadow,
                spotColor = tokens.spotShadow,
                clip = false,
            )
            .clip(shape)
            .background(resolvedFill)
            .background(frostedScrimBrush)
            .border(width = 1.dp, brush = specularRimBrush, shape = shape)
            .then(pointerGuard)
            .drawWithContent {
                // Faint top inner gloss sheen behind content for precision-cut glass feel
                if (tokens.topInnerSheen.alpha > 0f && size.height > 2f) {
                    val sheenHeight = (size.height * 0.34f).coerceAtMost(20.dp.toPx())
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(tokens.topInnerSheen, Color.Transparent),
                            startY = 0f,
                            endY = sheenHeight,
                        ),
                        size = Size(size.width, sheenHeight),
                    )
                }
                drawContent()
                // Crisp 1 px specular top edge catch-light
                drawLine(
                    color = tokens.topHairlineHighlight,
                    start = Offset(1f, 1f),
                    end = Offset((size.width - 1f).coerceAtLeast(1f), 1f),
                    strokeWidth = 1f,
                )
            },
    ) {
        // Optional subtle API 31+ frosted chrome blur underlay (strictly for static non-canvas chrome)
        if (tokens.backdropBlurRadiusDp > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(tokens.backdropBlurRadiusDp.dp)
                    .background(tokens.topFrostTint.copy(alpha = tokens.topFrostTint.alpha * 0.5f)),
            )
        }
        content()
    }
}
