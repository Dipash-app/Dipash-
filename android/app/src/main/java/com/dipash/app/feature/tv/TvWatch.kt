package com.dipash.app.feature.tv

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.Playable
import com.dipash.app.feature.watch.LinkDialog
import com.dipash.app.feature.watch.WatchState
import com.dipash.app.feature.watch.playableFromDocument
import com.dipash.app.feature.watch.toPlayable
import kotlinx.coroutines.delay

/**
 * The TV Watch tab (stage 4): a row of things to play from (a video on the TV, a link, your own sources, playlists),
 * then Continue Watching and Recently Played as rows of wide pictures. OK plays; the Menu button (or holding OK)
 * offers to remove one.
 */
@Composable
fun TvWatch(
    state: WatchState,
    onPlay: (Playable) -> Unit,
    onRemove: (String) -> Unit,
    onDiscover: () -> Unit,
    modifier: Modifier = Modifier,
    /** The user's own sources: id, title, signed-in line (null when not connected). */
    sources: List<Triple<String, String, String?>> = emptyList(),
    playlistCount: Int = 0,
    onSource: (String) -> Unit = {},
    onPlaylists: () -> Unit = {},
    /** The wide picture for an entry (the title's backdrop when it came from an add-on). */
    artwork: (PlaybackEntry) -> String? = { it.artwork },
) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    var linkDialog by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<PlaybackEntry?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPlay(playableFromDocument(context, uri))
    }
    data class Tile(val key: String, val icon: ImageVector, val title: String, val sub: String, val onClick: () -> Unit)
    val tiles = listOf(
        Tile("file", Icons.Filled.PlayArrow, "Open a video", "From this TV") { runCatching { picker.launch(arrayOf("video/*")) } },
        Tile("link", Icons.Filled.Add, "Play a link", "MP4, MKV, HLS…") { linkDialog = true },
    ) + sources.map { (id, title, status) ->
        Tile("src:$id", Icons.Filled.Home, title, status?.let { "Connected" } ?: when (id) {
            "smb" -> "Home network share"; "webdav" -> "NAS or cloud folder"; else -> "Your own server"
        }) { onSource(id) }
    } + Tile("playlists", Icons.AutoMirrored.Filled.List, "Playlists", if (playlistCount == 0) "M3U / M3U8" else "$playlistCount saved", onPlaylists)
    val firstTile = remember { FocusRequester() }
    // Cinema Journal on TV: the page's heading as kicker and serif line, rows headed in small capitals. Off: classic.
    val journal = com.dipash.app.core.design.LocalTvJournal.current

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyColumn(
        modifier.fillMaxSize().background(c.background).testTag("tvWatch"),
        state = list,
        contentPadding = PaddingValues(top = 32.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(TvDims.rowGap),
    ) {
        item("title") {
            if (journal) JPaneHeading("The collection", "Watch", Modifier.padding(start = TvDims.edge))
            else Text("Watch", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, modifier = Modifier.padding(start = TvDims.edge))
        }
        item("tiles") {
            // Up to the tiles brings the page's heading back too.
            Box(Modifier.tvTopWhenFocused { if (list.firstVisibleItemIndex != 0 || list.firstVisibleItemScrollOffset != 0) list.animateScrollToItem(0) }) {
            TvFocusRow(tiles, key = { it.key }, tag = "tvWatchTiles") { i, t, m ->
                TvTile(t.icon, t.title, t.sub, (if (i == 0) m.focusRequester(firstTile) else m).testTag("tvTile:${t.key}"), t.onClick)
            }
            }
        }
        fun entries(key: String, heading: String, list: List<PlaybackEntry>, sub: String? = null) {
            if (list.isEmpty()) return
            item(key) {
                Column {
                    TvSectionHeading(heading, sub)
                    TvFocusRow(list, key = { it.key }, tag = "tvWatch:$key") { _, e, m ->
                        TvCard(e.toTvCard(key, artwork(e)), m.onPreviewKeyEvent { ev ->
                            if (ev.key == Key.Menu && ev.type == KeyEventType.KeyUp) { removing = e; true } else false
                        }) { onPlay(e.toPlayable()) }
                    }
                }
            }
        }
        entries("continue", "Continue Watching", state.continueWatching)
        // As on phones: what Recently Played holds, said under its heading (Journal only; the classic row is unchanged).
        entries("recent", "Recently Played", state.recent, if (journal) "Finished, or stopped in the first 30 seconds" else null)
        if (state.continueWatching.isEmpty() && state.recent.isEmpty()) item("empty") {
            Column(Modifier.padding(start = TvDims.edge, top = 24.dp)) {
                Text("Nothing played yet", style = MaterialTheme.typography.titleLarge, color = c.onBackground)
                Spacer(Modifier.height(6.dp))
                Text("Play a link or a video on this TV. Dipash remembers where you stopped.", style = MaterialTheme.typography.bodyLarge, color = c.onBackground.copy(alpha = 0.65f))
                Spacer(Modifier.height(16.dp))
                TvChip("Browse titles", false, Modifier.testTag("tvWatchBrowse"), onClick = onDiscover)
            }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { firstTile.requestFocus() } }
    if (linkDialog) LinkDialog(onDismiss = { linkDialog = false }, onPlay = { linkDialog = false; onPlay(it) })
    removing?.let { e ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(e.displayName) },
            text = { Text("Remove it from Continue Watching and Recently Played? Where you stopped is forgotten.") },
            confirmButton = { TextButton(onClick = { onRemove(e.key); removing = null }, modifier = Modifier.testTag("tvRemoveConfirm")) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

private fun PlaybackEntry.toTvCard(row: String, art: String?): TvCardItem {
    val left = remainingMs / 60_000
    return TvCardItem(
        key = "$row:$key", title = listOfNotNull(displayName, episode?.let { (s, n) -> "S$s E$n" }).joinToString(" · "),
        facts = when {
            finished -> "Watched"
            left > 0 -> "$left min left"
            else -> origin
        },
        story = null, poster = poster, backdrop = art,
        heroTitle = imdbId?.let { Title(it, if (episode != null) TitleType.Series else TitleType.Movie, displayName) },
        progress = if (!finished && durationMs > 0) progress else null, wide = true, action = TvCardAction.Resume(this),
    )
}

/** A wide button with a round icon, a name and a line under it. */
@Composable
private fun TvTile(icon: ImageVector, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.width(200.dp).height(96.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = c.onBackground.copy(alpha = 0.07f), contentColor = c.onBackground,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        TvContent {
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(c.primary, CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, tint = c.onPrimary) }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sub, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp), color = Color.Unspecified)
                }
            }
        }
    }
}
