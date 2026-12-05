package com.archnote.core.ink

import androidx.ink.strokes.ImmutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInputBatch
import androidx.ink.storage.StrokeInputBatchSerialization
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Compact binary StrokeInputBatch codec (PROJECT_SPEC §4.7).
 * Call on Dispatchers.Default (CPU-bound).
 */
object StrokeCodec {
    fun encodeInputs(inputs: StrokeInputBatch): ByteArray =
        ByteArrayOutputStream().use { out ->
            StrokeInputBatchSerialization.encode(inputs, out)
            out.toByteArray()
        }

    fun decodeInputs(bytes: ByteArray): ImmutableStrokeInputBatch =
        ByteArrayInputStream(bytes).use { input ->
            StrokeInputBatchSerialization.decode(input)
        }

    fun decodeStroke(
        bytes: ByteArray,
        brushRegistry: BrushRegistry,
        familyId: String,
        colorArgb: Int,
        sizeUnits: Float,
        epsilon: Float,
    ): Stroke? = runCatching {
        val inputs = decodeInputs(bytes)
        val brush = brushRegistry.createBrushByPersistedColumns(
            familyId = familyId,
            colorArgb = colorArgb,
            sizeUnits = sizeUnits,
            epsilon = epsilon,
        )
        Stroke(brush = brush, inputs = inputs)
    }.getOrNull()
}
