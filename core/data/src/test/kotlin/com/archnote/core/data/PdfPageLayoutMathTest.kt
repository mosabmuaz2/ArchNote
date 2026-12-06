package com.archnote.core.data

import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PdfPageLayoutMath
import com.archnote.core.model.WorldUnits
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PdfPageLayoutMathTest {

    @Test
    fun originalMode_preservesExactSlideBoundsWithoutMargin() {
        // 16:9 presentation slide: 960 x 540 pt -> world units (0.1 mm)
        val slideW = PdfPageLayoutMath.pointsToWorldUnits(960f)
        val slideH = PdfPageLayoutMath.pointsToWorldUnits(540f)

        val layout = PdfPageLayoutMath.computeLayout(slideW, slideH, PdfMarginExpansionMode.ORIGINAL)

        assertThat(layout.mode).isEqualTo(PdfMarginExpansionMode.ORIGINAL)
        assertThat(layout.slideRect.left).isWithin(0.01f).of(0f)
        assertThat(layout.slideRect.top).isWithin(0.01f).of(0f)
        assertThat(layout.slideRect.right).isWithin(0.01f).of(slideW)
        assertThat(layout.slideRect.bottom).isWithin(0.01f).of(slideH)
        assertThat(layout.marginRect).isNull()
        assertThat(layout.marginRightUnits).isWithin(0.01f).of(0f)
        assertThat(layout.marginBottomUnits).isWithin(0.01f).of(0f)
        assertThat(layout.totalWidthUnits).isWithin(0.01f).of(slideW)
        assertThat(layout.totalHeightUnits).isWithin(0.01f).of(slideH)
    }

    @Test
    fun expandRight50_alignsSlideAndMarginRectsExactlyInWorldUnits() {
        val slideW = 2970f // A4 landscape width in 0.1 mm
        val slideH = 2100f // A4 landscape height in 0.1 mm

        val layout = PdfPageLayoutMath.computeLayout(slideW, slideH, PdfMarginExpansionMode.EXPAND_RIGHT_50)

        assertThat(layout.mode).isEqualTo(PdfMarginExpansionMode.EXPAND_RIGHT_50)
        assertThat(layout.marginRightUnits).isWithin(0.01f).of(slideW * 0.5f)
        assertThat(layout.marginBottomUnits).isWithin(0.01f).of(0f)
        assertThat(layout.totalWidthUnits).isWithin(0.01f).of(slideW * 1.5f)
        assertThat(layout.totalHeightUnits).isWithin(0.01f).of(slideH)

        val margin = layout.marginRect!!
        // Zero-gap exact seam between slide right edge and margin left edge
        assertThat(margin.left).isWithin(0.01f).of(layout.slideRect.right)
        assertThat(margin.top).isWithin(0.01f).of(0f)
        assertThat(margin.right).isWithin(0.01f).of(layout.totalWidthUnits)
        assertThat(margin.bottom).isWithin(0.01f).of(slideH)
        assertThat(margin.width).isWithin(0.01f).of(slideW * 0.5f)
    }

    @Test
    fun expandBottom50_alignsSlideAndMarginRectsExactlyInWorldUnits() {
        val slideW = WorldUnits.A4_WIDTH_UNITS
        val slideH = WorldUnits.A4_HEIGHT_UNITS

        val layout = PdfPageLayoutMath.computeLayout(slideW, slideH, PdfMarginExpansionMode.EXPAND_BOTTOM_50)

        assertThat(layout.mode).isEqualTo(PdfMarginExpansionMode.EXPAND_BOTTOM_50)
        assertThat(layout.marginRightUnits).isWithin(0.01f).of(0f)
        assertThat(layout.marginBottomUnits).isWithin(0.01f).of(slideH * 0.5f)
        assertThat(layout.totalWidthUnits).isWithin(0.01f).of(slideW)
        assertThat(layout.totalHeightUnits).isWithin(0.01f).of(slideH * 1.5f)

        val margin = layout.marginRect!!
        // Zero-gap exact seam between slide bottom edge and margin top edge
        assertThat(margin.left).isWithin(0.01f).of(0f)
        assertThat(margin.top).isWithin(0.01f).of(layout.slideRect.bottom)
        assertThat(margin.right).isWithin(0.01f).of(slideW)
        assertThat(margin.bottom).isWithin(0.01f).of(layout.totalHeightUnits)
        assertThat(margin.height).isWithin(0.01f).of(slideH * 0.5f)
    }

    @Test
    fun pdfPointsToWorldUnitsRoundTrip_matchesPhysicalA4() {
        val a4WidthPt = 595.2756f
        val a4HeightPt = 841.8898f

        val wUnits = PdfPageLayoutMath.pointsToWorldUnits(a4WidthPt)
        val hUnits = PdfPageLayoutMath.pointsToWorldUnits(a4HeightPt)

        assertThat(wUnits).isWithin(0.1f).of(WorldUnits.A4_WIDTH_UNITS)
        assertThat(hUnits).isWithin(0.1f).of(WorldUnits.A4_HEIGHT_UNITS)
        assertThat(PdfPageLayoutMath.worldUnitsToPoints(wUnits)).isWithin(0.05f).of(a4WidthPt)
        assertThat(PdfPageLayoutMath.worldUnitsToPoints(hUnits)).isWithin(0.05f).of(a4HeightPt)
    }
}
