package com.dipash.app.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.dipash.app.core.data.settings.ThemeMode
import kotlin.random.Random

/**
 * AudioHub's whole-app palettes (src/lib/theme.js PALETTES, colours from src/styles.css), as Dipash palettes.
 *
 * Taken from AudioHub: background (`--bg`), surface (`--bg-2`, or the opaque `--surface` of Paper & Ink and Ivory &
 * Gold), text (`--text`), the secondary text (dark: AudioHub's own "clearer text" rule, 74% text over the page; light:
 * `--muted`) and the accent (AudioHub's swatch accent: `a` on dark, the deeper `l` on light).
 * Worked out the same way for every palette:
 *  - dark: elevated = surface + 6% text, floating = surface + 11% text, divider = surface + 14% text;
 *  - light: elevated / floating / divider = page + 7 / 12 / 14% of AudioHub's tint (the colour of its translucent
 *    surfaces; the accent for the looks that come with their own accent, as AudioHub's light default does);
 *  - mutedAccent = the accent's second tone (`b` / `lb`) 35% (dark) or 15% (light) towards the page;
 *  - onAccent = the page (dark) or the surface (light), else black or white, whichever reads;
 *  - error / success = Obsidian's (dark) or Lumière's (light).
 * Every text colour was checked at 4.5:1 or more on the page, surface and elevated colours, and every accent at 3:1 or
 * more on the page and surface (ThemesTest checks every pair offered).
 */
object MorePalettes {
    val IvoryDark = CinemaPalette(
        dark = true, background = Color(0xFF1A1814), surface = Color(0xFF24211B), elevated = Color(0xFF2D2921), floating = Color(0xFF39352D),
        accent = Color(0xFFD4B26A), onAccent = Color(0xFF1A1814), text = Color(0xFFF4EFE4), textSecondary = Color(0xFFBBB7AE),
        mutedAccent = Color(0xFF937C4C), divider = Color(0xFF3A352B), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C), ownAccentOnly = true,
    )
    val PaperInkDark = CinemaPalette(
        dark = true, background = Color(0xFF191B18), surface = Color(0xFF242720), elevated = Color(0xFF2D302A), floating = Color(0xFF393C35),
        accent = Color(0xFFA3B89F), onAccent = Color(0xFF191B18), text = Color(0xFFF3F0E9), textSecondary = Color(0xFFBAB9B3),
        mutedAccent = Color(0xFF738170), divider = Color(0xFF383A33), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C), ownAccentOnly = true,
    )
    val AtelierDark = CinemaPalette(
        dark = true, background = Color(0xFF0F0E0D), surface = Color(0xFF181614), elevated = Color(0xFF252321), floating = Color(0xFF302E2B),
        accent = Color(0xFFDCB675), onAccent = Color(0xFF0F0E0D), text = Color(0xFFF4EFE7), textSecondary = Color(0xFFB8B4AE),
        mutedAccent = Color(0xFF885F44), divider = Color(0xFF373432), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )
    val StudioDark = CinemaPalette(
        dark = true, background = Color(0xFF121212), surface = Color(0xFF1B1B1B), elevated = Color(0xFF282828), floating = Color(0xFF333333),
        accent = Color(0xFFF7991C), onAccent = Color(0xFF121212), text = Color(0xFFF2F2F2), textSecondary = Color(0xFFB8B8B8),
        mutedAccent = Color(0xFFAC5606), divider = Color(0xFF393939), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )
    val VioletDark = CinemaPalette(
        dark = true, background = Color(0xFF131218), surface = Color(0xFF1C1A22), elevated = Color(0xFF28262E), floating = Color(0xFF333039),
        accent = Color(0xFFCBB8FF), onAccent = Color(0xFF131218), text = Color(0xFFECE6F0), textSecondary = Color(0xFFB4AFB8),
        mutedAccent = Color(0xFFAC7B90), divider = Color(0xFF39373F), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )
    val AuroraDark = CinemaPalette(
        dark = true, background = Color(0xFF0D0B1F), surface = Color(0xFF171433), elevated = Color(0xFF24213F), floating = Color(0xFF2F2C49),
        accent = Color(0xFFDCB0FF), onAccent = Color(0xFF0D0B1F), text = Color(0xFFEFEAFF), textSecondary = Color(0xFFB4B0C5),
        mutedAccent = Color(0xFFAA6B93), divider = Color(0xFF353250), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )
    val ForestDark = CinemaPalette(
        dark = true, background = Color(0xFF0C1512), surface = Color(0xFF13211C), elevated = Color(0xFF202E28), floating = Color(0xFF2A3833),
        accent = Color(0xFF7EE2B8), onAccent = Color(0xFF0C1512), text = Color(0xFFE6F2EC), textSecondary = Color(0xFFADB9B3),
        mutedAccent = Color(0xFF7CA557), divider = Color(0xFF313E39), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )
    val MochaDark = CinemaPalette(
        dark = true, background = Color(0xFF16110E), surface = Color(0xFF211914), elevated = Color(0xFF2E2620), floating = Color(0xFF38302B),
        accent = Color(0xFFC8A96A), onAccent = Color(0xFF16110E), text = Color(0xFFF3EAE2), textSecondary = Color(0xFFBAB2AB),
        mutedAccent = Color(0xFF9D8F72), divider = Color(0xFF3E3631), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )
    val NordDark = CinemaPalette(
        dark = true, background = Color(0xFF1B2029), surface = Color(0xFF242A35), elevated = Color(0xFF303640), floating = Color(0xFF3A404A),
        accent = Color(0xFFA8C8FF), onAccent = Color(0xFF1B2029), text = Color(0xFFECEFF4), textSecondary = Color(0xFFB6B9BF),
        mutedAccent = Color(0xFF9285B4), divider = Color(0xFF404650), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )
    val PlumDark = CinemaPalette(
        dark = true, background = Color(0xFF170D17), surface = Color(0xFF231322), elevated = Color(0xFF30202F), floating = Color(0xFF3A2B39),
        accent = Color(0xFFFFAFC9), onAccent = Color(0xFF170D17), text = Color(0xFFF6E9F4), textSecondary = Color(0xFFBCB0BB),
        mutedAccent = Color(0xFFAE8775), divider = Color(0xFF41313F), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )
    val IvoryLight = CinemaPalette(
        dark = false, background = Color(0xFFF7F2E9), surface = Color(0xFFFFFDF8), elevated = Color(0xFFF1E9DA), floating = Color(0xFFE6DFD0),
        accent = Color(0xFF9C7A3C), onAccent = Color(0xFF000000), text = Color(0xFF1F1B16), textSecondary = Color(0xFF716759),
        mutedAccent = Color(0xFFAA8C56), divider = Color(0xFFE7DCCB), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C), ownAccentOnly = true,
    )
    val PaperInkLight = CinemaPalette(
        dark = false, background = Color(0xFFF6F2E9), surface = Color(0xFFFFFEFA), elevated = Color(0xFFEFEADF), floating = Color(0xFFE5E0D5),
        accent = Color(0xFF557663), onAccent = Color(0xFFFFFEFA), text = Color(0xFF242720), textSecondary = Color(0xFF6B6A61),
        mutedAccent = Color(0xFF6D8977), divider = Color(0xFFE6DFD2), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C), ownAccentOnly = true,
    )
    val AtelierLight = CinemaPalette(
        dark = false, background = Color(0xFFF7F3EC), surface = Color(0xFFFFFDF9), elevated = Color(0xFFEAE5DD), floating = Color(0xFFE1DBD2),
        accent = Color(0xFF8A6322), onAccent = Color(0xFFFFFDF9), text = Color(0xFF1C1915), textSecondary = Color(0xFF6A6359),
        mutedAccent = Color(0xFFA96848), divider = Color(0xFFDDD7CE), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val StudioLight = CinemaPalette(
        dark = false, background = Color(0xFFFFFFFF), surface = Color(0xFFF7F7F7), elevated = Color(0xFFEDEDED), floating = Color(0xFFE0E0E0),
        accent = Color(0xFFC45F00), onAccent = Color(0xFF000000), text = Color(0xFF121212), textSecondary = Color(0xFF5C5C5C),
        mutedAccent = Color(0xFFC36826), divider = Color(0xFFDBDBDB), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val VioletLight = CinemaPalette(
        dark = false, background = Color(0xFFFDF7FF), surface = Color(0xFFF7F6FA), elevated = Color(0xFFF1EAF8), floating = Color(0xFFEAE1F3),
        accent = Color(0xFF6750A4), onAccent = Color(0xFFF7F6FA), text = Color(0xFF1D1B20), textSecondary = Color(0xFF5F5A69),
        mutedAccent = Color(0xFFA75B79), divider = Color(0xFFE5DCF0), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val SepiaLight = CinemaPalette(
        dark = false, background = Color(0xFFF4ECDD), surface = Color(0xFFFBF6EC), elevated = Color(0xFFE9E0CF), floating = Color(0xFFE2D7C5),
        accent = Color(0xFF8F4C2A), onAccent = Color(0xFFFBF6EC), text = Color(0xFF2D2417), textSecondary = Color(0xFF6E5F49),
        mutedAccent = Color(0xFF8F6D21), divider = Color(0xFFDED3C1), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val PaperWhiteLight = CinemaPalette(
        dark = false, background = Color(0xFFF5F6F8), surface = Color(0xFFFFFFFF), elevated = Color(0xFFE5E7EA), floating = Color(0xFFDADCE0),
        accent = Color(0xFF0369A1), onAccent = Color(0xFFFFFFFF), text = Color(0xFF141821), textSecondary = Color(0xFF58606F),
        mutedAccent = Color(0xFF5E54D1), divider = Color(0xFFD6D8DC), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val BlossomLight = CinemaPalette(
        dark = false, background = Color(0xFFFFF4F6), surface = Color(0xFFFFFFFF), elevated = Color(0xFFF8E4E9), floating = Color(0xFFF2D9E0),
        accent = Color(0xFF984061), onAccent = Color(0xFFFFFFFF), text = Color(0xFF2A1219), textSecondary = Color(0xFF74505B),
        mutedAccent = Color(0xFFA06549), divider = Color(0xFFF0D5DC), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val MintLight = CinemaPalette(
        dark = false, background = Color(0xFFF1F8F4), surface = Color(0xFFFFFFFF), elevated = Color(0xFFE1ECE6), floating = Color(0xFFD5E4DD),
        accent = Color(0xFF006B56), onAccent = Color(0xFFFFFFFF), text = Color(0xFF10231A), textSecondary = Color(0xFF4D6A5C),
        mutedAccent = Color(0xFF2479A8), divider = Color(0xFFD1E0D9), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val LinenLight = CinemaPalette(
        dark = false, background = Color(0xFFF8F3EB), surface = Color(0xFFF9F6F4), elevated = Color(0xFFF0E6DC), floating = Color(0xFFEADDD2),
        accent = Color(0xFF8F4C2A), onAccent = Color(0xFFF9F6F4), text = Color(0xFF1D1B20), textSecondary = Color(0xFF5F5A69),
        mutedAccent = Color(0xFF8F6E23), divider = Color(0xFFE7D8CC), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val CloudLight = CinemaPalette(
        dark = false, background = Color(0xFFF3F6FB), surface = Color(0xFFF5F7FA), elevated = Color(0xFFE4EAF4), floating = Color(0xFFDAE2EF),
        accent = Color(0xFF335F9E), onAccent = Color(0xFFF5F7FA), text = Color(0xFF1D1B20), textSecondary = Color(0xFF5F5A69),
        mutedAccent = Color(0xFF7C69B1), divider = Color(0xFFD4DEEC), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val ApricotLight = CinemaPalette(
        dark = false, background = Color(0xFFFFF6EF), surface = Color(0xFFFCF6F3), elevated = Color(0xFFFAE8DD), floating = Color(0xFFF7DED1),
        accent = Color(0xFFC2410C), onAccent = Color(0xFFFCF6F3), text = Color(0xFF1D1B20), textSecondary = Color(0xFF5F5A69),
        mutedAccent = Color(0xFFC83457), divider = Color(0xFFF5D9CB), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val SageLight = CinemaPalette(
        dark = false, background = Color(0xFFF2F4EC), surface = Color(0xFFF2F8F7), elevated = Color(0xFFDFEAE0), floating = Color(0xFFD3E4D9),
        accent = Color(0xFF047857), onAccent = Color(0xFFF2F8F7), text = Color(0xFF1D1B20), textSecondary = Color(0xFF5F5A69),
        mutedAccent = Color(0xFF668E30), divider = Color(0xFFCCE0D4), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val LilacLight = CinemaPalette(
        dark = false, background = Color(0xFFF6F3FC), surface = Color(0xFFF7F6FA), elevated = Color(0xFFEBE6F5), floating = Color(0xFFE3DEF1),
        accent = Color(0xFF6750A4), onAccent = Color(0xFFF7F6FA), text = Color(0xFF1D1B20), textSecondary = Color(0xFF5F5A69),
        mutedAccent = Color(0xFFA65B78), divider = Color(0xFFDFD9EE), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
    val StoneLight = CinemaPalette(
        dark = false, background = Color(0xFFF2F0ED), surface = Color(0xFFF9F7F4), elevated = Color(0xFFEAE5DD), floating = Color(0xFFE4DED3),
        accent = Color(0xFF8A6322), onAccent = Color(0xFFF9F7F4), text = Color(0xFF1D1B20), textSecondary = Color(0xFF5F5A69),
        mutedAccent = Color(0xFFA86748), divider = Color(0xFFE1D9CD), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
}

/** True black for OLED screens: the dark palette on a black page, its surfaces a little deeper to match. */
fun CinemaPalette.black(): CinemaPalette = if (!dark) this else copy(
    background = Color.Black,
    surface = lerp(Color.Black, surface, 0.65f),
    elevated = lerp(Color.Black, elevated, 0.8f),
    floating = lerp(Color.Black, floating, 0.9f),
)

/** Light, Dark, Black (true black) or Auto (light or dark with the system). The names are kept in settings and backups. */
enum class LookMode(val label: String, val line: String) {
    Light("Light", "Your light palette"),
    Dark("Dark", "Your dark palette"),
    Black("Black", "True black: saves battery on OLED"),
    Auto("Auto", "Follows your phone");

    companion object { fun parse(name: String?): LookMode? = entries.firstOrNull { it.name == name } }
}

/**
 * The whole-app palettes. Some come in a dark and a light version (offered with Dark and with Light), others in one.
 * Dipash's Obsidian, Midnight and Lumière are first and unchanged. AudioHub's "Midnight" is the same navy idea as
 * Dipash's, so Dipash's is kept; AudioHub's "Classic" is called Violet here (its violet-tinted Material You look), and
 * its "Paper" is Paper white, so it isn't confused with the Journal's own Paper.
 * [ownAccent]: the accent that comes with it (AudioHub's light looks with their own accent; picked along with them).
 * The names are the stable ids kept in settings and backups.
 */
enum class AppPalette(val label: String, val darkVariant: CinemaPalette?, val lightVariant: CinemaPalette?, val ownAccent: Accent? = null) {
    Obsidian("Obsidian", Palettes.Obsidian, null),
    Midnight("Midnight", Palettes.Midnight, null),
    Lumiere("Lumière", null, Palettes.Lumiere),
    Ivory("Ivory & Gold", MorePalettes.IvoryDark, MorePalettes.IvoryLight),
    PaperInk("Paper & Ink", MorePalettes.PaperInkDark, MorePalettes.PaperInkLight),
    Atelier("Atelier", MorePalettes.AtelierDark, MorePalettes.AtelierLight),
    Studio("Studio", MorePalettes.StudioDark, MorePalettes.StudioLight),
    Violet("Violet", MorePalettes.VioletDark, MorePalettes.VioletLight),
    Aurora("Aurora", MorePalettes.AuroraDark, null),
    Forest("Forest", MorePalettes.ForestDark, null),
    Mocha("Mocha", MorePalettes.MochaDark, null),
    Nord("Nord", MorePalettes.NordDark, null),
    Plum("Plum", MorePalettes.PlumDark, null),
    Sepia("Sepia", null, MorePalettes.SepiaLight),
    PaperWhite("Paper white", null, MorePalettes.PaperWhiteLight),
    Blossom("Blossom", null, MorePalettes.BlossomLight),
    Mint("Mint", null, MorePalettes.MintLight),
    Linen("Linen", null, MorePalettes.LinenLight, Accent.Peach),
    Cloud("Cloud", null, MorePalettes.CloudLight, Accent.Sky),
    Apricot("Apricot", null, MorePalettes.ApricotLight, Accent.Sunset),
    Sage("Sage", null, MorePalettes.SageLight, Accent.Emerald),
    Lilac("Lilac", null, MorePalettes.LilacLight, Accent.Lavender),
    Stone("Stone & Brass", null, MorePalettes.StoneLight, Accent.Brass);

    fun variant(light: Boolean): CinemaPalette? = if (light) lightVariant else darkVariant

    /** Paper & Ink and Ivory & Gold: their own accent whatever the accent setting. */
    val keepsOwnAccent: Boolean get() = this == Ivory || this == PaperInk

    companion object {
        fun parse(name: String?): AppPalette? = entries.firstOrNull { it.name == name }
        val dark: List<AppPalette> get() = entries.filter { it.darkVariant != null }
        val light: List<AppPalette> get() = entries.filter { it.lightVariant != null }
    }
}

/**
 * The look: the mode, and the palette kept for each of dark and light (as AudioHub's `paletteDark`/`paletteLight`), so
 * Auto switches between your two and going back to Light finds your light palette again. The accent is kept apart.
 */
@Immutable
data class Look(val mode: LookMode = LookMode.Dark, val dark: AppPalette = AppPalette.Obsidian, val light: AppPalette = AppPalette.Lumiere) {
    fun isLight(systemDark: Boolean): Boolean = mode == LookMode.Light || (mode == LookMode.Auto && !systemDark)

    /** The palette on screen now. */
    fun active(systemDark: Boolean): AppPalette = if (isLight(systemDark)) light else dark

    fun palette(systemDark: Boolean): CinemaPalette = when {
        isLight(systemDark) -> light.lightVariant ?: Palettes.Lumiere
        mode == LookMode.Black -> (dark.darkVariant ?: Palettes.Obsidian).black()
        else -> dark.darkVariant ?: Palettes.Obsidian
    }

    /** [p] chosen for dark or light: kept for that side and shown at once (Black stays Black for a dark palette). */
    fun choose(p: AppPalette, light: Boolean): Look =
        if (light) copy(light = p, mode = LookMode.Light)
        else copy(dark = p, mode = if (mode == LookMode.Black) LookMode.Black else LookMode.Dark)

    /** The nearest of the older single theme choice: what older versions and the iPhone app read ("theme"). */
    fun legacy(): ThemeMode = when (mode) {
        LookMode.Auto -> ThemeMode.System
        LookMode.Light -> ThemeMode.Lumiere
        LookMode.Dark, LookMode.Black -> if (dark == AppPalette.Midnight) ThemeMode.Midnight else ThemeMode.Obsidian
    }

    /** One line for small stores (mode, dark, light). */
    fun encode(): String = "${mode.name},${dark.name},${light.name}"

    companion object {
        /** The older single choice as a look, keeping [current]'s other side. */
        fun fromLegacy(theme: ThemeMode, current: Look = Look()): Look = when (theme) {
            ThemeMode.Obsidian -> current.copy(mode = LookMode.Dark, dark = AppPalette.Obsidian)
            ThemeMode.Midnight -> current.copy(mode = LookMode.Dark, dark = AppPalette.Midnight)
            ThemeMode.Lumiere -> current.copy(mode = LookMode.Light, light = AppPalette.Lumiere)
            ThemeMode.System -> current.copy(mode = LookMode.Auto, dark = AppPalette.Obsidian, light = AppPalette.Lumiere)
        }

        /** Stored names to a look; missing or unknown ones (a newer version's) fall back to [theme]'s look. */
        fun read(mode: String?, dark: String?, light: String?, theme: ThemeMode): Look {
            val base = fromLegacy(theme)
            return Look(
                LookMode.parse(mode) ?: base.mode,
                AppPalette.parse(dark)?.takeIf { it.darkVariant != null } ?: base.dark,
                AppPalette.parse(light)?.takeIf { it.lightVariant != null } ?: base.light,
            )
        }

        fun decode(s: String?): Look? {
            val parts = s?.split(',')?.takeIf { it.size == 3 } ?: return null
            if (LookMode.parse(parts[0]) == null) return null
            return read(parts[0], parts[1], parts[2], ThemeMode.Obsidian)
        }
    }
}

/**
 * The theme dice, by AudioHub's rules (rollTheme): light or dark at random; a palette that isn't the one on screen
 * and isn't Paper & Ink or Ivory & Gold (they keep their own accent, so a roll there wouldn't change the accent); and
 * an accent different from yours, with a light tone on light palettes (so text stays readable), or the palette's own
 * accent when it has one. Named like "Plum · Emerald". The look before the roll is kept for going back.
 */
object ThemeDice {
    /** [journal]: the Journal's colours before the roll when the Journal is on (a roll switches it to "Your theme"). */
    data class Saved(val look: Look, val accent: Accent, val journal: com.dipash.app.core.data.settings.JournalPalette? = null)
    data class Roll(val look: Look, val accent: Accent, val name: String)

    /** The look before the last roll (long-press the dice, or Undo), or null. */
    @Volatile var previous: Saved? = null
        private set

    fun roll(look: Look, accent: Accent, systemDark: Boolean, random: Random = Random.Default, journal: com.dipash.app.core.data.settings.JournalPalette? = null): Roll {
        previous = Saved(look, accent, journal)
        val light = random.nextBoolean()
        val current = look.active(systemDark)
        val pals = AppPalette.entries.filter { it.variant(light) != null && it != current && !it.keepsOwnAccent }
        val p = pals[random.nextInt(pals.size)]
        val ok = Accent.entries.filter { it != Accent.Signature && (!light || it.light != null) && it != accent }
        val a = p.ownAccent?.takeIf { it != accent } ?: ok[random.nextInt(ok.size)]
        val name = if (a == p.ownAccent) p.label else "${p.label} · ${a.label}"
        return Roll(look.choose(p, light).copy(mode = if (light) LookMode.Light else LookMode.Dark), a, name)
    }

    /** For tests. */
    internal fun forget() { previous = null }
}
