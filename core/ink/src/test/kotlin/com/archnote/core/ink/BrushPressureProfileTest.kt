package com.archnote.core.ink

import com.archnote.core.model.BrushKind
import com.archnote.core.model.PressureSensitivity
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Verifies expressive pressure-to-width modulation across ArchNote brush profiles:
 * - Fountain (Natural & High) and Graphite produce >= 2.2x width ratio between light (0.15)
 *   and firm (0.90) stylus pressure.
 * - Ballpoint produces subtle, natural pressure variation (0.65x..1.35x).
 * - DIN Technical Fineliner remains strictly constant (1.0x) with zero pressure variation.
 */
class BrushPressureProfileTest {

    @Test
    fun fountainAndGraphiteProduceAtLeast22xWidthRatioBetweenLightAndFirmPressure() {
        val fountainNatural = BrushPressureProfile.forBrush(BrushKind.FOUNTAIN, PressureSensitivity.NATURAL)
        val fountainLight = fountainNatural.widthMultiplierAt(0.15f)
        val fountainFirm = fountainNatural.widthMultiplierAt(0.90f)
        assertThat(fountainFirm / fountainLight).isAtLeast(2.2f)
        assertThat(fountainLight).isLessThan(0.65f)
        assertThat(fountainFirm).isGreaterThan(2.4f)

        val fountainHigh = BrushPressureProfile.forBrush(BrushKind.FOUNTAIN, PressureSensitivity.HIGH)
        val highRatio = fountainHigh.widthMultiplierAt(0.90f) / fountainHigh.widthMultiplierAt(0.15f)
        assertThat(highRatio).isAtLeast(3.0f)

        val graphite = BrushPressureProfile.forBrush(BrushKind.GRAPHITE)
        val graphiteLight = graphite.widthMultiplierAt(0.15f)
        val graphiteFirm = graphite.widthMultiplierAt(0.90f)
        assertThat(graphiteFirm / graphiteLight).isAtLeast(2.2f)
    }

    @Test
    fun ballpointHasSubtleNaturalPressureResponseAndDinFinelinerStaysStrictlyConstant() {
        val ballpoint = BrushPressureProfile.forBrush(BrushKind.BALLPOINT)
        val bpLight = ballpoint.widthMultiplierAt(0.15f)
        val bpFirm = ballpoint.widthMultiplierAt(0.90f)
        val bpRatio = bpFirm / bpLight
        assertThat(bpRatio).isGreaterThan(1.3f)
        assertThat(bpRatio).isLessThan(2.2f)

        val fineliner = BrushPressureProfile.forBrush(BrushKind.FINELINER)
        assertThat(fineliner.isConstantWidth).isTrue()
        val fineLight = fineliner.widthMultiplierAt(0.15f)
        val fineFirm = fineliner.widthMultiplierAt(0.90f)
        assertThat(fineLight).isWithin(0.0001f).of(1.0f)
        assertThat(fineFirm).isWithin(0.0001f).of(1.0f)
        assertThat(fineFirm / fineLight).isWithin(0.0001f).of(1.0f)
    }
}
