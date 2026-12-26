package com.dipash.app.core.design.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.dipash.app.core.design.contrast
import kotlin.math.abs
import kotlin.math.pow

/*
 * The artwork glow's colours, worked out without any drawing, so each step can be tested on its own:
 *  1. [pickGlow]: the picture's brightest, most colourful hue (and a second one), not its average.
 *  2. [washTargets]: those hues as deep, rich shades for a dark page, or clear light ones for a light page.
 *  3. [glowGuard]: how strong the glow may be so the page's words still read (4.5:1) on its brightest spot.
 *
 * Owner: "In Dipash background glow color always look same faded, dull, and in other app bright glow trickles of the
 * brightest color." Averaging a red, yellow and green cover gave brown; picking by hue keeps the red.
 */

/** Hue (degrees), saturation and value of an sRGB colour given as 0-255 channels. */
internal fun hsvOf(r: Int, g: Int, b: Int): FloatArray {
    val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = (max - min).toFloat()
    val h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return floatArrayOf(h, if (max == 0) 0f else d / max, max / 255f)
}

internal fun hsvOf(c: Color): FloatArray = hsvOf((c.red * 255 + 0.5f).toInt(), (c.green * 255 + 0.5f).toInt(), (c.blue * 255 + 0.5f).toInt())

/** The colour for a hue (degrees), saturation and value. */
internal fun colourOfHsv(h: Float, s: Float, v: Float): Color {
    val c = v * s; val hh = ((h % 360f) + 360f) % 360f / 60f
    val x = c * (1 - abs(hh % 2f - 1))
    val (r, g, b) = when (hh.toInt()) {
        0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
    }
    val m = v - c
    return Color((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
}

/** Hue bins of 15 degrees. */
private const val BINS = 24

/**
 * The picture's glow colours from its pixels (ARGB). Each colourful pixel votes for its hue, the vivid and bright
 * ones most (saturation^1.5 x value^1.2); greys, near-blacks and skin tones (which would pull every family photo to
 * beige) count little or nothing. The winning hue's own average colour is the first colour; the strongest hue at
 * least 45 degrees away is the second if it has a real share of the picture, otherwise the first again. A picture
 * with no colour to speak of (black and white films) keeps the old average, so its glow stays neutral.
 */
fun pickGlow(pixels: IntArray, width: Int, height: Int): ArtworkGlow? {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return null
    val weight = DoubleArray(BINS); val rs = DoubleArray(BINS); val gs = DoubleArray(BINS); val bs = DoubleArray(BINS)
    var total = 0.0
    for (i in 0 until width * height) {
        val p = pixels[i]
        if ((p ushr 24) < 128) continue
        val r = p shr 16 and 0xFF; val g = p shr 8 and 0xFF; val b = p and 0xFF
        val (h, s, v) = hsvOf(r, g, b).let { Triple(it[0], it[1], it[2]) }
        if (s < 0.25f || v < 0.2f) continue
        var w = s.toDouble().pow(1.5) * v.toDouble().pow(1.2)
        if (h in 15f..45f && s < 0.6f) w *= 0.25
        val bin = (h / (360f / BINS)).toInt().coerceIn(0, BINS - 1)
        weight[bin] += w; rs[bin] += r * w; gs[bin] += g * w; bs[bin] += b * w; total += w
    }
    // A few stray tinted pixels don't make a colour picture.
    if (total < width * height * 0.01) return averageGlow(pixels, width, height)
    val smooth = DoubleArray(BINS) { weight[it] + 0.35 * (weight[(it + BINS - 1) % BINS] + weight[(it + 1) % BINS]) }
    fun colour(bin: Int) = Color((rs[bin] / weight[bin]).toInt(), (gs[bin] / weight[bin]).toInt(), (bs[bin] / weight[bin]).toInt())
    val best = (0 until BINS).filter { weight[it] > 0 }.maxBy { smooth[it] }
    fun apart(a: Int, b: Int) = minOf(abs(a - b), BINS - abs(a - b))
    val second = (0 until BINS).filter { weight[it] > 0 && apart(it, best) >= 3 }.maxByOrNull { smooth[it] }
    val other = if (second != null && smooth[second] > 0.12 * smooth[best]) colour(second) else colour(best)
    return ArtworkGlow(colour(best), other)
}

/** The older colours: the upper and lower halves' averages, colourful pixels counting more (near-black/white skipped). */
internal fun averageGlow(pixels: IntArray, width: Int, height: Int): ArtworkGlow? {
    fun avg(rows: IntRange): Color? {
        var r = 0.0; var g = 0.0; var b = 0.0; var n = 0.0
        for (y in rows) for (x in 0 until width) {
            val p = pixels[y * width + x]
            val pr = p shr 16 and 0xFF; val pg = p shr 8 and 0xFF; val pb = p and 0xFF
            val max = maxOf(pr, pg, pb); val min = minOf(pr, pg, pb)
            if (max < 20 || min > 240) continue
            val w = 0.15 + (max - min) / 255.0
            r += pr * w; g += pg * w; b += pb * w; n += w
        }
        if (n == 0.0) return null
        return Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }
    val half = height / 2
    val top = avg(0 until half) ?: avg(0 until height) ?: return null
    val bottom = avg(half until height) ?: top
    return ArtworkGlow(top, bottom)
}

/**
 * The same hue at a set saturation and brightness. A colour with almost no saturation (a grey from a black and white
 * film) keeps it, so it never turns into an invented red; faint colours ease up to [satMin].
 */
fun glowShade(c: Color, satMin: Float, satMax: Float, valMin: Float, valMax: Float): Color {
    val (h, s, v) = hsvOf(c).let { Triple(it[0], it[1], it[2]) }
    val sat = when {
        s <= NEUTRAL -> s
        s >= 0.3f -> s.coerceIn(satMin, satMax)
        else -> NEUTRAL + (satMin - NEUTRAL) * (s - NEUTRAL) / (0.3f - NEUTRAL)
    }
    return colourOfHsv(h, sat, v.coerceIn(valMin, valMax))
}

/** Below this saturation a colour counts as grey. */
private const val NEUTRAL = 0.08f

/**
 * The wash's two colours, the same in the Journal and the classic look. Dark pages: deep, rich shades (the first
 * a little brighter than the second). Light pages: clear, light shades, drawn thinly over the paper.
 *
 * [themeColour] (the Journal in "Your theme"): each shade is mixed half-and-half with the same shade of the theme's
 * own colour, so two dark themes stay recognisably different under the same cover (owner: Forest and Violet looked
 * alike). Ink, Paper and Noir pass null.
 */
fun washTargets(bg: Color, glow: ArtworkGlow?, dark: Boolean, themeColour: Color? = null): Pair<Color, Color> {
    if (glow == null) return bg to bg
    fun shade(c: Color, s0: Float, s1: Float, v0: Float, v1: Float): Color {
        val cover = glowShade(c, s0, s1, v0, v1)
        return themeColour?.let { lerp(cover, glowShade(it, s0, s1, v0, v1), THEME_SHARE) } ?: cover
    }
    return if (dark) shade(glow.top, 0.75f, 0.95f, 0.50f, 0.62f) to shade(glow.bottom, 0.70f, 0.95f, 0.32f, 0.46f)
    else shade(glow.top, 0.70f, 0.90f, 0.70f, 0.85f) to shade(glow.bottom, 0.70f, 0.90f, 0.70f, 0.85f)
}

/** How much of the theme's own colour the Journal's wash takes in "Your theme" (the rest is the cover's). */
const val THEME_SHARE = 0.5f

/**
 * How the glow is laid on the page, at full strength: a gradient from the first colour at the top to the second
 * lower down, and two pools (one at the top left, under the picture; one at the right edge halfway down). Alphas.
 */
data class GlowLayout(
    val gradTop: Float, val gradMid: Float, val gradEnd: Float, val poolA: Float, val poolB: Float, val radius: Float,
) {
    companion object {
        fun of(dark: Boolean, editorial: Boolean): GlowLayout = when {
            dark -> GlowLayout(0.5f, 0.5f, 0.3f, 0.9f, 0.95f, 1f)
            // Journal on paper: clearer than the classic light page, still a light page.
            editorial -> GlowLayout(0.24f, 0.16f, 0.06f, 0.5f, 0.5f, 1.15f)
            else -> GlowLayout(0f, 0f, 0f, 0.36f, 0.36f, 1f)
        }
    }
}

/** Where the pools drift (fractions of the page's width and height). */
internal object GlowPath {
    const val A_X0 = 0.12f; const val A_X1 = 0.52f; const val A_Y0 = 0.16f; const val A_Y1 = 0.30f
    const val B_X0 = 1.0f; const val B_X1 = 0.72f; const val B_Y0 = 0.42f; const val B_Y1 = 0.62f
}

/** Mixed as the canvas paints (straight sRGB values), not as Compose's perceptual lerp. */
internal fun mixSrgb(a: Color, b: Color, f: Float): Color {
    val t = f.coerceIn(0f, 1f)
    return Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)
}

private fun over(under: Color, top: Color, alpha: Float): Color = mixSrgb(under, top, alpha)

/**
 * The gradient's colour and alpha at [y] (a fraction of the page's height), as [paintGlow] draws it: the first colour's
 * stop at [top] strength, the second colour's stops at [bottom] strength.
 */
private fun gradientAt(y: Float, top: Color, bottom: Color, l: GlowLayout, sTop: Float, sBottom: Float): Pair<Color, Float> {
    val mid = 0.5f
    return if (y <= mid) mixSrgb(top, bottom, y / mid) to (l.gradTop * sTop + (l.gradMid * sBottom - l.gradTop * sTop) * y / mid)
    else bottom to (l.gradMid + (l.gradEnd - l.gradMid) * (y - mid) / (1 - mid)) * sBottom
}

/**
 * The page colour at the glow's strongest spots: each pool's centre at the top and bottom of its drift, and the
 * point between them where both overlap. The words on the page have to read on all of them. [sTop] scales the first
 * colour (its pool and the top of the gradient), [sBottom] the second (its pool and the rest of the gradient).
 */
fun glowSpots(bg: Color, top: Color, bottom: Color, dark: Boolean, editorial: Boolean, sTop: Float, sBottom: Float = sTop): List<Color> {
    if (sTop <= 0f && sBottom <= 0f) return listOf(bg)
    val l = GlowLayout.of(dark, editorial)
    fun base(y: Float) = gradientAt(y, top, bottom, l, sTop, sBottom).let { (c, a) -> over(bg, c, a) }
    val spots = ArrayList<Color>()
    for (y in listOf(GlowPath.A_Y0, GlowPath.A_Y1)) spots += over(base(y), top, l.poolA * sTop)
    for (y in listOf(GlowPath.B_Y0, GlowPath.B_Y1)) spots += over(base(y), bottom, l.poolB * sBottom)
    // Between the pools, about halfway out of each (the pools' edges fade to nothing).
    val mid = (GlowPath.A_Y1 + GlowPath.B_Y0) / 2
    spots += over(over(base(mid), top, 0.45f * l.poolA * sTop), bottom, 0.45f * l.poolB * sBottom)
    return spots
}

/** How far the second text colour and the accent lean toward the main text colour over a glow. */
const val INK_LEAN = 0.35f

/** A quieter text colour (second text, brass kickers) over a glow: 35% of the way to the main text colour. */
fun glowInk(ink: Color, text: Color): Color = lerp(ink, text, INK_LEAN)

/**
 * The glow's strengths after [glowGuard]: [strength] for the first colour (its pool and the top of the page),
 * [bottomStrength] for the second; and the weakest contrast of the page's words on it.
 */
data class GlowGuard(val strength: Float, val worstContrast: Double, val bottomStrength: Float = strength)

/** The contrast the page's words need on the glow. */
const val GLOW_MIN_CONTRAST = 4.5

/**
 * The strongest glow at which every colour in [inks] reads at [GLOW_MIN_CONTRAST] on every spot from [glowSpots].
 * On dark pages the first colour is the brighter, so it is turned down first (1, 0.95, 0.9 ... 0) with the second at full; then the
 * second, if it still has to be. That keeps as much colour on the page as the words allow, instead of dimming both
 * for the sake of one. A theme whose own plain page is below that for some colour only has to keep what it had.
 */
fun glowGuard(bg: Color, top: Color, bottom: Color, dark: Boolean, editorial: Boolean, inks: List<Color>): GlowGuard {
    fun worst(a: Float, b: Float) = glowSpots(bg, top, bottom, dark, editorial, a, b).minOf { spot -> inks.minOf { contrast(it, spot) } }
    val need = minOf(GLOW_MIN_CONTRAST, worst(0f, 0f))
    // Light pages: both colours are the same light shade range, so they are turned down together.
    if (!dark) for (step in 20 downTo 0) {
        val st = step / 20f
        val w = worst(st, st)
        if (w >= need) return GlowGuard(st, w, st)
    }
    for (b in 20 downTo 0) {
        val sb = b / 20f
        for (a in 20 downTo 0) {
            val sa = a / 20f
            val w = worst(sa, sb)
            if (w >= need) return GlowGuard(sa, w, sb)
            // Only the first colour's spots fail? Keep lowering it. Otherwise lower the second colour too.
            if (worst(0f, sb) < need) break
        }
    }
    return GlowGuard(0f, worst(0f, 0f), 0f)
}
