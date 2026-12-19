package com.dipash.app.feature.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.design.components.AmbientGlow
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.rememberArtworkGlow
import com.dipash.app.feature.downloads.StreamDownloadMenu
import com.dipash.app.feature.streams.BadgeChip
import com.dipash.app.feature.streams.ResolveDialogs
import com.dipash.app.feature.streams.StreamMatch
import com.dipash.app.feature.streams.StreamsState
import com.dipash.app.feature.streams.heading
import com.dipash.app.feature.streams.orderedStreams
import com.dipash.app.feature.streams.sourceKey
import kotlinx.coroutines.delay

/**
 * The TV list of sources (stage 2): two panes for the remote. On the left, what is playing (picture, episode and
 * name) and the add-ons as a list to filter by, with Refresh; on the right, every source as a card with its quality,
 * service and size. The remote starts on the first source; OK plays it, holding OK offers Download.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvSources(
    state: StreamsState,
    onPick: (AddonStream) -> Unit,
    onFilter: (String?) -> Unit,
    onRefresh: () -> Unit,
    onCancelResolve: () -> Unit,
    onManageAddons: () -> Unit,
    onConnectDebrid: () -> Unit,
    modifier: Modifier = Modifier,
    deviceSupportsDolbyVision: Boolean = false,
    onDownload: ((AddonStream) -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val target = state.target ?: return
    val match = remember(target) { StreamMatch.expected(target) }
    val groups = state.groups.filter { state.filter == null || it.addonName == state.filter }
    // Every key unique (two add-ons with one name, two links with identical text from one add-on: owner's crash on
    // "Show links", 2.13.3); the same keys drive the list, the focus memory and the first source.
    val ordered = remember(groups, state.languages, match) {
        val groupKeys = com.dipash.app.core.design.components.uniqueKeys(groups) { it.addonName }
        groups.mapIndexed { gi, g ->
            val list = orderedStreams(g, state, match)
            val gk = groupKeys[gi].toString()
            ShownGroup(g, gk, list, com.dipash.app.core.design.components.uniqueKeys(list) { "s-$gk\u0000" + sourceKey(it) }.map { it.toString() })
        }
    }
    val first = ordered.firstNotNullOfOrNull { it.keys.firstOrNull() }
    var blocked by remember { mutableStateOf<AddonStream?>(null) }
    val pick: (AddonStream) -> Unit = { st -> if (st.info().blockedOnRealDebrid) blocked = st else onPick(st) }
    blocked?.let { st ->
        AlertDialog(
            onDismissRequest = { blocked = null },
            title = { Text("Blocked on Real-Debrid") },
            text = { Text("Real-Debrid usually refuses WEB releases, so this one will probably not play. A BluRay file, or the same title on TorBox, will.") },
            confirmButton = { TextButton(onClick = { blocked = null; onPick(st) }) { Text("Try anyway") } },
            dismissButton = { TextButton(onClick = { blocked = null }) { Text("Cancel") } },
        )
    }
    // Sources by their list key (add-on and source), so the list comes back to the one the remote was on.
    val requesters = remember { HashMap<String, FocusRequester>() }
    var lastSource by rememberSaveable { mutableStateOf<String?>(null) }
    var settled by rememberSaveable { mutableStateOf(false) }
    val filterFirst = remember { FocusRequester() }

    Box(modifier.fillMaxSize().background(c.background).testTag("tvSources")) {
        AmbientGlow(rememberArtworkGlow(target.backdrop))
        Row(Modifier.fillMaxSize()) {
            // Left: what's playing, and the add-ons to filter by.
            Column(Modifier.width(300.dp).fillMaxHeight().padding(start = TvDims.edge, top = 40.dp, end = 20.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(c.surfaceVariant)) {
                    Artwork(target.backdrop, target.showName ?: target.title, Modifier.fillMaxSize(), showFallbackText = false, requestWidth = ImageUrls.BACKDROP)
                }
                Spacer(Modifier.height(12.dp))
                target.episode?.let { (s, e) -> Text("S$s E$e", style = MaterialTheme.typography.labelLarge, color = c.primary) }
                Text(
                    target.episodeName ?: target.showName ?: target.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (target.episode != null && target.showName != null) {
                    Text(target.showName, style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(16.dp))
                val names = state.groups.map { it.addonName }.distinct()
                Column(
                    Modifier.focusProperties { enter = { filterFirst } }.focusGroup().testTag("tvSourceFilters"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val total = state.groups.sumOf { g -> g.streams.count { !it.isAction } }
                    TvFilterItem("All", if (total > 0) "$total" else null, selected = state.filter == null, Modifier.focusRequester(filterFirst)) { onFilter(null) }
                    names.forEach { name ->
                        val g = state.groups.firstOrNull { it.addonName == name }
                        val count = g?.streams?.count { !it.isAction } ?: 0
                        val status = when {
                            g?.loading == true -> "…"
                            g?.error != null -> "!"
                            else -> "$count"
                        }
                        TvFilterItem(name, status, selected = state.filter == name) { onFilter(if (state.filter == name) null else name) }
                    }
                    TvFilterItem("Refresh", null, selected = false, icon = true) { onRefresh() }
                }
            }
            // Right: the sources.
            val listState = rememberLazyListState()
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight()
                    .focusProperties {
                        enter = {
                            // Only a source on screen can take the focus (a filtered-out one has no place to go).
                            val shown = listState.layoutInfo.visibleItemsInfo.map { it.key }.filter { it is String && it.startsWith("s-") }
                            val k = lastSource?.takeIf { it in shown } ?: shown.firstOrNull() as String?
                            k?.let { requesters[it] } ?: FocusRequester.Default
                        }
                    }
                    .focusGroup().testTag("tvSourceList"),
                state = listState,
                contentPadding = PaddingValues(start = 8.dp, end = TvDims.edge, top = 36.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.notice?.let { n -> item("notice") { Text(n, style = MaterialTheme.typography.labelLarge, color = c.primary) } }
                if (!state.hasStreamAddons) item("none") {
                    TvNote(
                        "No stream add-ons installed",
                        "Install a Stremio-compatible add-on that provides streams you're allowed to watch. Dipash doesn't ship any.",
                        "Manage add-ons", onManageAddons,
                    )
                }
                val hasTorrents = state.groups.any { g -> g.streams.any { it.url == null && it.infoHash != null } }
                if (hasTorrents && !state.debridConnected) item("debrid") {
                    TvNote(null, "Torrent streams need a debrid account (Real-Debrid, TorBox, AllDebrid or Premiumize).", "Connect an account", onConnectDebrid)
                }
                ordered.forEach { shown ->
                    val g = shown.group
                    item("h-" + shown.key) {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(g.addonName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, modifier = Modifier.weight(1f))
                            when {
                                g.loading -> Text("Searching…", style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.6f))
                                g.error != null -> Text(g.error, style = MaterialTheme.typography.labelMedium, color = c.error, maxLines = 1)
                                g.streams.isEmpty() -> Text("No streams", style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.6f))
                            }
                        }
                    }
                    itemsIndexed(shown.streams, key = { i, _ -> shown.keys[i] }) { i, s ->
                        val k = shown.keys[i]
                        TvSourceCard(
                            s, state, deviceSupportsDolbyVision, StreamMatch.mismatch(s, match),
                            Modifier.focusRequester(requesters.getOrPut(k) { FocusRequester() }).onFocusChanged { if (it.isFocused) lastSource = k },
                            onDownload = onDownload?.let { d -> { d(s) } },
                        ) { pick(s) }
                    }
                    if (g.loading && g.streams.isEmpty()) items(2, key = { "sk-" + shown.key + it }) { TvSourceSkeleton() }
                }
            }
        }
    }
    // The remote starts on the first source as soon as there is one (once), or on the list of add-ons until then.
    LaunchedEffect(first != null) {
        delay(60)
        if (first != null && !settled) {
            settled = true
            runCatching { (lastSource?.let { requesters[it] } ?: requesters[first])?.requestFocus() }.onFailure { runCatching { requesters[first]?.requestFocus() } }
        } else if (first == null && !settled) runCatching { filterFirst.requestFocus() }
    }
    ResolveDialogs(state, onCancelResolve, onConnectDebrid)
}

/** One add-on's sources as the TV list shows them, with list keys that never repeat. */
private class ShownGroup(val group: com.dipash.app.core.data.addons.AddonStreams, val key: String, val streams: List<AddonStream>, val keys: List<String>)

@Composable
private fun TvFilterItem(text: String, count: String?, selected: Boolean, modifier: Modifier = Modifier, icon: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(40.dp).testTag("tvFilter:$text"),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) c.onBackground.copy(alpha = 0.14f) else Color.Transparent,
            contentColor = if (selected) c.onBackground else c.onBackground.copy(alpha = 0.75f),
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        TvContent { Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon) { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)) }
            else if (selected) { Box(Modifier.size(6.dp).clip(CircleShape).background(c.primary)); Spacer(Modifier.width(10.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            count?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
        } }
    }
}

/** One source: "2160p · TorBox ⚡ Instant", what the add-on says about it (two lines), and its badges. */
@Composable
private fun TvSourceCard(
    s: AddonStream, state: StreamsState, deviceSupportsDolbyVision: Boolean, mismatch: String?, modifier: Modifier,
    onDownload: (() -> Unit)?, onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val info = remember(s) { s.info() }
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box {
        StreamDownloadMenu(menu, onDismiss = { menu = false }, onDownload = { menu = false; onDownload?.invoke() })
        Surface(
            onClick = onClick,
            onLongClick = onDownload?.let { { menu = true } },
            modifier = modifier.fillMaxWidth().testTag("tvSource"),
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = c.surface.copy(alpha = 0.72f), contentColor = c.onSurface,
                focusedContainerColor = c.surface, focusedContentColor = c.onSurface,
            ),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, c.primary), shape = shape)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        ) {
            TvContent { Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text(heading(s, info, state), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (mismatch != null) Text("Probably another title · $mismatch", style = MaterialTheme.typography.labelMedium, color = c.error, modifier = Modifier.padding(top = 2.dp))
                val details = s.description?.trim()?.ifEmpty { null } ?: s.name?.replace('\n', ' ')
                if (details != null) Text(
                    details, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                val badges = info.badges(deviceSupportsDolbyVision)
                if (badges.isNotEmpty()) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    badges.take(8).forEach { BadgeChip(it) }
                }
            } }
        }
    }
}

@Composable
private fun TvSourceSkeleton() {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface.copy(alpha = 0.5f)).padding(18.dp)) {
        Box(Modifier.width(220.dp).height(16.dp).clip(RoundedCornerShape(4.dp)).background(c.onSurface.copy(alpha = 0.08f)))
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth(0.8f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(c.onSurface.copy(alpha = 0.06f)))
    }
}

/** A notice in the source list with one button (no add-ons, torrents without a debrid account). */
@Composable
private fun TvNote(title: String?, text: String, button: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.primary.copy(alpha = 0.10f)).padding(18.dp)) {
        title?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = c.onBackground) }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.85f), modifier = Modifier.padding(top = if (title != null) 4.dp else 0.dp))
        Spacer(Modifier.height(10.dp))
        androidx.tv.material3.Button(onClick = onClick) { TvContent { Text(button) } }
    }
}
