package com.archnote.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageHistoryTest {

    @Test
    fun linearUndoRedoAndBranchTruncation() {
        val history = PageHistory(maxHistorySize = 100)
        val s0 = PageContent()
        history.seed(s0)
        assertThat(history.canUndo).isFalse()
        assertThat(history.canRedo).isFalse()

        // Push 100 states -> cap enforced cleanly
        repeat(105) {
            history.push(PageContent())
        }
        assertThat(history.size).isEqualTo(100)
        assertThat(history.canUndo).isTrue()
        assertThat(history.canRedo).isFalse()

        // Undo 3 steps, then push a new edit -> redo branch truncated
        assertThat(history.undo()).isNotNull()
        assertThat(history.undo()).isNotNull()
        assertThat(history.undo()).isNotNull()
        assertThat(history.canRedo).isTrue()

        history.push(PageContent())
        assertThat(history.canRedo).isFalse()
    }
}
