package app.dipash.pipstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.draw.REST
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Project
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(studio: Studio, open: (String) -> Unit, characters: () -> Unit, settings: () -> Unit) {
    val projects by studio.store.projects.collectAsState()
    val cast by studio.store.characters.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Project?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pip Studio", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = characters) { Icon(Icons.Filled.Face, "Characters", tint = TextHi) }
                IconButton(onClick = settings) { Icon(Icons.Filled.Settings, "Settings", tint = TextHi) }
            }
        }
        item {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(Violet, androidx.compose.ui.graphics.Color(0xFF3B2B9A))))
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Your script + your voice", style = MaterialTheme.typography.titleLarge)
                        Text("Synced captions, animated characters, a video, a thumbnail, and your YouTube channel.",
                            style = MaterialTheme.typography.bodyMedium)
                        Gap(4)
                        PrimaryButton("New video") { creating = true }
                    }
                    cast.firstOrNull()?.let { PuppetView(it.look, REST, Expression.happy, Modifier.size(96.dp, 150.dp)) }
                }
            }
        }
        if (projects.isEmpty()) item {
            Card {
                Text("No videos yet", style = MaterialTheme.typography.titleMedium)
                Hint("1. Write your script with lines like \"Pip: Hello!\"\n2. Add your recording\n3. Sync, check the scenes, render, upload.")
            }
        }
        items(projects, key = { it.id }) { p ->
            val status = when {
                p.publish.youtubeId != null -> "On YouTube" to Good
                p.renders.isNotEmpty() -> "Rendered" to Cyan
                p.kind == app.dipash.pipstudio.edit.ProjectKind.edit && p.edit.shots.isNotEmpty() -> "Storyboard" to Violet
                p.isSynced -> "Synced" to Violet
                p.audioFile != null -> "Audio added" to Coral
                else -> "Draft" to TextLo
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Charcoal).border(1.dp, Line, RoundedCornerShape(18.dp))
                    .clickable { open(p.id) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(p.title, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Badge(status.first, status.second)
                        Hint(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(p.updatedAt)) +
                            if (p.duration > 0) " · ${fmtTime(p.duration)}" else "")
                    }
                }
                TextButton(onClick = { deleting = p }) { Text("Delete", color = TextLo) }
            }
        }
        item { Gap(40) }
    }

    if (creating) {
        var title by remember { mutableStateOf("") }
        var faceless by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("New video") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                    Chip("Faceless video (photos and clips)", faceless) { faceless = true }
                    Chip("Animated with Pip", !faceless) { faceless = false }
                    Hint(if (faceless) "Your script and voice, with photos, clips, motion, captions and music found for each sentence."
                        else "Your script and voice, acted out by drawn characters.")
                }
            },
            confirmButton = { TextButton(onClick = {
                creating = false
                val p = studio.store.create(title)
                if (faceless) studio.store.update(p.id) { it.copy(kind = app.dipash.pipstudio.edit.ProjectKind.edit, narrator = "narrator", cast = emptyList(),
                    captions = app.dipash.pipstudio.edit.EditRules.PERSONALITIES.getValue("documentary"), endCard = false) }
                open(p.id)
            }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } },
        )
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${p.title}\"?") },
            text = { Text("Its script, audio, renders and thumbnails are removed from this phone. Videos already on YouTube stay there.") },
            confirmButton = { TextButton(onClick = { studio.store.delete(p.id); deleting = null }) { Text("Delete", color = Bad) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

