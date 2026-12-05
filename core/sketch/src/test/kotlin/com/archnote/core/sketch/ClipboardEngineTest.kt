package com.archnote.core.sketch

import com.archnote.core.model.BrushKind
import com.archnote.core.model.ClipImage
import com.archnote.core.model.ClipPoint
import com.archnote.core.model.ClipShape
import com.archnote.core.model.ClipStamp
import com.archnote.core.model.ClipStroke
import com.archnote.core.model.ClipTextBox
import com.archnote.core.model.ClipboardPayload
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.ShapeKind
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.TextBoxFontStyle
import com.archnote.core.model.WorldUnits
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class ClipboardEngineTest {

    private fun sampleMixedPayload(): ClipboardPayload = ClipboardPayload(
        version = 1,
        boundsLeft = 200f,
        boundsTop = 300f,
        boundsRight = 900f,
        boundsBottom = 800f,
        strokes = listOf(
            ClipStroke(
                brushKind = BrushKind.FOUNTAIN,
                brushFamilyId = "fountain_natural_v1",
                trueColorArgb = 0xFF1C1C1E.toInt(),
                sizeUnits = 6f,
                epsilon = 0.1f,
                lineStyle = LineStyle.SOLID,
                layer = InkLayer.INK,
                zOrder = 10L,
                inputsBase64 = "AQIDBA==",
            ),
        ),
        shapes = listOf(
            ClipShape(
                kind = ShapeKind.ARROW,
                controlPoints = listOf(ClipPoint(220f, 340f), ClipPoint(620f, 340f)),
                rotationDeg = 0f,
                brushKind = BrushKind.FINELINER,
                trueColorArgb = 0xFF2449A8.toInt(),
                sizeUnits = 3.5f,
                lineStyle = LineStyle.DASHED,
                arrowHeadUnits = 24f,
                zOrder = 12L,
            ),
        ),
        stamps = listOf(
            ClipStamp(
                kind = StampKind.FESTLAGER,
                anchorX = 300f,
                anchorY = 500f,
                rotationDeg = 0f,
                scale = 1f,
                mirrored = false,
                params = StampParams(brushKind = BrushKind.FINELINER, sizeUnits = 3.5f),
                trueColorArgb = 0xFF1C1C1E.toInt(),
                zOrder = 15L,
            ),
        ),
        images = listOf(
            ClipImage(
                mediaSha256 = "abc123",
                filePath = "/tmp/abc123.webp",
                x = 400f,
                y = 420f,
                width = 450f,
                height = 300f,
                rotationDeg = 0f,
                cropLeft = 0.1f,
                cropTop = 0.1f,
                cropRight = 0.9f,
                cropBottom = 0.9f,
                cropPolygon = null,
                zOrder = 8L,
            ),
        ),
        textBoxes = listOf(
            ClipTextBox(
                x = 240f,
                y = 650f,
                width = 640f,
                height = 130f,
                rotationDeg = 0f,
                text = "الخرسانة = Beton\nfₖ = 30 N/mm²",
                fontKey = TextBoxFontStyle.encode(bold = true),
                fontSizeUnits = 56f,
                colorArgb = 0xFFC62828.toInt(),
                alignment = TextBoxAlignment.AUTO,
                directionMode = TextBoxDirectionMode.AUTO,
                zOrder = 20L,
            ),
        ),
    )

    @Test
    fun mixedPayloadRoundTripsThroughJsonSerialization() {
        val original = sampleMixedPayload()
        val encoded = ClipboardEngine.serialize(original)
        val decoded = ClipboardEngine.deserialize(encoded)

        assertThat(decoded).isNotNull()
        assertThat(decoded).isEqualTo(original)
        assertThat(decoded!!.itemCount).isEqualTo(5)
    }

    @Test
    fun crossPageTranslationPreservesRelativeCoordinatesBetweenAllObjectTypes() {
        val original = sampleMixedPayload()
        // Bounds center is (550, 550); paste onto target viewport center (1200, 1500)
        val delta = ClipboardEngine.computePasteTranslation(
            payload = original,
            samePage = false,
            targetCenterWorld = Point2D(1200f, 1500f),
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        val shifted = ClipboardEngine.translatePayload(original, delta.x, delta.y)

        // New union center must equal (1200, 1500)
        val newCx = (shifted.boundsLeft + shifted.boundsRight) * 0.5f
        val newCy = (shifted.boundsTop + shifted.boundsBottom) * 0.5f
        assertThat(abs(newCx - 1200f)).isLessThan(1e-2f)
        assertThat(abs(newCy - 1500f)).isLessThan(1e-2f)

        // Relative displacement vector between Stamp anchor and TextBox top-left is unchanged!
        val origRelDx = original.textBoxes[0].x - original.stamps[0].anchorX
        val origRelDy = original.textBoxes[0].y - original.stamps[0].anchorY
        val newRelDx = shifted.textBoxes[0].x - shifted.stamps[0].anchorX
        val newRelDy = shifted.textBoxes[0].y - shifted.stamps[0].anchorY
        assertThat(abs(newRelDx - origRelDx)).isLessThan(1e-3f)
        assertThat(abs(newRelDy - origRelDy)).isLessThan(1e-3f)

        // Relative vector between Arrow endpoint and Image top-left is unchanged!
        val origShapeImgDx = original.images[0].x - original.shapes[0].controlPoints[1].x
        val newShapeImgDx = shifted.images[0].x - shifted.shapes[0].controlPoints[1].x
        assertThat(abs(newShapeImgDx - origShapeImgDx)).isLessThan(1e-3f)
    }

    @Test
    fun samePagePasteOffsetsBy5MmWithoutLeavingPage() {
        val original = sampleMixedPayload()
        val delta = ClipboardEngine.computePasteTranslation(
            payload = original,
            samePage = true,
            targetCenterWorld = Point2D(1050f, 1485f),
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
            samePageOffsetUnits = 50f,
        )
        assertThat(delta.x).isEqualTo(50f)
        assertThat(delta.y).isEqualTo(50f)
    }

    @Test
    fun zOrderReallocationPreservesRelativeLayerOrder() {
        val payload = sampleMixedPayload()
        val (zMap, nextZ) = ClipboardEngine.reallocateZIndices(payload, startingZ = 100L)

        // Sorted distinct zOrders in sampleMixedPayload: 8, 10, 12, 15, 20
        assertThat(zMap[8L]).isEqualTo(100L)
        assertThat(zMap[10L]).isEqualTo(101L)
        assertThat(zMap[12L]).isEqualTo(102L)
        assertThat(zMap[15L]).isEqualTo(103L)
        assertThat(zMap[20L]).isEqualTo(104L)
        assertThat(nextZ).isEqualTo(105L)
    }
}
