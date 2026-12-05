package com.archnote.core.data

import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.database.entity.TextBoxEntity
import com.archnote.core.domain.TextBox
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.sketch.TextBoxFrame
import com.archnote.core.sketch.TextBoxGeometry

/** Room <-> domain mapping for [TextBox] backed by `text_boxes` in Room v1. */
internal object TextBoxMapping {
    fun toEntity(pageId: String, box: TextBox): TextBoxEntity = TextBoxEntity(
        id = box.id,
        pageId = pageId,
        zIndex = box.zIndex,
        x = box.x,
        y = box.y,
        width = box.width,
        height = box.height,
        rotationDeg = box.rotationDeg,
        text = box.text,
        fontKey = box.fontKey,
        fontSizeUnits = box.fontSizeUnits,
        colorArgb = box.trueColorArgb,
        alignment = box.alignment.name,
        directionMode = box.directionMode.name,
        updatedAt = box.updatedAt,
    )

    fun toDomain(entity: TextBoxEntity): TextBox {
        val frame = TextBoxFrame(
            x = entity.x,
            y = entity.y,
            width = entity.width,
            height = entity.height,
            rotationDeg = entity.rotationDeg,
        )
        val b = TextBoxGeometry.worldBounds(frame)
        return TextBox(
            id = entity.id,
            zIndex = entity.zIndex,
            bounds = ImmutableBox.fromTwoPoints(ImmutableVec(b.left, b.top), ImmutableVec(b.right, b.bottom)),
            x = entity.x,
            y = entity.y,
            width = entity.width,
            height = entity.height,
            rotationDeg = entity.rotationDeg,
            text = entity.text,
            fontKey = entity.fontKey,
            fontSizeUnits = entity.fontSizeUnits,
            trueColorArgb = entity.colorArgb,
            alignment = runCatching { TextBoxAlignment.valueOf(entity.alignment) }
                .getOrDefault(TextBoxAlignment.AUTO),
            directionMode = runCatching { TextBoxDirectionMode.valueOf(entity.directionMode) }
                .getOrDefault(TextBoxDirectionMode.AUTO),
            updatedAt = entity.updatedAt,
        )
    }
}
