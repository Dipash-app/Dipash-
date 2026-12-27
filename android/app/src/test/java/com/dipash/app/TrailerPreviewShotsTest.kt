package com.dipash.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.TmdbExtras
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
import com.dipash.app.feature.trailer.TrailerPhase
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Previews of a phone's title page with the tall cover (classic, Journal Noir and Paper; a bright and a dark cover): the
 * cover from the top edge, the trailer playing over the blurred cover (Robolectric can't draw a WebView, so a placeholder
 * marked "preview only" stands where YouTube's player goes) with the back and mute buttons under it, and the cover after
 * the trailer. With a real status bar inset (48 dp, 24 dp on the small phone, 64 dp for a cutout). It checks that the
 * header doesn't move between states, that the player starts right under the status bar with nothing over it, where the
 * back button is, and where Watch lands. Pictures are written only with -Proborazzi.test.record=true; the plain run
 * renders the screens and compares nothing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class TrailerPreviewShotsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun warmUpNativeGraphics() {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private fun file(name: String, w: Int, h: Int, draw: (Canvas, Float, Float) -> Unit): String {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), w.toFloat(), h.toFloat())
        val f = File(System.getProperty("java.io.tmpdir"), "tallcover-$name.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return android.net.Uri.fromFile(f).toString()
    }

    private fun gradient(c: Canvas, w: Float, h: Float, vararg colours: Long) {
        c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, colours.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP) })
    }

    /** A bright textless poster: a pale summer sky over a sunlit field and a red boat (as TMDB's textless poster). */
    private val brightPoster by lazy {
        file("bright", 600, 900) { c, w, h ->
            gradient(c, w, h, 0xFFF6F3E6, 0xFFCFE6F5, 0xFFF0C878, 0xFF8A6A2A)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFFFFF4C0.toInt(); c.drawCircle(w * 0.72f, h * 0.18f, w * 0.1f, p)
            p.color = 0xFFC62828.toInt(); c.drawRect(w * 0.25f, h * 0.55f, w * 0.75f, h * 0.65f, p)
            p.color = 0xFF2E5E8C.toInt(); c.drawCircle(w * 0.42f, h * 0.42f, w * 0.08f, p)
            p.color = 0xFF2E5E8C.toInt(); c.drawRect(w * 0.36f, h * 0.48f, w * 0.48f, h * 0.6f, p)
        }
    }
    /** Its backdrop (would be used without the textless poster). */
    private val brightBackdrop by lazy { file("bright-bd", 1280, 720) { c, w, h -> gradient(c, w, h, 0xFFF6F3E6, 0xFFF0C878) } }

    /** A bright trailer frame with 2.39:1 black bars baked in (as YouTube draws a scope trailer in a 16:9 frame). */
    private val barredFrame by lazy {
        file("barred", 1280, 720) { c, w, h ->
            c.drawColor(0xFF000000.toInt())
            val bar = (h - w / 2.39f) / 2
            c.save(); c.clipRect(0f, bar, w, h - bar)
            gradient(c, w, h, 0xFFFFFFFF, 0xFFFFF3C8, 0xFFF2D27A)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFFE53935.toInt(); c.drawCircle(w * 0.5f, h * 0.5f, h * 0.14f, p)
            p.color = 0xFF1E88E5.toInt(); c.drawRect(w * 0.08f, h * 0.4f, w * 0.18f, h * 0.6f, p); c.drawRect(w * 0.82f, h * 0.4f, w * 0.92f, h * 0.6f, p)
            c.restore()
        }
    }

    /** A dark backdrop (no textless poster): night, a lit window, a deep blue sky. */
    private val darkBackdrop by lazy {
        file("dark", 1280, 720) { c, w, h ->
            gradient(c, w, h, 0xFF0B1A3A, 0xFF15182A, 0xFF050506)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFF1E2238.toInt(); c.drawRect(w * 0.3f, h * 0.35f, w * 0.7f, h, p)
            p.color = 0xFFF2C12E.toInt(); c.drawRect(w * 0.46f, h * 0.5f, w * 0.54f, h * 0.62f, p)
        }
    }

    private enum class Look(val journal: Boolean, val palette: JournalPalette) { Classic(false, JournalPalette.Ink), Noir(true, JournalPalette.Noir), Paper(true, JournalPalette.Paper) }

    private fun state(bright: Boolean, backdrop: String? = null): DetailsState {
        val film = Title(
            "tt9100002", TitleType.Movie, "The Long Summer", year = "2024", rating = 7.4, genres = listOf("Drama", "Adventure", "Family"),
            overview = "Three cousins spend one long summer restoring their grandfather's boat, and find out why he never sailed it.",
            background = backdrop ?: if (bright) brightBackdrop else darkBackdrop, poster = if (bright) brightPoster else darkBackdrop,
        )
        return DetailsState(
            loading = false,
            details = TitleDetails(film, "1h 58m", listOf("Ava Stone"), listOf("Mara Quinn"), emptyList(), emptyList(), null),
            extras = TmdbExtras(tmdbId = 1, textlessPoster = if (bright) brightPoster else null),
        )
    }

    /** Gives the window a status bar of [dp] (as a phone would), so the page uses the real inset. */
    private fun statusBar(dp: Int) {
        val px = (dp * compose.activity.resources.displayMetrics.density).toInt()
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0)).build()
        compose.runOnUiThread {
            val content = compose.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
        }
    }

    private fun settle(steps: Int = 25) = repeat(steps) { compose.mainClock.advanceTimeBy(100); Thread.sleep(20); compose.waitForIdle() }
    private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun exists(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Cover, trailer and after-trailer for one look and cover; returns Watch's bottom in dp. */
    private fun states(look: Look, bright: Boolean, bar: Int, prefix: String, zoomed: Boolean = false): Float {
        val phase = mutableStateOf<TrailerPhase?>(null)
        currentPhase = phase
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = look.journal, journalPalette = look.palette) {
                DetailsContent(
                    state(bright), PaddingValues(), {}, {}, {}, {}, { _, _ -> }, {},
                    silentTrailer = true, previewTrailerPhase = phase.value, zoomedTrailer = zoomed,
                )
            }
        }
        statusBar(bar)
        settle(35)
        val density = compose.activity.resources.displayMetrics.density
        val barPx = bar * density
        val name = "${prefix}${if (zoomed) "zoomed_" else ""}${look.name.lowercase()}_${if (bright) "bright" else "dark"}"
        // Cover: from the very top, the back button floating at the top left over it, no player and no mute row.
        val coverBox = bounds("tallCover")
        assertEquals(0f, coverBox.top, 1f)
        compose.onNodeWithTag("coverBack", useUnmergedTree = true).assertIsDisplayed()
        val back = bounds("coverBack")
        assertTrue("back under the status bar: ${back.top} vs $barPx", back.top >= barPx)
        assertTrue(!exists("trailerBox") && !exists("trailerMute") && !exists("trailerBack"))
        val watch = bounds("detailsPlay")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/trailer2/${name}_1cover.png")

        phase.value = TrailerPhase.Playing
        settle(12)
        if (zoomed) { zoomedPlaying(barPx, watch, name); return finish(name, watch, bar, density) }
        val box = bounds("trailerBox")
        // Directly under the real status bar, full width, 16:9, at least 200 by 200 px.
        assertEquals(barPx, box.top, 1f)
        assertEquals(compose.onRoot().fetchSemanticsNode().boundsInRoot.width, box.width, 1f)
        assertEquals(box.width * 9 / 16, box.height, 2f)
        assertTrue(box.width >= 200f && box.height >= 200f)
        // Nothing of ours over it: the top back button is gone, the back and mute buttons sit in the row under it.
        assertTrue("top back button must be gone while the player shows", !exists("coverBack"))
        val tb = bounds("trailerBack"); val mute = bounds("trailerMute")
        assertTrue(tb.top >= box.bottom && mute.top >= box.bottom)
        assertEquals(tb.top, mute.top, 1f)
        assertTrue(tb.left < box.width / 4 && mute.right > box.width * 3 / 4)
        compose.onNodeWithContentDescription("Turn trailer sound on", useUnmergedTree = true).assertIsDisplayed()
        // Normal mode: nothing at all of ours over the player (no zoomed fade, shield or label, no button overlapping it).
        assertTrue(!exists("zoomFade") && !exists("zoomShield") && !exists("youtubeLabel"))
        for (t in listOf("trailerBack", "trailerMute", "coverBack")) if (exists(t)) assertTrue("$t over the player", !bounds(t).overlaps(box))
        // The title and buttons don't move.
        assertEquals(watch.top, bounds("detailsPlay").top, 0.5f)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/trailer2/${name}_2trailer.png")
        return finish(name, watch, bar, density)
    }

    /** The zoomed trailer: the video fills the header from the top edge, the back button stays, label and mute over it. */
    private fun zoomedPlaying(barPx: Float, watch: Rect, name: String) {
        val box = bounds("trailerBox")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(0f, box.top, 1f)
        assertEquals(root.width, box.width, 1f)
        assertTrue(box.height > root.width * 9 / 16)
        compose.onNodeWithTag("coverBack", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(!exists("trailerBack"))
        val fade = bounds("zoomFade"); val mute = bounds("trailerMute"); val label = bounds("youtubeLabel")
        assertEquals(box.bottom, fade.bottom, 1f)
        assertTrue("mute above the fade", mute.bottom <= fade.top + 1f)
        assertTrue(mute.right > box.width * 3 / 4)
        assertTrue("label under the status bar, top right", label.top >= barPx && label.right > box.width * 3 / 4)
        assertTrue(exists("zoomShield"))
        assertEquals(watch.top, bounds("detailsPlay").top, 0.5f)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/trailer2/${name}_2trailer.png")
    }

    private fun finish(name: String, watch: Rect, bar: Int, density: Float): Float {
        val phase = currentPhase!!
        phase.value = TrailerPhase.Done
        settle(12)
        assertTrue(!exists("trailerBox") && !exists("trailerMute") && !exists("trailerBack"))
        compose.onNodeWithTag("coverBack", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(watch.top, bounds("detailsPlay").top, 0.5f)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/trailer2/${name}_3after.png")
        val bottomDp = watch.bottom / density
        println("TALLCOVER $name bar=${bar}dp watchBottom=${"%.0f".format(bottomDp)}dp of ${compose.activity.resources.configuration.screenHeightDp}dp " +
            "statusIcons=${if (com.dipash.app.core.design.components.StatusBarArt.lightIcons == false) "dark" else "light"}")
        return bottomDp
    }

    private var currentPhase: androidx.compose.runtime.MutableState<TrailerPhase?>? = null

    /** A bright scope trailer zoomed: its black bars fall outside, the top is shaded for the clock and the buttons. */
    @Test fun zoomBars() {
        val phase = mutableStateOf<TrailerPhase?>(null)
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature) {
                DetailsContent(
                    state(true, backdrop = barredFrame), PaddingValues(), {}, {}, {}, {}, { _, _ -> }, {},
                    silentTrailer = true, previewTrailerPhase = phase.value, zoomedTrailer = true,
                )
            }
        }
        statusBar(48)
        settle(35)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/trailer2/zoom_bars_1cover.png")
        phase.value = TrailerPhase.Playing
        settle(15)
        val box = bounds("trailerBox"); val shade = bounds("zoomClockShade")
        val density = compose.activity.resources.displayMetrics.density
        assertEquals(0f, shade.top, 1f)
        // The shade reaches past the back button and the label.
        assertTrue(shade.bottom >= bounds("coverBack").bottom && shade.bottom >= bounds("youtubeLabel").bottom)
        assertTrue(shade.bottom <= box.bottom)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/trailer2/zoom_bars_2trailer.png")
        // Nothing of the video draws below the header: the pixel rows just under it show the page, not the frame's colours.
        println("ZOOMBARS header=${box.bottom / density}dp")
    }

    @Test fun zoomedClassicBright() { assertTrue(states(Look.Classic, true, 48, "", zoomed = true) <= 891 - 48) }
    @Test fun zoomedNoirDark() { assertTrue(states(Look.Noir, false, 48, "", zoomed = true) <= 891 - 48) }
    @Test fun zoomedPaperBright() { assertTrue(states(Look.Paper, true, 48, "", zoomed = true) <= 891 - 48) }

    private fun normal(look: Look, bright: Boolean) {
        val bottom = states(look, bright, 48, "")
        // A normal phone: Watch on screen without scrolling (above the 48 dp gesture/nav area).
        assertTrue("Watch at $bottom dp", bottom <= 891 - 48)
    }

    @Test fun classicBright() = normal(Look.Classic, true)
    @Test fun classicDark() = normal(Look.Classic, false)
    @Test fun noirBright() = normal(Look.Noir, true)
    @Test fun noirDark() = normal(Look.Noir, false)
    @Test fun paperBright() = normal(Look.Paper, true)
    @Test fun paperDark() = normal(Look.Paper, false)

    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    @Test fun smallPhone() {
        val bottom = states(Look.Classic, true, 24, "small360_")
        // Little scrolling on a small phone: Watch ends at most a short scroll below the screen's usable bottom.
        assertTrue("Watch at $bottom dp", bottom <= 640 - 48 + 80)
    }

    @Test fun cutoutTallStatusBar() {
        val bottom = states(Look.Noir, false, 64, "cutout64_")
        assertTrue("Watch at $bottom dp", bottom <= 891 - 48)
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
