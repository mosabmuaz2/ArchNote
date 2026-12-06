package com.archnote.core.ink

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-DPI tile rendered asynchronously for the visible viewport region when zoomed past `1.35x`.
 */
@Immutable
data class PdfHighDpiTile(
    val pdfPath: String,
    val pageIndex: Int,
    val bitmap: Bitmap,
    val worldLeft: Float,
    val worldTop: Float,
    val worldRight: Float,
    val worldBottom: Float,
    val renderedScalePxPerUnit: Float,
) {
    fun coversRegion(
        visLeft: Float,
        visTop: Float,
        visRight: Float,
        visBottom: Float,
        currentScale: Float,
    ): Boolean {
        if (bitmap.isRecycled) return false
        val scaleRatio = currentScale / renderedScalePxPerUnit.coerceAtLeast(1e-4f)
        if (scaleRatio > 1.28f || scaleRatio < 0.72f) return false
        val tol = 2f
        return worldLeft <= visLeft + tol &&
            worldTop <= visTop + tol &&
            worldRight >= visRight - tol &&
            worldBottom >= visBottom - tol
    }
}

/**
 * Pure, JVM-testable serialized PDF page render queue guarded by a single [Mutex] on a
 * single-parallelism dispatcher. Guarantees `openPage -> render -> close` can NEVER overlap
 * concurrently (preventing `IllegalStateException` in Android's `PdfRenderer`) and increments
 * an observable revision counter every time a page finishes rendering.
 */
class SerializedPdfRenderQueue<T : Any>(
    dispatcher: CoroutineDispatcher,
    private val renderPage: suspend (pdfPath: String, pageIndex: Int) -> T?,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val renderMutex = Mutex()
    private val cache = ConcurrentHashMap<String, T>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    fun getCached(pdfPath: String, pageIndex: Int): T? = cache[key(pdfPath, pageIndex)]

    fun request(pdfPath: String, pageIndex: Int): Job? {
        if (pdfPath.isBlank() || pageIndex < 0) return null
        val k = key(pdfPath, pageIndex)
        if (cache.containsKey(k)) return null
        if (!inFlight.add(k)) return null
        return scope.launch {
            try {
                val rendered = renderMutex.withLock {
                    cache[k]?.let { return@withLock it }
                    renderPage(pdfPath, pageIndex)
                }
                if (rendered != null) {
                    cache[k] = rendered
                    _revision.value = _revision.value + 1L
                }
            } finally {
                inFlight.remove(k)
            }
        }
    }

    fun clear() {
        cache.clear()
        inFlight.clear()
    }

    private fun key(pdfPath: String, pageIndex: Int): String = "$pdfPath#$pageIndex"
}

/**
 * Pure JVM-testable trim decision for [PdfPageRenderer.trimMemory] under Android 17's stricter
 * runtime memory limits.
 */
internal data class PdfMemoryTrimAction(
    val targetCacheBytes: Int,
    val evictAll: Boolean,
    val dropHighDpiTile: Boolean,
    val closeOpenDocuments: Boolean,
)

internal object PdfMemoryTrimPolicy {
    @Suppress("DEPRECATION")
    fun resolve(level: Int, maxCacheBytes: Int): PdfMemoryTrimAction {
        val safeMax = maxCacheBytes.coerceAtLeast(1)
        return when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> PdfMemoryTrimAction(
                targetCacheBytes = 0,
                evictAll = true,
                dropHighDpiTile = true,
                closeOpenDocuments = true,
            )
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> PdfMemoryTrimAction(
                targetCacheBytes = (safeMax / 4).coerceAtLeast(1),
                evictAll = false,
                dropHighDpiTile = true,
                closeOpenDocuments = false,
            )
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> PdfMemoryTrimAction(
                targetCacheBytes = (safeMax / 2).coerceAtLeast(1),
                evictAll = false,
                dropHighDpiTile = true,
                closeOpenDocuments = false,
            )
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> PdfMemoryTrimAction(
                targetCacheBytes = ((safeMax * 3) / 4).coerceAtLeast(1),
                evictAll = false,
                dropHighDpiTile = false,
                closeOpenDocuments = false,
            )
            else -> PdfMemoryTrimAction(
                targetCacheBytes = safeMax,
                evictAll = false,
                dropHighDpiTile = false,
                closeOpenDocuments = false,
            )
        }
    }
}

/**
 * Zoom-Adaptive High-Res PDF Page Renderer (Phase 5B).
 *
 * - Guards ALL Android `PdfRenderer` `openPage -> render -> close` calls with a single [Mutex]
 *   on `Dispatchers.IO.limitedParallelism(1)`, reusing one open `PdfRenderer` per asset path safely
 *   so concurrent opens never throw `IllegalStateException`.
 * - Always clears every target bitmap with `bitmap.eraseColor(Color.WHITE)` before `pdfPage.render(...)`.
 * - Stores rendered page bitmaps / zoom tiles alongside an observable Compose state revision counter
 *   ([revision] & [version]) so `DrawingSurface` ALWAYS redraws the instant any page finishes rendering.
 */
@Stable
class PdfPageRenderer {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val rendererDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val scope = CoroutineScope(SupervisorJob() + rendererDispatcher)

    // Single Mutex guarding every PdfRenderer open/render/close operation across all jobs
    private val renderMutex = Mutex()

    private val maxCacheBytes: Int = min(
        (Runtime.getRuntime().maxMemory() / 10L).toInt().coerceAtLeast(16 * 1024 * 1024),
        48 * 1024 * 1024,
    )

    private val baseBitmapCache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    private val inFlightBaseKeys = ConcurrentHashMap.newKeySet<String>()

    private val _latestTileState = mutableStateOf<PdfHighDpiTile?>(null)
    private var activeTileJob: Job? = null

    private data class OpenDocument(
        val pfd: ParcelFileDescriptor,
        val renderer: PdfRenderer,
    ) {
        fun closeQuietly() {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }

    // Accessed strictly while holding renderMutex on rendererDispatcher
    private val openDocuments = LinkedHashMap<String, OpenDocument>(4, 0.75f, true)

    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    private val _revisionState = mutableLongStateOf(0L)
    /** Observable Compose state revision counter read in DrawingSurface's draw scope. */
    val revision: Long
        get() = _revisionState.longValue

    private fun bumpRevision() {
        val next = _version.value + 1L
        _version.value = next
        _revisionState.longValue = next
    }

    /**
     * Synchronously returns the cached base bitmap for `(pdfPath, pageIndex)`, or `null` if not yet rendered.
     */
    fun getCachedBaseBitmap(pdfPath: String, pageIndex: Int): Bitmap? {
        val bmp = baseBitmapCache.get(baseKey(pdfPath, pageIndex))
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    /**
     * Returns the latest high-DPI viewport tile if it belongs to `(pdfPath, pageIndex)` and is valid.
     */
    fun getActiveHighDpiTile(pdfPath: String, pageIndex: Int): PdfHighDpiTile? {
        val tile = _latestTileState.value ?: return null
        if (tile.pdfPath != pdfPath || tile.pageIndex != pageIndex || tile.bitmap.isRecycled) return null
        return tile
    }

    /**
     * Asynchronously renders the fast fit-width base bitmap for `(pdfPath, pageIndex)` if not cached.
     */
    fun requestBasePage(
        pdfPath: String,
        pageIndex: Int,
        maxEdgePx: Int = DEFAULT_BASE_MAX_EDGE_PX,
    ) {
        if (pdfPath.isBlank() || pageIndex < 0) return
        val key = baseKey(pdfPath, pageIndex)
        val existing = baseBitmapCache.get(key)
        if (existing != null && !existing.isRecycled) return
        if (!inFlightBaseKeys.add(key)) return

        scope.launch {
            try {
                val bmp = renderMutex.withLock {
                    val cached = baseBitmapCache.get(key)
                    if (cached != null && !cached.isRecycled) return@withLock cached

                    val doc = getOrOpenDocumentLocked(pdfPath) ?: return@withLock null
                    if (pageIndex >= doc.renderer.pageCount) return@withLock null
                    doc.renderer.openPage(pageIndex).use { page ->
                        val pageW = page.width.coerceAtLeast(1)
                        val pageH = page.height.coerceAtLeast(1)
                        val longEdge = max(pageW, pageH).toFloat()
                        val scale = (maxEdgePx.toFloat() / longEdge).coerceIn(0.5f, 3.0f)
                        val targetW = (pageW * scale).roundToInt().coerceIn(64, maxEdgePx)
                        val targetH = (pageH * scale).roundToInt().coerceIn(64, maxEdgePx)
                        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
                if (bmp != null) {
                    baseBitmapCache.put(key, bmp)
                    bumpRevision()
                }
            } catch (_: Throwable) {
                // Corrupt, closed, or missing PDF file — reopen cleanly on next request
                renderMutex.withLock {
                    openDocuments.remove(pdfPath)?.closeQuietly()
                }
            } finally {
                inFlightBaseKeys.remove(key)
            }
        }
    }

    /**
     * Asynchronously renders a crisp high-DPI tile for the currently visible world region of the PDF slide
     * whenever `zoom > HIGH_DPI_ZOOM_THRESHOLD (1.35f)`.
     */
    fun requestHighDpiTile(
        pdfPath: String,
        pageIndex: Int,
        slideWidthUnits: Float,
        slideHeightUnits: Float,
        visWorldLeft: Float,
        visWorldTop: Float,
        visWorldRight: Float,
        visWorldBottom: Float,
        zoom: Float,
        scalePxPerUnit: Float,
    ) {
        if (pdfPath.isBlank() || pageIndex < 0 || zoom <= HIGH_DPI_ZOOM_THRESHOLD) {
            if (zoom <= HIGH_DPI_ZOOM_THRESHOLD && _latestTileState.value != null) {
                _latestTileState.value = null
                bumpRevision()
            }
            return
        }

        // Clamp visible region to slide bounds
        val clampedL = visWorldLeft.coerceIn(0f, slideWidthUnits)
        val clampedT = visWorldTop.coerceIn(0f, slideHeightUnits)
        val clampedR = visWorldRight.coerceIn(clampedL, slideWidthUnits)
        val clampedB = visWorldBottom.coerceIn(clampedT, slideHeightUnits)
        if (clampedR - clampedL < 4f || clampedB - clampedT < 4f) return

        // Skip re-render if existing tile already covers the visible region at matching DPI
        val current = _latestTileState.value
        if (current != null &&
            current.pdfPath == pdfPath &&
            current.pageIndex == pageIndex &&
            current.coversRegion(clampedL, clampedT, clampedR, clampedB, scalePxPerUnit)
        ) {
            return
        }

        // Add 10% overscan padding around visible region so small pans stay crisp immediately
        val padW = (clampedR - clampedL) * 0.10f
        val padH = (clampedB - clampedT) * 0.10f
        val reqL = (clampedL - padW).coerceIn(0f, slideWidthUnits)
        val reqT = (clampedT - padH).coerceIn(0f, slideHeightUnits)
        val reqR = (clampedR + padW).coerceIn(reqL + 1f, slideWidthUnits)
        val reqB = (clampedB + padH).coerceIn(reqT + 1f, slideHeightUnits)

        activeTileJob?.cancel()
        activeTileJob = scope.launch {
            try {
                val regionWUnits = (reqR - reqL).coerceAtLeast(1f)
                val regionHUnits = (reqB - reqT).coerceAtLeast(1f)

                val desiredW = ceil(regionWUnits * scalePxPerUnit).toInt().coerceAtLeast(64)
                val desiredH = ceil(regionHUnits * scalePxPerUnit).toInt().coerceAtLeast(64)

                // Memory-cap tile dimensions safely (max 2048x2048 = 16 MB ARGB_8888)
                val capRatio = min(
                    MAX_TILE_DIM_PX.toFloat() / desiredW.toFloat(),
                    MAX_TILE_DIM_PX.toFloat() / desiredH.toFloat(),
                ).coerceAtMost(1f)
                val tileW = floor(desiredW * capRatio).toInt().coerceIn(64, MAX_TILE_DIM_PX)
                val tileH = floor(desiredH * capRatio).toInt().coerceIn(64, MAX_TILE_DIM_PX)

                val renderedBitmap = renderMutex.withLock {
                    val doc = getOrOpenDocumentLocked(pdfPath) ?: return@withLock null
                    if (pageIndex >= doc.renderer.pageCount) return@withLock null

                    doc.renderer.openPage(pageIndex).use { page ->
                        val pdfPageW = page.width.toFloat().coerceAtLeast(1f)
                        val pdfPageH = page.height.toFloat().coerceAtLeast(1f)

                        // Map normalized slide world coordinates into PDF page pixel coordinates
                        val normL = (reqL / slideWidthUnits).coerceIn(0f, 1f)
                        val normT = (reqT / slideHeightUnits).coerceIn(0f, 1f)
                        val normR = (reqR / slideWidthUnits).coerceIn(normL + 1e-4f, 1f)
                        val normB = (reqB / slideHeightUnits).coerceIn(normT + 1e-4f, 1f)

                        val srcLeft = normL * pdfPageW
                        val srcTop = normT * pdfPageH
                        val srcW = ((normR - normL) * pdfPageW).coerceAtLeast(1f)
                        val srcH = ((normB - normT) * pdfPageH).coerceAtLeast(1f)

                        val matrix = Matrix().apply {
                            setTranslate(-srcLeft, -srcTop)
                            postScale(tileW.toFloat() / srcW, tileH.toFloat() / srcH)
                        }

                        val bmp = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                } ?: return@launch

                _latestTileState.value = PdfHighDpiTile(
                    pdfPath = pdfPath,
                    pageIndex = pageIndex,
                    bitmap = renderedBitmap,
                    worldLeft = reqL,
                    worldTop = reqT,
                    worldRight = reqR,
                    worldBottom = reqB,
                    renderedScalePxPerUnit = tileW.toFloat() / regionWUnits,
                )
                bumpRevision()
            } catch (_: Throwable) {
                // Ignore cancelled / IO errors cleanly
            }
        }
    }

    /**
     * Gracefully trims the PDF base-page LRU cache, active high-DPI tile, and open document handles
     * in response to [ComponentCallbacks2.onTrimMemory] (Android 17 stricter memory limits).
     */
    fun trimMemory(level: Int) {
        val action = PdfMemoryTrimPolicy.resolve(level, maxCacheBytes)
        if (action.dropHighDpiTile) {
            activeTileJob?.cancel()
            activeTileJob = null
            _latestTileState.value = null
        }
        if (action.evictAll) {
            baseBitmapCache.evictAll()
        } else if (action.targetCacheBytes < maxCacheBytes) {
            baseBitmapCache.trimToSize(action.targetCacheBytes)
        }
        if (action.closeOpenDocuments) {
            scope.launch {
                renderMutex.withLock {
                    openDocuments.values.forEach { it.closeQuietly() }
                    openDocuments.clear()
                }
            }
        }
        if (action.dropHighDpiTile || action.evictAll || action.targetCacheBytes < maxCacheBytes) {
            bumpRevision()
        }
    }

    fun clear() {
        activeTileJob?.cancel()
        activeTileJob = null
        baseBitmapCache.evictAll()
        _latestTileState.value = null
        scope.launch {
            renderMutex.withLock {
                openDocuments.values.forEach { it.closeQuietly() }
                openDocuments.clear()
            }
        }
    }

    private fun getOrOpenDocumentLocked(pdfPath: String): OpenDocument? {
        openDocuments[pdfPath]?.let { return it }
        val file = File(pdfPath)
        if (!file.exists() || !file.isFile) return null
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try {
            PdfRenderer(pfd)
        } catch (t: Throwable) {
            runCatching { pfd.close() }
            return null
        }
        val opened = OpenDocument(pfd, renderer)
        openDocuments[pdfPath] = opened
        while (openDocuments.size > MAX_OPEN_DOCUMENTS) {
            val oldestKey = openDocuments.keys.firstOrNull() ?: break
            openDocuments.remove(oldestKey)?.closeQuietly()
        }
        return opened
    }

    private fun baseKey(pdfPath: String, pageIndex: Int): String = "$pdfPath#$pageIndex"

    companion object {
        const val HIGH_DPI_ZOOM_THRESHOLD: Float = 1.35f
        const val DEFAULT_BASE_MAX_EDGE_PX: Int = 1600
        const val MAX_TILE_DIM_PX: Int = 2048
        private const val MAX_OPEN_DOCUMENTS: Int = 2
    }
}
