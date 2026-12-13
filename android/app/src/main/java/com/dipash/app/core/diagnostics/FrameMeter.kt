package com.dipash.app.core.diagnostics

import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Settings → Diagnostics → Frame meter: how smoothly this device draws Dipash, from the system's own timing of each
 * frame (Window frame metrics). Off by default; while on, a small readout sits in the corner and a line goes to the
 * device log every 10 seconds, so the numbers can be compared before and after a change. Nothing leaves the device.
 */
class FrameStats {
    /** Frames, slow frames (over one refresh) and very slow ones (over two), since the last [take]. */
    var frames = 0; private set
    var slow = 0; private set
    var verySlow = 0; private set
    var worstMs = 0.0; private set

    @Synchronized fun add(durationNs: Long, budgetNs: Long) {
        frames++
        if (durationNs > budgetNs) slow++
        if (durationNs > budgetNs * 2) verySlow++
        worstMs = maxOf(worstMs, durationNs / 1e6)
    }

    /** The counts so far as a line ("58 frames · 4 slow (7%) · 1 very slow · worst 41 ms"), then starts again. */
    @Synchronized fun take(): String {
        val line = line(frames, slow, verySlow, worstMs)
        frames = 0; slow = 0; verySlow = 0; worstMs = 0.0
        return line
    }

    companion object {
        fun line(frames: Int, slow: Int, verySlow: Int, worstMs: Double): String {
            if (frames == 0) return "no frames (nothing moving)"
            val pct = slow * 100 / frames
            return "$frames frames · $slow slow ($pct%) · $verySlow very slow · worst ${worstMs.toInt()} ms"
        }
    }
}

/** The readout, and the listener behind it, for as long as it is on screen. */
@Composable
fun FrameMeter(window: Window) {
    val stats = remember { FrameStats() }
    val total = remember { FrameStats() }
    var shown by remember { mutableStateOf("measuring…") }
    DisposableEffect(window) {
        val thread = HandlerThread("FrameMeter").apply { start() }
        val refresh = runCatching { window.decorView.display?.refreshRate }.getOrNull()?.takeIf { it > 1f } ?: 60f
        val budget = (1e9 / refresh).toLong() + 500_000 // half a millisecond of grace
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            val ns = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            stats.add(ns, budget); total.add(ns, budget)
        }
        window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
        onDispose {
            runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
            thread.quitSafely()
        }
    }
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            delay(2_000)
            shown = stats.take()
            if (++tick % 5 == 0) Log.i("DipashFrames", "last 10 s: " + total.take())
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
        Text(
            shown,
            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.White),
            modifier = Modifier.padding(8.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp).testTag("frameMeter"),
        )
    }
}
