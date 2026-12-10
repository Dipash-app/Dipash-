package app.dipash.pipstudio

import app.dipash.pipstudio.core.DirectorInput
import app.dipash.pipstudio.core.captionLines
import app.dipash.pipstudio.core.directScenes
import app.dipash.pipstudio.core.parseScript
import app.dipash.pipstudio.core.toSrt
import app.dipash.pipstudio.core.toVtt
import app.dipash.pipstudio.core.visemeAt
import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.BUILT_IN_CHARACTERS
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.Camera
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.MouthCue
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Scene
import app.dipash.pipstudio.model.Viseme
import app.dipash.pipstudio.model.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val cast = BUILT_IN_CHARACTERS

    private fun timed(text: String, speaker: String = "pip") =
        text.split(" ").mapIndexed { i, t -> Word(t, i * 0.4, i * 0.4 + 0.3, speaker, 0) }

    @Test fun speakersNarratorDirections() {
        val p = parseScript("Pip: Hello there!\nProfessor Max: Good question.\nA plain line.\n\n(Pip waves) [park] Max: Bye", cast, "narrator")
        assertEquals(listOf("pip", "pip", "max", "max", "narrator", "narrator", "narrator", "max"), p.words.map { it.speaker })
        assertEquals("Hello", p.words[0].text)
        assertEquals(2, p.directions.size)
        assertEquals("Pip waves", p.directions[0].text)
        assertEquals(1, p.words[7].paragraph)
    }

    @Test fun unknownPrefixIsSpoken() {
        val p = parseScript("Note: this is spoken", cast, "pip")
        assertEquals("Note:", p.words[0].text)
        assertEquals("pip", p.words[0].speaker)
    }

    @Test fun continuationAndHindi() {
        val p = parseScript("Pip: नमस्ते दोस्तों!\n- आज एक सवाल है।", cast, "narrator")
        assertEquals(List(6) { "pip" }, p.words.map { it.speaker })
        assertEquals("दोस्तों!", p.words[1].text)
    }

    @Test fun captionsBreakAtSentences() {
        val lines = captionLines(timed("One two three. Four five six seven eight nine ten eleven twelve."))
        assertEquals("One two three.", lines[0].text)
        assertTrue(lines.zipWithNext().all { (a, b) -> b.start >= a.start })
        assertTrue(lines.all { it.words.size <= 7 })
    }

    @Test fun srtAndVtt() {
        val w = timed("Hello world.")
        assertTrue(toSrt(w).startsWith("1\n00:00:00,000 --> 00:00:00,700\nHello world.\n"))
        assertTrue(toVtt(w).startsWith("WEBVTT\n\n00:00:00.000 --> 00:00:00.700\nHello world."))
    }

    @Test fun onlySpeakerMovesMouth() {
        val words = timed("Hi there", "max")
        val cues = listOf(MouthCue(0.0, 1.0, Viseme.D))
        assertEquals(Viseme.D, visemeAt(0.1, "max", words, cues))
        assertEquals(Viseme.X, visemeAt(0.1, "pip", words, cues))
    }

    @Test fun directorTilesAndHonoursPlace() {
        val script = "Pip: Hello everyone, welcome back!\n\n[classroom]\nPip: Professor Max, why is the sky blue?\n" +
            "Max: Sunlight is made of many colours, and blue light bounces around the most."
        val parsed = parseScript(script, cast, "pip")
        val words = parsed.words.mapIndexed { i, w -> Word(w.text, i * 0.45, i * 0.45 + 0.35, w.speaker, w.line) }
        val scenes = directScenes(DirectorInput(words, parsed.words.map { it.paragraph }, parsed.directions,
            listOf(cast[0], cast[1]), "pip", words.last().end + 1))
        assertEquals(0.0, scenes[0].start, 0.0)
        for (i in 1 until scenes.size) assertEquals(scenes[i - 1].end, scenes[i].start, 1e-9)
        assertEquals(Action.wave, scenes[0].cast[0].action)
        val maxScene = scenes.first { "Sunlight" in it.text }
        assertEquals(Background.classroom, maxScene.background)
        assertEquals(listOf("max", "pip"), maxScene.cast.map { it.characterId }.sorted())
    }

    @Test fun directorKeepsLocked() {
        val words = timed("Hello there friends. This is a test of locking.")
        val locked = Scene("x", 0.0, 2.0, "mine", Expression.happy, Background.space, Prop.star, Camera.wide, emptyList(), locked = true)
        val scenes = directScenes(DirectorInput(words, words.map { 0 }, emptyList(), listOf(cast[0]), "pip", 5.0, listOf(locked)))
        assertEquals(Background.space, scenes[0].background)
        for (i in 1 until scenes.size) assertEquals(scenes[i - 1].end, scenes[i].start, 1e-9)
    }
}
