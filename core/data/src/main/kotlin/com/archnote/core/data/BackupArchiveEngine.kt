package com.archnote.core.data

import com.archnote.core.model.BackupFileEntry
import com.archnote.core.model.BackupManifest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class StagedBackupResult(
    val manifest: BackupManifest,
    val stagedDbFile: File,
    val stagedMediaDir: File,
)

/**
 * Pure, JVM-testable 100% offline `.archnote.zip` packaging, SHA-256 verification,
 * staged extraction (with Zip Slip defense), and atomic live-file swap with automatic rollback.
 */
object BackupArchiveEngine {

    private const val BUFFER_SIZE = 8 * 1024
    private val HEX_CHARS = "0123456789abcdef".toCharArray()
    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun defaultBackupFileName(epochMs: Long): String {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)
            .withZone(ZoneId.systemDefault())
        return "ArchNote-${formatter.format(Instant.ofEpochMilli(epochMs))}.archnote.zip"
    }

    /**
     * Streams [dbFile] + all files under [mediaRootDir] + `manifest.json` into [outputStream].
     * Never buffers whole media files in memory.
     */
    fun createBackupArchive(
        dbFile: File,
        mediaRootDir: File?,
        outputStream: OutputStream,
        dbSchemaVersion: Int,
        appVersion: String,
        createdAtEpochMs: Long,
        onProgress: (String) -> Unit = {},
    ): BackupManifest {
        require(dbFile.exists() && dbFile.isFile) { "Database file does not exist: ${dbFile.absolutePath}" }

        onProgress("Computing checksums…")
        val items = ArrayList<Pair<String, File>>()
        items.add(BackupManifest.DB_ENTRY_NAME to dbFile)

        if (mediaRootDir != null && mediaRootDir.exists() && mediaRootDir.isDirectory) {
            val mediaFiles = mediaRootDir.walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.relativeTo(mediaRootDir).path.replace('\\', '/') }
                .toList()
            for (file in mediaFiles) {
                val rel = file.relativeTo(mediaRootDir).path.replace('\\', '/')
                items.add("media/$rel" to file)
            }
        }

        val entries = ArrayList<BackupFileEntry>(items.size)
        var totalBytes = 0L
        for ((entryPath, file) in items) {
            val size = file.length()
            val sha = computeFileSha256(file)
            totalBytes += size
            entries.add(BackupFileEntry(path = entryPath, sha256 = sha, bytes = size))
        }

        val manifest = BackupManifest(
            format = BackupManifest.FORMAT_ID,
            formatVersion = BackupManifest.CURRENT_FORMAT_VERSION,
            dbSchemaVersion = dbSchemaVersion,
            appVersion = appVersion,
            createdAtIso = Instant.ofEpochMilli(createdAtEpochMs).toString(),
            createdAtEpochMs = createdAtEpochMs,
            fileCount = entries.size,
            totalBytes = totalBytes,
            files = entries,
        )

        onProgress("Packaging ${entries.size} files…")
        val manifestBytes = json.encodeToString(manifest).toByteArray(Charsets.UTF_8)
        val buffer = ByteArray(BUFFER_SIZE)

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->
            zipOut.putNextEntry(ZipEntry(BackupManifest.MANIFEST_ENTRY_NAME))
            zipOut.write(manifestBytes)
            zipOut.closeEntry()

            for ((entryPath, file) in items) {
                zipOut.putNextEntry(ZipEntry(entryPath))
                FileInputStream(file).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        zipOut.write(buffer, 0, read)
                    }
                }
                zipOut.closeEntry()
            }
        }

        return manifest
    }

    /**
     * Stream-extracts [inputStream] into a clean [stagingDir] and strictly validates:
     * 1. Zip Slip protection (all paths remain strictly inside [stagingDir])
     * 2. Valid `manifest.json` with supported format, formatVersion, and dbSchemaVersion
     * 3. `db/archnote.db` exists and starts with a valid SQLite 3 header
     * 4. Every file listed in `manifest.files` exists and matches its exact byte size & SHA-256
     *
     * On any error, cleans up [stagingDir] and returns `Result.failure(...)` without touching live data.
     */
    fun validateAndStageBackup(
        inputStream: InputStream,
        stagingDir: File,
        maxSupportedSchemaVersion: Int,
        onProgress: (String) -> Unit = {},
    ): Result<StagedBackupResult> {
        return runCatching {
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            onProgress("Extracting archive…")
            val canonicalStaging = stagingDir.canonicalFile
            val buffer = ByteArray(BUFFER_SIZE)
            var extractedEntries = 0

            ZipInputStream(BufferedInputStream(inputStream)).use { zipIn ->
                while (true) {
                    val entry = zipIn.nextEntry ?: break
                    val normalizedName = entry.name.replace('\\', '/')
                    if (normalizedName.isBlank() || normalizedName.startsWith("/") || normalizedName.contains("..")) {
                        throw IllegalArgumentException("Unsafe archive entry path: ${entry.name}")
                    }
                    val target = File(stagingDir, normalizedName).canonicalFile
                    if (!target.path.startsWith(canonicalStaging.path + File.separator)) {
                        throw IllegalArgumentException("Zip Slip path rejected: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val read = zipIn.read(buffer)
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                            }
                        }
                        extractedEntries++
                    }
                    zipIn.closeEntry()
                }
            }

            if (extractedEntries == 0) {
                throw IllegalArgumentException("Backup archive is empty or not a valid ZIP file.")
            }

            onProgress("Validating manifest & checksums…")
            val manifestFile = File(stagingDir, BackupManifest.MANIFEST_ENTRY_NAME)
            if (!manifestFile.exists() || !manifestFile.isFile) {
                throw IllegalArgumentException("Missing manifest.json in backup archive.")
            }

            val manifest = json.decodeFromString<BackupManifest>(manifestFile.readText(Charsets.UTF_8))
            if (manifest.format != BackupManifest.FORMAT_ID) {
                throw IllegalArgumentException("Unsupported backup format: ${manifest.format}")
            }
            if (manifest.formatVersion < 1 || manifest.formatVersion > BackupManifest.CURRENT_FORMAT_VERSION) {
                throw IllegalArgumentException("Unsupported backup format version: ${manifest.formatVersion}")
            }
            if (manifest.dbSchemaVersion < 1 || manifest.dbSchemaVersion > maxSupportedSchemaVersion) {
                throw IllegalArgumentException(
                    "Backup schema v${manifest.dbSchemaVersion} is newer than supported v$maxSupportedSchemaVersion.",
                )
            }
            if (manifest.files.isEmpty()) {
                throw IllegalArgumentException("Backup manifest contains no files.")
            }

            for (entry in manifest.files) {
                val safePath = entry.path.replace('\\', '/')
                if (safePath.startsWith("/") || safePath.contains("..")) {
                    throw IllegalArgumentException("Unsafe file path in manifest: ${entry.path}")
                }
                val file = File(stagingDir, safePath).canonicalFile
                if (!file.path.startsWith(canonicalStaging.path + File.separator) || !file.exists() || !file.isFile) {
                    throw IllegalArgumentException("Missing file in backup archive: ${entry.path}")
                }
                if (file.length() != entry.bytes) {
                    throw IllegalArgumentException("Size mismatch for ${entry.path}: expected ${entry.bytes}, got ${file.length()}")
                }
                val actualSha = computeFileSha256(file)
                if (!actualSha.equals(entry.sha256, ignoreCase = true)) {
                    throw IllegalArgumentException("Checksum mismatch for ${entry.path} (archive may be corrupted).")
                }
            }

            val stagedDb = File(stagingDir, BackupManifest.DB_ENTRY_NAME)
            if (!stagedDb.exists() || !hasSqliteHeader(stagedDb)) {
                throw IllegalArgumentException("Backup database is missing or not a valid SQLite file.")
            }

            val stagedMedia = File(stagingDir, "media")
            StagedBackupResult(
                manifest = manifest,
                stagedDbFile = stagedDb,
                stagedMediaDir = stagedMedia,
            )
        }.onFailure {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    /**
     * Atomically swaps [stagedDbFile] + [stagedMediaDir] into [liveDbFile] + [liveMediaDir],
     * keeping a rollback copy in [rollbackDir] until the swap completes cleanly.
     * On any failure, restores the previous live DB and media from [rollbackDir].
     */
    fun swapLiveFilesAtomically(
        stagedDbFile: File,
        stagedMediaDir: File,
        liveDbFile: File,
        liveMediaDir: File,
        rollbackDir: File,
    ) {
        if (rollbackDir.exists()) rollbackDir.deleteRecursively()
        rollbackDir.mkdirs()

        val liveWal = File("${liveDbFile.absolutePath}-wal")
        val liveShm = File("${liveDbFile.absolutePath}-shm")
        val rollbackDb = File(rollbackDir, "archnote.db")
        val rollbackWal = File(rollbackDir, "archnote.db-wal")
        val rollbackShm = File(rollbackDir, "archnote.db-shm")
        val rollbackMedia = File(rollbackDir, "media")

        var movedLiveDb = false
        var movedLiveMedia = false

        try {
            // 1. Move existing live files to rollback directory
            if (liveDbFile.exists()) {
                moveOrCopyFile(liveDbFile, rollbackDb)
                movedLiveDb = true
            }
            if (liveWal.exists()) moveOrCopyFile(liveWal, rollbackWal)
            if (liveShm.exists()) moveOrCopyFile(liveShm, rollbackShm)
            if (liveMediaDir.exists()) {
                moveOrCopyDirectory(liveMediaDir, rollbackMedia)
                movedLiveMedia = true
            }

            // 2. Move staged DB & media into live locations
            liveDbFile.parentFile?.mkdirs()
            moveOrCopyFile(stagedDbFile, liveDbFile)

            if (stagedMediaDir.exists() && stagedMediaDir.isDirectory) {
                moveOrCopyDirectory(stagedMediaDir, liveMediaDir)
            } else {
                liveMediaDir.mkdirs()
            }

            // 3. Clean up rollback directory on success
            runCatching { rollbackDir.deleteRecursively() }
        } catch (t: Throwable) {
            // Rollback live files so existing library remains intact!
            runCatching {
                liveDbFile.delete()
                liveWal.delete()
                liveShm.delete()
                if (movedLiveDb && rollbackDb.exists()) moveOrCopyFile(rollbackDb, liveDbFile)
                if (rollbackWal.exists()) moveOrCopyFile(rollbackWal, liveWal)
                if (rollbackShm.exists()) moveOrCopyFile(rollbackShm, liveShm)
                if (liveMediaDir.exists()) liveMediaDir.deleteRecursively()
                if (movedLiveMedia && rollbackMedia.exists()) moveOrCopyDirectory(rollbackMedia, liveMediaDir)
            }
            throw t
        }
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        val hash = digest.digest()
        val sb = StringBuilder(hash.size * 2)
        for (b in hash) {
            sb.append(HEX_CHARS[(b.toInt() shr 4) and 0xF])
            sb.append(HEX_CHARS[b.toInt() and 0xF])
        }
        return sb.toString()
    }

    private fun hasSqliteHeader(file: File): Boolean {
        if (file.length() < SQLITE_MAGIC.size) return false
        val header = ByteArray(SQLITE_MAGIC.size)
        FileInputStream(file).use { input ->
            val read = input.read(header)
            if (read != SQLITE_MAGIC.size) return false
        }
        return header.contentEquals(SQLITE_MAGIC)
    }

    private fun moveOrCopyFile(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        if (dst.exists()) dst.delete()
        if (!src.renameTo(dst)) {
            src.copyTo(dst, overwrite = true)
            src.delete()
        }
    }

    private fun moveOrCopyDirectory(src: File, dst: File) {
        if (dst.exists()) dst.deleteRecursively()
        dst.parentFile?.mkdirs()
        if (!src.renameTo(dst)) {
            src.copyRecursively(dst, overwrite = true)
            src.deleteRecursively()
        }
    }
}
