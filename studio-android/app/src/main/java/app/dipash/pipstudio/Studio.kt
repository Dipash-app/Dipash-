package app.dipash.pipstudio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import app.dipash.pipstudio.core.Pipeline
import app.dipash.pipstudio.core.castOf
import app.dipash.pipstudio.data.Store
import app.dipash.pipstudio.draw.EpisodeData
import app.dipash.pipstudio.draw.Fonts
import app.dipash.pipstudio.draw.ThumbLayout
import app.dipash.pipstudio.draw.ThumbnailPainter
import app.dipash.pipstudio.model.Aspect
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.RenderInfo
import app.dipash.pipstudio.render.RenderService
import app.dipash.pipstudio.render.VideoRenderer
import app.dipash.pipstudio.youtube.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

/** Everything the screens ask for. Lives as long as the app process. */
class Studio(private val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val store = Store(context)
    val jobs = Jobs(scope)
    private val pipeline = Pipeline(context, store)

    init { Fonts.load(context) }

    /** Picture loader for a project (one per project, so its cache is shared by previews). */
    private val pictureLoaders = HashMap<String, app.dipash.pipstudio.draw.Pictures>()
    fun pictures(id: String) = synchronized(pictureLoaders) { pictureLoaders.getOrPut(id) { app.dipash.pipstudio.draw.Pictures(context, store.dir(id)) } }
    val library by lazy { app.dipash.pipstudio.draw.Pictures.library(context) }

    fun sync(id: String) = jobs.start(id, JobKind.sync) { report -> pipeline.sync(id, report); null }

    fun replan(id: String) = pipeline.replan(id)

    /* ---------- Faceless Studio ---------- */

    val secrets = app.dipash.pipstudio.edit.Secrets(context)
    val voice = app.dipash.pipstudio.edit.VoiceStudio(store)

    val history = app.dipash.pipstudio.edit.History(store)
    val hunter = app.dipash.pipstudio.edit.Hunter(context, store, secrets) { prompt ->
        if (app.dipash.pipstudio.ai.Brains.engine(context).ready) app.dipash.pipstudio.ai.Brains.generate(context, "", prompt, 60) else null
    }

    /** Lay out shots from the narration and find visuals for them. */
    fun findVisuals(id: String, redoAll: Boolean = false): Boolean {
        val started = jobs.start(id, JobKind.hunt) { report -> hunter.huntAll(id, redoAll, report); null }
        if (started) RenderService.start(context)
        return started
    }

    /** Render a Faceless Studio video: mix the soundtrack, then draw and encode every frame. */
    fun renderEdit(id: String, aspect: Aspect, height: Int): Boolean {
        val started = jobs.start(id, JobKind.render) { report ->
            withContext(Dispatchers.Default) {
                val p = store.get(id) ?: error("Project not found.")
                if (p.words.isEmpty()) error("Build and sync your narration first.")
                val host = store.characters.value.firstOrNull { it.id == "pip" }
                val frames = app.dipash.pipstudio.edit.EditFrame(p, store.dir(id), aspect, height, forExport = true, store.brand.value, host)
                if (!VideoRenderer.supports(frames.width, frames.height)) error("This phone can't encode ${frames.width}×${frames.height}. Try a lower quality.")
                val job = coroutineContext[Job]!!
                report(0.01f, "Mixing the soundtrack…")
                val mix = store.file(id, "mix.wav")
                app.dipash.pipstudio.edit.AudioMix.mix(p, store.dir(id), frames.duration, mix, { !job.isActive }) { report(0.01f + 0.04f * it, "Mixing the soundtrack…") }
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val name = "video-$stamp-${if (aspect == Aspect.wide) "16x9" else "9x16"}-${height}p.mp4"
                val out = File(store.dir(id), "renders/$name")
                VideoRenderer(frames, mix, out, { !job.isActive }) { pr, m -> report(0.05f + 0.95f * pr, m) }.render()
                mix.delete()
                store.update(id) { it.copy(renders = listOf(RenderInfo("renders/$name", Date().toString(), aspect, frames.width, frames.height)) + it.renders) }
                "renders/$name"
            }
        }
        if (started) RenderService.start(context)
        return started
    }

    /** Rebuild the narration from its pieces, then sync captions (the shots follow the words). */
    fun rebuildVoice(id: String) = jobs.start(id, JobKind.sync) { report ->
        report(0.02f, "Building your narration…")
        val job = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]!!
        kotlinx.coroutines.withContext(Dispatchers.Default) { voice.build(id) { !job.isActive } }
        pipeline.sync(id) { p, m -> report(0.1f + 0.9f * p, m) }
        null
    }

    private val director = app.dipash.pipstudio.ai.AiDirector(store) { sys, prompt, max -> app.dipash.pipstudio.ai.Brains.generate(context, sys, prompt, max) }

    /** Plan all unlocked scenes (or one scene) with the on-phone AI. */
    fun planWithAi(id: String, sceneId: String? = null): Boolean {
        val started = jobs.start(id, JobKind.director) { report -> director.plan(id, sceneId, report) }
        if (started && sceneId == null) RenderService.start(context)
        return started
    }

    /** Render in a foreground service so it keeps going when the owner leaves the app. */
    fun render(id: String, aspect: Aspect, height: Int): Boolean {
        val started = jobs.start(id, JobKind.render) { report ->
            withContext(Dispatchers.Default) {
                val p = store.get(id) ?: error("Project not found.")
                if (p.scenes.isEmpty()) error("Sync captions first.")
                val data = EpisodeData.of(p, store.characters.value, aspect, height, pictures(id), store.brand.value)
                if (!VideoRenderer.supports(data.width, data.height)) error("This phone can't encode ${data.width}×${data.height}. Try a lower quality.")
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val name = "video-$stamp-${if (aspect == Aspect.wide) "16x9" else "9x16"}-${height}p.mp4"
                val out = File(store.dir(id), "renders/$name")
                val job = coroutineContext[Job]!!
                VideoRenderer(app.dipash.pipstudio.render.EpisodeSource(data), p.audioFile?.let { store.file(id, it) }, out, { !job.isActive }, report).render()
                store.update(id) { it.copy(renders = listOf(RenderInfo("renders/$name", Date().toString(), aspect, data.width, data.height)) + it.renders) }
                "renders/$name"
            }
        }
        if (started) RenderService.start(context)
        return started
    }

    fun thumbnails(id: String) = jobs.start(id, JobKind.thumbnails) { report ->
        withContext(Dispatchers.Default) {
            val p = store.get(id) ?: error("Project not found.")
            val all = store.characters.value
            val hostId = p.scenes.firstOrNull()?.cast?.firstOrNull()?.characterId ?: castOf(p, all).first().id
            val host = all.firstOrNull { it.id == hostId } ?: all.first()
            // the most common place and the first prop in the video set the scene
            val bg = p.scenes.groupingBy { it.background }.eachCount().maxByOrNull { it.value }?.key ?: Background.stage
            val prop = p.scenes.firstOrNull { it.prop in setOf(Prop.tangle, Prop.thought, Prop.lightbulb, Prop.question) }?.prop ?: Prop.tangle
            val dir = File(store.dir(id), "thumbs").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val stamp = System.currentTimeMillis()
            if (p.kind == app.dipash.pipstudio.edit.ProjectKind.edit) {
                // faceless: the strongest picture in the video (first matched photo, else a clip frame) behind the title
                val asset = p.edit.shots.mapNotNull { p.edit.asset(it.assetId) }.firstOrNull { it.kind == app.dipash.pipstudio.edit.AssetKind.image }
                    ?: p.edit.shots.mapNotNull { p.edit.asset(it.assetId) }.firstOrNull()
                val photo = asset?.file?.let { f ->
                    val file = store.file(id, f)
                    if (asset.kind == app.dipash.pipstudio.edit.AssetKind.video) android.media.MediaMetadataRetriever().run { setDataSource(file.absolutePath); val b = getFrameAtTime(1_000_000); release(); b }
                    else android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                }
                val files = listOf(ThumbLayout.photoLeft, ThumbLayout.photoCentre, ThumbLayout.photoRight).mapIndexed { i, layout ->
                    report(i / 3f, "Drawing thumbnail ${i + 1}…")
                    val b = Bitmap.createBitmap(ThumbnailPainter.W, ThumbnailPainter.H, Bitmap.Config.ARGB_8888)
                    ThumbnailPainter.drawPhoto(Canvas(b), p.thumbnail.text.ifBlank { p.title }, p.thumbnail.subtitle, photo, layout)
                    val name = "thumbs/thumb-${layout.name}-$stamp.jpg"
                    File(store.dir(id), name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    b.recycle(); name
                }
                store.update(id) { it.copy(thumbnail = it.thumbnail.copy(files = files, chosen = files.first())) }
                return@withContext null
            }
            val files = listOf(ThumbLayout.sketch, ThumbLayout.sketchMirror, ThumbLayout.right).mapIndexed { i, layout ->
                report(i / 3f, "Drawing ${layout.name} layout…")
                val b = Bitmap.createBitmap(ThumbnailPainter.W, ThumbnailPainter.H, Bitmap.Config.ARGB_8888)
                ThumbnailPainter.draw(Canvas(b), p.thumbnail.text.ifBlank { p.title }, host, p.thumbnail.expression, bg, prop, layout, p.thumbnail.subtitle)
                val name = "thumbs/thumb-${layout.name}-$stamp.jpg"
                File(store.dir(id), name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                b.recycle()
                name
            }
            store.update(id) { it.copy(thumbnail = it.thumbnail.copy(files = files, chosen = files.first())) }
            null
        }
    }

    /** Copy a finished video into the phone's Movies/Pip Studio folder. */
    fun saveToGallery(id: String, rel: String): Uri {
        val src = store.file(id, rel)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, src.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Pip Studio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val collection = if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: error("Couldn't save to the gallery.")
        resolver.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
        if (Build.VERSION.SDK_INT >= 29) {
            values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    fun shareIntent(id: String, rel: String, mime: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", store.file(id, rel))
        return Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, null)
    }

    fun fileUri(id: String, rel: String): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", store.file(id, rel))

    /** Upload with a token the screen got from Google sign-in. */
    fun upload(id: String, token: String, render: String, thumbnail: String?): Boolean {
        val started = jobs.start(id, JobKind.upload) { report ->
            val p = store.get(id) ?: error("Project not found.")
            val pub = p.publish
            // stock media credits go into the description automatically
            val credits = app.dipash.pipstudio.edit.EditRules.credits(p)
            val description = if (credits.isNotBlank() && "Credits" !in pub.description) (pub.description.trimEnd() + "\n\n" + credits).take(5000) else pub.description
            val r = YouTube.upload(token, store.file(id, render), thumbnail?.let { store.file(id, it) },
                YouTube.Meta(pub.title, description, pub.tags, pub.privacy.name.lowercase(), pub.publishAt, pub.madeForKids), report)
            store.update(id) { it.copy(publish = it.publish.copy(youtubeId = r.videoId, uploadedAt = Date().toString())) }
            listOfNotNull("https://youtu.be/${r.videoId}", r.note).joinToString("\n")
        }
        if (started) RenderService.start(context)
        return started
    }

    @Suppress("unused")
    private fun startService() = ContextCompat.startForegroundService(context, Intent(context, RenderService::class.java))
}
