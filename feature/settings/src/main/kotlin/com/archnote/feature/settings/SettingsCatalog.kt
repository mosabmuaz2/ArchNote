package com.archnote.feature.settings

/**
 * 5 logical top-level categories for the 2-pane tablet Settings experience.
 */
enum class SettingsCategory(
    val title: String,
    val subtitle: String,
) {
    WRITING_STYLUS(
        title = "Writing & Stylus",
        subtitle = "Pen, shapes, hover & dock",
    ),
    GESTURES_PALM(
        title = "Gestures & Palm Rejection",
        subtitle = "Pan, cooldown, lock & taps",
    ),
    MATH_ENGINEERING(
        title = "Math & Engineering",
        subtitle = "Solver, model, angle & ClassWiz",
    ),
    PAPER_PDF_APPEARANCE(
        title = "Paper, PDF & Appearance",
        subtitle = "Theme, dark paper, templates & PDF",
    ),
    BACKUP_STORAGE_DIAGNOSTICS(
        title = "Backup, Storage & Diagnostics",
        subtitle = "Archive, cache & crash log",
    ),
}

enum class SettingsItemId {
    // 1. Writing & Stylus
    SCRIBBLE_TO_ERASE,
    HOLD_TO_SHAPE,
    STYLUS_HOVER_PREVIEW,
    PRESSURE_TILT_SENSITIVITY,
    STROKE_STABILIZATION_AND_ERASER,
    DOCK_POSITION_AND_HANDEDNESS,

    // 2. Gestures & Palm Rejection
    TWO_FINGER_PAN_EDIT,
    PALM_COOLDOWN,
    AUTO_HIDE_TOP_BAR,
    TWO_FINGER_PAN_WRITING_LOCK,
    MULTI_FINGER_UNDO_REDO,
    ALIGN_OBJECTS_AND_TOOLBAR,

    // 3. Math & Engineering
    AUTO_SOLVE_MATH,
    OFFLINE_MATH_MODEL,
    DEFAULT_ANGLE_UNIT,
    DECIMAL_PRECISION_OUTPUT,
    CLASSWIZ_HAPTIC,

    // 4. Paper, PDF & Appearance
    APP_THEME,
    LIQUID_GLASS_MOTION,
    SMART_DARK_PAPER,
    DEFAULT_PAPER_SIZE_ORIENTATION,
    DEFAULT_TEMPLATE_SPACING,
    DEFAULT_SCROLL_DIRECTION,
    DEFAULT_PDF_MARGIN_EXPANSION,

    // 5. Backup, Storage & Diagnostics
    BACKUP_RESTORE,
    CLEAR_RENDER_CACHE,
    VERSION_AND_CRASH_LOG,
}

data class SettingsItemSpec(
    val id: SettingsItemId,
    val category: SettingsCategory,
    val title: String,
    val summary: String,
    val keywords: List<String>,
)

/**
 * Pure JVM catalog & instant keyword search filter across all 5 Settings categories.
 */
object SettingsCatalog {
    val allItems: List<SettingsItemSpec> = listOf(
        // 1. Writing & Stylus
        SettingsItemSpec(
            id = SettingsItemId.SCRIBBLE_TO_ERASE,
            category = SettingsCategory.WRITING_STYLUS,
            title = "Scribble-to-Erase",
            summary = "Scribble back and forth over ink or shapes to erase offline.",
            keywords = listOf("scribble", "erase", "eraser", "pen", "stylus", "writing", "delete"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.HOLD_TO_SHAPE,
            category = SettingsCategory.WRITING_STYLUS,
            title = "Hold-to-Shape Auto-Snap & Delay",
            summary = "Hold stylus still to snap lines, arrows, circles, triangles, and rectangles (350–800 ms).",
            keywords = listOf("hold", "shape", "arrow", "line", "circle", "rectangle", "snap", "delay", "ms", "auto"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.STYLUS_HOVER_PREVIEW,
            category = SettingsCategory.WRITING_STYLUS,
            title = "Stylus Hover Preview Cursor",
            summary = "Show a subtle tip preview reticle while the stylus hovers over paper.",
            keywords = listOf("stylus", "hover", "cursor", "preview", "tip", "reticle", "pen"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.PRESSURE_TILT_SENSITIVITY,
            category = SettingsCategory.WRITING_STYLUS,
            title = "Pressure & Tilt Sensitivity",
            summary = "Choose Light, Natural, or Firm stylus pressure curve.",
            keywords = listOf("pressure", "tilt", "sensitivity", "curve", "light", "natural", "firm", "stylus"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.STROKE_STABILIZATION_AND_ERASER,
            category = SettingsCategory.WRITING_STYLUS,
            title = "Stroke Stabilization & Default Eraser Size",
            summary = "Smooth cursive handwriting jitter and set default stroke eraser radius.",
            keywords = listOf("stabilization", "smooth", "jitter", "eraser", "size", "fine", "standard", "broad"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.DOCK_POSITION_AND_HANDEDNESS,
            category = SettingsCategory.WRITING_STYLUS,
            title = "Floating Pen Dock Position & Handedness",
            summary = "Anchor the floating pen dock to Left, Right, or Bottom edge and choose handedness.",
            keywords = listOf("dock", "floating", "pen", "position", "left", "right", "bottom", "handedness"),
        ),

        // 2. Gestures & Palm Rejection
        SettingsItemSpec(
            id = SettingsItemId.TWO_FINGER_PAN_EDIT,
            category = SettingsCategory.GESTURES_PALM,
            title = "2-Finger Pan & Zoom in Edit Mode",
            summary = "Require two fingers to scroll and zoom while writing so resting palms never shift paper.",
            keywords = listOf("palm", "rejection", "pan", "zoom", "two", "finger", "edit", "scroll", "wrist"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.PALM_COOLDOWN,
            category = SettingsCategory.GESTURES_PALM,
            title = "Post-Stylus Palm Cooldown",
            summary = "Ignore touch contacts for 500 ms, 800 ms, or 1200 ms after lifting the stylus.",
            keywords = listOf("palm", "cooldown", "delay", "rejection", "500", "800", "1200", "ms", "stylus", "grace"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.AUTO_HIDE_TOP_BAR,
            category = SettingsCategory.GESTURES_PALM,
            title = "Auto-hide Top Bar while writing with Stylus",
            summary = "Slide top toolbar away during stylus strokes only; tap top pill to recall.",
            keywords = listOf("auto", "hide", "top", "bar", "toolbar", "chrome", "stylus", "writing", "focus"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.TWO_FINGER_PAN_WRITING_LOCK,
            category = SettingsCategory.GESTURES_PALM,
            title = "Allow 2-Finger Pan & Zoom in Writing Lock",
            summary = "Keep OFF for a completely frozen page in Writing Lock, or ON for palm-rejected 2-finger pan.",
            keywords = listOf("lock", "writing", "pan", "zoom", "palm", "frozen", "two", "finger"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.MULTI_FINGER_UNDO_REDO,
            category = SettingsCategory.GESTURES_PALM,
            title = "2-Finger Tap Undo / 3-Finger Tap Redo",
            summary = "Palm-rejected 2-finger tap Undo and 3-finger tap Redo gestures.",
            keywords = listOf("undo", "redo", "tap", "finger", "gesture", "palm", "two", "three"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.ALIGN_OBJECTS_AND_TOOLBAR,
            category = SettingsCategory.GESTURES_PALM,
            title = "Smart Alignment Guides & Toolbar Layout",
            summary = "Magnetic object alignment guides and customizable editor toolbar buttons.",
            keywords = listOf("align", "guides", "magnetic", "toolbar", "customize", "buttons", "snap"),
        ),

        // 3. Math & Engineering
        SettingsItemSpec(
            id = SettingsItemId.AUTO_SOLVE_MATH,
            category = SettingsCategory.MATH_ENGINEERING,
            title = "Auto-Solve Handwritten Math Notes (=)",
            summary = "Evaluate handwritten equations ending with '=' and choose auto-insert or preview mode.",
            keywords = listOf("math", "solve", "auto", "equals", "handwritten", "equation", "preview", "insert"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.OFFLINE_MATH_MODEL,
            category = SettingsCategory.MATH_ENGINEERING,
            title = "Offline Math & Handwriting Model",
            summary = "Live model status badge with 1-tap Download / Redownload for offline recognition.",
            keywords = listOf("math", "offline", "model", "download", "redownload", "handwriting", "ml", "recognition"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.DEFAULT_ANGLE_UNIT,
            category = SettingsCategory.MATH_ENGINEERING,
            title = "Default Angle Unit (DEG / RAD)",
            summary = "Set degrees or radians for handwritten math solving and ClassWiz trigonometry.",
            keywords = listOf("angle", "deg", "rad", "degrees", "radians", "trig", "trigonometry", "math"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.DECIMAL_PRECISION_OUTPUT,
            category = SettingsCategory.MATH_ENGINEERING,
            title = "Decimal Precision, Exact S⇔D & Diagram Labels",
            summary = "Configure exact fraction (S⇔D) preference, decimal places, and force/triangle labels.",
            keywords = listOf("decimal", "precision", "exact", "fraction", "sd", "output", "rounding", "triangle", "force", "math"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.CLASSWIZ_HAPTIC,
            category = SettingsCategory.MATH_ENGINEERING,
            title = "ClassWiz Calculator Sound / Haptic Feedback",
            summary = "Tactile haptic click feedback when tapping keys on the built-in ClassWiz calculator.",
            keywords = listOf("classwiz", "calculator", "haptic", "sound", "vibration", "feedback", "keypad", "math"),
        ),

        // 4. Paper, PDF & Appearance
        SettingsItemSpec(
            id = SettingsItemId.APP_THEME,
            category = SettingsCategory.PAPER_PDF_APPEARANCE,
            title = "App Theme",
            summary = "Switch ArchNote chrome between System, Dark, and Light themes.",
            keywords = listOf("theme", "dark", "light", "system", "appearance", "ui", "night"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.LIQUID_GLASS_MOTION,
            category = SettingsCategory.PAPER_PDF_APPEARANCE,
            title = "Liquid Glass & Expressive Animations",
            summary = "Full layered Liquid Glass chrome & 120Hz spring physics, or Reduced Motion.",
            keywords = listOf("liquid", "glass", "motion", "animation", "animations", "spring", "reduced", "effects", "appearance"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.SMART_DARK_PAPER,
            category = SettingsCategory.PAPER_PDF_APPEARANCE,
            title = "Smart Dark Paper Mode & PDF Dark Inversion",
            summary = "Eye-comfort Smart Dark Paper with optional PDF slide dark-mode color inversion.",
            keywords = listOf("dark", "paper", "smart", "night", "pdf", "invert", "inversion", "eye", "comfort"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.DEFAULT_PAPER_SIZE_ORIENTATION,
            category = SettingsCategory.PAPER_PDF_APPEARANCE,
            title = "Default Paper Size & Orientation",
            summary = "Choose A4, A5, A3, B5, or US Letter and Portrait / Landscape for new notebooks.",
            keywords = listOf("paper", "size", "orientation", "a4", "a5", "a3", "b5", "letter", "portrait", "landscape"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.DEFAULT_TEMPLATE_SPACING,
            category = SettingsCategory.PAPER_PDF_APPEARANCE,
            title = "Default Page Template & Line/Grid Spacing",
            summary = "Set default template pattern (Grid, Ruled, Dot, Blank, Cornell) and millimeter spacing.",
            keywords = listOf("template", "grid", "lined", "ruled", "dot", "blank", "cornell", "spacing", "mm", "paper"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.DEFAULT_SCROLL_DIRECTION,
            category = SettingsCategory.PAPER_PDF_APPEARANCE,
            title = "Default Scroll Direction",
            summary = "Open new notebooks in Vertical continuous scroll or Horizontal page-flip mode.",
            keywords = listOf("scroll", "direction", "vertical", "horizontal", "page", "flip", "swipe"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.DEFAULT_PDF_MARGIN_EXPANSION,
            category = SettingsCategory.PAPER_PDF_APPEARANCE,
            title = "Default PDF Margin Expansion",
            summary = "Pre-select Original, Expand Right +50%, or Expand Bottom +50% when importing PDFs.",
            keywords = listOf("pdf", "margin", "expand", "expansion", "right", "bottom", "original", "slide", "lecture"),
        ),

        // 5. Backup, Storage & Diagnostics
        SettingsItemSpec(
            id = SettingsItemId.BACKUP_RESTORE,
            category = SettingsCategory.BACKUP_STORAGE_DIAGNOSTICS,
            title = "Export & Restore Full Backup (.archnote.zip)",
            summary = "100% offline archive backup and restore via Android Storage Access Framework.",
            keywords = listOf("backup", "export", "restore", "zip", "archive", "offline", "library", "save"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.CLEAR_RENDER_CACHE,
            category = SettingsCategory.BACKUP_STORAGE_DIAGNOSTICS,
            title = "Clear Cached PDF & Page Thumbnails",
            summary = "Free temporary render cache in MB safely without ever deleting notes or PDFs.",
            keywords = listOf("cache", "clear", "pdf", "thumbnail", "thumbnails", "storage", "mb", "memory", "clean"),
        ),
        SettingsItemSpec(
            id = SettingsItemId.VERSION_AND_CRASH_LOG,
            category = SettingsCategory.BACKUP_STORAGE_DIAGNOSTICS,
            title = "App Version & Crash Log Diagnostics",
            summary = "Inspect ArchNote version and view or copy the latest local crash stack trace.",
            keywords = listOf("version", "crash", "log", "diagnostics", "stack", "trace", "copy", "bug", "1.1.0"),
        ),
    )

    fun itemsForCategory(category: SettingsCategory): List<SettingsItemSpec> =
        allItems.filter { it.category == category }

    /**
     * Instantaneous multi-token keyword search across all 5 categories.
     * Every space-separated token must match title, summary, category title, or keywords.
     */
    fun search(query: String): List<SettingsItemSpec> {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return allItems
        return allItems.filter { item ->
            val haystack = buildString {
                append(item.title.lowercase()).append(' ')
                append(item.summary.lowercase()).append(' ')
                append(item.category.title.lowercase()).append(' ')
                append(item.keywords.joinToString(" ").lowercase())
            }
            tokens.all { token -> haystack.contains(token) }
        }
    }
}
