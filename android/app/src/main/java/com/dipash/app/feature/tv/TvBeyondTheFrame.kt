package com.dipash.app.feature.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.dipash.app.core.data.metadata.DirectorSignature
import com.dipash.app.core.data.metadata.ExternalRating
import com.dipash.app.core.data.metadata.FrameArticle
import com.dipash.app.core.data.metadata.FrameAward
import com.dipash.app.core.data.metadata.FrameCategory
import com.dipash.app.core.data.metadata.FrameFacts
import com.dipash.app.core.data.metadata.FrameFilm
import com.dipash.app.core.data.metadata.FramePlace
import com.dipash.app.core.data.metadata.FrameStory
import com.dipash.app.core.data.metadata.FrameWork
import com.dipash.app.core.data.metadata.Milestone
import com.dipash.app.core.data.metadata.Money
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.data.metadata.Timeline
import com.dipash.app.core.data.metadata.TitleCollection
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.metadata.TmdbCompany
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.AmbientGlow
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.FaceAlignment
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.rememberArtworkGlow
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.discover.BrowseSpec
import com.dipash.app.feature.frame.AfterCredits
import com.dipash.app.feature.frame.FrameLink
import com.dipash.app.feature.frame.FrameUi
import com.dipash.app.feature.frame.afterTheCredits
import com.dipash.app.feature.frame.composerOf
import com.dipash.app.feature.frame.initials
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Beyond the Frame on TV (Cinema Journal): the film's other story as a picture-led magazine at 10 feet, read with the
 * remote. The same material as the phone page (the film's Wikipedia article, Wikidata, Wikimedia Commons, TMDB), in
 * the same order: every story opens with its first lines large, and "Full story" puts the whole text on the screen to
 * read with the D-pad. A TV has nowhere to open a web page, so the page has no outside links (Wikipedia, YouTube, the
 * music apps, MusicBrainz, Open Library, maps); the credit lines stay. People open their pages, films their title
 * pages, studios and keywords the TV's own lists. Blocks with nothing real are left out. One still tint, no glow.
 */
@Composable
fun TvBeyondTheFrame(
    title: Title?,
    state: FrameUi,
    onOpen: (Title) -> Unit,
    onRetry: () -> Unit,
    onPerson: (Int) -> Unit,
    onBrowse: (BrowseSpec) -> Unit,
    onRabbitHole: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val a = state.article
    val t = state.tmdb
    val name = title?.name ?: a?.filmName ?: a?.articleTitle.orEmpty()
    val stills = t?.backdrops.orEmpty().ifEmpty { listOfNotNull(title?.background) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val keys = remember { TvFocusKeys() }
    // The element the remote was on, kept with the screen: Back from a person or a film lands on it again.
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    fun Modifier.tvKey(k: String) = focusRequester(keys[k]).onFocusChanged { if (it.isFocused) saved = k }
    val keyed: (String) -> Modifier = { k -> Modifier.tvKey(k) }
    var reading by remember { mutableStateOf<TvRead?>(null) }
    val read: (TvRead) -> Unit = { reading = it }

    Box(modifier.fillMaxSize().background(c.background).testTag("tvBeyondTheFrame")) {
        AmbientGlow(rememberArtworkGlow(stills.firstOrNull() ?: title?.poster), editorial = true, moving = false)
        LazyColumn(Modifier.fillMaxSize().testTag("tvFrameList"), state = list, contentPadding = PaddingValues(bottom = 240.dp)) {
            // Where each chapter sits in the list and the key of its first element, for "In this issue".
            val chapters = ArrayList<Triple<String, Int, String>>()
            var index = 0
            fun add(key: String, content: @Composable () -> Unit) { index++; item(key) { content() } }
            add("hero") { FrameHero(name, stills.firstOrNull() ?: title?.poster) }
            when {
                state.loading && a == null -> add("loading") {
                    Column(Modifier.padding(start = TvDims.edge, top = 24.dp)) {
                        repeat(4) { i -> Box(Modifier.width(if (i == 0) 320.dp else 560.dp).height(14.dp).clip(RoundedCornerShape(3.dp)).background(c.onBackground.copy(alpha = 0.08f))); Spacer(Modifier.height(14.dp)) }
                    }
                }
                a == null && state.error != null -> add("error") {
                    Column(Modifier.padding(start = TvDims.edge, top = 24.dp)) {
                        Text(state.error, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
                        JButton("TRY AGAIN", filled = true, Modifier.tvKey("retry").padding(top = 14.dp).testTag("tvFrameRetry"), onClick = onRetry)
                    }
                }
                a == null || !a.worthShowing -> add("none") {
                    Text(
                        "There isn't enough reliable material about this film yet. Beyond the Frame only shows what its Wikipedia article, Wikidata and TMDB really say.",
                        style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, modifier = Modifier.padding(start = TvDims.edge, end = 240.dp, top = 24.dp),
                    )
                }
                else -> frameIssue(a, state, title, name, stills, keyed, read, onOpen, onPerson, onBrowse, onRabbitHole, chapters, { index }, { index++ }) { c2 ->
                    // "In this issue": the chapters this film actually has; each takes the remote to its chapter.
                    FrameContents(c2, keyed, Modifier.tvTopWhenFocused { if (list.firstVisibleItemIndex != 0 || list.firstVisibleItemScrollOffset != 0) list.animateScrollToItem(0) }) { (_, i, anchor) ->
                        scope.launch {
                            list.scrollToItem(i)
                            delay(80)
                            runCatching { keys[anchor].requestFocus() }
                        }
                    }
                }
            }
        }
        reading?.let { r -> TvReader(r) { reading = null } }
        // The first time: the first chapter of "In this issue". After Back: the element the remote left.
        LaunchedEffect(a != null, state.error != null) {
            delay(80)
            listOfNotNull(saved, "contents:0", "retry").firstOrNull { k -> keys.has(k) && runCatching { keys[k].requestFocus() }.isSuccess }
        }
        // Closing a story puts the remote back on its "Full story".
        var wasReading by remember { mutableStateOf(false) }
        LaunchedEffect(reading) {
            if (reading != null) wasReading = true
            else if (wasReading) { delay(40); saved?.let { k -> runCatching { keys[k].requestFocus() } } }
        }
    }
}

/** A story to read on the whole screen. */
internal data class TvRead(val kicker: String, val title: String, val text: String, val source: String)

/** The chapters of the issue, in order, as the phone builds them; [contents] gets the chapter list once it's known. */
private fun LazyListScope.frameIssue(
    a: FrameArticle,
    state: FrameUi,
    title: Title?,
    name: String,
    stills: List<String>,
    keyed: (String) -> Modifier,
    read: (TvRead) -> Unit,
    onOpen: (Title) -> Unit,
    onPerson: (Int) -> Unit,
    onBrowse: (BrowseSpec) -> Unit,
    onRabbitHole: (() -> Unit)?,
    chapters: ArrayList<Triple<String, Int, String>>,
    index: () -> Int,
    bump: () -> Unit,
    contents: @Composable (List<Triple<String, Int, String>>) -> Unit,
) {
    val t = state.tmdb
    val f = a.facts
    val story = a.stories.associateBy { it.category }
    val used = HashSet<FrameCategory>()
    fun take(cat: FrameCategory) = story[cat]?.also { used += cat }
    var still = 1
    fun nextStill(): String? = stills.getOrNull(still++)
    fun section(s: FrameStory) = "From the Wikipedia article" + (a.articleTitle?.let { " “$it”" } ?: "") + ", section “${s.heading}” (CC BY-SA 4.0)"
    var chapter = 0
    fun plain(key: String, content: @Composable () -> Unit) { bump(); item(key) { content() } }
    /** A numbered chapter: its place in the list and its first element are kept for "In this issue". */
    fun numbered(key: String, label: String, content: @Composable (n: Int, anchor: Modifier) -> Unit) {
        val n = ++chapter
        chapters += Triple(label, index(), "ch:$key")
        bump()
        item(key) { content(n, keyed("ch:$key")) }
    }
    val type = title?.type ?: TitleType.Movie
    val selfTmdb = state.extras?.tmdbId
    val after = afterTheCredits(a, story[FrameCategory.Legacy]?.anchor)
    if (after != null && after.interpretations.isNotEmpty()) used += FrameCategory.LookAgain
    plain("contents") { contents(chapters) }

    val lead = take(FrameCategory.BehindTheScenes) ?: a.stories.first().also { used += it.category }
    numbered("lead", lead.category.title) { n, anchor -> FrameStoryBlock(lead, n, nextStillFor(stills, 0), anchor, read, ::section, dropCap = true) }
    nextStill()?.let { img -> plain("still1") { FrameStill(img, "From $name · TMDB") } }

    val budget = t?.budget?.let { Money(it.toDouble(), "USD") to "TMDB" } ?: f.budget?.let { it to "Wikidata" }
    val gross = t?.revenue?.let { Money(it.toDouble(), "USD") to "TMDB" } ?: f.boxOffice?.let { it to "Wikidata" }
    if (budget != null || gross != null) numbered("money", "The money") { n, anchor ->
        FrameMoney(n, budget, gross, t?.year ?: title?.year?.take(4)?.toIntOrNull(), type, anchor, keyed, onBrowse)
    }
    val crew = state.extras?.crew.orEmpty().filter { it.photo != null || it.role != null }.distinctBy { it.id }
    if (crew.isNotEmpty() || story[FrameCategory.People] != null) {
        val s = take(FrameCategory.People)
        numbered("people", FrameCategory.People.title) { n, anchor -> FramePeople(n, s, crew, anchor, keyed, read, ::section, onPerson) }
    }
    state.signature?.takeIf { it.films.size >= 2 }?.let { sig ->
        numbered("signature", "Director's signature") { n, anchor -> FrameSignature(n, sig, selfTmdb, anchor, keyed, onPerson, onOpen) }
    }
    val composer = state.composer ?: composerOf(t, state.extras, f.composers.firstOrNull())
    if (story[FrameCategory.SoundAndVision] != null || f.soundtrack != null || composer != null) {
        val s = take(FrameCategory.SoundAndVision)
        numbered("sound", FrameCategory.SoundAndVision.title) { n, anchor -> FrameSound(n, s, composer, f, anchor, keyed, read, ::section, onPerson) }
    }
    nextStill()?.let { img -> plain("still2") { FrameStill(img, "From $name · TMDB") } }
    if (f.basedOn.isNotEmpty()) numbered("book", "Based on") { n, anchor -> FrameBook(n, f.basedOn.first(), anchor, keyed, onPerson) }
    if (f.places.isNotEmpty() || story[FrameCategory.WorldOfTheFilm] != null) {
        val s = take(FrameCategory.WorldOfTheFilm)
        numbered("world", FrameCategory.WorldOfTheFilm.title) { n, anchor -> FrameWorld(n, s, f.places, anchor, keyed, read, ::section) }
    }
    val timeline = Timeline.build(a, state.extras?.releases.orEmpty()) { i -> stills.drop(1).takeIf { it.isNotEmpty() }?.let { it[i % it.size] } }
    if (timeline.isNotEmpty()) numbered("timeline", "The timeline") { n, anchor -> FrameTimeline(n, timeline, a, anchor, keyed) }
    var side = 2
    listOf(FrameCategory.FactOrFiction, FrameCategory.HiddenInPlainSight, FrameCategory.LookAgain).forEach { cat ->
        if (cat !in used) take(cat)?.let { s ->
            val img = nextStillFor(stills, side++)
            numbered("story$cat", cat.title) { n, anchor -> FrameStoryBlock(s, n, img, anchor, read, ::section) }
        }
    }
    // Making-of clips are on YouTube: nowhere to open them on a TV, so they're left out here.
    val momentStill = nextStill()
    a.quote?.let { q ->
        plain("quote") { FrameQuote(momentStill, q.text, "Quoted in Wikipedia · “${q.heading}”", keyed("quote")) }
    } ?: momentStill?.let { img -> plain("still3") { FrameStill(img, "From $name · TMDB") } }
    take(FrameCategory.Legacy)?.let { s -> numbered("legacy", s.category.title) { n, anchor -> FrameStoryBlock(s, n, null, anchor, read, ::section) } }
    if (state.ratings.isNotEmpty()) numbered("verdict", "The verdict") { n, anchor -> FrameVerdict(n, state.ratings, anchor) }
    t?.reviews?.firstOrNull()?.let { r ->
        plain("review") { FrameQuote(null, com.dipash.app.core.data.metadata.FrameParsing.hook(r.text), "${r.author}, reviewing on TMDB", keyed("review"), small = true) }
    }
    if (f.awards.isNotEmpty()) numbered("honours", "The honours") { n, anchor -> FrameHonours(n, f.awards, f.nominations, anchor, keyed) }
    after?.let { af -> numbered("after", "After the credits") { n, anchor -> FrameAfter(n, af, state.watched, name, state.extras?.collection, selfTmdb, anchor, keyed, read, ::section, onOpen) } }
    state.extras?.collection?.takeIf { it.parts.size > 1 }?.let { col -> plain("collection") { FrameCollection(col, keyed, onOpen) } }
    if (t != null && t.companies.isNotEmpty()) numbered("companies", "The studios") { n, anchor -> FrameCompanies(n, t.companies, type, anchor, keyed, onBrowse) }
    if (t != null && t.keywords.isNotEmpty()) numbered("keywords", "In the same vein") { n, anchor -> FrameKeywords(n, t.keywords, type, anchor, keyed, onBrowse) }
    if (state.links.isNotEmpty()) numbered("links", "If you loved this") { n, anchor -> FrameLinks(n, state.links, anchor, keyed, onOpen) }
    onRabbitHole?.let { go -> numbered("rabbit", "Down the rabbit hole") { n, anchor -> FrameRabbit(n, name, anchor, go) } }
    plain("credit") { FrameCredit(a, t != null, keyed("credit")) }
}

private fun nextStillFor(stills: List<String>, i: Int): String? = stills.drop(1).getOrNull(i)

private val Edge: Dp = TvDims.edge
/** Text columns stay at a width that reads well from a sofa. */
private val Measure: Dp = 640.dp

// ---------- building blocks ----------

/**
 * A place the remote can rest while reading: no action and no button look, only a brass line along its left edge
 * while focused, so the D-pad can move down the page through text, figures and photos.
 */
@Composable
private fun ReadStop(modifier: Modifier, content: @Composable () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val brass = MaterialTheme.colorScheme.primary
    Box(
        modifier.onFocusChanged { focused = it.isFocused }.focusable()
            .drawBehind { if (focused) drawRect(brass, topLeft = Offset(-12.dp.toPx(), 0f), size = Size(3.dp.toPx(), size.height)) },
    ) { content() }
}

/** "03 / THE MONEY" over a serif headline, under a thin rule. */
@Composable
private fun ChapterHead(n: Int?, kicker: String, title: String, rule: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = Edge, end = Edge, top = 44.dp)) {
        if (rule) HorizontalDivider(Modifier.padding(bottom = 14.dp), color = c.outline, thickness = 0.5.dp)
        Text((n?.let { "%02d / ".format(it) } ?: "") + kicker.uppercase(), style = Kicker, color = c.primary)
        Text(title, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = Kicker.copy(fontSize = 11.sp, letterSpacing = 1.2.sp), color = MaterialTheme.colorScheme.primary, modifier = modifier)
}

/** A credit line, never a link on TV. */
@Composable
private fun Credit(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), modifier = modifier)
}

/** The still on the right melting into the page, the magazine's name and the film's over it. */
@Composable
private fun FrameHero(name: String, still: String?) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(380.dp).testTag("tvFrameHero")) {
        Box(
            Modifier.align(Alignment.TopEnd).fillMaxWidth(0.72f).aspectRatio(16f / 9f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.38f to Color.Black.copy(alpha = 0.5f), 0.7f to Color.Black), blendMode = BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(0.5f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) {
            if (still != null) Artwork(still, name, Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = Edge, bottom = 12.dp).widthIn(max = 560.dp)) {
            Text("BEYOND THE FRAME", style = Kicker, color = c.primary)
            Text(name, style = MaterialTheme.typography.displayMedium, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Text("Every film has another story.", style = Serif.copy(fontSize = 24.sp, lineHeight = 30.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun FrameContents(chapters: List<Triple<String, Int, String>>, keyed: (String) -> Modifier, modifier: Modifier, onGo: (Triple<String, Int, String>) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(modifier.padding(start = Edge, end = Edge, top = 18.dp).testTag("tvFrameContents")) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Text("IN THIS ISSUE", style = Kicker, color = c.primary, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
        TvFocusRow(chapters, key = { it.third }, tag = "tvFrameChapters", edge = 0.dp, spacing = 6.dp) { i, ch, m ->
            JButton("%02d  %s".format(i + 1, ch.first.uppercase()), filled = false, m.then(keyed("contents:$i")).testTag("tvFrameChapter:$i"), link = true) { onGo(ch) }
        }
        HorizontalDivider(Modifier.padding(top = 6.dp), color = c.outline, thickness = 0.5.dp)
    }
}

/**
 * A story: its kicker and headline, the opening line large (a drop cap for the lead), "Full story" when there is more
 * (it opens the whole text on screen), and its source; a still beside it when the issue has one to spare.
 */
@Composable
private fun FrameStoryBlock(s: FrameStory, n: Int?, still: String?, anchor: Modifier, read: (TvRead) -> Unit, source: (FrameStory) -> String, dropCap: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("tvFrameStory:${s.category.name}")) {
        ChapterHead(n, s.category.kicker, s.category.title, rule = !dropCap)
        Row(Modifier.padding(start = Edge, end = Edge, top = 14.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.widthIn(max = Measure).weight(1f, fill = false)) {
                if (s.category == FrameCategory.LookAgain) {
                    Text("An interpretation from critics and writers, as the article reports it; not confirmed by the filmmakers.",
                        style = MaterialTheme.typography.bodySmall, color = c.primary, modifier = Modifier.padding(bottom = 8.dp))
                }
                val body = @Composable { StoryHook(s, dropCap) }
                if (s.hasMore) {
                    body()
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        JButton("FULL STORY  →", filled = false, anchor.testTag("tvFrameFull:${s.category.name}"), link = true) {
                            read(TvRead(s.category.kicker.uppercase(), s.category.title, s.text, source(s)))
                        }
                        Credit("Wikipedia · ${s.heading}", Modifier.padding(start = 14.dp))
                    }
                } else {
                    ReadStop(anchor) { body() }
                    Credit("Wikipedia · ${s.heading}", Modifier.padding(top = 8.dp))
                }
            }
            if (still != null) {
                Spacer(Modifier.width(36.dp))
                Artwork(still, "", Modifier.width(300.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(2.dp)), requestWidth = ImageUrls.WIDE_CARD, showFallbackText = false)
            }
        }
    }
}

@Composable
private fun StoryHook(s: FrameStory, dropCap: Boolean) {
    val c = MaterialTheme.colorScheme
    val hook = s.hook
    if (dropCap && hook.length > 1) Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontFamily = SerifDisplay, fontSize = 60.sp, color = c.primary)) { append(hook.first()) }
            append(hook.drop(1))
        },
        style = Serif.copy(fontSize = 26.sp, lineHeight = 36.sp), color = c.onBackground,
    ) else Text(hook, style = Serif.copy(fontSize = 24.sp, lineHeight = 33.sp), color = c.onBackground)
}

/** A still across the page with its caption. Not focusable: the remote passes it on the way down. */
@Composable
private fun FrameStill(img: String, caption: String) {
    Column(Modifier.padding(top = 44.dp).testTag("tvFrameStill")) {
        Artwork(img, "", Modifier.padding(horizontal = Edge).fillMaxWidth().aspectRatio(21f / 9f).clip(RoundedCornerShape(2.dp)), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        Credit(caption, Modifier.padding(start = Edge, top = 6.dp))
    }
}

/** A big numeral (money, scores, years) with its label in small capitals. */
@Composable
private fun Numeral(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Column(modifier) {
        Text(value, style = Serif.copy(fontSize = if (value.length <= 5) 56.sp else 40.sp, lineHeight = 60.sp), color = color, maxLines = 1, softWrap = false)
        Text(label.uppercase(), style = Kicker.copy(fontSize = 11.sp, letterSpacing = 1.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FrameMoney(n: Int, budget: Pair<Money, String>?, gross: Pair<Money, String>?, year: Int?, type: TitleType, anchor: Modifier, keyed: (String) -> Modifier, onBrowse: (BrowseSpec) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameMoney")) {
        ChapterHead(n, "By the numbers", "The money")
        ReadStop(anchor.padding(start = Edge, end = Edge, top = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(56.dp), verticalAlignment = Alignment.Bottom) {
                budget?.let { Numeral(it.first.label, "Budget", color = c.onBackground) }
                gross?.let { Numeral(it.first.label, "Box office", color = c.onBackground) }
                val multiple = if (budget != null && gross != null && budget.first.currency == gross.first.currency && budget.first.amount > 0) gross.first.amount / budget.first.amount else null
                if (multiple != null && multiple >= 0.1) Numeral(
                    "×" + String.format(java.util.Locale.US, "%.1f", multiple),
                    if (multiple >= 1) "Its budget back at the box office" else "Of its budget back at the box office",
                )
            }
        }
        val sources = listOfNotNull(budget?.second, gross?.second).distinct().joinToString(" and ")
        Credit("Figures from $sources", Modifier.padding(start = Edge, top = 8.dp))
        if (type == TitleType.Movie && year != null) {
            JButton("THE BIGGEST EARNERS OF $year  →", filled = false, keyed("money:earners").padding(start = Edge - 6.dp, top = 6.dp).testTag("tvFrameEarners"), link = true) {
                onBrowse(BrowseSpec(TitleType.Movie, "earners", year.toString()))
            }
        }
    }
}

/** A round photo (or initials) that opens the person's page; just a picture with a name when TMDB doesn't know them. */
@Composable
private fun Face(name: String, role: String?, photo: String?, modifier: Modifier, size: Dp = 96.dp, onClick: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(size + 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val picture = @Composable {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(c.primary), contentAlignment = Alignment.Center) {
                if (photo != null) Artwork(photo, name, Modifier.fillMaxSize(), showFallbackText = false, alignment = FaceAlignment)
                else Text(initials(name), style = Serif.copy(fontSize = (size.value * 0.34f).sp), color = c.onPrimary)
            }
        }
        if (onClick != null) Surface(
            onClick = onClick, modifier = modifier.size(size),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, c.primary), shape = CircleShape)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        ) { picture() } else ReadStop(modifier.size(size)) { picture() }
        Text(name, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        role?.let { Text(it.uppercase(), style = Kicker.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = c.primary, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp)) }
    }
}

/** A story under a block: its opening line, Full story on screen, its source (shared by people, music and places). */
@Composable
private fun SubStory(s: FrameStory, focus: Modifier, read: (TvRead) -> Unit, source: (FrameStory) -> String) {
    Column(Modifier.padding(start = Edge, end = Edge, top = 18.dp).widthIn(max = Measure)) {
        if (s.hasMore) {
            StoryHook(s, false)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                JButton("FULL STORY  →", filled = false, focus.testTag("tvFrameFull:${s.category.name}"), link = true) {
                    read(TvRead(s.category.kicker.uppercase(), s.category.title, s.text, source(s)))
                }
                Credit("Wikipedia · ${s.heading}", Modifier.padding(start = 14.dp))
            }
        } else {
            ReadStop(focus) { StoryHook(s, false) }
            Credit("Wikipedia · ${s.heading}", Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun FramePeople(n: Int, s: FrameStory?, crew: List<Person>, anchor: Modifier, keyed: (String) -> Modifier, read: (TvRead) -> Unit, source: (FrameStory) -> String, onPerson: (Int) -> Unit) {
    Column(Modifier.testTag("tvFramePeople")) {
        ChapterHead(n, FrameCategory.People.kicker, FrameCategory.People.title)
        if (crew.isNotEmpty()) TvFocusRow(crew, key = { it.id }, tag = "tvFrameCrew", spacing = 8.dp, modifier = Modifier.padding(top = 10.dp)) { i, p, m ->
            Face(
                p.name, p.role?.replace("Original Music Composer", "Music")?.replace("Director of Photography", "Cinematography"), p.photo,
                m.then(if (i == 0) anchor else keyed("crew:$i")).testTag("tvFramePerson:${p.id}"),
            ) { onPerson(p.id) }
        }
        s?.let { SubStory(it, if (crew.isEmpty()) anchor else keyed("people:story"), read, source) }
    }
}

@Composable
private fun FrameSignature(n: Int, sig: DirectorSignature, currentTmdbId: Int?, anchor: Modifier, keyed: (String) -> Modifier, onPerson: (Int) -> Unit, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameSignature")) {
        ChapterHead(n, "Director's signature", sig.name)
        ReadStop(anchor.padding(start = Edge, end = Edge, top = 12.dp)) {
            Column {
                sig.styleLine(currentTmdbId)?.let { Text(it, style = Serif.copy(fontSize = 22.sp, lineHeight = 30.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant, modifier = Modifier.widthIn(max = Measure)) }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                    Numeral(sig.films.size.toString(), if (sig.films.size == 1) "Film" else "Films")
                    val years = when {
                        sig.firstYear == null -> null
                        sig.lastYear == null || sig.lastYear == sig.firstYear -> sig.firstYear.toString()
                        else -> "${sig.firstYear}–${sig.lastYear.toString().takeLast(2)}"
                    }
                    years?.let { Numeral(it, "Years") }
                    sig.averageRating?.let { Numeral(String.format(java.util.Locale.US, "%.1f", it), "Average · TMDB") }
                }
            }
        }
        if (sig.stills.isNotEmpty()) {
            Row(Modifier.padding(start = Edge, end = Edge, top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                sig.stills.take(3).forEachIndexed { i, s ->
                    Artwork(s, "", Modifier.width(if (i == 0) 320.dp else 240.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(2.dp)), requestWidth = ImageUrls.WIDE_CARD, showFallbackText = false)
                }
            }
            Credit("Stills from ${sig.name.substringAfterLast(' ')}'s films · TMDB", Modifier.padding(start = Edge, top = 6.dp))
        }
        Row(Modifier.padding(start = Edge, end = Edge, top = 20.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            if (sig.genres.isNotEmpty()) Column(Modifier.width(380.dp)) {
                Label("What they make")
                val total = sig.films.size.coerceAtLeast(1)
                sig.genres.take(4).forEach { (g, k) ->
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(g, style = MaterialTheme.typography.bodyMedium, color = c.onBackground, modifier = Modifier.width(120.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BoxWithConstraints(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.outline.copy(alpha = 0.35f))) {
                            Box(Modifier.width(maxWidth * (k.toFloat() / total).coerceIn(0.04f, 1f)).height(6.dp).background(c.primary))
                        }
                        Text("$k of $total", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp).width(56.dp))
                    }
                }
            }
            if (sig.keywords.isNotEmpty()) Column(Modifier.weight(1f)) {
                Label("Ideas they return to")
                Text(sig.keywords.take(6).joinToString("  ·  ") { it.first }, style = Serif.copy(fontSize = 21.sp, lineHeight = 30.sp, fontStyle = FontStyle.Italic), color = c.onBackground, modifier = Modifier.padding(top = 8.dp))
            }
        }
        if (sig.collaborators.isNotEmpty()) {
            Label("The company they keep", Modifier.padding(start = Edge, top = 22.dp))
            TvFocusRow(sig.collaborators, key = { it.id }, tag = "tvFrameCompany", spacing = 6.dp, modifier = Modifier.padding(top = 6.dp)) { i, p, m ->
                Face(p.name, "${p.role.replace("Cinematography", "Camera")} · ${p.films} films", p.photo, m.then(keyed("sig:p:$i")), size = 80.dp) { onPerson(p.id) }
            }
        }
        if (sig.films.size > 1) {
            Label("The filmography", Modifier.padding(start = Edge, top = 18.dp))
            val films = remember(sig.films) { sig.films.sortedBy { it.year ?: "9999" } }
            TvFocusRow(films, key = { it.id }, tag = "tvFrameFilmography", modifier = Modifier.padding(top = 4.dp)) { i, f, m ->
                val here = Tmdb.parseTitleId(f.id)?.second == currentTmdbId
                Column(Modifier.width(TvDims.poster)) {
                    // The film being read is marked, not offered: it's the page you came from.
                    if (here) Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).border(2.dp, c.primary, RoundedCornerShape(10.dp))) {
                        Artwork(f.poster, f.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
                    } else TvCard(f.toCard("sig"), m.then(keyed("sig:f:$i"))) { onOpen(f) }
                    Text(f.year?.take(4).orEmpty() + if (here) "  · THIS" else "", style = Kicker.copy(fontSize = 10.sp), color = c.primary, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        Credit("Counted from TMDB: films as director, their genres, keywords and credits", Modifier.padding(start = Edge, top = 10.dp))
    }
}

@Composable
private fun FrameSound(n: Int, s: FrameStory?, composer: Person?, f: FrameFacts, anchor: Modifier, keyed: (String) -> Modifier, read: (TvRead) -> Unit, source: (FrameStory) -> String, onPerson: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameSound")) {
        ChapterHead(n, FrameCategory.SoundAndVision.kicker, FrameCategory.SoundAndVision.title)
        var anchored = false
        fun firstOr(k: String): Modifier = if (!anchored) { anchored = true; anchor } else keyed(k)
        Row(Modifier.padding(start = Edge, end = Edge, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.Top) {
            composer?.let { p ->
                val id = p.id.takeIf { it > 0 }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Face(p.name, null, p.photo, firstOr("sound:composer").testTag("tvFrameComposer"), size = 112.dp, onClick = id?.let { { onPerson(it) } })
                    Column(Modifier.padding(start = 14.dp)) {
                        Label("Music by")
                        Text(p.name, style = Serif.copy(fontSize = 26.sp, lineHeight = 30.sp), color = c.onBackground, modifier = Modifier.padding(top = 2.dp))
                        if (id != null) Text("Their films: OK on the photo", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            // The album as a picture and its facts: MusicBrainz and the music apps are web links, so none here.
            f.soundtrack?.let { al ->
                ReadStop(firstOr("sound:album").testTag("tvFrameAlbum")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(112.dp).clip(RoundedCornerShape(3.dp)).background(c.surfaceVariant)) { Artwork(al.cover, al.name, Modifier.fillMaxSize()) }
                        Column(Modifier.padding(start = 14.dp).widthIn(max = 280.dp)) {
                            Label("The soundtrack")
                            Text(al.name, style = Serif.copy(fontSize = 22.sp, lineHeight = 27.sp), color = c.onBackground, maxLines = 3, modifier = Modifier.padding(top = 2.dp))
                            al.year?.let { Text(it.toString(), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant) }
                            if (al.cover != null) Credit("Album art: Cover Art Archive", Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
        s?.let { SubStory(it, firstOr("sound:story"), read, source) }
    }
}

@Composable
private fun FrameBook(n: Int, w: FrameWork, anchor: Modifier, keyed: (String) -> Modifier, onPerson: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameBook")) {
        ChapterHead(n, "From the page", "Based on")
        ReadStop(anchor.padding(start = Edge, end = Edge, top = 16.dp)) {
            Row {
                Box(Modifier.width(130.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp)).background(c.surfaceVariant)) { Artwork(w.cover ?: w.image, w.name, Modifier.fillMaxSize()) }
                Column(Modifier.padding(start = 20.dp).widthIn(max = 520.dp)) {
                    Text(w.name, style = Serif.copy(fontSize = 30.sp, lineHeight = 36.sp), color = c.onBackground)
                    val by = w.authors.joinToString(", ") { it.name }
                    if (by.isNotEmpty()) Text("by $by", style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    w.year?.let { Text("First published $it", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
                    if (w.cover != null) Credit("Cover: Open Library", Modifier.padding(top = 8.dp))
                }
            }
        }
        val authors = w.authors.filter { it.tmdbId != null }
        if (authors.isNotEmpty()) TvFocusRow(authors, key = { it.name }, tag = "tvFrameAuthors", modifier = Modifier.padding(top = 8.dp)) { i, p, m ->
            Face(p.name, "Author", p.image, m.then(keyed("book:a:$i")), size = 72.dp) { onPerson(p.tmdbId!!) }
        }
    }
}

/** Where it was filmed: each place's Commons photo, flag and name. No maps on TV, so a place is a picture to rest on. */
@Composable
private fun FrameWorld(n: Int, s: FrameStory?, places: List<FramePlace>, anchor: Modifier, keyed: (String) -> Modifier, read: (TvRead) -> Unit, source: (FrameStory) -> String) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameWorld")) {
        ChapterHead(n, FrameCategory.WorldOfTheFilm.kicker, FrameCategory.WorldOfTheFilm.title)
        if (places.isNotEmpty()) TvFocusRow(places, key = { it.name }, tag = "tvFramePlaces", modifier = Modifier.padding(top = 10.dp)) { i, p, m ->
            ReadStop(m.then(if (i == 0) anchor else keyed("place:$i")).width(260.dp).testTag("tvFramePlace:$i")) {
                Column {
                    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(3.dp)).background(c.surface)) {
                        if (p.image != null) Artwork(p.image, p.name, Modifier.fillMaxSize())
                        else Text(p.flag ?: "", style = TextStyle(fontSize = 56.sp), modifier = Modifier.align(Alignment.Center))
                    }
                    Text(listOfNotNull(p.flag, p.name).joinToString("  "), style = Serif.copy(fontSize = 22.sp, lineHeight = 26.sp), color = c.onBackground, maxLines = 2, modifier = Modifier.padding(top = 8.dp))
                    if (p.image != null) Credit("Photo: Wikimedia Commons")
                }
            }
        }
        s?.let { SubStory(it, if (places.isEmpty()) anchor else keyed("world:story"), read, source) }
    }
}

/** The film's life in real dates. A point with a passage or a picture opens to show it; the others are lines to read. */
@Composable
private fun FrameTimeline(n: Int, points: List<Milestone>, a: FrameArticle, anchor: Modifier, keyed: (String) -> Modifier) {
    val c = MaterialTheme.colorScheme
    val stories = a.stories.associateBy { it.category }
    Column(Modifier.testTag("tvFrameTimeline")) {
        ChapterHead(n, "A life in dates", "The timeline")
        Column(Modifier.padding(start = Edge, end = Edge, top = 14.dp).widthIn(max = 760.dp)) {
            points.forEachIndexed { i, m ->
                val story = m.category?.let { stories[it] }
                val expandable = story != null || m.image != null
                var open by rememberSaveable(m.label) { mutableStateOf(false) }
                val mod = (if (i == 0) anchor else keyed("time:$i")).fillMaxWidth().testTag("tvFrameMilestone:$i")
                val body = @Composable {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                        Text(m.year.toString(), style = Serif.copy(fontSize = 28.sp, lineHeight = 32.sp), color = c.primary, modifier = Modifier.width(84.dp))
                        Column(Modifier.weight(1f)) {
                            if (m.dateText != m.year.toString()) Text(m.dateText.uppercase(), style = Kicker.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant)
                            Text(m.label + if (expandable) (if (open) "  ↑" else "  ↓") else "", style = MaterialTheme.typography.bodyLarge, color = c.onBackground)
                            if (open) {
                                m.image?.let { img -> Artwork(img, "", Modifier.padding(top = 10.dp).width(420.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(2.dp)), requestWidth = ImageUrls.WIDE_CARD, showFallbackText = false) }
                                story?.let { s ->
                                    Text(s.hook, style = Serif.copy(fontSize = 19.sp, lineHeight = 26.sp), color = c.onBackground.copy(alpha = 0.9f), modifier = Modifier.padding(top = 10.dp))
                                    Credit("Wikipedia · ${s.heading}", Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                    }
                }
                if (expandable) JBlock(mod, { open = !open }) { body() } else ReadStop(mod) { body() }
            }
        }
        Credit("Dates from Wikidata and TMDB", Modifier.padding(start = Edge, top = 6.dp))
    }
}

/** Words quoted in the article set large, over a still when the issue has one to spare. */
@Composable
private fun FrameQuote(still: String?, text: String, credit: String, modifier: Modifier, small: Boolean = false) {
    val c = MaterialTheme.colorScheme
    if (still != null) Box(Modifier.padding(top = 44.dp).fillMaxWidth().height(460.dp).testTag("tvFrameQuote")) {
        Artwork(still, "", Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.15f), 0.45f to Color.Black.copy(alpha = 0.25f), 1f to Color.Black.copy(alpha = 0.88f))))
        ReadStop(modifier.align(Alignment.BottomStart).padding(start = Edge, end = 200.dp, bottom = 36.dp)) {
            Column {
                Text("“", style = Serif.copy(fontSize = 72.sp, lineHeight = 56.sp), color = c.primary)
                Text(text, style = Serif.copy(fontSize = 32.sp, lineHeight = 42.sp), color = Color.White, maxLines = 5, overflow = TextOverflow.Ellipsis)
                Text("— $credit", style = Kicker.copy(fontSize = 11.sp, letterSpacing = 0.8.sp), color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 12.dp))
            }
        }
    } else ReadStop(modifier.padding(start = Edge, end = 200.dp, top = 44.dp).testTag(if (small) "tvFrameReview" else "tvFrameQuote")) {
        Column {
            Text("“", style = Serif.copy(fontSize = 72.sp, lineHeight = 56.sp), color = c.primary)
            Text(text, style = Serif.copy(fontSize = if (small) 24.sp else 30.sp, lineHeight = if (small) 32.sp else 40.sp), color = c.onBackground)
            Credit("— $credit", Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun FrameVerdict(n: Int, ratings: List<ExternalRating>, anchor: Modifier) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameVerdict")) {
        ChapterHead(n, "The verdict", "What audiences and critics say")
        ReadStop(anchor.padding(start = Edge, end = Edge, top = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(64.dp)) {
                ratings.take(4).forEach { r -> Numeral(r.display, r.source.label, color = c.onBackground) }
            }
        }
    }
}

@Composable
private fun FrameHonours(n: Int, awards: List<FrameAward>, nominations: Int, anchor: Modifier, keyed: (String) -> Modifier) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameHonours")) {
        ChapterHead(n, "The honours", if (nominations > 0) "${awards.size} won, $nominations nominated" else "${awards.size} won")
        Row(Modifier.padding(start = Edge, end = Edge, top = 14.dp)) {
            Numeral(awards.size.toString(), if (awards.size == 1) "Award won" else "Awards won", Modifier.width(200.dp))
            Column(Modifier.weight(1f).widthIn(max = 640.dp)) {
                awards.take(10).forEachIndexed { i, aw ->
                    ReadStop((if (i == 0) anchor else keyed("award:$i")).fillMaxWidth()) {
                        Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
                            Text((i + 1).toString().padStart(2, '0'), style = Serif.copy(fontSize = 24.sp), color = c.primary, modifier = Modifier.width(52.dp))
                            Column(Modifier.weight(1f)) {
                                Text(aw.name, style = MaterialTheme.typography.bodyLarge, color = c.onBackground)
                                val line = listOfNotNull(aw.ceremony, aw.year?.toString()).joinToString(" · ")
                                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (awards.size > 10) Text("and ${awards.size - 10} more", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 52.dp))
                Credit("From Wikidata", Modifier.padding(top = 6.dp))
            }
        }
    }
}

/**
 * After the Credits, gated exactly as on phones: shut until the film is watched (finished, or 90% played in Dipash),
 * then a spoiler warning first, and only OK on Reveal opens it.
 */
@Composable
private fun FrameAfter(
    n: Int, after: AfterCredits, watched: Boolean, name: String, collection: TitleCollection?, selfTmdbId: Int?,
    anchor: Modifier, keyed: (String) -> Modifier, read: (TvRead) -> Unit, source: (FrameStory) -> String, onOpen: (Title) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var revealed by rememberSaveable(name) { mutableStateOf(false) }
    Column(Modifier.testTag("tvFrameAfter")) {
        ChapterHead(n, "After the credits", if (watched) "The ending, and what it means" else "Opens once you've seen it")
        when {
            !watched -> ReadStop(anchor.padding(start = Edge, end = Edge, top = 12.dp).testTag("tvFrameAfterLocked")) {
                Text(
                    "This chapter holds the ending of $name. It opens after you finish the film (or play 90% of it) in Dipash, so nothing here can spoil it.",
                    style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, modifier = Modifier.widthIn(max = Measure),
                )
            }
            !revealed -> Column(
                Modifier.padding(start = Edge, end = Edge, top = 14.dp).widthIn(max = Measure).border(0.5.dp, c.primary.copy(alpha = 0.7f), RoundedCornerShape(2.dp)).padding(20.dp)
                    .testTag("tvFrameSpoiler"),
            ) {
                Label("Spoiler warning")
                Text(
                    listOfNotNull(
                        "how it ends".takeIf { after.ending != null },
                        "${after.interpretations.size} reading${if (after.interpretations.size == 1) "" else "s"} of it".takeIf { after.interpretations.isNotEmpty() },
                        "what came next".takeIf { after.sequel != null || after.followedBy.isNotEmpty() },
                    ).joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "Where the story goes" } + ".",
                    style = Serif.copy(fontSize = 22.sp, lineHeight = 30.sp), color = c.onBackground, modifier = Modifier.padding(top = 6.dp),
                )
                JButton("REVEAL  ↓", filled = false, anchor.padding(top = 10.dp).testTag("tvFrameReveal"), link = true) { revealed = true }
            }
            else -> Column(Modifier.padding(start = Edge, end = Edge).widthIn(max = 760.dp).testTag("tvFrameAfterOpen")) {
                var anchored = false
                fun next(k: String): Modifier = if (!anchored) { anchored = true; anchor } else keyed(k)
                after.ending?.let { s ->
                    Label("The ending", Modifier.padding(top = 16.dp))
                    ReadStop(next("after:ending").padding(top = 6.dp)) { Text(s.text, style = MaterialTheme.typography.bodyLarge, color = c.onBackground.copy(alpha = 0.9f), maxLines = 8, overflow = TextOverflow.Ellipsis) }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        JButton("FULL STORY  →", filled = false, keyed("after:ending:full").testTag("tvFrameEndingFull"), link = true) { read(TvRead("THE ENDING", "How $name ends", s.text, source(s))) }
                        Credit("Wikipedia · ${s.heading} (its last paragraphs)", Modifier.padding(start = 14.dp))
                    }
                }
                after.interpretations.forEachIndexed { i, s ->
                    HorizontalDivider(Modifier.padding(top = 14.dp), color = c.outline, thickness = 0.5.dp)
                    Label("Interpretation · ${s.heading}", Modifier.padding(top = 14.dp))
                    Text("How critics and writers read it, as the article reports; not confirmed by the filmmakers.", style = MaterialTheme.typography.bodySmall, color = c.primary, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                    StoryHook(s, false)
                    JButton("FULL STORY  →", filled = false, next("after:i:$i").padding(top = 6.dp), link = true) { read(TvRead("INTERPRETATION", s.heading, s.text, source(s))) }
                }
                after.sequel?.let { s ->
                    HorizontalDivider(Modifier.padding(top = 14.dp), color = c.outline, thickness = 0.5.dp)
                    Label("What came next", Modifier.padding(top = 14.dp))
                    StoryHook(s, false)
                    JButton("FULL STORY  →", filled = false, next("after:sequel").padding(top = 6.dp), link = true) { read(TvRead("WHAT CAME NEXT", s.heading, s.text, source(s))) }
                }
                val links = after.follows.map { "Comes after" to it } + after.followedBy.map { "Followed by" to it }
                if (links.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(top = 14.dp), color = c.outline, thickness = 0.5.dp)
                    Label("The connections", Modifier.padding(top = 14.dp))
                    links.forEachIndexed { i, (rel, film) -> Connection(rel, film, next("after:c:$i"), onOpen) }
                }
                collection?.takeIf { it.parts.size > 1 }?.let { col ->
                    val i = col.parts.indexOfFirst { Tmdb.parseTitleId(it.id)?.second == selfTmdbId }
                    if (i >= 0) Text("Part ${i + 1} of ${col.parts.size} in ${col.name}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
                Credit("From the film's Wikipedia article (CC BY-SA 4.0) and Wikidata", Modifier.padding(top = 10.dp))
            }
        }
    }
}

/** "Followed by The Long Shore (2019)": opens its title page when TMDB knows it; otherwise it only reads (no web page on TV). */
@Composable
private fun Connection(rel: String, film: FrameFilm, modifier: Modifier, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    val body = @Composable {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(rel.uppercase(), style = Kicker.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant, modifier = Modifier.width(120.dp))
            Text(film.name + (film.year?.let { " ($it)" } ?: "") + if (film.tmdbId != null) "  →" else "", style = Serif.copy(fontSize = 22.sp), color = c.onBackground)
        }
    }
    if (film.tmdbId != null) JBlock(modifier.testTag("tvFrameConnection"), { onOpen(Title(Tmdb.tmdbTitleId(TitleType.Movie, film.tmdbId), TitleType.Movie, film.name, year = film.year?.toString())) }) { body() }
    else ReadStop(modifier) { body() }
}

@Composable
private fun FrameCollection(col: TitleCollection, keyed: (String) -> Modifier, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 44.dp).testTag("tvFrameCollection")) {
        Box(Modifier.fillMaxWidth().height(220.dp)) {
            Artwork(col.backdrop, col.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.2f to Color.Transparent, 1f to c.background)))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = Edge)) {
                Text("THE SERIES", style = Kicker, color = c.primary)
                Text(col.name, style = MaterialTheme.typography.headlineMedium, color = c.onBackground)
            }
        }
        TvFocusRow(col.parts, key = { it.id }, tag = "tvFrameParts", modifier = Modifier.padding(top = 6.dp)) { i, p, m ->
            Column(Modifier.width(TvDims.poster + 20.dp)) {
                TvCard(p.toCard("part"), m.then(keyed("part:$i")).testTag("tvFramePart:$i"), named = true) { onOpen(p) }
                Text("${(i + 1).toString().padStart(2, '0')}  ${p.year?.take(4).orEmpty()}", style = Kicker.copy(fontSize = 10.sp), color = c.primary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** The studios: each opens the TV's list of their other films (TMDB). */
@Composable
private fun FrameCompanies(n: Int, list: List<TmdbCompany>, type: TitleType, anchor: Modifier, keyed: (String) -> Modifier, onBrowse: (BrowseSpec) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameCompanies")) {
        ChapterHead(n, "Made by", "The studios")
        TvFocusRow(list.take(8), key = { it.id }, tag = "tvFrameStudios", spacing = 12.dp, modifier = Modifier.padding(top = 10.dp)) { i, co, m ->
            Surface(
                onClick = { onBrowse(BrowseSpec(type, "company", "${co.id}|${co.name}")) },
                modifier = m.then(if (i == 0) anchor else keyed("studio:$i")).width(180.dp).height(86.dp).testTag("tvFrameStudio:$i"),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(4.dp)),
                colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFFF4F1EA), focusedContainerColor = Color.White),
                border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, c.primary), shape = RoundedCornerShape(4.dp))),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            ) {
                Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
                    if (co.logo != null) Artwork(co.logo, co.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Text(co.name, style = MaterialTheme.typography.labelLarge, color = Color(0xFF2A2420), maxLines = 2, textAlign = TextAlign.Center)
                }
            }
        }
        Credit("OK on a studio for its other films · TMDB", Modifier.padding(start = Edge, top = 4.dp))
    }
}

/** TMDB keywords: each opens the TV's list of titles with that keyword. */
@Composable
private fun FrameKeywords(n: Int, list: List<com.dipash.app.core.data.metadata.Keyword>, type: TitleType, anchor: Modifier, keyed: (String) -> Modifier, onBrowse: (BrowseSpec) -> Unit) {
    Column(Modifier.testTag("tvFrameKeywords")) {
        ChapterHead(n, "Discover more", "In the same vein")
        TvFocusRow(list.take(14), key = { it.id }, tag = "tvFrameKeywordRow", spacing = 8.dp, modifier = Modifier.padding(top = 10.dp)) { i, k, m ->
            JButton(k.name.uppercase(), filled = false, m.then(if (i == 0) anchor else keyed("kw:$i")).testTag("tvFrameKeyword:$i")) {
                onBrowse(BrowseSpec(type, "keyword", "${k.id}|${k.name}"))
            }
        }
    }
}

@Composable
private fun FrameLinks(n: Int, links: List<FrameLink>, anchor: Modifier, keyed: (String) -> Modifier, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameLinks")) {
        ChapterHead(n, "If you loved this", "Where to go next")
        TvFocusRow(links, key = { it.title.id }, tag = "tvFrameLinkRow", modifier = Modifier.padding(top = 10.dp)) { i, l, m ->
            Column(Modifier.width(TvDims.poster + 40.dp)) {
                TvCard(l.title.toCard("loved"), m.then(if (i == 0) anchor else keyed("loved:$i")).testTag("tvFrameLoved:$i"), named = true) { onOpen(l.title) }
                Text(l.reason, style = MaterialTheme.typography.labelSmall, color = c.primary, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun FrameRabbit(n: Int, name: String, anchor: Modifier, onGo: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvFrameRabbit")) {
        ChapterHead(n, "Keep going", "Down the rabbit hole")
        JBlock(anchor.padding(start = Edge - 10.dp, end = Edge, top = 8.dp).widthIn(max = 760.dp), onGo) {
            Column(Modifier.padding(10.dp)) {
                Text("From $name to its makers, to their other films, to what those films are about, one real connection at a time.",
                    style = Serif.copy(fontSize = 22.sp, lineHeight = 30.sp), color = c.onSurfaceVariant)
                Text("START WITH ${name.uppercase()}  →", style = Kicker.copy(fontSize = 13.sp), color = c.primary, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** Where everything came from, with each source's licence or notice. The credit lines stay; the web links don't. */
@Composable
private fun FrameCredit(a: FrameArticle, tmdb: Boolean, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    ReadStop(modifier.padding(start = Edge, end = Edge, top = 56.dp).widthIn(max = 820.dp).testTag("tvFrameCredit")) {
        Column {
            HorizontalDivider(Modifier.padding(bottom = 14.dp), color = c.outline, thickness = 0.5.dp)
            Text("SOURCES", style = Kicker, color = c.primary)
            listOfNotNull(
                a.articleTitle?.let { "Text: the Wikipedia article “$it” (CC BY-SA 4.0), quoted and trimmed at sentence ends." },
                "Facts: Wikidata (CC0). Place, author and composer photos: Wikimedia Commons, under each file's own licence.",
                if (a.facts.basedOn.any { it.cover != null }) "Book cover: Open Library." else null,
                if (a.facts.soundtrack?.cover != null) "Album art: Cover Art Archive and MusicBrainz." else null,
                if (tmdb) "Pictures, studios, figures, keywords and reviews: TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB." else null,
            ).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
        }
    }
}

/**
 * A story on the whole screen, to read from the sofa: Down and Up move through it, Back (or OK) closes it and the
 * remote returns to its "Full story". The remote stays inside while it's open.
 */
@Composable
internal fun TvReader(r: TvRead, onClose: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(c.background).testTag("tvFrameReader")
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                when (e.key) {
                    Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(360f) }; true }
                    Key.DirectionUp -> { if (e.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(-360f) }; true }
                    Key.DirectionCenter, Key.Enter -> { if (e.type == KeyEventType.KeyUp) onClose(); true }
                    Key.DirectionLeft, Key.DirectionRight -> true
                    else -> false
                }
            }
            .focusable(),
    ) {
        Column(Modifier.align(Alignment.TopCenter).fillMaxHeight().widthIn(max = 760.dp).verticalScroll(scroll).padding(top = 48.dp, bottom = 72.dp)) {
            Text(r.kicker, style = Kicker, color = c.primary)
            Text(r.title, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp))
            r.text.split('\n').filter { it.isNotBlank() }.forEachIndexed { i, p ->
                Text(
                    p.trim(), style = if (i == 0) Serif.copy(fontSize = 24.sp, lineHeight = 34.sp) else MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 30.sp),
                    color = c.onBackground.copy(alpha = if (i == 0) 1f else 0.9f), modifier = Modifier.padding(bottom = 14.dp),
                )
            }
            Credit(r.source, Modifier.padding(top = 6.dp))
            Text("Down and Up to read · Back closes", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.padding(top = 18.dp))
        }
    }
    LaunchedEffect(Unit) { delay(30); runCatching { focus.requestFocus() } }
}
