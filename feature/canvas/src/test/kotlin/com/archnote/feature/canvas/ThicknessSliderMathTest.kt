package com.archnote.feature.canvas

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ThicknessSliderMathTest {

    @Test
    fun tapAnywhereMapsProportionallyAndSnapsToStep() {
        val range = 3.5f..20f
        val left = ThicknessSliderMath.valueForX(
            xPx = 14f,
            widthPx = 328f,
            horizontalInsetPx = 14f,
            range = range,
            step = 0.5f,
        )
        assertThat(left).isWithin(0.01f).of(3.5f)

        val right = ThicknessSliderMath.valueForX(
            xPx = 314f,
            widthPx = 328f,
            horizontalInsetPx = 14f,
            range = range,
            step = 0.5f,
        )
        assertThat(right).isWithin(0.01f).of(20.0f)

        val mid = ThicknessSliderMath.valueForX(
            xPx = 164f,
            widthPx = 328f,
            horizontalInsetPx = 14f,
            range = range,
            step = 0.5f,
        )
        // Midpoint of 3.5..20 is 11.75 -> snaps to 12.0
        assertThat(mid).isWithin(0.01f).of(12.0f)
    }

    @Test
    fun stepButtonsClampWithinRange() {
        val range = 3f..10f
        assertThat(ThicknessSliderMath.stepValue(3f, -1, range, 0.5f)).isWithin(0.01f).of(3f)
        assertThat(ThicknessSliderMath.stepValue(3f, +1, range, 0.5f)).isWithin(0.01f).of(3.5f)
        assertThat(ThicknessSliderMath.stepValue(10f, +1, range, 0.5f)).isWithin(0.01f).of(10f)
    }
}
