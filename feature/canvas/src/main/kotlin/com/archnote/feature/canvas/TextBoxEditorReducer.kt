package com.archnote.feature.canvas

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.ink.geometry.ImmutableBox
import com.archnote.core.domain.TextBox
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDefaults
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.TextBoxFontStyle
import com.archnote.core.sketch.BidiTextHelper

/**
 * Single authoritative immutable state for the active inline [TextBox] editing session.
 * Holds [TextFieldValue] alongside all formatting attributes so tapping `A+`, `B`, `I`, color,
 * or alignment NEVER resets when [BasicTextField] regains focus.
 */
@Immutable
data class TextBoxEditorState(
    val id: String,
    val zIndex: Long,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val fieldValue: TextFieldValue,
    val fontKey: String,
    val fontSizeUnits: Float,
    val trueColorArgb: Int,
    val alignment: TextBoxAlignment,
    val directionMode: TextBoxDirectionMode,
    val isNew: Boolean,
    val updatedAt: Long,
) {
    val text: String get() = fieldValue.text
    val parsedStyle: TextBoxFontStyle.Style get() = TextBoxFontStyle.decode(fontKey)
}

object TextBoxEditorReducer {

    fun fromTextBox(box: TextBox, isNew: Boolean): TextBoxEditorState = TextBoxEditorState(
        id = box.id,
        zIndex = box.zIndex,
        x = box.x,
        y = box.y,
        width = box.width,
        height = box.height,
        rotationDeg = box.rotationDeg,
        fieldValue = TextFieldValue(
            text = box.text,
            selection = TextRange(box.text.length),
        ),
        fontKey = box.fontKey,
        fontSizeUnits = box.fontSizeUnits,
        trueColorArgb = box.trueColorArgb,
        alignment = box.alignment,
        directionMode = box.directionMode,
        isNew = isNew,
        updatedAt = box.updatedAt,
    )

    fun onFieldValueChange(
        state: TextBoxEditorState,
        nextValue: TextFieldValue,
        measuredHeightUnits: Float? = null,
        nowMs: Long = state.updatedAt,
    ): TextBoxEditorState {
        val nextH = measuredHeightUnits?.coerceIn(TextBoxDefaults.DEFAULT_HEIGHT_UNITS, 2800f) ?: state.height
        return state.copy(
            fieldValue = nextValue,
            height = nextH,
            updatedAt = nowMs,
        )
    }

    fun updateStyle(
        state: TextBoxEditorState,
        fontSizeUnits: Float? = null,
        colorArgb: Int? = null,
        bold: Boolean? = null,
        italic: Boolean? = null,
        alignment: TextBoxAlignment? = null,
        directionMode: TextBoxDirectionMode? = null,
        toggleBullets: Boolean = false,
        measuredHeightUnits: Float? = null,
        nowMs: Long = state.updatedAt,
    ): TextBoxEditorState {
        val parsed = state.parsedStyle
        val nextFontKey = TextBoxFontStyle.encode(
            family = parsed.family,
            bold = bold ?: parsed.bold,
            italic = italic ?: parsed.italic,
        )
        val nextFontSize = fontSizeUnits?.coerceIn(
            TextBoxDefaults.ptToUnits(TextBoxDefaults.MIN_FONT_SIZE_PT),
            TextBoxDefaults.ptToUnits(TextBoxDefaults.MAX_FONT_SIZE_PT),
        ) ?: state.fontSizeUnits
        val nextColor = colorArgb ?: state.trueColorArgb
        val nextAlign = alignment ?: state.alignment
        val nextDir = directionMode ?: state.directionMode

        val nextFieldValue = if (toggleBullets) {
            val toggled = BidiTextHelper.toggleBulletList(state.text)
            val selStart = state.fieldValue.selection.start.coerceIn(0, toggled.length)
            val selEnd = state.fieldValue.selection.end.coerceIn(0, toggled.length)
            state.fieldValue.copy(
                text = toggled,
                selection = TextRange(selStart, selEnd),
                composition = null,
            )
        } else {
            state.fieldValue
        }

        val nextH = measuredHeightUnits?.coerceIn(TextBoxDefaults.DEFAULT_HEIGHT_UNITS, 2800f) ?: state.height
        return state.copy(
            fieldValue = nextFieldValue,
            fontKey = nextFontKey,
            fontSizeUnits = nextFontSize,
            trueColorArgb = nextColor,
            alignment = nextAlign,
            directionMode = nextDir,
            height = nextH,
            updatedAt = nowMs,
        )
    }

    fun shouldDiscardBlankOnExplicitCommit(state: TextBoxEditorState): Boolean =
        state.text.isBlank()

    fun toTextBox(state: TextBoxEditorState, bounds: ImmutableBox): TextBox = TextBox(
        id = state.id,
        zIndex = state.zIndex,
        bounds = bounds,
        x = state.x,
        y = state.y,
        width = state.width,
        height = state.height,
        rotationDeg = state.rotationDeg,
        text = state.text,
        fontKey = state.fontKey,
        fontSizeUnits = state.fontSizeUnits,
        trueColorArgb = state.trueColorArgb,
        alignment = state.alignment,
        directionMode = state.directionMode,
        updatedAt = state.updatedAt,
    )
}
