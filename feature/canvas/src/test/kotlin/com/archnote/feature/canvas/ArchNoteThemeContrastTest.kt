package com.archnote.feature.canvas

import androidx.compose.ui.graphics.Color
import com.archnote.core.designsystem.ArchNoteColors
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.DarkArchNoteColors
import com.archnote.core.designsystem.LightArchNoteColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Lightweight Phase 6C theme palette & WCAG contrast sanity verification.
 */
class ArchNoteThemeContrastTest {

    private fun linearChannel(c: Float): Double =
        if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearChannel(color.red) +
            0.7152 * linearChannel(color.green) +
            0.0722 * linearChannel(color.blue)

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun assertPaletteContrast(name: String, palette: ArchNoteColors) {
        val textOnDesk = contrastRatio(palette.onSurface, palette.desk)
        val textOnSurface = contrastRatio(palette.onSurface, palette.surface)
        val textOnRecessed = contrastRatio(palette.onSurface, palette.surfaceRecessed)
        val secondaryOnSurface = contrastRatio(palette.onSurfaceVariant, palette.surface)
        val containerPair = contrastRatio(palette.onPrimaryContainer, palette.primaryContainer)
        val accentOnDesk = contrastRatio(palette.primary, palette.desk)

        assertTrue("$name onSurface/desk contrast ($textOnDesk) must be >= 10.0", textOnDesk >= 10.0)
        assertTrue("$name onSurface/surface contrast ($textOnSurface) must be >= 10.0", textOnSurface >= 10.0)
        assertTrue("$name onSurface/recessed contrast ($textOnRecessed) must be >= 9.0", textOnRecessed >= 9.0)
        assertTrue("$name onSurfaceVariant/surface contrast ($secondaryOnSurface) must be >= 4.5", secondaryOnSurface >= 4.5)
        assertTrue("$name onPrimaryContainer/primaryContainer contrast ($containerPair) must be >= 7.0", containerPair >= 7.0)
        assertTrue("$name primary/desk contrast ($accentOnDesk) must be >= 4.5", accentOnDesk >= 4.5)
    }

    @Test
    fun `dark theme tokens match Phase 6C slate charcoal spec and pass WCAG AA`() {
        assertTrue(DarkArchNoteColors.isDarkChrome)
        assertEquals(Color(0xFF14161B), DarkArchNoteColors.desk)
        assertEquals(Color(0xFF1E2128), DarkArchNoteColors.surface)
        assertEquals(Color(0xFF2C313C), DarkArchNoteColors.outlineHairline)
        assertEquals(Color(0xFFF2F4F8), DarkArchNoteColors.onSurface)
        assertEquals(Color(0xFF9AA3B2), DarkArchNoteColors.onSurfaceVariant)
        assertEquals(Color(0xFF3B82F6), DarkArchNoteColors.primary)
        assertEquals(Color(0xFF14B8A6), DarkArchNoteColors.accentTeal)
        assertPaletteContrast("Dark", DarkArchNoteColors)
    }

    @Test
    fun `light theme tokens match Phase 6C architectural off-white spec and pass WCAG AA`() {
        assertFalse(LightArchNoteColors.isDarkChrome)
        assertEquals(Color(0xFFF5F6F8), LightArchNoteColors.desk)
        assertEquals(Color(0xFFFFFFFF), LightArchNoteColors.surface)
        assertEquals(Color(0xFFE2E6ED), LightArchNoteColors.outlineHairline)
        assertEquals(Color(0xFF181C24), LightArchNoteColors.onSurface)
        assertPaletteContrast("Light", LightArchNoteColors)
    }

    @Test
    fun `new Phase 6C navigation and header icons build with 24dp viewport`() {
        val icons = listOf(
            ArchNoteIcons.Home,
            ArchNoteIcons.Documents,
            ArchNoteIcons.CheckCircle,
            ArchNoteIcons.Sort,
            ArchNoteIcons.Menu,
        )
        icons.forEach { icon ->
            assertEquals(24f, icon.viewportWidth, 0.01f)
            assertEquals(24f, icon.viewportHeight, 0.01f)
        }
    }
}
