package com.archnote.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.archnote.core.model.PaperType

/**
 * Complete chrome color token set (DESIGN_SYSTEM §2.1 & §2.2).
 * Dynamic color (Material You) is intentionally OFF (§1.1).
 */
@Immutable
data class ArchNoteColors(
    val desk: Color,
    val surface: Color,
    val surfaceGlass: Color,
    val surfacePopover: Color,
    val surfaceGlassEdge: Color,
    val outlineHairline: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceDisabled: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val selectionTint: Color,
    val selectionStroke: Color,
    val snapGuide: Color,
    val destructive: Color,
    val scrim: Color,
    val isDarkChrome: Boolean,
)

val LightArchNoteColors = ArchNoteColors(
    desk = Color(0xFFECE9E4),
    surface = Color(0xFFFFFFFF),
    surfaceGlass = Color(0xD1FFFFFF),        // #FFFFFF @ 82%
    surfacePopover = Color(0xF5FFFFFF),      // #FFFFFF @ 96% — crisp high-legibility popover
    surfaceGlassEdge = Color(0x99FFFFFF),    // #FFFFFF @ 60%
    outlineHairline = Color(0x14000000),     // #000000 @ 8%
    onSurface = Color(0xFF1F1F22),
    onSurfaceVariant = Color(0xFF5E5E66),
    onSurfaceDisabled = Color(0x611F1F22),   // #1F1F22 @ 38%
    primary = Color(0xFF33598C),             // Drafting Blue
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6F5),
    onPrimaryContainer = Color(0xFF102A4C),
    selectionTint = Color(0x2433598C),       // #33598C @ 14%
    selectionStroke = Color(0xFF33598C),
    snapGuide = Color(0xD9D2601A),           // #D2601A @ 85%
    destructive = Color(0xFFB3261E),
    scrim = Color(0x52000000),               // #000000 @ 32%
    isDarkChrome = false,
)

val DarkArchNoteColors = ArchNoteColors(
    desk = Color(0xFF0E0F11),
    surface = Color(0xFF1E1F23),
    surfaceGlass = Color(0xD626282C),        // #26282C @ 84%
    surfacePopover = Color(0xF21E1F23),      // #1E1F23 @ 95% — consistent dark popover over canvas ink
    surfaceGlassEdge = Color(0x0FFFFFFF),    // #FFFFFF @ 6%
    outlineHairline = Color(0x1AFFFFFF),     // #FFFFFF @ 10%
    onSurface = Color(0xFFE6E4E1),
    onSurfaceVariant = Color(0xFFA3A1A8),
    onSurfaceDisabled = Color(0x61E6E4E1),   // #E6E4E1 @ 38%
    primary = Color(0xFFA9C2E8),
    onPrimary = Color(0xFF10243F),
    primaryContainer = Color(0xFF2A3E5C),
    onPrimaryContainer = Color(0xFFDCE6F5),
    selectionTint = Color(0x2EA9C2E8),       // #A9C2E8 @ 18%
    selectionStroke = Color(0xFFA9C2E8),
    snapGuide = Color(0xE6FF9D5C),           // #FF9D5C @ 90%
    destructive = Color(0xFFF2B8B5),
    scrim = Color(0x7A000000),               // #000000 @ 48%
    isDarkChrome = true,
)

val LocalArchNoteColors = staticCompositionLocalOf { LightArchNoteColors }

/**
 * Paper eye-comfort palettes (DESIGN_SYSTEM §3.1).
 */
@Immutable
data class PaperPalette(
    val background: Color,
    val minorLine: Color,
    val majorLine: Color,
    val pageShadowColor: Color,
)

object PaperPalettes {
    val WarmIvory = PaperPalette(
        background = Color(0xFFFAF8F5),
        minorLine = Color(0x172B2118),       // #2B2118 @ 9%
        majorLine = Color(0x262B2118),       // #2B2118 @ 15%
        pageShadowColor = Color(0x0F000000), // #000000 @ 6%
    )
    val ClassicCream = PaperPalette(
        background = Color(0xFFF5F0E6),
        minorLine = Color(0x1A3A2C14),       // #3A2C14 @ 10%
        majorLine = Color(0x293A2C14),       // #3A2C14 @ 16%
        pageShadowColor = Color(0x0F000000),
    )
    val PureWhite = PaperPalette(
        background = Color(0xFFFFFFFF),
        minorLine = Color(0x14000000),       // #000000 @ 8%
        majorLine = Color(0x24000000),       // #000000 @ 14%
        pageShadowColor = Color(0x0F000000),
    )
    val SmartDark = PaperPalette(
        background = Color(0xFF1A1B1E),
        minorLine = Color(0x12FFFFFF),       // #FFFFFF @ 7%
        majorLine = Color(0x1FFFFFFF),       // #FFFFFF @ 12%
        pageShadowColor = Color(0x66000000), // #000000 @ 40%
    )

    fun forPaper(paperType: PaperType): PaperPalette = when (paperType) {
        PaperType.WARM_IVORY -> WarmIvory
        PaperType.CLASSIC_CREAM -> ClassicCream
        PaperType.PURE_WHITE -> PureWhite
        PaperType.SMART_DARK -> SmartDark
    }
}

/**
 * Ink & Highlighter Swatch Palettes (DESIGN_SYSTEM §9.2 & §9.3).
 */
@Immutable
data class InkSwatch(
    val name: String,
    val argb: Int,
) {
    val color: Color get() = Color(argb)
}

object ArchNoteInkPalette {
    val INK_BLACK = 0xFF1C1C1E.toInt()
    val GRAPHITE_GRAY = 0xFF5A5A60.toInt()
    val ROYAL_INK_BLUE = 0xFF2449A8.toInt()
    val STEEL_BLUE = 0xFF3C6E9F.toInt()
    val TEAL = 0xFF1F7A72.toInt()
    val FOREST_GREEN = 0xFF2E7D32.toInt()
    val OCHRE = 0xFFB7791F.toInt()
    val BURNT_ORANGE = 0xFFD2601A.toInt()
    val CRIMSON = 0xFFC62828.toInt()
    val PLUM = 0xFF7B3FA0.toInt()
    val SEPIA = 0xFF6D4C41.toInt()
    val PAPER_WHITE = 0xFFFFFFFF.toInt()

    val standardSwatches: List<InkSwatch> = listOf(
        InkSwatch("Ink Black", INK_BLACK),
        InkSwatch("Graphite Gray", GRAPHITE_GRAY),
        InkSwatch("Royal Ink Blue", ROYAL_INK_BLUE),
        InkSwatch("Steel Blue", STEEL_BLUE),
        InkSwatch("Teal", TEAL),
        InkSwatch("Forest Green", FOREST_GREEN),
        InkSwatch("Ochre", OCHRE),
        InkSwatch("Burnt Orange", BURNT_ORANGE),
        InkSwatch("Crimson", CRIMSON),
        InkSwatch("Plum", PLUM),
        InkSwatch("Sepia", SEPIA),
        InkSwatch("Paper White", PAPER_WHITE),
    )

    // Alpha 45% (0x73) per DESIGN_SYSTEM §9.3
    val HIGHLIGHT_LEMON = 0x73FFE45C.toInt()
    val HIGHLIGHT_MINT = 0x739BE3B0.toInt()
    val HIGHLIGHT_SKY = 0x739CCBFF.toInt()
    val HIGHLIGHT_ROSE = 0x73FFB3C7.toInt()
    val HIGHLIGHT_APRICOT = 0x73FFC58A.toInt()
    val HIGHLIGHT_LAVENDER = 0x73CDB8FF.toInt()

    val highlighterSwatches: List<InkSwatch> = listOf(
        InkSwatch("Lemon", HIGHLIGHT_LEMON),
        InkSwatch("Mint", HIGHLIGHT_MINT),
        InkSwatch("Sky", HIGHLIGHT_SKY),
        InkSwatch("Rose", HIGHLIGHT_ROSE),
        InkSwatch("Apricot", HIGHLIGHT_APRICOT),
        InkSwatch("Lavender", HIGHLIGHT_LAVENDER),
    )

    // Subject spine accents (muted drafting tones matching the calm identity)
    val SUBJECT_INBOX = 0xFF5E5E66.toInt()
    val SUBJECT_TM = 0xFF33598C.toInt()
    val SUBJECT_BSK = 0xFF6D4C41.toInt()
    val SUBJECT_GEO = 0xFF1F7A72.toInt()
    val SUBJECT_PHY = 0xFF7B3FA0.toInt()
    val SUBJECT_SPR = 0xFFB7791F.toInt()
}
