# ArchNote — Phase 1 Completion Report

- **Date:** 2026-12-05
- **Target / Reference Tablet:** HONOR MagicPad 4
- **Runtime Ink Version:** `androidx.ink:*` **1.0.0** (all 11 modules pinned & verified by `verifyInkVersions`)
- **Build Target:** `compileSdk = 36`, `targetSdk = 36`, `minSdk = 29`, JVM 17, Gradle 8.11.1, AGP 8.9.1, Kotlin 2.1.21, KSP (zero `kapt`)
- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk` (38.57 MB, bundles `lib/arm64-v8a/libink.so` and `libgraphics-core.so`)

---

## 1. Spike S-1 Result (Hardware Palm Rejection & Input Routing)

**Result: PASSED on pure Compose `androidx.ink.authoring.compose.InProgressStrokes` (No View-API fallback F-1 required).**

- **Bytecode & Architecture Verification:** Inspected `androidx.ink.authoring.compose.InProgressShapesKt$InProgressShapesImpl` in `ink-authoring-compose-android:1.0.0`. Confirmed it observes `PointerEventPass.Main`, checks `change.isConsumed` before starting or continuing a shape (canceling any active stroke if consumed), requires `!isConsumed` via `changedToDown(change)`, and skips `startShape` whenever `nextBrush()` returns `null`.
- **Double-Defense Implementation (`:core:ink`):**
  1. `InputRouter` is placed **after** `InProgressStrokes` using `Modifier.pointerInputWithSiblingFallthrough` (`PointerInputModifierNode` with `sharePointerInputWithSiblings() = true`) and inspects all events in `PointerEventPass.Initial`.
  2. Every `PointerType.Touch` event (fingers & resting palm), every `PointerType.Eraser` / barrel-button (`BUTTON_STYLUS_PRIMARY`) event, and every Lasso/Eraser tool stylus event is **consumed in `Initial`**, preventing any touch pointer from ever reaching `InProgressStrokes` unconsumed.
  3. Resting palm (`touchMajor >= 12 mm`), OS-cancelled touches (`FLAG_CANCELED`), and any touch arriving while a stylus is down or within the 500 ms stylus grace window are ignored for their entire pointer lifetime.
  4. `InProgressStrokes.nextBrush` additionally gates on `routerState.allowNextStylusBrush`, guaranteeing by construction that fingers/palms can never start wet ink.
- **Automated Verification:** `InputRouterPalmRejectionTest` passed 5/5 tests (200 finger sequences → 0 ink fallthroughs, concurrent finger during stylus → ignored, stylus eraser end → eraser route, focal-point pinch zoom locked within ±0.5 px).

---

## 2. Custom Brushes (ADR-01) Status

- Isolated build-only generator module `:tools:brushgen` (`androidx.ink:ink-brush:1.1.0-alpha03`, never depended on by `:app`) compiles cleanly (`:tools:brushgen:compileDebugKotlin` & `:tools:brushgen:compileDebugAndroidTestKotlin` passed).
- Seamless 256×256 tileable `pencil_grain.png` texture generated in `core/ink/src/main/res/drawable-nodpi/pencil_grain.png` and registered in `AppTextureBitmapStore`.
- `BrushRegistry` pins explicit `V1` stock families (`StockBrushes.pressurePen(V1)`, `marker(V1)`, `highlighter(SelfOverlap.DISCARD, V1)`, `dashedLine(V1)`), decodes pre-serialized `.brush` assets from `assets/brushes/` under `@OptIn(ExperimentalInkCustomBrushApi::class)`, and activates documented ADR-01 safe fallbacks automatically when pre-serialized `.brush` binaries are absent (Graphite → 85% alpha marker; Dotted/Dash-Dot → V1 dashed line). Run `:tools:brushgen:connectedDebugAndroidTest` on-device to bake `.brush` binary assets into `core/ink/src/main/assets/brushes/` and verify via `:core:ink:connectedDebugAndroidTest` (`BrushAssetDecodeTest`).

---

## 3. Delivered Phase 1 Scope

| Area | Implemented Details |
|---|---|
| **Multi-module Gradle** | `:app`, `:core:common`, `:core:model`, `:core:sketch`, `:core:designsystem`, `:core:ink`, `:core:domain`, `:core:database`, `:core:data`, `:feature:canvas`, `:feature:library`, `:feature:settings`, `:tools:brushgen` |
| **Guards** | `verifyInkVersions` (40 resolved `androidx.ink:*` entries = `1.0.0`), `verifyNoTelemetry` (0 telemetry SDKs), `verifyNoKapt` (0 kapt plugins) |
| **Wet/Dry Ink Canvas** | Front-buffered `InProgressStrokes` + `input-motionprediction:1.0.1` + synchronous `pendingStrokes` handoff buffer (zero flicker) + `SpatialIndex` culling + HONOR MagicPad 4 max native refresh-rate window preference |
| **Brushes & Line Styles** | Fountain, Ballpoint, DIN Technical Fineliner (`0.13 / 0.18 / 0.25 / 0.35 / 0.50 / 0.70 mm` discrete chips), Graphite Pencil (2H / HB / 2B + `pencil_grain.png`), Behind-Ink Smart Highlighter (`BlendMode.Multiply` light / `BlendMode.Screen` Smart Dark + 350 ms hold-to-straighten ±3° horizontal snap), 4 ISO line styles, 3 persisted Favorite Pen Slots per mode, 48 dp live real-Brush preview stroke |
| **Papers & Backgrounds** | Warm Ivory (`#FAF8F5` default), Classic Cream (`#F5F0E6`), Pure White (`#FFFFFF`), Smart Dark Paper (`#1A1B1E` with screen-only OKLCH `DisplayInkMapper`, WCAG AA ≥ 4.5:1 guaranteed); crisp zoom-independent LOD templates: Blank, 5 mm Grid, Dotted 5 mm, Ruled 8 mm, Isometric 30° |
| **Paper-First UX** | Zero-Overlap single nullable `TransientSurface?` (`Z-1`), synchronous stylus dismissal (`Z-2` / `Z-3`), 300 ms Auto-Retreat dock + top bar (`R-1`..`R-5`), Retreated Edge Handle (`40×4 dp` visual, `72×32 dp` hit, 8 dp above gesture inset), Instant Recall via handle tap / inward swipe ≥ 24 dp / single-finger tap (`IR-1`..`IR-4`), per-mode Pin toggle, Study & Languages ↔ Engineering & Math mode switch |
| **Editing & Persistence** | 100-step linear Undo/Redo (+ 2-finger Undo / 3-finger Redo), world-space geometry Stroke Eraser (`MutableParallelogram` + `Intersection.intersects`), Basic Lasso freehand selection / move / recolor / delete, full 17-table Room v1 schema (`1.json` exported) + coalescing `PageWriteQueue` autosave |
| **Library & Settings** | Adaptive 2-pane Library (6 seeded subjects, 3:4 notebook cover cards with subject spine, Quick Note FAB, create/rename/delete) + Settings (Handedness, Dock Anchor, Eraser Size, Follow system dark theme) |

---

## 4. Automated Verification Results

- `verifyInkVersions`: **PASSED** (40/40 `androidx.ink:*` resolved strictly to `1.0.0`)
- `verifyNoTelemetry`: **PASSED**
- `verifyNoKapt`: **PASSED**
- Unit Tests (**20/20 passed, 0 failures**):
  - `UuidV7Test`: 1/1 passed
  - `PageHistoryTest`: 1/1 passed
  - `InputRouterPalmRejectionTest`: 5/5 passed
  - `DisplayInkMathTest`: 4/4 passed (including 12 standard swatches + 1,000 random dark colors WCAG AA ≥ 4.5:1 on `#1A1B1E`)
  - `SketchGeometryTest`: 3/3 passed
  - `ChromeStateHolderTest`: 6/6 passed (`Z-1`, `Z-2`, `R-1`, `R-4`, `R-5`, `IR-1`, `IR-2`, `IR-4`)
- `:app:assembleDebug`: **BUILD SUCCESSFUL**

---

## 5. On-Tablet Verification Checklist (HONOR MagicPad 4)

Awaiting owner testing on the HONOR MagicPad 4 before starting Phase 2:
1. Write across all 4 paper palettes (especially Smart Dark Paper toggle) and verify zero stray finger/palm marks while resting hand on screen.
2. Pan & pinch-zoom (0.5x–6.0x) with fingers while drawing with stylus; verify crisp templates and exact wet→dry alignment with zero flicker.
3. Verify 300 ms Auto-Retreat dock, Edge Handle tap/swipe recall, single-finger tap recall, Pin toggle, and Study ↔ Engineering mode switch.
4. Test all 5 brushes, DIN Fineliner widths, Smart Highlighter behind-ink + 350 ms hold-to-straighten, Stroke Eraser, Lasso move/recolor/delete, Undo/Redo (buttons + 2/3-finger taps), and autosave survival after closing and reopening the app.
