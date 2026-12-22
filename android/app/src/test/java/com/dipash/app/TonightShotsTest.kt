package com.dipash.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.ReadyState
import com.dipash.app.core.data.home.addReady
import com.dipash.app.core.data.home.ReadyRows
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.home.OrganiseRowsContent
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Discovery (b) previews: One film tonight on the real Home screens. Sample titles, generated scenery as pictures. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TonightShotsTest {
    @get:Rule val compose = createComposeRule()

    private val skies = listOf(
        intArrayOf(0xFF0E1B2C.toInt(), 0xFF3B5B7A.toInt(), 0xFFE0A15A.toInt()), intArrayOf(0xFF2B0F1E.toInt(), 0xFF8A2E3B.toInt(), 0xFFF2B56B.toInt()),
        intArrayOf(0xFF071A17.toInt(), 0xFF1F5C4F.toInt(), 0xFFBFD8A8.toInt()), intArrayOf(0xFF14102A.toInt(), 0xFF4B3A8C.toInt(), 0xFFE6A1C5.toInt()),
        intArrayOf(0xFF1C140C.toInt(), 0xFF7A4A22.toInt(), 0xFFF0D19A.toInt()), intArrayOf(0xFF0B1220.toInt(), 0xFF203A63.toInt(), 0xFF9CC3E6.toInt()),
    )

    /** A generated scene saved as a PNG on the test device, used as a poster address. */
    private fun scene(seed: Int, w: Int = 200, h: Int = 300): String {
        val f = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "scene-$seed-$w.png")
        if (!f.exists()) {
            val sky = skies[seed % skies.size]
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), sky, null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            p.shader = null; p.color = sky[2]; c.drawCircle(w * (0.25f + 0.1f * (seed % 5)), h * 0.5f, minOf(w, h) * 0.14f, p)
            p.color = 0xB8000000.toInt()
            c.drawPath(Path().apply { moveTo(0f, h.toFloat()); lineTo(0f, h * 0.66f); cubicTo(w * 0.35f, h * 0.54f, w * 0.6f, h * 0.78f, w.toFloat(), h * 0.62f); lineTo(w.toFloat(), h.toFloat()); close() }, p)
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return f.toURI().toString()
    }

    private val names = listOf("Paper Lanterns", "The Long Light", "Harbour Lights", "North of Nowhere", "A Quiet Harbour", "Glass Rivers",
        "The Night Ferry", "Small Hours", "Copper Sky", "Midsummer Road", "Salt and Iron", "The Lamplighter", "Winter Orchard", "Far Shore")
    private fun films(from: Int, n: Int = 10) = (0 until n).map { i -> val k = from + i
        Title("tt${7000 + k}", TitleType.Movie, names[k % names.size] + if (k >= names.size) " ${k / names.size + 1}" else "", poster = scene(k), background = scene(k, 480, 270), year = "${1984 + k % 30}") }

    private val av = HomeLayout.builtIn(false)
    private val film = films(3, 1).first()
    private fun state(left: Int = 2) = HomeUiState(
        feeds = HomeFeeds(loading = false, featured = films(20, 3), trendingMovies = films(0)),
        // Tonight's film first after Continue Watching, as in a fresh layout; the other catalogues hidden for the picture.
        layout = HomeLayout().hide(HomeLayout.builtIn(false), HomeLayout.SERIES, true).hide(HomeLayout.builtIn(false), HomeLayout.NEW, true)
            .hide(HomeLayout.builtIn(false), HomeLayout.TOP, true),
        watchlist = films(3, 6),
        tonight = com.dipash.app.core.data.home.TonightFilm(film, "On your watchlist, and not watched yet.", left),
    )

    private fun shot(name: String, tv: Boolean = false, journal: Boolean = false, tvJournal: Boolean = false, scrollTo: String? = null, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            DipashTheme(tv = tv, journal = journal || tvJournal, journalPalette = JournalPalette.Paper) {
                CompositionLocalProvider(LocalTv provides tv, com.dipash.app.core.design.LocalTvJournal provides tvJournal) { content() }
            }
        }
        compose.waitForIdle()
        scrollTo?.let { compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(it)) }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/discovery_tonight_$name.png")
    }

    @Config(qualifiers = "w411dp-h900dp-xhdpi") @Test fun phoneDark() = shot("phone_dark", scrollTo = "oneFilmTonight") { HomeContent(state(), PaddingValues(), {}, {}, {}) }
    @Config(qualifiers = "w411dp-h900dp-xhdpi") @Test fun phonePaper() = shot("phone_paper", journal = true, scrollTo = "oneFilmTonight") { HomeContent(state(), PaddingValues(), {}, {}, {}) }
    @Config(qualifiers = "w411dp-h900dp-xhdpi") @Test fun phoneNoAnother() = shot("phone_no_another", scrollTo = "oneFilmTonight") { HomeContent(state(left = 0), PaddingValues(), {}, {}, {}) }
    @Config(qualifiers = "w960dp-h540dp-mdpi") @Test fun tv() = shot("tv", tv = true) {
        com.dipash.app.feature.tv.TvHome(state().copy(layout = state().layout.hide(HomeLayout.builtIn(true), HomeLayout.FEATURED, true)), {}, {}, {})
    }
    @Config(qualifiers = "w960dp-h540dp-mdpi") @Test fun tvJournal() = shot("tv_journal", tv = true, tvJournal = true, scrollTo = "tvRow:pick") {
        com.dipash.app.feature.tv.TvHome(state(), {}, {}, {})
    }
}
