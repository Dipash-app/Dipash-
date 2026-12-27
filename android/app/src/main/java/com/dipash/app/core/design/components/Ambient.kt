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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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

/** Two colours from a piece of artwork for the coloured page wash: its strongest hue and a second one ([pickGlow]). */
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

/** The picture's glow colours ([pickGlow]): its strongest hue, not its average. */
fun glowColors(bitmap: android.graphics.Bitmap): ArtworkGlow? {
    val w = bitmap.width; val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    return pickGlow(pixels, w, h)
}

private object AmbientCache {
    private val map = object : LinkedHashMap<String, ArtworkGlow>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtworkGlow>?) = size > 64
    }
    @Synchronized fun get(url: String?): ArtworkGlow? = url?.let { map[it] }
    @Synchronized fun put(url: String, c: ArtworkGlow) { map[url] = c }
}

/** The wash's upper colour, for bars drawn over the page (null: the plain page colour). */
fun ArtworkGlow.barColor(): Color = glowShade(top, 0.45f, 0.8f, 0.22f, 0.34f)

/**
 * The page background in the artwork's colours: a gradient from its strongest colour at the top to its second one
 * lower down, and two clear pools of them (one at the top left under the picture, one at the right edge halfway down)
 * drifting slowly down and across. Dark pages get deep, rich shades; light pages clear, light ones. [glowGuard] keeps
 * the page's words readable on the brightest spot (wrap the page's words in [GlowInk] so its quieter colours lean
 * toward the main text colour). The colours ease over about a second when the artwork changes.
 *
 * Battery: the motion is so slow that 10 redraws a second look the same as 60 or 120, so it runs on its
 * own 10 fps clock instead of every display frame. It holds still while [moving] is false (e.g. while
 * the page scrolls), while the screen isn't in the foreground, after two minutes on the same page, and
 * when the system's animations are turned off. Always still on TV.
 */
@Composable
fun AmbientGlow(
    glow: ArtworkGlow?, modifier: Modifier = Modifier, strength: Float = 1f, moving: Boolean = true,
    /** Cinema Journal: on light pages a clearer tint under the head of the page. */
    editorial: Boolean = false,
    /** Lets a [GlowFade] paint this very glow (same colours, same moment) as a fade over something in front of it. */
    share: GlowShare? = null,
) {
    val bg = MaterialTheme.colorScheme.background
    val scheme = MaterialTheme.colorScheme
    val palette = Dipash.palette
    val dark = palette.dark
    val themeColour = palette.accent.takeIf { editorial && !com.dipash.app.core.design.LocalJournalOwnColours.current }
    val (topTarget, bottomTarget) = washTargets(palette.background, glow, dark, themeColour)
    // The words on this page: the main text and the second text (as GlowInk leaves them).
    val guard = remember(topTarget, bottomTarget, palette.background, dark, editorial, scheme.onBackground, scheme.onSurfaceVariant) {
        if (glow == null) GlowGuard(1f, 21.0)
        else glowGuard(palette.background, topTarget, bottomTarget, dark, editorial, listOf(scheme.onBackground, scheme.onSurfaceVariant))
    }
    // TV: the colours change at once. Easing them over 900 ms redrew the whole screen every frame, which weaker TV
    // boxes couldn't keep up with while the remote moved (owner: "it hangs too much").
    val tv = LocalTv.current
    val spec: androidx.compose.animation.core.AnimationSpec<Color> = if (tv) androidx.compose.animation.core.snap() else tween(900)
    val top by animateColorAsState(topTarget, spec, label = "washTop")
    val bottom by animateColorAsState(bottomTarget, spec, label = "washBottom")
    val strengthSpec: androidx.compose.animation.core.AnimationSpec<Float> = if (tv) androidx.compose.animation.core.snap() else tween(900)
    val guardedTop by androidx.compose.animation.core.animateFloatAsState(guard.strength, strengthSpec, label = "washStrength")
    val guardedBottom by androidx.compose.animation.core.animateFloatAsState(guard.bottomStrength, strengthSpec, label = "washStrengthBottom")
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
                paintGlow(bg, glow != null, dark, top, bottom, strength * guardedTop, strength * guardedBottom, clock.floatValue, true, editorial)
            }
            val dst = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
            onDrawBehind { drawImage(bitmap, dstSize = dst, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low) }
        })
        return
    }
    share?.paint = { paintGlow(bg, glow != null, dark, top, bottom, strength * guardedTop, strength * guardedBottom, clock.floatValue, still, editorial) }
    Canvas(modifier.fillMaxSize()) {
        if (share != null && share.size != size) share.size = size
        paintGlow(bg, glow != null, dark, top, bottom, strength * guardedTop, strength * guardedBottom, clock.floatValue, still, editorial)
    }
}

/** The glow's painter and size, shared with a [GlowFade] in front of it. */
class GlowShare {
    var paint by mutableStateOf<(androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit)?>(null)
    var size by mutableStateOf(androidx.compose.ui.geometry.Size.Zero)
}

/**
 * The page's own glow painted again, in front of something (the zoomed trailer), from fully see-through at the top of this
 * box to fully opaque at its bottom, where it meets the same glow behind with no line. [top] is this box's top in the
 * glow's coordinates (px). It is one ordinary picture with an alpha ramp, drawn as is: no layer, mask or blend mode.
 * The glow holds still while it is in use, so this is rebuilt only when the page scrolls.
 */
@Composable
fun GlowFade(share: GlowShare, modifier: Modifier, top: () -> Float) {
    val ld = androidx.compose.ui.platform.LocalLayoutDirection.current
    androidx.compose.foundation.layout.Spacer(modifier.drawWithCache {
        val paint = share.paint
        val full = share.size
        val y0 = top()
        if (paint == null || full.width <= 0f || size.height <= 0f) return@drawWithCache onDrawBehind { }
        val k = GLOW_FADE_PX / full.width
        val gw = GLOW_FADE_PX.toInt()
        val gh = (full.height * k).toInt().coerceAtLeast(1)
        val glowBmp = androidx.compose.ui.graphics.ImageBitmap(gw, gh)
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this, ld, androidx.compose.ui.graphics.Canvas(glowBmp), full) {
            scale(k, k, pivot = Offset.Zero) { paint() }
        }
        val src = glowBmp.asAndroidBitmap()
        val bh = (size.height * k).toInt().coerceAtLeast(2)
        val px = IntArray(gw * bh)
        for (row in 0 until bh) {
            val sy = ((y0 * k) + row).toInt().coerceIn(0, gh - 1)
            val t = row / (bh - 1).toFloat()
            val a = (t * t * (3 - 2 * t)).coerceIn(0f, 1f)
            for (x in 0 until gw) {
                val c = src.getPixel(x, sy)
                px[row * gw + x] = (((a * 255).toInt() and 0xFF) shl 24) or (c and 0xFFFFFF)
            }
        }
        val band = android.graphics.Bitmap.createBitmap(px, gw, bh, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
        val dst = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
        onDrawBehind { drawImage(band, dstSize = dst, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low) }
    })
}

/** Width in pixels of the copy of the glow a [GlowFade] paints. */
private const val GLOW_FADE_PX = 128f

/**
 * The page colours behind the words where the glow is strongest ([glowSpots] at the strengths [AmbientGlow]'s guard
 * leaves), plus the plain page: what a picture fading into the glow has to be checked against. Call it inside [GlowInk].
 */
@Composable
fun glowBehind(glow: ArtworkGlow?, editorial: Boolean): List<Color> {
    val scheme = MaterialTheme.colorScheme
    val palette = Dipash.palette
    val themeColour = palette.accent.takeIf { editorial && !com.dipash.app.core.design.LocalJournalOwnColours.current }
    return remember(glow, palette.background, palette.dark, editorial, themeColour, scheme.onBackground, scheme.onSurfaceVariant) {
        if (glow == null) listOf(palette.background)
        else {
            val (top, bottom) = washTargets(palette.background, glow, palette.dark, themeColour)
            val g = glowGuard(palette.background, top, bottom, palette.dark, editorial, listOf(scheme.onBackground, scheme.onSurfaceVariant))
            glowSpots(palette.background, top, bottom, palette.dark, editorial, g.strength, g.bottomStrength) + palette.background
        }
    }
}

/** The accent as it was before [GlowInk] leaned it: brass buttons keep their own colour (only words lean). */
val LocalButtonBrass = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }

/**
 * The page's words over a glow: the second text colour and the accent (brass kickers) lean [INK_LEAN] of the way to
 * the main text colour, so they keep reading as the colours behind them brighten. Without a glow, nothing changes.
 * Put [AmbientGlow] inside it too, so its readability guard checks the colours the words really have.
 */
@Composable
fun GlowInk(glow: ArtworkGlow?, content: @Composable () -> Unit) {
    if (glow == null) return content()
    val scheme = MaterialTheme.colorScheme
    val palette = Dipash.palette
    val leaned = scheme.copy(onSurfaceVariant = glowInk(scheme.onSurfaceVariant, scheme.onBackground), primary = glowInk(scheme.primary, scheme.onBackground))
    androidx.compose.runtime.CompositionLocalProvider(
        com.dipash.app.core.design.LocalPalette provides palette.copy(textSecondary = glowInk(palette.textSecondary, palette.text)),
        LocalButtonBrass provides scheme.primary,
    ) {
        MaterialTheme(colorScheme = leaned, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
    }
}

/** Width in pixels of the TV glow's picture (stretched over the screen). */
private const val GLOW_TV_PX = 192

private fun androidx.compose.ui.graphics.drawscope.DrawScope.paintGlow(
    bg: Color, hasGlow: Boolean, dark: Boolean, top: Color, bottom: Color, sTop: Float, sBottom: Float, sec: Float, still: Boolean,
    editorial: Boolean = false,
) {
    drawRect(bg)
    if (!hasGlow || (sTop <= 0f && sBottom <= 0f)) return
    val l = GlowLayout.of(dark, editorial)
    // The drift: each pool moves across and down on its own slow cycle, so the two colours trickle past each other.
    val ax = if (still) 0.3f else triangle(sec / 30f)
    val ay = if (still) 0.4f else triangle(sec / 22f + 0.25f)
    val bx = if (still) 0.3f else triangle(sec / 26f + 0.5f)
    val by = if (still) 0.5f else triangle(sec / 34f)
    val p = if (still) 0.5f else (1 - cos(sec / 9f * 3.1416f)) / 2
    val w = size.width
    val h = size.height.coerceAtMost(w * 2.4f)
    val a = Offset(w * (GlowPath.A_X0 + (GlowPath.A_X1 - GlowPath.A_X0) * ax), h * (GlowPath.A_Y0 + (GlowPath.A_Y1 - GlowPath.A_Y0) * ay) + 0.02f * h * sin(ax * 6.283f))
    val b = Offset(w * (GlowPath.B_X0 + (GlowPath.B_X1 - GlowPath.B_X0) * bx), h * (GlowPath.B_Y0 + (GlowPath.B_Y1 - GlowPath.B_Y0) * by))
    val ra = w * (0.85f + 0.1f * p) * l.radius
    val rb = w * (0.8f + 0.1f * (1 - p)) * l.radius
    if (l.gradTop > 0f || l.gradMid > 0f) {
        drawRect(
            Brush.verticalGradient(
                0f to top.copy(alpha = l.gradTop * sTop), 0.5f to bottom.copy(alpha = l.gradMid * sBottom), 1f to bottom.copy(alpha = l.gradEnd * sBottom),
            ),
            size = androidx.compose.ui.geometry.Size(w, size.height),
        )
    }
    // A clear pool: full colour in the middle, fading softly to nothing at its edge.
    fun pool(c: Color, alpha: Float, centre: Offset, r: Float) = drawCircle(
        Brush.radialGradient(
            0f to c.copy(alpha = alpha), 0.35f to c.copy(alpha = alpha * 0.75f), 0.7f to c.copy(alpha = alpha * 0.3f), 1f to Color.Transparent,
            center = centre, radius = r,
        ),
        r, centre,
    )
    pool(top, l.poolA * sTop, a, ra)
    pool(bottom, l.poolB * sBottom, b, rb)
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
