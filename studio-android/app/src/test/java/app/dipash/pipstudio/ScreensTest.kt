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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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

    @Test fun facelessScreens() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val studio = Studio(ctx)
        val text = "In 1906 the city woke to a terrible shaking. Phones rang everywhere as people searched for news."
        var p = studio.store.create("Quake")
        val words = text.split(" ").mapIndexed { i, w -> Word(w, i * 0.5, i * 0.5 + 0.4, "narrator", 0) }
        java.io.File(studio.store.dir(p.id), "assets").mkdirs()
        ctx.assets.open("pictures/tangle-room.jpg").use { i -> studio.store.file(p.id, "assets/a.jpg").outputStream().use { i.copyTo(it) } }
        val asset = app.dipash.pipstudio.edit.Asset("a1", app.dipash.pipstudio.edit.AssetKind.image, "Pexels", "Room", "assets/a.jpg", 1920, 1071,
            licence = app.dipash.pipstudio.edit.Licence.pexels)
        p = studio.store.update(p.id) { it.copy(kind = app.dipash.pipstudio.edit.ProjectKind.edit, script = text, syncedScript = text, words = words,
            duration = words.last().end + 0.5, edit = app.dipash.pipstudio.edit.EditTimeline(assets = listOf(asset),
                shots = listOf(app.dipash.pipstudio.edit.Shot("s1", 0, "a1"), app.dipash.pipstudio.edit.Shot("s2", 9)),
                overlays = listOf(app.dipash.pipstudio.edit.Overlay("o1", app.dipash.pipstudio.edit.OverlayKind.text, 0, 3, "San Francisco")),
                voice = listOf(app.dipash.pipstudio.edit.VoiceSegment("voice/t.m4a", 0.0, 9.0)))) }!!
        val pid = p.id
        var tab by androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent {
            PipTheme {
                val cur = studio.store.projects.collectAsState().value.first { it.id == pid }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    when (tab) {
                        0 -> app.dipash.pipstudio.ui.EditVoiceTab(studio, cur) {}
                        1 -> app.dipash.pipstudio.ui.StoryboardTab(studio, cur)
                        2 -> app.dipash.pipstudio.ui.TimelineTab(studio, cur, app.dipash.pipstudio.ui.Playhead())
                        3 -> app.dipash.pipstudio.ui.EditCaptionsTab(studio, cur, app.dipash.pipstudio.ui.Playhead())
                        4 -> app.dipash.pipstudio.ui.EditVideoTab(studio, cur)
                        else -> app.dipash.pipstudio.ui.MediaKeys(studio)
                    }
                }
            }
        }
        val expect = listOf("Build narration and sync captions", "Visual hunter", "Timeline", "Caption personality", "Channel end card", "Pexels")
        expect.forEachIndexed { i, s ->
            tab = i
            rule.waitForIdle()
            assertTrue("tab $i: $s", rule.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty())
        }
    }
}
