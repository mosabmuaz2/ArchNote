package com.archnote.feature.canvas

import com.archnote.core.model.DockAnchor
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChromeLayoutPolicyTest {

    private val vpW = 2560f
    private val vpH = 1600f
    private val topBar = ScreenRect(left = 600f, top = 48f, right = 1960f, bottom = 144f)

    @Test
    fun bottomDockPlacesTextBarVerticallyOnRightEdgeWithZeroOverlap() {
        val dock = ScreenRect(left = 680f, top = 1430f, right = 1880f, bottom = 1542f)

        for (imeBottom in listOf(0f, 640f)) {
            val insets = SafeInsetsPx(top = 48f, bottom = 48f, imeBottom = imeBottom)
            val placement = ChromeLayoutPolicy.placeTextFormattingBar(
                dockAnchor = DockAnchor.BOTTOM,
                dockRect = dock,
                topBarRect = topBar,
                viewportWidth = vpW,
                viewportHeight = vpH,
                safeInsets = insets,
                desiredHorizontalWidth = 1280f,
                desiredHorizontalHeight = 100f,
                desiredVerticalWidth = 108f,
                desiredVerticalHeight = 1120f,
                edgeMarginPx = 24f,
                clearancePx = 24f,
            )

            assertThat(placement.edge).isEqualTo(TextBarEdge.RIGHT_EDGE)
            assertThat(placement.orientation).isEqualTo(BarOrientation.VERTICAL)
            assertThat(placement.frame.intersects(dock)).isFalse()
            assertThat(placement.frame.intersects(topBar)).isFalse()
            assertThat(placement.frame.bottom).isAtMost(vpH - insets.effectiveBottom)
            assertThat(placement.frame.top).isAtLeast(topBar.bottom)
            assertThat(placement.frame.right).isAtMost(vpW - insets.right)
        }
    }

    @Test
    fun leftDockPlacesTextBarHorizontallyAtBottomAboveImeWithZeroOverlap() {
        val dock = ScreenRect(left = 32f, top = 260f, right = 144f, bottom = 1340f)

        for (imeBottom in listOf(0f, 620f)) {
            val insets = SafeInsetsPx(left = 16f, top = 48f, bottom = 48f, imeBottom = imeBottom)
            val placement = ChromeLayoutPolicy.placeTextFormattingBar(
                dockAnchor = DockAnchor.LEFT,
                dockRect = dock,
                topBarRect = topBar,
                viewportWidth = vpW,
                viewportHeight = vpH,
                safeInsets = insets,
                desiredHorizontalWidth = 1280f,
                desiredHorizontalHeight = 100f,
                desiredVerticalWidth = 108f,
                desiredVerticalHeight = 1120f,
                edgeMarginPx = 24f,
                clearancePx = 24f,
            )

            assertThat(placement.edge).isEqualTo(TextBarEdge.BOTTOM_EDGE)
            assertThat(placement.orientation).isEqualTo(BarOrientation.HORIZONTAL)
            assertThat(placement.frame.intersects(dock)).isFalse()
            assertThat(placement.frame.intersects(topBar)).isFalse()
            assertThat(placement.frame.left).isAtLeast(dock.right)
            assertThat(placement.frame.bottom).isAtMost(vpH - insets.effectiveBottom)
        }
    }

    @Test
    fun rightDockPlacesTextBarHorizontallyAtBottomAboveImeWithZeroOverlap() {
        val dock = ScreenRect(left = 2416f, top = 260f, right = 2528f, bottom = 1340f)

        for (imeBottom in listOf(0f, 620f)) {
            val insets = SafeInsetsPx(right = 16f, top = 48f, bottom = 48f, imeBottom = imeBottom)
            val placement = ChromeLayoutPolicy.placeTextFormattingBar(
                dockAnchor = DockAnchor.RIGHT,
                dockRect = dock,
                topBarRect = topBar,
                viewportWidth = vpW,
                viewportHeight = vpH,
                safeInsets = insets,
                desiredHorizontalWidth = 1280f,
                desiredHorizontalHeight = 100f,
                desiredVerticalWidth = 108f,
                desiredVerticalHeight = 1120f,
                edgeMarginPx = 24f,
                clearancePx = 24f,
            )

            assertThat(placement.edge).isEqualTo(TextBarEdge.BOTTOM_EDGE)
            assertThat(placement.orientation).isEqualTo(BarOrientation.HORIZONTAL)
            assertThat(placement.frame.intersects(dock)).isFalse()
            assertThat(placement.frame.intersects(topBar)).isFalse()
            assertThat(placement.frame.right).isAtMost(dock.left)
            assertThat(placement.frame.bottom).isAtMost(vpH - insets.effectiveBottom)
        }
    }

    @Test
    fun selectionActionPillAvoidsAllDockAnchorsTopBarAndIme() {
        val docks = listOf(
            ScreenRect(left = 680f, top = 1430f, right = 1880f, bottom = 1542f),
            ScreenRect(left = 32f, top = 260f, right = 144f, bottom = 1340f),
            ScreenRect(left = 2416f, top = 260f, right = 2528f, bottom = 1340f),
        )
        val selectionNearEdges = listOf(
            ScreenRect(left = 950f, top = 1100f, right = 1450f, bottom = 1410f),
            ScreenRect(left = 110f, top = 600f, right = 500f, bottom = 900f),
            ScreenRect(left = 2050f, top = 600f, right = 2430f, bottom = 900f),
        )

        for (dock in docks) {
            val exclusions = listOf(dock, topBar)
            val insets = SafeInsetsPx(top = 48f, bottom = 48f, imeBottom = 0f)
            for (sel in selectionNearEdges) {
                val placed = ChromeLayoutPolicy.placeSelectionActionPill(
                    selectionRect = sel,
                    pillWidth = 420f,
                    pillHeight = 88f,
                    viewportWidth = vpW,
                    viewportHeight = vpH,
                    safeInsets = insets,
                    exclusionRects = exclusions,
                    gapPx = 36f,
                    topHandleClearancePx = 116f,
                    edgeMarginPx = 24f,
                    clearancePx = 20f,
                )
                assertThat(placed.intersects(dock)).isFalse()
                assertThat(placed.intersects(topBar)).isFalse()
                assertThat(placed.bottom).isAtMost(vpH - insets.effectiveBottom)
            }
        }
    }

    @Test
    fun mathResultPillPlacesBesideEqualsWithoutOverlappingDockOrTopBar() {
        val bottomDock = ScreenRect(left = 680f, top = 1430f, right = 1880f, bottom = 1542f)
        val exclusions = listOf(bottomDock, topBar)
        val insets = SafeInsetsPx(top = 48f, bottom = 48f)

        val eqCenter = ScreenRect(left = 600f, top = 600f, right = 680f, bottom = 650f)
        val placedCenter = ChromeLayoutPolicy.placeMathResultPill(
            anchorRect = eqCenter,
            pillWidth = 360f,
            pillHeight = 96f,
            viewportWidth = vpW,
            viewportHeight = vpH,
            safeInsets = insets,
            exclusionRects = exclusions,
            gapPx = 28f,
            edgeMarginPx = 24f,
            clearancePx = 20f,
        )
        assertThat(placedCenter.left).isGreaterThan(eqCenter.right)
        assertThat(placedCenter.intersects(bottomDock)).isFalse()
        assertThat(placedCenter.intersects(topBar)).isFalse()

        val eqNearBottomDock = ScreenRect(left = 1100f, top = 1360f, right = 1180f, bottom = 1410f)
        val placedAvoidDock = ChromeLayoutPolicy.placeMathResultPill(
            anchorRect = eqNearBottomDock,
            pillWidth = 360f,
            pillHeight = 96f,
            viewportWidth = vpW,
            viewportHeight = vpH,
            safeInsets = insets,
            exclusionRects = exclusions,
            gapPx = 28f,
            edgeMarginPx = 24f,
            clearancePx = 20f,
        )
        assertThat(placedAvoidDock.intersects(bottomDock)).isFalse()
        assertThat(placedAvoidDock.intersects(topBar)).isFalse()
        assertThat(placedAvoidDock.bottom).isAtMost(vpH - insets.effectiveBottom)
    }
}
