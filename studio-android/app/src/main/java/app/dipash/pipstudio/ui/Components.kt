package app.dipash.pipstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.JobState

@Composable
fun Card(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Charcoal).border(1.dp, Line, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
fun Hint(text: String, color: Color = TextLo) = Text(text, style = MaterialTheme.typography.bodySmall, color = color)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (o in options) Chip(label(o), o == selected) { onSelect(o) }
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) Violet else Raised)
            .border(1.dp, if (on) Violet else Line, RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else TextHi) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorChips(colors: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (c in colors) {
            val col = Color(android.graphics.Color.parseColor(c))
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(col)
                    .border(if (c.equals(selected, true)) 3.dp else 1.dp, if (c.equals(selected, true)) Color.White else Line, CircleShape)
                    .clickable { onSelect(c) },
            )
        }
    }
}

@Composable
fun <T> Picker(label: String, options: List<T>, selected: T, name: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier.clip(RoundedCornerShape(14.dp)).background(Raised).border(1.dp, Line, RoundedCornerShape(14.dp))
                .clickable { open = true }.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextLo)
            Text(name(selected) + "  ▾", style = MaterialTheme.typography.labelLarge)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (o in options) DropdownMenuItem(text = { Text(name(o)) }, onClick = { open = false; onSelect(o) })
        }
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.height(52.dp), enabled = enabled, shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.height(48.dp), enabled = enabled, shape = RoundedCornerShape(16.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) TextHi else TextLo)
    }
}

/** Progress of a running job, or its error / result once it ends. */
@Composable
fun JobBar(job: JobState?, onStop: (() -> Unit)? = null, onDismiss: (() -> Unit)? = null) {
    if (job == null) return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Raised).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when { job.running -> job.message; job.error != null -> job.error; else -> "${job.kind.label} finished" },
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                color = if (job.error != null && !job.running) Bad else TextHi,
            )
            if (job.running && onStop != null) TextButton(onClick = onStop) { Text("Stop") }
            if (!job.running && onDismiss != null) TextButton(onClick = onDismiss) { Text("OK") }
        }
        if (job.running) LinearProgressIndicator(progress = { job.progress }, Modifier.fillMaxWidth(), color = Cyan, trackColor = Line)
    }
}

@Composable
fun Gap(h: Int = 12) = Spacer(Modifier.height(h.dp))

@Composable
fun WGap(w: Int = 8) = Spacer(Modifier.width(w.dp))

@Composable
fun Badge(text: String, color: Color) {
    Text(text, Modifier.clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold)
}

fun fmtTime(t: Double): String {
    val s = t.coerceAtLeast(0.0)
    val m = (s / 60).toInt()
    return "%d:%04.1f".format(m, s - m * 60)
}
