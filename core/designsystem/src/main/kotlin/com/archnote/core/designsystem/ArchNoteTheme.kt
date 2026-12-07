package com.archnote.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.archnote.core.designsystem.ui.motion.ArchMotionConfig
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig
import com.archnote.core.model.MotionAppearanceMode

/**
 * Refined M3 type scale for chrome (DESIGN_SYSTEM §5.2).
 */
val ArchNoteTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    ),
)

@Composable
fun ArchNoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    motionAppearanceMode: MotionAppearanceMode = MotionAppearanceMode.FULL,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val archColors = if (darkTheme) DarkArchNoteColors else LightArchNoteColors
    val motionConfig = remember(motionAppearanceMode, hapticsEnabled) {
        ArchMotionConfig(mode = motionAppearanceMode, hapticsEnabled = hapticsEnabled)
    }
    val m3Scheme = if (darkTheme) {
        darkColorScheme(
            primary = archColors.primary,
            onPrimary = archColors.onPrimary,
            primaryContainer = archColors.primaryContainer,
            onPrimaryContainer = archColors.onPrimaryContainer,
            secondary = archColors.accentTeal,
            background = archColors.desk,
            onBackground = archColors.onSurface,
            surface = archColors.surface,
            onSurface = archColors.onSurface,
            surfaceVariant = archColors.surfaceElevated,
            onSurfaceVariant = archColors.onSurfaceVariant,
            outline = archColors.outlineHairline,
            outlineVariant = archColors.outlineHairline,
            error = archColors.destructive,
        )
    } else {
        lightColorScheme(
            primary = archColors.primary,
            onPrimary = archColors.onPrimary,
            primaryContainer = archColors.primaryContainer,
            onPrimaryContainer = archColors.onPrimaryContainer,
            secondary = archColors.accentTeal,
            background = archColors.desk,
            onBackground = archColors.onSurface,
            surface = archColors.surface,
            onSurface = archColors.onSurface,
            surfaceVariant = archColors.surfaceElevated,
            onSurfaceVariant = archColors.onSurfaceVariant,
            outline = archColors.outlineHairline,
            outlineVariant = archColors.outlineHairline,
            error = archColors.destructive,
        )
    }

    // Force LTR layout while UI strings are English so numeric/unit badges ("0.60 mm", "2 / 6"),
    // Left/Right dock controls, and top-bar icons are never mirrored on RTL system locales.
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalArchNoteColors provides archColors,
        LocalArchMotionConfig provides motionConfig,
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = ArchNoteTypography,
            content = content,
        )
    }
}
