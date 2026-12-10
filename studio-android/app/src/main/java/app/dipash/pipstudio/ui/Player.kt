package app.dipash.pipstudio.ui

import android.media.MediaPlayer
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
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.draw.EpisodeData
import java.io.File

/** Shared playhead so other tabs (caption lines) can seek the preview. */
class Playhead { var seekTo by mutableStateOf<Double?>(null) }

/** Live preview: the frame drawn at the audio's current time. Redraws only while playing. */
@Composable
fun Player(data: EpisodeData, audio: File?, playhead: Playhead? = null, modifier: Modifier = Modifier) {
    var t by remember { mutableDoubleStateOf(0.0) }
    var playing by remember { mutableStateOf(false) }
    val mp = remember(audio?.absolutePath) {
        audio?.takeIf { it.exists() }?.let { f -> runCatching { MediaPlayer().apply { setDataSource(f.absolutePath); prepare() } }.getOrNull() }
    }
    DisposableEffect(mp) { onDispose { mp?.release() } }
    val seek = playhead?.seekTo
    LaunchedEffect(seek) {
        if (seek != null) { t = seek; mp?.seekTo((seek * 1000).toInt()); playhead.seekTo = null }
    }
    LaunchedEffect(playing) {
        if (!playing) { mp?.takeIf { it.isPlaying }?.pause(); return@LaunchedEffect }
        if (mp != null) {
            if (t >= data.duration - 0.05) { t = 0.0; mp.seekTo(0) }
            mp.start()
        }
        var last = 0L
        while (playing) {
            withFrameNanos { now ->
                if (mp != null) t = mp.currentPosition / 1000.0
                else { if (last != 0L) t += (now - last) / 1e9; last = now }
            }
            if (t >= data.duration) { playing = false; t = data.duration }
        }
    }
    Column(modifier) {
        FrameView(data, t, Modifier.fillMaxWidth().aspectRatio(data.width.toFloat() / data.height).heightIn(max = 520.dp)
            .clip(RoundedCornerShape(16.dp)).background(androidx.compose.ui.graphics.Color.White))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { playing = !playing }) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", tint = TextHi)
            }
            Slider(
                value = t.toFloat().coerceIn(0f, data.duration.toFloat()),
                onValueChange = { v -> t = v.toDouble(); mp?.seekTo((v * 1000).toInt()) },
                valueRange = 0f..data.duration.toFloat().coerceAtLeast(0.1f),
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = Line),
            )
            Text(" ${fmtTime(t)}", style = MaterialTheme.typography.bodySmall, color = TextLo)
        }
    }
}
