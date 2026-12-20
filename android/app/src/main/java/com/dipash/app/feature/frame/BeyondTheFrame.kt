package com.dipash.app.feature.frame

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.metadata.FrameArticle
import com.dipash.app.core.data.metadata.FrameCategory
import com.dipash.app.core.data.metadata.FrameStory
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ErrorState
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.JournalEdge
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.design.components.JournalLink
import com.dipash.app.core.design.components.Shimmer
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A film worth seeing next, with the real reason it's here ("Also directed by …", "Part of …"). */
data class FrameLink(val title: Title, val reason: String)

data class FrameUi(
    val loading: Boolean = true,
    val article: FrameArticle? = null,
    val error: String? = null,
    val links: List<FrameLink> = emptyList(),
)

/** What the title page hands over when it opens Beyond the Frame: the film and its TMDB extras (for real connections). */
object FrameHandoff {
    @Volatile var title: Title? = null
    @Volatile var extras: TmdbExtras? = null
}

class FrameViewModel(
    private val frame: com.dipash.app.core.data.metadata.BeyondTheFrame,
    private val tmdb: com.dipash.app.core.data.metadata.Tmdb?,
    private val imdbId: String,
    private val title: Title?,
    private val extras: TmdbExtras?,
) : ViewModel() {
    private val _state = MutableStateFlow(FrameUi())
    val state: StateFlow<FrameUi> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            val a = runCatching { frame.load(imdbId) }
            _state.value = _state.value.copy(loading = false, article = a.getOrNull(), error = a.exceptionOrNull()?.message)
        }
        viewModelScope.launch { _state.value = _state.value.copy(links = links()) }
    }

    /** Real connections only: the same collection, the same director, the same composer (TMDB credits). */
    private suspend fun links(): List<FrameLink> {
        val ex = extras ?: return emptyList()
        val self = com.dipash.app.core.data.metadata.Connections.key(if (title?.type == TitleType.Series) "tv" else "movie", ex.tmdbId)
        val out = ArrayList<FrameLink>()
        val seen = HashSet<String>().apply { add(self) }
        ex.collection?.let { col -> col.parts.filter { it.name != title?.name }.take(4).forEach { out += FrameLink(it, "Part of ${col.name}"); seen += it.id } }
        val api = tmdb?.takeIf { it.isConnected } ?: return out
        suspend fun by(job: String, words: String) {
            val p = ex.crew.firstOrNull { it.role?.contains(job) == true } ?: return
            val credits = runCatching { api.combinedCredits(p.id) }.getOrNull() ?: return
            credits.filter { it.role?.contains(job) == true && it.key !in seen && it.voteCount >= 50 }
                .sortedByDescending { it.popularity }.take(3)
                .forEach { seen += it.key; out += FrameLink(it.toTitle(), "$words ${p.name}") }
        }
        by("Director", "Also directed by")
        by("Original Music Composer", "Also scored by")
        return out
    }
}

/**
 * Beyond the Frame: a film's other story, laid out like a magazine feature. Every word is the film's own Wikipedia
 * article (quoted or trimmed at a sentence end, linked to its section) or a Wikidata fact; categories with nothing
 * real aren't shown. "Look again" is marked as a reading, not a confirmed fact.
 */
@Composable
fun BeyondTheFrameContent(
    title: Title?,
    state: FrameUi,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (Title) -> Unit,
    onRetry: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val a = state.article
    val uri = LocalUriHandler.current
    fun open(anchor: String?) { a?.articleUrl?.let { u -> runCatching { uri.openUri(if (anchor != null) "$u#$anchor" else u) } } }
    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize().testTag("beyondTheFrame"), contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 40.dp)) {
            item("hero") { Hero(title, a) }
            when {
                state.loading && a == null -> item("loading") {
                    Column(Modifier.padding(JournalEdge)) { repeat(5) { Shimmer(Modifier.fillMaxWidth().height(14.dp)); Spacer(Modifier.height(10.dp)) } }
                }
                a == null && state.error != null -> item("error") { ErrorState(state.error, onRetry) }
                a == null || !a.worthShowing -> item("none") {
                    Text(
                        "There isn't enough reliable material about this film yet. Beyond the Frame only shows what its Wikipedia article and Wikidata really say.",
                        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(JournalEdge),
                    )
                }
                else -> {
                    val stories = a.stories
                    stories.firstOrNull()?.let { s -> item("feature") { Feature(s) { open(s.anchor) } } }
                    val cards = a.factCards
                    if (cards.size >= 2) item("facts") { FactCards(cards) }
                    a.quote?.let { q -> item("quote") { PullQuote(q) { open(q.anchor) } } }
                    stories.drop(1).forEachIndexed { i, s -> item("story$i") { Story(s, wide = i % 2 == 1) { open(s.anchor) } } }
                    if (a.facts.awards.isNotEmpty()) item("honours") { Honours(a.facts.awards, a.facts.nominations) }
                    if (state.links.isNotEmpty()) item("links") { IfYouLoved(state.links, onOpen) }
                    item("credit") { Credit(a) { open(null) } }
                }
            }
        }
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
    }
}

private val Serif = TextStyle(fontFamily = SerifDisplay)

@Composable
private fun Hero(title: Title?, a: FrameArticle?) {
    val c = MaterialTheme.colorScheme
    Column {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 11f)) {
            Artwork(title?.background ?: title?.poster, title?.name ?: "", Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to c.background)))
        }
        Column(Modifier.padding(horizontal = JournalEdge)) {
            Text("BEYOND THE FRAME", style = JournalKicker, color = c.primary)
            Text(title?.name ?: a?.articleTitle.orEmpty(), style = MaterialTheme.typography.displayMedium, color = c.onBackground, modifier = Modifier.padding(top = 8.dp))
            Text("Every film has another story.", style = Serif.copy(fontSize = 20.sp, lineHeight = 26.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            HorizontalDivider(Modifier.padding(top = 22.dp), color = c.outline, thickness = 0.5.dp)
        }
    }
}

/** Where a passage came from: "From the article's “Casting” section". */
@Composable
private fun Source(s: FrameStory) {
    Text(
        "From Wikipedia · “${s.heading}”", style = JournalKicker.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), modifier = Modifier.padding(top = 10.dp),
    )
}

/** The lead story, large: the category in brass, its title in the display face, the passage with a drop of space. */
@Composable
private fun Feature(s: FrameStory, onMore: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 26.dp).testTag("frameFeature")) {
        Text(s.category.kicker.uppercase(), style = JournalKicker, color = c.primary)
        Text(s.category.title, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, modifier = Modifier.padding(top = 6.dp))
        Text(s.text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp), color = c.onBackground.copy(alpha = 0.9f), modifier = Modifier.padding(top = 14.dp))
        Source(s)
        JournalLink("Continue on Wikipedia", "→", Modifier.padding(top = 2.dp), onClick = onMore)
    }
}

/** Real Wikidata facts as small cards, two side by side. */
@Composable
private fun FactCards(cards: List<Pair<String, String>>) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 34.dp).testTag("frameFacts"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("BY THE NUMBERS", style = JournalKicker, color = c.primary, modifier = Modifier.padding(bottom = 4.dp))
        cards.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(c.surface).padding(14.dp)) {
                        Text(label.uppercase(), style = JournalKicker.copy(fontSize = 10.sp), color = c.onSurfaceVariant)
                        Text(value, style = Serif.copy(fontSize = 21.sp, lineHeight = 26.sp), color = c.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text("Facts from Wikidata", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.7f))
    }
}

/** A critic's words, as the article quotes them, set large beside a brass rule. */
@Composable
private fun PullQuote(q: FrameStory, onMore: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 40.dp).testTag("frameQuote")) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(c.primary))
            Text(q.text, style = Serif.copy(fontSize = 24.sp, lineHeight = 32.sp), color = c.onBackground, modifier = Modifier.padding(start = 16.dp))
        }
        Row(Modifier.padding(start = 18.dp)) { Source(q) }
    }
}

/** A further story. Every other one sits on a faint panel so the page doesn't repeat one shape. */
@Composable
private fun Story(s: FrameStory, wide: Boolean, onMore: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val inner = @Composable {
        Text(s.category.kicker.uppercase(), style = JournalKicker, color = c.primary)
        Text(s.category.title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(top = 6.dp))
        if (s.category == FrameCategory.LookAgain) {
            Text(
                "An interpretation from critics and writers, as the article reports it; not confirmed by the filmmakers.",
                style = MaterialTheme.typography.bodySmall, color = c.primary.copy(alpha = 0.9f), modifier = Modifier.padding(top = 6.dp),
            )
        }
        Text(s.text, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp), color = c.onBackground.copy(alpha = 0.88f), modifier = Modifier.padding(top = 12.dp))
        Source(s)
        JournalLink("Continue on Wikipedia", "→", Modifier.padding(top = 2.dp), onClick = onMore)
    }
    if (wide) Column(Modifier.padding(top = 36.dp).fillMaxWidth().background(c.surface).padding(horizontal = JournalEdge, vertical = 24.dp).testTag("frameStory:${s.category.name}")) { inner() }
    else Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 40.dp).testTag("frameStory:${s.category.name}")) {
        HorizontalDivider(Modifier.padding(bottom = 18.dp), color = c.outline, thickness = 0.5.dp)
        inner()
    }
}

/** Awards won, numbered like a magazine's list, with how many nominations in all. */
@Composable
private fun Honours(awards: List<String>, nominations: Int) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 40.dp).testTag("frameHonours")) {
        HorizontalDivider(Modifier.padding(bottom = 18.dp), color = c.outline, thickness = 0.5.dp)
        Text("THE HONOURS", style = JournalKicker, color = c.primary)
        Text(
            if (nominations > 0) "${awards.size} won, $nominations nominated" else "${awards.size} won",
            style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
        )
        awards.take(8).forEachIndexed { i, name ->
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
                Text((i + 1).toString().padStart(2, '0'), style = Serif.copy(fontSize = 18.sp), color = c.primary, modifier = Modifier.width(36.dp))
                Text(name, style = MaterialTheme.typography.bodyLarge, color = c.onBackground)
            }
        }
        if (awards.size > 8) Text("and ${awards.size - 8} more", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 36.dp))
    }
}

/** "If you loved this…": films linked by something real (the same director, composer or collection). */
@Composable
private fun IfYouLoved(links: List<FrameLink>, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 40.dp).testTag("frameLinks")) {
        Column(Modifier.padding(horizontal = JournalEdge)) {
            HorizontalDivider(Modifier.padding(bottom = 18.dp), color = c.outline, thickness = 0.5.dp)
            Text("IF YOU LOVED THIS", style = JournalKicker, color = c.primary)
            Text("Where to go next", style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
        }
        links.forEach { l ->
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(l.title) }.padding(horizontal = JournalEdge, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(56.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp))) {
                    Artwork(l.title.poster, l.title.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(l.title.name, style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp), color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(l.reason, l.title.year).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}

/** Where everything came from, with the licence the text is shared under. */
@Composable
private fun Credit(a: FrameArticle, onArticle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 44.dp).testTag("frameCredit")) {
        HorizontalDivider(Modifier.padding(bottom = 14.dp), color = c.outline, thickness = 0.5.dp)
        Text(
            listOfNotNull(
                a.articleTitle?.let { "Text from the Wikipedia article “$it”, shared under CC BY-SA 4.0 and trimmed at sentence ends." },
                "Facts from Wikidata (CC0).",
            ).joinToString(" "),
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
        )
        if (a.articleUrl != null) JournalLink("Read the whole article on Wikipedia", "→", Modifier.padding(top = 4.dp), onClick = onArticle)
    }
}
