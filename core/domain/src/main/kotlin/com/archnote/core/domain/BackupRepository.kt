package com.archnote.core.domain

import com.archnote.core.model.BackupManifest

interface BackupRepository {
    suspend fun exportBackup(
        destinationUriString: String,
        onProgress: (String) -> Unit = {},
    ): Result<BackupManifest>

    suspend fun restoreBackup(
        sourceUriString: String,
        onProgress: (String) -> Unit = {},
    ): Result<BackupManifest>

    fun defaultBackupFileName(): String
}
