package com.dipash.app.feature.capsules

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.dipash.app.container
import com.dipash.app.core.data.capsules.Capsule
import com.dipash.app.core.data.capsules.CapsuleRules
import com.dipash.app.core.data.capsules.Museum
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.launch

/** What the title page shows for capsules: the ⋯ menu entry and, once after finishing, the small prompt. */
class TitleCapsule(val key: String?, val menu: Boolean, val prompt: (@Composable () -> Unit)?)

private fun released(episodes: List<com.dipash.app.core.model.Episode>): List<Pair<Int, Int>> {
    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    return episodes.filter { e -> e.released?.take(10)?.let { it <= today } ?: true }.map { it.season to it.number }
}

@Composable
fun rememberTitleCapsule(details: TitleDetails?, refresh: Any?, onOpen: (key: String, type: TitleType) -> Unit): TitleCapsule {
    val container = LocalContext.current.container
    val repo = container.capsules
    val tv = LocalTv.current
    val t = details?.title
    val key = t?.id?.takeIf { it.startsWith("tt") }?.let(CapsuleRules::keyFor)
    val pending by repo.pending.collectAsState()
    val caps by repo.capsules.collectAsState()
    val hasHistory by produceState(false, key, pending, refresh) {
        if (key != null) { repo.load(); value = Museum.hasHistory(key, runCatching { container.playback.portable() }.getOrDefault(emptyList())) }
    }
    var shown by rememberSaveable(key) { mutableStateOf(false) }
    val pend = key?.let { k -> pending.firstOrNull { CapsuleRules.keyFor(it) == k } }
    LaunchedEffect(key, t) { if (key != null && t != null) repo.seed(Capsule(key, t.name, t.type.key, t.year, t.poster, createdAt = 0, updatedAt = 0)) }
    LaunchedEffect(pend, details?.episodes) {
        if (pend == null || key == null || details == null || tv) return@LaunchedEffect
        if (details.title.type == TitleType.Movie) { shown = true; repo.markAsked(key); return@LaunchedEffect }
        val eps = released(details.episodes)
        if (eps.isEmpty()) return@LaunchedEffect
        // Only the last episode of the latest season asks; any other finished episode just clears the wait.
        if (CapsuleRules.promptsFor(pend, eps)) { shown = true; repo.markAsked(key) } else repo.markAsked(key, hide = false)
    }
    val exists = key != null && caps.any { it.key == key }
    val prompt: (@Composable () -> Unit)? = if (shown && !exists && key != null && t != null) {
        { CapsulePromptCard(t.name, onSave = { shown = false; onOpen(key, t.type) }, onNotNow = { shown = false }) }
    } else null
    // On TV a capsule can be viewed, not made.
    return TitleCapsule(key, key != null && (exists || (hasHistory && !tv)), prompt)
}

/**
 * Home's small cards: "On this day" (hidden for the day when dismissed) and the memory prompt for a film finished
 * from Home. Null when there's nothing, so Home shows nothing extra.
 */
@Composable
fun rememberHomeCards(onExhibit: (id: String, type: TitleType) -> Unit, onCapsule: (key: String, type: TitleType) -> Unit): (@Composable () -> Unit)? {
    val container = LocalContext.current.container
    val repo = container.capsules
    val tv = LocalTv.current
    val scope = rememberCoroutineScope()
    val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    val pending by repo.pending.collectAsState()
    var hiddenToday by rememberSaveable(day) { mutableStateOf(false) }
    val otd by produceState<Museum.OnThisDay?>(null, day) {
        repo.load()
        if (repo.onThisDayHiddenFor(day)) { hiddenToday = true; return@produceState }
        value = Museum.onThisDay(runCatching { container.playback.portable() }.getOrDefault(emptyList()), System.currentTimeMillis())
    }
    var prompt by rememberSaveable { mutableStateOf<String?>(null) }
    var promptTitle by rememberSaveable { mutableStateOf("") }
    // Films only: a series needs its episode list (the title page checks it).
    val film = pending.firstOrNull { !it.contains(':') }
    LaunchedEffect(film) {
        if (film == null || tv || prompt != null) return@LaunchedEffect
        val name = runCatching { container.playback.get(film)?.displayName }.getOrNull() ?: return@LaunchedEffect
        promptTitle = name; prompt = film
        repo.markAsked(film)
    }
    val showOtd = otd?.takeIf { !hiddenToday }
    val p = prompt
    if (showOtd == null && p == null) return null
    return {
        if (p != null) CapsulePromptCard(promptTitle, onSave = { prompt = null; onCapsule(p, TitleType.Movie) }, onNotNow = { prompt = null })
        if (showOtd != null) OnThisDayCard(showOtd, onOpen = { onExhibit(showOtd.titles.first().id, showOtd.titles.first().type) }, onDismiss = {
            hiddenToday = true; scope.launch { repo.hideOnThisDay(day) }
        })
    }
}
