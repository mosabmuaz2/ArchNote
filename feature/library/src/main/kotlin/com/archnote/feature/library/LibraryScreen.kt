package com.archnote.feature.library

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.window.core.layout.WindowWidthSizeClass
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.CreateNotebookRequest
import com.archnote.core.designsystem.CreateNotebookSheet
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.NotebookCoverPreview
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.designsystem.PdfExportCompletedDialog
import com.archnote.core.designsystem.PdfExportProgressDialog
import com.archnote.core.designsystem.PdfImportConfigDialog
import com.archnote.core.designsystem.ui.motion.ArchMotion
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig
import com.archnote.core.designsystem.ui.motion.tactilePress
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.OpenTabRepository
import com.archnote.core.domain.PdfRepository
import com.archnote.core.domain.SearchRepository
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.model.AppSettings
import com.archnote.core.model.GlobalSearchResults
import com.archnote.core.model.LibrarySortOrder
import com.archnote.core.model.Notebook
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
import com.archnote.core.model.PersistedOpenTab
import com.archnote.core.model.SearchMatchSource
import com.archnote.core.model.SearchNormalizer
import com.archnote.core.model.SearchPageHit
import com.archnote.core.model.SeedIds
import com.archnote.core.model.Subject
import com.archnote.core.model.TemplateType
import com.archnote.core.model.WorkspaceMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/**
 * Formats default auto-generated quick-note titles using [Locale.ENGLISH] while app UI strings
 * are English, preventing mixed Arabic/English BiDi scrambling on RTL system locales.
 */
fun formatDefaultNoteTitle(date: Date = Date()): String =
    "Note · ${SimpleDateFormat("dd MMM, HH:mm", Locale.ENGLISH).format(date)}"

enum class LibrarySection {
    ALL_NOTES,
    FAVORITES,
    FOLDER,
    TRASH,
}

@Immutable
data class LibraryTabItem(
    val notebookId: String,
    val title: String,
    val subjectColorArgb: Int,
)

@Immutable
data class LibraryUiState(
    val subjects: ImmutableList<Subject> = persistentListOf(),
    val section: LibrarySection = LibrarySection.ALL_NOTES,
    val selectedSubjectId: String? = null,
    val notebooks: ImmutableList<Notebook> = persistentListOf(),
    val trashedNotebooks: ImmutableList<Notebook> = persistentListOf(),
    val openTabs: ImmutableList<LibraryTabItem> = persistentListOf(),
    val favoritesOnlyFilter: Boolean = false,
    val sortOrder: LibrarySortOrder = LibrarySortOrder.LAST_MODIFIED,
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val searchResults: GlobalSearchResults? = null,
    val pdfImportPreview: PdfImportPreview? = null,
    val isImportingPdf: Boolean = false,
    val pdfImportStatusText: String? = null,
    val pdfExportProgress: PdfExportProgress? = null,
    val completedPdfExportUri: String? = null,
    val statusMessage: String? = null,
    val lastTrashedNotebookId: String? = null,
    val appSettings: AppSettings = AppSettings(),
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val notebookRepository: NotebookRepository,
    private val openTabRepository: OpenTabRepository,
    private val pdfRepository: PdfRepository,
    private val searchRepository: SearchRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _selectedSubjectId = MutableStateFlow<String?>(null)
    private val _rawNotebooks = MutableStateFlow<List<Notebook>>(emptyList())
    private val _allNotebooksById = MutableStateFlow<Map<String, Notebook>>(emptyMap())
    private val _persistedTabs = MutableStateFlow<List<PersistedOpenTab>>(emptyList())
    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            notebookRepository.ensureSeeded()
            refreshOpenTabs()
        }
        viewModelScope.launch {
            notebookRepository.observeSubjects().collectLatest { subjects ->
                _uiState.update { it.copy(subjects = subjects.toImmutableList()) }
                recomputeOpenTabItems()
            }
        }
        viewModelScope.launch {
            notebookRepository.observeNotebooks(null).collectLatest { allNotebooks ->
                _allNotebooksById.value = allNotebooks.associateBy { it.id }
                recomputeOpenTabItems()
            }
        }
        viewModelScope.launch {
            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
            _selectedSubjectId.flatMapLatest { subjectId ->
                notebookRepository.observeNotebooks(subjectId)
            }.collectLatest { notebooks ->
                _rawNotebooks.value = notebooks
                recomputeVisibleNotebooks()
            }
        }
        viewModelScope.launch {
            notebookRepository.observeTrashedNotebooks().collectLatest { trashed ->
                _uiState.update { it.copy(trashedNotebooks = trashed.toImmutableList()) }
            }
        }
        viewModelScope.launch {
            settingsRepository.settings.collectLatest { appSettings ->
                _uiState.update { it.copy(appSettings = appSettings) }
            }
        }
    }

    fun refreshOpenTabs() {
        viewModelScope.launch {
            _persistedTabs.value = openTabRepository.loadOpenTabs()
            recomputeOpenTabItems()
        }
    }

    fun closeOpenTab(notebookId: String) {
        viewModelScope.launch {
            val remaining = _persistedTabs.value.filterNot { it.notebookId == notebookId }
            val currentActive = openTabRepository.getActiveTabNotebookId()
            val nextActive = if (currentActive == notebookId) remaining.firstOrNull()?.notebookId else currentActive
            openTabRepository.saveOpenTabs(
                tabs = remaining.mapIndexed { idx, tab -> tab.copy(position = idx) },
                activeNotebookId = nextActive,
            )
            _persistedTabs.value = remaining
            recomputeOpenTabItems()
        }
    }

    private fun recomputeOpenTabItems() {
        val subjectsById = _uiState.value.subjects.associateBy { it.id }
        val notebooksById = _allNotebooksById.value
        val items = _persistedTabs.value.mapNotNull { tab ->
            val nb = notebooksById[tab.notebookId] ?: return@mapNotNull null
            LibraryTabItem(
                notebookId = nb.id,
                title = nb.title.ifBlank { "Untitled" },
                subjectColorArgb = subjectsById[nb.subjectId]?.colorArgb ?: 0xFF3B82F6.toInt(),
            )
        }
        _uiState.update { it.copy(openTabs = items.toImmutableList()) }
    }

    private fun recomputeVisibleNotebooks() {
        val current = _uiState.value
        val base = _rawNotebooks.value
        val filtered = if (current.section == LibrarySection.FAVORITES || current.favoritesOnlyFilter) {
            base.filter { it.isFavorite }
        } else {
            base
        }
        val sorted = when (current.sortOrder) {
            LibrarySortOrder.LAST_MODIFIED -> filtered.sortedByDescending { it.updatedAt }
            LibrarySortOrder.NAME_AZ -> filtered.sortedBy { it.title.lowercase(Locale.ROOT) }
            LibrarySortOrder.DATE_CREATED -> filtered.sortedByDescending { it.createdAt }
        }
        _uiState.update {
            it.copy(
                selectedSubjectId = _selectedSubjectId.value,
                notebooks = sorted.toImmutableList(),
            )
        }
    }

    fun selectAllNotes() {
        _selectedSubjectId.value = null
        _uiState.update {
            it.copy(
                section = LibrarySection.ALL_NOTES,
                selectedSubjectId = null,
                favoritesOnlyFilter = false,
            )
        }
        recomputeVisibleNotebooks()
    }

    fun selectFavoritesSection() {
        _selectedSubjectId.value = null
        _uiState.update {
            it.copy(
                section = LibrarySection.FAVORITES,
                selectedSubjectId = null,
                favoritesOnlyFilter = true,
            )
        }
        recomputeVisibleNotebooks()
    }

    fun selectTrashSection() {
        _uiState.update {
            it.copy(
                section = LibrarySection.TRASH,
                searchQuery = "",
                searchResults = null,
            )
        }
    }

    fun selectSubject(subjectId: String?) {
        if (subjectId == null) {
            selectAllNotes()
            return
        }
        _selectedSubjectId.value = subjectId
        _uiState.update {
            it.copy(
                section = LibrarySection.FOLDER,
                selectedSubjectId = subjectId,
                favoritesOnlyFilter = false,
            )
        }
        recomputeVisibleNotebooks()
    }

    fun toggleFavoritesChip() {
        val next = !_uiState.value.favoritesOnlyFilter
        _uiState.update { it.copy(favoritesOnlyFilter = next) }
        recomputeVisibleNotebooks()
    }

    fun setSortOrder(order: LibrarySortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
        recomputeVisibleNotebooks()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(isSearching = false, searchResults = null) }
            return
        }
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            delay(140L)
            val results = searchRepository.searchGlobal(query)
            _uiState.update { it.copy(isSearching = false, searchResults = results) }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(searchQuery = "", isSearching = false, searchResults = null) }
    }

    fun createFolder(name: String, colorArgb: Int, parentId: String? = null) {
        viewModelScope.launch {
            val created = notebookRepository.createSubject(name, colorArgb, parentId)
            _uiState.update { it.copy(statusMessage = "Folder \"${created.name}\" created") }
        }
    }

    fun renameFolder(subjectId: String, newName: String, colorArgb: Int) {
        viewModelScope.launch {
            notebookRepository.renameSubject(subjectId, newName, colorArgb)
        }
    }

    fun deleteFolder(subjectId: String) {
        viewModelScope.launch {
            if (_selectedSubjectId.value == subjectId) {
                selectAllNotes()
            }
            notebookRepository.deleteSubject(subjectId)
            _uiState.update { it.copy(statusMessage = "Folder deleted; notes moved to Inbox") }
        }
    }

    fun moveNotebookToFolder(notebookId: String, targetSubjectId: String) {
        viewModelScope.launch {
            notebookRepository.moveNotebookToSubject(notebookId, targetSubjectId)
            val folderName = _uiState.value.subjects.firstOrNull { it.id == targetSubjectId }?.name ?: "Folder"
            _uiState.update { it.copy(statusMessage = "Moved to $folderName") }
        }
    }

    fun toggleFavorite(notebook: Notebook) {
        viewModelScope.launch {
            notebookRepository.toggleNotebookFavorite(notebook.id, !notebook.isFavorite)
        }
    }

    fun moveNotebooksToFolder(notebookIds: Set<String>, targetSubjectId: String) {
        if (notebookIds.isEmpty()) return
        viewModelScope.launch {
            notebookIds.forEach { id ->
                notebookRepository.moveNotebookToSubject(id, targetSubjectId)
            }
            val folderName = _uiState.value.subjects.firstOrNull { it.id == targetSubjectId }?.name ?: "Folder"
            _uiState.update { it.copy(statusMessage = "Moved ${notebookIds.size} documents to $folderName") }
        }
    }

    fun trashNotebooks(notebookIds: Set<String>) {
        if (notebookIds.isEmpty()) return
        viewModelScope.launch {
            notebookIds.forEach { id ->
                notebookRepository.moveNotebookToTrash(id)
            }
            _uiState.update { it.copy(statusMessage = "Moved ${notebookIds.size} documents to Trash") }
        }
    }

    fun favoriteNotebooks(notebookIds: Set<String>, favorite: Boolean) {
        if (notebookIds.isEmpty()) return
        viewModelScope.launch {
            notebookIds.forEach { id ->
                notebookRepository.toggleNotebookFavorite(id, favorite)
            }
            _uiState.update {
                it.copy(statusMessage = if (favorite) "Added ${notebookIds.size} to Favorites" else "Removed ${notebookIds.size} from Favorites")
            }
        }
    }

    fun createNotebook(request: CreateNotebookRequest, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val subject = _uiState.value.subjects.firstOrNull { it.id == request.subjectId }
            val nb = notebookRepository.createNotebook(
                subjectId = request.subjectId,
                title = request.title,
                paperType = request.paperType,
                template = request.template,
                mode = subject?.defaultMode ?: WorkspaceMode.STUDY,
                isQuickNote = false,
                coverStyleId = request.coverStyleId,
                paperSize = request.paperSize,
                paperOrientation = request.orientation,
                lineSpacingMm = request.lineSpacingMm,
                gridSpacingMm = request.gridSpacingMm,
            )
            val defaultDir = _uiState.value.appSettings.defaultScrollDirection
            if (defaultDir != nb.scrollingDirection) {
                notebookRepository.updateNotebookScrollingDirection(nb.id, defaultDir)
            }
            onCreated(nb.id)
        }
    }

    fun updateNotebookCover(notebookId: String, coverStyleId: String) {
        viewModelScope.launch {
            notebookRepository.updateNotebookCover(notebookId, coverStyleId)
            _uiState.update { it.copy(statusMessage = "Notebook cover updated") }
        }
    }

    fun printNotebook(activityContext: Context, notebook: Notebook) {
        viewModelScope.launch {
            pdfRepository.printNotebook(activityContext, notebook.id, pageIds = null)
                .onFailure { err ->
                    _uiState.update {
                        it.copy(statusMessage = err.message ?: "Unable to start printing.")
                    }
                }
        }
    }

    fun createQuickNote(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val subjectId = _selectedSubjectId.value ?: SeedIds.SUBJECT_INBOX
            val subject = _uiState.value.subjects.firstOrNull { it.id == subjectId }
            val nb = notebookRepository.createNotebook(
                subjectId = subjectId,
                title = formatDefaultNoteTitle(Date()),
                paperType = PaperType.WARM_IVORY,
                template = subject?.defaultTemplate ?: TemplateType.GRID_5MM,
                mode = subject?.defaultMode ?: WorkspaceMode.STUDY,
                isQuickNote = true,
            )
            onCreated(nb.id)
        }
    }

    fun renameNotebook(notebookId: String, newTitle: String) {
        viewModelScope.launch { notebookRepository.renameNotebook(notebookId, newTitle) }
    }

    fun moveNotebookToTrash(notebook: Notebook) {
        viewModelScope.launch {
            notebookRepository.moveNotebookToTrash(notebook.id)
            _uiState.update {
                it.copy(
                    statusMessage = "Moved \"${notebook.title}\" to Trash",
                    lastTrashedNotebookId = notebook.id,
                )
            }
        }
    }

    fun restoreNotebookFromTrash(notebookId: String) {
        viewModelScope.launch {
            notebookRepository.restoreNotebookFromTrash(notebookId)
            _uiState.update {
                it.copy(
                    statusMessage = "Notebook restored",
                    lastTrashedNotebookId = null,
                )
            }
        }
    }

    fun permanentlyDeleteNotebook(notebookId: String) {
        viewModelScope.launch {
            notebookRepository.permanentlyDeleteNotebook(notebookId)
            _uiState.update { it.copy(statusMessage = "Deleted permanently") }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            notebookRepository.emptyTrash()
            _uiState.update { it.copy(statusMessage = "Trash emptied") }
        }
    }

    fun inspectPdfForImport(uriString: String) {
        viewModelScope.launch {
            val result = pdfRepository.inspectPdfUri(uriString)
            result.onSuccess { preview ->
                _uiState.update { it.copy(pdfImportPreview = preview) }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Could not open PDF.") }
            }
        }
    }

    fun dismissPdfImportDialog() {
        _uiState.update {
            it.copy(
                pdfImportPreview = null,
                isImportingPdf = false,
                pdfImportStatusText = null,
            )
        }
    }

    fun confirmPdfImport(request: PdfImportRequest, onImported: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingPdf = true,
                    pdfImportStatusText = "Importing PDF…",
                )
            }
            val result = pdfRepository.importPdf(request) { status ->
                _uiState.update { it.copy(pdfImportStatusText = status) }
            }
            result.onSuccess { imported ->
                _uiState.update {
                    it.copy(
                        pdfImportPreview = null,
                        isImportingPdf = false,
                        pdfImportStatusText = null,
                    )
                }
                onImported(imported.notebookId)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImportingPdf = false,
                        pdfImportStatusText = null,
                        statusMessage = err.message ?: "PDF import failed.",
                    )
                }
            }
        }
    }

    fun exportNotebookToPdf(notebookId: String, destinationUriString: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pdfExportProgress = PdfExportProgress(0, 1, "Preparing PDF export…"),
                    completedPdfExportUri = null,
                )
            }
            val result = pdfRepository.exportNotebookToPdf(
                notebookId = notebookId,
                destinationUriString = destinationUriString,
            ) { progress ->
                _uiState.update { it.copy(pdfExportProgress = progress) }
            }
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        pdfExportProgress = null,
                        completedPdfExportUri = destinationUriString,
                        statusMessage = "Exported $count pages as vector PDF",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        pdfExportProgress = null,
                        statusMessage = err.message ?: "PDF export failed.",
                    )
                }
            }
        }
    }

    fun dismissPdfExportCompleted() {
        _uiState.update { it.copy(completedPdfExportUri = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null, lastTrashedNotebookId = null) }
    }
}

private val FOLDER_COLOR_PALETTE = listOf(
    0xFF33598C.toInt(), // Engineering Blue
    0xFF6D4C41.toInt(), // Terracotta Brown
    0xFF1F7A72.toInt(), // Drafting Teal
    0xFF7B3FA0.toInt(), // Physics Purple
    0xFFB7791F.toInt(), // Amber Gold
    0xFFB83A3A.toInt(), // Crimson Red
)

/**
 * Adaptive Library screen (DESIGN_SYSTEM §4.9 + Phase 6A Global Search & Academic Organization).
 */
@Composable
fun LibraryScreen(
    onOpenNotebook: (String) -> Unit,
    onOpenNotebookAtPage: (String, Int) -> Unit = { nbId, _ -> onOpenNotebook(nbId) },
    onOpenSettings: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalArchNoteColors.current
    val context = LocalContext.current
    val widthClass = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass
    val showSidePane = widthClass != WindowWidthSizeClass.COMPACT
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()

    var renamingNotebook by remember { mutableStateOf<Notebook?>(null) }
    var movingNotebook by remember { mutableStateOf<Notebook?>(null) }
    var batchMovingIds by remember { mutableStateOf<Set<String>?>(null) }
    var changingCoverNotebook by remember { mutableStateOf<Notebook?>(null) }
    var showCreateNotebookSheet by remember { mutableStateOf(false) }
    var permanentlyDeletingNotebook by remember { mutableStateOf<Notebook?>(null) }
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<Subject?>(null) }
    var pendingExportNotebookId by remember { mutableStateOf<String?>(null) }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isMultiSelectMode by remember { mutableStateOf(false) }
    var selectedNotebookIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showNewDropdown by remember { mutableStateOf(false) }
    var showSortDropdown by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.refreshOpenTabs()
    }

    LaunchedEffect(state.section, state.selectedSubjectId) {
        isMultiSelectMode = false
        selectedNotebookIds = emptySet()
    }

    LaunchedEffect(state.statusMessage, state.lastTrashedNotebookId) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        val trashedId = state.lastTrashedNotebookId
        val result = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = if (trashedId != null) "Undo" else null,
            duration = if (trashedId != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed && trashedId != null) {
            viewModel.restoreNotebookFromTrash(trashedId)
        }
        viewModel.clearStatusMessage()
    }

    val pdfImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.inspectPdfForImport(uri.toString())
        }
    }

    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        val nbId = pendingExportNotebookId
        pendingExportNotebookId = null
        if (uri != null && nbId != null) {
            viewModel.exportNotebookToPdf(nbId, uri.toString())
        }
    }

    val subjectsById = remember(state.subjects) { state.subjects.associateBy { it.id } }
    val visibleNotebookIds = remember(state.notebooks) { state.notebooks.map { it.id }.toSet() }
    val validSelectedIds = remember(selectedNotebookIds, visibleNotebookIds) {
        selectedNotebookIds.filterTo(LinkedHashSet()) { it in visibleNotebookIds }
    }

    val sidebarContent: @Composable (onDismissDrawer: (() -> Unit)?) -> Unit = { dismissDrawer ->
        SubjectsPane(
            subjects = state.subjects,
            section = state.section,
            selectedSubjectId = state.selectedSubjectId,
            trashCount = state.trashedNotebooks.size,
            onSelectAllNotes = {
                viewModel.selectAllNotes()
                dismissDrawer?.invoke()
            },
            onSelectFavorites = {
                viewModel.selectFavoritesSection()
                dismissDrawer?.invoke()
            },
            onSelectTrash = {
                viewModel.selectTrashSection()
                dismissDrawer?.invoke()
            },
            onSelectSubject = { id ->
                viewModel.selectSubject(id)
                dismissDrawer?.invoke()
            },
            onCreateFolderClick = {
                dismissDrawer?.invoke()
                showCreateFolderDialog = true
            },
            onEditFolderClick = { folder ->
                dismissDrawer?.invoke()
                editingFolder = folder
            },
            modifier = Modifier
                .width(220.dp)
                .fillMaxHeight()
                .background(colors.surface),
        )
    }

    val mainScaffold: @Composable () -> Unit = {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = colors.desk,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding(),
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.desk)
                    .padding(innerPadding),
            ) {
                // Seamless GoodNotes-style Top Multi-Tab Bar with crisp Home icon
                LibraryTopTabBar(
                    openTabs = state.openTabs,
                    onSelectTab = onOpenNotebook,
                    onCloseTab = viewModel::closeOpenTab,
                    onNewNotebookClick = { showCreateNotebookSheet = true },
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.outlineHairline),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (showSidePane) {
                        sidebarContent(null)
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(colors.outlineHairline),
                        )
                    }

                    val motionConfig = LocalArchMotionConfig.current
                    val reducedMotion = motionConfig.isReducedMotion
                    val density = LocalDensity.current
                    val slideInPx = with(density) { 12.dp.toPx().toInt() }
                    val slideOutPx = with(density) { -8.dp.toPx().toInt() }

                    AnimatedContent(
                        targetState = state.section to state.selectedSubjectId,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(ArchMotion.effectsSmooth(reducedMotion = true)) togetherWith
                                    fadeOut(ArchMotion.effectsSmooth(reducedMotion = true))
                            } else {
                                (fadeIn(ArchMotion.effectsSmooth(reducedMotion = false)) + slideInVertically(
                                    animationSpec = ArchMotion.spatialExpressive(reducedMotion = false),
                                    initialOffsetY = { slideInPx },
                                )) togetherWith (fadeOut(ArchMotion.effectsSmooth(reducedMotion = false)) + slideOutVertically(
                                    animationSpec = ArchMotion.spatialSnappy(reducedMotion = false),
                                    targetOffsetY = { slideOutPx },
                                ))
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        label = "librarySectionTransition",
                    ) { (activeSection, activeSubjectId) ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(
                                WindowInsets.displayCutout.only(WindowInsetsSides.Right),
                            )
                            .padding(start = 28.dp, end = 28.dp, top = 20.dp),
                    ) {
                        if (activeSection == LibrarySection.TRASH) {
                            TrashSectionContent(
                                trashedNotebooks = state.trashedNotebooks,
                                subjectsById = subjectsById,
                                showMenuButton = !showSidePane,
                                onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                                onRestore = { viewModel.restoreNotebookFromTrash(it.id) },
                                onPermanentDelete = { permanentlyDeletingNotebook = it },
                                onEmptyTrash = { confirmEmptyTrash = true },
                            )
                        } else {
                            // Calm, uncluttered Content Header
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (!showSidePane) {
                                        HeaderIconPill(
                                            icon = ArchNoteIcons.Menu,
                                            contentDescription = "Open navigation menu",
                                            active = false,
                                            onClick = { coroutineScope.launch { drawerState.open() } },
                                        )
                                    }
                                    LibraryBreadcrumbHeader(
                                        section = activeSection,
                                        selectedSubjectId = activeSubjectId,
                                        subjectsById = subjectsById,
                                        onSelectAllNotes = viewModel::selectAllNotes,
                                        onSelectSubject = viewModel::selectSubject,
                                    )
                                }

                                // Right Action Cluster: + New pill, Sort pill, Multi-select, Search, Settings
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    // Prominent engineering-blue "+ New" pill with dropdown
                                    Box {
                                        Row(
                                            modifier = Modifier
                                                .height(38.dp)
                                                .tactilePress(scale = 0.94f)
                                                .clip(RoundedCornerShape(19.dp))
                                                .background(colors.primary)
                                                .border(1.dp, Color(0x45FFFFFF), RoundedCornerShape(19.dp))
                                                .clickable { showNewDropdown = true }
                                                .padding(horizontal = 16.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = ArchNoteIcons.Add,
                                                contentDescription = null,
                                                tint = colors.onPrimary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "New",
                                                style = ArchNoteTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = colors.onPrimary,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showNewDropdown,
                                            onDismissRequest = { showNewDropdown = false },
                                            containerColor = colors.surfacePopover,
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("New Notebook", color = colors.onSurface) },
                                                leadingIcon = {
                                                    Icon(ArchNoteIcons.CoverBook, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                                                },
                                                onClick = {
                                                    showNewDropdown = false
                                                    showCreateNotebookSheet = true
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Import PDF", color = colors.onSurface) },
                                                leadingIcon = {
                                                    Icon(ArchNoteIcons.Documents, null, tint = colors.accentTeal, modifier = Modifier.size(18.dp))
                                                },
                                                onClick = {
                                                    showNewDropdown = false
                                                    pdfImportLauncher.launch(arrayOf("application/pdf"))
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("New Folder", color = colors.onSurface) },
                                                leadingIcon = {
                                                    Icon(ArchNoteIcons.Folder, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                                },
                                                onClick = {
                                                    showNewDropdown = false
                                                    showCreateFolderDialog = true
                                                },
                                            )
                                        }
                                    }

                                    // Subtle Sort pill (Date ⌄ / Name ⌄ / Created ⌄)
                                    Box {
                                        val sortShortLabel = when (state.sortOrder) {
                                            LibrarySortOrder.LAST_MODIFIED -> "Date"
                                            LibrarySortOrder.NAME_AZ -> "Name"
                                            LibrarySortOrder.DATE_CREATED -> "Created"
                                        }
                                        Row(
                                            modifier = Modifier
                                                .height(38.dp)
                                                .tactilePress(scale = 0.94f)
                                                .clip(RoundedCornerShape(19.dp))
                                                .background(colors.surface)
                                                .border(1.dp, colors.outlineHairline, RoundedCornerShape(19.dp))
                                                .clickable { showSortDropdown = true }
                                                .padding(horizontal = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Text(
                                                text = sortShortLabel,
                                                style = ArchNoteTypography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                color = colors.onSurface,
                                            )
                                            Icon(
                                                imageVector = ArchNoteIcons.ChevronDown,
                                                contentDescription = "Sort order",
                                                tint = colors.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showSortDropdown,
                                            onDismissRequest = { showSortDropdown = false },
                                            containerColor = colors.surfacePopover,
                                        ) {
                                            LibrarySortOrder.entries.forEach { order ->
                                                val selected = state.sortOrder == order
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = order.label,
                                                            color = if (selected) colors.primary else colors.onSurface,
                                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                        )
                                                    },
                                                    trailingIcon = if (selected) {
                                                        {
                                                            Icon(
                                                                imageVector = ArchNoteIcons.Check,
                                                                contentDescription = null,
                                                                tint = colors.primary,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                        }
                                                    } else {
                                                        null
                                                    },
                                                    onClick = {
                                                        showSortDropdown = false
                                                        viewModel.setSortOrder(order)
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    // Multi-select check icon
                                    HeaderIconPill(
                                        icon = ArchNoteIcons.CheckCircle,
                                        contentDescription = "Select documents",
                                        active = isMultiSelectMode,
                                        onClick = {
                                            isMultiSelectMode = !isMultiSelectMode
                                            if (!isMultiSelectMode) selectedNotebookIds = emptySet()
                                        },
                                    )

                                    // Smoothly expanding Search icon
                                    HeaderIconPill(
                                        icon = ArchNoteIcons.Search,
                                        contentDescription = "Search library",
                                        active = isSearchExpanded || state.searchQuery.isNotBlank(),
                                        onClick = {
                                            if (isSearchExpanded && state.searchQuery.isNotBlank()) {
                                                viewModel.clearSearch()
                                            }
                                            isSearchExpanded = !isSearchExpanded
                                        },
                                    )

                                    // Settings icon
                                    HeaderIconPill(
                                        icon = ArchNoteIcons.Settings,
                                        contentDescription = "Settings",
                                        active = false,
                                        onClick = onOpenSettings,
                                    )
                                }
                            }

                            // Smoothly expandable Offline Search Bar
                            AnimatedVisibility(
                                visible = isSearchExpanded || state.searchQuery.isNotBlank(),
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                Column {
                                    Spacer(Modifier.height(14.dp))
                                    OutlinedTextField(
                                        value = state.searchQuery,
                                        onValueChange = viewModel::updateSearchQuery,
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        placeholder = {
                                            Text(
                                                "Search handwriting, PDFs, notes, folders…",
                                                style = ArchNoteTypography.bodyMedium,
                                                color = colors.onSurfaceVariant,
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = ArchNoteIcons.Search,
                                                contentDescription = "Search",
                                                tint = colors.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        },
                                        trailingIcon = {
                                            IconButton(
                                                onClick = {
                                                    if (state.searchQuery.isNotEmpty()) {
                                                        viewModel.clearSearch()
                                                    } else {
                                                        isSearchExpanded = false
                                                    }
                                                },
                                            ) {
                                                Icon(
                                                    imageVector = ArchNoteIcons.Close,
                                                    contentDescription = "Close search",
                                                    tint = colors.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        },
                                    )
                                }
                            }

                            // Contextual Multi-Select Action Bar
                            AnimatedVisibility(
                                visible = isMultiSelectMode && state.searchQuery.isBlank(),
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                Column {
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.outlineHairline, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "${validSelectedIds.size} selected",
                                            style = ArchNoteTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.onSurface,
                                        )
                                        Spacer(Modifier.weight(1f))
                                        FilterPill(
                                            label = if (validSelectedIds.size == state.notebooks.size && state.notebooks.isNotEmpty()) "Clear" else "Select All",
                                            selected = false,
                                            onClick = {
                                                selectedNotebookIds = if (validSelectedIds.size == state.notebooks.size) {
                                                    emptySet()
                                                } else {
                                                    state.notebooks.map { it.id }.toSet()
                                                }
                                            },
                                        )
                                        if (validSelectedIds.isNotEmpty()) {
                                            FilterPill(
                                                label = "★ Favorite",
                                                selected = false,
                                                onClick = {
                                                    viewModel.favoriteNotebooks(validSelectedIds, true)
                                                    isMultiSelectMode = false
                                                    selectedNotebookIds = emptySet()
                                                },
                                            )
                                            FilterPill(
                                                label = "Move",
                                                selected = false,
                                                onClick = { batchMovingIds = validSelectedIds },
                                            )
                                            FilterPill(
                                                label = "Trash",
                                                selected = false,
                                                isDestructive = true,
                                                onClick = {
                                                    viewModel.trashNotebooks(validSelectedIds)
                                                    isMultiSelectMode = false
                                                    selectedNotebookIds = emptySet()
                                                },
                                            )
                                        }
                                        FilterPill(
                                            label = "Done",
                                            selected = true,
                                            onClick = {
                                                isMultiSelectMode = false
                                                selectedNotebookIds = emptySet()
                                            },
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(22.dp))

                            // Active search results OR clean GoodNotes-grade Notebook Grid
                            if (state.searchQuery.isNotBlank()) {
                                GlobalSearchResultsList(
                                    results = state.searchResults,
                                    isSearching = state.isSearching,
                                    subjectsById = subjectsById,
                                    onOpenFolder = { folderId ->
                                        viewModel.clearSearch()
                                        isSearchExpanded = false
                                        viewModel.selectSubject(folderId)
                                    },
                                    onOpenNotebook = onOpenNotebook,
                                    onOpenPageHit = { hit ->
                                        onOpenNotebookAtPage(hit.notebookId, hit.pageIndex)
                                    },
                                )
                            } else if (state.notebooks.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (state.section == LibrarySection.FAVORITES) {
                                                ArchNoteIcons.StarOutline
                                            } else {
                                                ArchNoteIcons.Documents
                                            },
                                            contentDescription = null,
                                            tint = colors.onSurfaceVariant.copy(alpha = 0.45f),
                                            modifier = Modifier.size(40.dp),
                                        )
                                        Text(
                                            text = if (state.favoritesOnlyFilter || state.section == LibrarySection.FAVORITES) {
                                                "No favorite documents yet"
                                            } else {
                                                "No documents here yet"
                                            },
                                            style = ArchNoteTypography.titleMedium,
                                            color = colors.onSurface,
                                        )
                                        Text(
                                            text = if (state.favoritesOnlyFilter || state.section == LibrarySection.FAVORITES) {
                                                "Tap ☆ on any notebook corner to pin it to Favorites."
                                            } else {
                                                "Tap + New to create a notebook or import a PDF."
                                            },
                                            style = ArchNoteTypography.bodyMedium,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                            } else {
                                val navBottomPad = WindowInsets.navigationBars
                                    .asPaddingValues()
                                    .calculateBottomPadding()
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 164.dp),
                                    contentPadding = PaddingValues(bottom = 40.dp + navBottomPad),
                                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                                    verticalArrangement = Arrangement.spacedBy(24.dp),
                                ) {
                                    items(state.notebooks, key = { it.id }) { nb ->
                                        val spineColor = Color(subjectsById[nb.subjectId]?.colorArgb ?: 0xFF3B82F6.toInt())
                                        val isSelected = nb.id in validSelectedIds
                                        NotebookCoverCard(
                                            notebook = nb,
                                            spineColor = spineColor,
                                            isMultiSelectMode = isMultiSelectMode,
                                            isSelected = isSelected,
                                            onClick = {
                                                if (isMultiSelectMode) {
                                                    selectedNotebookIds = if (isSelected) {
                                                        selectedNotebookIds - nb.id
                                                    } else {
                                                        selectedNotebookIds + nb.id
                                                    }
                                                } else {
                                                    onOpenNotebook(nb.id)
                                                }
                                            },
                                            onToggleFavorite = { viewModel.toggleFavorite(nb) },
                                            onChangeCoverClick = { changingCoverNotebook = nb },
                                            onPrintClick = { viewModel.printNotebook(context, nb) },
                                            onMoveClick = { movingNotebook = nb },
                                            onExportPdfClick = {
                                                pendingExportNotebookId = nb.id
                                                val safeName = nb.title
                                                    .trim()
                                                    .ifBlank { "ArchNote" }
                                                    .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                                                pdfExportLauncher.launch("$safeName.pdf")
                                            },
                                            onDeleteClick = { viewModel.moveNotebookToTrash(nb) },
                                            onRenameClick = { renamingNotebook = nb },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    if (showSidePane) {
        mainScaffold()
    } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = colors.surface,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    modifier = Modifier.width(240.dp),
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(colors.surface).statusBarsPadding()) {
                        sidebarContent { coroutineScope.launch { drawerState.close() } }
                    }
                }
            },
            content = mainScaffold,
        )
    }

    if (showCreateNotebookSheet) {
        val currentSubject = state.selectedSubjectId?.let { subjectsById[it] }
        CreateNotebookSheet(
            subjects = state.subjects,
            initialSubjectId = state.selectedSubjectId,
            initialTitle = "",
            initialPaperSize = state.appSettings.defaultPaperSize,
            initialOrientation = state.appSettings.defaultPaperOrientation,
            initialTemplate = currentSubject?.defaultTemplate ?: state.appSettings.defaultTemplate,
            initialLineSpacingMm = state.appSettings.defaultLineSpacingMm,
            initialGridSpacingMm = state.appSettings.defaultGridSpacingMm,
            onDismiss = { showCreateNotebookSheet = false },
            onConfirmCreate = { req ->
                showCreateNotebookSheet = false
                viewModel.createNotebook(req, onOpenNotebook)
            },
        )
    }

    changingCoverNotebook?.let { nb ->
        CreateNotebookSheet(
            subjects = state.subjects,
            initialCoverStyleId = nb.coverStyleId,
            initialPaperType = nb.paperType,
            initialTemplate = nb.defaultTemplate,
            coverOnlyMode = true,
            onDismiss = { changingCoverNotebook = null },
            onConfirmCoverOnly = { coverId ->
                viewModel.updateNotebookCover(nb.id, coverId)
                changingCoverNotebook = null
            },
        )
    }

    if (showCreateFolderDialog) {
        FolderEditorDialog(
            title = "New Subject Folder",
            initialName = "",
            initialColorArgb = FOLDER_COLOR_PALETTE.first(),
            availableParents = state.subjects.filter { !it.isInbox },
            initialParentId = state.selectedSubjectId?.takeIf { subjectsById[it]?.isInbox == false },
            showDelete = false,
            onDismiss = { showCreateFolderDialog = false },
            onSave = { name, colorArgb, parentId ->
                viewModel.createFolder(name, colorArgb, parentId)
                showCreateFolderDialog = false
            },
            onDelete = {},
        )
    }

    editingFolder?.let { folder ->
        FolderEditorDialog(
            title = "Edit Folder",
            initialName = folder.name,
            initialColorArgb = folder.colorArgb,
            availableParents = emptyList(),
            initialParentId = folder.parentId,
            showDelete = !folder.isInbox,
            onDismiss = { editingFolder = null },
            onSave = { name, colorArgb, _ ->
                viewModel.renameFolder(folder.id, name, colorArgb)
                editingFolder = null
            },
            onDelete = {
                viewModel.deleteFolder(folder.id)
                editingFolder = null
            },
        )
    }

    movingNotebook?.let { nb ->
        AlertDialog(
            onDismissRequest = { movingNotebook = null },
            title = { Text("Move \"${nb.title}\" to Folder", style = ArchNoteTypography.titleMedium) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(state.subjects, key = { it.id }) { subject ->
                        SubjectRow(
                            name = subject.name,
                            dotColor = Color(subject.colorArgb),
                            selected = subject.id == nb.subjectId,
                            indent = subject.parentId != null,
                            onClick = {
                                viewModel.moveNotebookToFolder(nb.id, subject.id)
                                movingNotebook = null
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { movingNotebook = null }) { Text("Close") }
            },
        )
    }

    batchMovingIds?.let { ids ->
        AlertDialog(
            onDismissRequest = { batchMovingIds = null },
            title = { Text("Move ${ids.size} Documents to Folder", style = ArchNoteTypography.titleMedium) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(state.subjects, key = { it.id }) { subject ->
                        SubjectRow(
                            name = subject.name,
                            dotColor = Color(subject.colorArgb),
                            selected = false,
                            indent = subject.parentId != null,
                            onClick = {
                                viewModel.moveNotebooksToFolder(ids, subject.id)
                                batchMovingIds = null
                                isMultiSelectMode = false
                                selectedNotebookIds = emptySet()
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { batchMovingIds = null }) { Text("Close") }
            },
        )
    }

    renamingNotebook?.let { nb ->
        var text by remember(nb.id) { mutableStateOf(nb.title) }
        AlertDialog(
            onDismissRequest = { renamingNotebook = null },
            title = { Text("Rename Notebook", style = ArchNoteTypography.titleMedium) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameNotebook(nb.id, text)
                        renamingNotebook = null
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingNotebook = null }) { Text("Cancel") }
            },
        )
    }

    permanentlyDeletingNotebook?.let { nb ->
        AlertDialog(
            onDismissRequest = { permanentlyDeletingNotebook = null },
            title = { Text("Delete Permanently", style = ArchNoteTypography.titleMedium) },
            text = { Text("Permanently delete \"${nb.title}\" and all its pages? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.permanentlyDeleteNotebook(nb.id)
                        permanentlyDeletingNotebook = null
                    },
                ) { Text("Delete Forever", color = colors.destructive) }
            },
            dismissButton = {
                TextButton(onClick = { permanentlyDeletingNotebook = null }) { Text("Cancel") }
            },
        )
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            title = { Text("Empty Trash", style = ArchNoteTypography.titleMedium) },
            text = { Text("Permanently delete all ${state.trashedNotebooks.size} notebooks in Trash?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.emptyTrash()
                        confirmEmptyTrash = false
                    },
                ) { Text("Empty Trash", color = colors.destructive) }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmptyTrash = false }) { Text("Cancel") }
            },
        )
    }

    state.pdfImportPreview?.let { preview ->
        PdfImportConfigDialog(
            preview = preview,
            subjects = state.subjects,
            initialSubjectId = state.selectedSubjectId,
            isImporting = state.isImportingPdf,
            importStatusText = state.pdfImportStatusText,
            onDismiss = viewModel::dismissPdfImportDialog,
            onConfirmImport = { request ->
                viewModel.confirmPdfImport(request, onImported = onOpenNotebook)
            },
            initialMarginMode = state.appSettings.defaultPdfMarginExpansion,
        )
    }

    state.pdfExportProgress?.let { progress ->
        PdfExportProgressDialog(progress = progress)
    }

    state.completedPdfExportUri?.let { uriStr ->
        PdfExportCompletedDialog(
            exportedUriString = uriStr,
            context = context,
            onDismiss = viewModel::dismissPdfExportCompleted,
        )
    }
}

@Composable
private fun LibraryTopTabBar(
    openTabs: ImmutableList<LibraryTabItem>,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewNotebookClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val scrollState = rememberScrollState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
            .height(44.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Active Home (Library) pill on the left
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.primaryContainer)
                .border(1.dp, colors.primary.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ArchNoteIcons.Home,
                contentDescription = "Library Home",
                tint = colors.primary,
                modifier = Modifier.size(17.dp),
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(18.dp)
                .background(colors.outlineHairline),
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            openTabs.forEach { tab ->
                val tabShape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .widthIn(min = 96.dp, max = 188.dp)
                        .clip(tabShape)
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.outlineHairline, tabShape)
                        .clickable { onSelectTab(tab.notebookId) }
                        .padding(start = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(tab.subjectColorArgb)),
                    )
                    Text(
                        text = tab.title,
                        style = ArchNoteTypography.labelMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { onCloseTab(tab.notebookId) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "×",
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            // Quick `+` tab button
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.outlineHairline, RoundedCornerShape(8.dp))
                    .clickable(onClick = onNewNotebookClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Add,
                    contentDescription = "New notebook",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun HeaderIconPill(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val bgColor by animateColorAsState(
        targetValue = if (active) colors.primaryContainer else colors.surface,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "headerPillBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) colors.primary.copy(alpha = 0.6f) else colors.outlineHairline,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "headerPillBorder",
    )
    Box(
        modifier = Modifier
            .size(38.dp)
            .tactilePress(scale = 0.92f)
            .clip(CircleShape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) colors.primary else colors.onSurface,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun LibraryBreadcrumbHeader(
    section: LibrarySection,
    selectedSubjectId: String?,
    subjectsById: Map<String, Subject>,
    onSelectAllNotes: () -> Unit,
    onSelectSubject: (String?) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val displayTitleStyle = ArchNoteTypography.titleLarge.copy(
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    )
    if (section == LibrarySection.FAVORITES) {
        Text("Favorites", style = displayTitleStyle, color = colors.onSurface)
        return
    }
    if (selectedSubjectId == null) {
        Text("Documents", style = displayTitleStyle, color = colors.onSurface)
        return
    }
    // Build ancestor chain: Documents › Parent › Current
    val chain = remember(selectedSubjectId, subjectsById) {
        val list = ArrayList<Subject>()
        var cur = subjectsById[selectedSubjectId]
        var guard = 0
        while (cur != null && guard < 8) {
            list.add(cur)
            cur = cur.parentId?.let { subjectsById[it] }
            guard++
        }
        list.reversed()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "Documents",
            style = ArchNoteTypography.titleMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.onSurfaceVariant,
            modifier = Modifier.clickable(onClick = onSelectAllNotes),
        )
        chain.forEachIndexed { idx, sub ->
            Icon(
                imageVector = ArchNoteIcons.ChevronRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            val isLast = idx == chain.lastIndex
            Text(
                text = sub.name,
                style = if (isLast) displayTitleStyle else ArchNoteTypography.titleMedium,
                color = if (isLast) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (isLast) Modifier else Modifier.clickable { onSelectSubject(sub.id) },
            )
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                when {
                    selected -> colors.primaryContainer
                    isDestructive -> colors.destructive.copy(alpha = 0.12f)
                    else -> colors.surfaceElevated
                },
            )
            .border(
                width = 1.dp,
                color = when {
                    selected -> colors.primary
                    isDestructive -> colors.destructive.copy(alpha = 0.45f)
                    else -> colors.outlineHairline
                },
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = ArchNoteTypography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = when {
                selected -> colors.onPrimaryContainer
                isDestructive -> colors.destructive
                else -> colors.onSurface
            },
        )
    }
}

@Composable
private fun GlobalSearchResultsList(
    results: GlobalSearchResults?,
    isSearching: Boolean,
    subjectsById: Map<String, Subject>,
    onOpenFolder: (String) -> Unit,
    onOpenNotebook: (String) -> Unit,
    onOpenPageHit: (SearchPageHit) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    if (isSearching && results == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Searching offline index…", style = ArchNoteTypography.bodyMedium, color = colors.onSurfaceVariant)
        }
        return
    }
    if (results == null || results.isEmpty) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "No matches found for \"${results?.query.orEmpty()}\"",
                style = ArchNoteTypography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 80.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (results.matchingFolders.isNotEmpty()) {
            item("hdr_folders") {
                Text(
                    "FOLDERS (${results.matchingFolders.size})",
                    style = ArchNoteTypography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            items(results.matchingFolders, key = { "folder_${it.id}" }) { folder ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .background(colors.surface)
                        .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .clickable { onOpenFolder(folder.id) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(folder.colorArgb)),
                    )
                    Text(folder.name, style = ArchNoteTypography.bodyMedium, color = colors.onSurface)
                }
            }
        }

        if (results.matchingNotebooks.isNotEmpty()) {
            item("hdr_notebooks") {
                Text(
                    "NOTEBOOKS (${results.matchingNotebooks.size})",
                    style = ArchNoteTypography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            items(results.matchingNotebooks, key = { "nb_${it.id}" }) { nb ->
                val folderName = subjectsById[nb.subjectId]?.name ?: "Inbox"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .background(colors.surface)
                        .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .clickable { onOpenNotebook(nb.id) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(nb.title, style = ArchNoteTypography.titleMedium, color = colors.onSurface)
                        Text(folderName, style = ArchNoteTypography.labelSmall, color = colors.onSurfaceVariant)
                    }
                    Icon(
                        imageVector = ArchNoteIcons.ChevronRight,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (results.matchingPages.isNotEmpty()) {
            item("hdr_pages") {
                Text(
                    "MATCHING PAGES (${results.matchingPages.size})",
                    style = ArchNoteTypography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            items(results.matchingPages, key = { "page_${it.pageId}_${it.source.name}" }) { hit ->
                val badgeBg = when (hit.source) {
                    SearchMatchSource.HANDWRITING -> colors.primaryContainer
                    SearchMatchSource.PDF -> Color(0xFFE3F2FD)
                    SearchMatchSource.STICKY_NOTE -> Color(0xFFFFF8C5)
                    SearchMatchSource.TEXT, SearchMatchSource.OUTLINE -> colors.surfacePopover
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .background(colors.surface)
                        .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .clickable { onOpenPageHit(hit) }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${hit.notebookTitle} · Page ${hit.pageIndex + 1}",
                            style = ArchNoteTypography.labelMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(badgeBg)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = hit.source.badgeLabel,
                                style = ArchNoteTypography.labelSmall,
                                color = colors.onSurface,
                            )
                        }
                    }
                    Text(
                        text = buildHighlightedSnippet(hit.snippet, results.query, colors.primary),
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun buildHighlightedSnippet(snippet: String, query: String, highlightColor: Color) =
    buildAnnotatedString {
        val tokens = SearchNormalizer.tokenize(query)
        if (tokens.isEmpty()) {
            append(snippet)
            return@buildAnnotatedString
        }
        val lower = snippet.lowercase(Locale.ROOT)
        val firstToken = tokens.first()
        val idx = lower.indexOf(firstToken)
        if (idx < 0) {
            append(snippet)
        } else {
            append(snippet.substring(0, idx))
            withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold)) {
                append(snippet.substring(idx, (idx + firstToken.length).coerceAtMost(snippet.length)))
            }
            append(snippet.substring((idx + firstToken.length).coerceAtMost(snippet.length)))
        }
    }

@Composable
private fun TrashSectionContent(
    trashedNotebooks: List<Notebook>,
    subjectsById: Map<String, Subject>,
    showMenuButton: Boolean = false,
    onOpenDrawer: () -> Unit = {},
    onRestore: (Notebook) -> Unit,
    onPermanentDelete: (Notebook) -> Unit,
    onEmptyTrash: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showMenuButton) {
                HeaderIconPill(
                    icon = ArchNoteIcons.Menu,
                    contentDescription = "Open navigation menu",
                    active = false,
                    onClick = onOpenDrawer,
                )
            }
            Text(
                text = "Trash",
                style = ArchNoteTypography.titleLarge.copy(
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = colors.onSurface,
            )
        }
        if (trashedNotebooks.isNotEmpty()) {
            OutlinedButton(
                onClick = onEmptyTrash,
                shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
            ) {
                Text("Empty Trash", style = ArchNoteTypography.labelMedium, color = colors.destructive)
            }
        }
    }
    Spacer(Modifier.height(ArchNoteSpacing.space4))
    if (trashedNotebooks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "Trash is empty. Deleted notebooks appear here so you can restore them anytime.",
                style = ArchNoteTypography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(trashedNotebooks, key = { it.id }) { nb ->
                val folderName = subjectsById[nb.subjectId]?.name ?: "Inbox"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ArchNoteRadius.radiusMd))
                        .background(colors.surface)
                        .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusMd))
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(nb.title, style = ArchNoteTypography.titleMedium, color = colors.onSurface)
                        Text(
                            "From $folderName",
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onRestore(nb) }) {
                            Icon(
                                imageVector = ArchNoteIcons.Restore,
                                contentDescription = "Restore",
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Restore", style = ArchNoteTypography.labelMedium)
                        }
                        TextButton(onClick = { onPermanentDelete(nb) }) {
                            Text("Delete Forever", color = colors.destructive, style = ArchNoteTypography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderEditorDialog(
    title: String,
    initialName: String,
    initialColorArgb: Int,
    availableParents: List<Subject>,
    initialParentId: String?,
    showDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Int, String?) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    var name by remember { mutableStateOf(initialName) }
    var selectedColor by remember { mutableIntStateOf(initialColorArgb) }
    var parentId by remember { mutableStateOf(initialParentId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = ArchNoteTypography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name (e.g. Mathe 1, TM1)") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FOLDER_COLOR_PALETTE.forEach { argb ->
                        val isSel = selectedColor == argb
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (isSel) 2.5.dp else 1.dp,
                                    color = if (isSel) colors.onSurface else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .clickable { selectedColor = argb },
                        )
                    }
                }
                if (availableParents.isNotEmpty()) {
                    Text("Parent folder (optional):", style = ArchNoteTypography.labelSmall, color = colors.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item("none") {
                            FilterPill(
                                label = "Top Level",
                                selected = parentId == null,
                                onClick = { parentId = null },
                            )
                        }
                        items(availableParents, key = { it.id }) { p ->
                            FilterPill(
                                label = p.name,
                                selected = parentId == p.id,
                                onClick = { parentId = p.id },
                            )
                        }
                    }
                }
                if (showDelete) {
                    TextButton(onClick = onDelete) {
                        Text("Delete Folder", color = colors.destructive)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onSave(name.trim(), selectedColor, parentId) },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun SubjectsPane(
    subjects: List<Subject>,
    section: LibrarySection,
    selectedSubjectId: String?,
    trashCount: Int,
    onSelectAllNotes: () -> Unit,
    onSelectFavorites: () -> Unit,
    onSelectTrash: () -> Unit,
    onSelectSubject: (String?) -> Unit,
    onCreateFolderClick: () -> Unit,
    onEditFolderClick: (Subject) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    var foldersExpanded by remember { mutableStateOf(true) }

    // Order subjects hierarchically: top-level followed immediately by their children
    val orderedSubjects = remember(subjects) {
        val byParent = subjects.groupBy { it.parentId }
        val result = ArrayList<Pair<Subject, Boolean>>()
        val topLevel = byParent[null].orEmpty()
        for (parent in topLevel) {
            result.add(parent to false)
            for (child in byParent[parent.id].orEmpty()) {
                result.add(child to true)
            }
        }
        val addedIds = result.map { it.first.id }.toSet()
        for (s in subjects) {
            if (s.id !in addedIds) result.add(s to false)
        }
        result
    }

    Column(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.navigationBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Left),
            )
            .padding(horizontal = 12.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Crisp ArchNote Brand Wordmark
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "A",
                    style = ArchNoteTypography.labelLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                    ),
                    color = colors.onPrimary,
                )
            }
            Text(
                text = "ArchNote",
                style = ArchNoteTypography.titleLarge.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                ),
                color = colors.onSurface,
            )
        }

        Spacer(Modifier.height(10.dp))

        // Primary rounded-pill navigation items
        SidebarNavPill(
            label = "Documents",
            icon = ArchNoteIcons.Documents,
            iconTint = if (section == LibrarySection.ALL_NOTES) colors.primary else colors.onSurfaceVariant,
            selected = section == LibrarySection.ALL_NOTES,
            onClick = onSelectAllNotes,
        )
        SidebarNavPill(
            label = "Favorites",
            icon = if (section == LibrarySection.FAVORITES) ArchNoteIcons.StarFilled else ArchNoteIcons.StarOutline,
            iconTint = if (section == LibrarySection.FAVORITES) Color(0xFFEAB308) else colors.onSurfaceVariant,
            selected = section == LibrarySection.FAVORITES,
            onClick = onSelectFavorites,
        )

        Spacer(Modifier.height(12.dp))

        // Expandable Folders section header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { foldersExpanded = !foldersExpanded }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (foldersExpanded) ArchNoteIcons.ChevronDown else ArchNoteIcons.ChevronRight,
                    contentDescription = if (foldersExpanded) "Collapse folders" else "Expand folders",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "Folders",
                    style = ArchNoteTypography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp,
                    ),
                    color = colors.onSurfaceVariant,
                )
            }
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onCreateFolderClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Add,
                    contentDescription = "New Folder",
                    tint = colors.primary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = foldersExpanded,
            modifier = Modifier.weight(1f),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(orderedSubjects, key = { it.first.id }) { (subject, isChild) ->
                    SubjectRow(
                        name = subject.name,
                        dotColor = Color(subject.colorArgb),
                        selected = section == LibrarySection.FOLDER && selectedSubjectId == subject.id,
                        indent = isChild,
                        onClick = { onSelectSubject(subject.id) },
                        onEditClick = if (!subject.isInbox) {
                            { onEditFolderClick(subject) }
                        } else {
                            null
                        },
                    )
                }
            }
        }

        if (!foldersExpanded) {
            Spacer(Modifier.weight(1f))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .height(1.dp)
                .background(colors.outlineHairline),
        )

        SidebarNavPill(
            label = "Trash",
            icon = ArchNoteIcons.Delete,
            iconTint = if (section == LibrarySection.TRASH) colors.destructive else colors.onSurfaceVariant,
            selected = section == LibrarySection.TRASH,
            trailingBadge = if (trashCount > 0) trashCount.toString() else null,
            onClick = onSelectTrash,
        )
    }
}

@Composable
private fun SidebarNavPill(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    selected: Boolean,
    trailingBadge: String? = null,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val pillShape = RoundedCornerShape(12.dp)
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            colors.primaryContainer.copy(alpha = if (colors.isDarkChrome) 0.86f else 0.92f)
        } else {
            Color.Transparent
        },
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "sidebarPillBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            if (colors.isDarkChrome) Color(0x3DFFFFFF) else colors.primary.copy(alpha = 0.28f)
        } else {
            Color.Transparent
        },
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "sidebarPillBorder",
    )
    val sheenBrush = remember(selected, colors.isDarkChrome) {
        if (selected) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (colors.isDarkChrome) 0.14f else 0.42f),
                    Color.Transparent,
                ),
            )
        } else {
            null
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .tactilePress(scale = 0.96f)
            .clip(pillShape)
            .background(bgColor)
            .then(if (sheenBrush != null) Modifier.background(sheenBrush) else Modifier)
            .border(width = 1.dp, color = borderColor, shape = pillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = ArchNoteTypography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingBadge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) colors.primary.copy(alpha = 0.2f) else colors.surfaceElevated)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = trailingBadge,
                    style = ArchNoteTypography.labelSmall,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SubjectRow(
    name: String,
    dotColor: Color,
    selected: Boolean,
    indent: Boolean = false,
    onClick: () -> Unit,
    onEditClick: (() -> Unit)? = null,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val rowShape = RoundedCornerShape(11.dp)
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            colors.primaryContainer.copy(alpha = if (colors.isDarkChrome) 0.84f else 0.92f)
        } else {
            Color.Transparent
        },
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "subjectRowBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            if (colors.isDarkChrome) Color(0x36FFFFFF) else colors.primary.copy(alpha = 0.28f)
        } else {
            Color.Transparent
        },
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "subjectRowBorder",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .padding(start = if (indent) 16.dp else 0.dp)
            .tactilePress(scale = 0.96f)
            .clip(rowShape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = rowShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = name,
            style = ArchNoteTypography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onEditClick != null) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onEditClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.MoreHoriz,
                    contentDescription = "Edit folder",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun NotebookCoverCard(
    notebook: Notebook,
    spineColor: Color,
    isMultiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onChangeCoverClick: () -> Unit,
    onPrintClick: () -> Unit,
    onMoveClick: () -> Unit,
    onExportPdfClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    var menuExpanded by remember { mutableStateOf(false) }
    val starScale = remember { Animatable(1f) }
    var lastFavoriteState by remember(notebook.id) { mutableStateOf(notebook.isFavorite) }
    LaunchedEffect(notebook.isFavorite) {
        if (notebook.isFavorite != lastFavoriteState) {
            lastFavoriteState = notebook.isFavorite
            if (!reducedMotion) {
                starScale.animateTo(1.28f, ArchMotion.spatialSnappy(reducedMotion = false))
                starScale.animateTo(1.0f, ArchMotion.spatialSnappy(reducedMotion = false))
            }
        }
    }
    val dateStr = remember(notebook.updatedAt) {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.ENGLISH).format(Date(notebook.updatedAt))
    }
    val coverShape = RoundedCornerShape(
        topStart = 4.dp,
        bottomStart = 4.dp,
        topEnd = 12.dp,
        bottomEnd = 12.dp,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePress(scale = 0.96f)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .shadow(
                    elevation = if (isSelected) 10.dp else 6.dp,
                    shape = coverShape,
                    ambientColor = Color.Black.copy(alpha = if (colors.isDarkChrome) 0.45f else 0.14f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDarkChrome) 0.55f else 0.18f),
                )
                .then(
                    if (isSelected) {
                        Modifier.border(2.5.dp, colors.primary, coverShape)
                    } else {
                        Modifier
                    },
                ),
        ) {
            NotebookCoverPreview(
                coverStyleId = notebook.coverStyleId,
                title = notebook.title,
                paperType = notebook.paperType,
                template = notebook.defaultTemplate,
                isPdfNotebook = notebook.sourcePdfId != null,
                modifier = Modifier.fillMaxSize(),
            )
            // Subtle subject indicator dot at top-left
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(9.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(spineColor)
                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
            )
            // Top-right corner: Favorite Star (☆ / ★) or Multi-Select Checkmark
            if (isMultiSelectMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) colors.primary else Color.Black.copy(alpha = 0.35f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = ArchNoteIcons.Check,
                            contentDescription = "Selected",
                            tint = colors.onPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(30.dp)
                        .tactilePress(scale = 0.90f)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = if (notebook.isFavorite) 0.34f else 0.22f))
                        .clickable(onClick = onToggleFavorite),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (notebook.isFavorite) ArchNoteIcons.StarFilled else ArchNoteIcons.StarOutline,
                        contentDescription = if (notebook.isFavorite) "Remove favorite" else "Favorite",
                        tint = if (notebook.isFavorite) Color(0xFFFACC15) else Color.White.copy(alpha = 0.92f),
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer {
                                val s = starScale.value
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }
        }

        // Centered clean GoodNotes-style metadata below cover (2-line max title + chevron ⌄ + muted timestamp)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { menuExpanded = true }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = notebook.title,
                        style = ArchNoteTypography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 18.sp,
                        ),
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(3.dp))
                    Icon(
                        imageVector = ArchNoteIcons.ChevronDown,
                        contentDescription = "Notebook actions",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = dateStr,
                    style = ArchNoteTypography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = colors.surfacePopover,
            ) {
                DropdownMenuItem(
                    text = { Text("Change Cover", color = colors.onSurface) },
                    leadingIcon = { Icon(ArchNoteIcons.CoverBook, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuExpanded = false
                        onChangeCoverClick()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Print", color = colors.onSurface) },
                    leadingIcon = { Icon(ArchNoteIcons.Print, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuExpanded = false
                        onPrintClick()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Export PDF", color = colors.onSurface) },
                    leadingIcon = { Icon(ArchNoteIcons.Download, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuExpanded = false
                        onExportPdfClick()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Move to Folder", color = colors.onSurface) },
                    leadingIcon = { Icon(ArchNoteIcons.Folder, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuExpanded = false
                        onMoveClick()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Rename", color = colors.onSurface) },
                    leadingIcon = { Icon(ArchNoteIcons.BallpointPen, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuExpanded = false
                        onRenameClick()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Move to Trash", color = colors.destructive) },
                    leadingIcon = { Icon(ArchNoteIcons.Delete, null, tint = colors.destructive, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuExpanded = false
                        onDeleteClick()
                    },
                )
            }
        }
    }
}
