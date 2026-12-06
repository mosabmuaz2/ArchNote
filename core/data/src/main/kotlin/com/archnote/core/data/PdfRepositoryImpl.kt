package com.archnote.core.data

import android.content.Context
import android.net.Uri
import com.archnote.core.common.IoDispatcher
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.PageRepository
import com.archnote.core.domain.PdfRepository
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
import com.archnote.core.model.PdfImportResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
    ): Result<Int> = exportPagesInternal(
        notebookId = notebookId,
        pageIds = null,
        destinationUriString = destinationUriString,
        onProgress = onProgress,
    )

    override suspend fun exportSelectedPagesToPdf(
        notebookId: String,
        pageIds: List<String>,
        destinationUriString: String,
        onProgress: (PdfExportProgress) -> Unit,
    ): Result<Int> = exportPagesInternal(
        notebookId = notebookId,
        pageIds = pageIds,
        destinationUriString = destinationUriString,
        onProgress = onProgress,
    )

    private suspend fun exportPagesInternal(
        notebookId: String,
        pageIds: List<String>?,
        destinationUriString: String,
        onProgress: (PdfExportProgress) -> Unit,
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            pageRepository.flush()
            val notebook = notebookRepository.getNotebook(notebookId)
                ?: throw IllegalStateException("Notebook not found.")
            val allPages = notebookRepository.getPages(notebookId).sortedBy { it.position }
            val pages = if (pageIds.isNullOrEmpty()) {
                allPages
            } else {
                val allowed = pageIds.toHashSet()
                allPages.filter { it.id in allowed }
            }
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

    override suspend fun printNotebook(
        activityContext: Context,
        notebookId: String,
        pageIds: List<String>?,
    ): Result<Unit> = runCatching {
        val (notebook, firstPage) = withContext(ioDispatcher) {
            pageRepository.flush()
            val nb = notebookRepository.getNotebook(notebookId)
                ?: throw IllegalStateException("Notebook not found.")
            val pages = notebookRepository.getPages(notebookId).sortedBy { it.position }
            val first = if (pageIds.isNullOrEmpty()) {
                pages.firstOrNull()
            } else {
                val allowed = pageIds.toHashSet()
                pages.firstOrNull { it.id in allowed } ?: pages.firstOrNull()
            }
            nb to first
        }
        val (paperSize, orientation) = if (firstPage != null) {
            PaperSize.detectFromWorldUnits(firstPage.logicalWidthUnits, firstPage.logicalHeightUnits)
        } else {
            notebook.defaultPaperSize to notebook.defaultPaperOrientation
        }
        val adapter = ArchNotePrintAdapter(
            appContext = context.applicationContext,
            notebookId = notebookId,
            jobTitle = notebook.title,
            requestedPageIds = pageIds,
            notebookRepository = notebookRepository,
            pageRepository = pageRepository,
            resolvePdfPath = ::resolvePdfAbsolutePath,
            ioDispatcher = ioDispatcher,
        )
        withContext(Dispatchers.Main) {
            ArchNotePrintAdapter.launchSystemPrint(
                activityContext = activityContext,
                jobName = "ArchNote — ${notebook.title}",
                adapter = adapter,
                paperSize = paperSize,
                orientation = orientation,
            )
        }
    }

    override fun resolvePdfAbsolutePath(pdfAssetPath: String?): String? =
        importEngine.resolvePdfAbsolutePath(pdfAssetPath)

    override suspend fun readPageDimensionsWorldUnits(pdfAbsolutePath: String): List<Pair<Float, Float>> =
        importEngine.readPageDimensionsWorldUnits(pdfAbsolutePath)
}
