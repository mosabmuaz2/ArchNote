package com.archnote.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.archnote.core.database.entity.ImageEntity
import com.archnote.core.database.entity.MediaEntity
import com.archnote.core.database.entity.NotebookEntity
import com.archnote.core.database.entity.OpenTabEntity
import com.archnote.core.database.entity.OutlineEntryEntity
import com.archnote.core.database.entity.PageEntity
import com.archnote.core.database.entity.PdfDocumentEntity
import com.archnote.core.database.entity.PenSlotEntity
import com.archnote.core.database.entity.RecognizedLineEntity
import com.archnote.core.database.entity.ShapeEntity
import com.archnote.core.database.entity.StampEntity
import com.archnote.core.database.entity.StickyNoteEntity
import com.archnote.core.database.entity.StrokeEntity
import com.archnote.core.database.entity.SubjectEntity
import com.archnote.core.database.entity.TextBoxEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY sort_order ASC, name ASC")
    fun observeAll(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects ORDER BY sort_order ASC, name ASC")
    suspend fun getAll(): List<SubjectEntity>

    @Query("SELECT COUNT(*) FROM subjects")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(subjects: List<SubjectEntity>)

    @Upsert
    suspend fun upsert(subject: SubjectEntity)

    @Query("UPDATE subjects SET name = :name, short_name = :shortName, updated_at = :now WHERE id = :subjectId")
    suspend fun rename(subjectId: String, name: String, shortName: String, now: Long)

    @Query("UPDATE subjects SET name = :name, short_name = :shortName, color_argb = :colorArgb, updated_at = :now WHERE id = :subjectId")
    suspend fun renameAndRecolor(subjectId: String, name: String, shortName: String, colorArgb: Int, now: Long)

    @Query("UPDATE subjects SET parent_id = NULL WHERE parent_id = :parentId")
    suspend fun clearParentReference(parentId: String)

    @Query("DELETE FROM subjects WHERE id = :subjectId")
    suspend fun deleteById(subjectId: String)
}

@Dao
interface NotebookDao {
    @Query("SELECT * FROM notebooks WHERE is_archived = 0 AND deleted_at IS NULL ORDER BY last_opened_at DESC")
    fun observeAllActive(): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM notebooks WHERE is_archived = 0 AND deleted_at IS NULL ORDER BY last_opened_at DESC")
    suspend fun getAllActive(): List<NotebookEntity>

    @Query("SELECT * FROM notebooks WHERE subject_id = :subjectId AND is_archived = 0 AND deleted_at IS NULL ORDER BY last_opened_at DESC")
    fun observeBySubject(subjectId: String): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM notebooks WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashed(): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM notebooks WHERE id = :notebookId")
    fun observeById(notebookId: String): Flow<NotebookEntity?>

    @Query("SELECT * FROM notebooks WHERE id = :notebookId")
    suspend fun getById(notebookId: String): NotebookEntity?

    @Query("SELECT COUNT(*) FROM notebooks")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(notebook: NotebookEntity)

    @Query("UPDATE notebooks SET title = :title, updated_at = :now WHERE id = :notebookId")
    suspend fun rename(notebookId: String, title: String, now: Long)

    @Query("UPDATE notebooks SET subject_id = :subjectId, updated_at = :now WHERE id = :notebookId")
    suspend fun updateSubjectId(notebookId: String, subjectId: String, now: Long)

    @Query("UPDATE notebooks SET subject_id = :targetSubjectId, updated_at = :now WHERE subject_id = :fromSubjectId")
    suspend fun reassignSubject(fromSubjectId: String, targetSubjectId: String, now: Long)

    @Query("UPDATE notebooks SET is_favorite = :isFavorite, updated_at = :now WHERE id = :notebookId")
    suspend fun updateFavorite(notebookId: String, isFavorite: Boolean, now: Long)

    @Query("UPDATE notebooks SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :notebookId")
    suspend fun softDelete(notebookId: String, deletedAt: Long)

    @Query("UPDATE notebooks SET deleted_at = NULL, updated_at = :now WHERE id = :notebookId")
    suspend fun restoreFromTrash(notebookId: String, now: Long)

    @Query("DELETE FROM notebooks WHERE deleted_at IS NOT NULL")
    suspend fun emptyTrash()

    @Query("UPDATE notebooks SET paper_type = :paperType, updated_at = :now WHERE id = :notebookId")
    suspend fun updatePaperType(notebookId: String, paperType: String, now: Long)

    @Query("UPDATE notebooks SET workspace_mode = :mode, updated_at = :now WHERE id = :notebookId")
    suspend fun updateWorkspaceMode(notebookId: String, mode: String, now: Long)

    @Query("UPDATE notebooks SET scrolling_direction = :direction, updated_at = :now WHERE id = :notebookId")
    suspend fun updateScrollingDirection(notebookId: String, direction: String, now: Long)

    @Query("UPDATE notebooks SET cover_style_id = :coverStyleId, updated_at = :now WHERE id = :notebookId")
    suspend fun updateCoverStyle(notebookId: String, coverStyleId: String, now: Long)

    @Query(
        "UPDATE notebooks SET default_paper_size = :paperSize, default_paper_orientation = :orientation, " +
            "default_line_spacing_mm = :lineSpacingMm, default_grid_spacing_mm = :gridSpacingMm, " +
            "updated_at = :now WHERE id = :notebookId",
    )
    suspend fun updatePaperDefaults(
        notebookId: String,
        paperSize: String,
        orientation: String,
        lineSpacingMm: Float,
        gridSpacingMm: Float,
        now: Long,
    )

    @Query("UPDATE notebooks SET default_template = :template, updated_at = :now WHERE id = :notebookId")
    suspend fun updateDefaultTemplate(notebookId: String, template: String, now: Long)

    @Query("UPDATE notebooks SET last_opened_at = :now WHERE id = :notebookId")
    suspend fun touchLastOpened(notebookId: String, now: Long)

    @Query("DELETE FROM notebooks WHERE id = :notebookId")
    suspend fun deleteById(notebookId: String)
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE notebook_id = :notebookId ORDER BY position ASC")
    fun observeByNotebook(notebookId: String): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE notebook_id = :notebookId ORDER BY position ASC")
    suspend fun getByNotebook(notebookId: String): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :pageId")
    suspend fun getById(pageId: String): PageEntity?

    @Upsert
    suspend fun upsert(page: PageEntity)

    @Upsert
    suspend fun upsertAll(pages: List<PageEntity>)

    @Query("UPDATE pages SET template = :template, updated_at = :now WHERE id = :pageId")
    suspend fun updateTemplate(pageId: String, template: String, now: Long)

    @Query("UPDATE pages SET paper_override = :paperOverride, updated_at = :now WHERE id = :pageId")
    suspend fun updatePaperOverride(pageId: String, paperOverride: String?, now: Long)

    @Query(
        "UPDATE pages SET margin_right_units = :marginRightUnits, margin_bottom_units = :marginBottomUnits, " +
            "template = :template, updated_at = :now WHERE id = :pageId",
    )
    suspend fun updateMarginsAndTemplate(
        pageId: String,
        marginRightUnits: Float,
        marginBottomUnits: Float,
        template: String,
        now: Long,
    )

    @Query(
        "UPDATE pages SET width_units = :widthUnits, height_units = :heightUnits, " +
            "margin_right_units = :marginRightUnits, margin_bottom_units = :marginBottomUnits, " +
            "updated_at = :now WHERE id = :pageId",
    )
    suspend fun updatePdfDimensions(
        pageId: String,
        widthUnits: Float,
        heightUnits: Float,
        marginRightUnits: Float,
        marginBottomUnits: Float,
        now: Long,
    )

    @Query("UPDATE pages SET next_z_index = :nextZIndex, content_version = content_version + 1, updated_at = :now WHERE id = :pageId")
    suspend fun bumpVersion(pageId: String, nextZIndex: Long, now: Long)

    @Query("DELETE FROM pages WHERE id = :pageId")
    suspend fun deleteById(pageId: String)

    @Query("UPDATE pages SET position = :position WHERE id = :pageId")
    suspend fun updatePosition(pageId: String, position: Int)

    @Query("UPDATE pages SET is_bookmarked = :isBookmarked, updated_at = :now WHERE id = :pageId")
    suspend fun updateBookmarked(pageId: String, isBookmarked: Boolean, now: Long)

    @Query("UPDATE pages SET rotation_degrees = :rotationDegrees, updated_at = :now WHERE id = :pageId")
    suspend fun updateRotationDegrees(pageId: String, rotationDegrees: Int, now: Long)

    @Query(
        "UPDATE pages SET width_units = :widthUnits, height_units = :heightUnits, " +
            "template = :template, paper_override = :paperOverride, spacing_mm = :spacingMm, " +
            "rotation_degrees = 0, updated_at = :now WHERE id = :pageId",
    )
    suspend fun updatePaperConfig(
        pageId: String,
        widthUnits: Float,
        heightUnits: Float,
        template: String,
        paperOverride: String?,
        spacingMm: Float?,
        now: Long,
    )

    @Query(
        "UPDATE pages SET width_units = :widthUnits, height_units = :heightUnits, " +
            "template = :template, paper_override = :paperOverride, spacing_mm = :spacingMm, " +
            "rotation_degrees = 0, updated_at = :now WHERE notebook_id = :notebookId AND pdf_asset_path IS NULL",
    )
    suspend fun updatePaperConfigForAllNonPdfPages(
        notebookId: String,
        widthUnits: Float,
        heightUnits: Float,
        template: String,
        paperOverride: String?,
        spacingMm: Float?,
        now: Long,
    )

    @Query("DELETE FROM pages WHERE id IN (:pageIds)")
    suspend fun deleteByIds(pageIds: List<String>)

    @Transaction
    suspend fun reorderPositions(orderedPageIds: List<String>) {
        // Two-pass shift avoids UNIQUE(notebook_id, position) collisions during swaps/reorders.
        orderedPageIds.forEachIndexed { idx, id ->
            updatePosition(id, -(idx + 1))
        }
        orderedPageIds.forEachIndexed { idx, id ->
            updatePosition(id, idx)
        }
    }
}

@Dao
interface PageContentDao {
    @Query("SELECT * FROM strokes WHERE page_id = :pageId ORDER BY z_index ASC")
    suspend fun loadStrokes(pageId: String): List<StrokeEntity>

    @Upsert
    suspend fun upsertStrokes(strokes: List<StrokeEntity>)

    @Query("DELETE FROM strokes WHERE id IN (:ids)")
    suspend fun deleteStrokes(ids: List<String>)

    @Query("UPDATE pages SET next_z_index = :nextZIndex, content_version = content_version + 1, updated_at = :now WHERE id = :pageId")
    suspend fun bumpPageVersion(pageId: String, nextZIndex: Long, now: Long)

    @Query("SELECT * FROM shapes WHERE page_id = :pageId ORDER BY z_index ASC")
    suspend fun loadShapes(pageId: String): List<ShapeEntity>

    @Upsert
    suspend fun upsertShapes(shapes: List<ShapeEntity>)

    @Query("DELETE FROM shapes WHERE id IN (:ids)")
    suspend fun deleteShapes(ids: List<String>)

    @Query("SELECT * FROM stamps WHERE page_id = :pageId ORDER BY z_index ASC")
    suspend fun loadStamps(pageId: String): List<StampEntity>

    @Upsert
    suspend fun upsertStamps(stamps: List<StampEntity>)

    @Query("DELETE FROM stamps WHERE id IN (:ids)")
    suspend fun deleteStamps(ids: List<String>)

    @Query("SELECT * FROM images WHERE page_id = :pageId ORDER BY z_index ASC")
    suspend fun loadImages(pageId: String): List<ImageEntity>

    @Upsert
    suspend fun upsertImages(images: List<ImageEntity>)

    @Query("DELETE FROM images WHERE id IN (:ids)")
    suspend fun deleteImages(ids: List<String>)

    @Query("SELECT * FROM text_boxes WHERE page_id = :pageId ORDER BY z_index ASC")
    suspend fun loadTextBoxes(pageId: String): List<TextBoxEntity>

    @Upsert
    suspend fun upsertTextBoxes(textBoxes: List<TextBoxEntity>)

    @Query("DELETE FROM text_boxes WHERE id IN (:ids)")
    suspend fun deleteTextBoxes(ids: List<String>)

    @Query("SELECT * FROM sticky_notes WHERE page_id = :pageId ORDER BY z_index ASC")
    suspend fun loadStickyNotes(pageId: String): List<StickyNoteEntity>

    @Upsert
    suspend fun upsertStickyNotes(stickyNotes: List<StickyNoteEntity>)

    @Query("DELETE FROM sticky_notes WHERE id IN (:ids)")
    suspend fun deleteStickyNotes(ids: List<String>)

    @Transaction
    suspend fun applyContentDiff(
        pageId: String,
        strokesToUpsert: List<StrokeEntity>,
        strokeIdsToDelete: List<String>,
        shapesToUpsert: List<ShapeEntity>,
        shapeIdsToDelete: List<String>,
        stampsToUpsert: List<StampEntity> = emptyList(),
        stampIdsToDelete: List<String> = emptyList(),
        imagesToUpsert: List<ImageEntity> = emptyList(),
        imageIdsToDelete: List<String> = emptyList(),
        textBoxesToUpsert: List<TextBoxEntity> = emptyList(),
        textBoxIdsToDelete: List<String> = emptyList(),
        stickyNotesToUpsert: List<StickyNoteEntity> = emptyList(),
        stickyNoteIdsToDelete: List<String> = emptyList(),
        nextZIndex: Long,
        now: Long,
    ) {
        strokeIdsToDelete.chunked(500).forEach { deleteStrokes(it) }
        shapeIdsToDelete.chunked(500).forEach { deleteShapes(it) }
        stampIdsToDelete.chunked(500).forEach { deleteStamps(it) }
        imageIdsToDelete.chunked(500).forEach { deleteImages(it) }
        textBoxIdsToDelete.chunked(500).forEach { deleteTextBoxes(it) }
        stickyNoteIdsToDelete.chunked(500).forEach { deleteStickyNotes(it) }
        if (strokesToUpsert.isNotEmpty()) upsertStrokes(strokesToUpsert)
        if (shapesToUpsert.isNotEmpty()) upsertShapes(shapesToUpsert)
        if (stampsToUpsert.isNotEmpty()) upsertStamps(stampsToUpsert)
        if (imagesToUpsert.isNotEmpty()) upsertImages(imagesToUpsert)
        if (textBoxesToUpsert.isNotEmpty()) upsertTextBoxes(textBoxesToUpsert)
        if (stickyNotesToUpsert.isNotEmpty()) upsertStickyNotes(stickyNotesToUpsert)
        bumpPageVersion(pageId, nextZIndex, now)
    }

    @Transaction
    suspend fun applyStrokeDiff(
        pageId: String,
        toUpsert: List<StrokeEntity>,
        toDeleteIds: List<String>,
        nextZIndex: Long,
        now: Long,
    ) {
        if (toDeleteIds.isNotEmpty()) {
            toDeleteIds.chunked(500).forEach { deleteStrokes(it) }
        }
        if (toUpsert.isNotEmpty()) {
            upsertStrokes(toUpsert)
        }
        bumpPageVersion(pageId, nextZIndex, now)
    }
}

@Dao
interface PenSlotDao {
    @Query("SELECT * FROM pen_slots WHERE mode = :mode ORDER BY slot_index ASC")
    fun observeByMode(mode: String): Flow<List<PenSlotEntity>>

    @Query("SELECT * FROM pen_slots WHERE mode = :mode ORDER BY slot_index ASC")
    suspend fun getByMode(mode: String): List<PenSlotEntity>

    @Query("SELECT COUNT(*) FROM pen_slots")
    suspend fun count(): Int

    @Upsert
    suspend fun upsertAll(slots: List<PenSlotEntity>)

    @Upsert
    suspend fun upsert(slot: PenSlotEntity)
}

@Dao
interface MediaDao {
    @Upsert
    suspend fun upsert(media: MediaEntity)

    @Query("SELECT * FROM media WHERE sha256 = :sha256")
    suspend fun getByHash(sha256: String): MediaEntity?

    @Query("SELECT * FROM media WHERE sha256 IN (:hashes)")
    suspend fun getByHashes(hashes: List<String>): List<MediaEntity>
}

@Dao
interface OpenTabDao {
    @Query("SELECT * FROM open_tabs ORDER BY position ASC")
    suspend fun getAll(): List<OpenTabEntity>

    @Query("SELECT * FROM open_tabs ORDER BY position ASC")
    fun observeAll(): Flow<List<OpenTabEntity>>

    @Upsert
    suspend fun upsertAll(tabs: List<OpenTabEntity>)

    @Query("DELETE FROM open_tabs")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(tabs: List<OpenTabEntity>) {
        clearAll()
        if (tabs.isNotEmpty()) upsertAll(tabs)
    }
}

@Dao
interface PdfDocumentDao {
    @Upsert
    suspend fun upsert(pdf: PdfDocumentEntity)

    @Query("SELECT * FROM pdf_documents WHERE id = :pdfId")
    suspend fun getById(pdfId: String): PdfDocumentEntity?
}

@Dao
interface OutlineDao {
    @Query("SELECT * FROM outline_entries WHERE notebook_id = :notebookId ORDER BY created_at ASC")
    fun observeByNotebook(notebookId: String): Flow<List<OutlineEntryEntity>>

    @Query("SELECT * FROM outline_entries WHERE notebook_id = :notebookId ORDER BY created_at ASC")
    suspend fun getByNotebook(notebookId: String): List<OutlineEntryEntity>

    @Upsert
    suspend fun upsert(entry: OutlineEntryEntity)

    @Query("DELETE FROM outline_entries WHERE id = :entryId")
    suspend fun deleteById(entryId: String)
}

data class SearchLineJoinRow(
    val notebookId: String,
    val notebookTitle: String,
    val subjectId: String,
    val pageId: String,
    val pagePosition: Int,
    val source: String,
    val text: String,
)

@Dao
interface SearchDao {
    @Query("DELETE FROM recognized_lines WHERE page_id = :pageId AND source = :source")
    suspend fun deleteByPageAndSource(pageId: String, source: String)

    @Query("DELETE FROM recognized_lines WHERE page_id = :pageId AND source IN (:sources)")
    suspend fun deleteByPageAndSources(pageId: String, sources: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(lines: List<RecognizedLineEntity>)

    @Query("SELECT COUNT(*) FROM recognized_lines WHERE page_id = :pageId AND source = :source")
    suspend fun countByPageAndSource(pageId: String, source: String): Int

    @Transaction
    suspend fun replaceForPageAndSource(pageId: String, source: String, lines: List<RecognizedLineEntity>) {
        deleteByPageAndSource(pageId, source)
        if (lines.isNotEmpty()) insertAll(lines)
    }

    @Transaction
    suspend fun replaceForPageAndSources(
        pageId: String,
        sources: List<String>,
        lines: List<RecognizedLineEntity>,
    ) {
        deleteByPageAndSources(pageId, sources)
        if (lines.isNotEmpty()) insertAll(lines)
    }

    @Query(
        """
        SELECT
            n.id AS notebookId,
            n.title AS notebookTitle,
            n.subject_id AS subjectId,
            p.id AS pageId,
            p.position AS pagePosition,
            l.source AS source,
            l.text AS text
        FROM recognized_lines l
        JOIN recognized_lines_fts fts ON l.rowid = fts.rowid
        JOIN pages p ON p.id = l.page_id
        JOIN notebooks n ON n.id = p.notebook_id
        WHERE fts.normalized_text MATCH :ftsQuery
          AND n.is_archived = 0
          AND n.deleted_at IS NULL
        ORDER BY n.last_opened_at DESC, p.position ASC, l.rowid ASC
        LIMIT :limit
        """,
    )
    suspend fun searchGlobalFts(ftsQuery: String, limit: Int = 120): List<SearchLineJoinRow>

    @Query(
        """
        SELECT
            n.id AS notebookId,
            n.title AS notebookTitle,
            n.subject_id AS subjectId,
            p.id AS pageId,
            p.position AS pagePosition,
            l.source AS source,
            l.text AS text
        FROM recognized_lines l
        JOIN recognized_lines_fts fts ON l.rowid = fts.rowid
        JOIN pages p ON p.id = l.page_id
        JOIN notebooks n ON n.id = p.notebook_id
        WHERE fts.normalized_text MATCH :ftsQuery
          AND p.notebook_id = :notebookId
        ORDER BY p.position ASC, l.rowid ASC
        LIMIT :limit
        """,
    )
    suspend fun searchInNotebookFts(
        notebookId: String,
        ftsQuery: String,
        limit: Int = 200,
    ): List<SearchLineJoinRow>
}
