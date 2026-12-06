package com.archnote.core.data

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.PageRepository
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PrintMediaId
import com.archnote.core.model.PrintMediaMapper
import com.archnote.core.model.PrintMediaSpec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/**
 * Direct Native Vector Printing adapter (Phase 6B).
 *
 * - Reuses our non-flattening vector [PdfExportEngine] off the main thread so printed documents
 *   preserve original PDF slides + crisp vector ink/shapes/ClassWiz formulas using **original
 *   light-paper colors** (never Smart Dark screen inversion).
 * - Automatically configures [PrintAttributes.MediaSize] (`ISO_A4`, `ISO_A5`, `ISO_A3`, `ISO_B5`,
 *   `NA_LETTER`) and Portrait/Landscape orientation matching the notebook's paper size.
 */
class ArchNotePrintAdapter(
    private val appContext: Context,
    private val notebookId: String,
    private val jobTitle: String,
    private val requestedPageIds: List<String>?,
    private val notebookRepository: NotebookRepository,
    private val pageRepository: PageRepository,
    private val resolvePdfPath: (String?) -> String?,
    private val ioDispatcher: CoroutineDispatcher,
) : PrintDocumentAdapter() {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var activeJob: Job? = null
    private var resolvedPagesCount: Int = 0

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                pageRepository.flush()
                val allPages = notebookRepository.getPages(notebookId).sortedBy { it.position }
                val targetPages = if (requestedPageIds.isNullOrEmpty()) {
                    allPages
                } else {
                    val allowed = requestedPageIds.toHashSet()
                    allPages.filter { it.id in allowed }
                }
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return@launch
                }
                if (targetPages.isEmpty()) {
                    callback.onLayoutFailed("No pages available to print.")
                    return@launch
                }
                resolvedPagesCount = targetPages.size
                val info = PrintDocumentInfo.Builder(sanitizeFileName(jobTitle))
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(targetPages.size)
                    .build()
                callback.onLayoutFinished(info, true)
            } catch (t: Throwable) {
                callback.onLayoutFailed(t.message ?: "Failed to prepare print layout.")
            }
        }
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        if (destination == null) {
            callback.onWriteFailed("Invalid print destination.")
            return
        }
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                pageRepository.flush()
                val notebook = notebookRepository.getNotebook(notebookId)
                    ?: throw IllegalStateException("Notebook not found.")
                val allPages = notebookRepository.getPages(notebookId).sortedBy { it.position }
                val targetPages = if (requestedPageIds.isNullOrEmpty()) {
                    allPages
                } else {
                    val allowed = requestedPageIds.toHashSet()
                    allPages.filter { it.id in allowed }
                }
                if (targetPages.isEmpty()) {
                    callback.onWriteFailed("No pages to print.")
                    return@launch
                }

                val requestedIntRanges = pages
                    ?.filter { it != PageRange.ALL_PAGES }
                    ?.map { it.start..it.end }
                    .orEmpty()
                val selectedIndices = PrintMediaMapper.expandPageRanges(
                    ranges = requestedIntRanges,
                    totalPages = targetPages.size,
                )
                val pagesToRender = selectedIndices.mapNotNull { targetPages.getOrNull(it) }
                if (pagesToRender.isEmpty()) {
                    callback.onWriteFailed("Selected print range is empty.")
                    return@launch
                }

                val inputs = pagesToRender.map { page ->
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                        return@launch
                    }
                    val content = pageRepository.loadPageContent(page.id)
                    val pdfAbsPath = resolvePdfPath(page.pdfAssetPath)
                    ExportPageInput(
                        page = page,
                        resolvedPdfFile = pdfAbsPath?.let { File(it) },
                        effectivePaper = page.paperOverride ?: notebook.paperType,
                        content = content,
                    )
                }

                FileOutputStream(destination.fileDescriptor).use { out ->
                    PdfExportEngine.exportPages(
                        context = appContext,
                        pages = inputs,
                        outputStream = out,
                    )
                }

                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return@launch
                }

                val writtenRanges = if (pages.isNullOrEmpty() || pages.any { it == PageRange.ALL_PAGES }) {
                    arrayOf(PageRange.ALL_PAGES)
                } else {
                    pages
                }
                callback.onWriteFinished(writtenRanges)
            } catch (t: Throwable) {
                callback.onWriteFailed(t.message ?: "Failed to render print PDF.")
            }
        }
    }

    override fun onFinish() {
        activeJob?.cancel()
        activeJob = null
    }

    companion object {
        fun buildPrintAttributes(
            paperSize: PaperSize,
            orientation: PaperOrientation,
        ): PrintAttributes {
            val spec = PrintMediaMapper.mapMediaSpec(paperSize, orientation)
            return buildPrintAttributes(spec)
        }

        fun buildPrintAttributes(spec: PrintMediaSpec): PrintAttributes {
            val baseMedia = when (spec.mediaId) {
                PrintMediaId.ISO_A4 -> PrintAttributes.MediaSize.ISO_A4
                PrintMediaId.ISO_A5 -> PrintAttributes.MediaSize.ISO_A5
                PrintMediaId.ISO_A3 -> PrintAttributes.MediaSize.ISO_A3
                PrintMediaId.ISO_B5 -> PrintAttributes.MediaSize.ISO_B5
                PrintMediaId.NA_LETTER -> PrintAttributes.MediaSize.NA_LETTER
            }
            val orientedMedia = if (spec.orientation == PaperOrientation.LANDSCAPE) {
                baseMedia.asLandscape()
            } else {
                baseMedia.asPortrait()
            }
            return PrintAttributes.Builder()
                .setMediaSize(orientedMedia)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
        }

        fun launchSystemPrint(
            activityContext: Context,
            jobName: String,
            adapter: ArchNotePrintAdapter,
            paperSize: PaperSize,
            orientation: PaperOrientation,
        ) {
            val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: throw IllegalStateException("Android PrintManager is unavailable on this device.")
            val attrs = buildPrintAttributes(paperSize, orientation)
            printManager.print(jobName, adapter, attrs)
        }

        private fun sanitizeFileName(title: String): String {
            val clean = title.trim().replace(Regex("[^A-Za-z0-9._\\- ]"), "_").ifBlank { "ArchNote" }
            return "$clean.pdf"
        }
    }
}
