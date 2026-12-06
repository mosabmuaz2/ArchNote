package com.archnote.core.data

import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.database.entity.StampEntity
import com.archnote.core.domain.EngineeringStamp
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.GeometryStrokeFactory
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.StampLibrary
import kotlinx.serialization.json.Json

/** Room <-> domain mapping for [EngineeringStamp]. */
internal object StampMapping {
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeParams(params: StampParams): String =
        json.encodeToString(StampParams.serializer(), params)

    fun decodeParams(raw: String): StampParams =
        runCatching { json.decodeFromString(StampParams.serializer(), raw) }
            .getOrDefault(StampParams())

    fun toEntity(pageId: String, stamp: EngineeringStamp): StampEntity = StampEntity(
        id = stamp.id,
        pageId = pageId,
        zIndex = stamp.zIndex,
        kind = stamp.kind.name,
        anchorX = stamp.anchor.x,
        anchorY = stamp.anchor.y,
        rotationDeg = stamp.rotationDeg,
        scale = stamp.scale,
        mirrored = stamp.mirrored,
        paramsJson = encodeParams(stamp.params),
        colorArgb = stamp.trueColorArgb,
        bboxLeft = stamp.bounds.xMin,
        bboxTop = stamp.bounds.yMin,
        bboxRight = stamp.bounds.xMax,
        bboxBottom = stamp.bounds.yMax,
        updatedAt = stamp.updatedAt,
    )

    fun toDomain(entity: StampEntity, brushRegistry: BrushRegistry): EngineeringStamp? {
        val kind = runCatching { StampKind.valueOf(entity.kind) }.getOrNull() ?: return null
        val params = decodeParams(entity.paramsJson)
        val anchor = Point2D(entity.anchorX, entity.anchorY)
        val polylines = StampLibrary.worldPolylines(
            kind = kind,
            anchor = anchor,
            rotationDeg = entity.rotationDeg,
            scale = entity.scale,
            mirrored = entity.mirrored,
            params = params,
        )
        val strokes = GeometryStrokeFactory.createStampStrokes(
            polylines = polylines,
            brushKind = params.brushKind,
            lineStyle = params.lineStyle,
            trueColorArgb = entity.colorArgb,
            baseSizeUnits = params.sizeUnits,
            brushRegistry = brushRegistry,
        )
        val fallbackBox = if (kind == StampKind.MATH_FORMULA_CARD) {
            val wb = StampLibrary.worldBounds(
                kind = kind,
                anchor = anchor,
                rotationDeg = entity.rotationDeg,
                scale = entity.scale,
                mirrored = entity.mirrored,
                params = params,
            )
            ImmutableBox.fromTwoPoints(ImmutableVec(wb.left, wb.top), ImmutableVec(wb.right, wb.bottom))
        } else {
            ImmutableBox.fromTwoPoints(
                ImmutableVec(entity.bboxLeft, entity.bboxTop),
                ImmutableVec(entity.bboxRight, entity.bboxBottom),
            )
        }
        val box = GeometryStrokeFactory.unionBounds(strokes, fallbackBox)
        return EngineeringStamp(
            id = entity.id,
            zIndex = entity.zIndex,
            bounds = box,
            kind = kind,
            anchor = anchor,
            rotationDeg = entity.rotationDeg,
            scale = entity.scale,
            mirrored = entity.mirrored,
            params = params,
            trueColorArgb = entity.colorArgb,
            render = strokes,
            updatedAt = entity.updatedAt,
        )
    }
}
