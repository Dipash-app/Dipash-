package com.dipash.app.feature.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.dipash.app.core.data.metadata.PersonCredit
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.FaceAlignment
import com.dipash.app.core.design.components.personBrush
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.person.PersonFacts
import com.dipash.app.feature.person.PersonState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * An actor's or director's page on a TV (stage 4). Photo, name, job, life and counts on the left; the biography on the
 * right (OK on it shows all of it). Rows below: Known for, then the filmography, one row per job (acting, directing…),
 * newest first, each card with its year and role under it.
 */
@Composable
fun TvPerson(state: PersonState, onRetry: () -> Unit, onOpen: (Title) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val p = state.person
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    var bioOpen by rememberSaveable { mutableStateOf(false) }
    // After Back from a title: the row and card you left ("known:tt…" or "Acting:tt…"); null the first time.
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    var savedRow by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val back = remember { androidx.compose.ui.focus.FocusRequester() }
    // Cinema Journal on TV: the job as a kicker over the name in the display face, the biography as an article with
    // "Full story" opening the whole text on the screen, rows headed in small capitals. Off: the classic TV page.
    val journal = com.dipash.app.core.design.LocalTvJournal.current
    var reading by remember { mutableStateOf<TvRead?>(null) }
    val fullStory = remember { androidx.compose.ui.focus.FocusRequester() }
    Box(modifier.fillMaxSize().background(c.background).testTag("tvPerson")) {
        Box(Modifier.fillMaxWidth().height(320.dp).background(Brush.verticalGradient(listOf(c.primary.copy(alpha = 0.16f), Color.Transparent))))
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 40.dp, bottom = 300.dp), verticalArrangement = Arrangement.spacedBy(TvDims.rowGap)) {
            item("head") {
                Row(Modifier.padding(horizontal = TvDims.edge), verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier.size(150.dp).clip(CircleShape).background(personBrush(p?.name ?: "")).border(BorderStroke(2.dp, c.primary.copy(alpha = 0.5f)), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (p != null) {
                            Text(p.name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), style = MaterialTheme.typography.headlineMedium, color = Color.White.copy(alpha = 0.9f))
                            if (p.photo != null) Artwork(p.photo, p.name, Modifier.fillMaxSize(), showFallbackText = false, alignment = FaceAlignment)
                        }
                    }
                    Spacer(Modifier.width(28.dp))
                    Column(Modifier.width(300.dp)) {
                        if (p == null) {
                            Text(if (state.error != null) "Couldn't load this person." else "Loading…", style = MaterialTheme.typography.titleLarge, color = c.onBackground)
                            state.error?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 8.dp))
                                TvChip("Try again", false, Modifier.focusRequester(first).testTag("tvPersonRetry"), onClick = onRetry)
                            }
                            return@Column
                        }
                        if (journal) {
                            PersonFacts.job(p.department)?.let { Text(it.uppercase(), style = Kicker, color = c.primary, modifier = Modifier.padding(bottom = 4.dp)) }
                            Text(p.name, style = MaterialTheme.typography.headlineLarge, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("tvJournalPersonName"))
                        } else {
                            Text(p.name, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            PersonFacts.job(p.department)?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.padding(top = 4.dp)) }
                        }
                        PersonFacts.lifeLine(p.birthday, p.deathday)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.75f), modifier = Modifier.padding(top = 10.dp)) }
                        p.placeOfBirth?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onBackground.copy(alpha = 0.6f), modifier = Modifier.padding(top = 2.dp)) }
                        val titles = p.filmography.map { it.title }.distinctBy { it.id }.ifEmpty { p.credits }
                        val films = titles.count { it.type == TitleType.Movie }
                        val series = titles.count { it.type == TitleType.Series }
                        Text(
                            listOfNotNull(films.takeIf { it > 0 }?.let { PersonFacts.count(it, "film") }, series.takeIf { it > 0 }?.let { PersonFacts.count(it, "series", "series") }, PersonFacts.yearsActive(p.filmography, p.deathday)?.let { "Active $it" }).joinToString("  ·  "),
                            style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.75f), modifier = Modifier.padding(top = 10.dp),
                        )
                        if (state.photoFromWikidata) Text(com.dipash.app.core.data.metadata.WikidataQueries.PHOTO_CREDIT, style = MaterialTheme.typography.labelSmall, color = c.onBackground.copy(alpha = 0.5f), modifier = Modifier.padding(top = 8.dp))
                    }
                    Spacer(Modifier.width(32.dp))
                    if (journal && p != null && !p.biography.isNullOrBlank()) {
                        JBiography(p.name, p.biography, fullStory, Modifier.weight(1f)) { reading = it }
                    } else if (p != null && !p.biography.isNullOrBlank()) {
                        // The biography is a button, so the remote can reach it and open the rest.
                        Surface(
                            onClick = { bioOpen = !bioOpen },
                            modifier = Modifier.weight(1f).testTag("tvBio"),
                            shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
                            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = c.onBackground.copy(alpha = 0.85f),
                                focusedContainerColor = c.onBackground.copy(alpha = 0.1f), focusedContentColor = c.onBackground),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                        ) {
                            TvContent {
                                Column(Modifier.padding(12.dp)) {
                                    Text(p.biography, style = MaterialTheme.typography.bodyMedium, maxLines = if (bioOpen) 40 else 7, overflow = TextOverflow.Ellipsis)
                                    Text(if (bioOpen) "Less" else "More", style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (p == null) return@LazyColumn
            var rowIndex = 1
            // The first row stays under the photo and biography; later rows come up to the top.
            fun rowToTop(i: Int) { scope.launch { delay(40); list.animateScrollToItem(if (i <= 1) 0 else i) } }
            if (p.knownFor.isNotEmpty()) {
                val i = rowIndex++
                item("known") {
                    Column {
                        TvSectionHeading("Known for")
                        TvFocusRow(p.knownFor, key = { it.id }, tag = "tvKnown", onRowFocused = { rowToTop(i) }) { idx, t, m ->
                            val k = "known:${t.id}"
                            TvCard(t.toCard("known"), (if (idx == 0) m.focusRequester(first) else m).then(if (k == saved) Modifier.focusRequester(back) else Modifier)
                                .onFocusChanged { if (it.isFocused) { saved = k; savedRow = i } }) { onOpen(t) }
                        }
                    }
                }
            }
            PersonFacts.tabs(p.filmography, p.department).forEach { (dept, credits) ->
                val i = rowIndex++
                val unique = credits.distinctBy { it.title.id }
                item("dept:$dept") {
                    Column {
                        TvSectionHeading("${PersonFacts.job(dept) ?: dept} · ${unique.size}")
                        TvFocusRow(unique, key = { it.title.id }, tag = "tvCredits:$dept", onRowFocused = { rowToTop(i) }) { idx, cr, m ->
                            val k = "$dept:${cr.title.id}"
                            TvCredit(cr, "credit:$dept", (if (p.knownFor.isEmpty() && i == 1 && idx == 0) m.focusRequester(first) else m)
                                .then(if (k == saved) Modifier.focusRequester(back) else Modifier)
                                .onFocusChanged { if (it.isFocused) { saved = k; savedRow = i } }) { onOpen(cr.title) }
                        }
                    }
                }
            }
            if (p.filmography.isEmpty() && p.credits.isEmpty()) item("none") {
                Text("No titles listed on TMDB.", style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.6f), modifier = Modifier.padding(start = TvDims.edge))
            }
        }
        // The whole biography on the screen; Back closes it and the remote returns to "Full story".
        reading?.let { r -> TvReader(r) { reading = null } }
        var wasReading by remember { mutableStateOf(false) }
        LaunchedEffect(reading) {
            if (reading != null) wasReading = true
            else if (wasReading) { delay(40); runCatching { fullStory.requestFocus() } }
        }
    }
    // The remote starts on their first title (or Try again); the biography is one press Up.
    LaunchedEffect(p != null, state.error) {
        if (saved != null && p != null) {
            list.scrollToItem(if (savedRow <= 1) 0 else savedRow)
            delay(80)
            if (runCatching { back.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        delay(80); runCatching { first.requestFocus() }
    }
}

/** A poster with the year and the role under it. */
@Composable
private fun TvCredit(credit: PersonCredit, row: String, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(TvDims.poster)) {
        TvCard(credit.title.toCard(row), modifier, onClick = onClick)
        Text(PersonFacts.yearLabel(credit.year), style = MaterialTheme.typography.labelMedium, color = c.primary, modifier = Modifier.padding(top = 6.dp))
        credit.role?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = c.onBackground.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
        }
    }
}
