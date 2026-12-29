package com.dipash.app.feature.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.dipash.app.core.data.journal.Anniversary
import com.dipash.app.core.data.journal.DoubleFeature
import com.dipash.app.core.data.journal.JournalExtras
import com.dipash.app.core.data.journal.PlaceSpot
import com.dipash.app.core.data.journal.ThreeReasons
import com.dipash.app.core.data.metadata.FrameParsing
import com.dipash.app.core.data.metadata.Gem
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.AmbientGlow
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.design.components.journalMeta
import com.dipash.app.core.design.components.rememberArtworkGlow
import com.dipash.app.core.design.components.uniqueKeys
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.home.UpNext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home in the Cinema Journal design, on TV (Settings → Appearance → Cinema Journal design). Read like an edition of a
 * film journal, laid out for the remote: a masthead with today's date, the day's one feature with its own buttons, then
 * one block under another. Each block's heading comes to the top as the remote enters it; rows remember their card.
 *
 * The same data as the classic TV Home and the phone Journal: nothing invented, every block hides when it has nothing
 * real, and everything that takes focus does something (opens the film, a person's page, plays or saves). No moving
 * glow and no carousel: the page tint is one still picture from the feature's colours.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvJournalHome(
    state: HomeUiState,
    onOpen: (Title) -> Unit,
    onResume: (PlaybackEntry) -> Unit,
    onUpNext: (UpNext) -> Unit,
    onWatch: ((Title) -> Unit)?,
    onToggleSave: ((Title) -> Unit)?,
    extras: JournalExtras?,
    onPerson: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** The edition's date; null: the day the banner was made for (so the date and the day's film always agree). */
    today: LocalDate? = null,
    onOrganise: () -> Unit = {},
    onYear: (Int, Boolean) -> Unit = { _, _ -> },
    onNeedReady: (String) -> Unit = {},
    onTmdbSettings: () -> Unit = {},
    onAnother: () -> Unit = {},
) {
    val today = today ?: state.feeds.day ?: LocalDate.now()
    val c = MaterialTheme.colorScheme
    val blocks = remember(state, extras, today) { tvJournalBlocks(state, extras, today) }
    val feature = (blocks.firstOrNull() as? TvJournalBlock.Top)?.feature
    // Where the remote was (block and element), kept with the screen so Back from a title page lands on the same
    // element. Plain fields, never observed: a remote press must not recompose the page.
    val spot = rememberSaveable(saver = TvJournalSpot.Saver) { TvJournalSpot() }
    val firstId = blocks.firstNotNullOfOrNull { it.firstSpot }
    // Read when used, not once per composition: the spot can move (a card going away) without this screen recomposing.
    fun target() = spot.id.ifEmpty { firstId.orEmpty() }
    var restored by remember { mutableStateOf(false) }
    val restore = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = spot.block.coerceIn(0, (blocks.size - 1).coerceAtLeast(0)))
    val scope = rememberCoroutineScope()
    val onSpot: (Int, String) -> Unit = { b, id ->
        spot.block = b; spot.id = id
        // The block the remote enters comes up to the top, heading and all, so the eye never chases the focus.
        if (list.firstVisibleItemIndex != b || list.firstVisibleItemScrollOffset != 0) scope.launch { list.animateScrollToItem(b) }
    }
    fun Modifier.spot(b: Int, id: String): Modifier = this
        .then(if (!restored && id == target()) Modifier.focusRequester(restore) else Modifier)
        .then(if (id == firstId) Modifier.focusRequester(first) else Modifier)
        .onFocusChanged { if (it.isFocused) onSpot(b, id) }
    val restoreIn: (String) -> Int = { prefix -> val t = target(); if (!restored && t.startsWith("$prefix#")) t.substringAfterLast('#').toIntOrNull() ?: -1 else -1 }
    // A ready-made row's focused card can go away (its "Loading…" card replaced by posters, or the row hidden because
    // its titles are already on the page): the remote moves to the same place in that row, or to the next block.
    // It moves only when the list really held the focus and the very card it was on is gone, both read while composing
    // the change (before the old card is removed): with the remote in the side menu, or on a "Loading…" card that is
    // still loading, a background change leaves the focus alone.
    val inList = remember { TvFocusHeld() }
    val lastBlocks = remember { arrayOfNulls<List<TvJournalBlock>>(1) }
    val cardGone = remember(blocks) {
        val old = lastBlocks[0]; lastBlocks[0] = blocks
        val id = spot.id
        val oldKey = (old?.firstOrNull { it is TvJournalBlock.Cards && it.row.key == id.substringBefore('#') } as? TvJournalBlock.Cards)
            ?.row?.items?.getOrNull(id.substringAfterLast('#').toIntOrNull() ?: -1)?.key
        inList.held && oldKey != null && blocks.none { b -> b is TvJournalBlock.Cards && b.row.items.any { it.key == oldKey } }
    }
    LaunchedEffect(blocks) {
        val id = spot.id
        val rowOf = id.substringBefore('#')
        if (!cardGone || !restored || !(com.dipash.app.core.data.home.ReadyRows.isReady(rowOf) || rowOf == TONIGHT_ROW)) return@LaunchedEffect
        val rowKey = id.substringBefore('#'); val i = id.substringAfterLast('#').toIntOrNull() ?: 0
        val same = blocks.indexOfFirst { it is TvJournalBlock.Cards && it.row.key == rowKey }
        val next = if (same >= 0) {
            val n = (blocks[same] as TvJournalBlock.Cards).row.items.size
            "$rowKey#${i.coerceAtMost(n - 1)}".takeIf { n > 0 }
        } else blocks.drop(spot.block.coerceAtMost(blocks.size)).firstNotNullOfOrNull { it.firstSpot } ?: blocks.lastOrNull { it.firstSpot != null }?.firstSpot
        if (next == null) return@LaunchedEffect
        spot.id = next
        // Its block may be off the screen (not composed): bring it up first, as moving there by remote would.
        val at = if (same >= 0) same else blocks.indexOfFirst { it.firstSpot == next }
        if (at >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == at }) list.scrollToItem(at)
        restored = false
        // Asked each frame until the card is there (a few frames at most: the block was just brought into view).
        for (f in 0 until 8) {
            androidx.compose.runtime.withFrameNanos { }
            if (f >= 1 && runCatching { restore.requestFocus() }.isSuccess) break
        }
        restored = true
    }

    Box(modifier.fillMaxSize().background(c.background).testTag("tvJournalHome")) {
        // A still tint from the feature's colours (painted once on TV, never moving).
        AmbientGlow(rememberArtworkGlow(feature?.let { it.background ?: it.poster }), editorial = true, moving = false)
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().onFocusChanged { inList.held = it.hasFocus }.testTag("tvJournalList"),
            contentPadding = PaddingValues(bottom = 200.dp),
            verticalArrangement = Arrangement.spacedBy(30.dp),
        ) {
            val keys = uniqueKeys(blocks) { it.key }
            itemsIndexed(blocks, key = { i, _ -> keys[i] }) { b, block ->
                when (block) {
                    is TvJournalBlock.Top -> Column {
                        Masthead(today)
                        when {
                            block.feature != null -> DailyEdition(
                                block.feature, block.feature.id in state.watchlistIds, onOpen, onWatch, onToggleSave,
                                Modifier.spot(b, "feature:watch"), Modifier.spot(b, "feature:save"), Modifier.spot(b, "feature:story"),
                            )
                            else -> Text(
                                if (state.feeds.loading) "Loading today's edition…" else state.feeds.error ?: "Nothing to show yet. Add a catalogue in Settings → Add-ons.",
                                style = MaterialTheme.typography.titleMedium, color = c.onBackground.copy(alpha = 0.7f),
                                modifier = Modifier.padding(start = TvDims.edge, top = 24.dp),
                            )
                        }
                    }
                    is TvJournalBlock.Special -> SpecialEdition(block.a, Modifier.spot(b, "anniversary")) { onOpen(block.a.film.title) }
                    is TvJournalBlock.Cards -> {
                        if (com.dipash.app.core.data.home.ReadyRows.isReady(block.row.key)) {
                            val notAsked = state.ready[block.row.key] == null
                            LaunchedEffect(block.row.key, notAsked) { if (notAsked) onNeedReady(block.row.key) }
                        }
                        TvCardRow(
                        row = block.row,
                        restoreAt = restoreIn(block.row.key),
                        restore = restore,
                        onFocused = { i, _ -> onSpot(b, "${block.row.key}#$i") },
                        onClick = { item ->
                            when (val a = item.action) {
                                is TvCardAction.Open -> onOpen(a.title)
                                is TvCardAction.Resume -> onResume(a.entry)
                                is TvCardAction.Next -> onUpNext(a.upNext)
                                TvCardAction.Organise -> onOrganise()
                                is TvCardAction.Year -> onYear(a.year, a.open)
                                is TvCardAction.ReadyNote -> if (a.needsKey) onTmdbSettings()
                                is TvCardAction.Play -> onWatch?.invoke(a.title) ?: onOpen(a.title)
                                TvCardAction.Another -> onAnother()
                            }
                        },
                        named = block.named,
                        heading = { Heading(block.kicker, block.title, block.sub) },
                    ) }
                    is TvJournalBlock.Double -> DoubleFeatureBlock(block.d, onOpen, onPerson, { Modifier.spot(b, it) })
                    is TvJournalBlock.Unexpected -> UnexpectedPick(block.g, Modifier.spot(b, "unexpected")) { onOpen(block.g.title) }
                    is TvJournalBlock.Fresh -> FreshList(block.films, restoreIn("fresh"), restore, { i -> onSpot(b, "fresh#$i") }, onOpen)
                    is TvJournalBlock.Reasons -> ThreeReasonsBlock(block.r, Modifier.spot(b, "reasons")) { onOpen(block.r.film) }
                    is TvJournalBlock.Earth -> SomewhereOnEarth(block.spots, { Modifier.spot(b, it) }, onOpen)
                    TvJournalBlock.End -> Text(
                        "— End of today's edition —", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                        color = c.onSurfaceVariant.copy(alpha = 0.55f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        // Start on the element the remote was on (the feature's Watch button the first time), once there is one.
        LaunchedEffect(firstId != null) {
            if (firstId != null && !restored) {
                // Two drawn frames, so the rows are laid out and the card exists (frames, not a fixed wait).
                repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                if (runCatching { restore.requestFocus() }.isFailure) runCatching { first.requestFocus() }
                restored = true
            }
        }
    }
}

/** The page's blocks, in reading order. */
internal sealed interface TvJournalBlock {
    val key: String
    /** The element the remote lands on first when this block is the first that can take focus. */
    val firstSpot: String?

    data class Top(val feature: Title?) : TvJournalBlock {
        override val key = "top"
        override val firstSpot = if (feature != null) "feature:watch" else null
    }
    data class Special(val a: Anniversary) : TvJournalBlock {
        override val key = "anniversary"
        override val firstSpot = "anniversary"
    }
    data class Cards(val row: TvRowModel, val kicker: String, val title: String, val sub: String? = null, val named: Boolean = true) : TvJournalBlock {
        override val key = "row:" + row.key
        override val firstSpot = row.key + "#0"
    }
    data class Double(val d: DoubleFeature) : TvJournalBlock {
        override val key = "double"
        override val firstSpot = "double:I"
    }
    data class Unexpected(val g: Gem) : TvJournalBlock {
        override val key = "unexpected"
        override val firstSpot = "unexpected"
    }
    data class Fresh(val films: List<Title>) : TvJournalBlock {
        override val key = "fresh"
        override val firstSpot = "fresh#0"
    }
    data class Reasons(val r: ThreeReasons) : TvJournalBlock {
        override val key = "reasons"
        override val firstSpot = "reasons"
    }
    data class Earth(val spots: List<PlaceSpot>) : TvJournalBlock {
        override val key = "earth"
        override val firstSpot = "earth:lead"
    }
    data object End : TvJournalBlock {
        override val key = "end"
        override val firstSpot: String? = null
    }
}

/**
 * The TV Journal's blocks from Home's data and the Journal's extras, in the phone Journal's order. A film given a
 * place on the page isn't repeated lower down; the remaining rows of the classic TV Home follow at the end.
 */
internal fun tvJournalBlocks(state: HomeUiState, extras: JournalExtras?, today: LocalDate): List<TvJournalBlock> {
    val f = state.feeds
    val out = mutableListOf<TvJournalBlock>()
    val feature = f.featured.firstOrNull()
    val used = HashSet<String>().apply { feature?.let { add(it.id) }; state.tonight?.let { add(it.title.id) } }
    out += TvJournalBlock.Top(feature)
    if (feature == null && f.error != null) return out
    extras?.anniversaries?.firstOrNull()?.let { out += TvJournalBlock.Special(it) }

    val classic = tvRows(state)
    // Continue your story: films and episodes in progress, then the next episodes, as wide pictures.
    val going = classic.filter { it.key == "continue" || it.key == "upnext" }.flatMap { it.items }.map { if (it.wide) it else it.copy(wide = true) }
    if (going.isNotEmpty()) out += TvJournalBlock.Cards(TvRowModel("continue", "Continue your story", going), "Continue your story", "Where you left off", named = false)

    val shelfFrom = state.because.firstOrNull()?.let { it.heading to it.items } ?: f.topRated.takeIf { it.isNotEmpty() }?.let { "The art of the essential" to it }
    val shelf = shelfFrom?.takeIf { state.because.isNotEmpty() || !state.layout.isHidden(com.dipash.app.core.data.home.HomeLayout.TOP) }?.second.orEmpty().filter { it.id !in used }.distinctBy { it.id }.take(10).onEach { used += it.id }
    if (shelfFrom != null && shelf.isNotEmpty()) out += TvJournalBlock.Cards(TvRowModel("shelf", shelfFrom.first, shelf.map { it.toCard("shelf") }), "The curator's shelf", shelfFrom.first)

    extras?.doubleFeature?.let { out += TvJournalBlock.Double(it) }

    val year = today.year
    val archive = (if (state.layout.isHidden(com.dipash.app.core.data.home.HomeLayout.TOP)) emptyList() else f.topRated).filter { it.id !in used && (it.year?.take(4)?.toIntOrNull() ?: year) <= year - 15 }.distinctBy { it.id }.take(8).onEach { used += it.id }
    if (archive.isNotEmpty()) out += TvJournalBlock.Cards(TvRowModel("archive", "From the archive", archive.map { it.toCard("archive") }),
        "From the archive", "Films that have earned their place", "Highly rated, and at least fifteen years old")

    extras?.unexpected?.let { out += TvJournalBlock.Unexpected(it); used += it.title.id }

    val fresh = (if (state.layout.isHidden(com.dipash.app.core.data.home.HomeLayout.NEW)) emptyList() else f.newReleases).filter { it.id !in used }.distinctBy { it.id }.take(6).onEach { used += it.id }
    if (fresh.isNotEmpty()) out += TvJournalBlock.Fresh(fresh)

    extras?.reasons?.let { out += TvJournalBlock.Reasons(it) }
    extras?.places?.takeIf { it.isNotEmpty() }?.let { out += TvJournalBlock.Earth(it) }

    // The rest of the classic TV Home's rows (the curator's shelf's source row is already above).
    val shelfRow = state.because.firstOrNull()?.let { "because-" + it.heading }
    classic.filter { it.key != "continue" && it.key != "upnext" && it.key != shelfRow }.forEach { r ->
        // One film tonight's row is kept whole (its film is the one marked used, so it isn't repeated elsewhere).
        val items = if (r.key == TONIGHT_ROW) r.items else r.items.filter { item -> (item.action as? TvCardAction.Open)?.title?.id !in used }
        if (items.isEmpty()) return@forEach
        val kicker = when {
            r.key == "watchlist" -> "Saved for later"
            r.key == "series" -> "On the small screen"
            r.key == ORGANISE_ROW -> "Your Home"
            r.key == TONIGHT_ROW -> "Tonight"
            com.dipash.app.core.data.home.ReadyRows.isReady(r.key) -> com.dipash.app.core.data.home.ReadyRows.of(r.key)?.let { "From ${it.source.label}" } ?: "From the collection"
            r.key.startsWith("addon-") -> state.addonRows.firstOrNull { "addon-" + it.catalog.key == r.key }?.let { "From ${it.catalog.addonName}" } ?: "From the collection"
            else -> "From the collection"
        }
        out += TvJournalBlock.Cards(r.copy(items = items), kicker, r.heading, if (r.key == TONIGHT_ROW) state.tonight?.reason else null)
    }
    if (out.size > 1) out += TvJournalBlock.End
    return out
}

/** Where the remote was on the TV Journal: plain fields, saved with the screen, never observed. */
internal class TvJournalSpot(var block: Int = 0, var id: String = "") {
    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<TvJournalSpot, String>({ listOf(it.block.toString(), it.id) }, { TvJournalSpot(it[0].toInt(), it[1]) })
    }
}

internal val Kicker = JournalKicker.copy(fontSize = 12.sp, lineHeight = 16.sp)
internal val Serif = TextStyle(fontFamily = SerifDisplay)
private val Edge: Dp = TvDims.edge

/** "Dipash." and today's date over a thin rule; the edition number is the day of the year. */
@Composable
private fun Masthead(today: LocalDate) {
    val c = MaterialTheme.colorScheme
    val date = remember(today) { today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())).uppercase() }
    Column(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 24.dp, bottom = 10.dp).testTag("tvJournalMasthead")) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Dipash", style = Serif.copy(fontSize = 30.sp, lineHeight = 32.sp), color = c.onBackground)
            Text(".", style = Serif.copy(fontSize = 30.sp, lineHeight = 32.sp), color = c.primary)
            Spacer(Modifier.weight(1f))
            Text(date, style = Kicker, color = c.onSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp))
        }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = c.outline, thickness = 0.5.dp)
        Text("THE DAILY EDITION · Nº ${today.dayOfYear.toString().padStart(3, '0')}", style = Kicker, color = c.primary, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * The day's one feature: its picture on the right melting into the page (an alpha mask, kept as one still layer), the
 * kicker, the title in the display face, its meta and the start of its own story, and three buttons.
 */
@Composable
private fun DailyEdition(
    t: Title, saved: Boolean, onOpen: (Title) -> Unit, onWatch: ((Title) -> Unit)?, onToggleSave: ((Title) -> Unit)?,
    watchModifier: Modifier, saveModifier: Modifier, storyModifier: Modifier,
) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(318.dp).testTag("tvJournalFeature")) {
        Box(
            Modifier.align(Alignment.TopEnd).fillMaxWidth(0.66f).aspectRatio(16f / 9f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.5f), 0.7f to Color.Black), blendMode = BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.2f to Color.Black, 0.55f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) {
            Artwork(t.background ?: t.poster, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        }
        Column(Modifier.padding(start = Edge, top = 14.dp).widthIn(max = 470.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Text(if (t.type == TitleType.Series) "THE FEATURE SERIES" else "THE FEATURE PRESENTATION", style = Kicker, color = c.primary)
            Text(t.name, style = MaterialTheme.typography.displaySmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            journalMeta(t)?.let { Text(it, style = Kicker.copy(letterSpacing = 1.2.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
            t.overview?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.86f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
            }
            Row(Modifier.padding(top = 16.dp).focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val series = t.type == TitleType.Series
                JButton(if (series) "SEE EPISODES" else "WATCH FILM", filled = true, watchModifier.testTag("tvJournalWatch")) {
                    if (series || onWatch == null) onOpen(t) else onWatch(t)
                }
                if (onToggleSave != null) JButton(if (saved) "SAVED ✓" else "SAVE", filled = false, saveModifier.testTag("tvJournalSave")) { onToggleSave(t) }
                // The title's own page: its whole story, cast, trailers and Behind the film.
                JButton("FULL STORY  →", filled = false, storyModifier.testTag("tvJournalStory"), link = true) { onOpen(t) }
            }
        }
    }
}

/** A flat Journal button for the remote: brass when [filled], a faint wash otherwise, brass words for a [link]; white when focused. */
@Composable
internal fun JButton(text: String, filled: Boolean, modifier: Modifier, link: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(3.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = when { filled -> c.primary; link -> Color.Transparent; else -> c.onBackground.copy(alpha = 0.07f) },
            contentColor = when { filled -> c.onPrimary; link -> c.primary; else -> c.onBackground },
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        TvContent {
            Text(text, style = Kicker.copy(fontWeight = FontWeight.Bold), color = androidx.tv.material3.LocalContentColor.current,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
        }
    }
}

/** A block the remote can rest on as a whole: a brass edge and a faint wash when focused; OK opens what it shows. */
@Composable
internal fun JBlock(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(4.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = c.onBackground,
            focusedContainerColor = c.onBackground.copy(alpha = 0.06f), focusedContentColor = c.onBackground,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, c.primary), shape = RoundedCornerShape(4.dp))),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) { content() }
}

/** A section's heading: a thin rule, a small brass kicker, a serif line and an optional plain line under it. */
@Composable
internal fun Heading(kicker: String, title: String, sub: String? = null, edge: Dp = Edge) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = edge, end = edge, bottom = 10.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 12.dp), color = c.outline, thickness = 0.5.dp)
        Text(kicker.uppercase(), style = Kicker, color = c.primary)
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
    }
}

/** A film of yours released on this day: the journal prints a special edition for it, in a double brass rule. */
@Composable
private fun SpecialEdition(a: Anniversary, modifier: Modifier, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val t = a.film.title
    JBlock(modifier.padding(horizontal = Edge).fillMaxWidth().testTag("tvJournalAnniversary"), onOpen) {
        Row(
            Modifier.fillMaxWidth().border(1.dp, c.primary, RoundedCornerShape(2.dp)).padding(4.dp)
                .border(0.5.dp, c.primary.copy(alpha = 0.6f), RoundedCornerShape(1.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(300.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(2.dp))) {
                Artwork(t.background ?: t.poster, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.WIDE_CARD, showFallbackText = false)
            }
            Column(Modifier.padding(start = 24.dp).weight(1f)) {
                Text("SPECIAL EDITION  ·  ${a.years} ${if (a.years == 1) "YEAR" else "YEARS"}", style = Kicker, color = c.primary)
                Text(if (a.years == 1) "A year ago today" else "${a.years} years ago today", style = Serif.copy(fontSize = 32.sp, lineHeight = 38.sp), color = c.primary, modifier = Modifier.padding(top = 6.dp))
                Text(t.name, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Text(
                    "Released ${a.releasedText} · ${if (a.film.watched) "You've watched it" else "On your list"}",
                    style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                )
                Text("Release date from TMDB", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** Two films and the real link between them, as a programme for the evening, and the director's page. */
@Composable
private fun DoubleFeatureBlock(d: DoubleFeature, onOpen: (Title) -> Unit, onPerson: (Int) -> Unit, spot: (String) -> Modifier) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("tvJournalDoubleFeature")) {
        Heading("The double feature", d.link.replace("Both directed by ", "Two by "), "${d.link}. Watch them in the order they were made.")
        Row(Modifier.padding(horizontal = Edge).focusGroup(), verticalAlignment = Alignment.CenterVertically) {
            Bill("I", d.first, spot("double:I"), onOpen)
            Text("&", style = Serif.copy(fontSize = 44.sp), color = c.primary, modifier = Modifier.padding(horizontal = 22.dp))
            Bill("II", d.second, spot("double:II"), onOpen)
            d.personId?.let { id ->
                Spacer(Modifier.width(36.dp))
                JButton(d.link.removePrefix("Both directed by ") + "'s page  →", filled = false, spot("double:person").testTag("tvJournalDirector"), link = true) { onPerson(id) }
            }
        }
    }
}

@Composable
private fun Bill(n: String, t: Title, modifier: Modifier, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(TvDims.poster + 20.dp)) {
        TvCard(t.toCard("double$n"), modifier.testTag("tvJournalBill:$n"), named = true) { onOpen(t) }
        Text("$n.  ${t.year?.take(4).orEmpty()}", style = Kicker.copy(fontSize = 11.sp), color = c.primary, modifier = Modifier.padding(top = 4.dp, start = 2.dp))
    }
}

/** A film scored well by enough people that few have found; the facts say so, nothing more. */
@Composable
private fun UnexpectedPick(g: Gem, modifier: Modifier, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val t = g.title
    Column(Modifier.fillMaxWidth()) {
        Heading("The unexpected pick", t.name + (t.year?.let { " (${it.take(4)})" } ?: ""))
        JBlock(modifier.padding(horizontal = Edge).fillMaxWidth().testTag("tvJournalUnexpected"), onOpen) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(400.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(2.dp))) {
                    Artwork(t.background, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.WIDE_CARD, showFallbackText = false)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
                    Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Bottom) {
                        t.rating?.let { Text(String.format(Locale.US, "%.1f", it), style = Serif.copy(fontSize = 40.sp, lineHeight = 42.sp), color = Color.White) }
                        Text("on TMDB from %,d votes".format(Locale.US, g.votes), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(start = 10.dp, bottom = 6.dp))
                    }
                }
                Column(Modifier.padding(start = 24.dp).weight(1f)) {
                    t.overview?.let { Text(FrameParsing.hook(it), style = Serif.copy(fontSize = 20.sp, lineHeight = 27.sp), color = c.onBackground, maxLines = 5, overflow = TextOverflow.Ellipsis) }
                    Text(
                        "Picked for a high TMDB rating from relatively few voters; not on your list or watched",
                        style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

/** This year's films as editorial entries along a row: a small poster, the name, its meta, the first lines of its story. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FreshList(films: List<Title>, restoreAt: Int, restore: FocusRequester, onFocused: (Int) -> Unit, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = restoreAt.coerceAtLeast(0))
    val requesters = remember { HashMap<Int, FocusRequester>() }
    var last by rememberSaveable { mutableStateOf(restoreAt.coerceAtLeast(0)) }
    Column(Modifier.fillMaxWidth().testTag("tvJournalFresh")) {
        Heading("Recently released", "New this year")
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth()
                .focusProperties {
                    enter = {
                        val target = last.takeIf { i -> rowState.layoutInfo.visibleItemsInfo.any { it.index == i } } ?: rowState.firstVisibleItemIndex
                        requesters[target] ?: FocusRequester.Default
                    }
                }
                .focusGroup(),
            contentPadding = PaddingValues(horizontal = Edge, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val keys = uniqueKeys(films) { it.id }
            itemsIndexed(films, key = { i, _ -> keys[i] }) { i, t ->
                JBlock(
                    Modifier.width(400.dp)
                        .then(if (i == restoreAt) Modifier.focusRequester(restore) else Modifier)
                        .focusRequester(requesters.getOrPut(i) { FocusRequester() })
                        .onFocusChanged { if (it.isFocused) { last = i; onFocused(i) } }
                        .testTag("tvJournalFresh:$i"),
                    { onOpen(t) },
                ) {
                    Row(Modifier.padding(8.dp)) {
                        Box(Modifier.width(78.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(3.dp))) {
                            Artwork(t.poster, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
                        }
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(t.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            journalMeta(t)?.let { Text(it, style = Kicker.copy(fontSize = 11.sp), color = c.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 4.dp)) }
                            t.overview?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onBackground.copy(alpha = 0.75f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
                        }
                    }
                }
            }
        }
    }
}

/** One film from your list and three real facts about it, each with its source. */
@Composable
private fun ThreeReasonsBlock(r: ThreeReasons, modifier: Modifier, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Heading("One film, three reasons", r.film.name, "From your list")
        JBlock(modifier.padding(horizontal = Edge).fillMaxWidth().testTag("tvJournalThreeReasons"), onOpen) {
            Row(Modifier.padding(8.dp)) {
                Box(Modifier.width(120.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) {
                    Artwork(r.film.poster, r.film.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
                }
                Column(Modifier.padding(start = 22.dp).widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    r.reasons.forEachIndexed { i, reason ->
                        Row {
                            Text("${i + 1}", style = Serif.copy(fontSize = 28.sp, lineHeight = 30.sp), color = c.primary, modifier = Modifier.width(30.dp))
                            Column {
                                Text(reason.text, style = Serif.copy(fontSize = 18.sp, lineHeight = 24.sp), color = c.onBackground)
                                Text(reason.source.uppercase(), style = Kicker.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Where your films were made: a photo from Wikimedia Commons, the place and the film. On TV there is nowhere to open a
 * map or a web page, so each place opens its film instead.
 */
@Composable
private fun SomewhereOnEarth(spots: List<PlaceSpot>, spot: (String) -> Modifier, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    val lead = spots.first()
    // Right from the photo goes to the first place in the list (not whichever sits level with the photo's middle).
    val firstPlace = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().testTag("tvJournalEarth")) {
        Heading("Somewhere on Earth", "Where your films were made")
        Row(Modifier.padding(horizontal = Edge).focusGroup(), verticalAlignment = Alignment.Top) {
            JBlock(
                spot("earth:lead").then(if (spots.size > 1) Modifier.focusProperties { right = firstPlace } else Modifier)
                    .width(380.dp).testTag("tvJournalEarthLead"),
                { onOpen(lead.film) },
            ) {
                Column(Modifier.padding(8.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(2.dp))) {
                        Artwork(lead.place.image, lead.place.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.WIDE_CARD, showFallbackText = false)
                    }
                    Text((lead.place.flag?.let { "$it  " } ?: "") + lead.place.name, style = Serif.copy(fontSize = 28.sp, lineHeight = 34.sp), color = c.onBackground,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                    Text(
                        "A filming location of ${lead.film.name}" + (lead.film.year?.let { " (${it.take(4)})" } ?: ""),
                        style = Serif.copy(fontSize = 17.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Column(Modifier.padding(start = 28.dp).weight(1f)) {
                spots.drop(1).forEachIndexed { i, s ->
                    if (i > 0) HorizontalDivider(color = c.outline, thickness = 0.5.dp)
                    JBlock(spot("earth:$i").then(if (i == 0) Modifier.focusRequester(firstPlace) else Modifier).fillMaxWidth().testTag("tvJournalPlace:$i"), { onOpen(s.film) }) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((s.place.flag?.let { "$it  " } ?: "") + s.place.name, style = MaterialTheme.typography.bodyLarge, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(s.film.name, style = MaterialTheme.typography.labelMedium, color = c.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.padding(start = 10.dp).widthIn(max = 200.dp))
                        }
                    }
                }
                Text(
                    "Places: Wikidata · Photos: Wikimedia Commons, under each file's own licence",
                    style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(top = 10.dp, start = 10.dp),
                )
            }
        }
    }
}
