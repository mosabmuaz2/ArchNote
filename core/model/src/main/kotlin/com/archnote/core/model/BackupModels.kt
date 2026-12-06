package com.archnote.core.model

import kotlinx.serialization.Serializable

@Serializable
data class BackupFileEntry(
    val path: String,
    val sha256: String,
    val bytes: Long,
)

@Serializable
data class BackupManifest(
    val format: String = FORMAT_ID,
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val dbSchemaVersion: Int,
    val appVersion: String,
    val createdAtIso: String,
    val createdAtEpochMs: Long,
    val fileCount: Int,
    val totalBytes: Long,
    val files: List<BackupFileEntry>,
) {
    companion object {
        const val FORMAT_ID = "archnote-backup"
        const val CURRENT_FORMAT_VERSION = 1
        const val MANIFEST_ENTRY_NAME = "manifest.json"
        const val DB_ENTRY_NAME = "db/archnote.db"
    }
}
