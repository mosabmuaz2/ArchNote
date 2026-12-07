package com.archnote.core.ink

import android.content.ComponentCallbacks2
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.archnote.core.model.AppSettings
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Focused JVM stability tests for ArchNote v1.0.4:
 * 1. Pinned image bitmap cache never recycles or drops active-page bitmaps on trimMemory, and
 *    automatically self-heals evicted entries on cache miss with observable revision bump.
 * 2. Wet-to-dry `worldToScreenMatrix` and `screenToWorldMatrix` round-trip error is `< 0.01 px`
 *    across Page 0 and Page 3 at 59%, 100%, and 250% zoom.
 * 3. Physical `touchMajorPx -> mm` conversion accurately rejects `> 9.5 mm` palm contacts on
 *    high-DPI tablets, `2-Finger Pan` default blocks 1-finger palm drags in Edit mode while
 *    allowing 1-finger scrolling in Read-Only mode, and `1200 ms` post-stylus cooldown blocks shifts.
 * 4. Vertical scroll fling velocity decay glides smoothly across multiple page heights and clamps
 *    cleanly to `[0 .. maxScrollY]`.
 */
class CanvasStabilityAndScrollPhysicsTest {

    private class FakeBitmap(
        val id: String,
        val byteSize: Int = 2 * 1024 * 1024,
    ) {
        var isRecycled: Boolean = false
    }

    @Test
    fun imageCachePreservesPinnedActivePageEntriesOnTrimAndSelfHealsEvictedEntries() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var decodeCalls = 0
        val store = PinnedImageStore<FakeBitmap>(
            maxBytes = 4 * 1024 * 1024,
            sizeOfEntry = { it.byteSize },
            isValidEntry = { !it.isRecycled },
            decodeFromPath = { path ->
                decodeCalls++
                FakeBitmap(id = "reloaded:$path")
            },
            ioDispatcher = dispatcher,
        )

        val activeBmp = FakeBitmap(id = "active-page-screenshot")
        val backgroundBmp = FakeBitmap(id = "offscreen-page-screenshot")

        store.put("sha_active", activeBmp)
        store.put("sha_offscreen", backgroundBmp)
        store.setPinnedKeys(setOf("sha_active"))

        // Aggressive Android 17 memory trim fires mid-lecture
        @Suppress("DEPRECATION")
        store.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)

        // Active page image stays strongly pinned and is NEVER recycled
        val cachedActive = store.getCached("sha_active")
        assertThat(cachedActive).isSameInstanceAs(activeBmp)
        assertThat(activeBmp.isRecycled).isFalse()

        // Offscreen unpinned image was evicted (also never recycled)
        assertThat(backgroundBmp.isRecycled).isFalse()
        assertThat(store.getCached("sha_offscreen")).isNull()

        // Cache miss triggers idempotent self-healing reload and bumps revision/generation
        val revBefore = store.revision
        val genBefore = store.generation.value
        store.requestReload("sha_offscreen", "/files/media/images/sha_offscreen.webp")
        store.requestReload("sha_offscreen", "/files/media/images/sha_offscreen.webp") // idempotent
        advanceUntilIdle()

        val healed = store.getCached("sha_offscreen")
        assertThat(healed).isNotNull()
        assertThat(healed!!.id).isEqualTo("reloaded:/files/media/images/sha_offscreen.webp")
        assertThat(decodeCalls).isEqualTo(1)
        assertThat(store.revision).isGreaterThan(revBefore)
        assertThat(store.generation.value).isGreaterThan(genBefore)
    }

    @Test
    fun wetToDryMatrixRoundTripErrorUnder001PxAcrossPage0AndPage3At59_100_250PercentZoom() {
        val pages = List(5) { idx ->
            VerticalPageSpec(
                pageId = "page-$idx",
                pageIndex = idx,
                widthUnits = WorldUnits.A4_WIDTH_UNITS,
                heightUnits = WorldUnits.A4_HEIGHT_UNITS,
            )
        }
        val layout = VerticalStackLayout.build(pages)
        val pxPerUnit = 290f / 254f // HONOR MagicPad ~290 xdpi
        val panX = 142.375f
        val panY = -3840.625f
        val zooms = listOf(0.59f, 1.00f, 2.50f)
        val targetPages = listOf(0, 3)
        val sampleScreenPoints = listOf(
            Offset(120.25f, 240.75f),
            Offset(920.5f, 1472.125f),
            Offset(1685.8f, 2610.4f),
            Offset(512.333f, 888.667f),
        )

        for (pageIdx in targetPages) {
            for (zoom in zooms) {
                val tx = requireNotNull(
                    layout.pageViewportTransform(
                        pageIndex = pageIdx,
                        panX = panX,
                        panY = panY,
                        pxPerUnit = pxPerUnit,
                        zoom = zoom,
                    ),
                )
                val worldToScreen = tx.toWorldToScreenComposeMatrix()
                val screenToWorld = tx.toScreenToWorldComposeMatrix()

                for (scr in sampleScreenPoints) {
                    // Wet path: MotionEvent screen px -> world units via screenToWorldMatrix
                    val worldPt = screenToWorld.map(scr)
                    // Dry path: world units -> screen px via worldToScreenMatrix
                    val roundTripScr = worldToScreen.map(worldPt)

                    assertThat(roundTripScr.x).isWithin(0.01f).of(scr.x)
                    assertThat(roundTripScr.y).isWithin(0.01f).of(scr.y)

                    // Direct scalar formula parity check
                    val scalarBack = tx.worldToScreen(worldPt.x, worldPt.y)
                    assertThat(scalarBack.x).isWithin(0.01f).of(scr.x)
                    assertThat(scalarBack.y).isWithin(0.01f).of(scr.y)
                }
            }
        }
    }

    @Test
    fun physicalMmPalmRejectionTwoFingerDefaultAnd1200msPostStylusCooldownBlockAccidentalShifts() {
        // 1. Accurate touchMajorPx -> mm conversion on high-DPI tablet (290 xdpi => 11.417 px/mm)
        val tabletXdpi = 290f
        val pxPerMm = tabletXdpi / 25.4f
        val fingertipPx = 7.2f * pxPerMm // 7.2 mm crisp fingertip
        val palmEdgePx = 11.0f * pxPerMm // 11.0 mm palm contact (> 9.5 mm threshold)

        val fingertipMm = WritingLockPolicy.touchMajorPxToMm(fingertipPx, tabletXdpi)
        val palmMm = WritingLockPolicy.touchMajorPxToMm(palmEdgePx, tabletXdpi)
        assertThat(fingertipMm).isWithin(0.05f).of(7.2f)
        assertThat(palmMm).isWithin(0.05f).of(11.0f)

        assertThat(WritingLockPolicy.isPalmContact(touchMajorMm = fingertipMm)).isFalse()
        assertThat(WritingLockPolicy.isPalmContact(touchMajorMm = palmMm)).isTrue()
        assertThat(WritingLockPolicy.isPalmContact(touchMajorMm = 6.0f, isToolTypePalm = true)).isTrue()
        assertThat(WritingLockPolicy.isPalmContact(touchMajorMm = 6.0f, isCanceled = true)).isTrue()

        // 2. AppSettings default has 2-Finger Pan & Zoom in Edit Mode ON
        val defaultSettings = AppSettings()
        assertThat(defaultSettings.twoFingerPanInEditMode).isTrue()

        // Edit mode with 2-finger default ON: blocks 1-finger drag, allows 2-finger pan/zoom
        assertThat(
            WritingLockPolicy.shouldApplyPanZoom(
                isWritingLockActive = false,
                allowTwoFingerPanInWritingLock = false,
                activeTouchCount = 1,
                prevTouchCount = 1,
                isStylusHovering = false,
                isInStylusCooldown = false,
                isReadOnlyMode = false,
                requireTwoFingerPanInEditMode = true,
            ),
        ).isFalse()

        assertThat(
            WritingLockPolicy.shouldApplyPanZoom(
                isWritingLockActive = false,
                allowTwoFingerPanInWritingLock = false,
                activeTouchCount = 2,
                prevTouchCount = 2,
                isStylusHovering = false,
                isInStylusCooldown = false,
                isReadOnlyMode = false,
                requireTwoFingerPanInEditMode = true,
            ),
        ).isTrue()

        // Read-Only Mode allows effortless 1-finger scrolling even when 2-finger Edit Mode is ON
        assertThat(
            WritingLockPolicy.shouldApplyPanZoom(
                isWritingLockActive = false,
                allowTwoFingerPanInWritingLock = false,
                activeTouchCount = 1,
                prevTouchCount = 1,
                isStylusHovering = false,
                isInStylusCooldown = false,
                isReadOnlyMode = true,
                requireTwoFingerPanInEditMode = true,
            ),
        ).isTrue()

        // 3. 1200 ms post-stylus cooldown blocks accidental shifts while moving hand between sentences
        val router = InputRouterState(xdpi = tabletXdpi)
        var panCalls = 0
        val callbacks = InputRouterState.Callbacks(
            isStylusInkingTool = { true },
            isHighlighterTool = { false },
            isLassoTool = { false },
            isEraserTool = { false },
            isReadOnlyMode = { false },
            isTwoFingerPanInEditMode = { true },
            screenToWorld = { Point2D(it.x, it.y) },
            onStylusDown = {},
            onEraseStart = {},
            onEraseMove = {},
            onEraseEnd = {},
            onLassoDown = {},
            onLassoMove = {},
            onLassoUp = {},
            onPanZoomStart = {},
            onPanZoom = { _, _, _ -> panCalls++ },
            onPanZoomEnd = {},
            onSingleFingerTap = {},
            onDoubleFingerTap = {},
            onTwoFingerTapUndo = {},
            onThreeFingerTapRedo = {},
        )

        // Stylus writes and lifts at t = 1000 ms
        router.processInitialPass(
            PointerEvent(listOf(fakeChange(1L, PointerType.Stylus, Offset(400f, 500f), pressed = true, prevPressed = false))),
            nowMs = 900L,
            callbacks = callbacks,
        )
        router.processInitialPass(
            PointerEvent(listOf(fakeChange(1L, PointerType.Stylus, Offset(450f, 500f), pressed = false, prevPressed = true))),
            nowMs = 1000L,
            callbacks = callbacks,
        )

        // At t = 1900 ms (900 ms after lift < 1200 ms): still strictly inside cooldown!
        assertThat(router.isInStylusGraceWindow(nowMs = 1900L)).isTrue()
        val touchInsideCooldown = router.classifyNewPointer(
            change = fakeChange(2L, PointerType.Touch, Offset(600f, 700f), pressed = true, prevPressed = false),
            motionEvent = null,
            nowMs = 1900L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
        )
        assertThat(touchInsideCooldown).isEqualTo(PointerRoute.IGNORED_PALM_OR_GRACE)

        // Even at t = 2500 ms (1500 ms after lift > 1200 ms), 1-finger drag in Edit Mode is blocked by 2-finger default
        assertThat(router.isInStylusGraceWindow(nowMs = 2500L)).isFalse()
        router.processInitialPass(
            PointerEvent(listOf(fakeChange(3L, PointerType.Touch, Offset(600f, 700f), pressed = true, prevPressed = false))),
            nowMs = 2500L,
            callbacks = callbacks,
        )
        router.processInitialPass(
            PointerEvent(listOf(fakeChange(3L, PointerType.Touch, Offset(600f, 450f), pressed = true, prevPressed = true))),
            nowMs = 2530L,
            callbacks = callbacks,
        )
        assertThat(panCalls).isEqualTo(0)
    }

    @Test
    fun verticalScrollFlingDecayGlidesAcrossMultiplePageHeightsAndClampsToValidBounds() {
        val pageCount = 12
        val pages = List(pageCount) { idx ->
            VerticalPageSpec(
                pageId = "pdf-$idx",
                pageIndex = idx,
                widthUnits = WorldUnits.A4_WIDTH_UNITS,
                heightUnits = WorldUnits.A4_HEIGHT_UNITS,
            )
        }
        val layout = VerticalStackLayout.build(pages)
        val scale = 0.85f
        val viewportW = 1840f
        val viewportH = 2944f
        val singlePagePx = WorldUnits.A4_HEIGHT_UNITS * scale // ~2524.5 px

        val bounds = ScrollFlingPhysics.computePanBounds(
            scale = scale,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            contentWidthUnits = layout.maxWidthUnits,
            contentHeightUnits = layout.totalHeightUnits,
        )
        assertThat(bounds.maxScrollY).isGreaterThan(singlePagePx * 8f)

        // Brisk downward scroll fling (14,500 px/s on a 290 DPI tablet) glides cleanly across > 2 full PDF pages
        val targetAfterFling = ScrollFlingPhysics.decayScrollOffset(
            initialScrollY = 0f,
            initialVelocityY = 14_500f,
            maxScrollY = bounds.maxScrollY,
            frictionMultiplier = ScrollFlingPhysics.DEFAULT_FRICTION_MULTIPLIER,
        )
        assertThat(targetAfterFling).isGreaterThan(singlePagePx * 2f)
        assertThat(targetAfterFling).isAtMost(bounds.maxScrollY)

        // Huge downward fling clamps cleanly at maxScrollY (never overshoots)
        val clampedBottom = ScrollFlingPhysics.decayScrollOffset(
            initialScrollY = bounds.maxScrollY - 400f,
            initialVelocityY = 15_000f,
            maxScrollY = bounds.maxScrollY,
        )
        assertThat(clampedBottom).isWithin(0.01f).of(bounds.maxScrollY)

        // Huge upward fling clamps cleanly at 0f (never goes negative)
        val clampedTop = ScrollFlingPhysics.decayScrollOffset(
            initialScrollY = 500f,
            initialVelocityY = -15_000f,
            maxScrollY = bounds.maxScrollY,
        )
        assertThat(clampedTop).isWithin(0.01f).of(0f)

        // PanY helper mirrors scrollY bounds identically
        val decayedPanY = ScrollFlingPhysics.decayPanY(
            initialPanY = bounds.maxPanY,
            initialVelocityYPxPerSec = -14_500f,
            minPanY = bounds.minPanY,
            maxPanY = bounds.maxPanY,
        )
        assertThat(decayedPanY).isAtLeast(bounds.minPanY)
        assertThat(decayedPanY).isAtMost(bounds.maxPanY)
        assertThat(bounds.panYToScrollY(decayedPanY)).isWithin(1.0f).of(targetAfterFling)
    }

    private fun fakeChange(
        id: Long,
        type: PointerType,
        pos: Offset,
        pressed: Boolean,
        prevPressed: Boolean,
    ): PointerInputChange = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 1000L,
        position = pos,
        pressed = pressed,
        pressure = if (pressed) 0.5f else 0f,
        previousUptimeMillis = 990L,
        previousPosition = pos,
        previousPressed = prevPressed,
        isInitiallyConsumed = false,
        type = type,
    )
}
