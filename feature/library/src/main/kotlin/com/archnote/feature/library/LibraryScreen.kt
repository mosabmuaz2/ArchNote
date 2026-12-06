package com.archnote.feature.library

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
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
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.PdfRepository
import com.archnote.core.domain.SearchRepository
import com.archnote.core.model.GlobalSearchResults
import com.archnote.core.model.LibrarySortOrder
import com.archnote.core.model.Notebook
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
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
data class LibraryUiState(
    val subjects: ImmutableList<Subject> = persistentListOf(),
    val section: LibrarySection = LibrarySection.ALL_NOTES,
    val selectedSubjectId: String? = null,
    val notebooks: ImmutableList<Notebook> = persistentListOf(),
    val trashedNotebooks: ImmutableList<Notebook> = persistentListOf(),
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
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val notebookRepository: NotebookRepository,
    private val pdfRepository: PdfRepository,
    private val searchRepository: SearchRepository,
) : ViewModel() {

    private val _selectedSubjectId = MutableStateFlow<String?>(null)
    private val _rawNotebooks = MutableStateFlow<List<Notebook>>(emptyList())
    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            notebookRepository.ensureSeeded()
        }
        viewModelScope.launch {
            notebookRepository.observeSubjects().collectLatest { subjects ->
                _uiState.update { it.copy(subjects = subjects.toImmutableList()) }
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

    var renamingNotebook by remember { mutableStateOf<Notebook?>(null) }
    var movingNotebook by remember { mutableStateOf<Notebook?>(null) }
    var changingCoverNotebook by remember { mutableStateOf<Notebook?>(null) }
    var showCreateNotebookSheet by remember { mutableStateOf(false) }
    var permanentlyDeletingNotebook by remember { mutableStateOf<Notebook?>(null) }
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<Subject?>(null) }
    var pendingExportNotebookId by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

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

    Scaffold(
        containerColor = colors.desk,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            if (state.section != LibrarySection.TRASH) {
                FloatingActionButton(
                    onClick = { showCreateNotebookSheet = true },
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                    shape = RoundedCornerShape(ArchNoteRadius.radiusMd),
                ) {
                    Icon(
                        imageVector = ArchNoteIcons.Add,
                        contentDescription = "New notebook",
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding(),
        ) {
            if (showSidePane) {
                SubjectsPane(
                    subjects = state.subjects,
                    section = state.section,
                    selectedSubjectId = state.selectedSubjectId,
                    trashCount = state.trashedNotebooks.size,
                    onSelectAllNotes = viewModel::selectAllNotes,
                    onSelectFavorites = viewModel::selectFavoritesSection,
                    onSelectTrash = viewModel::selectTrashSection,
                    onSelectSubject = viewModel::selectSubject,
                    onCreateFolderClick = { showCreateFolderDialog = true },
                    onEditFolderClick = { editingFolder = it },
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier
                        .width(280.dp)
                        .fillMaxHeight()
                        .background(colors.surface)
                        .border(width = 1.dp, color = colors.outlineHairline),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = ArchNoteSpacing.space6, vertical = ArchNoteSpacing.space4),
            ) {
                // Global Offline Search Bar (stylus + finger friendly)
                if (state.section != LibrarySection.TRASH) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::updateSearchQuery,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(ArchNoteRadius.radiusMd),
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
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = viewModel::clearSearch) {
                                    Icon(
                                        imageVector = ArchNoteIcons.Close,
                                        contentDescription = "Clear search",
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        },
                    )
                    Spacer(Modifier.height(ArchNoteSpacing.space3))
                }

                // If search query is active, show grouped offline search results
                if (state.searchQuery.isNotBlank() && state.section != LibrarySection.TRASH) {
                    GlobalSearchResultsList(
                        results = state.searchResults,
                        isSearching = state.isSearching,
                        subjectsById = subjectsById,
                        onOpenFolder = { folderId ->
                            viewModel.clearSearch()
                            viewModel.selectSubject(folderId)
                        },
                        onOpenNotebook = onOpenNotebook,
                        onOpenPageHit = { hit ->
                            onOpenNotebookAtPage(hit.notebookId, hit.pageIndex)
                        },
                    )
                } else if (state.section == LibrarySection.TRASH) {
                    TrashSectionContent(
                        trashedNotebooks = state.trashedNotebooks,
                        subjectsById = subjectsById,
                        onRestore = { viewModel.restoreNotebookFromTrash(it.id) },
                        onPermanentDelete = { permanentlyDeletingNotebook = it },
                        onEmptyTrash = { confirmEmptyTrash = true },
                    )
                } else {
                    // Breadcrumb + Actions Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LibraryBreadcrumbHeader(
                            section = state.section,
                            selectedSubjectId = state.selectedSubjectId,
                            subjectsById = subjectsById,
                            onSelectAllNotes = viewModel::selectAllNotes,
                            onSelectSubject = viewModel::selectSubject,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { showCreateNotebookSheet = true },
                                shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
                            ) {
                                Icon(
                                    imageVector = ArchNoteIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("New Notebook", style = ArchNoteTypography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = { pdfImportLauncher.launch(arrayOf("application/pdf")) },
                                shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
                            ) {
                                Icon(
                                    imageVector = ArchNoteIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Import PDF", style = ArchNoteTypography.labelMedium)
                            }
                            if (!showSidePane) {
                                IconButton(onClick = onOpenSettings) {
                                    Icon(
                                        imageVector = ArchNoteIcons.Settings,
                                        contentDescription = "Settings",
                                        tint = colors.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(ArchNoteSpacing.space2))

                    // Quick Filter & Sort Row (Favorites chip + Sort order pills + compact nav)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!showSidePane) {
                            item("compact_trash") {
                                FilterPill(
                                    label = "Trash (${state.trashedNotebooks.size})",
                                    selected = false,
                                    onClick = viewModel::selectTrashSection,
                                )
                            }
                            item("compact_folder") {
                                FilterPill(
                                    label = "+ Folder",
                                    selected = false,
                                    onClick = { showCreateFolderDialog = true },
                                )
                            }
                        }
                        if (state.section != LibrarySection.FAVORITES) {
                            item("fav_chip") {
                                FilterPill(
                                    label = "★ Favorites",
                                    selected = state.favoritesOnlyFilter,
                                    onClick = viewModel::toggleFavoritesChip,
                                )
                            }
                        }
                        items(LibrarySortOrder.entries, key = { it.name }) { order ->
                            FilterPill(
                                label = order.label,
                                selected = state.sortOrder == order,
                                onClick = { viewModel.setSortOrder(order) },
                            )
                        }
                    }

                    Spacer(Modifier.height(ArchNoteSpacing.space4))

                    if (state.notebooks.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (state.favoritesOnlyFilter || state.section == LibrarySection.FAVORITES) {
                                    "No favorite notebooks yet. Tap ★ on any notebook to pin it here."
                                } else {
                                    "No notebooks in this folder yet. Tap + to create a note or import a PDF."
                                },
                                style = ArchNoteTypography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 168.dp),
                            contentPadding = PaddingValues(bottom = 88.dp),
                            horizontalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space6),
                            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space6),
                        ) {
                            items(state.notebooks, key = { it.id }) { nb ->
                                val spineColor = Color(subjectsById[nb.subjectId]?.colorArgb ?: 0xFF33598C.toInt())
                                NotebookCoverCard(
                                    notebook = nb,
                                    spineColor = spineColor,
                                    onClick = { onOpenNotebook(nb.id) },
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

    if (showCreateNotebookSheet) {
        val currentSubject = state.selectedSubjectId?.let { subjectsById[it] }
        CreateNotebookSheet(
            subjects = state.subjects,
            initialSubjectId = state.selectedSubjectId,
            initialTitle = "",
            initialTemplate = currentSubject?.defaultTemplate ?: TemplateType.GRID_5MM,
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
private fun LibraryBreadcrumbHeader(
    section: LibrarySection,
    selectedSubjectId: String?,
    subjectsById: Map<String, Subject>,
    onSelectAllNotes: () -> Unit,
    onSelectSubject: (String?) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    if (section == LibrarySection.FAVORITES) {
        Text("Favorites", style = ArchNoteTypography.titleLarge, color = colors.onSurface)
        return
    }
    if (selectedSubjectId == null) {
        Text("All Notes", style = ArchNoteTypography.titleLarge, color = colors.onSurface)
        return
    }
    // Build ancestor chain: All Notes › Parent › Current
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
            text = "All Notes",
            style = ArchNoteTypography.titleMedium,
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
                style = if (isLast) ArchNoteTypography.titleLarge else ArchNoteTypography.titleMedium,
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
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.primaryContainer else colors.surface)
            .border(1.dp, if (selected) colors.primary else colors.outlineHairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = ArchNoteTypography.labelMedium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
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
        Text("Trash", style = ArchNoteTypography.titleLarge, color = colors.onSurface)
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
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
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
        // Include any orphans whose parent was deleted
        val addedIds = result.map { it.first.id }.toSet()
        for (s in subjects) {
            if (s.id !in addedIds) result.add(s to false)
        }
        result
    }

    Column(
        modifier = modifier.padding(ArchNoteSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space1),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = ArchNoteSpacing.space2),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ArchNote",
                style = ArchNoteTypography.titleLarge,
                color = colors.onSurface,
            )
            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = ArchNoteIcons.Settings,
                    contentDescription = "Settings",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        SubjectRow(
            name = "All Notes",
            dotColor = colors.primary,
            selected = section == LibrarySection.ALL_NOTES,
            onClick = onSelectAllNotes,
        )
        SubjectRow(
            name = "Favorites",
            dotColor = Color(0xFFD4A017),
            selected = section == LibrarySection.FAVORITES,
            onClick = onSelectFavorites,
        )

        Spacer(Modifier.height(ArchNoteSpacing.space2))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "FOLDERS",
                style = ArchNoteTypography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            IconButton(onClick = onCreateFolderClick, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = ArchNoteIcons.Add,
                    contentDescription = "New Folder",
                    tint = colors.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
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

        Spacer(Modifier.height(ArchNoteSpacing.space2))

        SubjectRow(
            name = if (trashCount > 0) "Trash ($trashCount)" else "Trash",
            dotColor = colors.destructive,
            selected = section == LibrarySection.TRASH,
            onClick = onSelectTrash,
        )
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(start = if (indent) 18.dp else 0.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(50))
                .background(dotColor),
        )
        Text(
            text = name,
            style = ArchNoteTypography.bodyMedium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onEditClick != null) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clickable(onClick = onEditClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.MoreHoriz,
                    contentDescription = "Edit folder",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun NotebookCoverCard(
    notebook: Notebook,
    spineColor: Color,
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
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(notebook.updatedAt) {
        SimpleDateFormat("dd MMM", Locale.ENGLISH).format(Date(notebook.updatedAt))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .shadow(5.dp, RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp, topEnd = 12.dp, bottomEnd = 12.dp)),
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
                    .padding(8.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(spineColor)
                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
            )
            // Favorite star toggle at top-right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.24f))
                    .clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (notebook.isFavorite) ArchNoteIcons.StarFilled else ArchNoteIcons.StarOutline,
                    contentDescription = if (notebook.isFavorite) "Remove favorite" else "Favorite",
                    tint = if (notebook.isFavorite) Color(0xFFFFD54F) else Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        // Clean metadata row below cover
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = notebook.title,
                    style = ArchNoteTypography.labelLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$dateStr · ${notebook.defaultPaperSize.shortLabel} · ${notebook.defaultTemplate.displayName}",
                    style = ArchNoteTypography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable { menuExpanded = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ArchNoteIcons.MoreHoriz,
                        contentDescription = "Notebook actions",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Change Cover") },
                        leadingIcon = { Icon(ArchNoteIcons.CoverBook, null, Modifier.size(18.dp)) },
                        onClick = {
                            menuExpanded = false
                            onChangeCoverClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Print") },
                        leadingIcon = { Icon(ArchNoteIcons.Print, null, Modifier.size(18.dp)) },
                        onClick = {
                            menuExpanded = false
                            onPrintClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export PDF") },
                        leadingIcon = { Icon(ArchNoteIcons.Download, null, Modifier.size(18.dp)) },
                        onClick = {
                            menuExpanded = false
                            onExportPdfClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Folder") },
                        leadingIcon = { Icon(ArchNoteIcons.Folder, null, Modifier.size(18.dp)) },
                        onClick = {
                            menuExpanded = false
                            onMoveClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(ArchNoteIcons.BallpointPen, null, Modifier.size(18.dp)) },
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
}
