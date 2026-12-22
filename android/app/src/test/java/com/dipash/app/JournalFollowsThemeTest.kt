package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.settings.SettingsRepository.LookPick
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.AppPalette
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.Look
import com.dipash.app.core.design.LookMode
import com.dipash.app.core.design.MorePalettes
import com.dipash.app.core.design.ThemeDice
import com.dipash.app.core.design.journalPaletteFor
import com.dipash.app.feature.settings.SettingsContent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Owner, 2.13.12: "themes doesnt change anything". With the Journal on in Ink, Paper or Noir, a theme, accent, mode
 * or dice roll was saved but never shown. Now the user's own choice also switches the Journal to "Your theme", in
 * the same write; the dice's Undo brings the Journal colours back; restoring a backup leaves them alone.
 */
@RunWith(AndroidJUnit4::class)
class JournalFollowsThemeTest {
    @get:Rule val compose = createComposeRule()

    @Before fun clean() { ThemeDice.forget() }

    // ---------- The stored settings ----------

    @Test fun aChoiceSwitchesTheJournalToYourThemeAndARestoreDoesNot() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ctx)
        suspend fun palette() = settings.settings.first().journalPalette
        suspend fun ink() { settings.setJournalPalette(JournalPalette.Ink); assertEquals(JournalPalette.Ink, palette()) }

        // Journal off: a choice leaves the Journal's colours as they were.
        settings.setJournal(false); ink()
        settings.setLook(Look(LookMode.Dark, AppPalette.Plum), null, LookPick.Chosen)
        assertEquals(JournalPalette.Ink, palette())

        settings.setJournal(true)
        ink(); settings.setLook(Look(LookMode.Dark, AppPalette.Plum), null, LookPick.Chosen)
        settings.settings.first().let { assertEquals(JournalPalette.Yours, it.journalPalette); assertEquals(AppPalette.Plum, it.look.dark) }
        ink(); settings.setAccent(Accent.Emerald, LookPick.Chosen)
        settings.settings.first().let { assertEquals(JournalPalette.Yours, it.journalPalette); assertEquals(Accent.Emerald, it.accent) }
        ink(); settings.setThemeMode(ThemeMode.Lumiere, LookPick.Chosen)
        assertEquals(JournalPalette.Yours, palette())

        // The dice's Undo: back to the look and the Journal colours from before the roll.
        settings.setLook(Look(LookMode.Light, AppPalette.Obsidian, AppPalette.Sepia), Accent.Rose, LookPick.Restore(JournalPalette.Noir))
        settings.settings.first().let { assertEquals(JournalPalette.Noir, it.journalPalette); assertEquals(Accent.Rose, it.accent) }

        // Tapping Ink afterwards returns to it, keeping the theme that was picked.
        settings.setLook(Look(LookMode.Dark, AppPalette.Plum), Accent.Emerald, LookPick.Chosen)
        ink()
        assertEquals(AppPalette.Plum, settings.settings.first().look.dark)

        // A backup restore (and the plain setters it uses) keeps Ink.
        val text = Backup(LibraryRepository(db.library()), PlaybackRepository(db.playback()), settings, null, null).export(includeAddresses = false)
        settings.setLook(Look(), Accent.Signature)
        assertEquals(JournalPalette.Ink, palette())
        Backup(LibraryRepository(db.library()), PlaybackRepository(db.playback()), settings, null, null).restore(text)
        settings.settings.first().let { assertEquals(JournalPalette.Ink, it.journalPalette); assertEquals(AppPalette.Plum, it.look.dark); assertEquals(Accent.Emerald, it.accent) }
        db.close()
    }

    // ---------- Settings → Appearance, with the Journal on in Ink ----------

    private var background = Color.Unspecified
    private var primary = Color.Unspecified
    private val inkBackground = journalPaletteFor(JournalPalette.Ink)!!.background

    /** The Settings screen in the Journal, with what the view model does on each choice (see SettingsViewModel). */
    private fun appearance(): () -> AppSettings {
        var settings by mutableStateOf(AppSettings(journal = true, journalPalette = JournalPalette.Ink))
        compose.setContent {
            DipashTheme(settings.themeMode, settings.accent, journal = settings.journal, journalPalette = settings.journalPalette, look = settings.look) {
                background = MaterialTheme.colorScheme.background; primary = MaterialTheme.colorScheme.primary
                SettingsContent(settings, "Cinemeta", "3.0.0", PaddingValues(), {}, {}, {}, openSections = setOf("Appearance"),
                    onJournalPalette = { settings = settings.copy(journalPalette = it) },
                    onLook = { l, a -> settings = settings.copy(look = l, accent = a ?: settings.accent, themeMode = l.legacy(), journalPalette = if (settings.journal) JournalPalette.Yours else settings.journalPalette) },
                    onRestoreLook = { l, a, j -> settings = settings.copy(look = l, accent = a, themeMode = l.legacy(), journalPalette = j ?: settings.journalPalette) },
                )
            }
        }
        compose.waitForIdle()
        return { settings }
    }

    private fun settle() = repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
    private fun backToInk() { compose.onNodeWithTag("journalPalette:Ink").performScrollTo().performClick(); settle(); assertEquals(inkBackground, background) }
    private val notSelected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, false)

    @Test @Config(qualifiers = "w411dp-h2600dp-xxhdpi") fun underInkEveryThemeChoiceChangesTheColours() {
        val now = appearance()
        settle()
        assertEquals(inkBackground, background)
        // Ink's own colours are showing, so no theme, palette or accent is marked as the one in use.
        compose.onNodeWithTag("mode:Dark").assert(notSelected)
        compose.onNodeWithTag("palette:dark:Obsidian").performScrollTo().assert(notSelected)
        compose.onNodeWithTag("accent:Signature").assert(notSelected)

        compose.onNodeWithTag("palette:dark:Plum").performScrollTo().performClick(); settle()
        assertEquals(JournalPalette.Yours, now().journalPalette)
        assertEquals(MorePalettes.PlumDark.background, background)

        backToInk()
        compose.onNodeWithTag("accent:Emerald").performScrollTo().performClick(); settle()
        assertEquals(Accent.Emerald.dark, primary)

        backToInk()
        compose.onNodeWithTag("mode:Light").performScrollTo().performClick(); settle()
        assertEquals(now().look.palette(false).background, background)
        assertNotEquals(inkBackground, background)

        backToInk()
        compose.onNodeWithTag("themeDice").performScrollTo().performClick(); settle()
        assertEquals(JournalPalette.Yours, now().journalPalette)
        assertNotEquals(inkBackground, background)
        compose.onNodeWithTag("themeDiceUndo").performClick(); settle()
        assertEquals(JournalPalette.Ink, now().journalPalette)
        assertEquals(inkBackground, background)
    }
}
