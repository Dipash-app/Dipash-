package com.dipash.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.PersonCredit
import com.dipash.app.core.data.metadata.PersonDetails
import com.dipash.app.core.data.metadata.PersonResult
import com.dipash.app.core.data.passport.CollectedStamp
import com.dipash.app.core.data.passport.PassportSummary
import com.dipash.app.core.data.passport.Stamp
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.discover.BrowseState
import com.dipash.app.feature.discover.CatalogChoice
import com.dipash.app.feature.discover.DiscoverState
import com.dipash.app.feature.library.LibraryState
import com.dipash.app.feature.passport.PassportContent
import com.dipash.app.feature.passport.PassportState
import com.dipash.app.feature.person.PersonState
import com.dipash.app.feature.settings.SettingsContent
import com.dipash.app.feature.tv.TvLibrary
import com.dipash.app.feature.tv.TvPage
import com.dipash.app.feature.tv.TvPerson
import com.dipash.app.feature.tv.TvSearch
import com.dipash.app.feature.tv.TvWatch
import com.dipash.app.feature.tv.tvPageFor
import com.dipash.app.feature.watch.WatchState
import com.dipash.app.navigation.TV_RAIL_WIDTH
import com.dipash.app.navigation.Tab
import com.dipash.app.navigation.TvRail
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Cinema Journal on TV, stage 3: Search, Library, Watch, the passport, a person's page and Settings at 1920 × 1080,
 * driven with the remote. Off, each screen is the classic TV one.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvJournalMoreTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    // ---------- data (made up for tests; pictures drawn on the spot) ----------

    private val names = listOf("The Long Night", "Northern Lights", "Paper Moons", "Glass City", "The Quiet Year", "Salt & Silver", "Echoes", "A Field in Winter", "Harbour Lights", "The Cartographer")
    private fun film(i: Int, type: TitleType = TitleType.Movie) = Title(
        "tt000000$i", type, names[i % names.size], FakeArt.poster(names[i % names.size], i), FakeArt.backdrop(i), year = "${2008 + i}", rating = 7.4,
        genres = listOf("Drama", "Mystery"), overview = "A lighthouse keeper's daughter finds letters hidden in the walls. With them comes a version of her father she never knew.",
    )
    private val genres = listOf("Action", "Comedy", "Crime", "Drama", "Mystery", "Sci-Fi")
    private val results = DiscoverState(
        query = "harbour",
        movieResults = (0..5).map { film(it) },
        seriesResults = (6..8).map { film(it, TitleType.Series).copy(id = "tt100000$it") },
        people = listOf(PersonResult(7, "Asha Rao", FakeArt.face(0), "Acting", "Glass City"), PersonResult(8, "Vikram Sen", FakeArt.face(1), "Directing", null)),
    )

    private val opened = mutableListOf<String>()
    private val persons = mutableListOf<Int>()
    private val catalogs = mutableListOf<CatalogChoice>()
    private var passports = 0

    private var tab by mutableStateOf(Tab.Discover)

    /** A TV screen in the theme, with the side menu beside it when [rail] (as DipashNav lays it out). */
    private fun tv(journal: Boolean, palette: JournalPalette = JournalPalette.Ink, rail: Boolean = false, content: @Composable () -> Unit) = compose.setContent {
        DipashTheme(ThemeMode.Obsidian, Accent.Signature, tv = true, journal = journal, journalPalette = palette) {
            CompositionLocalProvider(LocalTv provides true) {
                if (!rail) content() else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    val requesters = remember { Tab.entries.associateWith { androidx.compose.ui.focus.FocusRequester() } }
                    Box(Modifier.padding(start = TV_RAIL_WIDTH)) { content() }
                    TvRail(tab.route, { tab = it }, requesters, {})
                }
            }
        }
    }

    private var search by mutableStateOf(DiscoverState())
    private fun searchScreen(journal: Boolean, palette: JournalPalette = JournalPalette.Ink, rail: Boolean = false) = tv(journal, palette, rail) {
        TvSearch(
            search, BrowseState(items = (0 until 14).map { film(it % 10, if (it % 3 == 0) TitleType.Series else TitleType.Movie).copy(id = "tt20$it") }), genres,
            onQuery = { search = search.copy(query = it) }, onType = { search = search.copy(type = it) }, onGenre = { search = search.copy(genre = it) },
            onLoadMore = {}, onOpen = { opened += it.name }, onPerson = { persons += it },
            onCatalog = { catalogs += it; search = search.copy(catalog = it) },
        )
    }

    private var library by mutableStateOf(LibraryState(watchlist = (0 until 8).map { film(it) }, favourites = (8 until 10).map { film(it) }))
    private fun libraryScreen(journal: Boolean, palette: JournalPalette = JournalPalette.Ink, rail: Boolean = false) = tv(journal, palette, rail) {
        TvLibrary(
            library, onShelf = { library = library.copy(shelf = it) }, onFilter = { library = library.copy(filter = it) },
            onOpen = { opened += it.name }, onDiscover = {}, onPassport = { passports++ }, downloads = {},
        )
    }

    private fun entry(i: Int, minutesIn: Long, finished: Boolean = false) = PlaybackEntry(
        key = "tt70$i", uri = "https://example.invalid/$i.mkv", title = names[i], origin = "Add-on",
        positionMs = minutesIn * 60_000, durationMs = 100 * 60_000, finished = finished, updatedAt = 1_000L - i,
    )
    private fun watchScreen(journal: Boolean) = tv(journal) {
        TvWatch(WatchState(continueWatching = listOf(entry(0, 30), entry(1, 70)), recent = listOf(entry(3, 100, true), entry(4, 0))), onPlay = {}, onRemove = {}, onDiscover = {})
    }

    private val passport = PassportState(
        loading = false,
        summary = PassportSummary(
            films = 42, series = 7,
            countries = listOf("gb" to 12, "fr" to 8, "jp" to 6, "kr" to 4, "is" to 2),
            languages = listOf("en" to 20, "fr" to 8, "ja" to 6),
            decades = listOf(1960 to 2, 1970 to 3, 1990 to 8, 2000 to 12, 2010 to 15, 2020 to 9),
            stamps = listOf(
                Stamp("films10", "Ten films", "You've watched ten films", 42, 10),
                Stamp("countries5", "Five countries", "Films from five countries", 5, 5),
                Stamp("langs5", "Five languages", "Films in five languages", 3, 5),
                Stamp("decades6", "Six decades", "A film from six decades", 6, 6),
                Stamp("films100", "A hundred films", "You've watched a hundred films", 42, 100),
            ),
        ),
        collected = listOf(
            CollectedStamp("country:gb", "GB", "First from the United Kingdom", "The Quiet Year", 1_700_000_000_000, CollectedStamp.Kind.Country),
            CollectedStamp("country:jp", "JP", "First from Japan", "Paper Moons", 1_705_000_000_000, CollectedStamp.Kind.Country),
            CollectedStamp("decade:1970", "’70s", "First from the 1970s", "Glass City", 1_710_000_000_000, CollectedStamp.Kind.Decade),
            CollectedStamp("lang:fr", "FR", "First in French", "Echoes", 1_712_000_000_000, CollectedStamp.Kind.Language),
            CollectedStamp("director:9", "5", "Five by Mara Quinn", "Salt & Silver", 1_715_000_000_000, CollectedStamp.Kind.Director),
        ),
    )
    private fun passportScreen(journal: Boolean, palette: JournalPalette = JournalPalette.Ink, rail: Boolean = false) = tv(journal, palette, rail) {
        TvPage(tvPageFor("passport")!!) { PassportContent(passport, PaddingValues()) {} }
    }

    private val bio = "Mara Quinn is a Scottish film director and screenwriter, known for slow, island-set dramas about families and the things they leave unsaid. " +
        "She began in documentary, filming the last working lighthouse keepers of Orkney for the BBC, before moving to fiction with Glass City in 2011. " +
        "Her films are shot on location with small crews and mostly local casts, and she writes each script over several winters. " +
        "The Quiet Year, her fourth feature, premiered at Venice and won the Sutherland Trophy. She lives in Stromness, where she runs a film club in the town hall."
    private val person = PersonDetails(
        9, "Mara Quinn", FakeArt.face(5), "Directing", bio, "1974-03-02", "Kirkwall, Orkney, Scotland", (0..5).map { film(it) },
        filmography = (0..5).map { PersonCredit(film(it), "Director", "Directing", "${2008 + it}", 10.0 - it) },
        knownFor = (0..4).map { film(it) },
    )
    private fun personScreen(journal: Boolean, palette: JournalPalette = JournalPalette.Ink) = tv(journal, palette) {
        TvPerson(PersonState(loading = false, person = person), onRetry = {}, onOpen = { opened += it.name })
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun tagsOf(n: SemanticsNode): List<String> {
        val out = ArrayList<String>()
        var node: SemanticsNode? = n
        while (node != null) {
            if (SemanticsProperties.TestTag in node.config) out += node.config[SemanticsProperties.TestTag]
            node = node.parent
        }
        return out
    }
    private fun focusedTag(): String = runCatching { tagsOf(compose.onNode(isFocused()).fetchSemanticsNode()).firstOrNull() }.getOrNull() ?: "none"

    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    // ---------- Search ----------

    @Test fun searchOffIsTheClassicOne() {
        search = results
        searchScreen(journal = false)
        settle()
        compose.onNodeWithTag("tvSearchBox").assertIsFocused()
        listOf("tvJournalDiscover", "tvJournalPeople", "tvJournalResult:films:0", "tvJournalMoods").forEach { compose.onNodeWithTag(it).assertDoesNotExist() }
        compose.onNodeWithText("Find your next obsession.").assertDoesNotExist()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:films:tt0000000").assertIsFocused()
    }

    @Test fun searchOnHasTheDiscoverHeadingAndTheMoodsAsNumberedLines() {
        search = DiscoverState()
        searchScreen(journal = true)
        settle()
        compose.onNodeWithText("DISCOVER").assertExists()
        compose.onNodeWithText("Find your next obsession.").assertExists()
        compose.onNodeWithTag("tvSearchBox").assertIsFocused()
        compose.onNodeWithTag("tvJournalMoods").assertExists()
        compose.onNodeWithText("TONIGHT I WANT").assertExists()
        listOf("01", "02", "03", "04", "05", "06").forEach { compose.onNodeWithText(it).assertExists() }
        // Down from the box: the filters, the genres, then the moods, then the posters.
        var n = 0
        while (!focusedTag().startsWith("tvJournalMood:") && n < 6) { press(Key.DirectionDown); settle(); n++ }
        assertTrue(focusedTag(), focusedTag().startsWith("tvJournalMood:"))
        press(Key.DirectionCenter)
        assertEquals("mood", catalogs.last().kind)
        settle()
        compose.onNodeWithText("SHOWING").assertExists()
        // OK again on the one showing goes back to Popular.
        press(Key.DirectionCenter)
        assertEquals(CatalogChoice.Popular, catalogs.last())
        n = 0
        while (!focusedTag().startsWith("tvBrowse:") && n < 6) { press(Key.DirectionDown); settle(); n++ }
        assertTrue(focusedTag(), focusedTag().startsWith("tvBrowse:"))
        // The keyboard still opens from the box.
        compose.onNodeWithTag("tvSearch").assertExists()
    }

    @Test fun searchOnResultsAreAnEditorialListAndOpen() {
        search = results
        searchScreen(journal = true)
        settle()
        compose.onNodeWithTag("tvJournalPeople").assertExists()
        compose.onNodeWithTag("tvJournalResults:films").assertExists()
        compose.onNodeWithText("6 matches").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvSearchPerson:Asha Rao").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvJournalResult:films:0").assertIsFocused()
        compose.onNodeWithText("2008 · DRAMA · MYSTERY", useUnmergedTree = true).assertExists()
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvJournalResult:films:1").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("Northern Lights"), opened)
        var n = 0
        while (focusedTag() != "tvJournalResult:series:0" && n < 8) { press(Key.DirectionDown); settle(); n++ }
        compose.onNodeWithTag("tvJournalResult:series:0").assertIsFocused()
        compose.onNodeWithText("2014 · DRAMA · MYSTERY · SERIES", useUnmergedTree = true).assertExists()
        press(Key.DirectionCenter)
        assertEquals("Echoes", opened.last())
        // Back up to the people, then the box; OK there opens the typing field as before.
        n = 0
        while (focusedTag() != "tvSearchBox" && n < 10) { press(Key.DirectionUp); settle(); n++ }
        compose.onNodeWithTag("tvSearchBox").assertIsFocused()
        press(Key.DirectionCenter)
        settle()
        compose.onNodeWithTag("tvSearchField").assertIsFocused()
    }

    @Test fun browseListHasTheJournalHeadingOnlyWhenOn() {
        var journal by mutableStateOf(false)
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, tv = true, journal = journal) {
                CompositionLocalProvider(LocalTv provides true) {
                    com.dipash.app.feature.tv.TvBrowse("Something thrilling", BrowseState(items = (0 until 8).map { film(it) }), { opened += it.name }, {}, {})
                }
            }
        }
        settle()
        compose.onNodeWithTag("tvJournalBrowseHeading").assertDoesNotExist()
        compose.onNodeWithText("Something thrilling").assertExists()
        compose.onNodeWithTag("tvBrowseItem:0").assertIsFocused()
        journal = true
        settle()
        compose.onNodeWithTag("tvJournalBrowseHeading").assertExists()
        compose.onNodeWithText("DISCOVER").assertExists()
    }

    // ---------- Library, Watch and the passport entry ----------

    @Test fun libraryOffIsTheClassicOne() {
        libraryScreen(journal = false)
        settle()
        compose.onNodeWithTag("tvShelf:Watchlist").assertIsFocused()
        compose.onNodeWithTag("tvJournalPaneHeading").assertDoesNotExist()
        compose.onNodeWithText("WATCHLIST").assertDoesNotExist()
        compose.onNodeWithText("PASSPORT").assertDoesNotExist()
    }

    @Test fun libraryOnHasJournalHeadingsAndOpensThePassport() {
        libraryScreen(journal = true)
        settle()
        compose.onNodeWithTag("tvShelf:Watchlist").assertIsFocused()
        compose.onNodeWithText("THE COLLECTION").assertExists()
        compose.onNodeWithText("WATCHLIST").assertExists()
        compose.onNodeWithText("PASSPORT").assertExists()
        var n = 0
        while (focusedTag() != "tvShelf:Passport" && n < 6) { press(Key.DirectionDown); settle(); n++ }
        compose.onNodeWithTag("tvShelf:Passport").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, passports)
    }

    @Test fun watchOffIsTheClassicOne() {
        watchScreen(journal = false)
        settle()
        compose.onNodeWithText("Recently Played").assertExists()
        compose.onNodeWithText("Finished, or stopped in the first 30 seconds").assertDoesNotExist()
        compose.onNodeWithTag("tvJournalPaneHeading").assertDoesNotExist()
    }

    @Test fun watchOnHasJournalHeadingsAndSaysWhatRecentlyPlayedHolds() {
        watchScreen(journal = true)
        settle()
        compose.onNodeWithTag("tvJournalPaneHeading").assertExists()
        compose.onNodeWithText("CONTINUE WATCHING").assertExists()
        compose.onNodeWithText("RECENTLY PLAYED").assertExists()
        compose.onNodeWithText("Finished, or stopped in the first 30 seconds").assertExists()
        compose.onNodeWithTag("tvTile:file").assertIsFocused()
    }

    // ---------- the passport on TV ----------

    /** Down through the passport with the remote: every section, each stamp row and each collected stamp row. */
    private fun walkPassport(): List<String> {
        val seen = mutableListOf(focusedTag())
        repeat(24) { press(Key.DirectionDown); settle(); seen += focusedTag() }
        return seen
    }

    /** Each row of stamps, each row of collected stamps, the countries, languages and decades took the remote. */
    private fun everySectionIn(seen: List<String>) {
        fun row(prefix: String, r: Int) = (r * 3 until r * 3 + 3).any { "$prefix$it" in seen }
        listOf("tvPassportStats", "tvPassportCountry:0", "tvPassportLanguage:0", "tvPassportDecades").forEach { assertTrue("$it in $seen", it in seen) }
        listOf(0, 1).forEach { r -> assertTrue("stamp row $r in $seen", row("tvPassportStamp:", r)) }
        listOf(0, 1).forEach { r -> assertTrue("collected row $r in $seen", row("tvPassportInk:", r)) }
    }

    @Test fun passportOnTvIsReadWithTheRemote() {
        passportScreen(journal = false)
        settle()
        compose.onNodeWithTag("tvPassport").assertExists()
        compose.onNodeWithTag("tvPassportStats").assertIsFocused()
        compose.onNodeWithText("MILESTONES").assertDoesNotExist()
        val seen = walkPassport()
        everySectionIn(seen)
        listOf("tvPassportCountry:0", "tvPassportCountry:4", "tvPassportLanguage:0", "tvPassportLanguage:2").forEach { assertTrue("$it in $seen", it in seen) }
        // Across a row of stamps with Left and Right: every stamp of a row is reached.
        var n = 0
        while (focusedTag() !in listOf("tvPassportInk:0", "tvPassportInk:1", "tvPassportInk:2") && n < 40) { press(Key.DirectionUp); settle(); n++ }
        press(Key.DirectionLeft, 2)
        compose.onNodeWithTag("tvPassportInk:0").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvPassportInk:1").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvPassportInk:2").assertIsFocused()
        compose.onNodeWithText("First from Japan", useUnmergedTree = true).assertExists()
        n = 0
        while (!focusedTag().startsWith("tvPassportStamp:") && n < 10) { press(Key.DirectionUp); settle(); n++ }
        press(Key.DirectionLeft, 2)
        assertTrue(focusedTag(), focusedTag() == "tvPassportStamp:0" || focusedTag() == "tvPassportStamp:3")
    }

    @Test fun passportOnTvWithTheJournalHasItsHeadings() {
        passportScreen(journal = true)
        settle()
        compose.onNodeWithTag("tvPassportStats").assertIsFocused()
        compose.onNodeWithText("MILESTONES").assertExists()
        compose.onNodeWithText("FILMS").assertExists()
        val seen = walkPassport()
        everySectionIn(seen)
        compose.onNodeWithTag("tvPassport").performScrollToKey("collectedHead")
        compose.onNodeWithText("YOUR TRAVELS").assertExists()
        compose.onNodeWithTag("passportCollected").assertExists()
    }

    @Test fun thePhonePassportIsUnchanged() {
        compose.setContent { DipashTheme { PassportContent(passport, PaddingValues()) {} } }
        settle()
        compose.onNodeWithTag("tvPassport").assertDoesNotExist()
        compose.onNodeWithText("Cinema passport").assertExists()
        compose.onNodeWithText("Stamps").assertExists()
    }

    // ---------- a person's page ----------

    @Test fun personOffIsTheClassicOne() {
        personScreen(journal = false)
        settle()
        compose.onNodeWithTag("tvBio").assertExists()
        compose.onNodeWithTag("tvJournalBio").assertDoesNotExist()
        compose.onNodeWithText("Known for").assertExists()
    }

    @Test fun personOnFullStoryOpensTheWholeBiographyAndBackCloses() {
        personScreen(journal = true)
        settle()
        compose.onNodeWithTag("tvJournalPersonName").assertExists()
        compose.onNodeWithText("DIRECTOR").assertExists()
        compose.onNodeWithText("BIOGRAPHY").assertExists()
        compose.onNodeWithText("KNOWN FOR").assertExists()
        compose.onNodeWithTag("tvBio").assertDoesNotExist()
        compose.onNodeWithTag("tvCard:known:tt0000000").assertIsFocused()
        press(Key.DirectionUp)
        settle()
        compose.onNodeWithTag("tvJournalBioFull").assertIsFocused()
        press(Key.DirectionCenter)
        settle()
        compose.onNodeWithTag("tvFrameReader").assertIsFocused()
        compose.onNode(
            androidx.compose.ui.test.hasText("runs a film club in the town hall", substring = true) and
                androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("tvFrameReader")),
            useUnmergedTree = true,
        ).assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvFrameReader").assertIsFocused()
        back()
        compose.onNodeWithTag("tvFrameReader").assertDoesNotExist()
        compose.onNodeWithTag("tvJournalBioFull").assertIsFocused()
        press(Key.DirectionDown)
        settle()
        press(Key.DirectionCenter)
        assertEquals(listOf("The Long Night"), opened)
    }

    // ---------- Settings ----------

    private fun settingsScreen(journal: Boolean) = tv(journal) {
        SettingsContent(AppSettings(journal = journal), "Cinemeta", "2.13.11", PaddingValues(), {}, {}, {}, openSections = emptySet(), tvPane = true)
    }

    @Test fun settingsOffIsTheClassicOne() {
        settingsScreen(journal = false)
        settle()
        compose.onNodeWithTag("tvSettings:Appearance").assertIsFocused()
        compose.onNodeWithText("PREFERENCES").assertDoesNotExist()
        compose.onNodeWithTag("tvJournalSettingsHeading").assertDoesNotExist()
    }

    @Test fun settingsOnHasJournalHeadings() {
        settingsScreen(journal = true)
        settle()
        compose.onNodeWithTag("tvSettings:Appearance").assertIsFocused()
        compose.onNodeWithText("PREFERENCES").assertExists()
        compose.onNodeWithTag("tvJournalSettingsHeading").assertExists()
        compose.onNodeWithText("Cinema Journal design").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvSettings:Streaming").assertIsFocused()
    }

    // ---------- pictures ----------

    private fun searchShots(palette: JournalPalette, name: String) {
        search = DiscoverState()
        searchScreen(journal = true, palette = palette, rail = true)
        settle()
        shot("journal_search_${name}_top")
        var n = 0
        while (!focusedTag().startsWith("tvJournalMood:") && n < 6) { press(Key.DirectionDown); settle(); n++ }
        shot("journal_search_${name}_moods")
        n = 0
        while (focusedTag() != "tvSearchBox" && n < 8) { press(Key.DirectionUp); settle(); n++ }
        compose.runOnUiThread { search = results }
        settle()
        press(Key.DirectionDown); settle(); press(Key.DirectionDown); settle()
        shot("journal_search_${name}_results")
    }

    private fun libraryShots(palette: JournalPalette, name: String) {
        tab = Tab.Library
        libraryScreen(journal = true, palette = palette, rail = true)
        settle()
        shot("journal_library_${name}")
    }

    private fun passportShots(palette: JournalPalette, name: String) {
        tab = Tab.Library
        passportScreen(journal = true, palette = palette, rail = true)
        settle()
        shot("journal_passport_${name}_top")
        var n = 0
        while (!focusedTag().startsWith("tvPassportInk:") && n < 12) { press(Key.DirectionDown); settle(); n++ }
        shot("journal_passport_${name}_collected")
    }

    private fun personShots(palette: JournalPalette, name: String) {
        personScreen(journal = true, palette = palette)
        settle()
        press(Key.DirectionUp); settle()
        shot("journal_person_${name}_top")
        press(Key.DirectionCenter); settle()
        shot("journal_person_${name}_reader")
    }

    @Test fun picturesSearchInk() = searchShots(JournalPalette.Ink, "ink")
    @Test fun picturesSearchPaper() = searchShots(JournalPalette.Paper, "paper")
    @Test fun picturesLibraryInk() = libraryShots(JournalPalette.Ink, "ink")
    @Test fun picturesLibraryPaper() = libraryShots(JournalPalette.Paper, "paper")
    @Test fun picturesPassportInk() = passportShots(JournalPalette.Ink, "ink")
    @Test fun picturesPassportPaper() = passportShots(JournalPalette.Paper, "paper")
    @Test fun picturesPersonInk() = personShots(JournalPalette.Ink, "ink")
    @Test fun picturesPersonPaper() = personShots(JournalPalette.Paper, "paper")
}
