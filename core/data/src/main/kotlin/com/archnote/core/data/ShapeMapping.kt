package com.archnote.core.data

import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.database.entity.ShapeEntity
import com.archnote.core.domain.VectorShape
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.GeometryStrokeFactory
import com.archnote.core.model.BrushKind
import com.archnote.core.model.LineStyle
import com.archnote.core.model.ShapeKind
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.ShapeGeometry
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Room <-> domain mapping for [VectorShape] (control points are stored bit-identically as float32 pairs). */
internal object ShapeMapping {
    fun encodePoints(points: List<Point2D>): ByteArray {
        val buf = ByteBuffer.allocate(points.size * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (p in points) {
            buf.putFloat(p.x)
            buf.putFloat(p.y)
        }
        return buf.array()
    }

    fun decodePoints(bytes: ByteArray): List<Point2D> {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return List(bytes.size / 8) { Point2D(buf.getFloat(), buf.getFloat()) }
    }

    fun toEntity(pageId: String, s: VectorShape): ShapeEntity = ShapeEntity(
        id = s.id,
        pageId = pageId,
        zIndex = s.zIndex,
        kind = s.kind.name,
        controlPoints = encodePoints(s.controlPoints),
        rotationDeg = s.rotationDeg,
        brushKind = s.brushKind.name,
        colorArgb = s.trueColorArgb,
        sizeUnits = s.sizeUnits,
        lineStyle = s.lineStyle.name,
        fillArgb = s.fillArgb,
        arrowHeadUnits = s.arrowHeadUnits,
        bboxLeft = s.bounds.xMin,
        bboxTop = s.bounds.yMin,
        bboxRight = s.bounds.xMax,
        bboxBottom = s.bounds.yMax,
        updatedAt = s.updatedAt,
    )

    fun toDomain(e: ShapeEntity, brushRegistry: BrushRegistry): VectorShape? {
        val kind = runCatching { ShapeKind.valueOf(e.kind) }.getOrNull() ?: return null
        val points = decodePoints(e.controlPoints)
        if (points.size != ShapeGeometry.expectedPointCount(kind)) return null
        val brushKind = runCatching { BrushKind.valueOf(e.brushKind) }.getOrDefault(BrushKind.FINELINER)
        val lineStyle = runCatching { LineStyle.valueOf(e.lineStyle) }.getOrDefault(LineStyle.SOLID)
        val brush = brushRegistry.createBrush(brushKind, lineStyle, e.colorArgb, e.sizeUnits).second
        val render = GeometryStrokeFactory.createPolylineStroke(
            ShapeGeometry.polyline(kind, points, e.arrowHeadUnits),
            brush,
        )
        val raw = render.shape.computeBoundingBox()
        val box = if (raw != null) {
            ImmutableBox.fromTwoPoints(ImmutableVec(raw.xMin, raw.yMin), ImmutableVec(raw.xMax, raw.yMax))
        } else {
            ImmutableBox.fromTwoPoints(ImmutableVec(e.bboxLeft, e.bboxTop), ImmutableVec(e.bboxRight, e.bboxBottom))
        }
        return VectorShape(
            id = e.id,
            zIndex = e.zIndex,
            bounds = box,
            kind = kind,
            controlPoints = points,
            rotationDeg = e.rotationDeg,
            brushKind = brushKind,
            trueColorArgb = e.colorArgb,
            sizeUnits = e.sizeUnits,
            lineStyle = lineStyle,
            fillArgb = e.fillArgb,
            arrowHeadUnits = e.arrowHeadUnits,
            render = render,
            updatedAt = e.updatedAt,
        )
    }
}
