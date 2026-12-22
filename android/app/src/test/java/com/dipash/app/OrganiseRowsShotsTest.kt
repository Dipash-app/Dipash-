package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonCatalog
import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.design.Accent
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.OrganiseRowsContent
import com.dipash.app.feature.home.rowInfoOf
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Organise Home rows: the buttons do what they say, and previews in light, dark, Journal and TV. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class OrganiseRowsShotsTest {
    @get:Rule val compose = createComposeRule()

    private val cats = listOf(
        AddonCatalog("https://a.example/manifest.json", "Anime Hub", TitleType.Series, "top", "Top Anime", true),
        AddonCatalog("https://b.example/manifest.json", "Docs", TitleType.Movie, "new", "New Documentaries", true),
    )

    private fun rows(tv: Boolean) = HomeLayout.builtIn(tv) + cats.map { rowInfoOf(it) }

    private fun sample(tv: Boolean): HomeLayout {
        val all = rows(tv)
        return HomeLayout().move(all, HomeLayout.addonId(cats[0].key), -9).rename(all, HomeLayout.WATCHLIST, "My list")
            .hide(all, HomeLayout.NEW, true)
    }

    private fun shot(name: String, dark: Boolean = true, journal: Boolean = false, tv: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DipashTheme(if (dark) ThemeMode.Obsidian else ThemeMode.Lumiere, Accent.Signature, tv = tv, journal = journal) { content() } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun buttonsMoveRenameHideAndReset() {
        var layout by androidx.compose.runtime.mutableStateOf(HomeLayout())
        val all = rows(false)
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature) {
                OrganiseRowsContent(layout, all, { layout = it }, PaddingValues(), onBack = {})
            }
        }
        fun ids() = layout.arrange(all).map { it.id }
        compose.onNodeWithContentDescription("Move Continue Series down").performClick()
        compose.waitForIdle()
        assertTrue(ids().indexOf(HomeLayout.UP_NEXT) > ids().indexOf(HomeLayout.PICK))
        compose.onNodeWithContentDescription("Rename All-Time Greats").performScrollTo().performClick()
        compose.mainClock.autoAdvance = false // the text cursor blinks forever
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag("renameField").performScrollTo()
        compose.onNodeWithTag("renameField").performTextReplacement("Greats")
        compose.onNodeWithTag("renameSave").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("Greats", layout.arrange(all).first { it.id == HomeLayout.TOP }.title)
        compose.onNodeWithTag("organiseRows").performScrollToNode(androidx.compose.ui.test.hasTestTag("resetRows")) // below the ready-made rows
        compose.onNodeWithTag("resetRows").performClick()
        compose.waitForIdle()
        assertTrue(layout.isDefault)
        // The "Because you watched" rows are named after each film: no Rename button for them.
        compose.onNodeWithContentDescription("Rename Because you watched…").assertDoesNotExist()
    }

    @Test fun dark() = shot("organise_rows_dark") { OrganiseRowsContent(sample(false), rows(false), {}, PaddingValues(bottom = 80.dp), onBack = {}) }
    @Test fun light() = shot("organise_rows_light", dark = false) { OrganiseRowsContent(sample(false), rows(false), {}, PaddingValues(bottom = 80.dp), onBack = {}) }
    @Test fun journal() = shot("organise_rows_journal", journal = true) { OrganiseRowsContent(sample(false), rows(false), {}, PaddingValues(bottom = 80.dp), onBack = {}) }

    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    @Test fun tv() = shot("organise_rows_tv", tv = true) { OrganiseRowsContent(sample(true), rows(true), {}, PaddingValues(), onBack = {}) }
}
