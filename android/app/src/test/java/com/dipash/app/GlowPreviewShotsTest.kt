package com.dipash.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.design.Accent
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Previews of the artwork glow on the real Journal title page: five drawn covers (many colours, blue, yellow, very
 * dark, black and white) in Ink, Paper and Noir. Pictures are written only with -Proborazzi.test.record=true; the plain
 * run renders the pages and compares nothing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class GlowPreviewShotsTest {
    @get:Rule val compose = createComposeRule()

    @Before fun warmUpNativeGraphics() {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    /** Each cover as the 24-pixel copy the glow reads. */
    private val small = HashMap<String, Bitmap>()

    private fun cover(name: String, draw: (Canvas, Float, Float) -> Unit): String {
        val w = 1280; val h = 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), w.toFloat(), h.toFloat())
        small[name] = Bitmap.createScaledBitmap(bmp, 24, 24, true)
        val f = File(System.getProperty("java.io.tmpdir"), "glow-cover-$name.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return android.net.Uri.fromFile(f).toString()
    }

    private fun gradient(c: Canvas, w: Float, h: Float, vararg colours: Long) {
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, colours.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w, h, p)
    }

    /** Like the owner's cover: a family in red, yellow and green clothes, faces, a warm light behind them. */
    private val multi by lazy {
        cover("multi") { c, w, h ->
            gradient(c, w, h, 0xFFE9C9A0, 0xFFC98A5A, 0xFF5A2E1E)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val clothes = listOf(0xFFC62828, 0xFFF2C12E, 0xFF2E8B3E, 0xFFD81B60, 0xFFF57C00, 0xFF1B7A3A)
            clothes.forEachIndexed { i, col ->
                val x = w * (0.08f + i * 0.15f)
                p.color = col.toInt(); c.drawRoundRect(x, h * 0.45f, x + w * 0.13f, h, 40f, 40f, p)
                p.color = 0xFFD9A07A.toInt(); c.drawCircle(x + w * 0.065f, h * 0.34f, h * 0.09f, p)
                p.color = 0xFF1E140F.toInt(); c.drawArc(x + w * 0.065f - h * 0.09f, h * 0.25f, x + w * 0.065f + h * 0.09f, h * 0.43f, 180f, 180f, true, p)
            }
        }
    }
    private val blue by lazy { cover("blue") { c, w, h -> gradient(c, w, h, 0xFF0B3D91, 0xFF1478C8, 0xFF0E8C8C) } }
    private val yellow by lazy {
        cover("yellow") { c, w, h ->
            gradient(c, w, h, 0xFFFFE45C, 0xFFF4C20D, 0xFFB98500)
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A2A00.toInt() }.let { c.drawCircle(w * 0.7f, h * 0.55f, h * 0.2f, it) }
        }
    }
    private val dark by lazy {
        cover("dark") { c, w, h ->
            gradient(c, w, h, 0xFF0A0C14, 0xFF15182A, 0xFF050506)
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A1C12.toInt() }.let { c.drawCircle(w * 0.35f, h * 0.5f, h * 0.22f, it) }
        }
    }
    private val mono by lazy {
        cover("mono") { c, w, h ->
            gradient(c, w, h, 0xFFE0E0E0, 0xFF7A7A7A, 0xFF101010)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFF2A2A2A.toInt(); c.drawRect(w * 0.2f, h * 0.35f, w * 0.4f, h, p)
            p.color = 0xFFF5F5F5.toInt(); c.drawCircle(w * 0.7f, h * 0.3f, h * 0.12f, p)
        }
    }

    private val film = Title(
        "tt9100001", TitleType.Movie, "The Great Family", year = "2023", rating = 6.1, genres = listOf("Comedy", "Drama", "Family"),
        overview = "A small-town singer finds out he was adopted, and the family that raised him has to decide what that means. " +
            "Weddings, rivalries and one long summer follow.",
    )

    private fun all(palette: JournalPalette) {
        val covers = listOf(multi to "multi", blue to "blue", yellow to "yellow", dark to "dark", mono to "mono")
        // One window for the five covers (a test can set its content once); each cover replaces the last.
        val current = androidx.compose.runtime.mutableStateOf(covers.first().first)
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true, journalPalette = palette) {
                androidx.compose.runtime.key(current.value) {
                    com.dipash.app.feature.details.DetailsContent(
                        com.dipash.app.feature.details.DetailsState(loading = false, details = com.dipash.app.core.model.TitleDetails(
                            film.copy(background = current.value, poster = current.value), "2h 49m", listOf("Ava Stone"), listOf("Mara Quinn"), emptyList(), emptyList(), null)),
                        PaddingValues(), {}, {}, {}, {}, { _, _ -> }, {},
                    )
                }
            }
        }
        covers.forEach { (c, n) ->
            current.value = c
            // Lets Coil load the drawn picture on its own threads and the colours settle.
            repeat(30) { compose.mainClock.advanceTimeBy(100); Thread.sleep(20); compose.waitForIdle() }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/glow/${n}_${palette.name.lowercase()}.png")
            report(n, palette)
        }
    }

    /** The readability guard's verdict for a cover on a palette, printed with the previews. */
    private fun report(name: String, palette: JournalPalette) {
        val p = com.dipash.app.core.design.journalPaletteFor(palette)!!
        val glow = com.dipash.app.core.design.components.glowColors(small.getValue(name)) ?: return println("GLOW $name ${palette.name}: no glow")
        val (top, bottom) = com.dipash.app.core.design.components.washTargets(p.background, glow, p.dark)
        val ink = com.dipash.app.core.design.components.glowInk(p.textSecondary, p.text)
        val brass = com.dipash.app.core.design.components.glowInk(p.accent, p.text)
        val g = com.dipash.app.core.design.components.glowGuard(p.background, top, bottom, p.dark, editorial = true, inks = listOf(p.text, ink))
        val spots = com.dipash.app.core.design.components.glowSpots(p.background, top, bottom, p.dark, true, g.strength, g.bottomStrength)
        val brassWorst = spots.minOf { com.dipash.app.core.design.contrast(brass, it) }
        fun hex(c: androidx.compose.ui.graphics.Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)
        println("GLOW $name ${palette.name}: picked ${hex(glow.top)}/${hex(glow.bottom)} shades ${hex(top)}/${hex(bottom)} strength ${g.strength}/${g.bottomStrength} worst ${"%.2f".format(g.worstContrast)} brass ${"%.2f".format(brassWorst)}")
    }

    @Test fun ink() = all(JournalPalette.Ink)
    @Test fun paper() = all(JournalPalette.Paper)
    @Test fun noir() = all(JournalPalette.Noir)
}
