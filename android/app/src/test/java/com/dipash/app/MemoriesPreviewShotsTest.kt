package com.dipash.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.memories.CardShape
import com.dipash.app.feature.memories.DesignedPanel
import com.dipash.app.feature.memories.MomentCard
import com.dipash.app.feature.memories.MomentCardData
import com.dipash.app.feature.memories.YearArt
import com.dipash.app.feature.memories.YearInFilmPage
import com.dipash.app.feature.memories.YearMoment
import com.dipash.app.feature.memories.YearPerson
import com.dipash.app.feature.memories.YearReview
import com.dipash.app.feature.memories.YearTitle
import com.dipash.app.feature.memories.momentTime
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Design previews for the owner: Your Year in Film (3 and about 60 titles) and a Moment card. Sample data, and
 * generated sample art in place of posters, backdrops, frames and photos (no real artwork).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MemoriesPreviewShotsTest {
    @get:Rule val compose = createComposeRule()

    /** Generated scenery: a sky, a sun and two hills in colours picked from the seed. "face:N" draws a portrait. */
    private val sampleArt: YearArt = { url, name, m ->
        when {
            url == null -> DesignedPanel(name, m)
            url.startsWith("face:") -> Face(url.removePrefix("face:").toInt(), m)
            url == "bright" -> Canvas(m) { drawRect(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFF3D6), Color(0xFFF5E6B8)))); drawCircle(Color.White, size.minDimension * 0.3f, Offset(size.width * 0.3f, size.height * 0.62f)) }
            url == "busy" -> Canvas(m) {
                val colors = listOf(Color(0xFFE53935), Color(0xFFFFEB3B), Color(0xFF1E88E5), Color.White, Color(0xFF111111), Color(0xFF43A047))
                val w = size.width / 14; for (i in 0 until 14) for (j in 0 until 30) drawRect(colors[(i * 7 + j * 3) % colors.size], Offset(i * w, j * size.height / 30), Size(w, size.height / 30))
            }
            else -> Scene(url.removePrefix("art:").toIntOrNull() ?: (url.hashCode() and 0xffff), m)
        }
    }

    private val skies = listOf(
        listOf(Color(0xFF0E1B2C), Color(0xFF3B5B7A), Color(0xFFE0A15A)), listOf(Color(0xFF2B0F1E), Color(0xFF8A2E3B), Color(0xFFF2B56B)),
        listOf(Color(0xFF071A17), Color(0xFF1F5C4F), Color(0xFFBFD8A8)), listOf(Color(0xFF14102A), Color(0xFF4B3A8C), Color(0xFFE6A1C5)),
        listOf(Color(0xFF1C140C), Color(0xFF7A4A22), Color(0xFFF0D19A)), listOf(Color(0xFF0B1220), Color(0xFF203A63), Color(0xFF9CC3E6)),
    )

    @Composable private fun Scene(seed: Int, m: Modifier) {
        val sky = skies[seed % skies.size]
        Canvas(m) {
            drawRect(Brush.verticalGradient(sky))
            drawCircle(sky[2].copy(alpha = 0.95f), size.minDimension * 0.13f, Offset(size.width * (0.25f + 0.1f * (seed % 5)), size.height * 0.52f))
            fun hill(top: Float, color: Color, shift: Float) {
                val p = Path().apply {
                    moveTo(0f, size.height); lineTo(0f, size.height * top)
                    cubicTo(size.width * (0.3f + shift), size.height * (top - 0.12f), size.width * (0.6f - shift), size.height * (top + 0.1f), size.width, size.height * (top - 0.04f))
                    lineTo(size.width, size.height); close()
                }
                drawPath(p, color)
            }
            hill(0.62f, sky[0].copy(alpha = 0.75f), 0.05f * (seed % 3))
            hill(0.74f, Color.Black.copy(alpha = 0.7f), -0.04f * (seed % 4))
            drawRect(Color.Black.copy(alpha = 0.12f), Offset(0f, 0f), Size(size.width, size.height * 0.08f))
        }
    }

    @Composable private fun Face(seed: Int, m: Modifier) {
        val sky = skies[seed % skies.size]
        Canvas(m) {
            drawRect(Brush.verticalGradient(listOf(sky[1], sky[0])))
            drawCircle(Color(0xFFD9B79A).copy(alpha = 0.9f), size.minDimension * 0.2f, Offset(size.width / 2, size.height * 0.4f))
            drawCircle(sky[0], size.minDimension * 0.42f, Offset(size.width / 2, size.height * 1.05f))
        }
    }

    private fun t(id: Int, name: String, year: String, min: Int? = null, type: TitleType = TitleType.Movie, art: Boolean = true) =
        YearTitle("tt$id", type, name, year, poster = if (art) "art:$id" else null, backdrop = if (art) "art:${id + 1}" else null, minutes = min)

    private val three = YearReview(
        2026, historySince = "12 March 2026", films = 3, episodes = 0, shows = 0, hours = 7, hoursFromRuntime = true,
        all = listOf(t(1, "A Quiet Harbour", "2023", 106), t(2, "Paper Lanterns", "2024", 124), t(3, "The Long Light", "2023", 180)),
        first = t(1, "A Quiet Harbour", "2023"), last = t(3, "The Long Light", "2023"), longest = t(3, "The Long Light", "2023", 180),
        genres = listOf("Drama" to 3), people = emptyList(), months = List(12) { if (it in listOf(2, 6, 10)) 1 else 0 },
        favourites = emptyList(), moments = listOf(YearMoment("m1", "A Quiet Harbour", momentTime(5_464_000), "I keep thinking about that summer.", "art:4")),
        hasDetails = true, cover = "art:1", glow = Color(0xFFB0773A),
    )

    private val sixty = YearReview(
        2026, historySince = null, films = 41, episodes = 74, shows = 9, hours = 131, hoursFromRuntime = false,
        all = emptyList(),
        first = t(10, "Winter Hours", "2023"), last = t(11, "The Glass Coast", "2024"), longest = t(12, "Rivers of the North", "2023", 206),
        genres = listOf("Drama" to 24, "Thriller" to 13, "Science Fiction" to 9, "Comedy" to 7, "Animation" to 4),
        people = listOf(YearPerson("Mara Ellison", 3, "Director", "face:1"), YearPerson("Theo Varga", 3, "Actor", "face:2"), YearPerson("Iris Nakamura", 2, "Director", "face:3"), YearPerson("Sam Okafor", 2, "Actor")),
        months = listOf(3, 4, 2, 6, 5, 4, 7, 12, 5, 4, 6, 9),
        favourites = listOf(t(20, "Dune Sea", "2024"), t(21, "Twelve Gates", "2024", type = TitleType.Series), t(22, "Afterlight", "2022"), t(23, "No Signal", "2023", art = false), t(24, "Fallen Orchard", "2023"), t(25, "Small Hours", "2023")),
        moments = listOf(
            YearMoment("a", "Dune Sea", momentTime(6_730_000), "Walk without rhythm, and you won't be heard.", "art:30"),
            YearMoment("b", "Twelve Gates · S1 E10", momentTime(2_493_000), "Most of life is letting go.", "art:31"),
            YearMoment("c", "Afterlight", momentTime(5_320_000), "", null),
        ),
        hasDetails = true, cover = "art:20", glow = Color(0xFF8A2E3B),
    )

    private fun shot(name: String, mode: ThemeMode = ThemeMode.Obsidian, journal: Boolean = false, palette: JournalPalette = JournalPalette.Ink, tv: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DipashTheme(mode, Accent.Signature, tv = tv, journal = journal, journalPalette = palette) { content() } }
        // The cover's scrim follows the picture: read the drawn picture's tone exactly as the app reads a real one.
        if (compose.onAllNodes(androidx.compose.ui.test.hasTestTag("toneProbe")).fetchSemanticsNodes().isNotEmpty()) {
            val probe = java.io.File("build/tmp/tone_probe.png").also { it.parentFile?.mkdirs() }
            compose.onNodeWithTag("toneProbe").captureRoboImage(probe.path)
            val full = android.graphics.BitmapFactory.decodeFile(probe.path)
            val small = android.graphics.Bitmap.createScaledBitmap(full, 48, 48, true)
            tone.value = com.dipash.app.feature.memories.CoverScrim.tone(small, tv) ?: com.dipash.app.feature.memories.CoverTone(0f, 0f)
            compose.waitForIdle()
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/memories_$name.png")
    }

    private val tone = androidx.compose.runtime.mutableStateOf<com.dipash.app.feature.memories.CoverTone?>(null)

    /** First the cover picture alone (to read its tone), then the page with it. */
    @Composable private fun Toned(cover: String?, tv: Boolean, page: @Composable (com.dipash.app.feature.memories.CoverTone?) -> Unit) {
        val t = tone.value
        if (cover != null && t == null) Box(Modifier.fillMaxWidth().height(if (tv) 440.dp else 560.dp).testTag("toneProbe")) { sampleArt(cover, "", Modifier.fillMaxSize()) }
        else page(t)
    }

    private fun year(r: YearReview, tv: Boolean = false) = @Composable { Toned(r.cover, tv) { t -> YearInFilmPage(r.copy(coverTone = t), {}, {}, tv = tv, art = sampleArt) } }

    @Test fun timesUnderAnHourHaveNoHours() {
        assertEquals("41:33", momentTime(2_493_000)); assertEquals("0:05", momentTime(5_000)); assertEquals("1:30:04", momentTime(5_404_000))
    }

    @Config(qualifiers = "w411dp-h1900dp-xhdpi") @Test fun year3Dark() = shot("year3_dark", content = year(three))
    @Config(qualifiers = "w411dp-h1900dp-xhdpi") @Test fun year3Light() = shot("year3_light", ThemeMode.Lumiere, content = year(three))
    @Config(qualifiers = "w411dp-h1900dp-xhdpi") @Test fun year3JournalPaper() = shot("year3_journal_paper", journal = true, palette = JournalPalette.Paper, content = year(three))
    @Config(qualifiers = "w411dp-h3300dp-xhdpi") @Test fun year60Dark() = shot("year60_dark", content = year(sixty))
    @Config(qualifiers = "w411dp-h3300dp-xhdpi") @Test fun year60JournalPaper() = shot("year60_journal_paper", journal = true, palette = JournalPalette.Paper, content = year(sixty))
    @Config(qualifiers = "w960dp-h2600dp-mdpi") @Test fun year60Tv() = shot("year60_tv", journal = true, tv = true, content = year(sixty, tv = true))
    @Config(qualifiers = "w960dp-h1500dp-mdpi") @Test fun year3Tv() = shot("year3_tv", tv = true, content = year(three, tv = true))

    /** Key window: the cover type must read over a very bright and a very busy picture, in every look. */
    @Config(qualifiers = "w411dp-h600dp-xhdpi") @Test fun coverBrightPaper() = shot("cover_bright_paper", journal = true, palette = JournalPalette.Paper, content = year(three.copy(cover = "bright")))
    @Config(qualifiers = "w411dp-h600dp-xhdpi") @Test fun coverBusyDark() = shot("cover_busy_dark", content = year(three.copy(cover = "busy")))
    @Config(qualifiers = "w411dp-h600dp-xhdpi") @Test fun coverBusyLight() = shot("cover_busy_light", ThemeMode.Lumiere, content = year(three.copy(cover = "busy")))
    @Config(qualifiers = "w411dp-h600dp-xhdpi") @Test fun coverBrightDark() = shot("cover_bright_dark", content = year(three.copy(cover = "bright")))
    @Config(qualifiers = "w411dp-h600dp-xhdpi") @Test fun coverDarkPicture() = shot("cover_dark_picture", content = year(three))
    @Config(qualifiers = "w960dp-h480dp-mdpi") @Test fun coverTvBright() = shot("cover_tv_bright", tv = true, content = year(three.copy(cover = "bright"), tv = true))
    @Config(qualifiers = "w960dp-h480dp-mdpi") @Test fun coverTvBusy() = shot("cover_tv_busy", tv = true, content = year(three.copy(cover = "busy"), tv = true))

    private val frame: @Composable (Modifier) -> Unit = { m -> Scene(1, m) }
    private val harbour = MomentCardData("A Quiet Harbour", "2023", null, momentTime(5_464_000), "I keep thinking about that summer.", "The pier at dusk")
    private val gates = MomentCardData("Twelve Gates", "2024", "S1 E10 · The Crossing", momentTime(2_493_000), "Most of life is letting go.", null)

    @Config(qualifiers = "w800dp-h700dp-xhdpi") @Test fun cardsDark() = shot("cards_dark") {
        Row(Modifier.padding(20.dp)) { MomentCard(harbour, CardShape.Tall, picture = frame); Box(Modifier.padding(10.dp)); MomentCard(harbour, CardShape.Square, picture = frame) }
    }
    @Config(qualifiers = "w800dp-h700dp-xhdpi") @Test fun cardsLightNoPicture() = shot("cards_light_nopicture", ThemeMode.Lumiere) {
        Row(Modifier.padding(20.dp)) { MomentCard(gates, CardShape.Tall); Box(Modifier.padding(10.dp)); MomentCard(gates.copy(line = null), CardShape.Square) }
    }
    @Config(qualifiers = "w800dp-h700dp-xhdpi") @Test fun cardsJournal() = shot("cards_journal", journal = true, palette = JournalPalette.Paper) {
        Row(Modifier.padding(20.dp)) { MomentCard(gates, CardShape.Tall, picture = { m -> Scene(3, m) }); Box(Modifier.padding(10.dp)); MomentCard(harbour, CardShape.Square, picture = frame) }
    }

    // ---------- Real screens: a year of history worked out by the calculator, shown by the screen the app opens ----------

    private val z = java.time.ZoneId.of("Asia/Kolkata")
    private fun day(m: Int, d: Int, h: Int = 21) = java.time.ZonedDateTime.of(2026, m, d, h, 0, 0, 0, z).toInstant().toEpochMilli()
    private val names = listOf("Dune Sea", "Afterlight", "The Long Field", "Paper Moons", "Northbound", "A Quiet Harbour", "Saltwater", "Red Orchard",
        "Glass Rivers", "The Lantern Keeper", "Low Tide", "Ninefold", "Summer of Kites", "Brass Hours", "The Cartographer", "Small Hours",
        "Thunder Road", "Winter Light", "Monsoon Letters", "The Last Reel", "Ferryman", "Copper Sky")
    private val history: List<com.dipash.app.core.data.playback.PlaybackEntry> = buildList {
        names.forEachIndexed { i, n ->
            val m = listOf(1, 2, 3, 3, 4, 5, 5, 5, 6, 7, 8, 8, 8, 8, 9, 10, 10, 11, 11, 12, 12, 12)[i]
            add(com.dipash.app.core.data.playback.PlaybackEntry("tt10000${10 + i}", "https://x", n, "Torrentio", 0, (95 + (i * 17) % 90) * 60_000L, true, day(m, 3 + i % 20)))
        }
        // One film from late 2025, so the history reaches back before this year and Earlier years has 2025.
        add(com.dipash.app.core.data.playback.PlaybackEntry("tt1000200", "https://x", "November Rain", "Torrentio", 0, 110 * 60_000L, true, java.time.ZonedDateTime.of(2025, 11, 20, 21, 0, 0, 0, z).toInstant().toEpochMilli()))
        add(com.dipash.app.core.data.playback.PlaybackEntry("tt1000099", "https://x", "Epic of Hours", "Torrentio", 0, 201 * 60_000L, true, day(2, 14)))
        (1..10).forEach { e -> add(com.dipash.app.core.data.playback.PlaybackEntry("tt2000001:1:$e", "", "Twelve Gates · S1 E$e · Ep", "Torrentio", 0, 48 * 60_000L, true, day(8, 1 + e))) }
        (1..6).forEach { e -> add(com.dipash.app.core.data.playback.PlaybackEntry("tt2000002:2:$e", "", "Harbour Lights · S2 E$e · Ep", "Torrentio", 0, 42 * 60_000L, true, day(11, 2 + e))) }
        // Not counted: half-watched, and marked watched by hand (no real date).
        add(com.dipash.app.core.data.playback.PlaybackEntry("tt3000001", "https://x", "Half Seen", "Torrentio", 3_000_000, 6_000_000, false, day(6, 1)))
        add(com.dipash.app.core.data.playback.PlaybackEntry("tt3000002", "", "Marked Only", com.dipash.app.feature.memories.YearCalc.MARKED, 0, 0, true, day(7, 1)))
    }
    private val genresPool = listOf("Drama", "Drama", "Thriller", "Romance", "Science Fiction", "Drama", "Comedy", "Mystery")
    private val people = listOf(com.dipash.app.feature.memories.FactPerson(11, "Mira Anand", "face:1"), com.dipash.app.feature.memories.FactPerson(12, "Tomas Reyes", "face:2"),
        com.dipash.app.feature.memories.FactPerson(13, "Ines Okafor", "face:3"), com.dipash.app.feature.memories.FactPerson(14, "Kenji Moreau", "face:4"))
    private val facts: Map<String, com.dipash.app.feature.memories.YearFacts> = (history.map { it.key.substringBefore(':') }.distinct()).mapIndexed { i, id ->
        id to com.dipash.app.feature.memories.YearFacts(
            genres = listOf(genresPool[i % genresPool.size], genresPool[(i + 3) % genresPool.size]).distinct(),
            poster = "art:$i", backdrop = "art:${i + 7}",
            directors = listOf(people[i % 3].takeIf { i % 2 == 0 } ?: people[3]), cast = listOf(people[(i + 1) % 4]), withPeople = true,
        )
    }.toMap()
    private val lib = listOf("tt1000015", "tt1000020", "tt1000099").map { com.dipash.app.core.data.library.LibraryEntry(it, "movie", "", null, null, "2019", null, false, true, day(9, 9)) }
    private val savedMoments = listOf(
        com.dipash.app.core.data.moments.Moment(id = "m1", key = "tt1000010", title = "Dune Sea", uri = "", origin = "", positionMs = 6_730_000, createdAt = day(1, 4), line = "Walk without rhythm, and you won't be heard."),
        com.dipash.app.core.data.moments.Moment(id = "m2", key = "tt2000001:1:10", title = "Twelve Gates · S1 E10", uri = "", origin = "", positionMs = 2_493_000, createdAt = day(8, 12), line = "Most of life is letting go."),
    )
    private fun real(year: Int = 2026, entries: List<com.dipash.app.core.data.playback.PlaybackEntry> = history, tmdb: Boolean = true, withFacts: Boolean = true) =
        com.dipash.app.feature.memories.YearUi(com.dipash.app.feature.memories.YearCalc.review(year, z, com.dipash.app.feature.memories.YearCalc.finished(entries), lib, savedMoments,
            if (withFacts) facts else emptyMap(), entries.minOfOrNull { it.updatedAt }, tmdb, momentPicture = { if (it == "m1") "art:30" else null }),
            com.dipash.app.feature.memories.YearCalc.years(com.dipash.app.feature.memories.YearCalc.finished(entries), z).let { if (year in it) it else (it + year).sortedDescending() })
    private fun screen(ui: com.dipash.app.feature.memories.YearUi, tv: Boolean = false) = @Composable {
        Toned(ui.review?.cover, tv) { t ->
            com.dipash.app.feature.memories.YearScreen(ui.copy(review = ui.review?.copy(coverTone = t)), androidx.compose.foundation.layout.PaddingValues(), tv, {}, {}, {}, {}, art = sampleArt)
        }
    }

    @Config(qualifiers = "w411dp-h4200dp-xhdpi") @Test fun realYearDark() = shot("real_year_dark", content = screen(real()))
    @Config(qualifiers = "w411dp-h4200dp-xhdpi") @Test fun realYearJournalPaper() = shot("real_year_journal_paper", journal = true, palette = JournalPalette.Paper, content = screen(real()))
    @Config(qualifiers = "w411dp-h4200dp-xhdpi") @Test fun realYearLight() = shot("real_year_light", ThemeMode.Lumiere, content = screen(real()))
    @Config(qualifiers = "w960dp-h3400dp-mdpi") @Test fun realYearTv() = shot("real_year_tv", journal = true, tv = true, content = screen(real(), tv = true))
    @Config(qualifiers = "w411dp-h2600dp-xhdpi") @Test fun realYearNoKeyOffline() = shot("real_year_nokey_offline", content = screen(real(tmdb = false, withFacts = false)))
    @Config(qualifiers = "w411dp-h2200dp-xhdpi") @Test fun realYearEpisodesOnly() = shot("real_year_episodes_only", journal = true, content = screen(real(entries = history.filter { it.key.count { c -> c == ':' } == 2 })))
    @Config(qualifiers = "w411dp-h1500dp-xhdpi") @Test fun realYearEmpty() = shot("real_year_empty", content = screen(real(entries = emptyList())))
    @Config(qualifiers = "w411dp-h1600dp-xhdpi") @Test fun realYearLargeText() = shot("real_year_large_text") {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(androidx.compose.ui.platform.LocalDensity.current.density, 1.6f)) { screen(real(entries = history.take(4)))() }
    }
    @Config(qualifiers = "w411dp-h700dp-xhdpi") @Test fun homeCardAndCollection() = shot("home_card_and_collection") {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).padding(20.dp)) {
            com.dipash.app.feature.memories.YearHomeCard(2026, {}, {})
            Box(Modifier.padding(10.dp))
            com.dipash.app.feature.library.YearEntry({})
        }
    }
    @Config(qualifiers = "w411dp-h700dp-xhdpi") @Test fun homeCardJournal() = shot("home_card_journal", journal = true, palette = JournalPalette.Paper) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).padding(20.dp)) {
            com.dipash.app.feature.memories.YearHomeCard(2026, {}, {})
            Box(Modifier.padding(10.dp))
            com.dipash.app.feature.library.YearEntry({})
        }
    }
}
