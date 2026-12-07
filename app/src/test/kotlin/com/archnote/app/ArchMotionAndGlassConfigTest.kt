package com.archnote.app

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.archnote.core.designsystem.DarkArchNoteColors
import com.archnote.core.designsystem.LightArchNoteColors
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.designsystem.ui.components.ArchGlassTokens
import com.archnote.core.designsystem.ui.motion.ArchMotion
import com.archnote.core.model.AppSettings
import com.archnote.core.model.MotionAppearanceMode
import com.archnote.feature.settings.SettingsCatalog
import com.archnote.feature.settings.SettingsCategory
import com.archnote.feature.settings.SettingsItemId
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ArchMotionAndGlassConfigTest {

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

    // -------------------------------------------------------------------------
    // 1. Unified 2026 Motion Physics Engine (Full vs Reduced Motion)
    // -------------------------------------------------------------------------

    @Test
    fun motionTokens_fullModeExposesExact2026SpringSpecsAndScales() {
        val full = ArchMotion.resolve(MotionAppearanceMode.FULL)

        assertThat(full.isReducedMotion).isFalse()
        assertThat(full.allowsOvershoot).isTrue()
        assertThat(full.allowsScaleTransforms).isTrue()

        assertThat(full.snappyDampingRatio).isWithin(0.001f).of(0.78f)
        assertThat(full.snappyStiffness).isWithin(0.01f).of(520f)
        assertThat(full.expressiveDampingRatio).isWithin(0.001f).of(0.72f)
        assertThat(full.expressiveStiffness).isWithin(0.01f).of(360f)
        assertThat(full.gentleDampingRatio).isWithin(0.001f).of(0.88f)
        assertThat(full.gentleStiffness).isWithin(0.01f).of(260f)
        assertThat(full.effectsDurationMs).isEqualTo(220)
        assertThat(full.mathSolveFadeDurationMs).isEqualTo(260)

        assertThat(full.resolvePressScale(0.94f)).isWithin(0.001f).of(0.94f)
        assertThat(full.popoverInitialScale).isWithin(0.001f).of(0.92f)
        assertThat(full.screenBookOpenInitialScale).isWithin(0.001f).of(0.95f)
        assertThat(full.screenLibraryBackScale).isWithin(0.001f).of(0.98f)
        assertThat(full.pageManagerInitialScale).isWithin(0.001f).of(0.94f)

        val snappy = ArchMotion.spatialSnappy<Float>(reducedMotion = false) as SpringSpec<Float>
        assertThat(snappy.dampingRatio).isWithin(0.001f).of(0.78f)
        assertThat(snappy.stiffness).isWithin(0.01f).of(520f)

        val expressive = ArchMotion.spatialExpressive<Float>(reducedMotion = false) as SpringSpec<Float>
        assertThat(expressive.dampingRatio).isWithin(0.001f).of(0.72f)
        assertThat(expressive.stiffness).isWithin(0.01f).of(360f)

        val gentle = ArchMotion.spatialGentle<Float>(reducedMotion = false) as SpringSpec<Float>
        assertThat(gentle.dampingRatio).isWithin(0.001f).of(0.88f)
        assertThat(gentle.stiffness).isWithin(0.01f).of(260f)

        val effects = ArchMotion.effectsSmooth<Float>(reducedMotion = false) as TweenSpec<Float>
        assertThat(effects.durationMillis).isEqualTo(220)
    }

    @Test
    fun motionTokens_reducedMotionDisablesOvershootAndScaleBounceCleanly() {
        val reduced = ArchMotion.resolve(MotionAppearanceMode.REDUCED_MOTION)

        assertThat(reduced.isReducedMotion).isTrue()
        assertThat(reduced.allowsOvershoot).isFalse()
        assertThat(reduced.allowsScaleTransforms).isFalse()

        // Zero bouncy overshoot: critically damped (1.0f) and scale transforms clamped to 1.0f
        assertThat(reduced.snappyDampingRatio).isAtLeast(1.0f)
        assertThat(reduced.expressiveDampingRatio).isAtLeast(1.0f)
        assertThat(reduced.gentleDampingRatio).isAtLeast(1.0f)

        assertThat(reduced.resolvePressScale(0.94f)).isEqualTo(1.0f)
        assertThat(reduced.resolvePressScale(0.92f)).isEqualTo(1.0f)
        assertThat(reduced.popoverInitialScale).isEqualTo(1.0f)
        assertThat(reduced.screenBookOpenInitialScale).isEqualTo(1.0f)
        assertThat(reduced.screenLibraryBackScale).isEqualTo(1.0f)
        assertThat(reduced.pageManagerInitialScale).isEqualTo(1.0f)
        assertThat(reduced.mathSolveFadeDurationMs).isEqualTo(0)

        // Spatial specs degrade cleanly to SnapSpec with zero spring oscillation
        assertThat(ArchMotion.spatialSnappy<Float>(reducedMotion = true)).isInstanceOf(SnapSpec::class.java)
        assertThat(ArchMotion.spatialExpressive<Float>(reducedMotion = true)).isInstanceOf(SnapSpec::class.java)
        assertThat(ArchMotion.spatialGentle<Float>(reducedMotion = true)).isInstanceOf(SnapSpec::class.java)
    }

    // -------------------------------------------------------------------------
    // 2. 2026 Liquid Glass Surface Contrast & Specular Rim Fidelity
    // -------------------------------------------------------------------------

    @Test
    fun glassTokens_darkModeMaintainsHighLegibilityAndSpecularRimRecipe() {
        val darkFull = ArchGlassTokens.resolve(DarkArchNoteColors, reducedMotion = false, enableBackdropBlur = false)
        val darkReduced = ArchGlassTokens.resolve(DarkArchNoteColors, reducedMotion = true, enableBackdropBlur = true)

        assertThat(darkFull.isDarkChrome).isTrue()
        // Specular rim: White @ 24% -> White @ 4% -> White @ 12%
        assertThat(darkFull.rimStart).isEqualTo(ArchGlassTokens.DARK_RIM_START)
        assertThat(darkFull.rimMid).isEqualTo(ArchGlassTokens.DARK_RIM_MID)
        assertThat(darkFull.rimEnd).isEqualTo(ArchGlassTokens.DARK_RIM_END)
        assertThat(darkFull.rimStart.alpha).isGreaterThan(darkFull.rimEnd.alpha)
        assertThat(darkFull.rimEnd.alpha).isGreaterThan(darkFull.rimMid.alpha)

        // Live canvas overlay MUST never enable backdrop blur; reduced motion disables blur too
        assertThat(darkFull.backdropBlurRadiusDp).isEqualTo(0f)
        assertThat(darkReduced.backdropBlurRadiusDp).isEqualTo(0f)

        val darkStaticBlur = ArchGlassTokens.resolve(DarkArchNoteColors, reducedMotion = false, enableBackdropBlur = true)
        assertThat(darkStaticBlur.backdropBlurRadiusDp).isGreaterThan(0f)

        // Verify legibility when dark glass overlays both Smart Dark Paper and Pure White Paper
        val backdrops = listOf(DarkArchNoteColors.desk, PaperPalettes.SmartDark.background, PaperPalettes.PureWhite.background)
        for (backdrop in backdrops) {
            val composited = darkFull.baseFill.compositeOver(backdrop)
            val primaryContrast = contrastRatio(darkFull.onGlassPrimary, composited)
            val secondaryContrast = contrastRatio(darkFull.onGlassSecondary, composited)
            assertThat(primaryContrast).isAtLeast(9.0)
            assertThat(secondaryContrast).isAtLeast(4.5)
        }
    }

    @Test
    fun glassTokens_lightModeMaintainsHighLegibilityAndSpecularRimRecipe() {
        val lightFull = ArchGlassTokens.resolve(LightArchNoteColors, reducedMotion = false, enableBackdropBlur = false)
        val lightReduced = ArchGlassTokens.resolve(LightArchNoteColors, reducedMotion = true, enableBackdropBlur = true)

        assertThat(lightFull.isDarkChrome).isFalse()
        // Specular rim: White @ 80% -> Slate @ 10% -> White @ 45%
        assertThat(lightFull.rimStart).isEqualTo(ArchGlassTokens.LIGHT_RIM_START)
        assertThat(lightFull.rimMid).isEqualTo(ArchGlassTokens.LIGHT_RIM_MID)
        assertThat(lightFull.rimEnd).isEqualTo(ArchGlassTokens.LIGHT_RIM_END)
        assertThat(lightFull.rimStart.alpha).isWithin(0.02f).of(0.80f)
        assertThat(lightFull.rimMid.alpha).isWithin(0.02f).of(0.10f)

        assertThat(lightFull.backdropBlurRadiusDp).isEqualTo(0f)
        assertThat(lightReduced.backdropBlurRadiusDp).isEqualTo(0f)

        // Verify legibility when light glass overlays Light Desk, Warm Ivory, and even Dark Paper
        val backdrops = listOf(
            LightArchNoteColors.desk,
            PaperPalettes.WarmIvory.background,
            PaperPalettes.SmartDark.background,
        )
        for (backdrop in backdrops) {
            val composited = lightFull.baseFill.compositeOver(backdrop)
            val primaryContrast = contrastRatio(lightFull.onGlassPrimary, composited)
            val secondaryContrast = contrastRatio(lightFull.onGlassSecondary, composited)
            assertThat(primaryContrast).isAtLeast(9.0)
            assertThat(secondaryContrast).isAtLeast(4.5)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Settings Preference Default & Search Catalog Integration
    // -------------------------------------------------------------------------

    @Test
    fun settings_liquidGlassMotionDefaultsToFullAndIsSearchable() {
        assertThat(AppSettings().motionAppearanceMode).isEqualTo(MotionAppearanceMode.FULL)

        val liquidHits = SettingsCatalog.search("liquid glass").map { it.id }
        val reducedHits = SettingsCatalog.search("reduced motion").map { it.id }
        assertThat(liquidHits).contains(SettingsItemId.LIQUID_GLASS_MOTION)
        assertThat(reducedHits).contains(SettingsItemId.LIQUID_GLASS_MOTION)

        val appearanceItems = SettingsCatalog.itemsForCategory(SettingsCategory.PAPER_PDF_APPEARANCE).map { it.id }
        assertThat(appearanceItems).contains(SettingsItemId.LIQUID_GLASS_MOTION)
    }
}
