# ArchNote — Design System

> **Status:** Binding blueprint · **Version:** 1.1 · **Date:** 2026-12-05
> **Scope:** Every pixel, motion, and interaction rule of ArchNote. Every phase defined in [`PROJECT_SPEC.md`](PROJECT_SPEC.md) MUST comply with this document. A deviation needs an explicit amendment to this file (with version bump) **before** implementation — never a silent exception in code.
>
> **Normative language:** **MUST / MUST NOT** = hard law, verified by test or review gate. **SHOULD** = default; deviation requires a written justification in the PR. **MAY** = optional.

---

## 0. Design Thesis

ArchNote is a **paper notebook that happens to be smart**. The student is in a lecture hall for 90 minutes; the app must disappear. The canvas is the product — chrome is a guest that leaves the room when the pen moves.

| Principle | Meaning in practice |
|---|---|
| **Paper-First** | The page owns ≥ 96 % of the screen while writing. Chrome retreats automatically; it never covers ink while the stylus is down. |
| **One thing at a time** | Exactly one transient surface (popover / panel / sheet) may exist. Opening a second closes the first. |
| **Calm, warm, precise** | GoodNotes warmth (ivory paper, soft depth, crafted pens) + Honor/Huawei Notes fluidity (springy motion, effortless recall) + engineering precision (DIN line widths, exact angles). |
| **Silent intelligence** | Math results, shape snapping, auto-filing happen inline with a subtle visual cue and a single Undo path — no dialogs, no toasts, no badges. |
| **Offline, forever** | No spinner waiting for a network. No account wall. A notebook opened in 2031 renders identically to the day it was written. |

---

## 1. Aesthetic Direction

### 1.1 Visual Language
- **Refined Material 3** (tablet expression): M3 components and type scale, but with a custom, low-chroma brand scheme. **Dynamic color (Material You) is OFF** — the palette is part of the calm identity and must not shift with the wallpaper.
- **Generous whitespace:** chrome is compact and floats; content gets the room.
- **Thin, consistent stroke iconography** (§5).
- **Subtle glassmorphic floating surfaces** (§4.4): translucent, hairline-edged, softly shadowed. **No live backdrop blur** (performance law P-3, §9).
- **Zero visual noise:** no gradients on chrome, no badges, no red dots, no counters, no illustrations inside the editor, no decorative animation loops.

### 1.2 Mood Board in Words
- *Paper:* uncoated ivory stock under warm daylight; faint grid printed in pale graphite.
- *Chrome:* frosted acrylic drafting tools resting on the desk.
- *Accent:* a single desaturated "Drafting Blue" — the color of a technical-pen cap — used sparingly for selection and focus only.

---

## 2. Color Tokens

All tokens live in `:core:designsystem` as `ArchNoteColors` (an `@Immutable` data class provided via `LocalArchNoteColors`) and map onto a M3 `ColorScheme`. Hex values are sRGB; `@ NN %` means alpha.

### 2.1 Chrome (UI) — Light

| Token | Value | Use |
|---|---|---|
| `desk` | `#ECE9E4` | Area around pages when zoomed out; Library background |
| `surface` | `#FFFFFF` | Opaque sheets, dialogs, Library cards |
| `surfaceGlass` | `#FFFFFF @ 82 %` | Dock, popovers, top bar, selection bar |
| `surfaceGlassEdge` | `#FFFFFF @ 60 %` | 1 px inner top highlight on glass |
| `outlineHairline` | `#000000 @ 8 %` | 1 px borders, separators |
| `onSurface` | `#1F1F22` | Primary text & icons |
| `onSurfaceVariant` | `#5E5E66` | Secondary text, inactive icons |
| `onSurfaceDisabled` | `#1F1F22 @ 38 %` | Disabled (rare — see L-9) |
| `primary` (Drafting Blue) | `#33598C` | Focus rings, selected-tool indicator, links |
| `onPrimary` | `#FFFFFF` | Content on primary |
| `primaryContainer` | `#DCE6F5` | Selected-tool pill background |
| `onPrimaryContainer` | `#102A4C` | Icon on selected pill |
| `selectionTint` | `#33598C @ 14 %` | Lasso fill, selected text background |
| `selectionStroke` | `#33598C` | Lasso path (1.5 dp, dash 6/4 dp), handles |
| `snapGuide` | `#D2601A @ 85 %` | Ruler/shape snap guides & angle readouts only |
| `destructive` | `#B3261E` | Destructive confirmation buttons only |
| `scrim` | `#000000 @ 32 %` | Behind modal sheets (never during inking) |

### 2.2 Chrome (UI) — Dark

| Token | Value |
|---|---|
| `desk` | `#0E0F11` |
| `surface` | `#1E1F23` |
| `surfaceGlass` | `#26282C @ 84 %` |
| `surfaceGlassEdge` | `#FFFFFF @ 6 %` |
| `outlineHairline` | `#FFFFFF @ 10 %` |
| `onSurface` | `#E6E4E1` |
| `onSurfaceVariant` | `#A3A1A8` |
| `onSurfaceDisabled` | `#E6E4E1 @ 38 %` |
| `primary` | `#A9C2E8` |
| `onPrimary` | `#10243F` |
| `primaryContainer` | `#2A3E5C` |
| `onPrimaryContainer` | `#DCE6F5` |
| `selectionTint` | `#A9C2E8 @ 18 %` |
| `selectionStroke` | `#A9C2E8` |
| `snapGuide` | `#FF9D5C @ 90 %` |
| `destructive` | `#F2B8B5` |
| `scrim` | `#000000 @ 48 %` |

Chrome theme follows the system (`isSystemInDarkTheme()`), independent of the paper choice (§3).

### 2.3 Contrast Requirements (MUST)
- Text on any chrome surface: ≥ 4.5 : 1 (WCAG AA). Icons and focus indicators: ≥ 3 : 1.
- Glass contrast is evaluated against the **worst-case background** (pure black ink at 100 % under the glass for light; `#E9E7E4` remapped ink for dark). Glass alpha values above were chosen to satisfy this; changing them requires re-verification.

---

## 3. Paper & Eye-Comfort System

### 3.1 Paper Palettes

| Paper | Background | Minor template line | Major template line | Page edge shadow | Intended use |
|---|---|---|---|---|---|
| **Warm Ivory** *(default)* | `#FAF8F5` | `#2B2118 @ 9 %` | `#2B2118 @ 15 %` | `#000000 @ 6 %`, y 1 dp, blur 3 dp | All-day lectures |
| **Classic Cream** | `#F5F0E6` | `#3A2C14 @ 10 %` | `#3A2C14 @ 16 %` | same | Long reading / languages |
| **Pure White** | `#FFFFFF` | `#000000 @ 8 %` | `#000000 @ 14 %` | same | Drafting, photo-heavy pages, export match |
| **Smart Dark Paper** | `#1A1B1E` | `#FFFFFF @ 7 %` | `#FFFFFF @ 12 %` | `#000000 @ 40 %`, y 1 dp, blur 4 dp | Night study |

- Template lines are **always** drawn under all ink and are never exported darker than these values.
- Page corner radius on screen: **2 dp** (paper, not a card). Gap between pages in continuous scroll: **24 dp**. Desk color (§2.1) shows around pages.

### 3.2 Smart Dark Mode — Ink Luminance Mapping (Display-Only)

**Law D-1:** Stored stroke data always contains the **true** ink color. Dark-paper remapping is a pure *render-time* transform. Exports (PDF, PNG, clipboard image) always use true colors on light paper.

**Algorithm `DisplayInkMapper.map(trueColor, paper)`** (implemented in `:core:ink`, unit-tested, deterministic):
1. If `paper != SmartDark` → return `trueColor`.
2. Convert sRGB → **OKLCH** (L ∈ [0, 1]).
3. If `L ≥ 0.62` → return `trueColor` unchanged (already legible on `#1A1B1E`).
4. Else `L' = clamp(1.0 − 0.85 · L, 0.62, 0.93)`; `C' = 0.9 · C`; `h' = h`; gamut-clip to sRGB by reducing chroma; preserve alpha.
5. Return the result.

| True ink | Displayed on Smart Dark Paper |
|---|---|
| Ink Black `#1C1C1E` | soft off-white ≈ `#E9E7E4` |
| Royal Ink Blue `#2449A8` | light periwinkle (same hue) |
| Crimson `#C62828` | lifted coral-red (same hue) |

Minimum resulting contrast against `#1A1B1E`: **≥ 4.5 : 1** (OKLCH L 0.62 ≈ relative luminance 0.24).

**Implementation contract:** the mapped brush is produced with `brush.copyWithComposeColor(mapped)` and the display stroke via `stroke.copy(brush = mappedBrush)` (color-only change ⇒ mesh is reused by `androidx.ink`). Mapped strokes are cached per `(strokeId, paper)` and computed on `Dispatchers.Default`, never inside `onDraw`.

**Highlighters on dark paper:** the highlighter layer composites with `BlendMode.Screen` at the stored alpha × 0.8 instead of `BlendMode.Multiply` (Multiply is invisible on dark). Images are **never** inverted; they receive a 6 % black overlay to soften glare.

### 3.3 Paper Selection Rules
- Default paper per notebook = Warm Ivory. Paper is a notebook property with optional per-page override (PDF pages default to their own white page and are never tinted).
- **"Follow system at night"** (setting, default ON): when the system is in dark theme, non-PDF pages render with Smart Dark Paper unless the notebook is set to "Always light". The underlying notebook paper setting is unchanged.

---

## 4. Layout Geometry

### 4.1 Spacing, Radius & Elevation Scales

| Spacing token | dp | | Radius token | dp |
|---|---|---|---|---|
| `space1` | 4 | | `radiusXs` | 8 (swatches, chips) |
| `space2` | 8 | | `radiusSm` | 12 (tabs, text fields) |
| `space3` | 12 | | `radiusMd` | 16 (Library cards) |
| `space4` | 16 | | `radiusLg` | 20 (popovers, panels) |
| `space6` | 24 | | `radiusXl` | 28 (dock pill) |
| `space8` | 32 | | `radiusFull` | 50 % |
| `space12` | 48 | | | |

| Elevation token | Compose spec | Use |
|---|---|---|
| `elevationGlass` | `shadow(12.dp, shape, ambientColor = Black@8%, spotColor = Black@12%)` | Dock, popovers |
| `elevationSheet` | `shadow(16.dp, …, ambient Black@10%, spot Black@16%)` | Modal sheets (outside inking) |
| `elevationPage` | per §3.1 page edge shadow | Paper pages |

### 4.2 Touch Targets
- Minimum interactive target **48 × 48 dp** everywhere. Visual size may be smaller (icons 24 dp, handles 10 dp) but the hit area MUST be ≥ 48 dp.
- Minimum distance between two adjacent targets' visual edges: **4 dp**.

### 4.3 Adaptive Placement (Window Size Classes)

Decided exclusively by `currentWindowAdaptiveInfo().windowSizeClass` — never by orientation or `screenWidthDp`.

| Width class | Dock form | Default position | Top bar |
|---|---|---|---|
| **Expanded** (≥ 840 dp) | Horizontal pill | Bottom-center, `space4` above `WindowInsets.mandatorySystemGestures.bottom` | Full (tabs visible) |
| **Medium** (600–839 dp) | Vertical rail pill | Trailing edge (leading for left-handed setting), vertically centered | Compact (current tab + switcher) |
| **Compact** (< 600 dp, split-screen) | Vertical rail pill, Engineering cluster in overflow popover | Trailing edge | Compact |

User MAY drag the dock to any of the three supported anchors (bottom, left, right); it snaps to the nearest one with the recall spring. Chrome mirrors in RTL layout direction; **the canvas and its content never mirror.**

### 4.4 The Floating Pen Case Dock (v1.1 — Realistic Illustrated Honor Notes Style)

| Property | Value |
|---|---|
| Shape | Glassmorphic floating pen case pill, `radiusXl` (28 dp), `surfacePopover` (~95 % legibility) + hairline + elevation |
| Thickness | 54 dp pill base + 12 dp upward/inward pen-protrusion zone (unclipped outer container) |
| Illustrated Tools | Custom vector-drawn vertical pen illustrations protruding cleanly toward the paper: Fountain Pen (split metallic nib), Ballpoint (conical tip), DIN Fineliner (stepped technical needle), Graphite Pencil (sharpened wood cone + hex barrel), Smart Highlighter (angled chisel felt tip), Block Eraser (two-tone rubber + drafting sleeve), and dashed Lasso loop |
| Active Pop-Up | Selected tool rises **12 dp** toward the paper via `graphicsLayer` spring animation (`dampingRatio = 0.70`, `stiffness = 480`) and dynamically tints its nib/accent band with the active ink color |
| Quick Color Cluster | Built-in cluster of 5 compact color swatches on the trailing end of the dock for 1-tap color switching without opening a popover; tapping the active pen a second time opens detailed size/style/custom-color configuration |
| Cluster separator | 1 dp × 26 dp `outlineHairline`, 4 dp horizontal margin each side |
| Labels | None. Long-press shows accessibility/tooltip description. |
| Pin toggle | Trailing 40 dp item (`push_pin`, 18 dp icon); pinned = FILL 1 + `primary` tint |
| Mode switch | Leading item; glyph `menu_book` (Study) / `architecture` (Engineering) |
| Transient Zoom Pill | Compact translucent pill (`260%` + Lock/Unlock zoom toggle) below top bar during pinch-zoom, auto-fading after 1.5 s |

### 4.5 Edge Handle (Retreated Dock)

| Property | Value |
|---|---|
| Visual | Pill 40 × 4 dp (rotated 90° for side docks), `onSurface @ 28 %` |
| Position | Centered on the dock's anchor edge; bottom anchor sits **8 dp above `WindowInsets.mandatorySystemGestures.bottom`** so it never collides with the system home gesture |
| Hit area | 72 × 32 dp invisible |
| Side anchors | `Modifier.systemGestureExclusion` applied to the handle hit rect **only** (≤ 200 dp tall, per platform limit) |
| Idle | Static; no pulsing, no hint animation after first-run |

### 4.6 Popovers & Panels

| Property | Value |
|---|---|
| Anchor | Opens from the invoking dock item; 12 dp gap; transform origin = anchor point |
| Width | 288 dp min · 360 dp max |
| Max height | 50 % of window height; internal scroll beyond |
| Padding | 16 dp; section gap 16 dp; row gap 12 dp |
| Surface | `surfaceGlass`, `radiusLg`, hairline, `elevationGlass` |
| Color swatches | 32 dp circles in 6-column grid, 12 dp gaps; selected = 2 dp `primary` ring with 2 dp paper-colored inset |
| Size control | Discrete chips for DIN Fineliner; continuous slider (M3 `Slider`, 4 dp track) for others; **live preview stroke** rendered with the real `Brush` via `CanvasStrokeRenderer` (48 dp tall preview row) |
| Dismissal | See Laws Z-1…Z-4 (§6) |

### 4.7 Top Bar (Editor)
- Height 48 dp, `surfaceGlass`, floats `space2` below the status bar inset; not full-bleed.
- Content (Expanded): back · notebook tabs (Phase 5) · page indicator `12 / 30` · undo · redo · overflow.
- Retreats together with the dock (slides up by its height + 8 dp) and recalls together with it.

### 4.8 Selection Context Bar
- Appears 16 dp above (or below if no room) the selection bounds; 44 dp tall glass pill; max 6 actions + overflow (Cut, Copy, Delete, Color, Calculate*, Convert*) — `*` only when applicable.
- While a selection exists, the dock does not auto-retreat and the context bar counts as the **single open surface**.

### 4.9 Library (non-editor)
- `NavigableListDetailPaneScaffold`: Subjects list pane (280 dp) + notebook grid.
- Notebook cover: 3 : 4 card, `radiusMd`, paper-colored face, 6 dp subject-color spine on the leading edge, title `titleMedium`, last-edited `labelMedium onSurfaceVariant`. Adaptive grid min cell 168 dp, 24 dp gutters.
- The only FAB in the app: Library "New note" (Quick Note), `primary`, 56 dp.

---

## 5. Typography & Iconography

### 5.1 Fonts (bundled in `res/font`, OFL-licensed, zero network)
| Role | Family |
|---|---|
| UI Latin (EN/DE) | **Inter** (variable, `wght` 400/500/600) |
| UI Arabic | **IBM Plex Sans Arabic** (400/500) |
| Text boxes default (mixed AR/DE/EN) | **IBM Plex Sans Arabic** — covers Arabic + full Latin incl. `ä ö ü ß` in one consistent family |
| Text boxes alt. | **Noto Naskh Arabic** (traditional Arabic) · **Inter** (Latin-only notes) |
| Math results & dimensions | **Inter** with `tnum` (tabular numerals) feature |

### 5.2 Type Scale (chrome only — canvas text sizes are in physical units, see PROJECT_SPEC §4)
| Style | Size / line height | Weight |
|---|---|---|
| `titleLarge` | 22 / 28 sp | 500 |
| `titleMedium` | 16 / 24 sp | 500 |
| `bodyLarge` | 16 / 24 sp | 400 |
| `bodyMedium` | 14 / 20 sp | 400 |
| `labelLarge` | 14 / 20 sp | 500 |
| `labelMedium` | 12 / 16 sp | 500 |
| `labelSmall` | 11 / 16 sp | 500 |

Chrome respects font scale up to 1.3×; dock icons do not scale.

### 5.3 Icons
- Base set: **Material Symbols Rounded**, exported as VectorDrawables at **weight 300, grade 0, optical size 24**; FILL 0 (default) and FILL 1 (selected) variants. Stored in `:core:designsystem/src/main/res/drawable/ic_*.xml`.
- Custom glyphs (fineliner, graphite pencil, ruler, line styles, every engineering stamp, triangle helper) MUST be drawn on the same 24 dp grid: 2 dp keyline padding, **1.5 dp stroke**, round caps & joins, no fills except selected state.
- One icon style app-wide. Mixing outlined/filled/sharp sets is forbidden.

---

## 6. Paper-First Laws (NON-NEGOTIABLE)

Every law has an ID referenced by tests (`@Law("Z-1")` annotation on test methods) and PR reviews.

### 6.1 Zero-Overlap Laws
- **Z-1 · Single surface.** At most ONE transient surface (popover, panel, color picker, stamp picker, template picker, selection context bar, math helper) exists at any instant. Enforced **by type**: `ChromeState.activeSurface: TransientSurface?` (a single nullable sealed value). Opening surface B replaces A atomically in one state update; there is no list of open surfaces anywhere in the codebase.
- **Z-2 · Stylus dismisses instantly.** When a pointer of type `PointerType.Stylus` or `PointerType.Eraser` (MotionEvent `TOOL_TYPE_STYLUS` / `TOOL_TYPE_ERASER`) goes down on the page, `activeSurface` is set to `null` **during that same event dispatch** (observed in `PointerEventPass.Initial`, not consumed). The surface stops accepting input immediately and fades out over 80 ms.
- **Z-3 · Dismiss-and-draw.** The stylus-down that dismisses a surface is **not swallowed**: it begins a stroke in the same gesture. No stroke is ever lost to a dismissal.
- **Z-4 · Finger dismissal.** A finger tap outside the surface dismisses it and IS consumed (does not also pan, recall, or deselect).
- **Z-5 · No surface on top of active ink.** No chrome may appear or move over the canvas while a stylus pointer is down, except the snap-guide overlay (§7.4) and stroke-anchored previews (shape snap ghost).

### 6.2 Auto-Retreat Dock Laws
- **R-1 · Trigger.** When the dock is visible, unpinned, no selection is active, and the IME is hidden, a stylus `DOWN` on the page starts a **300 ms debounce**. When it elapses, the dock and top bar retreat — whether or not the stylus is still down. Any interaction with chrome during the window cancels the timer.
- **R-2 · Retreat motion.** Translate fully off the anchor edge (distance = dock thickness + margin + 24 dp shadow clearance) with `tween(220 ms, FastOutLinearInEasing)`, alpha 1 → 0 over the same curve. The edge handle fades in (0 → 28 %) over 150 ms, starting 120 ms after retreat start.
- **R-3 · Pure page.** After retreat, the only chrome on screen is the edge handle (and the status bar unless the user enabled "Hide system bars while writing"). The page is "User + Pen + Paper".
- **R-4 · Pin.** When pinned, R-1 never triggers. Pin state is remembered **per workspace mode** (default: Study = unpinned, Engineering = unpinned). Pinning is a single tap on the dock pin; no confirmation.
- **R-5 · Never retreat** in: Library, settings, text-editing (IME visible), an active selection, ruler-move gestures, or a running modal flow (crop, backup).

### 6.3 Instant Recall Laws
- **IR-1 · Recall gestures** (any one recalls dock + top bar):
  1. Tap the edge handle.
  2. Swipe inward from the edge handle hit area ≥ 24 dp (bottom anchor: swipe must start above the mandatory system gesture inset).
  3. A **single-finger tap on empty canvas**: one `PointerType.Touch` pointer, movement < touch slop, duration < 250 ms, no second pointer within the gesture, not on an object or handle.
- **IR-2 · Precedence of a single-finger tap:** (a) dismiss open surface (Z-4) → else (b) clear active selection → else (c) recall dock if retreated → else no-op.
- **IR-3 · Recall motion.** `spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow /* 400f */)` on translation; alpha 0 → 1 with `tween(140 ms, LinearOutSlowInEasing)`. Edge handle fades out over 100 ms. Recall is interruptible: a stylus-down mid-recall immediately reverses into retreat (no wait for the spring to settle).
- **IR-4 · Recall restores state.** The dock returns with the same mode, selected tool, and scroll position of its clusters. It never reopens the previously open popover.

### 6.4 Anti-Clutter Laws
- **L-1** No toasts. The only transient message is the M3 Snackbar with an **Undo** action (auto-filing, scribble-erase bulk delete, page delete, restore), 8 s, bottom-start, max one at a time.
- **L-2** No badges, dots, counters, "new" labels, or coach marks after the 3-screen first-run intro.
- **L-3** No modal dialogs during an editing session except destructive confirmations (delete notebook, restore backup) and the crop flow.
- **L-4** One accent color (`primary`) in chrome at a time; `snapGuide` orange only while a snap is active; `destructive` only on destructive buttons.
- **L-5** Dock tool count: Study ≤ 9 tool targets + pin; Engineering ≤ 12 tool targets + pin (§8). Adding a tool requires removing or merging another.
- **L-6** No text labels inside the dock; icons only.
- **L-7** No animation loops, shimmer, or skeletons inside the editor. Loading states > 150 ms show page-colored placeholders, never spinners on paper.
- **L-8** Haptics only for discrete snaps (angle snap, shape snap, ruler attach): `HapticFeedbackConstants.CLOCK_TICK` (API < 34) / `SEGMENT_TICK` (API ≥ 34) for snaps / `CONFIRM` for shape commit (API ≥ 30). No haptics on ordinary taps.
- **L-9** Never show a disabled or "coming soon" tool. A tool appears in the dock only in the phase that fully ships it.
- **L-10** Chrome never displays raw technical errors; failures surface as a calm one-line inline message with a recovery action.

---

## 7. Motion Specification

### 7.1 Tokens (`ArchNoteMotion`)

| Token | Spec | Used for |
|---|---|---|
| `dockRetreat` | `tween(220, FastOutLinearInEasing)` | R-2 |
| `dockRecall` | `spring(0.82f, 400f)` | IR-3, dock re-anchoring |
| `handleFadeIn` | `tween(150, delay = 120)` | R-2 |
| `handleFadeOut` | `tween(100)` | IR-3 |
| `popoverEnter` | scale 0.92 → 1 + alpha 0 → 1, `tween(140, LinearOutSlowInEasing)` | Popovers |
| `popoverExitStylus` | alpha → 0, `tween(80)` (input disabled at t = 0) | Z-2 |
| `popoverExitNormal` | alpha → 0 + scale → 0.96, `tween(110)` | Other dismissals |
| `modeMorph` | dock size `spring(0.9f, 500f)`; items crossfade staggered 20 ms | Study ↔ Engineering |
| `snapMorph` | path morph wet stroke → ideal shape, `tween(120, FastOutSlowInEasing)` | Hold-to-snap |
| `eraseFade` | alpha 1 → 0, `tween(150)` | Scribble-to-erase removal |
| `mathResultIn` | alpha 0 → 1 + 4 dp upward offset, `tween(180)` | `=` results |
| `pageTurn` | none (continuous scroll); fling uses platform decay | Paging |
| `zoomSettle` | `spring(1.0f, 600f)` | Double-tap fit-width |

### 7.2 Rules
- Animate only `graphicsLayer` properties (translation, alpha, scale) on chrome; never animate layout size inside the canvas tree.
- System "Remove animations" (`ANIMATOR_DURATION_SCALE == 0`) ⇒ every token resolves to `snap()`.
- No motion may delay input: every animated surface stops receiving pointer input at the start of its exit.

### 7.3 Gesture Vocabulary (Canvas)

| Input | Action |
|---|---|
| Stylus | Draw / use active tool (only the stylus ever creates ink) |
| Stylus eraser end (`PointerType.Eraser`) or barrel button held | Temporary stroke eraser |
| Stylus long-press 500 ms on an object (no movement > 1 mm) | Select that object (shape → handles) |
| Stylus hold 450 ms at stroke end | Hold-to-snap (Phase 2) |
| 1 finger drag | Pan |
| 2 finger pinch | Zoom 50 %–600 %, focal-point anchored |
| 1 finger tap | IR-2 precedence |
| 1 finger double-tap | Toggle fit-width ↔ previous zoom |
| 2 finger tap | Undo |
| 3 finger tap | Redo |
| Palm / large-area contact | Ignored entirely (never pans, never draws) |

### 7.4 Snap Feedback Visuals
- Angle readout pill: `labelMedium`, `snapGuide` background @ 90 %, white text, 24 dp tall, follows the ruler/shape midpoint.
- Snap guide lines: 1 dp, `snapGuide`, dash 4/4 dp; visible only while snapped.

---

## 8. Adaptive Workspace Modes

Mode is a notebook property (default from its subject) switchable from the dock's leading item. Each mode stores its own: favorite pen slots, last selected tool, and pin state.

### 8.1 Study & Languages Mode
*For Baustoffkunde, theoretical lectures, Arabic / English / German.*

Dock (left → right / top → bottom):
`[Mode] | [Pen 1] [Pen 2] [Pen 3] | [Highlighter] [Eraser] [Lasso] | [Text Box] [Image] | [Pin]`
(9 tool targets.) Default favorites: Fountain Ink Black 0.6 mm · Ballpoint Royal Ink Blue 0.5 mm · Fountain Crimson 0.5 mm.

### 8.2 Engineering & Math Mode
*For Technische Mechanik, Geometrie, Physik, drafting.*

Dock:
`[Mode] | [Pen 1] [Pen 2] [Pen 3] | [Highlighter] [Eraser] [Lasso] [Insert ▸] | [Ruler] [Line Style] [Stamps] [Math =] | [Pin]`
(12 tool targets.) `Insert` = popover with Text Box · Image · Camera · Paste. `Math =` popover contains: Auto-solve toggle, angle mode badge (DEG), **Triangle Helper**, **Force Decomposition**. Default favorites: DIN Fineliner 0.25 mm Black · DIN Fineliner 0.5 mm Black · Graphite Pencil HB.

### 8.3 Mode Rules
- Switching mode: `modeMorph`; never changes the page content, paper, or template.
- Line Style item applies to the current Ballpoint/Fineliner pen; hidden pens (Fountain, Graphite, Highlighter) are always Solid.
- On Medium/Compact widths the Engineering cluster (`Ruler`…`Math`) collapses into one `architecture`-glyph item that opens a popover (L-5 still applies).

### 8.4 Tool Availability by Phase (L-9)
| Dock item | Ships in |
|---|---|
| Mode, Pens 1–3, Highlighter, Eraser, Line Style, Pin | Phase 1 |
| Lasso, Ruler, Stamps | Phase 2 |
| Text Box, Image, Insert | Phase 3 |
| Math = | Phase 4 |

---

## 9. Tools — Visual Specifications

### 9.1 Pens (physical widths; world unit = 0.1 mm, see PROJECT_SPEC §4.1)

| Pen | Width range | Default | Character |
|---|---|---|---|
| Fountain | 0.35–2.0 mm | 0.6 mm | Pressure-modulated, ink-like |
| Ballpoint | 0.3–1.0 mm | 0.5 mm | Near-uniform, crisp |
| DIN Technical Fineliner | **0.13 · 0.18 · 0.25 · 0.35 · 0.5 · 0.7 mm** (ISO 128 / DIN 15 series; discrete chips only) | 0.35 mm | Perfectly uniform, no smoothing lag |
| Graphite Pencil | 0.3–1.2 mm; hardness 2H · HB · 2B | HB 0.5 mm | Grain texture; tilt widens and lightens (shading) |
| Smart Highlighter | 4–10 mm | 6 mm | Behind ink, flat chisel; hold 350 ms to straighten (±3° → exact horizontal) |

Pen slot glyph = nib silhouette filled with the true ink color (display-mapped on dark paper) + a size dot (diameter ∝ width, 3–9 dp).

### 9.2 Ink Color Palette (12 swatches + custom)
| # | Name | Hex | | # | Name | Hex |
|---|---|---|---|---|---|---|
| 1 | Ink Black | `#1C1C1E` | | 7 | Ochre | `#B7791F` |
| 2 | Graphite Gray | `#5A5A60` | | 8 | Burnt Orange | `#D2601A` |
| 3 | Royal Ink Blue | `#2449A8` | | 9 | Crimson | `#C62828` |
| 4 | Steel Blue | `#3C6E9F` | | 10 | Plum | `#7B3FA0` |
| 5 | Teal | `#1F7A72` | | 11 | Sepia | `#6D4C41` |
| 6 | Forest Green | `#2E7D32` | | 12 | Paper White | `#FFFFFF` |

Custom color: HSV square + hue slider + hex field; 5 most-recent colors row. Graphite pencil colors: 2H `#6B6B70`, HB `#4A4A4F`, 2B `#2E2E33`.

### 9.3 Highlighter Palette (alpha 45 %)
Lemon `#FFE45C` · Mint `#9BE3B0` · Sky `#9CCBFF` · Rose `#FFB3C7` · Apricot `#FFC58A` · Lavender `#CDB8FF`.

### 9.4 Line Styles (ISO 128-20 proportions, `d` = line width)
| Style | Pattern | Dock glyph |
|---|---|---|
| Solid | continuous | `———` |
| Dashed | dash 12 d · gap 3 d | `– – –` |
| Dotted | dot 0.5 d (round) · gap 3 d | `· · ·` |
| Dash-Dot | dash 24 d · gap 3 d · dot 0.5 d · gap 3 d | `— · —` |

### 9.5 Eraser
- Stroke eraser (whole-object). Cursor: 1 dp `onSurfaceVariant` circle showing the hit radius, drawn in an overlay draw scope (never recomposes). Sizes: Precise 2 mm · Standard 5 mm (default) · Wide 10 mm radius.
- Erased objects fade with `eraseFade`.

### 9.6 Lasso & Selection
- Lasso path: `selectionStroke` 1.5 dp, dash 6/4 dp, closing segment animated in; fill `selectionTint`.
- Selected bounds: 1 dp `selectionStroke`, 8 handles (10 dp visual circles, `surface` fill + 1.5 dp `selectionStroke` ring) + rotation handle 24 dp above top-center.

### 9.7 Ruler (Phase 2)
- 1 : 1 physical scale ruler 180 mm long, 28 mm wide, `surfaceGlass` body with `outlineHairline`, mm ticks (1 mm minor 2.5 mm long, 5 mm 4 mm long, 10 mm 6 mm long + number `labelSmall`).
- Angle readout pill (§7.4) at center; snaps at 0/15/30/45/60/90° (and every multiple of 15° in all quadrants), magnetic window ±2°.
- Drawing edge highlight: 2 dp `primary` line along the active edge while the stylus is captured.

### 9.8 Math Results (Phase 4)
- Rendered after `=` in **Inter tnum**, cap height matched to the handwritten line height, color = writer's ink (display-mapped), with a 1 dp dotted underline `onSurfaceVariant @ 40 %` marking it as computed.
- Unparseable input: a 14 dp `?` ghost in `onSurfaceVariant @ 50 %` for 2 s, then disappears. Never a dialog.

### 9.9 Engineering Stamps (Phase 2)
Drawn with DIN Fineliner 0.35 mm in the current ink color, ground hatching at 45°, 2 mm spacing, 0.25 mm. Visual specs per stamp in PROJECT_SPEC §7 Phase 2. Stamp picker: 4 × 2 grid of 64 dp tiles with glyph + `labelSmall` German name (labels allowed in pickers, never in the dock).

---

## 10. Accessibility & Localization
- UI languages: English, Deutsch, العربية. `android:supportsRtl="true"`; chrome mirrors in Arabic; canvas never mirrors.
- TalkBack: every dock item has a content description naming tool + state ("Fineliner 0.35 millimeter, black, selected").
- Keyboard (attached keyboards): `Ctrl+Z / Ctrl+Shift+Z` undo/redo, `Ctrl+C/X/V` clipboard, `Esc` dismiss surface.
- Contrast per §2.3; minimum target per §4.2; reduced motion per §7.2.

---

## 11. Performance-Driven Design Laws
- **P-1** Chrome changes (tool, color, surface open/close) MUST NOT recompose or redraw the dry-ink canvas.
- **P-2** Pan/zoom transforms are applied in the draw/`graphicsLayer` phase only.
- **P-3** No live blur (`RenderEffect`, backdrop blur, Haze-style libraries) anywhere over the canvas. Glass = translucency + hairline + shadow.
- **P-4** Template/grid backgrounds use `drawWithCache` and level-of-detail: hide minor lines when their on-screen spacing < 6 dp.
- **P-5** Every animation in §7 runs at the display refresh rate with zero dropped frames on the reference device (verified by Macrobenchmark `FrameTimingMetric`).

---

## 12. Design Review Checklist (attach to every UI PR)
- [ ] Only one transient surface can be open (Z-1); verified by a UI test.
- [ ] Stylus-down dismisses surfaces in-frame and still draws (Z-2, Z-3).
- [ ] Dock retreats at 300 ms and recalls with the specified spring (R-1, IR-3).
- [ ] No new badge, toast, spinner-on-paper, or disabled tool (L-1, L-2, L-7, L-9).
- [ ] All colors/spacing/motion reference tokens — no literal hex/dp/ms values in feature code.
- [ ] Light, dark chrome × all four papers screenshot-tested.
- [ ] RTL (Arabic) screenshot passes; canvas not mirrored.
- [ ] Touch targets ≥ 48 dp; contrast verified.
