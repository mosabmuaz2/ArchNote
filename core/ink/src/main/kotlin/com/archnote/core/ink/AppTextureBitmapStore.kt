package com.archnote.core.ink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.ink.brush.TextureBitmapStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * Application TextureBitmapStore supplying seamless paper-grain textures for textured brushes
 * (e.g. Graphite Pencil). Exposes [generation] so CanvasStrokeRenderer and InProgressStrokes
 * refresh BitmapShader caches whenever textures are registered dynamically.
 */
class AppTextureBitmapStore(
    context: Context,
) : TextureBitmapStore {
    private val resources = context.applicationContext.resources
    private val textureResources: Map<String, Int> = mapOf(
        TEXTURE_PENCIL_GRAIN to R.drawable.pencil_grain,
    )
    private val loadedBitmaps = ConcurrentHashMap<String, Bitmap>()

    private val _generation = MutableStateFlow(0)
    val generation: StateFlow<Int> = _generation.asStateFlow()

    override operator fun get(clientTextureId: String): Bitmap? {
        loadedBitmaps[clientTextureId]?.let { return it }
        val resId = textureResources[clientTextureId] ?: return null
        val decoded = BitmapFactory.decodeResource(resources, resId) ?: return null
        loadedBitmaps.putIfAbsent(clientTextureId, decoded)
        return loadedBitmaps[clientTextureId]
    }

    fun registerTexture(textureId: String, bitmap: Bitmap) {
        loadedBitmaps[textureId] = bitmap
        _generation.update { it + 1 }
    }

    companion object {
        const val TEXTURE_PENCIL_GRAIN = "pencil_grain"
    }
}

val LocalTextureStore = staticCompositionLocalOf<AppTextureBitmapStore> {
    error("No AppTextureBitmapStore provided")
}
