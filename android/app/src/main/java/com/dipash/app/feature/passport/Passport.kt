package com.dipash.app.feature.passport

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.passport.PassportMath
import com.dipash.app.core.data.passport.PassportRepository
import com.dipash.app.core.data.passport.PassportSummary
import com.dipash.app.core.data.passport.Stamp
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.IconButton
import com.dipash.app.core.design.components.Shimmer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PassportState(
    val loading: Boolean = true,
    val summary: PassportSummary = PassportSummary(),
    val tmdb: Boolean = true,
    /** Stamps collected: firsts from each country, decade and language, five by one director, ten not in English. */
    val collected: List<com.dipash.app.core.data.passport.CollectedStamp> = emptyList(),
)

class PassportViewModel(playback: PlaybackRepository, repo: PassportRepository, tmdbConnected: Boolean) : ViewModel() {
    private val _state = MutableStateFlow(PassportState(tmdb = tmdbConnected))
    val state: StateFlow<PassportState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val watched = PassportMath.watched(playback.portable())
            // What's known shows at once; new titles are looked up and filled in.
            val known = repo.cached()
            _state.value = _state.value.copy(summary = PassportMath.summarize(watched, known), collected = PassportMath.collected(watched, known))
            val facts = if (tmdbConnected) repo.fill(watched) else known
            _state.value = _state.value.copy(loading = false, summary = PassportMath.summarize(watched, facts), collected = PassportMath.collected(watched, facts))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
/** [inline]: shown as a tab (Cinema Journal Collection), so no back arrow or title of its own. */
fun PassportContent(state: PassportState, contentPadding: PaddingValues, inline: Boolean = false, onBack: () -> Unit) {
    // On a TV: the same passport laid out for the remote and the sofa (the phone layout below is unchanged).
    if (com.dipash.app.core.design.components.LocalTv.current && !inline) return com.dipash.app.feature.tv.TvPassport(state)
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    val sum = state.summary
    val inTvPage = com.dipash.app.feature.tv.LocalInTvPage.current
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        if (inline) item { Spacer(Modifier.height(4.dp)) }
        else if (!inTvPage) item {
            Row(Modifier.statusBarsPadding().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.onBackground) }
                Text("Cinema passport", style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(start = 4.dp))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Films", sum.films, Modifier.weight(1f))
                Stat("Series", sum.series, Modifier.weight(1f))
                Stat("Countries", sum.countries.size, Modifier.weight(1f))
                Stat("Languages", sum.languages.size, Modifier.weight(1f))
            }
        }
        if (!state.tmdb) item {
            Note("Countries, languages and decades need your TMDB key (Settings → Metadata). Films and series are counted without it.")
        } else if (state.loading && sum.unknown > 0) item { Shimmer(Modifier.fillMaxWidth().height(14.dp)) }
        item {
            Header("Stamps", "${sum.stamps.count { it.earned }} of ${sum.stamps.size}")
            // Rows of three equal tiles; a short last row keeps the same tile size.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                sum.stamps.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { StampTile(it, Modifier.weight(1f).fillMaxHeight()) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (state.collected.isNotEmpty()) item("collected") {
            Header("Collected stamps", "${state.collected.size}")
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.testTag("passportCollected")) {
                state.collected.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { InkStamp(it, Modifier.weight(1f)) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (sum.countries.isNotEmpty()) item {
            Header("Countries", null)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sum.countries.take(30).forEach { (code, n) -> CountRow("${PassportMath.flag(code)}  ${PassportMath.countryName(code)}", n, sum.countries.first().second) }
            }
        }
        if (sum.languages.isNotEmpty()) item {
            Header("Languages", null)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sum.languages.take(20).forEach { (code, n) -> CountRow(PassportMath.languageName(code), n, sum.languages.first().second) }
            }
        }
        if (sum.decades.isNotEmpty()) item {
            Header("Decades", null)
            val top = sum.decades.maxOf { it.second }
            Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                sum.decades.forEach { (d, n) ->
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Text("$n", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                        Box(Modifier.fillMaxWidth().fillMaxHeight(0.75f * n / top).clip(MaterialTheme.shapes.extraSmall).background(c.primary))
                        Text("’${(d % 100).toString().padStart(2, '0')}s", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        if (sum.films + sum.series == 0 && !state.loading) item {
            Note("Finish a film or an episode and your passport starts filling in.")
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.clip(MaterialTheme.shapes.medium).background(c.surface).padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", style = MaterialTheme.typography.headlineSmall, color = c.primary)
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
    }
}

@Composable
private fun StampTile(stamp: Stamp, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val ring = if (stamp.earned) c.primary else c.outline.copy(alpha = 0.5f)
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(if (stamp.earned) c.primary.copy(alpha = 0.10f) else c.surface)
            .border(1.dp, ring, MaterialTheme.shapes.medium).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).border(2.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
            Text(if (stamp.earned) "★" else "${stamp.have.coerceAtMost(stamp.need)}", style = MaterialTheme.typography.labelLarge, color = if (stamp.earned) c.primary else c.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        Text(stamp.title, style = MaterialTheme.typography.labelLarge, color = if (stamp.earned) c.onSurface else c.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1)
        Text(if (stamp.earned) stamp.line else "${stamp.have.coerceAtMost(stamp.need)} / ${stamp.need}", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun CountRow(label: String, n: Int, top: Int) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.width(170.dp), maxLines = 1)
        Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(c.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(n.toFloat() / top).fillMaxHeight().clip(CircleShape).background(c.primary))
        }
        Text("$n", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, modifier = Modifier.width(32.dp), textAlign = TextAlign.End)
    }
}

@Composable
private fun Header(title: String, trailing: String?) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).padding(14.dp))
}

/**
 * A collected stamp, printed like a passport's entry stamp: a double ring in the accent colour, set at a slight
 * angle, the mark large in the middle (country or language code, decade, count), what it's for, the film and the date.
 */
@Composable
internal fun InkStamp(stamp: com.dipash.app.core.data.passport.CollectedStamp, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val ink = c.primary
    val angle = ((stamp.id.hashCode() % 7) - 3) * 1.6f
    val date = java.time.Instant.ofEpochMilli(stamp.at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)).uppercase()
    Column(modifier.testTag("inkStamp"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(132.dp).graphicsLayer { rotationZ = angle }.drawBehind {
                val r = size.minDimension / 2
                drawCircle(ink, r - 2.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                drawCircle(ink, r - 9.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(
                    0.8.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                ))
            },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(kindLabel(stamp.kind), style = com.dipash.app.core.design.components.JournalKicker.copy(fontSize = 8.sp, letterSpacing = 1.4.sp), color = ink)
                Text(
                    stamp.mark, style = androidx.compose.ui.text.TextStyle(fontFamily = com.dipash.app.core.design.SerifDisplay, fontSize = 34.sp, lineHeight = 38.sp),
                    color = ink, maxLines = 1,
                )
                Text(date, style = com.dipash.app.core.design.components.JournalKicker.copy(fontSize = 8.sp, letterSpacing = 1.sp), color = ink.copy(alpha = 0.85f))
            }
        }
        Text(stamp.title, style = MaterialTheme.typography.titleSmall, color = c.onBackground, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        Text(stamp.film, style = MaterialTheme.typography.bodySmall.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic), color = c.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2)
    }
}

private fun kindLabel(k: com.dipash.app.core.data.passport.CollectedStamp.Kind) = when (k) {
    com.dipash.app.core.data.passport.CollectedStamp.Kind.Country -> "ADMITTED"
    com.dipash.app.core.data.passport.CollectedStamp.Kind.Decade -> "ERA"
    com.dipash.app.core.data.passport.CollectedStamp.Kind.Language -> "LANGUAGE"
    com.dipash.app.core.data.passport.CollectedStamp.Kind.Director -> "DIRECTOR"
    com.dipash.app.core.data.passport.CollectedStamp.Kind.World -> "WORLD CINEMA"
}
