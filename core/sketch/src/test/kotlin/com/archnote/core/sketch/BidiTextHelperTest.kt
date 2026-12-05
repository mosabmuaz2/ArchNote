package com.archnote.core.sketch

import com.archnote.core.model.TextBoxFontStyle
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class BidiTextHelperTest {

    @Test
    fun arabicParagraphDetectedAsRtl() {
        val dir = BidiTextHelper.detectParagraphDirection("الخرسانة المسلحة fₖ = 30 N/mm²")
        assertThat(dir).isEqualTo(ParagraphDirection.RTL)
    }

    @Test
    fun germanAndEnglishParagraphsDetectedAsLtr() {
        val de = BidiTextHelper.detectParagraphDirection("Druckfestigkeit fₖ = 30 N/mm²")
        val en = BidiTextHelper.detectParagraphDirection("Reinforced concrete beam")
        assertThat(de).isEqualTo(ParagraphDirection.LTR)
        assertThat(en).isEqualTo(ParagraphDirection.LTR)
    }

    @Test
    fun leadingBulletsNumbersAndPunctuationSkipToFirstStrongChar() {
        val rtlNumbered = BidiTextHelper.detectParagraphDirection("1. • قوة F = 5 kN")
        val ltrNumbered = BidiTextHelper.detectParagraphDirection("2) - Biegemoment M = 12 kNm")
        val emptyOrSymbols = BidiTextHelper.detectParagraphDirection("123 --- ... !!")

        assertThat(rtlNumbered).isEqualTo(ParagraphDirection.RTL)
        assertThat(ltrNumbered).isEqualTo(ParagraphDirection.LTR)
        assertThat(emptyOrSymbols).isEqualTo(ParagraphDirection.LTR)
    }

    @Test
    fun mixedMultiParagraphDocumentResolvesEachParagraphIndependently() {
        val doc = """
            الخرسانة المسلحة = Stahlbeton
            Druckfestigkeit fₖ = 30 N/mm²
            • Bending moment diagram
        """.trimIndent()

        val dirs = BidiTextHelper.detectParagraphDirections(doc)
        assertThat(dirs).containsExactly(
            ParagraphDirection.RTL,
            ParagraphDirection.LTR,
            ParagraphDirection.LTR,
        ).inOrder()
        assertThat(BidiTextHelper.detectDocumentDirection(doc)).isEqualTo(ParagraphDirection.RTL)
    }

    @Test
    fun bulletListToggleAddsAndRemovesPrefixesCleanly() {
        val plain = "Beton C30/37\nالخرسانة"
        val bulleted = BidiTextHelper.toggleBulletList(plain)
        assertThat(bulleted).isEqualTo("• Beton C30/37\n• الخرسانة")
        assertThat(BidiTextHelper.isBulletList(bulleted)).isTrue()

        val unbulleted = BidiTextHelper.toggleBulletList(bulleted)
        assertThat(unbulleted).isEqualTo(plain)
        assertThat(BidiTextHelper.isBulletList(unbulleted)).isFalse()
    }

    @Test
    fun fontStyleEncodeDecodePreservesBoldAndItalic() {
        assertThat(TextBoxFontStyle.decode("default")).isEqualTo(TextBoxFontStyle.Style("default", bold = false, italic = false))
        val bi = TextBoxFontStyle.encode(bold = true, italic = true)
        assertThat(TextBoxFontStyle.decode(bi)).isEqualTo(TextBoxFontStyle.Style("default", bold = true, italic = true))
        val bOnly = TextBoxFontStyle.encode(bold = true, italic = false)
        assertThat(TextBoxFontStyle.decode(bOnly)).isEqualTo(TextBoxFontStyle.Style("default", bold = true, italic = false))
    }

    @Test
    fun textBoxHitTestAndRotatedWidthResizePreserveLeftEdge() {
        val frame = TextBoxFrame(x = 200f, y = 300f, width = 500f, height = 120f, rotationDeg = 30f)
        assertThat(TextBoxGeometry.hitTestWorld(frame, Point2D(450f, 360f))).isTrue()
        assertThat(TextBoxGeometry.hitTestWorld(frame, Point2D(50f, 50f))).isFalse()

        val handlesBefore = TextBoxGeometry.widthResizeHandles(frame)
        val leftBefore = handlesBefore[0]
        val rightBefore = handlesBefore[1]
        // Pull right handle further out by +200 units along the 30-degree X axis
        val rad = Math.toRadians(30.0)
        val targetRight = Point2D(
            rightBefore.x + (200.0 * kotlin.math.cos(rad)).toFloat(),
            rightBefore.y + (200.0 * kotlin.math.sin(rad)).toFloat(),
        )
        val resized = TextBoxGeometry.resizeWidthByHandle(
            frame = frame,
            isRightHandle = true,
            targetWorld = targetRight,
        )
        assertThat(abs(resized.width - 700f)).isLessThan(1e-2f)
        val leftAfter = TextBoxGeometry.widthResizeHandles(resized)[0]
        assertThat(abs(leftAfter.x - leftBefore.x)).isLessThan(1e-2f)
        assertThat(abs(leftAfter.y - leftBefore.y)).isLessThan(1e-2f)
    }
}
