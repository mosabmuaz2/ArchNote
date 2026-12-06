package com.archnote.feature.canvas

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.designsystem.ArchNoteInkPalette
import com.archnote.core.domain.TextBox
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDefaults
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.TextBoxFontStyle
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TextBoxEditorReducerTest {

    private fun sampleBox(
        text: String = "",
        fontSizePt: Float = 16f,
    ): TextBox = TextBox(
        id = "tb-1",
        zIndex = 1L,
        bounds = ImmutableBox.fromTwoPoints(ImmutableVec(100f, 100f), ImmutableVec(860f, 210f)),
        x = 100f,
        y = 100f,
        width = 760f,
        height = 110f,
        rotationDeg = 0f,
        text = text,
        fontKey = TextBoxFontStyle.DEFAULT_FAMILY,
        fontSizeUnits = TextBoxDefaults.ptToUnits(fontSizePt),
        trueColorArgb = ArchNoteInkPalette.INK_BLACK,
        alignment = TextBoxAlignment.AUTO,
        directionMode = TextBoxDirectionMode.AUTO,
        updatedAt = 1000L,
    )

    @Test
    fun formattingStatePersistsAcrossFocusChangesAndBilingualTextEdits() {
        var state = TextBoxEditorReducer.fromTextBox(sampleBox(), isNew = true)

        // Step font size to 22pt, toggle Bold, Italic, Right align, Crimson color
        state = TextBoxEditorReducer.updateStyle(
            state = state,
            fontSizeUnits = TextBoxDefaults.ptToUnits(22f),
        )
        state = TextBoxEditorReducer.updateStyle(state = state, bold = true)
        state = TextBoxEditorReducer.updateStyle(state = state, italic = true)
        state = TextBoxEditorReducer.updateStyle(state = state, alignment = TextBoxAlignment.RIGHT)
        state = TextBoxEditorReducer.updateStyle(state = state, colorArgb = ArchNoteInkPalette.CRIMSON)

        // Empty box must NOT be discarded while toggling styles before typing
        assertThat(state.id).isEqualTo("tb-1")
        assertThat(TextBoxDefaults.unitsToPt(state.fontSizeUnits)).isWithin(0.05f).of(22f)
        assertThat(state.parsedStyle.bold).isTrue()
        assertThat(state.parsedStyle.italic).isTrue()
        assertThat(state.alignment).isEqualTo(TextBoxAlignment.RIGHT)
        assertThat(state.trueColorArgb).isEqualTo(ArchNoteInkPalette.CRIMSON)

        // Simulate BasicTextField regaining focus (selection update) and typing English + Arabic
        state = TextBoxEditorReducer.onFieldValueChange(
            state = state,
            nextValue = TextFieldValue(text = "", selection = TextRange(0)),
        )
        state = TextBoxEditorReducer.onFieldValueChange(
            state = state,
            nextValue = TextFieldValue(text = "Beam ", selection = TextRange(5)),
            measuredHeightUnits = 130f,
        )
        state = TextBoxEditorReducer.onFieldValueChange(
            state = state,
            nextValue = TextFieldValue(text = "Beam مرحبا", selection = TextRange(10)),
            measuredHeightUnits = 145f,
        )

        // All formatting must stay intact (never snapping back to 16pt / unbolded!)
        assertThat(TextBoxDefaults.unitsToPt(state.fontSizeUnits)).isWithin(0.05f).of(22f)
        assertThat(state.parsedStyle.bold).isTrue()
        assertThat(state.parsedStyle.italic).isTrue()
        assertThat(state.alignment).isEqualTo(TextBoxAlignment.RIGHT)
        assertThat(state.trueColorArgb).isEqualTo(ArchNoteInkPalette.CRIMSON)
        assertThat(state.text).isEqualTo("Beam مرحبا")

        // Toggle bullets preserves style and keeps selection range safely clamped
        state = TextBoxEditorReducer.updateStyle(state = state, toggleBullets = true)
        assertThat(state.text).startsWith("• ")
        assertThat(TextBoxDefaults.unitsToPt(state.fontSizeUnits)).isWithin(0.05f).of(22f)
        assertThat(state.parsedStyle.bold).isTrue()
        assertThat(state.alignment).isEqualTo(TextBoxAlignment.RIGHT)
        assertThat(state.fieldValue.selection.end).isIn(0..state.text.length)
    }

    @Test
    fun blankBoxIsOnlyDiscardedOnExplicitCommit() {
        var state = TextBoxEditorReducer.fromTextBox(sampleBox(text = ""), isNew = true)
        state = TextBoxEditorReducer.updateStyle(state = state, bold = true)
        assertThat(TextBoxEditorReducer.shouldDiscardBlankOnExplicitCommit(state)).isTrue()

        state = TextBoxEditorReducer.onFieldValueChange(
            state = state,
            nextValue = TextFieldValue("Hello", TextRange(5)),
        )
        assertThat(TextBoxEditorReducer.shouldDiscardBlankOnExplicitCommit(state)).isFalse()
    }
}
