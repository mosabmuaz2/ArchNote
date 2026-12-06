package com.archnote.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.archnote.core.database.dao.MediaDao
import com.archnote.core.database.dao.NotebookDao
import com.archnote.core.database.dao.OpenTabDao
import com.archnote.core.database.dao.OutlineDao
import com.archnote.core.database.dao.PageContentDao
import com.archnote.core.database.dao.PageDao
import com.archnote.core.database.dao.PdfDocumentDao
import com.archnote.core.database.dao.PenSlotDao
import com.archnote.core.database.dao.SearchDao
import com.archnote.core.database.dao.SubjectDao
import com.archnote.core.database.entity.ImageEntity
import com.archnote.core.database.entity.MathResultEntity
import com.archnote.core.database.entity.MediaEntity
import com.archnote.core.database.entity.NotebookEntity
import com.archnote.core.database.entity.OpenTabEntity
import com.archnote.core.database.entity.OrganizerEventEntity
import com.archnote.core.database.entity.OrganizerKeywordEntity
import com.archnote.core.database.entity.OutlineEntryEntity
import com.archnote.core.database.entity.PageEntity
import com.archnote.core.database.entity.PageVariableEntity
import com.archnote.core.database.entity.PdfDocumentEntity
import com.archnote.core.database.entity.PenSlotEntity
import com.archnote.core.database.entity.RecognizedLineEntity
import com.archnote.core.database.entity.RecognizedLineFts
import com.archnote.core.database.entity.ShapeEntity
import com.archnote.core.database.entity.StampEntity
import com.archnote.core.database.entity.StickyNoteEntity
import com.archnote.core.database.entity.StrokeEntity
import com.archnote.core.database.entity.SubjectEntity
import com.archnote.core.database.entity.TextBoxEntity
import com.archnote.core.model.BrushKind
import com.archnote.core.model.GraphiteHardness
import com.archnote.core.model.LineStyle
import com.archnote.core.model.PaperType
import com.archnote.core.model.SeedIds
import com.archnote.core.model.TemplateType
import com.archnote.core.model.WorkspaceMode
import com.archnote.core.model.WorldUnits
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Singleton

class FloatArrayConverter {
    @TypeConverter
    fun fromFloatArray(values: FloatArray?): ByteArray? {
        if (values == null) return null
        val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        values.forEach { buffer.putFloat(it) }
        return buffer.array()
    }

    @TypeConverter
    fun toFloatArray(bytes: ByteArray?): FloatArray? {
        if (bytes == null) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(bytes.size / 4) { buffer.getFloat() }
    }
}

@Database(
    entities = [
        SubjectEntity::class,
        NotebookEntity::class,
        MediaEntity::class,
        PdfDocumentEntity::class,
        PageEntity::class,
        StrokeEntity::class,
        ShapeEntity::class,
        StampEntity::class,
        TextBoxEntity::class,
        ImageEntity::class,
        MathResultEntity::class,
        PageVariableEntity::class,
        PenSlotEntity::class,
        OpenTabEntity::class,
        RecognizedLineEntity::class,
        RecognizedLineFts::class,
        OrganizerKeywordEntity::class,
        OrganizerEventEntity::class,
        OutlineEntryEntity::class,
        StickyNoteEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
@TypeConverters(FloatArrayConverter::class)
abstract class ArchNoteDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun notebookDao(): NotebookDao
    abstract fun pageDao(): PageDao
    abstract fun pageContentDao(): PageContentDao
    abstract fun penSlotDao(): PenSlotDao
    abstract fun mediaDao(): MediaDao
    abstract fun openTabDao(): OpenTabDao
    abstract fun pdfDocumentDao(): PdfDocumentDao
    abstract fun outlineDao(): OutlineDao
    abstract fun searchDao(): SearchDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN pdf_asset_path TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN scrolling_direction TEXT NOT NULL DEFAULT 'HORIZONTAL'",
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN is_bookmarked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pages ADD COLUMN rotation_degrees INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `outline_entries` (
                        `id` TEXT NOT NULL,
                        `notebook_id` TEXT NOT NULL,
                        `page_id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`notebook_id`) REFERENCES `notebooks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`page_id`) REFERENCES `pages`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_outline_entries_notebook_id` ON `outline_entries` (`notebook_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_outline_entries_page_id` ON `outline_entries` (`page_id`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sticky_notes` (
                        `id` TEXT NOT NULL,
                        `page_id` TEXT NOT NULL,
                        `z_index` INTEGER NOT NULL,
                        `x` REAL NOT NULL,
                        `y` REAL NOT NULL,
                        `width` REAL NOT NULL,
                        `height` REAL NOT NULL,
                        `rotation_deg` REAL NOT NULL DEFAULT 0,
                        `text` TEXT NOT NULL,
                        `color_key` TEXT NOT NULL DEFAULT 'YELLOW',
                        `font_size_units` REAL NOT NULL DEFAULT 49.3889,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`page_id`) REFERENCES `pages`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sticky_notes_page_id_z_index` ON `sticky_notes` (`page_id`, `z_index`)")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subjects ADD COLUMN parent_id TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE notebooks ADD COLUMN is_favorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notebooks ADD COLUMN deleted_at INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN cover_style_id TEXT NOT NULL DEFAULT 'classic_blueprint_navy'",
                )
                db.execSQL(
                    "UPDATE notebooks SET cover_style_id = 'none' WHERE source_pdf_id IS NOT NULL",
                )
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN default_paper_size TEXT NOT NULL DEFAULT 'A4'",
                )
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN default_paper_orientation TEXT NOT NULL DEFAULT 'PORTRAIT'",
                )
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN default_line_spacing_mm REAL NOT NULL DEFAULT 7.0",
                )
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN default_grid_spacing_mm REAL NOT NULL DEFAULT 5.0",
                )
                db.execSQL("ALTER TABLE pages ADD COLUMN spacing_mm REAL DEFAULT NULL")
            }
        }
    }
}

object DatabaseSeedFactory {
    fun defaultSubjects(now: Long): List<SubjectEntity> = listOf(
        SubjectEntity(
            id = SeedIds.SUBJECT_INBOX,
            name = "Inbox",
            shortName = "IN",
            colorArgb = 0xFF5E5E66.toInt(),
            iconKey = "inbox",
            defaultMode = WorkspaceMode.STUDY.name,
            defaultTemplate = TemplateType.GRID_5MM.name,
            languageHints = "de-DE,en-US,ar",
            isInbox = true,
            sortOrder = 0,
            createdAt = now,
            updatedAt = now,
        ),
        SubjectEntity(
            id = SeedIds.SUBJECT_TM,
            name = "Technische Mechanik",
            shortName = "TM",
            colorArgb = 0xFF33598C.toInt(),
            iconKey = "architecture",
            defaultMode = WorkspaceMode.ENGINEERING.name,
            defaultTemplate = TemplateType.GRID_5MM.name,
            languageHints = "de-DE,en-US",
            isInbox = false,
            sortOrder = 1,
            createdAt = now,
            updatedAt = now,
        ),
        SubjectEntity(
            id = SeedIds.SUBJECT_BSK,
            name = "Baustoffkunde",
            shortName = "BSK",
            colorArgb = 0xFF6D4C41.toInt(),
            iconKey = "menu_book",
            defaultMode = WorkspaceMode.STUDY.name,
            defaultTemplate = TemplateType.LINED_8MM.name,
            languageHints = "de-DE,en-US",
            isInbox = false,
            sortOrder = 2,
            createdAt = now,
            updatedAt = now,
        ),
        SubjectEntity(
            id = SeedIds.SUBJECT_GEO,
            name = "Geometrie",
            shortName = "GEO",
            colorArgb = 0xFF1F7A72.toInt(),
            iconKey = "geometry",
            defaultMode = WorkspaceMode.ENGINEERING.name,
            defaultTemplate = TemplateType.ISOMETRIC_30.name,
            languageHints = "de-DE,en-US",
            isInbox = false,
            sortOrder = 3,
            createdAt = now,
            updatedAt = now,
        ),
        SubjectEntity(
            id = SeedIds.SUBJECT_PHY,
            name = "Physik",
            shortName = "PHY",
            colorArgb = 0xFF7B3FA0.toInt(),
            iconKey = "science",
            defaultMode = WorkspaceMode.ENGINEERING.name,
            defaultTemplate = TemplateType.GRID_5MM.name,
            languageHints = "de-DE,en-US",
            isInbox = false,
            sortOrder = 4,
            createdAt = now,
            updatedAt = now,
        ),
        SubjectEntity(
            id = SeedIds.SUBJECT_SPR,
            name = "Sprachen",
            shortName = "SPR",
            colorArgb = 0xFFB7791F.toInt(),
            iconKey = "translate",
            defaultMode = WorkspaceMode.STUDY.name,
            defaultTemplate = TemplateType.LINED_8MM.name,
            languageHints = "ar,de-DE,en-US",
            isInbox = false,
            sortOrder = 5,
            createdAt = now,
            updatedAt = now,
        ),
    )

    /**
     * Default favorite pen slots per DESIGN_SYSTEM §8.1 & §8.2.
     */
    fun defaultPenSlots(): List<PenSlotEntity> = listOf(
        // Study & Languages: Fountain Ink Black 0.6mm, Ballpoint Royal Ink Blue 0.5mm, Fountain Crimson 0.5mm
        PenSlotEntity(
            id = "slot_study_0",
            mode = WorkspaceMode.STUDY.name,
            slotIndex = 0,
            brushKind = BrushKind.FOUNTAIN.name,
            colorArgb = 0xFF0E1014.toInt(),
            sizeUnits = 6.0f,
            lineStyle = LineStyle.SOLID.name,
            graphiteHardness = null,
        ),
        PenSlotEntity(
            id = "slot_study_1",
            mode = WorkspaceMode.STUDY.name,
            slotIndex = 1,
            brushKind = BrushKind.BALLPOINT.name,
            colorArgb = 0xFF2449A8.toInt(),
            sizeUnits = 5.0f,
            lineStyle = LineStyle.SOLID.name,
            graphiteHardness = null,
        ),
        PenSlotEntity(
            id = "slot_study_2",
            mode = WorkspaceMode.STUDY.name,
            slotIndex = 2,
            brushKind = BrushKind.FOUNTAIN.name,
            colorArgb = 0xFFC62828.toInt(),
            sizeUnits = 5.0f,
            lineStyle = LineStyle.SOLID.name,
            graphiteHardness = null,
        ),
        // Engineering & Math: DIN Fineliner 0.25mm Black, DIN Fineliner 0.50mm Black, Graphite Pencil HB
        PenSlotEntity(
            id = "slot_eng_0",
            mode = WorkspaceMode.ENGINEERING.name,
            slotIndex = 0,
            brushKind = BrushKind.FINELINER.name,
            colorArgb = 0xFF0E1014.toInt(),
            sizeUnits = 2.5f,
            lineStyle = LineStyle.SOLID.name,
            graphiteHardness = null,
        ),
        PenSlotEntity(
            id = "slot_eng_1",
            mode = WorkspaceMode.ENGINEERING.name,
            slotIndex = 1,
            brushKind = BrushKind.FINELINER.name,
            colorArgb = 0xFF0E1014.toInt(),
            sizeUnits = 5.0f,
            lineStyle = LineStyle.SOLID.name,
            graphiteHardness = null,
        ),
        PenSlotEntity(
            id = "slot_eng_2",
            mode = WorkspaceMode.ENGINEERING.name,
            slotIndex = 2,
            brushKind = BrushKind.GRAPHITE.name,
            colorArgb = GraphiteHardness.HB.defaultColorArgb,
            sizeUnits = 5.0f,
            lineStyle = LineStyle.SOLID.name,
            graphiteHardness = GraphiteHardness.HB.name,
        ),
    )

    fun starterNotebook(now: Long): NotebookEntity = NotebookEntity(
        id = SeedIds.STARTER_NOTEBOOK,
        subjectId = SeedIds.SUBJECT_TM,
        title = "Statik — Lecture 01",
        paperType = PaperType.WARM_IVORY.name,
        alwaysLight = false,
        defaultTemplate = TemplateType.GRID_5MM.name,
        workspaceMode = WorkspaceMode.ENGINEERING.name,
        sourcePdfId = null,
        isQuickNote = false,
        isArchived = false,
        createdAt = now,
        updatedAt = now,
        lastOpenedAt = now,
    )

    fun starterPage(now: Long): PageEntity = PageEntity(
        id = SeedIds.STARTER_PAGE,
        notebookId = SeedIds.STARTER_NOTEBOOK,
        position = 0,
        template = TemplateType.GRID_5MM.name,
        paperOverride = null,
        widthUnits = WorldUnits.A4_WIDTH_UNITS,
        heightUnits = WorldUnits.A4_HEIGHT_UNITS,
        pdfId = null,
        pdfPageIndex = null,
        marginRightUnits = 0f,
        marginBottomUnits = 0f,
        nextZIndex = 1L,
        contentVersion = 0L,
        indexedVersion = 0L,
        createdAt = now,
        updatedAt = now,
    )
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ArchNoteDatabase =
        Room.databaseBuilder(context, ArchNoteDatabase::class.java, "archnote.db")
            .addMigrations(
                ArchNoteDatabase.MIGRATION_1_2,
                ArchNoteDatabase.MIGRATION_2_3,
                ArchNoteDatabase.MIGRATION_3_4,
                ArchNoteDatabase.MIGRATION_4_5,
                ArchNoteDatabase.MIGRATION_5_6,
            )
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()

    @Provides fun provideSubjectDao(db: ArchNoteDatabase): SubjectDao = db.subjectDao()
    @Provides fun provideNotebookDao(db: ArchNoteDatabase): NotebookDao = db.notebookDao()
    @Provides fun providePageDao(db: ArchNoteDatabase): PageDao = db.pageDao()
    @Provides fun providePageContentDao(db: ArchNoteDatabase): PageContentDao = db.pageContentDao()
    @Provides fun providePenSlotDao(db: ArchNoteDatabase): PenSlotDao = db.penSlotDao()
    @Provides fun provideMediaDao(db: ArchNoteDatabase): MediaDao = db.mediaDao()
    @Provides fun provideOpenTabDao(db: ArchNoteDatabase): OpenTabDao = db.openTabDao()
    @Provides fun providePdfDocumentDao(db: ArchNoteDatabase): PdfDocumentDao = db.pdfDocumentDao()
    @Provides fun provideOutlineDao(db: ArchNoteDatabase): OutlineDao = db.outlineDao()
    @Provides fun provideSearchDao(db: ArchNoteDatabase): SearchDao = db.searchDao()
}
