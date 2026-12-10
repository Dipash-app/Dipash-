package com.dipash.app.core.design.components

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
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
        val result = SingletonImageLoader.get(context).execute(
            ImageRequest.Builder(context).data(url).size(Size(24, 24)).allowHardware(false).build()
        )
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
fun AmbientGlow(glow: ArtworkGlow?, modifier: Modifier = Modifier, strength: Float = 1f, moving: Boolean = true) {
    val bg = MaterialTheme.colorScheme.background
    val dark = Dipash.palette.dark
    val topTarget = when {
        glow == null -> bg
        dark -> glow.top.shade(0.5f, 0.85f, 0.3f, 0.46f)
        else -> glow.top
    }
    val bottomTarget = when {
        glow == null -> bg
        dark -> glow.bottom.shade(0.5f, 0.85f, 0.24f, 0.38f)
        else -> glow.bottom
    }
    val lightTarget = glow?.top?.shade(0.4f, 0.75f, 0.5f, 0.65f) ?: bg
    val top by animateColorAsState(topTarget, tween(900), label = "washTop")
    val bottom by animateColorAsState(bottomTarget, tween(900), label = "washBottom")
    val light by animateColorAsState(lightTarget, tween(900), label = "washLight")
    val context = LocalContext.current
    val still = remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    // Seconds of drift so far; only the draw phase reads it, so a tick redraws the canvas and nothing else.
    val clock = remember { androidx.compose.runtime.mutableFloatStateOf(8f) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    // TV: the light holds still. Redrawing the whole screen ten times a second made weaker TV boxes stutter.
    val tv = LocalTv.current
    LaunchedEffect(moving, still, glow != null, tv) {
        if (still || !moving || glow == null || tv) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (clock.floatValue < GLOW_REST_S) {
                kotlinx.coroutines.delay(100)
                clock.floatValue += 0.1f
            }
        }
    }
    Canvas(modifier.fillMaxSize()) {
        drawRect(bg)
        if (glow == null) return@Canvas
        val sec = clock.floatValue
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
        } else {
            drawCircle(Brush.radialGradient(listOf(top.copy(alpha = 0.16f * strength), Color.Transparent), a, ra), ra, a)
            drawCircle(Brush.radialGradient(listOf(bottom.copy(alpha = 0.12f * strength), Color.Transparent), b, rb), rb, b)
        }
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
