package com.archnote.feature.canvas

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import android.os.Build
import android.view.MotionEvent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowWidthSizeClass
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteInkPalette
import com.archnote.core.designsystem.ArchNoteMotion
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.CreateNotebookSheet
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.PdfExportCompletedDialog
import com.archnote.core.designsystem.PdfExportProgressDialog
import com.archnote.core.designsystem.PdfImportConfigDialog
import com.archnote.core.designsystem.ui.motion.ArchMotion
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig
import com.archnote.core.designsystem.ui.motion.tactilePress
import com.archnote.core.ink.CameraState
import com.archnote.core.ink.DrawingSurface
import com.archnote.core.ink.LocalTextureStore
import com.archnote.core.ink.WritingLockPolicy
import com.archnote.core.model.ActiveTool
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.InkLayer
import com.archnote.core.model.MathModelStatus
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.TextBoxDefaults
import com.archnote.core.model.TextBoxFontStyle
import com.archnote.core.model.WorkspaceMode
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * ArchNote Editor Screen implementing strict Wet/Dry isolation (Law P-1),
 * Adaptive Tablet WindowSizeClass placement (§4.3), and all Paper-First Laws (Z-*, R-*, IR-*).
 */
@Composable
fun EditorScreen(
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: EditorViewModel = hiltViewModel(),
) {
    val isSystemDark = isSystemInDarkTheme()
    LaunchedEffect(isSystemDark) {
        viewModel.updateSystemDarkTheme(isSystemDark)
    }

    val context = LocalContext.current
    val xdpi = remember(context) { context.resources.displayMetrics.xdpi.takeIf { it > 0f } ?: 264f }
    val cameraState = remember(viewModel, xdpi) { viewModel.obtainCameraState(pxPerUnit = xdpi / 254f) }

    val chromeScope = rememberCoroutineScope()
    val chromeHolder = remember(chromeScope) { ChromeStateHolder(chromeScope) }
    val chromeBoundsRegistry = remember { ChromeBoundsRegistry() }
    val viewportSizeHolder = remember { ViewportSizeHolder() }
    val activePageTransformProvider = remember(viewModel, cameraState) {
        {
            val pState = viewModel.pageRenderState.value
            val vLayout = pState.verticalStackLayout
            if (pState.scrollingDirection == ScrollingDirection.VERTICAL && vLayout != null && vLayout.pageCount > 0) {
                vLayout.pageViewportTransformForPageId(
                    pageId = pState.pageId,
                    panX = cameraState.panX,
                    panY = cameraState.panY,
                    pxPerUnit = cameraState.pxPerUnit,
                    zoom = cameraState.zoom,
                ) ?: cameraState.currentTransform(pState.pageWidthUnits, pState.pageHeightUnits)
            } else {
                cameraState.currentTransform(pState.pageWidthUnits, pState.pageHeightUnits)
            }
        }
    }
    val getViewportCenterWorld = remember(viewModel, cameraState, viewportSizeHolder) {
        {
            val sz = viewportSizeHolder.size
            val pState = viewModel.pageRenderState.value
            val vLayout = pState.verticalStackLayout
            if (sz.width > 0 && sz.height > 0) {
                if (pState.scrollingDirection == ScrollingDirection.VERTICAL && vLayout != null && vLayout.pageCount > 0) {
                    val hit = vLayout.viewportCenterInPageLocal(
                        viewportWidthPx = sz.width.toFloat(),
                        viewportHeightPx = sz.height.toFloat(),
                        panX = cameraState.panX,
                        panY = cameraState.panY,
                        pxPerUnit = cameraState.pxPerUnit,
                        zoom = cameraState.zoom,
                    )
                    if (hit != null) {
                        if (hit.pageId != pState.pageId) {
                            viewModel.activateVerticalPageForInput(hit.pageIndex)
                        }
                        hit.localWorldPoint
                    } else {
                        Point2D(pState.pageWidthUnits * 0.5f, pState.pageHeightUnits * 0.5f)
                    }
                } else {
                    val raw = cameraState.screenToWorld(sz.width * 0.5f, sz.height * 0.5f)
                    Point2D(
                        x = raw.x.coerceIn(40f, (pState.pageWidthUnits - 40f).coerceAtLeast(40f)),
                        y = raw.y.coerceIn(40f, (pState.pageHeightUnits - 40f).coerceAtLeast(40f)),
                    )
                }
            } else {
                Point2D(pState.pageWidthUnits * 0.5f, pState.pageHeightUnits * 0.5f)
            }
        }
    }
    val getVisiblePageWidthWorld = remember(cameraState, viewportSizeHolder) {
        {
            val sz = viewportSizeHolder.size
            if (sz.width > 0) {
                (sz.width.toFloat() / cameraState.worldToScreenScale.coerceAtLeast(1e-4f)).coerceAtMost(2100f)
            } else {
                1400f
            }
        }
    }

    var pendingCameraTarget by remember { mutableStateOf<com.archnote.core.domain.CameraCaptureTarget?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.importImageFromUri(
                uriString = uri.toString(),
                viewportCenterWorld = getViewportCenterWorld(),
                visiblePageWidthWorld = getVisiblePageWidthWorld(),
            )
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = remember { ExplicitGrantTakePictureContract() },
    ) { success ->
        val target = pendingCameraTarget
        pendingCameraTarget = null
        if (target != null) {
            viewModel.onCameraCaptureResult(
                success = success,
                contentUri = target.contentUri,
                tempFilePath = target.tempFilePath,
                viewportCenterWorld = getViewportCenterWorld(),
                visiblePageWidthWorld = getVisiblePageWidthWorld(),
            )
        }
    }

    val pdfImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.inspectPdfForImport(uri.toString())
        }
    }

    var pendingSelectedExportPageIds by remember { mutableStateOf<List<String>?>(null) }

    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        val selectedIds = pendingSelectedExportPageIds
        pendingSelectedExportPageIds = null
        if (uri != null) {
            if (!selectedIds.isNullOrEmpty()) {
                viewModel.exportSelectedPagesToPdf(selectedIds, uri.toString())
            } else {
                viewModel.exportActiveNotebookToPdf(uri.toString())
            }
        }
    }

    val launchCamera: () -> Unit = {
        chromeScope.launch {
            val target = viewModel.createCameraCaptureTarget()
            pendingCameraTarget = target
            cameraLauncher.launch(Uri.parse(target.contentUri))
        }
    }

    val pasteFromClipboard: () -> Unit = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        var imageUri: Uri? = null
        if (clip != null && clip.itemCount > 0) {
            val desc = clip.description
            val hasImageMime = (0 until desc.mimeTypeCount).any { desc.getMimeType(it).startsWith("image/") }
            val candidateUri = clip.getItemAt(0).uri
            if (candidateUri != null && (hasImageMime || (context.contentResolver.getType(candidateUri)?.startsWith("image/") == true))) {
                imageUri = candidateUri
            }
        }
        if (imageUri != null) {
            viewModel.importImageFromUri(
                uriString = imageUri.toString(),
                viewportCenterWorld = getViewportCenterWorld(),
                visiblePageWidthWorld = getVisiblePageWidthWorld(),
            )
        } else {
            viewModel.showTransientMessage("No image found in clipboard")
        }
    }

    val copySelectionAsPng: () -> Unit = {
        chromeScope.launch {
            val uriString = viewModel.exportSelectionAsPngUri()
            if (uriString != null) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(
                    ClipData.newUri(context.contentResolver, "ArchNote Selection", Uri.parse(uriString)),
                )
                viewModel.markSystemClipWrittenByApp()
                viewModel.showTransientMessage("Copied transparent PNG")
            } else {
                viewModel.showTransientMessage("Could not render PNG")
            }
        }
    }

    val copyTextToSystemClipboard: (String) -> Unit = { text ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("ArchNote Text", text))
        viewModel.markSystemClipWrittenByApp()
        viewModel.showTransientMessage("Copied text")
    }

    val universalPaste: () -> Unit = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        var externalImageUri: Uri? = null
        var externalText: String? = null
        if (clip != null && clip.itemCount > 0) {
            val desc = clip.description
            val clipTs = desc.timestamp
            val isFromOurOwnAction = (viewModel.lastSystemClipWriteMs > 0L) &&
                (clipTs == 0L || clipTs <= viewModel.lastSystemClipWriteMs + 800L)
            val hasImageMime = (0 until desc.mimeTypeCount).any { desc.getMimeType(it).startsWith("image/") }
            val item = clip.getItemAt(0)
            val candidateUri = item.uri
            if (candidateUri != null && (hasImageMime || (context.contentResolver.getType(candidateUri)?.startsWith("image/") == true))) {
                val isOurFileProvider = candidateUri.authority == "${context.packageName}.fileprovider"
                if (!isOurFileProvider || !isFromOurOwnAction) {
                    externalImageUri = candidateUri
                }
            }
            val txt = item.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }
            if (txt != null && !isFromOurOwnAction) {
                externalText = txt
            }
        }
        val centerWorld = getViewportCenterWorld()
        when {
            externalImageUri != null -> {
                viewModel.importImageFromUri(
                    uriString = externalImageUri.toString(),
                    viewportCenterWorld = centerWorld,
                    visiblePageWidthWorld = getVisiblePageWidthWorld(),
                )
            }
            externalText != null -> {
                viewModel.insertPastedTextBox(externalText, centerWorld)
            }
            viewModel.pasteFromInternalClipboard(centerWorld) -> Unit
            else -> {
                val fallbackTxt = clip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(context)
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
                if (fallbackTxt != null) {
                    viewModel.insertPastedTextBox(fallbackTxt, centerWorld)
                } else {
                    viewModel.showTransientMessage("Clipboard is empty")
                }
            }
        }
    }

    val chromeStateForOverlay by viewModel.chromeState.collectAsStateWithLifecycle()
    val pageThumbnails by viewModel.pageThumbnailSnapshots.collectAsStateWithLifecycle()
    val scribbleEraseTick by viewModel.scribbleEraseHapticTick.collectAsStateWithLifecycle()
    val motionConfig = LocalArchMotionConfig.current
    val reducedMotion = motionConfig.isReducedMotion
    val editorView = LocalView.current
    var showPageManagerGrid by remember { mutableStateOf(false) }
    var isClassWizOpen by remember { mutableStateOf(false) }

    // Crisp micro-haptic confirmation tick when Scribble-to-Erase removes strokes
    LaunchedEffect(scribbleEraseTick) {
        if (scribbleEraseTick > 0L && motionConfig.hapticsEnabled) {
            editorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    LaunchedEffect(showPageManagerGrid, chromeStateForOverlay.pages.size) {
        if (showPageManagerGrid) {
            viewModel.preloadPageThumbnails()
        }
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.commitEditingTextBox()
            viewModel.commitEditingStickyNote()
            viewModel.setWritingLockActive(false)
        }
    }
    LaunchedEffect(chromeStateForOverlay.transientMessage) {
        if (chromeStateForOverlay.transientMessage != null) {
            delay(2000L)
            viewModel.clearTransientMessage()
        }
    }

    val pageManagerCanvasScale by animateFloatAsState(
        targetValue = if (showPageManagerGrid && !reducedMotion) 0.94f else 1f,
        animationSpec = ArchMotion.spatialExpressive(reducedMotion),
        label = "pageManagerCanvasScale",
    )

    CompositionLocalProvider(LocalTextureStore provides viewModel.textureStore) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    chromeBoundsRegistry.canvasOriginInRoot = coords.boundsInRoot().topLeft
                }
                .onSizeChanged { viewportSizeHolder.size = it },
        ) {
            // Sibling 1: Dry + Wet Ink Canvas (reads ONLY pageRenderState — never recomposes on chrome changes!)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = pageManagerCanvasScale
                        if (s != 1f) {
                            scaleX = s
                            scaleY = s
                        }
                    },
            ) {
                EditorCanvasLayer(
                    viewModel = viewModel,
                    cameraState = cameraState,
                    chromeHolder = chromeHolder,
                    chromeBoundsRegistry = chromeBoundsRegistry,
                    isClassWizOpenProvider = { isClassWizOpen },
                )
            }

            if (!showPageManagerGrid) {
            // Sibling 1b: Dynamic Non-Overlapping Floating Action Pills anchored neatly above/below selection bounds
            if (!chromeStateForOverlay.isWritingLockActive) {
                SelectedStampActionOverlay(
                    viewModel = viewModel,
                    cameraState = cameraState,
                    chromeBoundsRegistry = chromeBoundsRegistry,
                    viewportSizeHolder = viewportSizeHolder,
                    onCopyPng = copySelectionAsPng,
                )
                SelectedImageActionOverlay(
                    viewModel = viewModel,
                    cameraState = cameraState,
                    chromeBoundsRegistry = chromeBoundsRegistry,
                    viewportSizeHolder = viewportSizeHolder,
                    onCopyPng = copySelectionAsPng,
                )
                SelectedTextBoxActionOverlay(
                    viewModel = viewModel,
                    cameraState = cameraState,
                    chromeBoundsRegistry = chromeBoundsRegistry,
                    viewportSizeHolder = viewportSizeHolder,
                    onCopyText = copyTextToSystemClipboard,
                    onCopyPng = copySelectionAsPng,
                )
                SelectedStickyNoteActionOverlay(
                    viewModel = viewModel,
                    cameraState = cameraState,
                    chromeBoundsRegistry = chromeBoundsRegistry,
                    viewportSizeHolder = viewportSizeHolder,
                )
                SelectedLassoActionOverlay(
                    viewModel = viewModel,
                    cameraState = cameraState,
                    chromeBoundsRegistry = chromeBoundsRegistry,
                    viewportSizeHolder = viewportSizeHolder,
                    onCopyText = copyTextToSystemClipboard,
                    onCopyPng = copySelectionAsPng,
                )
            }

            // Sibling 2: Paper-First Chrome Overlay (reads ONLY chromeState & ChromeStateHolder)
            EditorChromeOverlay(
                viewModel = viewModel,
                cameraState = cameraState,
                viewportSizeHolder = viewportSizeHolder,
                chromeHolder = chromeHolder,
                chromeBoundsRegistry = chromeBoundsRegistry,
                isClassWizOpen = isClassWizOpen,
                onSetClassWizOpen = { open -> isClassWizOpen = open },
                onOpenPageManagerGrid = {
                    viewModel.commitEditingTextBox()
                    viewModel.commitEditingStickyNote()
                    chromeHolder.dismissSurface()
                    showPageManagerGrid = true
                },
                getViewportCenterWorld = getViewportCenterWorld,
                onPickGallery = {
                    chromeHolder.dismissSurface()
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onLaunchCamera = {
                    chromeHolder.dismissSurface()
                    launchCamera()
                },
                onPasteImage = {
                    chromeHolder.dismissSurface()
                    pasteFromClipboard()
                },
                onUniversalPaste = {
                    chromeHolder.dismissSurface()
                    universalPaste()
                },
                onCopyPng = copySelectionAsPng,
                onCopyText = copyTextToSystemClipboard,
                onNavigateBack = {
                    viewModel.commitEditingTextBox()
                    viewModel.commitEditingStickyNote()
                    onNavigateBack()
                },
                onOpenSettings = {
                    viewModel.commitEditingTextBox()
                    viewModel.commitEditingStickyNote()
                    onOpenSettings()
                },
                onImportPdf = {
                    chromeHolder.dismissSurface()
                    pdfImportLauncher.launch(arrayOf("application/pdf"))
                },
                onExportPdf = {
                    chromeHolder.dismissSurface()
                    viewModel.commitEditingTextBox()
                    viewModel.commitEditingStickyNote()
                    pendingSelectedExportPageIds = null
                    val safeName = chromeStateForOverlay.notebookTitle
                        .trim()
                        .ifBlank { "ArchNote" }
                        .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                    pdfExportLauncher.launch("$safeName.pdf")
                },
            )

            // Sibling 2a: Top-most focusable inline bilingual RTL/LTR text editor (with top drag-header strip)
            val editingBox = chromeStateForOverlay.editingTextBox
            val editingSession = chromeStateForOverlay.editingTextSession
            val textFocusRequester = remember(editingSession?.id) { FocusRequester() }
            var keyboardRequestNonce by remember(editingSession?.id) { mutableIntStateOf(0) }
            val keyboardController = LocalSoftwareKeyboardController.current
            val localView = LocalView.current

            if (editingSession != null) {
                ActiveTextBoxEditorOverlay(
                    session = editingSession,
                    paperType = chromeStateForOverlay.effectivePaper,
                    displayInkMapper = viewModel.displayInkMapper,
                    cameraState = cameraState,
                    focusRequester = textFocusRequester,
                    keyboardRequestNonce = keyboardRequestNonce,
                    chromeBoundsRegistry = chromeBoundsRegistry,
                    onFieldValueChange = viewModel::onEditingTextFieldValueChange,
                    onMeasuredHeightUnits = viewModel::updateEditingTextHeight,
                    onDragWorldDelta = viewModel::dragEditingTextBoxBy,
                    pageTransformProvider = activePageTransformProvider,
                    modifier = Modifier.zIndex(18f),
                )
            }

            // Sibling 2a-2: World-locked inline Sticky Note editor (top drag-header strip stays draggable while typing!)
            val editingSticky = chromeStateForOverlay.editingStickyNote
            val stickyFocusRequester = remember(editingSticky?.id) { FocusRequester() }
            if (editingSticky != null) {
                ActiveStickyNoteEditorOverlay(
                    note = editingSticky,
                    paperType = chromeStateForOverlay.effectivePaper,
                    cameraState = cameraState,
                    focusRequester = stickyFocusRequester,
                    chromeBoundsRegistry = chromeBoundsRegistry,
                    onUpdateText = { t -> viewModel.updateEditingStickyNote(text = t) },
                    onUpdateColor = { c -> viewModel.updateEditingStickyNote(color = c) },
                    onDragWorldDelta = viewModel::dragEditingStickyNoteBy,
                    onDelete = { viewModel.deleteStickyNote(editingSticky.id) },
                    onDone = { viewModel.commitEditingStickyNote() },
                    pageTransformProvider = activePageTransformProvider,
                    modifier = Modifier.zIndex(18f),
                )
            }

            // Sibling 2b: Perpendicular zero-overlap Text Formatting Bar
            if (editingBox != null && editingSession != null) {
                val density = LocalDensity.current
                val layoutDirection = LocalLayoutDirection.current
                val safeDrawingInsets = WindowInsets.safeDrawing
                val imeInsets = WindowInsets.ime
                val navInsets = WindowInsets.navigationBars
                val gestureInsets = WindowInsets.mandatorySystemGestures
                val imeBottomPx = imeInsets.getBottom(density)
                val isImeVisible = imeBottomPx > 0
                val safeInsetsPx = SafeInsetsPx(
                    left = safeDrawingInsets.getLeft(density, layoutDirection).toFloat(),
                    top = safeDrawingInsets.getTop(density).toFloat(),
                    right = safeDrawingInsets.getRight(density, layoutDirection).toFloat(),
                    bottom = maxOf(
                        safeDrawingInsets.getBottom(density),
                        navInsets.getBottom(density),
                        gestureInsets.getBottom(density),
                    ).toFloat(),
                    imeBottom = imeBottomPx.toFloat(),
                )
                val origin = chromeBoundsRegistry.canvasOriginInRoot
                val dockRectScreen = chromeBoundsRegistry.dockRectInRoot?.let {
                    ScreenRect(it.left - origin.x, it.top - origin.y, it.right - origin.x, it.bottom - origin.y)
                }
                val topBarRectScreen = chromeBoundsRegistry.topBarRectInRoot?.let {
                    ScreenRect(it.left - origin.x, it.top - origin.y, it.right - origin.x, it.bottom - origin.y)
                }
                val vpSize = viewportSizeHolder.size
                val vpW = if (vpSize.width > 0) vpSize.width.toFloat() else 1200f
                val vpH = if (vpSize.height > 0) vpSize.height.toFloat() else 1800f
                val placement = with(density) {
                    ChromeLayoutPolicy.placeTextFormattingBar(
                        dockAnchor = chromeStateForOverlay.settings.dockAnchor,
                        dockRect = dockRectScreen,
                        topBarRect = topBarRectScreen,
                        viewportWidth = vpW,
                        viewportHeight = vpH,
                        safeInsets = safeInsetsPx,
                        desiredHorizontalWidth = 640.dp.toPx(),
                        desiredHorizontalHeight = 50.dp.toPx(),
                        desiredVerticalWidth = 54.dp.toPx(),
                        desiredVerticalHeight = 560.dp.toPx(),
                        edgeMarginPx = 12.dp.toPx(),
                        clearancePx = 12.dp.toPx(),
                    )
                }
                val slotWidthDp = with(density) { placement.frame.width.toDp() }
                val slotHeightDp = with(density) { placement.frame.height.toDp() }
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                placement.frame.left.roundToInt(),
                                placement.frame.top.roundToInt(),
                            )
                        }
                        .width(slotWidthDp)
                        .height(slotHeightDp),
                    contentAlignment = Alignment.Center,
                ) {
                    TextFormattingBar(
                        box = editingBox,
                        paperType = chromeStateForOverlay.effectivePaper,
                        displayInkMapper = viewModel.displayInkMapper,
                        orientation = placement.orientation,
                        isImeVisible = isImeVisible,
                        onToggleKeyboard = {
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                            if (isImeVisible) {
                                keyboardController?.hide()
                                imm?.hideSoftInputFromWindow(localView.windowToken, 0)
                            } else {
                                textFocusRequester.requestFocus()
                                keyboardRequestNonce++
                                keyboardController?.show()
                                imm?.showSoftInput(localView, InputMethodManager.SHOW_IMPLICIT)
                            }
                        },
                        onStepFontSize = { deltaPt ->
                            val curPt = TextBoxDefaults.unitsToPt(editingBox.fontSizeUnits)
                            viewModel.updateEditingTextStyle(
                                fontSizeUnits = TextBoxDefaults.ptToUnits(curPt + deltaPt),
                            )
                            textFocusRequester.requestFocus()
                        },
                        onCycleFontPreset = {
                            val curPt = TextBoxDefaults.unitsToPt(editingBox.fontSizeUnits)
                            val presets = TextBoxDefaults.PRESET_PT
                            val nextPt = presets.firstOrNull { it > curPt + 0.5f } ?: presets.first()
                            viewModel.updateEditingTextStyle(fontSizeUnits = TextBoxDefaults.ptToUnits(nextPt))
                            textFocusRequester.requestFocus()
                        },
                        onToggleBold = {
                            val curStyle = TextBoxFontStyle.decode(editingBox.fontKey)
                            viewModel.updateEditingTextStyle(bold = !curStyle.bold)
                            textFocusRequester.requestFocus()
                        },
                        onToggleItalic = {
                            val curStyle = TextBoxFontStyle.decode(editingBox.fontKey)
                            viewModel.updateEditingTextStyle(italic = !curStyle.italic)
                            textFocusRequester.requestFocus()
                        },
                        onToggleBullets = {
                            viewModel.updateEditingTextStyle(toggleBullets = true)
                            textFocusRequester.requestFocus()
                        },
                        onSelectAlignment = { align ->
                            viewModel.updateEditingTextStyle(alignment = align)
                            textFocusRequester.requestFocus()
                        },
                        onSelectColor = { argb ->
                            viewModel.updateEditingTextStyle(colorArgb = argb)
                            textFocusRequester.requestFocus()
                        },
                        onDone = { viewModel.commitEditingTextBox() },
                        modifier = Modifier
                            .widthIn(max = slotWidthDp)
                            .heightIn(max = slotHeightDp)
                            .registerChromeBounds(chromeBoundsRegistry, "text_format_bar"),
                    )
                }
            }

            // Sibling 5: Full-screen distraction-free Rect / Freehand Crop Mode
            val croppingImage = chromeStateForOverlay.croppingImage
            if (croppingImage != null) {
                ImageCropOverlay(
                    image = croppingImage,
                    imageBitmapCache = viewModel.imageBitmapCache,
                    onApplyCrop = { newCrop -> viewModel.applyImageCrop(newCrop) },
                    onCancel = { viewModel.cancelCropImage() },
                )
            }
            }

            // Expressive Zoom-Reveal Page Manager Grid (100% full-screen isolation on top zIndex)
            AnimatedVisibility(
                visible = showPageManagerGrid,
                enter = if (reducedMotion) {
                    fadeIn(ArchMotion.effectsSmooth(reducedMotion = true))
                } else {
                    scaleIn(
                        initialScale = 0.94f,
                        animationSpec = ArchMotion.spatialExpressive(reducedMotion = false),
                    ) + fadeIn(animationSpec = ArchMotion.effectsSmooth(reducedMotion = false))
                },
                exit = if (reducedMotion) {
                    fadeOut(ArchMotion.effectsSmooth(reducedMotion = true))
                } else {
                    scaleOut(
                        targetScale = 0.94f,
                        animationSpec = ArchMotion.spatialExpressive(reducedMotion = false),
                    ) + fadeOut(animationSpec = ArchMotion.effectsSmooth(reducedMotion = false))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(100f),
            ) {
                PageManagerGridScreen(
                    notebook = chromeStateForOverlay.activeNotebook,
                    pages = chromeStateForOverlay.pages,
                    activePageIndex = chromeStateForOverlay.pageIndex,
                    effectiveNotebookPaper = chromeStateForOverlay.effectivePaper,
                    pageSnapshots = pageThumbnails,
                    textureStore = viewModel.textureStore,
                    imageBitmapCache = viewModel.imageBitmapCache,
                    pdfPageRenderer = viewModel.pdfPageRenderer,
                    resolvePdfPath = viewModel::resolvePdfPath,
                    onDismiss = { showPageManagerGrid = false },
                    onJumpToPage = { idx -> viewModel.goToPage(idx) },
                    onBulkAddPages = { req -> viewModel.bulkAddPages(req) },
                    onMovePage = { from, to -> viewModel.movePage(from, to) },
                    onToggleBookmark = { pageId -> viewModel.togglePageBookmarkById(pageId) },
                    onDuplicatePages = { ids -> viewModel.duplicatePagesByIds(ids) },
                    onRotatePages = { ids, deg -> viewModel.rotatePagesByIds(ids, deg) },
                    onPrintPages = { ids -> viewModel.printNotebook(context, pageIds = ids) },
                    onExportSelectedPdf = { ids ->
                        chromeHolder.dismissSurface()
                        viewModel.commitEditingTextBox()
                        viewModel.commitEditingStickyNote()
                        pendingSelectedExportPageIds = ids
                        val safeName = chromeStateForOverlay.notebookTitle
                            .trim()
                            .ifBlank { "ArchNote" }
                            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                        pdfExportLauncher.launch("${safeName}_selected.pdf")
                    },
                    onDeletePages = { ids -> viewModel.deletePagesByIds(ids) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
    val allSubjectsForDialogs by viewModel.allSubjects.collectAsStateWithLifecycle()
    chromeStateForOverlay.pdfImportPreview?.let { preview ->
        PdfImportConfigDialog(
            preview = preview,
            subjects = allSubjectsForDialogs,
            initialSubjectId = null,
            isImporting = chromeStateForOverlay.isImportingPdf,
            importStatusText = chromeStateForOverlay.pdfImportStatusText,
            onDismiss = viewModel::dismissPdfImportDialog,
            onConfirmImport = viewModel::confirmPdfImport,
            initialMarginMode = chromeStateForOverlay.settings.defaultPdfMarginExpansion,
        )
    }
    chromeStateForOverlay.pdfExportProgress?.let { progress ->
        PdfExportProgressDialog(progress = progress)
    }
    chromeStateForOverlay.completedPdfExportUri?.let { uriStr ->
        PdfExportCompletedDialog(
            exportedUriString = uriStr,
            context = context,
            onDismiss = viewModel::dismissPdfExportCompleted,
        )
    }
}

@Composable
private fun EditorCanvasLayer(
    viewModel: EditorViewModel,
    cameraState: CameraState,
    chromeHolder: ChromeStateHolder,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    isClassWizOpenProvider: () -> Boolean,
) {
    val pageState by viewModel.pageRenderState.collectAsStateWithLifecycle()
    val chromeState by viewModel.chromeState.collectAsStateWithLifecycle()
    val wetBrush by viewModel.currentWetBrush.collectAsStateWithLifecycle()
    val trueColorArgb = chromeState.activePenSlot?.colorArgb ?: ArchNoteInkPalette.INK_BLACK
    val activeStrokeColor = Color(
        viewModel.displayInkMapper.mapColor(trueColorArgb, pageState.effectivePaper, InkLayer.INK),
    )
    val activeLineStyle = chromeState.activePenSlot?.effectiveLineStyle() ?: com.archnote.core.model.LineStyle.SOLID
    val activeStrokeWidthUnits = chromeState.activePenSlot?.sizeUnits ?: 3.5f

    DrawingSurface(
        pageId = pageState.pageId,
        strokesRevision = pageState.strokesRevision,
        strokes = pageState.strokes,
        shapeFills = pageState.shapeFills,
        images = pageState.images,
        textBoxes = pageState.textBoxes,
        stickyNotes = pageState.stickyNotes,
        mathFormulaCards = pageState.mathFormulaCards,
        alignmentGuidesWorld = pageState.alignmentGuidesWorld,
        editingTextBoxId = pageState.editingTextBoxId,
        editingStickyNoteId = pageState.editingStickyNoteId,
        imageBitmapCache = viewModel.imageBitmapCache,
        selectedStrokeIds = pageState.selectedStrokeIds,
        selectionBoundsWorld = pageState.selectionBoundsWorld,
        lassoDragOffsetWorld = pageState.lassoDragOffsetWorld,
        activeLassoPolygonWorld = pageState.activeLassoPolygonWorld,
        shapeHandlesWorld = pageState.shapeHandlesWorld,
        handleItemsWorld = pageState.handleItemsWorld,
        stampLabels = pageState.stampLabels,
        isSingleStampSelected = pageState.isSingleStampSelected,
        isSingleImageSelected = pageState.isSingleImageSelected,
        isSingleTextBoxSelected = pageState.isSingleTextBoxSelected,
        isSingleStickyNoteSelected = pageState.isSingleStickyNoteSelected,
        rotationHandleWorld = pageState.rotationHandleWorld,
        transformBadgeText = pageState.transformBadgeText,
        mathAnswerAnimation = pageState.mathAnswerAnimation,
        mathAnswerPreview = pageState.mathAnswerPreview,
        onAcceptMathPreview = viewModel::acceptMathPreview,
        rulerState = viewModel.rulerState,
        activeStrokeColor = activeStrokeColor,
        activeLineStyle = activeLineStyle,
        activeStrokeWidthUnits = activeStrokeWidthUnits,
        paperType = pageState.effectivePaper,
        templateType = pageState.template,
        templateSpacingMm = pageState.templateSpacingMm,
        pageWidthUnits = pageState.pageWidthUnits,
        pageHeightUnits = pageState.pageHeightUnits,
        pageRotationDegrees = pageState.pageRotationDegrees,
        pdfAbsolutePath = pageState.pdfAbsolutePath,
        pdfPageIndex = pageState.pdfPageIndex,
        pdfSlideWidthUnits = pageState.pdfSlideWidthUnits,
        pdfSlideHeightUnits = pageState.pdfSlideHeightUnits,
        pdfPageRenderer = viewModel.pdfPageRenderer,
        cameraState = cameraState,
        textureStore = viewModel.textureStore,
        currentWetBrush = wetBrush,
        isStylusInkingTool = !chromeState.isReadOnlyMode && chromeState.isStylusInkingTool,
        isHighlighterTool = !chromeState.isReadOnlyMode && chromeState.isHighlighterTool,
        isEraserTool = !chromeState.isReadOnlyMode && chromeState.isEraserTool,
        isLassoTool = !chromeState.isReadOnlyMode && chromeState.isLassoTool,
        isTextTool = !chromeState.isReadOnlyMode && chromeState.isTextTool,
        isLaserTool = !chromeState.isReadOnlyMode && chromeState.isLaserTool,
        laserPointerMode = chromeState.laserPointerMode,
        isShapesTool = !chromeState.isReadOnlyMode && chromeState.isShapesTool,
        shapeToolKind = chromeState.shapeToolKind,
        shapeFillEnabled = chromeState.shapeFillEnabled,
        snapToShapesEnabled = chromeState.snapToShapesEnabled,
        holdToSnapEnabled = chromeState.settings.holdToShapeEnabled,
        existingShapesForSnap = pageState.existingShapesForSnap,
        scrollingDirection = pageState.scrollingDirection,
        verticalStackLayout = pageState.verticalStackLayout,
        verticalPageSnapshots = pageState.verticalPageSnapshots,
        onVerticalViewportChanged = viewModel::onVerticalVisiblePagesChanged,
        onActivateVerticalPage = viewModel::activateVerticalPageForInput,
        eraserRadiusUnits = chromeState.eraserSize.radiusUnits,
        onStrokesFinished = viewModel::onStrokesFinished,
        onStrokesFinishedForPage = viewModel::onStrokesFinishedForPage,
        onShapeSnapped = viewModel::onShapeSnapped,
        onTextToolTap = viewModel::onTextToolTapWorld,
        onRulerManipulateStart = {
            chromeHolder.onChromeInteraction()
            if (chromeHolder.activeSurface != TransientSurface.SelectionBar) {
                chromeHolder.dismissSurface()
            }
        },
        onRulerUpdate = viewModel::updateRuler,
        onRulerStrokeFinished = viewModel::onRulerStrokeFinished,
        onInkOrEraseDown = {
            if (viewModel.clearSelectionIfActive()) {
                chromeHolder.syncSelectionState(hasSelection = false)
            }
        },
        onStylusDown = {
            viewModel.onCanvasStylusDown()
            val liveChrome = viewModel.chromeState.value
            if (liveChrome.editingTextBox != null && !liveChrome.isTextTool) {
                viewModel.commitEditingTextBox()
            }
            if (liveChrome.editingStickyNote != null) {
                viewModel.commitEditingStickyNote()
            }
            chromeHolder.onStylusDownOnCanvas(
                mode = liveChrome.workspaceMode,
                hasActiveSelection = liveChrome.hasSelection,
                isImeVisible = liveChrome.editingTextBox != null || liveChrome.editingStickyNote != null,
            )
        },
        onStylusWritingStart = {
            val liveChrome = viewModel.chromeState.value
            chromeHolder.onCanvasPointerForTopChromeAutoHide(
                pointerType = PointerType.Stylus,
                isWritingToolActive = liveChrome.isStylusInkingTool || liveChrome.isShapesTool,
                autoHideEnabled = liveChrome.settings.autoHideTopBarOnStylus,
                isClassWizOpen = isClassWizOpenProvider(),
                isSearchOpen = liveChrome.isDocumentSearchVisible,
                isEditingTextOrNote = liveChrome.editingTextBox != null || liveChrome.editingStickyNote != null,
            )
        },
        isPointInChromeOverlay = chromeBoundsRegistry::containsCanvasPoint,
        getExclusionRectsInCanvas = {
            chromeBoundsRegistry.exclusionRectsInCanvas(excludeKeys = setOf("active_text_editor", "active_sticky_editor"))
        },
        onExternalMoveHandleDown = viewModel::onExternalMoveHandleDown,
        onExternalMoveHandleMove = viewModel::onExternalMoveHandleMove,
        onExternalMoveHandleUp = viewModel::onExternalMoveHandleUp,
        onSelectStickyNoteForHeaderDrag = viewModel::selectStickyNoteById,
        onDoubleTapSelectedBody = viewModel::startEditingSelectedBody,
        onExternalRotateHandleDown = viewModel::onExternalRotateHandleDown,
        onExternalRotateHandleMove = viewModel::onExternalRotateHandleMove,
        onExternalRotateHandleUp = viewModel::onExternalRotateHandleUp,
        onParametricHandleDown = viewModel::onParametricHandleDown,
        onParametricHandleMove = viewModel::onParametricHandleMove,
        onParametricHandleUp = viewModel::onParametricHandleUp,
        onDimensionLabelTapped = viewModel::openDimensionLabelEditor,
        onEraseStart = viewModel::onEraseStart,
        onEraseMove = viewModel::onEraseMove,
        onEraseEnd = viewModel::onEraseEnd,
        onLassoDown = viewModel::onLassoDown,
        onLassoMove = viewModel::onLassoMove,
        onLassoUp = viewModel::onLassoUp,
        onSingleFingerTap = {
            chromeHolder.onSingleFingerTapOnCanvas(
                hasActiveSelection = chromeState.hasSelection,
                onClearSelection = viewModel::clearSelection,
            )
        },
        onSingleFingerTapAt = { worldPt ->
            viewModel.onSingleFingerTapOnCanvasWorld(
                worldPoint = worldPt,
                hasActiveSurface = chromeHolder.activeSurface != null &&
                    chromeHolder.activeSurface != TransientSurface.SelectionBar,
            )
        },
        onTwoFingerTapUndo = viewModel::undo,
        onThreeFingerTapRedo = viewModel::redo,
        isMultiFingerTapUndoRedoEnabled = chromeState.settings.multiFingerTapUndoRedoEnabled,
        allowPullToAddPage = !chromeState.isPdfNotebook,
        isReadOnlyMode = chromeState.isReadOnlyMode,
        twoFingerPanInEditMode = chromeState.settings.twoFingerPanInEditMode,
        isWritingLockActive = chromeState.isWritingLockActive,
        allowTwoFingerPanInWritingLock = chromeState.settings.allowTwoFingerPanInWritingLock,
        reducedMotion = LocalArchMotionConfig.current.isReducedMotion,
        holdToShapeDelayMs = chromeState.settings.holdToShapeDelayMs,
        palmCooldownMs = chromeState.settings.palmCooldownMs,
        stylusHoverPreviewEnabled = chromeState.settings.stylusHoverPreviewEnabled,
        invertPdfInDarkMode = chromeState.settings.invertPdfInDarkMode,
        pageIndex = chromeState.pageIndex,
        pageCount = chromeState.pageCount,
        onSwipePreviousPage = { viewModel.goToPage(viewModel.chromeState.value.pageIndex - 1) },
        onSwipeNextPage = { viewModel.goToPage(viewModel.chromeState.value.pageIndex + 1) },
        onSwipeAddNewPage = { viewModel.addNewPage() },
    )
}

@Composable
private fun Modifier.anchorNearSelectionBounds(
    pillKey: String,
    bounds: Rect2D,
    dragOffsetWorld: Point2D,
    cameraState: CameraState,
    pageState: PageRenderState,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    viewportSizeHolder: ViewportSizeHolder,
    pillSize: IntSize,
): Modifier {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val safeDrawingInsets = WindowInsets.safeDrawing
    val imeInsets = WindowInsets.ime
    val navInsets = WindowInsets.navigationBars
    val gestureInsets = WindowInsets.mandatorySystemGestures
    val safeInsetsPx = SafeInsetsPx(
        left = safeDrawingInsets.getLeft(density, layoutDirection).toFloat(),
        top = safeDrawingInsets.getTop(density).toFloat(),
        right = safeDrawingInsets.getRight(density, layoutDirection).toFloat(),
        bottom = maxOf(
            safeDrawingInsets.getBottom(density),
            navInsets.getBottom(density),
            gestureInsets.getBottom(density),
        ).toFloat(),
        imeBottom = imeInsets.getBottom(density).toFloat(),
    )
    return this.offset {
        val vp = viewportSizeHolder.size
        val moved = bounds.translated(dragOffsetWorld.x, dragOffsetWorld.y)
        val vLayout = pageState.verticalStackLayout
        val tx = if (pageState.scrollingDirection == ScrollingDirection.VERTICAL && vLayout != null && vLayout.pageCount > 0) {
            vLayout.pageViewportTransformForPageId(
                pageId = pageState.pageId,
                panX = cameraState.panX,
                panY = cameraState.panY,
                pxPerUnit = cameraState.pxPerUnit,
                zoom = cameraState.zoom,
            ) ?: cameraState.currentTransform(pageState.pageWidthUnits, pageState.pageHeightUnits)
        } else {
            cameraState.currentTransform(pageState.pageWidthUnits, pageState.pageHeightUnits)
        }
        val tl = tx.worldToScreenOffset(moved.left, moved.top)
        val br = tx.worldToScreenOffset(moved.right, moved.bottom)
        val exclusions = chromeBoundsRegistry.exclusionRectsInCanvas(
            excludeKeys = setOf(pillKey, "active_text_editor", "active_sticky_editor"),
        ).map { ScreenRect(it.left, it.top, it.right, it.bottom) }
        val topChromeBottomPx = chromeBoundsRegistry.topBarRectInRoot?.let { r ->
            (r.bottom - chromeBoundsRegistry.canvasOriginInRoot.y).coerceAtLeast(0f)
        } ?: 0f

        val placed = with(density) {
            ChromeLayoutPolicy.placeSelectionActionPill(
                selectionRect = ScreenRect(tl.x, tl.y, br.x, br.y),
                pillWidth = pillSize.width.toFloat().coerceAtLeast(1f),
                pillHeight = pillSize.height.toFloat().coerceAtLeast(1f),
                viewportWidth = vp.width.toFloat().coerceAtLeast(120f),
                viewportHeight = vp.height.toFloat().coerceAtLeast(120f),
                safeInsets = safeInsetsPx,
                exclusionRects = exclusions,
                gapPx = 18.dp.toPx(),
                topHandleClearancePx = 58.dp.toPx(),
                edgeMarginPx = 12.dp.toPx(),
                clearancePx = 10.dp.toPx(),
                topChromeBottomPx = topChromeBottomPx,
                topClearancePx = 8.dp.toPx(),
            )
        }
        IntOffset(placed.left.roundToInt(), placed.top.roundToInt())
    }
}

@Composable
private fun SelectedStampActionOverlay(
    viewModel: EditorViewModel,
    cameraState: CameraState,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    viewportSizeHolder: ViewportSizeHolder,
    onCopyPng: () -> Unit,
) {
    val chromeState by viewModel.chromeState.collectAsStateWithLifecycle()
    val pageState by viewModel.pageRenderState.collectAsStateWithLifecycle()
    val stampInfo = chromeState.selectedStampInfo
    val bounds = pageState.selectionBoundsWorld

    if (stampInfo != null && bounds != null) {
        var pillSize by remember { mutableStateOf(IntSize.Zero) }
        Box(modifier = Modifier.fillMaxSize().zIndex(14f)) {
            StampFloatingActionPill(
                stampInfo = stampInfo,
                onRotate90 = { viewModel.rotateSelectedStampBy(90f) },
                onFlip = { viewModel.flipSelectedStamp() },
                onToggleTicks = { viewModel.toggleSelectedAxesTicks() },
                onEditLabel = { viewModel.openDimensionLabelEditor(stampInfo.stampId) },
                onCopy = { viewModel.copySelectionToInternalClipboard() },
                onCopyPng = onCopyPng,
                onDuplicate = { viewModel.duplicateSelectedStamp() },
                onDelete = { viewModel.deleteSelection() },
                onDone = { viewModel.clearSelection() },
                modifier = Modifier
                    .onSizeChanged { pillSize = it }
                    .anchorNearSelectionBounds(
                        pillKey = "stamp_action_pill",
                        bounds = bounds,
                        dragOffsetWorld = pageState.lassoDragOffsetWorld,
                        cameraState = cameraState,
                        pageState = pageState,
                        chromeBoundsRegistry = chromeBoundsRegistry,
                        viewportSizeHolder = viewportSizeHolder,
                        pillSize = pillSize,
                    )
                    .registerChromeBounds(chromeBoundsRegistry, "stamp_action_pill"),
            )
        }
    }

    if (chromeState.isEditingDimensionLabel && stampInfo != null) {
        DimensionLabelDialog(
            initialLabel = stampInfo.labelText,
            onConfirm = { label -> viewModel.setSelectedStampLabel(label) },
            onDismiss = { viewModel.dismissDimensionLabelEditor() },
        )
    }
}

@Composable
private fun SelectedImageActionOverlay(
    viewModel: EditorViewModel,
    cameraState: CameraState,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    viewportSizeHolder: ViewportSizeHolder,
    onCopyPng: () -> Unit,
) {
    val chromeState by viewModel.chromeState.collectAsStateWithLifecycle()
    val pageState by viewModel.pageRenderState.collectAsStateWithLifecycle()
    val imageInfo = chromeState.selectedImageInfo
    val bounds = pageState.selectionBoundsWorld

    if (imageInfo != null && bounds != null && chromeState.croppingImage == null) {
        var pillSize by remember { mutableStateOf(IntSize.Zero) }
        Box(modifier = Modifier.fillMaxSize().zIndex(14f)) {
            ImageFloatingActionPill(
                imageInfo = imageInfo,
                onCrop = { viewModel.startCropSelectedImage() },
                onCopy = { viewModel.copySelectionToInternalClipboard() },
                onDuplicate = { viewModel.duplicateSelectedImage() },
                onCopyPng = onCopyPng,
                onToggleLayer = {
                    if (imageInfo.isAtBack) {
                        viewModel.bringSelectedImageToFront()
                    } else {
                        viewModel.sendSelectedImageToBack()
                    }
                },
                onDelete = { viewModel.deleteSelection() },
                onDone = { viewModel.clearSelection() },
                modifier = Modifier
                    .onSizeChanged { pillSize = it }
                    .anchorNearSelectionBounds(
                        pillKey = "image_action_pill",
                        bounds = bounds,
                        dragOffsetWorld = pageState.lassoDragOffsetWorld,
                        cameraState = cameraState,
                        pageState = pageState,
                        chromeBoundsRegistry = chromeBoundsRegistry,
                        viewportSizeHolder = viewportSizeHolder,
                        pillSize = pillSize,
                    )
                    .registerChromeBounds(chromeBoundsRegistry, "image_action_pill"),
            )
        }
    }
}

@Composable
private fun SelectedTextBoxActionOverlay(
    viewModel: EditorViewModel,
    cameraState: CameraState,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    viewportSizeHolder: ViewportSizeHolder,
    onCopyText: (String) -> Unit,
    onCopyPng: () -> Unit,
) {
    val chromeState by viewModel.chromeState.collectAsStateWithLifecycle()
    val pageState by viewModel.pageRenderState.collectAsStateWithLifecycle()
    val tbInfo = chromeState.selectedTextBoxInfo
    val bounds = pageState.selectionBoundsWorld

    if (tbInfo != null && bounds != null && chromeState.editingTextBox == null) {
        var pillSize by remember { mutableStateOf(IntSize.Zero) }
        Box(modifier = Modifier.fillMaxSize().zIndex(14f)) {
            TextBoxFloatingActionPill(
                onEdit = { viewModel.startEditingTextBox(tbInfo.textBoxId) },
                onCopy = { viewModel.copySelectionToInternalClipboard() },
                onCopyText = { onCopyText(tbInfo.text) },
                onCut = { viewModel.cutSelection() },
                onDuplicate = { viewModel.duplicateSelection() },
                onCopyPng = onCopyPng,
                onDelete = { viewModel.deleteSelection() },
                onDone = { viewModel.clearSelection() },
                modifier = Modifier
                    .onSizeChanged { pillSize = it }
                    .anchorNearSelectionBounds(
                        pillKey = "textbox_action_pill",
                        bounds = bounds,
                        dragOffsetWorld = pageState.lassoDragOffsetWorld,
                        cameraState = cameraState,
                        pageState = pageState,
                        chromeBoundsRegistry = chromeBoundsRegistry,
                        viewportSizeHolder = viewportSizeHolder,
                        pillSize = pillSize,
                    )
                    .registerChromeBounds(chromeBoundsRegistry, "textbox_action_pill"),
            )
        }
    }
}

@Composable
private fun SelectedStickyNoteActionOverlay(
    viewModel: EditorViewModel,
    cameraState: CameraState,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    viewportSizeHolder: ViewportSizeHolder,
) {
    val chromeState by viewModel.chromeState.collectAsStateWithLifecycle()
    val pageState by viewModel.pageRenderState.collectAsStateWithLifecycle()
    val stickyInfo = chromeState.selectedStickyNoteInfo
    val bounds = pageState.selectionBoundsWorld

    if (stickyInfo != null && bounds != null && chromeState.editingStickyNote == null) {
        var pillSize by remember { mutableStateOf(IntSize.Zero) }
        Box(modifier = Modifier.fillMaxSize().zIndex(14f)) {
            StickyNoteFloatingActionPill(
                color = stickyInfo.color,
                paperType = chromeState.effectivePaper,
                onEdit = { viewModel.startEditingStickyNote(stickyInfo.noteId) },
                onSelectColor = { c -> viewModel.updateSelectedStickyNoteColor(c) },
                onDuplicate = { viewModel.duplicateSelectedStickyNote() },
                onDelete = { viewModel.deleteSelection() },
                onDone = { viewModel.clearSelection() },
                modifier = Modifier
                    .onSizeChanged { pillSize = it }
                    .anchorNearSelectionBounds(
                        pillKey = "sticky_action_pill",
                        bounds = bounds,
                        dragOffsetWorld = pageState.lassoDragOffsetWorld,
                        cameraState = cameraState,
                        pageState = pageState,
                        chromeBoundsRegistry = chromeBoundsRegistry,
                        viewportSizeHolder = viewportSizeHolder,
                        pillSize = pillSize,
                    )
                    .registerChromeBounds(chromeBoundsRegistry, "sticky_action_pill"),
            )
        }
    }
}

@Composable
private fun SelectedLassoActionOverlay(
    viewModel: EditorViewModel,
    cameraState: CameraState,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    viewportSizeHolder: ViewportSizeHolder,
    onCopyText: (String) -> Unit,
    onCopyPng: () -> Unit,
) {
    val chromeState by viewModel.chromeState.collectAsStateWithLifecycle()
    val pageState by viewModel.pageRenderState.collectAsStateWithLifecycle()
    val bounds = pageState.selectionBoundsWorld
    val isSingleSpecialized = chromeState.selectedStampInfo != null ||
        chromeState.selectedImageInfo != null ||
        chromeState.selectedTextBoxInfo != null ||
        chromeState.selectedStickyNoteInfo != null

    if (chromeState.hasSelection &&
        bounds != null &&
        !isSingleSpecialized &&
        chromeState.editingTextBox == null &&
        chromeState.editingStickyNote == null
    ) {
        val summary = chromeState.selectionSummary
        var pillSize by remember { mutableStateOf(IntSize.Zero) }
        Box(modifier = Modifier.fillMaxSize().zIndex(14f)) {
            SelectionContextBar(
                hasColorableObjects = summary?.hasColorableObjects ?: true,
                singleTextBoxText = summary?.singleTextBoxText,
                showCalculateAction = chromeState.workspaceMode == WorkspaceMode.ENGINEERING &&
                    (summary?.hasInkStrokes == true),
                onCalculate = { viewModel.calculateSelectedStrokes() },
                onCopy = { viewModel.copySelectionToInternalClipboard() },
                onCut = { viewModel.cutSelection() },
                onDuplicate = { viewModel.duplicateSelection() },
                onCopyPng = onCopyPng,
                onCopyText = { summary?.singleTextBoxText?.let(onCopyText) },
                onRecolor = { argb -> viewModel.recolorSelection(argb) },
                onDelete = { viewModel.deleteSelection() },
                onDone = { viewModel.clearSelection() },
                modifier = Modifier
                    .onSizeChanged { pillSize = it }
                    .anchorNearSelectionBounds(
                        pillKey = "lasso_action_pill",
                        bounds = bounds,
                        dragOffsetWorld = pageState.lassoDragOffsetWorld,
                        cameraState = cameraState,
                        pageState = pageState,
                        chromeBoundsRegistry = chromeBoundsRegistry,
                        viewportSizeHolder = viewportSizeHolder,
                        pillSize = pillSize,
                    )
                    .registerChromeBounds(chromeBoundsRegistry, "lasso_action_pill"),
            )
        }
    }
}

@Composable
private fun EditorChromeOverlay(
    viewModel: EditorViewModel,
    cameraState: CameraState,
    viewportSizeHolder: ViewportSizeHolder,
    chromeHolder: ChromeStateHolder,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    isClassWizOpen: Boolean,
    onSetClassWizOpen: (Boolean) -> Unit,
    onOpenPageManagerGrid: () -> Unit,
    getViewportCenterWorld: () -> Point2D,
    onPickGallery: () -> Unit,
    onLaunchCamera: () -> Unit,
    onPasteImage: () -> Unit,
    onUniversalPaste: () -> Unit,
    onCopyPng: () -> Unit,
    onCopyText: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onImportPdf: () -> Unit,
    onExportPdf: () -> Unit,
) {
    val state by viewModel.chromeState.collectAsStateWithLifecycle()
    val allSubjects by viewModel.allSubjects.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val classWizState by viewModel.classWizState.collectAsStateWithLifecycle()
    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val motionConfig = LocalArchMotionConfig.current
    val reducedMotion = motionConfig.isReducedMotion
    val chromeScope = rememberCoroutineScope()
    var isClassWizMinimized by remember { mutableStateOf(false) }
    var classWizOnRight by remember { mutableStateOf(true) }
    var classWizDragOffset by remember { mutableStateOf(Offset.Zero) }
    var classWizMeasuredSize by remember { mutableStateOf(IntSize.Zero) }
    var measuredTopChromeBottomPx by remember { mutableFloatStateOf(0f) }
    var isDraggingDock by remember { mutableStateOf(false) }
    val dockDragOffsetAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var dockDragStartCenter by remember { mutableStateOf(Offset.Zero) }
    var dockDragTargetAnchor by remember { mutableStateOf(state.settings.dockAnchor) }
    var showSelectiveClearDialog by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    var showAddToOutlineDialog by remember { mutableStateOf(false) }
    var showToolbarCustomizationDialog by remember { mutableStateOf(false) }
    var showTrashPageConfirmDialog by remember { mutableStateOf(false) }
    var showCreateNotebookSheet by remember { mutableStateOf(false) }

    LaunchedEffect(state.hasSelection) {
        chromeHolder.syncSelectionState(state.hasSelection)
    }
    LaunchedEffect(state.isWritingLockActive) {
        if (state.isWritingLockActive) {
            chromeHolder.dismissSurface()
            onSetClassWizOpen(false)
        }
    }
    // Automatically reveal Top Chrome whenever ClassWiz, Search, Text/Note editor opens, or auto-hide is disabled
    LaunchedEffect(
        isClassWizOpen,
        state.isDocumentSearchVisible,
        state.editingTextBox != null,
        state.editingStickyNote != null,
        state.settings.autoHideTopBarOnStylus,
    ) {
        if (isClassWizOpen ||
            state.isDocumentSearchVisible ||
            state.editingTextBox != null ||
            state.editingStickyNote != null ||
            !state.settings.autoHideTopBarOnStylus
        ) {
            chromeHolder.showTopChrome()
        }
    }

    val isWritingLocked = state.isWritingLockActive
    val isCompact = windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.COMPACT
    // Always honor user's chosen dockAnchor reactively across portrait and landscape tablet widths
    val effectiveAnchor = state.settings.dockAnchor
    val isRetreated = chromeHolder.dockVisibility == DockVisibility.RETREATED
    val isDockHidden = isRetreated || isWritingLocked
    val isPinned = chromeHolder.isPinned(state.workspaceMode)

    // Choreographed Writing Lock & Retreat motion: graphicsLayer-only translation + alpha (zero layout thrash!)
    val dockProgress by animateFloatAsState(
        targetValue = if (isDockHidden) 0f else 1f,
        animationSpec = if (isWritingLocked) {
            ArchMotion.spatialGentle(reducedMotion)
        } else if (isRetreated) {
            ArchMotion.spatialGentle(reducedMotion)
        } else {
            ArchMotion.spatialExpressive(reducedMotion)
        },
        label = "dockTranslation",
    )
    val dockAlpha by animateFloatAsState(
        targetValue = if (isDockHidden) 0f else 1f,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "dockAlpha",
    )
    val handleAlpha by animateFloatAsState(
        targetValue = if (isRetreated && !isWritingLocked) 1f else 0f,
        animationSpec = if (isRetreated && !isWritingLocked) ArchNoteMotion.handleFadeIn(reducedMotion) else ArchNoteMotion.handleFadeOut(reducedMotion),
        label = "edgeHandleAlpha",
    )
    val hudProgress by animateFloatAsState(
        targetValue = if (isWritingLocked) 0f else 1f,
        animationSpec = ArchMotion.spatialGentle(reducedMotion),
        label = "readingHudProgress",
    )

    val retreatDistancePx = with(density) { (ArchNoteSpacing.dockThickness + 48.dp).toPx() }
    val tabsState by viewModel.tabsState.collectAsStateWithLifecycle()
    val allNotebooks by viewModel.allNotebooks.collectAsStateWithLifecycle()
    val subjectColorsById by viewModel.subjectColorsById.collectAsStateWithLifecycle()
    val showTabBar = tabsState.tabs.isNotEmpty()
    val combinedTopChromeHeight = ArchNoteSpacing.topBarHeight + if (showTabBar) 42.dp else 0.dp
    val topBarRetreatPx = with(density) { (combinedTopChromeHeight + 24.dp).toPx() }

    val isTopChromeHidden = isRetreated || chromeHolder.isTopChromeAutoHidden || isWritingLocked
    val topChromeProgress by animateFloatAsState(
        targetValue = if (isTopChromeHidden) 0f else 1f,
        animationSpec = ArchMotion.spatialGentle(reducedMotion),
        label = "topChromeTranslation",
    )
    val topChromeAlpha by animateFloatAsState(
        targetValue = if (isTopChromeHidden) 0f else 1f,
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "topChromeAlpha",
    )
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val effectiveTopChromeBottomPx = if (isTopChromeHidden) {
        statusBarTopPx
    } else {
        maxOf(
            measuredTopChromeBottomPx,
            statusBarTopPx + with(density) { (combinedTopChromeHeight + 14.dp).toPx() },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Flow-Stacked Top Chrome: Multi-Tab Bar + Top Action Bar + Transient Banners (Zero Overlap Guaranteed)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(10f)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = ArchNoteSpacing.space2, start = ArchNoteSpacing.space4, end = ArchNoteSpacing.space4),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        val bottom = coords.boundsInRoot().bottom - chromeBoundsRegistry.canvasOriginInRoot.y
                        if (bottom > 0f && !isTopChromeHidden) {
                            measuredTopChromeBottomPx = bottom
                        }
                    }
                    .onSizeChanged { sz ->
                        if (sz.height > 0 && !isTopChromeHidden) {
                            val estimated = statusBarTopPx + with(density) { ArchNoteSpacing.space2.toPx() } + sz.height
                            if (estimated > measuredTopChromeBottomPx) {
                                measuredTopChromeBottomPx = estimated
                            }
                        }
                    }
                    .graphicsLayer {
                        translationY = -(1f - topChromeProgress) * topBarRetreatPx
                        alpha = topChromeAlpha.coerceIn(0f, 1f)
                    }
                    .then(
                        if (!isTopChromeHidden) Modifier.registerChromeBounds(chromeBoundsRegistry, "top_bar") else Modifier,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (showTabBar) {
                    NotebookTabBar(
                        tabsState = tabsState,
                        onSelectTab = { nbId ->
                            chromeHolder.onChromeInteraction()
                            chromeHolder.dismissSurface()
                            viewModel.selectTab(nbId)
                        },
                        onCloseTab = { nbId ->
                            chromeHolder.onChromeInteraction()
                            chromeHolder.dismissSurface()
                            if (viewModel.closeTab(nbId)) {
                                onNavigateBack()
                            }
                        },
                        onOpenTabPicker = {
                            chromeHolder.toggleSurface(TransientSurface.TabPicker)
                        },
                        onNavigateHome = {
                            chromeHolder.onChromeInteraction()
                            onNavigateBack()
                        },
                    )
                }

                EditorTopBar(
                    state = state,
                    isCompact = isCompact,
                    onBack = {
                        chromeHolder.onChromeInteraction()
                        onNavigateBack()
                    },
                    onUndo = {
                        chromeHolder.onChromeInteraction()
                        viewModel.undo()
                    },
                    onRedo = {
                        chromeHolder.onChromeInteraction()
                        viewModel.redo()
                    },
                    onPaste = {
                        chromeHolder.onChromeInteraction()
                        onUniversalPaste()
                    },
                    onPaperClick = { chromeHolder.toggleSurface(TransientSurface.PaperAndTemplate) },
                    onPageIndicatorClick = { chromeHolder.toggleSurface(TransientSurface.PageMenu) },
                    onOpenPageManager = {
                        chromeHolder.onChromeInteraction()
                        chromeHolder.dismissSurface()
                        onOpenPageManagerGrid()
                    },
                    onPrevPage = {
                        chromeHolder.onChromeInteraction()
                        viewModel.goToPage(state.pageIndex - 1)
                    },
                    onNextPage = {
                        chromeHolder.onChromeInteraction()
                        viewModel.goToPage(state.pageIndex + 1)
                    },
                    onAddPage = {
                        chromeHolder.onChromeInteraction()
                        viewModel.addNewPage()
                    },
                    onExportPdf = {
                        chromeHolder.onChromeInteraction()
                        onExportPdf()
                    },
                    onOpenBookmarksOutline = {
                        chromeHolder.toggleSurface(TransientSurface.BookmarksOutline)
                    },
                    onToggleDocumentSearch = {
                        chromeHolder.onChromeInteraction()
                        chromeHolder.dismissSurface()
                        viewModel.toggleDocumentSearch()
                    },
                    onToggleWritingLock = {
                        chromeHolder.onChromeInteraction()
                        chromeHolder.dismissSurface()
                        viewModel.setWritingLockActive(true)
                    },
                    onMoreMenuClick = {
                        chromeHolder.toggleSurface(TransientSurface.MoreMenu)
                    },
                    onOpenSettings = {
                        chromeHolder.onChromeInteraction()
                        onOpenSettings()
                    },
                )
            }

            // Flow-stacked Offline Math Solver Model banner (zero overlap, proper click priority)
            OfflineMathModelBanner(
                state = state,
                chromeHolder = chromeHolder,
                chromeBoundsRegistry = chromeBoundsRegistry,
                onDownload = viewModel::downloadMathModel,
                onDismiss = viewModel::dismissMathModelBanner,
            )

            // Flow-stacked transient status message pill (e.g. "No image found in clipboard")
            val transientMsg = state.transientMessage
            if (transientMsg != null) {
                val colors = LocalArchNoteColors.current
                ArchNoteGlassSurface(
                    modifier = Modifier.zIndex(12f),
                    shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
                    surfaceColor = colors.surfacePopover,
                ) {
                    Text(
                        text = transientMsg,
                        style = ArchNoteTypography.labelMedium,
                        color = colors.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Choreographed translucent Liquid Glass Unlock Chip (🔓) during Writing Lock
        AnimatedVisibility(
            visible = isWritingLocked,
            enter = if (reducedMotion) {
                fadeIn(ArchMotion.effectsSmooth(reducedMotion = true))
            } else {
                fadeIn(ArchMotion.effectsSmooth(reducedMotion = false)) + scaleIn(
                    initialScale = 0.84f,
                    animationSpec = ArchMotion.spatialGentle(reducedMotion = false),
                )
            },
            exit = if (reducedMotion) {
                fadeOut(ArchMotion.effectsSmooth(reducedMotion = true))
            } else {
                fadeOut(ArchMotion.effectsSmooth(reducedMotion = false)) + scaleOut(
                    targetScale = 0.84f,
                    animationSpec = ArchMotion.spatialSnappy(reducedMotion = false),
                )
            },
            modifier = Modifier
                .align(AbsoluteAlignment.TopRight)
                .zIndex(30f)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp, end = 12.dp),
        ) {
            WritingLockUnlockPill(
                onUnlock = { viewModel.setWritingLockActive(false) },
                modifier = Modifier.registerChromeBounds(chromeBoundsRegistry, "writing_lock_unlock_pill"),
            )
        }

        // Palm-rejected unobtrusive top-center grab indicator pill (48x16 dp) when Top Chrome is auto-hidden by stylus writing
        AnimatedVisibility(
            visible = isTopChromeHidden && !isWritingLocked,
            enter = fadeIn(ArchMotion.effectsSmooth(reducedMotion)),
            exit = fadeOut(ArchMotion.effectsSmooth(reducedMotion)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(12f)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 6.dp),
        ) {
            TopChromeRevealPill(
                onReveal = { chromeHolder.showTopChrome() },
                modifier = Modifier.registerChromeBounds(chromeBoundsRegistry, "top_chrome_reveal_pill"),
            )
        }

        // Single Transient Surface Host (Zero-Overlap Law Z-1 & Stylus Instant Dismiss Law Z-2)
        // Strictly constrained inside window safe bounds AND offset away from the Top Bar & active Dock edge.
        val surface = chromeHolder.activeSurface
        val dockClearance = ArchNoteSpacing.dockThickness + ArchNoteSpacing.space6 + ArchNoteSpacing.popoverGap
        val topBarClearance = combinedTopChromeHeight + ArchNoteSpacing.space2 + ArchNoteSpacing.popoverGap
        val edgeMargin = ArchNoteSpacing.space4

        // Floating In-Document Search Bar (Phase 6A — zero-overlap below top bar, stylus + finger friendly)
        if (state.isDocumentSearchVisible && !state.isWritingLockActive) {
            val colors = LocalArchNoteColors.current
            val hits = state.documentSearchHits
            val curHit = hits.getOrNull(state.documentSearchCurrentIndex)
            ArchNoteGlassSurface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = topBarClearance, start = 16.dp, end = 16.dp)
                    .widthIn(max = 540.dp)
                    .registerChromeBounds(chromeBoundsRegistry, "doc_search_bar"),
                shape = RoundedCornerShape(ArchNoteRadius.radiusMd),
                surfaceColor = colors.surfacePopover,
                elevation = 10.dp,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = ArchNoteIcons.Search,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        androidx.compose.material3.OutlinedTextField(
                            value = state.documentSearchQuery,
                            onValueChange = viewModel::updateDocumentSearchQuery,
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    "Search in this notebook…",
                                    style = ArchNoteTypography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            },
                        )
                        val countLabel = if (state.documentSearchQuery.isBlank()) {
                            ""
                        } else if (hits.isEmpty()) {
                            "0 / 0"
                        } else {
                            "${state.documentSearchCurrentIndex + 1} / ${hits.size}"
                        }
                        if (countLabel.isNotEmpty()) {
                            Text(
                                text = countLabel,
                                style = ArchNoteTypography.labelMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick = viewModel::previousDocumentSearchHit,
                            enabled = hits.isNotEmpty(),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = ArchNoteIcons.ArrowUp,
                                contentDescription = "Previous match",
                                tint = if (hits.isNotEmpty()) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick = viewModel::nextDocumentSearchHit,
                            enabled = hits.isNotEmpty(),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = ArchNoteIcons.ArrowDown,
                                contentDescription = "Next match",
                                tint = if (hits.isNotEmpty()) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick = viewModel::closeDocumentSearch,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = ArchNoteIcons.Close,
                                contentDescription = "Close search",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (curHit != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Page ${curHit.pageIndex + 1} · ${curHit.source.badgeLabel}",
                                style = ArchNoteTypography.labelSmall,
                                color = colors.primary,
                            )
                            Text(
                                text = curHit.snippet,
                                style = ArchNoteTypography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        val safeLeft = if (effectiveAnchor == DockAnchor.LEFT) dockClearance else edgeMargin
        val safeRight = if (effectiveAnchor == DockAnchor.RIGHT) dockClearance else edgeMargin
        val safeTop = topBarClearance
        val safeBottom = if (effectiveAnchor == DockAnchor.BOTTOM) dockClearance else edgeMargin

        val surfaceAlignment = when (surface) {
            TransientSurface.PaperAndTemplate,
            TransientSurface.MoreMenu,
            TransientSurface.BookmarksOutline,
            -> AbsoluteAlignment.TopRight
            TransientSurface.SelectionBar,
            TransientSurface.PageMenu,
            TransientSurface.TabPicker,
            -> Alignment.TopCenter
            TransientSurface.TriangleHelper -> when (effectiveAnchor) {
                DockAnchor.BOTTOM -> AbsoluteAlignment.CenterRight
                DockAnchor.LEFT, DockAnchor.RIGHT -> Alignment.BottomCenter
            }
            TransientSurface.ToolsHub -> when (effectiveAnchor) {
                DockAnchor.BOTTOM -> AbsoluteAlignment.BottomRight
                DockAnchor.LEFT -> AbsoluteAlignment.CenterLeft
                DockAnchor.RIGHT -> AbsoluteAlignment.CenterRight
            }
            else -> when (effectiveAnchor) {
                DockAnchor.BOTTOM -> Alignment.BottomCenter
                DockAnchor.LEFT -> AbsoluteAlignment.CenterLeft
                DockAnchor.RIGHT -> AbsoluteAlignment.CenterRight
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .absolutePadding(
                    left = safeLeft,
                    top = safeTop,
                    right = safeRight,
                    bottom = safeBottom,
                ),
        ) {
            val maxSafeWidthPx = constraints.maxWidth
            val maxSafeHeightPx = constraints.maxHeight

            val showTransientSurface = surface != null &&
                surface != TransientSurface.SelectionBar &&
                !isDockHidden &&
                state.editingTextBox == null &&
                state.editingStickyNote == null

            val popoverOrigin = when (surfaceAlignment) {
                AbsoluteAlignment.TopRight -> TransformOrigin(0.92f, 0.04f)
                Alignment.TopCenter -> TransformOrigin(0.5f, 0.04f)
                AbsoluteAlignment.BottomRight -> TransformOrigin(0.92f, 0.96f)
                Alignment.BottomCenter -> TransformOrigin(0.5f, 0.96f)
                AbsoluteAlignment.CenterLeft -> TransformOrigin(0.04f, 0.5f)
                AbsoluteAlignment.CenterRight -> TransformOrigin(0.96f, 0.5f)
                else -> TransformOrigin.Center
            }

            AnimatedVisibility(
                visible = showTransientSurface,
                enter = ArchMotion.popoverEnterTransition(
                    transformOrigin = popoverOrigin,
                    reducedMotion = reducedMotion,
                ),
                exit = ArchMotion.popoverExitTransition(
                    transformOrigin = popoverOrigin,
                    dismissedByStylus = chromeHolder.lastDismissedByStylus,
                    reducedMotion = reducedMotion,
                ),
                modifier = Modifier
                    .align(surfaceAlignment)
                    .then(
                        if (showTransientSurface) Modifier.registerChromeBounds(chromeBoundsRegistry, "active_popover") else Modifier,
                    )
                    .layout { measurable, childConstraints ->
                        val bounded = childConstraints.copy(
                            minWidth = 0,
                            maxWidth = maxSafeWidthPx.coerceAtLeast(0),
                            minHeight = 0,
                            maxHeight = maxSafeHeightPx.coerceAtLeast(0),
                        )
                        val placeable = measurable.measure(bounded)
                        val clampedW = placeable.width.coerceIn(0, maxSafeWidthPx.coerceAtLeast(0))
                        val clampedH = placeable.height.coerceIn(0, maxSafeHeightPx.coerceAtLeast(0))
                        layout(clampedW, clampedH) {
                            placeable.place(0, 0)
                        }
                    },
            ) {
                when (val currentSurface = surface) {
                    is TransientSurface.PenConfig -> {
                        val slot = state.penSlots.getOrNull(currentSurface.slotIndex)
                        if (slot != null) {
                            PenConfigPopover(
                                slot = slot,
                                paperType = state.effectivePaper,
                                recentColors = state.recentColors,
                                brushRegistry = viewModel.brushRegistry,
                                displayInkMapper = viewModel.displayInkMapper,
                                textureStore = viewModel.textureStore,
                                pressureSensitivity = state.settings.pressureSensitivity,
                                strokeStabilization = state.settings.strokeStabilization,
                                onStabilizationChange = { pct ->
                                    chromeHolder.onChromeInteraction()
                                    viewModel.setStrokeStabilization(pct)
                                },
                                onUpdate = { kind, color, size, style, hardness ->
                                    chromeHolder.onChromeInteraction()
                                    viewModel.updatePenSlot(
                                        slotIndex = currentSurface.slotIndex,
                                        brushKind = kind,
                                        colorArgb = color,
                                        sizeUnits = size,
                                        lineStyle = style,
                                        graphiteHardness = hardness,
                                    )
                                },
                            )
                        }
                    }
                    TransientSurface.HighlighterConfig -> {
                        HighlighterConfigPopover(
                            colorArgb = state.highlighterColorArgb,
                            sizeUnits = state.highlighterSizeUnits,
                            paperType = state.effectivePaper,
                            brushRegistry = viewModel.brushRegistry,
                            displayInkMapper = viewModel.displayInkMapper,
                            textureStore = viewModel.textureStore,
                            onUpdate = { color, size ->
                                chromeHolder.onChromeInteraction()
                                viewModel.updateHighlighter(color, size)
                            },
                        )
                    }
                    TransientSurface.EraserConfig -> {
                        EraserConfigPopover(
                            selectedSize = state.eraserSize,
                            onSelectSize = { size ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setEraserSize(size)
                            },
                        )
                    }
                    TransientSurface.LineStylePicker -> {
                        val currentStyle = state.activePenSlot?.effectiveLineStyle() ?: com.archnote.core.model.LineStyle.SOLID
                        LineStylePopover(
                            selectedStyle = currentStyle,
                            onSelect = { style ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setActiveLineStyle(style)
                                chromeHolder.dismissSurface()
                            },
                        )
                    }
                    TransientSurface.PaperAndTemplate -> {
                        PaperAndTemplatePopover(
                            currentPaper = state.effectivePaper,
                            currentTemplate = state.template,
                            currentPaperSize = state.currentPaperSize,
                            currentOrientation = state.currentPaperOrientation,
                            currentSpacingMm = state.currentSpacingMm,
                            onSelectPaper = { paper ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setPaperType(paper)
                            },
                            onSelectTemplate = { tpl ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setTemplateType(tpl)
                            },
                            onApplyPaperConfig = { paperSize, orientation, tpl, paper, spacingMm, scope ->
                                chromeHolder.onChromeInteraction()
                                viewModel.applyPaperConfiguration(
                                    paperSize = paperSize,
                                    orientation = orientation,
                                    template = tpl,
                                    paperType = paper,
                                    spacingMm = spacingMm,
                                    scope = scope,
                                )
                            },
                            scrollingDirection = state.scrollingDirection,
                            onSelectScrollingDirection = { dir ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setScrollingDirection(dir)
                            },
                            isPdfPage = state.isPdfPage,
                            pdfMarginMode = state.pdfMarginMode,
                            onSelectPdfMargin = { mode, pattern ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setPdfMarginExpansion(mode, pattern)
                            },
                        )
                    }
                    TransientSurface.LaserConfig -> {
                        LaserConfigPopover(
                            selectedMode = state.laserPointerMode,
                            onSelectMode = { mode ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setLaserPointerMode(mode)
                                chromeHolder.dismissSurface()
                            },
                        )
                    }
                    TransientSurface.ToolsHub -> {
                        val clipboard = LocalContext.current.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val hasSystemClip = runCatching {
                            clipboard?.hasPrimaryClip() == true && (clipboard.primaryClip?.itemCount ?: 0) > 0
                        }.getOrDefault(false)
                        val activeSlot = state.activePenSlot
                        val isEngineering = state.workspaceMode == WorkspaceMode.ENGINEERING
                        ToolsHubPopover(
                            isEngineeringMode = isEngineering,
                            isTextToolActive = state.activeTool == ActiveTool.TEXT,
                            isLaserToolActive = state.activeTool == ActiveTool.LASER,
                            isShapesToolActive = state.activeTool == ActiveTool.SHAPES,
                            isLaserPinned = state.settings.pinnedLaserToDock,
                            isShapesPinned = state.settings.pinnedShapesToDock,
                            isRulerVisible = state.isRulerVisible,
                            hasClipboardContent = state.hasInternalClipboard || hasSystemClip,
                            showLineStyle = isEngineering && activeSlot != null && activeSlot.supportsLineStyle(),
                            activeLineStyle = activeSlot?.effectiveLineStyle() ?: com.archnote.core.model.LineStyle.SOLID,
                            mathAngleMode = state.settings.mathAngleMode,
                            onTextClick = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.selectTool(ActiveTool.TEXT)
                            },
                            onLaserClick = {
                                chromeHolder.onChromeInteraction()
                                viewModel.selectTool(ActiveTool.LASER)
                                chromeHolder.openSurface(TransientSurface.LaserConfig)
                            },
                            onTogglePinLaser = {
                                chromeHolder.onChromeInteraction()
                                viewModel.setPinnedLaserToDock(!state.settings.pinnedLaserToDock)
                            },
                            onShapesClick = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.selectTool(ActiveTool.SHAPES)
                            },
                            onTogglePinShapes = {
                                chromeHolder.onChromeInteraction()
                                viewModel.setPinnedShapesToDock(!state.settings.pinnedShapesToDock)
                            },
                            onImageClick = {
                                viewModel.commitEditingTextBox()
                                chromeHolder.openSurface(TransientSurface.ImageInsert)
                            },
                            onStickyNoteClick = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.addStickyNote(getViewportCenterWorld())
                            },
                            onPasteClick = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                onUniversalPaste()
                            },
                            onRulerClick = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.toggleRuler(getViewportCenterWorld())
                            },
                            onStampsClick = {
                                chromeHolder.openSurface(TransientSurface.StampPicker)
                            },
                            onTriangleHelperClick = {
                                chromeHolder.openSurface(TransientSurface.TriangleHelper)
                            },
                            onMathClick = {
                                chromeHolder.openSurface(TransientSurface.MathControls)
                            },
                            onClassWizClick = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                chromeHolder.showTopChrome()
                                viewModel.commitEditingTextBox()
                                viewModel.commitEditingStickyNote()
                                if (effectiveAnchor == DockAnchor.RIGHT) {
                                    classWizOnRight = false
                                } else if (effectiveAnchor == DockAnchor.LEFT) {
                                    classWizOnRight = true
                                }
                                classWizDragOffset = Offset.Zero
                                onSetClassWizOpen(true)
                                isClassWizMinimized = false
                            },
                            isClassWizOpen = isClassWizOpen,
                            onLineStyleClick = {
                                chromeHolder.openSurface(TransientSurface.LineStylePicker)
                            },
                            onSelectAngleMode = { mode ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setMathAngleMode(mode)
                            },
                        )
                    }
                    TransientSurface.StampPicker -> {
                        val rawColor = state.activePenSlot?.colorArgb
                            ?: state.penSlots.firstOrNull()?.colorArgb
                            ?: ArchNoteInkPalette.INK_BLACK
                        val displayColor = Color(
                            viewModel.displayInkMapper.mapColor(rawColor, state.effectivePaper, InkLayer.INK),
                        )
                        EngineeringStampPopover(
                            activeInkColor = displayColor,
                            onSelectStamp = { kind ->
                                chromeHolder.dismissSurface()
                                viewModel.placeStamp(kind, getViewportCenterWorld())
                            },
                        )
                    }
                    TransientSurface.MathControls -> {
                        MathControlsPopover(
                            autoSolverEnabled = state.settings.autoMathSolverEnabled,
                            angleMode = state.settings.mathAngleMode,
                            answerInsertMode = state.settings.mathAnswerInsertMode,
                            modelStatus = state.mathModelStatus,
                            onToggleAutoSolver = { enabled ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setAutoMathSolverEnabled(enabled)
                            },
                            onSelectAngleMode = { mode ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setMathAngleMode(mode)
                            },
                            onSelectAnswerInsertMode = { mode ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setMathAnswerInsertMode(mode)
                            },
                            onDownloadModel = {
                                chromeHolder.onChromeInteraction()
                                viewModel.downloadMathModel()
                            },
                        )
                    }
                    TransientSurface.TriangleHelper -> {
                        TriangleHelperPopover(
                            angleMode = state.settings.mathAngleMode,
                            outputMode = state.settings.triangleLabelOutputMode,
                            onSelectOutputMode = { mode ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setTriangleLabelOutputMode(mode)
                            },
                            onToggleAngleMode = {
                                chromeHolder.onChromeInteraction()
                                viewModel.toggleMathAngleMode()
                            },
                            onInsertForce = { res, outputMode ->
                                chromeHolder.dismissSurface()
                                viewModel.insertForceHelperResult(res, outputMode, getViewportCenterWorld())
                            },
                            onInsertTriangle = { res, outputMode ->
                                chromeHolder.dismissSurface()
                                viewModel.insertTriangleHelperResult(res, outputMode, getViewportCenterWorld())
                            },
                        )
                    }
                    TransientSurface.ImageInsert -> {
                        ImageInsertPopover(
                            onGalleryClick = onPickGallery,
                            onCameraClick = onLaunchCamera,
                            onPasteClick = onPasteImage,
                        )
                    }
                    TransientSurface.SelectionBar -> {
                        val summary = state.selectionSummary
                        SelectionContextBar(
                            hasColorableObjects = summary?.hasColorableObjects ?: true,
                            singleTextBoxText = summary?.singleTextBoxText,
                            showCalculateAction = state.workspaceMode == WorkspaceMode.ENGINEERING &&
                                (summary?.hasInkStrokes == true),
                            onCalculate = { viewModel.calculateSelectedStrokes() },
                            onCopy = { viewModel.copySelectionToInternalClipboard() },
                            onCut = { viewModel.cutSelection() },
                            onDuplicate = { viewModel.duplicateSelection() },
                            onCopyPng = onCopyPng,
                            onCopyText = { summary?.singleTextBoxText?.let(onCopyText) },
                            onRecolor = { argb -> viewModel.recolorSelection(argb) },
                            onDelete = { viewModel.deleteSelection() },
                            onDone = { viewModel.clearSelection() },
                        )
                    }
                    TransientSurface.PageMenu -> {
                        PageOverviewPopover(
                            pageIndex = state.pageIndex,
                            pageCount = state.pageCount,
                            onJumpToPage = { idx ->
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.goToPage(idx)
                            },
                            onAddPage = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.addNewPage()
                            },
                        )
                    }
                    TransientSurface.MoreMenu -> {
                        EditorMoreMenuPopover(
                            pageIndex = state.pageIndex,
                            pageCount = state.pageCount,
                            isReadOnlyMode = state.isReadOnlyMode,
                            isBookmarked = state.isCurrentPageBookmarked,
                            rotationDegrees = state.currentPageRotationDegrees,
                            hasCopiedPage = state.hasCopiedPageInClipboard,
                            alignObjectsEnabled = state.settings.alignObjectsEnabled,
                            scrollingDirection = state.scrollingDirection,
                            bookmarkCount = state.bookmarkedPages.size,
                            outlineCount = state.outlineEntries.size,
                            onToggleReadOnly = { enabled ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setReadOnlyMode(enabled)
                                if (enabled) chromeHolder.dismissSurface()
                            },
                            onToggleBookmark = {
                                chromeHolder.onChromeInteraction()
                                viewModel.toggleBookmarkCurrentPage()
                            },
                            onOpenBookmarksAndOutline = {
                                chromeHolder.openSurface(TransientSurface.BookmarksOutline)
                            },
                            onCopyPage = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.copyCurrentPageToClipboard()
                            },
                            onPasteCopiedPage = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.pasteCopiedPageAfterCurrent()
                            },
                            onDuplicatePage = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.duplicateCurrentPage()
                            },
                            onRotatePage = { deltaDeg ->
                                chromeHolder.onChromeInteraction()
                                viewModel.rotateCurrentPage(deltaDeg)
                            },
                            onAddPageToOutline = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                showAddToOutlineDialog = true
                            },
                            onChangeTemplate = {
                                chromeHolder.openSurface(TransientSurface.PaperAndTemplate)
                            },
                            onManagePages = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                onOpenPageManagerGrid()
                            },
                            onExportPdf = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                onExportPdf()
                            },
                            onPrintAllPages = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.printNotebook(context, pageIds = null)
                            },
                            onPrintCurrentPage = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                val currentId = state.pages.getOrNull(state.pageIndex)?.id
                                if (currentId != null) {
                                    viewModel.printNotebook(context, pageIds = listOf(currentId))
                                } else {
                                    viewModel.printNotebook(context, pageIds = null)
                                }
                            },
                            onGoToPage = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                showGoToPageDialog = true
                            },
                            onDeleteSpecificItems = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                showSelectiveClearDialog = true
                            },
                            onClearPage = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.clearCurrentPage()
                            },
                            onMoveToTrash = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                if (state.pageCount > 1) {
                                    showTrashPageConfirmDialog = true
                                }
                            },
                            onToggleAlignObjects = { enabled ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setAlignObjectsEnabled(enabled)
                            },
                            onSelectScrollingDirection = { dir ->
                                chromeHolder.onChromeInteraction()
                                viewModel.setScrollingDirection(dir)
                            },
                            onOpenToolbarCustomization = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                showToolbarCustomizationDialog = true
                            },
                        )
                    }
                    TransientSurface.BookmarksOutline -> {
                        BookmarksOutlinePopover(
                            bookmarkedPages = state.bookmarkedPages,
                            outlineEntries = state.outlineEntries,
                            currentPageIndex = state.pageIndex,
                            onJumpToPage = { idx ->
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.goToPage(idx)
                            },
                            onDeleteOutlineEntry = { entryId ->
                                chromeHolder.onChromeInteraction()
                                viewModel.deleteOutlineEntry(entryId)
                            },
                            onAddCurrentToOutline = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                showAddToOutlineDialog = true
                            },
                        )
                    }
                    TransientSurface.TabPicker -> {
                        TabPickerPopover(
                            notebooks = allNotebooks,
                            openTabIds = tabsState.tabs.map { it.notebookId }.toSet(),
                            subjectColorsById = subjectColorsById,
                            onOpenExistingNotebook = { nbId ->
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                viewModel.openNotebookInTab(nbId)
                            },
                            onCreateNewNotebook = {
                                chromeHolder.onChromeInteraction()
                                chromeHolder.dismissSurface()
                                showCreateNotebookSheet = true
                            },
                            onImportPdf = {
                                chromeHolder.onChromeInteraction()
                                onImportPdf()
                            },
                        )
                    }
                    null -> Unit
                }
            }
        }

        // Translucent Magnetic Drop-Zone Previews along Bottom, Left, and Right edges while dragging the dock
        if (isDraggingDock) {
            val colors = LocalArchNoteColors.current
            DockDropZonePreview(
                anchor = DockAnchor.BOTTOM,
                isHighlighted = dockDragTargetAnchor == DockAnchor.BOTTOM,
                accentColor = colors.primary,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    .padding(bottom = 16.dp),
            )
            DockDropZonePreview(
                anchor = DockAnchor.LEFT,
                isHighlighted = dockDragTargetAnchor == DockAnchor.LEFT,
                accentColor = colors.primary,
                modifier = Modifier
                    .align(AbsoluteAlignment.CenterLeft)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Left))
                    .absolutePadding(left = 14.dp),
            )
            DockDropZonePreview(
                anchor = DockAnchor.RIGHT,
                isHighlighted = dockDragTargetAnchor == DockAnchor.RIGHT,
                accentColor = colors.primary,
                modifier = Modifier
                    .align(AbsoluteAlignment.CenterRight)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Right))
                    .absolutePadding(right = 14.dp),
            )
        }

        // Compact Precision Shapes Sub-Bar (inward from dock, Zero-Overlap compliant)
        if (state.isShapesTool && !isDockHidden && surface == null) {
            val shapesBarAlign = when (effectiveAnchor) {
                DockAnchor.BOTTOM -> Alignment.BottomCenter
                DockAnchor.LEFT, DockAnchor.RIGHT -> Alignment.BottomCenter
            }
            val shapesBarPad = when (effectiveAnchor) {
                DockAnchor.BOTTOM -> Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    .padding(bottom = ArchNoteSpacing.dockThickness + 34.dp, start = 24.dp, end = 24.dp)
                DockAnchor.LEFT -> Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(bottom = 18.dp, start = ArchNoteSpacing.dockThickness + 28.dp, end = 24.dp)
                DockAnchor.RIGHT -> Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(bottom = 18.dp, start = 24.dp, end = ArchNoteSpacing.dockThickness + 28.dp)
            }
            ShapesToolSubBar(
                selectedKind = state.shapeToolKind,
                fillEnabled = state.shapeFillEnabled,
                snapToShapesEnabled = state.snapToShapesEnabled,
                onSelectKind = { kind ->
                    chromeHolder.onChromeInteraction()
                    viewModel.setShapeToolKind(kind)
                },
                onToggleFill = {
                    chromeHolder.onChromeInteraction()
                    viewModel.toggleShapeFill()
                },
                onToggleSnapToShapes = {
                    chromeHolder.onChromeInteraction()
                    viewModel.toggleSnapToShapes()
                },
                modifier = Modifier
                    .align(shapesBarAlign)
                    .then(shapesBarPad)
                    .registerChromeBounds(chromeBoundsRegistry, "shapes_sub_bar"),
            )
        }

        // Compact Non-Intrusive Reading HUD: Bottom-left Page Pill ("2 of 8") + Bottom-right Zoom Pill ("− | 62% | +")
        if (state.editingTextBox == null && !isDraggingDock && hudProgress > 0.02f) {
            val hudBottomPad = Modifier
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.mandatorySystemGestures)
                        .only(WindowInsetsSides.Bottom),
                )
                .padding(bottom = 14.dp)
            val hudLeftPad = if (effectiveAnchor == DockAnchor.LEFT && !isDockHidden) {
                ArchNoteSpacing.dockThickness + 36.dp
            } else {
                16.dp
            }
            val hudRightPad = if (effectiveAnchor == DockAnchor.RIGHT && !isDockHidden) {
                ArchNoteSpacing.dockThickness + 36.dp
            } else {
                16.dp
            }
            val hudGlidePx = with(density) { 28.dp.toPx() }
            CompactPageHudPill(
                pageIndex = state.pageIndex,
                pageCount = state.pageCount,
                onClick = { chromeHolder.toggleSurface(TransientSurface.PageMenu) },
                modifier = Modifier
                    .align(AbsoluteAlignment.BottomLeft)
                    .then(hudBottomPad)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Left))
                    .absolutePadding(left = hudLeftPad)
                    .graphicsLayer {
                        alpha = hudProgress.coerceIn(0f, 1f)
                        translationY = (1f - hudProgress) * hudGlidePx
                    }
                    .then(if (!isWritingLocked) Modifier.registerChromeBounds(chromeBoundsRegistry, "hud_page_pill") else Modifier),
            )
            CompactZoomHudPill(
                cameraState = cameraState,
                onZoomStep = { factor ->
                    val vp = viewportSizeHolder.size
                    val vpW = vp.width.toFloat().coerceAtLeast(320f)
                    val vpH = vp.height.toFloat().coerceAtLeast(320f)
                    val pr = viewModel.pageRenderState.value
                    val vLayout = pr.verticalStackLayout
                    val isVert = pr.scrollingDirection == ScrollingDirection.VERTICAL && vLayout != null
                    val cw = if (isVert) vLayout!!.maxWidthUnits else pr.pageWidthUnits
                    val ch = if (isVert) vLayout!!.totalHeightUnits else pr.pageHeightUnits
                    cameraState.setZoomAnchoredAt(
                        targetZoom = cameraState.zoom * factor,
                        anchorX = vpW * 0.5f,
                        anchorY = vpH * 0.5f,
                        viewportWidth = vpW,
                        viewportHeight = vpH,
                        contentWidthUnits = cw,
                        contentHeightUnits = ch,
                    )
                },
                onResetFitWidth = {
                    val vp = viewportSizeHolder.size
                    val vpW = vp.width.toFloat().coerceAtLeast(320f)
                    val vpH = vp.height.toFloat().coerceAtLeast(320f)
                    val pr = viewModel.pageRenderState.value
                    val vLayout = pr.verticalStackLayout
                    val isVert = pr.scrollingDirection == ScrollingDirection.VERTICAL && vLayout != null
                    val cw = if (isVert) vLayout!!.maxWidthUnits else pr.pageWidthUnits
                    val ch = if (isVert) vLayout!!.totalHeightUnits else pr.pageHeightUnits
                    cameraState.resetToFitWidth(
                        viewportWidth = vpW,
                        viewportHeight = vpH,
                        contentWidthUnits = cw,
                        contentHeightUnits = ch,
                        preserveVerticalScroll = isVert,
                    )
                },
                modifier = Modifier
                    .align(AbsoluteAlignment.BottomRight)
                    .then(hudBottomPad)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Right))
                    .absolutePadding(right = hudRightPad)
                    .graphicsLayer {
                        alpha = hudProgress.coerceIn(0f, 1f)
                        translationY = (1f - hudProgress) * hudGlidePx
                    }
                    .then(if (!isWritingLocked) Modifier.registerChromeBounds(chromeBoundsRegistry, "hud_zoom_pill") else Modifier),
            )
        }

        // Floating Pen Dock — physical AbsoluteAlignment so Left/Right are NEVER flipped by RTL
        val dockAlignment = when (effectiveAnchor) {
            DockAnchor.BOTTOM -> Alignment.BottomCenter
            DockAnchor.LEFT -> AbsoluteAlignment.CenterLeft
            DockAnchor.RIGHT -> AbsoluteAlignment.CenterRight
        }
        val dockPaddingModifier = when (effectiveAnchor) {
            DockAnchor.BOTTOM -> Modifier
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.mandatorySystemGestures)
                        .only(WindowInsetsSides.Bottom),
                )
                .padding(bottom = ArchNoteSpacing.space4)
            DockAnchor.LEFT -> Modifier
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top),
                )
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.mandatorySystemGestures)
                        .only(WindowInsetsSides.Bottom),
                )
                .windowInsetsPadding(
                    WindowInsets.displayCutout
                        .union(WindowInsets.systemBars)
                        .only(WindowInsetsSides.Left),
                )
                .padding(
                    top = DockDragPolicy.VERTICAL_DOCK_TOP_CLEARANCE_DP.dp,
                    bottom = DockDragPolicy.VERTICAL_DOCK_BOTTOM_CLEARANCE_DP.dp,
                )
                .absolutePadding(left = DockDragPolicy.VERTICAL_DOCK_HORIZONTAL_MARGIN_DP.dp)
            DockAnchor.RIGHT -> Modifier
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top),
                )
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.mandatorySystemGestures)
                        .only(WindowInsetsSides.Bottom),
                )
                .windowInsetsPadding(
                    WindowInsets.displayCutout
                        .union(WindowInsets.systemBars)
                        .only(WindowInsetsSides.Right),
                )
                .padding(
                    top = DockDragPolicy.VERTICAL_DOCK_TOP_CLEARANCE_DP.dp,
                    bottom = DockDragPolicy.VERTICAL_DOCK_BOTTOM_CLEARANCE_DP.dp,
                )
                .absolutePadding(right = DockDragPolicy.VERTICAL_DOCK_HORIZONTAL_MARGIN_DP.dp)
        }

        if (state.isReadOnlyMode && !isWritingLocked) {
            ReadOnlyUnlockPill(
                onUnlock = {
                    chromeHolder.onChromeInteraction()
                    viewModel.setReadOnlyMode(false)
                },
                modifier = Modifier
                    .align(dockAlignment)
                    .then(dockPaddingModifier)
                    .registerChromeBounds(chromeBoundsRegistry, "pen_dock"),
            )
        } else if (!state.isReadOnlyMode && (!isWritingLocked || dockProgress > 0.02f)) {
            FloatingPenDock(
                state = state,
                isPinned = isPinned,
                isToolsHubOpen = DockLayoutSpec.isToolsHubOrChildSurface(surface),
                hasActiveToolsBadge = DockLayoutSpec.hasActivePersistentToolBadge(state, isClassWizOpen),
                anchor = effectiveAnchor,
                isCompact = isCompact,
                displayInkMapper = viewModel.displayInkMapper,
                onToggleMode = {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.toggleWorkspaceMode()
                },
                onPenSlotClick = { idx ->
                    val targetTool = PenSlotStateReducer.activeToolForSlot(idx)
                    if (state.activeTool == targetTool) {
                        chromeHolder.toggleSurface(TransientSurface.PenConfig(idx))
                    } else {
                        chromeHolder.onChromeInteraction()
                        chromeHolder.dismissSurface()
                        viewModel.selectTool(targetTool)
                    }
                },
                onHighlighterClick = {
                    if (state.activeTool == ActiveTool.HIGHLIGHTER) {
                        chromeHolder.toggleSurface(TransientSurface.HighlighterConfig)
                    } else {
                        chromeHolder.onChromeInteraction()
                        chromeHolder.dismissSurface()
                        viewModel.selectTool(ActiveTool.HIGHLIGHTER)
                    }
                },
                onEraserClick = {
                    if (state.activeTool == ActiveTool.ERASER) {
                        chromeHolder.toggleSurface(TransientSurface.EraserConfig)
                    } else {
                        chromeHolder.onChromeInteraction()
                        chromeHolder.dismissSurface()
                        viewModel.selectTool(ActiveTool.ERASER)
                    }
                },
                onLassoClick = {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.selectTool(ActiveTool.LASSO)
                },
                onToolsClick = {
                    if (DockLayoutSpec.isToolsHubOrChildSurface(surface)) {
                        chromeHolder.dismissSurface()
                    } else {
                        chromeHolder.openSurface(TransientSurface.ToolsHub)
                    }
                },
                onLaserClick = {
                    if (state.activeTool == ActiveTool.LASER) {
                        chromeHolder.toggleSurface(TransientSurface.LaserConfig)
                    } else {
                        chromeHolder.onChromeInteraction()
                        chromeHolder.dismissSurface()
                        viewModel.selectTool(ActiveTool.LASER)
                    }
                },
                onShapesClick = {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.selectTool(ActiveTool.SHAPES)
                },
                onTextClick = {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.selectTool(ActiveTool.TEXT)
                },
                onImageClick = {
                    viewModel.commitEditingTextBox()
                    chromeHolder.openSurface(TransientSurface.ImageInsert)
                },
                onStickyNoteClick = {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.addStickyNote(getViewportCenterWorld())
                },
                onClassWizClick = {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    chromeHolder.showTopChrome()
                    viewModel.commitEditingTextBox()
                    viewModel.commitEditingStickyNote()
                    if (effectiveAnchor == DockAnchor.RIGHT) {
                        classWizOnRight = false
                    } else if (effectiveAnchor == DockAnchor.LEFT) {
                        classWizOnRight = true
                    }
                    classWizDragOffset = Offset.Zero
                    onSetClassWizOpen(!isClassWizOpen)
                    isClassWizMinimized = false
                },
                onRulerClick = {
                    chromeHolder.onChromeInteraction()
                    chromeHolder.dismissSurface()
                    viewModel.toggleRuler(getViewportCenterWorld())
                },
                onStampsClick = {
                    chromeHolder.openSurface(TransientSurface.StampPicker)
                },
                onTriangleHelperClick = {
                    chromeHolder.openSurface(TransientSurface.TriangleHelper)
                },
                isClassWizOpen = isClassWizOpen,
                onQuickColorClick = { argb ->
                    chromeHolder.onChromeInteraction()
                    viewModel.selectQuickColor(argb)
                },
            onTogglePin = {
                chromeHolder.togglePin(state.workspaceMode)
            },
            onDockDragStart = {
                chromeHolder.onChromeInteraction()
                chromeHolder.dismissSurface()
                val vp = viewportSizeHolder.size
                val dockRect = chromeBoundsRegistry.dockRectInRoot
                val origin = chromeBoundsRegistry.canvasOriginInRoot
                dockDragStartCenter = if (dockRect != null) {
                    Offset(dockRect.center.x - origin.x, dockRect.center.y - origin.y)
                } else {
                    Offset(vp.width * 0.5f, vp.height * 0.9f)
                }
                chromeScope.launch { dockDragOffsetAnim.snapTo(Offset.Zero) }
                dockDragTargetAnchor = effectiveAnchor
                isDraggingDock = true
            },
            onDockDragDelta = { delta ->
                val nextOffset = dockDragOffsetAnim.value + delta
                chromeScope.launch { dockDragOffsetAnim.snapTo(nextOffset) }
                val vp = viewportSizeHolder.size
                val currentPos = dockDragStartCenter + nextOffset
                dockDragTargetAnchor = DockDragPolicy.resolveSnapAnchor(
                    releaseX = currentPos.x,
                    releaseY = currentPos.y,
                    viewportWidth = vp.width.toFloat().coerceAtLeast(1f),
                    viewportHeight = vp.height.toFloat().coerceAtLeast(1f),
                )
            },
            onDockDragEnd = {
                val target = dockDragTargetAnchor
                val releasePos = dockDragStartCenter + dockDragOffsetAnim.value
                isDraggingDock = false
                if (target != effectiveAnchor) {
                    val vp = viewportSizeHolder.size
                    val targetRestCenter = when (target) {
                        DockAnchor.BOTTOM -> Offset(vp.width * 0.5f, vp.height * 0.92f)
                        DockAnchor.LEFT -> Offset(vp.width * 0.06f, vp.height * 0.5f)
                        DockAnchor.RIGHT -> Offset(vp.width * 0.94f, vp.height * 0.5f)
                    }
                    val settleStart = if (reducedMotion) {
                        Offset.Zero
                    } else {
                        // Seed a gentle spring impulse from the release vector toward the new docked edge
                        Offset(
                            x = (releasePos.x - targetRestCenter.x).coerceIn(-180f, 180f) * 0.35f,
                            y = (releasePos.y - targetRestCenter.y).coerceIn(-180f, 180f) * 0.35f,
                        )
                    }
                    viewModel.setDockAnchor(target)
                    chromeScope.launch {
                        dockDragOffsetAnim.snapTo(settleStart)
                        dockDragOffsetAnim.animateTo(
                            targetValue = Offset.Zero,
                            animationSpec = ArchMotion.spatialExpressive(reducedMotion),
                        )
                    }
                } else {
                    chromeScope.launch {
                        dockDragOffsetAnim.animateTo(
                            targetValue = Offset.Zero,
                            animationSpec = ArchMotion.spatialExpressive(reducedMotion),
                        )
                    }
                }
            },
            modifier = Modifier
                .align(dockAlignment)
                .then(dockPaddingModifier)
                .graphicsLayer {
                    val dragOff = dockDragOffsetAnim.value
                    when (effectiveAnchor) {
                        DockAnchor.BOTTOM -> translationY = (1f - dockProgress) * retreatDistancePx + dragOff.y
                        DockAnchor.LEFT -> translationX = -(1f - dockProgress) * retreatDistancePx + dragOff.x
                        DockAnchor.RIGHT -> translationX = (1f - dockProgress) * retreatDistancePx + dragOff.x
                    }
                    if (effectiveAnchor == DockAnchor.BOTTOM) {
                        translationX = dragOff.x
                    } else {
                        translationY = dragOff.y
                    }
                    alpha = if (isDraggingDock) 0.92f else dockAlpha.coerceIn(0f, 1f)
                }
                .then(
                    if (!isDockHidden) Modifier.registerChromeBounds(chromeBoundsRegistry, "pen_dock") else Modifier,
                ),
            )
        }

        // Phase 5D Modal Dialogs (Selective Clear, Go to Page, Add to Outline, Toolbar Customization, Sticky Note, Trash Confirm)
        if (showSelectiveClearDialog) {
            SelectiveClearDialog(
                counts = state.selectiveClearCounts,
                onConfirm = { categories ->
                    showSelectiveClearDialog = false
                    viewModel.deleteSpecificItems(categories)
                },
                onDismiss = { showSelectiveClearDialog = false },
            )
        }
        if (showGoToPageDialog) {
            GoToPageDialog(
                currentPageIndex = state.pageIndex,
                pageCount = state.pageCount,
                onJumpToPage = { idx ->
                    showGoToPageDialog = false
                    viewModel.goToPage(idx)
                },
                onDismiss = { showGoToPageDialog = false },
            )
        }
        if (showAddToOutlineDialog) {
            AddToOutlineDialog(
                pageIndex = state.pageIndex,
                onConfirm = { title ->
                    showAddToOutlineDialog = false
                    viewModel.addCurrentPageToOutline(title)
                },
                onDismiss = { showAddToOutlineDialog = false },
            )
        }
        if (showToolbarCustomizationDialog) {
            ToolbarCustomizationDialog(
                customization = state.settings.toolbarCustomization,
                onUpdateCustomization = viewModel::setToolbarCustomization,
                onResetToDefault = viewModel::resetToolbarCustomization,
                onDismiss = { showToolbarCustomizationDialog = false },
            )
        }
        if (showTrashPageConfirmDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showTrashPageConfirmDialog = false },
                title = { androidx.compose.material3.Text("Move Page to Trash?") },
                text = {
                    androidx.compose.material3.Text(
                        "Delete Page ${state.pageIndex + 1} from \"${state.notebookTitle.ifBlank { "this notebook" }}\"?",
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            showTrashPageConfirmDialog = false
                            viewModel.deleteCurrentPage()
                        },
                    ) {
                        androidx.compose.material3.Text("Delete", color = Color(0xFFD32F2F))
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { showTrashPageConfirmDialog = false }) {
                        androidx.compose.material3.Text("Cancel")
                    }
                },
            )
        }
        if (showCreateNotebookSheet) {
            CreateNotebookSheet(
                subjects = allSubjects,
                initialSubjectId = state.activeNotebook?.subjectId,
                initialPaperType = state.effectivePaper,
                initialPaperSize = state.settings.defaultPaperSize,
                initialOrientation = state.settings.defaultPaperOrientation,
                initialTemplate = state.settings.defaultTemplate,
                initialLineSpacingMm = state.settings.defaultLineSpacingMm,
                initialGridSpacingMm = state.settings.defaultGridSpacingMm,
                onDismiss = { showCreateNotebookSheet = false },
                onConfirmCreate = { req ->
                    showCreateNotebookSheet = false
                    viewModel.createNotebookInNewTab(req)
                },
            )
        }

        // Retreated Edge Handle: sits >= 20 dp above navigationBars / gesture bar so it never
        // triggers system Home swipe and remains clearly visible on light & dark paper.
        if (!state.isReadOnlyMode && (isRetreated || handleAlpha > 0.01f)) {
            val handlePadding = when (effectiveAnchor) {
                DockAnchor.BOTTOM -> Modifier
                    .windowInsetsPadding(
                        WindowInsets.navigationBars
                            .union(WindowInsets.mandatorySystemGestures)
                            .only(WindowInsetsSides.Bottom),
                    )
                    .padding(bottom = 22.dp)
                DockAnchor.LEFT -> Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Left))
                    .absolutePadding(left = ArchNoteSpacing.space2)
                DockAnchor.RIGHT -> Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Right))
                    .absolutePadding(right = ArchNoteSpacing.space2)
            }
            RetreatedEdgeHandle(
                anchor = effectiveAnchor,
                onRecall = { chromeHolder.recallDock() },
                modifier = Modifier
                    .align(dockAlignment)
                    .then(handlePadding)
                    .graphicsLayer { alpha = handleAlpha.coerceIn(0f, 1f) }
                    .then(
                        if (isRetreated) Modifier.registerChromeBounds(chromeBoundsRegistry, "edge_handle") else Modifier,
                    ),
            )
        }

        // Non-Blocking Draggable Casio fx-991DEX ClassWiz Engineering Calculator (Zero-IME)
        // Strictly positioned BELOW live measured Top Chrome + 8.dp at highest HUD zIndex(25f).
        run {
            val safeDrawingInsets = WindowInsets.safeDrawing
            val navInsets = WindowInsets.navigationBars
            val gestureInsets = WindowInsets.mandatorySystemGestures
            val safeInsetsPx = SafeInsetsPx(
                left = safeDrawingInsets.getLeft(density, layoutDirection).toFloat(),
                top = safeDrawingInsets.getTop(density).toFloat(),
                right = safeDrawingInsets.getRight(density, layoutDirection).toFloat(),
                bottom = maxOf(
                    safeDrawingInsets.getBottom(density),
                    navInsets.getBottom(density),
                    gestureInsets.getBottom(density),
                ).toFloat(),
            )
            val vp = viewportSizeHolder.size
            val vpW = if (vp.width > 0) vp.width.toFloat() else 1200f
            val vpH = if (vp.height > 0) vp.height.toFloat() else 1600f
            val topClearancePx = with(density) { 8.dp.toPx() }
            val edgeMarginPx = with(density) { 12.dp.toPx() }
            val bottomDockClearPx = if (effectiveAnchor == DockAnchor.BOTTOM && !isDockHidden) {
                with(density) { (ArchNoteSpacing.dockThickness + 20.dp).toPx() }
            } else {
                with(density) { 8.dp.toPx() }
            }
            val leftDockClearPx = if (!classWizOnRight && effectiveAnchor == DockAnchor.LEFT && !isDockHidden) {
                with(density) { (ArchNoteSpacing.dockThickness + 20.dp).toPx() }
            } else {
                edgeMarginPx
            }
            val rightDockClearPx = if (classWizOnRight && effectiveAnchor == DockAnchor.RIGHT && !isDockHidden) {
                with(density) { (ArchNoteSpacing.dockThickness + 20.dp).toPx() }
            } else {
                edgeMarginPx
            }
            val maxPanelHeightPx = ChromeLayoutPolicy.computeFloatingPanelMaxHeight(
                viewportHeight = vpH,
                topChromeBottomPx = effectiveTopChromeBottomPx,
                safeInsets = safeInsetsPx,
                topClearancePx = topClearancePx,
                bottomMarginPx = bottomDockClearPx,
            )
            val maxPanelHeightDp = with(density) { maxPanelHeightPx.toDp() }
            val fallbackW = with(density) { (if (isClassWizMinimized) 150.dp else 376.dp).toPx() }
            val fallbackH = if (isClassWizMinimized) with(density) { 42.dp.toPx() } else maxPanelHeightPx.coerceAtMost(with(density) { 640.dp.toPx() })
            val panelW = if (classWizMeasuredSize.width > 0) classWizMeasuredSize.width.toFloat() else fallbackW
            val panelH = if (classWizMeasuredSize.height > 0) classWizMeasuredSize.height.toFloat() else fallbackH

            val defaultX = if (classWizOnRight) {
                vpW - safeInsetsPx.right - rightDockClearPx - panelW
            } else {
                safeInsetsPx.left + leftDockClearPx
            }
            val defaultY = maxOf(
                safeInsetsPx.top + topClearancePx,
                effectiveTopChromeBottomPx + topClearancePx,
            )
            val clampedRect = ChromeLayoutPolicy.clampFloatingPanelPosition(
                desiredX = defaultX + classWizDragOffset.x,
                desiredY = defaultY + classWizDragOffset.y,
                panelWidth = panelW,
                panelHeight = panelH,
                viewportWidth = vpW,
                viewportHeight = vpH,
                topChromeBottomPx = effectiveTopChromeBottomPx,
                safeInsets = safeInsetsPx,
                topClearancePx = topClearancePx,
                edgeMarginPx = edgeMarginPx,
                bottomMarginPx = bottomDockClearPx,
            )

            AnimatedVisibility(
                visible = isClassWizOpen && !isWritingLocked,
                enter = if (reducedMotion) {
                    fadeIn(ArchMotion.effectsSmooth(reducedMotion = true))
                } else {
                    slideInHorizontally(
                        animationSpec = ArchMotion.spatialExpressive(reducedMotion = false),
                        initialOffsetX = { fullW -> if (classWizOnRight) fullW / 2 else -fullW / 2 },
                    ) + scaleIn(
                        initialScale = 0.92f,
                        transformOrigin = TransformOrigin(if (classWizOnRight) 0.95f else 0.05f, 0.2f),
                        animationSpec = ArchMotion.spatialExpressive(reducedMotion = false),
                    ) + fadeIn(animationSpec = ArchMotion.effectsSmooth(reducedMotion = false))
                },
                exit = if (reducedMotion) {
                    fadeOut(ArchMotion.effectsSmooth(reducedMotion = true))
                } else {
                    slideOutHorizontally(
                        animationSpec = ArchMotion.spatialSnappy(reducedMotion = false),
                        targetOffsetX = { fullW -> if (classWizOnRight) fullW / 2 else -fullW / 2 },
                    ) + scaleOut(
                        targetScale = 0.92f,
                        transformOrigin = TransformOrigin(if (classWizOnRight) 0.95f else 0.05f, 0.2f),
                        animationSpec = ArchMotion.spatialSnappy(reducedMotion = false),
                    ) + fadeOut(animationSpec = ArchMotion.effectsSmooth(reducedMotion = false))
                },
                modifier = Modifier
                    .zIndex(25f)
                    .offset { IntOffset(clampedRect.left.roundToInt(), clampedRect.top.roundToInt()) },
            ) {
            val calcContainerModifier = Modifier
                .onSizeChanged { classWizMeasuredSize = it }
                .heightIn(max = maxPanelHeightDp)
                .registerChromeBounds(chromeBoundsRegistry, "classwiz_panel")

            if (isClassWizMinimized) {
                ClassWizMinimizedChip(
                    onExpand = {
                        chromeHolder.onChromeInteraction()
                        chromeHolder.showTopChrome()
                        isClassWizMinimized = false
                    },
                    onClose = {
                        onSetClassWizOpen(false)
                        isClassWizMinimized = false
                    },
                    modifier = calcContainerModifier,
                )
            } else {
                val canInsert2D = viewModel.buildClassWizInsert2DPayload() != null
                val quickResText = viewModel.buildClassWizQuickResultText()
                ClassWizCalculatorPanel(
                    state = classWizState,
                    canInsert2D = canInsert2D,
                    canInsertResult = quickResText != null,
                    hapticFeedbackEnabled = state.settings.calculatorHapticFeedbackEnabled,
                    onSelectMode = { mode ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizSelectMode(mode)
                    },
                    onKey = { key ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizKey(key)
                    },
                    onFocusCalcSlot = { path, idx ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizFocusCalcSlot(path, idx)
                    },
                    onLoadHistory = { item ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizLoadHistory(item)
                    },
                    onSelectEqnSubMode = { sub ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizSelectEqnSubMode(sub)
                    },
                    onFocusEqnCell = { idx ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizFocusEqnCell(idx)
                    },
                    onFocusTableSlot = { focus ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizFocusTableSlot(focus)
                    },
                    onFocusTableFxSlot = { path, idx ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizFocusTableFxSlot(path, idx)
                    },
                    onSelectConvCategory = { cat ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizSelectConvCategory(cat)
                    },
                    onSelectConvFromUnit = { unit ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizSelectConvFromUnit(unit)
                    },
                    onSelectConvToUnit = { unit ->
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizSelectConvToUnit(unit)
                    },
                    onSwapConvUnits = {
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizSwapConvUnits()
                    },
                    onSendConvToCalc = {
                        chromeHolder.onChromeInteraction()
                        viewModel.onClassWizSendConvToCalc()
                    },
                    onInsert2D = {
                        chromeHolder.onChromeInteraction()
                        viewModel.insertClassWizFormulaCard(getViewportCenterWorld())
                    },
                    onInsertInkResult = {
                        chromeHolder.onChromeInteraction()
                        viewModel.insertClassWizInkResult(getViewportCenterWorld())
                    },
                    onCopyResult = {
                        chromeHolder.onChromeInteraction()
                        quickResText?.let(onCopyText)
                    },
                    onFlipSide = {
                        chromeHolder.onChromeInteraction()
                        classWizOnRight = !classWizOnRight
                        classWizDragOffset = Offset(0f, classWizDragOffset.y)
                    },
                    onMinimize = {
                        chromeHolder.onChromeInteraction()
                        isClassWizMinimized = true
                    },
                    onClose = {
                        onSetClassWizOpen(false)
                        isClassWizMinimized = false
                    },
                    onHeaderDrag = { delta ->
                        chromeHolder.onChromeInteraction()
                        val nextDesiredX = clampedRect.left + delta.x
                        val nextDesiredY = clampedRect.top + delta.y
                        val nextClamped = ChromeLayoutPolicy.clampFloatingPanelPosition(
                            desiredX = nextDesiredX,
                            desiredY = nextDesiredY,
                            panelWidth = panelW,
                            panelHeight = panelH,
                            viewportWidth = vpW,
                            viewportHeight = vpH,
                            topChromeBottomPx = effectiveTopChromeBottomPx,
                            safeInsets = safeInsetsPx,
                            topClearancePx = topClearancePx,
                            edgeMarginPx = edgeMarginPx,
                            bottomMarginPx = bottomDockClearPx,
                        )
                        classWizDragOffset = Offset(
                            x = nextClamped.left - defaultX,
                            y = nextClamped.top - defaultY,
                        )
                    },
                    modifier = calcContainerModifier,
                )
            }
            }
        }
    }
}

@Composable
internal fun Modifier.registerChromeBounds(
    registry: ChromeBoundsRegistry,
    key: String,
): Modifier {
    DisposableEffect(registry, key) {
        onDispose { registry.remove(key) }
    }
    return this.onGloballyPositioned { coords ->
        registry.update(key, coords.boundsInRoot())
    }
}

private class ViewportSizeHolder {
    var size: IntSize by mutableStateOf(IntSize.Zero)
}

@Composable
private fun OfflineMathModelBanner(
    state: EditorChromeUiState,
    chromeHolder: ChromeStateHolder,
    chromeBoundsRegistry: ChromeBoundsRegistry,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val status = state.mathModelStatus
    val visible = state.workspaceMode == WorkspaceMode.ENGINEERING &&
        state.settings.autoMathSolverEnabled &&
        status != MathModelStatus.Ready &&
        !state.isMathBannerDismissedForSession &&
        !state.isWritingLockActive &&
        chromeHolder.activeSurface == null &&
        chromeHolder.dockVisibility == DockVisibility.VISIBLE &&
        state.editingTextBox == null &&
        state.croppingImage == null &&
        state.mathSuggestion == null &&
        state.transientMessage == null

    if (!visible) return

    val colors = LocalArchNoteColors.current
    val isDownloading = status == MathModelStatus.Downloading
    val statusLabel = when (status) {
        MathModelStatus.NotDownloaded -> "Offline Math Solver Model (~20 MB)"
        MathModelStatus.Downloading -> "Downloading offline math model…"
        is MathModelStatus.Error -> status.message
        MathModelStatus.Ready -> ""
    }

    ArchNoteGlassSurface(
        modifier = Modifier
            .zIndex(12f)
            .registerChromeBounds(chromeBoundsRegistry, "math_model_banner"),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover,
        elevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = ArchNoteIcons.MathEquals,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = statusLabel,
                style = ArchNoteTypography.labelMedium,
                color = colors.onSurface,
                maxLines = 1,
            )
            if (!isDownloading) {
                val actionShape = RoundedCornerShape(ArchNoteRadius.radiusSm)
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(actionShape)
                        .background(colors.primaryContainer, actionShape)
                        .border(1.dp, colors.primary, actionShape)
                        .clickable(onClick = onDownload)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = ArchNoteIcons.Download,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (status is MathModelStatus.Error) "Retry" else "Download",
                        style = ArchNoteTypography.labelSmall,
                        color = colors.onPrimaryContainer,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Close,
                    contentDescription = "Dismiss offline math banner",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun CompactPageHudPill(
    pageIndex: Int,
    pageCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier
            .height(34.dp)
            .tactilePress(scale = 0.94f),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover.copy(alpha = 0.86f),
        elevation = 6.dp,
    ) {
        Box(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${pageIndex + 1} of ${pageCount.coerceAtLeast(1)}",
                style = ArchNoteTypography.labelMedium,
                color = colors.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun CompactZoomHudPill(
    cameraState: CameraState,
    onZoomStep: (Float) -> Unit,
    onResetFitWidth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val zoomPercent by remember(cameraState) {
        derivedStateOf { (cameraState.zoom * 100f).roundToInt() }
    }
    ArchNoteGlassSurface(
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusXl),
        surfaceColor = colors.surfacePopover.copy(alpha = 0.86f),
        elevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onZoomStep(0.85f) },
                contentAlignment = Alignment.Center,
            ) {
                Text("−", style = ArchNoteTypography.labelLarge, color = colors.onSurface)
            }
            Box(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onResetFitWidth)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$zoomPercent%",
                    style = ArchNoteTypography.labelMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onZoomStep(1.18f) },
                contentAlignment = Alignment.Center,
            ) {
                Text("+", style = ArchNoteTypography.labelLarge, color = colors.onSurface)
            }
            Box(
                modifier = Modifier
                    .size(width = 1.dp, height = 16.dp)
                    .background(colors.outlineHairline),
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { cameraState.toggleZoomLock() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (cameraState.isZoomLocked) ArchNoteIcons.Lock else ArchNoteIcons.LockOpen,
                    contentDescription = if (cameraState.isZoomLocked) "Unlock zoom" else "Lock zoom",
                    tint = if (cameraState.isZoomLocked) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

/**
 * Tiny unobtrusive top-center grab indicator pill (`48×16 dp`, palm-rejected) shown when the
 * Editor Top Chrome is auto-hidden by stylus writing. Restores Top Chrome smoothly on a single
 * crisp stylus or fingertip tap while strictly rejecting palm rests (`touchMajor > 14 mm`).
 */
@Composable
private fun TopChromeRevealPill(
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val context = LocalContext.current
    val xdpi = remember(context) { context.resources.displayMetrics.xdpi.takeIf { it > 0f } ?: 264f }
    val latestOnReveal by androidx.compose.runtime.rememberUpdatedState(onReveal)

    Box(
        modifier = modifier
            .size(width = 48.dp, height = 16.dp)
            .clip(CircleShape)
            .background(colors.surfacePopover.copy(alpha = 0.72f))
            .border(1.dp, colors.outlineHairline, CircleShape)
            .semantics { contentDescription = "Show Top Bar" }
            .pointerInput(xdpi) {
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val downChange = downEvent.changes.firstOrNull { !it.previousPressed && it.pressed } ?: continue
                        val me = downEvent.motionEvent
                        val touchMajorMm = if (me != null && xdpi > 0f && me.pointerCount > 0) {
                            val idx = me.findPointerIndex(downChange.id.value.toInt()).let {
                                if (it in 0 until me.pointerCount) it else me.actionIndex.coerceIn(0, me.pointerCount - 1)
                            }
                            val px = me.getTouchMajor(idx)
                            if (px > 0f) (px / xdpi) * 25.4f else 0f
                        } else {
                            0f
                        }
                        val isCanceled = me != null && (
                            me.actionMasked == MotionEvent.ACTION_CANCEL ||
                                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    (me.flags and MotionEvent.FLAG_CANCELED) != 0)
                            )
                        downChange.consume()
                        if (!WritingLockPolicy.shouldUnlockPillAcceptPointer(downChange.type, touchMajorMm, isCanceled)) {
                            continue
                        }
                        val downPos = downChange.position
                        val pointerId = downChange.id
                        var rejected = false
                        while (true) {
                            val nextEvent = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = nextEvent.changes.firstOrNull { it.id == pointerId } ?: break
                            ch.consume()
                            val moveMe = nextEvent.motionEvent
                            val moveCanceled = moveMe != null && (
                                moveMe.actionMasked == MotionEvent.ACTION_CANCEL ||
                                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        (moveMe.flags and MotionEvent.FLAG_CANCELED) != 0)
                                )
                            if (moveCanceled) {
                                rejected = true
                                break
                            }
                            if (!ch.pressed) {
                                val dx = ch.position.x - downPos.x
                                val dy = ch.position.y - downPos.y
                                if (!rejected && kotlin.math.hypot(dx.toDouble(), dy.toDouble()) <= 44.0) {
                                    latestOnReveal()
                                }
                                break
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(22.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(colors.onSurfaceVariant.copy(alpha = 0.72f)),
        )
    }
}

@Composable
private fun DockDropZonePreview(
    anchor: DockAnchor,
    isHighlighted: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
    val isVertical = anchor == DockAnchor.LEFT || anchor == DockAnchor.RIGHT
    val shape = RoundedCornerShape(ArchNoteRadius.radiusXl)
    val bgColor by animateColorAsState(
        targetValue = if (isHighlighted) accentColor.copy(alpha = 0.26f) else Color(0x22808080),
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "dockZoneBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isHighlighted) accentColor else Color(0x55808080),
        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
        label = "dockZoneBorder",
    )
    val zoneScale by animateFloatAsState(
        targetValue = if (isHighlighted && !reducedMotion) 1.04f else 1f,
        animationSpec = ArchMotion.spatialSnappy(reducedMotion),
        label = "dockZoneScale",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = zoneScale
                scaleY = zoneScale
            }
            .size(
                width = if (isVertical) 56.dp else 280.dp,
                height = if (isVertical) 240.dp else 56.dp,
            )
            .clip(shape)
            .background(bgColor)
            .border(width = if (isHighlighted) 2.dp else 1.dp, color = borderColor, shape = shape),
    )
}

/**
 * Minimal translucent unlock pill (`🔓`, 36.dp, ~45% alpha) shown exclusively in the top-right
 * corner during Manual Writing Lock ("Paper & Stylus Only").
 * Rejects palm hits (`touchMajor > 14 mm`) and `FLAG_CANCELED`; unlocks cleanly on stylus
 * or crisp fingertip tap.
 */
@Composable
private fun WritingLockUnlockPill(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val context = LocalContext.current
    val xdpi = remember(context) { context.resources.displayMetrics.xdpi.takeIf { it > 0f } ?: 264f }
    val latestOnUnlock by androidx.compose.runtime.rememberUpdatedState(onUnlock)

    ArchNoteGlassSurface(
        modifier = modifier
            .size(38.dp)
            .graphicsLayer { alpha = 0.54f }
            .tactilePress(scale = 0.90f)
            .semantics { contentDescription = "Unlock Writing Lock" }
            .pointerInput(xdpi) {
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val downChange = downEvent.changes.firstOrNull { !it.previousPressed && it.pressed } ?: continue
                        val me = downEvent.motionEvent
                        val touchMajorMm = if (me != null && xdpi > 0f && me.pointerCount > 0) {
                            val idx = me.findPointerIndex(downChange.id.value.toInt()).let {
                                if (it in 0 until me.pointerCount) it else me.actionIndex.coerceIn(0, me.pointerCount - 1)
                            }
                            val px = me.getTouchMajor(idx)
                            if (px > 0f) (px / xdpi) * 25.4f else 0f
                        } else {
                            0f
                        }
                        val isCanceled = me != null && (
                            me.actionMasked == MotionEvent.ACTION_CANCEL ||
                                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    (me.flags and MotionEvent.FLAG_CANCELED) != 0)
                            )
                        downChange.consume()
                        if (!WritingLockPolicy.shouldUnlockPillAcceptPointer(downChange.type, touchMajorMm, isCanceled)) {
                            continue
                        }
                        val downPos = downChange.position
                        val pointerId = downChange.id
                        var rejected = false
                        while (true) {
                            val nextEvent = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = nextEvent.changes.firstOrNull { it.id == pointerId } ?: break
                            ch.consume()
                            val moveMe = nextEvent.motionEvent
                            val moveCanceled = moveMe != null && (
                                moveMe.actionMasked == MotionEvent.ACTION_CANCEL ||
                                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        (moveMe.flags and MotionEvent.FLAG_CANCELED) != 0)
                                )
                            if (moveCanceled) {
                                rejected = true
                                break
                            }
                            if (!ch.pressed) {
                                val dx = ch.position.x - downPos.x
                                val dy = ch.position.y - downPos.y
                                if (!rejected && dx * dx + dy * dy <= (28f * density) * (28f * density)) {
                                    latestOnUnlock()
                                }
                                break
                            }
                        }
                    }
                }
            },
        shape = CircleShape,
        surfaceColor = colors.surfacePopover,
        elevation = 8.dp,
        consumePointers = false,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = ArchNoteIcons.LockOpen,
                contentDescription = "Unlock Writing Lock",
                tint = colors.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * [ActivityResultContracts.TakePicture] subclass that explicitly sets `ClipData` and both
 * `FLAG_GRANT_READ_URI_PERMISSION` and `FLAG_GRANT_WRITE_URI_PERMISSION` on the camera capture
 * intent, complying with Android 17's restriction on implicit `EXTRA_OUTPUT` URI grants.
 */
internal class ExplicitGrantTakePictureContract : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: Context, input: Uri): Intent =
        super.createIntent(context, input).apply {
            clipData = ClipData.newRawUri(null, input)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
}
