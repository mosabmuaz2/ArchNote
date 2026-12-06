package com.archnote.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Pastel engineering sticky note palettes with automatic Smart Dark paper adaptation.
 */
@Serializable
enum class StickyNoteColor(
    val displayName: String,
    val lightBgArgb: Int,
    val lightBorderArgb: Int,
    val lightTextArgb: Int,
    val darkBgArgb: Int,
    val darkBorderArgb: Int,
    val darkTextArgb: Int,
) {
    YELLOW(
        displayName = "Yellow",
        lightBgArgb = 0xFFFFF6C2.toInt(),
        lightBorderArgb = 0xFFE0C454.toInt(),
        lightTextArgb = 0xFF26200D.toInt(),
        darkBgArgb = 0xFF3E3618.toInt(),
        darkBorderArgb = 0xFFB89E44.toInt(),
        darkTextArgb = 0xFFFFF7CC.toInt(),
    ),
    MINT(
        displayName = "Mint",
        lightBgArgb = 0xFFD8F7E6.toInt(),
        lightBorderArgb = 0xFF6EC99A.toInt(),
        lightTextArgb = 0xFF0F261A.toInt(),
        darkBgArgb = 0xFF19392B.toInt(),
        darkBorderArgb = 0xFF4CA87C.toInt(),
        darkTextArgb = 0xFFDCF9E9.toInt(),
    ),
    SKY_BLUE(
        displayName = "Sky Blue",
        lightBgArgb = 0xFFD9EEFF.toInt(),
        lightBorderArgb = 0xFF6FB1E6.toInt(),
        lightTextArgb = 0xFF102233.toInt(),
        darkBgArgb = 0xFF1A324B.toInt(),
        darkBorderArgb = 0xFF4E8EC7.toInt(),
        darkTextArgb = 0xFFE0F1FF.toInt(),
    ),
    CORAL(
        displayName = "Coral",
        lightBgArgb = 0xFFFFE0D8.toInt(),
        lightBorderArgb = 0xFFE38E76.toInt(),
        lightTextArgb = 0xFF331610.toInt(),
        darkBgArgb = 0xFF45221C.toInt(),
        darkBorderArgb = 0xFFC26A58.toInt(),
        darkTextArgb = 0xFFFFE6DF.toInt(),
    ),
}

object StickyNoteDefaults {
    const val DEFAULT_WIDTH_UNITS: Float = 520f
    const val DEFAULT_HEIGHT_UNITS: Float = 420f
    const val MIN_WIDTH_UNITS: Float = 240f
    const val MIN_HEIGHT_UNITS: Float = 180f
    const val MAX_WIDTH_UNITS: Float = 1400f
    const val MAX_HEIGHT_UNITS: Float = 1400f
    const val DEFAULT_FONT_SIZE_UNITS: Float = 49.3889f // 14 pt
}

/**
 * Custom notebook Outline / Table of Contents entry persisted in Room `outline_entries`.
 */
@Serializable
data class OutlineEntry(
    val id: String,
    val notebookId: String,
    val pageId: String,
    val title: String,
    val createdAt: Long,
)

/**
 * Selectable annotation categories for `More (⋯) -> Delete Specific Items`.
 * Always preserves the underlying PDF background & paper template.
 */
@Serializable
enum class ClearableLayerCategory(val displayName: String) {
    INK_PEN("Ink / Pen"),
    HIGHLIGHTER("Highlighter"),
    SHAPES_AND_STAMPS("Shapes & Stamps"),
    TEXT_AND_STICKY_NOTES("Text & Sticky Notes"),
    IMAGES("Images"),
    MATH_CARDS("Math Cards"),
}

/**
 * Customizable toolbar tools for the floating dock vs. `Tools` Hub.
 */
@Serializable
enum class ToolbarToolId(
    val displayName: String,
    val defaultVisible: Boolean,
) {
    WRITING_TOOLS("Writing Tools", true),
    ERASER("Eraser", true),
    LASSO("Lasso", true),
    SHAPES("Shapes", false),
    TEXT("Text", false),
    IMAGES("Images", false),
    STICKY_NOTES("Sticky Notes", false),
    LASER_POINTER("Laser Pointer", false),
    CLASSWIZ_CALC("ClassWiz Calc", false),
    MAGNETIC_RULER("Magnetic Ruler", false),
    ENGINEERING_STAMPS("Engineering Stamps", false),
    TRIANGLE_HELPER("Triangle Helper", false),
}

@Serializable
data class ToolbarToolConfig(
    val id: ToolbarToolId,
    val visible: Boolean,
)

/**
 * Ordered & toggleable toolbar customization persisted in DataStore.
 * Invariant: every [ToolbarToolId] appears exactly once, and at least 1 tool is always visible.
 */
@Serializable
data class ToolbarCustomization(
    val items: List<ToolbarToolConfig> = defaultItems(),
) {
    fun normalize(): ToolbarCustomization {
        val seen = LinkedHashSet<ToolbarToolId>(ToolbarToolId.entries.size)
        val merged = ArrayList<ToolbarToolConfig>(ToolbarToolId.entries.size)
        for (item in items) {
            if (seen.add(item.id)) {
                merged.add(item)
            }
        }
        for (id in ToolbarToolId.entries) {
            if (seen.add(id)) {
                merged.add(ToolbarToolConfig(id = id, visible = id.defaultVisible))
            }
        }
        if (merged.none { it.visible } && merged.isNotEmpty()) {
            merged[0] = merged[0].copy(visible = true)
        }
        return ToolbarCustomization(merged)
    }

    fun visibleCount(): Int = normalize().items.count { it.visible }

    fun canHide(id: ToolbarToolId): Boolean {
        val norm = normalize()
        val item = norm.items.firstOrNull { it.id == id } ?: return false
        if (!item.visible) return true
        return norm.items.count { it.visible } > 1
    }

    fun toggleVisibility(id: ToolbarToolId): ToolbarCustomization {
        val norm = normalize()
        val current = norm.items.firstOrNull { it.id == id } ?: return norm
        if (current.visible && norm.items.count { it.visible } <= 1) {
            // Enforce invariant: at least 1 tool must remain visible on the dock.
            return norm
        }
        val updated = norm.items.map { item ->
            if (item.id == id) item.copy(visible = !item.visible) else item
        }
        return ToolbarCustomization(updated).normalize()
    }

    fun setVisible(id: ToolbarToolId, visible: Boolean): ToolbarCustomization {
        val norm = normalize()
        val current = norm.items.firstOrNull { it.id == id } ?: return norm
        if (current.visible == visible) return norm
        return toggleVisibility(id)
    }

    fun moveItem(fromIndex: Int, toIndex: Int): ToolbarCustomization {
        val norm = normalize()
        if (norm.items.isEmpty()) return norm
        val from = fromIndex.coerceIn(0, norm.items.lastIndex)
        val to = toIndex.coerceIn(0, norm.items.lastIndex)
        if (from == to) return norm
        val mutable = norm.items.toMutableList()
        val moved = mutable.removeAt(from)
        mutable.add(to, moved)
        return ToolbarCustomization(mutable).normalize()
    }

    fun visibleDockTools(): List<ToolbarToolId> =
        normalize().items.filter { it.visible }.map { it.id }

    fun overflowHubTools(): List<ToolbarToolId> =
        normalize().items.filter { !it.visible }.map { it.id }

    fun isVisible(id: ToolbarToolId): Boolean =
        normalize().items.firstOrNull { it.id == id }?.visible ?: id.defaultVisible

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun defaultItems(): List<ToolbarToolConfig> =
            ToolbarToolId.entries.map { ToolbarToolConfig(id = it, visible = it.defaultVisible) }

        fun default(): ToolbarCustomization = ToolbarCustomization(defaultItems())

        fun toJson(value: ToolbarCustomization): String =
            json.encodeToString(value.normalize())

        fun fromJson(raw: String?): ToolbarCustomization {
            if (raw.isNullOrBlank()) return default()
            return runCatching {
                json.decodeFromString<ToolbarCustomization>(raw).normalize()
            }.getOrDefault(default())
        }
    }
}

/**
 * Pure page-rotation math for 90° clockwise, 90° counter-clockwise, and 180° page rotation.
 */
object PageRotationMath {
    fun normalize(degrees: Int): Int {
        val snapped = ((degrees % 360) + 360) % 360
        return when {
            snapped < 45 || snapped >= 315 -> 0
            snapped < 135 -> 90
            snapped < 225 -> 180
            else -> 270
        }
    }

    fun rotate(currentDegrees: Int, deltaDegrees: Int): Int =
        normalize(normalize(currentDegrees) + deltaDegrees)

    fun isQuarterTurn(rotationDegrees: Int): Boolean {
        val n = normalize(rotationDegrees)
        return n == 90 || n == 270
    }

    fun effectiveDimensions(
        baseWidthUnits: Float,
        baseHeightUnits: Float,
        rotationDegrees: Int,
    ): Pair<Float, Float> = if (isQuarterTurn(rotationDegrees)) {
        baseHeightUnits to baseWidthUnits
    } else {
        baseWidthUnits to baseHeightUnits
    }

    /**
     * Rotates a point `(x, y)` in a page of size `(oldW, oldH)` by `deltaDegrees`
     * (`+90`, `-90` / `+270`, or `180`) into the new rotated page coordinate frame.
     */
    fun rotatePoint(
        x: Float,
        y: Float,
        oldWidth: Float,
        oldHeight: Float,
        deltaDegrees: Int,
    ): Pair<Float, Float> = when (normalize(deltaDegrees)) {
        90 -> (oldHeight - y) to x
        180 -> (oldWidth - x) to (oldHeight - y)
        270 -> y to (oldWidth - x)
        else -> x to y
    }
}
