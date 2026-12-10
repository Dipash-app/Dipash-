package app.dipash.pipstudio.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.core.captionLines
import app.dipash.pipstudio.core.toSrt
import app.dipash.pipstudio.core.toVtt
import app.dipash.pipstudio.draw.CaptionPainter
import app.dipash.pipstudio.draw.EpisodeData
import app.dipash.pipstudio.model.CaptionFont
import app.dipash.pipstudio.model.CaptionKind
import app.dipash.pipstudio.model.CaptionPosition
import app.dipash.pipstudio.model.CaptionStyle
import app.dipash.pipstudio.model.Project
import java.io.File

@Composable
fun CaptionsTab(studio: Studio, p: Project, playhead: Playhead, preview: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val cast by studio.store.characters.collectAsState()
    val brand by studio.store.brand.collectAsState()
    if (p.words.isEmpty()) {
        Card { Text("No captions yet", style = MaterialTheme.typography.titleMedium); Hint("Add your audio and press Sync on the first tab.") }
        return
    }
    val data = remember(p, cast, brand) { EpisodeData.of(p, cast, p.aspect, 720, studio.pictures(p.id), brand) }
    val audio = p.audioFile?.let { studio.store.file(p.id, it) }
    if (preview != null) preview() else Player(data, audio, playhead)
    p.syncMethod?.let { Hint(it, if (it.startsWith("Matched")) Good else Coral) }

    fun style(change: (CaptionStyle) -> CaptionStyle) = studio.store.update(p.id) { it.copy(captions = change(it.captions)) }
    val s = p.captions
    Card(title = "Style") {
        Chips(CaptionKind.entries, s.kind, { when (it) {
            CaptionKind.word -> "Word highlight"; CaptionKind.karaoke -> "Karaoke"; CaptionKind.sentence -> "Sentence"
            CaptionKind.pop -> "Pop (Shorts)"; CaptionKind.off -> "Off" } }) { k -> style { it.copy(kind = k) } }
        Chips(CaptionFont.entries, s.font, { CaptionPainter.label(it) }) { f -> style { it.copy(font = f) } }
        Chips(CaptionPosition.entries, s.position, { it.name.replaceFirstChar(Char::uppercase) }) { pos -> style { it.copy(position = pos) } }
        Text("Size ${s.size}", style = MaterialTheme.typography.bodySmall, color = TextLo)
        Slider(s.size.toFloat(), { v -> style { it.copy(size = v.toInt()) } }, valueRange = 36f..110f)
        Text("Highlight colour", style = MaterialTheme.typography.bodySmall, color = TextLo)
        ColorChips(listOf("#FFD166", "#5CE1E6", "#FF7A59", "#9BE564", "#FF9EC7", "#FFFFFF"), s.highlight) { c -> style { it.copy(highlight = c) } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Dark box behind the words", Modifier.weight(1f)); Switch(s.box, { v -> style { it.copy(box = v) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Each character's own colour", Modifier.weight(1f)); Switch(s.speakerColors, { v -> style { it.copy(speakerColors = v) } })
        }
    }

    var editing by remember { mutableStateOf<Int?>(null) }
    val lines = remember(p.words) { captionLines(p.words) }
    Card(title = "Lines") {
        Hint("Tap a line to jump to it. Nudge a line if it's early or late; edit to fix a typo (same number of words).")
        lines.forEachIndexed { i, l ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised).clickable { playhead.seekTo = l.start }.padding(10.dp)) {
                Text(l.text, style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Hint("${fmtTime(l.start)} – ${fmtTime(l.end)}  ${cast.firstOrNull { it.id == l.speaker }?.name ?: "Narrator"}", )
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    TextButton(onClick = { shiftLine(studio, p, l.words.first(), l.words.size, -0.1) }) { Text("−0.1 s") }
                    TextButton(onClick = { shiftLine(studio, p, l.words.first(), l.words.size, 0.1) }) { Text("+0.1 s") }
                    TextButton(onClick = { editing = i }) { Text("Edit") }
                }
            }
        }
    }
    Card(title = "Caption files") {
        Hint("For YouTube's own subtitles or other editors.")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Share .srt", Modifier.weight(1f)) { context.startActivity(shareText(context, p, "captions.srt", toSrt(p.words))) }
            SecondaryButton("Share .vtt", Modifier.weight(1f)) { context.startActivity(shareText(context, p, "captions.vtt", toVtt(p.words))) }
        }
    }

    editing?.let { i ->
        val l = lines[i]
        var text by remember(i) { mutableStateOf(l.text) }
        var err by remember(i) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit line") },
            text = { Column { OutlinedTextField(text, { text = it }); err?.let { Hint(it, Bad) } } },
            confirmButton = {
                TextButton(onClick = {
                    val parts = text.trim().split(Regex("\\s+"))
                    if (parts.size != l.words.size) { err = "Keep ${l.words.size} words so the timing still fits."; return@TextButton }
                    val start = p.words.indexOf(l.words.first())
                    studio.store.update(p.id) { cur ->
                        cur.copy(words = cur.words.mapIndexed { k, w -> if (k in start until start + parts.size) w.copy(text = parts[k - start]) else w })
                    }
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

private val Int.dp get() = androidx.compose.ui.unit.Dp(this.toFloat())

private fun shiftLine(studio: Studio, p: Project, first: app.dipash.pipstudio.model.Word, count: Int, by: Double) {
    val start = p.words.indexOf(first)
    if (start < 0) return
    studio.store.update(p.id) { cur ->
        val ws = cur.words.toMutableList()
        val prevEnd = ws.getOrNull(start - 1)?.end ?: 0.0
        val nextStart = ws.getOrNull(start + count)?.start ?: Double.MAX_VALUE
        val delta = by.coerceIn(prevEnd - ws[start].start, nextStart - ws[start + count - 1].end)
        for (k in start until start + count) ws[k] = ws[k].copy(start = ws[k].start + delta, end = ws[k].end + delta)
        cur.copy(words = ws)
    }
}

private fun shareText(context: android.content.Context, p: Project, name: String, body: String): Intent {
    val f = File(context.cacheDir, "share/$name").apply { parentFile?.mkdirs(); writeText(body) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    return Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "${p.title} captions")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }, null)
}
