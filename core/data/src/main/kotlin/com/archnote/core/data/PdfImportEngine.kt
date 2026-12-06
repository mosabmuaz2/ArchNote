package com.archnote.core.data

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.archnote.core.common.Clock
import com.archnote.core.common.IoDispatcher
import com.archnote.core.common.UuidV7
import com.archnote.core.database.dao.MediaDao
import com.archnote.core.database.dao.NotebookDao
import com.archnote.core.database.dao.PageDao
import com.archnote.core.database.dao.PdfDocumentDao
import com.archnote.core.database.dao.SubjectDao
import com.archnote.core.database.entity.MediaEntity
import com.archnote.core.database.entity.NotebookEntity
import com.archnote.core.database.entity.PageEntity
import com.archnote.core.database.entity.PdfDocumentEntity
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
import com.archnote.core.model.PdfImportResult
import com.archnote.core.model.PdfPageLayoutMath
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.WorkspaceMode
import com.archnote.core.model.WorldUnits
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * High-speed, content-addressed PDF import engine (Phase 5B).
 *
 * - Copies the user-selected SAF PDF privately into `filesDir/media/pdf/{sha256}.pdf`
 *   so it survives SAF permission revocations and is automatically included in `.archnote.zip` backups.
 * - Reads exact physical dimensions of every page in PDF points (`1 pt = 254/72` world units = `0.1 mm`)
 *   and applies the chosen [com.archnote.core.model.PdfMarginExpansionMode].
 * - Inserts Room `MediaEntity`, `PdfDocumentEntity`, `NotebookEntity`, and all `PageEntity` rows.
 */
@Singleton
class PdfImportEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaDao: MediaDao,
    private val pdfDocumentDao: PdfDocumentDao,
    private val notebookDao: NotebookDao,
    private val pageDao: PageDao,
    private val subjectDao: SubjectDao,
    private val searchIndexEngine: SearchIndexEngine,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val clock: Clock,
) {

    suspend fun inspectPdfUri(uriString: String): Result<PdfImportPreview> = withContext(ioDispatcher) {
        runCatching {
            val uri = Uri.parse(uriString)
            val displayName = queryDisplayName(uri) ?: "Imported PDF.pdf"
            val suggestedTitle = displayName
                .removeSuffix(".pdf")
                .removeSuffix(".PDF")
                .trim()
                .ifBlank { "Imported PDF" }

            val pageCount = context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            } ?: throw IllegalStateException("Could not open PDF file.")

            if (pageCount <= 0) {
                throw IllegalArgumentException("Selected PDF contains no pages.")
            }

            PdfImportPreview(
                uriString = uriString,
                suggestedTitle = suggestedTitle,
                originalFileName = displayName,
                pageCount = pageCount,
            )
        }
    }

    suspend fun importPdf(
        request: PdfImportRequest,
        onProgress: (String) -> Unit = {},
    ): Result<PdfImportResult> = withContext(ioDispatcher) {
        runCatching {
            val uri = Uri.parse(request.sourceUriString)
            val originalFileName = queryDisplayName(uri) ?: "${request.notebookTitle.ifBlank { "Document" }}.pdf"

            onProgress("Copying PDF into notebook storage…")
            val pdfDir = File(context.filesDir, PDF_RELATIVE_DIR).apply { mkdirs() }
            val tempFile = File(pdfDir, "import-${System.nanoTime()}.tmp")

            val (sha256, byteSize) = try {
                val digest = MessageDigest.getInstance("SHA-256")
                var totalBytes = 0L
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open PDF for reading.")
                input.use { src ->
                    FileOutputStream(tempFile).use { dst ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = src.read(buffer)
                            if (read <= 0) break
                            dst.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            totalBytes += read
                        }
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                hash to totalBytes
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                throw t
            }

            val relativePath = "$PDF_RELATIVE_DIR/$sha256.pdf"
            val targetFile = File(context.filesDir, relativePath)
            if (!targetFile.exists() || targetFile.length() != byteSize) {
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
            } else {
                tempFile.delete()
            }

            onProgress("Reading PDF page geometry…")
            val pageDimensionsUnits = readAllPageDimensionsWorldUnits(targetFile)
            if (pageDimensionsUnits.isEmpty()) {
                throw IllegalArgumentException("PDF has no readable pages.")
            }

            onProgress("Creating notebook (${pageDimensionsUnits.size} pages)…")
            val now = clock.nowMillis()
            val pdfId = UuidV7.next(now)
            val notebookId = UuidV7.next(now + 1)

            mediaDao.upsert(
                MediaEntity(
                    sha256 = sha256,
                    kind = "PDF",
                    mimeType = "application/pdf",
                    relativePath = relativePath,
                    byteSize = byteSize,
                    widthPx = null,
                    heightPx = null,
                    createdAt = now,
                ),
            )
            pdfDocumentDao.upsert(
                PdfDocumentEntity(
                    id = pdfId,
                    mediaSha256 = sha256,
                    originalFileName = originalFileName,
                    pageCount = pageDimensionsUnits.size,
                    textExtracted = false,
                    importedAt = now,
                ),
            )

            val notebookTitle = request.notebookTitle.trim().ifBlank {
                originalFileName.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "Imported PDF" }
            }
            val marginTemplate = request.marginPattern.templateType
            notebookDao.upsert(
                NotebookEntity(
                    id = notebookId,
                    subjectId = request.subjectId,
                    title = notebookTitle,
                    paperType = PaperType.PURE_WHITE.name,
                    alwaysLight = true,
                    defaultTemplate = marginTemplate.name,
                    workspaceMode = WorkspaceMode.STUDY.name,
                    scrollingDirection = ScrollingDirection.VERTICAL.name,
                    coverStyleId = com.archnote.core.model.NotebookCoverCatalog.DEFAULT_PDF_COVER_ID,
                    sourcePdfId = pdfId,
                    isQuickNote = false,
                    isArchived = false,
                    createdAt = now,
                    updatedAt = now,
                    lastOpenedAt = now,
                ),
            )

            val pageEntities = pageDimensionsUnits.mapIndexed { idx, (slideW, slideH) ->
                val layout = PdfPageLayoutMath.computeLayout(
                    slideWidthUnits = slideW,
                    slideHeightUnits = slideH,
                    mode = request.marginMode,
                )
                PageEntity(
                    id = UuidV7.next(now + 2L + idx),
                    notebookId = notebookId,
                    position = idx,
                    template = marginTemplate.name,
                    paperOverride = null,
                    widthUnits = layout.slideRect.width,
                    heightUnits = layout.slideRect.height,
                    pdfId = pdfId,
                    pdfAssetPath = relativePath,
                    pdfPageIndex = idx,
                    marginRightUnits = layout.marginRightUnits,
                    marginBottomUnits = layout.marginBottomUnits,
                    nextZIndex = 1L,
                    contentVersion = 0L,
                    indexedVersion = 0L,
                    createdAt = now,
                    updatedAt = now,
                )
            }
            pageEntities.chunked(200).forEach { chunk ->
                pageDao.upsertAll(chunk)
            }

            onProgress("Indexing PDF text for offline search…")
            runCatching {
                val domainPages = pageEntities.map { e ->
                    com.archnote.core.model.Page(
                        id = e.id,
                        notebookId = e.notebookId,
                        position = e.position,
                        template = marginTemplate,
                        paperOverride = null,
                        widthUnits = e.widthUnits,
                        heightUnits = e.heightUnits,
                        pdfId = e.pdfId,
                        pdfAssetPath = e.pdfAssetPath,
                        pdfPageIndex = e.pdfPageIndex,
                        marginRightUnits = e.marginRightUnits,
                        marginBottomUnits = e.marginBottomUnits,
                        contentVersion = e.contentVersion,
                        createdAt = e.createdAt,
                        updatedAt = e.updatedAt,
                    )
                }
                searchIndexEngine.indexPdfPages(targetFile.absolutePath, domainPages)
            }

            PdfImportResult(
                notebookId = notebookId,
                title = notebookTitle,
                pageCount = pageEntities.size,
            )
        }
    }

    fun resolvePdfAbsolutePath(pdfAssetPath: String?): String? {
        if (pdfAssetPath.isNullOrBlank()) return null
        val file = File(pdfAssetPath)
        return if (file.isAbsolute) file.absolutePath else File(context.filesDir, pdfAssetPath).absolutePath
    }

    suspend fun readPageDimensionsWorldUnits(pdfAbsolutePath: String): List<Pair<Float, Float>> =
        withContext(ioDispatcher) {
            val file = File(pdfAbsolutePath)
            if (!file.exists() || !file.isFile) return@withContext emptyList()
            runCatching { readAllPageDimensionsWorldUnits(file) }.getOrDefault(emptyList())
        }

    private fun readAllPageDimensionsWorldUnits(pdfFile: File): List<Pair<Float, Float>> {
        val result = ArrayList<Pair<Float, Float>>()
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val wPts = page.width.toFloat()
                        val hPts = page.height.toFloat()
                        val wUnits = if (wPts > 1f) {
                            PdfPageLayoutMath.pointsToWorldUnits(wPts)
                        } else {
                            WorldUnits.A4_WIDTH_UNITS
                        }
                        val hUnits = if (hPts > 1f) {
                            PdfPageLayoutMath.pointsToWorldUnits(hPts)
                        } else {
                            WorldUnits.A4_HEIGHT_UNITS
                        }
                        result.add(wUnits to hUnits)
                    }
                }
            }
        }
        return result
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    companion object {
        const val PDF_RELATIVE_DIR = "media/pdf"
    }
}
