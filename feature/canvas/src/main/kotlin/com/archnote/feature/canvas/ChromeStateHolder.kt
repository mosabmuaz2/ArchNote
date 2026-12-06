package com.archnote.feature.canvas

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerType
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
    var dockRectInRoot by mutableStateOf<Rect?>(null)
        private set
    var topBarRectInRoot by mutableStateOf<Rect?>(null)
        private set

    fun update(key: String, rectInRoot: Rect) {
        if (rectInRoot.width > 0f && rectInRoot.height > 0f) {
            boundsByKey[key] = rectInRoot
            if (key == "pen_dock") {
                if (!rectAlmostEqual(dockRectInRoot, rectInRoot)) dockRectInRoot = rectInRoot
            } else if (key == "top_bar") {
                if (!rectAlmostEqual(topBarRectInRoot, rectInRoot)) topBarRectInRoot = rectInRoot
            }
        } else {
            remove(key)
        }
    }

    fun remove(key: String) {
        boundsByKey.remove(key)
        if (key == "pen_dock") {
            dockRectInRoot = null
        } else if (key == "top_bar") {
            topBarRectInRoot = null
        }
    }

    fun rectInCanvas(key: String): Rect? =
        boundsByKey[key]?.translate(-canvasOriginInRoot)

    fun exclusionRectsInCanvas(excludeKeys: Set<String> = emptySet()): List<Rect> {
        if (boundsByKey.isEmpty()) return emptyList()
        val list = ArrayList<Rect>(boundsByKey.size)
        for ((k, r) in boundsByKey) {
            if (k !in excludeKeys && r.width > 0f && r.height > 0f) {
                list.add(r.translate(-canvasOriginInRoot))
            }
        }
        return list
    }

    fun containsCanvasPoint(canvasPos: Offset): Boolean {
        val rootPos = canvasPos + canvasOriginInRoot
        for (rect in boundsByKey.values) {
            if (rect.contains(rootPos)) return true
        }
        return false
    }

    private fun rectAlmostEqual(a: Rect?, b: Rect): Boolean {
        if (a == null) return false
        return kotlin.math.abs(a.left - b.left) <= 1f &&
            kotlin.math.abs(a.top - b.top) <= 1f &&
            kotlin.math.abs(a.right - b.right) <= 1f &&
            kotlin.math.abs(a.bottom - b.bottom) <= 1f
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
    data object ToolsHub : TransientSurface
    data object StampPicker : TransientSurface
    data object MathControls : TransientSurface
    data object TriangleHelper : TransientSurface
    data object ImageInsert : TransientSurface
    data object SelectionBar : TransientSurface
    data object PageMenu : TransientSurface
    data object MoreMenu : TransientSurface
    data object BookmarksOutline : TransientSurface
    data object TabPicker : TransientSurface
    data object LaserConfig : TransientSurface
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

    var isTopChromeAutoHidden: Boolean by mutableStateOf(false)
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
        isTopChromeAutoHidden = false
        lastDismissedByStylus = false
        activeSurface = surface
    }

    fun toggleSurface(surface: TransientSurface) {
        onChromeInteraction()
        isTopChromeAutoHidden = false
        lastDismissedByStylus = false
        activeSurface = if (activeSurface == surface) null else surface
    }

    fun showTopChrome() {
        isTopChromeAutoHidden = false
    }

    /**
     * Palm-safe Stylus-Only Top Chrome Auto-Hide (Hotfix v1.0.3):
     * - Triggers STRICTLY on genuine [PointerType.Stylus] writing strokes ONLY.
     * - Strictly ignores [PointerType.Touch], palm rests, mouse, and non-writing tools (zero flicker).
     * - Never hides while ClassWiz, Search, or inline text/note editing is open.
     */
    fun onCanvasPointerForTopChromeAutoHide(
        pointerType: PointerType,
        isWritingToolActive: Boolean,
        autoHideEnabled: Boolean,
        isClassWizOpen: Boolean = false,
        isSearchOpen: Boolean = false,
        isEditingTextOrNote: Boolean = false,
    ) {
        if (!autoHideEnabled) return
        if (pointerType != PointerType.Stylus) return
        if (!isWritingToolActive) return
        if (isClassWizOpen || isSearchOpen || isEditingTextOrNote) return
        isTopChromeAutoHidden = true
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
     * Law Z-2: Called synchronously on stylus DOWN (in Initial pass, never consuming ink strokes).
     * 1. Immediately dismisses any open transient popover (`activeSurface = null`) so ink is unobstructed.
     * 2. Keeps Top Bar, Multi-Tab Bar, and Floating Pen Dock 100% steady in Normal Mode (zero auto-hide
     *    flicker). Full chrome hiding is controlled exclusively by manual Writing Lock (`🔒`).
     */
    fun onStylusDownOnCanvas(
        mode: WorkspaceMode,
        hasActiveSelection: Boolean,
        isImeVisible: Boolean = false,
    ) {
        if (activeSurface != null && !hasActiveSelection) {
            dismissSurface(byStylus = true)
        }
        retreatJob?.cancel()
        retreatJob = null
    }

    /**
     * Law IR-1 & IR-4: Recall dock + top bar; never reopens previous popover.
     */
    fun recallDock() {
        retreatJob?.cancel()
        retreatJob = null
        dockVisibility = DockVisibility.VISIBLE
        isTopChromeAutoHidden = false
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
