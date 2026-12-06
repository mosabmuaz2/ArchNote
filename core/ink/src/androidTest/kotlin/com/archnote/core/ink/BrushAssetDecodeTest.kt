package com.archnote.core.ink

import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.archnote.core.model.BrushKind
import com.archnote.core.model.LineStyle
import com.archnote.core.model.PressureSensitivity
import com.archnote.core.model.WorldUnits
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ADR-01 instrumented verification: confirms BrushRegistry decodes all 9 custom `.brush` assets
 * cleanly on the androidx.ink 1.0.0 runtime AND verifies actual rendered Stroke mesh pressure
 * width ratios on-device (Fountain/Graphite >= 2.2x, DIN Fineliner constant).
 */
@RunWith(AndroidJUnit4::class)
class BrushAssetDecodeTest {

    private fun buildHorizontalStroke(
        brush: androidx.ink.brush.Brush,
        pressure: Float,
    ): Stroke {
        val batch = MutableStrokeInputBatch()
        for (i in 0..30) {
            batch.add(
                type = InputToolType.STYLUS,
                x = 100f + i * 20f,
                y = 200f,
                elapsedTimeMillis = i * 8L,
                strokeUnitLengthCm = WorldUnits.STROKE_UNIT_LENGTH_CM,
                pressure = pressure,
                tiltRadians = 0.0f,
                orientationRadians = 0.0f,
            )
        }
        return Stroke(brush = brush, inputs = batch.toImmutable())
    }

    @Test
    fun allCustomBrushAssetsDecodeAndProduceExpectedPressureWidthRatiosOnInk100() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val textureStore = AppTextureBitmapStore(context)
        val registry = BrushRegistry(context, textureStore)

        // Confirm all 9 custom `.brush` assets actually loaded (no fallback!)
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_FOUNTAIN_LOW_ASSET)).isTrue()
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_FOUNTAIN_NATURAL_ASSET)).isTrue()
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_FOUNTAIN_HIGH_ASSET)).isTrue()
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_BALLPOINT_NATURAL_ASSET)).isTrue()
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_FINELINER_DIN_ASSET)).isTrue()
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_GRAPHITE_ASSET)).isTrue()
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_DASHED_ISO_ASSET)).isTrue()
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_DOTTED_ASSET)).isTrue()
        assertThat(registry.isAssetLoaded(BrushRegistry.FAMILY_DASHDOT_ASSET)).isTrue()

        // Measure actual Ink 1.0.0 mesh thickness (bbox height of a horizontal stroke) at 0.15 vs 0.90 pressure
        val (_, fountainBrush) = registry.createBrush(
            kind = BrushKind.FOUNTAIN,
            lineStyle = LineStyle.SOLID,
            colorArgb = 0xFF0E1014.toInt(),
            sizeUnits = 6.0f,
            pressureSensitivity = PressureSensitivity.NATURAL,
        )
        val fountainLightHeight = buildHorizontalStroke(fountainBrush, 0.15f).shape.computeBoundingBox()!!.height
        val fountainFirmHeight = buildHorizontalStroke(fountainBrush, 0.90f).shape.computeBoundingBox()!!.height
        assertThat(fountainFirmHeight / fountainLightHeight).isAtLeast(2.2f)

        val (_, ballpointBrush) = registry.createBrush(
            kind = BrushKind.BALLPOINT,
            lineStyle = LineStyle.SOLID,
            colorArgb = 0xFF0E1014.toInt(),
            sizeUnits = 5.0f,
        )
        val bpLightHeight = buildHorizontalStroke(ballpointBrush, 0.15f).shape.computeBoundingBox()!!.height
        val bpFirmHeight = buildHorizontalStroke(ballpointBrush, 0.90f).shape.computeBoundingBox()!!.height
        assertThat(bpFirmHeight / bpLightHeight).isAtLeast(1.15f)
        assertThat(bpFirmHeight / bpLightHeight).isAtMost(1.6f)

        val (_, graphiteBrush) = registry.createBrush(
            kind = BrushKind.GRAPHITE,
            lineStyle = LineStyle.SOLID,
            colorArgb = 0xFF4A4A4F.toInt(),
            sizeUnits = 5.0f,
        )
        val graphiteLightHeight = buildHorizontalStroke(graphiteBrush, 0.15f).shape.computeBoundingBox()!!.height
        val graphiteFirmHeight = buildHorizontalStroke(graphiteBrush, 0.90f).shape.computeBoundingBox()!!.height
        assertThat(graphiteFirmHeight / graphiteLightHeight).isAtLeast(2.2f)

        val (_, finelinerBrush) = registry.createBrush(
            kind = BrushKind.FINELINER,
            lineStyle = LineStyle.SOLID,
            colorArgb = 0xFF0E1014.toInt(),
            sizeUnits = 3.5f,
        )
        val fineLightHeight = buildHorizontalStroke(finelinerBrush, 0.15f).shape.computeBoundingBox()!!.height
        val fineFirmHeight = buildHorizontalStroke(finelinerBrush, 0.90f).shape.computeBoundingBox()!!.height
        assertThat(fineFirmHeight / fineLightHeight).isWithin(0.05f).of(1.0f)
    }
}
