package com.dipash.app.core.diagnostics

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Why the app last closed unexpectedly, kept on this device only (nothing is sent anywhere). The last step the app
 * noted and the stack are saved when an uncaught exception ends the process; the next launch shows them, so a photo
 * of the screen says where it failed. Native crashes (inside the video decoder) are not caught here.
 *
 * Freezes too: a watchdog thread checks that the main thread answers. If it hasn't for [FREEZE_MS] (the screen stops
 * responding, often without Android's "not responding" dialog), the main thread's stack and the last step are saved
 * the same way, and shown at the next launch as "Dipash froze".
 */
object CrashLog {
    @Volatile private var step = ""
    private var file: File? = null
    /** True on the first launch after a crash (say so once). */
    @Volatile var crashedLastTime = false
        private set

    fun install(context: Context) {
        val dir = context.filesDir
        val pending = File(dir, "crash-pending.txt")
        val last = File(dir, "crash-last.txt")
        if (pending.length() > 0) { last.delete(); pending.renameTo(last); crashedLastTime = true }
        file = pending
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                pending.writeText("Thread: ${thread.name}\nLast step: $step\n\n$sw")
            }
            previous?.uncaughtException(thread, e)
        }
        note("Opened Dipash")
        startFreezeWatch(pending)
    }

    /** How long the main thread may go without answering before it counts as a freeze. */
    const val FREEZE_MS = 3_000L

    private fun startFreezeWatch(pending: File) {
        // Not in the screen tests, whose main thread runs on a test clock.
        if (android.os.Build.FINGERPRINT == "robolectric") return
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val answeredAt = java.util.concurrent.atomic.AtomicLong(android.os.SystemClock.uptimeMillis())
        val ping = Runnable { answeredAt.set(android.os.SystemClock.uptimeMillis()) }
        Thread({
            var tick = android.os.SystemClock.uptimeMillis()
            var reported = false
            var frozeAt = 0L
            while (true) {
                main.post(ping)
                try { Thread.sleep(500) } catch (_: InterruptedException) { return@Thread }
                val now = android.os.SystemClock.uptimeMillis()
                // This thread itself was held (the whole app paused by the system): not a freeze of ours.
                if (now - tick > 2_500) { answeredAt.set(now); reported = false; tick = now; continue }
                tick = now
                val answered = answeredAt.get()
                val stuck = now - answered
                if (stuck >= FREEZE_MS && !reported) {
                    reported = true
                    frozeAt = answered
                    // Never over a real crash's report.
                    if (pending.length() == 0L) runCatching {
                        val stack = android.os.Looper.getMainLooper().thread.stackTrace.joinToString("\n") { "\tat $it" }
                        pending.writeText("Froze: the screen didn't respond for over ${stuck / 1000} s\nLast step: $step\n\nMain thread:\n$stack")
                    }
                } else if (stuck < FREEZE_MS && reported) {
                    reported = false
                    runCatching {
                        val text = pending.readText()
                        if (text.startsWith("Froze:")) pending.writeText(text.replaceFirst(Regex("^Froze: .*"), "Froze: the screen didn't respond for ${(answered - frozeAt) / 1000} s, then carried on"))
                    }
                }
            }
        }, "FreezeWatch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /** "Dipash froze" for a saved freeze, else a crash. */
    fun isFreeze(text: String) = text.startsWith("Froze:")

    /** The step the app is on ("Player: opening the stream"). Cheap; call before anything risky. */
    fun note(s: String) { step = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + " " + s }

    fun last(context: Context): String? = File(context.filesDir, "crash-last.txt").takeIf { it.length() > 0 }?.readText()

    fun clear(context: Context) { File(context.filesDir, "crash-last.txt").delete(); crashedLastTime = false }

    /** The exception line, the last step and the app's own frames first: those say where. */
    fun summary(text: String): String {
        val lines = text.lines()
        val head = lines.takeWhile { !it.trimStart().startsWith("at ") }.filter { it.isNotBlank() }.take(8)
        // A freeze: where the main thread was stuck, top frames first (they say what it was doing).
        if (isFreeze(text)) {
            val frames = lines.filter { it.trimStart().startsWith("at ") }
            return (head + listOf("", "In Dipash:") + frames.filter { "com.dipash" in it }.take(12) + listOf("", "Top:") + frames.take(15)).joinToString("\n")
        }
        val frames = lines.filter { it.trimStart().startsWith("at ") }
        val own = frames.filter { "com.dipash" in it }.take(12)
        val causes = lines.filter { it.startsWith("Caused by") }.take(3)
        return (head + listOf("", "In Dipash:") + own + listOf("") + causes + listOf("", "All:") + frames.take(15)).joinToString("\n")
    }
}
