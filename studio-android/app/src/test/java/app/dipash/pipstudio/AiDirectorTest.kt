package app.dipash.pipstudio

import androidx.test.core.app.ApplicationProvider
import app.dipash.pipstudio.ai.AiDirector
import app.dipash.pipstudio.ai.SceneForm
import app.dipash.pipstudio.core.DirectorInput
import app.dipash.pipstudio.core.directScenes
import app.dipash.pipstudio.core.parseScript
import app.dipash.pipstudio.data.Store
import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.Word
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The director end to end with a stand-in model (the real one only runs on a phone). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiDirectorTest {
    @Test fun plansWithAModel() = runBlocking {
        val store = Store(ApplicationProvider.getApplicationContext())
        val script = "Try tickling yourself. Nothing happens.\n\nBut if anyone else tickles you, you burst out laughing.\n\nA scientist explains why."
        var p = store.create("Tickle")
        val parsed = parseScript(script, store.characters.value, "pip")
        val words = parsed.words.mapIndexed { i, w -> Word(w.text, i * 0.5, i * 0.5 + 0.4, w.speaker, w.line) }
        val scenes = directScenes(DirectorInput(words, parsed.words.map { it.paragraph }, parsed.directions,
            store.characters.value.take(1), "pip", words.last().end + 1)).map { it.copy(locked = false) }
        p = store.update(p.id) { it.copy(script = script, syncedScript = script, words = words, scenes = scenes, directorPrompt = "keep it simple") }!!
        val prompts = mutableListOf<String>()
        val fake: suspend (String, String, Int) -> String = { system, prompt, _ ->
            prompts += prompt
            val narration = prompt.substringAfter("Narration of this scene:", "")
            when {
                system == SceneForm.CASTING_SYSTEM -> "Sam | best friend | child | hoodie\nDr Lee | scientist | adult | glasses"
                "anyone else" in narration -> "PLACE: room\nCAMERA: medium\nPROP: none\nSam: tickle to Pip, happy\nPip: wriggle, laughing"
                "scientist" in narration -> "PLACE: classroom\nPROP: lightbulb\nDr Lee: explain, happy\nPip: idle, curious"
                else -> "no idea"
            }
        }
        val summary = AiDirector(store, fake).plan(p.id) { _, _ -> }
        p = store.get(p.id)!!
        println(summary)
        assertTrue(p.extraCharacters.any { it.name == "Sam" } && p.extraCharacters.any { it.name == "Dr Lee" })
        val tickle = p.scenes.first { "anyone else" in it.text }
        val sam = p.extraCharacters.first { it.name == "Sam" }
        assertEquals(Action.tickle, tickle.cast.first { it.characterId == sam.id }.action)
        assertEquals(Action.wriggle, tickle.cast.first { it.characterId == "pip" }.action)
        assertEquals("ai", tickle.plannedBy)
        // the scene the model couldn't answer kept its built-in plan
        assertEquals("rules", p.scenes.first { "yourself" in it.text }.plannedBy)
        assertTrue(prompts.all { "keep it simple" in it })
        assertTrue(summary.startsWith("Planned 2 of 3"))
    }
}
