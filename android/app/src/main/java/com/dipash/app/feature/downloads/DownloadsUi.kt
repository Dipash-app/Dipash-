package com.dipash.app.feature.downloads

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dipash.app.R
import com.dipash.app.container
import com.dipash.app.core.data.downloads.DownloadItem
import com.dipash.app.core.data.downloads.DownloadManager
import com.dipash.app.core.data.downloads.DownloadRules
import com.dipash.app.core.data.downloads.DownloadState
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.CollapsibleCard
import com.dipash.app.core.design.components.TextButton
import com.dipash.app.core.design.components.focusRing
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.DolbyVisionFallbackRenderer
import com.dipash.app.core.player.PlayerActivity
import com.dipash.app.feature.streams.StreamTarget
import kotlinx.coroutines.launch

/*
 * Offline downloads on screen: the ↓ button on a title page, Library → Downloads, the Downloads section in
 * Settings, and the long-press menu on a source. Kept apart from those screens so each needs one call.
 */

/** Asks once for notifications (Android 13+) so download progress can show; downloads work either way. */
@Composable
private fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return remember(context) {
        {
            val prefs = context.getSharedPreferences("downloads", android.content.Context.MODE_PRIVATE)
            if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked_notifications", false) &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                prefs.edit().putBoolean("asked_notifications", true).apply()
                runCatching { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }
}

/**
 * The ↓ button on a title page: downloads the stream one-tap Play would pick (debrid sources only). Shows a ring
 * while downloading and a tick once it's on the phone. When no debrid source fits, the source list opens
 * ([onSources]) so one can be chosen there (long-press → Download).
 */
@Composable
fun DownloadButton(target: StreamTarget, title: Title?, onSources: (StreamTarget) -> Unit) {
    val context = LocalContext.current
    val downloads = context.container.downloads
    val items by downloads.items.collectAsStateWithLifecycle()
    val findingKey by downloads.finding.collectAsStateWithLifecycle()
    val d = items.firstOrNull { it.id == target.videoId }
    val finding = findingKey == target.videoId
    val scope = rememberCoroutineScope()
    val askNotifications = rememberNotificationAsk()
    val c = MaterialTheme.colorScheme
    val label = if (d == null) "Download" else "Download: ${DownloadRules.status(d)}"
    Box(
        Modifier.focusRing(CircleShape, grow = 1.1f).size(48.dp).clip(CircleShape).background(c.onBackground.copy(alpha = 0.12f))
            .clickable(onClickLabel = label, role = Role.Button) {
                when {
                    finding -> Unit
                    d != null -> Toast.makeText(context, "${d.displayName}: ${DownloadRules.status(d)}. Manage it in Library → Downloads.", Toast.LENGTH_LONG).show()
                    else -> {
                        askNotifications()
                        scope.launch {
                            val r = downloads.request(DownloadManager.target(target, title), target.type, DolbyVisionFallbackRenderer.deviceSupportsDolbyVision)
                            when (r) {
                                is DownloadManager.Request.Message -> Toast.makeText(context, r.text, Toast.LENGTH_LONG).show()
                                is DownloadManager.Request.ChooseSource -> {
                                    Toast.makeText(context, r.text, Toast.LENGTH_LONG).show()
                                    onSources(target)
                                }
                            }
                        }
                    }
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val arrow = ImageVector.vectorResource(R.drawable.ic_download)
        when {
            finding -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = c.onBackground)
            d != null && (d.state == DownloadState.Downloading || d.state == DownloadState.Queued) -> {
                CircularProgressIndicator(
                    progress = { maxOf(0.03f, d.fraction.toFloat()) }, modifier = Modifier.size(40.dp), strokeWidth = 3.dp,
                    color = c.primary, trackColor = c.onBackground.copy(alpha = 0.12f),
                )
                Icon(arrow, null, tint = c.primary, modifier = Modifier.size(18.dp))
            }
            d?.state == DownloadState.Done -> Icon(ImageVector.vectorResource(R.drawable.ic_download_done), null, tint = c.primary, modifier = Modifier.size(20.dp))
            d?.state == DownloadState.Failed -> Icon(Icons.Filled.Warning, null, tint = c.primary, modifier = Modifier.size(20.dp))
            else -> Icon(arrow, null, tint = if (d == null) c.onBackground else c.primary, modifier = Modifier.size(20.dp))
        }
    }
}

/** The long-press menu on a source in the list. */
@Composable
fun StreamDownloadMenu(expanded: Boolean, onDismiss: () -> Unit, onDownload: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Download") },
            leadingIcon = { Icon(ImageVector.vectorResource(R.drawable.ic_download), null) },
            onClick = onDownload,
        )
    }
}

/** Library → Downloads: progress, pause / carry on, delete, and the space used. Tap a finished one to play it. */
@Composable
fun DownloadsSection(filter: TitleType?, modifier: Modifier = Modifier) {
    val downloads = LocalContext.current.container.downloads
    val all by downloads.items.collectAsStateWithLifecycle()
    val list = all.filter { filter == null || it.target.type == filter }
    if (list.isEmpty()) return
    val preparing by downloads.preparing.collectAsStateWithLifecycle()
    Column(modifier.fillMaxWidth()) {
        Text("Downloads", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Text(
            "${DownloadRules.bytes(DownloadRules.storageUsed(all))} on this " + if (com.dipash.app.core.design.components.LocalTv.current) "TV" else "phone",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.padding(top = 10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            list.forEach { d -> DownloadRow(d, preparing[d.id], downloads) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadRow(item: DownloadItem, preparing: String?, downloads: DownloadManager) {
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val askNotifications = rememberNotificationAsk()
    val open: () -> Unit = {
        when (item.state) {
            DownloadState.Done -> downloads.playable(item.id)?.let { PlayerActivity.start(context, it) }
                ?: Toast.makeText(context, "The file is no longer on this phone. Delete it and download again.", Toast.LENGTH_LONG).show()
            DownloadState.Failed, DownloadState.Paused -> { askNotifications(); downloads.resume(item.id) }
            else -> Unit
        }
    }
    val status = when {
        preparing != null -> preparing
        item.state == DownloadState.Downloading && item.bytesDone == 0L -> if (item.wifiOnly) "Starting… (waits for Wi-Fi if you're on mobile data)" else "Starting…"
        else -> DownloadRules.status(item)
    }
    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface)
                .combinedClickable(onClick = open, onLongClick = { menu = true }).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(item.target.poster, item.target.name, Modifier.size(46.dp, 69.dp).clip(RoundedCornerShape(8.dp)), requestWidth = 154)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.target.name, style = MaterialTheme.typography.titleSmall, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                item.episodeLine?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(status, style = MaterialTheme.typography.bodySmall, color = if (item.state == DownloadState.Failed) c.primary else c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.state == DownloadState.Downloading || item.state == DownloadState.Paused) {
                    LinearProgressIndicator(progress = { item.fraction.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), color = c.primary)
                }
            }
            Spacer(Modifier.width(8.dp))
            when (item.state) {
                DownloadState.Downloading, DownloadState.Queued -> RowButton(ImageVector.vectorResource(R.drawable.ic_pause), "Pause") { downloads.pause(item.id) }
                DownloadState.Paused, DownloadState.Failed -> RowButton(Icons.Filled.Refresh, if (item.state == DownloadState.Paused) "Carry on" else "Try again") { askNotifications(); downloads.resume(item.id) }
                DownloadState.Done -> RowButton(Icons.Filled.Delete, "Delete") { confirmDelete = true }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (item.state == DownloadState.Done) DropdownMenuItem(text = { Text("Play") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) }, onClick = { menu = false; open() })
            DropdownMenuItem(text = { Text("Delete download") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; confirmDelete = true })
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this download?") },
        text = { Text("${item.displayName} will be removed from this phone. Your place in it is kept.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; downloads.delete(item.id) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun RowButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.focusRing(CircleShape).size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp)) }
}

/** Settings → Downloads: Wi-Fi only (on by default) and the space downloads take. */
@Composable
fun DownloadsSettingsSection(expanded: Boolean, onToggle: () -> Unit) {
    CollapsibleCard("Downloads", "Wi-Fi only and space used", expanded, onToggle) { DownloadsSettingsBody() }
}

/** What Settings → Downloads holds (the TV settings show it in their right-hand pane). */
@Composable
fun DownloadsSettingsBody() {
    val downloads = LocalContext.current.container.downloads
    val wifiOnly by downloads.wifiOnly.collectAsStateWithLifecycle()
    val items by downloads.items.collectAsStateWithLifecycle()
    val used = DownloadRules.storageUsed(items)
    val count = items.count { it.state == DownloadState.Done }
    run {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Switch) { downloads.setWifiOnly(!wifiOnly) }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Download on Wi-Fi only", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Downloads wait for Wi-Fi instead of using mobile data. Applies to downloads you start from now on.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = wifiOnly, onCheckedChange = null)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("Space used", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                if (count == 0) "Nothing downloaded yet. Tap ↓ on a film or episode to download it (debrid sources only)."
                else "${DownloadRules.bytes(used)} · $count downloaded · manage them in Library → Downloads",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

