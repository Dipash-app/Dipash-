package app.dipash.pipstudio.ui

import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.draw.Ink
import app.dipash.pipstudio.render.FrameSource
import java.io.File
import kotlin.math.min

/** Live preview of any video: frames drawn at the audio's time. Redraws only while playing or scrubbing. */
@Composable
fun FramePlayer(source: FrameSource, audio: File?, playhead: Playhead? = null, onTime: (Double) -> Unit = {}, modifier: Modifier = Modifier) {
    var t by remember { mutableDoubleStateOf(0.0) }
    var playing by remember { mutableStateOf(false) }
    val mp = remember(audio?.absolutePath, audio?.lastModified()) {
        audio?.takeIf { it.exists() }?.let { f -> runCatching { MediaPlayer().apply { setDataSource(f.absolutePath); prepare() } }.getOrNull() }
    }
    DisposableEffect(mp) { onDispose { mp?.release() } }
    DisposableEffect(source) { onDispose { source.close() } }
    val seek = playhead?.seekTo
    LaunchedEffect(seek) { if (seek != null) { t = seek; mp?.seekTo((seek * 1000).toInt()); playhead.seekTo = null } }
    LaunchedEffect(t) { onTime(t) }
    LaunchedEffect(playing) {
        if (!playing) { mp?.takeIf { it.isPlaying }?.pause(); return@LaunchedEffect }
        if (t >= source.duration - 0.05) { t = 0.0; mp?.seekTo(0) }
        mp?.start()
        var last = 0L
        while (playing) {
            withFrameNanos { now ->
                if (mp != null && mp.isPlaying) t = mp.currentPosition / 1000.0
                else { if (last != 0L) t += (now - last) / 1e9; last = now }
            }
            if (t >= source.duration) { playing = false; t = source.duration }
        }
    }
    val ink = remember { Ink(android.graphics.Canvas()) }
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(source.width.toFloat() / source.height).heightIn(max = 520.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
            drawIntoCanvas { c ->
                val nc = c.nativeCanvas
                ink.canvas = nc
                val k = min(size.width / source.width, size.height / source.height)
                val save = nc.save()
                nc.clipRect(0f, 0f, size.width, size.height)
                nc.scale(k, k)
                source.draw(ink, t)
                nc.restoreToCount(save)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { playing = !playing }) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", tint = TextHi)
            }
            Slider(t.toFloat().coerceIn(0f, source.duration.toFloat()), { v -> t = v.toDouble(); mp?.seekTo((v * 1000).toInt()) },
                valueRange = 0f..source.duration.toFloat().coerceAtLeast(0.1f), modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = Line))
            Text(" ${fmtTime(t)}", style = MaterialTheme.typography.bodySmall, color = TextLo)
        }
    }
}
