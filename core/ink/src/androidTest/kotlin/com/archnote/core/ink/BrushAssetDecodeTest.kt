package com.archnote.core.ink

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.archnote.core.model.BrushKind
import com.archnote.core.model.LineStyle
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ADR-01 instrumented verification: confirms BrushRegistry loads all stock + custom `.brush`
 * assets cleanly on the androidx.ink 1.0.0 runtime (or safely activates documented fallbacks).
 */
@RunWith(AndroidJUnit4::class)
class BrushAssetDecodeTest {

    @Test
    fun allBrushKindsAndLineStylesCreateValidBrushesOnInk100() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val textureStore = AppTextureBitmapStore(context)
        val registry = BrushRegistry(context, textureStore)

        for (kind in BrushKind.entries) {
            for (style in LineStyle.entries) {
                val (familyId, brush) = registry.createBrush(
                    kind = kind,
                    lineStyle = style,
                    colorArgb = 0xFF1C1C1E.toInt(),
                    sizeUnits = 5.0f,
                )
                assertThat(familyId).isNotEmpty()
                assertThat(brush.size).isEqualTo(5.0f)
                assertThat(brush.epsilon).isGreaterThan(0f)
                assertThat(brush.epsilon).isAtMost(brush.size)
            }
        }
    }
}
