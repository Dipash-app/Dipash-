package com.dipash.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.AppPalette
import com.dipash.app.core.design.CinemaPalette
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.Look
import com.dipash.app.core.design.LookMode
import com.dipash.app.core.design.MorePalettes
import com.dipash.app.core.design.Palettes
import com.dipash.app.core.design.ThemeDice
import com.dipash.app.core.design.black
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.design.contrast
import com.dipash.app.core.design.onAccentFor
import com.dipash.app.core.design.paletteFor
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.settings.SettingsContent
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

/** AudioHub's palettes and accents in Dipash: readable pairs, Light/Dark/Black/Auto, the theme dice, sync and Appearance. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ThemesTest {
    @get:Rule val compose = createComposeRule()

    @Before fun warmUp() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
        ThemeDice.forget()
    }

    /** Every palette as offered: dark ones also on true black. */
    private fun offered(): List<Pair<String, CinemaPalette>> = AppPalette.entries.flatMap { p ->
        listOfNotNull(
            p.darkVariant?.let { "${p.name} dark" to it },
            p.darkVariant?.let { "${p.name} black" to it.black() },
            p.lightVariant?.let { "${p.name} light" to it },
        )
    }

    // ---------- palettes and accents ----------

    @Test fun everyPaletteAndAccentOfferedIsReadable() {
        val failures = mutableListOf<String>()
        offered().forEach { (name, p) ->
            listOf("background" to p.background, "surface" to p.surface, "elevated" to p.elevated).forEach { (k, bg) ->
                contrast(p.text, bg).let { if (it < 4.5) failures += "$name text on $k %.2f".format(it) }
            }
            listOf("background" to p.background, "surface" to p.surface).forEach { (k, bg) ->
                contrast(p.textSecondary, bg).let { if (it < 4.5) failures += "$name secondary text on $k %.2f".format(it) }
            }
            Accent.entries.filter { it.offeredOn(p) || it == Accent.Signature }.forEach { a ->
                val color = a.on(p)
                listOf("background" to p.background, "surface" to p.surface).forEach { (k, bg) ->
                    contrast(color, bg).let { if (it < 3.0) failures += "$name ${a.name} on $k %.2f".format(it) }
                }
                contrast(onAccentFor(p, color), color).let { if (it < 4.5) failures += "$name text on ${a.name} %.2f".format(it) }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun allOfAudioHubsPalettesAndAccentsAreHere() {
        assertEquals(
            listOf("Obsidian", "Midnight", "Lumière", "Ivory & Gold", "Paper & Ink", "Atelier", "Studio", "Violet", "Aurora", "Forest", "Mocha", "Nord", "Plum",
                "Sepia", "Paper white", "Blossom", "Mint", "Linen", "Cloud", "Apricot", "Sage", "Lilac", "Stone & Brass"),
            AppPalette.entries.map { it.label },
        )
        assertEquals(12, AppPalette.dark.size)
        assertEquals(16, AppPalette.light.size)
        assertEquals(27, Accent.entries.size) // Dipash's six and AudioHub's 22, its Sage being Dipash's
        listOf("Brass", "Studio orange", "AudioYam", "Orchid", "Sunset", "Ocean", "Emerald", "Amber", "Crimson", "Lavender", "Peach", "Mint", "Sky", "Blush",
            "Champagne", "Sage", "Dusk", "Terracotta", "Slate", "Rosewood", "Deep teal", "Graphite").forEach { label ->
            assertTrue(label, Accent.entries.any { it.label == label })
        }
        // AudioHub's colours, as in its theme.js / styles.css.
        assertEquals(Color(0xFF170D17), MorePalettes.PlumDark.background)
        assertEquals(Color(0xFFF4ECDD), MorePalettes.SepiaLight.background)
        assertEquals(Color(0xFF2D2417), MorePalettes.SepiaLight.text)
        assertEquals(Color(0xFF0E7490), Accent.AudioYam.light)
    }

    @Test fun obsidianMidnightAndLumiereAreUnchanged() {
        assertSame(Palettes.Obsidian, AppPalette.Obsidian.darkVariant)
        assertSame(Palettes.Midnight, AppPalette.Midnight.darkVariant)
        assertSame(Palettes.Lumiere, AppPalette.Lumiere.lightVariant)
        assertEquals(Color(0xFF09090D), Palettes.Obsidian.background)
        assertEquals(Color(0xFFE6C27A), Palettes.Obsidian.accent)
        assertEquals(Color(0xFFF6F3ED), Palettes.Lumiere.background)
        // The older single choice gives exactly the same palettes as before.
        ThemeMode.entries.forEach { t -> listOf(true, false).forEach { sys -> assertSame(paletteFor(t, sys), Look.fromLegacy(t).palette(sys)) } }
    }

    @Test fun lightPalettesUseTheDeeperToneAndDarkOnlyAccentsAreNotOffered() {
        val sepia = MorePalettes.SepiaLight
        assertEquals(Accent.Ocean.light, Accent.Ocean.on(sepia))
        assertEquals(Accent.Ocean.dark, Accent.Ocean.on(MorePalettes.NordDark))
        listOf(Accent.Champagne, Accent.Dusk, Accent.Terracotta, Accent.Slate, Accent.Rosewood, Accent.Teal, Accent.Graphite).forEach {
            assertFalse(it.name, it.offeredOn(sepia)); assertTrue(it.offeredOn(MorePalettes.NordDark))
            // Chosen on dark, then on a light palette: the palette's own accent, never the pale tone.
            assertEquals(sepia.accent, it.on(sepia))
        }
        // Paper & Ink and Ivory & Gold keep their own accent like AudioHub.
        listOf(MorePalettes.PaperInkLight, MorePalettes.PaperInkDark, MorePalettes.IvoryLight, MorePalettes.IvoryDark).forEach { p ->
            assertEquals(p.accent, Accent.Crimson.on(p)); assertFalse(Accent.Crimson.offeredOn(p))
        }
    }

    // ---------- mode ----------

    @Test fun eachModeKeepsItsOwnPaletteAndAutoSwitches() {
        val look = Look(LookMode.Auto, AppPalette.Plum, AppPalette.Sepia)
        assertSame(MorePalettes.PlumDark, look.palette(systemDark = true))
        assertSame(MorePalettes.SepiaLight, look.palette(systemDark = false))
        // Choosing a dark palette from Light shows it at once and keeps the light one for later.
        val dark = Look(LookMode.Light, AppPalette.Obsidian, AppPalette.Sepia).choose(AppPalette.Nord, light = false)
        assertEquals(Look(LookMode.Dark, AppPalette.Nord, AppPalette.Sepia), dark)
        assertEquals(Look(LookMode.Light, AppPalette.Nord, AppPalette.Sepia), dark.copy(mode = LookMode.Light))
        assertSame(MorePalettes.SepiaLight, dark.copy(mode = LookMode.Light).palette(true))
        // Black stays Black when a dark palette is chosen.
        assertEquals(LookMode.Black, Look(LookMode.Black).choose(AppPalette.Forest, false).mode)
        assertEquals(LookMode.Light, Look(LookMode.Black).choose(AppPalette.Mint, true).mode)
    }

    @Test fun blackIsTheDarkPaletteOnTrueBlack() {
        val p = Look(LookMode.Black, AppPalette.Nord).palette(systemDark = false)
        assertEquals(Color.Black, p.background)
        assertTrue(p.dark)
        assertEquals(MorePalettes.NordDark.text, p.text)
        assertEquals(MorePalettes.NordDark.accent, p.accent)
        // Surfaces deeper than Nord's own, but still apart from the page.
        assertTrue(p.surface.red < MorePalettes.NordDark.surface.red && p.surface != Color.Black)
        assertTrue(p.elevated.blue > p.surface.blue)
        assertSame(MorePalettes.SepiaLight, MorePalettes.SepiaLight.black())
    }

    // ---------- the dice ----------

    @Test fun theDiceFollowsAudioHubsRules() {
        val random = Random(7)
        var look = Look()
        var accent = Accent.Signature
        val seenLight = mutableSetOf<Boolean>()
        repeat(3000) { i ->
            val systemDark = i % 3 != 0
            val before = look.active(systemDark)
            val roll = ThemeDice.roll(look, accent, systemDark, random)
            val light = roll.look.mode == LookMode.Light
            seenLight += light
            assertTrue(roll.look.mode == LookMode.Light || roll.look.mode == LookMode.Dark)
            val picked = if (light) roll.look.light else roll.look.dark
            assertNotEquals("roll $i kept the palette on screen", before, picked)
            assertFalse(picked.keepsOwnAccent)
            assertNotNull(picked.variant(light))
            assertNotEquals(Accent.Signature, roll.accent)
            assertNotEquals("roll $i kept the accent", accent, roll.accent)
            if (light) assertNotNull("${roll.accent} has no light tone", roll.accent.light)
            assertEquals(if (roll.accent == picked.ownAccent) picked.label else "${picked.label} · ${roll.accent.label}", roll.name)
            assertEquals(ThemeDice.Saved(look, accent), ThemeDice.previous)
            // The other side's palette is kept.
            if (light) assertEquals(look.dark, roll.look.dark) else assertEquals(look.light, roll.look.light)
            look = roll.look; accent = roll.accent
        }
        assertEquals(setOf(true, false), seenLight)
    }

    @Test fun theDiceNamesThePaletteAndAccent() {
        val roll = ThemeDice.roll(Look(LookMode.Dark, AppPalette.Obsidian), Accent.Signature, true, Random(3))
        assertTrue(roll.name, roll.name.contains(" · ") || roll.name == (if (roll.look.mode == LookMode.Light) roll.look.light else roll.look.dark).label)
    }

    // ---------- names, settings and backups ----------

    @Test fun oldAndUnknownNamesParse() {
        assertEquals(ThemeMode.Obsidian, ThemeMode.parse("Plum"))
        assertEquals(ThemeMode.Lumiere, ThemeMode.parse("Light"))
        assertEquals(Accent.Signature, Accent.parse("Gold"))
        assertEquals(Accent.Signature, Accent.parse("Neon"))
        assertEquals(Accent.Emerald, Accent.parse("Emerald"))
        assertEquals(Accent.Rose, Accent.parse("Rose"))
        // No new keys (older versions): the older choice.
        assertEquals(Look(LookMode.Light, AppPalette.Obsidian, AppPalette.Lumiere), Look.read(null, null, null, ThemeMode.Lumiere))
        assertEquals(Look(LookMode.Dark, AppPalette.Midnight), Look.read(null, null, null, ThemeMode.Midnight))
        assertEquals(Look(LookMode.Auto), Look.read(null, null, null, ThemeMode.System))
        // Unknown names (a newer version's), or a palette on the wrong side, fall back.
        assertEquals(Look(), Look.read("Neon", "Future", "Sepia2", ThemeMode.Obsidian))
        assertEquals(Look(LookMode.Dark), Look.read("Dark", "Sepia", "Plum", ThemeMode.Obsidian))
        assertEquals(Look(LookMode.Black, AppPalette.Plum, AppPalette.Sepia), Look.read("Black", "Plum", "Sepia", ThemeMode.Obsidian))
        // The nearest older name, for older versions and the iPhone app.
        assertEquals(ThemeMode.Midnight, Look(LookMode.Black, AppPalette.Midnight).legacy())
        assertEquals(ThemeMode.Obsidian, Look(LookMode.Dark, AppPalette.Plum).legacy())
        assertEquals(ThemeMode.Lumiere, Look(LookMode.Light, light = AppPalette.Sepia).legacy())
        assertEquals(ThemeMode.System, Look(LookMode.Auto, AppPalette.Nord).legacy())
        val l = Look(LookMode.Auto, AppPalette.Aurora, AppPalette.Cloud)
        assertEquals(l, Look.decode(l.encode()))
        assertEquals(null, Look.decode("nonsense"))
    }

    @Test fun theLookIsStoredAndTravelsInBackups() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
        val library = LibraryRepository(db.library()); val playback = PlaybackRepository(db.playback())
        val settings = SettingsRepository(ctx)
        assertEquals(Look(), settings.settings.first().look)
        val look = Look(LookMode.Black, AppPalette.Plum, AppPalette.Sepia)
        settings.setLook(look, Accent.Emerald)
        settings.settings.first().let { assertEquals(look, it.look); assertEquals(Accent.Emerald, it.accent); assertEquals(ThemeMode.Obsidian, it.themeMode) }
        val text = Backup(library, playback, settings, null, null).export(includeAddresses = false)
        val portable = (Json.parseToJsonElement(text) as JsonObject)["settings"] as JsonObject
        assertEquals("Obsidian", (portable["theme"] as JsonPrimitive).content)
        assertEquals("Emerald", (portable["accent"] as JsonPrimitive).content)
        assertEquals("Black", (portable["lookMode"] as JsonPrimitive).content)
        assertEquals("Plum", (portable["paletteDark"] as JsonPrimitive).content)
        assertEquals("Sepia", (portable["paletteLight"] as JsonPrimitive).content)

        settings.setLook(Look(), Accent.Signature)
        Backup(library, playback, settings, null, null).restore(text)
        settings.settings.first().let { assertEquals(look, it.look); assertEquals(Accent.Emerald, it.accent) }

        // An older backup (theme only) still loads, keeping the light palette chosen here.
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"theme":"Midnight","accent":"Rose"}}""")
        settings.settings.first().let { assertEquals(Look(LookMode.Dark, AppPalette.Midnight, AppPalette.Sepia), it.look); assertEquals(Accent.Rose, it.accent) }
        // A backup from a newer version with names this one doesn't know: defaults, no crash.
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"theme":"Lumiere","lookMode":"Neon","paletteDark":"Future","paletteLight":"Glass","accent":"Laser"}}""")
        settings.settings.first().let { assertEquals(Look(LookMode.Light, AppPalette.Obsidian, AppPalette.Lumiere), it.look); assertEquals(Accent.Signature, it.accent) }
        db.close()
    }

    // ---------- Appearance ----------

    private var background = Color.Unspecified
    private var primary = Color.Unspecified

    private fun appearance(start: AppSettings = AppSettings(), tv: Boolean = false): () -> AppSettings {
        var settings by mutableStateOf(start)
        compose.setContent {
            DipashTheme(settings.themeMode, settings.accent, tv = tv, look = settings.look) {
                background = MaterialTheme.colorScheme.background; primary = MaterialTheme.colorScheme.primary
                CompositionLocalProvider(LocalTv provides tv) {
                    SettingsContent(settings, "Cinemeta", "3.0.0", PaddingValues(), {}, {}, {}, openSections = setOf("Appearance"), tvPane = tv,
                        onLook = { l, a -> settings = settings.copy(look = l, accent = a ?: settings.accent, themeMode = l.legacy()) })
                }
            }
        }
        compose.waitForIdle()
        return { settings }
    }

    private fun settle() = repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    @Test @Config(qualifiers = "w411dp-h2400dp-xxhdpi") fun appearanceShowsSwatchesAndApplyingOneChangesTheColours() {
        val now = appearance()
        listOf("mode:Light", "mode:Dark", "mode:Black", "mode:Auto", "palettes:dark", "palettes:light", "accents", "themeDice").forEach { compose.onNodeWithTag(it).assertExists() }
        AppPalette.dark.forEach { compose.onNodeWithTag("palette:dark:${it.name}").assertExists() }
        AppPalette.light.forEach { compose.onNodeWithTag("palette:light:${it.name}").assertExists() }
        Accent.entries.forEach { compose.onNodeWithTag("accent:${it.name}").assertExists() }
        // Dark palettes come first in Dark mode, light ones first in Light.
        assertTrue(compose.onNodeWithTag("palettes:dark").fetchSemanticsNode().boundsInRoot.top < compose.onNodeWithTag("palettes:light").fetchSemanticsNode().boundsInRoot.top)
        assertEquals(Palettes.Obsidian.background, background)

        compose.onNodeWithTag("palette:dark:Plum").performScrollTo().performClick(); settle()
        assertEquals(Look(LookMode.Dark, AppPalette.Plum), now().look)
        assertEquals(MorePalettes.PlumDark.background, background)
        compose.onNodeWithTag("accent:Emerald").performClick(); settle()
        assertEquals(Accent.Emerald.dark, primary)

        compose.onNodeWithTag("mode:Black").performClick(); settle()
        assertEquals(Color.Black, background)

        // A light look with its own accent brings it along; dark-only accents are greyed there.
        compose.onNodeWithTag("palette:light:Linen").performScrollTo().performClick(); settle()
        assertEquals(LookMode.Light, now().look.mode); assertEquals(Accent.Peach, now().accent)
        assertEquals(MorePalettes.LinenLight.background, background)
        assertEquals(Accent.Peach.light, primary)
        assertTrue(compose.onNodeWithTag("palettes:light").fetchSemanticsNode().boundsInRoot.top < compose.onNodeWithTag("palettes:dark").fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithTag("accent:Champagne").assertIsNotEnabled()
        compose.onNodeWithTag("accent:Ocean").assertIsEnabled()

        // Paper & Ink keeps its own accent: the accents are greyed.
        compose.onNodeWithTag("palette:light:PaperInk").performScrollTo().performClick(); settle()
        assertEquals(MorePalettes.PaperInkLight.accent, primary)
        compose.onNodeWithTag("accent:Ocean").assertIsNotEnabled()
    }

    @Test @Config(qualifiers = "w411dp-h2400dp-xxhdpi") fun theDiceAppliesALookNamesItAndGoesBack() {
        val start = AppSettings(look = Look(LookMode.Dark, AppPalette.Obsidian), accent = Accent.Rose)
        val now = appearance(start)
        compose.onNodeWithTag("themeDice").performClick(); settle()
        val rolled = now()
        assertNotEquals(start.look to start.accent, rolled.look to rolled.accent)
        assertEquals(rolled.look.palette(false).background, background)
        compose.onNodeWithTag("themeDiceMessage").assertExists()
        compose.onNodeWithTag("themeDiceUndo").performClick(); settle()
        assertEquals(start.look, now().look); assertEquals(Accent.Rose, now().accent)
        assertEquals(Palettes.Obsidian.background, background)
        // Long-press also goes back.
        compose.onNodeWithTag("themeDice").performClick(); settle()
        compose.onNodeWithTag("themeDice").performTouchInput { longClick() }; settle()
        assertEquals(start.look, now().look); assertEquals(Accent.Rose, now().accent)
    }

    @Test @Config(qualifiers = "w960dp-h2400dp-xhdpi") fun tvSettingsOffersTheSameOptionsAsFocusableItems() {
        appearance(tv = true)
        val focusable = SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused)
        (listOf("mode:Black", "themeDice", "accent:Emerald") + AppPalette.dark.map { "palette:dark:${it.name}" } + AppPalette.light.map { "palette:light:${it.name}" })
            .forEach { compose.onNodeWithTag(it).assert(focusable) }
    }

    @Test fun journalYourThemeFollowsThePaletteAndAccent() {
        var bg = Color.Unspecified; var pr = Color.Unspecified
        compose.setContent {
            DipashTheme(journal = true, journalPalette = com.dipash.app.core.data.settings.JournalPalette.Yours, accent = Accent.Ocean, look = Look(LookMode.Light, light = AppPalette.Mint)) {
                bg = MaterialTheme.colorScheme.background; pr = MaterialTheme.colorScheme.primary
            }
        }
        compose.waitForIdle()
        assertEquals(MorePalettes.MintLight.background, bg)
        assertEquals(Accent.Ocean.light, pr)
    }

    // ---------- screenshots (written with -Proborazzi.test.record=true; a plain run only renders) ----------

    private val names = listOf("The Long Night", "Northern Lights", "Paper Moons", "Glass City", "The Quiet Year", "Salt & Silver", "Echoes", "A Field in Winter")
    private fun film(i: Int) = Title("tt100000$i", TitleType.Movie, names[i % names.size], FakeArt.poster(names[i % names.size], i), FakeArt.backdrop(i),
        year = (2010 + i).toString(), rating = 7.2, genres = listOf("Drama"), overview = "A lighthouse keeper's daughter finds letters hidden in the walls.")
    private val home = (1..8).map { film(it) }.let { m -> HomeUiState(HomeFeeds(loading = false, featured = m.take(3), tonightsPick = m[4], trendingMovies = m, topRated = m.reversed()), watchlist = m.take(4)) }

    private val sheet = listOf(
        Look(LookMode.Dark, AppPalette.Atelier) to Accent.Signature, Look(LookMode.Dark, AppPalette.Studio) to Accent.Signature,
        Look(LookMode.Dark, AppPalette.Violet) to Accent.Signature, Look(LookMode.Dark, AppPalette.Aurora) to Accent.Orchid,
        Look(LookMode.Dark, AppPalette.Forest) to Accent.Emerald, Look(LookMode.Dark, AppPalette.Nord) to Accent.Sky,
        Look(LookMode.Black, AppPalette.Plum) to Accent.Blush, Look(LookMode.Dark, AppPalette.PaperInk) to Accent.Signature,
        Look(LookMode.Light, light = AppPalette.Ivory) to Accent.Signature, Look(LookMode.Light, light = AppPalette.Sepia) to Accent.Peach,
        Look(LookMode.Light, light = AppPalette.Cloud) to Accent.Sky, Look(LookMode.Light, light = AppPalette.Blossom) to Accent.Blush,
    )

    @Test @Config(qualifiers = "w360dp-h1040dp-xhdpi") fun homeInTwelvePalettes() {
        var i by mutableStateOf(0)
        compose.setContent {
            val (look, accent) = sheet[i]
            DipashTheme(accent = accent, look = look) { HomeContent(home, PaddingValues(bottom = 24.dp), {}, {}, {}) }
        }
        sheet.indices.forEach { n ->
            i = n
            repeat(8) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            val (look, _) = sheet[n]
            val name = (if (look.mode == LookMode.Light) look.light else look.dark).name + if (look.mode == LookMode.Black) "Black" else ""
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/themes/home_%02d_%s.png".format(n, name))
        }
    }

    @Test @Config(qualifiers = "w411dp-h1500dp-xxhdpi") fun appearanceScreen() {
        appearance(AppSettings(look = Look(LookMode.Dark, AppPalette.Atelier), accent = Accent.Signature))
        settle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/themes/appearance_dark.png")
        compose.onNodeWithTag("palette:light:Sepia").performScrollTo().performClick(); settle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/themes/appearance_light.png")
    }
}
