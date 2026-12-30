package com.dipash.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.journal.JournalExtras
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.metadata.Feed
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.rememberThemeDice
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * The first screen a new phone user sees: Cinema Journal Home (on for new installs), dark, with no keys, no add-ons
 * and no history, from the real Home view model with Cinemeta's catalogues standing in (sample titles, generated
 * pictures). Then the same page scrolled down a screen at a time. Written to build/outputs/roborazzi; never compared.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewInstallPreviewShotsTest {
    @get:Rule val compose = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    // Built after the first picture: native graphics load before native SQLite (the other order stops the test JVM).
    private val db by lazy { Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build() }
    @After fun tearDown() = db.close()

    private val skies = listOf(
        intArrayOf(0xFF0E1B2C.toInt(), 0xFF3B5B7A.toInt(), 0xFFE0A15A.toInt()), intArrayOf(0xFF2B0F1E.toInt(), 0xFF8A2E3B.toInt(), 0xFFF2B56B.toInt()),
        intArrayOf(0xFF071A17.toInt(), 0xFF1F5C4F.toInt(), 0xFFBFD8A8.toInt()), intArrayOf(0xFF14102A.toInt(), 0xFF4B3A8C.toInt(), 0xFFE6A1C5.toInt()),
        intArrayOf(0xFF1C140C.toInt(), 0xFF7A4A22.toInt(), 0xFFF0D19A.toInt()), intArrayOf(0xFF0B1220.toInt(), 0xFF203A63.toInt(), 0xFF9CC3E6.toInt()),
    )

    private fun scene(seed: Int, w: Int, h: Int): String {
        val f = File(ctx.cacheDir, "newinstall-$seed-$w.png")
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

    /** Cinemeta's public catalogues, as a new install gets them (no add-ons, no keys). */
    private inner class Catalogues : MetadataProvider {
        override val name = "Cinemeta"
        override val genres = listOf("Drama", "Comedy", "Thriller")
        override suspend fun feed(feed: Feed, skip: Int): List<Title> {
            val base = when (feed) { is Feed.Popular -> if (feed.type == TitleType.Movie) 0 else 100; is Feed.TopRated -> 200; is Feed.Year -> 300; is Feed.Genre -> 400 }
            return (0 until 20).map { i -> val k = base + i
                Title(if (feed.type == TitleType.Movie) "tt${8000 + k}" else "tt${9000 + k}", feed.type, names[k % names.size] + if (i >= names.size) " II" else "",
                    poster = scene(k, 200, 300), background = scene(k, 720, 405), year = "${1990 + k % 30}", genres = listOf("Drama"),
                    overview = "A quiet story about a long summer by the sea, and the people who stay when it ends.", rating = 7.0 + (k % 20) / 10.0)
            }
        }
        override suspend fun search(type: TitleType, query: String) = emptyList<Title>()
        override suspend fun details(type: TitleType, id: String): TitleDetails = throw IOException("offline in previews")
    }

    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    @Test fun newPhoneJournalHome() {
        val vm = HomeViewModel(Catalogues(), LibraryRepository(db.library()), PlaybackRepository(db.playback()),
            today = { LocalDate.of(2026, 12, 30) }, clock = { LocalDateTime.of(2026, 12, 30, 20, 0) })
        // A new install's settings: every default, with the Journal on (see FirstStart).
        val settings = AppSettings(journal = true)
        compose.setContent {
            DipashTheme(settings.themeMode, settings.accent, journal = settings.journal, journalPalette = settings.journalPalette, look = settings.look) {
                val state by vm.state.collectAsState()
                val dice = rememberThemeDice(settings, isSystemInDarkTheme(), onLook = { _, _ -> }, onRestoreLook = { _, _, _ -> })
                // No films of your own yet: the Journal's own blocks have nothing to show (as JournalEditions gives).
                HomeContent(state, PaddingValues(bottom = 80.dp), {}, {}, {}, journalExtras = JournalExtras(), onOrganise = {}, dice = dice)
            }
        }
        compose.waitUntil(10_000) { !vm.state.value.feeds.loading }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/newinstall_home_1.png")
        // Then a screen further down at a time, while the page goes on.
        val list = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst()
        val page = 891 * ctx.resources.displayMetrics.density * 0.85f
        for (n in 2..9) {
            val before = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, page) }
            repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            val after = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            if (after == before) break
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/newinstall_home_$n.png")
        }
    }
}
