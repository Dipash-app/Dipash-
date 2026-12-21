package com.dipash.app.feature.tv

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.data.metadata.RabbitDoor
import com.dipash.app.core.data.metadata.RabbitNode
import com.dipash.app.core.data.metadata.RabbitStep
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.FaceAlignment
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.frame.initials
import com.dipash.app.feature.universe.RabbitUi
import kotlinx.coroutines.delay

/**
 * The Rabbit Hole on TV (Cinema Journal, part of the Universe Navigator), from the same view model as on phones. The
 * chain runs down the left, each step saying why it's there; the doors are large rows on the right, each with its
 * real reason. OK on a door goes through it; Back (or OK on an earlier step) goes back a step; "Open" on the current
 * film or person opens its TV page. Nothing moves by itself and nothing is polled.
 */
@Composable
fun TvRabbitHole(
    state: RabbitUi,
    onGo: (RabbitDoor) -> Unit,
    onBackTo: (Int) -> Unit,
    onRetry: () -> Unit,
    onOpen: (Title) -> Unit,
    onPerson: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val steps = state.steps
    val start = steps.firstOrNull()?.node as? RabbitNode.Film
    val keys = remember { TvFocusKeys() }
    var hasFocus by remember { mutableStateOf(false) }
    val chain = rememberLazyListState()
    val doors = rememberLazyListState()
    // Back goes up the chain one step at a time; from the first step it leaves the page as usual.
    BackHandler(enabled = steps.size > 1) { onBackTo(steps.size - 2) }

    Row(modifier.fillMaxSize().background(c.background).onFocusChanged { hasFocus = it.hasFocus }.testTag("tvRabbitHole")) {
        // The chain.
        Column(Modifier.width(400.dp).fillMaxHeight().background(c.onBackground.copy(alpha = 0.035f))) {
            Column(Modifier.padding(start = TvDims.edge, end = 24.dp, top = 36.dp)) {
                Text("THE UNIVERSE NAVIGATOR", style = Kicker, color = c.primary)
                Text("Down the rabbit hole", style = MaterialTheme.typography.headlineMedium, color = c.onBackground, modifier = Modifier.padding(top = 4.dp))
                Text(
                    "From ${start?.label ?: "this film"}, follow what really connects one film to the next.",
                    style = Serif.copy(fontSize = 17.sp, lineHeight = 23.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                )
                HorizontalDivider(Modifier.padding(top = 14.dp), color = c.outline, thickness = 0.5.dp)
            }
            LazyColumn(Modifier.weight(1f).testTag("tvRabbitChain"), state = chain, contentPadding = PaddingValues(bottom = 40.dp)) {
                itemsIndexed(steps, key = { i, s -> "step$i:${s.node.key}" }) { i, step ->
                    TvChainStep(step, i, last = i == steps.lastIndex, keys, onBackTo = { onBackTo(i) }, onOpen = onOpen, onPerson = onPerson)
                }
            }
        }
        // The doors.
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 36.dp, end = TvDims.edge)) {
            Text("WHERE NEXT", style = Kicker, color = c.primary, modifier = Modifier.padding(top = 36.dp))
            Text(
                "Pick a door from ${steps.lastOrNull()?.node?.label ?: ""}", style = MaterialTheme.typography.headlineSmall, color = c.onBackground,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            )
            LazyColumn(Modifier.weight(1f).testTag("tvRabbitDoors"), state = doors, contentPadding = PaddingValues(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    state.loading -> item("loading") {
                        Column { repeat(4) { Box(Modifier.fillMaxWidth().height(72.dp).padding(vertical = 6.dp).clip(RoundedCornerShape(3.dp)).background(c.onBackground.copy(alpha = 0.06f))) } }
                    }
                    state.error != null -> item("error") {
                        Column {
                            Text(state.error, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
                            JButton("TRY AGAIN", filled = true, Modifier.focusRequesterFor(keys, "retry").padding(top = 12.dp).testTag("tvRabbitRetry"), onClick = onRetry)
                        }
                    }
                    state.doors.isEmpty() -> item("end") {
                        Text(
                            if (state.tmdb) "No recorded connections lead on from here. Step back up the chain and take another door."
                            else "Add your TMDB key (Settings → Metadata) to follow people and keywords. Without it, only Wikidata's subjects and settings lead on.",
                            style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp).testTag("tvRabbitEnd"),
                        )
                    }
                    else -> itemsIndexed(state.doors, key = { i, d -> "door$i:${d.node.key}" }) { i, d ->
                        TvDoorRow(d, Modifier.focusRequesterFor(keys, "door:$i").testTag("tvRabbitDoor:$i")) { onGo(d) }
                    }
                }
                item("credit") {
                    Text(
                        "Connections from TMDB (credits, collections, keywords) and Wikidata (main subjects, story settings, source works). This product uses the TMDB API but is not endorsed or certified by TMDB.",
                        style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.8f), modifier = Modifier.padding(top = 24.dp).testTag("tvRabbitCredit"),
                    )
                }
            }
        }
    }
    // Each new step: the chain shows its end, and the doors list starts at the top.
    LaunchedEffect(steps.size) {
        if (steps.isNotEmpty()) chain.scrollToItem(steps.lastIndex)
        doors.scrollToItem(0)
    }
    // When the remote has nowhere (the first time, or the door it was on has gone with the step), it goes to the first
    // door, else the current step's Open, else the step before, else Try again.
    LaunchedEffect(steps.size, state.loading, state.doors.size, state.error) {
        delay(60)
        if (!hasFocus) listOf("door:0", "open", "step:${steps.size - 2}", "retry")
            .firstOrNull { k -> keys.has(k) && runCatching { keys[k].requestFocus() }.isSuccess }
    }
}

private fun Modifier.focusRequesterFor(keys: TvFocusKeys, k: String): Modifier = this.focusRequester(keys[k])

/** A link in the chain: why you came here (a brass line down the left), then where you are. */
@Composable
private fun TvChainStep(step: RabbitStep, index: Int, last: Boolean, keys: TvFocusKeys, onBackTo: () -> Unit, onOpen: (Title) -> Unit, onPerson: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val brass = c.primary
    val body = @Composable {
        Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 8.dp)) {
            Text(
                if (step.why == null) "WHERE IT STARTS" else "%02d  ·  %s".format(index, step.why.uppercase()),
                style = Kicker.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = c.primary, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                NodePicture(step.node, if (last) 84.dp else 52.dp)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(step.node.label, style = if (last) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    nodeLine(step.node)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                    if (!last) Text("OK goes back to here", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.7f))
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(start = TvDims.edge - 16.dp, end = 16.dp)
            .drawBehind {
                val x = 6.dp.toPx()
                drawLine(brass.copy(alpha = 0.6f), Offset(x, 0f), Offset(x, if (last) 30.dp.toPx() else size.height), strokeWidth = 1.5.dp.toPx())
                drawCircle(brass, 5.dp.toPx(), Offset(x, 30.dp.toPx()))
            }
            .padding(start = 8.dp)
            .testTag("tvRabbitStep:$index"),
    ) {
        if (!last) JBlock(Modifier.focusRequesterFor(keys, "step:$index").fillMaxWidth().testTag("tvRabbitBack:$index"), onBackTo) { body() }
        else {
            body()
            val open: (() -> Unit)? = when (val n = step.node) {
                is RabbitNode.Film -> { { onOpen(n.title) } }
                is RabbitNode.Person -> { { onPerson(n.id) } }
                else -> null
            }
            if (open != null) JButton(
                if (step.node is RabbitNode.Film) "OPEN THE ${if ((step.node as RabbitNode.Film).title.type == TitleType.Series) "SERIES" else "FILM"}  →" else "THEIR PAGE  →",
                filled = false, Modifier.focusRequesterFor(keys, "open").padding(start = 20.dp, top = 2.dp, bottom = 6.dp).testTag("tvRabbitOpen"), link = true, onClick = open,
            )
        }
    }
}

/** A door: a large row the remote rests on, with the place it leads and the real reason; OK goes through. */
@Composable
private fun TvDoorRow(d: RabbitDoor, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    JBlock(modifier.fillMaxWidth(), onClick) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            NodePicture(d.node, 64.dp)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(d.node.label, style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(d.why, style = Serif.copy(fontSize = 18.sp, lineHeight = 24.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                nodeLine(d.node)?.let { Text(it.uppercase(), style = Kicker.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant.copy(alpha = 0.8f), modifier = Modifier.padding(top = 2.dp)) }
            }
            Text("→", style = MaterialTheme.typography.titleLarge, color = c.primary, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

private fun nodeLine(n: RabbitNode): String? = when (n) {
    is RabbitNode.Film -> listOfNotNull(n.title.year?.take(4), if (n.title.type == TitleType.Series) "Series" else "Film").joinToString(" · ")
    is RabbitNode.Person -> when (n.job) {
        "Director" -> "Director"; "Director of Photography" -> "Cinematographer"; "Novel" -> "Author"
        "Screenplay", "Writer" -> "Writer"; else -> "Composer"
    }
    is RabbitNode.Topic -> if (n.topic.setting) "A place stories are set · Wikidata" else "A subject · Wikidata"
    is RabbitNode.Collection -> "${n.collection.parts.size} films · TMDB collection"
    is RabbitNode.Tag -> "A TMDB keyword"
}

@Composable
private fun NodePicture(n: RabbitNode, size: Dp) {
    val c = MaterialTheme.colorScheme
    when (n) {
        is RabbitNode.Film -> Box(Modifier.width(size * 0.68f).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) {
            Artwork(n.title.poster, n.title.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
        }
        is RabbitNode.Person -> Box(Modifier.size(size * 0.8f).clip(CircleShape).background(c.primary), contentAlignment = Alignment.Center) {
            if (n.photo != null) Artwork(n.photo, n.name, Modifier.fillMaxSize(), showFallbackText = false, alignment = FaceAlignment)
            else Text(initials(n.name), style = Serif.copy(fontSize = (size.value * 0.3f).sp), color = c.onPrimary)
        }
        is RabbitNode.Collection -> Box(Modifier.width(size * 0.68f).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp)).background(c.surface), contentAlignment = Alignment.Center) {
            val first = n.collection.parts.firstOrNull()
            if (first?.poster != null) Artwork(first.poster, n.collection.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
            else Text("${n.collection.parts.size}", style = Serif.copy(fontSize = 22.sp), color = c.primary)
        }
        is RabbitNode.Topic, is RabbitNode.Tag -> Box(Modifier.size(size * 0.8f).clip(CircleShape).background(c.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Text(if (n is RabbitNode.Topic) (if (n.topic.setting) "⌖" else "§") else "#", style = Serif.copy(fontSize = (size.value * 0.36f).sp), color = c.primary)
        }
    }
}
