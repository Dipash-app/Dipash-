package com.dipash.app.feature.connect

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.connect.ConnectClient
import com.dipash.app.core.connect.NearbyDevice
import com.dipash.app.core.connect.PairingState
import com.dipash.app.core.connect.SetupState
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.Button
import com.dipash.app.core.design.components.IconButton
import com.dipash.app.core.design.components.SettingsCard
import com.dipash.app.core.design.components.TextButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Starts Dipash again, so every service reads the keys that just arrived. */
fun restartApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    context.startActivity(Intent.makeRestartActivityTask(launch.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    Runtime.getRuntime().exit(0)
}

@Composable
private fun Header(title: String, text: String, onBack: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val s = Dipash.spacing
    if (!com.dipash.app.feature.tv.LocalInTvPage.current) Row(Modifier.statusBarsPadding().padding(start = s.screen - 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.onBackground) }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground)
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen))
}

// ---------- the new device ----------

/** The new device: shows a code, then receives everything and restarts. */
@Composable
fun ReceiveSetupContent(state: SetupState, pairing: PairingState, deviceName: String, contentPadding: PaddingValues, onBack: () -> Unit, onRestart: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val s = Dipash.spacing
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Header(
                "Set up from another device",
                "Bring your keys, logins, add-ons, settings, library and history from a device that already has Dipash, over this Wi-Fi. Encrypted end to end, no account.",
                onBack,
            )
        }
        item {
            SettingsCard("This device: $deviceName") {
                Column(Modifier.fillMaxWidth().padding(20.dp).testTag("receiveSetup"), horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        state is SetupState.Receiving -> {
                            Text("Receiving from ${state.from}…", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp))
                            Text("Installing add-ons can take a few seconds.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        }
                        state is SetupState.Done -> {
                            Text("All set", style = MaterialTheme.typography.headlineSmall, color = c.primary)
                            Text(state.summary, style = MaterialTheme.typography.bodyMedium, color = c.onSurface, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 12.dp))
                            Button(onClick = onRestart) { Text("Restart Dipash") }
                            Text("Dipash restarts once so every service picks up its keys.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                        }
                        state is SetupState.Failed -> {
                            Text(state.reason, style = MaterialTheme.typography.bodyMedium, color = c.error, textAlign = TextAlign.Center)
                            Text("Go back and open this screen again to retry.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                        }
                        pairing is PairingState.ShowCode -> {
                            Text("Type this code on ${pairing.peerName}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                            Text(pairing.code.chunked(3).joinToString(" "), fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, color = c.onSurface, modifier = Modifier.padding(vertical = 8.dp))
                            Text("Only set up from devices you own.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        }
                        pairing is PairingState.Paired -> {
                            Text("Paired with ${pairing.peerName}. Waiting for it to send…", style = MaterialTheme.typography.bodyMedium, color = c.onSurface, textAlign = TextAlign.Center)
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp))
                        }
                        else -> {
                            if (pairing is PairingState.Failed) Text(pairing.reason, style = MaterialTheme.typography.bodyMedium, color = c.error, modifier = Modifier.padding(bottom = 8.dp))
                            Text(
                                "On the device that's already set up, open Settings → Sync & backup → Send my setup to another device, and choose $deviceName. A code appears here; type it there.",
                                style = MaterialTheme.typography.bodyMedium, color = c.onSurface, textAlign = TextAlign.Center,
                            )
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp))
                            Text("Waiting for 10 minutes while this screen is open.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            Text(
                "What comes across replaces this device's keys and logins and adds the library, history and add-ons. Devices that are paired already can send straight away.",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen),
            )
        }
    }
}

// ---------- the device that's already set up ----------

data class SendSetupUi(
    val nearby: List<NearbyDevice> = emptyList(),
    val busyId: String? = null,
    val code: CodeEntry? = null,
    val message: String? = null,
    val sent: Boolean = false,
    /** The device [message] is about, so it shows under that device's name too. */
    val messageId: String? = null,
)

class SendSetupViewModel(private val connect: com.dipash.app.core.connect.Connect) : ViewModel() {
    private val _ui = MutableStateFlow(SendSetupUi())
    val ui: StateFlow<SendSetupUi> = _ui
    private var pending: ConnectClient.PendingPairing? = null

    init {
        connect.startDiscovery()
        viewModelScope.launch { connect.nearby.collect { n -> _ui.value = _ui.value.copy(nearby = n) } }
    }

    fun send(d: NearbyDevice) {
        _ui.value = _ui.value.copy(busyId = d.id, message = null, sent = false, messageId = null)
        viewModelScope.launch {
            if (d.paired) return@launch deliver(d.id)
            runCatching { connect.beginPairing(d) }
                .onSuccess { pending = it; _ui.value = _ui.value.copy(busyId = null, code = CodeEntry(it.peerName)) }
                .onFailure { _ui.value = _ui.value.copy(busyId = null, message = it.message ?: "Couldn't reach ${d.name}") }
        }
    }

    fun submitCode(code: String) {
        val p = pending ?: return
        _ui.value = _ui.value.copy(code = _ui.value.code?.copy(busy = true))
        viewModelScope.launch {
            val ok = runCatching { connect.confirmPairing(p, code) }.getOrDefault(false)
            pending = null
            if (!ok) { _ui.value = _ui.value.copy(code = null, message = "The code didn't match. Choose ${p.peerName} again for a new code."); return@launch }
            _ui.value = _ui.value.copy(code = null, busyId = p.peerId)
            deliver(p.peerId)
        }
    }

    private suspend fun deliver(id: String) {
        val r = runCatching { connect.sendSetup(id) }
        _ui.value = _ui.value.copy(busyId = null, sent = r.isSuccess, messageId = id, message = r.getOrElse { e ->
            val why = e.message?.takeIf { it.isNotBlank() } ?: "The connection dropped"
            "Couldn't send: $why. Keep the new device on its Set up screen and press Send again."
        })
    }

    fun cancelCode() { pending?.cancel(); pending = null; _ui.value = _ui.value.copy(code = null) }

    override fun onCleared() { connect.stopDiscovery(); pending?.cancel() }
}

@Composable
fun SendSetupContent(state: SendSetupUi, contentPadding: PaddingValues, onBack: () -> Unit, onSend: (NearbyDevice) -> Unit, onCode: (String) -> Unit, onCancelCode: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val s = Dipash.spacing
    var confirm by remember { mutableStateOf<NearbyDevice?>(null) }
    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Header(
                    "Send my setup",
                    "Set up another of your devices like this one: keys, logins, add-ons, settings, library and history, over this Wi-Fi.",
                    onBack,
                )
            }
            state.message?.let { m -> item { Box(Modifier.padding(horizontal = s.screen)) { Note(m) } } }
            item {
                SettingsCard("Choose the new device") {
                    if (state.nearby.isEmpty()) Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Looking… On the new device, open Settings → Sync & backup → Set up from another device.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    state.nearby.forEach { d ->
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.name, style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                                Text(
                                    if (state.busyId == d.id) "Sending… (a big library can take a minute)" else if (d.paired) "Paired" else "You'll type a code it shows",
                                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                                )
                                if (state.messageId == d.id && state.busyId != d.id) state.message?.let { m ->
                                    Text(m, style = MaterialTheme.typography.bodySmall, color = if (state.sent) c.primary else c.error)
                                }
                            }
                            if (state.busyId == d.id) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            else TextButton(onClick = { confirm = d }, enabled = state.busyId == null) { Text("Send") }
                        }
                    }
                }
            }
            item {
                Text(
                    "Only send to devices you own: the new device gets working copies of your keys and logins.",
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen),
                )
            }
        }
        confirm?.let { d ->
            AlertDialog(
                onDismissRequest = { confirm = null },
                title = { Text("Send to ${d.name}?") },
                text = { Text("${d.name} gets your keys, logins, add-ons, settings, library and history.") },
                confirmButton = { TextButton(onClick = { confirm = null; onSend(d) }) { Text("Send") } },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
            )
        }
        state.code?.let { CodeSheet(it, onCode, onCancelCode) }
    }
}

