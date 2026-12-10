package app.dipash.pipstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.draw.REST
import app.dipash.pipstudio.draw.actionPose
import app.dipash.pipstudio.draw.blink
import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.BUILT_IN_CHARACTERS
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.CharacterLook
import app.dipash.pipstudio.model.Ears
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Extra
import app.dipash.pipstudio.model.Glasses
import app.dipash.pipstudio.model.Hair
import app.dipash.pipstudio.model.HeadShape
import app.dipash.pipstudio.model.Outfit
import app.dipash.pipstudio.model.Viseme
import app.dipash.pipstudio.model.newCharacterId

private val ACCENTS = listOf("#E8532B", "#3D7DD8", "#E0457B", "#2FA36B", "#7C5CFF", "#F2A541", "#14B8A6", "#111111")
private val CAPTION_COLOURS = listOf("#FFD166", "#7FDBFF", "#FF9EC7", "#9BE564", "#C3B5FF", "#FFB38A", "#FFFFFF")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CharactersScreen(studio: Studio, back: () -> Unit) {
    val all by studio.store.characters.collectAsState()
    var editing by remember { mutableStateOf<Character?>(null) }
    editing?.let { CharacterEditor(studio, it, all.any { c -> c.id == it.id }) { editing = null }; return }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextHi) }
            Text("Characters", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
        }
        Hint("Use a character in a script by writing its name before a line, like \"Coco: Wow!\".")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (c in all) {
                Column(
                    Modifier.width(150.dp).clip(RoundedCornerShape(18.dp)).background(Charcoal).border(1.dp, Line, RoundedCornerShape(18.dp))
                        .clickable { editing = c }.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)) {
                        PuppetView(c.look, REST, Expression.happy, Modifier.fillMaxSize().padding(6.dp))
                    }
                    Gap(6)
                    Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Hint(c.role.ifBlank { " " })
                }
            }
        }
        PrimaryButton("New character", Modifier.fillMaxWidth()) {
            editing = Character(id = "", name = "", role = "", look = CharacterLook(accent = "#7C5CFF"), captionColor = "#C3B5FF")
        }
        Gap(40)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterEditor(studio: Studio, original: Character, exists: Boolean, close: () -> Unit) {
    var c by remember { mutableStateOf(original) }
    fun look(change: (CharacterLook) -> CharacterLook) { c = c.copy(look = change(c.look)) }
    var mode by remember { mutableStateOf(0) }
    var action by remember { mutableStateOf(Action.wave) }
    var t by remember { mutableDoubleStateOf(0.0) }
    // animate only the action preview, only while it's on screen
    LaunchedEffect(mode) {
        if (mode != 1) return@LaunchedEffect
        val start = System.nanoTime()
        while (true) withFrameNanos { t = (it - start) / 1e9 }
    }
    val builtIn = BUILT_IN_CHARACTERS.any { it.id == original.id }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextHi) }
            Text(if (exists) c.name else "New character", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
        }
        Chips(listOf(0, 1, 2), mode, { listOf("Expressions", "Actions", "Mouths")[it] }) { mode = it }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(8.dp)) {
            when (mode) {
                0 -> Row(Modifier.horizontalScroll(rememberScrollState())) {
                    for (e in Expression.entries) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PuppetView(c.look, REST, e, Modifier.size(110.dp, 180.dp))
                        Text(e.name, color = Color(0xFF555555), style = MaterialTheme.typography.bodySmall)
                    }
                }
                1 -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    PuppetView(c.look, actionPose(action, t % 4, true), Expression.happy, Modifier.size(200.dp, 300.dp), blinkK = blink(t, 1.0))
                }
                else -> Row(Modifier.horizontalScroll(rememberScrollState())) {
                    for (v in Viseme.entries) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PuppetView(c.look, REST, Expression.neutral, Modifier.size(110.dp, 180.dp), viseme = v)
                        Text(v.name, color = Color(0xFF555555), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (mode == 1) Chips(Action.entries, action, { it.name }) { action = it }

        Card(title = "Who they are") {
            OutlinedTextField(c.name, { c = c.copy(name = it.take(30)) }, Modifier.fillMaxWidth(), label = { Text("Name (used in scripts)") }, singleLine = true)
            OutlinedTextField(c.role, { c = c.copy(role = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text("Role") }, singleLine = true)
            OutlinedTextField(c.personality, { c = c.copy(personality = it.take(120)) }, Modifier.fillMaxWidth(), label = { Text("Personality") })
        }
        Card(title = "Look") {
            Text("Head", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Chips(HeadShape.entries, c.look.headShape, { it.name }) { v -> look { it.copy(headShape = v) } }
            Text("Ears", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Chips(Ears.entries, c.look.ears, { it.name }) { v -> look { it.copy(ears = v) } }
            Text("Hair", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Chips(Hair.entries, c.look.hair, { it.name }) { v -> look { it.copy(hair = v) } }
            Text("Outfit", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Chips(Outfit.entries, c.look.outfit, { it.name }) { v -> look { it.copy(outfit = v) } }
            Text("Glasses", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Chips(Glasses.entries, c.look.glasses, { it.name }) { v -> look { it.copy(glasses = v) } }
            Text("Extra", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Chips(Extra.entries, c.look.extra, { it.name }) { v -> look { it.copy(extra = v) } }
            Text("Accent colour", style = MaterialTheme.typography.bodySmall, color = TextLo)
            ColorChips(ACCENTS, c.look.accent) { v -> look { it.copy(accent = v) } }
            Text("Caption colour", style = MaterialTheme.typography.bodySmall, color = TextLo)
            ColorChips(CAPTION_COLOURS, c.captionColor) { v -> c = c.copy(captionColor = v) }
            Text("Height ${"%.2f".format(c.look.height)}", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Slider(c.look.height, { v -> look { it.copy(height = v) } }, valueRange = 0.75f..1.25f)
            Text("Head size ${"%.2f".format(c.look.headSize)}", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Slider(c.look.headSize, { v -> look { it.copy(headSize = v) } }, valueRange = 0.8f..1.25f)
            Text("Body ${"%.2f".format(c.look.build)}", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Slider(c.look.build, { v -> look { it.copy(build = v) } }, valueRange = 0.8f..1.35f)
            Text("Eyebrows", style = MaterialTheme.typography.bodySmall, color = TextLo)
            Chips(app.dipash.pipstudio.model.Brows.entries, c.look.brows, { if (it == app.dipash.pipstudio.model.Brows.soft) "soft (Sci-Loops)" else "thin" }) { v -> look { it.copy(brows = v, nose = v == app.dipash.pipstudio.model.Brows.soft) } }
        }
        val nameTaken = studio.store.characters.value.any { it.id != c.id && it.name.equals(c.name.trim(), true) }
        if (nameTaken) Hint("Another character already has this name.", Bad)
        PrimaryButton("Save", Modifier.fillMaxWidth(), enabled = c.name.isNotBlank() && !nameTaken) {
            val saved = if (c.id.isEmpty()) c.copy(id = newCharacterId(c.name), name = c.name.trim()) else c.copy(name = c.name.trim())
            studio.store.saveCharacter(saved); close()
        }
        if (exists) SecondaryButton(if (builtIn) "Reset to how it shipped" else "Delete", Modifier.fillMaxWidth()) {
            studio.store.deleteCharacter(c.id); close()
        }
        Gap(40)
    }
}
