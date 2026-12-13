package com.dipash.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.PersonCredit
import com.dipash.app.core.data.metadata.PersonDetails
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.discover.BrowseState
import com.dipash.app.feature.discover.CatalogChoice
import com.dipash.app.feature.discover.DiscoverState
import com.dipash.app.feature.person.PersonState
import com.dipash.app.feature.tv.TvPerson
import com.dipash.app.feature.tv.TvSearch
import com.dipash.app.feature.tv.TvWatch
import com.dipash.app.feature.watch.WatchState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The TV app, stage 4: the Watch tab, a person's page and Search's catalogues, at 1920 × 1080, driven with the remote. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvStage4Test {
    @get:Rule val compose = createComposeRule()

    /** See TvStage3Test: the native graphics library must look up its buffer classes on the test thread first. */
    @org.junit.Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private val names = listOf("Paper Moon", "Salt Road", "Glass Harbour", "Blue Hour", "The Quiet Year", "Night Train", "Monsoon", "Far Shore", "Lantern", "Cold Water", "Two Shores", "Fog Bell")
    private fun film(i: Int, type: TitleType = TitleType.Movie) =
        Title("tt50$i", type, names[i % names.size], poster = FakeArt.poster(names[i % names.size], i), background = FakeArt.backdrop(i), year = "${2008 + i % 16}", rating = 7.1)

    private fun tv(content: @Composable () -> Unit) = compose.setContent {
        DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) { content() } }
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    /** Keys while the picker is open go to its focused line (the page behind keeps its own focus). */
    private fun pressInPicker(key: Key) {
        compose.onNode(isFocused() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("tvPicker"))).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    /** With a dialog open there are two windows; this takes both, as the TV shows them. */
    private fun screenShot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    // ---------- Watch ----------

    private fun entry(i: Int, minutesIn: Long, episode: Pair<Int, Int>? = null) = PlaybackEntry(
        key = "tt70$i" + (episode?.let { ":${it.first}:${it.second}" } ?: ""), uri = "https://example.invalid/$i.mkv",
        title = names[i] + (episode?.let { " · S${it.first} E${it.second} · Chapter ${it.second}" } ?: ""), origin = "Add-on",
        positionMs = minutesIn * 60_000, durationMs = 100 * 60_000, finished = false, updatedAt = 1_000L - i,
    )
    private var watch by mutableStateOf(WatchState(
        continueWatching = listOf(entry(0, 30), entry(1, 70, 2 to 4), entry(2, 12)),
        recent = listOf(entry(3, 100).copy(finished = true), entry(4, 5)),
    ))
    private val played = mutableListOf<String>()
    private val removed = mutableListOf<String>()

    private fun watchScreen() = tv {
        TvWatch(
            watch, onPlay = { played += it.key }, onRemove = { k -> removed += k; watch = watch.copy(continueWatching = watch.continueWatching.filter { it.key != k }) },
            onDiscover = {}, sources = listOf(Triple("smb", "Home share", null), Triple("jellyfin", "Jellyfin", "Signed in")), playlistCount = 2,
            artwork = { e -> FakeArt.backdrop(e.key.removePrefix("tt70").substringBefore(':').toInt() + 3) },
        )
    }

    @Test fun watchStartsOnTheTilesAndDownResumes() {
        watchScreen()
        settle()
        compose.onNodeWithTag("tvTile:file").assertIsFocused()
        press(Key.DirectionRight, 4)
        compose.onNodeWithTag("tvTile:playlists").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:continue:tt700").assertIsFocused()
        shot("watch")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("tt701:2:4"), played)
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:recent:tt703").assertIsFocused()
    }

    @Test fun menuOnACardOffersToRemoveIt() {
        watchScreen()
        settle()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:continue:tt700").assertIsFocused()
        press(Key.Menu)
        compose.onNodeWithText("Remove it from Continue Watching and Recently Played? Where you stopped is forgotten.").assertExists()
        compose.onNodeWithTag("tvRemoveConfirm").performClick()
        assertEquals(listOf("tt700"), removed)
    }

    // ---------- Person ----------

    private val person = PersonDetails(
        id = 7, name = "Asha Rao", photo = FakeArt.face(0), department = "Acting",
        biography = "Asha Rao is an Indian actor and director, known for quiet, precise performances in coastal dramas. She began on stage in Kochi, " +
            "moved to film in her twenties, and has since worked across Malayalam, Hindi and English cinema. Her first film as director, Salt Road, " +
            "followed three generations of a fishing family and was shown at festivals around the world. She lives between Kochi and Mumbai.",
        birthday = "1984-03-11", placeOfBirth = "Kochi, Kerala, India", credits = emptyList(),
        filmography = (0 until 9).map { PersonCredit(film(it), listOf("Elena", "Maya", "Priya", "The Keeper", "Inspector Ali", "Jonah", "Old Woman", "Doctor", "Herself")[it], "Acting", "${2023 - it}", 10.0 - it) } +
            listOf(PersonCredit(film(1), null, "Directing", "2019", 5.0), PersonCredit(film(10), null, "Directing", "2024", 4.0)),
        knownFor = (0 until 6).map { film(it) },
    )
    private val opened = mutableListOf<String>()

    @Test fun personStartsOnKnownForAndShowsEachJobAsARow() {
        tv { TvPerson(PersonState(loading = false, person = person), onRetry = {}, onOpen = { opened += it.name }) }
        settle()
        compose.onNodeWithTag("tvCard:known:tt500").assertIsFocused()
        compose.onNodeWithText("Asha Rao").assertExists()
        shot("person")
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:credit:Acting:tt500").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:credit:Directing:tt501").assertIsFocused()
        compose.onNodeWithText("Director · 2").assertExists()
        shot("person_directing")
        press(Key.DirectionCenter)
        assertEquals(listOf("Salt Road"), opened)
        press(Key.DirectionUp, 3)
        compose.onNodeWithTag("tvBio").assertIsFocused()
    }

    // ---------- Search catalogues ----------

    private var search by mutableStateOf(DiscoverState())

    @Test fun catalogOpensAListAndPickingOneChangesTheGrid() {
        tv {
            TvSearch(
                search, BrowseState(items = (0 until 14).map { film(it) }), listOf("Action", "Comedy", "Drama"),
                onQuery = {}, onType = {}, onGenre = {}, onLoadMore = {}, onOpen = {}, onPerson = {},
                onCatalog = { search = search.copy(catalog = it, year = null) }, onYear = { search = search.copy(year = it) },
            )
        }
        settle()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCatalog").assertIsFocused() // the chip under the middle of the box
        press(Key.DirectionCenter)
        settle()
        compose.onNodeWithTag("tvPick:Popular").assertIsFocused()
        screenShot("search_catalog")
        pressInPicker(Key.DirectionDown)
        compose.onNodeWithTag("tvPick:Top Rated").assertIsFocused()
        pressInPicker(Key.DirectionCenter)
        settle()
        assertEquals(CatalogChoice.TopRated, search.catalog)
        compose.onNodeWithTag("tvCatalog").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        settle()
        compose.onNodeWithTag("tvPick:Any year").assertIsFocused()
        pressInPicker(Key.DirectionDown)
        pressInPicker(Key.DirectionCenter)
        settle()
        assertEquals(true, search.year != null)
    }
}
