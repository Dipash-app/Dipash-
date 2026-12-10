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
    }

    /** The step the app is on ("Player: opening the stream"). Cheap; call before anything risky. */
    fun note(s: String) { step = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + " " + s }

    fun last(context: Context): String? = File(context.filesDir, "crash-last.txt").takeIf { it.length() > 0 }?.readText()

    fun clear(context: Context) { File(context.filesDir, "crash-last.txt").delete(); crashedLastTime = false }

    /** The exception line, the last step and the app's own frames first: those say where. */
    fun summary(text: String): String {
        val lines = text.lines()
        val head = lines.takeWhile { !it.trimStart().startsWith("at ") }.filter { it.isNotBlank() }.take(8)
        val frames = lines.filter { it.trimStart().startsWith("at ") }
        val own = frames.filter { "com.dipash" in it }.take(12)
        val causes = lines.filter { it.startsWith("Caused by") }.take(3)
        return (head + listOf("", "In Dipash:") + own + listOf("") + causes + listOf("", "All:") + frames.take(15)).joinToString("\n")
    }
}
