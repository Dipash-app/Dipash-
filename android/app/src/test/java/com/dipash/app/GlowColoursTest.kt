package com.dipash.app

import androidx.compose.ui.graphics.Color
import com.dipash.app.core.design.AppPalette
import com.dipash.app.core.design.CinemaPalette
import com.dipash.app.core.design.Palettes
import com.dipash.app.core.design.components.ArtworkGlow
import com.dipash.app.core.design.components.GLOW_MIN_CONTRAST
import com.dipash.app.core.design.components.averageGlow
import com.dipash.app.core.design.components.colourOfHsv
import com.dipash.app.core.design.components.glowGuard
import com.dipash.app.core.design.components.glowInk
import com.dipash.app.core.design.components.glowSpots
import com.dipash.app.core.design.components.hsvOf
import com.dipash.app.core.design.components.pickGlow
import com.dipash.app.core.design.components.washTargets
import com.dipash.app.core.design.contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Owner: "In Dipash background glow color always look same faded, dull, and in other app bright glow trickles of the
 * brightest color." The glow now picks the picture's strongest hue and shows it as a rich shade, as strong as the
 * page's words allow.
 */
class GlowColoursTest {
    /** A picture made of [parts] (colour, share of the pixels), 24 x 24 like the real one. */
    private fun picture(vararg parts: Pair<Long, Int>): IntArray {
        val out = ArrayList<Int>()
        parts.forEach { (c, n) -> repeat(n) { out += c.toInt() } }
        check(out.size == 576) { "${out.size} pixels" }
        return out.toIntArray()
    }

    private fun hsv(c: Color) = hsvOf(c)
    private fun hueApart(a: Float, b: Float) = minOf(abs(a - b), 360 - abs(a - b))

    // Like the owner's cover: red, yellow and green clothes, faces, a warm background.
    private val family = picture(0xFFC62828 to 110, 0xFFF2C12E to 110, 0xFF2E8B3E to 110, 0xFFD9A07A to 140, 0xFF5A2E1E to 106)

    @Test fun aManyColouredCoverGlowsInItsStrongestColourNotBrown() {
        val avg = averageGlow(family, 24, 24)!!.top
        val g = pickGlow(family, 24, 24)!!
        val (h, s, _) = hsv(g.top).toList()
        assertTrue("picked ${hsv(g.top).toList()}", s > 0.7f)
        // The old way: the colours averaged into none of them, and duller than the one picked.
        assertTrue("average ${hsv(avg).toList()}", listOf(0f, 45f, 132f).all { hueApart(hsv(avg)[0], it) > 10f } && hsv(avg)[1] < s)
        // One of the clothes' colours, not the skin or the brown.
        assertTrue("hue $h", listOf(0f, 45f, 132f).any { hueApart(h, it) < 12f })
        assertTrue("second colour is another hue", hueApart(h, hsv(g.bottom)[0]) >= 45f)
    }

    @Test fun skinDoesNotWinOverAClearColour() {
        val g = pickGlow(picture(0xFFD9A07A to 380, 0xFF1E5BC8 to 120, 0xFF202020 to 76), 24, 24)!!
        assertTrue("picked ${hsv(g.top).toList()}", hueApart(hsv(g.top)[0], 218f) < 15f)
    }

    @Test fun oneColourCoverUsesItTwice() {
        val g = pickGlow(picture(0xFF1478C8 to 300, 0xFF0B3D91 to 200, 0xFF050505 to 76), 24, 24)!!
        assertTrue(hueApart(hsv(g.top)[0], hsv(g.bottom)[0]) < 45f)
    }

    @Test fun aSmallSecondColourIsIgnored() {
        val g = pickGlow(picture(0xFFC62828 to 400, 0xFF1E5BC8 to 8, 0xFF101010 to 168), 24, 24)!!
        assertEquals(g.top, g.bottom)
    }

    @Test fun blackAndWhiteStaysNeutral() {
        val grey = picture(0xFFE0E0E0 to 150, 0xFF7A7A7A to 200, 0xFF2A2A2A to 150, 0xFF101010 to 76)
        val g = pickGlow(grey, 24, 24)!!
        listOf(true, false).forEach { dark ->
            val (t, b) = washTargets(Color.Black, g, dark)
            assertTrue("dark=$dark: ${hsv(t).toList()} ${hsv(b).toList()}", hsv(t)[1] <= 0.1f && hsv(b)[1] <= 0.1f)
        }
    }

    @Test fun nothingToPickGivesNoGlow() {
        assertEquals(null, pickGlow(IntArray(576) { 0xFF000000.toInt() }, 24, 24))
    }

    private val hues = (0 until 360 step 30).map { colourOfHsv(it.toFloat(), 0.8f, 0.8f) }
    private val covers = hues.map { ArtworkGlow(it, colourOfHsv(hsv(it)[0] + 120f, 0.7f, 0.5f)) } +
        ArtworkGlow(Color(0xFF8F5443), Color(0xFF50291D)) + ArtworkGlow(Color(0xFF8A8A8A), Color(0xFF3A3A3A))

    private fun within(x: Float, lo: Float, hi: Float) = x >= lo - 0.01f && x <= hi + 0.01f

    @Test fun darkPagesGetRichShadesAndLightPagesClearOnes() = covers.dropLast(1).forEach { g ->
        val (t, b) = washTargets(Color.Black, g, dark = true)
        assertTrue("top ${hsv(t).toList()}", within(hsv(t)[1], 0.75f, 0.95f) && within(hsv(t)[2], 0.50f, 0.62f))
        assertTrue("bottom ${hsv(b).toList()}", within(hsv(b)[1], 0.70f, 0.95f) && within(hsv(b)[2], 0.32f, 0.46f))
        val (lt, lb) = washTargets(Color.White, g, dark = false)
        listOf(lt, lb).forEach { assertTrue("light ${hsv(it).toList()}", within(hsv(it)[1], 0.70f, 0.90f) && within(hsv(it)[2], 0.70f, 0.85f)) }
    }

    @Test fun hsvRoundTrips() = listOf(Color(0xFFC62828), Color(0xFF2E8B3E), Color(0xFF1478C8), Color(0xFFF2C12E)).forEach { c ->
        val (h, s, v) = hsv(c).toList()
        val back = colourOfHsv(h, s, v)
        assertTrue("$c -> $back", abs(back.red - c.red) < 0.01f && abs(back.green - c.green) < 0.01f && abs(back.blue - c.blue) < 0.01f)
    }

    // ---------- The readability guard ----------

    private val pages: List<CinemaPalette> = listOf(Palettes.Journal, Palettes.JournalPaper, Palettes.JournalNoir) +
        AppPalette.entries.flatMap { listOfNotNull(it.darkVariant, it.lightVariant) }

    /** The words the guard protects: the main text and the second text (leaned, as over a glow). */
    private fun inks(p: CinemaPalette) = listOf(p.text, glowInk(p.textSecondary, p.text))

    @Test fun everyPageReadsOnTheGlowsBrightestSpot() = pages.forEach { p ->
        listOf(false, true).forEach { editorial ->
            covers.forEach { g ->
                listOf(null, p.accent).forEach { theme ->
                    val (t, b) = washTargets(p.background, g, p.dark, theme)
                    val guard = glowGuard(p.background, t, b, p.dark, editorial, inks(p))
                    val plain = inks(p).minOf { contrast(it, p.background) }
                    assertTrue("${p.background} cover ${g.top}: strength ${guard.strength}", guard.strength in 0f..1f && guard.bottomStrength in 0f..1f)
                    // Checked again here from the spots, not trusted from the guard.
                    val worst = glowSpots(p.background, t, b, p.dark, editorial, guard.strength, guard.bottomStrength).minOf { spot -> inks(p).minOf { contrast(it, spot) } }
                    assertTrue("${p.background} cover ${g.top}: worst ${"%.2f".format(worst)}", worst >= minOf(GLOW_MIN_CONTRAST, plain) - 1e-6)
                }
            }
        }
    }

    @Test fun deepColoursKeepMostOfTheGlowAndYellowIsToneddown() {
        val ink = Palettes.Journal
        fun strength(g: ArtworkGlow) = washTargets(ink.background, g, true).let { (t, b) -> glowGuard(ink.background, t, b, true, true, inks(ink)).strength }
        val red = strength(ArtworkGlow(Color(0xFFC62828), Color(0xFF2E8B3E)))
        val blue = strength(ArtworkGlow(Color(0xFF1478C8), Color(0xFF0E8C8C)))
        val yellow = strength(ArtworkGlow(Color(0xFFF4C20D), Color(0xFFB98500)))
        assertTrue("red $red, blue $blue", red >= 0.7f && blue >= 0.7f)
        assertTrue("yellow $yellow", yellow < red)
    }

    @Test fun quieterWordsLeanAThirdOfTheWayToTheText() {
        val leaned = glowInk(Color(0xFFAAA69E), Color(0xFFE9E4DB))
        assertEquals(androidx.compose.ui.graphics.lerp(Color(0xFFAAA69E), Color(0xFFE9E4DB), 0.35f), leaned)
        assertTrue(contrast(leaned, Color.Black) > contrast(Color(0xFFAAA69E), Color.Black))
    }

    @Test fun theGlowIsBrighterThanTheOldWash() {
        // The owner's page measured about (80,42,29): the new shade of the same cover is far richer.
        val g = pickGlow(family, 24, 24)!!
        val (t, _) = washTargets(Palettes.JournalNoir.background, g, dark = true)
        assertTrue("${hsv(t).toList()}", hsv(t)[1] >= 0.75f && hsv(t)[2] >= 0.5f)
        assertTrue(hsv(Color(80, 42, 29))[2] < 0.35f)
    }
}
