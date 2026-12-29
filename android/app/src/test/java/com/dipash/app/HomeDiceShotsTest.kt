package com.dipash.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.AppPalette
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.Look
import com.dipash.app.core.design.LookMode
import com.dipash.app.core.design.ThemeDice
import com.dipash.app.core.design.components.rememberThemeDice
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * Previews of the theme dice on the phone Homes, before and after a roll (the roll is seeded by the order of the
 * tests' own taps, so it is whatever the dice gives). Generated pictures: a very bright cover for the classic Home, to
 * check the die stays readable over it. Written to build/outputs/roborazzi; never compared.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeDiceShotsTest {
    @get:Rule val compose = createComposeRule()

    private var diceOnScreen: com.dipash.app.core.design.components.ThemeDiceControl? = null
    @Before fun clean() { ThemeDice.forget() }

    /** A picture saved on the test device: [bright] is a near-white sky (the hardest case for a white die). */
    private fun scene(seed: Int, w: Int, h: Int, bright: Boolean = false): String {
        val f = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "dice-$seed-$w-$bright.png")
        if (!f.exists()) {
            val sky = if (bright) intArrayOf(0xFFFFFFFF.toInt(), 0xFFF6F1E4.toInt(), 0xFFE9D9B8.toInt())
                else intArrayOf(0xFF0E1B2C.toInt(), 0xFF3B5B7A.toInt(), 0xFFE0A15A.toInt())
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), sky, null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            p.shader = null; p.color = 0xFF8A5A2B.toInt(); c.drawCircle(w * (0.3f + 0.1f * (seed % 4)), h * 0.62f, minOf(w, h) * 0.12f, p)
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return f.toURI().toString()
    }

    private fun films(from: Int, n: Int, bright: Boolean = false) = (0 until n).map { i ->
        Title("tt${9100 + from + i}", TitleType.Movie, listOf("Paper Lanterns", "The Long Light", "Harbour Lights", "Glass Rivers", "Small Hours", "Copper Sky")[(from + i) % 6],
            poster = scene(from + i, 200, 300), background = scene(from + i, 720, 960, bright), year = "${1984 + i}", overview = "A quiet story about a long summer.")
    }

    private fun state(bright: Boolean) = HomeUiState(
        feeds = HomeFeeds(loading = false, featured = films(0, 3, bright), trendingMovies = films(10, 8), topRated = films(20, 8), day = LocalDate.of(2026, 9, 30)),
    )

    private fun shot(name: String, start: AppSettings, roll: Boolean, bright: Boolean = false, fontScale: Float = 1f) {
        var settings by mutableStateOf(start)
        compose.setContent {
            DipashTheme(settings.themeMode, settings.accent, journal = settings.journal, journalPalette = settings.journalPalette, look = settings.look) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                    val dice = rememberThemeDice(settings, false,
                        onLook = { l, a -> settings = settings.copy(look = l, accent = a ?: settings.accent, themeMode = l.legacy(), journalPalette = if (settings.journal) JournalPalette.Yours else settings.journalPalette) },
                        onRestoreLook = { l, a, j -> settings = settings.copy(look = l, accent = a, themeMode = l.legacy(), journalPalette = j ?: settings.journalPalette) })
                    diceOnScreen = dice
                    HomeContent(state(bright), PaddingValues(bottom = 80.dp), {}, {}, {}, dice = dice)
                }
            }
        }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        // The tap itself is tested in HomeThemeDiceTest; here the roll is made directly, as pictures still loading can
        // stretch a synthetic tap into a long-press.
        if (roll) { diceOnScreen!!.roll(); repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/dice_$name.png")
    }

    private val dark = AppSettings(look = Look(LookMode.Dark, AppPalette.Obsidian), accent = Accent.Signature)
    private val journal = dark.copy(journal = true, journalPalette = JournalPalette.Ink)

    @Config(qualifiers = "w411dp-h900dp-xhdpi") @Test fun journalBefore() = shot("journal_before", journal, roll = false)
    @Config(qualifiers = "w411dp-h900dp-xhdpi") @Test fun journalAfter() = shot("journal_after", journal, roll = true)
    @Config(qualifiers = "w411dp-h900dp-xhdpi") @Test fun classicBefore() = shot("classic_before", dark, roll = false)
    @Config(qualifiers = "w411dp-h900dp-xhdpi") @Test fun classicAfter() = shot("classic_after", dark, roll = true)
    @Config(qualifiers = "w411dp-h900dp-xhdpi") @Test fun classicBrightCover() = shot("classic_bright_cover", dark, roll = false, bright = true)
    @Config(qualifiers = "w360dp-h740dp-xxhdpi") @Test fun journalSmallLargeText() = shot("journal_360dp_1_3x", journal, roll = false, fontScale = 1.3f)
    @Config(qualifiers = "w360dp-h740dp-xxhdpi") @Test fun classicSmallLargeText() = shot("classic_360dp_1_3x", dark, roll = true, bright = true, fontScale = 1.3f)
}
