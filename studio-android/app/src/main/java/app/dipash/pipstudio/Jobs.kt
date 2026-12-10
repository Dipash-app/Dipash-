package app.dipash.pipstudio

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class JobKind(val label: String) { sync("Caption sync"), render("Render"), thumbnails("Thumbnails"), upload("YouTube upload"), director("AI scene planning"), hunt("Finding visuals") }

data class JobState(
    val projectId: String,
    val kind: JobKind,
    val progress: Float = 0f,
    val message: String = "Starting…",
    val running: Boolean = true,
    val error: String? = null,
    val result: String? = null,
)

/** Work the owner started (sync, render, thumbnails, upload). One of each kind per project at a time. */
class Jobs(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<Map<String, JobState>>(emptyMap())
    val state: StateFlow<Map<String, JobState>> = _state
    private val running = HashMap<String, Job>()

    private fun key(id: String, kind: JobKind) = "$id/$kind"

    fun get(id: String, kind: JobKind): JobState? = _state.value[key(id, kind)]
    fun isRunning(id: String, kind: JobKind) = get(id, kind)?.running == true
    fun anyRunning(kinds: Set<JobKind>) = _state.value.values.any { it.running && it.kind in kinds }

    fun clear(id: String, kind: JobKind) = _state.update { it - key(id, kind) }

    fun cancel(id: String, kind: JobKind) { synchronized(running) { running[key(id, kind)] }?.cancel() }

    /** Start [work] unless the same job is already running. [work] reports progress; its return value is the result. */
    fun start(id: String, kind: JobKind, work: suspend (report: (Float, String) -> Unit) -> String?): Boolean {
        val k = key(id, kind)
        synchronized(running) {
            if (running[k]?.isActive == true) return false
            _state.update { it + (k to JobState(id, kind)) }
            val job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val result = work { p, m -> _state.update { s -> s + (k to (s[k] ?: JobState(id, kind)).copy(progress = p, message = m)) } }
                    _state.update { s -> s + (k to (s[k] ?: JobState(id, kind)).copy(running = false, progress = 1f, message = "Done", result = result)) }
                } catch (e: CancellationException) {
                    _state.update { s -> s + (k to (s[k] ?: JobState(id, kind)).copy(running = false, message = "Stopped", error = "Stopped")) }
                } catch (e: InterruptedException) {
                    _state.update { s -> s + (k to (s[k] ?: JobState(id, kind)).copy(running = false, message = "Stopped", error = "Stopped")) }
                } catch (e: Throwable) {
                    val msg = e.message ?: e.javaClass.simpleName
                    _state.update { s -> s + (k to (s[k] ?: JobState(id, kind)).copy(running = false, message = msg, error = msg)) }
                } finally {
                    synchronized(running) { if (running[k] === coroutineContext[Job]) running.remove(k) }
                }
            }
            running[k] = job
            job.start()
        }
        return true
    }
}
