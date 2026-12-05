---
name: compose-expert
description: >-
  Enforces strict Jetpack Compose performance, architecture, and adaptive UI rules
  for 120Hz stylus-driven Android tablet drawing applications. Use this skill whenever
  designing, writing, or reviewing Compose UI, state holders, ViewModels, canvas
  rendering, gestures, or Material 3 tablet layouts.
---

# Jetpack Compose Expert — Tablet Drawing & 120Hz Stylus Performance

Strict engineering rules for building low-latency, jank-free Jetpack Compose tablet drawing apps (8.33 ms frame budget at 120Hz).

---

## 1. Stability & Immutability

1. **Immutable UI State Models**:
   - Declare all UI state classes as `data class` with exclusively `val` properties. Never expose `var` properties, `MutableList`, `MutableSet`, `MutableMap`, or `ArrayList` across state boundaries.
   - Prefer `kotlinx.collections.immutable` (`ImmutableList`, `PersistentList`, `ImmutableSet`) for stroke lists, layer stacks, and tool palettes so structural updates are `O(1)`/`O(log N)` and Compose can verify stability without defensive copies.
2. **Explicit `@Immutable` and `@Stable` Contracts**:
   - Annotate domain and UI state wrappers containing third-party or multi-module types (e.g., `androidx.ink.strokes.Stroke`, `Brush`, `Matrix` snapshots) with `@Immutable` (if never mutated after construction) or `@Stable` (if mutations notify Compose).
   - Verify no `var` backed outside Snapshot `MutableState` exists inside a `@Stable` class.
3. **Lambda & Callback Stability**:
   - Pass method references (`viewModel::onBrushSelected`) or stable state-holder callbacks rather than inline lambdas capturing unstable references.
   - Inside long-lived `pointerInput(Unit)` blocks, read changing callbacks or configuration via `rememberUpdatedState` instead of restarting the pointer input coroutine mid-gesture.

---

## 2. Zero Unnecessary Recompositions During 120Hz Stylus Input

1. **Strict Wet vs. Dry Ink Isolation**:
   - **Never** route per-event 120Hz/240Hz `MotionEvent` stylus coordinates through `ViewModel` `StateFlow` or Compose `mutableStateOf` that triggers Composition.
   - Keep active stroke rendering in the dedicated low-latency wet-ink layer (`InProgressStrokes`). Only commit finalized `Stroke` batches to `ViewModel` state on stroke completion (`onStrokesFinished`).
2. **Defer State Reads to Layout & Draw Phases**:
   - **Pan / Zoom / Tilt Camera**: Apply viewport transforms inside `Modifier.graphicsLayer { ... }` (for UI overlays) or directly inside the `Canvas` / `drawWithContent` draw lambda using lambda-based state reads—never read pan/zoom `Float`/`Offset` values directly inside the `@Composable` function body.
   - **Eraser Cursor & Selection Overlays**: Render high-frequency pointer indicators via `Modifier.drawWithContent` or a dedicated lightweight overlay `Canvas` reading `State<Offset>` inside the draw scope, skipping Composition and Layout entirely.
   - **Positional Offsets**: Use `Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }` instead of `Modifier.offset(x.dp, y.dp)`.
3. **Scope Isolation (Chrome vs. Canvas)**:
   - Split `DrawingSurface` (wet/dry ink canvas) and `DrawingToolbox` / `TopBar` into sibling composables that read only the narrow slices of state they require.
   - Changing brush color, toggling tool popovers, or updating `canUndo`/`canRedo` must **never** cause the dry-ink `Canvas` to re-render if `strokes` and `cameraTransform` have not changed.
4. **Zero Allocations in the Draw Loop**:
   - Hoist and `remember` `CanvasStrokeRenderer.create()`, `android.graphics.Matrix`, `Path`, `Paint`, and `MutableParallelogram` outside `onDraw`.
   - Use `Modifier.drawWithCache` for grid/paper backgrounds (dot grid, isometric, architectural graph lines) so `Path` or shader objects rebuild only when canvas size or zoom threshold changes.
   - Use `derivedStateOf` whenever converting high-frequency continuous state (zoom scale, scroll offset) into coarse UI state (zoom badge text, reset-zoom button visibility).

---

## 3. Material 3 Adaptive Tablet Layouts

1. **Window Size Classes & Adaptive Scaffolds**:
   - Base all layout decisions on `currentWindowAdaptiveInfo().windowSizeClass` (`androidx.compose.material3.adaptive`)—never hardcode `Configuration.screenWidthDp` breakpoints or lock screen orientation.
   - Use `SupportingPaneScaffold` or `NavigableListDetailPaneScaffold` for multi-pane workflows (e.g., notebook/layer browser + primary drawing canvas + inspector pane) so split-screen, desktop windowing, and foldable tabletop postures degrade gracefully to sheets/drawers on compact widths.
2. **Canvas-First Ergonomics & Tool Palettes**:
   - Maximize unobstructed canvas space on Expanded/Medium widths: use compact floating or dockable Material 3 `Surface` toolbars (`NavigationRail` / `FloatingToolbar` / anchored popovers) rather than full-width bottom bars that interfere with palm rest.
   - Support left/right-handed toolbar docking and apply `Modifier.systemGestureExclusion` selectively on edge-docked canvas controls to prevent accidental back-swipe triggers during stylus strokes.
3. **Insets & Viewport Stability**:
   - Draw the canvas edge-to-edge behind system bars while padding floating HUD/toolbars with `WindowInsets.safeDrawing` / `WindowInsets.ime`. Opening a rename dialog or text tool IME must never resize or jump the underlying canvas coordinate space.

---

## 4. Clean MVVM & Unidirectional Data Flow (UDF)

1. **Single Immutable State Stream**:
   - Each screen's `ViewModel` exposes a single `StateFlow<ScreenUiState>` (or cleanly partitioned `uiState` + canvas `strokesState` when update cadences differ drastically), collected in Compose exclusively with `collectAsStateWithLifecycle()`.
   - UI components are stateless: `(state: UiState, onEvent: (UiEvent) -> Unit)`. State flows down; sealed `UiEvent` intents flow up.
2. **Main-Thread Safety (8.33 ms Budget)**:
   - The Main thread is reserved strictly for input dispatch and frame rendering.
   - Offload stroke serialization (`StrokeInputBatch` encoding/decoding), Room database writes, undo/redo snapshot persistence, PDF/PNG rendering, and spatial hit-testing over large stroke counts to `Dispatchers.Default` (CPU-bound geometry) or `Dispatchers.IO` (disk I/O).
3. **Predictable History & State Updates**:
   - Update `StateFlow` atomically via `_uiState.update { current -> ... }`.
   - Keep undo/redo stacks in the `ViewModel` (or domain state holder) storing lightweight immutable `Stroke` references—never store full-canvas bitmaps in memory for history.
