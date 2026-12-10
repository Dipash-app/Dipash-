package app.dipash.pipstudio.ai

import app.dipash.pipstudio.core.castOf
import app.dipash.pipstudio.core.charactersFor
import app.dipash.pipstudio.core.makeCharacter
import app.dipash.pipstudio.core.parseScript
import app.dipash.pipstudio.data.Store
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.model.Scene
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/**
 * Plans scenes with the on-phone model: first who the video needs (casting), then each scene in turn with the story
 * so far, the owner's directions and the scene's own request. Progress is saved after every scene, locked scenes are
 * left alone, and a scene the model can't fill in keeps its rules-planned version.
 */
class AiDirector(private val store: Store, private val brain: suspend (system: String, prompt: String, maxTokens: Int) -> String) {

    /** Notes in ( ) or [ ] that fall inside each scene, by word timing. */
    private fun notesFor(p: Project, all: List<Character>, scene: Scene): String {
        val parsed = parseScript(p.syncedScript ?: p.script, all, p.narrator)
        if (parsed.words.size != p.words.size) return ""
        val first = p.words.indexOfFirst { it.start >= scene.start - 0.05 }.takeIf { it >= 0 } ?: return ""
        val last = p.words.indexOfLast { it.start < scene.end }
        return parsed.directions.filter { it.atWord in first..(last + 1) }.joinToString(". ") { it.text }
    }

    private fun speakerName(p: Project, all: List<Character>, scene: Scene): String? {
        val mid = (scene.start + scene.end) / 2
        val w = p.words.minByOrNull { kotlin.math.abs((it.start + it.end) / 2 - mid) } ?: return null
        return if (w.speaker == "narrator") "a narrator (off screen)" else all.firstOrNull { it.id == w.speaker }?.name
    }

    /** Ask the model who the video needs, and draw anyone new. */
    suspend fun cast(id: String) {
        val p = store.get(id) ?: return
        val saved = store.characters.value
        val all = charactersFor(p, saved)
        val host = castOf(p, all).first()
        val answer = runCatching { brain(SceneForm.CASTING_SYSTEM, SceneForm.castingPrompt(p.script, host.name, p.directorPrompt), 160) }.getOrNull() ?: return
        val specs = SceneForm.parseCasting(answer)
        store.update(id) { cur ->
            val have = charactersFor(cur, saved)
            val taken = have.map { it.id }.toMutableSet()
            val made = specs.filter { s ->
                have.none { c -> c.name.equals(s.name, true) || c.aliases.any { a -> a.equals(s.role, true) || a.equals(s.name, true) } }
            }.map { makeCharacter(it, taken).also { c -> taken += c.id } }
            cur.copy(extraCharacters = cur.extraCharacters + made)
        }
    }

    /**
     * Plan every unlocked scene, or just [onlyScene]. Returns a summary for the owner.
     */
    suspend fun plan(id: String, onlyScene: String? = null, report: (Float, String) -> Unit): String {
        val start = store.get(id) ?: error("Project not found.")
        if (start.scenes.isEmpty()) error("Sync captions first: scenes are planned from the timed script.")
        if (onlyScene == null) { report(0.01f, "Casting: who does this video need?"); cast(id) }
        val todo = store.get(id)!!.scenes.filter { if (onlyScene != null) it.id == onlyScene else !it.locked }.map { it.id }
        var ok = 0; var kept = 0
        var failedInARow = 0
        var lastError: Throwable? = null
        todo.forEachIndexed { n, sid ->
            coroutineContext.ensureActive()
            report(0.05f + 0.95f * n / todo.size, "Scene ${n + 1} of ${todo.size}…")
            val p = store.get(id) ?: return@forEachIndexed
            val idx = p.scenes.indexOfFirst { it.id == sid }
            if (idx < 0) return@forEachIndexed
            val scene = p.scenes[idx]
            val saved = store.characters.value
            val all = charactersFor(p, saved)
            val cast = castOf(p, all, p.words.map { it.speaker }.toSet()).take(8)
            val story = p.scenes.subList(maxOf(0, idx - 2), idx).joinToString(" … ") { it.text.take(180) }
            val prompt = SceneForm.scenePrompt(scene.text, story, p.directorPrompt, scene.prompt, notesFor(p, all, scene), cast, speakerName(p, all, scene))
            val answer = runCatching { brain(SceneForm.SCENE_SYSTEM, prompt, 120) }.onSuccess { failedInARow = 0 }.getOrElse { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (onlyScene != null) throw e
                lastError = e
                // the model keeps failing (often: the app left the screen, which Android's AI doesn't allow): stop clearly
                if (++failedInARow >= 3) error("The on-phone AI stopped answering (${lastError?.message}). Keep Pip Studio open on screen while it plans, then try again; finished scenes are kept.")
                ""
            }
            val parsed = SceneForm.parseScene(answer, scene, all, cast.first().id)
            if (parsed.understood) ok++ else kept++
            store.update(id) { cur ->
                cur.copy(
                    scenes = cur.scenes.map { if (it.id == sid) (if (parsed.understood) parsed.scene.copy(locked = onlyScene != null) else it) else it },
                    extraCharacters = cur.extraCharacters + parsed.newCharacters.filter { c -> cur.extraCharacters.none { it.id == c.id } },
                )
            }
        }
        report(1f, "Done")
        return when {
            onlyScene != null && ok == 1 -> "Scene redone by the on-phone AI."
            onlyScene != null -> "The on-phone AI's answer couldn't be used; the scene is unchanged. Try simpler words."
            else -> "Planned $ok of ${todo.size} scenes with the on-phone AI" + if (kept > 0) "; $kept kept from the built-in planner." else "."
        }
    }
}
