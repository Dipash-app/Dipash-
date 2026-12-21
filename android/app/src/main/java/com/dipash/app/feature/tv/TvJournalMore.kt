package com.dipash.app.feature.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.design.LocalTvJournal
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.journalMeta
import com.dipash.app.core.model.Title
import com.dipash.app.feature.details.journalSplit
import com.dipash.app.feature.discover.CatalogChoice
import com.dipash.app.feature.discover.DiscoverState
import com.dipash.app.feature.discover.Mood

/*
 * Cinema Journal on TV, stage 3: the parts Search, Library, Watch, the passport, a person's page and Settings share
 * when the TV Journal is on (TV Settings → Appearance → Cinema Journal design). Off, those screens keep their classic
 * TV look; each one checks LocalTvJournal and swaps these in.
 */

/** A left pane's heading in the Journal: a small brass kicker over the name in the display face. */
@Composable
internal fun JPaneHeading(kicker: String, title: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.testTag("tvJournalPaneHeading")) {
        Text(kicker.uppercase(), style = Kicker, color = c.primary)
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/**
 * A row's heading on a TV screen: the classic bold line, or with the Journal on, its words in brass small capitals and
 * an optional plain line under them.
 */
@Composable
internal fun TvSectionHeading(text: String, sub: String? = null, edge: Dp = TvDims.edge) {
    if (!LocalTvJournal.current) return TvRowHeading(text)
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = edge, end = edge, top = 10.dp, bottom = 6.dp).testTag("tvJournalRowHeading:$text")) {
        Text(text.uppercase(), style = Kicker, color = c.primary)
        sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
    }
}

/** A heading inside a grid (the grid already keeps the TV's edge): a thin rule, the brass kicker, a serif line. */
@Composable
internal fun JGridHeading(kicker: String, title: String, sub: String? = null, modifier: Modifier = Modifier) {
    Box(modifier) { Heading(kicker, title, sub, edge = 0.dp) }
}

/**
 * A search result as the Journal prints it, for the remote: a small poster, the name in the display face, the year and
 * genres in small capitals and the first lines of its own story. The whole entry takes focus; OK opens the title.
 */
@Composable
internal fun JResult(t: Title, modifier: Modifier, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    JBlock(modifier.fillMaxWidth(), onOpen) {
        Row(Modifier.padding(8.dp)) {
            Box(Modifier.width(72.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(3.dp))) {
                Artwork(t.poster, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(t.name, style = Serif.copy(fontSize = 22.sp, lineHeight = 27.sp), color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                journalMeta(t)?.let { Text(it, style = Kicker.copy(fontSize = 11.sp), color = c.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 4.dp)) }
                t.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.onBackground.copy(alpha = 0.78f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/**
 * The moods the TV already offers under Catalog, as the Journal's numbered list ("Tonight I want"), in two columns of
 * three. OK opens the same mood catalogue as the Catalog menu; OK on the one showing goes back to Popular.
 */
@Composable
internal fun JMoods(state: DiscoverState, onCatalog: (CatalogChoice) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("tvJournalMoods")) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Text("TONIGHT I WANT", style = Kicker, color = c.primary, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
        Row(Modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Mood.entries.chunked(3).forEachIndexed { col, moods ->
                Column(Modifier.weight(1f)) {
                    moods.forEachIndexed { j, m ->
                        val i = col * 3 + j
                        val on = state.year == null && state.catalog.kind == "mood" && state.catalog.value == m.name
                        JBlock(Modifier.fillMaxWidth().testTag("tvJournalMood:${m.name}"), { onCatalog(if (on) CatalogChoice.Popular else CatalogChoice("mood", m.name, m.title)) }) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text((i + 1).toString().padStart(2, '0'), style = Serif.copy(fontSize = 22.sp, lineHeight = 26.sp), color = c.primary, modifier = Modifier.width(44.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(m.title, style = MaterialTheme.typography.titleLarge, color = if (on) c.primary else c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(m.line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1)
                                }
                                if (on) Text("SHOWING", style = Kicker, color = c.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A person's biography in the Journal: the first sentence as a serif pull quote beside a brass rule, a few lines of the
 * rest, and "Full story" (only when there is more than shows) opening the whole text on the screen.
 */
@Composable
internal fun JBiography(name: String, biography: String, fullStory: FocusRequester, modifier: Modifier = Modifier, onRead: (TvRead) -> Unit) {
    val c = MaterialTheme.colorScheme
    val (quote, rest) = remember(biography) { journalSplit(biography) }
    var longer by remember(biography) { mutableStateOf(false) }
    Column(modifier.testTag("tvJournalBio")) {
        Text("BIOGRAPHY", style = Kicker, color = c.primary)
        Row(Modifier.padding(top = 8.dp).height(IntrinsicSize.Min)) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(c.primary))
            Text(
                quote, style = Serif.copy(fontSize = 21.sp, lineHeight = 28.sp), color = c.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (it.hasVisualOverflow) longer = true }, modifier = Modifier.padding(start = 14.dp),
            )
        }
        if (rest.isNotBlank()) Text(
            rest, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.84f), maxLines = 3, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow) longer = true }, modifier = Modifier.padding(top = 10.dp),
        )
        if (longer) JButton("FULL STORY  →", filled = false, Modifier.padding(top = 8.dp).focusRequester(fullStory).testTag("tvJournalBioFull"), link = true) {
            onRead(TvRead("BIOGRAPHY", name, biography, "Biography: TMDB"))
        }
    }
}
