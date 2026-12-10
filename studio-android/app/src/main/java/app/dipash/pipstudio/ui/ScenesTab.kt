package app.dipash.pipstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.draw.EpisodeData
import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.Camera
import app.dipash.pipstudio.model.CastMember
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Scene

private fun words(s: String) = s.replace(Regex("([a-z])([A-Z])"), "$1 $2").replaceFirstChar(Char::uppercase)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScenesTab(studio: Studio, p: Project) {
    val saved by studio.store.characters.collectAsState()
    // saved characters plus the people made for this video
    val cast = remember(saved, p.extraCharacters) { app.dipash.pipstudio.core.charactersFor(p, saved) }
    val brand by studio.store.brand.collectAsState()
    if (p.scenes.isEmpty()) {
        Card { Text("No scenes yet", style = MaterialTheme.typography.titleMedium); Hint("Sync captions first: the scenes are planned from the timed script.") }
        return
    }
    val data = remember(p, cast, brand) { EpisodeData.of(p, cast, p.aspect, 360, studio.pictures(p.id), brand) }
    Card {
        Hint("Change anything below. Lock a scene to keep it when you plan again.")
        SecondaryButton("Plan the unlocked scenes again", Modifier.fillMaxWidth()) { studio.replan(p.id) }
    }
    if (p.extraCharacters.isNotEmpty()) Card(title = "People in this video") {
        Hint("Made from your script. They look the same in every scene. Save one to use it in other videos too.")
        for (c in p.extraCharacters) Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(Modifier.size(56.dp, 80.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
                PuppetView(c.look, app.dipash.pipstudio.draw.REST, Expression.neutral, Modifier.fillMaxWidth().aspectRatio(0.7f))
            }
            WGap(10)
            Column(Modifier.weight(1f)) {
                Text(c.name, style = MaterialTheme.typography.titleMedium)
                Hint(c.role)
            }
            val isSaved = saved.any { it.id == c.id }
            TextButton(enabled = !isSaved, onClick = { studio.store.saveCharacter(c) }) { Text(if (isSaved) "Saved" else "Save") }
        }
    }
    fun edit(s: Scene, change: (Scene) -> Scene) = studio.store.update(p.id) { cur ->
        cur.copy(scenes = cur.scenes.map { if (it.id == s.id) app.dipash.pipstudio.core.stageScene(change(it)).copy(locked = true, plannedBy = "you") else it })
    }
    var picking by remember { mutableStateOf<String?>(null) }
    picking?.let { sid ->
        PicturePicker(studio, p.id, onPick = { ref ->
            studio.store.update(p.id) { cur -> cur.copy(scenes = cur.scenes.map { if (it.id == sid) it.copy(image = ref, locked = true) else it }) }
            picking = null
        }, onDismiss = { picking = null })
    }
    p.scenes.forEachIndexed { i, s ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Scene ${i + 1} · ${fmtTime(s.start)}–${fmtTime(s.end)}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("Lock", style = MaterialTheme.typography.bodySmall, color = TextLo); WGap(6)
                Switch(s.locked, { v -> studio.store.update(p.id) { cur -> cur.copy(scenes = cur.scenes.map { if (it.id == s.id) it.copy(locked = v) else it }) } })
            }
            FrameView(data, s.start, Modifier.fillMaxWidth().aspectRatio(data.width.toFloat() / data.height).clip(RoundedCornerShape(14.dp)).background(Color.White), scene = s)
            Hint("“${s.text.take(160)}”")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(if (s.image == null) "Use a picture" else "Change picture", Modifier.weight(1f)) { picking = s.id }
                if (s.image != null) TextButton(onClick = { edit(s) { it.copy(image = null) } }) { Text("Remove", color = TextLo) }
            }
            if (s.image != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Draw the characters on the picture", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(s.showCast, { v -> edit(s) { it.copy(showCast = v) } })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Picker("Place", Background.entries, s.background, { words(it.name) }, onSelect = { v -> edit(s) { it.copy(background = v) } })
                Picker("Prop", Prop.entries, s.prop, { if (it == Prop.none) "None" else words(it.name) }, onSelect = { v -> edit(s) { it.copy(prop = v) } })
                Picker("Camera", Camera.entries, s.camera, { words(it.name) }, onSelect = { v -> edit(s) { it.copy(camera = v) } })
            }
            s.cast.forEachIndexed { k, m ->
                val name = cast.firstOrNull { it.id == m.characterId }?.name ?: m.characterId
                fun member(change: (CastMember) -> CastMember) = edit(s) { sc -> sc.copy(cast = sc.cast.mapIndexed { j, x -> if (j == k) change(x) else x }) }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        if (s.cast.size > 1) TextButton(onClick = { edit(s) { sc -> sc.copy(cast = sc.cast.filterIndexed { j, _ -> j != k }) } }) { Text("Remove", color = TextLo) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Picker("Does", Action.entries, m.action, { words(it.name) }, onSelect = { v -> member { it.copy(action = v) } })
                        Picker("Looks", Expression.entries, m.expression, { words(it.name) }, onSelect = { v -> member { it.copy(expression = v) } })
                        Picker("Faces", listOf(false, true), m.flip, { if (it) "Left" else "Right" }, onSelect = { v -> member { it.copy(flip = v) } })
                        if (m.action in app.dipash.pipstudio.model.INTERACTIONS) {
                            val others = s.cast.filter { it.characterId != m.characterId }.map { it.characterId }
                            Picker("To", listOf<String?>(null) + others, m.target, { id -> if (id == null) "Nobody" else cast.firstOrNull { it.id == id }?.name ?: id },
                                onSelect = { v -> member { it.copy(target = v) } })
                        }
                    }
                }
            }
            val missing = cast.filter { c -> s.cast.none { it.characterId == c.id } }
            if (s.cast.size < 4 && missing.isNotEmpty()) {
                Picker("Add a character", listOf<String?>(null) + missing.map { it.id }, null,
                    { id -> if (id == null) "Choose…" else missing.first { it.id == id }.name }, onSelect = { id ->
                        if (id != null) edit(s) { sc ->
                            val all = sc.cast + CastMember(id)
                            val xs = when (all.size) { 1 -> listOf(0.36f); 2 -> listOf(0.3f, 0.7f); else -> listOf(0.2f, 0.5f, 0.8f) }
                            sc.copy(cast = all.mapIndexed { j, m -> m.copy(x = xs[j], flip = j > 0 && j == all.size - 1) })
                        }
                    })
            }
        }
    }
}
