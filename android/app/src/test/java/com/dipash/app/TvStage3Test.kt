package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.PersonResult
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.discover.BrowseState
import com.dipash.app.feature.discover.DiscoverState
import com.dipash.app.feature.library.LibraryState
import com.dipash.app.feature.library.Shelf
import com.dipash.app.feature.settings.SettingsContent
import com.dipash.app.feature.tv.TvLibrary
import com.dipash.app.feature.tv.TvSearch
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The TV app, stage 3: Search, Library and Settings at 1920 × 1080, driven only with the remote. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvStage3Test {
    @get:Rule val compose = createComposeRule()

    /**
     * The native graphics library looks up its Java buffer classes the first time it needs them; done first on one of
     * the image loader's threads, that lookup fails and ends the test process. Touching it here, on the test thread,
     * does it once safely.
     */
    @org.junit.Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private val names = listOf("Paper Moon", "Salt Road", "Glass Harbour", "Blue Hour", "The Quiet Year", "Night Train", "Monsoon", "Far Shore",
        "Lantern", "Cold Water", "Two Shores", "Fog Bell", "Ash", "Home", "The Tide", "Pilot", "Red Dust", "Iron Bay", "Low Sun", "Echo")
    private fun film(i: Int, type: TitleType = TitleType.Movie) =
        Title("tt40$i", type, names[i % names.size], poster = FakeArt.poster(names[i % names.size], i), background = FakeArt.backdrop(i), year = "${2008 + i % 16}", rating = 7.1)
    private val genres = listOf("Action", "Adventure", "Animation", "Comedy", "Crime", "Drama", "Fantasy", "Horror", "Mystery", "Romance", "Sci-Fi", "Thriller")

    private fun tv(content: @Composable () -> Unit) = compose.setContent {
        DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) { content() } }
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    private fun focusedTag(): String = runCatching {
        compose.onNode(isFocused()).fetchSemanticsNode().config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "?" }
    }.getOrElse { "none" }

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    // ---------- Search ----------

    private var search by mutableStateOf(DiscoverState())
    private val opened = mutableListOf<String>()
    private val persons = mutableListOf<Int>()

    private fun searchScreen() = tv {
        TvSearch(
            search, BrowseState(items = (0 until 21).map { film(it, if (it % 3 == 0) TitleType.Series else TitleType.Movie) }), genres,
            onQuery = { search = search.copy(query = it) }, onType = { search = search.copy(type = it) }, onGenre = { search = search.copy(genre = it) },
            onLoadMore = {}, onOpen = { opened += it.name }, onPerson = { persons += it },
        )
    }

    @Test fun searchStartsOnTheBoxAndDownBrowses() {
        searchScreen()
        settle()
        compose.onNodeWithTag("tvSearchBox").assertIsFocused()
        shot("search")
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCatalog").assertIsFocused() // the chip under the middle of the box
        press(Key.DirectionLeft)
        compose.onNodeWithTag("tvType:Series").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(TitleType.Series, search.type)
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvGenre:all").assertIsFocused()
        press(Key.DirectionRight, 6)
        compose.onNodeWithTag("tvGenre:Drama").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals("Drama", search.genre)
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvBrowse:5").assertIsFocused() // the poster under Drama
        press(Key.DirectionLeft, 4)
        compose.onNodeWithTag("tvBrowse:1").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("Salt Road"), opened)
        shot("search_browse")
    }

    @Test fun searchResultsAreRowsOfFilmsSeriesAndPeople() {
        search = DiscoverState(
            query = "harbour",
            movieResults = (0..7).map { film(it) },
            seriesResults = (8..13).map { film(it, TitleType.Series) },
            people = listOf(PersonResult(7, "Asha Rao", FakeArt.face(0), "Acting", "Glass Harbour"), PersonResult(8, "Vikram Sen", FakeArt.face(1), "Directing", null)),
        )
        searchScreen()
        settle()
        compose.onNodeWithText("harbour").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:films:tt400").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:series:tt408").assertIsFocused()
        shot("search_results")
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvSearchPerson:Asha Rao").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf(7), persons)
    }

    @Test fun okOnTheSearchBoxOpensTheTypingField() {
        searchScreen()
        settle()
        press(Key.DirectionCenter)
        settle()
        compose.onNodeWithTag("tvSearchField").assertIsFocused()
    }

    // ---------- Library ----------

    private var library by mutableStateOf(LibraryState(watchlist = (0 until 9).map { film(it, if (it % 2 == 0) TitleType.Movie else TitleType.Series) }, favourites = (10 until 13).map { film(it) }))

    private fun libraryScreen() = tv {
        TvLibrary(
            library, onShelf = { library = library.copy(shelf = it) }, onFilter = { library = library.copy(filter = it) },
            onOpen = { opened += it.name }, onDiscover = {}, onPassport = {}, downloads = {},
        )
    }

    @Test fun libraryShelvesShowAsTheRemoteMovesAndRightGoesIn() {
        libraryScreen()
        settle()
        compose.onNodeWithTag("tvShelf:Watchlist").assertIsFocused()
        shot("library")
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvShelf:Favourites").assertIsFocused()
        assertEquals(Shelf.Favourites, library.shelf)
        compose.onNodeWithTag("tvShelfItem:2").assertExists()
        press(Key.DirectionUp)
        assertEquals(Shelf.Watchlist, library.shelf)
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvShelfFilter:All").assertIsFocused()
        press(Key.DirectionRight, 2)
        press(Key.DirectionCenter)
        assertEquals(TitleType.Series, library.filter)
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvShelfItem:1").assertIsFocused() // the poster under the chip
        press(Key.DirectionCenter)
        assertEquals(listOf("Blue Hour"), opened)
        shot("library_series")
        press(Key.DirectionLeft, 2)
        compose.onNodeWithTag("tvShelf:Watchlist").assertIsFocused() // back to the open shelf
    }

    // ---------- Settings ----------

    @Test fun settingsSectionsShowAsTheRemoteMoves() {
        tv { SettingsContent(AppSettings(), "Cinemeta", "2.12.0", PaddingValues(), {}, {}, {}, openSections = emptySet(), tvPane = true) }
        settle()
        compose.onNodeWithTag("tvSettings:Appearance").assertIsFocused()
        compose.onNodeWithText("Theme").assertExists()
        shot("settings")
        press(Key.DirectionDown, 4)
        compose.onNodeWithTag("tvSettings:Subtitles").assertIsFocused()
        compose.onNodeWithText("Size, font, colour, edge and spacing").assertExists()
        shot("settings_subtitles")
        press(Key.DirectionDown, 2)
        compose.onNodeWithTag("tvSettings:Player").assertIsFocused()
    }

    /**
     * Owner, 2.13.1: "Key This device is missing in the map" every time Settings opened. "This device" joins the
     * sections once the device is known, a moment after the page first shows; the pane's focus map didn't follow.
     */
    @Test fun settingsSurvivesThisDeviceArrivingLater() {
        var hasDevice by androidx.compose.runtime.mutableStateOf(false)
        var selected by androidx.compose.runtime.mutableStateOf("Appearance")
        tv { com.dipash.app.feature.tv.TvSettingsPane(selected, hasDevice) { selected = it } }
        settle()
        compose.onNodeWithTag("tvSettings:Appearance").assertIsFocused()
        hasDevice = true
        settle()
        compose.onNodeWithTag("tvSettings:This device").assertExists()
        // The remote still moves through every section, down to the new one.
        press(Key.DirectionDown, com.dipash.app.feature.tv.TvSettingsSections.size)
        compose.onNodeWithTag("tvSettings:This device").assertIsFocused()
        assertEquals("This device", selected)
    }
}
