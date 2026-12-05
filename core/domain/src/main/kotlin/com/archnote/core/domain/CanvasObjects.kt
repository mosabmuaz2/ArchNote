package com.archnote.core.domain

import androidx.ink.geometry.ImmutableBox
import androidx.ink.strokes.Stroke
import com.archnote.core.model.BrushKind
import com.archnote.core.model.InkLayer
import com.archnote.core.model.LineStyle
import com.archnote.core.model.ShapeKind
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

data class PageContent(
    val strokes: PersistentList<InkStroke> = persistentListOf(),
    val shapes: PersistentList<VectorShape> = persistentListOf(),
) {
    val isEmpty: Boolean get() = strokes.isEmpty() && shapes.isEmpty()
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
) {
    val isEmpty: Boolean
        get() = addedStrokes.isEmpty() && removedStrokeIds.isEmpty() && updatedStrokes.isEmpty() &&
            addedShapes.isEmpty() && removedShapeIds.isEmpty() && updatedShapes.isEmpty()

    companion object {
        fun between(
            pageId: String,
            previous: PageContent,
            current: PageContent,
            nextZIndex: Long,
        ): PageDiff {
            val prevById = previous.strokes.associateBy { it.id }
            val currById = current.strokes.associateBy { it.id }

            val added = ArrayList<InkStroke>()
            val updated = ArrayList<InkStroke>()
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
                if (id !in currById) {
                    removed.add(id)
                }
            }

            val prevShapes = previous.shapes.associateBy { it.id }
            val currShapes = current.shapes.associateBy { it.id }
            val addedShapes = ArrayList<VectorShape>()
            val updatedShapes = ArrayList<VectorShape>()
            val removedShapes = ArrayList<ObjectId>()
            for ((id, curr) in currShapes) {
                val prev = prevShapes[id]
                if (prev == null) {
                    addedShapes.add(curr)
                } else if (prev !== curr && prev != curr) {
                    updatedShapes.add(curr)
                }
            }
            for (id in prevShapes.keys) {
                if (id !in currShapes) removedShapes.add(id)
            }

            return PageDiff(
                pageId = pageId,
                addedStrokes = added,
                removedStrokeIds = removed,
                updatedStrokes = updated,
                nextZIndex = nextZIndex,
                addedShapes = addedShapes,
                removedShapeIds = removedShapes,
                updatedShapes = updatedShapes,
            )
        }
    }
}
