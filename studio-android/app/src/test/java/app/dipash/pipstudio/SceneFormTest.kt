package app.dipash.pipstudio

import app.dipash.pipstudio.ai.AiDirector
import app.dipash.pipstudio.ai.SceneForm
import app.dipash.pipstudio.core.Age
import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.BUILT_IN_CHARACTERS
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.Camera
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Scene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneFormTest {
    private val cast = BUILT_IN_CHARACTERS.filter { it.id in setOf("pip", "max") }
    private val base = Scene("s3", 4.0, 9.0, "But if anyone else tickles you, you burst out laughing.", background = Background.stage)

    @Test fun parsesAWellFormedAnswer() {
        val answer = """
            PLACE: room
            CAMERA: medium
            PROP: none
            Friend: tickle to Pip, happy
            Pip: wriggle, laughing
        """.trimIndent()
        val r = SceneForm.parseScene(answer, base, cast, "pip")
        assertTrue(r.understood)
        assertEquals(Background.room, r.scene.background)
        assertEquals(Camera.medium, r.scene.camera)
        assertEquals(1, r.newCharacters.size)               // "Friend" was drawn on the spot
        val friend = r.scene.cast.first { it.characterId == r.newCharacters[0].id }
        assertEquals(Action.tickle, friend.action)
        assertEquals("pip", friend.target)
        val pip = r.scene.cast.first { it.characterId == "pip" }
        assertEquals(Action.wriggle, pip.action)
        assertEquals(Expression.laughing, pip.expression)
        assertEquals("ai", r.scene.plannedBy)
    }

    @Test fun acceptsMessyAnswers() {
        val answer = """
            Sure! Here is the scene:
            **Place:** the bedroom
            - Camera: close up
            Prop: thought bubble
            - **Professor Max**: explaining to pip, Excited
            * Pip: listening, curious
        """.trimIndent()
        val r = SceneForm.parseScene(answer, base, cast, "pip")
        assertTrue(r.understood)
        assertEquals(Background.bedroom, r.scene.background)
        assertEquals(Camera.close, r.scene.camera)
        assertEquals(Prop.thought, r.scene.prop)
        assertTrue(r.newCharacters.isEmpty())
        val max = r.scene.cast.first { it.characterId == "max" }
        assertEquals(Action.explain, max.action)
        assertEquals(Expression.happy, max.expression)
        assertEquals(Expression.curious, r.scene.cast.first { it.characterId == "pip" }.expression)
    }

    @Test fun keepsTheSceneWhenNothingIsUsable() {
        val r = SceneForm.parseScene("I'm sorry, I can't help with that.", base, cast, "pip")
        assertFalse(r.understood)
        assertEquals(base, r.scene)
    }

    @Test fun parsesCasting() {
        val specs = SceneForm.parseCasting("""
            Friend | classmate | child | short hair, hoodie
            - Doctor | neuroscientist | adult | glasses, lab coat
            NONE
        """.trimIndent())
        assertEquals(listOf("Friend", "Doctor"), specs.map { it.name })
        assertEquals(Age.child, specs[0].age)
    }

    @Test fun promptHasEverything() {
        val prompt = SceneForm.scenePrompt(base.text, "Pip tries to tickle himself.", "Pip talks to school friends", "a friend sneaks up",
            "Friend tickles Pip", cast, "Pip")
        listOf("Directions for the whole video", "Story so far", "Cast: Pip", "Speaking: Pip", "Stage notes", "Narration of this scene", "asks for this scene")
            .forEach { assertTrue(it, it in prompt) }
        assertTrue(SceneForm.SCENE_SYSTEM.contains("tickle") && SceneForm.SCENE_SYSTEM.contains("wriggle"))
    }

    @Suppress("unused") private val usesDirector = AiDirector::class
}
