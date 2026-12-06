package com.archnote.core.sketch

import com.archnote.core.model.PaperType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random

/**
 * AC-1.12 verification: DisplayInkMath OKLCH Smart Dark Paper inversion.
 */
class DisplayInkMathTest {

    @Test
    fun nonDarkPapersReturnTrueColorUnchanged() {
        val inkBlack = 0xFF0E1014.toInt()
        assertThat(DisplayInkMath.mapArgb(inkBlack, PaperType.WARM_IVORY)).isEqualTo(inkBlack)
        assertThat(DisplayInkMath.mapArgb(inkBlack, PaperType.CLASSIC_CREAM)).isEqualTo(inkBlack)
        assertThat(DisplayInkMath.mapArgb(inkBlack, PaperType.PURE_WHITE)).isEqualTo(inkBlack)
    }

    @Test
    fun inkBlackMapsToSoftOffWhiteWithHighContrast() {
        val mapped = DisplayInkMath.mapArgb(0xFF0E1014.toInt(), PaperType.SMART_DARK)
        val contrast = DisplayInkMath.contrastRatio(mapped, DisplayInkMath.SMART_DARK_BACKGROUND_ARGB)
        // WCAG AAA is >= 7.0:1 (Deep Ink Black #0E1014 inverts cleanly to >= 9.0 contrast)
        assertThat(contrast).isAtLeast(9.0)
        // Alpha preserved
        assertThat((mapped ushr 24) and 0xFF).isEqualTo(0xFF)
    }

    @Test
    fun alphaChannelIsPreservedExactly() {
        val semiTransparentBlue = 0x732449A8
        val mapped = DisplayInkMath.mapArgb(semiTransparentBlue, PaperType.SMART_DARK)
        assertThat((mapped ushr 24) and 0xFF).isEqualTo(0x73)
    }

    @Test
    fun allStandardPaletteAnd1000RandomDarkColorsMeetWcagAAOnSmartDarkPaper() {
        val palette = listOf(
            0xFF1C1C1E.toInt(),
            0xFF5A5A60.toInt(),
            0xFF2449A8.toInt(),
            0xFF3C6E9F.toInt(),
            0xFF1F7A72.toInt(),
            0xFF2E7D32.toInt(),
            0xFFB7791F.toInt(),
            0xFFD2601A.toInt(),
            0xFFC62828.toInt(),
            0xFF7B3FA0.toInt(),
            0xFF6D4C41.toInt(),
            0xFFFFFFFF.toInt(),
        )
        for (color in palette) {
            val mapped = DisplayInkMath.mapArgb(color, PaperType.SMART_DARK)
            val ratio = DisplayInkMath.contrastRatio(mapped, DisplayInkMath.SMART_DARK_BACKGROUND_ARGB)
            assertThat(ratio).isAtLeast(4.5)
        }

        val rng = Random(2026)
        var testedDarkCount = 0
        while (testedDarkCount < 1000) {
            val r = rng.nextInt(256)
            val g = rng.nextInt(256)
            val b = rng.nextInt(256)
            val (l, _, _) = DisplayInkMath.srgbToOklch(r / 255.0, g / 255.0, b / 255.0)
            if (l < 0.62) {
                val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                val mapped = DisplayInkMath.mapArgb(argb, PaperType.SMART_DARK)
                val ratio = DisplayInkMath.contrastRatio(mapped, DisplayInkMath.SMART_DARK_BACKGROUND_ARGB)
                assertThat(ratio).isAtLeast(4.5)
                testedDarkCount++
            }
        }
    }
}
