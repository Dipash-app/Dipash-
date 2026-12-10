package app.dipash.pipstudio.core

import android.content.Context
import app.dipash.pipstudio.audio.Aligner
import app.dipash.pipstudio.audio.AudioDecoder
import app.dipash.pipstudio.audio.Features
import app.dipash.pipstudio.audio.LipSync
import app.dipash.pipstudio.audio.ReferenceVoice
import app.dipash.pipstudio.audio.SR
import app.dipash.pipstudio.data.Store
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.model.Word
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/** The project's cast for planning: the chosen cast, the narrator if they're a character, and anyone who speaks. */
fun castOf(p: Project, all: List<Character>, speakers: Collection<String> = emptyList()): List<Character> {
    val ids = LinkedHashSet<String>()
    if (p.narrator != "narrator" && all.any { it.id == p.narrator }) ids += p.narrator
    ids += p.cast
    ids += speakers.filter { it != "narrator" }
    val cast = ids.mapNotNull { id -> all.firstOrNull { it.id == id } }
    // people made for this video come after the chosen cast (the first is the host)
    return (cast.ifEmpty { all.take(1) } + p.extraCharacters).distinctBy { it.id }
}

/** Saved characters plus the ones made for this video. */
fun charactersFor(p: Project, saved: List<Character>) = (saved + p.extraCharacters).distinctBy { it.id }

/** Draw characters for roles the script needs that the video doesn't have yet. */
fun castRoles(p: Project, saved: List<Character>): Project {
    val have = charactersFor(p, saved)
    // a role is covered only by someone already in this video (not by any saved character)
    val inVideo = saved.filter { it.id in p.cast } + p.extraCharacters
    val needed = rolesFromScript(p.script).filter { spec ->
        inVideo.none { c -> c.aliases.any { a -> a in spec.aliases } || (!c.builtIn && (c.name.equals(spec.name, true) || c.role.equals(spec.role, true))) }
    }
    if (needed.isEmpty()) return p
    val taken = have.map { it.id }.toMutableSet()
    val made = needed.map { spec -> makeCharacter(spec, taken).also { taken += it.id } }
    return p.copy(extraCharacters = p.extraCharacters + made)
}

class Pipeline(private val context: Context, private val store: Store) {

    /**
     * Caption sync: decode the recording, read the script with the phone's voice, align, lip-sync, plan scenes.
     * [progress] gets (0..1, message).
     */
    suspend fun sync(id: String, progress: (Float, String) -> Unit) = withContext(Dispatchers.Default) {
        val p = store.get(id) ?: error("Project not found.")
        val audioName = p.audioFile ?: error("Add your audio first.")
        val all = store.characters.value
        val parsed = parseScript(p.script, all, p.narrator)
        if (parsed.words.isEmpty()) error("The script has no spoken words yet.")

        progress(0.02f, "Reading your audio…")
        val ctx = coroutineContext
        val cancelled = { !ctx[kotlinx.coroutines.Job]!!.isActive }
        val audio = AudioDecoder.decodeMono16k(store.file(id, audioName), cancelled)
        ensureActive()
        val duration = audio.size.toDouble() / SR
        if (duration < 0.5) error("The audio is too short.")
        val texts = parsed.words.map { it.text }

        progress(0.12f, "Reading the script with the phone's voice…")
        var method = ""
        val timings = ReferenceVoice.open(context, p.language.locale).fold(
            onSuccess = { voice ->
                try { try {
                    var ref = voice.build(texts, 1f) { progress(0.12f + 0.3f * it, "Reading the script with the phone's voice…") }
                    // read again at a matching speed when the owner speaks much faster or slower
                    val span = Aligner.speechSpan(Aligner.voicedMask(audio))
                    val ratio = (span.last - span.first + 1).toDouble() * app.dipash.pipstudio.audio.HOP / ref.audio.size.coerceAtLeast(1)
                    if (abs(ratio - 1) > 0.12) {
                        val rate = (1 / ratio).toFloat().coerceIn(0.4f, 3f)
                        ref = voice.build(texts, rate) { progress(0.42f + 0.2f * it, "Matching your speed…") }
                    }
                    ensureActive()
                    progress(0.65f, "Matching words to your voice…")
                    method = "Matched to your voice"
                    Aligner.align(audio, ref, cancelled)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (e: InterruptedException) { throw e
                } catch (e: Exception) {
                    // the voice failed partway (no voice data, engine crash): still give captions, with rough timing
                    method = "Estimated: the phone's voice couldn't read the script (${e.message}). Check Settings › Voice, or nudge lines by hand."
                    Aligner.estimate(audio, texts)
                } } finally { voice.close() }
            },
            onFailure = { e ->
                method = "Estimated: ${e.message} Install a voice in Settings › Text-to-speech for exact timing, or nudge lines by hand."
                Aligner.estimate(audio, texts)
            },
        )
        ensureActive()
        val words = parsed.words.mapIndexed { i, w -> Word(w.text, timings[i].start, timings[i].end, w.speaker, w.line) }

        progress(0.85f, "Lip-sync…")
        val cues = LipSync.cues(words, Features.rms(audio), duration)

        progress(0.92f, "Planning scenes…")
        val fresh = store.update(id) { castRoles(it, all) } ?: error("Project not found.")
        val cast = castOf(fresh, charactersFor(fresh, all), words.map { it.speaker }.toSet())
        val scenes = directScenes(DirectorInput(words, parsed.words.map { it.paragraph }, parsed.directions, cast,
            fresh.narrator, duration, fresh.scenes.filter { it.locked }))
        store.update(id) { cur ->
            var next = cur.copy(words = words, mouthCues = cues, scenes = scenes, duration = duration,
                syncedScript = p.script, syncMethod = method)
            next = withSuggestions(next, cast)
            next
        }
        progress(1f, "Done")
    }

    /** Plan the scenes again (keeps locked scenes). */
    fun replan(id: String) {
        val p = store.get(id) ?: return
        if (p.words.isEmpty()) return
        val saved = store.characters.value
        val p2 = store.update(id) { castRoles(it, saved) } ?: return
        val all = charactersFor(p2, saved)
        val parsed = parseScript(p.syncedScript ?: p.script, all, p.narrator)
        if (parsed.words.size != p.words.size) return
        val cast = castOf(p2, all, p.words.map { it.speaker }.toSet())
        val scenes = directScenes(DirectorInput(p.words, parsed.words.map { it.paragraph }, parsed.directions, cast,
            p.narrator, p.duration, p.scenes.filter { it.locked }))
        store.update(id) { it.copy(scenes = scenes) }
    }

    private fun withSuggestions(p: Project, cast: List<Character>): Project {
        val sug = suggestPublishText(p.title, p.words, p.scenes, cast)
        val pub = p.publish
        return p.copy(
            publish = pub.copy(
                title = pub.title.ifBlank { sug.title },
                description = pub.description.ifBlank { sug.description },
                tags = pub.tags.ifEmpty { sug.tags },
            ),
            thumbnail = p.thumbnail.copy(text = p.thumbnail.text.ifBlank { p.title }),
        )
    }
}
