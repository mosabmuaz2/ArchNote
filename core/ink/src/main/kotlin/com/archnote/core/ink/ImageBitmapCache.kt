package com.archnote.core.ink

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Thread-safe in-memory LRU cache of decoded [Bitmap]s keyed by media SHA-256.
 * Draw loops call [getCached] (zero disk I/O); missing entries are decoded off-main-thread
 * via [loadIfNeeded] and bump [generation] to trigger a single redraw.
 */
class ImageBitmapCache {
    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1024)
    }
    private val inFlightMutex = Mutex()
    private val inFlightKeys = HashSet<String>()

    private val _generation = MutableStateFlow(0)
    val generation: StateFlow<Int> = _generation.asStateFlow()

    fun getCached(sha256: String): Bitmap? = cache.get(sha256)

    fun put(sha256: String, bitmap: Bitmap) {
        if (cache.get(sha256) == null) {
            cache.put(sha256, bitmap)
            _generation.value += 1
        }
    }

    @Suppress("DEPRECATION")
    fun trimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                cache.evictAll()
                _generation.value += 1
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                cache.trimToSize(MAX_CACHE_BYTES / 4)
                _generation.value += 1
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                cache.trimToSize(MAX_CACHE_BYTES / 2)
                _generation.value += 1
            }
        }
    }

    fun clear() {
        cache.evictAll()
        _generation.value += 1
    }

    suspend fun loadIfNeeded(
        sha256: String,
        filePath: String,
        ioDispatcher: CoroutineDispatcher,
    ): Bitmap? {
        cache.get(sha256)?.let { return it }
        val shouldLoad = inFlightMutex.withLock {
            if (cache.get(sha256) != null) return cache.get(sha256)
            inFlightKeys.add(sha256)
        }
        if (!shouldLoad) return null
        return try {
            val decoded = withContext(ioDispatcher) {
                val f = File(filePath)
                if (!f.exists()) null else BitmapFactory.decodeFile(f.absolutePath)
            }
            if (decoded != null) {
                cache.put(sha256, decoded)
                _generation.value += 1
            }
            decoded
        } finally {
            inFlightMutex.withLock { inFlightKeys.remove(sha256) }
        }
    }

    companion object {
        private const val MAX_CACHE_BYTES = 48 * 1024 * 1024
    }
}
