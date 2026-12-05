package com.archnote.feature.canvas

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.archnote.core.designsystem.ArchNoteMotion
import com.archnote.core.model.WorkspaceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tracks live screen-space bounds of visible chrome overlays (dock, top bar, active popover,
 * floating action pills, zoom badge) in root coordinates so canvas pointer routing never
 * steals or auto-dismisses stylus touches that land on chrome controls.
 */
@Stable
class ChromeBoundsRegistry {
    private val boundsByKey = HashMap<String, Rect>()
    var canvasOriginInRoot: Offset = Offset.Zero

    fun update(key: String, rectInRoot: Rect) {
        if (rectInRoot.width > 0f && rectInRoot.height > 0f) {
            boundsByKey[key] = rectInRoot
        } else {
            boundsByKey.remove(key)
        }
    }

    fun remove(key: String) {
        boundsByKey.remove(key)
    }

    fun containsCanvasPoint(canvasPos: Offset): Boolean {
        val rootPos = canvasPos + canvasOriginInRoot
        for (rect in boundsByKey.values) {
            if (rect.contains(rootPos)) return true
        }
        return false
    }
}

/**
 * Single nullable sealed surface enforcing Zero-Overlap Law Z-1 BY TYPE.
 * There is no list of open surfaces anywhere in ArchNote.
 */
@Immutable
sealed interface TransientSurface {
    data class PenConfig(val slotIndex: Int) : TransientSurface
    data object HighlighterConfig : TransientSurface
    data object EraserConfig : TransientSurface
    data object LineStylePicker : TransientSurface
    data object PaperAndTemplate : TransientSurface
    data object StampPicker : TransientSurface
    data object ImageInsert : TransientSurface
    data object SelectionBar : TransientSurface
    data object PageMenu : TransientSurface
}

enum class DockVisibility {
    VISIBLE,
    RETREATED,
}

/**
 * Paper-First Chrome State Holder (DESIGN_SYSTEM §6 Laws Z-*, R-*, IR-*, Law P-1).
 * Lives strictly in the UI layer, separate from page ink state so chrome updates never
 * recompose or redraw the dry-ink canvas.
 */
@Stable
class ChromeStateHolder(
    private val scope: CoroutineScope,
    private val retreatDebounceMs: Long = ArchNoteMotion.RETREAT_DEBOUNCE_MS,
) {
    var activeSurface: TransientSurface? by mutableStateOf(null)
        private set

    var dockVisibility: DockVisibility by mutableStateOf(DockVisibility.VISIBLE)
        private set

    var lastDismissedByStylus: Boolean by mutableStateOf(false)
        private set

    var pinnedByMode: Map<WorkspaceMode, Boolean> by mutableStateOf(
        mapOf(
            WorkspaceMode.STUDY to false,
            WorkspaceMode.ENGINEERING to false,
        ),
    )
        private set

    private var retreatJob: Job? = null

    fun isPinned(mode: WorkspaceMode): Boolean = pinnedByMode[mode] == true

    fun togglePin(mode: WorkspaceMode) {
        onChromeInteraction()
        val next = !isPinned(mode)
        pinnedByMode = pinnedByMode + (mode to next)
        if (next) {
            retreatJob?.cancel()
            dockVisibility = DockVisibility.VISIBLE
        }
    }

    /**
     * Law Z-1: Opening surface B replaces surface A atomically in one state update.
     */
    fun openSurface(surface: TransientSurface) {
        onChromeInteraction()
        lastDismissedByStylus = false
        activeSurface = surface
    }

    fun toggleSurface(surface: TransientSurface) {
        onChromeInteraction()
        lastDismissedByStylus = false
        activeSurface = if (activeSurface == surface) null else surface
    }

    fun dismissSurface(byStylus: Boolean = false) {
        lastDismissedByStylus = byStylus
        activeSurface = null
    }

    /**
     * Law R-1: Any interaction with chrome during the 300 ms debounce cancels retreat.
     */
    fun onChromeInteraction() {
        retreatJob?.cancel()
        retreatJob = null
    }

    /**
     * Law Z-2 + Z-3 + R-1 + R-4 + R-5 + IR-3:
     * Called synchronously on stylus DOWN (in Initial pass, never consuming ink strokes).
     * 1. Immediately sets activeSurface = null (Z-2).
     * 2. If unpinned, no active selection, and IME hidden, starts 300 ms retreat debounce (R-1).
     */
    fun onStylusDownOnCanvas(
        mode: WorkspaceMode,
        hasActiveSelection: Boolean,
        isImeVisible: Boolean = false,
    ) {
        if (activeSurface != null && !hasActiveSelection) {
            dismissSurface(byStylus = true)
        }

        // Law R-4 & R-5: Never retreat when pinned, during selection, or while IME is visible
        if (isPinned(mode) || hasActiveSelection || isImeVisible) {
            retreatJob?.cancel()
            return
        }

        // Law R-1 & IR-3: Start 300 ms debounce (cancelling any prior timer)
        if (dockVisibility == DockVisibility.VISIBLE) {
            retreatJob?.cancel()
            retreatJob = scope.launch {
                delay(retreatDebounceMs)
                if (!isPinned(mode)) {
                    activeSurface = null
                    dockVisibility = DockVisibility.RETREATED
                }
            }
        }
    }

    /**
     * Law IR-1 & IR-4: Recall dock + top bar; never reopens previous popover.
     */
    fun recallDock() {
        retreatJob?.cancel()
        retreatJob = null
        dockVisibility = DockVisibility.VISIBLE
    }

    /**
     * Law IR-2 precedence for single-finger tap on empty canvas:
     * (a) dismiss open surface (Z-4) -> else
     * (b) clear active selection -> else
     * (c) recall dock if retreated (IR-1) -> else no-op.
     */
    fun onSingleFingerTapOnCanvas(
        hasActiveSelection: Boolean,
        onClearSelection: () -> Unit,
    ) {
        when {
            activeSurface != null && activeSurface != TransientSurface.SelectionBar -> {
                dismissSurface(byStylus = false)
            }
            hasActiveSelection -> {
                dismissSurface(byStylus = false)
                onClearSelection()
            }
            dockVisibility == DockVisibility.RETREATED -> {
                recallDock()
            }
        }
    }

    /**
     * Law R-5: While a selection exists, dock stays visible and SelectionBar is the single surface.
     */
    fun syncSelectionState(hasSelection: Boolean) {
        if (hasSelection) {
            retreatJob?.cancel()
            dockVisibility = DockVisibility.VISIBLE
            activeSurface = TransientSurface.SelectionBar
        } else if (activeSurface == TransientSurface.SelectionBar) {
            activeSurface = null
        }
    }
}
