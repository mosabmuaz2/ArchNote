package com.archnote.core.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.archnote.core.common.Clock
import com.archnote.core.common.IoDispatcher
import com.archnote.core.common.UuidV7
import com.archnote.core.database.dao.MediaDao
import com.archnote.core.database.entity.MediaEntity
import com.archnote.core.domain.CameraCaptureTarget
import com.archnote.core.domain.ImportedImageMedia
import com.archnote.core.domain.MediaRepository
import com.archnote.core.ink.ImageBitmapCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Local content-addressed media importer (PROJECT_SPEC §5.2 & Phase 3A):
 * - Decodes gallery, camera, and clipboard URIs via `ImageDecoder` (EXIF orientation auto-applied)
 * - Downscales long edge to `<= 2400 px` for sharp lecture diagrams + fast 120 Hz canvas rendering
 * - Compresses to WebP (lossless if alpha, lossy q=90 otherwise), deduplicates by SHA-256
 * - Writes atomically (`*.tmp` -> `renameTo`) under `files/media/images/{sha256}.webp`
 */
@Singleton
class MediaRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaDao: MediaDao,
    private val imageBitmapCache: ImageBitmapCache,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val clock: Clock,
) : MediaRepository {

    override suspend fun importFromUri(uriString: String): ImportedImageMedia? = withContext(ioDispatcher) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
        val decoded = runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val longEdge = maxOf(w, h)
                if (longEdge > MAX_IMPORT_EDGE_PX && longEdge > 0) {
                    val scale = MAX_IMPORT_EDGE_PX.toFloat() / longEdge.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        }.getOrNull() ?: runCatching {
            // Fallback for exotic screenshot / clipboard content:// URIs where ImageDecoder rejects headers
            context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream)?.let { raw ->
                    val longEdge = maxOf(raw.width, raw.height)
                    if (longEdge > MAX_IMPORT_EDGE_PX && longEdge > 0) {
                        val scale = MAX_IMPORT_EDGE_PX.toFloat() / longEdge.toFloat()
                        Bitmap.createScaledBitmap(
                            raw,
                            (raw.width * scale).roundToInt().coerceAtLeast(1),
                            (raw.height * scale).roundToInt().coerceAtLeast(1),
                            true,
                        )
                    } else {
                        raw
                    }
                }
            }
        }.getOrNull() ?: return@withContext null

        val hasAlpha = decoded.hasAlpha()
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (hasAlpha) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        val bytes = ByteArrayOutputStream().use { out ->
            val quality = if (hasAlpha) 100 else 90
            if (!decoded.compress(format, quality, out)) {
                return@withContext null
            }
            out.toByteArray()
        }

        val sha256 = sha256Hex(bytes)
        val relPath = "media/images/$sha256.webp"
        val destFile = File(context.filesDir, relPath)
        destFile.parentFile?.mkdirs()

        if (!destFile.exists() || destFile.length() <= 0L) {
            val tmp = File(destFile.parentFile, "$sha256.webp.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
        }
        if (!destFile.exists() || destFile.length() <= 0L) {
            return@withContext null
        }

        val now = clock.nowMillis()
        mediaDao.upsert(
            MediaEntity(
                sha256 = sha256,
                kind = "IMAGE",
                mimeType = "image/webp",
                relativePath = relPath,
                byteSize = destFile.length(),
                widthPx = decoded.width,
                heightPx = decoded.height,
                createdAt = now,
            ),
        )
        imageBitmapCache.put(sha256, decoded)

        ImportedImageMedia(
            sha256 = sha256,
            filePath = destFile.absolutePath,
            widthPx = decoded.width,
            heightPx = decoded.height,
        )
    }

    override suspend fun createTempCameraOutput(): CameraCaptureTarget = withContext(ioDispatcher) {
        val camDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(camDir, "${UuidV7.next(clock.nowMillis())}.jpg")
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        CameraCaptureTarget(
            contentUri = uri.toString(),
            tempFilePath = file.absolutePath,
        )
    }

    override suspend fun deleteTempFile(tempFilePath: String) {
        withContext(ioDispatcher) {
            runCatching { File(tempFilePath).delete() }
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(HEX_CHARS[(b.toInt() shr 4) and 0xF])
            sb.append(HEX_CHARS[b.toInt() and 0xF])
        }
        return sb.toString()
    }

    companion object {
        private const val MAX_IMPORT_EDGE_PX = 2400
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
