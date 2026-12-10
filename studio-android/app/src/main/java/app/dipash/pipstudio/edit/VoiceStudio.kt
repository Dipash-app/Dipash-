package app.dipash.pipstudio.edit

import app.dipash.pipstudio.audio.AudioDecoder
import app.dipash.pipstudio.data.Store
import app.dipash.pipstudio.model.Project
import java.io.File

/** Voice-over actions for Faceless Studio projects. Each one edits the pieces list; [rebuild] then makes the file. */
class VoiceStudio(private val store: Store) {

    /** Paragraphs of the script (blank lines split them), for recording one at a time. */
    fun paragraphs(p: Project): List<String> = p.script.replace("\r", "").split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }

    private fun fileLength(id: String, rel: String) = AudioDecoder.info(store.file(id, rel)).durationUs / 1e6

    /** Pause-shorten a fresh take using its own silences. */
    private fun tidy(id: String, seg: VoiceSegment, settings: VoiceSettings): List<VoiceSegment> {
        val mono = Voice.decodeMono(store.file(id, seg.file))
        val sil = Voice.silences(mono, Voice.RATE)
        return Voice.shortenPauses(seg, sil, settings.maxPause)
    }

    /** A recorded (or imported) take for one paragraph replaces that paragraph's earlier take. */
    fun addParagraphTake(id: String, paragraph: Int, takeFile: String) {
        val p = store.get(id) ?: return
        val len = fileLength(id, takeFile)
        val pieces = tidy(id, VoiceSegment(takeFile, 0.0, len, paragraph), p.edit.voiceSettings)
        store.update(id) { cur ->
            val kept = cur.edit.voice.filter { it.paragraph != paragraph && it.paragraph >= 0 }
            cur.copy(edit = cur.edit.copy(voice = (kept + pieces).sortedBy { it.paragraph }))
        }
    }

    /** One file with the whole narration replaces everything. */
    fun setWholeNarration(id: String, file: String) {
        val p = store.get(id) ?: return
        val len = fileLength(id, file)
        val pieces = tidy(id, VoiceSegment(file, 0.0, len, -1), p.edit.voiceSettings)
        store.update(id) { it.copy(edit = it.edit.copy(voice = pieces)) }
    }

    /**
     * Re-record the sentence made of words [first]..[last]: its stretch of narration is cut out (to the middle of the
     * pauses around it) and the new take goes in its place. Everything after it moves; nothing else changes.
     */
    fun replaceSentence(id: String, first: Int, last: Int, takeFile: String) {
        val p = store.get(id) ?: return
        val w = p.words
        if (first !in w.indices || last !in w.indices) return
        val a = if (first > 0) (w[first - 1].end + w[first].start) / 2 else 0.0
        val b = if (last < w.size - 1) (w[last].end + w[last + 1].start) / 2 else Voice.length(p.edit.voice)
        val len = fileLength(id, takeFile)
        val pieces = tidy(id, VoiceSegment(takeFile, 0.0, len, p.edit.voice.firstOrNull()?.paragraph ?: 0), p.edit.voiceSettings)
        store.update(id) { it.copy(edit = it.edit.copy(voice = Voice.replaceRange(it.edit.voice, a, b, pieces))) }
    }

    /** Re-apply pause shortening to every piece (after changing the setting). */
    fun reshortenAll(id: String) {
        val p = store.get(id) ?: return
        val byFile = p.edit.voice.groupBy { it.file }
        val rebuilt = mutableListOf<VoiceSegment>()
        val sil = byFile.keys.associateWith { f -> Voice.silences(Voice.decodeMono(store.file(id, f)), Voice.RATE) }
        // rejoin neighbouring pieces of the same file, then shorten again with the new setting
        var cur: VoiceSegment? = null
        for (s in p.edit.voice) {
            cur = if (cur != null && cur.file == s.file && s.inSec >= cur.outSec && s.inSec - cur.outSec < 3.0) cur.copy(outSec = s.outSec)
            else { cur?.let { rebuilt += Voice.shortenPauses(it, sil.getValue(it.file), p.edit.voiceSettings.maxPause) }; s }
        }
        cur?.let { rebuilt += Voice.shortenPauses(it, sil.getValue(it.file), p.edit.voiceSettings.maxPause) }
        store.update(id) { it.copy(edit = it.edit.copy(voice = rebuilt)) }
    }

    /** Make narration.wav from the pieces and point the project at it. */
    fun build(id: String, cancelled: () -> Boolean): Project {
        val p = store.get(id) ?: error("Project not found.")
        if (p.edit.voice.isEmpty()) error("Record or import your narration first.")
        val out = store.file(id, "narration.wav")
        Voice.build(store.dir(id), p.edit.voice, p.edit.voiceSettings, out, cancelled)
        return store.update(id) { it.copy(audioFile = "narration.wav", audioName = "Your narration", duration = Voice.length(it.edit.voice)) }!!
    }

    fun newTakeFile(id: String): File = File(store.dir(id), "voice/take-${System.currentTimeMillis()}.m4a").apply { parentFile?.mkdirs() }
}
