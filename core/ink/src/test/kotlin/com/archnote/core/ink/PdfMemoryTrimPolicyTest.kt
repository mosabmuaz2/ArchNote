package com.archnote.core.ink

import android.content.ComponentCallbacks2
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PdfMemoryTrimPolicyTest {

    private val maxBytes = 48 * 1024 * 1024

    @Test
    @Suppress("DEPRECATION")
    fun backgroundAndCompleteLevelsEvictAllAndCloseDocuments() {
        for (level in listOf(
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
        )) {
            val action = PdfMemoryTrimPolicy.resolve(level, maxBytes)
            assertThat(action.evictAll).isTrue()
            assertThat(action.targetCacheBytes).isEqualTo(0)
            assertThat(action.dropHighDpiTile).isTrue()
            assertThat(action.closeOpenDocuments).isTrue()
        }
    }

    @Test
    fun uiHiddenDropsHighDpiTileAndTrimsToQuarter() {
        val action = PdfMemoryTrimPolicy.resolve(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN, maxBytes)
        assertThat(action.evictAll).isFalse()
        assertThat(action.targetCacheBytes).isEqualTo(maxBytes / 4)
        assertThat(action.dropHighDpiTile).isTrue()
        assertThat(action.closeOpenDocuments).isFalse()
    }

    @Test
    @Suppress("DEPRECATION")
    fun runningLowAndCriticalDropTileAndHalveCache() {
        for (level in listOf(
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
        )) {
            val action = PdfMemoryTrimPolicy.resolve(level, maxBytes)
            assertThat(action.evictAll).isFalse()
            assertThat(action.targetCacheBytes).isEqualTo(maxBytes / 2)
            assertThat(action.dropHighDpiTile).isTrue()
            assertThat(action.closeOpenDocuments).isFalse()
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun runningModerateTrimsToThreeQuartersWithoutDroppingTile() {
        val action = PdfMemoryTrimPolicy.resolve(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE, maxBytes)
        assertThat(action.evictAll).isFalse()
        assertThat(action.targetCacheBytes).isEqualTo((maxBytes * 3) / 4)
        assertThat(action.dropHighDpiTile).isFalse()
        assertThat(action.closeOpenDocuments).isFalse()
    }
}
