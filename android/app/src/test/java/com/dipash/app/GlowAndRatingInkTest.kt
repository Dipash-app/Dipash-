package com.dipash.app

import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.ExternalRating
import com.dipash.app.core.data.metadata.RatingSource
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.design.AppPalette
import com.dipash.app.core.design.Palettes
import com.dipash.app.core.design.components.ArtworkGlow
import com.dipash.app.core.design.components.washTargets
import com.dipash.app.core.design.contrast
import com.dipash.app.core.design.journalPaletteFor
import com.dipash.app.feature.details.RatingInk
import com.dipash.app.feature.details.ratingStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.sqrt

/**
 * Owner, after 2.13.12: two dark themes looked alike under the same cover's glow in the Journal, and IMDb's yellow
 * score was faint on light themes.
 */
@RunWith(AndroidJUnit4::class)
class GlowAndRatingInkTest {
    private fun distance(a: Color, b: Color) = sqrt(((a.red - b.red) * (a.red - b.red) + (a.green - b.green) * (a.green - b.green) + (a.blue - b.blue) * (a.blue - b.blue)).toDouble())

    // Covers of different colours: the green of the previews, a warm orange, a cold blue, a grey.
    private val covers = listOf(
        ArtworkGlow(Color(0xFF6FBF9A), Color(0xFF1E4A3C)), ArtworkGlow(Color(0xFFE08A3C), Color(0xFF5A2A12)),
        ArtworkGlow(Color(0xFF4A78C8), Color(0xFF16264A)), ArtworkGlow(Color(0xFF8A8A8A), Color(0xFF3A3A3A)),
    )
    private val forest = AppPalette.Forest.darkVariant!!
    private val violet = AppPalette.Violet.darkVariant!!

    private fun yours(p: com.dipash.app.core.design.CinemaPalette, g: ArtworkGlow) = washTargets(p.background, g, dark = true, themeColour = p.accent)
    private fun before(p: com.dipash.app.core.design.CinemaPalette, g: ArtworkGlow) = washTargets(p.background, g, dark = true)

    @Test fun twoDarkThemesDifferUnderTheSameCover() = covers.forEach { g ->
        val f = yours(forest, g).first; val v = yours(violet, g).first
        val was = distance(before(forest, g).first, before(violet, g).first)
        val now = distance(f, v)
        assertTrue("cover ${g.top}: Forest and Violet tops ${"%.3f".format(now)} apart (was ${"%.3f".format(was)})", now >= 0.08 && now >= was * 3)
    }

    @Test fun theGlowIsStillThere() = covers.forEach { g ->
        listOf(forest, violet).forEach { p ->
            assertTrue("glow over ${p.background}", distance(yours(p, g).first, p.background) >= 0.1)
        }
    }

    /** The words read on the glow's brightest spot at the strength the guard allows, with the theme's colour mixed in. */
    @Test fun textReadsOnTheGuardedGlow() = covers.forEach { g ->
        listOf(forest, violet).forEach { p ->
            val (top, bottom) = yours(p, g)
            val inks = listOf(p.text, com.dipash.app.core.design.components.glowInk(p.textSecondary, p.text))
            val guard = com.dipash.app.core.design.components.glowGuard(p.background, top, bottom, dark = true, editorial = true, inks = inks)
            val worst = com.dipash.app.core.design.components.glowSpots(p.background, top, bottom, true, true, guard.strength, guard.bottomStrength).minOf { s -> inks.minOf { contrast(it, s) } }
            assertTrue("text over the glow: ${"%.2f".format(worst)} at ${guard.strength}", worst >= 4.5)
        }
    }

    @Test fun inkPaperAndNoirAreUnchanged() {
        val ink = Palettes.Journal
        covers.forEach { g -> assertEquals(before(ink, g), washTargets(ink.background, g, dark = true, themeColour = null)) }
    }

    // ---------- Rating numbers ----------

    private val everySource = RatingSource.entries.flatMap { s ->
        // Both sides of the score-dependent colours (Tomatoes fresh/rotten, Metacritic green/yellow/red).
        listOf(95.0, 50.0, 20.0, 8.5).map { ratingStyle(ExternalRating(s, it, it.toString())).valueInk }
    }.distinct()

    private val lightPages = AppPalette.light.map { it.lightVariant!!.background } + journalPaletteFor(JournalPalette.Paper)!!.background

    @Test fun numbersReadOnEveryLightPageEvenUnderTheCoversTint() {
        lightPages.forEach { page ->
            (covers.map { RatingInk.behind(page, it, dark = false) } + page).forEach { behind ->
                everySource.forEach { brand ->
                    val ink = RatingInk.readable(brand, behind)
                    assertTrue("$brand on $behind: ${"%.2f".format(contrast(ink, behind))}", contrast(ink, behind) >= RatingInk.MIN_CONTRAST)
                }
            }
        }
        // IMDb's own badge colour is kept; only its number darkens.
        assertEquals(Color(0xFFF5C518), ratingStyle(ExternalRating(RatingSource.Imdb, 7.3, "7.3")).labelBg)
    }

    @Test fun darkPagesKeepTheBrandColours() {
        (AppPalette.dark.map { it.darkVariant!!.background } + Palettes.Journal.background).forEach { page ->
            everySource.forEach { brand -> assertEquals(brand, RatingInk.readable(brand, RatingInk.behind(page, covers.first(), dark = true))) }
        }
    }
}
