package com.dipash.app.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.isSpecified
import com.dipash.app.R
import com.dipash.app.core.data.settings.ThemeMode

// ---------- colour tokens ----------

/** One complete palette. Champagne-style accents are used sparingly: main button, progress, selection. */
@Immutable
data class CinemaPalette(
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val elevated: Color,
    val floating: Color,
    val accent: Color,
    val onAccent: Color,
    val text: Color,
    val textSecondary: Color,
    val mutedAccent: Color,
    val divider: Color,
    val error: Color,
    val success: Color,
)

object Palettes {
    /** The signature theme: charcoal, champagne, warm ivory. */
    val Obsidian = CinemaPalette(
        dark = true, background = Color(0xFF09090D), surface = Color(0xFF15161D), elevated = Color(0xFF1F2029), floating = Color(0xFF262A37),
        accent = Color(0xFFE6C27A), onAccent = Color(0xFF16120A), text = Color(0xFFFBF9F5), textSecondary = Color(0xFFBEC0C9),
        mutedAccent = Color(0xFF94784C), divider = Color(0xFF30333F), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )

    /** Deep navy, steel blue and silver. */
    val Midnight = CinemaPalette(
        dark = true, background = Color(0xFF060A16), surface = Color(0xFF111829), elevated = Color(0xFF1A2337), floating = Color(0xFF233049),
        accent = Color(0xFFA6C8F0), onAccent = Color(0xFF07101F), text = Color(0xFFF7F9FD), textSecondary = Color(0xFFB4BED0),
        mutedAccent = Color(0xFF6582A6), divider = Color(0xFF29354D), error = Color(0xFFF08E8A), success = Color(0xFF90C8A6),
    )

    /** The Cinema Journal design: obsidian and graphite, paper-coloured text, muted brass; wine and sage sparingly. */
    val Journal = CinemaPalette(
        dark = true, background = Color(0xFF101112), surface = Color(0xFF191A1C), elevated = Color(0xFF252629), floating = Color(0xFF2E2F33),
        accent = Color(0xFFB98B64), onAccent = Color(0xFF101112), text = Color(0xFFE9E4DB), textSecondary = Color(0xFFAAA69E),
        mutedAccent = Color(0xFF8A4F55), divider = Color(0xFF34353A), error = Color(0xFFD9817A), success = Color(0xFF8FA98A),
    )

    /** Cinema Journal "Paper": a warm sepia page, espresso ink, deep brass; for daylight reading. */
    val JournalPaper = CinemaPalette(
        dark = false, background = Color(0xFFF3EDE2), surface = Color(0xFFFBF7F0), elevated = Color(0xFFE8E0D2), floating = Color(0xFFDDD3C2),
        accent = Color(0xFF8C5A2E), onAccent = Color(0xFFFBF7F0), text = Color(0xFF2A2420), textSecondary = Color(0xFF6B5F55),
        mutedAccent = Color(0xFF8A4F55), divider = Color(0xFFD8CDBB), error = Color(0xFFA8443C), success = Color(0xFF5C7A55),
    )

    /** Cinema Journal "Noir": true black, ivory type, pale gold; wine for highlights. */
    val JournalNoir = CinemaPalette(
        dark = true, background = Color(0xFF000000), surface = Color(0xFF0E0E0F), elevated = Color(0xFF1A1A1B), floating = Color(0xFF242425),
        accent = Color(0xFFD8C3A0), onAccent = Color(0xFF0A0A0A), text = Color(0xFFF2EEE6), textSecondary = Color(0xFFA39E95),
        mutedAccent = Color(0xFF7A2E36), divider = Color(0xFF2A2A2B), error = Color(0xFFE08A84), success = Color(0xFF93AD8E),
    )

    /** Warm ivory, cream, espresso and muted burgundy. */
    val Lumiere = CinemaPalette(
        dark = false, background = Color(0xFFF6F3ED), surface = Color(0xFFFFFEFA), elevated = Color(0xFFEAE4D9), floating = Color(0xFFE2DACB),
        accent = Color(0xFFA67A3A), onAccent = Color(0xFF241C17), text = Color(0xFF231C18), textSecondary = Color(0xFF574840),
        mutedAccent = Color(0xFF825B61), divider = Color(0xFFDCD3C5), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
}

/** Curated accents that sit well on every theme. "Signature" keeps each theme's own accent. */
enum class Accent(val label: String, val dark: Color?, val light: Color?) {
    Signature("Signature", null, null),
    Rose("Rose", Color(0xFFD9A5A0), Color(0xFF9C5F5A)),
    Sage("Sage", Color(0xFFA9C1A4), Color(0xFF5E7A5A)),
    Steel("Steel", Color(0xFF9DB4CF), Color(0xFF4E6B8C)),
    Burgundy("Burgundy", Color(0xFFC98B94), Color(0xFF825B61)),
    Ivory("Ivory", Color(0xFFE9E3D6), Color(0xFF6B5B50));

    fun on(p: CinemaPalette): Color = (if (p.dark) dark else light) ?: p.accent

    companion object {
        /** Older versions stored Gold/Violet/Teal; anything unknown falls back to the theme's own accent. */
        fun parse(name: String?): Accent = entries.firstOrNull { it.name == name } ?: Signature
    }
}

fun paletteFor(mode: ThemeMode, systemDark: Boolean): CinemaPalette = when (mode) {
    ThemeMode.System -> if (systemDark) Palettes.Obsidian else Palettes.Lumiere
    ThemeMode.Obsidian -> Palettes.Obsidian
    ThemeMode.Midnight -> Palettes.Midnight
    ThemeMode.Lumiere -> Palettes.Lumiere
}

private fun scheme(p: CinemaPalette, accent: Color): ColorScheme {
    val onAccent = if (p.dark) p.background else p.onAccent
    // Selected chips and toggles: a quiet wash of the accent, never Material's default lavender.
    val tint = androidx.compose.ui.graphics.lerp(p.elevated, accent, if (p.dark) 0.28f else 0.22f)
    return if (p.dark) darkColorScheme(
        primary = accent, onPrimary = onAccent, secondary = accent, onSecondary = onAccent, tertiary = p.mutedAccent,
        primaryContainer = tint, onPrimaryContainer = p.text, secondaryContainer = tint, onSecondaryContainer = p.text,
        tertiaryContainer = tint, onTertiaryContainer = p.text, inversePrimary = accent,
        background = p.background, onBackground = p.text, surface = p.surface, onSurface = p.text,
        surfaceVariant = p.elevated, onSurfaceVariant = p.textSecondary,
        surfaceContainerLowest = p.background, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
        surfaceContainerHigh = p.elevated, surfaceContainerHighest = p.floating,
        outline = p.divider, outlineVariant = p.divider, error = p.error, onError = p.background,
    ) else lightColorScheme(
        primary = accent, onPrimary = onAccent, secondary = accent, onSecondary = onAccent, tertiary = p.mutedAccent,
        primaryContainer = tint, onPrimaryContainer = p.text, secondaryContainer = tint, onSecondaryContainer = p.text,
        tertiaryContainer = tint, onTertiaryContainer = p.text, inversePrimary = accent,
        background = p.background, onBackground = p.text, surface = p.surface, onSurface = p.text,
        surfaceVariant = p.elevated, onSurfaceVariant = p.textSecondary,
        surfaceContainerLowest = p.surface, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
        surfaceContainerHigh = p.elevated, surfaceContainerHighest = p.floating,
        outline = p.divider, outlineVariant = p.divider, error = p.error, onError = p.surface,
    )
}

// ---------- typography ----------

/** Manrope for the interface (variable font, one file for every weight). */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Manrope = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { w ->
        Font(R.font.manrope, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    }
)

/** DM Serif Display: hero titles and editorial moments only. */
val SerifDisplay = FontFamily(Font(R.font.dm_serif_display, FontWeight.Normal))

val DipashTypography = Typography(
    displayMedium = TextStyle(fontFamily = SerifDisplay, fontSize = 42.sp, lineHeight = 46.sp, letterSpacing = (-0.5).sp),
    displaySmall = TextStyle(fontFamily = SerifDisplay, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.3).sp),
    headlineLarge = TextStyle(fontFamily = SerifDisplay, fontSize = 30.sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp, letterSpacing = 0.8.sp),
)

// ---------- spacing & shape ----------

/** 4 dp grid. */
@Immutable
data class Spacing(
    val xs: Dp = 4.dp, val sm: Dp = 8.dp, val md: Dp = 12.dp, val lg: Dp = 16.dp,
    val xl: Dp = 24.dp, val xxl: Dp = 32.dp,
    val screen: Dp = 20.dp,      // horizontal screen margin
    val section: Dp = 36.dp,     // gap between home sections
    val poster: Dp = 120.dp,     // poster card width
    val safeTop: Dp = 0.dp,      // extra top margin on TVs, whose edges can be cut off (overscan)
)

/** The 10-foot type scale: every style 12% larger, so text reads from the sofa. */
fun Typography.forTv(): Typography {
    fun TextStyle.up() = copy(
        fontSize = if (fontSize.isSpecified) fontSize * 1.12f else fontSize,
        lineHeight = if (lineHeight.isSpecified) lineHeight * 1.12f else lineHeight,
    )
    return Typography(
        displayLarge = displayLarge.up(), displayMedium = displayMedium.up(), displaySmall = displaySmall.up(),
        headlineLarge = headlineLarge.up(), headlineMedium = headlineMedium.up(), headlineSmall = headlineSmall.up(),
        titleLarge = titleLarge.up(), titleMedium = titleMedium.up(), titleSmall = titleSmall.up(),
        bodyLarge = bodyLarge.up(), bodyMedium = bodyMedium.up(), bodySmall = bodySmall.up(),
        labelLarge = labelLarge.up(), labelMedium = labelMedium.up(), labelSmall = labelSmall.up(),
    )
}

/** TV margins: about 5% of a 960 dp wide screen at the sides, larger posters, a little more air. */
val TvSpacing = Spacing(screen = 48.dp, poster = 168.dp, section = 44.dp, safeTop = 24.dp)
private val TvTypography = DipashTypography.forTv()

/** small = posters (12), medium = cards (16), large = panels (22); buttons are pills. */
val DipashShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val LocalSpacing = staticCompositionLocalOf { Spacing() }
val LocalPalette = staticCompositionLocalOf { Palettes.Obsidian }

/** True while the Cinema Journal design is on a phone. Never on TV: the TV has its own, [LocalTvJournal]. */
val LocalJournal = staticCompositionLocalOf { false }

/**
 * True while the Cinema Journal design is on a TV. Kept apart from [LocalJournal] so phone screens that check that
 * one never switch to their phone layouts on a TV; the TV screens (feature/tv) read this one.
 */
val LocalTvJournal = staticCompositionLocalOf { false }

/** Journal: screen and section headings in the serif display face, the rest unchanged. */
private val JournalTypography = DipashTypography.copy(
    headlineMedium = TextStyle(fontFamily = SerifDisplay, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = SerifDisplay, fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = SerifDisplay, fontSize = 22.sp, lineHeight = 27.sp),
)

/** TV Journal: the 10-foot scale with the Journal's serif screen and section headings. */
private val TvJournalTypography = JournalTypography.forTv()

/** Shorthand: `Dipash.spacing.lg` */
object Dipash {
    val spacing: Spacing @Composable get() = LocalSpacing.current
    val colors: ColorScheme @Composable get() = MaterialTheme.colorScheme
    val palette: CinemaPalette @Composable get() = LocalPalette.current
}

@Composable
fun DipashTheme(
    themeMode: ThemeMode = ThemeMode.Obsidian,
    accent: Accent = Accent.Signature,
    wide: Boolean = false,
    tv: Boolean = false,
    journal: Boolean = false,
    /** The Journal's colours: its own three, or [JournalPalette.Yours] for the theme and accent above. */
    journalPalette: com.dipash.app.core.data.settings.JournalPalette = com.dipash.app.core.data.settings.JournalPalette.Ink,
    content: @Composable () -> Unit,
) {
    val journalOn = journal && !tv
    // TV with the Journal on: its palette and serif headings, the TV's own sizes and screens.
    val tvJournal = journal && tv
    val own = if (journalOn || tvJournal) journalPaletteFor(journalPalette) else null
    val palette = own ?: paletteFor(themeMode, isSystemInDarkTheme())
    val target = scheme(palette, if (own != null) palette.accent else accent.on(palette))
    // Theme changes fade rather than snap.
    val bg by animateColorAsState(target.background, tween(350), label = "bg")
    val surface by animateColorAsState(target.surface, tween(350), label = "surface")
    val primary by animateColorAsState(target.primary, tween(350), label = "primary")
    val colors = target.copy(background = bg, surface = surface, primary = primary, secondary = primary)
    val spacing = if (tv) TvSpacing else if (wide) Spacing(screen = 32.dp, poster = 150.dp, section = 40.dp) else Spacing()
    CompositionLocalProvider(LocalSpacing provides spacing, LocalPalette provides palette, LocalJournal provides journalOn, LocalTvJournal provides tvJournal) {
        MaterialTheme(colorScheme = colors, typography = if (tvJournal) TvJournalTypography else if (tv) TvTypography else if (journalOn) JournalTypography else DipashTypography, shapes = DipashShapes) {
            // Every plain clickable shows a gold ring when the remote or a keyboard focuses it.
            val ring = target.primary
            val indication = remember(ring) { com.dipash.app.core.design.components.FocusRingIndication(ring) }
            // TV: Compose's own default on TVs keeps the focused item about a third of the way down every list, which
            // fought the app's own "bring the row up" and pushed the title page's top off the screen (owner's photo).
            // The TV screens place rows themselves, so lists only scroll as much as needed, as on the tested layout.
            @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
            val scrolling = if (tv) PlainBringIntoView
                else androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
            @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
            CompositionLocalProvider(
                androidx.compose.foundation.LocalIndication provides indication,
                androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides scrolling,
                content = content,
            )
        }
    }
}

/** Lists scroll only as much as needed to show the focused item (the interface's own defaults, no pivot). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
val PlainBringIntoView: androidx.compose.foundation.gestures.BringIntoViewSpec = object : androidx.compose.foundation.gestures.BringIntoViewSpec {}

val ColorScheme.isDark: Boolean get() = background.luminanceApprox() < 0.5f
private fun Color.luminanceApprox() = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** The Journal's own palette for [p], or null for "Your theme" (the app's theme and accent). */
fun journalPaletteFor(p: com.dipash.app.core.data.settings.JournalPalette): CinemaPalette? = when (p) {
    com.dipash.app.core.data.settings.JournalPalette.Ink -> Palettes.Journal
    com.dipash.app.core.data.settings.JournalPalette.Paper -> Palettes.JournalPaper
    com.dipash.app.core.data.settings.JournalPalette.Noir -> Palettes.JournalNoir
    com.dipash.app.core.data.settings.JournalPalette.Yours -> null
}
