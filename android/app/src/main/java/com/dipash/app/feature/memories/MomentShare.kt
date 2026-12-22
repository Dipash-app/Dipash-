package com.dipash.app.feature.memories

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.design.components.JournalButton
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.design.components.LocalSafeStory
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.design.components.focusRing
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Moment cards: what goes on one, and how it leaves the phone. Only the words the user keeps, and never a link,
 * file or release name, add-on or account: not on the card, in its file name, its file (a plain PNG, no text
 * chunks) or the share (no text at all).
 */
object MomentCards {
    /** Safe Story Mode on: an episode's card names only "S1 E10", and its words start switched off. */
    fun wordsByDefault(m: Moment, safeStory: Boolean) = !(safeStory && m.episode != null)

    private val VIDEO_EXT = Regex("\\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv|flv|mpg|mpeg)$", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("^\\(?((19|20)\\d{2})\\)?$")
    private val TAG = Regex("^(\\d{3,4}p|4k|uhd|hdr\\d*|dv|web|web-?dl|webrip|blu-?ray|bdrip|brrip|hdtv|dvdrip|remux|x26[45]|h26[45]|hevc|avc|aac\\d*|ddp?\\d*|dts.*|atmos|10bit|8bit|proper|repack|extended|unrated|imax|s\\d{1,2}e\\d{1,3}|s\\d{1,2}|e\\d{1,3})$", RegexOption.IGNORE_CASE)

    /**
     * A readable name from a file or link name: no folders, extension, dots, brackets or release tags, and the year
     * taken out ("Some.Film.2023.2160p.WEB-DL.mkv" → "Some Film", "2023"). Used for the user's own files and links.
     */
    fun readable(raw: String): Pair<String, String?> {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').replace(VIDEO_EXT, "").replace(Regex("\\[[^]]*]"), " ")
        val words = base.split(Regex("[._\\s]+")).filter { it.isNotBlank() }
        val out = ArrayList<String>(); var year: String? = null
        for ((i, w) in words.withIndex()) {
            val y = YEAR.find(w)?.groupValues?.get(1)
            if (y != null && i > 0) { year = y; break }
            if (TAG.matches(w) && i > 0) break
            out += w.trim('(', ')', '-')
        }
        val name = out.joinToString(" ").trim().ifEmpty { "A moment" }
        return name.take(120) to year
    }

    fun data(m: Moment, safeStory: Boolean, withWords: Boolean, knownYear: String? = null): MomentCardData {
        val ep = m.episode?.let { (s, e) -> "S$s E$e" }
        val epName = m.episodeLine?.substringAfter(" · ", "")?.takeIf { it.isNotBlank() }
        // The user's own files and links: their title is a file name, so the card gets a readable one.
        val (title, fileYear) = if (m.imdbId == null) readable(m.displayName) else m.displayName.take(120) to null
        return MomentCardData(
            title = title,
            year = m.year.takeIf { it.isNotBlank() } ?: knownYear?.takeIf { it.isNotBlank() } ?: fileYear,
            episode = ep?.let { if (!safeStory && epName != null) "$it · ${epName.take(80)}" else it },
            time = momentTime(m.positionMs),
            line = m.line.takeIf { withWords && it.isNotBlank() }?.take(140),
            note = m.note.takeIf { withWords && it.isNotBlank() },
        )
    }

    private const val DIR = "cards"
    const val FILE = "moment-card.png"
    /** Cards older than this are removed when the next one is made, or when the sheet opens. */
    const val KEEP_MS = 60L * 60 * 1000

    fun dir(context: Context) = File(context.cacheDir, DIR)

    /** Removes old cards (a share target has long finished reading them). */
    fun cleanUp(context: Context, now: Long = System.currentTimeMillis(), all: Boolean = false) {
        dir(context).listFiles()?.forEach { if (all || now - it.lastModified() > KEEP_MS) it.delete() }
    }

    /** Writes the card as a plain PNG (1080 px wide) under a fixed name, replacing the last one. */
    fun save(context: Context, card: Bitmap): File {
        cleanUp(context, all = true)
        val d = dir(context).also { it.mkdirs() }
        val scaled = if (card.width == 1080) card else Bitmap.createScaledBitmap(card, 1080, (card.height * 1080f / card.width).toInt().coerceAtLeast(1), true)
        val tmp = File(d, "$FILE.tmp")
        tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val out = File(d, FILE)
        tmp.renameTo(out)
        return out
    }

    /** The share: the picture alone, readable only by the app the user picks, for as long as it needs it. */
    fun shareIntent(context: Context, file: File): Intent {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.frames", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("", uri)
        return Intent.createChooser(send, "Share this moment").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** True when some app can take a shared picture (often none on a TV). */
    fun canShare(context: Context): Boolean =
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_SEND).setType("image/png"), 0).isNotEmpty()
}

/** Draws the part of [view] inside [r] (the card) into a bitmap 1080 px wide. */
private fun drawCard(view: android.view.View, bounds: androidx.compose.ui.geometry.Rect, shape: CardShape): Bitmap {
    // Whole pixels inside the card, so no sliver of the sheet around it is drawn along an edge; then exactly
    // 1080 × 1920 (tall) or 1080 × 1080 (square).
    val r = androidx.compose.ui.geometry.Rect(kotlin.math.ceil(bounds.left) + 1, kotlin.math.ceil(bounds.top) + 1, kotlin.math.floor(bounds.right) - 1, kotlin.math.floor(bounds.bottom) - 1)
    val h = if (shape == CardShape.Tall) 1920 else 1080
    val out = Bitmap.createBitmap(1080, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    canvas.scale(1080f / r.width, h / r.height); canvas.translate(-r.left, -r.top)
    view.draw(canvas)
    return out
}

/** The card's picture: the saved frame, else the poster; null when neither loads (the card then shows the time). */
@Composable
private fun rememberCardPicture(frame: File?, poster: String?): Pair<Boolean, ImageBitmap?> {
    val context = LocalContext.current
    var state by remember(frame, poster) { mutableStateOf<Pair<Boolean, ImageBitmap?>>(false to null) }
    LaunchedEffect(frame, poster) {
        val loader = SingletonImageLoader.get(context)
        suspend fun load(data: Any) = (loader.execute(ImageRequest.Builder(context).data(data).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
        val img = frame?.takeIf { it.isFile }?.let { load(it) } ?: poster?.let { load(it) }
        state = true to img
    }
    return state
}

/**
 * The card, previewed first. Tall or square, a switch for the words, and Share (only when tapped, and only where an
 * app can take it: never on TV). [onShare] receives the finished file; [frame] and [poster] give its picture.
 */
@Composable
fun MomentCardSheet(
    m: Moment,
    frame: File?,
    onDismiss: () -> Unit,
    poster: String? = m.imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" },
    canShare: Boolean? = null,
    onShare: ((File) -> Unit)? = null,
    /** The title's year when already known on the phone (the library), never a new lookup. */
    yearOf: (suspend (String) -> String?)? = null,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MomentCardSheetContent(m, frame, onDismiss, poster, canShare, onShare, yearOf)
    }
}

/** The sheet itself (inside [MomentCardSheet]'s full-screen dialog). */
@Composable
fun MomentCardSheetContent(
    m: Moment,
    frame: File?,
    onDismiss: () -> Unit,
    poster: String? = m.imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" },
    canShare: Boolean? = null,
    onShare: ((File) -> Unit)? = null,
    yearOf: (suspend (String) -> String?)? = null,
) {
    val context = LocalContext.current
    var knownYear by remember(m.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(m.id) { m.imdbId?.let { id -> knownYear = yearOf?.let { f -> runCatching { f(id) }.getOrNull() }?.take(4) } }
    var failed by remember { mutableStateOf(false) }
    val tv = LocalTv.current
    val safeStory = LocalSafeStory.current
    var shape by remember { mutableStateOf(CardShape.Tall) }
    var words by remember(m.id) { mutableStateOf(MomentCards.wordsByDefault(m, safeStory)) }
    val shareable = !tv && (canShare ?: remember { MomentCards.canShare(context) })
    val (loaded, picture) = rememberCardPicture(frame, poster)
    val view = androidx.compose.ui.platform.LocalView.current
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // On TV the remote starts on "Tall" once the sheet is on screen (requested after a frame, when it can take focus).
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    if (tv) LaunchedEffect(Unit) { repeat(3) { androidx.compose.runtime.withFrameNanos { } }; runCatching { first.requestFocus() } }
    DisposableEffect(Unit) { MomentCards.cleanUp(context); onDispose { } }
    val data = MomentCards.data(m, safeStory, words, knownYear)
    val hasWords = m.line.isNotBlank() || m.note.isNotBlank()
    run {
        val c = MaterialTheme.colorScheme
        Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding().padding(16.dp).testTag("cardSheet"),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (tv) "A MOMENT CARD" else "SHARE A MOMENT", style = JournalKicker, color = c.primary, modifier = Modifier.padding(bottom = 10.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val w = shape.width; val h = shape.height
                val scale = minOf(maxWidth / w, maxHeight / h, 1.2f)
                Box(Modifier.size(w * scale, h * scale).onGloballyPositioned { bounds = it.boundsInRoot() }, contentAlignment = Alignment.Center) {
                    Box(Modifier.requiredSize(w, h).graphicsLayer { scaleX = scale; scaleY = scale }) {
                        if (loaded) MomentCard(data, shape, picture = picture?.let { img -> { mod -> Image(img, null, mod, contentScale = ContentScale.Crop) } })
                    }
                }
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardShape.entries.forEach { s ->
                    JournalButton(if (s == CardShape.Tall) "Tall" else "Square", filled = shape == s,
                        modifier = Modifier.testTag("shape:${s.name}").then(if (tv) Modifier.focusRing(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)) else Modifier)
                            .then(if (s == CardShape.Tall) Modifier.focusRequester(first) else Modifier),
                        onClick = { shape = s })
                }
            }
            if (hasWords) Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text("Include the line and your note", style = MaterialTheme.typography.bodyLarge, color = c.onBackground)
                    if (safeStory && m.episode != null) Text("Safe Story Mode is on: off to start, and the episode's name is left out.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                Switch(words, { words = it }, Modifier.testTag("cardWords").then(if (tv) Modifier.focusRing() else Modifier))
            }
            if (failed) Text("Couldn't make the card. Try again.", style = MaterialTheme.typography.bodyMedium, color = c.error, modifier = Modifier.padding(top = 10.dp).testTag("cardFailed"))
            Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                JournalButton(if (shareable) "Cancel" else "Close", filled = false, modifier = Modifier.testTag("cardClose"), onClick = onDismiss)
                // No Share where nothing can take a picture (often a TV): never a button that does nothing.
                if (shareable) JournalButton(if (busy) "Preparing…" else "Share", filled = true, modifier = Modifier.testTag("cardShare"), onClick = {
                    if (busy || !loaded) return@JournalButton
                    busy = true; failed = false
                    scope.launch {
                        val file = runCatching {
                            // The preview on screen is what's shared, drawn again at 1080 px wide (text stays sharp).
                            val img = drawCard(view, bounds ?: error("not laid out"), shape)
                            withContext(Dispatchers.IO) { MomentCards.save(context, img) }
                        }.getOrNull()
                        busy = false
                        // Never a tap that silently does nothing: a failed card or a missing app says so.
                        failed = file == null || runCatching {
                            (onShare ?: { f -> context.startActivity(MomentCards.shareIntent(context, f).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }).invoke(file)
                        }.isFailure
                    }
                })
            }
        }
    }
}
