package com.dipash.app.feature.memories

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.JournalButton
import com.dipash.app.core.design.components.JournalKicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

/**
 * When Home offers Your Year in Film: in December (this year) and January (the year just ended), if that year has at
 * least one finished title, until the user dismisses it for that year. Worked out off the main thread, once per change.
 */
class YearOffer(
    private val prefs: android.content.SharedPreferences,
    private val playback: PlaybackRepository,
    private val today: () -> LocalDate = LocalDate::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val changed = MutableStateFlow(0)

    val year: Flow<Int?> = changed.map { compute() }.flowOn(Dispatchers.IO)

    suspend fun compute(): Int? {
        val y = offered(today()) ?: return null
        if (dismissed(y)) return null
        val z = zone()
        return y.takeIf { YearCalc.fromFinishes(playback.finishes()).any { YearCalc.yearOf(it.at, z) == y } }
    }

    fun dismissed(year: Int) = year.toString() in prefs.getStringSet(KEY, emptySet()).orEmpty()

    fun dismiss(year: Int) {
        prefs.edit().putStringSet(KEY, prefs.getStringSet(KEY, emptySet()).orEmpty() + year.toString()).apply()
        changed.value++
    }

    companion object {
        private const val KEY = "year_card_dismissed"
        /** The year Home offers on [d]: December → this year, January → last year, otherwise none. */
        fun offered(d: LocalDate): Int? = when (d.monthValue) { 12 -> d.year; 1 -> d.year - 1; else -> null }
        /** The year Collection opens: in January the one just ended, otherwise this one (the page lists the others). */
        fun latest(d: LocalDate): Int = if (d.monthValue == 1) d.year - 1 else d.year
    }
}

/** What Home needs to show the card: open the year, or dismiss it for that year. */
data class YearCardUi(val onOpen: (Int) -> Unit, val onDismiss: (Int) -> Unit)

/** The Home card: a short invitation with Open and Not now. Fits the classic look and the Journal (theme colours). */
@Composable
fun YearHomeCard(year: Int, onOpen: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().testTag("yearCard")
            .background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.22f), c.surface)))
            .border(0.5.dp, c.outline).padding(18.dp),
    ) {
        Text("YOUR YEAR IN FILM", style = JournalKicker, color = c.primary)
        Text("$year, looked back", fontFamily = SerifDisplay, fontSize = 28.sp, lineHeight = 32.sp, color = c.onBackground, modifier = Modifier.padding(top = 4.dp))
        Text("What you finished, who you kept coming back to, and the moments you saved. Made on this phone.",
            fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            JournalButton("Open your $year", filled = true, modifier = Modifier.testTag("yearOpen"), onClick = onOpen)
            JournalButton("Not now", filled = false, modifier = Modifier.testTag("yearDismiss"), onClick = onDismiss)
        }
    }
}
