package com.dipash.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.metadata.ContentRating
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.data.playback.NextUp
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.details.DetailsState
import com.dipash.app.feature.streams.StreamTarget
import com.dipash.app.feature.streams.StreamsState
import com.dipash.app.feature.tv.TvDetails
import com.dipash.app.feature.tv.TvSources
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The TV app, stage 2: the title page (film and series) and the list of sources, at 1920 × 1080, driven only with
 * the remote. Artwork is drawn on the spot ([FakeArt]) so the pictures show posters and the colour glow.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvTitleTest {
    @get:Rule val compose = createComposeRule()

    /** See TvStage3Test: the native graphics library must look up its buffer classes on the test thread first. */
    @org.junit.Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private val story = "A lighthouse keeper's daughter finds letters hidden in the walls, and follows them across a coast that remembers more than its people do."
    private fun film(i: Int, name: String) = Title("tt30$i", TitleType.Movie, name, poster = FakeArt.poster(name, i), background = FakeArt.backdrop(i), year = "${2010 + i % 14}", rating = 6.8)
    private val people = listOf("Asha Rao", "Vikram Sen", "Meera Iyer", "Tom Hale", "Lena Park", "Omar Diaz", "Kiran Bedi", "Sam Cole", "Nina Roy")
        .mapIndexed { i, n -> Person(100 + i, n, listOf("Elena", "Captain Roy", "Maya", "The Keeper", "Inspector Ali", "Jonah", "Priya", "Old Man", "Doctor")[i], if (i < 7) FakeArt.face(i) else null) }

    private val movie = Title(
        "tt0000101", TitleType.Movie, "The Long Night", poster = FakeArt.poster("The Long Night", 0), background = FakeArt.backdrop(0),
        year = "2023", rating = 7.9, genres = listOf("Drama", "Mystery", "Thriller"), overview = story,
    )
    private val movieState = DetailsState(
        loading = false,
        details = TitleDetails(movie, "2h 14m", people.map { it.name }, listOf("Ritu Kapoor"), listOf("Dev Malhotra"), emptyList(), "yt123"),
        extras = TmdbExtras(
            tmdbId = 1, cast = people, rating = 7.6,
            certification = ContentRating("UA 13+", "IN", listOf("Violence", "Language")),
            recommendations = (1..8).map { film(it, listOf("Paper Moon", "Salt Road", "Glass Harbour", "Blue Hour", "The Quiet Year", "Night Train", "Monsoon", "Far Shore")[it - 1]) },
            similar = (9..14).map { film(it, "Similar $it") },
        ),
    )

    private val show = Title(
        "tt0000202", TitleType.Series, "Harbour Lights", poster = FakeArt.poster("Harbour Lights", 1), background = FakeArt.backdrop(1),
        year = "2021", rating = 8.3, genres = listOf("Crime", "Drama"), overview = story,
    )
    private val episodes = (1..8).map { Episode("tt0000202:1:$it", 1, it, listOf("Pilot", "The Tide", "Lantern", "Cold Water", "Two Shores", "Ash", "Fog Bell", "Home")[it - 1], "Elena returns to the harbour as the first storm of winter arrives.", FakeArt.thumb(it), "2021-0${(it % 9) + 1}-01") } +
        (1..6).map { Episode("tt0000202:2:$it", 2, it, "Chapter $it", "A new keeper arrives.", FakeArt.thumb(it + 10), "2023-01-0$it") }
    private val showState = DetailsState(
        loading = false,
        details = TitleDetails(show, "52 min", people.map { it.name }, listOf("Ritu Kapoor"), emptyList(), episodes, null),
        extras = TmdbExtras(tmdbId = 2, cast = people, rating = 8.1, certification = ContentRating("A", "IN", listOf("Violence"))),
        watched = setOf(1 to 1, 1 to 2),
        nextUp = NextUp.Pick(episodes[2], resume = true),
    )

    private val played = mutableListOf<String>()
    private val sources = mutableListOf<String>()
    private val opened = mutableListOf<String>()
    private val persons = mutableListOf<Int>()
    private val watchedToggles = mutableListOf<String>()

    private fun title(state: DetailsState) = compose.setContent {
        DipashTheme(tv = true) {
            CompositionLocalProvider(LocalTv provides true) {
                TvDetails(
                    state, onRetry = {}, onPlay = { played += it.videoId }, onSources = { sources += it.videoId },
                    onToggleWatchlist = {}, onToggleFavourite = {}, onTrailer = {}, onPerson = { persons += it },
                    onOpen = { opened += it.name }, onToggleWatched = { watchedToggles += "${it.season}:${it.number}" },
                )
            }
        }
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    /** Lets Coil load the drawn pictures (on its own threads) and the glow settle, then takes the picture. */
    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    /**
     * Owner's photo (2.13.0, a documentary page): with several ratings, a long story and larger system text, the top of
     * the page (logo, year, ratings) was cut off above the screen. The head now fits one screen (system text followed
     * up to 1.15×, shorter lines), opens at its top with the buttons on screen, and Up on the buttons shows the top.
     */
    @Test fun aTallHeadIsNeverCutOff() {
        val long = story + " " + story + " " + story
        val tall = movieState.copy(
            // A tall logo (square art, up to the logo box), as many real logos are.
            details = movieState.details!!.copy(title = movie.copy(overview = long, logo = FakeArt.face(5))),
            ratings = listOf(
                com.dipash.app.core.data.metadata.ExternalRating(com.dipash.app.core.data.metadata.RatingSource.Imdb, 7.9, "7.9"),
                com.dipash.app.core.data.metadata.ExternalRating(com.dipash.app.core.data.metadata.RatingSource.Tomatoes, 92.0, "92%"),
                com.dipash.app.core.data.metadata.ExternalRating(com.dipash.app.core.data.metadata.RatingSource.Audience, 88.0, "88%"),
                com.dipash.app.core.data.metadata.ExternalRating(com.dipash.app.core.data.metadata.RatingSource.Metacritic, 81.0, "81"),
                com.dipash.app.core.data.metadata.ExternalRating(com.dipash.app.core.data.metadata.RatingSource.Letterboxd, 3.9, "3.9"),
            ),
            why = "You watched three films by Ritu Kapoor and two with Asha Rao, and you finish most slow-burn mysteries.",
        )
        org.robolectric.Shadows.shadowOf(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().packageManager)
            .setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
        compose.setContent {
            val d = androidx.compose.ui.platform.LocalDensity.current
            // Much larger system text, so the head is taller than the screen.
            // A real Google TV reports the leanback feature, and Compose then keeps the focused item a third of the
            // way down every list (its "pivot"). Robolectric's TV doesn't report it unless told to.
            run {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, 1.7f)) {
                DipashTheme(tv = true) {
                    CompositionLocalProvider(LocalTv provides true) {
                        TvDetails(tall, onRetry = {}, onPlay = { played += it.videoId }, onSources = {}, onToggleWatchlist = {}, onToggleFavourite = {},
                            onTrailer = {}, onPerson = {}, onOpen = {}, onToggleWatched = {})
                    }
                }
            }
        }
        }
        settle()
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("tvPlay").assertIsFocused()
        val play = compose.onNodeWithTag("tvPlay").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("Watch now is on screen: $play in $screen", play.top >= screen.top && play.bottom <= screen.bottom)
        // Full height (46 dp = 92 px): 2.13.0 squeezed the buttons to a sliver when the head had too much to show.
        org.junit.Assert.assertTrue("Watch now keeps its height: $play", play.height >= 88f)
        // 2.13.1 (owner's photo, Harold and Maude): the page opened with the logo and year above the screen. The head
        // now fits one screen, so the very first view shows its top, before any key is pressed.
        val first = compose.onNodeWithText("2023").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("the year is on screen at open: $first", first.top >= screen.top)
        press(Key.DirectionUp)
        settle()
        val year = compose.onNodeWithText("2023").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("the year is on screen after Up: $year", year.top >= screen.top)
        shot("title_tall_head")
        press(Key.DirectionCenter)
        assertEquals(listOf("tt0000101"), played)
    }

    @Test fun filmStartsOnWatchNowAndOkPlays() {
        title(movieState)
        settle()
        compose.onNodeWithTag("tvPlay").assertIsFocused()
        compose.onNodeWithText("Watch now").assertExists()
        shot("title_movie")
        press(Key.DirectionCenter)
        assertEquals(listOf("tt0000101"), played)
    }

    @Test fun rightGoesAlongTheButtonsAndNamesTheOneYouAreOn() {
        title(movieState)
        settle()
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvAction:list").assertIsFocused()
        compose.onNodeWithTag("tvActionLabel").assertTextEquals("All sources")
        press(Key.DirectionRight, 2)
        compose.onNodeWithTag("tvAction:watchlist").assertIsFocused()
        compose.onNodeWithTag("tvActionLabel").assertTextEquals("Add to My List")
        shot("title_movie_buttons")
        press(Key.DirectionLeft, 2)
        press(Key.DirectionCenter)
        assertEquals(listOf("tt0000101"), sources)
    }

    @Test fun downGoesToTheCastThenMoreTitlesAndUpComesBack() {
        title(movieState)
        settle()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvPerson:Asha Rao").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvPerson:Vikram Sen").assertIsFocused()
        shot("title_cast")
        press(Key.DirectionCenter)
        assertEquals(listOf(101), persons)
        press(Key.DirectionDown) // Connections (stage 5): not loaded here, so its button, then the compare button
        compose.onNodeWithTag("tvConnRetry").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvConnLink").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:recs:tt301").assertIsFocused()
        shot("title_more")
        press(Key.DirectionCenter)
        assertEquals(listOf("Paper Moon"), opened)
        press(Key.DirectionUp, 3)
        compose.onNodeWithTag("tvPerson:Vikram Sen").assertIsFocused() // the cast row remembers its card
        press(Key.DirectionUp)
        compose.onNodeWithTag("tvPlay").assertIsFocused()
    }

    @Test fun seriesResumesAndDownLandsOnTheNextEpisode() {
        title(showState)
        settle()
        compose.onNodeWithText("Resume S1 E3").assertExists()
        shot("title_series")
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvSeason:Season 1").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvEpisode:1:3").assertIsFocused()
        shot("title_series_episodes")
        press(Key.DirectionCenter)
        assertEquals(listOf("tt0000202:1:3"), played)
        press(Key.Menu)
        assertEquals(listOf("1:3"), watchedToggles)
    }

    @Test fun theSeasonFollowsTheRemote() {
        title(showState)
        settle()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvSeason:Season 2").assertIsFocused()
        compose.onNodeWithTag("tvEpisode:2:1").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvEpisode:2:1").assertIsFocused()
        shot("title_series_season2")
    }

    // ---------- Sources ----------

    /** Add-ons write sizes in binary gigabytes with a "GB" label, as Dipash does. */
    private val GIB = 1_073_741_824.0
    private fun stream(addon: String, name: String, description: String, size: Long) =
        AddonStream(addon, name, description, "https://example.invalid/$addon/${name.hashCode()}/${description.hashCode()}.mkv", null, null, null, null, null, emptyMap(), emptyList(), size)

    private val target = StreamTarget.forEpisode(show, episodes[2], episodes)
    private var sourcesState by mutableStateOf(
        StreamsState(
            target = target,
            groups = listOf(
                AddonStreams("Comet", false, listOf(
                    stream("Comet", "[TB+] Comet\n2160p", "Harbour.Lights.S01E03.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.H.265\n💾 8.4 GB 👤 412", (8.4 * GIB).toLong()),
                    stream("Comet", "[TB+] Comet\n1080p", "Harbour.Lights.S01E03.1080p.BluRay.x264.DTS-HD.MA.5.1\n💾 4.1 GB 👤 230", (4.1 * GIB).toLong()),
                    stream("Comet", "[TB+] Comet\n720p", "Harbour.Lights.S01E03.720p.WEB.h264.AAC\n💾 1.2 GB 👤 88", (1.2 * GIB).toLong()),
                )),
                AddonStreams("Torrentio", false, listOf(
                    stream("Torrentio", "Torrentio\n4k HDR", "Harbour.Lights.S01E03.2160p.BluRay.REMUX.HEVC.TrueHD.7.1.Atmos\n💾 32.6 GB ⚙️ RARBG", (32.6 * GIB).toLong()),
                    stream("Torrentio", "Torrentio\n1080p", "Harbour.Lights.S01E03.1080p.AMZN.WEB-DL.DDP5.1.H.264 [Hindi + English]\n💾 3.0 GB", (3.0 * GIB).toLong()),
                )),
                AddonStreams("MediaFusion", true),
            ),
            debridName = "TorBox",
        ),
    )
    private val picked = mutableListOf<String>()

    private fun sourcesScreen() = compose.setContent {
        DipashTheme(tv = true) {
            CompositionLocalProvider(LocalTv provides true) {
                TvSources(
                    sourcesState, onPick = { picked += it.description.orEmpty().substringBefore('\n') },
                    onFilter = { sourcesState = sourcesState.copy(filter = it) }, onRefresh = {}, onCancelResolve = {},
                    onManageAddons = {}, onConnectDebrid = {},
                )
            }
        }
    }

    @Test fun sourcesStartOnTheFirstAndOkPlaysIt() {
        sourcesScreen()
        settle()
        compose.onAllNodesWithTag("tvSource")[0].assertIsFocused()
        shot("sources")
        press(Key.DirectionDown)
        compose.onAllNodesWithTag("tvSource")[1].assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("Harbour.Lights.S01E03.1080p.BluRay.x264.DTS-HD.MA.5.1"), picked)
    }

    @Test fun leftOpensTheAddOnsAndPickingOneFiltersTheList() {
        sourcesScreen()
        settle()
        press(Key.DirectionLeft)
        compose.onNodeWithTag("tvFilter:All").assertIsFocused()
        press(Key.DirectionDown, 2)
        compose.onNodeWithTag("tvFilter:Torrentio").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals("Torrentio", sourcesState.filter)
        compose.onAllNodesWithTag("tvSource").fetchSemanticsNodes().size.let { assertEquals(2, it) }
        shot("sources_filtered")
        press(Key.DirectionRight)
        compose.onAllNodesWithTag("tvSource")[0].assertIsFocused()
    }
}

