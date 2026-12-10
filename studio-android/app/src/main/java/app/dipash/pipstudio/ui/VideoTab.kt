package app.dipash.pipstudio.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.JobKind
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.draw.EpisodeData
import app.dipash.pipstudio.model.Aspect
import app.dipash.pipstudio.model.Project

@Composable
fun VideoTab(studio: Studio, p: Project, edit: Boolean = false) {
    val context = LocalContext.current
    val cast by studio.store.characters.collectAsState()
    val brand by studio.store.brand.collectAsState()
    val jobs by studio.jobs.state.collectAsState()
    val job = jobs["${p.id}/${JobKind.render}"]
    if (!edit && p.scenes.isEmpty()) {
        Card { Text("Nothing to render yet", style = MaterialTheme.typography.titleMedium); Hint("Sync captions first.") }
        return
    }
    var aspect by rememberSaveable { mutableStateOf(p.aspect) }
    var quality by rememberSaveable { mutableIntStateOf(1080) }
    val data = remember(p, cast, aspect, brand) { EpisodeData.of(p, cast, aspect, 720, studio.pictures(p.id), brand) }
    if (edit) {
        val source = remember(p, brand, aspect) { app.dipash.pipstudio.edit.EditFrame(p, studio.store.dir(p.id), aspect, 540, false,
            if (p.endCard) brand else null, cast.firstOrNull { it.id == "pip" }) }
        FramePlayer(source, p.audioFile?.let { studio.store.file(p.id, it) })
    } else Player(data, p.audioFile?.let { studio.store.file(p.id, it) })
    var licenceWarn by remember { mutableStateOf(false) }
    fun go() = if (edit) studio.renderEdit(p.id, aspect, quality) else studio.render(p.id, aspect, quality)
    if (licenceWarn) {
        val issues = app.dipash.pipstudio.edit.EditRules.licenceIssues(p)
        androidx.compose.material3.AlertDialog(onDismissRequest = { licenceWarn = false }, title = { Text("Check these before publishing") }, text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Hint("These aren't clearly free for a monetised video. Replace them in the Storyboard, or render anyway if you've checked their licence.")
                issues.forEach { a -> Hint("• ${a.credit}\n  ${a.licence.label}", Bad) }
            }
        }, confirmButton = { TextButton(onClick = { licenceWarn = false; go() }) { Text("Render anyway") } },
            dismissButton = { TextButton(onClick = { licenceWarn = false }) { Text("Go back") } })
    }

    var message by remember { mutableStateOf<String?>(null) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (edit && app.dipash.pipstudio.edit.EditRules.licenceIssues(p).isNotEmpty()) licenceWarn = true else go()
    }

    Card(title = "Render") {
        Chips(Aspect.entries, aspect, { if (it == Aspect.wide) "16:9 video" else "9:16 Short" }) { aspect = it }
        Chips(listOf(1080, 720), quality, { "${it}p" }) { quality = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${brand.name} end card", style = MaterialTheme.typography.bodyMedium)
                Hint("Logo and tagline for ${EpisodeData.END_CARD_SECONDS} s after the narration. Change the words in Settings.")
            }
            androidx.compose.material3.Switch(p.endCard, { v -> studio.store.update(p.id) { it.copy(endCard = v) } })
        }
        Hint("Rendering happens on this phone and keeps going if you leave the app. It takes roughly 1–3× the video's length; " +
            "720p is faster. Plugging in saves your battery.")
        JobBar(job, onStop = { studio.jobs.cancel(p.id, JobKind.render) }, onDismiss = { studio.jobs.clear(p.id, JobKind.render) })
        PrimaryButton("Render ${fmtTime(data.duration)} of video", Modifier.fillMaxWidth(), enabled = job?.running != true) {
            if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
            else if (edit && app.dipash.pipstudio.edit.EditRules.licenceIssues(p).isNotEmpty()) licenceWarn = true else go()
        }
    }
    if (p.renders.isNotEmpty()) Card(title = "Your videos") {
        for (r in p.renders) {
            val exists = studio.store.file(p.id, r.file).exists()
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised).padding(10.dp)) {
                Text("${if (r.aspect == Aspect.wide) "16:9" else "9:16"} · ${r.width}×${r.height}", style = MaterialTheme.typography.labelLarge)
                Hint(r.at)
                if (!exists) Hint("File missing", Bad) else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(studio.fileUri(p.id, r.file), "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }) { Text("Play") }
                    TextButton(onClick = {
                        message = runCatching { studio.saveToGallery(p.id, r.file); "Saved to Movies › Pip Studio." }.getOrElse { it.message }
                    }) { Text("Save to gallery") }
                    TextButton(onClick = { context.startActivity(studio.shareIntent(p.id, r.file, "video/mp4")) }) { Text("Share") }
                    TextButton(onClick = {
                        studio.store.file(p.id, r.file).delete()
                        studio.store.update(p.id) { it.copy(renders = it.renders - r) }
                    }) { Text("Delete", color = TextLo) }
                }
            }
        }
        message?.let { Hint(it, Good) }
    }
}
