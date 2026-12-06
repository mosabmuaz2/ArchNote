package com.archnote.core.data

import android.content.Context
import android.net.Uri
import android.database.sqlite.SQLiteDatabase
import com.archnote.core.common.Clock
import com.archnote.core.common.IoDispatcher
import com.archnote.core.database.ArchNoteDatabase
import com.archnote.core.domain.BackupRepository
import com.archnote.core.domain.PageRepository
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.ink.ImageBitmapCache
import com.archnote.core.model.BackupManifest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 100% offline full backup & restore implementation using Android Storage Access Framework
 * (`CreateDocument` / `OpenDocument`).
 */
@Singleton
class BackupRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: ArchNoteDatabase,
    private val pageRepository: PageRepository,
    private val settingsRepository: SettingsRepository,
    private val imageBitmapCache: ImageBitmapCache,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val clock: Clock,
) : BackupRepository {

    override fun defaultBackupFileName(): String =
        BackupArchiveEngine.defaultBackupFileName(clock.nowMillis())

    override suspend fun exportBackup(
        destinationUriString: String,
        onProgress: (String) -> Unit,
    ): Result<BackupManifest> = withContext(ioDispatcher) {
        runCatching {
            val uri = Uri.parse(destinationUriString)
            onProgress("Flushing pending writes…")
            pageRepository.flush()

            onProgress("Checkpointing database…")
            val writableDb = database.openHelper.writableDatabase
            writableDb.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
                if (cursor.moveToFirst()) {
                    // Consumed full checkpoint result
                }
            }

            val snapshotDir = File(context.cacheDir, "backup-export-tmp").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            val snapshotDbFile = File(snapshotDir, "archnote.db")
            try {
                // Copy checkpointed DB into a clean snapshot file so active connections never race
                val liveDbFile = context.getDatabasePath(DB_NAME)
                if (!liveDbFile.exists()) {
                    throw IllegalStateException("Live database file not found.")
                }
                liveDbFile.copyTo(snapshotDbFile, overwrite = true)

                val mediaRootDir = File(context.filesDir, "media")
                val appVersion = runCatching {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
                }.getOrDefault("1.0.0")
                val now = clock.nowMillis()

                val outputStream = context.contentResolver.openOutputStream(uri, "wt")
                    ?: throw IllegalStateException("Could not open destination file for writing.")

                val manifest = outputStream.use { out ->
                    BackupArchiveEngine.createBackupArchive(
                        dbFile = snapshotDbFile,
                        mediaRootDir = mediaRootDir,
                        outputStream = out,
                        dbSchemaVersion = CURRENT_DB_SCHEMA_VERSION,
                        appVersion = appVersion,
                        createdAtEpochMs = now,
                        onProgress = onProgress,
                    )
                }
                settingsRepository.setLastBackupAtEpochMs(now)
                manifest
            } finally {
                runCatching { snapshotDir.deleteRecursively() }
            }
        }
    }

    override suspend fun restoreBackup(
        sourceUriString: String,
        onProgress: (String) -> Unit,
    ): Result<BackupManifest> = withContext(ioDispatcher) {
        val stagingDir = File(context.cacheDir, "backup-staging")
        val rollbackDir = File(context.cacheDir, "backup-rollback")
        runCatching {
            val uri = Uri.parse(sourceUriString)
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not open backup archive for reading.")

            val staged = inputStream.use { input ->
                BackupArchiveEngine.validateAndStageBackup(
                    inputStream = input,
                    stagingDir = stagingDir,
                    maxSupportedSchemaVersion = CURRENT_DB_SCHEMA_VERSION,
                    onProgress = onProgress,
                ).getOrThrow()
            }

            // Run SQLite integrity_check on the staged DB BEFORE touching live data
            onProgress("Verifying database integrity…")
            verifySqliteIntegrity(staged.stagedDbFile)

            // Flush & close live DB right before atomic swap
            onProgress("Restoring library…")
            runCatching { pageRepository.flush() }
            database.close()

            val liveDbFile = context.getDatabasePath(DB_NAME)
            val liveMediaDir = File(context.filesDir, "media")

            BackupArchiveEngine.swapLiveFilesAtomically(
                stagedDbFile = staged.stagedDbFile,
                stagedMediaDir = staged.stagedMediaDir,
                liveDbFile = liveDbFile,
                liveMediaDir = liveMediaDir,
                rollbackDir = rollbackDir,
            )

            runCatching { imageBitmapCache.clear() }
            runCatching { stagingDir.deleteRecursively() }
            staged.manifest
        }.onFailure {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    private fun verifySqliteIntegrity(dbFile: File) {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (!cursor.moveToFirst() || !cursor.getString(0).equals("ok", ignoreCase = true)) {
                    throw IllegalArgumentException("Staged SQLite database failed integrity_check.")
                }
            }
        } finally {
            db.close()
        }
    }

    companion object {
        private const val DB_NAME = "archnote.db"
        const val CURRENT_DB_SCHEMA_VERSION = 2
    }
}
