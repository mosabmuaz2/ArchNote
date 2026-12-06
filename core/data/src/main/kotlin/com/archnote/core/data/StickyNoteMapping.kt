package com.archnote.core.data

import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.database.entity.StickyNoteEntity
import com.archnote.core.domain.StickyNoteElement
import com.archnote.core.model.StickyNoteColor
import com.archnote.core.sketch.TextBoxFrame
import com.archnote.core.sketch.TextBoxGeometry

internal object StickyNoteMapping {
    fun toEntity(pageId: String, note: StickyNoteElement): StickyNoteEntity = StickyNoteEntity(
        id = note.id,
        pageId = pageId,
        zIndex = note.zIndex,
        x = note.x,
        y = note.y,
        width = note.width,
        height = note.height,
        rotationDeg = note.rotationDeg,
        text = note.text,
        colorKey = note.color.name,
        fontSizeUnits = note.fontSizeUnits,
        updatedAt = note.updatedAt,
    )

    fun toDomain(entity: StickyNoteEntity): StickyNoteElement {
        val frame = TextBoxFrame(
            x = entity.x,
            y = entity.y,
            width = entity.width,
            height = entity.height,
            rotationDeg = entity.rotationDeg,
        )
        val b = TextBoxGeometry.worldBounds(frame)
        return StickyNoteElement(
            id = entity.id,
            zIndex = entity.zIndex,
            bounds = ImmutableBox.fromTwoPoints(ImmutableVec(b.left, b.top), ImmutableVec(b.right, b.bottom)),
            x = entity.x,
            y = entity.y,
            width = entity.width,
            height = entity.height,
            rotationDeg = entity.rotationDeg,
            text = entity.text,
            color = runCatching { StickyNoteColor.valueOf(entity.colorKey) }
                .getOrDefault(StickyNoteColor.YELLOW),
            fontSizeUnits = entity.fontSizeUnits,
            updatedAt = entity.updatedAt,
        )
    }
}
