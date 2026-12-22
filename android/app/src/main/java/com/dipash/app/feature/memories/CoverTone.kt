package com.dipash.app.feature.memories

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * How bright the cover picture is where the type sits: the average, and the brightest tenth (a busy or bright
 * picture has bright patches the average hides). Relative luminance, 0 (black) to 1 (white).
 */
data class CoverTone(val mean: Float, val bright: Float)

object CoverScrim {
    /** WCAG contrast between two relative luminances. */
    fun contrast(a: Float, b: Float): Float = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)

    /**
     * The lightest scrim (the page's colour at this opacity) that keeps the kicker and the type at 4.5:1 or more
     * over the brightest tenth of the picture behind them. Unknown picture: the strong one.
     */
    fun alpha(tone: CoverTone?, page: Color, kicker: Color, text: Color, min: Float = 0.3f): Float {
        if (tone == null) return 0.92f
        val p = page.luminance(); val k = kicker.luminance(); val t = text.luminance()
        var a = min
        while (a < 1f) {
            // Blended in linear light: close enough to what the screen shows for a soft scrim.
            val behind = tone.bright * (1 - a) + p * a
            if (contrast(k, behind) >= 4.5f && contrast(t, behind) >= 4.5f) return a
            a += 0.02f
        }
        return 1f
    }

    /** Reads [bitmap]'s tone in the type's area: the lower part on a phone, the lower left on TV. */
    fun tone(bitmap: android.graphics.Bitmap, tv: Boolean): CoverTone? {
        val w = bitmap.width; val h = bitmap.height
        if (w == 0 || h == 0) return null
        val xs = 0 until if (tv) (w * 0.5f).toInt().coerceAtLeast(1) else w
        val ys = (h * if (tv) 0.4f else 0.55f).toInt() until h
        val l = ArrayList<Float>()
        for (y in ys) for (x in xs) {
            val c = bitmap.getPixel(x, y)
            l += Color((c shr 16 and 0xFF) / 255f, (c shr 8 and 0xFF) / 255f, (c and 0xFF) / 255f).luminance()
        }
        if (l.isEmpty()) return null
        l.sort()
        return CoverTone(l.average().toFloat(), l[(l.size * 0.9f).toInt().coerceAtMost(l.lastIndex)])
    }
}

/** The cover picture's tone, read from a small copy (the disk copy is shared with the picture on screen); null until known. */
@Composable
fun rememberCoverTone(url: String?, tv: Boolean): CoverTone? {
    val context = LocalContext.current
    var tone by remember(url, tv) { mutableStateOf<CoverTone?>(null) }
    LaunchedEffect(url, tv) {
        if (url == null) return@LaunchedEffect
        val data: Any = if (url.startsWith("file://")) java.io.File(url.removePrefix("file://")) else com.dipash.app.core.design.components.ImageUrls.sized(url, com.dipash.app.core.design.components.ImageUrls.BACKDROP) ?: url
        val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(data).size(Size(48, 48)).allowHardware(false).build())
        val bitmap = (result as? SuccessResult)?.image?.toBitmap() ?: return@LaunchedEffect
        tone = withContext(Dispatchers.Default) { CoverScrim.tone(bitmap, tv) }
    }
    return tone
}
