package com.dipash.app.feature.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.data.passport.PassportMath
import com.dipash.app.core.data.passport.Stamp
import com.dipash.app.core.design.LocalTvJournal
import com.dipash.app.feature.passport.InkStamp
import com.dipash.app.feature.passport.PassportState

/**
 * The cinema passport on a TV (Library → Film passport), inside the TV page with its name on the left. The same
 * figures as the phone page (films, series, countries, languages, stamps, collected stamps, decades), at sizes that
 * read from a sofa and kept in from the screen's edges. Nothing here does anything, so nothing looks like a button:
 * every figure, stamp and line is a place the remote can rest (a brass line along its left edge and a faint wash while
 * focused), so Down and Up read the whole passport. With the TV Journal on: kickers, serif headings and numerals.
 * Lazy: each row of stamps and each line is its own item.
 */
@Composable
fun TvPassport(state: PassportState, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val sum = state.summary
    val journal = LocalTvJournal.current
    LazyColumn(
        modifier.fillMaxSize().background(c.background).testTag("tvPassport"),
        // The TV page keeps the left edge; this keeps the right and the bottom in from the screen's edges.
        contentPadding = PaddingValues(start = 14.dp, end = TvDims.edge, top = 8.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("stats") {
            Stop(Modifier.fillMaxWidth().testTag("tvPassportStats")) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat("Films", sum.films, journal, Modifier.weight(1f))
                    Stat("Series", sum.series, journal, Modifier.weight(1f))
                    Stat("Countries", sum.countries.size, journal, Modifier.weight(1f))
                    Stat("Languages", sum.languages.size, journal, Modifier.weight(1f))
                }
            }
        }
        if (!state.tmdb) item("tmdb") {
            Stop(Modifier.fillMaxWidth().testTag("tvPassportNote")) {
                Note("Countries, languages and decades need your TMDB key (Settings → Metadata). Films and series are counted without it.")
            }
        } else if (state.loading && sum.unknown > 0) item("loading") {
            Text("Looking up countries, languages and decades…", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }

        if (sum.stamps.isNotEmpty()) {
            item("stampsHead") { Head("Stamps", "${sum.stamps.count { it.earned }} of ${sum.stamps.size}", journal, "Milestones") }
            sum.stamps.chunked(3).forEachIndexed { r, row ->
                item("stamps:$r") {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEachIndexed { j, st ->
                            Stop(Modifier.weight(1f).fillMaxHeight().testTag("tvPassportStamp:${r * 3 + j}")) { StampTile(st, journal) }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (state.collected.isNotEmpty()) {
            item("collectedHead") { Box(Modifier.testTag("passportCollected")) { Head("Collected stamps", "${state.collected.size}", journal, "Your travels") } }
            state.collected.chunked(3).forEachIndexed { r, row ->
                item("collected:$r") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEachIndexed { j, st ->
                            Stop(Modifier.weight(1f).testTag("tvPassportInk:${r * 3 + j}")) { InkStamp(st, Modifier.fillMaxWidth().padding(vertical = 6.dp)) }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (sum.countries.isNotEmpty()) {
            item("countriesHead") { Head("Countries", null, journal, "Where the films were made") }
            val top = sum.countries.first().second
            sum.countries.take(30).forEachIndexed { i, (code, n) ->
                item("country:$code") {
                    Stop(Modifier.fillMaxWidth().testTag("tvPassportCountry:$i")) { CountRow("${PassportMath.flag(code)}  ${PassportMath.countryName(code)}", n, top) }
                }
            }
        }
        if (sum.languages.isNotEmpty()) {
            item("languagesHead") { Head("Languages", null, journal, "Original language") }
            val top = sum.languages.first().second
            sum.languages.take(20).forEachIndexed { i, (code, n) ->
                item("language:$code") {
                    Stop(Modifier.fillMaxWidth().testTag("tvPassportLanguage:$i")) { CountRow(PassportMath.languageName(code), n, top) }
                }
            }
        }
        if (sum.decades.isNotEmpty()) {
            item("decadesHead") { Head("Decades", null, journal, "When they were made") }
            item("decades") {
                Stop(Modifier.fillMaxWidth().testTag("tvPassportDecades")) { Decades(sum.decades) }
            }
        }
        if (sum.films + sum.series == 0 && !state.loading) item("empty") {
            Stop(Modifier.fillMaxWidth().testTag("tvPassportEmpty")) { Note("Finish a film or an episode and your passport starts filling in.") }
        }
    }
}

/** A place the remote can rest while reading: no action and no button look; a brass line on the left and a faint wash while focused. */
@Composable
private fun Stop(modifier: Modifier, content: @Composable () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val brass = c.primary
    val wash = c.onBackground.copy(alpha = 0.05f)
    Box(
        modifier.onFocusChanged { focused = it.isFocused }.focusable()
            .drawBehind {
                if (focused) {
                    drawRect(wash, topLeft = Offset(-6.dp.toPx(), 0f), size = Size(size.width + 6.dp.toPx(), size.height))
                    drawRect(brass, topLeft = Offset(-10.dp.toPx(), 0f), size = Size(3.dp.toPx(), size.height))
                }
            },
    ) { content() }
}

/** A section's heading: the phone's words; with the Journal, a rule, a brass kicker and the name in the display face. */
@Composable
private fun Head(title: String, trailing: String?, journal: Boolean, kicker: String) {
    val c = MaterialTheme.colorScheme
    if (journal) Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp).testTag("tvPassportHead:$title")) {
        HorizontalDivider(Modifier.padding(bottom = 12.dp), color = c.outline, thickness = 0.5.dp)
        Text(kicker.uppercase(), style = Kicker, color = c.primary)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.weight(1f))
            trailing?.let { Text(it.uppercase(), style = Kicker, color = c.primary, modifier = Modifier.padding(bottom = 4.dp)) }
        }
    } else Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp).testTag("tvPassportHead:$title"), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = c.primary) }
    }
}

@Composable
private fun Stat(label: String, value: Int, journal: Boolean, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    if (journal) Column(modifier.padding(vertical = 6.dp)) {
        Text("$value", style = Serif.copy(fontSize = 44.sp, lineHeight = 48.sp), color = c.primary)
        Text(label.uppercase(), style = Kicker, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
    } else Column(modifier.clip(MaterialTheme.shapes.medium).background(c.surface).padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", style = MaterialTheme.typography.headlineMedium, color = c.primary)
        Text(label, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
    }
}

@Composable
private fun StampTile(stamp: Stamp, journal: Boolean) {
    val c = MaterialTheme.colorScheme
    val ring = if (stamp.earned) c.primary else c.outline.copy(alpha = 0.5f)
    val shape = if (journal) RoundedCornerShape(3.dp) else MaterialTheme.shapes.medium
    Column(
        Modifier.fillMaxSize().clip(shape).background(if (stamp.earned) c.primary.copy(alpha = 0.10f) else c.surface)
            .border(1.dp, ring, shape).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).border(2.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
            Text(
                if (stamp.earned) "★" else "${stamp.have.coerceAtMost(stamp.need)}",
                style = if (journal) Serif.copy(fontSize = 20.sp) else MaterialTheme.typography.titleMedium, color = if (stamp.earned) c.primary else c.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (journal) stamp.title.uppercase() else stamp.title, style = if (journal) Kicker.copy(fontSize = 13.sp) else MaterialTheme.typography.titleSmall,
            color = if (stamp.earned) c.onSurface else c.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (stamp.earned) stamp.line else "${stamp.have.coerceAtMost(stamp.need)} / ${stamp.need}",
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun CountRow(label: String, n: Int, top: Int) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = c.onSurface, modifier = Modifier.width(210.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(c.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(n.toFloat() / top).fillMaxHeight().clip(CircleShape).background(c.primary))
        }
        Text("$n", style = MaterialTheme.typography.titleSmall, color = c.onSurfaceVariant, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
    }
}

@Composable
private fun Decades(decades: List<Pair<Int, Int>>) {
    val c = MaterialTheme.colorScheme
    val top = decades.maxOf { it.second }
    Row(Modifier.fillMaxWidth().height(170.dp).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        decades.forEach { (d, n) ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text("$n", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.7f * n / top).clip(RoundedCornerShape(3.dp)).background(c.primary))
                Text("’${(d % 100).toString().padStart(2, '0')}s", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).padding(16.dp),
    )
}
