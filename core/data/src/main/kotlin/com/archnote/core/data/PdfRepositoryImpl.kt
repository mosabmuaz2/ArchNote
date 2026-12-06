package com.archnote.core.data

import android.content.Context
import android.net.Uri
import com.archnote.core.common.IoDispatcher
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.PageRepository
import com.archnote.core.domain.PdfRepository
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
import com.archnote.core.model.PdfImportResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PdfRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importEngine: PdfImportEngine,
    private val notebookRepository: NotebookRepository,
    private val pageRepository: PageRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PdfRepository {

    override suspend fun inspectPdfUri(uriString: String): Result<PdfImportPreview> =
        importEngine.inspectPdfUri(uriString)

    override suspend fun importPdf(
        request: PdfImportRequest,
        onProgress: (String) -> Unit,
    ): Result<PdfImportResult> = importEngine.importPdf(request, onProgress)

    override suspend fun exportNotebookToPdf(
        notebookId: String,
        destinationUriString: String,
        onProgress: (PdfExportProgress) -> Unit,
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            pageRepository.flush()
            val notebook = notebookRepository.getNotebook(notebookId)
                ?: throw IllegalStateException("Notebook not found.")
            val pages = notebookRepository.getPages(notebookId)
            if (pages.isEmpty()) {
                throw IllegalStateException("Notebook has no pages to export.")
            }

            val inputs = pages.mapIndexed { idx, page ->
                onProgress(
                    PdfExportProgress(
                        currentPage = idx + 1,
                        totalPages = pages.size,
                        stage = "Loading page ${idx + 1} of ${pages.size}…",
                    ),
                )
                val content = pageRepository.loadPageContent(page.id)
                val pdfAbsPath = resolvePdfAbsolutePath(page.pdfAssetPath)
                ExportPageInput(
                    page = page,
                    resolvedPdfFile = pdfAbsPath?.let { File(it) },
                    effectivePaper = page.paperOverride ?: notebook.paperType,
                    content = content,
                )
            }

            val uri = Uri.parse(destinationUriString)
            val outputStream = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw IllegalStateException("Could not open destination PDF file for writing.")

            outputStream.use { out ->
                PdfExportEngine.exportPages(
                    context = context,
                    pages = inputs,
                    outputStream = out,
                    onProgress = onProgress,
                )
            }
        }
    }

    override fun resolvePdfAbsolutePath(pdfAssetPath: String?): String? =
        importEngine.resolvePdfAbsolutePath(pdfAssetPath)

    override suspend fun readPageDimensionsWorldUnits(pdfAbsolutePath: String): List<Pair<Float, Float>> =
        importEngine.readPageDimensionsWorldUnits(pdfAbsolutePath)
}
