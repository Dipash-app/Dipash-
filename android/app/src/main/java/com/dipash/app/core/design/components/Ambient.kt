package com.dipash.app.core.design.components

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import com.dipash.app.core.design.Dipash
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.repeatOnLifecycle

/** Two colours from a piece of artwork: its upper half and its lower half, for the coloured page wash. */
data class ArtworkGlow(val top: Color, val bottom: Color)

/**
 * The artwork's colours for the page behind it. Loads a tiny copy (24 px), so it costs almost nothing; null until
 * it's ready or if it fails.
 */
@Composable
fun rememberArtworkGlow(url: String?): ArtworkGlow? {
    val context = LocalContext.current
    var glow by remember(url) { mutableStateOf(AmbientCache.get(url)) }
    LaunchedEffect(url) {
        if (url == null || glow != null) return@LaunchedEffect
        // The same sized address the pictures use, so the disk copy is shared instead of fetching an original.
        val sized = ImageUrls.sized(url, ImageUrls.BACKDROP) ?: return@LaunchedEffect
        fun request(cachedOnly: Boolean) = ImageRequest.Builder(context).data(sized).size(Size(24, 24)).allowHardware(false)
            .apply { if (cachedOnly) networkCachePolicy(coil3.request.CachePolicy.DISABLED) }.build()
        val loader = SingletonImageLoader.get(context)
        // When the banner is downloading this very picture, wait for it and read the copy it saved, instead of a
        // second download of the same backdrop racing the one on screen.
        var result = loader.execute(request(cachedOnly = true))
        if (result !is SuccessResult) {
            // Real time, off the frame clock (the wait is for a download, not an animation).
            withContext(Dispatchers.Default) { ArtworkLoaded.await(sized, timeoutMs = 6_000) }
            result = loader.execute(request(cachedOnly = false))
        }
        val bitmap = (result as? SuccessResult)?.image?.toBitmap() ?: return@LaunchedEffect
        glow = withContext(Dispatchers.Default) { glowColors(bitmap) }?.also { AmbientCache.put(url, it) }
    }
    return glow
}

/** The upper and lower halves' colours; colourful pixels count more than grey ones, near-black/white are skipped. */
fun glowColors(bitmap: android.graphics.Bitmap): ArtworkGlow? {
    fun avg(rows: IntRange): Color? {
        var r = 0.0; var g = 0.0; var b = 0.0; var n = 0.0
        for (y in rows) for (x in 0 until bitmap.width) {
            val p = bitmap.getPixel(x, y)
            val pr = p shr 16 and 0xFF; val pg = p shr 8 and 0xFF; val pb = p and 0xFF
            val max = maxOf(pr, pg, pb); val min = minOf(pr, pg, pb)
            if (max < 20 || min > 240) continue
            val w = 0.15 + (max - min) / 255.0
            r += pr * w; g += pg * w; b += pb * w; n += w
        }
        if (n == 0.0) return null
        return Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }
    val half = bitmap.height / 2
    val top = avg(0 until half) ?: avg(0 until bitmap.height) ?: return null
    val bottom = avg(half until bitmap.height) ?: top
    return ArtworkGlow(top, bottom)
}

private object AmbientCache {
    private val map = object : LinkedHashMap<String, ArtworkGlow>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtworkGlow>?) = size > 64
    }
    @Synchronized fun get(url: String?): ArtworkGlow? = url?.let { map[it] }
    @Synchronized fun put(url: String, c: ArtworkGlow) { map[url] = c }
}

/** The same hue at a set saturation and brightness: a deep, rich shade that white text reads well on. */
fun Color.shade(satMin: Float, satMax: Float, briMin: Float, briMax: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    hsv[1] = (hsv[1] * 1.25f).coerceIn(satMin, satMax)
    hsv[2] = (hsv[2] * 0.7f).coerceIn(briMin, briMax)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** The wash's upper colour, for bars drawn over the page (null: the plain page colour). */
fun ArtworkGlow.barColor(): Color = top.shade(0.45f, 0.8f, 0.22f, 0.34f)

/**
 * The page background in the artwork's colours. Dark themes: a deep wash from the picture's upper colour to its
 * lower one, with a soft brighter glow near the top that drifts very slowly. Light themes: two pale pools of the
 * colour on the theme background. The colours ease over about a second when the artwork changes.
 *
 * Battery: the motion is so slow that 10 redraws a second look the same as 60 or 120, so it runs on its
 * own 10 fps clock instead of every display frame. It holds still while [moving] is false (e.g. while
 * the page scrolls), while the screen isn't in the foreground, after two minutes on the same page, and
 * when the system's animations are turned off.
 */
@Composable
fun AmbientGlow(
    glow: ArtworkGlow?, modifier: Modifier = Modifier, strength: Float = 1f, moving: Boolean = true,
    /** Cinema Journal: on dark pages a slightly deeper wash than the classic one; on light pages clearer tinted pools. */
    editorial: Boolean = false,
) {
    val bg = MaterialTheme.colorScheme.background
    val palette = Dipash.palette
    val dark = palette.dark
    val (topTarget, bottomTarget) = washTargets(
        bg, glow, dark, editorial,
        // "Your theme" in the Journal: the wash carries the theme's own colour as well as the cover's.
        themeColour = palette.accent.takeIf { editorial && !com.dipash.app.core.design.LocalJournalOwnColours.current },
    )
    val lightTarget = glow?.top?.shade(0.4f, 0.75f, 0.5f, 0.65f) ?: bg
    // TV: the colours change at once. Easing them over 900 ms redrew the whole screen every frame, which weaker TV
    // boxes couldn't keep up with while the remote moved (owner: "it hangs too much").
    val tv = LocalTv.current
    val spec: androidx.compose.animation.core.AnimationSpec<Color> = if (tv) androidx.compose.animation.core.snap() else tween(900)
    val top by animateColorAsState(topTarget, spec, label = "washTop")
    val bottom by animateColorAsState(bottomTarget, spec, label = "washBottom")
    val light by animateColorAsState(lightTarget, spec, label = "washLight")
    val context = LocalContext.current
    val still = remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    // Seconds of drift so far; only the draw phase reads it, so a tick redraws the canvas and nothing else.
    val clock = remember { androidx.compose.runtime.mutableFloatStateOf(8f) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    // TV: the light holds still. Redrawing the whole screen ten times a second made weaker TV boxes stutter.
    LaunchedEffect(moving, still, glow != null, tv) {
        if (still || !moving || glow == null || tv) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (clock.floatValue < GLOW_REST_S) {
                kotlinx.coroutines.delay(100)
                clock.floatValue += 0.1f
            }
        }
    }
    if (tv) {
        // TV: the glow is painted once into a small picture (it is all soft gradients, so nothing is lost) and
        // stretched over the screen. Every frame then copies one picture instead of filling the screen four times
        // with gradients, which is what made focus moves stutter on weaker TV boxes.
        val ld = androidx.compose.ui.platform.LocalLayoutDirection.current
        Box(modifier.fillMaxSize().drawWithCache {
            val w = GLOW_TV_PX
            val h = (w * size.height / size.width.coerceAtLeast(1f)).toInt().coerceIn(1, w * 3)
            val bitmap = androidx.compose.ui.graphics.ImageBitmap(w, h)
            val small = androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat())
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this, ld, androidx.compose.ui.graphics.Canvas(bitmap), small) {
                paintGlow(bg, glow != null, dark, top, bottom, light, strength, clock.floatValue, still)
            }
            val dst = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
            onDrawBehind { drawImage(bitmap, dstSize = dst, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low) }
        })
        return
    }
    Canvas(modifier.fillMaxSize()) {
        paintGlow(bg, glow != null, dark, top, bottom, light, if (editorial && dark) strength * 0.85f else strength, clock.floatValue, still, editorial)
    }
}

/**
 * The wash's upper and lower colours. Dark pages lean from the page colour toward a deep shade of the artwork's
 * (all the way normally, 80% for the Journal); light pages take the artwork's colours as they are.
 *
 * [themeColour] (the Journal in "Your theme"): the shade is mixed half-and-half with the same deep shade of the
 * theme's own colour, so two dark themes stay recognisably different under the same cover (owner: Forest and
 * Violet looked alike). The shades keep the same brightness range, so text over them reads as well as before.
 * Ink, Paper and Noir pass null and are unchanged.
 */
fun washTargets(bg: Color, glow: ArtworkGlow?, dark: Boolean, editorial: Boolean, themeColour: Color? = null): Pair<Color, Color> {
    if (glow == null) return bg to bg
    if (!dark) return glow.top to glow.bottom
    val lean = if (editorial) 0.8f else 1f
    fun deep(c: Color, briMin: Float, briMax: Float): Color {
        val cover = c.shade(0.5f, 0.85f, briMin, briMax)
        return themeColour?.let { androidx.compose.ui.graphics.lerp(cover, it.shade(0.5f, 0.85f, briMin, briMax), THEME_SHARE) } ?: cover
    }
    return androidx.compose.ui.graphics.lerp(bg, deep(glow.top, 0.3f, 0.46f), lean) to
        androidx.compose.ui.graphics.lerp(bg, deep(glow.bottom, 0.24f, 0.38f), lean * 0.85f)
}

/** How much of the theme's own colour the Journal's wash takes in "Your theme" (the rest is the cover's). */
const val THEME_SHARE = 0.5f

/** Width in pixels of the TV glow's picture (stretched over the screen). */
private const val GLOW_TV_PX = 192

private fun androidx.compose.ui.graphics.drawscope.DrawScope.paintGlow(
    bg: Color, hasGlow: Boolean, dark: Boolean, top: Color, bottom: Color, light: Color, strength: Float, sec: Float, still: Boolean,
    editorial: Boolean = false,
) {
        drawRect(bg)
        if (!hasGlow) return
        val k = if (still) 0.3f else triangle(sec / 26f)
        val p = if (still) 0.5f else (1 - cos(sec / 9f * 3.1416f)) / 2
        val w = size.width
        val h = size.height.coerceAtMost(w * 2.4f)
        val a = Offset(w * (0.25f + 0.5f * k), h * (0.25f + 0.06f * sin(k * 6.283f)))
        val b = Offset(w * (0.9f - 0.4f * k), h * (0.6f + 0.1f * cos(k * 6.283f)))
        val ra = w * (0.95f + 0.1f * p)
        val rb = w * (0.8f + 0.1f * (1 - p))
        if (dark) {
            drawRect(Brush.verticalGradient(0f to top, 0.35f to top.copy(alpha = 0.85f), 0.75f to bottom.copy(alpha = 0.8f), 1f to bottom.copy(alpha = 0.6f)))
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.32f * strength), Color.Transparent), a, ra), ra, a)
            drawCircle(Brush.radialGradient(listOf(bottom.copy(alpha = 0.5f * strength), Color.Transparent), b, rb), rb, b)
        } else if (editorial) {
            // Cinema Journal on paper: a clear tint of the cover under the head of the page, fading out lower down,
            // with two large pools of its colours drifting over it.
            drawRect(Brush.verticalGradient(0f to top.copy(alpha = 0.22f * strength), 0.45f to bottom.copy(alpha = 0.1f * strength), 0.8f to Color.Transparent), size = androidx.compose.ui.geometry.Size(w, h))
            drawCircle(Brush.radialGradient(listOf(top.copy(alpha = 0.28f * strength), Color.Transparent), a, ra * 1.15f), ra * 1.15f, a)
            drawCircle(Brush.radialGradient(listOf(bottom.copy(alpha = 0.22f * strength), Color.Transparent), b, rb * 1.15f), rb * 1.15f, b)
        } else {
            drawCircle(Brush.radialGradient(listOf(top.copy(alpha = 0.16f * strength), Color.Transparent), a, ra), ra, a)
            drawCircle(Brush.radialGradient(listOf(bottom.copy(alpha = 0.12f * strength), Color.Transparent), b, rb), rb, b)
        }
}

/** After this long on one page the glow comes to rest, so a page left open doesn't keep drawing. */
private const val GLOW_REST_S = 128f

/** 0 → 1 → 0 over each unit of [x], with eased ends. */
private fun triangle(x: Float): Float {
    val f = x - kotlin.math.floor(x)
    val lin = if (f < 0.5f) f * 2 else 2 - f * 2
    return lin * lin * (3 - 2 * lin)
}

/** Fades the bottom of a layer to transparent, so artwork melts into whatever lies behind it. */
fun Modifier.fadeOutBottom(from: Float = 0.5f): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(from to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }
