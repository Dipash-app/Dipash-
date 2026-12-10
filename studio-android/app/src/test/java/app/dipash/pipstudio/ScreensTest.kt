package app.dipash.pipstudio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.dipash.pipstudio.core.DirectorInput
import app.dipash.pipstudio.core.castRoles
import app.dipash.pipstudio.core.charactersFor
import app.dipash.pipstudio.core.castOf
import app.dipash.pipstudio.core.directScenes
import app.dipash.pipstudio.core.parseScript
import app.dipash.pipstudio.model.Word
import app.dipash.pipstudio.ui.PipTheme
import app.dipash.pipstudio.ui.ScenesTab
import app.dipash.pipstudio.ui.SettingsScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The new screens compose without crashing, with real data. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private fun studioWithProject(): Pair<Studio, String> {
        val studio = Studio(ApplicationProvider.getApplicationContext())
        val script = "Try tickling yourself. Nothing happens.\n\nBut if anyone else tickles you, you burst out laughing."
        var p = studio.store.create("Tickle")
        p = studio.store.update(p.id) { castRoles(it.copy(script = script, syncedScript = script, cast = listOf("pip")), studio.store.characters.value) }!!
        val all = charactersFor(p, studio.store.characters.value)
        val parsed = parseScript(script, all, "pip")
        val words = parsed.words.mapIndexed { i, w -> Word(w.text, i * 0.5, i * 0.5 + 0.4, w.speaker, w.line) }
        val scenes = directScenes(DirectorInput(words, parsed.words.map { it.paragraph }, parsed.directions, castOf(p, all, setOf("pip")), "pip", words.last().end + 1))
        studio.store.update(p.id) { it.copy(words = words, scenes = scenes, duration = words.last().end + 1) }
        return studio to p.id
    }

    @Test fun scenesTab() {
        val (studio, id) = studioWithProject()
        rule.setContent { PipTheme { Column(Modifier.verticalScroll(rememberScrollState())) { ScenesTab(studio, studio.store.get(id)!!) } } }
        rule.waitForIdle()
        rule.onNodeWithText("AI director").assertExists()
        rule.onNodeWithText("People in this video").assertExists()
        assertTrue(rule.onAllNodesWithText("Friend").fetchSemanticsNodes().size >= 2) // in the list and acting in a scene
        assertTrue(rule.onAllNodesWithText("Redo this scene with the AI").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun settings() {
        val (studio, _) = studioWithProject()
        rule.setContent { PipTheme { SettingsScreen(studio) {} } }
        rule.waitForIdle()
        rule.onNodeWithText("AI scene director").assertExists()
    }
}
