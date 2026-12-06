package com.archnote.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "subjects", indices = [Index(value = ["name"], unique = true)])
data class SubjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "short_name") val shortName: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "icon_key") val iconKey: String,
    @ColumnInfo(name = "default_mode") val defaultMode: String,
    @ColumnInfo(name = "default_template") val defaultTemplate: String,
    @ColumnInfo(name = "language_hints") val languageHints: String,
    @ColumnInfo(name = "is_inbox") val isInbox: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "parent_id", defaultValue = "NULL") val parentId: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "notebooks",
    foreignKeys = [ForeignKey(SubjectEntity::class, ["id"], ["subject_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("subject_id"), Index("last_opened_at")],
)
data class NotebookEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "subject_id") val subjectId: String,
    val title: String,
    @ColumnInfo(name = "paper_type") val paperType: String,
    @ColumnInfo(name = "always_light") val alwaysLight: Boolean,
    @ColumnInfo(name = "default_template") val defaultTemplate: String,
    @ColumnInfo(name = "workspace_mode") val workspaceMode: String,
    @ColumnInfo(name = "scrolling_direction", defaultValue = "HORIZONTAL") val scrollingDirection: String = "HORIZONTAL",
    @ColumnInfo(name = "cover_style_id", defaultValue = "'classic_blueprint_navy'") val coverStyleId: String = "classic_blueprint_navy",
    @ColumnInfo(name = "default_paper_size", defaultValue = "'A4'") val defaultPaperSize: String = "A4",
    @ColumnInfo(name = "default_paper_orientation", defaultValue = "'PORTRAIT'") val defaultPaperOrientation: String = "PORTRAIT",
    @ColumnInfo(name = "default_line_spacing_mm", defaultValue = "7.0") val defaultLineSpacingMm: Float = 7.0f,
    @ColumnInfo(name = "default_grid_spacing_mm", defaultValue = "5.0") val defaultGridSpacingMm: Float = 5.0f,
    @ColumnInfo(name = "source_pdf_id") val sourcePdfId: String?,
    @ColumnInfo(name = "is_quick_note") val isQuickNote: Boolean,
    @ColumnInfo(name = "is_archived") val isArchived: Boolean,
    @ColumnInfo(name = "is_favorite", defaultValue = "0") val isFavorite: Boolean = false,
    @ColumnInfo(name = "deleted_at", defaultValue = "NULL") val deletedAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "last_opened_at") val lastOpenedAt: Long,
)

@Entity(tableName = "media", indices = [Index("kind")])
data class MediaEntity(
    @PrimaryKey val sha256: String,
    val kind: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "byte_size") val byteSize: Long,
    @ColumnInfo(name = "width_px") val widthPx: Int?,
    @ColumnInfo(name = "height_px") val heightPx: Int?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "pdf_documents",
    foreignKeys = [ForeignKey(MediaEntity::class, ["sha256"], ["media_sha256"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("media_sha256")],
)
data class PdfDocumentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "media_sha256") val mediaSha256: String,
    @ColumnInfo(name = "original_file_name") val originalFileName: String,
    @ColumnInfo(name = "page_count") val pageCount: Int,
    @ColumnInfo(name = "text_extracted") val textExtracted: Boolean,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(NotebookEntity::class, ["id"], ["notebook_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(PdfDocumentEntity::class, ["id"], ["pdf_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["notebook_id", "position"], unique = true), Index("pdf_id")],
)
data class PageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "notebook_id") val notebookId: String,
    val position: Int,
    val template: String,
    @ColumnInfo(name = "paper_override") val paperOverride: String?,
    @ColumnInfo(name = "width_units") val widthUnits: Float,
    @ColumnInfo(name = "height_units") val heightUnits: Float,
    @ColumnInfo(name = "spacing_mm", defaultValue = "NULL") val spacingMm: Float? = null,
    @ColumnInfo(name = "pdf_id") val pdfId: String?,
    @ColumnInfo(name = "pdf_asset_path", defaultValue = "NULL") val pdfAssetPath: String? = null,
    @ColumnInfo(name = "pdf_page_index") val pdfPageIndex: Int?,
    @ColumnInfo(name = "margin_right_units") val marginRightUnits: Float,
    @ColumnInfo(name = "margin_bottom_units") val marginBottomUnits: Float,
    @ColumnInfo(name = "is_bookmarked", defaultValue = "0") val isBookmarked: Boolean = false,
    @ColumnInfo(name = "rotation_degrees", defaultValue = "0") val rotationDegrees: Int = 0,
    @ColumnInfo(name = "next_z_index") val nextZIndex: Long,
    @ColumnInfo(name = "content_version") val contentVersion: Long,
    @ColumnInfo(name = "indexed_version") val indexedVersion: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "strokes",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["page_id", "layer", "z_index"])],
)
data class StrokeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    val layer: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    @ColumnInfo(name = "brush_kind") val brushKind: String,
    @ColumnInfo(name = "brush_family_id") val brushFamilyId: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "size_units") val sizeUnits: Float,
    val epsilon: Float,
    @ColumnInfo(name = "line_style") val lineStyle: String,
    @ColumnInfo(name = "inputs", typeAffinity = ColumnInfo.BLOB) val inputs: ByteArray,
    @ColumnInfo(name = "bbox_left") val bboxLeft: Float,
    @ColumnInfo(name = "bbox_top") val bboxTop: Float,
    @ColumnInfo(name = "bbox_right") val bboxRight: Float,
    @ColumnInfo(name = "bbox_bottom") val bboxBottom: Float,
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StrokeEntity) return false
        return id == other.id && pageId == other.pageId && zIndex == other.zIndex &&
            colorArgb == other.colorArgb && inputs.contentEquals(other.inputs)
    }

    override fun hashCode(): Int = 31 * id.hashCode() + inputs.contentHashCode()
}

@Entity(
    tableName = "shapes",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["page_id", "z_index"])],
)
data class ShapeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    val kind: String,
    @ColumnInfo(name = "control_points", typeAffinity = ColumnInfo.BLOB) val controlPoints: ByteArray,
    @ColumnInfo(name = "rotation_deg") val rotationDeg: Float,
    @ColumnInfo(name = "brush_kind") val brushKind: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "size_units") val sizeUnits: Float,
    @ColumnInfo(name = "line_style") val lineStyle: String,
    @ColumnInfo(name = "fill_argb") val fillArgb: Int?,
    @ColumnInfo(name = "arrow_head_units") val arrowHeadUnits: Float?,
    @ColumnInfo(name = "bbox_left") val bboxLeft: Float,
    @ColumnInfo(name = "bbox_top") val bboxTop: Float,
    @ColumnInfo(name = "bbox_right") val bboxRight: Float,
    @ColumnInfo(name = "bbox_bottom") val bboxBottom: Float,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is ShapeEntity && id == other.id && controlPoints.contentEquals(other.controlPoints))
    override fun hashCode(): Int = id.hashCode()
}

@Entity(
    tableName = "stamps",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["page_id", "z_index"])],
)
data class StampEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    val kind: String,
    @ColumnInfo(name = "anchor_x") val anchorX: Float,
    @ColumnInfo(name = "anchor_y") val anchorY: Float,
    @ColumnInfo(name = "rotation_deg") val rotationDeg: Float,
    val scale: Float,
    val mirrored: Boolean,
    @ColumnInfo(name = "params_json") val paramsJson: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "bbox_left") val bboxLeft: Float,
    @ColumnInfo(name = "bbox_top") val bboxTop: Float,
    @ColumnInfo(name = "bbox_right") val bboxRight: Float,
    @ColumnInfo(name = "bbox_bottom") val bboxBottom: Float,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "text_boxes",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["page_id", "z_index"])],
)
data class TextBoxEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    @ColumnInfo(name = "rotation_deg") val rotationDeg: Float,
    val text: String,
    @ColumnInfo(name = "font_key") val fontKey: String,
    @ColumnInfo(name = "font_size_units") val fontSizeUnits: Float,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    val alignment: String,
    @ColumnInfo(name = "direction_mode") val directionMode: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "images",
    foreignKeys = [
        ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(MediaEntity::class, ["sha256"], ["media_sha256"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index(value = ["page_id", "z_index"]), Index("media_sha256")],
)
data class ImageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    @ColumnInfo(name = "media_sha256") val mediaSha256: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    @ColumnInfo(name = "rotation_deg") val rotationDeg: Float,
    @ColumnInfo(name = "crop_left") val cropLeft: Float,
    @ColumnInfo(name = "crop_top") val cropTop: Float,
    @ColumnInfo(name = "crop_right") val cropRight: Float,
    @ColumnInfo(name = "crop_bottom") val cropBottom: Float,
    @ColumnInfo(name = "crop_path", typeAffinity = ColumnInfo.BLOB) val cropPath: ByteArray?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is ImageEntity && id == other.id && cropPath.contentEquals(other.cropPath))
    override fun hashCode(): Int = id.hashCode()
}

@Entity(
    tableName = "math_results",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["page_id", "z_index"])],
)
data class MathResultEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    @ColumnInfo(name = "anchor_x") val anchorX: Float,
    @ColumnInfo(name = "anchor_y") val anchorY: Float,
    @ColumnInfo(name = "line_height_units") val lineHeightUnits: Float,
    val expression: String,
    @ColumnInfo(name = "display_text") val displayText: String,
    val value: Double?,
    @ColumnInfo(name = "angle_mode") val angleMode: String,
    @ColumnInfo(name = "source_object_ids") val sourceObjectIds: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "page_variables",
    primaryKeys = ["page_id", "name"],
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
)
data class PageVariableEntity(
    @ColumnInfo(name = "page_id") val pageId: String,
    val name: String,
    val value: Double,
    @ColumnInfo(name = "source_object_ids") val sourceObjectIds: String,
)

@Entity(
    tableName = "pen_slots",
    indices = [Index(value = ["mode", "slot_index"], unique = true)],
)
data class PenSlotEntity(
    @PrimaryKey val id: String,
    val mode: String,
    @ColumnInfo(name = "slot_index") val slotIndex: Int,
    @ColumnInfo(name = "brush_kind") val brushKind: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "size_units") val sizeUnits: Float,
    @ColumnInfo(name = "line_style") val lineStyle: String,
    @ColumnInfo(name = "graphite_hardness") val graphiteHardness: String?,
)

@Entity(
    tableName = "open_tabs",
    foreignKeys = [ForeignKey(NotebookEntity::class, ["id"], ["notebook_id"], onDelete = ForeignKey.CASCADE)],
)
data class OpenTabEntity(
    @PrimaryKey @ColumnInfo(name = "notebook_id") val notebookId: String,
    val position: Int,
    @ColumnInfo(name = "last_page_id") val lastPageId: String?,
    @ColumnInfo(name = "last_scroll_y") val lastScrollY: Float,
    @ColumnInfo(name = "last_zoom") val lastZoom: Float,
)

@Entity(
    tableName = "recognized_lines",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("page_id")],
)
data class RecognizedLineEntity(
    @PrimaryKey(autoGenerate = true) val rowid: Long = 0,
    @ColumnInfo(name = "page_id") val pageId: String,
    val source: String,
    @ColumnInfo(name = "language_tag") val languageTag: String?,
    val text: String,
    @ColumnInfo(name = "normalized_text") val normalizedText: String,
    @ColumnInfo(name = "bbox_left") val bboxLeft: Float,
    @ColumnInfo(name = "bbox_top") val bboxTop: Float,
    @ColumnInfo(name = "bbox_right") val bboxRight: Float,
    @ColumnInfo(name = "bbox_bottom") val bboxBottom: Float,
    @ColumnInfo(name = "content_version") val contentVersion: Long,
)

@Fts4(
    contentEntity = RecognizedLineEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=2"],
)
@Entity(tableName = "recognized_lines_fts")
data class RecognizedLineFts(
    @ColumnInfo(name = "normalized_text") val normalizedText: String,
)

@Entity(
    tableName = "organizer_keywords",
    foreignKeys = [ForeignKey(SubjectEntity::class, ["id"], ["subject_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["subject_id", "normalized"], unique = true)],
)
data class OrganizerKeywordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "subject_id") val subjectId: String,
    val keyword: String,
    val normalized: String,
    val weight: Float,
    @ColumnInfo(name = "is_user_defined") val isUserDefined: Boolean,
)

@Entity(tableName = "organizer_events", indices = [Index("notebook_id")])
data class OrganizerEventEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "notebook_id") val notebookId: String,
    @ColumnInfo(name = "from_subject_id") val fromSubjectId: String,
    @ColumnInfo(name = "to_subject_id") val toSubjectId: String,
    val score: Float,
    @ColumnInfo(name = "runner_up_score") val runnerUpScore: Float,
    @ColumnInfo(name = "evidence_json") val evidenceJson: String,
    val undone: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "outline_entries",
    foreignKeys = [
        ForeignKey(NotebookEntity::class, ["id"], ["notebook_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("notebook_id"), Index("page_id")],
)
data class OutlineEntryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "notebook_id") val notebookId: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    val title: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "sticky_notes",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["page_id", "z_index"])],
)
data class StickyNoteEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    @ColumnInfo(name = "rotation_deg", defaultValue = "0") val rotationDeg: Float = 0f,
    val text: String,
    @ColumnInfo(name = "color_key", defaultValue = "'YELLOW'") val colorKey: String = "YELLOW",
    @ColumnInfo(name = "font_size_units", defaultValue = "49.3889") val fontSizeUnits: Float = 49.3889f,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
