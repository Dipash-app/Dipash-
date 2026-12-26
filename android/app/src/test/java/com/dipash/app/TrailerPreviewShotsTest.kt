package com.dipash.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.details.DetailsContent
import com.dipash.app.feature.details.DetailsState
import com.dipash.app.feature.trailer.SilentTrailerMode
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Previews of the silent trailer on a phone's title page, classic and Journal: the still in the 16:9 box under the back
 * button, and the box while the trailer plays with the mute button under it. Robolectric can't draw a WebView, so the
 * playing previews show a placeholder marked "preview only" where YouTube's player goes. Plus the setting's row.
 * Pictures are written only with -Proborazzi.test.record=true; the plain run renders the screens and compares nothing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class TrailerPreviewShotsTest {
    @get:Rule val compose = createComposeRule()

    @Before fun warmUpNativeGraphics() {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private val cover by lazy {
        val w = 1280; val h = 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0xFF0B3D91.toInt(), 0xFF1478C8.toInt(), 0xFFE0A040.toInt()), null, Shader.TileMode.CLAMP)
        })
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFF14161C.toInt(); c.drawRect(w * 0.1f, h * 0.55f, w * 0.9f, h.toFloat(), p)
        p.color = 0xFFF2C12E.toInt(); c.drawCircle(w * 0.72f, h * 0.3f, h * 0.12f, p)
        val f = File(System.getProperty("java.io.tmpdir"), "trailer-cover.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        android.net.Uri.fromFile(f).toString()
    }

    private val film by lazy {
        Title(
            "tt9100002", TitleType.Movie, "The Long Summer", year = "2024", rating = 7.4, genres = listOf("Drama", "Adventure", "Family"),
            overview = "Three cousins spend one long summer restoring their grandfather's boat, and find out why he never sailed it.",
            background = cover, poster = cover,
        )
    }

    private fun page(journal: Boolean, playing: Boolean, name: String) {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = journal, journalPalette = JournalPalette.Ink) {
                DetailsContent(
                    DetailsState(loading = false, details = TitleDetails(film, "1h 58m", listOf("Ava Stone"), listOf("Mara Quinn"), emptyList(), emptyList(), null)),
                    PaddingValues(), {}, {}, {}, {}, { _, _ -> }, {},
                    silentTrailer = true, previewTrailerPlaying = playing,
                )
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); Thread.sleep(20); compose.waitForIdle() }
        compose.onNodeWithTag("trailerBox").assertIsDisplayed()
        // YouTube's minimum: 200 by 200 px (here 822 by 462 px).
        val box = compose.onNodeWithTag("trailerBox").fetchSemanticsNode().boundsInRoot
        assertTrue(box.width >= 200f && box.height >= 200f)
        if (playing) {
            val mute = compose.onNodeWithTag("trailerMute", useUnmergedTree = true)
            mute.assertIsDisplayed()
            // Below the player, never over it.
            val m = mute.fetchSemanticsNode().boundsInRoot
            assertTrue("mute button ${m.top} must start below the player ${box.bottom}", m.top >= box.bottom)
            assertTrue(m.right > box.right - 200f)
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/trailer/$name.png")
    }

    @Test fun classicStill() = page(journal = false, playing = false, "classic_still")
    @Test fun classicPlaying() = page(journal = false, playing = true, "classic_playing")
    @Test fun journalStill() = page(journal = true, playing = false, "journal_still")
    @Test fun journalPlaying() = page(journal = true, playing = true, "journal_playing")

    @Test fun muteButtonSaysWhatItDoes() {
        page(journal = false, playing = true, "classic_playing_label")
        // Starts muted, so the button offers to turn the sound on.
        compose.onNodeWithContentDescription("Turn trailer sound on", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun settingRow() {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature) {
                Box(Modifier.background(MaterialTheme.colorScheme.surface)) {
                    com.dipash.app.feature.settings.SilentTrailerRow(SilentTrailerMode.WifiOnly) {}
                }
            }
        }
        compose.waitForIdle()
        assertTrue(com.dipash.app.feature.settings.SILENT_TRAILER_NOTE.contains("When a trailer plays by itself, YouTube receives viewing data as the page opens."))
        compose.onNodeWithTag("silentTrailerSetting").captureRoboImage("build/outputs/roborazzi/trailer/setting_row.png")
    }
}
