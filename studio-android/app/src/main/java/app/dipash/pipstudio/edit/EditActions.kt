package app.dipash.pipstudio.edit

import app.dipash.pipstudio.data.Store
import app.dipash.pipstudio.model.CaptionFont
import app.dipash.pipstudio.model.CaptionKind
import app.dipash.pipstudio.model.CaptionPosition
import app.dipash.pipstudio.model.CaptionStyle
import app.dipash.pipstudio.model.Project

/** Undo/redo for the timeline (kept while the app runs) and named versions (kept in the project). */
class History(private val store: Store) {
    private val undo = HashMap<String, ArrayDeque<EditTimeline>>()
    private val redo = HashMap<String, ArrayDeque<EditTimeline>>()
    private val _tick = kotlinx.coroutines.flow.MutableStateFlow(0)
    val tick: kotlinx.coroutines.flow.StateFlow<Int> = _tick

    /** Change the timeline, remembering the old one for undo. */
    fun edit(id: String, change: (EditTimeline) -> EditTimeline) {
        val before = store.get(id)?.edit ?: return
        val after = change(before)
        if (after == before) return
        undo.getOrPut(id) { ArrayDeque() }.apply { addLast(before); while (size > 60) removeFirst() }
        redo[id]?.clear()
        store.update(id) { it.copy(edit = after) }
        _tick.value++
    }

    fun canUndo(id: String) = undo[id]?.isNotEmpty() == true
    fun canRedo(id: String) = redo[id]?.isNotEmpty() == true

    fun undo(id: String) {
        val prev = undo[id]?.removeLastOrNull() ?: return
        val now = store.get(id)?.edit ?: return
        redo.getOrPut(id) { ArrayDeque() }.addLast(now)
        store.update(id) { it.copy(edit = prev) }; _tick.value++
    }

    fun redo(id: String) {
        val next = redo[id]?.removeLastOrNull() ?: return
        val now = store.get(id)?.edit ?: return
        undo.getOrPut(id) { ArrayDeque() }.addLast(now)
        store.update(id) { it.copy(edit = next) }; _tick.value++
    }

    fun saveVersion(id: String, name: String) = store.update(id) { p ->
        p.copy(versions = (listOf(Snapshot(name.ifBlank { "Version ${p.versions.size + 1}" }, System.currentTimeMillis(), p.edit)) + p.versions).take(20))
    }

    fun restore(id: String, v: Snapshot) = edit(id) { v.timeline }
}

object EditRules {
    /** Assets actually used in the video. */
    fun used(p: Project): List<Asset> {
        val ids = p.edit.shots.mapNotNull { it.assetId } + p.edit.overlays.mapNotNull { it.assetId } + p.edit.audio.map { it.assetId }
        return p.edit.assets.filter { it.id in ids }
    }

    /** Anything that isn't clearly fine for a monetised video. */
    fun licenceIssues(p: Project): List<Asset> = used(p).filter { !it.licence.safe }

    /** Credits for the description: everything that asks for attribution, plus a thank-you line for the libraries. */
    fun credits(p: Project): String {
        val used = used(p)
        if (used.isEmpty()) return ""
        val lines = used.filter { it.licence.attribution || it.provider == "Wikimedia Commons" || it.provider == "Link" }.map { "• ${it.credit}" }
        val libs = used.map { it.provider }.filter { it in setOf("Pexels", "Pixabay", "Unsplash") }.distinct()
        return buildString {
            append("Credits")
            if (lines.isNotEmpty()) append("\n").append(lines.joinToString("\n"))
            if (libs.isNotEmpty()) append("\nStock media from ").append(libs.joinToString(", ")).append(".")
        }
    }

    /** Complete caption looks in one tap. */
    val PERSONALITIES: Map<String, CaptionStyle> = mapOf(
        "documentary" to CaptionStyle(CaptionKind.sentence, CaptionFont.Inter, 54, CaptionPosition.bottom, "#FFFFFF", "#FFD166", box = true, speakerColors = false),
        "cinematic" to CaptionStyle(CaptionKind.word, CaptionFont.Sora, 58, CaptionPosition.bottom, "#F2F0EA", "#E8C07D", box = false, speakerColors = false),
        "educational" to CaptionStyle(CaptionKind.word, CaptionFont.Poppins, 62, CaptionPosition.bottom, "#FFFFFF", "#FFD166", box = true, speakerColors = false),
        "minimal" to CaptionStyle(CaptionKind.sentence, CaptionFont.Inter, 46, CaptionPosition.bottom, "#FFFFFF", "#FFFFFF", box = false, speakerColors = false),
        "energetic" to CaptionStyle(CaptionKind.pop, CaptionFont.Poppins, 72, CaptionPosition.middle, "#FFFFFF", "#FFD166", box = false, speakerColors = false),
        "storytelling" to CaptionStyle(CaptionKind.karaoke, CaptionFont.Kalam, 64, CaptionPosition.bottom, "#FFFFFF", "#FF9E7A", box = true, speakerColors = false),
    )
}
