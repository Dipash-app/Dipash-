package app.dipash.pipstudio

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import app.dipash.pipstudio.audio.LipSync
import app.dipash.pipstudio.core.DirectorInput
import app.dipash.pipstudio.core.directScenes
import app.dipash.pipstudio.core.parseScript
import app.dipash.pipstudio.draw.EpisodeData
import app.dipash.pipstudio.draw.EpisodeFrame
import app.dipash.pipstudio.draw.Fonts
import app.dipash.pipstudio.draw.Ink
import app.dipash.pipstudio.draw.Puppet
import app.dipash.pipstudio.draw.REST
import app.dipash.pipstudio.draw.ThumbLayout
import app.dipash.pipstudio.draw.ThumbnailPainter
import app.dipash.pipstudio.draw.actionPose
import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.Aspect
import app.dipash.pipstudio.model.BUILT_IN_CHARACTERS
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.CaptionKind
import app.dipash.pipstudio.model.CaptionStyle
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Viseme
import app.dipash.pipstudio.model.Word
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws frames, sheets and thumbnails with real Skia graphics. Writes PNGs when -Dpip.out is set, for review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class DrawTest {
    private val out = System.getProperty("pip.out")?.takeIf { it.isNotEmpty() }?.let { File(it).apply { mkdirs() } }

    private fun save(b: Bitmap, name: String) {
        out?.let { dir -> File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun inkChanged(b: Bitmap): Boolean {
        var dark = 0
        for (y in 0 until b.height step 4) for (x in 0 until b.width step 4) if ((b.getPixel(x, y) and 0xFF) < 100) dark++
        return dark > 20
    }

    private val script = """
        (Pip walks to the classroom) [classroom]
        Pip: Professor Max, why is the sky blue?
        Max: Great question! Sunlight is made of every colour.
        - Blue light bounces around the most, so the sky looks blue.

        Pip: Wow, that is amazing!
    """.trimIndent()

    private fun project(): Project {
        val cast = BUILT_IN_CHARACTERS
        val parsed = parseScript(script, cast, "pip")
        val words = parsed.words.mapIndexed { i, w -> Word(w.text, 0.3 + i * 0.42, 0.3 + i * 0.42 + 0.34, w.speaker, w.line) }
        val duration = words.last().end + 1
        val scenes = directScenes(DirectorInput(words, parsed.words.map { it.paragraph }, parsed.directions, listOf(cast[0], cast[1]), "pip", duration))
        return Project(id = "t", title = "Why is the sky blue?", script = script, words = words,
            mouthCues = LipSync.cues(words, FloatArray(0), duration), scenes = scenes, duration = duration)
    }

    @Test fun episodeFrames() {
        Fonts.load(ApplicationProvider.getApplicationContext())
        val p = project()
        for ((aspect, styles) in listOf(Aspect.wide to listOf(CaptionKind.word, CaptionKind.karaoke), Aspect.tall to listOf(CaptionKind.pop))) {
            for (kind in styles) {
                val d = EpisodeData.of(p.copy(captions = CaptionStyle(kind = kind)), BUILT_IN_CHARACTERS, aspect, 540)
                val b = Bitmap.createBitmap(d.width, d.height, Bitmap.Config.ARGB_8888)
                val ink = Ink(Canvas(b))
                for (t in listOf(1.0, 4.4, 8.0, 12.5)) {
                    EpisodeFrame.draw(ink, d, t)
                    assertTrue(inkChanged(b))
                    save(b, "frame-${aspect.name}-${kind.name}-${t}")
                }
            }
        }
    }

    @Test fun characterSheets() {
        Fonts.load(ApplicationProvider.getApplicationContext())
        val cellW = 200; val cellH = 330
        for (c in BUILT_IN_CHARACTERS) {
            val exprs = Expression.entries
            val b = Bitmap.createBitmap(cellW * 5, cellH * 2, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(b); canvas.drawColor(-1)
            val ink = Ink(canvas)
            exprs.forEachIndexed { i, e ->
                ink.group {
                    canvas.translate((i % 5) * cellW.toFloat(), (i / 5) * cellH.toFloat())
                    canvas.scale(0.5f, 0.5f)
                    Puppet.draw(ink, c.look, REST, e, Viseme.X, 1f)
                }
            }
            save(b, "sheet-${c.id}-expressions")
            assertTrue(inkChanged(b))
        }
        val pip = BUILT_IN_CHARACTERS[0]
        val actions = Action.entries
        val b = Bitmap.createBitmap(cellW * 7, cellH * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b); canvas.drawColor(-1)
        val ink = Ink(canvas)
        actions.forEachIndexed { i, a ->
            ink.group {
                canvas.translate((i % 7) * cellW.toFloat(), (i / 7) * cellH.toFloat())
                canvas.scale(0.5f, 0.5f)
                Puppet.draw(ink, pip.look, actionPose(a, 0.9, false), Expression.neutral, if (i % 3 == 0) Viseme.D else Viseme.X, 1f)
            }
        }
        save(b, "sheet-pip-actions")
    }

    @Test fun thumbnails() {
        Fonts.load(ApplicationProvider.getApplicationContext())
        for (layout in ThumbLayout.entries) {
            val b = Bitmap.createBitmap(ThumbnailPainter.W, ThumbnailPainter.H, Bitmap.Config.ARGB_8888)
            ThumbnailPainter.draw(Canvas(b), "Why is the sky blue?", BUILT_IN_CHARACTERS[0], Expression.surprised, Background.classroom, Prop.question, layout)
            assertTrue(inkChanged(b))
            save(b, "thumb-${layout.name}")
        }
        val b = Bitmap.createBitmap(ThumbnailPainter.W, ThumbnailPainter.H, Bitmap.Config.ARGB_8888)
        ThumbnailPainter.draw(Canvas(b), "आसमान नीला क्यों है?", BUILT_IN_CHARACTERS[1], Expression.thinking, Background.park, Prop.lightbulb, ThumbLayout.right)
        save(b, "thumb-hindi")
    }

    @Test fun sciLoopsStyle() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Fonts.load(ctx)
        val script = """
            [bedroom]
            Pip: It's 2am. I'm so tired, but my brain won't stop thinking. What if I said the wrong thing?

            [room]
            The worry loop: one thought pulls the next, round and round.

            Pip: Maybe I should write it down in my journal.
        """.trimIndent()
        val cast = BUILT_IN_CHARACTERS
        val parsed = parseScript(script, cast, "pip")
        val words = parsed.words.mapIndexed { i, w -> Word(w.text, 0.3 + i * 0.42, 0.3 + i * 0.42 + 0.34, w.speaker, w.line) }
        val duration = words.last().end + 1
        var scenes = directScenes(DirectorInput(words, parsed.words.map { it.paragraph }, parsed.directions, listOf(cast[0]), "pip", duration))
        // the middle scene uses one of the owner's pictures
        scenes = scenes.mapIndexed { i, sc -> if (i == 1) sc.copy(image = "asset:pictures/tangle-room.jpg", showCast = false) else sc }
        val p = Project(id = "s", title = "Stuck in the loop", script = script, words = words,
            mouthCues = LipSync.cues(words, FloatArray(0), duration), scenes = scenes, duration = duration)
        val d = EpisodeData.of(p, cast, Aspect.wide, 540, app.dipash.pipstudio.draw.Pictures(ctx, null), app.dipash.pipstudio.model.Brand())
        val b = Bitmap.createBitmap(d.width, d.height, Bitmap.Config.ARGB_8888)
        val ink = Ink(Canvas(b))
        val times = scenes.map { (it.start + it.end) / 2 } + (d.duration - 0.5)
        times.forEachIndexed { i, t ->
            EpisodeFrame.draw(ink, d, t)
            assertTrue(inkChanged(b))
            save(b, "sci-frame-$i")
        }
        scenes.forEachIndexed { i, sc -> save(b.also { EpisodeFrame.draw(ink, d, sc.start + 0.05) }, "sci-start-$i") }
        for (layout in listOf(ThumbLayout.sketch, ThumbLayout.sketchMirror)) {
            val tb = Bitmap.createBitmap(ThumbnailPainter.W, ThumbnailPainter.H, Bitmap.Config.ARGB_8888)
            ThumbnailPainter.draw(Canvas(tb), "Stuck in the loop", cast[0], Expression.worried, Background.bedroom, Prop.tangle, layout, "Can't sleep?")
            save(tb, "sci-thumb-${layout.name}")
        }
        // Pip and the extra, expressions and actions
        val sheet = Bitmap.createBitmap(1400, 700, Bitmap.Config.ARGB_8888)
        val sc = Canvas(sheet); sc.drawColor(app.dipash.pipstudio.draw.PAPER)
        val si = Ink(sc)
        val poses = listOf(Expression.neutral to Action.idle, Expression.worried to Action.idle, Expression.happy to Action.wave,
            Expression.angry to Action.idle, Expression.thinking to Action.think, Expression.sad to Action.sad, Expression.surprised to Action.surprised)
        poses.forEachIndexed { i, (e, a) ->
            si.group { sc.translate(i * 200f, 0f); sc.scale(0.5f, 0.5f); Puppet.draw(si, cast[0].look, actionPose(a, 0.9, false), e, Viseme.X, 1f) }
            si.group { sc.translate(i * 200f, 350f); sc.scale(0.5f, 0.5f); Puppet.draw(si, cast.first { it.id == "extra" }.look, REST, e, Viseme.X, 1f) }
        }
        save(sheet, "sci-sheet")
    }
}
