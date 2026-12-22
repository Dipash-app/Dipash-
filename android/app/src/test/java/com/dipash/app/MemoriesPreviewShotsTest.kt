package com.dipash.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.dipash.app.feature.memories.MomentCard
import com.dipash.app.feature.memories.MomentCardData
import com.dipash.app.feature.memories.YearInFilmPage
import com.dipash.app.feature.memories.YearMoment
import com.dipash.app.feature.memories.YearPerson
import com.dipash.app.feature.memories.YearReview
import com.dipash.app.feature.memories.YearTitle
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** First design previews for the owner: Your Year in Film (3 and 60 films) and a Moment card. Sample data. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MemoriesPreviewShotsTest {
    @get:Rule val compose = createComposeRule()

    private fun t(id: Int, name: String, year: String, min: Int? = null, type: TitleType = TitleType.Movie) = YearTitle("tt$id", type, name, year, minutes = min)

    private val three = YearReview(
        2026, historySince = "12 March 2026", films = 3, episodes = 0, shows = 0, hours = 7, hoursFromRuntime = true,
        all = listOf(t(1, "Past Lives", "2023", 106), t(2, "Perfect Days", "2023", 124), t(3, "Oppenheimer", "2023", 180)),
        first = t(1, "Past Lives", "2023"), last = t(3, "Oppenheimer", "2023"), longest = t(3, "Oppenheimer", "2023", 180),
        genres = listOf("Drama" to 3), people = emptyList(), months = List(12) { if (it in listOf(2, 6, 10)) 1 else 0 },
        favourites = emptyList(), moments = listOf(YearMoment("m1", "Past Lives", "1:31:04", "I'm thinking about you.")), hasDetails = true,
    )

    private val sixty = YearReview(
        2026, historySince = null, films = 41, episodes = 74, shows = 9, hours = 131, hoursFromRuntime = false,
        all = emptyList(),
        first = t(10, "The Holdovers", "2023"), last = t(11, "Anatomy of a Fall", "2023"), longest = t(12, "Killers of the Flower Moon", "2023", 206),
        genres = listOf("Drama" to 24, "Thriller" to 13, "Science Fiction" to 9, "Comedy" to 7, "Animation" to 4),
        people = listOf(YearPerson("Denis Villeneuve", 3, "Director"), YearPerson("Cillian Murphy", 3, "Actor"), YearPerson("Greta Gerwig", 2, "Director"), YearPerson("Florence Pugh", 2, "Actor")),
        months = listOf(3, 4, 2, 6, 5, 4, 7, 12, 5, 4, 6, 9),
        favourites = listOf(t(20, "Dune: Part Two", "2024"), t(21, "Shōgun", "2024", type = TitleType.Series), t(22, "Aftersun", "2022"), t(23, "The Zone of Interest", "2023"), t(24, "Fallen Leaves", "2023"), t(25, "Godzilla Minus One", "2023")),
        moments = listOf(
            YearMoment("a", "Dune: Part Two", "1:52:10", "May thy knife chip and shatter."),
            YearMoment("b", "Shōgun · S1 E10", "0:41:33", "Eighty percent of all life is loss."),
            YearMoment("c", "Aftersun", "1:28:40", ""),
        ),
        hasDetails = true,
    )

    private fun shot(name: String, mode: ThemeMode = ThemeMode.Obsidian, journal: Boolean = false, palette: JournalPalette = JournalPalette.Ink, tv: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DipashTheme(mode, Accent.Signature, tv = tv, journal = journal, journalPalette = palette) { content() } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/memories_$name.png")
    }

    private fun year(r: YearReview, tv: Boolean = false) = @Composable { YearInFilmPage(r, {}, {}, tv = tv) }

    @Config(qualifiers = "w411dp-h1500dp-xhdpi") @Test fun year3Dark() = shot("year3_dark", content = year(three))
    @Config(qualifiers = "w411dp-h1500dp-xhdpi") @Test fun year3Light() = shot("year3_light", ThemeMode.Lumiere, content = year(three))
    @Config(qualifiers = "w411dp-h1500dp-xhdpi") @Test fun year3Journal() = shot("year3_journal", journal = true, content = year(three))
    @Config(qualifiers = "w411dp-h2900dp-xhdpi") @Test fun year60Dark() = shot("year60_dark", content = year(sixty))
    @Config(qualifiers = "w411dp-h2900dp-xhdpi") @Test fun year60Light() = shot("year60_light", ThemeMode.Lumiere, content = year(sixty))
    @Config(qualifiers = "w411dp-h2900dp-xhdpi") @Test fun year60JournalPaper() = shot("year60_journal_paper", journal = true, palette = JournalPalette.Paper, content = year(sixty))
    @Config(qualifiers = "w960dp-h2200dp-mdpi") @Test fun year60Tv() = shot("year60_tv", journal = true, tv = true, content = year(sixty, tv = true))
    @Config(qualifiers = "w960dp-h1100dp-mdpi") @Test fun year3Tv() = shot("year3_tv", tv = true, content = year(three, tv = true))

    /** A stand-in for a scene frame (the real card uses the moment's saved picture, else the poster). */
    private val frame: @Composable (Modifier) -> Unit = { m ->
        Box(m.background(Brush.linearGradient(listOf(Color(0xFF1B2A3A), Color(0xFFB0773A), Color(0xFF2A1A14)))))
    }
    private val heat = MomentCardData("Heat", "1995", null, "1:30:04", "I do what I do best. I take scores.", "The diner")
    private val dark = MomentCardData("Dark", "2017", "S1 E2 · Lies", "0:41:33", "The question is not where, but when.", null)

    @Config(qualifiers = "w800dp-h700dp-xhdpi") @Test fun cardsDark() = shot("cards_dark") {
        Row(Modifier.padding(20.dp)) { MomentCard(heat, CardShape.Tall, picture = frame); Box(Modifier.padding(10.dp)); MomentCard(heat, CardShape.Square, picture = frame) }
    }
    @Config(qualifiers = "w800dp-h700dp-xhdpi") @Test fun cardsLightNoPicture() = shot("cards_light_nopicture", ThemeMode.Lumiere) {
        Row(Modifier.padding(20.dp)) { MomentCard(dark, CardShape.Tall); Box(Modifier.padding(10.dp)); MomentCard(dark.copy(line = null), CardShape.Square) }
    }
    @Config(qualifiers = "w800dp-h700dp-xhdpi") @Test fun cardsJournal() = shot("cards_journal", journal = true, palette = JournalPalette.Paper) {
        Row(Modifier.padding(20.dp)) { MomentCard(heat, CardShape.Tall, picture = frame); Box(Modifier.padding(10.dp)); MomentCard(dark, CardShape.Square) }
    }
}
