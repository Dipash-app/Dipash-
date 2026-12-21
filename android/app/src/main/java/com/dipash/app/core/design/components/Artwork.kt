package com.dipash.app.core.design.components

import android.util.Log
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.runtime.DisposableEffect
import coil3.decode.DataSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * Remote artwork over a placeholder: a soft gradient with the title's name always sits underneath,
 * so a card is never blank while loading, offline, or if an image fails. The image fades in on success.
 */
@Composable
fun Artwork(
    url: String?,
    fallbackText: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    showFallbackText: Boolean = true,
    /** Which part of a cropped picture stays in view ([FaceAlignment] for people's photos). */
    alignment: Alignment = Alignment.Center,
    /** Pixel width to request from hosts that can resize, 0 for as-is. */
    requestWidth: Int = 0,
) {
    var shown by remember(url) { mutableStateOf(false) }
    // Pictures already on the phone (memory or disk) appear at once; only downloaded ones fade in.
    var instant by remember(url) { mutableStateOf(false) }
    // A failed image is retried a few times, waiting longer each time, while it is on screen (it is tried again the
    // next time it appears). If Cinemeta's server has none, another source (TMDB, with the user's key) is asked
    // once; a picture the host says doesn't exist (404/410) isn't asked for again.
    var attempt by remember(url) { mutableStateOf(0) }
    var alternative by remember(url) { mutableStateOf<String?>(null) }
    var askedAlternative by remember(url) { mutableStateOf(false) }
    val model = remember(url, requestWidth, alternative) { ImageUrls.sized(alternative ?: url, requestWidth) }
    val retry = remember(url) { mutableStateOf(false) }
    var failedCode by remember(url) { mutableStateOf<Int?>(null) }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, if (instant) snap() else tween(280), label = "artwork")
    Box(modifier.background(placeholderBrush(fallbackText)), contentAlignment = Alignment.Center) {
        if (showFallbackText) {
            Text(
                fallbackText,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(12.dp),
            )
        }
        if (model != null) key(model, attempt) {
            DisposableEffect(Unit) {
                ArtworkLoaded.started(model)
                onDispose { ArtworkLoaded.finished(model, shown = false) }
            }
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
                onSuccess = { s ->
                    instant = s.result.dataSource != DataSource.NETWORK
                    shown = true
                    ArtworkLoaded.finished(model, shown = true)
                },
                onError = { e ->
                    Log.w("Artwork", "Image failed: $model", e.result.throwable)
                    ArtworkLoaded.finished(model, shown = false)
                    failedCode = ArtworkFallback.httpCode(e.result.throwable)
                    retry.value = true
                },
            )
        }
        LaunchedEffect(retry.value) {
            if (!retry.value) return@LaunchedEffect
            if (!askedAlternative && alternative == null && ArtworkFallback.parse(url) != null) {
                askedAlternative = true
                ArtworkFallback.alternative(url)?.let { alternative = it; retry.value = false; return@LaunchedEffect }
            }
            // Stop for good after a 404/410 or a few tries; the placeholder with the name stays.
            val wait = ArtworkFallback.nextRetryMs(attempt, failedCode) ?: return@LaunchedEffect
            kotlinx.coroutines.delay(wait)
            retry.value = false
            attempt++
        }
    }
}

/**
 * For people's photos cropped to a circle or square: TMDB's are tall portraits with the face in the upper third, so a
 * centred crop cut off the top of the head. This keeps the crop near the top, so the whole face shows.
 */
val FaceAlignment: Alignment = androidx.compose.ui.BiasAlignment(0f, -0.7f)

/** A soft gradient for a person without a photo, always the same for the same name. */
fun personBrush(name: String): Brush {
    val hues = listOf(
        Color(0xFF6B5B95) to Color(0xFF3E3560),
        Color(0xFF4F7C8A) to Color(0xFF2B4752),
        Color(0xFF8A6A4F) to Color(0xFF52392B),
        Color(0xFF5B7F5E) to Color(0xFF334A36),
        Color(0xFF8A4F6E) to Color(0xFF522B40),
        Color(0xFF4F5F8A) to Color(0xFF2B3552),
    )
    val (a, b) = hues[(name.hashCode() and 0x7fffffff) % hues.size]
    return Brush.linearGradient(listOf(a, b))
}

/** Deterministic per-title gradient so placeholders feel intentional rather than empty. */
private fun placeholderBrush(seed: String): Brush {
    val hues = listOf(
        Color(0xFF2B2440) to Color(0xFF15131F),
        Color(0xFF1F3038) to Color(0xFF10181C),
        Color(0xFF3A2A22) to Color(0xFF1A1310),
        Color(0xFF2C2F3F) to Color(0xFF13141B),
        Color(0xFF33242E) to Color(0xFF171015),
    )
    val (a, b) = hues[(seed.hashCode() and 0x7fffffff) % hues.size]
    return Brush.linearGradient(listOf(a, b))
}

/** Animated loading block. */
@Composable
fun Shimmer(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val alpha by t.animateFloat(
        initialValue = 0.35f, targetValue = 0.7f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "alpha",
    )
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha), MaterialTheme.shapes.medium))
}
