package com.archnote.core.domain

import androidx.ink.geometry.ImmutableBox
import androidx.ink.strokes.Stroke
import com.archnote.core.model.BrushKind
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.ShapeKind
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import com.archnote.core.model.StickyNoteColor
import com.archnote.core.model.StickyNoteDefaults
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.sketch.ImageCrop
import com.archnote.core.sketch.Point2D
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf

typealias ObjectId = String

/**
 * Immutable canvas object hierarchy (PROJECT_SPEC §4.8, ADR-05).
 */
sealed interface CanvasObject {
    val id: ObjectId
    val zIndex: Long
    val bounds: ImmutableBox
}

data class InkStroke(
    override val id: ObjectId,
    override val zIndex: Long,
    override val bounds: ImmutableBox,
    val stroke: Stroke,
    val brushKind: BrushKind,
    val brushFamilyId: String,
    val trueColorArgb: Int,
    val sizeUnits: Float,
    val epsilon: Float,
    val lineStyle: LineStyle,
    val layer: InkLayer,
    val createdAt: Long,
) : CanvasObject

/**
 * Editable parametric vector shape (Phase 2A). [controlPoints] are the source of truth;
 * [render] is the derived, TRUE-colour stroke (ADR-09, Law D-1).
 */
data class VectorShape(
    override val id: ObjectId,
    override val zIndex: Long,
    override val bounds: ImmutableBox,
    val kind: ShapeKind,
    val controlPoints: List<Point2D>,
    val rotationDeg: Float,
    val brushKind: BrushKind,
    val trueColorArgb: Int,
    val sizeUnits: Float,
    val lineStyle: LineStyle,
    val fillArgb: Int?,
    val arrowHeadUnits: Float?,
    val render: Stroke,
    val updatedAt: Long,
) : CanvasObject

/**
 * Editable architectural / mechanics vector stamp (Phase 2B, ADR-09).
 * Parametric transform + params are source of truth; [render] holds synthesized TRUE-colour strokes.
 */
data class EngineeringStamp(
    override val id: ObjectId,
    override val zIndex: Long,
    override val bounds: ImmutableBox,
    val kind: StampKind,
    val anchor: Point2D,
    val rotationDeg: Float,
    val scale: Float,
    val mirrored: Boolean,
    val params: StampParams,
    val trueColorArgb: Int,
    val render: List<Stroke>,
    val updatedAt: Long,
) : CanvasObject

/**
 * Placed image (Phase 3A) referencing content-addressed media in `files/media/images/{sha256}.webp`.
 * [crop] holds normalized `[0, 1]` bounds + optional freehand clip polygon (original pixels retained).
 */
data class PlacedImage(
    override val id: ObjectId,
    override val zIndex: Long,
    override val bounds: ImmutableBox,
    val mediaSha256: String,
    val filePath: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val crop: ImageCrop = ImageCrop(),
    val updatedAt: Long,
) : CanvasObject

/**
 * Editable bilingual RTL/LTR text box persisted in Room `text_boxes` (Phase 3B, ADR-09).
 */
data class TextBox(
    override val id: ObjectId,
    override val zIndex: Long,
    override val bounds: ImmutableBox,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val text: String,
    val fontKey: String,
    val fontSizeUnits: Float,
    val trueColorArgb: Int,
    val alignment: TextBoxAlignment,
    val directionMode: TextBoxDirectionMode,
    val updatedAt: Long,
) : CanvasObject

/**
 * Movable, resizable pastel engineering sticky note persisted in Room `sticky_notes` (Phase 5D).
 */
data class StickyNoteElement(
    override val id: ObjectId,
    override val zIndex: Long,
    override val bounds: ImmutableBox,
    val x: Float,
    val y: Float,
    val width: Float = StickyNoteDefaults.DEFAULT_WIDTH_UNITS,
    val height: Float = StickyNoteDefaults.DEFAULT_HEIGHT_UNITS,
    val rotationDeg: Float = 0f,
    val text: String = "",
    val color: StickyNoteColor = StickyNoteColor.YELLOW,
    val fontSizeUnits: Float = StickyNoteDefaults.DEFAULT_FONT_SIZE_UNITS,
    val updatedAt: Long,
) : CanvasObject

data class PageContent(
    val strokes: PersistentList<InkStroke> = persistentListOf(),
    val shapes: PersistentList<VectorShape> = persistentListOf(),
    val stamps: PersistentList<EngineeringStamp> = persistentListOf(),
    val images: PersistentList<PlacedImage> = persistentListOf(),
    val textBoxes: PersistentList<TextBox> = persistentListOf(),
    val stickyNotes: PersistentList<StickyNoteElement> = persistentListOf(),
) {
    val isEmpty: Boolean
        get() = strokes.isEmpty() && shapes.isEmpty() && stamps.isEmpty() &&
            images.isEmpty() && textBoxes.isEmpty() && stickyNotes.isEmpty()
}

data class PageDiff(
    val pageId: String,
    val addedStrokes: List<InkStroke> = emptyList(),
    val removedStrokeIds: List<ObjectId> = emptyList(),
    val updatedStrokes: List<InkStroke> = emptyList(),
    val nextZIndex: Long,
    val addedShapes: List<VectorShape> = emptyList(),
    val removedShapeIds: List<ObjectId> = emptyList(),
    val updatedShapes: List<VectorShape> = emptyList(),
    val addedStamps: List<EngineeringStamp> = emptyList(),
    val removedStampIds: List<ObjectId> = emptyList(),
    val updatedStamps: List<EngineeringStamp> = emptyList(),
    val addedImages: List<PlacedImage> = emptyList(),
    val removedImageIds: List<ObjectId> = emptyList(),
    val updatedImages: List<PlacedImage> = emptyList(),
    val addedTextBoxes: List<TextBox> = emptyList(),
    val removedTextBoxIds: List<ObjectId> = emptyList(),
    val updatedTextBoxes: List<TextBox> = emptyList(),
    val addedStickyNotes: List<StickyNoteElement> = emptyList(),
    val removedStickyNoteIds: List<ObjectId> = emptyList(),
    val updatedStickyNotes: List<StickyNoteElement> = emptyList(),
) {
    val isEmpty: Boolean
        get() = addedStrokes.isEmpty() && removedStrokeIds.isEmpty() && updatedStrokes.isEmpty() &&
            addedShapes.isEmpty() && removedShapeIds.isEmpty() && updatedShapes.isEmpty() &&
            addedStamps.isEmpty() && removedStampIds.isEmpty() && updatedStamps.isEmpty() &&
            addedImages.isEmpty() && removedImageIds.isEmpty() && updatedImages.isEmpty() &&
            addedTextBoxes.isEmpty() && removedTextBoxIds.isEmpty() && updatedTextBoxes.isEmpty() &&
            addedStickyNotes.isEmpty() && removedStickyNoteIds.isEmpty() && updatedStickyNotes.isEmpty()

    companion object {
        private fun <T : CanvasObject> diffLists(
            previous: List<T>,
            current: List<T>,
        ): Triple<List<T>, List<ObjectId>, List<T>> {
            val prevById = previous.associateBy { it.id }
            val currById = current.associateBy { it.id }
            val added = ArrayList<T>()
            val updated = ArrayList<T>()
            val removed = ArrayList<ObjectId>()
            for ((id, curr) in currById) {
                val prev = prevById[id]
                if (prev == null) {
                    added.add(curr)
                } else if (prev !== curr && prev != curr) {
                    updated.add(curr)
                }
            }
            for (id in prevById.keys) {
                if (id !in currById) removed.add(id)
            }
            return Triple(added, removed, updated)
        }

        fun between(
            pageId: String,
            previous: PageContent,
            current: PageContent,
            nextZIndex: Long,
        ): PageDiff {
            val (addedStrokes, removedStrokes, updatedStrokes) = diffLists(previous.strokes, current.strokes)
            val (addedShapes, removedShapes, updatedShapes) = diffLists(previous.shapes, current.shapes)
            val (addedStamps, removedStamps, updatedStamps) = diffLists(previous.stamps, current.stamps)
            val (addedImages, removedImages, updatedImages) = diffLists(previous.images, current.images)
            val (addedTextBoxes, removedTextBoxes, updatedTextBoxes) = diffLists(previous.textBoxes, current.textBoxes)
            val (addedStickyNotes, removedStickyNotes, updatedStickyNotes) = diffLists(
                previous.stickyNotes,
                current.stickyNotes,
            )

            return PageDiff(
                pageId = pageId,
                addedStrokes = addedStrokes,
                removedStrokeIds = removedStrokes,
                updatedStrokes = updatedStrokes,
                nextZIndex = nextZIndex,
                addedShapes = addedShapes,
                removedShapeIds = removedShapes,
                updatedShapes = updatedShapes,
                addedStamps = addedStamps,
                removedStampIds = removedStamps,
                updatedStamps = updatedStamps,
                addedImages = addedImages,
                removedImageIds = removedImages,
                updatedImages = updatedImages,
                addedTextBoxes = addedTextBoxes,
                removedTextBoxIds = removedTextBoxes,
                updatedTextBoxes = updatedTextBoxes,
                addedStickyNotes = addedStickyNotes,
                removedStickyNoteIds = removedStickyNotes,
                updatedStickyNotes = updatedStickyNotes,
            )
        }
    }
}
