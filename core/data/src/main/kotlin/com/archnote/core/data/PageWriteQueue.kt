package com.archnote.core.data

import com.archnote.core.common.Clock
import com.archnote.core.common.DefaultDispatcher
import com.archnote.core.common.IoDispatcher
import com.archnote.core.database.dao.PageContentDao
import com.archnote.core.database.entity.StrokeEntity
import com.archnote.core.domain.EngineeringStamp
import com.archnote.core.domain.InkStroke
import com.archnote.core.domain.PageDiff
import com.archnote.core.domain.PlacedImage
import com.archnote.core.domain.StickyNoteElement
import com.archnote.core.domain.TextBox
import com.archnote.core.domain.VectorShape
import com.archnote.core.ink.StrokeCodec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single-consumer durability write queue (PROJECT_SPEC §4.9).
 * Coalesces consecutive diffs within 100 ms into one atomic Room transaction on Dispatchers.IO,
 * meeting the <= 500 ms stroke durability SLA without relying on ViewModel.onCleared.
 */
@Singleton
class PageWriteQueue @Inject constructor(
    private val pageContentDao: PageContentDao,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val clock: Clock,
) {
    private sealed interface Command {
        data class Enqueue(val diff: PageDiff) : Command
        data class Flush(val done: CompletableDeferred<Unit>) : Command
    }

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val channel = Channel<Command>(Channel.UNLIMITED)

    init {
        scope.launch {
            processLoop()
        }
    }

    fun enqueue(diff: PageDiff) {
        if (diff.isEmpty) return
        channel.trySend(Command.Enqueue(diff))
    }

    suspend fun flush() {
        val done = CompletableDeferred<Unit>()
        channel.trySend(Command.Flush(done))
        done.await()
    }

    private suspend fun processLoop() {
        val pendingByPage = LinkedHashMap<String, MutablePageBatch>()
        while (true) {
            val first = channel.receive()
            var flushWaiter: CompletableDeferred<Unit>? = null
            when (first) {
                is Command.Enqueue -> mergeIntoBatch(pendingByPage, first.diff)
                is Command.Flush -> flushWaiter = first.done
            }

            if (flushWaiter == null) {
                // Short coalescing window (<= 100 ms) so rapid edits commit in one SQLite transaction
                delay(COALESCE_WINDOW_MS)
            }

            while (true) {
                val next = channel.tryReceive().getOrNull() ?: break
                when (next) {
                    is Command.Enqueue -> mergeIntoBatch(pendingByPage, next.diff)
                    is Command.Flush -> {
                        flushWaiter?.complete(Unit)
                        flushWaiter = next.done
                    }
                }
            }

            if (pendingByPage.isNotEmpty()) {
                val batches = pendingByPage.values.toList()
                pendingByPage.clear()
                for (batch in batches) {
                    persistBatch(batch)
                }
            }
            flushWaiter?.complete(Unit)
        }
    }

    private fun mergeIntoBatch(
        map: MutableMap<String, MutablePageBatch>,
        diff: PageDiff,
    ) {
        val batch = map.getOrPut(diff.pageId) { MutablePageBatch(diff.pageId, diff.nextZIndex) }
        batch.nextZIndex = maxOf(batch.nextZIndex, diff.nextZIndex)

        for (removedId in diff.removedStrokeIds) {
            batch.upserts.remove(removedId)
            batch.deletes.add(removedId)
        }
        for (added in diff.addedStrokes) {
            batch.deletes.remove(added.id)
            batch.upserts[added.id] = added
        }
        for (updated in diff.updatedStrokes) {
            batch.deletes.remove(updated.id)
            batch.upserts[updated.id] = updated
        }
        for (removedId in diff.removedShapeIds) {
            batch.shapeUpserts.remove(removedId)
            batch.shapeDeletes.add(removedId)
        }
        for (shape in diff.addedShapes + diff.updatedShapes) {
            batch.shapeDeletes.remove(shape.id)
            batch.shapeUpserts[shape.id] = shape
        }
        for (removedId in diff.removedStampIds) {
            batch.stampUpserts.remove(removedId)
            batch.stampDeletes.add(removedId)
        }
        for (stamp in diff.addedStamps + diff.updatedStamps) {
            batch.stampDeletes.remove(stamp.id)
            batch.stampUpserts[stamp.id] = stamp
        }
        for (removedId in diff.removedImageIds) {
            batch.imageUpserts.remove(removedId)
            batch.imageDeletes.add(removedId)
        }
        for (img in diff.addedImages + diff.updatedImages) {
            batch.imageDeletes.remove(img.id)
            batch.imageUpserts[img.id] = img
        }
        for (removedId in diff.removedTextBoxIds) {
            batch.textBoxUpserts.remove(removedId)
            batch.textBoxDeletes.add(removedId)
        }
        for (tb in diff.addedTextBoxes + diff.updatedTextBoxes) {
            batch.textBoxDeletes.remove(tb.id)
            batch.textBoxUpserts[tb.id] = tb
        }
        for (removedId in diff.removedStickyNoteIds) {
            batch.stickyNoteUpserts.remove(removedId)
            batch.stickyNoteDeletes.add(removedId)
        }
        for (sn in diff.addedStickyNotes + diff.updatedStickyNotes) {
            batch.stickyNoteDeletes.remove(sn.id)
            batch.stickyNoteUpserts[sn.id] = sn
        }
    }

    private suspend fun persistBatch(batch: MutablePageBatch) {
        val (entities, shapeEntities, stampEntities) = withContext(defaultDispatcher) {
            Triple(
                batch.upserts.values.map { stroke -> stroke.toEntity(batch.pageId) },
                batch.shapeUpserts.values.map { ShapeMapping.toEntity(batch.pageId, it) },
                batch.stampUpserts.values.map { StampMapping.toEntity(batch.pageId, it) },
            )
        }
        val (imageEntities, textBoxEntities, stickyNoteEntities) = withContext(defaultDispatcher) {
            Triple(
                batch.imageUpserts.values.map { ImageMapping.toEntity(batch.pageId, it) },
                batch.textBoxUpserts.values.map { TextBoxMapping.toEntity(batch.pageId, it) },
                batch.stickyNoteUpserts.values.map { StickyNoteMapping.toEntity(batch.pageId, it) },
            )
        }
        withContext(ioDispatcher) {
            pageContentDao.applyContentDiff(
                pageId = batch.pageId,
                strokesToUpsert = entities,
                strokeIdsToDelete = batch.deletes.toList(),
                shapesToUpsert = shapeEntities,
                shapeIdsToDelete = batch.shapeDeletes.toList(),
                stampsToUpsert = stampEntities,
                stampIdsToDelete = batch.stampDeletes.toList(),
                imagesToUpsert = imageEntities,
                imageIdsToDelete = batch.imageDeletes.toList(),
                textBoxesToUpsert = textBoxEntities,
                textBoxIdsToDelete = batch.textBoxDeletes.toList(),
                stickyNotesToUpsert = stickyNoteEntities,
                stickyNoteIdsToDelete = batch.stickyNoteDeletes.toList(),
                nextZIndex = batch.nextZIndex,
                now = clock.nowMillis(),
            )
        }
    }

    private fun InkStroke.toEntity(pageId: String): StrokeEntity = StrokeEntity(
        id = id,
        pageId = pageId,
        layer = layer.name,
        zIndex = zIndex,
        brushKind = brushKind.name,
        brushFamilyId = brushFamilyId,
        colorArgb = trueColorArgb,
        sizeUnits = sizeUnits,
        epsilon = epsilon,
        lineStyle = lineStyle.name,
        inputs = StrokeCodec.encodeInputs(stroke.inputs),
        bboxLeft = bounds.xMin,
        bboxTop = bounds.yMin,
        bboxRight = bounds.xMax,
        bboxBottom = bounds.yMax,
        createdAt = createdAt,
    )

    private class MutablePageBatch(
        val pageId: String,
        var nextZIndex: Long,
        val upserts: LinkedHashMap<String, InkStroke> = LinkedHashMap(),
        val deletes: LinkedHashSet<String> = LinkedHashSet(),
        val shapeUpserts: LinkedHashMap<String, VectorShape> = LinkedHashMap(),
        val shapeDeletes: LinkedHashSet<String> = LinkedHashSet(),
        val stampUpserts: LinkedHashMap<String, EngineeringStamp> = LinkedHashMap(),
        val stampDeletes: LinkedHashSet<String> = LinkedHashSet(),
        val imageUpserts: LinkedHashMap<String, PlacedImage> = LinkedHashMap(),
        val imageDeletes: LinkedHashSet<String> = LinkedHashSet(),
        val textBoxUpserts: LinkedHashMap<String, TextBox> = LinkedHashMap(),
        val textBoxDeletes: LinkedHashSet<String> = LinkedHashSet(),
        val stickyNoteUpserts: LinkedHashMap<String, StickyNoteElement> = LinkedHashMap(),
        val stickyNoteDeletes: LinkedHashSet<String> = LinkedHashSet(),
    )

    companion object {
        private const val COALESCE_WINDOW_MS = 80L
    }
}
