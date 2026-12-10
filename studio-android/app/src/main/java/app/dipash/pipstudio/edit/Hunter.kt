package app.dipash.pipstudio.edit

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.dipash.pipstudio.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * The visual hunter: plans shots from the narration, searches the free libraries for each, ranks the results, picks
 * varied winners and downloads them with their source records. Nothing is chosen for good: every shot keeps its
 * other options for one-tap swaps.
 */
class Hunter(private val context: Context, private val store: Store, secrets: Secrets,
             private val askAi: (suspend (String) -> String?)? = null) {
    val pexels = Pexels { secrets.get(Secrets.PEXELS) }
    val pixabay = Pixabay { secrets.get(Secrets.PIXABAY) }
    val unsplash = Unsplash { secrets.get(Secrets.UNSPLASH) }
    val wikimedia = Wikimedia()
    /** Sources used for the automatic pass (Unsplash's free quota is small, so it's used for alternatives). */
    private val bulk get() = listOf(pexels, pixabay, wikimedia).filter { it.ready() } +
        // when Unsplash is the only stock key, the automatic pass uses it too (one search per shot, to stay within its hourly limit)
        (if (!pexels.ready() && !pixabay.ready() && unsplash.ready()) listOf(unsplash) else emptyList())
    /** Only Unsplash among the stock libraries: searches must be rationed. */
    val unsplashOnly get() = !pexels.ready() && !pixabay.ready() && unsplash.ready()
    private val all get() = listOf(pexels, pixabay, unsplash, wikimedia).filter { it.ready() }

    fun shotText(words: List<app.dipash.pipstudio.model.Word>, shots: List<Shot>, i: Int): String {
        val a = shots[i].firstWord; val b = (shots.getOrNull(i + 1)?.firstWord ?: words.size) - 1
        return words.subList(a.coerceIn(0, words.size), (b + 1).coerceIn(a, words.size)).joinToString(" ") { it.text }
    }

    /** Options for one piece of narration, best first. [everywhere] also asks Unsplash. */
    suspend fun options(text: String, context: String, ai: Boolean, everywhere: Boolean, extraQuery: String? = null): Pair<SearchPlan, List<Candidate>> {
        var plan = Queries.plan(text, context)
        val ask = askAi
        if (ai && ask != null) {
            val phrases = runCatching {
                ask("Give 2 short stock-photo search phrases (2 to 4 words each) that show what this narration sentence is about. " +
                    "One per line, nothing else.\nSentence: \"$text\"")
            }.getOrNull()
            val extra = phrases?.lines()?.map { it.trim().trimStart('-', '*', '•', '1', '2', '.', ')', ' ').trim('"') }
                ?.filter { it.length in 3..40 && it.split(' ').size <= 5 }?.take(2).orEmpty()
            if (extra.isNotEmpty()) plan = plan.copy(queries = (extra + plan.queries).distinct().take(3),
                terms = plan.terms + extra.flatMap { it.split(' ') }.map { Queries.stem(it) }.filter { it.length >= 3 })
        }
        if (!extraQuery.isNullOrBlank()) plan = plan.copy(queries = listOf(extraQuery.trim()) + plan.queries,
            terms = plan.terms + extraQuery.split(' ').map { Queries.stem(it) }.filter { it.length >= 3 })
        val sources = if (everywhere) all else bulk
        if (sources.isEmpty()) error("No media sources yet: add a free Unsplash, Pexels or Pixabay key in Settings (Wikimedia needs none but may be offline).")
        val results = coroutineScope {
            plan.queries.take(if (everywhere) 3 else if (unsplashOnly) 1 else 2).flatMap { q ->
                sources.flatMap { s ->
                    buildList {
                        add(async { runCatching { s.search(q, AssetKind.image, 6) }.getOrDefault(emptyList()) })
                        if (s is Pexels || s is Pixabay) add(async { runCatching { s.search(q, AssetKind.video, 4) }.getOrDefault(emptyList()) })
                    }
                }
            }.flatMap { it.await() }
        }
        if (results.isEmpty() && unsplashOnly && unsplash.limited)
            error("Unsplash's free limit (50 searches an hour) is used up. Try again in an hour, or pick from your phone or a link.")
        val ranked = results.distinctBy { "${it.provider}:${it.providerId}" }.map { it.copy(score = Queries.score(it, plan)) }
            .sortedByDescending { it.score }.take(12)
        return plan to ranked
    }

    /** Lay shots along the narration (keeps choices for shots that start on the same word). */
    fun planShots(id: String) {
        store.update(id) { p ->
            val starts = Queries.shotStarts(p.words)
            val old = p.edit.shots.associateBy { it.firstWord }
            p.copy(edit = p.edit.copy(shots = starts.mapIndexed { k, w -> old[w] ?: Shot("sh${System.nanoTime().toString(36)}$k", w) }))
        }
    }

    /** Find visuals for every shot without a chosen one (or every shot when [redoAll]). */
    suspend fun huntAll(id: String, redoAll: Boolean, report: (Float, String) -> Unit) {
        var p = store.get(id) ?: error("Project not found.")
        if (p.words.isEmpty()) error("Sync your narration first: shots follow the spoken sentences.")
        if (p.edit.shots.isEmpty()) { planShots(id); p = store.get(id)!! }
        val todo = p.edit.shots.indices.filter { redoAll || p.edit.shots[it].assetId == null }
        val gathered = HashMap<Int, List<Candidate>>()
        var stoppedAt: Int? = null
        todo.forEachIndexed { n, i ->
            coroutineContext.ensureActive()
            if (stoppedAt != null) return@forEachIndexed
            // Unsplash only, and its hourly limit is used up: keep what we have, finish the rest later
            if (unsplashOnly && unsplash.limited) { stoppedAt = n; return@forEachIndexed }
            report(0.02f + 0.6f * n / todo.size, "Searching for shot ${n + 1} of ${todo.size}…")
            val cur = store.get(id)!!
            val text = shotText(cur.words, cur.edit.shots, i)
            val ctx = cur.edit.shots.indices.filter { it in (i - 2) until i }.joinToString(" ") { shotText(cur.words, cur.edit.shots, it) }
            val (plan, opts) = runCatching { options(text, ctx, cur.edit.aiSearchWords, everywhere = false) }.getOrElse { e ->
                if (n == 0) throw e else Queries.plan(text) to emptyList()
            }
            gathered[i] = opts
            store.update(id) { pp -> pp.copy(edit = pp.edit.copy(shots = pp.edit.shots.mapIndexed { k, s ->
                if (k == i) s.copy(candidates = opts, query = plan.queries.firstOrNull() ?: "") else s }))
            }
        }
        // choose with variety across the whole video, then download the winners
        val order = todo.sorted()
        val picks = Queries.pickVaried(order.map { gathered[it].orEmpty() })
        order.forEachIndexed { n, i ->
            coroutineContext.ensureActive()
            val c = picks[n] ?: return@forEachIndexed
            report(0.62f + 0.38f * n / order.size, "Downloading ${n + 1} of ${order.size}…")
            runCatching { choose(id, i, c) }
        }
        report(1f, "Done")
        stoppedAt?.let { n ->
            error("Unsplash's free limit (50 searches an hour) is used up: ${todo.size - n} shots still need visuals. " +
                "Press the button again in an hour; finished shots are kept. Wikimedia was searched too.")
        }
    }

    /** Use a candidate for shot [i]: download it, record its source, and mark the shot reviewed if it fits well. */
    suspend fun choose(id: String, i: Int, c: Candidate) {
        val asset = download(id, c)
        if (c.provider == "Unsplash") unsplash.track(c)
        store.update(id) { p ->
            val assets = p.edit.assets.filter { it.id != asset.id } + asset
            p.copy(edit = p.edit.copy(assets = assets, shots = p.edit.shots.mapIndexed { k, s ->
                if (k == i) s.copy(assetId = asset.id, clipIn = 0.0, needsReview = c.score < 0.45f || !c.licence.safe,
                    look = if (c.provider == "Wikimedia Commons" && s.look == Look.none && Queries.plan(c.tags).historical) Look.archive else s.look)
                else s
            }))
        }
    }

    suspend fun download(id: String, c: Candidate): Asset = withContext(Dispatchers.IO) {
        val ext = if (c.kind == AssetKind.video) "mp4" else "jpg"
        val aid = "${c.provider.take(3).lowercase()}-${c.providerId}".replace(Regex("[^a-z0-9-]"), "")
        val rel = "assets/$aid.$ext"
        val f = store.file(id, rel).apply { parentFile?.mkdirs() }
        if (!f.exists() || f.length() == 0L) fetch(c.mediaUrl, f)
        Asset(aid, c.kind, c.provider, c.title.ifBlank { c.tags.take(60) }, rel, c.width, c.height, c.duration, c.pageUrl, c.creator,
            c.creatorUrl, c.licence, c.licenceNote, System.currentTimeMillis(), c.query)
    }

    private fun fetch(url: String, to: File) {
        val tmp = File(to.parentFile, to.name + ".part")
        http.newCall(Request.Builder().url(url).header("User-Agent", "PipStudio/0.3 (Android)").build()).execute().use { r ->
            if (!r.isSuccessful) error("Download failed (${r.code}).")
            r.body!!.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
        }
        tmp.renameTo(to)
    }

    /** A picture or clip from the phone. */
    fun importPhone(id: String, uri: Uri): Asset {
        val cr = context.contentResolver
        val mime = cr.getType(uri) ?: ""
        val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "file"
        val kind = when { mime.startsWith("video") -> AssetKind.video; mime.startsWith("audio") -> AssetKind.audio; else -> AssetKind.image }
        val ext = name.substringAfterLast('.', when (kind) { AssetKind.video -> "mp4"; AssetKind.audio -> "m4a"; else -> "jpg" }).lowercase().take(5)
        val aid = "own-${System.currentTimeMillis().toString(36)}"
        val rel = "assets/$aid.$ext"
        cr.openInputStream(uri)!!.use { input -> store.file(id, rel).apply { parentFile?.mkdirs() }.outputStream().use { input.copyTo(it) } }
        var w = 0; var h = 0; var dur = 0.0
        if (kind != AssetKind.image) runCatching {
            val mmr = android.media.MediaMetadataRetriever().apply { setDataSource(store.file(id, rel).absolutePath) }
            dur = (mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toDoubleOrNull() ?: 0.0) / 1000
            w = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            h = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            mmr.release()
        } else {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(store.file(id, rel).absolutePath, o); w = o.outWidth; h = o.outHeight
        }
        val asset = Asset(aid, kind, "Phone", name.substringBeforeLast('.'), rel, w, h, dur, licence = Licence.own, downloadedAt = System.currentTimeMillis())
        store.update(id) { it.copy(edit = it.edit.copy(assets = it.edit.assets + asset)) }
        return asset
    }

    /** A direct link to an image (or an MP4). Its licence is unknown until you check it, so it's flagged. */
    suspend fun importLink(id: String, url: String): Asset = withContext(Dispatchers.IO) {
        require(url.startsWith("https://") || url.startsWith("http://")) { "Paste a web address starting with https://" }
        val host = url.toHttpUrlHost()
        require(listOf("youtube.", "youtu.be", "instagram.", "tiktok.", "facebook.").none { it in host }) {
            "Videos from $host can't be downloaded: its terms don't allow it."
        }
        val aid = "lnk-${System.currentTimeMillis().toString(36)}"
        var kind = AssetKind.image
        val rel: String
        http.newCall(Request.Builder().url(url).header("User-Agent", "PipStudio/0.3 (Android)").build()).execute().use { r ->
            if (!r.isSuccessful) error("That link didn't open (${r.code}).")
            val type = r.header("Content-Type") ?: ""
            kind = when { type.startsWith("image/") -> AssetKind.image; type.startsWith("video/mp4") -> AssetKind.video
                else -> error("That link isn't a picture or an MP4 file (it's $type). Open the image itself and copy its address.") }
            rel = "assets/$aid.${if (kind == AssetKind.video) "mp4" else "jpg"}"
            r.body!!.byteStream().use { input -> store.file(id, rel).apply { parentFile?.mkdirs() }.outputStream().use { input.copyTo(it) } }
        }
        val asset = Asset(aid, kind, "Link", url.substringAfterLast('/').substringBefore('?').take(60), rel, pageUrl = url,
            licence = Licence.unknown, licenceNote = "Check the licence on the source page before publishing.", downloadedAt = System.currentTimeMillis())
        store.update(id) { it.copy(edit = it.edit.copy(assets = it.edit.assets + asset)) }
        asset
    }

    private fun String.toHttpUrlHost() = runCatching { java.net.URI(this).host?.lowercase() ?: "" }.getOrDefault("")
}
