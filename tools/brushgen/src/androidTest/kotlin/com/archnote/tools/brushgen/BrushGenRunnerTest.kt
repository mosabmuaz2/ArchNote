package com.archnote.tools.brushgen

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * ADR-01 build-only generator runner. Run on an Android device/emulator to regenerate
 * `.brush` binary assets for `core/ink/src/main/assets/brushes/`.
 */
@RunWith(AndroidJUnit4::class)
class BrushGenRunnerTest {

    @Test
    fun generateAndVerifyBinaryBrushAssets() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outDir = context.getExternalFilesDir("generated_brushes")
            ?: File(context.cacheDir, "generated_brushes")
        ArchNoteBrushGenerator.writeAllAssets(outDir)

        val expectedFiles = listOf(
            "fountain_low_v1.brush",
            "fountain_natural_v1.brush",
            "fountain_high_v1.brush",
            "ballpoint_natural_v1.brush",
            "fineliner_din_v1.brush",
            "graphite_tilt_v1.brush",
            "dashed_iso_v1.brush",
            "dotted_v1.brush",
            "dashdot_v1.brush",
        )
        for (name in expectedFiles) {
            val file = File(outDir, name)
            assertThat(file.exists()).isTrue()
            assertThat(file.length()).isGreaterThan(0L)
        }
    }
}
