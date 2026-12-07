package com.archnote.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.archnote.core.common.CrashLogStore
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteToolbarCustomizationDialog
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.ui.motion.ArchMotion
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig
import com.archnote.core.designsystem.ui.motion.tactilePress
import com.archnote.core.domain.BackupRepository
import com.archnote.core.domain.CacheMaintenanceRepository
import com.archnote.core.domain.MathModelManager
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.model.AppSettings
import com.archnote.core.model.AppThemeMode
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.EraserSize
import com.archnote.core.model.Handedness
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.MathAnswerInsertMode
import com.archnote.core.model.MathModelStatus
import com.archnote.core.model.MotionAppearanceMode
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PressureSensitivity
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.TemplateSpacingFamily
import com.archnote.core.model.TemplateType
import com.archnote.core.model.ToolbarCustomization
import com.archnote.core.model.TriangleLabelOutputMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

sealed interface BackupUiState {
    data object Idle : BackupUiState
    data class Working(val message: String) : BackupUiState
    data class ExportSuccess(val fileCount: Int, val totalBytes: Long) : BackupUiState
    data class RestoreSuccess(val fileCount: Int) : BackupUiState
    data class Error(val message: String) : BackupUiState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val mathModelManager: MathModelManager,
    private val backupRepository: BackupRepository,
    private val cacheMaintenanceRepository: CacheMaintenanceRepository,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    val mathModelStatus: StateFlow<MathModelStatus> = mathModelManager.modelStatus

    private val _backupState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupState: StateFlow<BackupUiState> = _backupState.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _isClearingCache = MutableStateFlow(false)
    val isClearingCache: StateFlow<Boolean> = _isClearingCache.asStateFlow()

    private val _cacheStatusMessage = MutableStateFlow<String?>(null)
    val cacheStatusMessage: StateFlow<String?> = _cacheStatusMessage.asStateFlow()

    init {
        viewModelScope.launch {
            mathModelManager.refreshModelStatus()
        }
        refreshCacheSize()
    }

    fun refreshCacheSize() = viewModelScope.launch {
        _cacheSizeBytes.value = cacheMaintenanceRepository.computeCacheSizeBytes()
    }

    fun clearRenderedCaches() = viewModelScope.launch {
        _isClearingCache.value = true
        _cacheStatusMessage.value = null
        val before = _cacheSizeBytes.value
        val after = cacheMaintenanceRepository.clearRenderedCaches()
        _cacheSizeBytes.value = after
        _isClearingCache.value = false
        val freedMb = ((before - after).coerceAtLeast(0L)).toDouble() / (1024.0 * 1024.0)
        _cacheStatusMessage.value = String.format(
            Locale.ROOT,
            "Cleared %.2f MB of temporary PDF & thumbnail cache.",
            freedMb,
        )
    }

    fun setHandedness(handedness: Handedness) = viewModelScope.launch {
        settingsRepository.setHandedness(handedness)
    }

    fun setDockAnchor(anchor: DockAnchor) = viewModelScope.launch {
        settingsRepository.setDockAnchor(anchor)
    }

    fun setPaperFollowsSystemNight(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setPaperFollowsSystemNight(enabled)
    }

    fun setInvertPdfInDarkMode(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setInvertPdfInDarkMode(enabled)
    }

    fun setAppThemeMode(mode: AppThemeMode) = viewModelScope.launch {
        settingsRepository.setAppThemeMode(mode)
    }

    fun setMotionAppearanceMode(mode: MotionAppearanceMode) = viewModelScope.launch {
        settingsRepository.setMotionAppearanceMode(mode)
    }

    fun setEraserSize(size: EraserSize) = viewModelScope.launch {
        settingsRepository.setEraserSize(size)
    }

    fun setScribbleToErase(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setScribbleToErase(enabled)
    }

    fun setHoldToShapeEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setHoldToShapeEnabled(enabled)
    }

    fun setHoldToShapeDelayMs(delayMs: Int) = viewModelScope.launch {
        settingsRepository.setHoldToShapeDelayMs(delayMs.coerceIn(350, 800))
    }

    fun setStylusHoverPreviewEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setStylusHoverPreviewEnabled(enabled)
    }

    fun setPalmCooldownMs(cooldownMs: Int) = viewModelScope.launch {
        settingsRepository.setPalmCooldownMs(cooldownMs)
    }

    fun setMultiFingerTapUndoRedoEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setMultiFingerTapUndoRedoEnabled(enabled)
    }

    fun setTwoFingerPanInEditMode(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setTwoFingerPanInEditMode(enabled)
    }

    fun setAllowTwoFingerPanInWritingLock(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAllowTwoFingerPanInWritingLock(enabled)
    }

    fun setAutoHideTopBarOnStylus(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAutoHideTopBarOnStylus(enabled)
    }

    fun setPressureSensitivity(sensitivity: PressureSensitivity) = viewModelScope.launch {
        settingsRepository.setPressureSensitivity(sensitivity)
    }

    fun setStrokeStabilization(percent: Int) = viewModelScope.launch {
        settingsRepository.setStrokeStabilization(percent.coerceIn(0, 100))
    }

    fun setAutoMathSolverEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAutoMathSolverEnabled(enabled)
    }

    fun setMathAngleMode(mode: MathAngleMode) = viewModelScope.launch {
        settingsRepository.setMathAngleMode(mode)
    }

    fun setMathAnswerInsertMode(mode: MathAnswerInsertMode) = viewModelScope.launch {
        settingsRepository.setMathAnswerInsertMode(mode)
    }

    fun setMathPreferExactOutput(preferExact: Boolean) = viewModelScope.launch {
        settingsRepository.setMathPreferExactOutput(preferExact)
    }

    fun setMathDecimalPlaces(places: Int) = viewModelScope.launch {
        settingsRepository.setMathDecimalPlaces(places.coerceIn(1, 8))
    }

    fun setCalculatorHapticFeedbackEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setCalculatorHapticFeedbackEnabled(enabled)
    }

    fun setTriangleLabelOutputMode(mode: TriangleLabelOutputMode) = viewModelScope.launch {
        settingsRepository.setTriangleLabelOutputMode(mode)
    }

    fun setDefaultPaperSize(size: PaperSize) = viewModelScope.launch {
        settingsRepository.setDefaultPaperSize(size)
    }

    fun setDefaultPaperOrientation(orientation: PaperOrientation) = viewModelScope.launch {
        settingsRepository.setDefaultPaperOrientation(orientation)
    }

    fun setDefaultTemplate(template: TemplateType) = viewModelScope.launch {
        settingsRepository.setDefaultTemplate(template)
    }

    fun setDefaultLineSpacingMm(spacingMm: Float) = viewModelScope.launch {
        settingsRepository.setDefaultLineSpacingMm(spacingMm)
    }

    fun setDefaultGridSpacingMm(spacingMm: Float) = viewModelScope.launch {
        settingsRepository.setDefaultGridSpacingMm(spacingMm)
    }

    fun setDefaultScrollDirection(direction: ScrollingDirection) = viewModelScope.launch {
        settingsRepository.setDefaultScrollDirection(direction)
    }

    fun setDefaultPdfMarginExpansion(mode: PdfMarginExpansionMode) = viewModelScope.launch {
        settingsRepository.setDefaultPdfMarginExpansion(mode)
    }

    fun setAlignObjectsEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAlignObjectsEnabled(enabled)
    }

    fun setToolbarCustomization(customization: ToolbarCustomization) = viewModelScope.launch {
        settingsRepository.setToolbarCustomization(customization.normalize())
    }

    fun resetToolbarCustomization() = viewModelScope.launch {
        settingsRepository.setToolbarCustomization(ToolbarCustomization.default())
    }

    fun downloadMathModel() = viewModelScope.launch {
        mathModelManager.downloadModel()
    }

    fun defaultBackupFileName(): String = backupRepository.defaultBackupFileName()

    fun exportBackup(uriString: String) = viewModelScope.launch {
        _backupState.value = BackupUiState.Working("Preparing backup…")
        val result = backupRepository.exportBackup(uriString) { msg ->
            _backupState.value = BackupUiState.Working(msg)
        }
        _backupState.value = result.fold(
            onSuccess = { manifest ->
                BackupUiState.ExportSuccess(
                    fileCount = manifest.fileCount,
                    totalBytes = manifest.totalBytes,
                )
            },
            onFailure = { err ->
                BackupUiState.Error(err.message ?: "Backup export failed.")
            },
        )
    }

    fun restoreBackup(uriString: String) = viewModelScope.launch {
        _backupState.value = BackupUiState.Working("Validating archive…")
        val result = backupRepository.restoreBackup(uriString) { msg ->
            _backupState.value = BackupUiState.Working(msg)
        }
        _backupState.value = result.fold(
            onSuccess = { manifest ->
                BackupUiState.RestoreSuccess(fileCount = manifest.fileCount)
            },
            onFailure = { err ->
                BackupUiState.Error(err.message ?: "Restore failed. Your existing library is untouched.")
            },
        )
    }

    fun clearBackupStatus() {
        _backupState.value = BackupUiState.Idle
    }
}

/**
 * Tablet-grade 2-Pane Settings screen (248 dp left category rail on wide tablets;
 * clean single-column layout on narrow split-screen widths) with instant Quick Search
 * across all 5 logical categories.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.settings.collectAsStateWithLifecycle()
    val mathModelStatus by viewModel.mathModelStatus.collectAsStateWithLifecycle()
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val isClearingCache by viewModel.isClearingCache.collectAsStateWithLifecycle()
    val cacheStatusMessage by viewModel.cacheStatusMessage.collectAsStateWithLifecycle()
    val colors = LocalArchNoteColors.current
    val context = LocalContext.current

    var selectedCategory by remember { mutableStateOf(SettingsCategory.WRITING_STYLUS) }
    var searchQuery by remember { mutableStateOf("") }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var showToolbarCustomization by remember { mutableStateOf(false) }
    var showCrashLogDialog by remember { mutableStateOf(false) }
    var crashLogCopiedNotice by remember { mutableStateOf(false) }
    var crashLogText by remember { mutableStateOf<String?>(null) }

    val appVersionLabel = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "ArchNote v${info.versionName ?: "1.1.0"}"
        }.getOrDefault("ArchNote v1.1.0")
    }

    LaunchedEffect(Unit) {
        crashLogText = CrashLogStore.readLastCrash(context.filesDir)
        viewModel.refreshCacheSize()
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(uri.toString())
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
        }
    }

    val isSearching = searchQuery.isNotBlank()
    val visibleItems = remember(searchQuery, selectedCategory) {
        if (searchQuery.isNotBlank()) {
            SettingsCatalog.search(searchQuery)
        } else {
            SettingsCatalog.itemsForCategory(selectedCategory)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.desk)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val isTwoPane = maxWidth >= 720.dp

        if (isTwoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Left Category Rail (~248 dp)
                Column(
                    modifier = Modifier
                        .width(248.dp)
                        .fillMaxHeight()
                        .background(colors.surface)
                        .border(width = 1.dp, color = colors.outlineHairline)
                        .padding(ArchNoteSpacing.space4),
                    verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = ArchNoteIcons.Back,
                                contentDescription = "Back",
                                tint = colors.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Text(
                            text = "Settings",
                            style = ArchNoteTypography.titleLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }

                    SettingsSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SettingsCategory.entries.forEach { category ->
                            val selected = !isSearching && category == selectedCategory
                            CategoryRailItem(
                                category = category,
                                selected = selected,
                                onClick = {
                                    searchQuery = ""
                                    selectedCategory = category
                                },
                            )
                        }
                    }

                    Text(
                        text = appVersionLabel,
                        style = ArchNoteTypography.labelSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }

                // Right Detail Pane with smooth category cross-fade & subtle vertical slide
                val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
                val density = LocalDensity.current
                val enterOffsetPx = with(density) { 10.dp.toPx().toInt() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AnimatedContent(
                        targetState = if (isSearching) null else selectedCategory,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(ArchMotion.effectsSmooth(reducedMotion = true)) togetherWith
                                    fadeOut(ArchMotion.effectsSmooth(reducedMotion = true))
                            } else {
                                (fadeIn(ArchMotion.effectsSmooth(reducedMotion = false)) + slideInVertically(
                                    animationSpec = ArchMotion.spatialExpressive(reducedMotion = false),
                                    initialOffsetY = { enterOffsetPx },
                                )) togetherWith fadeOut(ArchMotion.effectsSmooth(reducedMotion = false))
                            }
                        },
                        label = "settingsCategoryPane",
                    ) { activeCategory ->
                    val paneItems = if (activeCategory == null) visibleItems else SettingsCatalog.itemsForCategory(activeCategory)
                    Column(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(ArchNoteSpacing.space6),
                        verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space4),
                    ) {
                        if (activeCategory == null) {
                            Text(
                                text = "Search Results (${paneItems.size})",
                                style = ArchNoteTypography.titleMedium,
                                color = colors.onSurface,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = activeCategory.title,
                                    style = ArchNoteTypography.titleLarge,
                                    color = colors.onSurface,
                                )
                                Text(
                                    text = activeCategory.subtitle,
                                    style = ArchNoteTypography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }

                        SettingsItemsList(
                            items = paneItems,
                            showCategoryBadge = activeCategory == null,
                            state = state,
                            mathModelStatus = mathModelStatus,
                            backupState = backupState,
                            cacheSizeBytes = cacheSizeBytes,
                            isClearingCache = isClearingCache,
                            cacheStatusMessage = cacheStatusMessage,
                            appVersionLabel = appVersionLabel,
                            hasCrashLog = crashLogText != null,
                            crashLogCopiedNotice = crashLogCopiedNotice,
                            viewModel = viewModel,
                            onOpenToolbarCustomization = { showToolbarCustomization = true },
                            onLaunchExportBackup = { exportBackupLauncher.launch(viewModel.defaultBackupFileName()) },
                            onLaunchRestoreBackup = {
                                restoreBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            },
                            onReloadAfterRestore = {
                                val launchIntent = context.packageManager
                                    .getLaunchIntentForPackage(context.packageName)
                                    ?.apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                    }
                                if (launchIntent != null) {
                                    context.startActivity(launchIntent)
                                    Runtime.getRuntime().exit(0)
                                } else {
                                    onBack()
                                }
                            },
                            onViewCrashLog = {
                                crashLogText = CrashLogStore.readLastCrash(context.filesDir)
                                showCrashLogDialog = true
                            },
                            onCopyCrashLog = {
                                val text = CrashLogStore.readLastCrash(context.filesDir)
                                if (text != null) {
                                    copyToClipboard(context, "ArchNote Crash Log", text)
                                    crashLogCopiedNotice = true
                                }
                            },
                        )
                    }
                    }
                }
            }
        } else {
            // Single-column narrow / split-screen layout
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(ArchNoteSpacing.space4),
                verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = ArchNoteIcons.Back,
                            contentDescription = "Back",
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text("Settings", style = ArchNoteTypography.titleLarge, color = colors.onSurface)
                }

                SettingsSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                )

                if (!isSearching) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsCategory.entries.forEach { category ->
                            val selected = category == selectedCategory
                            val chipShape = RoundedCornerShape(ArchNoteRadius.radiusMd)
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(chipShape)
                                    .background(if (selected) colors.primaryContainer else colors.surface)
                                    .border(
                                        1.dp,
                                        if (selected) colors.primary else colors.outlineHairline,
                                        chipShape,
                                    )
                                    .clickable { selectedCategory = category }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = categoryIcon(category),
                                    contentDescription = null,
                                    tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = category.title,
                                    style = ArchNoteTypography.labelMedium,
                                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                SettingsItemsList(
                    items = visibleItems,
                    showCategoryBadge = isSearching,
                    state = state,
                    mathModelStatus = mathModelStatus,
                    backupState = backupState,
                    cacheSizeBytes = cacheSizeBytes,
                    isClearingCache = isClearingCache,
                    cacheStatusMessage = cacheStatusMessage,
                    appVersionLabel = appVersionLabel,
                    hasCrashLog = crashLogText != null,
                    crashLogCopiedNotice = crashLogCopiedNotice,
                    viewModel = viewModel,
                    onOpenToolbarCustomization = { showToolbarCustomization = true },
                    onLaunchExportBackup = { exportBackupLauncher.launch(viewModel.defaultBackupFileName()) },
                    onLaunchRestoreBackup = {
                        restoreBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                    },
                    onReloadAfterRestore = {
                        val launchIntent = context.packageManager
                            .getLaunchIntentForPackage(context.packageName)
                            ?.apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            }
                        if (launchIntent != null) {
                            context.startActivity(launchIntent)
                            Runtime.getRuntime().exit(0)
                        } else {
                            onBack()
                        }
                    },
                    onViewCrashLog = {
                        crashLogText = CrashLogStore.readLastCrash(context.filesDir)
                        showCrashLogDialog = true
                    },
                    onCopyCrashLog = {
                        val text = CrashLogStore.readLastCrash(context.filesDir)
                        if (text != null) {
                            copyToClipboard(context, "ArchNote Crash Log", text)
                            crashLogCopiedNotice = true
                        }
                    },
                )
            }
        }
    }

    if (showToolbarCustomization) {
        ArchNoteToolbarCustomizationDialog(
            customization = state.toolbarCustomization,
            onUpdateCustomization = viewModel::setToolbarCustomization,
            onResetToDefault = viewModel::resetToolbarCustomization,
            onDismiss = { showToolbarCustomization = false },
        )
    }

    val confirmUri = pendingRestoreUri
    if (confirmUri != null) {
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Restore from Backup?") },
            text = {
                Text(
                    "Restoring this .archnote.zip archive will replace your current notebooks, strokes, and local media with the contents of the backup. If the archive is invalid, nothing will be changed.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRestoreUri = null
                        viewModel.restoreBackup(confirmUri.toString())
                    },
                ) {
                    Text("Restore Backup")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showCrashLogDialog) {
        val logBody = crashLogText ?: "No crashes recorded."
        AlertDialog(
            onDismissRequest = { showCrashLogDialog = false },
            title = { Text("Last Crash Log ($appVersionLabel)") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .background(colors.desk)
                        .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    Text(
                        text = logBody,
                        style = ArchNoteTypography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = colors.onSurface,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (crashLogText != null) {
                        TextButton(
                            onClick = {
                                copyToClipboard(context, "ArchNote Crash Log", logBody)
                                crashLogCopiedNotice = true
                            },
                        ) {
                            Text("Copy")
                        }
                        TextButton(
                            onClick = {
                                CrashLogStore.clearLastCrash(context.filesDir)
                                crashLogText = null
                                crashLogCopiedNotice = false
                                showCrashLogDialog = false
                            },
                        ) {
                            Text("Clear")
                        }
                    }
                    TextButton(onClick = { showCrashLogDialog = false }) {
                        Text("Close")
                    }
                }
            },
        )
    }
}

@Composable
private fun SettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = {
            Text(
                text = "Search settings (palm, math, pdf…)",
                style = ArchNoteTypography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = ArchNoteIcons.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = ArchNoteIcons.Close,
                        contentDescription = "Clear search",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        } else {
            null
        },
        shape = RoundedCornerShape(ArchNoteRadius.radiusMd),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CategoryRailItem(
    category: SettingsCategory,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val shape = RoundedCornerShape(ArchNoteRadius.radiusMd)
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else Color.Transparent,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "settingsRailBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "settingsRailBorder",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePress(scale = 0.96f)
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) colors.primary else colors.surfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = categoryIcon(category),
                contentDescription = null,
                tint = if (selected) colors.onPrimary else colors.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = category.title,
                style = ArchNoteTypography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = category.subtitle,
                style = ArchNoteTypography.labelSmall,
                color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun categoryIcon(category: SettingsCategory): ImageVector = when (category) {
    SettingsCategory.WRITING_STYLUS -> ArchNoteIcons.FountainPen
    SettingsCategory.GESTURES_PALM -> ArchNoteIcons.Lock
    SettingsCategory.MATH_ENGINEERING -> ArchNoteIcons.Calculator
    SettingsCategory.PAPER_PDF_APPEARANCE -> ArchNoteIcons.PaperSettings
    SettingsCategory.BACKUP_STORAGE_DIAGNOSTICS -> ArchNoteIcons.Download
}

@Composable
private fun SettingsItemsList(
    items: List<SettingsItemSpec>,
    showCategoryBadge: Boolean,
    state: AppSettings,
    mathModelStatus: MathModelStatus,
    backupState: BackupUiState,
    cacheSizeBytes: Long,
    isClearingCache: Boolean,
    cacheStatusMessage: String?,
    appVersionLabel: String,
    hasCrashLog: Boolean,
    crashLogCopiedNotice: Boolean,
    viewModel: SettingsViewModel,
    onOpenToolbarCustomization: () -> Unit,
    onLaunchExportBackup: () -> Unit,
    onLaunchRestoreBackup: () -> Unit,
    onReloadAfterRestore: () -> Unit,
    onViewCrashLog: () -> Unit,
    onCopyCrashLog: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    if (items.isEmpty()) {
        SettingsCard(title = "No matching settings") {
            Text(
                text = "Try searching for \"palm\", \"shape\", \"math\", \"pdf\", \"theme\", \"lock\", or \"crash\".",
                style = ArchNoteTypography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        return
    }

    items.forEach { spec ->
        val badge = if (showCategoryBadge) spec.category.title else null
        when (spec.id) {
            // ================= 1. WRITING & STYLUS =================
            SettingsItemId.SCRIBBLE_TO_ERASE -> {
                SettingsCard(title = "Scribble-to-Erase", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Scribble-to-Erase",
                        subtitle = "Scribble back and forth over ink or shapes with the pen to erase them completely offline.",
                        checked = state.scribbleToEraseEnabled,
                        onCheckedChange = viewModel::setScribbleToErase,
                    )
                }
            }

            SettingsItemId.HOLD_TO_SHAPE -> {
                SettingsCard(title = "Hold-to-Shape Auto-Snap", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Hold-to-Shape Auto-Snap",
                        subtitle = "Hold stylus still at the end of a stroke to snap lines, arrows, circles, triangles, and rectangles.",
                        checked = state.holdToShapeEnabled,
                        onCheckedChange = viewModel::setHoldToShapeEnabled,
                    )
                    if (state.holdToShapeEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Hold Delay",
                                    style = ArchNoteTypography.bodyLarge,
                                    color = colors.onSurface,
                                )
                                Text(
                                    text = "${state.holdToShapeDelayMs} ms",
                                    style = ArchNoteTypography.titleMedium,
                                    color = colors.primary,
                                )
                            }
                            Slider(
                                value = state.holdToShapeDelayMs.coerceIn(350, 800).toFloat(),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 25f).roundToInt() * 25).coerceIn(350, 800)
                                    viewModel.setHoldToShapeDelayMs(snapped)
                                },
                                valueRange = 350f..800f,
                                steps = 17,
                            )
                            Text(
                                text = "Lower values (350–450 ms) snap rapidly; higher values (600–800 ms) prevent accidental snaps while pausing mid-word.",
                                style = ArchNoteTypography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            SettingsItemId.STYLUS_HOVER_PREVIEW -> {
                SettingsCard(title = "Stylus Hover Preview Cursor", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Stylus Hover Preview Cursor",
                        subtitle = "Display a crisp hover ring scaled to active tip width when hovering the stylus above the page.",
                        checked = state.stylusHoverPreviewEnabled,
                        onCheckedChange = viewModel::setStylusHoverPreviewEnabled,
                    )
                }
            }

            SettingsItemId.PRESSURE_TILT_SENSITIVITY -> {
                SettingsCard(title = "Pressure & Tilt Sensitivity", categoryBadge = badge) {
                    Text(
                        text = "Tune how stylus tip pressure and tilt angle modulate stroke width and graphite shading.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = PressureSensitivity.entries.map { it to it.label },
                        selected = state.pressureSensitivity,
                        onSelect = viewModel::setPressureSensitivity,
                    )
                }
            }

            SettingsItemId.STROKE_STABILIZATION_AND_ERASER -> {
                SettingsCard(title = "Stroke Stabilization & Eraser Size", categoryBadge = badge) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Stroke Stabilization",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "${state.strokeStabilization}%",
                            style = ArchNoteTypography.titleMedium,
                            color = colors.primary,
                        )
                    }
                    Slider(
                        value = state.strokeStabilization.coerceIn(0, 100).toFloat(),
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(0, 100)
                            viewModel.setStrokeStabilization(snapped)
                        },
                        valueRange = 0f..100f,
                        steps = 19,
                    )
                    Text(
                        text = "Default Stroke Eraser Size",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = EraserSize.entries.map {
                            it to "${it.name.lowercase().replaceFirstChar { c -> c.uppercase() }} (${it.label})"
                        },
                        selected = state.eraserSize,
                        onSelect = viewModel::setEraserSize,
                    )
                }
            }

            SettingsItemId.DOCK_POSITION_AND_HANDEDNESS -> {
                SettingsCard(title = "Floating Pen Dock & Handedness", categoryBadge = badge) {
                    Text(
                        text = "Floating Pen Dock Default Position",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            DockAnchor.LEFT to "Left",
                            DockAnchor.RIGHT to "Right",
                            DockAnchor.BOTTOM to "Bottom",
                        ),
                        selected = state.dockAnchor,
                        onSelect = viewModel::setDockAnchor,
                    )
                    Text(
                        text = "Writing Handedness",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            Handedness.RIGHT to "Right-Handed",
                            Handedness.LEFT to "Left-Handed",
                        ),
                        selected = state.handedness,
                        onSelect = viewModel::setHandedness,
                    )
                }
            }

            // ================= 2. GESTURES & PALM REJECTION =================
            SettingsItemId.TWO_FINGER_PAN_EDIT -> {
                SettingsCard(title = "2-Finger Pan & Zoom in Edit Mode", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "2-Finger Pan & Zoom in Edit Mode",
                        subtitle = "Use 2 fingers to glide and zoom while writing so a resting palm or wrist never shifts the page. Read-Only Mode always allows 1-finger scrolling.",
                        checked = state.twoFingerPanInEditMode,
                        onCheckedChange = viewModel::setTwoFingerPanInEditMode,
                    )
                }
            }

            SettingsItemId.PALM_COOLDOWN -> {
                SettingsCard(title = "Post-Stylus Palm Cooldown", categoryBadge = badge) {
                    Text(
                        text = "Blocks accidental wrist/palm touches immediately after lifting the stylus from the screen.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            500 to "500 ms",
                            650 to "650 ms",
                            800 to "800 ms",
                            1200 to "1200 ms",
                        ),
                        selected = state.palmCooldownMs,
                        onSelect = viewModel::setPalmCooldownMs,
                    )
                }
            }

            SettingsItemId.AUTO_HIDE_TOP_BAR -> {
                SettingsCard(title = "Auto-hide Top Bar", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Auto-hide Top Bar while writing with Stylus",
                        subtitle = "Smoothly slides the Top Bar up during stylus strokes only (ignores palm and finger touches). Tap the top grab pill to bring it back.",
                        checked = state.autoHideTopBarOnStylus,
                        onCheckedChange = viewModel::setAutoHideTopBarOnStylus,
                    )
                }
            }

            SettingsItemId.TWO_FINGER_PAN_WRITING_LOCK -> {
                SettingsCard(title = "Writing Lock (🔒) Pan & Zoom", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Allow 2-Finger Pan & Zoom in Writing Lock",
                        subtitle = "Keep OFF for a 100% frozen page in Writing Lock. When ON, permits only palm-rejected 2-finger pinch/pan outside stylus hover and cooldown.",
                        checked = state.allowTwoFingerPanInWritingLock,
                        onCheckedChange = viewModel::setAllowTwoFingerPanInWritingLock,
                    )
                }
            }

            SettingsItemId.MULTI_FINGER_UNDO_REDO -> {
                SettingsCard(title = "Multi-Finger Tap Undo & Redo", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "2-Finger Tap Undo / 3-Finger Tap Redo",
                        subtitle = "Crisp 2-finger tap to Undo and 3-finger tap to Redo, protected by stylus hover and palm contact filtering.",
                        checked = state.multiFingerTapUndoRedoEnabled,
                        onCheckedChange = viewModel::setMultiFingerTapUndoRedoEnabled,
                    )
                }
            }

            SettingsItemId.ALIGN_OBJECTS_AND_TOOLBAR -> {
                SettingsCard(title = "Alignment Guides & Toolbar", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Smart Object Alignment Guides",
                        subtitle = "Snap sticky notes, images, and text boxes cleanly to neighbor edges and centers.",
                        checked = state.alignObjectsEnabled,
                        onCheckedChange = viewModel::setAlignObjectsEnabled,
                    )
                    ActionPillButton(
                        label = "Customize Editor Toolbar",
                        primary = false,
                        onClick = onOpenToolbarCustomization,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // ================= 3. MATH & ENGINEERING =================
            SettingsItemId.AUTO_SOLVE_MATH -> {
                SettingsCard(title = "Auto-Solve Handwritten Math Notes (=)", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Auto-Solve Handwritten Math Notes (=)",
                        subtitle = "Automatically recognize and evaluate handwritten expressions ending with '=' offline.",
                        checked = state.autoMathSolverEnabled,
                        onCheckedChange = viewModel::setAutoMathSolverEnabled,
                    )
                    Text(
                        text = "Handwritten Answer Insertion",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            MathAnswerInsertMode.INSERT_AUTOMATICALLY to "Insert Automatically",
                            MathAnswerInsertMode.SUGGEST_PREVIEW to "Suggest Preview",
                        ),
                        selected = state.mathAnswerInsertMode,
                        onSelect = viewModel::setMathAnswerInsertMode,
                    )
                }
            }

            SettingsItemId.OFFLINE_MATH_MODEL -> {
                SettingsCard(title = "Offline Math & Handwriting Model", categoryBadge = badge) {
                    val isDownloading = mathModelStatus == MathModelStatus.Downloading
                    val isReady = mathModelStatus == MathModelStatus.Ready
                    val badgeText = when (mathModelStatus) {
                        MathModelStatus.Ready -> "Ready"
                        MathModelStatus.Downloading -> "Downloading…"
                        MathModelStatus.NotDownloaded -> "Not Downloaded"
                        is MathModelStatus.Error -> "Error"
                    }
                    val badgeBg = when (mathModelStatus) {
                        MathModelStatus.Ready -> colors.primaryContainer
                        MathModelStatus.Downloading -> colors.surfaceElevated
                        else -> colors.desk
                    }
                    val badgeFg = when (mathModelStatus) {
                        MathModelStatus.Ready -> colors.onPrimaryContainer
                        else -> colors.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Model Status",
                                    style = ArchNoteTypography.bodyLarge,
                                    color = colors.onSurface,
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(badgeBg)
                                        .border(1.dp, colors.outlineHairline, CircleShape)
                                        .padding(horizontal = 10.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = ArchNoteTypography.labelSmall,
                                        color = badgeFg,
                                    )
                                }
                            }
                            if (mathModelStatus is MathModelStatus.Error) {
                                Text(
                                    text = mathModelStatus.message,
                                    style = ArchNoteTypography.bodyMedium,
                                    color = colors.destructive,
                                )
                            } else {
                                Text(
                                    text = "Runs 100% on-device for handwritten math recognition and offline search.",
                                    style = ArchNoteTypography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        ActionPillButton(
                            label = when {
                                isDownloading -> "Downloading…"
                                isReady -> "Redownload"
                                mathModelStatus is MathModelStatus.Error -> "Retry"
                                else -> "Download"
                            },
                            primary = !isReady && !isDownloading,
                            enabled = !isDownloading,
                            onClick = viewModel::downloadMathModel,
                        )
                    }
                }
            }

            SettingsItemId.DEFAULT_ANGLE_UNIT -> {
                SettingsCard(title = "Default Angle Unit", categoryBadge = badge) {
                    Text(
                        text = "Applies to handwritten trig equations and the built-in ClassWiz calculator.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            MathAngleMode.DEG to "DEG (Degrees)",
                            MathAngleMode.RAD to "RAD (Radians)",
                        ),
                        selected = state.mathAngleMode,
                        onSelect = viewModel::setMathAngleMode,
                    )
                }
            }

            SettingsItemId.DECIMAL_PRECISION_OUTPUT -> {
                SettingsCard(title = "Decimal Precision & Output Mode", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Prefer Exact Output (S⇔D)",
                        subtitle = "Show exact reduced fractions (e.g. 3/4) by default in ClassWiz; toggle S⇔D anytime.",
                        checked = state.mathPreferExactOutput,
                        onCheckedChange = viewModel::setMathPreferExactOutput,
                    )
                    Text(
                        text = "Decimal Precision",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            2 to "2 dp",
                            3 to "3 dp",
                            4 to "4 dp",
                            6 to "6 dp",
                        ),
                        selected = state.mathDecimalPlaces,
                        onSelect = viewModel::setMathDecimalPlaces,
                    )
                    Text(
                        text = "Force & Triangle Diagram Labels",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            TriangleLabelOutputMode.ON_TRIANGLE to "On Triangle",
                            TriangleLabelOutputMode.SEPARATE_TEXT to "Separate Text",
                            TriangleLabelOutputMode.BOTH to "Both",
                        ),
                        selected = state.triangleLabelOutputMode,
                        onSelect = viewModel::setTriangleLabelOutputMode,
                    )
                }
            }

            SettingsItemId.CLASSWIZ_HAPTIC -> {
                SettingsCard(title = "ClassWiz Calculator Feedback", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "ClassWiz Calculator Sound / Haptic Feedback",
                        subtitle = "Play crisp tactile key feedback when tapping buttons on the floating ClassWiz keypad.",
                        checked = state.calculatorHapticFeedbackEnabled,
                        onCheckedChange = viewModel::setCalculatorHapticFeedbackEnabled,
                    )
                }
            }

            // ================= 4. PAPER, PDF & APPEARANCE =================
            SettingsItemId.APP_THEME -> {
                SettingsCard(title = "App Theme", categoryBadge = badge) {
                    Text(
                        text = "Controls ArchNote chrome, library, toolbars, and dialogs across the entire app.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = AppThemeMode.entries.map { it to it.displayName },
                        selected = state.appThemeMode,
                        onSelect = viewModel::setAppThemeMode,
                    )
                }
            }

            SettingsItemId.LIQUID_GLASS_MOTION -> {
                SettingsCard(
                    title = "Liquid Glass & Expressive Animations",
                    categoryBadge = badge,
                    trailingBadge = state.motionAppearanceMode.displayName,
                ) {
                    Text(
                        text = "Full enables multi-layered Liquid Glass chrome and 120Hz spring physics across toolbars, dock, ClassWiz, and transitions. Reduced Motion simplifies transitions while keeping ink at zero latency.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = MotionAppearanceMode.entries.map { it to it.displayName },
                        selected = state.motionAppearanceMode,
                        onSelect = viewModel::setMotionAppearanceMode,
                    )
                }
            }

            SettingsItemId.SMART_DARK_PAPER -> {
                SettingsCard(title = "Smart Dark Paper Mode", categoryBadge = badge) {
                    SettingsToggleRow(
                        title = "Smart Dark Paper Mode",
                        subtitle = "Automatically display Smart Dark Paper (#1A1B1E) in night mode with screen-only ink luminance inversion while preserving true ink colors.",
                        checked = state.paperFollowsSystemNight,
                        onCheckedChange = viewModel::setPaperFollowsSystemNight,
                    )
                    SettingsToggleRow(
                        title = "PDF Dark-Mode Inversion",
                        subtitle = "Invert white lecture slides into eye-comfort dark pages when Smart Dark Paper is active.",
                        checked = state.invertPdfInDarkMode,
                        onCheckedChange = viewModel::setInvertPdfInDarkMode,
                    )
                }
            }

            SettingsItemId.DEFAULT_PAPER_SIZE_ORIENTATION -> {
                SettingsCard(title = "Default Paper Size & Orientation", categoryBadge = badge) {
                    Text(
                        text = "Paper Size",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = PaperSize.entries.map { it to it.shortLabel },
                        selected = state.defaultPaperSize,
                        onSelect = viewModel::setDefaultPaperSize,
                    )
                    Text(
                        text = "Orientation",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = PaperOrientation.entries.map { it to it.displayName },
                        selected = state.defaultPaperOrientation,
                        onSelect = viewModel::setDefaultPaperOrientation,
                    )
                }
            }

            SettingsItemId.DEFAULT_TEMPLATE_SPACING -> {
                val spacingFamily = PaperSpacingConfig.familyFor(state.defaultTemplate)
                val previewBadgeText = when (spacingFamily) {
                    TemplateSpacingFamily.NONE -> "Blank"
                    TemplateSpacingFamily.RULED -> String.format(Locale.ROOT, "Ruled · %.1f mm", state.defaultLineSpacingMm)
                    TemplateSpacingFamily.GRID -> String.format(Locale.ROOT, "Grid · %.1f mm", state.defaultGridSpacingMm)
                }
                SettingsCard(
                    title = "Default Page Template & Spacing",
                    categoryBadge = badge,
                    trailingBadge = previewBadgeText,
                ) {
                    val templateChoices = listOf(
                        TemplateType.GRID_5MM to "Grid",
                        TemplateType.LINED_8MM to "Ruled",
                        TemplateType.DOT_5MM to "Dot",
                        TemplateType.BLANK to "Blank",
                        TemplateType.CORNELL to "Cornell",
                    )
                    SegmentedChoiceRow(
                        options = templateChoices,
                        selected = state.defaultTemplate,
                        onSelect = viewModel::setDefaultTemplate,
                    )
                    when (spacingFamily) {
                        TemplateSpacingFamily.RULED -> {
                            Text(
                                text = "Default Line Spacing",
                                style = ArchNoteTypography.bodyLarge,
                                color = colors.onSurface,
                            )
                            SegmentedChoiceRow(
                                options = PaperSpacingConfig.RULED_PRESETS.map { it.spacingMm to "${it.spacingMm.toInt()} mm" },
                                selected = state.defaultLineSpacingMm,
                                onSelect = viewModel::setDefaultLineSpacingMm,
                            )
                        }
                        TemplateSpacingFamily.GRID -> {
                            Text(
                                text = "Default Grid Spacing",
                                style = ArchNoteTypography.bodyLarge,
                                color = colors.onSurface,
                            )
                            SegmentedChoiceRow(
                                options = PaperSpacingConfig.GRID_PRESETS.map { preset ->
                                    val lbl = if (preset.spacingMm % 1f == 0f) "${preset.spacingMm.toInt()} mm" else "${preset.spacingMm} mm"
                                    preset.spacingMm to lbl
                                },
                                selected = state.defaultGridSpacingMm,
                                onSelect = viewModel::setDefaultGridSpacingMm,
                            )
                        }
                        TemplateSpacingFamily.NONE -> {
                            Text(
                                text = "Blank pages have no line or grid spacing.",
                                style = ArchNoteTypography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            SettingsItemId.DEFAULT_SCROLL_DIRECTION -> {
                SettingsCard(title = "Default Scroll Direction", categoryBadge = badge) {
                    Text(
                        text = "Choose how newly created notebooks scroll between pages.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            ScrollingDirection.VERTICAL to "Vertical",
                            ScrollingDirection.HORIZONTAL to "Horizontal",
                        ),
                        selected = state.defaultScrollDirection,
                        onSelect = viewModel::setDefaultScrollDirection,
                    )
                }
            }

            SettingsItemId.DEFAULT_PDF_MARGIN_EXPANSION -> {
                SettingsCard(title = "Default PDF Margin Expansion", categoryBadge = badge) {
                    Text(
                        text = "Pre-selected margin expansion when importing lecture PDFs.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            PdfMarginExpansionMode.ORIGINAL to "Original",
                            PdfMarginExpansionMode.EXPAND_RIGHT_50 to "Right +50%",
                            PdfMarginExpansionMode.EXPAND_BOTTOM_50 to "Bottom +50%",
                        ),
                        selected = state.defaultPdfMarginExpansion,
                        onSelect = viewModel::setDefaultPdfMarginExpansion,
                    )
                }
            }

            // ================= 5. BACKUP, STORAGE & DIAGNOSTICS =================
            SettingsItemId.BACKUP_RESTORE -> {
                SettingsCard(title = "Backup & Restore (.archnote.zip)", categoryBadge = badge) {
                    val isBusy = backupState is BackupUiState.Working
                    val lastBackupText = remember(state.lastBackupAtEpochMs) {
                        if (state.lastBackupAtEpochMs > 0L) {
                            val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault())
                                .withZone(ZoneId.systemDefault())
                            "Last backup: ${fmt.format(Instant.ofEpochMilli(state.lastBackupAtEpochMs))}"
                        } else {
                            "No local backup created yet."
                        }
                    }
                    Text(
                        text = "Export all notebooks, pages, strokes, and local media into a single .archnote.zip archive using Android Storage Access Framework — 100% offline.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = lastBackupText,
                        style = ArchNoteTypography.labelMedium,
                        color = colors.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ActionPillButton(
                            label = "Export Full Backup",
                            primary = true,
                            enabled = !isBusy,
                            onClick = onLaunchExportBackup,
                            modifier = Modifier.weight(1f),
                        )
                        ActionPillButton(
                            label = "Restore from Backup",
                            primary = false,
                            enabled = !isBusy,
                            onClick = onLaunchRestoreBackup,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    when (val bState = backupState) {
                        BackupUiState.Idle -> Unit
                        is BackupUiState.Working -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.primary,
                                )
                                Text(
                                    text = bState.message,
                                    style = ArchNoteTypography.bodyMedium,
                                    color = colors.onSurface,
                                )
                            }
                        }
                        is BackupUiState.ExportSuccess -> {
                            val kb = (bState.totalBytes / 1024L).coerceAtLeast(1L)
                            Text(
                                text = "Backup exported cleanly (${bState.fileCount} files, $kb KB).",
                                style = ArchNoteTypography.bodyMedium,
                                color = colors.primary,
                            )
                        }
                        is BackupUiState.RestoreSuccess -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Backup restored cleanly (${bState.fileCount} files). Reload ArchNote to load your restored library.",
                                    style = ArchNoteTypography.bodyMedium,
                                    color = colors.primary,
                                )
                                ActionPillButton(
                                    label = "Reload ArchNote",
                                    primary = true,
                                    onClick = onReloadAfterRestore,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        is BackupUiState.Error -> {
                            Text(
                                text = bState.message,
                                style = ArchNoteTypography.bodyMedium,
                                color = colors.destructive,
                            )
                        }
                    }
                }
            }

            SettingsItemId.CLEAR_RENDER_CACHE -> {
                val cacheSizeMb = String.format(Locale.ROOT, "%.2f MB", cacheSizeBytes.toDouble() / (1024.0 * 1024.0))
                SettingsCard(
                    title = "Cached PDF & Page Thumbnails",
                    categoryBadge = badge,
                    trailingBadge = cacheSizeMb,
                ) {
                    Text(
                        text = "Safely clears temporary PDF tile renders and thumbnail caches to reclaim storage. Never deletes notebooks, pages, or imported PDFs.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    ActionPillButton(
                        label = if (isClearingCache) "Clearing…" else "Clear Cached PDF & Page Thumbnails",
                        primary = false,
                        enabled = !isClearingCache,
                        onClick = viewModel::clearRenderedCaches,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    cacheStatusMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.primary,
                        )
                    }
                }
            }

            SettingsItemId.VERSION_AND_CRASH_LOG -> {
                SettingsCard(
                    title = "Diagnostics & Version",
                    categoryBadge = badge,
                    trailingBadge = appVersionLabel,
                ) {
                    Text(
                        text = if (hasCrashLog) {
                            "A local crash stack trace was captured in last_crash.txt for offline diagnostics."
                        } else {
                            "No crashes recorded. Local crash diagnostics remain 100% on-device."
                        },
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ActionPillButton(
                            label = if (hasCrashLog) "View Last Crash Log" else "No Crashes Recorded",
                            primary = false,
                            enabled = hasCrashLog,
                            onClick = onViewCrashLog,
                            modifier = Modifier.weight(1f),
                        )
                        if (hasCrashLog) {
                            ActionPillButton(
                                label = if (crashLogCopiedNotice) "Copied" else "Copy Crash Log",
                                primary = true,
                                onClick = onCopyCrashLog,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ArchNoteTypography.bodyLarge,
                color = colors.onSurface,
            )
            Text(
                text = subtitle,
                style = ArchNoteTypography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun ActionPillButton(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(
                when {
                    !enabled -> colors.desk
                    primary -> colors.primaryContainer
                    else -> colors.desk
                },
            )
            .border(
                width = 1.dp,
                color = if (primary && enabled) colors.primary else colors.outlineHairline,
                shape = shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ArchNoteTypography.labelMedium,
            color = when {
                !enabled -> colors.onSurfaceVariant
                primary -> colors.onPrimaryContainer
                else -> colors.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    categoryBadge: String? = null,
    trailingBadge: String? = null,
    content: @Composable () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ArchNoteRadius.radiusMd))
            .background(colors.surface)
            .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusMd))
            .padding(ArchNoteSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (categoryBadge != null) {
                    Text(
                        text = categoryBadge.uppercase(Locale.ROOT),
                        style = ArchNoteTypography.labelSmall,
                        color = colors.primary,
                    )
                }
                Text(
                    text = title,
                    style = ArchNoteTypography.titleMedium,
                    color = colors.onSurface,
                )
            }
            if (trailingBadge != null) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.primaryContainer.copy(alpha = 0.72f))
                        .border(1.dp, colors.primary.copy(alpha = 0.4f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = trailingBadge,
                        style = ArchNoteTypography.labelSmall,
                        color = colors.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        content()
    }
}

@Composable
private fun <T> SegmentedChoiceRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val density = LocalDensity.current
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val trackShape = RoundedCornerShape(ArchNoteRadius.radiusSm + 2.dp)
    val pillShape = RoundedCornerShape(ArchNoteRadius.radiusSm)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(trackShape)
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.outlineHairline, trackShape)
            .padding(3.dp),
    ) {
        val count = options.size.coerceAtLeast(1)
        val segmentWidth = maxWidth / count
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = ArchMotion.spatialSnappy(reducedMotion),
            label = "settingsSegmentOffset",
        )
        val pillBrush = remember(colors.primaryContainer, colors.isDarkChrome) {
            Brush.verticalGradient(
                colors = listOf(
                    colors.primaryContainer,
                    colors.primaryContainer.copy(alpha = if (colors.isDarkChrome) 0.85f else 0.94f),
                ),
            )
        }
        // Gliding Liquid Glass selection pill
        Box(
            modifier = Modifier
                .graphicsLayer {
                    translationX = with(density) { indicatorOffset.toPx() }
                }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(pillShape)
                .background(pillBrush)
                .border(
                    width = 1.dp,
                    color = colors.primary.copy(alpha = 0.65f),
                    shape = pillShape,
                ),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) colors.onPrimaryContainer else colors.onSurface,
                    animationSpec = ArchMotion.effectsSmooth(reducedMotion),
                    label = "settingsSegmentText",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .tactilePress(scale = 0.95f)
                        .clickable { onSelect(value) }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = ArchNoteTypography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = textColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
