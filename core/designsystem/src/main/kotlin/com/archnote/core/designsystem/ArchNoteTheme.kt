package com.archnote.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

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
    content: @Composable () -> Unit,
) {
    val archColors = if (darkTheme) DarkArchNoteColors else LightArchNoteColors
    val m3Scheme = if (darkTheme) {
        darkColorScheme(
            primary = archColors.primary,
            onPrimary = archColors.onPrimary,
            primaryContainer = archColors.primaryContainer,
            onPrimaryContainer = archColors.onPrimaryContainer,
            background = archColors.desk,
            onBackground = archColors.onSurface,
            surface = archColors.surface,
            onSurface = archColors.onSurface,
            surfaceVariant = archColors.surface,
            onSurfaceVariant = archColors.onSurfaceVariant,
            outline = archColors.outlineHairline,
            error = archColors.destructive,
        )
    } else {
        lightColorScheme(
            primary = archColors.primary,
            onPrimary = archColors.onPrimary,
            primaryContainer = archColors.primaryContainer,
            onPrimaryContainer = archColors.onPrimaryContainer,
            background = archColors.desk,
            onBackground = archColors.onSurface,
            surface = archColors.surface,
            onSurface = archColors.onSurface,
            surfaceVariant = archColors.surface,
            onSurfaceVariant = archColors.onSurfaceVariant,
            outline = archColors.outlineHairline,
            error = archColors.destructive,
        )
    }

    CompositionLocalProvider(LocalArchNoteColors provides archColors) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = ArchNoteTypography,
            content = content,
        )
    }
}
