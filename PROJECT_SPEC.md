# ArchNote — Project Specification

> **Status:** Binding blueprint · **Version:** 1.0 · **Date:** 2026-12-05
> **Companion:** [`DESIGN_SYSTEM.md`](DESIGN_SYSTEM.md) governs all visual/UX behavior; this document governs architecture, data, and delivery. If the two conflict, implementation stops and the conflict is resolved by amending one document (version bump) — never in code.
> **Engineering skills that are binding:** `.agent/skills/android-ink/*` (Ink API usage, MVVM/undo/eraser, custom brushes) and `.agent/skills/compose-expert/SKILL.md` (120 Hz Compose rules). Where this spec is silent, those skills decide.
>
> **Normative language:** MUST / MUST NOT / SHOULD / MAY as in RFC 2119.

---

## 1. Product Definition

### 1.1 User & Context
One Architecture & Civil Engineering student, daily, on a stylus tablet, for the whole degree (multi-year archive). Subjects: Technische Mechanik (TM), Baustoffkunde, Geometrie, Physik, theoretical lectures, languages (Arabic, English, German).

### 1.2 Goals
1. Writing feels like paper: wet ink tracks the nib with front-buffered low latency; palms and fingers never draw.
2. Engineering-grade drawing: DIN line widths, ruler with angle snapping, editable shapes, statics stamps.
3. Inline offline intelligence: `=` math solving, shape snapping, scribble erase, auto-filing, 3-language handwriting search.
4. Long-term trust: a note written today opens identically years later; one-tap local backup.

### 1.3 Non-Goals (v1)
Cloud sync, accounts, collaboration, sharing links, AI chat/summaries, cloud OCR, ads, analytics, crash-reporting SDKs, phone layouts below 600 dp as a design target (they degrade gracefully only), partial-stroke (pixel) erasing (ADR-07).

### 1.4 Privacy & Network Policy
- The **only** network use is the one-time download of ML Kit Digital Ink models (`en-US`, `de-DE`, `ar`) through `RemoteModelManager`, Wi-Fi-only by default, user-initiated in onboarding or Settings. All recognition inference is on-device.
- `INTERNET` permission exists solely for that download. A Gradle dependency guard (`:build-logic` task `verifyNoTelemetry`) fails the build if any of these group IDs appear in the runtime classpath: `com.google.firebase`, `com.google.android.gms:play-services-analytics`, `io.sentry`, `com.crashlytics`, `com.amplitude`, `com.mixpanel`.
- No content ever leaves the device except through explicit user actions (Share/Export/Backup via Storage Access Framework).

---

## 2. Tech Stack

### 2.1 Platform
| Item | Value | Rationale |
|---|---|---|
| Language | Kotlin (K2), JVM target 17 | Required by AGP / Ink skill |
| UI | Jetpack Compose + Material 3 + `material3-adaptive` | Tablet-first adaptive layouts |
| `minSdk` | **29** | Ink requires ≥ 26; 29 guarantees the front-buffered low-latency rendering path used by `InProgressStrokes` |
| `targetSdk` / `compileSdk` | **36** | Current Play requirement |
| Architecture | Clean Architecture + MVVM + UDF, multi-module | §3 |
| DI | Hilt (KSP, **no kapt anywhere**) | |
| Persistence | Room + KSP, Preferences DataStore | §5 |
| Async | Kotlin Coroutines + Flow; injected dispatchers | |
| Background | WorkManager (+ `hilt-work`) | Recognition indexing |

### 2.2 Dependency Versions
Versions live **only** in `gradle/libs.versions.toml`. At Phase 1 bootstrap every library is pinned to the newest **stable** release available on that day, with these hard pins / floors:

| Library | Coordinates | Version rule |
|---|---|---|
| Ink (all modules) | `androidx.ink:ink-authoring`, `ink-authoring-android`, `ink-authoring-compose`, `ink-brush`, `ink-brush-compose`, `ink-geometry`, `ink-geometry-compose`, `ink-nativeloader`, `ink-rendering`, `ink-strokes`, `ink-storage` | **Exactly `1.0.0`**, single `ink` version ref. Build task `verifyInkVersions` fails if any resolved `androidx.ink:*` ≠ `1.0.0`. |
| Motion prediction | `androidx.input:input-motionprediction` | ≥ `1.0.1` (mandatory per Ink skill) |
| Graphics core | `androidx.graphics:graphics-core` | transitive via Ink; not overridden |
| ML Kit Digital Ink | `com.google.mlkit:digital-ink-recognition` | ≥ `19.0.0` |
| Math | `org.mariuszgromada.math:MathParser.org-mXparser` | **Exactly `6.1.0`** (dual license: free for non-commercial/personal use — ArchNote is personal; re-evaluate before any distribution) |
| PDF processing | `com.tom-roush:pdfbox-android` | ≥ `2.0.27.0` (Apache-2.0) — ADR-08 |
| Immutable collections | `org.jetbrains.kotlinx:kotlinx-collections-immutable` | ≥ `0.3.8` |
| Serialization | `kotlinx-serialization-json` + `kotlinx-serialization-cbor` | matching Kotlin |
| Room | `androidx.room:*` | ≥ `2.7.0` |
| Hilt | `com.google.dagger:hilt-android` | ≥ `2.55` |
| Navigation | `androidx.navigation:navigation-compose` (type-safe routes) | ≥ `2.8.0` |
| Testing | JUnit4, Truth, Turbine, Robolectric, Roborazzi, Compose UI Test, Macrobenchmark, Baseline Profile plugin, Room `MigrationTestHelper` | stable |
| Static analysis | Spotless (ktlint), Detekt (+ custom rules §6.6), Android Lint (warnings-as-errors for `NewApi`, `UnsafeOptInUsageError`) | stable |

**Forbidden:** kapt, `annotationProcessor`, RxJava, Gson/Moshi for brush data, any cloud AI SDK, Coil/Glide (own decoders suffice), live-blur libraries (DESIGN_SYSTEM P-3).

---

## 3. Architecture

### 3.1 Layers (per feature)
```
UI (Compose, stateless)  ──events──▶  ViewModel (StateFlow<UiState>, sealed UiEvent)
                                         │
                                         ▼
                               Domain (UseCases, Repository interfaces, models)
                                         │
                                         ▼
                 Data (Repository impls, Room DAOs, file store, ML Kit, PDF, mXparser adapters)
```
Rules (enforced by module boundaries, not convention):
- UI depends on ViewModel contracts only. ViewModels depend on domain use cases / repository **interfaces** only.
- Domain has **no Android framework types** (`Context`, `View`, `Uri`, `Bitmap`). Exception ADR-05: domain MAY reference immutable `androidx.ink` value types (`Stroke`, `Brush`, `ImmutableBox`, `ImmutableVec`, `StrokeInputBatch`) because wrapping them would duplicate native memory.
- Pure algorithms (scribble/shape detection, math normalization, organizer scoring, Arabic/German text normalization) live in **pure JVM modules** so they are host-testable without the Ink native library.

### 3.2 Module Graph
```mermaid
graph TD
    app[":app"] --> fCanvas[":feature:canvas"]
    app --> fLibrary[":feature:library"]
    app --> fSearch[":feature:search"]
    app --> fSettings[":feature:settings"]
    app --> fBackup[":feature:backup"]
    fCanvas --> cInk[":core:ink"]
    fCanvas --> cDomain[":core:domain"]
    fCanvas --> cDesign[":core:designsystem"]
    fCanvas --> cRecog[":core:recognition"]
    fCanvas --> cMath[":core:math"]
    fCanvas --> cPdf[":core:pdf"]
    fLibrary --> cDomain
    fLibrary --> cDesign
    fSearch --> cDomain
    fSearch --> cDesign
    fSettings --> cDomain
    fSettings --> cDesign
    fBackup --> cDomain
    fBackup --> cDesign
    cInk --> cSketch[":core:sketch (JVM)"]
    cInk --> cModel[":core:model (JVM)"]
    cDomain --> cModel
    cData[":core:data"] --> cDomain
    cData --> cDatabase[":core:database"]
    cData --> cInk
    cData --> cRecog
    cData --> cPdf
    cRecog --> cText[":core:text (JVM)"]
    cMath --> cText
    app --> cData
    cDomain --> cCommon[":core:common"]
    tools[":tools:brushgen (never shipped)"]
```

| Module | Type | Responsibility |
|---|---|---|
| `:app` | Android app | `MainActivity`, `QuickNoteActivity`, NavHost, Hilt entry, Baseline Profile consumer |
| `:core:common` | JVM | `DispatcherProvider` qualifiers (`@IoDispatcher`, `@DefaultDispatcher`), `UuidV7`, `Result` helpers, `Clock` |
| `:core:model` | JVM | Enums & value models: `BrushKind`, `LineStyle`, `PaperType`, `TemplateType`, `WorkspaceMode`, `ShapeKind`, `StampKind`, `SubjectId`… |
| `:core:sketch` | JVM | Point-array geometry: scribble detector, shape classifier & fitter, RDP, ISO dash math, stamp primitive definitions |
| `:core:text` | JVM | Unicode normalization (Arabic, German), bidi paragraph detection helpers, math token normalizer, keyword matching |
| `:core:ink` | Android lib | `BrushRegistry`, `StrokeCodec`, `GeometryStrokeFactory`, `DisplayInkMapper`, `InputRouter`, `DrawingSurface`, `DryInkRenderer`, `SpatialIndex`, `AppTextureBitmapStore` |
| `:core:domain` | Android lib (no framework types) | Domain models (`CanvasObject` hierarchy, `PageContent`), repository interfaces, use cases |
| `:core:database` | Android lib | Room `ArchNoteDatabase`, entities, DAOs, converters, migrations, exported schemas |
| `:core:data` | Android lib | Repository implementations, `PageWriteQueue`, `MediaStore` (internal file store), backup engine |
| `:core:recognition` | Android lib | ML Kit model manager, `HandwritingRecognizer`, line segmentation, indexing worker |
| `:core:math` | Android lib (JVM-testable core) | `MathEngine` (mXparser wrapper), triangle & force solvers |
| `:core:pdf` | Android lib | `PdfPageTileRenderer` (`PdfRenderer`), `PdfTextExtractor` & `AnnotatedPdfExporter` (PdfBox-Android) |
| `:core:designsystem` | Android lib | Tokens (DESIGN_SYSTEM §2–7), theme, glass surfaces, dock, popover host, icons, fonts |
| `:feature:canvas` | Android lib | Editor screen, `EditorViewModel`, `ChromeStateHolder`, tools, dock |
| `:feature:library` | Android lib | Subjects, notebooks grid, Inbox, Quick Note entry |
| `:feature:search` | Android lib | Search UI over FTS |
| `:feature:settings` | Android lib | Settings, model downloads, organizer keywords |
| `:feature:backup` | Android lib | Backup/restore flows |
| `:tools:brushgen` | Android test-only module | Generates `.brush` assets (ADR-01); not a dependency of `:app` |
| `:benchmark` | Macrobenchmark | Frame timing, startup, Baseline Profile generation |
| `:build-logic` | Gradle included build | Convention plugins: `archnote.android.application`, `.library`, `.feature`, `.compose`, `.hilt`, `.room`, `.jvm` + verification tasks |

Feature modules MUST NOT depend on each other. Cross-feature navigation uses type-safe route objects declared in `:app`.

### 3.3 State Management Contract (from compose-expert skill)
- One `StateFlow<XUiState>` per screen (plus a separately partitioned `StateFlow<PageRenderState>` in the editor because its cadence differs), collected with `collectAsStateWithLifecycle()`.
- UI state classes: `@Immutable data class`, `val` only, `ImmutableList`/`PersistentList` collections.
- Updates via `_state.update { }` only.
- **Per-event stylus data NEVER enters a `StateFlow` or Compose state.** Only finished strokes cross into the ViewModel (`onStrokesFinished`).
- Chrome state (`ChromeState`: active surface, dock visibility, pin, mode) is a `@Stable` state holder in the UI layer, separate from page content, so chrome changes never invalidate the dry-ink canvas (DESIGN_SYSTEM P-1).

### 3.4 Architecture Decision Records (summary)

| ID | Decision | Consequence |
|---|---|---|
| **ADR-01** | Runtime pinned to `androidx.ink 1.0.0` stable. Fountain, Ballpoint, Fineliner, Highlighter, Dashed use `StockBrushes`. Graphite (tilt + texture), Dotted, Dash-Dot use **pre-serialized `.brush` assets** decoded with `BrushFamily.decode` under `@OptIn(ExperimentalInkCustomBrushApi::class)` — the only custom-brush path in 1.0.0. Assets are produced by `:tools:brushgen`, an isolated instrumented-test module that depends on the **earliest** `1.1.0-alpha` that has public programmatic `BrushFamily` constructors, and writes files to `core/ink/src/main/assets/brushes/`. | A CI test (`BrushAssetDecodeTest`, instrumented, on the 1.0.0 runtime) MUST decode every asset. If an asset cannot be decoded by 1.0.0, its registry entry falls back (Graphite → `marker` with hardness color at 85 % alpha; Dotted/Dash-Dot → `dashedLine`) and the owner is asked whether to move to the next stable Ink release. |
| ADR-02 | **World unit = 0.1 mm.** A4 portrait = 2100 × 2970 units; `strokeUnitLengthCm = 0.01`. | Pen widths are physical; PDF export is a pure scale (1 unit = 72/254 pt). |
| ADR-03 | One Room row **per canvas object** (not one blob per page). | Incremental saves, O(changed) writes, per-object search/selection, crash-safe. |
| ADR-04 | Primary keys: **UUIDv7 as TEXT** for all user content (time-sortable, merge-safe for backups/clipboard). FTS-backed tables use INTEGER rowids. | |
| ADR-05 | Domain may reference immutable Ink value types. | Domain module is an Android library without framework types. |
| **ADR-06** | Palm rejection & tool routing via a top **`InputRouter`** layer using sibling fall-through (`pointerInputWithSiblingFallthrough` pattern from the Ink skill's persistence-and-advanced reference): only stylus pointers assigned to inking fall through to `InProgressStrokes`. | Validated by **Spike S-1** at Phase 1 start. Fallback F-1: wrap `InProgressStrokesView` in `AndroidView` and drive `startStroke/addToStroke/finishStroke/cancelStroke` explicitly from the router (documented, recorded exception to the skill's "no View API" rule). |
| ADR-07 | Eraser removes **whole objects** (geometry intersection). | Matches Ink 1.0.0 capabilities; partial erase deferred. |
| ADR-08 | PdfBox-Android added for PDF text extraction (organizer/search on API < 35) and source-preserving annotated export. | +~6 MB APK; rendering for display still uses platform `PdfRenderer`. |
| ADR-09 | Vector shapes, stamps, ruler lines are rendered by **synthesizing `Stroke`s** from parametric geometry (`GeometryStrokeFactory`) — the parametric model is the source of truth, the stroke is a derived render/hit-test artifact. | One renderer (`CanvasStrokeRenderer`), mesh-based hit testing, vector PDF export, consistent pen look. |
| ADR-10 | Network solely for ML Kit model download (§1.4). | |
| ADR-11 | Scribble and shape recognition are **geometric heuristics** (`:core:sketch`), not ML. | Deterministic, instant, host-testable, 100 % offline. |
| ADR-12 | Math: ML Kit `en-US` recognizer → `:core:text` token normalizer → mXparser in **DEGREES** mode. | No math-specific model exists offline in ML Kit; normalizer handles operator glyphs and German decimal comma. |

---

## 4. Ink Engine Architecture (`:core:ink`)

### 4.1 Coordinate Spaces
| Space | Unit | Notes |
|---|---|---|
| World (page) | 0.1 mm | Origin top-left of page; all persisted geometry |
| Screen | px | `worldToScreen = translate(pan) · scale(zoom · pxPerUnit)`; `pxPerUnit = displayXdpi / 254` so **zoom 100 % = true physical size** |
| Stroke | = world | `strokeToWorldTransform = identity` for all persisted strokes |

`InProgressStrokes` receives `pointerEventToWorldTransform` = inverse of `worldToScreen` (Compose `Matrix`), recomputed only when the camera settles or changes (read via lambda/state in draw phase, never in composition body).

Zoom range 50 %–600 %. Pages lay out in a vertical continuous column with 24 dp gaps (DESIGN_SYSTEM §3.1); each page has its own world space, mapped by page offset.

### 4.2 Render Layer Stack (bottom → top)
| # | Layer | Implementation |
|---|---|---|
| 0 | Desk | `Modifier.background(desk)` |
| 1 | Paper color | per page rect |
| 2 | Template | `drawWithCache` path/shader, LOD (DESIGN_SYSTEM P-4) |
| 3 | PDF page | tiles from `PdfPageTileRenderer` |
| 4 | Images | `ImageBitmap` with crop clip |
| 5 | Highlighter strokes | separate offscreen layer, composited `BlendMode.Multiply` (light paper) / `BlendMode.Screen` (Smart Dark) |
| 6 | Ink objects | strokes, shapes, stamps, text boxes, math results — interleaved by `zIndex` |
| 7 | Selection overlay | lasso path, bounds, handles (draw scope state reads) |
| 8 | Tool previews | ruler-captured and snap-preview strokes via `InProgressStroke` + `CanvasStrokeRenderer.draw(canvas, inProgressStroke, transform)` |
| 9 | Wet ink | `InProgressStrokes` composable (front-buffered) |
| 10 | Ruler | ruler body overlay |
| 11 | Chrome | dock, top bar, popovers, edge handle |

Wet highlighter strokes render at their translucent alpha on layer 9 during the stroke and drop into layer 5 on finish; the handoff MUST be flicker-free (pending buffer, §4.5).

### 4.3 `InputRouter` (palm rejection & tool dispatch)
Top-level pointer layer over the canvas. Classification at pointer `DOWN`:

| Pointer | Condition | Route |
|---|---|---|
| `PointerType.Stylus` / `Eraser` | always first | `ChromeState.dismissActiveSurface()` (DESIGN_SYSTEM Z-2, not consumed), start retreat debounce (R-1) |
| Stylus | eraser end, or barrel button (`BUTTON_STYLUS_PRIMARY`) held | `EraserController` (consume) |
| Stylus | within ruler capture zone (24 dp from active edge) | `RulerStrokeController` (consume) |
| Stylus | tool = Lasso / Text / Stamp placement / Image | respective controller (consume) |
| Stylus | tool = Pen / Highlighter | **fall through** to `InProgressStrokes`; `HoldObserver` watches in `Initial` pass without consuming (hold-to-snap, Phase 2) |
| `PointerType.Touch` | any stylus down, or < 500 ms since last stylus up ("stylus grace window") | **ignored** for the pointer's lifetime |
| Touch | contact `touchMajor` ≥ 12 mm (from `PointerEvent.motionEvent` + `xdpi`), or OS-cancelled (`FLAG_CANCELED`, API 33+) | palm → ignored for lifetime |
| Touch | starts on ruler body | `RulerManipulator` (move/rotate) |
| Touch | starts on selection handle | `SelectionTransformController` |
| Touch | otherwise | `NavigationController` (pan, pinch, taps per DESIGN_SYSTEM §7.3) |

**Invariant:** a finger or palm can never produce ink, by construction (touch pointers never fall through to the wet-ink layer).

**Spike S-1 (first task of Phase 1, time-boxed 2 days):** prove that `InProgressStrokes` 1.0.0 receives only the pointers the router lets through. Exit: instrumented test with interleaved finger + stylus injection shows 0 finger strokes. Failure ⇒ implement fallback F-1 (ADR-06) before any other Phase 1 work.

### 4.4 Brush Registry
`BrushRegistry` maps a persisted, versioned `familyId` to a `BrushFamily`. **Persisted strokes never reference "latest" semantics**: where the 1.0.0 API offers explicitly versioned stock families they are used; otherwise the 1.0.0 family is frozen as `v1`, and any future Ink upgrade MUST pass the stroke-rendering screenshot regression suite (§6.5) before merging.

| `BrushKind` | `familyId` | Source | Size (units) | `epsilon` | Notes |
|---|---|---|---|---|---|
| FOUNTAIN | `stock.pressurePen.v1` | `StockBrushes.pressurePen` | 3.5–20 (def 6) | 0.1 | |
| BALLPOINT | `stock.marker.v1` | `StockBrushes.marker` | 3–10 (def 5) | 0.1 | |
| FINELINER | `stock.marker.v1` | `StockBrushes.marker` | 1.3 · 1.8 · 2.5 · 3.5 · 5 · 7 | **0.01** | discrete DIN sizes |
| GRAPHITE | `asset.graphite_tilt.v1` | `brushes/graphite_tilt_v1.brush` + texture `pencil_grain` in `AppTextureBitmapStore` | 3–12 (def 5) | 0.05 | tilt → width ×1…×3.5, opacity 0.9→0.35; pressure → opacity |
| HIGHLIGHTER | `stock.highlighter.v1` | `StockBrushes.highlighter(SelfOverlap.DISCARD)` | 40–100 (def 60) | 0.1 | alpha 45 % preserved; layer 5 |
| — Dashed | `stock.dashedLine.v1` | `StockBrushes.dashedLine` | per pen | per pen | Ballpoint/Fineliner only (fallback if asset unavailable) |
| — Dotted | `asset.dotted.v1` | `brushes/dotted_v1.brush` | per pen | per pen | ISO 128 proportions |
| — Dash-Dot | `asset.dashdot.v1` | `brushes/dashdot_v1.brush` | per pen | per pen | ISO 128 proportions |
| — Dashed (ISO) | `asset.dashed_iso.v1` | `brushes/dashed_iso_v1.brush` | per pen | per pen | preferred over stock when decodable |

Brushes are created only via `Brush.createWithComposeColor(family, color, size, epsilon)`. The size/epsilon invariant `0 < epsilon ≤ size` is asserted in `BrushRegistry`. `BrushFamily` objects are NEVER serialized as JSON/Gson/Parcelable.

### 4.5 Wet → Dry Handoff
`DrawingSurface` follows the Ink skill pattern exactly: a synchronous `pendingStrokes` Snapshot-state buffer is appended inside `onStrokesFinished` on the UI thread and pruned in `SideEffect` once the ViewModel's list contains the same instances — guaranteeing zero wet-to-dry flicker frames. `CanvasStrokeRenderer.create(textureStore)` is recreated only when `textureStore.generation` changes.

### 4.6 Dry Rendering & Viewport
- `SpatialIndex`: uniform grid (50 mm cells) per page of `objectId → ImmutableBox`; viewport culling before every dry draw.
- **Gesture caching:** during an active pan/pinch, the dry layer draws a recorded `GraphicsLayer` (`rememberGraphicsLayer()` + `record {}`) transformed by the delta camera; the crisp re-render happens on the first frame after the gesture settles. Zero `Stroke` re-tessellation during gestures.
- Hoisted & remembered: renderer, `android.graphics.Matrix`, `Paint`, `Path`, `MutableParallelogram`, `MutableBox`. **Zero allocations in `onDraw`** (verified by an allocation-tracking benchmark).
- Dark-paper display strokes come from `DisplayInkMapper` cache (DESIGN_SYSTEM §3.2).

### 4.7 Stroke Codec (persistence)
- Encode: `StrokeInputBatch.encode(outputStream)` (ink-storage) → `inputs BLOB`; brush stored as columns (`brush_family_id`, `color_argb`, `size_units`, `epsilon`). Decode: `StrokeInputBatch.decode(inputStream)` → `Stroke(registry.brush(...), inputs)`.
- Encode/decode runs on `Dispatchers.Default` (CPU) inside repository calls; DB I/O on `Dispatchers.IO`.
- Strokes are never stored as bitmaps (Ink skill antipattern).

### 4.8 Canvas Object Model (domain)
```kotlin
sealed interface CanvasObject {
    val id: ObjectId            // UUIDv7
    val zIndex: Long            // page-global, monotonically allocated
    val bounds: ImmutableBox    // world units
}
data class InkStroke(..., val stroke: Stroke, val kind: BrushKind, val lineStyle: LineStyle, val layer: InkLayer) : CanvasObject
data class VectorShape(..., val kind: ShapeKind, val controlPoints: ImmutableList<ImmutableVec>, val style: StrokeStyle, val fillArgb: Int?, val render: Stroke) : CanvasObject
data class EngineeringStamp(..., val kind: StampKind, val transform: StampTransform, val params: StampParams, val render: ImmutableList<Stroke>) : CanvasObject
data class TextBox(..., val frame: RotatedRect, val text: String, val style: TextStyleSpec) : CanvasObject
data class PlacedImage(..., val mediaHash: String, val frame: RotatedRect, val crop: CropSpec) : CanvasObject
data class MathResult(..., val anchor: ImmutableVec, val expression: String, val display: String, val sourceObjectIds: ImmutableList<ObjectId>) : CanvasObject

@Immutable data class PageContent(
    val strokes: PersistentList<InkStroke>, val shapes: PersistentList<VectorShape>,
    val stamps: PersistentList<EngineeringStamp>, val texts: PersistentList<TextBox>,
    val images: PersistentList<PlacedImage>, val mathResults: PersistentList<MathResult>,
)
```

### 4.9 History & Durability
- History = snapshot list of immutable `PageContent` per open page (Ink skill pattern generalized), `maxHistorySize = 100`, truncation on new edit after undo, seeded on load (`historyIndex = 0`).
- Every mutation emits a `PageDiff(added, removed, updated)` computed by object identity/id; `PageWriteQueue` (single consumer `Channel`, one Room transaction per diff, coalescing consecutive diffs ≤ 100 ms apart) persists on `Dispatchers.IO`.
- **Durability SLA:** a finished stroke is committed to SQLite ≤ 500 ms after `onStrokesFinished`. Never rely on `onCleared` (Ink skill pitfall).
- Undo history is session-scoped (not persisted across process death); content is.

### 4.10 Geometry Utilities
- Eraser hit test: padded `MutableParallelogram` swept between consecutive points, tested against `stroke.shape` with the world↔screen `AffineTransform` (Ink skill `eraseWithPanZoom`). Padding by eraser size (DESIGN_SYSTEM §9.5). `previousPoint` reset on start and end.
- `GeometryStrokeFactory`: samples parametric geometry every 0.5 mm into a `MutableStrokeInputBatch` (constant pressure 0.6, synthetic 4 ms timestamps, `strokeUnitLengthCm = 0.01`) and builds `Stroke(brush, batch)`.
- Vector export: `PartitionedMesh` outlines (`getOutlineCount` / `getOutlineVertexCount` / `populateOutlinePosition`) → PDF fill paths.

---

## 5. Data Layer

### 5.1 Room Database `ArchNoteDatabase` (version 1)
- `exportSchema = true`; schemas committed in `core/database/schemas/`. Foreign keys ON. WAL (default).
- Enums persisted by **stable string name** (never ordinal). Float arrays persisted as little-endian `ByteArray` via `FloatArrayConverter`.
- Timestamps: epoch millis UTC (`Long`).

```kotlin
@Entity(tableName = "subjects", indices = [Index(value = ["name"], unique = true)])
data class SubjectEntity(
    @PrimaryKey val id: String,                 // UUIDv7; fixed IDs for seeded subjects
    val name: String,                           // "Technische Mechanik", "Baustoffkunde", "Geometrie", "Physik", "Sprachen", "Inbox"
    @ColumnInfo(name = "short_name") val shortName: String,     // "TM", "BSK", "GEO", "PHY", "SPR", "IN"
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "icon_key") val iconKey: String,
    @ColumnInfo(name = "default_mode") val defaultMode: String,       // WorkspaceMode
    @ColumnInfo(name = "default_template") val defaultTemplate: String,
    @ColumnInfo(name = "language_hints") val languageHints: String,   // CSV of BCP-47: "de-DE,en-US,ar"
    @ColumnInfo(name = "is_inbox") val isInbox: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "notebooks",
    foreignKeys = [ForeignKey(SubjectEntity::class, ["id"], ["subject_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("subject_id"), Index("last_opened_at")],
)
data class NotebookEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "subject_id") val subjectId: String,
    val title: String,
    @ColumnInfo(name = "paper_type") val paperType: String,           // PaperType
    @ColumnInfo(name = "always_light") val alwaysLight: Boolean,
    @ColumnInfo(name = "default_template") val defaultTemplate: String,
    @ColumnInfo(name = "workspace_mode") val workspaceMode: String,
    @ColumnInfo(name = "source_pdf_id") val sourcePdfId: String?,
    @ColumnInfo(name = "is_quick_note") val isQuickNote: Boolean,
    @ColumnInfo(name = "is_archived") val isArchived: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "last_opened_at") val lastOpenedAt: Long,
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(NotebookEntity::class, ["id"], ["notebook_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(PdfDocumentEntity::class, ["id"], ["pdf_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["notebook_id", "position"], unique = true), Index("pdf_id")],
)
data class PageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "notebook_id") val notebookId: String,
    val position: Int,                                     // 0-based; reindexed in one transaction on reorder
    val template: String,                                  // TemplateType
    @ColumnInfo(name = "paper_override") val paperOverride: String?,
    @ColumnInfo(name = "width_units") val widthUnits: Float,   // A4 portrait 2100
    @ColumnInfo(name = "height_units") val heightUnits: Float, // A4 portrait 2970
    @ColumnInfo(name = "pdf_id") val pdfId: String?,
    @ColumnInfo(name = "pdf_page_index") val pdfPageIndex: Int?,
    @ColumnInfo(name = "margin_right_units") val marginRightUnits: Float,   // expandable margin (Phase 5)
    @ColumnInfo(name = "margin_bottom_units") val marginBottomUnits: Float,
    @ColumnInfo(name = "next_z_index") val nextZIndex: Long,
    @ColumnInfo(name = "content_version") val contentVersion: Long,          // ++ on every committed diff
    @ColumnInfo(name = "indexed_version") val indexedVersion: Long,          // content_version last recognized
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "strokes",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["page_id", "layer", "z_index"])],
)
data class StrokeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    val layer: String,                                     // HIGHLIGHT | INK
    @ColumnInfo(name = "z_index") val zIndex: Long,
    @ColumnInfo(name = "brush_kind") val brushKind: String,
    @ColumnInfo(name = "brush_family_id") val brushFamilyId: String,   // e.g. "stock.marker.v1"
    @ColumnInfo(name = "color_argb") val colorArgb: Int,               // TRUE color, never display-mapped
    @ColumnInfo(name = "size_units") val sizeUnits: Float,
    val epsilon: Float,
    @ColumnInfo(name = "line_style") val lineStyle: String,
    @ColumnInfo(name = "inputs", typeAffinity = ColumnInfo.BLOB) val inputs: ByteArray, // StrokeInputBatch.encode
    @ColumnInfo(name = "bbox_left") val bboxLeft: Float,
    @ColumnInfo(name = "bbox_top") val bboxTop: Float,
    @ColumnInfo(name = "bbox_right") val bboxRight: Float,
    @ColumnInfo(name = "bbox_bottom") val bboxBottom: Float,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "shapes", foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
        indices = [Index(value = ["page_id", "z_index"])])
data class ShapeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    val kind: String,                                       // LINE | ARROW | CIRCLE | ELLIPSE | TRIANGLE | RECTANGLE
    @ColumnInfo(name = "control_points", typeAffinity = ColumnInfo.BLOB) val controlPoints: ByteArray, // x0,y0,x1,y1,… (world)
    @ColumnInfo(name = "rotation_deg") val rotationDeg: Float,
    @ColumnInfo(name = "brush_kind") val brushKind: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "size_units") val sizeUnits: Float,
    @ColumnInfo(name = "line_style") val lineStyle: String,
    @ColumnInfo(name = "fill_argb") val fillArgb: Int?,
    @ColumnInfo(name = "arrow_head_units") val arrowHeadUnits: Float?,
    @ColumnInfo(name = "bbox_left") val bboxLeft: Float, @ColumnInfo(name = "bbox_top") val bboxTop: Float,
    @ColumnInfo(name = "bbox_right") val bboxRight: Float, @ColumnInfo(name = "bbox_bottom") val bboxBottom: Float,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "stamps", foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
        indices = [Index(value = ["page_id", "z_index"])])
data class StampEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    val kind: String,                                       // StampKind (§7 Phase 2)
    @ColumnInfo(name = "anchor_x") val anchorX: Float, @ColumnInfo(name = "anchor_y") val anchorY: Float,
    @ColumnInfo(name = "rotation_deg") val rotationDeg: Float,
    val scale: Float,
    val mirrored: Boolean,
    @ColumnInfo(name = "params_json") val paramsJson: String,   // kotlinx.serialization of StampParams (versioned)
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "bbox_left") val bboxLeft: Float, @ColumnInfo(name = "bbox_top") val bboxTop: Float,
    @ColumnInfo(name = "bbox_right") val bboxRight: Float, @ColumnInfo(name = "bbox_bottom") val bboxBottom: Float,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "text_boxes", foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
        indices = [Index(value = ["page_id", "z_index"])])
data class TextBoxEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    val x: Float, val y: Float, val width: Float, val height: Float,     // world units
    @ColumnInfo(name = "rotation_deg") val rotationDeg: Float,
    val text: String,
    @ColumnInfo(name = "font_key") val fontKey: String,                  // PLEX_ARABIC | NOTO_NASKH | INTER
    @ColumnInfo(name = "font_size_units") val fontSizeUnits: Float,      // default 42 (= 4.2 mm cap-to-baseline ≈ 12 pt)
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    val alignment: String,                                               // AUTO | START | CENTER | END
    @ColumnInfo(name = "direction_mode") val directionMode: String,      // AUTO | LTR | RTL
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "media", indices = [Index("kind")])
data class MediaEntity(
    @PrimaryKey val sha256: String,
    val kind: String,                                     // IMAGE | PDF
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,   // under filesDir/media/
    @ColumnInfo(name = "byte_size") val byteSize: Long,
    @ColumnInfo(name = "width_px") val widthPx: Int?, @ColumnInfo(name = "height_px") val heightPx: Int?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "images",
        foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE),
                       ForeignKey(MediaEntity::class, ["sha256"], ["media_sha256"], onDelete = ForeignKey.RESTRICT)],
        indices = [Index(value = ["page_id", "z_index"]), Index("media_sha256")])
data class ImageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    @ColumnInfo(name = "media_sha256") val mediaSha256: String,
    val x: Float, val y: Float, val width: Float, val height: Float,
    @ColumnInfo(name = "rotation_deg") val rotationDeg: Float,
    @ColumnInfo(name = "crop_left") val cropLeft: Float, @ColumnInfo(name = "crop_top") val cropTop: Float,     // normalized 0..1
    @ColumnInfo(name = "crop_right") val cropRight: Float, @ColumnInfo(name = "crop_bottom") val cropBottom: Float,
    @ColumnInfo(name = "crop_path", typeAffinity = ColumnInfo.BLOB) val cropPath: ByteArray?,  // normalized polygon, freehand crop
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "pdf_documents",
        foreignKeys = [ForeignKey(MediaEntity::class, ["sha256"], ["media_sha256"], onDelete = ForeignKey.RESTRICT)],
        indices = [Index("media_sha256")])
data class PdfDocumentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "media_sha256") val mediaSha256: String,
    @ColumnInfo(name = "original_file_name") val originalFileName: String,
    @ColumnInfo(name = "page_count") val pageCount: Int,
    @ColumnInfo(name = "text_extracted") val textExtracted: Boolean,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
)

@Entity(tableName = "math_results", foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
        indices = [Index(value = ["page_id", "z_index"])])
data class MathResultEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "z_index") val zIndex: Long,
    @ColumnInfo(name = "anchor_x") val anchorX: Float, @ColumnInfo(name = "anchor_y") val anchorY: Float,
    @ColumnInfo(name = "line_height_units") val lineHeightUnits: Float,
    val expression: String,                                // normalized mXparser input
    @ColumnInfo(name = "display_text") val displayText: String,
    val value: Double?,
    @ColumnInfo(name = "angle_mode") val angleMode: String,           // DEG (default) | RAD
    @ColumnInfo(name = "source_object_ids") val sourceObjectIds: String,  // JSON array
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "page_variables", primaryKeys = ["page_id", "name"],
        foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)])
data class PageVariableEntity(
    @ColumnInfo(name = "page_id") val pageId: String,
    val name: String,                                       // "a", "F", "l1"
    val value: Double,
    @ColumnInfo(name = "source_object_ids") val sourceObjectIds: String,
)

@Entity(tableName = "pen_slots", indices = [Index(value = ["mode", "slot_index"], unique = true)])
data class PenSlotEntity(
    @PrimaryKey val id: String,
    val mode: String, @ColumnInfo(name = "slot_index") val slotIndex: Int,   // 0..4 (3 visible by default)
    @ColumnInfo(name = "brush_kind") val brushKind: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "size_units") val sizeUnits: Float,
    @ColumnInfo(name = "line_style") val lineStyle: String,
    @ColumnInfo(name = "graphite_hardness") val graphiteHardness: String?,   // H2 | HB | B2
)

@Entity(tableName = "open_tabs", foreignKeys = [ForeignKey(NotebookEntity::class, ["id"], ["notebook_id"], onDelete = ForeignKey.CASCADE)])
data class OpenTabEntity(
    @PrimaryKey @ColumnInfo(name = "notebook_id") val notebookId: String,
    val position: Int,
    @ColumnInfo(name = "last_page_id") val lastPageId: String?,
    @ColumnInfo(name = "last_scroll_y") val lastScrollY: Float,
    @ColumnInfo(name = "last_zoom") val lastZoom: Float,
)

@Entity(tableName = "recognized_lines",
        foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["page_id"], onDelete = ForeignKey.CASCADE)],
        indices = [Index("page_id")])
data class RecognizedLineEntity(
    @PrimaryKey(autoGenerate = true) val rowid: Long = 0,
    @ColumnInfo(name = "page_id") val pageId: String,
    @ColumnInfo(name = "source") val source: String,                  // HANDWRITING | TEXT_BOX | PDF_TEXT | TITLE | MATH
    @ColumnInfo(name = "language_tag") val languageTag: String?,
    val text: String,                                                 // as recognized (display)
    @ColumnInfo(name = "normalized_text") val normalizedText: String, // :core:text normalization, all candidates joined
    @ColumnInfo(name = "bbox_left") val bboxLeft: Float, @ColumnInfo(name = "bbox_top") val bboxTop: Float,
    @ColumnInfo(name = "bbox_right") val bboxRight: Float, @ColumnInfo(name = "bbox_bottom") val bboxBottom: Float,
    @ColumnInfo(name = "content_version") val contentVersion: Long,
)

@Fts4(contentEntity = RecognizedLineEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61,
      tokenizerArgs = ["remove_diacritics=2"])
@Entity(tableName = "recognized_lines_fts")
data class RecognizedLineFts(@ColumnInfo(name = "normalized_text") val normalizedText: String)

@Entity(tableName = "organizer_keywords",
        foreignKeys = [ForeignKey(SubjectEntity::class, ["id"], ["subject_id"], onDelete = ForeignKey.CASCADE)],
        indices = [Index(value = ["subject_id", "normalized"], unique = true)])
data class OrganizerKeywordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "subject_id") val subjectId: String,
    val keyword: String,
    val normalized: String,
    val weight: Float,                                      // default 1.0
    @ColumnInfo(name = "is_user_defined") val isUserDefined: Boolean,
)

@Entity(tableName = "organizer_events", indices = [Index("notebook_id")])
data class OrganizerEventEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "notebook_id") val notebookId: String,
    @ColumnInfo(name = "from_subject_id") val fromSubjectId: String,
    @ColumnInfo(name = "to_subject_id") val toSubjectId: String,
    val score: Float, @ColumnInfo(name = "runner_up_score") val runnerUpScore: Float,
    @ColumnInfo(name = "evidence_json") val evidenceJson: String,      // which signals matched which keywords
    val undone: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
```

**Key DAO contracts**
- `PageContentDao.loadPage(pageId)`: one `@Transaction` returning strokes, shapes, stamps, texts, images, math results ordered by `z_index`.
- `PageContentDao.applyDiff(diff)`: `@Transaction` upserts/deletes + `content_version = content_version + 1` + `updated_at`.
- `SearchDao.search(matchQuery, limit = 200)`: `SELECT l.* FROM recognized_lines l JOIN recognized_lines_fts f ON l.rowid = f.rowid WHERE recognized_lines_fts MATCH :q`.
- `MediaDao.orphans()`: media rows referenced by neither `images` nor `pdf_documents` (garbage-collected after 7 days by a periodic worker).

**Migration policy:** every schema change bumps the version, ships a Room `AutoMigration` or hand-written `Migration`, and a `MigrationTestHelper` test from **every** prior version. Destructive migration is forbidden.

**Seed data (first launch, fixed IDs):** Inbox, Technische Mechanik (Engineering, 5 mm grid), Baustoffkunde (Study, Cornell), Geometrie (Engineering, 5 mm grid), Physik (Engineering, 5 mm grid), Sprachen (Study, 2-Column Vocab; hints `ar,de-DE,en-US`) + default organizer keywords (Phase 6 §7) + default pen slots (DESIGN_SYSTEM §8).

### 5.2 File Storage (`Context.filesDir`)
```
files/
  media/images/{sha256}.webp        # photos: lossy q=90; images with alpha: lossless
  media/pdf/{sha256}.pdf            # imported PDFs, byte-identical copies
  thumbs/{pageId}_{contentVersion}.webp   # 512 px long edge, regenerated lazily
cache/
  clip/{uuid}.png                   # outbound clipboard images (FileProvider), purged after 24 h
  camera/{uuid}.jpg                 # TakePicture targets, deleted after import
  backup-staging/                   # restore staging, deleted after swap
```
All writes are atomic: write to `*.tmp` then `renameTo`.

### 5.3 Settings (Preferences DataStore `settings.preferences_pb`)
`handedness` (RIGHT/LEFT) · `dockAnchor` · `paperFollowsSystemNight` (true) · `hideSystemBarsWhileWriting` (false) · `scribbleToEraseEnabled` (true) · `holdToSnapEnabled` (true) · `mathAutoSolve` (true) · `angleMode` (DEG) · `decimalSeparator` (AUTO by locale / DOT / COMMA) · `eraserSize` · `autoOrganizerEnabled` (true) · `recognitionWifiOnly` (true) · `lastBackupAt`.

---

## 6. Cross-Cutting Engineering Standards

### 6.1 Threading
| Work | Dispatcher |
|---|---|
| Input dispatch, composition, drawing | Main only |
| Stroke encode/decode, mesh hit-testing over > 200 objects, scribble/shape analysis, display-color mapping, PNG rendering | `@DefaultDispatcher` |
| Room, files, PDF rendering & PdfBox, ZIP | `@IoDispatcher` (PdfRenderer confined to a single-thread dispatcher per document — it is not thread-safe) |
| ML Kit recognition | ML Kit's own executor, awaited via `suspendCancellableCoroutine` |

### 6.2 Performance Budgets (reference device = the owner's primary tablet, model recorded in the Phase 1 report; frame budget = 1000 ms / display refresh rate)
| Metric | Budget | Measured by |
|---|---|---|
| Frame overrun while writing + panning (60 s scripted) | P95 ≤ 0 ms, P99 ≤ 2 ms | Macrobenchmark `FrameTimingMetric` |
| Wet ink path | Front-buffered renderer active + motion prediction enabled | instrumented assertion + manual 240 fps camera check (≤ 25 ms motion-to-photon) |
| Page open, 3,000 objects, cold from DB → first dry frame | ≤ 350 ms | trace section `PageOpen` |
| Page open, warm (in memory) | ≤ 120 ms | trace |
| Stroke durability | ≤ 500 ms | instrumented test |
| App cold start → Library first frame | ≤ 600 ms (with Baseline Profile) | `StartupTimingMetric` |
| Quick Note cold → inkable page | ≤ 800 ms | `StartupTimingMetric` custom |
| Memory, 3 notebooks open incl. 100-page PDF | ≤ 384 MB PSS | `dumpsys meminfo` script |
| APK (arm64, release) excluding ML Kit models | ≤ 40 MB | CI check |

### 6.3 Error Handling
- Repositories return `Result<T>` or sealed outcomes; no exceptions cross the domain boundary except `CancellationException`.
- Recoverable failures map to calm inline messages (DESIGN_SYSTEM L-10). Data-integrity failures (decode error of one stroke) skip the object, log it, and mark the page `needs_repair` without losing the rest.
- Logging through a `Logger` interface; release builds strip `d/v` via R8 rules. No log ever contains note content.

### 6.4 Testing Pyramid
| Layer | Tooling | Required coverage |
|---|---|---|
| Pure JVM (`:core:sketch`, `:core:text`, math solvers, organizer) | JUnit4 + Truth | ≥ 90 % line coverage |
| ViewModels & use cases | JUnit4 + Turbine + fake repositories | every `UiEvent` path |
| Room | instrumented in-memory DB + `MigrationTestHelper` | every DAO method & migration |
| Ink integration (codec, registry, brush assets, routing) | instrumented (needs native lib) | all `BrushKind` × `LineStyle` |
| UI | Compose UI Test (laws Z/R/IR), Roborazzi screenshots (light/dark chrome × 4 papers × LTR/RTL) | every dock/popover state |
| Performance | Macrobenchmark + Baseline Profile generation | §6.2 metrics per phase |
| Recognition fixtures | recorded point sequences in `core/sketch/src/test/resources/fixtures/` (plain binary `float32 x,y,t,p,tilt`) | per §7 phase ACs |

### 6.5 Visual Regression for Ink
A screenshot suite renders a fixed fixture page (every brush × size × color × line style, shapes, stamps) to a software `Bitmap` via `CanvasStrokeRenderer`; any pixel delta > 0.5 % fails. Required to pass before any Ink, Compose, or AGP upgrade (long-term rendering stability).

### 6.6 Code Quality Gates
- `./gradlew spotlessCheck detekt lint testDebugUnitTest verifyInkVersions verifyNoTelemetry` MUST pass on every commit to `main`.
- Custom Detekt rules: `NoLiteralColorInFeature` (hex colors only in `:core:designsystem`), `NoMutableStateInUiState`, `NoKapt`, `NoInProgressStrokesView` (except the F-1 adapter file if ADR-06 fallback is used).
- Every public composable has a `@Preview` in light + dark.

### 6.7 Git & Delivery Workflow
- Conventional Commits (`feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `perf:`, `build:`).
- One branch per phase (`phase/1-ink-canvas`, …), merged to `main` only after the owner approves the phase report.
- Tag `v0.<phase>.0` on each approved phase.
- **Phase Gate Protocol:** at the end of each phase the agent writes `docs/phases/phase-<n>-report.md` (AC checklist with evidence: test names, benchmark numbers, screenshots) and **stops for owner review**. No work on phase n+1 begins before approval.

---

## 7. Implementation Roadmap

Each phase lists **Scope**, **Technical Design** (only decisions not already fixed above), **Deliverables**, **Acceptance Criteria** (AC — each must be evidenced in the phase report), and **Out of Scope**.

---

### Phase 1 — Ultra-Low-Latency Ink Canvas, Palm Rejection, Brushes, Paper-First Dock

**Scope**
1. Project bootstrap: `:build-logic`, all `core` modules needed below, version catalog with hard pins (§2.2), verification tasks, Hilt, Room v1 schema (full §5.1 schema created now so later phases never need destructive changes), seed data.
2. Spike S-1 (§4.3) — first task.
3. Editor: continuous vertical page column, pan/zoom (finger only), `InputRouter`, `DrawingSurface` (wet/dry per Ink skill), `DryInkRenderer` with spatial culling and gesture caching.
4. Brushes: Fountain, Ballpoint, DIN Fineliner (6 discrete widths), Graphite (tilt/texture asset), Smart Highlighter (behind-ink layer + hold-to-straighten).
5. Line styles: Solid, Dashed, Dotted, Dash-Dot on Ballpoint & Fineliner.
6. `:tools:brushgen` + committed `.brush` assets + `BrushAssetDecodeTest`.
7. Stroke eraser (dock tool, stylus eraser end, barrel button), linear undo/redo (dock top bar + 2/3-finger taps).
8. Favorite pen slots (3 per mode, editable via popover: kind, color, size, line style, hardness).
9. Paper-First dock: Study & Engineering modes with Phase-1 tool sets (DESIGN_SYSTEM §8.4), Zero-Overlap (`ChromeState`), Auto-Retreat, Instant Recall, Pin, edge handle.
10. Papers: Warm Ivory, Classic Cream, Pure White, Smart Dark Paper with `DisplayInkMapper`; templates Blank and 5 mm Grid.
11. Minimal Library: seeded subjects list, create/open/rename/delete notebook, add/delete page.
12. Settings (minimal): handedness, dock anchor, paper follows system night, eraser size.

**Technical Design**
- `ChromeStateHolder` (`@Stable`, UI layer): `activeSurface: TransientSurface?`, `dockVisibility: Visible | Retreated`, `pinned: Map<WorkspaceMode, Boolean>`, retreat debounce job (`300 ms`, injected `Clock`/`TestCoroutineScheduler`-driven).
- `HighlighterStraightener`: if the stylus rests ≤ 1.5 mm for 350 ms, on lift the stroke is replaced by a `GeometryStrokeFactory` segment from first to last point; |angle| ≤ 3° → exactly horizontal.
- Graphite brush asset definition (built in brushgen): one coat; `BrushTip` scaleX 1, cornerRounding 1; behaviors: `TILT_IN_RADIANS` [0, 1.1] → `WIDTH_MULTIPLIER` [1.0, 3.5]; `TILT_IN_RADIANS` [0, 1.1] → `OPACITY_MULTIPLIER` [0.9, 0.35]; `NORMALIZED_PRESSURE` [0, 1] → `OPACITY_MULTIPLIER` [0.55, 1.0] with `DampingNode` 15 ms; `BrushPaint.TilingTexture("pencil_grain", 4 mm tile, BlendMode.MODULATE)` (final layer never `SRC_OVER`). Texture file: `core/ink/src/main/res/drawable-nodpi/pencil_grain.png` (256×256 grayscale, seamless).
- Dotted / Dash-Dot / ISO-Dashed assets: tip/behavior graphs encoding ISO 128-20 periods relative to brush size (DESIGN_SYSTEM §9.4).

**Deliverables**: modules above; `DESIGN_SYSTEM` tokens implemented in `:core:designsystem`; Macrobenchmark scenarios `WritingScenario`, `PanZoomScenario`; Baseline Profile; phase report.

**Acceptance Criteria**
- **AC-1.1** `./gradlew assembleRelease` and the full §6.6 gate pass; `verifyInkVersions` proves every `androidx.ink:*` = 1.0.0; no kapt in the build.
- **AC-1.2 (Spike S-1 / palm)** Instrumented test injects 200 finger sequences (`TOOL_TYPE_FINGER`: taps, drags, pinches) → **0 strokes** created; finger drag pans by exactly the drag delta (±1 px); pinch keeps the focal world point fixed (±2 px).
- **AC-1.3** Stylus stroke with a concurrent finger pointer (simulated resting palm) → stroke count +1, no pan, no zoom; touch pointer starting ≤ 500 ms after stylus up → ignored.
- **AC-1.4 (manual)** Owner writes 3 full lecture pages with palm resting on screen → 0 stray marks, 0 unintended pans (logged in report).
- **AC-1.5** `FrameTimingMetric` on reference device meets §6.2 for `WritingScenario` and `PanZoomScenario` on a page with 3,000 strokes.
- **AC-1.6** Screenshot suite (§6.5) baseline created for 5 brushes × 3 sizes × {Warm Ivory, Smart Dark}; DIN Fineliner rendered width at zoom 100 % equals nominal ±0.02 mm (measured from mesh bounds of a synthetic straight stroke).
- **AC-1.7** Graphite: synthetic batches at tilt 0 rad vs 1.0 rad → mesh width ratio ≥ 2.5 and mean rendered alpha lower for tilted stroke. `BrushAssetDecodeTest` decodes all assets on 1.0.0 (or documented fallback active + owner informed).
- **AC-1.8** Highlighter over existing ink: ink pixel color in overlap region unchanged (ΔE ≤ 2) on light paper; highlighter visible (Screen blend) on dark paper; wet→dry handoff shows 0 frames with both wet and dry or neither (frame-capture test).
- **AC-1.9** Line styles: measured dash period of a 100 mm synthetic line within ±10 % of ISO proportions (or of stock `dashedLine` when fallback active).
- **AC-1.10** Pen slots: 3 per mode, edits persisted, survive process death; switching modes swaps slots.
- **AC-1.11 (Dock laws)** UI tests annotated with law IDs pass: Z-1 (opening a second surface closes the first; state never holds two), Z-2 + Z-3 (stylus DOWN with popover open → `activeSurface == null` before the next frame **and** stroke count +1), Z-4, R-1 (virtual clock: retreat begins at 300 ms ±1 frame; chrome interaction cancels), R-4 (pinned never retreats), R-5, IR-1 (all three recall gestures), IR-2 precedence, IR-3 (stylus during recall reverses), IR-4.
- **AC-1.12 (Dark paper)** `DisplayInkMapper` unit tests: table of DESIGN_SYSTEM §3.2 values; property test over all palette colors + 1,000 random colors with L < 0.62 → contrast vs `#1A1B1E` ≥ 4.5; toggling dark paper leaves every persisted `color_argb` unchanged.
- **AC-1.13 (Durability)** Process killed (`am kill`) 500 ms after a stroke → stroke present after relaunch. 3,000-stroke page open meets §6.2.
- **AC-1.14** Eraser removes exactly the intersecting strokes at zoom 50 %, 100 %, 400 % (pan/zoom-aware transform); undo/redo 100 steps round-trip to identical `PageContent`.
- **AC-1.15** Detekt `NoLiteralColorInFeature` passes; Roborazzi screenshots for dock (both modes, retreated, pinned) in light/dark/RTL.

**Out of Scope**: lasso, shapes, ruler, stamps, text, images, recognition, PDF, tabs, templates other than Blank & 5 mm Grid.

---

### Phase 2 — Scribble-to-Erase, Hold-to-Snap Shapes, Magnetic Ruler, Engineering Stamps, Lasso

**Scope**
1. **Lasso** (needed for editing): freehand selection; move, scale (corner handles, aspect lock by default), rotate (15° snap with haptic), delete, recolor, duplicate; selection context bar.
2. **Scribble-to-Erase** (offline, geometric).
3. **Hold-to-Snap** editable vector shapes: Line, Arrow, Circle (→ Ellipse via side handle), Triangle, Rectangle with draggable handles.
4. **Interactive Magnetic Ruler** with angle snapping and edge drawing.
5. **Architectural/Mechanics stamps**: Stütze, Festlager, Loslager, Einspannung, Gelenk, Streckenlast, Maßlinie, Axes.

**Technical Design**
- *Lasso hit rule*: an object is selected if ≥ 60 % of its sampled outline points (or, for images/text, its four corners' centroid) lie inside the closed lasso polygon (even-odd). Lasso closes automatically on lift.
- *Scribble detector* (`:core:sketch/ScribbleDetector`), on every finished pen stroke:
  1. Resample to 1 mm spacing; principal axis via PCA.
  2. `R` = sign reversals of the projected velocity along the principal axis, ignoring excursions < 2 mm.
  3. `P` = path length, `D` = bbox diagonal, `T` = duration.
  4. Candidate if `R ≥ 4 ∧ P / D ≥ 3.5 ∧ T ≤ 2.5 s`.
  5. Targets = objects whose mesh intersects the candidate stroke mesh (`PartitionedMesh.intersects`) **and** whose bbox is ≥ 35 % covered by the scribble bbox.
  6. If targets ≠ ∅ → remove targets + scribble in one history step (`eraseFade`), Undo snackbar only if > 10 objects removed. If targets = ∅ → keep as normal ink.
- *Hold-to-snap* (`HoldObserver` in `Initial` pass, never consuming): stylus stays within 1.5 mm for 450 ms while down → `ShapeClassifier` on the points so far:
  - **Line**: max deviation from chord ≤ 6 % of chord length. **Arrow**: line + terminal head detected — after RDP simplification, the final 2 segments are each 8–25 % of the shaft length and deviate 20–60° from the shaft direction on opposite sides (one-stroke arrow); or a two-stroke "V" head drawn within 1 s after a line, touching its endpoint within 3 mm.
  - **Circle/Ellipse**: algebraic least-squares ellipse fit; closure gap ≤ 15 % of perimeter; axis ratio ≥ 0.85 → circle.
  - **Triangle / Rectangle**: closed (gap ≤ 10 % perimeter), Ramer–Douglas–Peucker at 4 % of bbox diagonal → 3 / 4 corners; rectangle if all angles within 90 ± 12°, axis-aligned if rotation within ±5°.
  - Unclassified → no snap, no feedback.
  On classification: haptic (L-8), ghost preview morph (`snapMorph`). On lift: the wet stroke returned by `onStrokesFinished` is discarded and a `VectorShape` committed (single history step).
- *Shape editing*: stylus long-press on a shape outline or lasso-select a single shape → handles: Line/Arrow 2 endpoints (+ head-size handle); Circle center (move) + radius handle; Ellipse 2 radius handles + rotation; Triangle 3 vertices; Rectangle 4 corners (opposite corner fixed) + rotation handle. Handle drags snap endpoints to 15° increments relative to the other endpoint when within ±2°. Shapes re-render via `GeometryStrokeFactory` and take the current pen's kind/color/width/line style at creation.
- *Ruler*: toggled from dock. Body 180 × 28 mm at physical scale. Fingers on the body: 1 finger moves, 2 fingers move + rotate (rotation snaps magnetically to every 15° within ±2°, `snapGuide` readout, haptic). Stylus DOWN within 24 dp of an edge → `RulerStrokeController` projects every input onto the edge line, builds an `InProgressStroke` preview (layer 8), commits a `Stroke` from the projected `MutableStrokeInputBatch` on lift (pressure preserved, x/y projected). Ruler persists per page session, not in the DB.
- *Stamps* — parametric definitions in `:core:sketch/StampLibrary` (dimensions in mm at scale 1, drawn with Fineliner 0.35 mm, hatching 0.25 mm at 45° / 2 mm spacing):

| `StampKind` | German | Geometry (scale 1) | Params / handles |
|---|---|---|---|
| `STUETZE` | Pendelstütze | Bar 15 mm with hinge circles Ø 3 mm at both ends; ground line 12 mm + hatching under the lower hinge | length |
| `FESTLAGER` | Festlager (2-wertig) | Hinge circle Ø 2.5 mm at apex of equilateral triangle (side 10 mm); ground line 14 mm; hatching below | — |
| `LOSLAGER` | Loslager (1-wertig) | Festlager triangle + parallel gap line 1.5 mm below base, then hatched ground line 14 mm | — |
| `EINSPANNUNG` | Einspannung | Wall line 16 mm (0.5 mm) with hatching on one side | flip side |
| `GELENK` | Gelenk | Open circle Ø 3 mm, paper-color fill | — |
| `STRECKENLAST` | Streckenlast | Load band: baseline + top line; arrows every 5 mm pointing to baseline; uniform, triangular or trapezoidal (`q1`, `q2` heights) | length, `q1`, `q2`, label text (default `q`) |
| `MASSLINIE` | Maßlinie (DIN 406) | Dimension line with 45° architectural ticks (3 mm) at both ends, extension lines 2 mm overshoot; label centered 1.5 mm above | endpoints, offset, unit (mm/cm/m), page scale (1:1, 1:20, 1:50, 1:100, 1:200); label auto = measured length × scale, editable override |
| `AXES` | Koordinatensystem | Arrows 20 mm with labels x, y (or x, z with z pointing **down** — TM convention toggle) | convention, labels |

  Placement: pick stamp in popover → stylus tap places (with hover ghost on hover-capable styluses); rotate (15° snap), scale (0.5×–4×), mirror, edit params via the stamp's own popover. Rendered as synthesized strokes (ADR-09).

**Acceptance Criteria**
- **AC-2.1** Scribble fixtures (≥ 100 scribbles over text, ≥ 150 normal-writing strokes incl. `m w M W`, zig-zag hatching, Arabic teeth letters `س ش`, German `ß`): recall ≥ 95 %, false-positive rate ≤ 1 %; scribbles over empty paper never erase.
- **AC-2.2** Shape fixtures (≥ 50 per class + 100 unshaped strokes): correct class ≥ 95 %, false snaps on unshaped ≤ 2 %; hold detection fires at 450 ms ±1 frame and never during continuous movement.
- **AC-2.3** Every shape's handles edit geometry correctly; edits are single undo steps; shapes persist and reload bit-identical control points.
- **AC-2.4** Ruler: rotation snaps at all multiples of 15° (±2° window) with readout; edge-drawn line max deviation from the edge = 0.0 units; fingers on ruler never pan the page; stylus outside capture zone draws freely.
- **AC-2.5** All 8 stamps render per table (screenshot suite extended); Maßlinie label equals measured length × scale (unit tests for each scale); Axes TM-convention z points down.
- **AC-2.6** Lasso: select/move/scale/rotate/delete/recolor over mixed strokes/shapes/stamps; 1,000-object selection transform stays within frame budget (transform applied via draw-phase matrix, committed on lift).
- **AC-2.7** Dock (Engineering) shows Ruler, Stamps; Study and Engineering show Lasso; all laws from AC-1.11 still pass.

**Out of Scope**: text, images, clipboard, math.

---

### Phase 3 — Media & Multilingual Notes

**Scope**
1. **Images**: Photo Picker (`PickVisualMedia`, no storage permission), Camera (`ActivityResultContracts.TakePicture` to a FileProvider URI; no CameraX), system clipboard paste; move/resize/rotate; **Rect Crop** and **Freehand Crop** (non-destructive).
2. **Bilingual RTL/LTR Text Boxes** (Arabic, German, English mixed).
3. **Clipboard**: internal & external — copy/cut/paste mixed objects across pages/notebooks; copy selection as **transparent PNG** to other apps.

**Technical Design**
- *Image import pipeline*: `ImageDecoder` with target size (long edge ≤ 4096 px), EXIF orientation applied, sha256 of the encoded output for de-duplication, WebP (lossy q 90 for opaque, lossless if alpha) into `media/images/`. Initial placement: 60 % of visible page width, centered in viewport.
- *Crop*: rect crop handles on normalized `crop_*`; freehand crop = stylus-drawn closed path stored as normalized polygon `crop_path`, rendered with anti-aliased `clipPath`. Original pixels always retained; "Reset crop" available.
- *Text boxes*: Compose `BasicTextField` with `TextFieldState`; each paragraph resolves direction from its first strong character (Unicode Bidi P2–P3) via `TextDirection.Content`; `alignment = AUTO` ⇒ start-aligned in that paragraph's direction. Inline mixed runs (e.g., `الخرسانة = Beton (concrete)`) rely on the platform bidi algorithm. Font per DESIGN_SYSTEM §5.1. Font size stored in world units so text scales with zoom like ink. The IME never resizes the canvas: editor window uses `adjustNothing`-equivalent edge-to-edge handling and scrolls only the active box into view above `WindowInsets.ime`.
- *Clipboard*:
  - `ClipPayload` v1 (kotlinx-serialization **CBOR**): objects with ids remapped on paste, strokes as encoded `StrokeInputBatch` + brush columns, media referenced by sha256 (bytes embedded when pasting into a different install is not supported — same app only).
  - Internal paste: same page → +5 mm offset; other page/notebook → centered in viewport; z-indices reallocated preserving relative order; one history step.
  - System clipboard on Copy: one `ClipData` item whose URI is served by `ArchNoteClipProvider` (FileProvider subclass) exposing MIME types `application/vnd.archnote.clip+cbor` and `image/png`; plus `text/plain` with recognized text when available (Phase 6), else omitted.
  - PNG: selection rendered to `ARGB_8888` with **transparent background** (no paper, no template), **true ink colors** (never display-mapped), 300 DPI equivalent (11.81 px/mm), long edge ≤ 4096 px (downscale beyond), 2 mm transparent padding.
  - Paste from other apps: `image/*` → image object; `text/*` → new text box.

**Acceptance Criteria**
- **AC-3.1** Gallery, camera, and clipboard image import each place an image ≤ 1 s for a 12 MP photo; EXIF-rotated photos appear upright; identical image imported twice stores one file.
- **AC-3.2** Rect and freehand crop render correctly, persist, are undoable, and reset to the original.
- **AC-3.3** A single text box containing an Arabic paragraph, a German paragraph (`Druckfestigkeit fₖ = 30 N/mm²`), and an English paragraph renders each paragraph with correct direction & alignment; inline mixed run `قوة F = 5 kN` renders in correct visual order (screenshot tests); cursor navigation is logical; text survives reload exactly.
- **AC-3.4** Opening the IME never moves or rescales the page (camera matrix unchanged before/after, test asserts).
- **AC-3.5** Copy 500 mixed objects → paste into another notebook ≤ 300 ms; relative positions and z-order preserved; ids are new.
- **AC-3.6** External paste matrix (manual, logged): PNG pastes into Google Keep, Gmail compose, Google Docs, and one messaging app with transparent background; PNG pixel (0,0) alpha = 0; black ink copied while on Smart Dark Paper is black (`#1C1C1E`) in the PNG.
- **AC-3.7** Dock: Study shows Text Box & Image; Engineering shows Insert popover (Text · Image · Camera · Paste); all prior ACs remain green.

**Out of Scope**: math, PDF, templates beyond Phase 1, recognition-backed text in clipboard.

---

### Phase 4 — 100 % Offline Math Engine

**Scope**
1. Auto-solve on handwritten `=`: arithmetic, trigonometry in **DEG** (default), powers, roots, π, simple page-scoped variables.
2. **Lasso Calculate**.
3. **Right-Triangle helper** and **Force Decomposition** helper (`Fx`, `Fy`) in the Math popover.
4. ML Kit model management (download `en-US`, `de-DE`, `ar` — `en-US` is the math recognizer; others used in Phase 6) in onboarding/Settings.

**Technical Design**
- *`=` detector* (`:core:sketch`, geometric, no ML): two consecutive line-like strokes, each 3–15 mm long, within ±12° of horizontal, vertical gap 1–5 mm, x-overlap ≥ 60 %. Fires after 600 ms of stylus idle.
- *Expression capture*: strokes left of `=` whose bbox vertically overlaps the `=` band by ≥ 50 % of line height, contiguous with horizontal gaps ≤ 12 mm, stopping at the line start or a gap > 12 mm.
- *Recognition*: ML Kit `DigitalInkRecognizer` (`en-US`) with `WritingArea` = expression bbox; request up to 10 candidates.
- *Normalizer* (`:core:text/MathNormalizer`, pure JVM): `× · ∙ *` and `x` between numeric tokens → `*`; `÷ :` → `/`; `− –` → `-`; `²`, `³` and raised-digit heuristics → `^2`, `^3`; `√x` / `√(…)` → `sqrt(…)`; `π` / `pi` → `pi`; `sin cos tan` and `arcsin asin sin⁻¹` → mXparser names; decimal comma: in DE (or `decimalSeparator = COMMA`) `3,5` → `3.5`; confusables in numeric context `O→0, l|I→1, S→5, Z→2, B→8`; implicit multiplication `2(3+4)` → `2*(3+4)`, `2pi` → `2*pi`.
- *Evaluation*: first candidate (in rank order) that normalizes and parses with mXparser `Expression.checkSyntax()`; `mXparser.setDegreesMode()` set once at app start inside `MathEngine` init and asserted before every evaluation (mXparser mode is global static; `MathEngine` is a Hilt singleton guarded by a `Mutex`); `mXparser.setCanonicalRounding(true)`.
- *Variables*: a captured line of form `name = expression` (name `[A-Za-zα-ω][A-Za-z0-9_]*`, e.g. `a`, `F1`) with a numeric right side defines a `PageVariableEntity`; later expressions may reference defined variables; redefinition replaces; deleting source strokes deletes the variable and invalidates dependent results (re-evaluated or removed).
- *Formatting*: up to 6 significant digits, trailing zeros trimmed; scientific `a·10ⁿ` if |x| ≥ 10⁶ or 0 < |x| < 10⁻⁴; decimal separator per setting/locale; non-finite → `?` ghost (DESIGN_SYSTEM §9.8).
- *Result placement*: `MathResult` anchored 2 mm right of `=` on its baseline, cap height matched to the measured line height; re-evaluated if source strokes change; removed if the `=` is erased.
- *Lasso Calculate*: context-bar action when the selection contains ink; each line evaluated (variables honored); a vertical column of numbers (≥ 2 lines, each a bare number) yields their sum; results shown in a compact result chip with "Insert" (places `MathResult`s).
- *Triangle helper* (right angle at C): inputs any two of `a, b, c, α, β` (at least one side) → solves the rest with `c² = a² + b²`, `sin α = a / c`, `α + β = 90°`; validation (c > a, c > b, 0 < α < 90°); "Insert" draws a labeled vector triangle (VectorShape + text) on the page.
- *Force decomposition*: `F`, `α` (measured from +x, counter-clockwise, DEG) → `Fx = F·cos α`, `Fy = F·sin α`; inverse `Fx, Fy` → `F = √(Fx² + Fy²)`, `α = atan2(Fy, Fx)` normalized to [0°, 360°); TM convention toggle (z down: `Fz = −F·sin α`); "Insert" draws resultant arrow + dashed components with labels.

**Acceptance Criteria**
- **AC-4.1** Normalizer + evaluator unit suite ≥ 200 cases passes, including: `sin(30)=0.5`, `cos(60)=0.5`, `tan(45)=1`, `√16=4`, `2^10=1024`, `3,5·2=7` (DE), `2(3+4)=14`, `2π≈6.28319`, `asin(0.5)=30`, `1/3≈0.333333`.
- **AC-4.2** Variables: `F = 12` then `F·cos(30) =` → `10.3923`; editing `F` to `10` updates the result to `8.66025`.
- **AC-4.3** On-device handwriting set (≥ 50 recorded expressions from the owner): ≥ 90 % correct results end-to-end; failures produce `?` ghost, never a wrong confident result for a candidate that failed to parse.
- **AC-4.4** Result appears ≤ 1.0 s after the second `=` stroke lifts (600 ms idle + ≤ 400 ms compute) on reference device; no frame overruns during recognition.
- **AC-4.5** Lasso Calculate handles multi-line selection and column sums (fixtures).
- **AC-4.6** Triangle & force helpers: unit tests over 100 random valid inputs reproduce inputs within 1e-9 (round-trip); invalid combinations show inline validation; inserted drawings are editable shapes.
- **AC-4.7** Airplane-mode test: all math features work with models already downloaded; with models missing, the Math popover shows one calm "Download handwriting model" row and auto-solve is silently inactive.

**Out of Scope**: symbolic algebra, equation solving for unknowns, units arithmetic, matrices, graph plotting.

---

### Phase 5 — Complete Notebook System

**Scope**
1. **Multi-Tab Notebook Bar** (top bar): up to 8 open notebooks, persisted in `open_tabs`, reorder by drag, close, LRU eviction prompt-free (oldest closed at 9th open).
2. **Subject Templates** (all world-unit geometry, drawn per DESIGN_SYSTEM §3.1 line colors):

| `TemplateType` | Geometry |
|---|---|
| `BLANK` | — |
| `LINED_8MM` | horizontal lines every 8 mm, top margin 20 mm, left margin line at 25 mm (RTL notebooks: right) |
| `GRID_5MM` | 5 mm squares; major line every 25 mm |
| `DOT_5MM` | 0.3 mm dots every 5 mm |
| `MILLIMETER` | 1 mm minor, 5 mm medium, 10 mm major lines (Millimeterpapier) |
| `ISOMETRIC_30` | lines at 30°, 90°, 150°, spacing 5 mm (perpendicular), major every 25 mm |
| `CORNELL` | header 25 mm; cue column 60 mm (left; right for RTL); summary band 50 mm at bottom; notes area lined 8 mm |
| `VOCAB_2COL` | header row 15 mm with editable language labels (default `Deutsch │ العربية`); center divider; lines every 9 mm; column order mirrors when the notebook's primary language is RTL |

3. **PDF annotation**: import via SAF (`OpenDocument`, `application/pdf`); one notebook page per PDF page; **zoom-aware high-DPI rendering**; **expandable side/bottom margin** per page (drag the page edge; presets 0 / 60 / 120 mm; margin uses notebook paper + template); export.
4. **Export**: annotated PDF (source-preserving), page PDF for non-PDF notebooks, PNG per page.
5. **Backup & Restore**: one-tap `.archnote.zip`.

**Technical Design**
- *Tab switching*: keep the current page `PageContent` of the 3 most recent tabs in memory (`PageContentCache`, size-bounded by object count 30k); others reload from DB.
- *PDF tiles*: `PdfRenderer` on a single-thread dispatcher per document; tiles 512 × 512 px rendered at `scale = zoom · pxPerUnit · (254/72)` clamped so a tile set ≤ 64 MB; LRU cache 1/8 of `maxMemory`; during gestures upscale existing tiles, re-render on settle; low-res (72 DPI) full-page placeholder rendered first (< 100 ms).
- *Expandable margin*: page logical size = PDF size + margins; ink may live in margins; PDF content stays at origin.
- *Annotated PDF export* (PdfBox-Android): load source PDF; for each page with margins enlarge MediaBox/CropBox (bottom margin: prepend content-stream `q 1 0 0 1 0 Δy cm` … `Q` to shift original content up); append vector ink as filled paths from `PartitionedMesh` outlines in **true colors**, highlighters with `/BM /Multiply` ExtGState and alpha; images as XObjects; text boxes as embedded fonts (subset). Graphite (textured) strokes rasterized per stroke at 300 DPI. Original text stays selectable.
- *Non-PDF export*: `android.graphics.pdf.PdfDocument` page canvas with `CanvasStrokeRenderer.create(textureStore)` (auto path fallback on software canvas — Ink skill), paper as chosen light paper or white.
- *Backup format* `ArchNote-YYYY-MM-DD-HHmm.archnote.zip`:
  ```
  manifest.json      { "format": "archnote-backup", "formatVersion": 1, "dbSchemaVersion": N,
                       "appVersion": "x.y.z", "createdAt": "ISO-8601", "counts": {...},
                       "files": [{ "path": "...", "sha256": "...", "bytes": n }] }
  db/archnote.db     # produced with SQLite `VACUUM INTO` (consistent snapshot, no WAL)
  media/images/…     # content-addressed
  media/pdf/…
  ```
  Written via SAF `CreateDocument("application/zip")`, streamed (`ZipOutputStream`, no full-file buffering).
- *Restore*: pick file → stream-extract to `cache/backup-staging/` → verify manifest + every sha256 + `formatVersion` supported + `dbSchemaVersion ≤ current` → open staged DB, run migrations, `PRAGMA integrity_check` → close app DB → atomic swap of DB + media directories (old copies kept until success) → restart process. Any failure leaves the current library untouched.

**Acceptance Criteria**
- **AC-5.1** 8 tabs persist across restart; warm switch ≤ 150 ms; 9th open closes the least-recent tab.
- **AC-5.2** All templates render per geometry table (screenshot suite); RTL variants mirror cue/vocab columns; LOD hides minor lines < 6 dp spacing.
- **AC-5.3** 200-page / 50 MB PDF: import ≤ 5 s, first page visible ≤ 1 s after open; at 400 % zoom text is crisp (tile DPI matches zoom; screenshot sharpness metric); memory within §6.2.
- **AC-5.4** Margins: extend right/bottom by drag & presets; ink in margins persists and exports.
- **AC-5.5** Annotated export opens in a standard PDF viewer with original text selectable/searchable, ink vector-crisp at 800 %, highlighters behind ink, black ink black even if exported while Smart Dark Paper is active, margins present.
- **AC-5.6** Backup → wipe app data → restore yields an identical library (per-table row hashes and media sha256 equal). A truncated/corrupted ZIP is rejected with the existing library intact. 1 GB library backs up without OOM (streamed).
- **AC-5.7** All prior ACs green; screenshot suite extended.

**Out of Scope**: PDF form filling, PDF text highlighting by text selection, cloud backup, scheduled automatic backups (MAY be added later via WorkManager to a user-chosen SAF folder).

---

### Phase 6 — Smart Offline Organization & Search

**Scope**
1. **Instant Quick Note**.
2. **Offline rule-based Auto-Organizer** with customizable keywords and Undo snackbar.
3. **Offline 3-language handwriting search** (AR / DE / EN) + text boxes, PDF text, titles, math.

**Technical Design**
- *Quick Note entry points*: Library FAB; static launcher shortcut (`shortcuts.xml`); Quick Settings `TileService`; Android 14+ **Notes role** (`ACTION_CREATE_NOTE`, `QuickNoteActivity` with `showWhenLocked` — while locked, only the new note is visible, never the library). Creates a notebook in **Inbox** with `is_quick_note = true`, Study mode, current default paper, focused page ready for ink.
- *Recognition indexing* (`PageIndexWorker`, unique work per page, `ExistingWorkPolicy.REPLACE`, enqueued 5 s after the last committed diff and when a page is closed): skips if `indexed_version == content_version`. Segments ink strokes into lines (vertical-overlap clustering with 0.6 × median stroke height tolerance, then horizontal gap split at 2 × median letter width), recognizes each line with the recognizers for the notebook's language hints (default all three; script pre-check: lines whose strokes were previously recognized as Arabic go to `ar` first), stores **all top-3 candidates** of every recognizer concatenated into `normalized_text` (maximizes recall), best candidate as `text`. Text boxes, titles, PDF text (PdfBox `PDFTextStripper`, per page), and math expressions are indexed with their own `source`.
- *Normalization* (`:core:text/SearchNormalizer`, applied identically to index and query): Unicode NFKC; casefold; German: `ß→ss`, and `ä/ö/ü` indexed both as `a/o/u` (via `remove_diacritics=2`) and `ae/oe/ue` expansions; Arabic: strip tashkeel (U+064B–U+0652) and tatweel (U+0640), `أ إ آ ٱ → ا`, `ى → ي`, `ة → ه`, `ؤ → و`, `ئ → ي`; Arabic-Indic digits `٠–٩` → `0–9`.
- *Search query*: tokens joined as FTS prefix query (`token*` each, AND); results grouped by notebook → page with thumbnail and highlighted bbox; opening a result flashes the bbox with `selectionTint` for 1.2 s.
- *Auto-Organizer* (`:core:text/OrganizerScorer`, pure JVM), runs when a notebook in Inbox is closed, a PDF is imported, or 20 s after a Quick Note's first page header is written:
  - Signals & weights: title ×3, PDF filename ×3, handwritten header (recognized text of strokes in top 18 % of page 1) ×2, PDF text of first 2 pages ×1 per distinct keyword hit (cap 3).
  - Matching: normalized keyword vs normalized tokens; whole-token match, plus **substring match for keywords ≥ 5 chars** (German compounds: `Stahlbeton` ⊃ `beton`).
  - Decision: best subject score `S1 ≥ 3.0` **and** `S1 ≥ 1.5 × S2` → move notebook, write `OrganizerEventEntity`, show Snackbar "Moved to Baustoffkunde · Undo" (8 s). Otherwise stays in Inbox with a non-intrusive suggestion chip on its card (no snackbar).
  - Never moves a notebook the user has manually filed, and never moves out of a non-Inbox subject.
  - Default keywords (editable per subject in Settings; user edits persisted with `is_user_defined`):

| Subject | Default keywords |
|---|---|
| Technische Mechanik | TM, Technische Mechanik, Statik, Kinematik, Kinetik, Kraft, Kräfte, Moment, Lager, Auflager, Auflagerkraft, Fachwerk, Schnittgröße, Querkraft, Normalkraft, Biegemoment, Biegung, Festigkeit, Spannung, Freikörperbild, Gleichgewicht, Mechanics, statics |
| Baustoffkunde | Baustoffkunde, Baustoff, Beton, Zement, Mörtel, Gesteinskörnung, Zuschlag, Bindemittel, Stahl, Holz, Mauerwerk, Ziegel, Druckfestigkeit, Wasserzementwert, w/z, Frischbeton, Festbeton, Bitumen, Dämmstoff |
| Geometrie | Geometrie, Darstellende Geometrie, Projektion, Axonometrie, Isometrie, Perspektive, Grundriss, Aufriss, Schnitt, Ebene, Kegel, Zylinder, Durchdringung, Fluchtpunkt |
| Physik | Physik, Bauphysik, Energie, Wärme, Wärmeleitung, U-Wert, Feuchte, Schall, Akustik, Optik, Schwingung, Welle, Thermodynamik, Druck, Dichte, physics |
| Sprachen | Deutsch, Englisch, English, Arabisch, عربي, العربية, Vokabeln, Vokabel, Grammatik, Wortschatz, Vocabulary, Grammar, Übersetzung, ترجمة, قواعد |

**Acceptance Criteria**
- **AC-6.1** Quick Note from launcher shortcut, QS tile, and Notes role reaches an inkable page within §6.2 budget; lock-screen note cannot navigate to the library.
- **AC-6.2** Organizer on a labeled set of ≥ 60 notebooks (titles, PDFs, handwritten headers, mixed languages): ≥ 90 % filed correctly among those it files, ≥ 75 % coverage, **0** moves of manually filed notebooks; Undo restores the original subject in one tap and marks the event `undone`.
- **AC-6.3** Keyword editor: add/remove/weight keywords per subject; changes affect the next scoring run (unit + UI tests).
- **AC-6.4** Airplane mode, models downloaded: handwritten `Beton` found by query `beton`; `Druckfestigkeit` found by `druckfest`; `Größe` found by `grosse` and `groesse`; handwritten `خرسانة` found by `خرسانه` and by diacritized `خَرَسانة`; English `concrete` found by `concr`.
- **AC-6.5** Search over 10,000 indexed lines returns in ≤ 100 ms (P95); indexing never causes frame overruns in the editor (worker runs off main; benchmark verified).
- **AC-6.6** Re-index is incremental (`indexed_version` check); deleting strokes removes stale lines on the next index pass.
- **AC-6.7** Full regression: every AC from Phases 1–5 green; release build signed; final screenshot suite and benchmark report attached.

**Out of Scope**: semantic/AI search, cross-device search, auto-tagging beyond subjects.

---

## 8. Definition of Done (every task, every phase)
1. Code follows §3 boundaries and the binding skills; no TODOs without an issue reference.
2. All gates in §6.6 green; new logic covered per §6.4.
3. UI complies with DESIGN_SYSTEM laws; design review checklist (DESIGN_SYSTEM §12) attached to UI PRs.
4. No regressions in the screenshot suite (§6.5) or performance budgets (§6.2).
5. Room schema exported; migrations tested.
6. Phase report written; **stop for owner review**.

## 9. Glossary
| Term | Meaning |
|---|---|
| Wet ink / Dry ink | In-progress front-buffered strokes (`InProgressStrokes`) / finalized immutable `Stroke`s rendered by `CanvasStrokeRenderer` |
| World unit | 0.1 mm on the page |
| Festlager / Loslager | Pinned (2 reactions) / roller (1 reaction) support |
| Einspannung | Fixed (clamped) support, 3 reactions |
| Gelenk | Hinge |
| Pendelstütze | Two-hinged pendulum column/strut |
| Streckenlast | Distributed line load `q` (kN/m) |
| Maßlinie | Dimension line (DIN 406) |
| Baustoffkunde | Building materials science |
| TM | Technische Mechanik (engineering mechanics) |
| DIN line widths | ISO 128 / DIN 15 series 0.13, 0.18, 0.25, 0.35, 0.5, 0.7 mm |

## 10. Decisions Confirmed at Phase 1 Kickoff
1. **Reference / target device**: **HONOR MagicPad 4** — APPROVED. Tablet layout, high-refresh-rate stylus latency, and §6.2 memory/frame budgets are optimized for this device.
2. **ADR-01 custom brushes & fallback**: **APPROVED**. Proceed with the build-only `:tools:brushgen` generator + verification test confirming `androidx.ink 1.0.0` loads `.brush` assets cleanly, with safe stock fallback (Graphite → textureless marker, Dotted/Dash-Dot → dashed) if needed.
3. **ADR-06 palm rejection spike (S-1) & fallback (F-1)**: **APPROVED**. Run the stylus-only event filtering check first. True hardware palm rejection (stylus draws ONLY, fingers exclusively pan/zoom) is non-negotiable; if the Compose `InProgressStrokes` surface leaks finger touches into ink, immediately use the `InProgressStrokesView` fallback (F-1) and record it as a documented exception here.
4. **ADR-08 `PdfBox-Android`**: **APPROVED**.
5. **ADR-10 one-time Wi-Fi download for ML Kit offline models**: **APPROVED**.
6. **Smaller architectural defaults (`minSdk` 29, 0.1 mm physical world units, whole-stroke eraser in v1, `mXparser 6.1.0` for personal university use)**: **ALL APPROVED**.
