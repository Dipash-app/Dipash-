package app.dipash.pipstudio

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import app.dipash.pipstudio.draw.Fonts
import app.dipash.pipstudio.draw.Ink
import app.dipash.pipstudio.edit.Asset
import app.dipash.pipstudio.edit.AssetKind
import app.dipash.pipstudio.edit.AudioMix
import app.dipash.pipstudio.edit.EditFrame
import app.dipash.pipstudio.edit.EditTimeline
import app.dipash.pipstudio.edit.EditTiming
import app.dipash.pipstudio.edit.Licence
import app.dipash.pipstudio.edit.Look
import app.dipash.pipstudio.edit.Motion
import app.dipash.pipstudio.edit.Overlay
import app.dipash.pipstudio.edit.OverlayKind
import app.dipash.pipstudio.edit.OverlayPos
import app.dipash.pipstudio.edit.Shot
import app.dipash.pipstudio.edit.Transition
import app.dipash.pipstudio.edit.EditRules
import app.dipash.pipstudio.model.Aspect
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.model.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class EditDrawTest {
    private val out = System.getProperty("pip.out")?.takeIf { it.isNotEmpty() }?.let { File(it).apply { mkdirs() } }

    @Test fun editFrames() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Fonts.load(ctx)
        val dir = File(ctx.cacheDir, "proj").apply { mkdirs() }
        // stand-in "downloaded" pictures: two of the bundled ones
        File(dir, "assets").mkdirs()
        listOf("tangle-room", "pip-desk-phone", "crowd-one-different").forEach { n ->
            ctx.assets.open("pictures/$n.jpg").use { i -> File(dir, "assets/$n.jpg").outputStream().use { i.copyTo(it) } }
        }
        val text = "In 1906 the city woke to a terrible shaking. Phones rang everywhere as people searched for news. " +
            "Soon the whole crowd gathered in the square."
        val words = text.split(" ").mapIndexed { i, w -> Word(w, i * 0.5, i * 0.5 + 0.4, "narrator", 0) }
        val starts = app.dipash.pipstudio.edit.Queries.shotStarts(words)
        assertEquals(3, starts.size)
        val assets = listOf(
            Asset("a1", AssetKind.image, "Wikimedia Commons", "Room", "assets/tangle-room.jpg", 1920, 1071, licence = Licence.cc0, creator = "Arnold Genthe", pageUrl = "https://commons.wikimedia.org/x"),
            Asset("a2", AssetKind.image, "Pexels", "Desk", "assets/pip-desk-phone.jpg", 1920, 1071, licence = Licence.pexels),
            Asset("a3", AssetKind.image, "Link", "Crowd", "assets/crowd-one-different.jpg", 1920, 1071, licence = Licence.unknown),
        )
        val shots = listOf(
            Shot("s1", starts[0], "a1", look = Look.archive, motion = Motion.pushIn),
            Shot("s2", starts[1], "a2", transition = Transition.fade, look = Look.paper),
            Shot("s3", starts[2], "a3", transition = Transition.dip, look = Look.cinematic),
        )
        val overlays = listOf(
            Overlay("o1", OverlayKind.text, 0, 3, "San Francisco, 1906", pos = OverlayPos.lowerThird),
            Overlay("o2", OverlayKind.arrow, starts[1] + 1, starts[1] + 5, pos = OverlayPos.topRight, color = "#E8532B"),
            Overlay("o3", OverlayKind.title, starts[2], starts[2] + 2, "Chapter 2: The Crowd"),
        )
        val p = Project(id = "e", title = "Test", words = words, duration = words.last().end + 0.5,
            edit = EditTimeline(assets = assets, shots = shots, overlays = overlays))
        val f = EditFrame(p, dir, Aspect.wide, 540, forExport = false, brand = null, host = null)
        val b = Bitmap.createBitmap(f.width, f.height, Bitmap.Config.ARGB_8888)
        val ink = Ink(Canvas(b))
        val times = EditTiming.shots(p)
        println(times.joinToString { "%.1f–%.1f".format(it.start, it.end) })
        val t1 = times[1].start
        listOf(1.0, t1 - 0.25, t1 + 1.0, times[2].start + 0.5, times[2].start + 2.5).forEachIndexed { i, t ->
            f.draw(ink, t)
            out?.let { d -> File(d, "edit-$i.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        // licence check flags the unknown link; credits include the Wikimedia photo
        assertEquals(listOf("a3"), EditRules.licenceIssues(p).map { it.id })
        val credits = EditRules.credits(p)
        println(credits)
        assertTrue("Arnold Genthe" in credits && "Pexels" in credits)
    }

    @Test fun duckingFollowsSpeech() {
        val rate = 44100
        val voice = ShortArray(rate * 3)
        for (i in rate until 2 * rate) voice[i] = (8000 * kotlin.math.sin(i * 0.05)).toInt().toShort()   // speech in the middle second
        val env = AudioMix.duckEnvelope(AudioMix.speechFrames(voice))
        assertTrue(env[50] > 0.95f)        // before speech: full music
        assertTrue(env[180] < 0.35f)       // during speech: ducked
        assertTrue(env[299] > 0.5f)        // recovering after
    }
}
