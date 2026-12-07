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

    fun toDomain(e: ShapeEntity, brushRegistry: BrushRegistry): VectorShape? = runCatching {
        val kind = runCatching { ShapeKind.valueOf(e.kind) }.getOrNull() ?: return@runCatching null
        val points = decodePoints(e.controlPoints)
        if (!ShapeGeometry.isValidPointCount(kind, points.size)) return@runCatching null
        if (points.any { !it.x.isFinite() || !it.y.isFinite() }) return@runCatching null
        val safeArrowHead = e.arrowHeadUnits?.takeIf { it.isFinite() && it > 0f }
        val brushKind = runCatching { BrushKind.valueOf(e.brushKind) }.getOrDefault(BrushKind.FINELINER)
        val lineStyle = runCatching { LineStyle.valueOf(e.lineStyle) }.getOrDefault(LineStyle.SOLID)
        val safeSize = if (e.sizeUnits.isFinite() && e.sizeUnits > 0f) e.sizeUnits else 5f
        val brush = brushRegistry.createBrush(brushKind, lineStyle, e.colorArgb, safeSize).second
        val poly = ShapeGeometry.polyline(kind, points, safeArrowHead)
        if (poly.isEmpty()) return@runCatching null
        val render = GeometryStrokeFactory.createPolylineStroke(poly, brush)
        val raw = render.shape.computeBoundingBox()
        val box = if (raw != null && raw.xMin.isFinite() && raw.yMin.isFinite() && raw.xMax.isFinite() && raw.yMax.isFinite()) {
            ImmutableBox.fromTwoPoints(ImmutableVec(raw.xMin, raw.yMin), ImmutableVec(raw.xMax, raw.yMax))
        } else {
            val l = if (e.bboxLeft.isFinite()) e.bboxLeft else 0f
            val t = if (e.bboxTop.isFinite()) e.bboxTop else 0f
            val r = if (e.bboxRight.isFinite()) e.bboxRight else l + 1f
            val b = if (e.bboxBottom.isFinite()) e.bboxBottom else t + 1f
            ImmutableBox.fromTwoPoints(ImmutableVec(l, t), ImmutableVec(r, b))
        }
        VectorShape(
            id = e.id,
            zIndex = e.zIndex,
            bounds = box,
            kind = kind,
            controlPoints = points,
            rotationDeg = if (e.rotationDeg.isFinite()) e.rotationDeg else 0f,
            brushKind = brushKind,
            trueColorArgb = e.colorArgb,
            sizeUnits = safeSize,
            lineStyle = lineStyle,
            fillArgb = e.fillArgb,
            arrowHeadUnits = safeArrowHead,
            render = render,
            updatedAt = e.updatedAt,
        )
    }.getOrNull()
}
