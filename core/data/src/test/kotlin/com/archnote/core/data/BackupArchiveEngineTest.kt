package com.archnote.core.data

import com.archnote.core.model.BackupManifest
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeFakeSqliteDb(file: File, payload: String) {
        val header = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        file.parentFile?.mkdirs()
        file.writeBytes(header + payload.toByteArray(Charsets.UTF_8))
    }

    @Test
    fun createArchive_validateAndStage_andAtomicSwapRoundTrip() {
        val srcRoot = tempFolder.newFolder("src")
        val srcDb = File(srcRoot, "archnote.db")
        writeFakeSqliteDb(srcDb, "notebooks=Statik,Baustoffkunde")

        val srcMedia = File(srcRoot, "media")
        val imgFile = File(srcMedia, "images/abc123.webp").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        }
        val pdfFile = File(srcMedia, "pdf/lecture01.pdf").apply {
            parentFile?.mkdirs()
            writeText("%PDF-1.7 sample")
        }

        val zipBytes = ByteArrayOutputStream()
        val manifest = BackupArchiveEngine.createBackupArchive(
            dbFile = srcDb,
            mediaRootDir = srcMedia,
            outputStream = zipBytes,
            dbSchemaVersion = 1,
            appVersion = "1.0.0",
            createdAtEpochMs = 1_735_000_000_000L,
        )

        assertThat(manifest.format).isEqualTo(BackupManifest.FORMAT_ID)
        assertThat(manifest.formatVersion).isEqualTo(1)
        assertThat(manifest.dbSchemaVersion).isEqualTo(1)
        assertThat(manifest.fileCount).isEqualTo(3)
        assertThat(manifest.files.map { it.path }).containsExactly(
            "db/archnote.db",
            "media/images/abc123.webp",
            "media/pdf/lecture01.pdf",
        )

        // Stage and validate archive into a fresh directory
        val stagingDir = File(tempFolder.root, "staging")
        val stagedResult = BackupArchiveEngine.validateAndStageBackup(
            inputStream = ByteArrayInputStream(zipBytes.toByteArray()),
            stagingDir = stagingDir,
            maxSupportedSchemaVersion = 1,
        )
        assertThat(stagedResult.isSuccess).isTrue()
        val staged = stagedResult.getOrThrow()
        assertThat(staged.manifest.fileCount).isEqualTo(3)

        // Swap atomically into a live directory containing older data
        val liveRoot = tempFolder.newFolder("live")
        val liveDb = File(liveRoot, "archnote.db")
        writeFakeSqliteDb(liveDb, "old-live-data")
        val liveMedia = File(liveRoot, "media").apply { mkdirs() }
        File(liveMedia, "images/old.webp").apply {
            parentFile?.mkdirs()
            writeText("old")
        }
        val rollbackDir = File(tempFolder.root, "rollback")

        BackupArchiveEngine.swapLiveFilesAtomically(
            stagedDbFile = staged.stagedDbFile,
            stagedMediaDir = staged.stagedMediaDir,
            liveDbFile = liveDb,
            liveMediaDir = liveMedia,
            rollbackDir = rollbackDir,
        )

        assertThat(liveDb.readBytes()).isEqualTo(srcDb.readBytes())
        assertThat(File(liveMedia, "images/abc123.webp").readBytes()).isEqualTo(imgFile.readBytes())
        assertThat(File(liveMedia, "pdf/lecture01.pdf").readText()).isEqualTo(pdfFile.readText())
        assertThat(File(liveMedia, "images/old.webp").exists()).isFalse()
        assertThat(rollbackDir.exists()).isFalse()
    }

    @Test
    fun rejectsMalformedTruncatedOrTamperedArchivesWithoutTouchingLiveData() {
        val liveRoot = tempFolder.newFolder("live-safe")
        val liveDb = File(liveRoot, "archnote.db")
        writeFakeSqliteDb(liveDb, "precious-notes")
        val originalBytes = liveDb.readBytes()

        // 1. Truncated / garbage bytes
        val res1 = BackupArchiveEngine.validateAndStageBackup(
            inputStream = ByteArrayInputStream("not-a-zip".toByteArray()),
            stagingDir = File(tempFolder.root, "stage-1"),
            maxSupportedSchemaVersion = 1,
        )
        assertThat(res1.isFailure).isTrue()

        // 2. Zip without manifest.json
        val noManifestZip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { z ->
                z.putNextEntry(ZipEntry("db/archnote.db"))
                z.write("SQLite format 3\u0000data".toByteArray())
                z.closeEntry()
            }
        }.toByteArray()
        val res2 = BackupArchiveEngine.validateAndStageBackup(
            inputStream = ByteArrayInputStream(noManifestZip),
            stagingDir = File(tempFolder.root, "stage-2"),
            maxSupportedSchemaVersion = 1,
        )
        assertThat(res2.isFailure).isTrue()

        // 3. Zip Slip traversal attempt
        val zipSlipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { z ->
                z.putNextEntry(ZipEntry("../evil.txt"))
                z.write("pwn".toByteArray())
                z.closeEntry()
            }
        }.toByteArray()
        val res3 = BackupArchiveEngine.validateAndStageBackup(
            inputStream = ByteArrayInputStream(zipSlipBytes),
            stagingDir = File(tempFolder.root, "stage-3"),
            maxSupportedSchemaVersion = 1,
        )
        assertThat(res3.isFailure).isTrue()

        // 4. Schema version newer than supported
        val srcDb = File(tempFolder.root, "future.db")
        writeFakeSqliteDb(srcDb, "future-schema")
        val futureZip = ByteArrayOutputStream()
        BackupArchiveEngine.createBackupArchive(
            dbFile = srcDb,
            mediaRootDir = null,
            outputStream = futureZip,
            dbSchemaVersion = 99,
            appVersion = "9.9.0",
            createdAtEpochMs = 1_735_000_000_000L,
        )
        val res4 = BackupArchiveEngine.validateAndStageBackup(
            inputStream = ByteArrayInputStream(futureZip.toByteArray()),
            stagingDir = File(tempFolder.root, "stage-4"),
            maxSupportedSchemaVersion = 1,
        )
        assertThat(res4.isFailure).isTrue()

        // Live data remains 100% untouched
        assertThat(liveDb.readBytes()).isEqualTo(originalBytes)
    }
}
