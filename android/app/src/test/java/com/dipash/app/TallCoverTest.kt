package com.dipash.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.design.contrast
import com.dipash.app.feature.details.TallCover
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's tall cover: where things go, which picture, the fade's readability guard and the status bar icons. */
class TallCoverTest {
    @Test fun onlyUprightPhones() {
        assertTrue(TallCover.applies(tv = false, widthDp = 411, heightDp = 891))
        assertTrue(TallCover.applies(false, 360, 640))
        assertFalse(TallCover.applies(true, 411, 891)) // TV
        assertFalse(TallCover.applies(false, 800, 1280)) // tablet
        assertFalse(TallCover.applies(false, 891, 411)) // landscape
        assertFalse(TallCover.applies(false, 560, 500)) // small landscape window
    }

    @Test fun headerFitsThePlayerAndButtonsInEveryStatusBar() {
        for (w in listOf(360f, 393f, 411f, 600f)) for (bar in listOf(0f, 24f, 48f, 64f, 120f)) {
            val l = TallCover.layout(w, bar)
            assertEquals(w * TallCover.HEIGHT, l.coverDp, 0.01f)
            assertTrue("cover about 1.0-1.1 times the width", l.coverDp / w in 1.0f..1.1f)
            // The player directly under the real status bar (no gap), then the back/mute row, all inside the first item.
            assertEquals(bar, l.playerTopDp, 0.01f)
            assertEquals(w * 9 / 16, l.playerDp, 0.01f)
            assertTrue(l.itemDp >= l.playerDp + TallCover.BUTTON_ROW_DP - 0.01f)
            // The title starts on the end of the fade, never higher.
            assertTrue(l.textFrom >= TallCover.TEXT_FROM_MIN - 0.001f)
        }
        // A normal phone: the title starts 80% down the cover.
        assertEquals(0.80f, TallCover.layout(411f, 48f).textFrom, 0.001f)
    }

    @Test fun picksTextlessPosterThenBackdropThenPoster() {
        assertEquals(TallCover.Pick("t", true), TallCover.pick("t", "b", "p"))
        assertEquals(TallCover.Pick("b", false), TallCover.pick(null, "b", "p"))
        assertEquals(TallCover.Pick("p", true), TallCover.pick(null, null, "p"))
        assertEquals(TallCover.Pick(null, true), TallCover.pick(null, null, null))
    }

    @Test fun cropWindow() {
        // A 2:3 poster in a 1 by 1.08 box: full width, 72% of its height, kept toward the top.
        val p = TallCover.window(200, 300, 1f, 1.08f, TallCover.POSTER_BIAS)
        assertEquals(0f, p[0], 0.001f); assertEquals(1f, p[2], 0.001f)
        assertEquals(0.72f, p[3] - p[1], 0.001f)
        assertEquals(0.07f, p[1], 0.001f)
        // A 16:9 backdrop: full height, the middle of its width.
        val b = TallCover.window(1280, 720, 1f, 1.08f, 0f)
        assertEquals(0f, b[1], 0.001f); assertEquals(1f, b[3], 0.001f)
        assertEquals(0.5f, (b[0] + b[2]) / 2, 0.001f)
        assertEquals(0.5208f, b[2] - b[0], 0.001f)
    }

    @Test fun fadeIsLongAndSmooth() {
        assertEquals(1f, TallCover.alpha(0.2f, 1f), 0f)
        assertEquals(0f, TallCover.alpha(1f, 1f), 0f)
        assertEquals(0.5f, TallCover.alpha(1f - TallCover.FADE_LENGTH / 2, 1f), 0.001f)
        // No step anywhere (no visible line): neighbouring stops differ little.
        val stops = TallCover.stops(1f)
        for (i in 1 until stops.size) assertTrue(stops[i - 1].second.alpha - stops[i].second.alpha < 0.08f)
        assertTrue(TallCover.FADE_LENGTH >= 0.5f)
    }

    private fun solid(c: Color, w: Int = 6, h: Int = 7) = IntArray(w * h) { c.toArgb() }

    /** Every look's page and words, with the cover's brightest or darkest possible colours on the end of the fade. */
    @Test fun wordsOnTheFadeReadAt45To1() {
        val looks = buildList {
            add(Triple("classic dark", Color(0xFF0B0B0F), listOf(Color.White, Color(0xFFB3B3B3))))
            for (p in JournalPalette.entries) {
                val pal = com.dipash.app.core.design.journalPaletteFor(p) ?: continue
                add(Triple(p.name, pal.background, listOf(pal.text, com.dipash.app.core.design.components.glowInk(pal.textSecondary, pal.text))))
            }
        }
        val covers = listOf(Color.White, Color.Black, Color(0xFFFFE45C), Color(0xFF1478C8), Color(0xFFC62828))
        for ((name, bg, inks) in looks) {
            // A bright glow spot near the page's own colour, as the glow guard leaves it.
            val behind = listOf(bg, com.dipash.app.core.design.components.mixSrgb(bg, Color(0xFF7A3AC8), 0.18f))
                .filter { b -> inks.all { contrast(it, b) >= 4.5 } }.ifEmpty { listOf(bg) }
            for (cover in covers) for (bar in listOf(24f, 48f)) {
                val l = TallCover.layout(411f, bar)
                val px = solid(cover)
                val fade = TallCover.guard(px, 6, 7, l.textFrom, behind, inks)
                val need = minOf(4.5, behind.minOf { b -> inks.minOf { contrast(it, b) } })
                assertTrue("$name on ${cover}: ${fade.worstContrast}", fade.worstContrast >= need - 1e-6)
                assertTrue(fade.end in l.textFrom..1f)
                // Check it independently, row by row, sharp and darker.
                for (row in 0 until 7) {
                    val y = (row + 0.5f) / 7
                    if (y < l.textFrom) continue
                    val a = TallCover.alpha(y, fade.end)
                    for (c in listOf(cover, TallCover.darker(cover))) for (b in behind) {
                        val mix = Color(b.red + (c.red - b.red) * a, b.green + (c.green - b.green) * a, b.blue + (c.blue - b.blue) * a)
                        for (ink in inks) assertTrue("$name ink on $c at $y", contrast(ink, mix) >= need - 1e-6)
                    }
                }
            }
        }
    }

    @Test fun aDarkCoverKeepsTheWholeFadeOnADarkPage() {
        val l = TallCover.layout(411f, 48f)
        val fade = TallCover.guard(solid(Color(0xFF101014)), 6, 7, l.textFrom, listOf(Color(0xFF0B0B0F)), listOf(Color.White))
        assertEquals(1f, fade.end, 0.001f)
    }

    @Test fun statusBarIconsFollowTheCoversTop() {
        val sky = IntArray(4 * 10) { i -> if (i < 8) Color(0xFFF4F1E8).toArgb() else Color(0xFF101010).toArgb() }
        val top = TallCover.topColour(sky, 4, 10, 0.2f, dimmed = false)!!
        assertFalse("a bright sky gets dark icons", TallCover.lightIcons(top))
        assertTrue(TallCover.lightIcons(TallCover.topColour(IntArray(40) { Color(0xFF203040).toArgb() }, 4, 10, 0.2f, false)!!))
        // Mid grey: whichever reads better (dark icons on the brighter half).
        assertFalse(TallCover.lightIcons(Color(0xFFB0B0B0)))
        assertTrue(TallCover.lightIcons(Color(0xFF606060)))
        // The darker trailer veil can turn them light.
        val bright = TallCover.topColour(IntArray(40) { Color(0xFF999999).toArgb() }, 4, 10, 0.2f, false)!!
        val veiled = TallCover.topColour(IntArray(40) { Color(0xFF999999).toArgb() }, 4, 10, 0.2f, true)!!
        assertFalse(TallCover.lightIcons(bright))
        assertTrue(TallCover.lightIcons(veiled))
        assertNull(TallCover.topColour(IntArray(0), 0, 0, 0.2f, false))
    }

    @Test fun textlessPosterFromTheSameRequest() {
        val root = Json.parseToJsonElement(
            """{"images":{"posters":[
                {"file_path":"/en.jpg","iso_639_1":"en","vote_average":9.0,"vote_count":50},
                {"file_path":"/none.jpg","iso_639_1":null,"vote_average":5.2,"vote_count":3},
                {"file_path":"/xx.jpg","iso_639_1":"xx","vote_average":5.6,"vote_count":2},
                {"file_path":"/none2.jpg","iso_639_1":null,"vote_average":5.6,"vote_count":9}
            ]}}""",
        ).jsonObject
        assertEquals("https://image.tmdb.org/t/p/w780/none2.jpg", Tmdb.textlessPoster(root))
        assertNull(Tmdb.textlessPoster(Json.parseToJsonElement("""{"images":{"posters":[{"file_path":"/en.jpg","iso_639_1":"en"}]}}""").jsonObject))
        assertNull(Tmdb.textlessPoster(Json.parseToJsonElement("""{}""").jsonObject))
    }

    @Test fun zoomedTrailerSizeAndCrop() {
        // Common phones (width, status bar): a 16:9 frame 1.35 times the header's height, centred both ways.
        for ((w, bar) in listOf(360f to 24f, 393f to 48f, 411f to 48f, 430f to 54f, 412f to 32f)) {
            val l = TallCover.layout(w, bar)
            val z = TallCover.zoom(w, l)
            assertEquals(l.headerDp, z.windowH, 0.01f)
            assertEquals(w, z.windowW, 0.01f)
            assertEquals(z.windowH * TallCover.ZOOM_SCALE, z.videoH, 0.01f)
            assertEquals(z.videoH * 16 / 9, z.videoW, 0.01f)
            // Centred: the same cut off left and right, and top and bottom.
            assertEquals(-(z.videoW - w) / 2, z.left, 0.01f)
            assertEquals(-(z.videoH - z.windowH) / 2, z.top, 0.01f)
            assertTrue(z.top < 0f)
            // About half the width shows ("almost half the width gets cut off").
            assertTrue("shows ${w / z.videoW}", w / z.videoW in 0.44f..0.52f)
            // YouTube's black bars for 2.39:1 and 1.85:1 trailers fall outside the window; plain 16:9 has none.
            assertTrue(TallCover.barsOutside(z, TallCover.WIDEST_FILM))
            assertTrue(TallCover.barsOutside(z, 1.85f))
            assertEquals(0f, TallCover.barDp(z.videoW, z.videoH, 16f / 9f), 0.01f)
            assertTrue(TallCover.barDp(z.videoW, z.videoH, 2.39f) > 0f)
            // The mute button sits just above the fade, under the status bar.
            assertTrue(z.muteTopDp + TallCover.MUTE_DP <= z.windowH - z.fadeDp)
            assertTrue(z.muteTopDp > bar)
        }
        // 411 x 891 with a 48 dp bar: an 853 x 480 dp frame in a 411 x 355 window, 221 dp off each side, 62 dp top and bottom.
        val z = TallCover.zoom(411f, TallCover.layout(411f, 48f))
        assertEquals(479.5f, z.videoH, 0.2f)
        assertEquals(852.5f, z.videoW, 0.3f)
        assertEquals(-220.7f, z.left, 0.3f)
        assertEquals(-62.2f, z.top, 0.2f)
        // The old frame (exactly the header's height) left 2.39:1 bars inside the window, behind the clock.
        assertTrue(TallCover.barDp(355.2f * 16 / 9, 355.2f, 2.39f) > 40f)
    }
}
