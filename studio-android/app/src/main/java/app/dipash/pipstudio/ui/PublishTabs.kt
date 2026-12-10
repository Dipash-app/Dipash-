package app.dipash.pipstudio.ui

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.JobKind
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Privacy
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.youtube.YouTube
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun ThumbnailTab(studio: Studio, p: Project) {
    val jobs by studio.jobs.state.collectAsState()
    val job = jobs["${p.id}/${JobKind.thumbnails}"]
    var text by remember(p.id) { mutableStateOf(p.thumbnail.text.ifBlank { p.title }) }
    var subtitle by remember(p.id) { mutableStateOf(p.thumbnail.subtitle) }
    LaunchedEffect(text, subtitle) {
        delay(500)
        if (text != p.thumbnail.text || subtitle != p.thumbnail.subtitle) studio.store.update(p.id) { it.copy(thumbnail = it.thumbnail.copy(text = text, subtitle = subtitle)) }
    }

    Card(title = "Thumbnail") {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Big text (3–5 words; the last word gets the orange)") })
        OutlinedTextField(subtitle, { subtitle = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Small handwritten line, e.g. Can't sleep?") })
        Text("Expression", style = MaterialTheme.typography.bodySmall, color = TextLo)
        Chips(listOf(Expression.surprised, Expression.happy, Expression.laughing, Expression.thinking, Expression.curious, Expression.worried),
            p.thumbnail.expression, { it.name.replaceFirstChar(Char::uppercase) }) { e ->
            studio.store.update(p.id) { it.copy(thumbnail = it.thumbnail.copy(expression = e)) }
        }
        JobBar(job, onDismiss = { studio.jobs.clear(p.id, JobKind.thumbnails) })
        Hint("Makes the Sci-Loops format (both ways round) and a bold sticker version.")
        PrimaryButton(if (p.thumbnail.files.isEmpty()) "Make 3 thumbnails" else "Make them again", Modifier.fillMaxWidth(),
            enabled = job?.running != true) { studio.thumbnails(p.id) }
    }
    if (p.thumbnail.files.isNotEmpty()) Card(title = "Pick one") {
        for (f in p.thumbnail.files) {
            val file = studio.store.file(p.id, f)
            val bmp = remember(file.absolutePath, file.lastModified()) { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
            if (bmp != null) {
                val chosen = f == p.thumbnail.chosen
                Image(bmp, "Thumbnail", Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(RoundedCornerShape(14.dp))
                    .border(if (chosen) 4.dp else 1.dp, if (chosen) Cyan else Line, RoundedCornerShape(14.dp))
                    .clickable { studio.store.update(p.id) { it.copy(thumbnail = it.thumbnail.copy(chosen = f)) } })
            }
        }
    }
}

@Composable
fun PublishTab(studio: Studio, p: Project) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val jobs by studio.jobs.state.collectAsState()
    val job = jobs["${p.id}/${JobKind.upload}"]
    val pub = p.publish
    var title by remember(p.id) { mutableStateOf(pub.title.ifBlank { p.title }) }
    var description by remember(p.id) { mutableStateOf(pub.description) }
    var tags by remember(p.id) { mutableStateOf(pub.tags.joinToString(", ")) }
    var schedule by remember(p.id) { mutableStateOf(pub.publishAt?.let { isoToLocal(it) } ?: "") }
    var scheduleError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(title, description, tags, schedule) {
        delay(600)
        val at = if (schedule.isBlank()) null else localToIso(schedule)
        scheduleError = if (schedule.isNotBlank() && at == null) "Write the time as YYYY-MM-DD HH:MM" else null
        studio.store.update(p.id) {
            it.copy(publish = it.publish.copy(title = title, description = description,
                tags = tags.split(',').map { t -> t.trim() }.filter { t -> t.isNotEmpty() }, publishAt = at ?: it.publish.publishAt.takeIf { schedule.isNotBlank() }))
        }
    }
    var render by remember(p.id) { mutableStateOf(p.renders.firstOrNull()?.file) }
    var error by remember { mutableStateOf<String?>(null) }

    fun startUpload(token: String) {
        val r = render ?: return
        studio.upload(p.id, token, r, p.thumbnail.chosen)
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            runCatching { YouTube.fromResult(context, res.data) }.onSuccess { startUpload(it) }.onFailure { error = it.message }
        } else error = "Google sign-in was cancelled."
    }

    Card(title = "Details") {
        OutlinedTextField(title, { title = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("Title (${title.length}/100)") })
        OutlinedTextField(description, { description = it.take(5000) }, Modifier.fillMaxWidth().heightIn(min = 140.dp), label = { Text("Description") })
        OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(), label = { Text("Tags, separated by commas") })
    }
    Card(title = "Who can see it") {
        Chips(Privacy.entries, pub.privacy, { it.name }) { v -> studio.store.update(p.id) { it.copy(publish = it.publish.copy(privacy = v)) } }
        OutlinedTextField(schedule, { schedule = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Publish later (optional): YYYY-MM-DD HH:MM, your time") })
        scheduleError?.let { Hint(it, Bad) }
        if (schedule.isNotBlank()) Hint("Scheduled videos upload as private and YouTube makes them public at that time.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Made for kids", Modifier.weight(1f))
            Switch(pub.madeForKids, { v -> studio.store.update(p.id) { it.copy(publish = it.publish.copy(madeForKids = v)) } })
        }
        Hint("YouTube's law-required question: answer yes if the video is made for children.")
    }
    Card(title = "Upload") {
        if (p.renders.isEmpty()) Hint("Render the video first (Video tab).", Coral)
        else Picker("Video", p.renders.map { it.file }, render ?: p.renders.first().file,
            { f -> p.renders.first { it.file == f }.let { "${it.aspect.label} · ${it.width}×${it.height} · ${it.at}" } }) { render = it }
        Hint(if (p.thumbnail.chosen != null) "With the thumbnail you picked." else "No thumbnail picked: YouTube will choose a frame.")
        JobBar(job, onDismiss = { studio.jobs.clear(p.id, JobKind.upload) })
        job?.result?.takeIf { !job.running }?.let { res ->
            val link = res.lineSequence().first()
            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }) { Text("Open $link") }
            res.lineSequence().drop(1).forEach { Hint(it, Coral) }
        }
        PrimaryButton("Upload to YouTube", Modifier.fillMaxWidth(), enabled = render != null && job?.running != true && title.isNotBlank()) {
            error = null
            scope.launch {
                runCatching { YouTube.authorize(context) }.onSuccess { auth ->
                    when (auth) {
                        is YouTube.Auth.Token -> startUpload(auth.accessToken)
                        is YouTube.Auth.NeedsUser -> consent.launch(IntentSenderRequest.Builder(auth.intent.intentSender).build())
                    }
                }.onFailure { error = it.message }
            }
        }
        error?.let { Hint(it, Bad) }
        pub.youtubeId?.let { Hint("Last upload: youtu.be/$it", Good) }
        Hint("Google may ask you to label realistic AI-made content in YouTube Studio; cartoon animation like this usually doesn't need it.")
    }
}

private fun localToIso(s: String): String? = runCatching {
    val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false }
    val d = f.parse(s.trim()) ?: return null
    if (d.time < System.currentTimeMillis()) return null
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(d)
}.getOrNull()

private fun isoToLocal(s: String): String = runCatching {
    val d = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s)!!
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(d)
}.getOrDefault("")

