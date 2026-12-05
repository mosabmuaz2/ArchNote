package com.archnote.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ClipPoint(
    val x: Float,
    val y: Float,
)

@Serializable
data class ClipStroke(
    val brushKind: BrushKind,
    val brushFamilyId: String,
    val trueColorArgb: Int,
    val sizeUnits: Float,
    val epsilon: Float,
    val lineStyle: LineStyle,
    val layer: InkLayer,
    val zOrder: Long,
    val inputsBase64: String,
)

@Serializable
data class ClipShape(
    val kind: ShapeKind,
    val controlPoints: List<ClipPoint>,
    val rotationDeg: Float,
    val brushKind: BrushKind,
    val trueColorArgb: Int,
    val sizeUnits: Float,
    val lineStyle: LineStyle,
    val fillArgb: Int? = null,
    val arrowHeadUnits: Float? = null,
    val zOrder: Long,
)

@Serializable
data class ClipStamp(
    val kind: StampKind,
    val anchorX: Float,
    val anchorY: Float,
    val rotationDeg: Float,
    val scale: Float,
    val mirrored: Boolean,
    val params: StampParams,
    val trueColorArgb: Int,
    val zOrder: Long,
)

@Serializable
data class ClipImage(
    val mediaSha256: String,
    val filePath: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val cropPolygon: List<ClipPoint>? = null,
    val zOrder: Long,
)

@Serializable
data class ClipTextBox(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val text: String,
    val fontKey: String,
    val fontSizeUnits: Float,
    val colorArgb: Int,
    val alignment: TextBoxAlignment,
    val directionMode: TextBoxDirectionMode,
    val zOrder: Long,
)

/**
 * Structured mixed-object clipboard payload v1 for cross-page and cross-notebook copy/cut/paste.
 */
@Serializable
data class ClipboardPayload(
    val version: Int = 1,
    val boundsLeft: Float,
    val boundsTop: Float,
    val boundsRight: Float,
    val boundsBottom: Float,
    val strokes: List<ClipStroke> = emptyList(),
    val shapes: List<ClipShape> = emptyList(),
    val stamps: List<ClipStamp> = emptyList(),
    val images: List<ClipImage> = emptyList(),
    val textBoxes: List<ClipTextBox> = emptyList(),
) {
    val itemCount: Int
        get() = strokes.size + shapes.size + stamps.size + images.size + textBoxes.size

    val isEmpty: Boolean
        get() = itemCount == 0
}
