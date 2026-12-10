package app.dipash.pipstudio

import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.dipash.pipstudio.model.Aspect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * The real pipeline on a device: caption sync with the phone's own voice against narration with known word
 * times, then an MP4 render with the hardware/software encoder, then thumbnails. Writes a report next to the
 * outputs in the app's external files folder.
 */
@RunWith(AndroidJUnit4::class)
class EndToEndTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as PipApp
    private val studio = app.studio
    private val report = StringBuilder()

    private fun log(s: String) { Log.i("PipE2E", s); report.appendLine(s) }

    private fun waitFor(id: String, kind: JobKind, timeoutMs: Long): JobState {
        val end = System.currentTimeMillis() + timeoutMs
        var last = ""
        while (System.currentTimeMillis() < end) {
            val j = studio.jobs.get(id, kind)
            if (j != null && !j.running) return j
            if (j != null && j.message != last) { last = j.message; Log.i("PipE2E", "${kind.name}: ${(j.progress * 100).toInt()}% $last") }
            Thread.sleep(500)
        }
        error("$kind timed out")
    }

    @Test fun syncRenderThumbnails() {
        val testAssets = inst.context.assets
        val truthJson = testAssets.open("truth.json").bufferedReader().readText()
        val text = Regex("\"text\": \"([^\"]+)\"\\}\\s*$").find(truthJson)!!.groupValues[1]
        val truth = Regex("\"start\": ([\\d.]+), \"end\": ([\\d.]+)").findAll(truthJson).map { it.groupValues[1].toDouble() }.toList()

        var p = studio.store.create("Why is the sky blue?")
        testAssets.open("narration.wav").use { input -> studio.store.file(p.id, "voice.wav").outputStream().use { input.copyTo(it) } }
        p = studio.store.update(p.id) { it.copy(script = text, audioFile = "voice.wav", narrator = "pip", cast = listOf("pip", "max")) }!!

        val t0 = System.currentTimeMillis()
        studio.sync(p.id)
        val sync = waitFor(p.id, JobKind.sync, 20 * 60_000)
        assertEquals(null, sync.error)
        p = studio.store.get(p.id)!!
        log("sync: ${(System.currentTimeMillis() - t0) / 1000} s, method: ${p.syncMethod}")
        assertEquals(truth.size, p.words.size)
        val errs = p.words.zip(truth).map { (w, t) -> abs(w.start - t) }.sorted()
        log("caption timing vs truth: median %.0f ms, mean %.0f ms, max %.0f ms".format(errs[errs.size / 2] * 1000, errs.average() * 1000, errs.last() * 1000))
        log("scenes: ${p.scenes.size}, mouth cues: ${p.mouthCues.size}")
        assertTrue(p.scenes.isNotEmpty())

        val t1 = System.currentTimeMillis()
        assertTrue(studio.render(p.id, Aspect.wide, 360))
        val render = waitFor(p.id, JobKind.render, 60 * 60_000)
        assertEquals(null, render.error)
        val mp4 = studio.store.file(p.id, render.result!!)
        log("render 640×360: ${(System.currentTimeMillis() - t1) / 1000} s for ${"%.1f".format(p.duration)} s of video, ${mp4.length() / 1024} KB")
        val ex = MediaExtractor().apply { setDataSource(mp4.absolutePath) }
        val tracks = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
        tracks.forEach { f -> log("track: ${f.getString(MediaFormat.KEY_MIME)} ${if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000 else -1} ms") }
        ex.release()
        assertTrue(tracks.any { it.getString(MediaFormat.KEY_MIME) == "video/avc" })
        assertTrue(tracks.any { it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm" })

        studio.thumbnails(p.id)
        val th = waitFor(p.id, JobKind.thumbnails, 5 * 60_000)
        assertEquals(null, th.error)
        p = studio.store.get(p.id)!!
        assertEquals(3, p.thumbnail.files.size)

        val out = File(inst.targetContext.getExternalFilesDir(null), "e2e").apply { mkdirs() }
        mp4.copyTo(File(out, "render.mp4"), overwrite = true)
        p.thumbnail.files.forEach { studio.store.file(p.id, it).copyTo(File(out, File(it).name), overwrite = true) }
        File(out, "report.txt").writeText(report.toString())
        File(out, "words.txt").writeText(p.words.zip(truth).joinToString("\n") { (w, t) -> "%-12s %.2f  truth %.2f".format(w.text, w.start, t) })
    }

    /** Caption sync alone, to measure timing accuracy with the phone's voice. */
    @Test fun syncOnly() {
        val testAssets = inst.context.assets
        val truthJson = testAssets.open("truth.json").bufferedReader().readText()
        val text = Regex("\"text\": \"([^\"]+)\"\\}\\s*$").find(truthJson)!!.groupValues[1]
        val truth = Regex("\"start\": ([\\d.]+), \"end\": ([\\d.]+)").findAll(truthJson).map { it.groupValues[1].toDouble() }.toList()
        var p = studio.store.create("Sync test")
        testAssets.open("narration.wav").use { input -> studio.store.file(p.id, "voice.wav").outputStream().use { input.copyTo(it) } }
        studio.store.update(p.id) { it.copy(script = text, audioFile = "voice.wav", narrator = "pip") }
        val t0 = System.currentTimeMillis()
        studio.sync(p.id)
        val sync = waitFor(p.id, JobKind.sync, 30 * 60_000)
        assertEquals(null, sync.error)
        p = studio.store.get(p.id)!!
        val errs = p.words.zip(truth).map { (w, t) -> abs(w.start - t) }.sorted()
        log("sync only: ${(System.currentTimeMillis() - t0) / 1000} s, method: ${p.syncMethod}")
        log("caption timing vs truth: median %.0f ms, mean %.0f ms, max %.0f ms".format(errs[errs.size / 2] * 1000, errs.average() * 1000, errs.last() * 1000))
        studio.store.delete(p.id)
    }
}
