package com.dipash.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.OneFilmTonight
import com.dipash.app.feature.home.ReadyRowNeedsKey
import com.dipash.app.feature.home.ReadyRowShelf
import com.dipash.app.core.data.home.ReadyRows
import com.dipash.app.feature.home.ReadyRowsSection
import com.dipash.app.feature.home.TonightChoice
import com.dipash.app.feature.memories.YearArt
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Early design previews of Discovery for the owner. Sample titles and generated scenery, no real artwork. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiscoveryPreviewShotsTest {
    @get:Rule val compose = createComposeRule()

    private val skies = listOf(
        listOf(Color(0xFF0E1B2C), Color(0xFF3B5B7A), Color(0xFFE0A15A)), listOf(Color(0xFF2B0F1E), Color(0xFF8A2E3B), Color(0xFFF2B56B)),
        listOf(Color(0xFF071A17), Color(0xFF1F5C4F), Color(0xFFBFD8A8)), listOf(Color(0xFF14102A), Color(0xFF4B3A8C), Color(0xFFE6A1C5)),
        listOf(Color(0xFF1C140C), Color(0xFF7A4A22), Color(0xFFF0D19A)), listOf(Color(0xFF0B1220), Color(0xFF203A63), Color(0xFF9CC3E6)),
    )
    private val art: YearArt = { url, _, m ->
        val seed = url?.substringAfter(':')?.toIntOrNull() ?: 0
        val sky = skies[seed % skies.size]
        Canvas(m) {
            drawRect(Brush.verticalGradient(sky))
            drawCircle(sky[2].copy(alpha = 0.95f), size.minDimension * 0.14f, Offset(size.width * (0.25f + 0.1f * (seed % 5)), size.height * 0.5f))
            val p = Path().apply {
                moveTo(0f, size.height); lineTo(0f, size.height * 0.66f)
                cubicTo(size.width * 0.35f, size.height * 0.54f, size.width * 0.6f, size.height * 0.78f, size.width, size.height * 0.62f)
                lineTo(size.width, size.height); close()
            }
            drawPath(p, Color.Black.copy(alpha = 0.72f))
        }
    }

    private val names = listOf("Paper Lanterns", "The Long Light", "Harbour Lights", "North of Nowhere", "A Quiet Harbour", "Glass Rivers", "The Night Ferry", "Small Hours", "Copper Sky", "Midsummer Road")
    private fun titles(from: Int) = names.indices.map { i -> Title("tt${from + i}", TitleType.Movie, names[(i + from) % names.size], poster = "art:${from + i}", year = "${1984 + (from + i) % 30}") }

    private val tonight = TonightChoice(
        Title("tt900", TitleType.Movie, "The Night Ferry", background = "art:3", year = "2019"),
        "Because you finished Paper Lanterns, by the same director. It's on your watchlist.", "1h 52m", anotherLeft = 2,
    )

    @Composable private fun home(tv: Boolean) {
        val edge = if (tv) 48.dp else 20.dp
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            if (tv) Row {
                Column(Modifier.weight(1f)) { OneFilmTonight(tonight, {}, {}, {}, edge, art, tv = true) }
                Column(Modifier.weight(1f)) {
                    ReadyRowShelf(ReadyRows.all[0], titles(10), {}, edge, 120.dp, art)
                    ReadyRowNeedsKey(ReadyRows.all[9], edge) {}
                }
            } else {
                OneFilmTonight(tonight, {}, {}, {}, edge, art)
                ReadyRowShelf(ReadyRows.all[0], titles(10), {}, edge, art = art)
                ReadyRowShelf(ReadyRows.all[3], titles(15), {}, edge, art = art)
                ReadyRowNeedsKey(ReadyRows.all[9], edge) {}
            }
        }
    }

    private fun shot(name: String, tv: Boolean = false, journal: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            DipashTheme(tv = tv, journal = journal, journalPalette = JournalPalette.Paper) { CompositionLocalProvider(LocalTv provides tv) { content() } }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/discovery_$name.png")
    }

    @Config(qualifiers = "w411dp-h1400dp-xhdpi") @Test fun homePhoneDark() = shot("home_phone_dark") { home(false) }
    @Config(qualifiers = "w411dp-h1400dp-xhdpi") @Test fun homePhonePaper() = shot("home_phone_paper", journal = true) { home(false) }
    @Config(qualifiers = "w960dp-h540dp-mdpi") @Test fun homeTv() = shot("home_tv", tv = true) { home(true) }
    @Config(qualifiers = "w411dp-h2200dp-xhdpi") @Test fun organisePhoneDark() = shot("organise_phone_dark") {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp)) {
            ReadyRowsSection(setOf(ReadyRows.all[0].id, ReadyRows.all[3].id), tmdb = false, onToggle = {})
        }
    }
    @Config(qualifiers = "w411dp-h2200dp-xhdpi") @Test fun organisePhonePaper() = shot("organise_phone_paper", journal = true) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp)) {
            ReadyRowsSection(setOf(ReadyRows.all[0].id), tmdb = true, onToggle = {})
        }
    }
}
