package app.dipash.pipstudio

import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.dipash.pipstudio.edit.Asset
import app.dipash.pipstudio.edit.AssetKind
import app.dipash.pipstudio.edit.AudioItem
import app.dipash.pipstudio.edit.Licence
import app.dipash.pipstudio.edit.Look
import app.dipash.pipstudio.edit.Overlay
import app.dipash.pipstudio.edit.OverlayKind
import app.dipash.pipstudio.edit.ProjectKind
import app.dipash.pipstudio.edit.Transition
import app.dipash.pipstudio.edit.Voice
import app.dipash.pipstudio.model.Aspect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Faceless Studio on a device: tidy a take, build + sync the narration, lay out shots, add a clip and music, render. */
@RunWith(AndroidJUnit4::class)
class FacelessTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val studio = (inst.targetContext.applicationContext as PipApp).studio
    private val report = StringBuilder()
    private fun log(s: String) { Log.i("PipE2E", s); report.appendLine(s) }

    private fun waitFor(id: String, kind: JobKind, ms: Long): JobState {
        val end = System.currentTimeMillis() + ms
        var last = ""
        while (System.currentTimeMillis() < end) {
            val j = studio.jobs.get(id, kind)
            if (j != null && !j.running) return j
            if (j != null && j.message != last) { last = j.message; Log.i("PipE2E", "${kind.name}: ${(j.progress * 100).toInt()}% $last") }
            Thread.sleep(500)
        }
        error("$kind timed out")
    }

    @Test fun voiceToVideo() {
        val a = inst.context.assets
        val text = Regex("\"text\": \"([^\"]+)\"\\}\\s*$").find(a.open("truth.json").bufferedReader().readText())!!.groupValues[1]
        var p = studio.store.create("Faceless test")
        p = studio.store.update(p.id) { it.copy(kind = ProjectKind.edit, script = text, narrator = "narrator", cast = emptyList(), endCard = false) }!!
        val dir = studio.store.dir(p.id)
        File(dir, "voice").mkdirs(); File(dir, "assets").mkdirs()
        fun copy(asset: String, to: String) = a.open(asset).use { i -> File(dir, to).outputStream().use { i.copyTo(it) } }
        copy("take.m4a", "voice/take.m4a"); copy("clip.mp4", "assets/clip.mp4"); copy("music.m4a", "assets/music.m4a")
        inst.targetContext.assets.open("pictures/pip-desk-phone.jpg").use { i -> File(dir, "assets/desk.jpg").outputStream().use { i.copyTo(it) } }

        // 1. tidy the take: long pauses shortened
        studio.voice.setWholeNarration(p.id, "voice/take.m4a")
        p = studio.store.get(p.id)!!
        val raw = 42.9
        log("voice: ${p.edit.voice.size} pieces, ${"%.1f".format(Voice.length(p.edit.voice))} s (take was ~$raw s)")
        assertTrue(p.edit.voice.size > 3 && Voice.length(p.edit.voice) < raw - 3)

        // 2. build narration.wav and sync captions (the real pipeline)
        val t0 = System.currentTimeMillis()
        studio.rebuildVoice(p.id)
        val sync = waitFor(p.id, JobKind.sync, 30 * 60_000)
        assertEquals(null, sync.error)
        p = studio.store.get(p.id)!!
        log("narration + sync: ${(System.currentTimeMillis() - t0) / 1000} s, ${p.words.size} words, ${p.syncMethod}")
        assertTrue(File(dir, "narration.wav").length() > 100_000)

        // 3. shots from the sentences, with a photo, a video clip and music
        studio.hunter.planShots(p.id)
        p = studio.store.get(p.id)!!
        log("shots: ${p.edit.shots.size}")
        val photo = Asset("ph", AssetKind.image, "Phone", "Desk", "assets/desk.jpg", 1920, 1071, licence = Licence.own)
        val clip = Asset("cl", AssetKind.video, "Phone", "Test clip", "assets/clip.mp4", 640, 360, 6.0, licence = Licence.own)
        val music = Asset("mu", AssetKind.audio, "Phone", "Chord", "assets/music.m4a", duration = 30.0, licence = Licence.own)
        studio.history.edit(p.id) { tl ->
            tl.copy(assets = listOf(photo, clip, music),
                shots = tl.shots.mapIndexed { i, s -> s.copy(assetId = if (i % 2 == 0) "ph" else "cl", transition = if (i % 3 == 1) Transition.fade else Transition.cut,
                    look = if (i % 4 == 2) Look.archive else Look.none, needsReview = false) },
                overlays = listOf(Overlay("o1", OverlayKind.text, 0, 4, "Sky is blue: why?")),
                audio = listOf(AudioItem("a1", "mu", 0, volume = 0.3f)))
        }

        // 4. render
        val t1 = System.currentTimeMillis()
        assertTrue(studio.renderEdit(p.id, Aspect.wide, 360))
        val r = waitFor(p.id, JobKind.render, 120 * 60_000)
        assertEquals(null, r.error)
        val mp4 = studio.store.file(p.id, r.result!!)
        p = studio.store.get(p.id)!!
        log("render 640×360: ${(System.currentTimeMillis() - t1) / 1000} s for ${"%.1f".format(p.duration)} s, ${mp4.length() / 1024} KB")
        val ex = MediaExtractor().apply { setDataSource(mp4.absolutePath) }
        val tracks = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
        tracks.forEach { f -> log("track: ${f.getString(MediaFormat.KEY_MIME)} ${f.getLong(MediaFormat.KEY_DURATION) / 1000} ms" +
            if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) " ${f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)} ch" else "") }
        ex.release()
        assertTrue(tracks.any { it.getString(MediaFormat.KEY_MIME) == "video/avc" } && tracks.any { it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm" })

        val out = File(inst.targetContext.getExternalFilesDir(null), "faceless").apply { mkdirs() }
        mp4.copyTo(File(out, "faceless.mp4"), overwrite = true)
        File(dir, "narration.wav").copyTo(File(out, "narration.wav"), overwrite = true)
        File(out, "report.txt").writeText(report.toString())
    }
}
