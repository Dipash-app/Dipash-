package com.dipash.app.feature.addons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dipash.app.container
import com.dipash.app.core.data.addons.AddonManifest
import com.dipash.app.core.data.addons.InstallLink
import kotlinx.coroutines.launch

/**
 * An add-on page's Install button opened Dipash ([InstallLink]): shows what the add-on is and who it talks to, and
 * adds it only when the user says so. Already installed: offers to update it (same address, fresh manifest).
 */
@Composable
fun InstallLinkDialog(url: String, onDone: (String?) -> Unit) {
    val app = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var manifest by remember(url) { mutableStateOf<AddonManifest?>(null) }
    var installed by remember(url) { mutableStateOf(false) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var busy by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        runCatching { app.addons.preview(url) }
            .onSuccess { (m, already) -> manifest = m; installed = already }
            .onFailure { error = it.message ?: "Couldn't read the add-on" }
    }
    val m = manifest
    AlertDialog(
        onDismissRequest = { if (!busy) onDone(null) },
        title = { Text(if (installed) "Update this add-on?" else "Add this add-on?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                    m == null -> CircularProgressIndicator()
                    else -> {
                        Text(listOfNotNull(m.name, m.version.takeIf { it.isNotBlank() }?.let { "v$it" }).joinToString(" · "), style = MaterialTheme.typography.titleMedium)
                        val offers = m.resourceNames.mapNotNull { mapOf("stream" to "streams", "catalog" to "catalogs", "meta" to "details", "subtitles" to "subtitles")[it] }
                        if (offers.isNotEmpty()) Text("Offers " + offers.joinToString(", "))
                        m.description?.takeIf { it.isNotBlank() }?.let { Text(it.take(200), style = MaterialTheme.typography.bodySmall) }
                    }
                }
                Text("From ${InstallLink.host(url)}. Dipash asks it for what it offers each time you open a title; add only add-ons you trust.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            if (m != null) TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val msg = runCatching { app.addons.install(url) }
                        .fold({ "${if (installed) "Updated" else "Added"} ${it.name}. It's last in Settings → Add-ons; move it up there if you like." }, { it.message ?: "Couldn't add it" })
                    onDone(msg)
                }
            }) { Text(if (installed) "Update" else "Add") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onDone(null) }) { Text("Cancel") } },
    )
}
