package com.dipash.app.feature.frame

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.metadata.ExternalRating
import com.dipash.app.core.data.metadata.FrameArticle
import com.dipash.app.core.data.metadata.FrameCategory
import com.dipash.app.core.data.metadata.FrameStory
import com.dipash.app.core.data.metadata.Money
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.data.metadata.TmdbFrame
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ErrorState
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.JournalEdge
import com.dipash.app.core.design.components.fadeToBottom
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.design.components.JournalLink
import com.dipash.app.core.design.components.Shimmer
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.discover.BrowseSpec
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
    /** TMDB's pictures, companies, money, keywords, making-of clips and reviews (with a TMDB key). */
    val tmdb: TmdbFrame? = null,
    /** From the title page: crew with photos, the collection. */
    val extras: TmdbExtras? = null,
    /** From the title page: the scores it shows (MDBList, IMDb, TMDB). */
    val ratings: List<ExternalRating> = emptyList(),
    val links: List<FrameLink> = emptyList(),
    /** The composer for the music card, with a photo found wherever there is one (see FrameViewModel.composer). */
    val composer: Person? = null,
    /** The director's films counted from TMDB (Director's Signature), with a TMDB key. */
    val signature: com.dipash.app.core.data.metadata.DirectorSignature? = null,
    /** Finished, or 90% played: After the Credits may open (still behind a spoiler tap). */
    val watched: Boolean = false,
)

/** Who the music card is about, before looking for a photo: TMDB credits first, then the crew row, then Wikidata (id or 0). */
fun composerOf(t: TmdbFrame?, extras: TmdbExtras?, wd: com.dipash.app.core.data.metadata.FramePerson?): Person? =
    t?.composers?.firstOrNull()
        ?: extras?.crew?.firstOrNull { it.role?.contains("Composer") == true || it.role == "Music" }
        ?: wd?.let { Person(it.tmdbId ?: 0, it.name, "Music", it.image) }

/** The credit's own picture, else the person's TMDB profile (asked once, by id), else the matching Commons photo. */
suspend fun composerPhoto(base: Person, wd: com.dipash.app.core.data.metadata.FramePerson?, profile: suspend (Int) -> String?): String? =
    base.photo
        ?: (if (base.id > 0) profile(base.id) else null)
        ?: wd?.takeIf { it.name.equals(base.name, ignoreCase = true) || (it.tmdbId != null && it.tmdbId == base.id) }?.image

/** What the title page hands over when it opens Beyond the Frame: the film, its TMDB extras and its scores. */
object FrameHandoff {
    @Volatile var title: Title? = null
    @Volatile var extras: TmdbExtras? = null
    @Volatile var ratings: List<ExternalRating> = emptyList()
    @Volatile var watched: Boolean = false
}

class FrameViewModel(
    private val frame: com.dipash.app.core.data.metadata.BeyondTheFrame,
    private val tmdb: com.dipash.app.core.data.metadata.Tmdb?,
    private val imdbId: String,
    private val title: Title?,
    private val extras: TmdbExtras?,
    ratings: List<ExternalRating> = emptyList(),
    watched: Boolean = false,
) : ViewModel() {
    private val _state = MutableStateFlow(FrameUi(extras = extras, ratings = ratings, watched = watched))
    val state: StateFlow<FrameUi> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            val a = runCatching { frame.load(imdbId) }
            _state.value = _state.value.copy(loading = false, article = a.getOrNull(), error = a.exceptionOrNull()?.message)
            resolveComposer()
        }
        viewModelScope.launch {
            val api = tmdb?.takeIf { it.isConnected } ?: return@launch
            val type = title?.type ?: TitleType.Movie
            val id = extras?.tmdbId ?: runCatching { api.findByImdb(type, imdbId) }.getOrNull() ?: return@launch
            runCatching { api.frame(type, id) }.getOrNull()?.let { _state.value = _state.value.copy(tmdb = it) }
            resolveComposer()
        }
        viewModelScope.launch { _state.value = _state.value.copy(links = links()) }
        viewModelScope.launch {
            val api = tmdb?.takeIf { it.isConnected } ?: return@launch
            val d = extras?.crew?.firstOrNull { it.role == "Director" } ?: return@launch
            runCatching { api.directorSignature(d.id, d.name, full = true) }.getOrNull()?.let { _state.value = _state.value.copy(signature = it) }
        }
    }

    /**
     * The music card's composer: TMDB's full credits (any of its job names), else the title page's crew, else Wikidata.
     * When the credit has no picture, the person's own TMDB profile is asked once, then the Commons photo is used.
     */
    private suspend fun resolveComposer() {
        val api = tmdb?.takeIf { it.isConnected }
        val wd = _state.value.article?.facts?.composers?.firstOrNull()
        val base = composerOf(_state.value.tmdb, extras, wd) ?: return
        val photo = composerPhoto(base, wd) { id -> runCatching { api?.person(id)?.photo }.getOrNull() }
        _state.value = _state.value.copy(composer = base.copy(photo = photo))
    }

    /** Real connections only: the same director, the same composer (TMDB credits). The collection has its own block. */
    private suspend fun links(): List<FrameLink> {
        val ex = extras ?: return emptyList()
        val self = com.dipash.app.core.data.metadata.Connections.key(if (title?.type == TitleType.Series) "tv" else "movie", ex.tmdbId)
        val out = ArrayList<FrameLink>()
        val seen = HashSet<String>().apply { add(self); ex.collection?.parts?.forEach { p -> com.dipash.app.core.data.metadata.Tmdb.parseTitleId(p.id)?.let { add(com.dipash.app.core.data.metadata.Connections.key("movie", it.second)) } } }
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
 * Beyond the Frame: a film's other story as a picture-led magazine feature. Words are the film's own Wikipedia article
 * (an opening line, the rest in place, each linked to its section); pictures and facts come from TMDB, Wikidata,
 * Wikimedia Commons, Open Library and the Cover Art Archive. Everything that looks tappable opens something real.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BeyondTheFrameContent(
    title: Title?,
    state: FrameUi,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (Title) -> Unit,
    onRetry: () -> Unit,
    onPerson: (Int) -> Unit = {},
    onBrowse: (BrowseSpec) -> Unit = {},
    onRabbitHole: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val a = state.article
    val t = state.tmdb
    val uri = LocalUriHandler.current
    val openUrl: (String) -> Unit = { u -> runCatching { uri.openUri(u) } }
    // The first address something on the phone can open (an app's own address, else the web one).
    val openFirst: (List<String>) -> Unit = { list -> list.firstOrNull { u -> runCatching { uri.openUri(u) }.isSuccess } }
    fun section(anchor: String?) = a?.articleUrl?.let { u -> if (anchor != null) "$u#$anchor" else u }
    val name = title?.name ?: a?.articleTitle.orEmpty()
    val stills = (t?.backdrops.orEmpty().ifEmpty { listOfNotNull(title?.background) })
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // The film's colours drifting slowly behind the page (quiet on dark pages, pale pools on light ones).
    val wash = com.dipash.app.core.design.components.rememberArtworkGlow(stills.firstOrNull() ?: title?.poster)
    com.dipash.app.core.design.components.GlowInk(wash) {
    // The colours as GlowInk leaves them (quieter words lean toward the main text over a glow).
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(c.background)) {
        com.dipash.app.core.design.components.AmbientGlow(wash, moving = !list.isScrollInProgress, editorial = true)
        LazyColumn(Modifier.fillMaxSize().testTag("beyondTheFrame"), state = list, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 40.dp)) {
            item("hero") { Hero(name, stills.firstOrNull() ?: title?.poster, a) }
            when {
                state.loading && a == null -> item("loading") {
                    Column(Modifier.padding(JournalEdge)) { repeat(5) { Shimmer(Modifier.fillMaxWidth().height(14.dp)); Spacer(Modifier.height(10.dp)) } }
                }
                a == null && state.error != null -> item("error") { ErrorState(state.error, onRetry) }
                a == null || !a.worthShowing -> item("none") {
                    Text(
                        "There isn't enough reliable material about this film yet. Beyond the Frame only shows what its Wikipedia article, Wikidata and TMDB really say.",
                        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(JournalEdge),
                    )
                }
                else -> {
                    val f = a.facts
                    val story = a.stories.associateBy { it.category }
                    val used = HashSet<FrameCategory>()
                    fun take(cat: FrameCategory) = story[cat]?.also { used += cat }
                    var still = 1
                    fun nextStill(): String? = stills.getOrNull(still++)
                    // Numbered chapters: "01 / HOW IT WAS MADE", in the order they appear.
                    var chapter = 0
                    fun numbered(key: String, content: @Composable () -> Unit) {
                        val n = ++chapter
                        item(key) { CompositionLocalProvider(LocalChapter provides n) { content() } }
                    }
                    val selfTmdb = state.extras?.tmdbId
                    val after = afterTheCredits(a, story[FrameCategory.Legacy]?.anchor)
                    // Interpretations can give the ending away, so with After the Credits they live only there.
                    if (after != null && after.interpretations.isNotEmpty()) used += FrameCategory.LookAgain
                    item("contents") { Contents(a.stories.filter { it.category !in used }.map { it.category.title } + listOfNotNull("After the credits".takeIf { after != null })) }
                    (take(FrameCategory.BehindTheScenes) ?: a.stories.first().also { used += it.category }).let { s ->
                        numbered("lead") { Lead(s, section(s.anchor), openUrl) }
                    }
                    nextStill()?.let { img -> item("still1") { FullBleed(img, "From $name · TMDB") } }
                    val budget = t?.budget?.let { Money(it.toDouble(), "USD") to "TMDB" } ?: f.budget?.let { it to "Wikidata" }
                    val gross = t?.revenue?.let { Money(it.toDouble(), "USD") to "TMDB" } ?: f.boxOffice?.let { it to "Wikidata" }
                    if (budget != null || gross != null) numbered("money") {
                        MoneySpread(budget, gross, t?.year ?: title?.year?.take(4)?.toIntOrNull(), title?.type ?: TitleType.Movie, onBrowse)
                    }
                    val crew = state.extras?.crew.orEmpty().filter { it.photo != null || it.role != null }.distinctBy { it.id }
                    if (crew.isNotEmpty() || story[FrameCategory.People] != null) numbered("people") {
                        PeopleBlock(take(FrameCategory.People), crew, section(story[FrameCategory.People]?.anchor), openUrl, onPerson)
                    }
                    state.signature?.takeIf { it.films.size >= 2 }?.let { sig -> numbered("signature") { SignatureSpread(sig, selfTmdb, onPerson, onOpen) } }
                    val composer = state.composer ?: composerOf(t, state.extras, f.composers.firstOrNull())
                    if (story[FrameCategory.SoundAndVision] != null || f.soundtrack != null || composer != null || f.composers.isNotEmpty()) numbered("sound") {
                        SoundBlock(
                            take(FrameCategory.SoundAndVision), section(story[FrameCategory.SoundAndVision]?.anchor), composer, f,
                            com.dipash.app.core.data.metadata.FrameParsing.listenLinks(a.listen, f.soundtrack?.name ?: "$name soundtrack"), openUrl, openFirst, onPerson,
                        )
                    }
                    nextStill()?.let { img -> item("still2") { FullBleed(img, "From $name · TMDB") } }
                    if (f.basedOn.isNotEmpty()) numbered("book") { BookBlock(f.basedOn.first(), openUrl, onPerson) }
                    if (f.places.isNotEmpty() || story[FrameCategory.WorldOfTheFilm] != null) numbered("world") {
                        WorldBlock(take(FrameCategory.WorldOfTheFilm), section(story[FrameCategory.WorldOfTheFilm]?.anchor), f.places, openUrl)
                    }
                    val timeline = com.dipash.app.core.data.metadata.Timeline.build(a, state.extras?.releases.orEmpty()) { i -> stills.drop(1).takeIf { it.isNotEmpty() }?.let { it[i % it.size] } }
                    if (timeline.isNotEmpty()) numbered("timeline") { TimelineBlock(timeline, a, ::section, openUrl) }
                    listOf(FrameCategory.FactOrFiction, FrameCategory.HiddenInPlainSight, FrameCategory.LookAgain).forEachIndexed { i, cat ->
                        if (cat !in used) take(cat)?.let { s -> numbered("story$cat") { Story(s, section(s.anchor), openUrl, panel = i % 2 == 0) } }
                    }
                    if (t != null && t.makingOf.isNotEmpty()) numbered("making") { MakingOf(t.makingOf, openUrl) }
                    val momentStill = nextStill()
                    a.quote?.let { q ->
                        // The page's one full-screen photo moment: a still with the article's own quoted words over it.
                        if (momentStill != null) item("quote") {
                            PhotoMoment(momentStill, q.text, "Quoted in Wikipedia · “${q.heading}”", section(q.anchor), openUrl, Modifier.fillParentMaxHeight(0.86f).heightIn(max = 820.dp).testTag("frameQuote"))
                        } else item("quote") { PullQuote(q.text, "Quoted in Wikipedia · “${q.heading}”", section(q.anchor), openUrl, Modifier.testTag("frameQuote")) }
                    } ?: momentStill?.let { img -> item("still3") { FullBleed(img, "From $name · TMDB") } }
                    take(FrameCategory.Legacy)?.let { s -> numbered("legacy") { Story(s, section(s.anchor), openUrl, panel = false) } }
                    if (state.ratings.isNotEmpty()) numbered("verdict") { Verdict(state.ratings) }
                    t?.reviews?.firstOrNull()?.let { r ->
                        item("review") {
                            PullQuote(com.dipash.app.core.data.metadata.FrameParsing.hook(r.text), "${r.author}, reviewing on TMDB", r.url, openUrl, Modifier.testTag("frameReview"), small = true)
                        }
                    }
                    if (f.awards.isNotEmpty()) numbered("honours") { Honours(f.awards, f.nominations, openUrl) }
                    after?.let { af -> numbered("after") { AfterTheCreditsBlock(af, state.watched, name, state.extras?.collection, selfTmdb, ::section, openUrl, onOpen) } }
                    state.extras?.collection?.takeIf { it.parts.size > 1 }?.let { col -> item("collection") { CollectionBlock(col, onOpen) } }
                    if (t != null && t.companies.isNotEmpty()) numbered("companies") { Companies(t.companies, title?.type ?: TitleType.Movie, onBrowse) }
                    if (t != null && t.keywords.isNotEmpty()) numbered("keywords") { Keywords(t.keywords, title?.type ?: TitleType.Movie, onBrowse) }
                    if (state.links.isNotEmpty()) numbered("links") { IfYouLoved(state.links, onOpen) }
                    onRabbitHole?.let { go -> numbered("rabbit") { RabbitHoleTeaser(name, go) } }
                    item("credit") { Credit(a, t != null, openUrl) }
                }
            }
        }
        ReadingProgress(list, Modifier.align(Alignment.TopStart))
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
    }
    }
}

internal val Serif = TextStyle(fontFamily = SerifDisplay)
internal val Gap: Dp = 44.dp

// ---------- building blocks ----------

/** Brass kicker over a serif headline, under a thin rule. */
@Composable
internal fun Head(kicker: String, title: String, modifier: Modifier = Modifier, rule: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Column(modifier.padding(horizontal = JournalEdge)) {
        if (rule) HorizontalDivider(Modifier.padding(bottom = 16.dp), color = c.outline, thickness = 0.5.dp)
        Text(chapterPrefix() + kicker.uppercase(), style = JournalKicker, color = c.primary)
        Text(title, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, modifier = Modifier.padding(top = 6.dp))
    }
}

/** A tappable source line: "Wikipedia · Production ↗" opens that exact section. */
@Composable
internal fun SourceLink(label: String, url: String?, openUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val style = JournalKicker.copy(fontSize = 10.sp, letterSpacing = 0.8.sp)
    if (url == null) Text(label, style = style, color = c.onSurfaceVariant, modifier = modifier.padding(vertical = 6.dp))
    else Text("$label  ↗", style = style, color = c.onSurfaceVariant, modifier = modifier.clip(RoundedCornerShape(2.dp)).clickable(role = Role.Button) { openUrl(url) }.padding(vertical = 6.dp))
}

/** A story's opening line large, the rest behind "Full story", and its source. */
@Composable
internal fun StoryText(s: FrameStory, url: String?, openUrl: (String) -> Unit, dropCap: Boolean = false, big: Boolean = false) {
    val c = MaterialTheme.colorScheme
    var open by rememberSaveable(s.anchor) { mutableStateOf(false) }
    Column(Modifier.animateContentSize()) {
        val hook = s.hook
        if (dropCap && hook.length > 1) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontFamily = SerifDisplay, fontSize = 50.sp, color = c.primary)) { append(hook.first()) }
                    append(hook.drop(1))
                },
                style = Serif.copy(fontSize = 22.sp, lineHeight = 30.sp), color = c.onBackground,
            )
        } else Text(hook, style = Serif.copy(fontSize = if (big) 22.sp else 19.sp, lineHeight = if (big) 30.sp else 26.sp), color = c.onBackground)
        if (open) Text(s.text.removePrefix(hook).trim(), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp), color = c.onBackground.copy(alpha = 0.86f), modifier = Modifier.padding(top = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            if (s.hasMore) JournalLink(if (open) "Less" else "Full story", if (open) "↑" else "↓", Modifier.testTag("frameMore")) { open = !open }
            Spacer(Modifier.weight(1f))
            SourceLink("Wikipedia · ${s.heading}", url, openUrl)
        }
    }
}

/** A still across the whole width, with a small caption. */
@Composable
private fun FullBleed(img: String, caption: String) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameStill")) {
        Artwork(img, "", Modifier.fillMaxWidth().aspectRatio(16f / 9f), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        Text(caption, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = JournalEdge, top = 6.dp))
    }
}

@Composable
private fun Hero(name: String, still: String?, a: FrameArticle?) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().aspectRatio(4f / 5f)) {
        Artwork(still, name, Modifier.fillMaxSize().fadeToBottom(0.3f to 1f, 0.72f to 0.25f, 1f to 0f), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = JournalEdge, vertical = 8.dp)) {
            Text("BEYOND THE FRAME", style = JournalKicker, color = c.primary)
            Text(name, style = MaterialTheme.typography.displayMedium, color = c.onBackground, modifier = Modifier.padding(top = 8.dp))
            Text("Every film has another story.", style = Serif.copy(fontSize = 20.sp, lineHeight = 26.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** "In this issue": the chapters this film actually has. */
@Composable
private fun Contents(chapters: List<String>) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 20.dp)) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Text("IN THIS ISSUE", style = JournalKicker, color = c.primary, modifier = Modifier.padding(top = 12.dp))
        Text(chapters.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
    }
}

@Composable
private fun Lead(s: FrameStory, url: String?, openUrl: (String) -> Unit) {
    Column(Modifier.padding(top = 28.dp).testTag("frameFeature")) {
        Head(s.category.kicker, s.category.title, rule = false)
        Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 14.dp)) { StoryText(s, url, openUrl, dropCap = true) }
    }
}

/** Budget and box office as big numbers, with how many times over it earned back, and where the figures come from. */
@Composable
private fun MoneySpread(budget: Pair<Money, String>?, gross: Pair<Money, String>?, year: Int?, type: TitleType, onBrowse: (BrowseSpec) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameMoney")) {
        Head("By the numbers", "The money")
        Row(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            budget?.let { Figure("Budget", it.first.label, Modifier.weight(1f)) }
            gross?.let { Figure("Box office", it.first.label, Modifier.weight(1f)) }
        }
        val multiple = if (budget != null && gross != null && budget.first.currency == gross.first.currency && budget.first.amount > 0) gross.first.amount / budget.first.amount else null
        if (multiple != null && multiple >= 0.1) {
            Row(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 14.dp), verticalAlignment = Alignment.Bottom) {
                Text("×" + String.format(java.util.Locale.US, "%.1f", multiple), style = Serif.copy(fontSize = 54.sp, lineHeight = 56.sp), color = c.primary)
                Text(
                    if (multiple >= 1) "its budget back at the box office" else "of its budget back at the box office",
                    style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, bottom = 10.dp),
                )
            }
        }
        val sources = listOfNotNull(budget?.second, gross?.second).distinct().joinToString(" and ")
        Text("Figures from $sources", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = JournalEdge, top = 8.dp))
        if (type == TitleType.Movie && year != null) {
            JournalLink("The biggest earners of $year", "→", Modifier.padding(start = JournalEdge, top = 4.dp).testTag("frameEarners")) { onBrowse(BrowseSpec(TitleType.Movie, "earners", year.toString())) }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier) {
        Text(label.uppercase(), style = JournalKicker.copy(fontSize = 10.sp), color = c.onSurfaceVariant)
        Text(value, style = Serif.copy(fontSize = 30.sp, lineHeight = 34.sp), color = c.onBackground, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A round photo with a name and a role under it; tapping opens the person's page when there is one. */
@Composable
internal fun Face(name: String, role: String?, photo: String?, onClick: (() -> Unit)?, size: Dp = 88.dp) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.width(size + 16.dp).then(if (onClick != null) Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick) else Modifier).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(name, photo, size)
        Text(name, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        role?.let { Text(it.uppercase(), style = JournalKicker.copy(fontSize = 9.sp, letterSpacing = 1.sp), color = c.primary, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 2.dp)) }
    }
}

/** A round photo; with none, the person's initials on the accent colour, never an empty circle. */
@Composable
internal fun Avatar(name: String, photo: String?, size: Dp, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Box(modifier.size(size).clip(CircleShape).background(c.primary), contentAlignment = Alignment.Center) {
        if (photo != null) Artwork(photo, name, Modifier.fillMaxSize(), showFallbackText = false, alignment = com.dipash.app.core.design.components.FaceAlignment)
        else Text(initials(name), style = Serif.copy(fontSize = (size.value * 0.36f).sp), color = c.onPrimary, modifier = Modifier.testTag("initials"))
    }
}

/** "Dario Marianelli" → "DM"; one name → its first letter. */
fun initials(name: String): String = name.split(' ', '-').filter { it.isNotBlank() && it.first().isLetter() }
    .let { w -> if (w.size >= 2) "${w.first().first()}${w.last().first()}" else w.firstOrNull()?.take(1).orEmpty() }.uppercase()

@Composable
private fun PeopleBlock(s: FrameStory?, crew: List<Person>, url: String?, openUrl: (String) -> Unit, onPerson: (Int) -> Unit) {
    Column(Modifier.padding(top = Gap).testTag("framePeople")) {
        Head(FrameCategory.People.kicker, FrameCategory.People.title)
        if (crew.isNotEmpty()) LazyRow(Modifier.padding(top = 14.dp), contentPadding = PaddingValues(horizontal = JournalEdge - 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(crew.size) { i -> val p = crew[i]; Face(p.name, p.role?.replace("Original Music Composer", "Music")?.replace("Director of Photography", "Cinematography"), p.photo, { onPerson(p.id) }) }
        }
        s?.let { Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 16.dp)) { StoryText(it, url, openUrl) } }
    }
}

/** Music: the composer (photo, their page), the soundtrack album (Cover Art Archive, MusicBrainz) and where to listen. */
@Composable
private fun SoundBlock(
    s: FrameStory?, url: String?, composer: Person?, f: com.dipash.app.core.data.metadata.FrameFacts,
    listen: List<com.dipash.app.core.data.metadata.ListenLink>, openUrl: (String) -> Unit, openFirst: (List<String>) -> Unit, onPerson: (Int) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameSound")) {
        Head(FrameCategory.SoundAndVision.kicker, FrameCategory.SoundAndVision.title)
        Row(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 16.dp).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (composer != null) {
                val cName = composer.name
                val id = composer.id.takeIf { it > 0 }
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(c.surface)
                        .then(if (id != null) Modifier.clickable(role = Role.Button) { onPerson(id) } else Modifier).padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Avatar(cName, composer.photo, 96.dp, Modifier.testTag("frameComposerPhoto"))
                    Text("MUSIC BY", style = JournalKicker.copy(fontSize = 9.sp), color = c.primary, modifier = Modifier.padding(top = 10.dp))
                    Text(cName, style = Serif.copy(fontSize = 19.sp, lineHeight = 23.sp), color = c.onBackground, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
                    if (id != null) Text("Their films  →", style = MaterialTheme.typography.labelMedium, color = c.primary, modifier = Modifier.padding(top = 6.dp))
                }
            }
            f.soundtrack?.let { al ->
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(c.surface)
                        .then(al.page?.let { p -> Modifier.clickable(role = Role.Button) { openUrl(p) } } ?: Modifier).padding(14.dp).testTag("frameAlbum"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(96.dp).clip(RoundedCornerShape(3.dp)).background(c.surfaceVariant)) { Artwork(al.cover, al.name, Modifier.fillMaxSize()) }
                    Text("THE SOUNDTRACK", style = JournalKicker.copy(fontSize = 9.sp), color = c.primary, modifier = Modifier.padding(top = 10.dp))
                    Text(al.name, style = Serif.copy(fontSize = 17.sp, lineHeight = 21.sp), color = c.onBackground, maxLines = 3, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
                    al.year?.let { Text(it.toString(), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant) }
                    if (al.page != null) Text("MusicBrainz  ↗", style = MaterialTheme.typography.labelMedium, color = c.primary, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        // Exact album pages when MusicBrainz or Apple's search found them; otherwise a search, and the label says so.
        Row(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("LISTEN", style = JournalKicker.copy(fontSize = 10.sp), color = c.onSurfaceVariant)
            listen.forEach { l -> JournalLink(l.label, "↗", Modifier.testTag("listen:${l.label}")) { openFirst(l.uris) } }
        }
        s?.let { Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 10.dp)) { StoryText(it, url, openUrl) } }
    }
}

/** The book (or other work) it's based on: cover, author, year; opens Open Library or the work's Wikipedia page. */
@Composable
private fun BookBlock(w: com.dipash.app.core.data.metadata.FrameWork, openUrl: (String) -> Unit, onPerson: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val target = w.openLibraryUrl ?: w.wiki
    Column(Modifier.padding(top = Gap).testTag("frameBook")) {
        Head("From the page", "Based on")
        Row(
            Modifier.padding(start = JournalEdge, end = JournalEdge, top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(c.surface)
                .then(if (target != null) Modifier.clickable(role = Role.Button) { openUrl(target) } else Modifier).padding(14.dp),
        ) {
            Box(Modifier.width(104.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp)).background(c.surfaceVariant)) {
                Artwork(w.cover ?: w.image, w.name, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(w.name, style = Serif.copy(fontSize = 22.sp, lineHeight = 27.sp), color = c.onBackground)
                val by = w.authors.joinToString(", ") { it.name }
                if (by.isNotEmpty()) Text("by $by", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                w.year?.let { Text("First published $it", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
                if (target != null) Text(if (w.openLibraryUrl != null) "Open Library  ↗" else "Wikipedia  ↗", style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.padding(top = 10.dp))
            }
        }
        val authors = w.authors.filter { it.image != null || it.tmdbId != null }
        if (authors.isNotEmpty()) LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = JournalEdge - 8.dp)) {
            items(authors.size) { i -> val p = authors[i]; Face(p.name, "Author", p.image, p.tmdbId?.let { id -> { onPerson(id) } }, size = 64.dp) }
        }
    }
}

/** Where it was filmed: a card per place with its photo and flag; tapping opens the maps app there. */
@Composable
private fun WorldBlock(s: FrameStory?, url: String?, places: List<com.dipash.app.core.data.metadata.FramePlace>, openUrl: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameWorld")) {
        Head(FrameCategory.WorldOfTheFilm.kicker, FrameCategory.WorldOfTheFilm.title)
        if (places.isNotEmpty()) LazyRow(Modifier.padding(top = 16.dp), contentPadding = PaddingValues(horizontal = JournalEdge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(places.size) { i ->
                val p = places[i]
                val target = p.geo ?: p.wiki
                Column(Modifier.width(220.dp).then(if (target != null) Modifier.clickable(role = Role.Button) { openUrl(target) } else Modifier).testTag("framePlace")) {
                    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(4.dp)).background(c.surface)) {
                        if (p.image != null) Artwork(p.image, p.name, Modifier.fillMaxSize())
                        else Text(p.flag ?: "", style = TextStyle(fontSize = 48.sp), modifier = Modifier.align(Alignment.Center))
                    }
                    Text(listOfNotNull(p.flag, p.name).joinToString("  "), style = Serif.copy(fontSize = 18.sp, lineHeight = 22.sp), color = c.onBackground, maxLines = 2, modifier = Modifier.padding(top = 8.dp))
                    Text(if (p.geo != null) "Open in Maps  ↗" else if (p.wiki != null) "Wikipedia  ↗" else "", style = MaterialTheme.typography.labelMedium, color = c.primary)
                    if (p.image != null) Text("Photo: Wikimedia Commons", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.7f))
                }
            }
        }
        s?.let { Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 16.dp)) { StoryText(it, url, openUrl) } }
    }
}

/** A further chapter. Alternate ones sit on a panel so the page doesn't repeat one shape. */
@Composable
private fun Story(s: FrameStory, url: String?, openUrl: (String) -> Unit, panel: Boolean) {
    val c = MaterialTheme.colorScheme
    val inner = @Composable {
        Text(chapterPrefix() + s.category.kicker.uppercase(), style = JournalKicker, color = c.primary)
        Text(s.category.title, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
        if (s.category == FrameCategory.LookAgain) {
            Text(
                "An interpretation from critics and writers, as the article reports it; not confirmed by the filmmakers.",
                style = MaterialTheme.typography.bodySmall, color = c.primary.copy(alpha = 0.9f), modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        StoryText(s, url, openUrl)
    }
    if (panel) Column(Modifier.padding(top = Gap).fillMaxWidth().background(c.surface).padding(horizontal = JournalEdge, vertical = 26.dp).testTag("frameStory:${s.category.name}")) { inner() }
    else Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = Gap).testTag("frameStory:${s.category.name}")) {
        HorizontalDivider(Modifier.padding(bottom = 16.dp), color = c.outline, thickness = 0.5.dp)
        inner()
    }
}

/** Featurettes and behind-the-scenes clips (TMDB), opening on YouTube. */
@Composable
private fun MakingOf(clips: List<com.dipash.app.core.data.metadata.TmdbMakingOf>, openUrl: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameMaking")) {
        Head("On set", "Watch the making-of")
        LazyRow(Modifier.padding(top = 16.dp), contentPadding = PaddingValues(horizontal = JournalEdge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(clips.size) { i ->
                val v = clips[i]
                Column(Modifier.width(250.dp).clickable(role = Role.Button) { openUrl(v.url) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(4.dp))) {
                        Artwork(v.thumbnail, v.name, Modifier.fillMaxSize())
                        Box(Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.PlayArrow, "Play on YouTube", tint = Color.White)
                        }
                    }
                    Text(v.name, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    Text("${v.type} · YouTube  ↗", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                }
            }
        }
    }
}

/** Words set large beside a brass rule, credited and linked to where they appear. */
@Composable
internal fun PullQuote(text: String, credit: String, url: String?, openUrl: (String) -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Column(modifier.padding(start = JournalEdge, end = JournalEdge, top = Gap)) {
        Text("“", style = Serif.copy(fontSize = 72.sp, lineHeight = 60.sp), color = c.primary)
        Text(text, style = Serif.copy(fontSize = if (small) 21.sp else 26.sp, lineHeight = if (small) 29.sp else 34.sp), color = c.onBackground)
        SourceLink("— $credit", url, openUrl, Modifier.padding(top = 8.dp))
    }
}

/** The scores the title page shows, as big numbers. */
@Composable
private fun Verdict(ratings: List<ExternalRating>) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameVerdict")) {
        Head("The verdict", "What audiences and critics say")
        Row(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ratings.take(4).forEach { r ->
                Column(Modifier.weight(1f)) {
                    Text(r.display, style = Serif.copy(fontSize = 30.sp, lineHeight = 34.sp), color = c.onBackground)
                    Text(r.source.label.uppercase(), style = JournalKicker.copy(fontSize = 9.sp), color = c.onSurfaceVariant)
                }
            }
        }
    }
}

/** Awards won, numbered, with year and ceremony; each opens its Wikipedia page. */
@Composable
private fun Honours(awards: List<com.dipash.app.core.data.metadata.FrameAward>, nominations: Int, openUrl: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameHonours")) {
        Head("The honours", if (nominations > 0) "${awards.size} won, $nominations nominated" else "${awards.size} won")
        Column(Modifier.padding(top = 10.dp)) {
            awards.take(10).forEachIndexed { i, aw ->
                Row(
                    Modifier.fillMaxWidth().then(if (aw.wiki != null) Modifier.clickable(role = Role.Button) { openUrl(aw.wiki) } else Modifier).padding(horizontal = JournalEdge, vertical = 9.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text((i + 1).toString().padStart(2, '0'), style = Serif.copy(fontSize = 22.sp), color = c.primary, modifier = Modifier.width(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(aw.name, style = MaterialTheme.typography.bodyLarge, color = c.onBackground)
                        val line = listOfNotNull(aw.ceremony, aw.year?.toString()).joinToString(" · ")
                        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    if (aw.wiki != null) Text("↗", style = MaterialTheme.typography.bodyMedium, color = c.primary, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        if (awards.size > 10) Text("and ${awards.size - 10} more", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = JournalEdge + 44.dp))
        Text("From Wikidata", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = JournalEdge, top = 6.dp))
    }
}

/** The film's collection: its artwork and the films in order, each opening its page. */
@Composable
private fun CollectionBlock(col: com.dipash.app.core.data.metadata.TitleCollection, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameCollection")) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 7f)) {
            Artwork(col.backdrop, col.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.2f to Color.Transparent, 1f to c.background)))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = JournalEdge)) {
                Text("THE SERIES", style = JournalKicker, color = c.primary)
                Text(col.name, style = MaterialTheme.typography.headlineMedium, color = c.onBackground)
            }
        }
        LazyRow(Modifier.padding(top = 14.dp), contentPadding = PaddingValues(horizontal = JournalEdge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(col.parts.size) { i ->
                val p = col.parts[i]
                Column(Modifier.width(112.dp).clickable(role = Role.Button) { onOpen(p) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp))) { Artwork(p.poster, p.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER) }
                    Text("${(i + 1).toString().padStart(2, '0')}  ${p.year?.take(4).orEmpty()}", style = JournalKicker.copy(fontSize = 10.sp), color = c.primary, modifier = Modifier.padding(top = 6.dp))
                    Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Production companies as a logo wall (logos sit on light tiles so they read on any theme); each opens their films. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Companies(list: List<com.dipash.app.core.data.metadata.TmdbCompany>, type: TitleType, onBrowse: (BrowseSpec) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameCompanies")) {
        Head("Made by", "The studios")
        FlowRow(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.take(8).forEach { co ->
                Box(
                    Modifier.width(150.dp).height(72.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFF4F1EA)).border(0.5.dp, c.outline, RoundedCornerShape(4.dp))
                        .clickable(role = Role.Button) { onBrowse(BrowseSpec(type, "company", "${co.id}|${co.name}")) }.padding(12.dp).testTag("frameCompany"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (co.logo != null) Artwork(co.logo, co.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Text(co.name, style = MaterialTheme.typography.labelLarge, color = Color(0xFF2A2420), maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Text("Tap a studio for its other films · TMDB", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = JournalEdge, top = 8.dp))
    }
}

/** TMDB keywords as chips; each opens Discover for that keyword. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Keywords(list: List<com.dipash.app.core.data.metadata.Keyword>, type: TitleType, onBrowse: (BrowseSpec) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameKeywords")) {
        Head("Discover more", "In the same vein")
        FlowRow(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            list.take(14).forEach { k ->
                Text(
                    k.name, style = MaterialTheme.typography.labelLarge, color = c.onBackground,
                    modifier = Modifier.clip(RoundedCornerShape(2.dp)).border(0.5.dp, c.primary.copy(alpha = 0.6f), RoundedCornerShape(2.dp))
                        .clickable(role = Role.Button) { onBrowse(BrowseSpec(type, "keyword", "${k.id}|${k.name}")) }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** "If you loved this…": films linked by something real (the same director or composer). */
@Composable
private fun IfYouLoved(links: List<FrameLink>, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameLinks")) {
        Head("If you loved this", "Where to go next")
        LazyRow(Modifier.padding(top = 16.dp), contentPadding = PaddingValues(horizontal = JournalEdge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(links.size) { i ->
                val l = links[i]
                Column(Modifier.width(132.dp).clickable(role = Role.Button) { onOpen(l.title) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp))) { Artwork(l.title.poster, l.title.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER) }
                    Text(l.title.name, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    Text(l.reason, style = MaterialTheme.typography.labelSmall, color = c.primary, maxLines = 2)
                }
            }
        }
    }
}

/** Where everything came from, with each source's licence or notice, and links. */
@Composable
private fun Credit(a: FrameArticle, tmdb: Boolean, openUrl: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 52.dp).testTag("frameCredit")) {
        HorizontalDivider(Modifier.padding(bottom = 14.dp), color = c.outline, thickness = 0.5.dp)
        Text("SOURCES", style = JournalKicker, color = c.primary)
        val lines = listOfNotNull(
            a.articleTitle?.let { "Text: the Wikipedia article “$it” (CC BY-SA 4.0), quoted and trimmed at sentence ends." },
            "Facts: Wikidata (CC0). Place, author and composer photos: Wikimedia Commons, under each file's own licence.",
            if (a.facts.basedOn.any { it.cover != null }) "Book cover: Open Library." else null,
            if (a.facts.soundtrack?.cover != null) "Album art: Cover Art Archive and MusicBrainz." else null,
            if (tmdb) "Pictures, studios, figures, keywords, clips and reviews: TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB." else null,
        )
        lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
        a.articleUrl?.let { u -> JournalLink("Read the whole article on Wikipedia", "↗", Modifier.padding(top = 6.dp)) { openUrl(u) } }
    }
}

/**
 * A thin brass line along the top that grows as the page is read. It is drawn from the list position in the draw
 * phase only, so scrolling never recomposes the page for it.
 */
@Composable
internal fun ReadingProgress(list: androidx.compose.foundation.lazy.LazyListState, modifier: Modifier = Modifier) {
    val brass = MaterialTheme.colorScheme.primary
    val progress = androidx.compose.runtime.remember(list) {
        androidx.compose.runtime.derivedStateOf {
            val info = list.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            if (total == 0 || visible.isEmpty()) 0f
            else if (!list.canScrollForward) 1f
            else {
                val first = visible.first()
                val within = if (first.size > 0) list.firstVisibleItemScrollOffset.toFloat() / first.size else 0f
                ((list.firstVisibleItemIndex + within) / (total - visible.size + 1).coerceAtLeast(1)).coerceIn(0f, 1f)
            }
        }
    }
    Box(
        modifier.fillMaxWidth().statusBarsPadding().height(2.dp).testTag("frameProgress").drawBehind {
            val p = progress.value
            if (p > 0f) drawRect(brass, size = androidx.compose.ui.geometry.Size(size.width * p, size.height))
        },
    )
}

/** The way into the Rabbit Hole (part of the Universe Navigator) from the end of the issue. */
@Composable
private fun RabbitHoleTeaser(name: String, onGo: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).fillMaxWidth().clickable(role = Role.Button, onClick = onGo).testTag("frameRabbitHole")) {
        Head("Keep going", "Down the rabbit hole")
        Text(
            "From $name to its makers, to their other films, to what those films are about, one real connection at a time.",
            style = Serif.copy(fontSize = 19.sp, lineHeight = 26.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(start = JournalEdge, end = JournalEdge, top = 10.dp),
        )
        JournalLink("Start with $name", "→", Modifier.padding(start = JournalEdge, top = 4.dp), onClick = onGo)
    }
}
