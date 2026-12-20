package com.dipash.app.feature.universe

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.metadata.RabbitDoor
import com.dipash.app.core.data.metadata.RabbitDoors
import com.dipash.app.core.data.metadata.RabbitNode
import com.dipash.app.core.data.metadata.RabbitStep
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.JournalEdge
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.design.components.JournalLink
import com.dipash.app.core.design.components.Shimmer
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.frame.Avatar
import com.dipash.app.feature.frame.Serif
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RabbitUi(
    val steps: List<RabbitStep> = emptyList(),
    val doors: List<RabbitDoor> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    /** False without a TMDB key: only Wikidata's subjects and settings can lead anywhere. */
    val tmdb: Boolean = true,
)

/** What the page opening the Rabbit Hole hands over: the film and its TMDB extras, so the first step needs no lookup. */
object RabbitHandoff {
    @Volatile var title: Title? = null
    @Volatile var extras: TmdbExtras? = null
}

class RabbitHoleViewModel(
    private val tmdb: com.dipash.app.core.data.metadata.Tmdb?,
    private val frame: com.dipash.app.core.data.metadata.BeyondTheFrame,
    private val wikidata: com.dipash.app.core.data.metadata.Wikidata,
    start: Title,
    private val startExtras: TmdbExtras?,
) : ViewModel() {
    private val api get() = tmdb?.takeIf { it.isConnected }
    private val _state = MutableStateFlow(RabbitUi(steps = listOf(RabbitStep(RabbitNode.Film(start), null)), tmdb = api != null))
    val state: StateFlow<RabbitUi> = _state.asStateFlow()
    private var job: Job? = null

    init { expand(useStartExtras = true) }

    /** Steps through a door: the chain grows by one and the new step's own doors are looked up. */
    fun go(door: RabbitDoor) {
        _state.value = _state.value.copy(steps = _state.value.steps + RabbitStep(door.node, door.why))
        expand()
    }

    /** Back to an earlier step (the chain after it is let go). */
    fun backTo(index: Int) {
        val steps = _state.value.steps
        if (index !in steps.indices || index == steps.lastIndex) return
        _state.value = _state.value.copy(steps = steps.take(index + 1))
        expand(useStartExtras = index == 0)
    }

    fun retry() = expand(useStartExtras = _state.value.steps.size == 1)

    private fun expand(useStartExtras: Boolean = false) {
        job?.cancel()
        _state.value = _state.value.copy(loading = true, error = null, doors = emptyList())
        job = viewModelScope.launch {
            val steps = _state.value.steps
            val visited = steps.map { it.node.key }.toSet()
            val r = runCatching { doorsOf(steps.last().node, visited, useStartExtras) }
            _state.value = _state.value.copy(loading = false, doors = r.getOrDefault(emptyList()), error = r.exceptionOrNull()?.let { "Couldn't look up the next connections. Check your connection." })
        }
    }

    private suspend fun doorsOf(node: RabbitNode, visited: Set<String>, useStartExtras: Boolean): List<RabbitDoor> = when (node) {
        is RabbitNode.Film -> {
            val t = node.title
            val api = api
            val tmdbId = RabbitDoors.tmdbIdOf(t) ?: (if (t.id.startsWith("tt")) runCatching { api?.findByImdb(t.type, t.id) }.getOrNull() else null)
            val imdb = t.id.takeIf { it.startsWith("tt") } ?: tmdbId?.let { id -> runCatching { api?.imdbId(t.type, id) }.getOrNull() }
            val extras = (if (useStartExtras) startExtras else null) ?: tmdbId?.let { id -> runCatching { api?.extras(t.type, id) }.getOrNull() }
            val article = imdb?.takeIf { t.type == TitleType.Movie }?.let { runCatching { frame.load(it) }.getOrNull() }
            RabbitDoors.fromFilm(t.name, extras, article, extras?.keywords.orEmpty()).filter { it.node.key !in visited }
        }
        is RabbitNode.Person -> RabbitDoors.fromPerson(node, api?.combinedCredits(node.id).orEmpty(), visited)
        is RabbitNode.Topic -> RabbitDoors.fromTopic(node.topic, wikidata.filmsAbout(node.topic.qid, node.topic.setting), visited)
        is RabbitNode.Collection -> RabbitDoors.fromCollection(node.collection, visited)
        is RabbitNode.Tag -> RabbitDoors.fromTag(node.keyword, api?.discover(TitleType.Movie, 1, "with_keywords" to node.keyword.id.toString(), "vote_count.desc").orEmpty(), visited)
    }
}

/**
 * The Rabbit Hole, part of the Universe Navigator: from one film, follow real connections as far as you like.
 * The chain reads top to bottom, each link saying why; the doors at the bottom are where you can go next.
 */
@Composable
fun RabbitHoleContent(
    state: RabbitUi,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onGo: (RabbitDoor) -> Unit,
    onBackTo: (Int) -> Unit,
    onRetry: () -> Unit,
    onOpen: (Title) -> Unit,
    onPerson: (Int) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val start = state.steps.firstOrNull()?.node as? RabbitNode.Film
    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize().testTag("rabbitHole"), contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 40.dp)) {
            item("head") {
                Column(Modifier.statusBarsPadding().padding(start = JournalEdge, end = JournalEdge, top = 64.dp)) {
                    Text("THE UNIVERSE NAVIGATOR", style = JournalKicker, color = c.primary)
                    Text("Down the rabbit hole", style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.padding(top = 6.dp))
                    Text(
                        "From ${start?.label ?: "this film"}, follow what really connects one film to the next: the people who made them, what they're about, where they're set.",
                        style = Serif.copy(fontSize = 18.sp, lineHeight = 25.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                    )
                    HorizontalDivider(Modifier.padding(top = 18.dp), color = c.outline, thickness = 0.5.dp)
                }
            }
            state.steps.forEachIndexed { i, step ->
                item("step$i:${step.node.key}") {
                    ChainStep(step, i, last = i == state.steps.lastIndex, onBackTo = { onBackTo(i) }, onOpen = onOpen, onPerson = onPerson)
                }
            }
            item("nextHead") {
                Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 28.dp)) {
                    Text("WHERE NEXT", style = JournalKicker, color = c.primary)
                    Text("Pick a door", style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                }
            }
            when {
                state.loading -> item("loading") { Column(Modifier.padding(JournalEdge)) { repeat(4) { Shimmer(Modifier.fillMaxWidth().height(52.dp)); Spacer(Modifier.height(10.dp)) } } }
                state.error != null -> item("error") {
                    Column(Modifier.padding(horizontal = JournalEdge, vertical = 8.dp)) {
                        Text(state.error, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        JournalLink("Try again", "↻", Modifier.padding(top = 4.dp), onClick = onRetry)
                    }
                }
                state.doors.isEmpty() -> item("end") {
                    Text(
                        if (state.tmdb) "No recorded connections lead on from here. Step back up the chain and take another door."
                        else "Add your TMDB key (Settings → Metadata) to follow people and keywords. Without it, only Wikidata's subjects and settings lead on.",
                        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = JournalEdge, vertical = 8.dp).testTag("rabbitEnd"),
                    )
                }
                else -> state.doors.forEachIndexed { i, d -> item("door$i:${d.node.key}") { DoorRow(d) { onGo(d) } } }
            }
            item("credit") {
                Text(
                    "Connections from TMDB (credits, collections, keywords) and Wikidata (main subjects, story settings, source works). This product uses the TMDB API but is not endorsed or certified by TMDB.",
                    style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = JournalEdge, end = JournalEdge, top = 28.dp),
                )
            }
        }
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
    }
}

/** A link in the chain: why you came here (a brass line runs down the left), then where you are. */
@Composable
private fun ChainStep(step: RabbitStep, index: Int, last: Boolean, onBackTo: () -> Unit, onOpen: (Title) -> Unit, onPerson: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val brass = c.primary
    Column(
        Modifier.fillMaxWidth()
            .then(if (!last) Modifier.clickable(role = Role.Button, onClick = onBackTo) else Modifier)
            .drawBehind {
                val x = JournalEdge.toPx() + 6.dp.toPx()
                drawLine(brass.copy(alpha = 0.6f), Offset(x, 0f), Offset(x, if (last) 30.dp.toPx() else size.height), strokeWidth = 1.5.dp.toPx())
                drawCircle(brass, 5.dp.toPx(), Offset(x, 30.dp.toPx()))
            }
            .padding(start = JournalEdge + 26.dp, end = JournalEdge, top = 16.dp, bottom = 4.dp)
            .testTag("rabbitStep"),
    ) {
        Text(
            if (step.why == null) "WHERE IT STARTS" else "%02d  ·  %s".format(index, step.why.uppercase()),
            style = JournalKicker.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = c.primary, maxLines = 3,
        )
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            NodePicture(step.node, if (last) 92.dp else 56.dp)
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(step.node.label, style = if (last) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium, color = c.onBackground)
                nodeLine(step.node)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                if (last) when (val n = step.node) {
                    is RabbitNode.Film -> JournalLink("Open the film", "→", Modifier.testTag("rabbitOpen")) { onOpen(n.title) }
                    is RabbitNode.Person -> JournalLink("Their page", "→", Modifier.testTag("rabbitOpen")) { onPerson(n.id) }
                    else -> {}
                } else Text("Back to here ↑", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun DoorRow(d: RabbitDoor, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = JournalEdge, vertical = 9.dp).testTag("rabbitDoor"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NodePicture(d.node, 48.dp)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(d.node.label, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(d.why, style = Serif.copy(fontSize = 14.sp, lineHeight = 19.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text("→", color = c.primary, modifier = Modifier.padding(start = 8.dp))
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
        is RabbitNode.Person -> Avatar(n.name, n.photo, size * 0.8f)
        is RabbitNode.Collection -> Box(Modifier.width(size * 0.68f).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp)).background(c.surface), contentAlignment = Alignment.Center) {
            val first = n.collection.parts.firstOrNull()
            if (first?.poster != null) Artwork(first.poster, n.collection.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
            else Text("${n.collection.parts.size}", style = Serif.copy(fontSize = 22.sp), color = c.primary)
        }
        is RabbitNode.Topic, is RabbitNode.Tag -> Box(Modifier.size(size * 0.8f).clip(CircleShape).background(c.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Text(
                if (n is RabbitNode.Topic) (if (n.topic.setting) "⌖" else "§") else "#",
                style = Serif.copy(fontSize = (size.value * 0.36f).sp), color = c.primary,
            )
        }
    }
}
