package com.dipash.app.feature.details

import androidx.compose.ui.graphics.Color
import com.dipash.app.core.design.contrast
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The tall cover at the top of a phone's title page (portrait, never TV, tablets or landscape): the picture from the very
 * top edge, behind the status bar and the floating back button, about as wide as the screen and [HEIGHT] times that tall,
 * melting into the page's glow with a long smooth fade. The title sits on the end of the fade.
 *
 * With the silent trailer, YouTube's player sits directly under the status bar, full width, 16:9, with the back button
 * (left) and the mute button (right) in the row under it, while the cover behind eases into a blurred, darker copy of
 * itself. The header keeps one height in every state, so nothing below moves. These are the pure rules; the drawing is in
 * Details.kt.
 */
object TallCover {
    /** Cover height as a share of the screen's width. */
    const val HEIGHT = 1.08f
    /** The fade runs over this share of the cover's height, ending at [Fade.end]. */
    const val FADE_LENGTH = 0.62f
    /** The title starts no higher than this share of the cover's height. */
    const val TEXT_FROM_MIN = 0.80f
    /** The row under the player that holds the back button (left) and the mute button (right), in dp. */
    const val BUTTON_ROW_DP = 56f
    /** While the trailer plays the cover is this much darker (a black veil over the blurred copy). */
    const val DIM = 0.30f
    /** Width in pixels of the tiny copy that is stretched over the cover as its blurred version. */
    const val BLUR_PX = 10

    /** Phones held upright only: TV, tablets and landscape keep their own headers. */
    fun applies(tv: Boolean, widthDp: Int, heightDp: Int): Boolean = !tv && widthDp in 1..600 && heightDp > widthDp

    /**
     * Where everything goes, in dp from the top of the screen. [itemDp] is the list's first item (the list starts under the
     * status bar): the player and its button row fit inside it, and the title starts right under it. [textFrom] is where
     * the title starts, as a share of the cover's height.
     */
    data class Layout(val coverDp: Float, val statusBarDp: Float, val playerDp: Float, val itemDp: Float) {
        val headerDp get() = statusBarDp + itemDp
        val textFrom get() = headerDp / coverDp
        /** The player's top, from the top of the screen: directly under the status bar. */
        val playerTopDp get() = statusBarDp
        val buttonRowTopDp get() = statusBarDp + playerDp
    }

    /** Uses the real status bar (cutouts and tall bars included), never a fixed number. */
    fun layout(widthDp: Float, statusBarDp: Float): Layout {
        val cover = widthDp * HEIGHT
        val player = widthDp * 9f / 16f
        val item = max(cover * TEXT_FROM_MIN - statusBarDp, player + BUTTON_ROW_DP)
        return Layout(cover, statusBarDp, player, item)
    }

    /** Which picture: a textless TMDB poster (the title is written below it), else the backdrop, else the normal poster. */
    data class Pick(val url: String?, val poster: Boolean) {
        /** How a cropped picture sits: posters keep more of their top (faces), backdrops stay centred. */
        val biasY get() = if (poster) POSTER_BIAS else 0f
    }
    const val POSTER_BIAS = -0.5f

    fun pick(textlessPoster: String?, backdrop: String?, poster: String?): Pick = when {
        textlessPoster != null -> Pick(textlessPoster, true)
        backdrop != null -> Pick(backdrop, false)
        else -> Pick(poster, true)
    }

    /**
     * The part of an [imgW] by [imgH] picture that a [boxW] by [boxH] box shows when the picture fills it (cropped, never
     * stretched), with [biasY] from -1 (top) to 1 (bottom), as left, top, right, bottom fractions of the picture.
     */
    fun window(imgW: Int, imgH: Int, boxW: Float, boxH: Float, biasY: Float): FloatArray {
        if (imgW <= 0 || imgH <= 0 || boxW <= 0f || boxH <= 0f) return floatArrayOf(0f, 0f, 1f, 1f)
        val img = imgW.toFloat() / imgH
        val box = boxW / boxH
        return if (img > box) {
            val w = box / img
            floatArrayOf((1 - w) / 2, 0f, (1 + w) / 2, 1f)
        } else {
            val h = img / box
            val top = (1 - h) * (biasY + 1) / 2
            floatArrayOf(0f, top, 1f, top + h)
        }
    }

    /** The cover's opacity at [y] (a share of its height): whole down to the fade, then a long cosine ease to nothing at [end]. */
    fun alpha(y: Float, end: Float): Float {
        val start = end - FADE_LENGTH
        if (y <= start) return 1f
        if (y >= end) return 0f
        val t = (y - start) / (end - start)
        return (0.5 * (1 + cos(PI * t))).toFloat()
    }

    /** Gradient stops for the fade (enough of them that the cosine reads as one smooth curve, with no visible line). */
    fun stops(end: Float, count: Int = 24): Array<Pair<Float, Color>> {
        val start = (end - FADE_LENGTH).coerceAtLeast(0f)
        return Array(count + 1) { i ->
            val y = start + (end - start) * i / count
            y to Color.Black.copy(alpha = alpha(y, end))
        }
    }

    /** The contrast the words on the fade need, as on the glow. */
    const val MIN_CONTRAST = 4.5

    /** Where the fade ends and the weakest contrast of the words over it. */
    data class Fade(val end: Float, val worstContrast: Double)

    /**
     * Where the fade has to end so that every colour in [inks] reads at [MIN_CONTRAST] wherever the title and the text
     * under it sit ([textFrom] down to the cover's bottom), over every colour in [behind] (the glow's strongest spots and
     * the page) with the cover's own colours there ([pixels], [w] by [h], the picture as the box shows it), sharp or
     * blurred and darker. It ends at the cover's bottom when it can, otherwise earlier, at the latest at [textFrom], where
     * the cover is gone before the words begin (and the glow alone is guarded for them). A theme whose plain page is
     * below that for some colour only has to keep what it had.
     */
    fun guard(pixels: IntArray, w: Int, h: Int, textFrom: Float, behind: List<Color>, inks: List<Color>): Fade {
        val band = ArrayList<Pair<Float, Color>>()
        if (w > 0 && h > 0) for (row in 0 until h) {
            val y = (row + 0.5f) / h
            if (y < textFrom - 0.5f / h) continue
            for (col in 0 until w) {
                val c = Color(pixels[row * w + col])
                band += y to c
                band += y to darker(c)
            }
        }
        fun worst(end: Float): Double {
            var m = behind.minOf { b -> inks.minOf { contrast(it, b) } }
            for ((y, c) in band) {
                val a = alpha(y, end)
                if (a <= 0f) continue
                for (b in behind) { val mix = mixSrgb(b, c, a); for (ink in inks) m = minOf(m, contrast(ink, mix)) }
            }
            return m
        }
        val need = minOf(MIN_CONTRAST, worst(textFrom))
        var end = 1f
        while (end > textFrom) {
            val wst = worst(end)
            if (wst >= need) return Fade(end, wst)
            end -= 0.02f
        }
        return Fade(textFrom, worst(textFrom))
    }

    /** A pixel of the blurred, darker cover (the veil over it while the trailer plays). */
    fun darker(c: Color): Color = Color(c.red * (1 - DIM), c.green * (1 - DIM), c.blue * (1 - DIM))

    /** The average colour of the cover where the status bar sits (its top [until] share), darker while the trailer plays. */
    fun topColour(pixels: IntArray, w: Int, h: Int, until: Float, dimmed: Boolean): Color? {
        if (w <= 0 || h <= 0) return null
        val rows = (until * h).roundToInt().coerceIn(1, h)
        var r = 0f; var g = 0f; var b = 0f
        for (row in 0 until rows) for (col in 0 until w) {
            val c = Color(pixels[row * w + col]); r += c.red; g += c.green; b += c.blue
        }
        val n = (rows * w).toFloat()
        val avg = Color(r / n, g / n, b / n)
        return if (dimmed) darker(avg) else avg
    }

    /** Light (white) status bar icons unless dark ones read better on the cover's top. */
    fun lightIcons(top: Color): Boolean = contrast(Color.White, top) >= contrast(Color.Black, top)

    private fun mixSrgb(a: Color, b: Color, f: Float): Color =
        Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f)

    /**
     * The opt-in zoomed trailer (it knowingly departs from YouTube's rules at the owner's request): the video fills the
     * whole header from the top edge, behind the status bar, centred both ways, its sides (about half the width) and a
     * little of its top and bottom cut off, its bottom [ZOOM_FADE] fading into the glow. [videoW] by [videoH] is the
     * WebView's own size: a 16:9 frame [ZOOM_SCALE] times taller than the header, so the black bars YouTube draws inside it
     * for 2.39:1 and 1.85:1 trailers fall outside the window. It sits at [left] and [top] (negative: cut off) in a
     * [windowW] by [windowH] window that clips it to a plain rectangle. In dp.
     */
    data class Zoom(
        val windowW: Float, val windowH: Float, val videoW: Float, val videoH: Float, val left: Float, val top: Float,
        val fadeDp: Float, val muteTopDp: Float,
    )
    /** The share of the header the zoomed video's bottom fades over. */
    const val ZOOM_FADE = 0.32f
    /**
     * How much taller than the header the zoomed 16:9 frame is. A 2.39:1 picture fills 16/9 / 2.39 = 74.4% of a 16:9
     * frame's height, so the frame has to be at least 1 / 0.744 = 1.344 times the window's height for its bars to fall
     * outside; 1.35 leaves a little margin.
     */
    const val ZOOM_SCALE = 1.35f
    /** The widest picture whose black bars must stay outside the zoomed window. */
    const val WIDEST_FILM = 2.39f
    /** The shade over the top of the zoomed video, so the white clock, back button and label read on bright scenes. */
    const val CLOCK_SHADE_TOP = 0.45f
    /** It reaches this far below the status bar, past the back button and the label. */
    const val CLOCK_SHADE_BELOW_DP = 64f
    /** The mute button's size, for placing it just above the fade. */
    const val MUTE_DP = 48f

    fun zoom(widthDp: Float, layout: Layout): Zoom {
        val h = layout.headerDp
        var vh = h * ZOOM_SCALE
        var vw = vh * 16f / 9f
        if (vw < widthDp * ZOOM_SCALE) { vw = widthDp * ZOOM_SCALE; vh = vw * 9f / 16f }
        val fade = h * ZOOM_FADE
        return Zoom(widthDp, h, vw, vh, (widthDp - vw) / 2f, (h - vh) / 2f, fade, h - fade - MUTE_DP - 4f)
    }

    /** The black bar YouTube draws at the top (and bottom) of a [videoW] by [videoH] frame for a [ratio]:1 picture, in dp. */
    fun barDp(videoW: Float, videoH: Float, ratio: Float): Float = ((videoH - videoW / ratio) / 2f).coerceAtLeast(0f)

    /** Whether a [ratio]:1 picture's bars stay outside the zoomed window (above its top and below its bottom). */
    fun barsOutside(z: Zoom, ratio: Float): Boolean = barDp(z.videoW, z.videoH, ratio) <= -z.top + 0.01f
}
