package app.dipash.pipstudio

import app.dipash.pipstudio.core.DirectorInput
import app.dipash.pipstudio.core.castOf
import app.dipash.pipstudio.core.castRoles
import app.dipash.pipstudio.core.charactersFor
import app.dipash.pipstudio.core.directScenes
import app.dipash.pipstudio.core.makeCharacter
import app.dipash.pipstudio.core.parseScript
import app.dipash.pipstudio.core.rolesFromScript
import app.dipash.pipstudio.core.RoleSpec
import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.BUILT_IN_CHARACTERS
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Hair
import app.dipash.pipstudio.model.Outfit
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.model.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CastingTest {
    private val script = """
        Try something right now. Run your fingers lightly across your own palm and tickle yourself. Nothing happens, right?

        But if anyone else tickles you, you burst out laughing. Even when you know it's coming.

        Your brain predicts your own touch, so it turns the feeling down. A doctor can show this with a simple experiment.
    """.trimIndent()

    @Test fun findsRolesAndDrawsThem() {
        val roles = rolesFromScript(script)
        assertTrue(roles.any { it.role == "friend" })
        assertTrue(roles.any { it.role == "doctor" })
        val doc = makeCharacter(RoleSpec("Doctor", "doctor"))
        assertEquals(Outfit.labcoat, doc.look.outfit)
        val grandma = makeCharacter(RoleSpec("Grandma", "grandma"))
        assertTrue(grandma.look.hair in setOf(Hair.bun, Hair.bob, Hair.curly))
        // the same role always looks the same
        assertEquals(makeCharacter(RoleSpec("Friend", "friend")).look, makeCharacter(RoleSpec("Friend", "friend")).look)
    }

    @Test fun ticklingScenes() {
        val saved = BUILT_IN_CHARACTERS
        val p = castRoles(Project(id = "t", script = script, narrator = "pip", cast = listOf("pip")), saved)
        val all = charactersFor(p, saved)
        val parsed = parseScript(script, all, "pip")
        val words = parsed.words.mapIndexed { i, w -> Word(w.text, i * 0.4, i * 0.4 + 0.3, w.speaker, w.line) }
        val scenes = directScenes(DirectorInput(words, parsed.words.map { it.paragraph }, parsed.directions,
            castOf(p, all, setOf("pip")), "pip", words.last().end + 1))
        scenes.forEach { s -> println("${s.text.take(50)} -> " + s.cast.joinToString { "${it.characterId}:${it.action}${it.target?.let { t -> "→$t" } ?: ""}" }) }
        // tickling yourself: Pip alone, tickling, nothing happens
        val self = scenes.first { "yourself" in it.text }
        val pipSelf = self.cast.first { it.characterId == "pip" }
        assertEquals(Action.tickle, pipSelf.action)
        assertEquals(null, pipSelf.target)
        // someone else tickles: a friend comes in, tickles Pip, Pip wriggles and laughs
        val other = scenes.first { "anyone else" in it.text }
        val friend = other.cast.firstOrNull { it.characterId.startsWith("gen-friend") }
        assertNotNull(friend)
        assertEquals(Action.tickle, friend!!.action)
        assertEquals("pip", friend.target)
        val pip = other.cast.first { it.characterId == "pip" }
        assertEquals(Action.wriggle, pip.action)
        assertEquals(Expression.laughing, pip.expression)
        // they face each other
        assertTrue((friend.x < pip.x) != friend.flip)
    }
}
