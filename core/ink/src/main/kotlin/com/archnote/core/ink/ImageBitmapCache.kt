package com.archnote.core.ink

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure, JVM-testable pinned LRU store used by [ImageBitmapCache].
 *
 * Invariants:
 * 1. Pinned keys (active/visible page images) are strongly held in [pinned] and are NEVER evicted
 *    by [trimMemory] or LRU pressure.
 * 2. Bitmaps are NEVER recycled (`bitmap.recycle()` is never called) so Compose/Canvas draw scopes
 *    can never crash or render blank from a recycled bitmap.
 * 3. Any cache miss immediately supports idempotent background reload via [requestReload],
 *    incrementing observable [generation] / [revision] so UI redraws automatically when decode finishes.
 */
class PinnedImageStore<B : Any>(
    private val maxBytes: Int,
    private val sizeOfEntry: (B) -> Int,
    private val isValidEntry: (B) -> Boolean = { true },
    private val decodeFromPath: suspend (String) -> B?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Any()
    private val lru = LinkedHashMap<String, B>(32, 0.75f, true)
    private var lruBytes: Int = 0
    private val pinnedKeys = HashSet<String>()
    private val pinned = ConcurrentHashMap<String, B>()

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val inFlightMutex = Mutex()
    private val inFlightKeys = HashSet<String>()

    private val _generation = MutableStateFlow(0)
    val generation: StateFlow<Int> = _generation.asStateFlow()

    private val _revisionState = mutableLongStateOf(0L)
    val revision: Long
        get() = _revisionState.longValue

    private fun bumpRevision() {
        val next = _revisionState.longValue + 1L
        _revisionState.longValue = next
        _generation.value = _generation.value + 1
    }

    fun getCached(key: String): B? {
        pinned[key]?.let { entry ->
            if (isValidEntry(entry)) return entry
            pinned.remove(key)
        }
        synchronized(lock) {
            val entry = lru[key] ?: return null
            if (!isValidEntry(entry)) {
                lru.remove(key)
                lruBytes = (lruBytes - sizeOfEntry(entry).coerceAtLeast(1024)).coerceAtLeast(0)
                return null
            }
            return entry
        }
    }

    fun put(key: String, entry: B) {
        if (!isValidEntry(entry)) return
        var changed = false
        synchronized(lock) {
            val prev = lru.put(key, entry)
            val addedSize = sizeOfEntry(entry).coerceAtLeast(1024)
            val removedSize = prev?.let { sizeOfEntry(it).coerceAtLeast(1024) } ?: 0
            lruBytes = (lruBytes - removedSize + addedSize).coerceAtLeast(0)
            if (key in pinnedKeys) {
                pinned[key] = entry
            }
            trimLruLocked(maxBytes)
            changed = (prev == null || prev !== entry)
        }
        if (changed) {
            bumpRevision()
        }
    }

    /**
     * Strongly pins all entries belonging to the currently visible notebook page(s) so
     * [trimMemory] or LRU pressure can NEVER evict them while visible.
     * Unpinned keys remain in LRU until normal eviction; entries are NEVER recycled.
     */
    fun setPinnedKeys(keys: Set<String>) {
        synchronized(lock) {
            pinnedKeys.clear()
            pinnedKeys.addAll(keys)
            // Remove entries no longer pinned (never recycle!)
            val iter = pinned.keys.iterator()
            while (iter.hasNext()) {
                val k = iter.next()
                if (k !in pinnedKeys) {
                    iter.remove()
                }
            }
            // Promote any already-cached entries into the strong pinned map
            for (k in pinnedKeys) {
                if (!pinned.containsKey(k)) {
                    val cached = lru[k]
                    if (cached != null && isValidEntry(cached)) {
                        pinned[k] = cached
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun trimMemory(level: Int) {
        var changed = false
        synchronized(lock) {
            val targetBytes = when {
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> 0
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> maxBytes / 4
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> maxBytes / 2
                else -> return
            }
            changed = trimLruLocked(targetBytes)
        }
        if (changed) {
            bumpRevision()
        }
    }

    fun clear() {
        synchronized(lock) {
            lru.clear()
            lruBytes = 0
            pinned.clear()
            pinnedKeys.clear()
        }
        bumpRevision()
    }

    /**
     * Non-blocking, idempotent self-healing reload triggered immediately on any draw-loop cache miss.
     * Deduplicates concurrent requests per [key] and increments [revision]/[generation] on completion.
     */
    fun requestReload(key: String, filePath: String): Job? {
        if (key.isBlank() || filePath.isBlank()) return null
        if (getCached(key) != null) return null
        return scope.launch {
            loadIfNeeded(key, filePath, ioDispatcher)
        }
    }

    suspend fun loadIfNeeded(
        key: String,
        filePath: String,
        dispatcher: CoroutineDispatcher = ioDispatcher,
    ): B? {
        getCached(key)?.let { return it }
        val shouldLoad = inFlightMutex.withLock {
            getCached(key)?.let { return it }
            inFlightKeys.add(key)
        }
        if (!shouldLoad) return null
        return try {
            val decoded = withContext(dispatcher) {
                decodeFromPath(filePath)
            }
            if (decoded != null && isValidEntry(decoded)) {
                put(key, decoded)
                decoded
            } else {
                null
            }
        } finally {
            inFlightMutex.withLock { inFlightKeys.remove(key) }
        }
    }

    private fun trimLruLocked(targetBytes: Int): Boolean {
        var evictedAny = false
        val iter = lru.entries.iterator()
        while (lruBytes > targetBytes && iter.hasNext()) {
            val (k, v) = iter.next()
            // Keep pinned entries safe in [pinned]; removing from [lru] drops only LRU accounting
            // while [pinned] retains the strong reference without ever recycling [v].
            iter.remove()
            lruBytes = (lruBytes - sizeOfEntry(v).coerceAtLeast(1024)).coerceAtLeast(0)
            if (k !in pinnedKeys) {
                evictedAny = true
            }
        }
        return evictedAny
    }
}

/**
 * Thread-safe in-memory LRU + active-page pinned cache of decoded [Bitmap]s keyed by media SHA-256.
 *
 * Guarantees:
 * - Active/visible page bitmaps are strongly pinned via [setPinnedKeys] so `onTrimMemory` can NEVER
 *   make an image disappear mid-session.
 * - NEVER calls `bitmap.recycle()`.
 * - Draw loops call [getCached] (zero disk I/O); any cache miss immediately calls [requestReload]
 *   which decodes off-main-thread from the persisted local file (`filesDir/media/...`) and increments
 *   both [revision] (Compose Snapshot State) and [generation] (`StateFlow`) to force instant redraw.
 */
@Stable
class ImageBitmapCache(
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val store = PinnedImageStore<Bitmap>(
        maxBytes = MAX_CACHE_BYTES,
        sizeOfEntry = { bmp -> bmp.allocationByteCount.coerceAtLeast(1024) },
        isValidEntry = { bmp -> !bmp.isRecycled },
        decodeFromPath = { path ->
            val f = File(path)
            if (!f.exists() || !f.isFile || f.length() <= 0L) {
                null
            } else {
                runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
            }
        },
        ioDispatcher = ioDispatcher,
    )

    val generation: StateFlow<Int> = store.generation

    /** Observable Compose state revision counter read directly inside `DrawingSurface` draw scope. */
    val revision: Long
        get() = store.revision

    fun getCached(sha256: String): Bitmap? = store.getCached(sha256)

    fun put(sha256: String, bitmap: Bitmap) = store.put(sha256, bitmap)

    fun setPinnedKeys(keys: Set<String>) = store.setPinnedKeys(keys)

    fun trimMemory(level: Int) = store.trimMemory(level)

    fun clear() = store.clear()

    fun requestReload(sha256: String, filePath: String): Job? = store.requestReload(sha256, filePath)

    suspend fun loadIfNeeded(
        sha256: String,
        filePath: String,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Bitmap? = store.loadIfNeeded(sha256, filePath, ioDispatcher)

    companion object {
        const val MAX_CACHE_BYTES = 64 * 1024 * 1024
    }
}
