package com.dipash.app.feature.memories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.moments.MomentsRepository
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.design.components.rememberArtworkGlow
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

data class YearUi(val review: YearReview? = null, val years: List<Int> = emptyList(), val looking: Boolean = false)

/**
 * Your Year in Film: worked out on a background thread when the page opens (never on Home), first from what's on the
 * phone, then once more if new genres or people came in. Nothing is sent anywhere but the title lookups.
 */
class YearViewModel(
    year: Int,
    private val playback: PlaybackRepository,
    private val library: LibraryRepository,
    private val moments: MomentsRepository,
    private val facts: YearFactsStore,
    private val tmdb: () -> Boolean,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {
    private val _state = MutableStateFlow(YearUi())
    val state: StateFlow<YearUi> = _state
    private var job: Job? = null

    init { show(year) }

    fun show(year: Int) {
        job?.cancel()
        job = viewModelScope.launch {
            val z = zone()
            val all = withContext(Dispatchers.IO) { YearCalc.fromFinishes(playback.finishes()) }
            val lib = withContext(Dispatchers.IO) { library.all() }
            moments.load()
            val ms = moments.moments.value
            val oldest = withContext(Dispatchers.IO) { listOfNotNull(playback.oldest(), playback.oldestFinish()).minOrNull() }
            val key = tmdb()
            suspend fun calc(f: Map<String, YearFacts>) = withContext(Dispatchers.Default) {
                YearCalc.review(year, z, all, lib, ms, f, oldest, key, momentPicture = { id -> moments.picture(id).takeIf { it.isFile }?.let { "file://" + it.absolutePath } })
            }
            val years = YearCalc.years(all, z).let { if (year in it) it else (it + year).sortedDescending() }
            val first = calc(facts.cached())
            _state.value = YearUi(first, years, looking = true)
            val wanted = all.filter { YearCalc.yearOf(it.at, z) == year }.map { (if (it.episode) TitleType.Series else TitleType.Movie) to it.imdbId }
            val filled = facts.fill(wanted, withPeople = key)
            _state.value = YearUi(calc(filled), years, looking = false)
        }
    }
}

/** The page with a way back on the phone (TV: the remote's Back), the posters' colour behind the cover. */
@Composable
fun YearScreen(
    ui: YearUi,
    contentPadding: PaddingValues,
    tv: Boolean,
    onTitle: (YearTitle) -> Unit,
    onPerson: (Int) -> Unit,
    onYear: (Int) -> Unit,
    onBack: () -> Unit,
    art: YearArt = defaultArt,
) {
    val r = ui.review ?: return Box(Modifier.fillMaxSize())
    val glow = rememberArtworkGlow(r.all.lastOrNull()?.poster)
    val tone = rememberCoverTone(r.cover, tv)
    Box(Modifier.fillMaxSize()) {
        YearInFilmPage(
            r.copy(glow = glow?.top, coverTone = tone ?: r.coverTone), onTitle, { p -> p.tmdbId?.let(onPerson) }, tv = tv, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            years = ui.years, onYear = onYear, art = art, lookingUp = ui.looking,
        )
        // A soft disc behind the arrow: the cover's top is the clear picture, which can be bright.
        if (!tv) IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(4.dp)
            .background(MaterialTheme.colorScheme.background.let { bg -> bg.copy(alpha = if (bg.luminance() > 0.5f) 0.8f else 0.55f) }, androidx.compose.foundation.shape.CircleShape)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
        }
    }
}
