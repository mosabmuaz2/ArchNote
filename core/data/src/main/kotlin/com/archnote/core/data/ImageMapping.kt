package com.archnote.core.data

import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.database.entity.ImageEntity
import com.archnote.core.domain.PlacedImage
import com.archnote.core.sketch.ImageCrop
import com.archnote.core.sketch.ImageFrame
import com.archnote.core.sketch.ImageGeometry
import com.archnote.core.sketch.Point2D
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Room <-> domain mapping for [PlacedImage] (crop_path holds little-endian float32 pairs). */
internal object ImageMapping {
    fun encodeCropPath(points: List<Point2D>?): ByteArray? {
        if (points.isNullOrEmpty()) return null
        val buf = ByteBuffer.allocate(points.size * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (p in points) {
            buf.putFloat(p.x)
            buf.putFloat(p.y)
        }
        return buf.array()
    }

    fun decodeCropPath(bytes: ByteArray?): List<Point2D>? {
        if (bytes == null || bytes.size < 24) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return List(bytes.size / 8) { Point2D(buf.getFloat(), buf.getFloat()) }
    }

    fun toEntity(pageId: String, image: PlacedImage): ImageEntity = ImageEntity(
        id = image.id,
        pageId = pageId,
        zIndex = image.zIndex,
        mediaSha256 = image.mediaSha256,
        x = image.x,
        y = image.y,
        width = image.width,
        height = image.height,
        rotationDeg = image.rotationDeg,
        cropLeft = image.crop.left,
        cropTop = image.crop.top,
        cropRight = image.crop.right,
        cropBottom = image.crop.bottom,
        cropPath = encodeCropPath(image.crop.freehandPolygon),
        updatedAt = image.updatedAt,
    )

    fun toDomain(entity: ImageEntity, filePath: String): PlacedImage {
        val frame = ImageFrame(entity.x, entity.y, entity.width, entity.height, entity.rotationDeg)
        val b = ImageGeometry.worldBounds(frame)
        val box = ImmutableBox.fromTwoPoints(ImmutableVec(b.left, b.top), ImmutableVec(b.right, b.bottom))
        val crop = ImageCrop(
            left = entity.cropLeft.coerceIn(0f, 0.96f),
            top = entity.cropTop.coerceIn(0f, 0.96f),
            right = entity.cropRight.coerceIn(0.04f, 1f),
            bottom = entity.cropBottom.coerceIn(0.04f, 1f),
            freehandPolygon = decodeCropPath(entity.cropPath),
        )
        return PlacedImage(
            id = entity.id,
            zIndex = entity.zIndex,
            bounds = box,
            mediaSha256 = entity.mediaSha256,
            filePath = filePath,
            x = entity.x,
            y = entity.y,
            width = entity.width,
            height = entity.height,
            rotationDeg = entity.rotationDeg,
            crop = crop,
            updatedAt = entity.updatedAt,
        )
    }
}
